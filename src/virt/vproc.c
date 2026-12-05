/*
 * Droidspaces v7 - Resource Visibility Virtualization
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

#include "internal.h"

#define VPROC_PATH "/run/droidspaces/vproc"
#define ARRAY_SIZE(x) (sizeof(x) / sizeof((x)[0]))

/* Internal helpers */

/* In-place overwrite: preserves the bind-mount inode (rename(2) breaks it).
 * Hardened with O_NOFOLLOW and filesystem type checks to prevent attacks. */
static int write_inplace(int dir, const char *name, const char *buf,
                         size_t len) {
  /* O_NONBLOCK: a FIFO planted here would block the monitor in open() */
  int fd = openat(dir, name, O_WRONLY | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK);
  if (fd < 0)
    return -1;

  /* Security check: must be a regular file */
  struct stat st;
  if (fstat(fd, &st) < 0 || !S_ISREG(st.st_mode)) {
    close(fd);
    return -1;
  }

  /* Security check: must be on tmpfs (the container's /run/droidspaces/vproc)
   */
  struct statfs sfs;
  if (fstatfs(fd, &sfs) < 0 || sfs.f_type != TMPFS_MAGIC) {
    close(fd);
    return -1;
  }

  ssize_t w = write_all(fd, buf, len);
  if (w == (ssize_t)len) {
    /* Ignore ftruncate failure as we already wrote the data;
     * it might fail if the file is already the correct size. */
    if (ftruncate(fd, (off_t)len) < 0) {
      /* ignore */
    }
  }
  close(fd);
  return (w == (ssize_t)len) ? 0 : -1;
}

/* Public API */

unsigned long ds_get_pid_ns_inode(pid_t pid) {
  char path[64];
  struct stat st;
  snprintf(path, sizeof(path), "/proc/%d/ns/pid", (int)pid);
  return (stat(path, &st) == 0) ? (unsigned long)st.st_ino : 0UL;
}

/* Write content to a tmpfs file, then bind-mount it over the real proc entry.
 * Called from inside the container (after pivot_root, before exec). */
static void bind_vfile(const char *vpath, const char *target,
                       const char *content) {
  if (write_file(vpath, content) < 0)
    return;
  /* Ensure the target exists as a regular file for bind_mount.  O_NOFOLLOW so a
   * symlink planted at the final component is not followed (bind_mount also
   * rejects a symlinked target as defense-in-depth). */
  if (access(target, F_OK) != 0) {
    int fd = open(target, O_WRONLY | O_CREAT | O_NOFOLLOW | O_CLOEXEC, 0444);
    if (fd >= 0)
      close(fd);
  }
  if (bind_mount(vpath, target) < 0)
    ds_warn("[VIRT] bind_mount %s -> %s failed (continuing)", vpath, target);
}

enum { V_MEM = 1, V_CPU = 2, V_SWAPCAP = 4, V_LIVE = 8 };

/* The proc views, each wanted only under the limit it reflects. V_LIVE ones
 * are rewritten by the monitor every 500 ms; cpuinfo and swaps do not change
 * after boot. */
static const struct {
  const char *name;
  char *(*gen)(struct ds_config *, size_t *);
  int flags;
} vproc_files[] = {
    {"meminfo", gen_meminfo, V_MEM | V_LIVE},
    {"cpuinfo", gen_cpuinfo, V_CPU},
    {"stat", gen_stat, V_CPU | V_LIVE},
    {"uptime", gen_uptime, V_LIVE},
    {"loadavg", gen_loadavg, V_LIVE},
    {"swaps", gen_swaps, V_MEM | V_SWAPCAP},
};

/* A CPU limit or a pin changes which CPUs the container sees */
static int cpu_view(const struct ds_config *cfg) {
  return cfg->cpu_quota > 0 || cfg->cpuset_cpus[0];
}

static int vproc_wanted(const struct ds_config *cfg, int flags) {
  return !((flags & V_MEM) && cfg->memory_limit <= 0) &&
         !((flags & V_CPU) && !cpu_view(cfg)) &&
         !((flags & V_SWAPCAP) && cfg->swap_uncapped);
}

int ds_virtualize_init(struct ds_config *cfg) {
  int has_mem = (cfg->memory_limit > 0);
  int has_cpu = cpu_view(cfg);

  /* Apply CPU affinity masking so syscall-based tools (nproc) are fooled */
  ds_virtualize_affinity(cfg);

  /* Create tmpfs backing store inside container */
  if (mkdir_p(VPROC_PATH, 0755) < 0) {
    ds_warn("[VIRT] mkdir_p %s: %s", VPROC_PATH, strerror(errno));
    return -1;
  }
  if (domount("none", VPROC_PATH, "tmpfs", MS_NOSUID | MS_NODEV,
              "mode=755,size=1M") < 0) {
    ds_warn("[VIRT] tmpfs mount failed: %s", strerror(errno));
    return -1;
  }

  for (size_t i = 0; i < ARRAY_SIZE(vproc_files); i++) {
    if (!vproc_wanted(cfg, vproc_files[i].flags))
      continue;
    size_t len = 0;
    char *buf = vproc_files[i].gen(cfg, &len);
    if (!buf)
      continue;

    char vpath[PATH_MAX], target[PATH_MAX];
    snprintf(vpath, sizeof(vpath), VPROC_PATH "/%s", vproc_files[i].name);
    snprintf(target, sizeof(target), "/proc/%s", vproc_files[i].name);
    bind_vfile(vpath, target, buf);
    free(buf);
  }

  /* CPU sysfs for nproc/htop (only when cpu-limited or pinned) */
  if (has_cpu) {
    char sysfs_base[PATH_MAX];
    snprintf(sysfs_base, sizeof(sysfs_base), VPROC_PATH "/cpu_sysfs");
    if (mkdir_p(sysfs_base, 0755) == 0) {
      /* 1. Populate the virtual /sys/devices/system/cpu with masked cpuX dirs.
       * The k-th CPU the container sees is the real one bound in as cpuk,
       * so cpufreq, topology and the rest describe the core it runs on. */
      cpu_set_t set;
      container_cpu_set(cfg, &set);
      for (int i = 0, k = 0; i < CPU_SETSIZE; i++) {
        if (!CPU_ISSET(i, &set))
          continue;
        char vcpu[PATH_MAX + 32], realcpu[PATH_MAX];
        snprintf(vcpu, sizeof(vcpu), "%s/cpu%d", sysfs_base, k++);
        snprintf(realcpu, sizeof(realcpu), "/sys/devices/system/cpu/cpu%d", i);
        if (access(realcpu, F_OK) == 0) {
          if (mkdir(vcpu, 0755) == 0) {
            if (bind_mount(realcpu, vcpu) < 0)
              ds_warn("[VIRT] bind_mount %s -> %s failed", realcpu, vcpu);
          }
        }

        /* cpuN/cpufreq links to ../cpufreq/policyM, which must sit beside it
         * or the clock reads as missing. Only the policies of the CPUs shown,
         * so fastfetch counts no hidden cluster. It sums each policy's
         * affected_cpus, the whole cluster: ponytail, a pin on part of one
         * counts all of it, fake affected_cpus if that ever matters. Before
         * 4.3 the link is ../cpuM/cpufreq, the policy's owner, which has no
         * folder here unless it is shown under its own number: no clock then
         * for the cores it covers. */
        char link[PATH_MAX + 16], pol[64];
        snprintf(link, sizeof(link), "%s/cpufreq", realcpu);
        ssize_t l = readlink(link, pol, sizeof(pol) - 1);
        pol[l > 0 ? l : 0] = '\0';
        const char *name = strrchr(pol, '/');
        if (name && strncmp(name + 1, "policy", 6) == 0) {
          char vpol[PATH_MAX + 96], rpol[PATH_MAX];
          snprintf(vpol, sizeof(vpol), "%s/cpufreq", sysfs_base);
          mkdir(vpol, 0755);
          snprintf(vpol, sizeof(vpol), "%s/cpufreq%s", sysfs_base, name);
          snprintf(rpol, sizeof(rpol), "/sys/devices/system/cpu/cpufreq%s",
                   name);
          if (mkdir(vpol, 0755) == 0 && bind_mount(rpol, vpol) < 0)
            ds_warn("[VIRT] bind_mount %s -> %s failed", rpol, vpol);
        }
      }

      /* 2. online lists the CPUs shown, as LXCFS's does. */
      size_t len = 0;
      char *buf = gen_cpu_sysfs(cfg, &len), vpath[PATH_MAX + 288];
      snprintf(vpath, sizeof(vpath), "%s/online", sysfs_base);
      if (buf)
        write_file(vpath, buf);
      free(buf);

      /* Everything else comes through as it is, as LXCFS leaves it:
       * possible and present (libbpf and per-CPU allocators size buffers
       * from possible and index them by sched_getcpu(), which still gives
       * real ids), vulnerabilities for lscpu, cpuidle for powertop, smt. */
      DIR *d = opendir("/sys/devices/system/cpu");
      struct dirent *e;
      while (d && (e = readdir(d))) {
        unsigned id;
        char real[PATH_MAX];
        if (e->d_name[0] == '.' || e->d_type == DT_LNK ||
            strcmp(e->d_name, "online") == 0 ||
            strcmp(e->d_name, "cpufreq") == 0 ||
            sscanf(e->d_name, "cpu%u", &id) == 1)
          continue;
        snprintf(real, sizeof(real), "/sys/devices/system/cpu/%s", e->d_name);
        snprintf(vpath, sizeof(vpath), "%s/%s", sysfs_base, e->d_name);
        if (bind_mount(real, vpath) < 0)
          ds_warn("[VIRT] bind_mount %s -> %s failed", real, vpath);
      }
      if (d)
        closedir(d);

      /* 3. Bind-mount the entire virtual directory over the real one.
       * readdir() on /sys/devices/system/cpu will now only see cpu0...cpu(N-1).
       */
      if (bind_mount(sysfs_base, "/sys/devices/system/cpu") < 0)
        ds_warn("[VIRT] Failed to mask /sys/devices/system/cpu (htop may show "
                "host cores)");
    }
  }

  ds_log("[VIRT] Resource virtualization active (mem=%d cpu=%d uptime=1 "
         "loadavg=1)",
         has_mem, has_cpu);
  return 0;
}

void ds_virtualize_update(struct ds_config *cfg) {
  if (cfg->container_pid <= 0)
    return;

  /* PID-recycling guard: verify container identity before touching its fs */
  if (cfg->ns_inode) {
    unsigned long live = ds_get_pid_ns_inode(cfg->container_pid);
    if (live != cfg->ns_inode) {
      write_monitor_debug_log(cfg->container_name,
                              "[VIRT] update skipped: ns_inode mismatch "
                              "(expected %lu, got %lu) pid=%d",
                              cfg->ns_inode, live, (int)cfg->container_pid);
      return;
    }
  }

  /* No directory yet (still booting) or not one we can reach without a
   * symlink: skip silently, as there is nothing of ours to refresh. */
  int dir =
      ds_open_in_root(cfg->container_pid, VPROC_PATH, O_PATH | O_DIRECTORY);
  if (dir < 0)
    return;

  for (size_t i = 0; i < ARRAY_SIZE(vproc_files); i++) {
    if (!(vproc_files[i].flags & V_LIVE) ||
        !vproc_wanted(cfg, vproc_files[i].flags))
      continue;
    size_t len = 0;
    char *buf = vproc_files[i].gen(cfg, &len);
    if (!buf) {
      write_monitor_debug_log(cfg->container_name,
                              "[VIRT] gen_%s returned NULL",
                              vproc_files[i].name);
      continue;
    }

    /* The directory is there but this file is not: the guest is taking its
     * /run apart on the way down, or this one file never got set up. Nothing
     * to refresh here and nothing to report, any more than for the directory
     * itself above; the other files still get theirs. */
    if (write_inplace(dir, vproc_files[i].name, buf, len) < 0 &&
        errno != ENOENT)
      write_monitor_debug_log(cfg->container_name,
                              "[VIRT] write_inplace failed: %s (%s)",
                              vproc_files[i].name, strerror(errno));
    free(buf);
  }
  close(dir);
}
