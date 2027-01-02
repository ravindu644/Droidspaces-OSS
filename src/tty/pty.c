/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <sys/fsuid.h>

/* PTY Allocation */

static int parse_id(const char *val, uint32_t *out) {
  if (!val || !isdigit((unsigned char)val[0]))
    return -1;
  errno = 0;
  char *end = NULL;
  unsigned long long n = strtoull(val, &end, 10);
  if (errno != 0 || !end || *end != '\0' || n >= (unsigned long long)UINT32_MAX)
    return -1;
  *out = (uint32_t)n;
  return 0;
}

static int first_tty_owner(uid_t *uid, gid_t *gid) {
  static const int fds[3] = {STDIN_FILENO, STDOUT_FILENO, STDERR_FILENO};
  for (int i = 0; i < 3; i++) {
    struct stat st;
    if (isatty(fds[i]) && fstat(fds[i], &st) == 0 && st.st_uid != (uid_t)-1 &&
        st.st_gid != (gid_t)-1) {
      *uid = st.st_uid;
      *gid = st.st_gid;
      return 0;
    }
  }
  return -1;
}

/* Resolve the caller's UID/GID for host /dev/ptmx opens, where devpts stamps
 * the slave inode from fsuid/fsgid at master open time. Prefer SUDO_UID; on
 * Android, su may leave SUDO_UID unset while providing SUDO_GID (where the
 * app or shell UID matches its GID), so fall back to SUDO_GID before the
 * first stdio TTY's owner. Returns 1 when resolved, 0 to keep current IDs. */
int ds_pty_resolve_owner(struct ds_pty_owner *out) {
  if (!out || geteuid() != 0)
    return 0;

  uint32_t sudo_uid = 0, sudo_gid = 0;
  int has_sudo_uid = parse_id(getenv("SUDO_UID"), &sudo_uid) == 0;
  int has_sudo_gid = parse_id(getenv("SUDO_GID"), &sudo_gid) == 0;

  uid_t tty_uid = 0;
  gid_t tty_gid = 0;
  int has_tty = first_tty_owner(&tty_uid, &tty_gid) == 0;

  if (has_sudo_uid) {
    out->uid = (uid_t)sudo_uid;
    out->gid = has_sudo_gid ? (gid_t)sudo_gid : (has_tty ? tty_gid : getegid());
  } else if (is_android() && has_sudo_gid) {
    out->uid = (uid_t)sudo_gid;
    out->gid = (gid_t)sudo_gid;
  } else if (has_tty) {
    out->uid = tty_uid;
    out->gid = tty_gid;
  } else {
    return 0;
  }
  return 1;
}

/* Check all stdio fds so a redirected stdin does not hide the TTY size. */
int ds_tty_winsize(struct winsize *ws) {
  if (!ws)
    return -1;
  static const int fds[3] = {STDIN_FILENO, STDOUT_FILENO, STDERR_FILENO};
  for (int i = 0; i < 3; i++) {
    struct winsize cur;
    if (ioctl(fds[i], TIOCGWINSZ, &cur) == 0 && cur.ws_row > 0 &&
        cur.ws_col > 0) {
      *ws = cur;
      return 0;
    }
  }
  return -1;
}

static int open_ptmx_as(const char *ptmx, const struct ds_pty_owner *owner) {
  if (!owner)
    return open(ptmx, O_RDWR | O_NOCTTY | O_CLOEXEC);
  if (owner->uid == (uid_t)-1 || owner->gid == (gid_t)-1) {
    errno = EINVAL;
    return -1;
  }

  /* devpts assigns the slave owner during open() from fsuid and fsgid. Both
   * setters return the previous ID even on failure, so verify with the -1
   * query before opening and never allocate under a partial identity. */
  gid_t prev_gid = (gid_t)setfsgid(owner->gid);
  uid_t prev_uid = (uid_t)setfsuid(owner->uid);
  int fd = -1;
  int saved_errno = EPERM;

  if ((uid_t)setfsuid((uid_t)-1) == owner->uid &&
      (gid_t)setfsgid((gid_t)-1) == owner->gid) {
    fd = open(ptmx, O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (fd < 0)
      saved_errno = errno;
  }

  (void)setfsuid(prev_uid);
  (void)setfsgid(prev_gid);
  /* Never continue privileged work if restoring fsuid/fsgid failed. */
  if ((uid_t)setfsuid((uid_t)-1) != prev_uid ||
      (gid_t)setfsgid((gid_t)-1) != prev_gid)
    abort();

  if (fd < 0)
    errno = saved_errno;
  return fd;
}

/* Open master + slave from the ptmx node given. "/dev/ptmx" on the host and
 * as fallback when newinstance devpts is unavailable; "/dev/pts/ptmx" inside
 * a container, which is the newinstance node whatever setup_devpts had to
 * fall back to for /dev/ptmx itself. When owner is given, switch fsuid/fsgid
 * only around open(ptmx) so devpts stamps the slave inode with the caller's
 * owner. TIOCGPTPEER (4.13+) opens slave directly from master fd.
 * Falls back to TIOCGPTN + path open for kernel 3.x. */
int ds_openpty(const char *ptmx, int *master, int *slave, char *name,
               const struct ds_pty_owner *owner) {
  int m = open_ptmx_as(ptmx, owner);
  if (m < 0)
    return -1;

  /* best-effort: vendor 4.9 kernels may return EINVAL/EIO on newinstance
   * devpts mounts; kernel auto-unlocks if needed */
  int unlock = 0;
  (void)ioctl(m, TIOCSPTLCK, &unlock);

  /* try kernel 4.13+ path-free method first */
  int s = ioctl(m, TIOCGPTPEER, O_RDWR | O_NOCTTY | O_CLOEXEC);
  if (s >= 0) {
    if (name) {
      unsigned int ptyno;
      if (ioctl(m, TIOCGPTN, &ptyno) == 0) {
        snprintf(name, PATH_MAX, "/dev/pts/%u", ptyno);
      }
    }
  } else {
    /* fallback: build /dev/pts/N path */
    unsigned int ptyno;
    if (ioctl(m, TIOCGPTN, &ptyno) < 0)
      goto err;
    char pts_path[PATH_MAX];
    snprintf(pts_path, PATH_MAX, "/dev/pts/%u", ptyno);
    if (name)
      snprintf(name, PATH_MAX, "%s", pts_path);
    s = open(pts_path, O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (s < 0)
      goto err;
  }

  *master = m;
  *slave = s;
  return 0;
err:
  close(m);
  return -1;
}

int ds_terminal_create(struct ds_tty_info *tty,
                       const struct ds_pty_owner *fallback_owner) {
  int host_pty = 0;
  if (ds_openpty("/dev/pts/ptmx", &tty->master, &tty->slave, tty->name, NULL) <
      0) {
    if (ds_openpty("/dev/ptmx", &tty->master, &tty->slave, tty->name,
                   fallback_owner) < 0) {
      ds_error("openpty failed: %s", strerror(errno));
      return -1;
    }
    host_pty = 1;
  }

  /* Private container devpts gets root:tty; a fallback to host /dev/ptmx
   * keeps the caller ownership devpts assigned when the master opened. */
  if (!host_pty && fchown(tty->slave, 0, DS_DEFAULT_TTY_GID) < 0) {
    /* best-effort, ignore */
  }
  fchmod(tty->slave, 0620);

  return 0;
}

int ds_terminal_set_stdfds(int fd) {
  if (dup2(fd, STDIN_FILENO) < 0)
    return -1;
  if (dup2(fd, STDOUT_FILENO) < 0)
    return -1;
  if (dup2(fd, STDERR_FILENO) < 0)
    return -1;
  return 0;
}

int ds_terminal_make_controlling(int fd) {
  /* Drop existing controlling terminal and session */
  setsid();

  /* Make fd the new controlling terminal */
  if (ioctl(fd, TIOCSCTTY, (char *)NULL) < 0) {
    ds_error("TIOCSCTTY failed: %s", strerror(errno));
    return -1;
  }

  return 0;
}

/* Termios / TIOS */

int ds_setup_tios(int fd, struct termios *old) {
  struct termios new_tios;

  if (!isatty(fd))
    return -1;

  if (tcgetattr(fd, old) < 0)
    return -1;

  /* Ignore signals during transition */
  signal(SIGTTIN, SIG_IGN);
  signal(SIGTTOU, SIG_IGN);

  new_tios = *old;

  /* Raw mode as LXC and SSH set it: cfmakeraw, which also forces 8N1 and
   * drops break handling (both moot on a pty), plus the flow-control and
   * job-control bits it leaves alone. OPOST goes with it: with ONLCR active
   * on the host PTY the line discipline would turn \n into \r\n and corrupt
   * TUI escape sequences from tmux, vim, etc. The container shell sets its
   * own ONLCR on the inner slave, so the translation happens exactly once. */
  cfmakeraw(&new_tios);
  new_tios.c_iflag |= IGNPAR;
  new_tios.c_iflag &= (tcflag_t) ~(IXANY | IXOFF);
#ifdef IUCLC
  new_tios.c_iflag &= (tcflag_t)~IUCLC;
#endif
  new_tios.c_lflag &= (tcflag_t) ~(TOSTOP | ECHOE | ECHOK);

  if (tcsetattr(fd, TCSAFLUSH, &new_tios) < 0)
    return -1;

  return 0;
}
