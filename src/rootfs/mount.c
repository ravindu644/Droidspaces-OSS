/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

#include <linux/mount.h>
#include <linux/openat2.h>

/* Helpers */

/* Check if a path is a mountpoint */
int is_mountpoint(const char *path) {
  struct stat st1, st2;
  if (stat(path, &st1) < 0)
    return 0;

  char parent[PATH_MAX];
  snprintf(parent, sizeof(parent), "%.4092s/..", path);
  if (stat(parent, &st2) < 0)
    return 0;

  return st1.st_dev != st2.st_dev;
}

/* Generic mount wrappers */

int domount(const char *src, const char *tgt, const char *fstype,
            unsigned long flags, const char *data) {
  if (mount(src, tgt, fstype, flags, data) < 0) {
    /* Don't log if it's already mounted (EBUSY) */
    if (errno != EBUSY) {
      ds_error("Failed to mount %s on %s (%s): %s", src ? src : "none", tgt,
               fstype ? fstype : "none", strerror(errno));
      return -1;
    }
  }
  return 0;
}

/* Creates the target of a bind if it is not there yet, the kind the source is,
 * and opens it O_PATH | O_NOFOLLOW. Mounting onto that descriptor pins the
 * exact inode checked here, so the classic lstat()->mount() swap race (target
 * replaced by a symlink in between) cannot redirect the bind outside the
 * rootfs, and a symlink at the final component is refused. O_EXCL for the
 * file case so a symlink planted there (e.g. by a malicious rootfs) is never
 * followed or silently reused. (A symlink in an intermediate component is
 * still resolved at open() time; fully closing that needs
 * openat2(RESOLVE_NO_SYMLINKS), which is unavailable on the older kernels
 * Droidspaces supports. Custom binds get an additional is_subpath()
 * post-check in setup_custom_binds().) */
static int open_bind_target(const struct stat *st_src, const char *tgt) {
  struct stat st_tgt;
  if (lstat(tgt, &st_tgt) < 0) {
    if (S_ISDIR(st_src->st_mode)) {
      if (mkdir(tgt, st_src->st_mode & 07777) < 0 && errno != EEXIST)
        return -1;
      if (chown(tgt, st_src->st_uid, st_src->st_gid) < 0) {
        /* ignore chown failure, not critical for bind mount setup */
      }
    } else {
      int tf =
          open(tgt, O_WRONLY | O_CREAT | O_EXCL | O_NOFOLLOW | O_CLOEXEC, 0644);
      if (tf < 0 && errno != EEXIST)
        return -1;
      if (tf >= 0)
        close(tf);
    }
  } else if (S_ISLNK(st_tgt.st_mode)) {
    ds_error("Security Violation: Bind target %s is a symlink!", tgt);
    errno = ELOOP;
    return -1;
  }
  return open(tgt, O_PATH | O_NOFOLLOW | O_CLOEXEC);
}

int bind_mount(const char *src, const char *tgt) {
  int src_fd = open(src, O_PATH | O_NOFOLLOW | O_CLOEXEC);
  if (src_fd < 0) {
    /* If it failed because of ELOOP, it's a symlink we should reject anyway */
    return -1;
  }

  struct stat st_src;
  if (fstat(src_fd, &st_src) < 0) {
    close(src_fd);
    return -1;
  }

  /* Reject symlinks explicitly */
  if (S_ISLNK(st_src.st_mode)) {
    close(src_fd);
    errno = ELOOP;
    return -1;
  }

  int tgt_fd = open_bind_target(&st_src, tgt);
  if (tgt_fd < 0) {
    int e = errno;
    close(src_fd);
    errno = e;
    return -1;
  }

  char src_proc[64], tgt_proc[64];
  snprintf(src_proc, sizeof(src_proc), "/proc/self/fd/%d", src_fd);
  snprintf(tgt_proc, sizeof(tgt_proc), "/proc/self/fd/%d", tgt_fd);

  int res = domount(src_proc, tgt_proc, NULL, MS_BIND | MS_REC, NULL);
  close(src_fd);
  close(tgt_fd);
  return res;
}

/* A mount as /proc/self/mountinfo has it */
struct tree_mount {
  int id, parent;
  unsigned long flags;
  char *at;
};

static int is_below(const char *path, const char *top) {
  size_t n = strlen(top);
  return strncmp(path, top, n) == 0 && (path[n] == '\0' || path[n] == '/');
}

/* Every mount there is, in *list. Returns how many, -1 on error. */
static int read_mounts(struct tree_mount **list) {
  static const struct {
    const char *name;
    unsigned long flag;
  } keep[] = {{"nosuid", MS_NOSUID},
              {"nodev", MS_NODEV},
              {"noexec", MS_NOEXEC},
              {"noatime", MS_NOATIME},
              {"nodiratime", MS_NODIRATIME},
              {"nosymfollow", 256 /* MS_NOSYMFOLLOW, 5.10 */}};
  FILE *f = fopen("/proc/self/mountinfo", "re");
  if (!f)
    return -1;
  char *line = NULL, *save;
  size_t cap = 0;
  int n = 0, err = 0;
  *list = NULL;
  errno = 0;
  while (getline(&line, &cap, f) > 0) {
    /* id parent major:minor root mount_point options */
    char *field[6] = {0};
    char *tok = strtok_r(line, " ", &save);
    for (int i = 0; tok && i < 6; i++, tok = strtok_r(NULL, " ", &save))
      field[i] = tok;
    if (!field[5])
      continue;
    /* A space, tab, newline or backslash in the path is there as \ooo */
    char *w = field[4];
    for (char *p = field[4]; *p; w++) {
      if (p[0] == '\\' && p[1] && p[2] && p[3]) {
        *w = (char)((p[1] - '0') << 6 | (p[2] - '0') << 3 | (p[3] - '0'));
        p += 4;
      } else {
        *w = *p++;
      }
    }
    *w = '\0';
    struct tree_mount *more = realloc(*list, (size_t)(n + 1) * sizeof(*more));
    if (!more) {
      err = ENOMEM;
      break;
    }
    *list = more;
    struct tree_mount *m = &more[n];
    *m = (struct tree_mount){
        .id = atoi(field[0]), .parent = atoi(field[1]), .at = strdup(field[4])};
    if (!m->at) {
      err = ENOMEM;
      break;
    }
    n++;
    for (char *o = strtok_r(field[5], ",", &save); o;
         o = strtok_r(NULL, ",", &save))
      for (size_t i = 0; i < sizeof(keep) / sizeof(keep[0]); i++)
        if (strcmp(o, keep[i].name) == 0)
          m->flags |= keep[i].flag;
    errno = 0;
  }
  if (!err && !feof(f))
    err = errno ? errno : EIO;
  free(line);
  fclose(f);
  if (err) {
    while (n > 0)
      free((*list)[--n].at);
    free(*list);
    errno = err;
    return -1;
  }
  return n;
}

/* The mount a path leads to: down from /, and at every step onto the last one
 * mounted there. -1 when the table has no /. */
static int mount_at(const struct tree_mount *l, int n, const char *path) {
  int cur = -1;
  for (int i = 0; cur < 0 && i < n; i++) {
    int has_parent = 0;
    for (int j = 0; !has_parent && j < n; j++)
      has_parent = j != i && l[j].id == l[i].parent;
    if (!has_parent && strcmp(l[i].at, "/") == 0)
      cur = i;
  }
  for (size_t len = 1; cur >= 0; len++) {
    /* path up to here is whole components */
    if (len == 1 || path[len] == '/' || path[len] == '\0')
      for (int i = 0; i < n; i++)
        if (i != cur && l[i].parent == l[cur].id &&
            strncmp(l[i].at, path, len) == 0 && l[i].at[len] == '\0') {
          cur = i;
          i = -1; /* another may sit on top of this one */
        }
    if (path[len] == '\0' || path[1] == '\0')
      break;
  }
  return cur;
}

/* Makes a bind read-only with every mount that came along below it, and keeps
 * the other flags they have. On failure some may still be writable: the
 * caller takes the bind away. */
int bind_make_readonly(const char *path) {
  struct mount_attr attr = {.attr_set = MOUNT_ATTR_RDONLY};
  if (syscall(__NR_mount_setattr, AT_FDCWD, path,
              AT_RECURSIVE | AT_SYMLINK_NOFOLLOW, &attr, sizeof(attr)) == 0)
    return 0;

  /* Before 5.12 one by one */
  char root[PATH_MAX];
  struct tree_mount *l;
  int n, r = 0, done = 0;
  if (!realpath(path, root) || (n = read_mounts(&l)) < 0)
    return -1;
  for (int i = 0; r == 0 && i < n; i++) {
    /* One with another mount over it has no path that leads to it: what was
     * mounted here before the bind, or an automount's trigger under its
     * disk. Nobody writes through it while it is covered. */
    if (!is_below(l[i].at, root) || mount_at(l, n, l[i].at) != i)
      continue;
    /* The remount sets all the flags, so the ones it has go in again */
    r = mount(NULL, l[i].at, NULL,
              MS_REMOUNT | MS_BIND | MS_RDONLY | l[i].flags, NULL);
    done++;
  }
  if (r == 0 && done == 0) {
    errno = EINVAL; /* not even the bind itself was there */
    r = -1;
  }
  int e = errno;
  for (int i = 0; i < n; i++)
    free(l[i].at);
  free(l);
  errno = e;
  return r;
}

/* A user namespace whose only use is to carry an idmapped mount's map, the
 * same line for uids and gids: nothing ever runs in it. A child makes it and
 * waits while its maps are written and a descriptor to it is taken, the way
 * systemd's userns_acquire() does. */
static int userns_with_map(const char *map) {
  int ready[2], done[2];
  if (pipe2(ready, O_CLOEXEC) < 0)
    return -1;
  if (pipe2(done, O_CLOEXEC) < 0) {
    close(ready[0]);
    close(ready[1]);
    return -1;
  }
  pid_t pid = fork();
  if (pid < 0) {
    close(ready[0]);
    close(ready[1]);
    close(done[0]);
    close(done[1]);
    return -1;
  }
  if (pid == 0) {
    /* 0, or why unshare refused (max_user_namespaces, for one) */
    int err = unshare(CLONE_NEWUSER) == 0 ? 0 : errno;
    char c;
    close(ready[0]);
    close(done[1]);
    if (write(ready[1], &err, sizeof(err)) != sizeof(err))
      _exit(1);
    /* Held here until the parent has the namespace: its close ends this */
    if (read(done[0], &c, 1) < 0)
      _exit(1);
    _exit(0);
  }
  close(ready[1]);
  close(done[0]);

  int fd = -1, err = EPROTO;
  char path[64];
  ssize_t got = read(ready[0], &err, sizeof(err));
  if (got < 0)
    err = errno;
  else if (got != sizeof(err))
    err = EPROTO; /* the child died before it could say */
  if (err == 0) {
    /* Project ids as the host has them. They are not idmapped, but f2fs
     * from its idmap support (2022) until 64b4cdf22f3b ("f2fs: project ids
     * aren't idmapped", 6.3) takes a new inode's from the mount's user
     * namespace, and with none mapped every create there fails with
     * EINVAL: Android's 5.15 kernels carry exactly that. An identity map
     * gives what upstream does now, and project ids only drive quotas. */
    static const char *const files[] = {"setgroups", "uid_map", "gid_map",
                                        "projid_map"};
    int ok = 1;
    for (int i = 0; ok && i < 4; i++) {
      snprintf(path, sizeof(path), "/proc/%d/%s", (int)pid, files[i]);
      ok = write_file(path, i == 0   ? "deny"
                            : i == 3 ? "0 0 4294967295\n"
                                     : map) == 0;
    }
    snprintf(path, sizeof(path), "/proc/%d/ns/user", (int)pid);
    if (ok)
      fd = open(path, O_RDONLY | O_CLOEXEC);
    err = errno;
  }
  close(ready[0]);
  close(done[1]);
  waitpid(pid, NULL, 0);
  if (fd < 0)
    errno = err;
  return fd;
}

/* Turns a detached clone into an idmapped one: host id from is to on the
 * outside, uids and gids alike, and no other id is mapped. nosuid and nodev
 * always, read-only when asked. */
static int set_idmap(int tree, uid_t from, uid_t to, int ro) {
  char map[64];
  snprintf(map, sizeof(map), "%u %u 1\n", (unsigned)from, (unsigned)to);
  int ns = userns_with_map(map);
  if (ns < 0)
    return -1;
  struct mount_attr attr = {
      .attr_set = MOUNT_ATTR_IDMAP | MOUNT_ATTR_NOSUID | MOUNT_ATTR_NODEV |
                  (ro ? MOUNT_ATTR_RDONLY : 0),
      .userns_fd = (unsigned)ns,
  };
  int r = (int)syscall(__NR_mount_setattr, tree, "", AT_EMPTY_PATH, &attr,
                       sizeof(attr));
  int e = errno;
  close(ns);
  errno = e;
  return r;
}

/* The source as a detached clone, reached without following any symlink:
 * the owner of what it reaches is the one who gets mapped, so a link swapped
 * in anywhere along the path, by whoever can write a directory above it,
 * must not pick a different owner. openat2() is older than idmapped mounts,
 * so a kernel without it cannot do the rest either. */
static int open_clone(const char *src) {
  struct open_how how = {.flags = O_PATH | O_CLOEXEC,
                         .resolve = RESOLVE_NO_SYMLINKS};
  int fd = (int)syscall(__NR_openat2, AT_FDCWD, src, &how, sizeof(how));
  if (fd < 0)
    return -1;
  int tree = (int)syscall(__NR_open_tree, fd, "",
                          AT_EMPTY_PATH | OPEN_TREE_CLONE | OPEN_TREE_CLOEXEC);
  int e = errno;
  close(fd);
  errno = e;
  return tree;
}

/* systemd-nspawn's --bind=...:rootidmap: the source's owner on the host is
 * container uid inside_uid (DS_IDMAP_BASE + inside_uid outside), nobody else
 * is mapped. Not recursive, as nspawn's idmap remount: a mount inside the
 * source does not come along. A source owned by the host's root is refused,
 * or the container's root would write as it. */
int bind_mount_owner_mapped(const char *src, const char *tgt,
                            unsigned inside_uid, int ro) {
  int tree = open_clone(src);
  if (tree < 0)
    return -1;

  struct stat st;
  int tgt_fd = -1, r = -1;
  if (fstat(tree, &st) < 0)
    goto out;
  if (st.st_uid == 0) {
    ds_warn("%s belongs to the host's root, so it is not mapped to an owner "
            "inside",
            src);
    errno = EPERM;
    goto out;
  }
  if (set_idmap(tree, st.st_uid, DS_IDMAP_BASE + inside_uid, ro) < 0)
    goto out;
  tgt_fd = open_bind_target(&st, tgt);
  if (tgt_fd >= 0)
    r = (int)syscall(__NR_move_mount, tree, "", tgt_fd, "",
                     MOVE_MOUNT_F_EMPTY_PATH | MOVE_MOUNT_T_EMPTY_PATH);
out:;
  int e = errno;
  if (tgt_fd >= 0)
    close(tgt_fd);
  close(tree);
  errno = e;
  return r;
}

/* Whether this kernel can make the mount above, asked by making one: a clone
 * of the workspace directory, idmapped and dropped while still detached, so
 * nothing is ever mounted. Binds come from there most often (/data on
 * Android), so its filesystem's answer is the one that matters; a source on
 * another filesystem may still say no at start. */
int ds_kernel_has_idmapped_binds(void) {
  int tree = open_clone(get_workspace_dir());
  if (tree < 0)
    return 0;
  int ok = set_idmap(tree, 0, DS_IDMAP_BASE, 0) == 0;
  close(tree);
  return ok;
}
