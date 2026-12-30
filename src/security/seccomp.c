/*
 * Droidspaces v8 - High-performance Container Runtime
 *
 * Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

#include "droidspaces.h"
#include <linux/audit.h>
#include <linux/filter.h>
#include <linux/if_alg.h>
#include <linux/seccomp.h>
#include <stddef.h>
#include <sys/prctl.h>

#include "internal.h"

/* KernelSU container-escape hardening constants.
 *
 * KSU installs its [ksu_driver] anon fd via a kprobe on reboot(): when
 * reboot() is called with the magic pair (0xDEADBEEF, 0xCAFEBABE) it
 * returns -EINVAL (bad magic, as far as the kernel is concerned) but a
 * task_work callback installs the fd as a side effect.  That fd is the
 * only handle for issuing KSU ioctls, including GRANT_ROOT - the
 * container-escape primitive that installs full-root creds and disables
 * seccomp.  The ioctl below (only_root perm) sets TIF_KSU_DISABLE_ESCAPE_
 * WITH_ROOT on the calling thread so escape_with_root_profile() aborts. */
#define DS_KSU_INSTALL_MAGIC1 0xDEADBEEFu
#define DS_KSU_INSTALL_MAGIC2 0xCAFEBABEu
#define DS_KSU_IOCTL_DISABLE_ESCAPE_TO_ROOT _IO('K', 21)

/* Android System Call Filtering (Seccomp) */

/**
 * ds_seccomp_apply_minimal()
 *
 * Blocks direct host kernel takeover vectors (module loading, kexec).
 * Applied to all kernels and all modes, except --privileged=noseccomp.
 */
int ds_seccomp_apply_minimal(int privileged_mask, int sandboxing_allowed,
                             int unprivileged) {
  /* noseccomp: skip everything, 32-bit binaries must work */
  if (privileged_mask & DS_PRIV_NOSEC)
    return 0;

  static struct sock_filter filter[80];
  int curr = 0;

  /* 1. Validate Architecture */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, arch));
#if defined(__aarch64__)
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                AUDIT_ARCH_AARCH64, 1, 0);
#elif defined(__x86_64__)
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                AUDIT_ARCH_X86_64, 1, 0);
#elif defined(__arm__)
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                AUDIT_ARCH_ARM, 1, 0);
#elif defined(__i386__)
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                AUDIT_ARCH_I386, 1, 0);
#elif defined(__riscv) && __riscv_xlen == 64
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                AUDIT_ARCH_RISCV64, 1, 0);
#endif
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);

  /* 2. Load syscall number */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));

#if defined(__x86_64__)
  /* 3. Block x32 ABI */
  filter[curr++] =
      (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JGE | BPF_K, 0x40000000, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);
#endif

  /* 4. Kernel module loading */
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_init_module, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_finit_module, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_delete_module, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);

  /* 5. kexec */
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_kexec_load, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);
#ifdef __NR_kexec_file_load
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_kexec_file_load, 0, 1);
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_KILL_PROCESS);
#endif

  if (!sandboxing_allowed) {
#ifdef __NR_clone3
    /* 6. Block clone3 */
    filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                  __NR_clone3, 0, 1);
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (ENOSYS & SECCOMP_RET_DATA));
#endif

    /* 7. unshare(CLONE_NEWUSER) */
    filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                  __NR_unshare, 0, 4);
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[0]));
    filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JSET | BPF_K,
                                                  0x10000000, 0, 1);
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));

    /* 8. clone(CLONE_NEWUSER) */
    filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                  __NR_clone, 0, 3);
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[0]));
    filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JSET | BPF_K,
                                                  0x10000000, 0, 1);
    filter[curr++] = (struct sock_filter)BPF_STMT(
        BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
  }
  /*
   * 9. CVE-2026-31431 ("Copy Fail").
   *
   * Block socket(AF_ALG, ...) - the mandatory first step of the exploit.
   * AF_ALG == 38.  The filter must reload the syscall number after the
   * argument-inspecting clone block above (it leaves the acc pointing at
   * args[0]).  Pattern mirrors the unshare handler above.
   */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_socket, 0, 4);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[0]));
  filter[curr++] =
      (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, AF_ALG, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
  /* Reload nr for any rules that follow this block. */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
  /* 10. KernelSU magic-reboot fd-install suppression.
   *
   * KSU hooks reboot() via kprobe and, when invoked with the magic pair
   * (0xDEADBEEF, 0xCAFEBABE), installs an anonymous [ksu_driver] fd -
   * the only handle for KSU ioctls, including GRANT_ROOT, which installs
   * full-root creds and disables seccomp (the container-escape primitive).
   * Deny reboot() only when BOTH args match the KSU magic; every other
   * reboot() (already gated by CAP_SYS_BOOT in-kernel) is unaffected, and
   * wrong-magic reboot() already returns -EINVAL anyway.
   *
   * Pairs with ds_ksu_neutralize_root_escape(), which must run BEFORE this
   * filter is applied (it obtains its fd through this same magic reboot). */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_reboot, 0, 6);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[0]));
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                DS_KSU_INSTALL_MAGIC1, 0, 3);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[1]));
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                DS_KSU_INSTALL_MAGIC2, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
  /* Reload nr for any rules that follow this block. */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
  /*
   * 11. Block host clock modification syscalls.
   *
   * caps.c does not drop CAP_SYS_TIME, and without --unprivileged the
   * container's root is the host's own, so the kernel would let it set the
   * host's clock.  Seccomp is the only barrier.
   *
   * Blocked: settimeofday, adjtimex, clock_settime, clock_adjtime, and on
   * 32-bit builds their 64-bit twins and stime. musl has names of its own
   * there for the old settimeofday and clock_settime (_time32 and 32), and
   * the plain ones are not defined.
   * TZ changes (/etc/localtime, TZ env) are pure userspace and unaffected.
   */
#ifdef __NR_settimeofday
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_settimeofday, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_adjtimex
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_adjtimex, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_clock_settime
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_clock_settime, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_clock_adjtime
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_clock_adjtime, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_clock_settime64
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_clock_settime64, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_clock_adjtime64
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_clock_adjtime64, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_settimeofday_time32
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_settimeofday_time32, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_clock_settime32
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_clock_settime32, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif
#ifdef __NR_stime
  filter[curr++] =
      (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, __NR_stime, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
#endif

  /*
   * 12. Unprivileged mode: what a user namespace does not already refuse.
   *
   * There the kernel checks most of what is dangerous against the host's
   * capabilities, which the container's root does not have. These three
   * are left to sysctls instead: the host's kernel log with
   * dmesg_restrict=0 (Android's default), unprivileged BPF, and
   * perf_event_open under a lax perf_event_paranoid. systemd-nspawn and
   * Docker refuse the same three without CAP_SYSLOG, CAP_BPF and
   * CAP_PERFMON; mount, namespaces and keyrings stay, systemd and procd
   * need them. A privileged container's root is the host's own and keeps
   * them. 6 insns, inside filter[]'s 80.
   */
  if (unprivileged) {
    static const int unpriv_denied[] = {__NR_syslog, __NR_bpf,
                                        __NR_perf_event_open};
    for (size_t i = 0; i < sizeof(unpriv_denied) / sizeof(*unpriv_denied);
         i++) {
      filter[curr++] = (struct sock_filter)BPF_JUMP(
          BPF_JMP | BPF_JEQ | BPF_K, (unsigned)unpriv_denied[i], 0, 1);
      filter[curr++] = (struct sock_filter)BPF_STMT(
          BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
    }
  }

  /* Allow everything else */
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_ALLOW);

  struct sock_fprog prog = {
      .len = (unsigned short)curr,
      .filter = filter,
  };

  if (prctl(PR_SET_SECCOMP, SECCOMP_MODE_FILTER, &prog) < 0) {
    ds_warn("[SEC] Failed to apply minimal seccomp filter: %s",
            strerror(errno));
    return -1;
  }
  return 0;
}

void ds_ksu_neutralize_root_escape(void) {
  int fd = -1;
  /* KSU kprobes reboot(); with the magic pair it returns -EINVAL but a
   * task_work callback installs the [ksu_driver] fd.  On non-KSU kernels
   * this is just an -EINVAL reboot() and fd stays -1. */
  long ret = syscall(__NR_reboot, DS_KSU_INSTALL_MAGIC1, DS_KSU_INSTALL_MAGIC2,
                     0, &fd);
  (void)ret;
  if (fd < 0)
    return; /* KSU not present or no fd installed */

  /* Mark this thread so escape_with_root_profile() aborts for it
   * (KSU_IOCTL_DISABLE_ESCAPE_TO_ROOT, perm: only_root). */
  if (ioctl(fd, DS_KSU_IOCTL_DISABLE_ESCAPE_TO_ROOT, 0) == 0)
    ds_log("[SEC] escape_with_root disabled for pid %d", (int)getpid());
  /* fd is O_CLOEXEC, but drop it explicitly before any exec so it can
   * never be reused by a descendant for GRANT_ROOT. */
  close(fd);
}

/* The seccomp half of the hardening every process that enters a container
 * gets: init at boot, and each enter and run, which arrive by setns and
 * inherit nothing from init. KSU goes first, because the filter denies the
 * magic reboot() its ioctl needs. Capabilities are dropped after this.
 *
 * -1 when an unprivileged container would go without the filter: the caller
 * stops there. A privileged one goes on with the warning, as a kernel built
 * without seccomp filters has always run it. */
int ds_seccomp_harden(const struct ds_config *cfg) {
  ds_ksu_neutralize_root_escape();
  int r = ds_seccomp_apply_minimal(cfg->privileged_mask,
                                   cfg->sandboxing_allowed, cfg->unprivileged);
  if (r < 0 && cfg->unprivileged) {
    ds_error("Unprivileged mode needs a kernel with seccomp filters "
             "(CONFIG_SECCOMP_FILTER).");
    return -1;
  }
  ds_seccomp_keyring_shim(cfg->privileged_mask);
  return 0;
}
