/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

/* Zygone is a separate root module whose daemon turns the phone's screen into
 * a Wayland socket. It keeps the socket, with its sound and settings pipes,
 * in one folder, and a container has the screen once that folder is bound at
 * /run/zygone. --zygone makes that bind. Nothing of Zygone runs from here. */

#include "droidspaces.h"

/* 1 if p names want, with however many slashes typed after it. */
static int path_is(const char *p, const char *want) {
  size_t n = strlen(want);
  return strncmp(p, want, n) == 0 && p[n + strspn(p + n, "/")] == '\0';
}

/* 1 if the pid in Zygone's lock file is a process that has that file open:
 * its daemon, which keeps an flock on it for as long as it runs. Asked by
 * looking, never by trying the lock ourselves: for the instant we held one, a
 * daemon that was starting would take another for running and give up. The
 * file itself is compared, not its name: a guest that got a dead daemon's pid
 * can open a file of that name under its own root. */
static int daemon_alive(void) {
  char pid[16], dir[32];
  struct stat lock, st;
  if (stat(DS_ZYGONE_LOCK, &lock) < 0 ||
      read_file(DS_ZYGONE_LOCK, pid, sizeof(pid)) <= 0 || atoi(pid) <= 0)
    return 0;
  snprintf(dir, sizeof(dir), "/proc/%d/fd", atoi(pid));
  DIR *d = opendir(dir);
  if (!d)
    return 0;
  int found = 0;
  struct dirent *e;
  while (!found && (e = readdir(d)))
    found = fstatat(dirfd(d), e->d_name, &st, 0) == 0 &&
            st.st_dev == lock.st_dev && st.st_ino == lock.st_ino;
  closedir(d);
  return found;
}

/* 1 with Zygone's module on the phone. `check --json` reports it as "zygone",
 * for the app's switch. */
int ds_zygone_installed(void) { return access(DS_ZYGONE_BIN, F_OK) == 0; }

/* 1 while Zygone's daemon serves the screen, "zygone_daemon" in
 * `check --json`.
 *
 * Never by connecting. The daemon lets in whoever connects to wayland-0 and
 * hands them the screen (let_in() in Zygone's src/session/session.c), so a
 * probe that connects is a visit. The socket alone proves nothing: a daemon
 * that was killed leaves it behind, so daemon_alive() has the last word.
 *
 * The guest folder is writable from every container that has it, so the
 * socket's name is only looked at, never followed or opened. */
int ds_zygone_ready(void) {
  struct stat st;
  return lstat(DS_ZYGONE_HOST_DIR "/wayland-0", &st) == 0 &&
         S_ISSOCK(st.st_mode) && daemon_alive();
}

/* 1 if this config binds Zygone's folder itself: by hand, or saved by
 * `zygone takeover -n`, which starts its container with -B. */
static int binds_zygone(const struct ds_config *cfg) {
  for (int i = 0; i < cfg->bind_count; i++)
    if (path_is(cfg->binds[i].src, DS_ZYGONE_HOST_DIR) &&
        path_is(cfg->binds[i].dest, DS_ZYGONE_GUEST_DIR))
      return 1;
  return 0;
}

struct zygone_holder {
  const char *self;
  char name[256];
};

static void find_holder(struct ds_config *booted, pid_t pid, void *arg) {
  (void)pid;
  struct zygone_holder *h = arg;
  if (!h->name[0] && strcmp(booted->container_name, h->self) != 0 &&
      (booted->zygone || binds_zygone(booted)))
    safe_strncpy(h->name, booted->container_name, sizeof(h->name));
}

/* Whether this boot gets the screen. Called after the config is saved and
 * before the Android helpers start: every reason below is about this phone at
 * this moment, so it turns a display off for this boot only, never in the
 * file. The monitor then tells the host, and
 * /run/droidspaces/container.config tells the guest, what this boot has. */
void ds_zygone_resolve(struct ds_config *cfg) {
  struct stat st;
  if (!cfg->zygone)
    return;
  cfg->zygone = 0;
  if (!is_android())
    return;

  /* A container has one display path, and we cannot know which of the two
   * was meant. So neither starts, and the container boots without one. */
  if (cfg->anland) {
    ds_warn("Anland and Zygone are both on, and a container has one display. "
            "Starting without a display: turn one of them off.");
    cfg->anland = 0;
    return;
  }

  /* The user's own bind at that path stays as they wrote it, and is the
   * screen already when it is Zygone's folder. */
  for (int i = 0; i < cfg->bind_count; i++) {
    if (!path_is(cfg->binds[i].dest, DS_ZYGONE_GUEST_DIR))
      continue;
    if (binds_zygone(cfg))
      cfg->zygone = 1;
    else
      ds_warn("Zygone: %s is bound to %s in the bind mounts. Skipping.",
              DS_ZYGONE_GUEST_DIR, cfg->binds[i].src);
    return;
  }

  /* The daemon makes the folder on its first start and never removes it. */
  if (stat(DS_ZYGONE_HOST_DIR, &st) < 0 || !S_ISDIR(st.st_mode)) {
    ds_warn("Zygone: %s not found, install the Zygone module and reboot. "
            "Skipping.",
            DS_ZYGONE_HOST_DIR);
    return;
  }

  /* One container at a time. What the others booted with comes from their
   * monitors, never from a file a guest can write. Two starts at the same
   * moment can both pass: each holds only its own lock, and Zygone then
   * shows the first desktop that connects. */
  struct zygone_holder h = {.self = cfg->container_name};
  ds_cmd_for_each(find_holder, &h);
  if (h.name[0]) {
    ds_warn("Zygone: '%s' has the screen, and one container at a time gets "
            "it. Skipping.",
            h.name);
    return;
  }

  /* Not a reason to skip: the folder is what gets bound, and the daemon
   * makes its socket in there whenever it starts. */
  if (!ds_zygone_ready())
    ds_warn("Zygone: its daemon is not running. The desktop shows "
            "once it is.");
  cfg->zygone = 1;
}

/* The bind itself, added to the list as a boot's own processes see it: the
 * monitor calls this in the intermediate it forks for each boot. The mounts
 * are then made by the code every bind mount goes through, in both container
 * types, while the saved config and the monitor's copy, which the host asks
 * for, never list a bind the user did not make. */
void ds_zygone_add_bind(struct ds_config *cfg) {
  if (!cfg->zygone)
    return;
  for (int i = 0; i < cfg->bind_count; i++)
    if (path_is(cfg->binds[i].dest, DS_ZYGONE_GUEST_DIR))
      return;
  if (ds_config_add_bind(cfg, DS_ZYGONE_HOST_DIR, DS_ZYGONE_GUEST_DIR, 0, 0,
                         0) < 0)
    ds_warn("Zygone: failed to add the bind of %s", DS_ZYGONE_HOST_DIR);
}
