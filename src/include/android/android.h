/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#ifndef DS_ANDROID_ANDROID_H
#define DS_ANDROID_ANDROID_H

/* android.c */
void android_optimizations(int enable);
void android_remount_data_suid(void);
int android_setup_storage(const char *rootfs_path);

/* anland/anland.c */
int ds_anland_daemon_start(struct ds_config *cfg);
void ds_anland_daemon_stop(struct ds_config *cfg);
int ds_setup_anland_socket(struct ds_config *cfg);
void ds_anland_load_sock(struct ds_config *cfg);

/* zygone.c. Zygone's own paths: ZG_DIR "/lock" in its src/session/session.c
 * and its src/include/guest_files.h. */
#define DS_ZYGONE_BIN "/data/local/zygone/bin/zygone"
#define DS_ZYGONE_LOCK "/data/local/zygone/lock"
#define DS_ZYGONE_HOST_DIR "/data/local/zygone/guest"
#define DS_ZYGONE_GUEST_DIR "/run/zygone"
int ds_zygone_installed(void);
int ds_zygone_ready(void);
void ds_zygone_resolve(struct ds_config *cfg);
void ds_zygone_add_bind(struct ds_config *cfg);

/* firmware.c */
void firmware_path_add(const char *fw_path);
void firmware_path_remove(const char *fw_path);

/* helpers.c */
void ds_android_helpers_sync(struct ds_config *cfg);

/* socket.c */
int ds_bind_mount_socket(const char *src, const char *dst, uid_t uid,
                         const char *label);

/* spawn.c */
/* Daemon lifecycle helpers */
typedef void (*ds_child_fn)(int ready_fd, void *user_data);
pid_t ds_daemon_read_pid(const char *filename);
void ds_daemon_write_pid(const char *filename, pid_t pid);
void ds_daemon_remove_pid(const char *filename);
void ds_daemon_stop(pid_t *cached_pid, const char *pidfile,
                    const char *sock_path, const char *tag);

/* Common preamble for a forked long-lived daemon child:
 * ignore terminal-disconnect signals so it outlives the launching session and
 * protect it from the OOM killer.  Must run while still root. */
void ds_daemon_child_preamble(void);
pid_t ds_spawn_daemon(ds_child_fn child_fn, void *user_data,
                      const char *log_file, const char *tag, const char *label);

#endif /* DS_ANDROID_ANDROID_H */
