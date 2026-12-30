<!--
title: 内核配置
section: Guides
order: 2
desc: 如何构建支持 Droidspaces 的 Android 内核：非 GKI 和 GKI 内核所需的配置选项与补丁，以及如何检查结果。
keywords: kernel, configuration, droidspaces, android, compile, gki, nongki, patches, compatibility, kabi
-->

# 内核配置

Droidspaces 需要一些多数 Android 原厂内核没有启用的内核特性：PID 和 IPC 命名空间、一些网络组件以及 devtmpfs。本页列出了构建具备这些特性的内核所需的选项和补丁。支持的最旧内核是 3.10。

如果你从未编译过 Android 内核，请先从 [Android 内核教程](https://github.com/ravindu644/Android-Kernel-Tutorials)开始，并先查看[社区支持的设备](./community-supported-devices.md)页面：可能已经有人为你的手机构建好了内核。

这些步骤在非 GKI 内核（4.19 及更早）和 GKI 内核（5.4 及更新）之间有所不同。

## 非 GKI 内核（3.18 到 4.19）

这些内核可以直接接受这些选项，没有需要保护的 ABI。共四步。

### 第 1 步：必需选项

把这些加入你设备的 defconfig，或保留为 fragment 并在构建时合并：

```makefile
# Droidspaces kernel options for non-GKI kernels
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>

# IPC
CONFIG_SYSCTL=y
CONFIG_SYSVIPC=y
CONFIG_POSIX_MQUEUE=y

# Namespaces
CONFIG_NAMESPACES=y
CONFIG_PID_NS=y
CONFIG_UTS_NS=y
CONFIG_IPC_NS=y

# System call filter
CONFIG_SECCOMP=y
CONFIG_SECCOMP_FILTER=y

# Cgroups
CONFIG_CGROUPS=y
CONFIG_CGROUP_DEVICE=y
CONFIG_CGROUP_SCHED=y
CONFIG_FAIR_GROUP_SCHED=y
CONFIG_CGROUP_FREEZER=y
CONFIG_CGROUP_NET_PRIO=y

# Optional: memory, swap, CPU and process limits, pinning to cores, CPU usage
CONFIG_MEMCG=y
CONFIG_MEMCG_SWAP=y
CONFIG_CFS_BANDWIDTH=y
CONFIG_CGROUP_PIDS=y
CONFIG_CPUSETS=y
CONFIG_CGROUP_CPUACCT=y

# Hardware access
CONFIG_DEVTMPFS=y

# Volatile mode
CONFIG_OVERLAY_FS=y

# NixOS
CONFIG_TMPFS_POSIX_ACL=y
CONFIG_TMPFS_XATTR=y

# Firmware loading
CONFIG_FW_LOADER=y
CONFIG_FW_LOADER_USER_HELPER=y
CONFIG_FW_LOADER_COMPRESS=y

# Network isolation: the NAT, gateway and none modes
CONFIG_NET_NS=y
CONFIG_VETH=y
CONFIG_BRIDGE=y
CONFIG_NETFILTER=y
CONFIG_BRIDGE_NETFILTER=y
CONFIG_NETFILTER_ADVANCED=y
CONFIG_NF_CONNTRACK=y
CONFIG_IP_NF_IPTABLES=y
CONFIG_IP_NF_FILTER=y
CONFIG_NF_NAT=y
CONFIG_NF_TABLES=y
CONFIG_IP_NF_TARGET_MASQUERADE=y
CONFIG_NETFILTER_XT_TARGET_MASQUERADE=y
CONFIG_NETFILTER_XT_TARGET_TCPMSS=y
CONFIG_NETFILTER_XT_MATCH_ADDRTYPE=y
CONFIG_NF_CONNTRACK_NETLINK=y
CONFIG_NF_NAT_REDIRECT=y
CONFIG_IP_ADVANCED_ROUTER=y
CONFIG_IP_MULTIPLE_TABLES=y

# The same on older kernels, where these are separate options
CONFIG_NF_CONNTRACK_IPV4=y
CONFIG_NF_NAT_IPV4=y
CONFIG_IP_NF_NAT=y

# Optional: IPv6 in NAT mode
CONFIG_IPV6=y
CONFIG_IPV6_MULTIPLE_TABLES=y
CONFIG_IP6_NF_IPTABLES=y
CONFIG_IP6_NF_FILTER=y
CONFIG_IP6_NF_MANGLE=y
CONFIG_IP6_NF_NAT=y
CONFIG_IP6_NF_TARGET_MASQUERADE=y

# The same on older kernels
CONFIG_NF_CONNTRACK_IPV6=y
CONFIG_NF_NAT_IPV6=y

# Optional: macvlan mode
CONFIG_MACVLAN=y

# Must be off, or containers have no internet
CONFIG_ANDROID_PARANOID_NETWORK=n

# Unprivileged containers, Allow sandboxing and Docker
CONFIG_USER_NS=y
```

<a id="step-2-firewall-support-optional"></a>

### 第 2 步：防火墙支持（可选）

只有在容器内运行 UFW 或 Fail2Ban 时才需要，例如[家庭服务器配方](./Cool-things-you-can-do.md#把手机变成随处可访问的家庭服务器)：

```makefile
# UFW and Fail2Ban
CONFIG_NETFILTER_XT_MATCH_COMMENT=y
CONFIG_NETFILTER_XT_MATCH_STATE=y
CONFIG_NETFILTER_XT_MATCH_CONNTRACK=y
CONFIG_NETFILTER_XT_MATCH_MULTIPORT=y
CONFIG_NETFILTER_XT_MATCH_HL=y
CONFIG_IP_NF_TARGET_REJECT=y
CONFIG_IP6_NF_TARGET_REJECT=y
CONFIG_NETFILTER_XT_TARGET_LOG=y
CONFIG_IP_NF_TARGET_ULOG=y
CONFIG_NETFILTER_XT_MATCH_RECENT=y
CONFIG_NETFILTER_XT_MATCH_LIMIT=y
CONFIG_NETFILTER_XT_MATCH_HASHLIMIT=y
CONFIG_NETFILTER_XT_MATCH_OWNER=y
CONFIG_NETFILTER_XT_MATCH_PKTTYPE=y
CONFIG_NETFILTER_XT_MATCH_MARK=y
CONFIG_NETFILTER_XT_TARGET_MARK=y
CONFIG_IP_SET=y
CONFIG_IP_SET_HASH_IP=y
CONFIG_IP_SET_HASH_NET=y
CONFIG_NETFILTER_XT_SET=y
CONFIG_NETFILTER_NETLINK_QUEUE=y
CONFIG_NETFILTER_NETLINK_LOG=y
CONFIG_NETFILTER_XT_TARGET_NFLOG=y
```

### 第 3 步：补丁

应用 [Documentation/resources/kernel-patches/non-GKI](../resources/kernel-patches/non-GKI/) 下的所有补丁：

```bash
patch -p1 < /path/to/patchfile.patch
```

### 第 4 步：构建、刷入、检查

按你设备的常规方式构建并刷入，然后打开 Droidspaces 应用，依次进入 **设置**、**要求**、**检查要求**。`[MUST HAVE]` 下的所有项都应该通过，`[RECOMMENDED]` 下凡是你的内核版本足够新的项也应该通过：**Cgroup v2 support** 需要 4.5，**Cgroup namespace** 需要 4.6，**New mount API** 需要 5.2，**Owner-mapped bind mounts** 需要 5.12。

## GKI 内核（5.4 及更新）

Google 的 Generic Kernel Image 保持固定的内核 ABI，以便针对原厂内核构建的厂商模块继续加载。Droidspaces 需要的若干选项 `CONFIG_SYSVIPC`、`CONFIG_IPC_NS` 和 `CONFIG_POSIX_MQUEUE` 会向核心结构体添加字段并改变 ABI。直接开启它们，厂商模块会拒绝加载，手机就会无限重启。下面的补丁把这些字段移入 ABI 已经预留的填充区，因此可以在不改变任何偏移的情况下开启这些选项。

### 第 1 步：kABI 补丁

> [!IMPORTANT]
>
> 这些补丁不是可选的。没有对应你内核版本的补丁，开启 IPC 选项会让设备无限重启。

- **5.4 到 6.6：** 应用 [kernel-patches/GKI/below-kernel-6.12](../resources/kernel-patches/GKI/below-kernel-6.12/) 中的 SYSVIPC 补丁。先试 `001.GKI-below-6.12-fix_sysvipc_kabi_6_7_8.patch`；如果设备无限重启，再试同一目录下使用不同填充槽的替代补丁。
- **5.10 及更旧：** 还要应用同一目录下的 `002.5.10_or_lower_use_android_abi_padding_for_posix_mqueue.patch`。
- **6.12 及更新：** 应用 [kernel-patches/GKI/kernel-6.12](../resources/kernel-patches/GKI/kernel-6.12/) 中的补丁。

```bash
patch -p1 < /path/to/patchfile.patch
```

### 第 2 步：修改 GKI defconfig

直接编辑 `arch/arm64/configs/gki_defconfig`，而不是添加 fragment。对下面每个选项，在文件中找到它：把 `# CONFIG_X is not set` 改成 `CONFIG_X=y`，如果已经是开启状态就保持不动，如果不存在就添加到末尾。

> [!WARNING]
>
> 配合第 1 步的补丁，这些选项是 ABI 安全的。不要开启这之外的任何选项。末尾的两个资源限制选项是有意注释掉的；在改动它们之前，请先阅读 [GKI 上的 CPU 和进程限制](#cpu-and-process-limits-on-gki)。

```makefile
# Droidspaces kernel options for GKI kernels
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>

# Only together with the kABI patches from the guide. Without them the phone bootloops.

# IPC
CONFIG_SYSVIPC=y
CONFIG_POSIX_MQUEUE=y

# Namespaces
CONFIG_IPC_NS=y
CONFIG_PID_NS=y

# Hardware access
CONFIG_DEVTMPFS=y

# NAT mode
CONFIG_NETFILTER_XT_MATCH_ADDRTYPE=y

# Everything below is optional

# Unprivileged containers, Allow sandboxing and Docker
CONFIG_USER_NS=y

# IPv6 in NAT mode
CONFIG_IP6_NF_NAT=y
CONFIG_IP6_NF_TARGET_MASQUERADE=y

# Macvlan mode
CONFIG_MACVLAN=y

# UFW
CONFIG_IP_NF_TARGET_REJECT=y
CONFIG_IP6_NF_TARGET_REJECT=y
CONFIG_NETFILTER_XT_TARGET_LOG=y
CONFIG_NETFILTER_XT_MATCH_RECENT=y

# Fail2Ban
CONFIG_IP_SET=y
CONFIG_IP_SET_HASH_IP=y
CONFIG_IP_SET_HASH_NET=y
CONFIG_NETFILTER_XT_SET=y

# NixOS
CONFIG_TMPFS_POSIX_ACL=y
CONFIG_TMPFS_XATTR=y

# CPU and process limits. These two break the kABI and no patch covers that: leave them
# off unless you also rebuild and flash every kernel module, or the phone bootloops.
# CONFIG_CFS_BANDWIDTH=y
# CONFIG_CGROUP_PIDS=y
```

### 第 3 步：构建、刷入、检查

用 Bazel、AOSP 构建脚本或纯 `make` 构建（取决于你的源码树），然后刷入结果。由于 ABI 没有改变，原厂自带的厂商模块仍能正常工作。然后打开 Droidspaces 应用，依次进入 **设置**、**要求**、**检查要求**。

<a id="cpu-and-process-limits-on-gki"></a>

### GKI 上的 CPU 和进程限制

`--cpus` 需要的 `CONFIG_CFS_BANDWIDTH` 和 `--pids-limit` 需要的 `CONFIG_CGROUP_PIDS` 会改变调度器和 cgroup 结构体的大小，而几乎所有导出的内核函数都会引用这些结构体。在 5.15 GKI 树上，它们改变了大约四千个导出符号的校验和，没有任何填充技巧能覆盖这一点。原厂自带的厂商模块随后会拒绝加载，设备无限重启。

只有当你能够用同一份源码树和配置重新构建设备上的每一个内核模块，并把它们放进 `vendor_boot`、`vendor_dlkm` 和 `system_dlkm`，与新 `boot.img` 一起一次性刷入时，才开启它们。只要有任何模块是没有源码的预编译文件，你就做不到。不要通过禁用 `CONFIG_MODVERSIONS` 或强制加载模块来绕过检查；结构体确实变了。

没有这两个选项，其他一切仍然可用。`--cpus` 和 `--pids-limit` 会被跳过并给出警告，应用会把这两个开关置灰。内存限制和固定核心需要 `CONFIG_MEMCG` 和 `CONFIG_CPUSETS`，GKI 已经具备。要让受限容器不进入 swap，还需要 `CONFIG_MEMCG_SWAP`，并在 5.8 之前的内核命令行上加上 `swapaccount=1`（除非设置了 `CONFIG_MEMCG_SWAP_ENABLED`）；否则容器仍可能越过限制溢入 swap，启动日志会说明这一点，应用也会把 **允许交换空间（swap）** 置灰。

## 如果你无法刷写内核

引导加载程序已锁定，或只有临时 root 时，无法刷写内核。下面这些第三方项目改为在原厂 GKI 内核上加载内核模块，模拟缺失的 PID 和 IPC 命名空间：

| 项目 | 适用于 |
|------|--------|
| [lkm4ctr](https://github.com/cyanmint/lkm4ctr) | GKI 5.10 到 6.18 |
| [droid_lkm](https://github.com/Dere3046/_patchHarmony) | GKI 5.10 到 6.18 |
| [Droidspaces-LKM](https://github.com/Shikochin/Droidspaces-LKM) | 6.12 内核的 PLZ110，另有适用于 GKI 5.10 到 6.18 的实验版本 |
| [droidspaces-6.12-pmb110](https://github.com/ai-luo2006/droidspaces-6.12-pmb110) | 6.12 内核的一加 PMB110 |

> [!WARNING]
>
> **Droidspaces 不支持这些模块。** 我们不接受来自使用这类模块的设备的错误报告，也不会为了让某个模块能用而修复或改动 Droidspaces。这完全由模块的开发者负责，遇到问题请向他们反馈。
>
> Droidspaces 团队没有审查过这些项目。它们会改动正在运行的内核：用错模块可能导致手机死机或重启，而且即使所有检查都通过，模拟的命名空间也可能无法像真正的命名空间那样隔离。使用风险自负。

请使用为你的确切内核版本构建的模块。模块在重启后不会保持加载，每次都需要重新加载。

## 检查会看什么

`droidspaces check` 和应用的"要求"页面探测的是正在运行的内核，而不是它的配置。每项探测需要什么，以及缺少它时会失去什么：

| 探测项 | 选项 | 缺少时 |
|-------|--------|------------|
| root 权限、Linux 版本 | root、内核 3.10 或更新 | 容器无法启动。 |
| PID、mount、UTS 和 IPC 命名空间 | `CONFIG_NAMESPACES`、`CONFIG_PID_NS`、`CONFIG_UTS_NS`、`CONFIG_IPC_NS` | 容器无法启动。 |
| pivot_root、procfs、sysfs | 始终存在 | 容器无法启动。 |
| Seccomp | `CONFIG_SECCOMP`、`CONFIG_SECCOMP_FILTER` | 特权容器会启动并给出警告，但没有 Droidspaces 的系统调用过滤器，在 5.0 之前的内核上也没有针对 "Required key not available" 的修复；非特权容器无法启动。 |
| devtmpfs | `CONFIG_DEVTMPFS` | 硬件访问模式只能得到普通的 `/dev`，其中没有宿主机的 GPU 和其他硬件节点。 |
| Cgroup v2 | `CONFIG_CGROUPS`、内核 4.5 或更新 | 容器得到的是 cgroup v1，而 systemd 258 及更新版本拒绝在其上启动。[非特权容器](./Features.md#非特权容器)不可用。 |
| Cgroup 命名空间 | `CONFIG_CGROUPS`、内核 4.6 或更新 | 容器看到的 cgroup 位于宿主机路径下，而不是在根目录。 |
| 新挂载 API | 内核 5.2，`fsopen()` 及相关系统调用 | systemd 259 及更新版本会把服务凭据放在普通目录中，`ProtectProc=` 不起作用。在这类容器中，Droidspaces 会对这些调用返回 EPERM，让 systemd 走这些回退路径而不是失败，并为每个单元和登录 shell 设置 `LIBMOUNT_FORCE_MOUNT2=always`，让 `mount` 继续使用传统调用。如果 `mount` 是经由会重置环境变量的程序（例如 `sudo`）运行的，就需要把该变量传递下去。更旧的 systemd 不受影响。 |
| 映射所有者的 Bind 挂载 | 内核 5.12 或更新 | 带 `:owner` 的挂载（应用中的 **为容器用户授予访问权限**）会在没有所有者映射的情况下建立，并给出警告。参见 [Bind 挂载](Features.md#bind-挂载)。 |
| Loop 设备、ext4 | `CONFIG_BLK_DEV_LOOP`、`CONFIG_EXT4_FS` | 稀疏镜像容器无法挂载。 |
| PTY、devpts、epoll、signalfd | Android 上始终存在 | 交互式会话失败。 |
| 网络命名空间、veth、网桥 | `CONFIG_NET_NS`、`CONFIG_VETH`、`CONFIG_BRIDGE` | 只有主机模式可用。仅缺少网桥时，NAT 会使用直连 veth，网关模式不可用。 |
| IPv6 NAT | `CONFIG_IP6_NF_NAT`、`CONFIG_IP6_NF_TARGET_MASQUERADE` | NAT 容器仅支持 IPv4。 |
| Macvlan | `CONFIG_MACVLAN` | Macvlan 模式不可用。 |
| OverlayFS | `CONFIG_OVERLAY_FS` | 易失模式不可用。 |
| FUSE、TUN | `CONFIG_FUSE_FS`、`CONFIG_TUN` | 容器内的 FUSE 文件系统和 VPN 无法工作。 |
| 用户命名空间 | `CONFIG_USER_NS` | [非特权容器](./Features.md#非特权容器)和 **允许沙箱** 不可用。 |
| 内存、CPU 和进程限制、固定核心 | `CONFIG_MEMCG`、`CONFIG_CFS_BANDWIDTH`、`CONFIG_CGROUP_PIDS`、`CONFIG_CPUSETS`（在 6.12 及更新的内核上，如果 cpuset 是 v1，还需要 `CONFIG_CPUSETS_V1`），且内核命令行上没有针对它们的 `cgroup_disable=` | 对应的限制会被跳过。 |
| Swap 限制 | 开启 swap 统计的 `CONFIG_MEMCG_SWAP`，5.8 之前需要 `swapaccount=1` | 受内存限制的容器仍可使用 swap。 |
| CPU 用量统计 | 4.15 之前的内核需要 `CONFIG_CGROUP_CPUACCT` | `info` 不显示 CPU 用量，受 CPU 限制的容器在 `/proc/stat` 中看到的是宿主机的数据。 |

## 该选哪个内核版本

| 版本 | 预期情况 |
|---------|----------------|
| 3.10 到 3.18 | 最低门槛。命名空间可用。systemd 257 需要 3.15 或更新的内核，之后的版本要求更高，因此使用 OpenRC 的 Alpine、Artix 或 Gentoo 是稳妥选择。 |
| 4.4 到 4.19 | 稳定。可使用任何 systemd 为 257 或更旧的发行版，以及容器内的 Docker。在 4.9、4.14 和 4.19 上，systemd 258 及更新版本需要[向后移植补丁](#4x-和-54-内核上的现代-systemd)。 |
| 5.4 到 5.10 | 一切可用，包括 cgroup v2。在 5.4 上，systemd 260 及更新版本需要[向后移植补丁](#4x-和-54-内核上的现代-systemd)。 |
| 5.15 及更新 | 一切可用，性能最佳。 |

### 4.x 和 5.4 内核上的现代 systemd

systemd 258 把最低内核版本提高到 5.4，systemd 260 又提高到 5.10。[droidspaces-backports](https://github.com/Droidspaces/droidspaces-backports) 提供了让 systemd 258 到 262 在 4.9、4.14、4.19 和 5.4 内核上启动的内核补丁，以及一个探测工具，告诉你的源码树需要哪些补丁。5.4 内核只有在使用 systemd 260 及更新版本时才需要它们。其余的修复在 Droidspaces 7.2.0 及更新版本中，也就是上面"新挂载 API"那一行。如果你不想改动内核，请使用 systemd 为 257 或更旧的发行版。

### 4.x 内核上的非特权容器

Google 的 4.14 及更旧的 Android 内核，以及某些厂商的 4.19 内核，只允许设备自身的 root 打开原始网络套接字。[非特权容器](./Features.md#非特权容器)在这类内核上可以启动，但 systemd-networkd 会丢掉它的网络，`iptables` 也拒绝运行。关闭 `CONFIG_ANDROID_PARANOID_NETWORK` 没有帮助。

[droidspaces-backports](https://github.com/Droidspaces/droidspaces-backports) 提供了适用于 4.9、4.14 和 4.19 的修复，这个补丁在两处恢复了主线内核的检查。在你的源码树上运行其中的 `tools/probe-kernel.sh`：出现 `userns_raw_socket no` 就说明你需要它。特权容器不需要。

## 到哪里提问

内核问题可以在 [Telegram 讨论组](https://t.me/DroidspacesDiscussion)得到解答。内核自身的选项参考是[内核文档](https://www.kernel.org/doc/html/latest/admin-guide/kernel-parameters.html)。

---

上一页：[Android 应用指南](./Usage-Android-App.md) | 下一页：[社区支持的设备](./community-supported-devices.md)
