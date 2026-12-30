/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#ifndef DS_MONITOR_INTERNAL_H
#define DS_MONITOR_INTERNAL_H

/* console.c */
#define DS_CONSOLE_CLIENTS 8

/* What the monitor keeps next to the console pair itself */
struct ds_console {
  int log_fd;
  size_t logged; /* by this monitor, since the log was last cut */
  /* Everyone attached, a foreground start and each `console` command alike.
   * -1 is a free slot. */
  int client[DS_CONSOLE_CLIENTS];
};

int console_log_open(const struct ds_config *cfg);
ssize_t console_drain(struct ds_config *cfg, struct ds_console *con);
void console_set_pair(struct ds_config *cfg, struct ds_console *con, int master,
                      int slave);
void console_attach(struct ds_config *cfg, struct ds_console *con, int fd);
void console_drop(struct ds_config *cfg, struct ds_console *con, int i);

#endif /* DS_MONITOR_INTERNAL_H */
