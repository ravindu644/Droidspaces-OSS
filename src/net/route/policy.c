/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <arpa/inet.h>
#include <fnmatch.h>
#include <linux/ethtool.h>
#include <linux/rtnetlink.h>
#include <linux/sockios.h>
#include <net/if.h>
#include <poll.h>
#include <pthread.h>
#include <sys/file.h>
#include <sys/ioctl.h>

#include "../internal.h"

/* Uplink routing globals - shared by the routing setup and the monitor */

int g_current_gw_table = 0;
static int g_current_gw6_table = 0; /* same, for the uplink's IPv6 routes */
pthread_mutex_t g_gw_mutex = PTHREAD_MUTEX_INITIALIZER;

/* Policy routing
 *
 * Detects the active uplink and points container traffic at its routing
 * table. On Android that is the table netd designates as the default internet
 * network, and every container follows it through one rule for the whole
 * subnet. A Linux host routes from main and needs no rule at all. With
 * --upstream the choice is the container's own and so are its rules, the same
 * on both. The route monitor keeps all of it in sync across handoffs. */

/* A pinned container's rules are keyed on its address, and so is its table,
 * see DS_PIN_TABLE_BASE. Fills in the address and its IPv6 prefix and returns
 * the table, 0 if ip is not an address. */
static int pin_ids(const char *ip, struct in_addr *v4, struct in6_addr *v6) {
  if (inet_pton(AF_INET, ip, v4) != 1)
    return 0;
  inet_pton(AF_INET6, DS_NAT6_PREFIX, v6);
  memcpy(&v6->s6_addr[6], (uint8_t *)v4 + 2, 2); /* as in setup_nat6_host() */
  return DS_PIN_TABLE_BASE | (int)(ntohl(v4->s_addr) & 0xffff);
}

/* --upstream: what comes from this container is routed by rules of its own,
 * ahead of everybody else's, so that two containers can be pinned to two
 * interfaces and neither follows the host:
 *
 *   to our subnet  lookup main: siblings and the host
 *   lookup         its own table, which own_table() fills with the routes
 *                  of the first listed interface that is up, and no others
 *   unreachable    never past here. The kernel empties that table the moment
 *                  the interface goes, and this is what is left.
 *
 * They are the same for as long as the container runs. A failover changes
 * what is in the table, never the rules. Without `install` they are taken
 * away again. */
static int pin_sync(ds_nl_ctx_t *ctx, int family, const char *ip, int install) {
  struct in_addr v4;
  struct in6_addr v6, net6;
  uint32_t net4, mask_be;
  int table = pin_ids(ip, &v4, &v6);
  if (!table)
    return -EINVAL;
  parse_cidr(DS_DEFAULT_SUBNET, &net4, &mask_be);
  inet_pton(AF_INET6, DS_NAT6_PREFIX, &net6);
  int is6 = family == AF_INET6;

  struct ds_pin_rule want[4];
  int count = 0;
  want[count++] = (struct ds_pin_rule){is6 ? (void *)&net6 : (void *)&net4,
                                       is6 ? DS_NAT6_PREFIX_LEN : DS_NAT_PREFIX,
                                       RT_TABLE_MAIN};
  /* The one place a pin differs by platform. A forwarded port has to answer
   * hotspot and USB tether clients whatever the container is pinned to, and
   * netd keeps their networks in local_network. */
  if (is_android())
    want[count++] =
        (struct ds_pin_rule){NULL, 0, DS_ANDROID_TABLE_LOCAL_NETWORK};
  want[count++] = (struct ds_pin_rule){NULL, 0, table};
  want[count++] = (struct ds_pin_rule){NULL, 0, DS_RULE_UNREACHABLE};

  return ds_nl_sync_pin_rules(ctx, family, is6 ? (void *)&v6 : (void *)&v4,
                              is6 ? 64 : 32, want, count, install);
}

int ds_net_pin(ds_nl_ctx_t *ctx, int family) {
  return pin_sync(ctx, family, g_host_container_ip, 1);
}

/* The table a container is pointed at, given the one its uplink's routes
 * are in, 0 for no uplink. Without --upstream that is the uplink's table
 * itself. A pinned container has its own, which is brought in line with the
 * uplink's here: on every call, which is how the next interface in the list,
 * a new gateway or no uplink at all gets in. */
static int own_table(ds_nl_ctx_t *ctx, int family, const char *iface,
                     int table) {
  struct in_addr v4;
  struct in6_addr v6;
  if (g_upstream_count == 0)
    return table;
  int own = pin_ids(g_host_container_ip, &v4, &v6);
  if (!own)
    return 0;

  static int last[2];
  int err =
      ds_nl_sync_pin_table(ctx, family, own, table > 0 ? iface : "", table);
  if (err < 0 && err != last[family == AF_INET6])
    ds_warn("[NET] Could not copy every route for the pinned container (%s) "
            "- it may not reach everything",
            strerror(-err));
  last[family == AF_INET6] = err;
  return table > 0 ? own : 0;
}

/* Point the container at its uplink's table: the one place that rule is
 * written. Without --upstream it is the subnet rule every container shares,
 * moved from the old table to the new. With it, see ds_net_pin(). */
static int wire_uplink(ds_nl_ctx_t *ctx, int family, int old, int new) {
  if (g_upstream_count > 0)
    return ds_net_pin(ctx, family);

  if (family == AF_INET6) {
    struct in6_addr net6;
    inet_pton(AF_INET6, DS_NAT6_PREFIX, &net6);
    if (old > 0)
      ds_nl_rule6(ctx, 0, &net6, DS_NAT6_PREFIX_LEN, 1, old,
                  DS_RULE_PRIO_FROM_SUBNET);
    return new > 0 ? ds_nl_rule6(ctx, 1, &net6, DS_NAT6_PREFIX_LEN, 1, new,
                                 DS_RULE_PRIO_FROM_SUBNET)
                   : 0;
  }

  uint32_t subnet_be, mask_be;
  parse_cidr(DS_DEFAULT_SUBNET, &subnet_be, &mask_be);
  if (old > 0)
    ds_nl_del_rule4(ctx, subnet_be, DS_NAT_PREFIX, 0, 0, old,
                    DS_RULE_PRIO_FROM_SUBNET);
  return new > 0 ? ds_nl_add_rule4(ctx, subnet_be, DS_NAT_PREFIX, 0, 0, new,
                                   DS_RULE_PRIO_FROM_SUBNET)
                 : 0;
}

/* Install (or reinstall) the container policy rules.  Single source of truth
 * for the FIB rule set: container start calls it once, and the route monitor
 * calls it on every cycle, because Android's netd flushes the whole rule table
 * when it restarts and strands every running container (see the monitor's
 * reconciliation notes).  ds_nl_add_rule4() maps EEXIST to success, so
 * re-running this is a silent no-op once the rules are in place - which is why
 * it stays quiet and lets the caller report failures.
 *
 * DS_RULE_PRIO_TO_SUBNET (6090): inbound traffic to our subnet always resolves
 * via the main table.  Installed even with no uplink - without it the host
 * cannot reach the container at all.
 *
 * DS_RULE_PRIO_TETHER (6095): replies from our subnet to hotspot/USB-tether
 * clients must consult netd's local_network table (which holds every
 * downstream interface's connected route and no default route) before the
 * uplink table grabs them.  Also uplink-independent, so tether clients can
 * reach forwarded ports even with no WAN.
 *
 * DS_RULE_PRIO_FROM_SUBNET (6100): traffic from our subnet → the uplink's
 * internet table, so it only goes in once an uplink has been selected. A
 * pinned container has its own rules instead, see wire_uplink().
 *
 * All three sit above Android's VPN rule range (10000–22000), so they are
 * checked FIRST and container traffic is never hijacked by a VPN catch-all,
 * and above the OEM reserved low-priority rules (typically < 1000). The first
 * two are netd's world only: a Linux host's own rules end in main.
 *
 * Returns 0 when every applicable rule is in place, -1 if any add failed. */
static int install_policy_rules(ds_nl_ctx_t *ctx) {
  uint32_t subnet_be, mask_be;
  parse_cidr(DS_DEFAULT_SUBNET, &subnet_be, &mask_be);
  (void)mask_be;
  struct in6_addr net6;
  inet_pton(AF_INET6, DS_NAT6_PREFIX, &net6);

  int ret = 0;

  /* No IPv6 tether rule: hotspot clients reach forwarded ports over IPv4 */
  if (is_android()) {
    if (ds_nl_add_rule4(ctx, 0, 0, subnet_be, DS_NAT_PREFIX, RT_TABLE_MAIN,
                        DS_RULE_PRIO_TO_SUBNET) < 0)
      ret = -1;
    if (ds_nl_add_rule4(ctx, subnet_be, DS_NAT_PREFIX, 0, 0,
                        DS_ANDROID_TABLE_LOCAL_NETWORK,
                        DS_RULE_PRIO_TETHER) < 0)
      ret = -1;
    if (g_host_nat6 && ds_nl_rule6(ctx, 1, &net6, DS_NAT6_PREFIX_LEN, 0,
                                   RT_TABLE_MAIN, DS_RULE_PRIO_TO_SUBNET) < 0)
      ret = -1;
  }

  pthread_mutex_lock(&g_gw_mutex);
  int gw_table = g_current_gw_table;
  int gw6_table = g_current_gw6_table;
  pthread_mutex_unlock(&g_gw_mutex);

  if (wire_uplink(ctx, AF_INET, 0, gw_table) < 0)
    ret = -1;
  if (g_host_nat6 && wire_uplink(ctx, AF_INET6, 0, gw6_table) < 0)
    ret = -1;

  return ret;
}

/* Point the IPv6 FROM rule at the table of the uplink IPv4 just settled on.
 * On an IPv6-only carrier the IPv4 uplink is the CLAT device v4-rmnetX, whose
 * IPv6 routes live in the table of the real rmnetX underneath, so the prefix
 * is stripped. An uplink with no IPv6 route clears the rule, and the container
 * simply keeps using IPv4. A pinned container keeps its rules and has its table
 * emptied instead, also when no uplink is left (iface == NULL). */
static void sync_uplink6(ds_nl_ctx_t *ctx, const char *iface) {
  if (!g_host_nat6)
    return;

  int table = 0;
  if (iface) {
    if (strncmp(iface, "v4-", 3) == 0)
      iface += 3;
    ds_nl_get_iface_table(ctx, AF_INET6, iface, &table);
  }
  table = own_table(ctx, AF_INET6, iface ? iface : "", table);

  pthread_mutex_lock(&g_gw_mutex);
  int old = g_current_gw6_table;
  g_current_gw6_table = table;
  pthread_mutex_unlock(&g_gw_mutex);
  if (old == table)
    return;

  wire_uplink(ctx, AF_INET6, old, table);
  ds_log("[NET] IPv6 uplink table %d → %d", old, table);
}

/* Container start: find the uplink and install the rules */
void ds_net_setup_routing(ds_nl_ctx_t *ctx) {
  char active_iface[IFNAMSIZ] = {0};
  int gw_table = 0;

  /* No uplink yet: find_active_uplink() already logged the single "no WAN"
   * line.  The uplink-independent rules still go in below; the route monitor
   * adds the FROM rule once an interface appears. */
  int found = find_active_uplink(ctx, active_iface, &gw_table) == 0;
  gw_table = own_table(ctx, AF_INET, active_iface, found ? gw_table : 0);
  if (found) {
    /* Table 0 is an IPv6-only uplink: no IPv4 rule, sync_uplink6() logs. */
    if (gw_table > 0)
      ds_log("[NET] Routing: active uplink %s → table %d", active_iface,
             gw_table);
    /* Seed the monitor's current table so it knows the baseline */
    pthread_mutex_lock(&g_gw_mutex);
    g_current_gw_table = gw_table;
    pthread_mutex_unlock(&g_gw_mutex);
    sync_uplink6(ctx, active_iface);
  }

  if (install_policy_rules(ctx) < 0)
    ds_warn("[NET] Routing: one or more policy rules failed to install "
            "- container reachability may be degraded");
}

/* Take a pin away again. The address is all it takes, so a stop can do it
 * from a process that never saw the start. */
void ds_net_unpin(ds_nl_ctx_t *ctx, const char *container_ip) {
  struct in_addr v4;
  struct in6_addr v6;
  int table = pin_ids(container_ip, &v4, &v6);
  if (!table)
    return;
  pin_sync(ctx, AF_INET, container_ip, 0);
  pin_sync(ctx, AF_INET6, container_ip, 0);
  ds_nl_sync_pin_table(ctx, AF_INET, table, "", 0);
  ds_nl_sync_pin_table(ctx, AF_INET6, table, "", 0);
}

/* 1 when a rule of ours is missing. Only a definite answer counts: -1 is
 * "tables unreadable", where a blind reinstall through the binary fallbacks
 * would stack duplicates. */
static int netfilter_rules_missing(void) {
  const char *iface = host_filter_iface();
  return iface[0] &&
         (ds_ipt_host_rules_present(AF_INET, iface, DS_DEFAULT_SUBNET,
                                    g_host_port_forward_count >
                                        g_host_port_forward6_count) == 0 ||
          (g_host_nat6 &&
           ds_ipt_host_rules_present(AF_INET6, iface, DS_NAT6_SUBNET,
                                     g_host_port_forward6_active) == 0));
}

/* Re-probe which uplink is active and update the ip rule if needed. */
void do_uplink_reprobe(void) {
  ds_nl_ctx_t *ctx = ds_nl_open();
  if (!ctx)
    return;

  /* Reconcile our host rules before anything else.
   *
   * Android's netd rebuilds its entire netfilter and policy-routing state when
   * it restarts, and a system_server crash ("soft reboot") is enough to
   * trigger that.  It flushes the iptables built-in chains and the FIB rule
   * table wholesale, taking our rules with them, which silently strands every
   * running container: the policy rules are gone so nothing consults the main
   * table for 172.28.0.0/16 (the host cannot reach the container at all), and
   * MASQUERADE / FORWARD ACCEPT are gone so the container cannot reach the
   * WAN.  The container keeps running and the host's own connectivity comes
   * back, which is why this looks like a Droidspaces failure.
   *
   * Nothing notifies us, so reconcile instead of assuming the one-time setup
   * survived.  This runs even with no uplink at all, since host <-> container
   * traffic over the bridge needs the policy rules regardless of WAN state.
   * On a Linux host only a pinned container has any. */
  install_policy_rules(ctx);

  /* The netfilter set is gated behind a fork-free probe of every rule in it:
   * the port-forward helpers shell out to the iptables binary, so they must
   * not run every cycle.  Every container's monitor finds the same rules
   * missing at the same moment, so look again under the lock: the first one
   * has put the shared ones back. */
  int reinstall = netfilter_rules_missing();
  int ports6 = g_host_port_forward6_count > 0 && g_host_nat6;
  if (reinstall || ports6) {
    int lock = ds_host_lock(DS_NAT_LOCK);
    reinstall = reinstall && netfilter_rules_missing();
    if (reinstall) {
      ds_warn("[NET] Route monitor: host netfilter rules are missing "
              "(netd restart or firewall app?) - reinstalling");
      install_netfilter_rules();
    }
    if (ports6)
      sync_ipv6_portforwards(reinstall);
    ds_host_unlock(lock);
  }

  /* Everything below follows the uplink. A Linux host has one main table,
   * which already follows the default route, so there only a pinned container
   * has anything to follow. */
  if (!is_android() && g_upstream_count == 0) {
    ds_nl_close(ctx);
    return;
  }

  char new_iface[IFNAMSIZ] = {0};
  int new_table = 0;

  if (find_active_uplink(ctx, new_iface, &new_table) != 0) {
    /* No uplink available. */
    if (g_upstream_count > 0) {
      sync_uplink6(ctx, NULL);
      /* Pinned mode: no listed interface is up.  The container's table is
       * emptied, so all its rules have left is "unreachable": traffic is NOT
       * silently re-routed onto another network (no hopping / no leak).  When
       * a listed interface returns, a later reprobe fills the table again. */
      pthread_mutex_lock(&g_gw_mutex);
      int old_table = g_current_gw_table;
      g_current_gw_table = 0;
      pthread_mutex_unlock(&g_gw_mutex);
      own_table(ctx, AF_INET, "", 0);
      if (old_table > 0)
        ds_log("[NET] Route monitor: pinned uplink gone "
               "(container WAN is down until it returns)");
    }
    /* Auto mode leaves the current rule in place (avoid flapping on
     * transients); pinned mode has already emptied its table above. */
    ds_nl_close(ctx);
    return;
  }

  new_table = own_table(ctx, AF_INET, new_iface, new_table);
  sync_uplink6(ctx, new_iface);
  sync_resolv_order(new_table == 0);

  pthread_mutex_lock(&g_gw_mutex);
  int old_table = g_current_gw_table;
  pthread_mutex_unlock(&g_gw_mutex);

  if (new_table == old_table) {
    ds_nl_close(ctx);
    return;
  }

  ds_log("[NET] Route monitor: uplink switch table %d → %d (%s)", old_table,
         new_table, new_iface);

  /* An IPv6-only uplink has no IPv4 table to point at. With the rule gone the
   * host answers the container's IPv4 with "network unreachable" at once, so
   * clients fall back to IPv6 instead of waiting on a dead route. */
  if (wire_uplink(ctx, AF_INET, old_table, new_table) < 0) {
    ds_warn("[NET] Route monitor: failed to install new rule for table %d",
            new_table);
  } else {
    pthread_mutex_lock(&g_gw_mutex);
    g_current_gw_table = new_table;
    pthread_mutex_unlock(&g_gw_mutex);
    if (new_table == 0)
      ds_log("[NET] Route monitor: uplink has no IPv4 - removed its rule");
    else if (is_android())
      write_file("/proc/sys/net/ipv4/ip_forward", "1");
  }

  ds_nl_close(ctx);
}
