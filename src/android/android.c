/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#define _GNU_SOURCE
#include "droidspaces.h"
#include <sys/file.h>

/* Android optimizations */

#define PHANTOM_UNLIMITED "2147483647"

/* What the host had before the first container changed it, so the last stop
 * puts that back and not a guess. The defaults are what the stop used to
 * write blindly. */
struct android_prev {
  char boot_id[64];
  int light, deep;  /* Doze modes that were on */
  int sync_off;     /* DeviceConfig sync was disabled already */
  char phantom[32]; /* max_phantom_processes, "null" when it was unset */
};

enum {
  PREV_FRESH, /* empty: no build that saves has finished a stop here */
  PREV_CLEAN, /* the last stop restored everything */
  PREV_SAVED,
};

/* The file is its own lock: a start and a stop that meet would otherwise save
 * the values the other one just wrote. It is rewritten, never deleted, or a
 * waiter would lock a file that is no longer there. */
static int prev_open(void) {
  char path[PATH_MAX];
  snprintf(path, sizeof(path), "%s/android_prev", get_workspace_dir());
  int fd = open(path, O_CREAT | O_RDWR | O_CLOEXEC, 0600);
  if (fd >= 0 && ds_flock_wait(fd) == 0)
    return fd;
  ds_warn("Could not lock %s: %s", path, strerror(errno));
  if (fd >= 0)
    close(fd);
  return -1;
}

static int prev_load(int fd, struct android_prev *p) {
  char buf[160] = "";
  *p = (struct android_prev){.light = 1, .deep = 1, .phantom = "null"};
  /* Nothing in it: the defaults, which is all the stop ever knew before */
  if (pread(fd, buf, sizeof(buf) - 1, 0) <= 0)
    return PREV_FRESH;
  struct android_prev saved;
  if (sscanf(buf, "%63s %d %d %d %31s", saved.boot_id, &saved.light,
             &saved.deep, &saved.sync_off, saved.phantom) != 5)
    return PREV_CLEAN;
  *p = saved;
  return PREV_SAVED;
}

static int prev_write(int fd, const char *text) {
  if (ftruncate(fd, 0) == 0 &&
      pwrite(fd, text, strlen(text), 0) == (ssize_t)strlen(text))
    return 0;
  ds_warn("Could not save the host's Doze and phantom process settings: %s",
          strerror(errno));
  return -1;
}

/* 1 or 0, and -1 when system_server does not answer. Every Android has the
 * settings service, so when this one is silent nothing else will answer, and
 * what the other commands print then says nothing about the host.
 *
 * shortcut: until_reboot is not in this setting and is restored as none, read
 * the mode from device_config once every supported Android has
 * get_sync_disabled_for_tests (12 only has is_sync_disabled_for_tests). */
static int sync_disabled(void) {
  char out[16];
  char *args[] = {
      "cmd", "settings", "get", "global", "device_config_sync_disabled", NULL};
  if (run_command_output(args, out, sizeof(out)) != 0 || !out[0])
    return -1;
  return strcmp(out, "1") == 0;
}

static int doze_enabled(char *mode) {
  char out[16];
  char *args[] = {"dumpsys", "deviceidle", "enabled", mode, NULL};
  run_command_output(args, out, sizeof(out));
  /* Unreadable counts as on, which is what the stop assumed before it could
   * ask. */
  return strcmp(out, "0") != 0;
}

/* "null" for an unset key, and for an Android that has no device_config
 * (below 10) or prints something that is not a number. */
static void phantom_get(char *out, size_t size) {
  char *args[] = {"cmd",
                  "device_config",
                  "get",
                  "activity_manager",
                  "max_phantom_processes",
                  NULL};
  run_command_output(args, out, size);
  if (!out[0] || out[strspn(out, "0123456789")])
    snprintf(out, size, "null");
}

static void android_restore(struct android_prev *p) {
  char now[32];

  if (p->light) {
    char *args[] = {"dumpsys", "deviceidle", "enable", "light", NULL};
    run_command_quiet(args);
  }
  if (p->deep) {
    char *args[] = {"dumpsys", "deviceidle", "enable", "deep", NULL};
    run_command_quiet(args);
  }
  if (!p->sync_off) {
    char *args[] = {"cmd", "device_config", "set_sync_disabled_for_tests",
                    "none", NULL};
    run_command_quiet(args);
  }

  /* Anything but our value is one the user set while containers ran */
  phantom_get(now, sizeof(now));
  if (strcmp(now, PHANTOM_UNLIMITED) != 0 ||
      strcmp(p->phantom, PHANTOM_UNLIMITED) == 0)
    return;
  if (strcmp(p->phantom, "null") == 0) {
    char *args[] = {"cmd",
                    "device_config",
                    "delete",
                    "activity_manager",
                    "max_phantom_processes",
                    NULL};
    run_command_quiet(args);
  } else {
    char *args[] = {"cmd",
                    "device_config",
                    "put",
                    "activity_manager",
                    "max_phantom_processes",
                    p->phantom,
                    NULL};
    run_command_quiet(args);
  }
}

/* Reads what the host has now into the state file, unless it is in there
 * already. 0 when the file holds it. */
static int android_save(int fd, int state, struct android_prev *p) {
  char boot_id[64], line[160];

  if (read_file("/proc/sys/kernel/random/boot_id", boot_id, sizeof(boot_id)) <=
      0)
    snprintf(boot_id, sizeof(boot_id), "-");
  boot_id[strcspn(boot_id, "\n")] = '\0';

  /* Doze forgets its switches at reboot and the other two do not, so a phone
   * that rebooted with a container running has our values in those two and
   * its own in Doze. */
  int new_boot = strcmp(p->boot_id, boot_id) != 0;
  if (state == PREV_SAVED && !new_boot)
    return 0;

  int sync = sync_disabled();
  if (sync < 0) {
    ds_warn("Android is not answering, cannot save its Doze and phantom "
            "process settings.");
    return -1;
  }

  if (state != PREV_SAVED) {
    phantom_get(p->phantom, sizeof(p->phantom));
    /* Builds that did not save left their values behind at every reboot with
     * a container running, and one may have started a container that is
     * running now. So on the first run here a value that is already ours is
     * taken for theirs, and the defaults stand in for it. */
    if (state == PREV_FRESH && strcmp(p->phantom, PHANTOM_UNLIMITED) == 0)
      snprintf(p->phantom, sizeof(p->phantom), "null");
  }
  if (state == PREV_CLEAN)
    p->sync_off = sync;
  if (state != PREV_FRESH) {
    p->light = doze_enabled("light");
    p->deep = doze_enabled("deep");
  }

  safe_strncpy(p->boot_id, boot_id, sizeof(p->boot_id));
  snprintf(line, sizeof(line), "%s %d %d %d %s\n", p->boot_id, p->light,
           p->deep, p->sync_off, p->phantom);
  return prev_write(fd, line);
}

void android_optimizations(int enable) {
  if (!is_android())
    return;

  struct android_prev prev;
  int fd = prev_open();
  if (fd < 0) {
    ds_warn("Leaving Android's Doze and phantom process settings alone.");
    return;
  }
  int state = prev_load(fd, &prev);

  /* Nothing is changed that is not written down first, and nothing counts as
   * restored unless Android answered before and after. A file that says clean
   * while our values are set would have the next start save them as the
   * host's own, for good. */
  if (enable && android_save(fd, state, &prev) < 0) {
    ds_warn("Leaving Android's Doze and phantom process settings alone.");
  } else if (enable) {
    ds_log("Applying Android system optimizations...");
    char *args1[] = {"cmd",
                     "device_config",
                     "put",
                     "activity_manager",
                     "max_phantom_processes",
                     PHANTOM_UNLIMITED,
                     NULL};
    run_command_quiet(args1);
    char *args2[] = {"cmd", "device_config", "set_sync_disabled_for_tests",
                     "persistent", NULL};
    run_command_quiet(args2);
    char *args3[] = {"dumpsys", "deviceidle", "disable", NULL};
    run_command_quiet(args3);
  } else if (state != PREV_CLEAN && count_running_containers(NULL, 0) == 0) {
    /* PREV_FRESH here is a container an older build started, so its values
     * are still set and the defaults undo them. */
    int up = sync_disabled() >= 0;
    if (up) {
      android_restore(&prev);
      up = sync_disabled() >= 0;
    }
    if (up)
      prev_write(fd, "clean\n");
    else /* a shutdown or a system_server restart */
      ds_warn("Android is not answering, so its Doze and phantom process "
              "settings are restored by the next stop.");
  }

  /* Held this long so the other side reads only what is finished */
  close(fd);
}

/* Data partition remount (for suid support) */

void android_remount_data_suid(void) {
  if (!is_android())
    return;

  ds_log("Ensuring /data is mounted with suid support...");
  /* On some Android versions, /data is mounted nosuid. We need suid for
   * sudo/su/ping within the container if it's stored on /data. */
  char *args[] = {"mount", "-o", "remount,suid", "/data", NULL};
  if (run_command_quiet(args) != 0) {
    ds_warn(
        "Failed to remount /data with suid support. su/sudo might not work.");
  }
}

/* Storage */

int android_setup_storage(const char *rootfs_path) {
  if (!is_android()) {
    return 0;
  }

  if (!rootfs_path) {
    ds_warn("android_setup_storage called with NULL rootfs_path");
    return -1;
  }

  const char *storage_src = "/storage/emulated/0";
  struct stat st;

  if (stat(storage_src, &st) < 0 || !S_ISDIR(st.st_mode) ||
      access(storage_src, R_OK) < 0) {
    ds_warn("Android storage not found or not readable at %s", storage_src);
    return -1;
  }

  /* Create target directories inside rootfs: storage/, storage/emulated/,
   * storage/emulated/0 */
  char path[PATH_MAX];
  int ret;

  ret = snprintf(path, sizeof(path), "%s/storage", rootfs_path);
  if (ret < 0 || (size_t)ret >= sizeof(path))
    return -1;
  if (mkdir(path, 0755) < 0 && errno != EEXIST)
    return -1;

  ret = snprintf(path, sizeof(path), "%s/storage/emulated", rootfs_path);
  if (ret < 0 || (size_t)ret >= sizeof(path))
    return -1;
  if (mkdir(path, 0755) < 0 && errno != EEXIST)
    return -1;

  ret = snprintf(path, sizeof(path), "%s/storage/emulated/0", rootfs_path);
  if (ret < 0 || (size_t)ret >= sizeof(path))
    return -1;
  if (mkdir(path, 0755) < 0 && errno != EEXIST)
    return -1;

  ds_log("Mounting Android internal storage to /storage/emulated/0...");
  if (mount(storage_src, path, NULL, MS_BIND | MS_REC, NULL) < 0) {
    ds_warn("Failed to bind-mount Android storage %s -> %s: %s", storage_src,
            path, strerror(errno));
    return -1;
  }

  return 0;
}
