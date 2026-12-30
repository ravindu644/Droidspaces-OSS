/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <arpa/inet.h>
#include <linux/rtnetlink.h>
#include <net/if.h>

#include "internal.h"

/* The two things a pinned container (--upstream) owns in the kernel: its
 * rules, and the table they point at. Both are brought in line by reading
 * what is there first and writing only on a difference. The route monitor
 * calls them on every cycle, and a write of our own would wake it again. */

/* More than a pinned container ever has. What does not fit is still counted,
 * so a list that long never compares equal. */
#define PIN_MAX_RULES 8

struct pin_have {
  struct ds_pin_rule rule;
  uint32_t prio;
  uint8_t dst[16];
};

/* 1 when a rule has the shape of one in the list. Only those are the pin's:
 * a rule somebody else made for the same address is theirs to keep. */
static int pin_shape(const struct ds_pin_rule *rule,
                     const struct ds_pin_rule *want, int count) {
  for (int i = 0; i < count; i++)
    if (rule->dst_len == want[i].dst_len && rule->table == want[i].table)
      return 1;
  return 0;
}

/* The pin's rules for src/src_len that are installed, in the kernel's order.
 * *front is the priority of the first rule after "lookup local" that can take
 * a packet the host forwards for a container, 0 if there is none: one with no
 * address to match, and nothing else only the host's own packets have. Those
 * come in on lo, are bound to an interface, belong to a uid that is not root
 * or carry a mark. wg-quick's "not fwmark" is the opposite of such a rule and
 * takes everything. Returns how many there are, negative on error. */
static int pin_rules_dump(ds_nl_ctx_t *ctx, int family, const void *src,
                          uint8_t src_len, const struct ds_pin_rule *want,
                          int count, struct pin_have *have, uint32_t *front) {
  size_t alen = (family == AF_INET6) ? 16 : 4;
  struct {
    struct nlmsghdr n;
    struct rtmsg r;
  } req;
  memset(&req, 0, sizeof(req));
  req.n.nlmsg_len = NLMSG_LENGTH(sizeof(struct rtmsg));
  req.n.nlmsg_type = RTM_GETRULE;
  req.n.nlmsg_flags = NLM_F_REQUEST | NLM_F_DUMP;
  req.r.rtm_family = (unsigned char)family;
  req.n.nlmsg_seq = ++ctx->seq;
  req.n.nlmsg_pid = (uint32_t)ctx->pid;

  if (send(ctx->fd, &req, req.n.nlmsg_len, 0) < 0)
    return -errno;

  uint8_t buf[NL_BUFSIZE];
  int found = 0;
  *front = 0;
  /* Read to the end: a half-read dump would be taken for the next reply */
  for (;;) {
    ssize_t n = recv(ctx->fd, buf, sizeof(buf), 0);
    if (n <= 0)
      return n < 0 ? -errno : -EIO;

    struct nlmsghdr *h = (struct nlmsghdr *)buf;
    for (; NLMSG_OK(h, (uint32_t)n); h = NLMSG_NEXT(h, n)) {
      if (h->nlmsg_type == NLMSG_DONE)
        return found;
      if (h->nlmsg_type == NLMSG_ERROR)
        return -EIO;
      struct rtmsg *r = NLMSG_DATA(h);
      if (h->nlmsg_type != RTM_NEWRULE || r->rtm_family != family)
        continue;

      struct pin_have rule = {{NULL, r->rtm_dst_len, r->rtm_table}, 0, {0}};
      int ours = 0, host_only = 0;
      struct rtattr *rta = RTM_RTA(r);
      int rlen = (int)RTM_PAYLOAD(h);
      for (; RTA_OK(rta, rlen); rta = RTA_NEXT(rta, rlen)) {
        if (rta->rta_type == FRA_TABLE)
          rule.rule.table = (int)nl_rta_u32(rta);
        else if (rta->rta_type == FRA_PRIORITY)
          rule.prio = nl_rta_u32(rta);
        else if (rta->rta_type == FRA_SRC && RTA_PAYLOAD(rta) == alen)
          ours = memcmp(RTA_DATA(rta), src, alen) == 0;
        else if (rta->rta_type == FRA_DST && RTA_PAYLOAD(rta) == alen)
          memcpy(rule.dst, RTA_DATA(rta), alen);
        else if (rta->rta_type == FRA_OIFNAME || rta->rta_type == FRA_FWMARK)
          host_only = 1; /* a mark of 0 is not in the dump at all */
        else if (rta->rta_type == FRA_IIFNAME)
          host_only |= strcmp(RTA_DATA(rta), "lo") == 0;
        else if (rta->rta_type == FRA_UID_RANGE &&
                 RTA_PAYLOAD(rta) >= sizeof(uint32_t))
          host_only |= *(const uint32_t *)RTA_DATA(rta) > 0;
      }
      if (!r->rtm_src_len && !r->rtm_dst_len && rule.prio &&
          (!host_only || (r->rtm_flags & FIB_RULE_INVERT)) &&
          (!*front || rule.prio < *front))
        *front = rule.prio;
      if (r->rtm_type == FR_ACT_UNREACHABLE)
        rule.rule.table = DS_RULE_UNREACHABLE;
      if (!ours || r->rtm_src_len != src_len ||
          !pin_shape(&rule.rule, want, count))
        continue;
      if (found < PIN_MAX_RULES)
        have[found] = rule;
      found++;
    }
  }
}

static void pin_rules_del(ds_nl_ctx_t *ctx, int family, const void *src,
                          uint8_t src_len, const struct pin_have *have, int n) {
  for (int i = 0; i < n && i < PIN_MAX_RULES; i++)
    ds_nl_rule_op(ctx, RTM_DELRULE, family, src, src_len, have[i].dst,
                  have[i].rule.dst_len, have[i].rule.table, (int)have[i].prio);
}

/* With `install`, make the pin's rules for src/src_len exactly `want`, in that
 * order, which is the order the kernel walks them in, and ahead of every rule
 * that would catch the same packets first. Without it, take them away.
 *
 * They share one priority and stay in the order they were added, so a single
 * rule cannot be put back into the middle: the list is always added whole.
 * The kernel cannot be told to keep a place either. A rule added without a
 * priority goes in front of the first one there is, ours, and the next call
 * moves ours ahead of it again.
 *
 * The new list goes in at a priority none of the old ones has, and only then
 * do the old ones leave, so a running container is never without its pin and
 * an add that fails leaves it what it had. That is why the list may sit one
 * step ahead of where it would go on a clean table.
 *
 * A look after the write is the proof that the kernel kept what it was given.
 * It gets two tries: netd flushing every rule in between is not a kernel
 * that refuses them. */
int ds_nl_sync_pin_rules(ds_nl_ctx_t *ctx, int family, const void *src,
                         uint8_t src_len, const struct ds_pin_rule *want,
                         int count, int install) {
  struct pin_have have[PIN_MAX_RULES];
  int need = install ? count : 0;

  for (int pass = 0;; pass++) {
    uint32_t front, prio = DS_RULE_PRIO_PIN;
    int n =
        pin_rules_dump(ctx, family, src, src_len, want, count, have, &front);
    if (n < 0)
      return n;
    if (front && front <= prio)
      prio = front - 1;

    int same = n == need, at_prio = 0, ahead = 0;
    for (int i = 0; i < n && i < PIN_MAX_RULES; i++) {
      same = same && have[i].rule.dst_len == want[i].dst_len &&
             have[i].rule.table == want[i].table;
      at_prio += have[i].prio == prio;
      ahead += prio && have[i].prio == prio - 1;
    }
    int placed = at_prio == n || ahead == n;
    /* Only the first look asks for the place: a rule that arrives while we
     * write is the next call's to deal with, not a failure of this one */
    if (same && (placed || pass))
      return 0;
    if (pass == 2)
      return -EOPNOTSUPP;

    uint32_t to = prio;
    if (at_prio && prio && !ahead)
      to = prio - 1;
    else if (at_prio || !install) {
      /* Nowhere free to put the new list, or nothing to put */
      pin_rules_del(ctx, family, src, src_len, have, n);
      n = 0;
    }
    for (int i = 0; i < need; i++) {
      int err =
          ds_nl_rule_op(ctx, RTM_NEWRULE, family, src, src_len, want[i].dst,
                        want[i].dst_len, want[i].table, (int)to);
      if (err < 0)
        return err;
    }
    pin_rules_del(ctx, family, src, src_len, have, n);
  }
}

struct pin_route {
  uint32_t metric;
  int oif;
  uint8_t type, dst_len, scope;
  uint8_t dst[16];
  uint16_t gw_type, gw_len; /* RTA_GATEWAY, or RTA_VIA for IPv4 over IPv6 */
  uint8_t gw[20];
  uint16_t
      mx_len; /* RTA_METRICS as the kernel gave it: netd sets a VPN's mtu */
  uint8_t mx[64];
};

/* As long as the uplink's table is: a split-tunnel VPN has hundreds */
struct pin_set {
  int count, cap;
  struct pin_route *r;
};

static int pin_add(struct pin_set *s, const struct pin_route *r) {
  if (s->count == s->cap) {
    int cap = s->cap ? s->cap * 2 : 32;
    struct pin_route *grown = realloc(s->r, (size_t)cap * sizeof(*r));
    if (!grown)
      return -ENOMEM;
    s->r = grown;
    s->cap = cap;
  }
  memcpy(&s->r[s->count++], r, sizeof(*r));
  return 0;
}

/* Routes are compared byte by byte, so they are zeroed first and only ever
 * copied whole */
static int pin_has(const struct pin_set *s, const struct pin_route *r) {
  for (int i = 0; i < s->count; i++)
    if (memcmp(&s->r[i], r, sizeof(*r)) == 0)
      return 1;
  return 0;
}

static int pin_route_op(ds_nl_ctx_t *ctx, int cmd, int family, int table,
                        const struct pin_route *r) {
  struct {
    struct nlmsghdr n;
    struct rtmsg r;
    char buf[256];
  } req;
  int alen = (family == AF_INET6) ? 16 : 4;
  uint32_t t = (uint32_t)table;
  memset(&req, 0, sizeof(req));
  req.n.nlmsg_len = NLMSG_LENGTH(sizeof(struct rtmsg));
  req.n.nlmsg_type = (uint16_t)cmd;
  req.n.nlmsg_flags = NLM_F_REQUEST | NLM_F_ACK;
  if (cmd == RTM_NEWROUTE)
    req.n.nlmsg_flags |= NLM_F_CREATE | NLM_F_EXCL;
  req.r.rtm_family = (unsigned char)family;
  req.r.rtm_dst_len = r->dst_len;
  req.r.rtm_protocol = RTPROT_BOOT;
  req.r.rtm_scope = r->scope;
  req.r.rtm_type = r->type;
  /* The route we copy is the proof that its gateway is on that link. Left to
   * work it out again, the kernel asks the host's rules, and netd's only
   * answer for the default network. */
  if (r->gw_type == RTA_GATEWAY && family == AF_INET)
    req.r.rtm_flags = RTNH_F_ONLINK;

  nl_addattr(&req.n, (int)sizeof(req), RTA_TABLE, &t, sizeof(t));
  nl_addattr(&req.n, (int)sizeof(req), RTA_PRIORITY, &r->metric, 4);
  if (r->dst_len)
    nl_addattr(&req.n, (int)sizeof(req), RTA_DST, r->dst, alen);
  if (r->gw_len)
    nl_addattr(&req.n, (int)sizeof(req), r->gw_type, r->gw, r->gw_len);
  if (r->oif)
    nl_addattr(&req.n, (int)sizeof(req), RTA_OIF, &r->oif, sizeof(r->oif));
  if (r->mx_len)
    nl_addattr(&req.n, (int)sizeof(req), RTA_METRICS, r->mx, r->mx_len);

  int ret = ds_nl_talk(ctx, &req.n);
  /* Two routes main tells apart by something we do not copy: one will do */
  return ret == -EEXIST ? 0 : ret;
}

/* Make `table` hold exactly what ifname has in table `from`, "" for nothing.
 *
 * A rule cannot pick one interface's routes out of a table it shares with
 * others: on a Linux host they are all in main, where the lowest metric wins
 * whatever the container asked for. So the uplink's routes are copied to a
 * table that holds nothing else. The kernel takes them out of both when the
 * interface goes, which is what leaves a pinned container offline until the
 * monitor has found the next interface in its list.
 *
 * The routes that send nothing anywhere come along: netd marks what a VPN
 * excludes with "throw", and without it the excluded networks would go into
 * the tunnel.
 *
 * Returns 0 when the table holds them all, or the error that kept one out. */
int ds_nl_sync_pin_table(ds_nl_ctx_t *ctx, int family, int table,
                         const char *ifname, int from) {
  int oif = ifname[0] ? (int)if_nametoindex(ifname) : 0;
  struct pin_set want = {0}, have = {0};

  struct {
    struct nlmsghdr n;
    struct rtmsg r;
  } req;
  memset(&req, 0, sizeof(req));
  req.n.nlmsg_len = NLMSG_LENGTH(sizeof(struct rtmsg));
  req.n.nlmsg_type = RTM_GETROUTE;
  req.n.nlmsg_flags = NLM_F_REQUEST | NLM_F_DUMP;
  req.r.rtm_family = (unsigned char)family;
  req.n.nlmsg_seq = ++ctx->seq;
  req.n.nlmsg_pid = (uint32_t)ctx->pid;

  int ret = 0, done = 0;
  uint8_t buf[NL_BUFSIZE];
  if (send(ctx->fd, &req, req.n.nlmsg_len, 0) < 0)
    ret = -errno;
  while (!ret && !done) {
    ssize_t n = recv(ctx->fd, buf, sizeof(buf), 0);
    if (n <= 0) {
      ret = n < 0 ? -errno : -EIO;
      break;
    }
    struct nlmsghdr *h = (struct nlmsghdr *)buf;
    for (; NLMSG_OK(h, (uint32_t)n); h = NLMSG_NEXT(h, n)) {
      if (h->nlmsg_type == NLMSG_DONE) {
        done = 1;
        break;
      }
      if (h->nlmsg_type == NLMSG_ERROR) {
        ret = -EIO;
        break;
      }
      struct rtmsg *rtm = NLMSG_DATA(h);
      if (h->nlmsg_type != RTM_NEWROUTE || rtm->rtm_family != family ||
          (rtm->rtm_flags & (RTM_F_CLONED | RTNH_F_DEAD)))
        continue;

      struct pin_route r;
      memset(&r, 0, sizeof(r));
      r.type = rtm->rtm_type;
      r.dst_len = rtm->rtm_dst_len;
      r.scope = rtm->rtm_scope;
      int r_table = rtm->rtm_table;
      struct rtattr *rta = RTM_RTA(rtm);
      int rlen = (int)RTM_PAYLOAD(h);
      for (; RTA_OK(rta, rlen); rta = RTA_NEXT(rta, rlen)) {
        size_t len = RTA_PAYLOAD(rta);
        if (rta->rta_type == RTA_TABLE)
          r_table = (int)nl_rta_u32(rta);
        else if (rta->rta_type == RTA_OIF)
          r.oif = (int)nl_rta_u32(rta);
        else if (rta->rta_type == RTA_PRIORITY)
          r.metric = nl_rta_u32(rta);
        else if (rta->rta_type == RTA_DST && len <= sizeof(r.dst))
          memcpy(r.dst, RTA_DATA(rta), len);
        else if ((rta->rta_type == RTA_GATEWAY || rta->rta_type == RTA_VIA) &&
                 len <= sizeof(r.gw)) {
          r.gw_type = rta->rta_type;
          r.gw_len = (uint16_t)len;
          memcpy(r.gw, RTA_DATA(rta), len);
        } else if (rta->rta_type == RTA_METRICS && len <= sizeof(r.mx)) {
          r.mx_len = (uint16_t)len;
          memcpy(r.mx, RTA_DATA(rta), len);
        }
      }

      /* IPv6 reports lo for a route that leads nowhere */
      if (r.type != RTN_UNICAST)
        r.oif = 0;

      /* Only what we put there is ours to take out, and a dead end the kernel
       * put into the uplink's table is not ours to copy: older ones list an
       * "unreachable default" of their own in every IPv6 table. */
      struct pin_set *set;
      if (r_table == table && rtm->rtm_protocol == RTPROT_BOOT)
        set = &have;
      else if (oif && r_table == from &&
               (r.type == RTN_UNICAST ? r.oif == oif
                                      : rtm->rtm_protocol != RTPROT_KERNEL))
        set = &want;
      else
        continue;
      if (pin_add(set, &r) < 0)
        ret = -ENOMEM;
    }
  }

  /* Half a dump would delete routes that are still wanted */
  if (!ret) {
    /* Out with the old first: a new gateway has the old one's metric */
    for (int i = 0; i < have.count; i++)
      if (!pin_has(&want, &have.r[i]))
        pin_route_op(ctx, RTM_DELROUTE, family, table, &have.r[i]);
    for (int i = 0; i < want.count; i++) {
      if (pin_has(&have, &want.r[i]))
        continue;
      int err = pin_route_op(ctx, RTM_NEWROUTE, family, table, &want.r[i]);
      if (err < 0)
        ret = err;
    }
  }
  free(want.r);
  free(have.r);
  return ret;
}
