/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <sys/socket.h>

#include "internal.h"

/* The monitor reads the container's console for the container's entire life. If
 * nobody did, an init that writes past the ~64 KiB pty buffer would block
 * forever in n_tty_write and the whole container would wedge. What it reads
 * goes to the console log and to whoever is attached. */

int console_log_open(const struct ds_config *cfg) {
  char log_path[PATH_MAX];
  container_log_path(cfg->container_name, "console", log_path,
                     sizeof(log_path));
  return open(log_path, O_RDWR | O_CREAT | O_APPEND | O_CLOEXEC, 0644);
}

/* Clients type into the master and resize it themselves, so they get the pair.
 * One that has it already puts its own size back when it comes again. */
static int send_pair(const struct ds_config *cfg, int fd) {
  return ds_send_frame(fd, DS_CMD_CONSOLE, NULL, 0) < 0
             ? -1
             : ds_console_send(fd, cfg->console.master, cfg->console.slave);
}

/* Detach client i. shutdown and not close alone: a child the monitor forked
 * since may hold a copy, and the client would never see its end of file. */
void console_drop(struct ds_config *cfg, struct ds_console *con, int i) {
  shutdown(con->client[i], SHUT_RDWR);
  close(con->client[i]);
  con->client[i] = -1;
  /* A Ctrl+S typed before leaving would block the guest's next write to its
   * console for good. TCOON alone only undoes a TCOOFF. */
  if (cfg->console.slave >= 0) {
    tcflow(cfg->console.slave, TCOOFF);
    tcflow(cfg->console.slave, TCOON);
  }
  /* The console may still have the size of the one that left. A client that
   * cannot take this is on its way out too, and its own drop comes later. */
  for (int j = 0; cfg->console.master >= 0 && j < DS_CONSOLE_CLIENTS; j++)
    if (con->client[j] >= 0 && send_pair(cfg, con->client[j]) == 0)
      break;
}

/* One read of the master, which is O_NONBLOCK. Returns what read() did, so a
 * caller that wants it empty loops while this is positive. The log and the
 * clients are best-effort: an empty pty buffer is what keeps the guest going.
 */
ssize_t console_drain(struct ds_config *cfg, struct ds_console *con) {
  char buf[4096];
  ssize_t n = read(cfg->console.master, buf, sizeof(buf));
  if (n <= 0)
    return n;

  if (con->log_fd >= 0) {
    /* Bound the log at 2 MiB. It is O_APPEND, so writes still land right
     * after the cut. */
    if (con->logged >= 2u * 1024 * 1024 && ftruncate(con->log_fd, 0) == 0)
      con->logged = 0;
    if (write_all(con->log_fd, buf, (size_t)n) == n)
      con->logged += (size_t)n;
  }

  /* A client that takes nothing for a second (see console_attach) is stuck,
   * and goes before it holds the guest up. */
  for (int i = 0; i < DS_CONSOLE_CLIENTS; i++)
    if (con->client[i] >= 0 &&
        ds_send_frame(con->client[i], DS_CMD_OUTPUT, buf, (uint32_t)n) < 0)
      console_drop(cfg, con, i);
  return n;
}

/* This boot's init sent its console. The previous boot's goes, its last lines
 * read first. */
void console_set_pair(struct ds_config *cfg, struct ds_console *con, int master,
                      int slave) {
  if (cfg->console.master >= 0) {
    while (console_drain(cfg, con) > 0)
      ;
    close(cfg->console.master);
    close(cfg->console.slave);
  }
  cfg->console.master = master;
  cfg->console.slave = slave;
  int fl = fcntl(master, F_GETFL, 0);
  if (fl >= 0)
    (void)fcntl(master, F_SETFL, fl | O_NONBLOCK);
  for (int i = 0; i < DS_CONSOLE_CLIENTS; i++)
    if (con->client[i] >= 0 && send_pair(cfg, con->client[i]) < 0)
      console_drop(cfg, con, i);
}

/* Where to start showing old output: behind the last time the screen was
 * cleared, or a client would draw all of it just to wipe it again. A clear on
 * the alternate screen is vim's or less's, and leaves the console as it was. */
static char *after_last_clear(char *from, char *end) {
  static const char *const clears[] = {"\033[H\033[J", "\033[2J", "\033[3J"};
  int alt = 0;
  for (char *p = from; (p = memchr(p, '\033', (size_t)(end - p))); p++) {
    size_t left = (size_t)(end - p);
    if (left >= 8 && !memcmp(p, "\033[?1049", 7))
      alt = p[7] == 'h';
    for (size_t i = 0; !alt && i < sizeof(clears) / sizeof(*clears); i++)
      if (left >= strlen(clears[i]) && !memcmp(p, clears[i], strlen(clears[i])))
        from = p + strlen(clears[i]);
  }
  return from;
}

/* Takes fd over. With no slot free it is closed, which the client reports. */
void console_attach(struct ds_config *cfg, struct ds_console *con, int fd) {
  int i = 0;
  while (i < DS_CONSOLE_CLIENTS && con->client[i] >= 0)
    i++;
  if (i == DS_CONSOLE_CLIENTS) {
    close(fd);
    return;
  }
  struct timeval tv = {1, 0};
  setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));
  con->client[i] = fd;

  /* What this run printed last, from the first whole line, or attaching to a
   * container that has booted would show an empty screen. */
  char buf[16384];
  off_t end = con->log_fd >= 0 ? lseek(con->log_fd, 0, SEEK_END) : 0;
  size_t want = con->logged < sizeof(buf) ? con->logged : sizeof(buf);
  ssize_t n =
      end >= (off_t)want ? pread(con->log_fd, buf, want, end - (off_t)want) : 0;
  char *from = buf;
  if (n > 0 && con->logged > want) {
    char *nl = memchr(buf, '\n', (size_t)n);
    from = nl ? nl + 1 : buf;
  }
  if (n > 0)
    from = after_last_clear(from, buf + n);
  if ((n > 0 && ds_send_frame(fd, DS_CMD_OUTPUT, from,
                              (uint32_t)(n - (from - buf))) < 0) ||
      (cfg->console.master >= 0 && send_pair(cfg, fd) < 0))
    console_drop(cfg, con, i);
}
