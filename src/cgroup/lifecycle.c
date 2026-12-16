/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

#include "internal.h"

/* Build this boot's cgroups from nothing and write the limits into them.
 *
 * The caller is the monitor and it stays outside: only init goes in, with
 * ds_cgroup_join(). These are LXC's rules, and each one closes a hole we had.
 * A supervisor sitting inside the cgroup blocks its removal, a cgroup that
 * outlives a restart is reused with its old limits, and a limit that is no
 * longer configured is never written back to "max". So: nothing of ours
 * inside, nothing reused, limits only ever written to a new cgroup. */
void ds_cgroup_setup(struct ds_config *cfg) {
  ds_cgroup_cleanup_container(cfg->container_name);

  if (cfg->force_cgroupv1 || !ds_cgroup_host_is_v2())
    v1_setup(cfg);

  /* Every container gets a cgroup2 dir when the host has cgroup2, a v1 one
   * too, as LXC places its payload in every hierarchy. A controller can sit
   * on either side whatever the container's own view is: once a cgroup2
   * container has enabled pids below, it can no longer be mounted as v1, and
   * a v1 container with nowhere to stand on cgroup2 would lose its limit.
   * This comes after v1_setup(), which takes the controllers nobody holds
   * yet, so only what cgroup2 still owns is enabled here. A v1 container
   * never mounts cgroup2 and does not see any of this. */
  if (access("/sys/fs/cgroup/cgroup.procs", F_OK) == 0) {
    /* A controller only appears in a child cgroup once the parent's
     * subtree_control enables it, so walk the two levels above ours:
     * /sys/fs/cgroup -> /sys/fs/cgroup/droidspaces */
    char enable[64] = "", buf[256], on[64], dir[PATH_MAX], safe_name[256];
    if (read_file("/sys/fs/cgroup/cgroup.controllers", buf, sizeof(buf)) > 0)
      snprintf(
          enable, sizeof(enable), "%s%s%s%s",
          cfg->memory_limit && ctrl_in_list(buf, "memory") ? "+memory " : "",
          cfg->cpu_quota && ctrl_in_list(buf, "cpu") ? "+cpu " : "",
          cfg->cpuset_cpus[0] && ctrl_in_list(buf, "cpuset") ? "+cpuset " : "",
          cfg->pids_limit && ctrl_in_list(buf, "pids") ? "+pids" : "");

    mkdir("/sys/fs/cgroup/droidspaces", 0755);
    if (enable[0] &&
        write_file("/sys/fs/cgroup/cgroup.subtree_control", enable) < 0)
      ds_warn("[CGROUP] subtree_control (root): %s", strerror(errno));

    /* All that the host has on goes down to the container, as in LXC, limits
     * or not: its systemd or Docker sets limits of its own with it. That is
     * what our parent lists, so this takes nothing from v1. One at a time, so
     * that one the kernel refuses does not cost the others. */
    if (read_file("/sys/fs/cgroup/droidspaces/cgroup.controllers", buf,
                  sizeof(buf)) > 0)
      for (char *sv = NULL, *c = strtok_r(buf, " \n", &sv); c;
           c = strtok_r(NULL, " \n", &sv)) {
        snprintf(on, sizeof(on), "+%s", c);
        if (write_file("/sys/fs/cgroup/droidspaces/cgroup.subtree_control",
                       on) < 0)
          ds_log("[CGROUP] subtree_control %s: %s", on, strerror(errno));
      }

    sanitize_container_name(cfg->container_name, safe_name, sizeof(safe_name));
    snprintf(dir, sizeof(dir), "/sys/fs/cgroup/droidspaces/%s", safe_name);
    mkdir_fresh(dir);

    /* Delegation to an unprivileged container, as LXC's cgfsng_chown does it:
     * its root owns the directory and the files the kernel lists as safe to
     * hand over. The limit files stay ours, so it cannot lift its own limits.
     * A kernel without the list (before 4.15) gets the two that always exist.
     */
    if (cfg->unprivileged) {
      char list[256] = "cgroup.procs\ncgroup.subtree_control\n", file[PATH_MAX];
      read_file("/sys/kernel/cgroup/delegate", list, sizeof(list));
      if (chown(dir, DS_IDMAP_BASE, DS_IDMAP_BASE) < 0)
        ds_warn("[CGROUP] chown %s: %s", dir, strerror(errno));
      for (char *sv = NULL, *f = strtok_r(list, "\n", &sv); f;
           f = strtok_r(NULL, "\n", &sv)) {
        snprintf(file, sizeof(file), "%s/%s", dir, f);
        if (chown(file, DS_IDMAP_BASE, DS_IDMAP_BASE) < 0 && errno != ENOENT)
          ds_warn("[CGROUP] chown %s: %s", file, strerror(errno));
      }
    }
  }

  ds_cgroup_apply_limits(cfg);
}

/* Move 'pid' into the container's cgroup2 dir, or under 'leaf' in there. */
static int v2_join(const char *container_name, const char *leaf, pid_t pid) {
  char safe_name[256], path[PATH_MAX], pid_s[32];
  sanitize_container_name(container_name, safe_name, sizeof(safe_name));
  snprintf(path, sizeof(path), "/sys/fs/cgroup/droidspaces/%s", safe_name);
  if (access(path, F_OK) != 0)
    return 0;

  snprintf(pid_s, sizeof(pid_s), "%d", (int)pid);
  size_t base = strlen(path);
  /* The container can make our leaf refuse a process: controllers turned on
   * for cgroups of its own below it, then the next one takes it, as in LXC's
   * cgroup_attach_leaf(). Or a threaded cgroup beside it, which spoils every
   * leaf, and then its root takes it. The limits are on that one. */
  for (int i = 0; leaf && i < 32; i++) {
    int n = i == 0
                ? snprintf(path + base, sizeof(path) - base, "%s", leaf)
                : snprintf(path + base, sizeof(path) - base, "%s-%d", leaf, i);
    if (mkdir(path, 0755) < 0 && errno != EEXIST)
      break;
    snprintf(path + base + n, sizeof(path) - base - (size_t)n, "/cgroup.procs");
    if (write_file(path, pid_s) == 0)
      return 0;
    if (errno != EBUSY)
      break;
  }
  snprintf(path + base, sizeof(path) - base, "/cgroup.procs");
  return write_file(path, pid_s);
}

/* Move 'pid' into the container's cgroups: every v1 one it has (all of them on
 * a v1 container, the ones holding a limit on a cgroup2 one) and its cgroup2
 * one, also when a v1 one failed. */
static int cgroup_join(const char *container_name, const char *leaf,
                       pid_t pid) {
  int r = v1_each(container_name, V1_JOIN, pid), e = errno;
  if (v2_join(container_name, leaf, pid) < 0)
    return -1;
  errno = e;
  return r;
}

/* The monitor puts init in, which then unshares its cgroup namespace, so both
 * start at the root of the container's cgroups. */
void ds_cgroup_join(const char *container_name, pid_t pid) {
  if (cgroup_join(container_name, NULL, pid) < 0)
    ds_warn("[CGROUP] Could not join the container's cgroup: %s",
            strerror(errno));
}

/* The process that waits for init calls this. With the monitor killed it is
 * what still tells that the container runs, so it must not sit in the
 * monitor's cgroup: that may be a terminal's, and go as a whole. LXC has a
 * monitor cgroup as well. */
void ds_cgroup_join_monitors(void) {
  if (access("/sys/fs/cgroup/cgroup.procs", F_OK) != 0)
    return;
  mkdir("/sys/fs/cgroup/droidspaces.monitor", 0755);
  if (write_file("/sys/fs/cgroup/droidspaces.monitor/cgroup.procs", "0") < 0)
    ds_warn("[CGROUP] droidspaces.monitor: %s", strerror(errno));
}

/* Put the calling process inside the container's cgroups before it setns()es
 * in, the way lxc-attach does. logind inside the container can only move a
 * session into its scope if the process is already under its root, and a
 * session left outside would also run outside the limits.
 *
 * The target is always a cgroup we created for the container, never the one
 * its init sits in now: systemd moves PID 1 into init.scope, and nothing else
 * belongs in there.
 *
 * On cgroup2, systemd enables controllers on the container root, which then
 * cannot hold processes, so every session shares one leaf beside init.scope
 * (LXC's ".lxc"). It goes away with the container's tree at stop. */
int ds_cgroup_attach(const char *container_name) {
  return cgroup_join(container_name, "/ds-enter", getpid());
}

/* Removes the cgroups in dir that nothing is left in, *removed says whether
 * there were any. Returns the first one that would not go, opened, or -1. */
static int rmdir_empty_children(int dir, int *removed) {
  int fd = openat(dir, ".", O_RDONLY | O_DIRECTORY | O_CLOEXEC);
  DIR *d = fd >= 0 ? fdopendir(fd) : NULL;
  if (!d) {
    if (fd >= 0)
      close(fd);
    return -1;
  }
  int left = -1;
  struct dirent *de;
  while (left < 0 && (de = readdir(d))) {
    if (de->d_type != DT_DIR || strcmp(de->d_name, ".") == 0 ||
        strcmp(de->d_name, "..") == 0)
      continue;
    if (unlinkat(dir, de->d_name, AT_REMOVEDIR) == 0)
      *removed = 1;
    else
      left = openat(dir, de->d_name,
                    O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
  }
  closedir(d);
  return left;
}

/* Removes a cgroup subtree, leaves first: a cgroup with another one in it
 * cannot go. The container made what is in there, as deep as it liked, so
 * this walks by descriptor, down into what is in the way and up again: no
 * recursion and no path that could outgrow a buffer.
 *
 * Even after all processes exit, cgroup state is destroyed asynchronously by
 * the kernel: a dying child is invisible to readdir() and still keeps its
 * parent busy. So cgroup.kill first, where there is one (5.14), and for what
 * stays busy a few short waits before giving up. */
void rmdir_cgroup_tree(const char *path) {
  char file[PATH_MAX + 32], buf[256];

  /* SIGKILL to every process in the subtree, then up to 500 ms for them to be
   * gone. v1 has neither file, nothing to wait on there. */
  snprintf(file, sizeof(file), "%s/cgroup.kill", path);
  int kfd = open(file, O_WRONLY | O_CLOEXEC);
  if (kfd >= 0) {
    if (write(kfd, "1", 1) < 0) {
    }
    close(kfd);
  }
  snprintf(file, sizeof(file), "%s/cgroup.events", path);
  for (int i = 0; i < 50; i++) {
    memset(buf, 0, sizeof(buf));
    if (read_file(file, buf, sizeof(buf)) <= 0 || strstr(buf, "populated 0"))
      break;
    usleep(10000);
  }

  int cur = open(path, O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
  for (int depth = 0, busy = 0; cur >= 0;) {
    int removed = 0, next = rmdir_empty_children(cur, &removed);
    if (removed)
      busy = 0;
    if (next >= 0) {
      depth++;
    } else {
      /* Nothing in here, and it would not go either when we came down */
      if (!removed && depth > 0 && busy++ == 10)
        break;
      if (!removed && depth > 0)
        usleep(20000);
      if (depth-- == 0)
        break;
      next = openat(cur, "..", O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    }
    close(cur);
    cur = next;
  }
  if (cur >= 0)
    close(cur);

  for (int i = 0; i < 10 && rmdir(path) < 0 && errno == EBUSY; i++)
    usleep(20000);
}

/* ds_cgroup_cleanup_container
 *
 * Removes the entire /sys/fs/cgroup/droidspaces/<container_name>/ subtree
 * that was created at container start for cgroup namespace isolation.
 *
 * The kernel requires a bottom-up rmdir walk - a cgroup directory can only
 * be removed after all its children are gone.  All container processes are
 * dead by the time cleanup_container_resources() calls this, so every leaf
 * is empty and the walk always succeeds.
 *
 * Safe to call on every stop regardless of whether the directory exists
 * (all rmdir calls are silently ignored on ENOENT). */
void ds_cgroup_cleanup_container(const char *container_name) {
  if (!container_name || !container_name[0])
    return;

  v1_each(container_name, V1_REMOVE, 0);

  char dir[PATH_MAX];
  char safe_name[256];
  sanitize_container_name(container_name, safe_name, sizeof(safe_name));
  snprintf(dir, sizeof(dir), "/sys/fs/cgroup/droidspaces/%s", safe_name);
  if (access(dir, F_OK) == 0)
    rmdir_cgroup_tree(dir);
}
