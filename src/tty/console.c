/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

/* The console pair on its way from container init to the monitor, or on to
 * who is attached. Both fds travel together so the holder keeps the slave
 * open too: with no slave open the master hangs up, and the session would end
 * between an init's death and the next cycle's pair arriving. */
int ds_console_send(int sock, int master, int slave) {
  int fds[2] = {master, slave};
  return ds_send_fds(sock, "FD", 2, fds, 2);
}

/* How many fds came: 2 for a pair, 1 for a console client on its way to the
 * monitor (ds_send_fd), 0 at the end of file, -1 on error. */
int ds_console_recv(int sock, int fds[2]) {
  char tag[2];
  int count;
  if (ds_recv_fds(sock, tag, sizeof(tag), fds, 2, &count) < 0)
    return -1;
  return count;
}

/* Console Monitor Loop */

/* A program left running on the console set up this terminal too, and only the
 * console hears it undo that. So: margins, out of the alternate screen, cursor
 * shown, keypad, mouse, focus, paste and colours as a shell expects them. The
 * cursor is saved around it, since margins move it home and some terminals
 * move it on ?1049l even when they were not in the alternate screen. */
#define DS_TTY_RESET                                                           \
  "\0337\033[r\033[?1049l\0338\033[?25h\033[?1l\033>"                          \
  "\033[?1000;1002;1003;1004;1006;2004l\033[m"

/* Attaching shows old console output, and a terminal answers the questions in
 * it a second time: a new systemd asks for the size on every boot. Nobody in
 * there waits for those answers any more, so they would be typed at the login
 * prompt. A terminal answers in order, so we ask one thing ourselves behind
 * the old output and hold back what it sends: all of it up to our answer was
 * answers too, and goes. With no answer in time it was somebody typing at a
 * terminal that does not answer, and it is typed late and not lost.
 * shortcut: a terminal slower than DS_TTY_SETTLE_MS still types its answers,
 * raise it if one turns up. */
#define DS_TTY_PING "\033[5n"
#define DS_TTY_PONG "\033[0n"
#define DS_TTY_SETTLE_MS 1000

/* Ctrl+Alt+Q, at the start of what was read */
#define DS_IS_DETACH(b, n) ((n) >= 2 && (b)[0] == '\x1b' && (b)[1] == '\x11')

static long long mono_ms(void) {
  struct timespec ts;
  clock_gettime(CLOCK_MONOTONIC, &ts);
  return ts.tv_sec * 1000LL + ts.tv_nsec / 1000000;
}

/* The caller's terminal on the container's console. The monitor sends what the
 * console prints over console_sock, and the pair to type into, a fresh one
 * after each reboot from inside (see DS_CMD_CONSOLE). It closes when the
 * container is gone. attached is 1 for the console command, whose Ctrl+Alt+Q
 * and signals only detach, and 0 for the foreground start, which stops the
 * container. Returns -1 if an attached one never got a console, 1 if the
 * monitor ended it and not the user. */
int console_monitor_loop(int console_sock, struct ds_config *cfg,
                         int attached) {
  int epfd, sfd;
  int master_fd = -1, slave_fd = -1;
  sigset_t mask;
  struct signalfd_siginfo fdsi;
  struct epoll_event ev, events[10];
  char buf[4096];
  ssize_t n;
  int ret = 0;

  sigemptyset(&mask);
  sigaddset(&mask, SIGINT);
  sigaddset(&mask, SIGTERM);
  sigaddset(&mask, SIGWINCH);
  if (sigprocmask(SIG_BLOCK, &mask, NULL) < 0)
    return -1;

  sfd = signalfd(-1, &mask, SFD_NONBLOCK | SFD_CLOEXEC);
  if (sfd < 0)
    return -1;

  /* Setup epoll */
  epfd = epoll_create1(EPOLL_CLOEXEC);
  if (epfd < 0) {
    close(sfd);
    return -1;
  }

  /* 1. Watch user stdin */
  ev.events = EPOLLIN;
  ev.data.fd = STDIN_FILENO;
  if (epoll_ctl(epfd, EPOLL_CTL_ADD, STDIN_FILENO, &ev) < 0)
    ds_warn("epoll_ctl(stdin) failed: %s", strerror(errno));

  /* 2. Watch the monitor */
  ev.events = EPOLLIN;
  ev.data.fd = console_sock;
  if (epoll_ctl(epfd, EPOLL_CTL_ADD, console_sock, &ev) < 0)
    ds_warn("epoll_ctl(console_sock) failed: %s", strerror(errno));

  /* 3. Watch signalfd */
  ev.events = EPOLLIN;
  ev.data.fd = sfd;
  if (epoll_ctl(epfd, EPOLL_CTL_ADD, sfd, &ev) < 0)
    ds_warn("epoll_ctl(sig_fd) failed: %s", strerror(errno));

  /* Set terminal to raw mode */
  struct termios oldtios;
  int is_tty = ds_setup_tios(STDIN_FILENO, &oldtios);

  int running = 1, greet = attached;
  /* Held back since the ping, see DS_TTY_PING. settle_end is 0 when no ping
   * is out. */
  char held[sizeof(buf)];
  size_t nheld = 0;
  long long settle_end = 0;
  while (running) {
    int wait = -1;
    if (settle_end && (wait = (int)(settle_end - mono_ms())) <= 0) {
      write_all(master_fd, held, nheld);
      settle_end = 0;
      wait = -1;
    }
    int nfds = epoll_wait(epfd, events, 10, wait);
    if (nfds < 0) {
      if (errno == EINTR)
        continue;
      ret = -1;
      break;
    }

    for (int i = 0; i < nfds; i++) {
      int fd = events[i].data.fd;

      if (fd == STDIN_FILENO) {
        /* User input -> Container master */
        n = read(STDIN_FILENO, buf, sizeof(buf));
        if (n > 0) {
          /* Ahead of the check for the keys to leave, which may come in one
           * read with the answer, and never holding those keys back */
          if (settle_end && !DS_IS_DETACH(buf, n)) {
            if (nheld + (size_t)n > sizeof(held)) {
              /* More than answers come to: typing, and none of it is ours */
              write_all(master_fd, held, nheld);
            } else {
              memcpy(held + nheld, buf, (size_t)n);
              nheld += (size_t)n;
              char *end =
                  memmem(held, nheld, DS_TTY_PONG, sizeof(DS_TTY_PONG) - 1);
              if (!end)
                continue;
              /* What follows the answer is in this read, so it fits buf */
              end += sizeof(DS_TTY_PONG) - 1;
              n = held + nheld - end;
              memcpy(buf, end, (size_t)n);
            }
            settle_end = 0;
          }

          if (DS_IS_DETACH(buf, n)) {
            if (attached) {
              running = 0;
              break;
            }
            static int exit_detected = 0;
            if (exit_detected == 0) {
              /* Droidspaces Specific: Graceful background shutdown.
               * We fork a detached child to call stop_rootfs() silently.
               * This allows the current console_monitor_loop to keep running,
               * streaming the systemd/sysvinit shutdown logs to the user's
               * terminal until the container naturally dies and the monitor
               * closes its end.
               */
              pid_t bg_pid = fork();
              if (bg_pid == 0) {
                /* Background shutdown process */
                setsid();
                ds_log_silent = 1;
                stop_rootfs(cfg, 0);
                _exit(0);
              } else if (bg_pid > 0) {
                /* Parent console loop just marks exit and continues streaming
                 */
                exit_detected = 1;
              }
            }
            continue; /* Don't write the CTRL+ALT+Q sequence to the PTY */
          }

          if (master_fd < 0)
            continue; /* typed before the console arrived */
          /* Full when nothing in there reads the console: those keys are
           * dropped, the master is O_NONBLOCK for the monitor's sake */
          if (write_all(master_fd, buf, (size_t)n) < 0 && errno != EAGAIN) {
            running = 0;
            break;
          }
        } else if (n == 0 || errno != EINTR) {
          running = 0; /* the terminal is gone */
          break;
        }
      } else if (fd == console_sock) {
        uint8_t type;
        uint32_t len;
        if (ds_recv_frame_hdr(console_sock, &type, &len) < 0) {
          ret = attached; /* not the user's doing */
          running = 0;
          break;
        }
        /* Ahead of the first output and never after it: the console's last
         * line is often a prompt, and the cursor belongs right behind it */
        if (greet) {
          greet = 0;
          printf(C_BOLD "(to detach from the console mode, press "
                        "CTRL+ALT+Q)\r\n\r\n" C_RESET);
          fflush(stdout);
        }
        if (type != DS_CMD_CONSOLE) {
          while (running && len) {
            uint32_t c = len < sizeof(buf) ? len : (uint32_t)sizeof(buf);
            if (ds_read_exact(console_sock, buf, c) < 0 ||
                write_all(STDOUT_FILENO, buf, c) < 0)
              running = 0;
            len -= c;
          }
          continue;
        }
        int fds[2];
        if (ds_console_recv(console_sock, fds) != 2) {
          running = 0;
          break;
        }
        if (master_fd >= 0) {
          close(master_fd);
          close(slave_fd);
        }
        int first = attached && master_fd < 0;
        master_fd = fds[0];
        slave_fd = fds[1];
        /* Ahead of the resize below, whose redraw may ask things of its own */
        if (first &&
            write_all(STDOUT_FILENO, DS_TTY_PING, sizeof(DS_TTY_PING) - 1) >= 0)
          settle_end = mono_ms() + DS_TTY_SETTLE_MS;
        struct winsize ws;
        if (is_tty == 0 && ioctl(STDIN_FILENO, TIOCGWINSZ, &ws) == 0) {
          /* A full-screen program draws itself again only when the size has
           * changed by the time it looks, so be a row short for a moment */
          if (first && ws.ws_row > 1) {
            ws.ws_row--;
            ioctl(master_fd, TIOCSWINSZ, &ws);
            usleep(100000); /* 100ms */
            ws.ws_row++;
          }
          ioctl(master_fd, TIOCSWINSZ, &ws);
        }
      } else if (fd == sfd) {
        /* Signal handling */
        n = read(sfd, &fdsi, sizeof(fdsi));
        if (n != sizeof(fdsi))
          continue;

        if (fdsi.ssi_signo == SIGWINCH) {
          struct winsize ws;
          if (master_fd >= 0 && ioctl(STDIN_FILENO, TIOCGWINSZ, &ws) == 0)
            ioctl(master_fd, TIOCSWINSZ, &ws);
        } else if (attached) {
          running = 0;
        } else if (fdsi.ssi_signo == SIGINT || fdsi.ssi_signo == SIGTERM) {
          /* Forward to container init (read live PID) */
          /* The pidfile follows an in-container reboot, so it names the
           * live init. */
          pid_t live_pid = -1;
          if (read_and_validate_pid(cfg->pidfile, &live_pid) == 0 &&
              live_pid > 0)
            kill(live_pid, (int)fdsi.ssi_signo);
        }
      }
    }
  }

  /* Leaving with the ping unanswered: a script that typed and left, more
   * likely than a terminal that slow */
  if (settle_end)
    write_all(master_fd, held, nheld);

  /* Restore terminal settings */
  if (is_tty == 0) {
    write_all(STDOUT_FILENO, DS_TTY_RESET, sizeof(DS_TTY_RESET) - 1);
    tcsetattr(STDIN_FILENO, TCSAFLUSH, &oldtios);
  }

  if (master_fd >= 0) {
    close(master_fd);
    close(slave_fd);
  } else if (attached) {
    ret = -1;
  }
  close(epfd);
  close(sfd);
  return ret;
}

int ds_console_command(struct ds_config *cfg) {
  if (!isatty(STDIN_FILENO) || !isatty(STDOUT_FILENO)) {
    ds_error("Interactive terminal is required for the console command");
    return 1;
  }
  if (!is_container_running(cfg, NULL)) {
    ds_error("Container '%s' is not running or invalid.", cfg->container_name);
    return -1;
  }
  int sock = ds_cmd_console(cfg->container_name);
  int ret = sock < 0 ? -1 : console_monitor_loop(sock, cfg, 1);
  if (ret < 0) {
    ds_error(
        "The monitor of '%s' did not hand over its console. Either a "
        "version without this command started the container, and a restart "
        "fixes it, or too many terminals are attached.",
        cfg->container_name);
    return -1;
  }
  putchar('\n'); /* the cursor is wherever the console left it */
  if (ret > 0)
    ds_log("Detached from the console of '%s'%s.", cfg->container_name,
           is_container_running(cfg, NULL) ? ", which keeps running"
                                           : ", which has stopped");
  return 0;
}
