/*
 * Droidspaces v7 - Resource Visibility Virtualization
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

#include "internal.h"

/* Narrow init to the CPUs the container sees. Everything it forks inherits
 * this, so nproc and anything else asking sched_getaffinity() agree with the
 * CPU count in the faked /proc and /sys. A pin alone is already the cgroup's
 * own mask; this only narrows it further under a CPU limit. */
void ds_virtualize_affinity(struct ds_config *cfg) {
  cpu_set_t set;
  if (cfg->cpu_quota <= 0)
    return;
  container_cpu_set(cfg, &set);
  if (sched_setaffinity(0, sizeof(set), &set) < 0)
    ds_warn("[VIRT] cannot narrow to the CPUs shown, nproc sees more: %s",
            strerror(errno));
}

/* A session entering a running container takes the CPU set its init has.
 * The limited set is applied to init at boot and inherited by everything it
 * forks, but an enter or run session is forked on the host and only joins the
 * namespaces, so without this it would see, and run on, every host CPU while
 * the rest of the container sees one. Call before setns(): init_pid is a host
 * PID. */
/* Qualcomm kernels with core_ctl drop isolated CPUs from sched_getaffinity(),
 * and which CPUs are isolated changes by the second. Copying that pins a
 * session to whichever of init's CPUs happened to be awake, or leaves it on
 * every host CPU when none were. Cpus_allowed_list is the mask init was given.
 */
int ds_task_cpus_allowed(pid_t pid, cpu_set_t *mask) {
  char path[64], line[1024];
  snprintf(path, sizeof(path), DS_PROC_STATUS_FMT, (int)pid);
  FILE *f = fopen(path, "re");
  if (!f)
    return -1;

  int found = 0;
  while (!found && fgets(line, sizeof(line), f)) {
    if (strncmp(line, "Cpus_allowed_list:", 18) != 0)
      continue;
    found = 1;
    ds_parse_cpu_list(line + 18, mask);
  }
  fclose(f);
  return (found && CPU_COUNT(mask) > 0) ? 0 : -1;
}

/* The online CPUs, which /proc/stat counts. Not sysconf(): musl answers
 * _SC_NPROCESSORS_ONLN with the caller's own affinity. A task's mask keeps
 * offline cores unless a v1 cpuset dropped them (nosmt leaves possible 0-15
 * with 0-7 online), so it is cut to these. How many, -1 if unreadable. */
int ds_cpus_online(cpu_set_t *up) {
  char buf[256];
  CPU_ZERO(up);
  if (read_file("/sys/devices/system/cpu/online", buf, sizeof(buf)) < 0)
    return -1;
  ds_parse_cpu_list(buf, up);
  return CPU_COUNT(up) ? CPU_COUNT(up) : -1;
}

void ds_virtualize_join(pid_t init_pid) {
  cpu_set_t mask;
  CPU_ZERO(&mask);
  if (ds_task_cpus_allowed(init_pid, &mask) < 0 &&
      sched_getaffinity(init_pid, sizeof(mask), &mask) < 0)
    return;
  if (sched_setaffinity(0, sizeof(mask), &mask) < 0) {
  }
}
