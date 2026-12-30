/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#ifndef DS_NET_NL_INTERNAL_H
#define DS_NET_NL_INTERNAL_H

/* Netlink rule attributes, not always present in the Android sysroot */
#ifndef FRA_DST
#define FRA_DST 1        /* destination address */
#define FRA_SRC 2        /* source address */
#define FRA_IIFNAME 3    /* input interface name */
#define FRA_PRIORITY 6   /* rule priority / preference */
#define FRA_FWMARK 10    /* fwmark value */
#define FRA_TABLE 15     /* extended table id */
#define FRA_FWMASK 16    /* fwmark mask */
#define FRA_UID_RANGE 20 /* uid range (kernel 4.10+; Android per-app rules) */
#define FRA_OIFNAME 17   /* output interface name */
#endif

#ifndef FR_ACT_TO_TBL
#define FR_ACT_TO_TBL 1 /* rule action: look up the referenced table */
/* rule action: answer "network unreachable" */
#define FR_ACT_UNREACHABLE 7
#endif

#ifndef FIB_RULE_INVERT
#define FIB_RULE_INVERT 0x00000002 /* rule flag: "not", match the opposite */
#endif

/* Internal constants */

#define NL_BUFSIZE 8192

struct ds_nl_ctx {
  int fd;       /* AF_NETLINK socket, protocol from nl_open() */
  uint32_t seq; /* monotonically increasing sequence number */
  pid_t pid;    /* our PID used as nl_portid */
};

/* noinline here too: see the definition in core.c for the LTO false positive */
__attribute__((noinline)) struct rtattr *nl_addattr(struct nlmsghdr *n,
                                                    int maxlen, int type,
                                                    const void *data, int dlen);
struct rtattr *nl_nest_begin(struct nlmsghdr *n, int maxlen, int type);
void nl_nest_end(struct nlmsghdr *n, struct rtattr *nest);
uint32_t nl_rta_u32(struct rtattr *rta);
int ds_nl_talk(ds_nl_ctx_t *ctx, struct nlmsghdr *req);
ds_nl_ctx_t *nl_open(int protocol);
int ds_nl_rule_op(ds_nl_ctx_t *ctx, int cmd, int family, const void *src,
                  uint8_t src_len, const void *dst, uint8_t dst_len, int table,
                  int priority);

#endif /* DS_NET_NL_INTERNAL_H */
