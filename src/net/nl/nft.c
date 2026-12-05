/*
 * Droidspaces v7 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <arpa/inet.h>
#include <endian.h>
#include <linux/netfilter.h>
#include <linux/netfilter/nf_tables.h>
#include <linux/netfilter/nfnetlink.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <sys/socket.h>

#include "internal.h"

/* On a current Linux distro the host firewall (Docker, ufw) lives in nftables
 * through iptables-nft, which keeps `iptables -I FORWARD -i X -j ACCEPT` as a
 * rule in table "filter", chain "FORWARD". Our copy of that rule in the legacy
 * x_tables does nothing against a drop there: netfilter runs every base chain
 * on a hook, an accept only ends the chain it is in, and a drop anywhere is
 * final. So the bridge ACCEPTs also go into those chains, encoded the way
 * iptables-nft encodes them (iptables 4ff53965: nft-shared.c add_iface,
 * nft.c add_counters and add_verdict), so `iptables -S` lists them and
 * `iptables -D` removes them. iptables-nft also sends NFTA_RULE_COMPAT, which
 * the kernel only reads for xt matches and targets, so it is left out. */

#define NFT_TABLE "filter"
#define NFT_TYPE(msg) ((uint16_t)((NFNL_SUBSYS_NFTABLES << 8) | (msg)))

/* Room for a batch begin, one rule of about 200 bytes and a batch end */
struct nft_buf {
  uint8_t data[1024] __attribute__((aligned(NLMSG_ALIGNTO)));
  size_t len; /* bytes taken by finished messages */
};

struct nft_find {
  const char *chain;
  const char *iface;
  uint32_t key;    /* NFT_META_IIFNAME or NFT_META_OIFNAME */
  uint64_t handle; /* the matching rule, 0 for none (handles start at 1) */
};

static struct nlmsghdr *msg_begin(struct nft_buf *b, uint16_t type,
                                  uint16_t flags, int family, uint32_t seq,
                                  uint16_t res_id) {
  struct nlmsghdr *n = (struct nlmsghdr *)(b->data + b->len);
  struct nfgenmsg *g = NLMSG_DATA(n);
  memset(n, 0, NLMSG_LENGTH(sizeof(*g)));
  n->nlmsg_len = NLMSG_LENGTH(sizeof(*g));
  n->nlmsg_type = type;
  n->nlmsg_flags = (uint16_t)(NLM_F_REQUEST | flags);
  n->nlmsg_seq = seq;
  g->nfgen_family = (uint8_t)family;
  g->version = NFNETLINK_V0;
  g->res_id = htons(res_id);
  return n;
}

/* Room left for the message being built, as nl_addattr() counts it */
static int room(const struct nft_buf *b) {
  return (int)(sizeof(b->data) - b->len);
}

static void msg_end(struct nft_buf *b, const struct nlmsghdr *n) {
  b->len += NLMSG_ALIGN(n->nlmsg_len);
}

static void put_str(struct nlmsghdr *n, int max, int type, const char *s) {
  nl_addattr(n, max, type, s, (int)strlen(s) + 1);
}

/* nftables carries every integer in network byte order */
static void put_be32(struct nlmsghdr *n, int max, int type, uint32_t v) {
  v = htonl(v);
  nl_addattr(n, max, type, &v, sizeof(v));
}

static struct rtattr *nest(struct nlmsghdr *n, int max, int type) {
  return nl_nest_begin(n, max, NLA_F_NESTED | type);
}

static struct rtattr *expr_begin(struct nlmsghdr *n, int max, const char *name,
                                 struct rtattr **elem) {
  *elem = nest(n, max, NFTA_LIST_ELEM);
  put_str(n, max, NFTA_EXPR_NAME, name);
  return nest(n, max, NFTA_EXPR_DATA);
}

static void expr_end(struct nlmsghdr *n, struct rtattr *elem,
                     struct rtattr *data) {
  nl_nest_end(n, data);
  nl_nest_end(n, elem);
}

/* -I <chain> -i|-o <iface> -j ACCEPT: meta, cmp, counter, immediate */
static void put_rule(struct nlmsghdr *n, int max, const struct nft_find *f) {
  struct rtattr *elem, *data, *value, *verdict;

  put_str(n, max, NFTA_RULE_TABLE, NFT_TABLE);
  put_str(n, max, NFTA_RULE_CHAIN, f->chain);
  struct rtattr *exprs = nest(n, max, NFTA_RULE_EXPRESSIONS);

  data = expr_begin(n, max, "meta", &elem);
  put_be32(n, max, NFTA_META_KEY, f->key);
  put_be32(n, max, NFTA_META_DREG, NFT_REG_1);
  expr_end(n, elem, data);

  /* The name with its NUL: an exact match, not iptables' "ds-br+" prefix */
  data = expr_begin(n, max, "cmp", &elem);
  put_be32(n, max, NFTA_CMP_SREG, NFT_REG_1);
  put_be32(n, max, NFTA_CMP_OP, NFT_CMP_EQ);
  value = nest(n, max, NFTA_CMP_DATA);
  put_str(n, max, NFTA_DATA_VALUE, f->iface);
  nl_nest_end(n, value);
  expr_end(n, elem, data);

  data = expr_begin(n, max, "counter", &elem);
  expr_end(n, elem, data);

  data = expr_begin(n, max, "immediate", &elem);
  put_be32(n, max, NFTA_IMMEDIATE_DREG, NFT_REG_VERDICT);
  value = nest(n, max, NFTA_IMMEDIATE_DATA);
  verdict = nest(n, max, NFTA_DATA_VERDICT);
  put_be32(n, max, NFTA_VERDICT_CODE, NF_ACCEPT);
  nl_nest_end(n, verdict);
  nl_nest_end(n, value);
  expr_end(n, elem, data);

  nl_nest_end(n, exprs);
}

/* The attribute of this type inside a nest, NULL-safe so lookups chain */
static struct rtattr *child(struct rtattr *nest_attr, int type) {
  if (!nest_attr)
    return NULL;
  int len = (int)RTA_PAYLOAD(nest_attr);
  for (struct rtattr *a = RTA_DATA(nest_attr); RTA_OK(a, len);
       a = RTA_NEXT(a, len))
    if ((a->rta_type & NLA_TYPE_MASK) == type)
      return a;
  return NULL;
}

static int is_str(struct rtattr *a, const char *s) {
  size_t len = strlen(s) + 1;
  return a && (size_t)RTA_PAYLOAD(a) == len && !memcmp(RTA_DATA(a), s, len);
}

static int be32_is(struct rtattr *nest_attr, int type, uint32_t want) {
  struct rtattr *a = child(nest_attr, type);
  return a && RTA_PAYLOAD(a) == sizeof(uint32_t) &&
         ntohl(nl_rta_u32(a)) == want;
}

/* Exactly what put_rule() writes, counter optional, nothing else */
static int is_our_rule(struct rtattr *exprs, const struct nft_find *f) {
  int step = 0, len = (int)RTA_PAYLOAD(exprs);
  for (struct rtattr *e = RTA_DATA(exprs); RTA_OK(e, len);
       e = RTA_NEXT(e, len)) {
    struct rtattr *name = child(e, NFTA_EXPR_NAME);
    struct rtattr *data = child(e, NFTA_EXPR_DATA);
    if (step == 0 && is_str(name, "meta") &&
        be32_is(data, NFTA_META_KEY, f->key) &&
        be32_is(data, NFTA_META_DREG, NFT_REG_1))
      step = 1;
    else if (step == 1 && is_str(name, "cmp") &&
             be32_is(data, NFTA_CMP_SREG, NFT_REG_1) &&
             be32_is(data, NFTA_CMP_OP, NFT_CMP_EQ) &&
             is_str(child(child(data, NFTA_CMP_DATA), NFTA_DATA_VALUE),
                    f->iface))
      step = 2;
    else if (step == 2 && is_str(name, "counter"))
      continue;
    else if (step == 2 && is_str(name, "immediate") &&
             be32_is(data, NFTA_IMMEDIATE_DREG, NFT_REG_VERDICT) &&
             be32_is(child(child(data, NFTA_IMMEDIATE_DATA), NFTA_DATA_VERDICT),
                     NFTA_VERDICT_CODE, NF_ACCEPT))
      step = 3;
    else
      return 0;
  }
  return step == 3;
}

static void find_cb(struct nlmsghdr *h, struct nft_find *f) {
  if (f->handle || h->nlmsg_type != NFT_TYPE(NFT_MSG_NEWRULE))
    return;

  struct rtattr *table = NULL, *chain = NULL, *handle = NULL, *exprs = NULL;
  int len = (int)h->nlmsg_len - (int)NLMSG_LENGTH(sizeof(struct nfgenmsg));
  struct rtattr *a = (struct rtattr *)((uint8_t *)NLMSG_DATA(h) +
                                       NLMSG_ALIGN(sizeof(struct nfgenmsg)));
  for (; RTA_OK(a, len); a = RTA_NEXT(a, len)) {
    switch (a->rta_type & NLA_TYPE_MASK) {
    case NFTA_RULE_TABLE:
      table = a;
      break;
    case NFTA_RULE_CHAIN:
      chain = a;
      break;
    case NFTA_RULE_HANDLE:
      handle = a;
      break;
    case NFTA_RULE_EXPRESSIONS:
      exprs = a;
      break;
    }
  }

  /* The dump is filtered by table and chain, but kernels before that filter
   * existed send the whole family */
  if (is_str(table, NFT_TABLE) && is_str(chain, f->chain) && handle &&
      RTA_PAYLOAD(handle) == sizeof(uint64_t) && exprs &&
      is_our_rule(exprs, f)) {
    uint64_t v;
    memcpy(&v, RTA_DATA(handle), sizeof(v));
    f->handle = be64toh(v);
  }
}

static int nft_send(ds_nl_ctx_t *ctx, const struct nft_buf *b) {
  return send(ctx->fd, b->data, b->len, 0) < 0 ? -errno : 0;
}

/* Read the replies to messages first..last. An error for any of them ends it;
 * so do the ack for last, NLMSG_DONE, and the single reply to a plain GET.
 * Dump parts go to find_cb() when f is given. */
static int nft_recv(ds_nl_ctx_t *ctx, uint32_t first, uint32_t last,
                    struct nft_find *f) {
  uint8_t buf[NL_BUFSIZE] __attribute__((aligned(NLMSG_ALIGNTO)));
  for (;;) {
    ssize_t n = recv(ctx->fd, buf, sizeof(buf), 0);
    if (n < 0) {
      if (errno == EINTR)
        continue;
      return -errno;
    }
    for (struct nlmsghdr *h = (struct nlmsghdr *)buf; NLMSG_OK(h, (uint32_t)n);
         h = NLMSG_NEXT(h, n)) {
      if (h->nlmsg_seq < first || h->nlmsg_seq > last)
        continue;
      if (h->nlmsg_type == NLMSG_ERROR) {
        struct nlmsgerr *err = NLMSG_DATA(h);
        if (err->error || h->nlmsg_seq == last)
          return err->error;
        continue;
      }
      if (h->nlmsg_type == NLMSG_DONE)
        return 0;
      if (f)
        find_cb(h, f);
      if (!(h->nlmsg_flags & NLM_F_MULTI))
        return 0;
    }
  }
}

/* 0 when the chain is there. -ENOENT for a missing table or chain,
 * -EAFNOSUPPORT for nf_tables without this family, and -EINVAL from nfnetlink
 * when there is no nftables subsystem even after it tried to load one (4.9 and
 * 5.15 nfnetlink_rcv_msg; this message is fixed, so it is never malformed). */
static int chain_lookup(ds_nl_ctx_t *ctx, int nfproto, const char *chain) {
  struct nft_buf b = {.len = 0};
  uint32_t seq = ++ctx->seq;
  struct nlmsghdr *n =
      msg_begin(&b, NFT_TYPE(NFT_MSG_GETCHAIN), 0, nfproto, seq, 0);
  put_str(n, room(&b), NFTA_CHAIN_TABLE, NFT_TABLE);
  put_str(n, room(&b), NFTA_CHAIN_NAME, chain);
  msg_end(&b, n);
  int ret = nft_send(ctx, &b);
  return ret < 0 ? ret : nft_recv(ctx, seq, seq, NULL);
}

/* 1 with f->handle set, 0 when the chain holds no such rule, < 0 on error */
static int find_rule(ds_nl_ctx_t *ctx, int nfproto, struct nft_find *f) {
  struct nft_buf b = {.len = 0};
  uint32_t seq = ++ctx->seq;
  struct nlmsghdr *n =
      msg_begin(&b, NFT_TYPE(NFT_MSG_GETRULE), NLM_F_DUMP, nfproto, seq, 0);
  put_str(n, room(&b), NFTA_RULE_TABLE, NFT_TABLE);
  put_str(n, room(&b), NFTA_RULE_CHAIN, f->chain);
  msg_end(&b, n);

  f->handle = 0;
  int ret = nft_send(ctx, &b);
  if (ret == 0)
    ret = nft_recv(ctx, seq, seq, f);
  return ret < 0 ? ret : f->handle != 0;
}

/* NEWRULE and DELRULE are only taken inside a batch */
static int nft_write(ds_nl_ctx_t *ctx, int nfproto, int msg,
                     const struct nft_find *f) {
  struct nft_buf b = {.len = 0};
  uint32_t first = ++ctx->seq, seq = ++ctx->seq, end = ++ctx->seq;

  struct nlmsghdr *n = msg_begin(&b, NFNL_MSG_BATCH_BEGIN, 0, AF_UNSPEC, first,
                                 NFNL_SUBSYS_NFTABLES);
  msg_end(&b, n);

  /* NEWRULE with neither NLM_F_APPEND nor a position goes to the top of the
   * chain, ahead of the jump to Docker's or ufw's own chains */
  n = msg_begin(&b, NFT_TYPE(msg),
                NLM_F_ACK | (msg == NFT_MSG_NEWRULE ? NLM_F_CREATE : 0),
                nfproto, seq, 0);
  if (msg == NFT_MSG_NEWRULE) {
    put_rule(n, room(&b), f);
  } else {
    uint64_t handle = htobe64(f->handle);
    put_str(n, room(&b), NFTA_RULE_TABLE, NFT_TABLE);
    put_str(n, room(&b), NFTA_RULE_CHAIN, f->chain);
    nl_addattr(n, room(&b), NFTA_RULE_HANDLE, &handle, sizeof(handle));
  }
  msg_end(&b, n);

  n = msg_begin(&b, NFNL_MSG_BATCH_END, 0, AF_UNSPEC, end,
                NFNL_SUBSYS_NFTABLES);
  msg_end(&b, n);

  int ret = nft_send(ctx, &b);
  return ret < 0 ? ret : nft_recv(ctx, first, seq, NULL);
}

/* Set once the kernel shows it has no nf_tables at all. Each request would
 * otherwise send the kernel to modprobe again, and the route monitor probes
 * every 1.5 s. A missing table or chain is never cached: Docker may create
 * one after the container is up. */
static int nft_absent;

int ds_nft_iface_accept(int op, int family, const char *chain,
                        const char *iface, int is_out) {
  /* Android's firewall is netd's, in the legacy tables, with no iptables-nft
   * chains to find */
  if (is_android() || nft_absent || !iface || !iface[0])
    return -ENOENT;

  int nfproto = (family == AF_INET6) ? NFPROTO_IPV6 : NFPROTO_IPV4;
  ds_nl_ctx_t *ctx = nl_open(NETLINK_NETFILTER);
  if (!ctx) {
    if (errno != EPROTONOSUPPORT) /* EPROTONOSUPPORT: no nfnetlink */
      return -errno;
    nft_absent = 1;
    return -ENOENT;
  }

  struct nft_find f = {chain, iface,
                       is_out ? NFT_META_OIFNAME : NFT_META_IIFNAME, 0};
  int ret = chain_lookup(ctx, nfproto, chain);
  if (ret == -EINVAL)
    nft_absent = 1;
  if (ret == -EINVAL || ret == -EAFNOSUPPORT)
    ret = -ENOENT;
  if (ret < 0)
    goto out;

  /* Two monitors that both find the rule missing can both insert it; REMOVE
   * takes every copy, so a duplicate lives no longer than the container */
  ret = find_rule(ctx, nfproto, &f);
  if (op == DS_NFT_ENSURE && ret == 0) {
    ret = nft_write(ctx, nfproto, NFT_MSG_NEWRULE, &f);
    if (ret == 0)
      ret = 1;
  } else if (op == DS_NFT_REMOVE) {
    /* Every copy: iptables -I by hand makes the same rule */
    while (ret == 1 &&
           (ret = nft_write(ctx, nfproto, NFT_MSG_DELRULE, &f)) == 0)
      ret = find_rule(ctx, nfproto, &f);
  }

out:
  ds_nl_close(ctx);
  return ret;
}
