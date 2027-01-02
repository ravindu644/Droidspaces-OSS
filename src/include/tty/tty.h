/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#ifndef DS_TTY_TTY_H
#define DS_TTY_TTY_H

/* console.c */
int ds_console_send(int sock, int master, int slave);
int ds_console_recv(int sock, int fds[2]);
int console_monitor_loop(int console_sock, struct ds_config *cfg, int attached);
int ds_console_command(struct ds_config *cfg);

/* proxy.c */
/* How much to read of what a finished command left behind. It is as much as a
 * pipe can be grown to without privilege, so all the command's own output fits.
 * Without a limit a job it left in the background can print forever. */
#define DS_DRAIN_MAX (1024 * 1024)
int ds_terminal_proxy(int master_fd, int in_fd, int out_fd, int alive_fd);

/* pty.c */
int ds_pty_resolve_owner(struct ds_pty_owner *out);
int ds_tty_winsize(struct winsize *ws);
int ds_openpty(const char *ptmx, int *master, int *slave, char *name,
               const struct ds_pty_owner *owner);
int ds_terminal_create(struct ds_tty_info *tty,
                       const struct ds_pty_owner *fallback_owner);
int ds_terminal_set_stdfds(int fd);
int ds_terminal_make_controlling(int fd);
int ds_setup_tios(int fd, struct termios *old);

#endif /* DS_TTY_TTY_H */
