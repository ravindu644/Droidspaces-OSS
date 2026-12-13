/*
 * Droidspaces v7 - High-performance Container Runtime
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
 * Applied unconditionally to all kernels and all modes.
 */
int ds_seccomp_apply_minimal(int privileged_mask, int sandboxing_allowed) {
  /* noseccomp: skip everything, 32-bit binaries must work */
  if (privileged_mask & DS_PRIV_NOSEC)
    return 0;

  static struct sock_filter filter[74];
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
   * 9. CVE-2026-31431 ("Copy Fail") - mitigation layer 2.
   *
   * Block socket(AF_ALG, ...) - the mandatory first step of the exploit.
   * AF_ALG == 38.  The filter must reload the syscall number after the
   * argument-inspecting unshare/clone blocks above (those leave the acc
   * pointing at args[0]).  Pattern mirrors the unshare handler above.
   *
   * Instruction budget: JEQ/socket(5) + JEQ/arg(4) = 6 insns.
   * filter[] was sized to 74 to accommodate this.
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
  /* 9b. KernelSU magic-reboot fd-install suppression.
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
   * 10. Block host clock modification syscalls.
   *
   * CAP_SYS_TIME dropped from the bounding set is insufficient: the kernel
   * checks the capability against the *initial* user namespace, and
   * Droidspaces containers run as real root without a user namespace, so
   * the check passes even after the bounding-set drop.  Seccomp is the
   * only reliable barrier.
   *
   * Blocked: settimeofday, adjtimex, clock_settime, clock_adjtime,
   *          clock_settime64 (32-bit ARM compat, ifdef-guarded).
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

  /*
   * 11. mknod/mknodat, block and char devices only.
   *
   * The container /dev is built by setup_dev() from the host's own table, so a
   * process inside has no reason to create device nodes.  One that can, can
   * reach hardware the config never exposed: the raw block device behind its
   * own rootfs is the obvious one.
   *
   * Denying the syscall outright is not an option.  mkfifo(3), dpkg and rpm
   * maintainer scripts, Wine creating a prefix and systemd-tmpfiles all reach
   * mknod for a FIFO or a regular file, and mode 0 is what those paths pass
   * when they mean "plain file".  So the filter reads the mode argument and
   * returns EPERM only when S_IFMT says S_IFBLK or S_IFCHR.  FIFO, regular
   * file, socket and mode 0 fall through to ALLOW, and the kernel applies its
   * own checks to whatever is left.
   *
   * mode is args[1] for mknod(path, mode, dev) and args[2] for
   * mknodat(dirfd, path, mode, dev).  aarch64 has no __NR_mknod at all, only
   * mknodat, hence the guard.
   *
   * Jump offsets, both blocks identical: the leading JEQ skips 6 to land on
   * the LD nr that closes the block, S_IFBLK jumps 1 onto the RET, S_IFCHR
   * falls onto it and jumps 1 over it.  This costs 15 instructions on x86_64
   * and 8 on aarch64, which takes the worst case to 65 of the 74 slots.
   */
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
#ifdef __NR_mknod
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_mknod, 0, 6);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[1]));
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_ALU | BPF_AND | BPF_K, S_IFMT);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                S_IFBLK, 1, 0);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                S_IFCHR, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
#endif
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                __NR_mknodat, 0, 6);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, args[2]));
  filter[curr++] =
      (struct sock_filter)BPF_STMT(BPF_ALU | BPF_AND | BPF_K, S_IFMT);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                S_IFBLK, 1, 0);
  filter[curr++] = (struct sock_filter)BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K,
                                                S_IFCHR, 0, 1);
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_RET | BPF_K, SECCOMP_RET_ERRNO | (EPERM & SECCOMP_RET_DATA));
  filter[curr++] = (struct sock_filter)BPF_STMT(
      BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));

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
 * magic reboot() its ioctl needs. Capabilities are dropped after this. */
void ds_seccomp_harden(const struct ds_config *cfg) {
  ds_ksu_neutralize_root_escape();
  ds_seccomp_apply_minimal(cfg->privileged_mask, cfg->sandboxing_allowed);
  ds_seccomp_keyring_shim(cfg->privileged_mask);
}
