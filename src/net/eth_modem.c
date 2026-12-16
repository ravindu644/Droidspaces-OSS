/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <net/if.h>
#include <sys/ioctl.h>

#include "internal.h"

/* NAT-mode Ethernet modem passthrough.
 *
 * Moves a host Ethernet interface (for example a USB LTE modem or USB Ethernet
 * adapter on eth0) into a NAT container's network namespace under a chosen
 * name (default: eth_modem) so it does not collide with the container's NAT
 * eth0 veth. Checks the container's live netns before touching the host link,
 * and returns the interface back to the host under its original name when the
 * container stops or reboots. */

/* Per-monitor tracking of the interface we moved into the current boot cycle.
 * The kernel keeps an interface's ifindex across netns moves, so comparing it
 * lets the heartbeat tell our own attached modem apart from an unrelated
 * interface created inside the container under the same name. */
static int g_modem_ifindex = 0;

const char *ds_net_eth_modem_name(const struct ds_config *cfg) {
  return (cfg && cfg->eth_modem_name[0]) ? cfg->eth_modem_name
                                         : DS_ETH_MODEM_DEFAULT_NAME;
}

int ds_net_eth_modem_valid_name(const char *name) {
  if (!name || !name[0])
    return 0;
  size_t len = strlen(name);
  if (len >= IFNAMSIZ)
    return 0;
  if (strcmp(name, ".") == 0 || strcmp(name, "..") == 0)
    return 0;
  for (size_t i = 0; i < len; i++) {
    unsigned char c = (unsigned char)name[i];
    /* Kernel dev_valid_name() rejects '/', whitespace and control chars; we
     * also reject '%' so dev_alloc_name() never treats the name as a format. */
    if (c <= ' ' || c == '/' || c == '%' || c >= 0x7f)
      return 0;
  }
  return 1;
}

static int iface_is_up(const char *ifname) {
  int fd = socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC, 0);
  if (fd < 0)
    return 0;
  struct ifreq ifr;
  memset(&ifr, 0, sizeof(ifr));
  safe_strncpy(ifr.ifr_name, ifname, IFNAMSIZ);
  int up = 0;
  if (ioctl(fd, SIOCGIFFLAGS, &ifr) == 0)
    up = (ifr.ifr_flags & IFF_UP) != 0;
  close(fd);
  return up;
}

/* Return 1 and fill `who` if another running container already claims the same
 * host interface (either as its ethernet modem or as a passthru macvlan). */
static int eth_modem_iface_taken(const struct ds_config *cfg, char *who,
                                 size_t sz) {
  char dir[PATH_MAX];
  snprintf(dir, sizeof(dir), "%s/Containers", get_workspace_dir());
  DIR *d = opendir(dir);
  if (!d)
    return 0;

  int taken = 0;
  struct dirent *ent;
  while (!taken && (ent = readdir(d)) != NULL) {
    if (ent->d_name[0] == '.')
      continue;
    struct ds_config c;
    ds_config_init(&c);
    if (ds_config_peek(ent->d_name, &c) != 0) {
      ds_config_free(&c);
      continue;
    }
    pid_t p = 0;
    if (strcmp(c.container_name, cfg->container_name) != 0) {
      int same_modem = c.net_mode == DS_NET_NAT &&
                       strcmp(c.eth_modem_iface, cfg->eth_modem_iface) == 0;
      int same_macvlan = c.net_mode == DS_NET_MACVLAN &&
                         strcmp(c.macvlan_parent, cfg->eth_modem_iface) == 0;
      if ((same_modem || same_macvlan) && is_container_running(&c, &p) &&
          p > 0) {
        safe_strncpy(who, c.container_name, sz);
        taken = 1;
      }
    }
    ds_config_free(&c);
  }
  closedir(d);
  return taken;
}

int ds_net_eth_modem_check(const struct ds_config *cfg) {
  if (!cfg || cfg->net_mode != DS_NET_NAT || !cfg->eth_modem_iface[0])
    return 0;

  if (!ds_net_eth_modem_valid_name(cfg->eth_modem_iface)) {
    ds_error("Invalid --eth-modem interface name '%s'.", cfg->eth_modem_iface);
    return -1;
  }
  if (strcmp(cfg->eth_modem_iface, "lo") == 0 ||
      strncmp(cfg->eth_modem_iface, "ds-", 3) == 0) {
    ds_error("Interface '%s' cannot be used with --eth-modem.",
             cfg->eth_modem_iface);
    return -1;
  }

  const char *target = ds_net_eth_modem_name(cfg);
  if (!ds_net_eth_modem_valid_name(target)) {
    ds_error("Invalid --eth-modem-name '%s'.", target);
    return -1;
  }
  /* NAT mode always creates lo and renames its veth peer (ds-p<pid>) to eth0
   * inside the container, so those names are reserved. */
  if (strcmp(target, "lo") == 0 || strcmp(target, "eth0") == 0 ||
      strncmp(target, "ds-p", 4) == 0) {
    ds_error("--eth-modem-name '%s' collides with a reserved container "
             "interface (lo, eth0, ds-p*).",
             target);
    return -1;
  }

  char path[PATH_MAX], type[16] = "";
  snprintf(path, sizeof(path), "/sys/class/net/%s/type", cfg->eth_modem_iface);
  if (read_file(path, type, sizeof(type)) > 0 && atoi(type) != 1) {
    ds_error("%s is not an Ethernet interface, so it cannot be passed as an "
             "Ethernet modem.",
             cfg->eth_modem_iface);
    return -1;
  }

  /* Wi-Fi interfaces are tied to an nl80211 wiphy and the kernel refuses
   * IFLA_NET_NS_FD on them with EINVAL; reject them early with a clear reason. */
  snprintf(path, sizeof(path), "/sys/class/net/%s/wireless",
           cfg->eth_modem_iface);
  if (access(path, F_OK) == 0) {
    ds_error("%s is a wireless interface; --eth-modem only supports Ethernet "
             "interfaces.",
             cfg->eth_modem_iface);
    return -1;
  }
  snprintf(path, sizeof(path), "/sys/class/net/%s/phy80211",
           cfg->eth_modem_iface);
  if (access(path, F_OK) == 0) {
    ds_error("%s is a wireless interface; --eth-modem only supports Ethernet "
             "interfaces.",
             cfg->eth_modem_iface);
    return -1;
  }

  char who[256];
  if (eth_modem_iface_taken(cfg, who, sizeof(who))) {
    ds_error("%s is already in use by running container '%s'.",
             cfg->eth_modem_iface, who);
    return -1;
  }
  return 0;
}

/* Finalize inside the container's netns after moving host_idx in: confirm the
 * interface carries `target` (fallback rename for older kernels that ignore
 * IFLA_IFNAME alongside IFLA_NET_NS_FD) and bring it up. */
static int eth_modem_finish_in_netns(const char *netns_path, int host_idx,
                                     const char *host_iface,
                                     const char *target) {
  int self_fd = open("/proc/self/ns/net", O_RDONLY | O_CLOEXEC);
  if (self_fd < 0)
    return -errno;
  int target_fd = open_container_netns(netns_path);
  if (target_fd < 0) {
    int e = -errno;
    close(self_fd);
    return e;
  }

  int ret = 0;
  if (setns(target_fd, CLONE_NEWNET) < 0) {
    ret = -errno;
    goto out;
  }

  ds_nl_ctx_t *cctx = ds_nl_open();
  if (!cctx) {
    ret = -errno;
    goto out_restore;
  }

  char cur_name[IFNAMSIZ] = "";
  if (!if_indextoname((unsigned int)host_idx, cur_name)) {
    ret = -ENODEV;
    ds_nl_close(cctx);
    goto out_restore;
  }

  if (strcmp(cur_name, target) != 0) {
    if (ds_nl_link_exists(cctx, target)) {
      /* Collision on a kernel that moved without applying IFLA_IFNAME: move
       * the device straight back to the host under its original name. */
      ds_nl_move_to_netns(cctx, cur_name, self_fd, host_iface);
      ret = -EEXIST;
      ds_nl_close(cctx);
      goto out_restore;
    }
    ret = ds_nl_rename(cctx, cur_name, target);
    if (ret < 0) {
      ds_nl_move_to_netns(cctx, cur_name, self_fd, host_iface);
      ds_nl_close(cctx);
      goto out_restore;
    }
  }

  ret = ds_nl_link_up(cctx, target);
  ds_nl_close(cctx);

out_restore:
  if (setns(self_fd, CLONE_NEWNET) < 0 && ret == 0)
    ret = -errno;
out:
  close(target_fd);
  close(self_fd);
  return ret;
}

/* Try to move cfg->eth_modem_iface into `netns` as `target` once.
 * Returns 1 when attached, 0 when the host interface is absent, or -errno. */
static int eth_modem_attach(const struct ds_config *cfg, const char *netns,
                            const char *target) {
  int existing = netns_get_ifindex(netns, target);
  if (existing < 0)
    return existing;
  if (existing > 0) {
    if (g_modem_ifindex > 0 && existing == g_modem_ifindex)
      return 1;
    return -EEXIST;
  }

  int host_idx = (int)if_nametoindex(cfg->eth_modem_iface);
  if (host_idx <= 0) {
    g_modem_ifindex = 0;
    return 0;
  }

  int was_up = iface_is_up(cfg->eth_modem_iface);
  int netns_fd = open_container_netns(netns);
  if (netns_fd < 0)
    return -errno;

  ds_nl_ctx_t *ctx = ds_nl_open();
  if (!ctx) {
    int e = -errno;
    close(netns_fd);
    return e;
  }

  int ret = ds_nl_move_to_netns(ctx, cfg->eth_modem_iface, netns_fd, target);
  close(netns_fd);

  if (ret < 0) {
    if (was_up)
      ds_nl_link_up(ctx, cfg->eth_modem_iface);
    ds_nl_close(ctx);
    return ret;
  }
  ds_nl_close(ctx);

  ret = eth_modem_finish_in_netns(netns, host_idx, cfg->eth_modem_iface, target);
  if (ret < 0) {
    if (was_up) {
      ds_nl_ctx_t *hctx = ds_nl_open();
      if (hctx) {
        ds_nl_link_up(hctx, cfg->eth_modem_iface);
        ds_nl_close(hctx);
      }
    }
    return ret;
  }

  g_modem_ifindex = host_idx;
  return 1;
}

int ds_net_eth_modem_wire(struct ds_config *cfg, pid_t init_pid, int at_start) {
  static int last = 2; /* none of the outcomes below */

  if (!cfg || cfg->net_mode != DS_NET_NAT || !cfg->eth_modem_iface[0])
    return 0;

  if (at_start) {
    last = 2;
    g_modem_ifindex = 0;
  }

  char netns[PATH_MAX];
  snprintf(netns, sizeof(netns), "/proc/%d/ns/net", (int)init_pid);
  if (init_pid <= 0 || access(netns, F_OK) != 0)
    return -ESRCH;

  const char *target = ds_net_eth_modem_name(cfg);
  int ret = eth_modem_attach(cfg, netns, target);
  for (int i = 0; at_start && ret == -EBUSY && i < 10; i++) {
    usleep(50000);
    ret = eth_modem_attach(cfg, netns, target);
  }

  if (ret != last) {
    if (ret == 1)
      ds_log("[NET] Ethernet modem: %s moved into container as %s",
             cfg->eth_modem_iface, target);
    else if (ret == 0)
      ds_warn("[NET] Ethernet modem: %s is not present, will attach as %s "
              "once it appears",
              cfg->eth_modem_iface, target);
    else if (ret == -EEXIST)
      ds_warn("[NET] Ethernet modem: interface '%s' already exists inside "
              "container '%s', skipping %s",
              target, cfg->container_name, cfg->eth_modem_iface);
    else
      ds_warn("[NET] Ethernet modem: could not move %s into container as %s: "
              "%s",
              cfg->eth_modem_iface, target, strerror(-ret));
  }
  return last = ret;
}

void ds_net_eth_modem_restore(const struct ds_config *cfg,
                              pid_t container_pid) {
  if (!cfg || cfg->net_mode != DS_NET_NAT || !cfg->eth_modem_iface[0])
    return;

  g_modem_ifindex = 0;
  const char *host_iface = cfg->eth_modem_iface;
  const char *target = ds_net_eth_modem_name(cfg);

  /* Fast path: if the container's netns is still alive (for example an
   * unkillable zombie or early failure), pull the interface straight back to
   * the host under its original name. */
  if (container_pid > 0) {
    char netns[PATH_MAX];
    snprintf(netns, sizeof(netns), "/proc/%d/ns/net", (int)container_pid);
    int self_fd = open("/proc/self/ns/net", O_RDONLY | O_CLOEXEC);
    int target_fd = self_fd >= 0 ? open_container_netns(netns) : -1;
    if (target_fd >= 0) {
      int moved = 0;
      if (setns(target_fd, CLONE_NEWNET) == 0) {
        ds_nl_ctx_t *cctx = ds_nl_open();
        if (cctx && ds_nl_link_exists(cctx, target)) {
          if (ds_nl_move_to_netns(cctx, target, self_fd, host_iface) == 0)
            moved = 1;
        }
        if (cctx)
          ds_nl_close(cctx);
        if (setns(self_fd, CLONE_NEWNET) < 0)
          ds_warn("[NET] Ethernet modem: failed to restore host netns: %s",
                  strerror(errno));
      }
      close(target_fd);
      close(self_fd);
      if (moved) {
        ds_nl_ctx_t *hctx = ds_nl_open();
        if (hctx) {
          ds_nl_link_up(hctx, host_iface);
          ds_nl_close(hctx);
        }
        ds_log("[NET] Ethernet modem: returned %s -> %s to host", target,
               host_iface);
        return;
      }
    } else if (self_fd >= 0) {
      close(self_fd);
    }
  }

  /* Normal path: init has exited and the kernel's cleanup_net workqueue moves
   * physical devices back to init_net asynchronously, still carrying their
   * container name and DOWN. Wait briefly for it to reappear, restore its
   * original host name, and bring it back up so Android reconnects it. */
  ds_nl_ctx_t *ctx = ds_nl_open();
  if (!ctx)
    return;

  int renamed = strcmp(target, host_iface) != 0;
  for (int i = 0; i < 40; i++) {
    if (renamed && ds_nl_link_exists(ctx, target)) {
      if (!ds_nl_link_exists(ctx, host_iface)) {
        int r = ds_nl_rename(ctx, target, host_iface);
        if (r == 0) {
          ds_nl_link_up(ctx, host_iface);
          ds_log("[NET] Ethernet modem: returned %s -> %s to host", target,
                 host_iface);
        } else {
          ds_warn("[NET] Ethernet modem: %s returned to host, but rename to %s "
                  "failed: %s",
                  target, host_iface, strerror(-r));
        }
      } else {
        ds_warn("[NET] Ethernet modem: %s returned to host, but %s already "
                "exists",
                target, host_iface);
      }
      ds_nl_close(ctx);
      return;
    }

    if (ds_nl_link_exists(ctx, host_iface)) {
      ds_nl_link_up(ctx, host_iface);
      if (!renamed)
        ds_log("[NET] Ethernet modem: returned %s to host", host_iface);
      ds_nl_close(ctx);
      return;
    }

    usleep(50000);
  }

  ds_nl_close(ctx);
}
