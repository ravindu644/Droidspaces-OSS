/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

#include "internal.h"

/* Close a descriptor the monitor keeps a number for, and forget the number.
 * The handshake pipes live in cfg across boot cycles. Closing one without
 * resetting it leaves a stale number that the next cycle closes again, and by
 * then that number belongs to whatever was opened in between. */
/* Set by SIGTERM and never cleared: a host that is going down does not want
 * this container back, whatever its init does with the request. A handler and
 * not SIG_IGN, so one that arrives outside the heartbeat loop, during a boot
 * handshake or between two reboot cycles, is not lost: ignored and unblocked
 * it was discarded, and a guest rebooting during a host shutdown came back
 * up. */
static volatile sig_atomic_t halt_wanted;
static void on_sigterm(int sig) {
  (void)sig;
  halt_wanted = 1;
}

static void close_and_forget(int *fd) {
  if (*fd >= 0)
    close(*fd);
  *fd = -1;
}

/* 1 while the pid we hold still is our container's init. It is reaped by the
 * intermediate, not by us, so the number can change hands before we notice. */
static int init_is_ours(const struct ds_config *cfg) {
  return cfg->container_pid > 0 &&
         (!cfg->ns_inode ||
          ds_get_pid_ns_inode(cfg->container_pid) == cfg->ns_inode);
}

/* ds_monitor_run - Supervisor process for a single container instance.
 *
 * Called immediately after fork() in start_rootfs_locked(). Never returns,
 * always ends with _exit(). sync_pipe_write is the write-end of the parent
 * sync pipe; the monitor (or its intermediate child) writes the container
 * init PID through it on the first boot cycle, then closes it. */
void ds_monitor_run(struct ds_config *cfg, int sync_pipe_write) {
  int sync_pipe[2];
  sync_pipe[0] = -1;
  sync_pipe[1] = sync_pipe_write;

  if (setsid() < 0 && errno != EPERM) {
    /* Fatal only if it's not EPERM (which means already leader) */
    ds_error("setsid failed: %s", strerror(errno));
    _exit(EXIT_FAILURE);
  }

  /* Held until we exit. It tells the pidfile pruners in container/ that this
   * container's leftovers still have an owner, so they keep its pidfile. */
  ds_container_claim_supervision(cfg->container_name);

  /* Monitor Hardening
   * Ignore common termination signals to prevent Android's process manager
   * from ending the supervisor prematurely. Monitor must only die via
   * SIGKILL or successful container exit. SIGTERM does not end us either,
   * but it is remembered, and the heartbeat loop shuts the container down. */
  signal(SIGTERM, on_sigterm);
  signal(SIGINT, SIG_IGN);
  signal(SIGQUIT, SIG_IGN);
  signal(SIGHUP, SIG_IGN);
  signal(SIGPIPE, SIG_IGN);
  signal(SIGUSR1, SIG_IGN);
  signal(SIGUSR2, SIG_IGN);

  /* Make monitor unkillable */
  ds_oom_protect();

  /* Enter droidspacesd domain. Best-effort: if policy not yet loaded
   * (user hasn't rebooted after module install), we stay in the inherited
   * domain -- still functional since droidspacesd is typepermissive. */
  ds_selinux_enter_domain();

  prctl(PR_SET_NAME, "[ds-monitor]", 0, 0, 0);

  /* The monitor takes new UTS and IPC namespaces now. The PID namespace is
   * NOT unshared here because unshare(CLONE_NEWPID) can only be called once
   * per process: each boot/reboot cycle forks an intermediate that creates a
   * fresh one. The cgroup namespace is init's own to make: neither of us ever
   * enters the container's cgroups. */
  int ns_flags = CLONE_NEWUTS | CLONE_NEWIPC;

  /* Not in unprivileged mode: a namespace belongs to the user namespace that
   * made it, and these two made here would be the host's, so the guest could
   * not even set its hostname. The intermediate takes them with the rest. */
  if (!cfg->unprivileged && unshare(ns_flags) < 0)
    ds_die("unshare failed: %s", strerror(errno));

  int stdio_redirected = 0;

  /* Console-drain setup (see ds_console_drain and console_adopt). The log fd
   * is opened once, before the reboot loop, so it survives internal reboot
   * cycles. The master itself arrives from each boot cycle's init over
   * console_sock. In foreground the start command reads the console while it
   * lives; its end of console_fwd is dropped here so that only it holds one,
   * and its exit shows up as end of file in the heartbeat loop below. */
  int console_log_fd = -1;
  size_t console_logged = 0;
  if (cfg->foreground) {
    close(cfg->console_fwd[0]);
    cfg->console_fwd[0] = -1;
  } else {
    console_log_fd = console_log_open(cfg);
  }

  /* Reboot-aware boot loop
   * Each iteration forks an intermediate child that creates a fresh PID
   * namespace (unshare(CLONE_NEWPID)) and then forks the container init.
   *
   * Reboot detection uses EXIT CODES ONLY (no signal interception):
   *   1. Init calls reboot(2) → kernel kills init with SIGHUP
   *   2. Intermediate sees WTERMSIG(init)==SIGHUP via waitpid()
   *   3. Intermediate exits with DS_REBOOT_EXIT (249)
   *   4. Monitor sees WEXITSTATUS(mid)==249 → loop back
   *
   * This eliminates ghost containers because the Monitor never handles
   * SIGHUP - it only checks a deterministic exit code. */
  /* The lifecycle lock, held while we act on our container's exit: through
   * an internal reboot until the new init is visible, or through cleanup. */
  int lifecycle_fd = -1;

  /* The host asks us, not the guest, what this container booted with and
   * which pid its init has: see container/command.c. A thread of its own
   * answers, from what each boot cycle publishes once its init is known.
   * Started only now: SELinux refuses the domain switch above from a
   * process with more than one thread. */
  ds_cmd_serve_start(cfg->container_name);

  /* ds_cgroup_apply_limits() clears a limit the kernel refuses, so what this
   * monitor serves is what is in force. Every boot asks again for what the
   * container started with: a pin on cores that were offline may hold now. */
  long long asked_mem = cfg->memory_limit, asked_quota = cfg->cpu_quota;
  long long asked_pids = cfg->pids_limit;
  char asked_cpus[DS_CPUSET_LEN];
  safe_strncpy(asked_cpus, cfg->cpuset_cpus, sizeof(asked_cpus));

reboot_loop:;
  /* Close whatever is left of the previous cycle's pipes. The handshake
   * closes each end as it finishes with it, so normally nothing is. */
  close_and_forget(&cfg->net_ready_pipe[0]);
  close_and_forget(&cfg->net_ready_pipe[1]);
  close_and_forget(&cfg->net_done_pipe[0]);
  close_and_forget(&cfg->net_done_pipe[1]);

  /* Networking pipes (created fresh for every boot cycle). mid_sync_pipe
   * carries init's pid in every mode, HOST included. */
  int mid_sync_pipe[2] = {-1, -1};
  if (pipe(mid_sync_pipe) < 0) {
    ds_error("Failed to create the init pid pipe: %s", strerror(errno));
    _exit(EXIT_FAILURE);
  }
  fcntl(mid_sync_pipe[0], F_SETFD, FD_CLOEXEC);
  fcntl(mid_sync_pipe[1], F_SETFD, FD_CLOEXEC);

  /* Holds init back until we have put it into the container's cgroups */
  int joined[2];
  if (pipe2(joined, O_CLOEXEC) < 0) {
    ds_error("Failed to create the cgroup pipe: %s", strerror(errno));
    _exit(EXIT_FAILURE);
  }
  if (cfg->net_mode != DS_NET_HOST) {
    if (pipe(cfg->net_ready_pipe) < 0 || pipe(cfg->net_done_pipe) < 0) {
      ds_error("Failed to create NAT sync pipes: %s", strerror(errno));
      _exit(EXIT_FAILURE);
    }

    /* Set FD_CLOEXEC on all new pipe ends */
    fcntl(cfg->net_ready_pipe[0], F_SETFD, FD_CLOEXEC);
    fcntl(cfg->net_ready_pipe[1], F_SETFD, FD_CLOEXEC);
    fcntl(cfg->net_done_pipe[0], F_SETFD, FD_CLOEXEC);
    fcntl(cfg->net_done_pipe[1], F_SETFD, FD_CLOEXEC);

    ds_log("[NET] Sync pipes created for net_mode=%d", cfg->net_mode);
  }

  /* Stdio handling for monitor in background mode (early redirection).
   * We must do this BEFORE forking the intermediate process, otherwise
   * the intermediate inherits the user's stdout/stderr (e.g. a pipe)
   * and holds it open indefinitely, causing CLI hangs in direct mode.
   * We only keep it open if we haven't reached the networking setup yet,
   * as setup_veth_host_side() might still need to print logs. */
  if (!cfg->foreground && !stdio_redirected) {
    int devnull = open("/dev/null", O_RDWR);
    if (devnull >= 0) {
      dup2(devnull, 0);
      /* Note: we don't redirect 1 and 2 here yet because we want to see
       * networking setup logs. We'll do a full redirect after the fork. */
      close(devnull);
    }
  }

  /* This boot's cgroups, built from nothing, with the limits the config
   * holds now. Done here and not once up front so that a restart, an
   * internal reboot and a start after a crash all get the same clean slate. */
  ds_cgroup_setup(cfg);

  /* Unprivileged mode: the intermediate tells us once its user namespace
   * exists, we write the id maps from out here, it carries on as root in
   * there. Only a process with CAP_SETUID in the parent namespace may write
   * them, which the intermediate no longer is by then. */
  int userns_ready[2] = {-1, -1}, userns_mapped[2] = {-1, -1};
  if (cfg->unprivileged && (pipe2(userns_ready, O_CLOEXEC) < 0 ||
                            pipe2(userns_mapped, O_CLOEXEC) < 0)) {
    ds_error("Failed to create the id map pipes: %s", strerror(errno));
    _exit(EXIT_FAILURE);
  }

  pid_t mid_pid = fork();
  if (mid_pid < 0)
    _exit(EXIT_FAILURE);

  if (mid_pid == 0) {
    /* INTERMEDIATE PROCESS
     * Create a fresh PID namespace (and NET namespace for NAT/none modes) for
     * this boot cycle. Only init goes into the container's cgroups: cgroup2
     * turns no controller on in a cgroup that has a process in it, and the
     * container cannot see us to move us out of the way. */
    close(joined[1]);
    ds_cgroup_join_monitors();

    /* In this boot's copy of the config only, see there */
    ds_zygone_add_bind(cfg);

    /* Everything that needs the host's root happens now, in a mount namespace
     * of our own. After the unshare below we are nobody out here. */
    if (cfg->unprivileged && boot_host_stage(cfg) < 0)
      _exit(EXIT_FAILURE);

    int clone_flags = CLONE_NEWPID;
    if (cfg->net_mode != DS_NET_HOST)
      clone_flags |= CLONE_NEWNET;
    /* One call: the kernel makes the user namespace first, so it owns every
     * other namespace made with it. */
    if (cfg->unprivileged)
      clone_flags |= CLONE_NEWUSER | CLONE_NEWUTS | CLONE_NEWIPC;

    if (unshare(clone_flags) < 0) {
      ds_error("unshare(PID|NET) failed: %s", strerror(errno));
      _exit(EXIT_FAILURE);
    }

    if (cfg->unprivileged) {
      char c = 'R';
      close(userns_ready[0]);
      close(userns_mapped[1]);
      if (write(userns_ready[1], &c, 1) != 1 ||
          read(userns_mapped[0], &c, 1) != 1 || c != 'M') {
        ds_error("[USERNS] The monitor did not write our id maps.");
        _exit(EXIT_FAILURE);
      }
      close(userns_ready[1]);
      close(userns_mapped[0]);

      /* The host's supplementary groups map to nothing in here */
      if (setgroups(0, NULL) < 0 || setresgid(0, 0, 0) < 0 ||
          setresuid(0, 0, 0) < 0) {
        ds_error("[USERNS] Becoming root in the user namespace failed: %s",
                 strerror(errno));
        _exit(EXIT_FAILURE);
      }
      /* The id switch cleared dumpable, and /proc/<pid> of a task that is
       * not dumpable belongs to the host's root, nobody in here. init binds
       * its console through /proc/self/fd. LXC sets it back the same way. */
      prctl(PR_SET_DUMPABLE, 1, 0, 0, 0);
    }

    pid_t init_pid = fork();
    if (init_pid < 0)
      _exit(EXIT_FAILURE);

    if (init_pid == 0) {
      /* CONTAINER INIT (PID 1 inside namespace) */
      /* Close pipe ends the init process doesn't use */
      if (mid_sync_pipe[0] >= 0)
        close(mid_sync_pipe[0]);
      if (mid_sync_pipe[1] >= 0)
        close(mid_sync_pipe[1]);

      /* The cgroup namespace (Linux 4.6+) after the join, as LXC does it: its
       * root is wherever we sit at that moment. End of file means that the
       * monitor is gone. */
      char c;
      if (read(joined[0], &c, 1) != 1)
        _exit(EXIT_FAILURE);
      close(joined[0]);
      if (access("/proc/self/ns/cgroup", F_OK) == 0 &&
          unshare(CLONE_NEWCGROUP) < 0) {
        ds_error("unshare(CGROUP) failed: %s", strerror(errno));
        _exit(EXIT_FAILURE);
      }

      /* Init keeps the sync pipe's write end, and it is close-on-exec. The
       * command that started us reads end of file on it when init execs, which
       * is how it knows the boot is over. Do not close it here. */
      _exit(internal_boot(cfg));
    }
    close(joined[0]);

    /* Intermediate: redirect stdio to /dev/null NOW (after forking init).
     * It only exists to wait for init and has no business talking to the
     * user's terminal or holding pipes open.
     *
     * BUG FIX: this redirect was previously placed BEFORE the fork(), which
     * caused init_pid to inherit /dev/null for fd 1 and fd 2. Every
     * ds_log() call inside internal_boot() writes to stdout, so all boot
     * logs were silently swallowed by /dev/null - visible only in the log
     * file (which uses direct file I/O, not stdout). Moving the redirect
     * here means only the intermediate itself goes silent; internal_boot()
     * retains the original terminal fds until it redirects to /dev/console
     * at its own step 24. */
    if (!cfg->foreground) {
      int devnull = open("/dev/null", O_RDWR);
      if (devnull >= 0) {
        dup2(devnull, 0);
        dup2(devnull, 1);
        dup2(devnull, 2);
        close(devnull);
      }
    }

    /* Send init PID to the monitor, in every mode: it targets
     * /proc/<pid>/ns/net with it, and its command socket reports it */
    if (mid_sync_pipe[1] >= 0) {
      if (write(mid_sync_pipe[1], &init_pid, sizeof(pid_t)) != sizeof(pid_t)) {
        ds_warn(
            "[NET] Intermediate: failed to write init_pid to mid_sync_pipe");
      }
      close(mid_sync_pipe[1]);
      close(mid_sync_pipe[0]);
      mid_sync_pipe[0] = mid_sync_pipe[1] = -1;
    }

    /* Send init PID to parent via sync pipe (first boot only) */
    if (sync_pipe[1] >= 0) {
      if (write(sync_pipe[1], &init_pid, sizeof(pid_t)) != sizeof(pid_t)) {
        /* Reader will detect failure or handle empty/partial read */
      }
      close(sync_pipe[1]);
      sync_pipe[1] = -1;
    } else {
      /* Reboot cycle - update PID file directly so
       * 'droidspaces show/status' report the correct PID. */
      char pid_str[32];
      snprintf(pid_str, sizeof(pid_str), "%d", init_pid);
      write_file_atomic(cfg->pidfile, pid_str);
    }

    /* Wait for init to exit */
    int init_status;
    while (waitpid(init_pid, &init_status, 0) < 0 && errno == EINTR)
      ;

    /* Convert kernel signal to exit code:
     * SIGHUP from reboot(RESTART) → DS_REBOOT_EXIT (249)
     * Everything else → pass through as-is */
    if (WIFSIGNALED(init_status) && WTERMSIG(init_status) == SIGHUP) {
      _exit(DS_REBOOT_EXIT);
    }

    _exit(WIFEXITED(init_status) ? WEXITSTATUS(init_status) : EXIT_FAILURE);
  }

  /* MONITOR continues here */

  /* Close sync pipe write end (intermediate handles it) */
  if (sync_pipe[1] >= 0) {
    close(sync_pipe[1]);
    sync_pipe[1] = -1;
  }

  if (cfg->unprivileged) {
    char c = 0, map[64], path[64];
    close(userns_ready[1]);
    close(userns_mapped[0]);
    int ok = read(userns_ready[0], &c, 1) == 1;
    snprintf(map, sizeof(map), "0 %u %u\n", DS_IDMAP_BASE, DS_IDMAP_RANGE);
    for (int i = 0; ok && i < 2; i++) {
      snprintf(path, sizeof(path), "/proc/%d/%s", (int)mid_pid,
               i ? "gid_map" : "uid_map");
      if (write_file(path, map) < 0) {
        ds_error("[USERNS] %s: %s", path, strerror(errno));
        ok = 0;
      }
    }
    c = ok ? 'M' : 'F';
    if (write(userns_mapped[1], &c, 1) != 1)
      ds_warn("[USERNS] The intermediate is gone: %s", strerror(errno));
    close(userns_ready[0]);
    close(userns_mapped[1]);
  }

  /* init's pid, straight from the intermediate. It waits for us to put it
   * into the container's cgroups: in unprivileged mode it may not itself. */
  pid_t netns_pid = -1;
  close(mid_sync_pipe[1]);
  ssize_t nr = read(mid_sync_pipe[0], &netns_pid, sizeof(pid_t));
  close(mid_sync_pipe[0]);
  close(joined[0]);
  if (nr == (ssize_t)sizeof(pid_t) && netns_pid > 0) {
    cfg->container_pid = netns_pid;
    ds_cgroup_join(cfg->container_name, netns_pid);
    if (write(joined[1], "J", 1) != 1)
      ds_warn("[CGROUP] init is gone: %s", strerror(errno));
  }
  close(joined[1]);

  /* Monitor: NAT networking handshake
   *
   * Sequence (all non-blocking after pipes are ready):
   *   1. init_pid is known, from above
   *   2. Read "ready" byte from net_ready_pipe[0]  (init sent it)
   *   3. Call setup_veth_host_side → creates bridge/veth/rules
   *   4. Write ds_net_handshake to net_done_pipe[1] (init reads it)
   *
   * This handshake ensures the veth peer is moved into the container's
   * netns while the init process is alive and waiting, avoiding the race
   * where we try to open /proc/<pid>/ns/net before the process exists. */
  if (cfg->net_mode != DS_NET_HOST) {
    if (nr != sizeof(pid_t) || netns_pid <= 0) {
      ds_warn("[NET] Monitor: failed to read init_pid from mid_sync_pipe "
              "(nr=%zd pid=%d)",
              nr, (int)netns_pid);
    } else {
      ds_log("[NET] Monitor: received init_pid=%d, waiting for READY...",
             (int)netns_pid);

      /* The intermediate rewrites the pidfile on a reboot cycle, but in
       * unprivileged mode it can no longer write out here. */
      if (cfg->unprivileged && cfg->reboot_cycle) {
        char pid_str[32];
        snprintf(pid_str, sizeof(pid_str), "%d", (int)netns_pid);
        write_file_atomic(cfg->pidfile, pid_str);
      }

      /* Close the ends we don't need */
      close_and_forget(&cfg->net_ready_pipe[1]); /* monitor reads */
      close_and_forget(&cfg->net_done_pipe[0]);  /* monitor writes */

      char rdy;
      if (read(cfg->net_ready_pipe[0], &rdy, 1) < 0) {
        ds_warn("[NET] Monitor: failed to read READY signal: %s",
                strerror(errno));
      } else {
        ds_log("[NET] Monitor: READY received from init (pid=%d)",
               (int)netns_pid);
      }
      close_and_forget(&cfg->net_ready_pipe[0]);

      if (cfg->net_mode == DS_NET_NAT) {
        if (setup_veth_host_side(cfg, netns_pid) < 0) {
          ds_warn("[NET] Monitor: setup_veth_host_side failed - "
                  "container will have no internet");
        } else {
          /* Start the dynamic route monitor thread to handle WiFi/Mobile
           * switches */
          ds_net_start_route_monitor(cfg->container_name);
        }
      } else if (cfg->net_mode == DS_NET_GATEWAY) {
        if (setup_gateway_veth_side(cfg, netns_pid) < 0) {
          ds_warn("[NET] Monitor: setup_gateway_veth_side failed - "
                  "container will remain isolated");
        }
      } else if (cfg->net_mode == DS_NET_MACVLAN) {
        ds_net_macvlan_wire(cfg, netns_pid, 1);
      }

      /* Gateway self-heal: if any running client delegates to THIS container as
       * its gateway, (re)plug their LAN cable into our (possibly just-rebooted)
       * netns now.  Runs on every boot cycle - a cheap no-op when nobody routes
       * through us - so a gateway reboot re-wires its clients with no client
       * restart.
       *
       * This MUST run BEFORE the DONE handshake below.  The DONE write is what
       * unblocks init to proceed into pivot_root + exec of the real init
       * (procd/netifd).  A client's own eth0 is likewise wired before its DONE
       * (setup_gateway_veth_side above); plugging the gateway's LAN cable(s)
       * (eth1 ...) after DONE would hot-plug them into a gateway whose netifd
       * is already booting, racing its LAN bring-up.  Wire first, then unblock,
       * so the gateway execs its init with every client cable already present.
       */
      ds_net_rewire_gateway_clients(cfg->container_name, netns_pid);

      if (cfg->unprivileged &&
          (cfg->net_mode == DS_NET_NAT || cfg->net_mode == DS_NET_GATEWAY))
        ds_net_steer_rx_in(netns_pid);

      /* Send handshake to init */
      struct ds_net_handshake hs;
      ds_net_derive_handshake(netns_pid, cfg, &hs);
      if (cfg->net_mode != DS_NET_NAT)
        ds_log("[NET] Monitor: sending DONE (eth0, if any, is wired "
               "host-side and addressed by the LAN's DHCP)");
      else
        ds_log("[NET] Monitor: sending DONE: peer=%s ip=%s", hs.peer_name,
               hs.ip_str);
      if (write(cfg->net_done_pipe[1], &hs, sizeof(hs)) != (ssize_t)sizeof(hs))
        ds_warn("[NET] Monitor: failed to write handshake to init");
      close_and_forget(&cfg->net_done_pipe[1]);
    }
  }

  /* Capture PID namespace inode for virtualization PID-recycling guard.
   * container_pid is 0 if the intermediate never sent it; then
   * ds_get_pid_ns_inode(0) returns 0 and update skips safely. */
  cfg->ns_inode = ds_get_pid_ns_inode(cfg->container_pid);

  /* From here the host can ask what this boot runs with. Before the
   * lifecycle lock is let go and start returns, so a stop waiting on either
   * gets this boot's config. */
  if (cfg->container_pid > 0)
    ds_cmd_publish(cfg);

  /* Ensure monitor is not sitting inside any mount point */
  if (chdir("/") < 0) {
    ds_warn("Failed to chdir to /: %s", strerror(errno));
  }

  /* Stdio handling for monitor in background mode (first boot only) */
  if (!cfg->foreground && !stdio_redirected) {
    int devnull = open("/dev/null", O_RDWR);
    if (devnull >= 0) {
      dup2(devnull, 0);
      dup2(devnull, 1);
      dup2(devnull, 2);
      close(devnull);
    }
    stdio_redirected = 1;
  }

  /* An internal reboot kept the lifecycle lock across the gap where the old
   * init is dead and the new one is not yet visible as running. Without it a
   * command would read that gap as "not running" and boot a second instance.
   * Let go once the pidfile validates, or the boot has clearly failed. */
  if (lifecycle_fd >= 0) {
    for (int i = 0; i < 50; i++) {
      pid_t booted = 0;
      siginfo_t gone;
      memset(&gone, 0, sizeof(gone));
      if (read_and_validate_pid(cfg->pidfile, &booted) == 0)
        break;
      /* WNOWAIT: only look, the wait loop below does the reaping. */
      if (waitid(P_PID, (id_t)mid_pid, &gone, WEXITED | WNOHANG | WNOWAIT) ==
              0 &&
          gone.si_pid == mid_pid)
        break;
      usleep(100000); /* 100ms */
    }
    ds_container_unlock(lifecycle_fd);
    lifecycle_fd = -1;
  }

  /* MONITOR waits for intermediate to complete */

  /* CRITICAL TIMING: Close sync pipe write end ONLY after intermediate
   * finishes. This ensures intermediate can write init PID to parent on first
   * boot. Closing too early causes parent's read() to return EOF, triggering
   * cleanup that deletes the PID file while container is still booting. See
   * commit 6f9f99a for details on the boot-at-boot race this prevents. */
  if (sync_pipe[1] >= 0) {
    close(sync_pipe[1]);
    sync_pipe[1] = -1;
  }

  /* Monitor heartbeat loop: 500ms poll + virtualization update.
   * WNOHANG lets us update virtual /proc files while waiting for mid_pid. */
  int status = 0;
  {
    sigset_t mask;
    sigemptyset(&mask);
    sigaddset(&mask, SIGCHLD);
    /* SIGTERM is all a host that is shutting down tells us: systemd sends it
     * to our session or unit, and its last sweep to everything. A guest
     * systemd takes a SIGTERM of its own as "re-exec", so without us nothing
     * halts until the SIGKILL a minute or more later. Blocked here, it comes
     * through the signalfd and wakes the poll; anywhere else on_sigterm()
     * takes it. */
    sigaddset(&mask, SIGTERM);
    sigprocmask(SIG_BLOCK, &mask, NULL);
    int sfd = signalfd(-1, &mask, SFD_NONBLOCK | SFD_CLOEXEC);
    int gw_wired = 0, net_tick = 0, halt_sent = 0;
    time_t kill_at = 0;
    struct timespec last_tick = {0, 0};

    while (1) {
      pid_t r = waitpid(mid_pid, &status, WNOHANG);
      if (r == mid_pid)
        break;
      if (r < 0 && errno != EINTR)
        break;

      /* Every mode gets container_pid over mid_sync_pipe. Should that read
       * have failed, poll the pidfile until it names a valid init, then
       * capture ns_inode once. */
      if (cfg->container_pid <= 0 && cfg->pidfile[0]) {
        pid_t p = -1;
        if (read_and_validate_pid(cfg->pidfile, &p) == 0 && p > 0) {
          cfg->container_pid = p;
          cfg->ns_inode = ds_get_pid_ns_inode(p);
          write_monitor_debug_log(cfg->container_name,
                                  "[VIRT] resolved container_pid=%d "
                                  "ns_inode=%lu from pidfile",
                                  (int)p, cfg->ns_inode);
          ds_cmd_publish(cfg);
        }
      }

      /* The poll below returns at once whenever the console has output, so a
       * chatty guest (a shutdown prints hundreds of lines) would run the
       * refresh hundreds of times a second. It is meant once per heartbeat. */
      struct timespec now;
      clock_gettime(CLOCK_MONOTONIC, &now);
      long since_ms = (now.tv_sec - last_tick.tv_sec) * 1000 +
                      (now.tv_nsec - last_tick.tv_nsec) / 1000000;
      /* A halt goes through /proc/<pid>/root, which is the host's own root
       * until init has pivoted (on a sysvinit host that would be the host's
       * initctl). stop never meets that, start holds the lifecycle lock
       * until init execs, but a SIGTERM can come this early. So wait for
       * the root, then give the guest DS_STOP_TIMEOUT, as stop does. */
      if (halt_wanted && !halt_sent && init_is_ours(cfg) &&
          !ds_init_on_host_root(cfg->container_pid)) {
        halt_sent = 1;
        write_monitor_debug_log(cfg->container_name,
                                "Got SIGTERM, shutting the container down");
        ds_container_request_halt(cfg->container_pid, cfg);
        kill_at = now.tv_sec + DS_STOP_TIMEOUT;
      }
      if (kill_at && now.tv_sec >= kill_at) {
        kill_at = 0;
        if (init_is_ours(cfg))
          kill(cfg->container_pid, SIGKILL);
      }

      if (since_ms >= 500) {
        last_tick = now;
        ds_virtualize_update(cfg);

        /* A gateway client whose gateway was not up yet is still unwired.
         * Look again every couple of seconds until the cable is in. */
        if (cfg->net_mode == DS_NET_GATEWAY && !gw_wired && ++net_tick % 4 == 0)
          gw_wired = ds_net_gateway_reconcile(cfg, cfg->container_pid);

        /* A macvlan dies with its parent NIC, so keep checking for good:
         * a replugged USB adapter gets the container's eth0 back. */
        if (cfg->net_mode == DS_NET_MACVLAN && ++net_tick % 4 == 0)
          ds_net_macvlan_wire(cfg, cfg->container_pid, 0);
      }

      /* Poll the signalfd and, in background mode, the console PTY master.
       * poll() wakes immediately when the master becomes readable, so draining
       * is effectively real-time - a container init that fills the PTY buffer
       * is unblocked at once instead of wedging forever in n_tty_write. */
      struct pollfd pfds[4];
      int npfd = 0;
      int sfd_slot = -1;
      int con_slot = -1;
      int sock_slot = -1;
      int fwd_slot = -1;
      if (sfd >= 0) {
        pfds[npfd].fd = sfd;
        pfds[npfd].events = POLLIN;
        sfd_slot = npfd++;
      }
      /* The master is ours to read only while no start command is attached */
      if (cfg->console_fwd[1] < 0 && cfg->console.master >= 0) {
        pfds[npfd].fd = cfg->console.master;
        pfds[npfd].events = POLLIN;
        con_slot = npfd++;
      }
      if (cfg->console_sock[0] >= 0) {
        pfds[npfd].fd = cfg->console_sock[0];
        pfds[npfd].events = POLLIN;
        sock_slot = npfd++;
      }
      if (cfg->console_fwd[1] >= 0) {
        pfds[npfd].fd = cfg->console_fwd[1];
        pfds[npfd].events = POLLIN;
        fwd_slot = npfd++;
      }
      if (npfd > 0) {
        poll(pfds, (nfds_t)npfd, 500);
        if (sfd_slot >= 0 && (pfds[sfd_slot].revents & POLLIN)) {
          struct signalfd_siginfo si;
          while (read(sfd, &si, sizeof(si)) == (ssize_t)sizeof(si))
            if (si.ssi_signo == SIGTERM)
              halt_wanted = 1;
        }
        if (con_slot >= 0 &&
            (pfds[con_slot].revents & (POLLIN | POLLHUP | POLLERR)))
          ds_console_drain(cfg->console.master, console_log_fd,
                           &console_logged);
        /* The attached start command is gone: nothing is ever written our
         * way on console_fwd, so anything to read there is its end of file.
         * The console carries on as a background one. */
        if (fwd_slot >= 0 &&
            (pfds[fwd_slot].revents & (POLLIN | POLLHUP | POLLERR))) {
          close(cfg->console_fwd[1]);
          cfg->console_fwd[1] = -1;
          console_adopt(cfg, &console_log_fd);
        }
        /* This cycle's init sent its console. The previous cycle's pair goes
         * now, its last lines logged first unless the start command is the
         * one reading them. */
        if (sock_slot >= 0 && (pfds[sock_slot].revents & POLLIN)) {
          int m, s;
          if (ds_console_recv(cfg->console_sock[0], &m, &s) == 0) {
            if (cfg->console.master >= 0) {
              if (cfg->console_fwd[1] < 0)
                ds_console_drain(cfg->console.master, console_log_fd,
                                 &console_logged);
              close(cfg->console.master);
              close(cfg->console.slave);
            }
            cfg->console.master = m;
            cfg->console.slave = s;
            if (cfg->console_fwd[1] >= 0 &&
                ds_console_send(cfg->console_fwd[1], m, s) < 0) {
              close(cfg->console_fwd[1]);
              cfg->console_fwd[1] = -1;
            }
            if (cfg->console_fwd[1] < 0)
              console_adopt(cfg, &console_log_fd);
          }
        }
      } else {
        usleep(500000);
      }
    }

    if (sfd >= 0)
      close(sfd);
    sigprocmask(SIG_UNBLOCK, &mask, NULL);
  }

  /* This init is gone, so what we booted it with describes nothing that runs
   * now. Stop answering, which also frees the name for a successor's
   * monitor. A reboot cycle publishes again. */
  ds_cmd_publish(NULL);

  /* Log what monitor saw */
  if (WIFEXITED(status)) {
    int code = WEXITSTATUS(status);
    if (code == DS_REBOOT_EXIT) {
      write_monitor_debug_log(cfg->container_name, "Detected internal REBOOT");
    } else {
      write_monitor_debug_log(cfg->container_name,
                              "Detected container SHUTDOWN (exit: %d)", code);
    }
  } else if (WIFSIGNALED(status)) {
    write_monitor_debug_log(cfg->container_name,
                            "Intermediate killed by signal: %d (%s)",
                            WTERMSIG(status), strsignal(WTERMSIG(status)));
  }

  /* Stop our helper threads before anything else. They serve a container that
   * no longer exists, and the route monitor in particular must not outlive
   * it: while we wait for the lock below, a stop or restart removes the
   * shared host rules, and a still-running route monitor would see them
   * missing and put them back from its own stale snapshot (old port forwards
   * included). A reboot cycle starts both again in setup_veth_host_side().
   * Joining the DHCP thread here also keeps the next cycle's
   * ds_dhcp_server_start() from resetting state under a live thread. */
  ds_net_stop_route_monitor();
  ds_dhcp_server_stop();

  /* Our container is gone. Take the lifecycle lock, waiting for any command
   * that is working on this container to finish, and only then look at what
   * is on disk. The pidfile, mount point and cgroup are keyed by name, so
   * acting on a guess here would tear down somebody else's instance: that is
   * how a restarted container used to lose its early services.
   *
   *   pidfile names a live container -> a successor owns the name (restart)
   *   pidfile is gone                -> a command already tore us down
   *   pidfile names a dead PID       -> nobody has claimed this exit: it is
   *                                     ours to reboot or to clean up
   *
   * If the lock cannot be taken at all, carry on with the same checks: they
   * are still right, just no longer race free. */
  lifecycle_fd = ds_container_lock(cfg->container_name, 1);
  {
    pid_t owner = 0;
    if (read_and_validate_pid(cfg->pidfile, &owner) == 0) {
      write_monitor_debug_log(cfg->container_name,
                              "Successor instance (PID %d) owns this "
                              "container now - nothing to do",
                              (int)owner);
      goto monitor_cleanup_and_exit;
    }
    if (access(cfg->pidfile, F_OK) != 0) {
      write_monitor_debug_log(cfg->container_name,
                              "Already torn down by a command");
      goto monitor_cleanup_and_exit;
    }
    /* Our init outlived its intermediate, which someone killed. It still
     * runs from this mount and network: tearing them down under it, or
     * booting a second init beside it, is worse than leaving it be. */
    if (cfg->container_pid > 0 && cfg->ns_inode &&
        ds_get_pid_ns_inode(cfg->container_pid) == cfg->ns_inode) {
      write_monitor_debug_log(cfg->container_name,
                              "Init PID %d outlived its intermediate - "
                              "leaving it running",
                              (int)cfg->container_pid);
      goto monitor_cleanup_and_exit;
    }
  }

  /* Reboot detection (internal reboot). Not once we were told to terminate:
   * procd reboots on the SIGTERM a shutting down host sends everything. */
  if (WIFEXITED(status) && WEXITSTATUS(status) == DS_REBOOT_EXIT &&
      !halt_wanted) {
    if (cfg->foreground) {
      printf("\n" C_WHITE "Droidspaces v%s : Container " C_GREEN
             "%s" C_RESET C_WHITE " is now Rebooting...." C_RESET "\n",
             DS_VERSION, cfg->container_name);
      fflush(stdout);
    }

    /* That init is gone, and the pidfile still names it. The next cycle
     * learns the new one from mid_sync_pipe, and the pidfile poll, which
     * only runs while this is 0, covers an intermediate that never sent it,
     * so the command socket never hands out a dead pid. */
    cfg->container_pid = 0;

    /* Like LXC, a reboot from inside boots the config this monitor started
     * with: each cycle rebuilds the cgroup and the network from it, so
     * nothing of the last boot is left over. Edits to container.config wait
     * for restart, which reads it again and runs start's steps for it. */
    cfg->memory_limit = asked_mem;
    cfg->cpu_quota = asked_quota;
    cfg->pids_limit = asked_pids;
    safe_strncpy(cfg->cpuset_cpus, asked_cpus, sizeof(cfg->cpuset_cpus));
    cfg->reboot_cycle = 1;
    clock_gettime(CLOCK_BOOTTIME, &cfg->start_time);

    /* A helper that went down with the last boot comes back; a live one is
     * reused. */
    ds_android_helpers_sync(cfg);

    /* Refresh ns_inode: new container has a new PID namespace inode.
     * Without this, ds_virtualize_update's PID-recycling guard rejects
     * all writes after the first reboot cycle (stale inode != new pid ns). */
    cfg->ns_inode = ds_get_pid_ns_inode(cfg->container_pid);
    if (cfg->foreground)
      ds_log_silent = 1;

    goto reboot_loop;
  }

  /* Normal exit - monitor does cleanup */
  write_monitor_debug_log(cfg->container_name, "Monitor performing cleanup");

  cleanup_container_resources(cfg, 0, 0, 0);

monitor_cleanup_and_exit:
  ds_container_unlock(lifecycle_fd);
  ds_container_release_supervision();
  /* Capture any final console output, then close the background console log. */
  if (cfg->console_fwd[1] < 0 && cfg->console.master >= 0)
    ds_console_drain(cfg->console.master, console_log_fd, &console_logged);
  if (console_log_fd >= 0)
    close(console_log_fd);
  if (cfg->console.master >= 0) {
    close(cfg->console.master);
    close(cfg->console.slave);
    cfg->console.master = cfg->console.slave = -1;
  }
  if (cfg->console_fwd[1] >= 0) {
    close(cfg->console_fwd[1]);
    cfg->console_fwd[1] = -1;
  }

  /* Free dynamically allocated configuration members before exit */
  ds_config_free(cfg);
  _exit(WIFEXITED(status) ? WEXITSTATUS(status) : 0);
}
