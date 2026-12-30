/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#ifndef DS_VIRT_VIRT_H
#define DS_VIRT_VIRT_H

/* affinity.c */
void ds_virtualize_join(pid_t init_pid);
/* The CPUs a task may run on, from its Cpus_allowed_list: the pin, or what it
 * inherited. -1 when unreadable or empty. */
int ds_task_cpus_allowed(pid_t pid, cpu_set_t *mask);
int ds_cpus_online(cpu_set_t *up);

/* vproc.c */
/* The LXCFS-style views of /proc and /sys/devices/system/cpu, built in virt/ */

/* Inside the container before init execs: always bind-mounts uptime and
 * loadavg, and the other virtual files the active limits need. */
int ds_virtualize_init(struct ds_config *cfg);

/* From the monitor every 500 ms: rewrites the dynamic files in place so the
 * bind-mounted inodes survive. */
void ds_virtualize_update(struct ds_config *cfg);
unsigned long ds_get_pid_ns_inode(pid_t pid);

#endif /* DS_VIRT_VIRT_H */
