/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"

/* Start the Anland broker if this config wants it and stop it if it no
 * longer does. A restart and an in-container reboot keep the broker alive for
 * the next boot to reuse, so a toggle turned off between two boots has to be
 * honoured here, or the broker outlives it: a stale Anland record kept the
 * app's launch button up on a container that no longer had a display. */
void ds_android_helpers_sync(struct ds_config *cfg) {
  if (!is_android())
    return;
  /* The broker's socket path is generated here and recorded in the Pids dir,
   * never in container.config, so a reboot finds it through the record. */
  if (cfg->anland)
    ds_anland_daemon_start(cfg);
  else
    ds_anland_daemon_stop(cfg);
}
