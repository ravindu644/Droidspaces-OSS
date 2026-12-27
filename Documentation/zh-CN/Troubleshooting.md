<!--
title: 故障排查
section: Reference
order: 1
desc: 常见 Droidspaces 问题的解决方法：现代发行版在旧内核上无法启动、容器内没有网络、DNS 解析失败、SELinux 损坏、稀疏镜像无法收缩，以及资源限制不生效。
keywords: droidspaces, troubleshooting, systemd, hang, fix, network, dns, selinux, overlayfs, f2fs, container, errors, sparse, image, limits, desktop, termux, x11, zygone
-->

# 故障排查

每条都包含症状、原因和处理方法。如果这里没有你的问题，[最后一节](#获取帮助)说明了如何收集一份错误报告所需的信息。

## 现代发行版在旧内核上无法启动

**症状：** 在 4.x 或 5.4 内核上，Arch、Fedora 或其他当前发行版很早就崩溃，或者卡在服务始终无法启动的状态。systemd 在启动时警告内核 `is older than systemd's required baseline kernel version`。

**原因：** 2025 年 9 月发布的 systemd 258 把最低内核版本提高到 5.4。2026 年 3 月发布的 systemd 260 又把它提高到 5.10，并移除了针对更旧内核的代码。在更旧的内核上，systemd 只会给出警告并继续运行，随后在内核缺少它如今默认存在的功能时失败。

**解决方法：** 任选其一：

- **保留内核。** 使用 systemd 257 或更早版本的发行版，例如 Ubuntu 22.04 或 24.04、Debian 12 或 13，或者使用其他 init 的发行版，例如带 OpenRC 的 Alpine 或带 runit 的 Void。
- **给内核打补丁。** [droidspaces-backports](https://github.com/Droidspaces/droidspaces-backports) 提供了让 systemd 258 到 262 在 4.9、4.14、4.19 和 5.4 内核上启动的补丁，以及操作步骤。它需要 Droidspaces 7.2.0 或更新版本。

## "Required key not available"

**症状：** 在启用文件级加密、内核早于 5.0 的手机上，容器崩溃或文件操作失败，并报出这条信息。

**原因：** systemd 会为其服务创建新的会话密钥环，而在这些内核上，这样做的进程会失去对 Android 加密密钥的访问权限。

**解决方法：** 在 5.0 之前的内核上，Droidspaces 会让容器内的 `keyctl` 系统调用失败，使 systemd 保留它继承的密钥环。该过滤器需要内核中的 `CONFIG_SECCOMP_FILTER`，`droidspaces check` 会把它报告为 **Seccomp support**；容器以 `--privileged=noseccomp` 运行时会跳过该过滤器。如果仍然看到该错误，请检查这两点；内核拒绝该过滤器时，容器日志中会出现 `Failed to apply the keyring seccomp filter`。使用稀疏镜像 rootfs 可以完全避开这个问题。

## 易失模式在 f2fs 上失败

**症状：** 用易失模式启动目录形式的容器时，报 OverlayFS 错误并失败。

**原因：** 多数手机把 `/data` 放在 f2fs 上，而多数 Android 内核上的 OverlayFS 拒绝把 f2fs 作为下层。

**解决方法：** 使用稀疏镜像 rootfs。里面的 ext4 是 OverlayFS 能接受的下层。

## 完全没有网络，报 "socket: permission denied"

**症状：** 即使以 root 运行 `ping`，也会立刻报 `socket: permission denied` 失败。

**原因：** Android 的 paranoid networking（存在于许多 4.14 及更早的内核中）只允许特定用户组中的进程打开网络 socket：`aid_inet`（3003）、`aid_net_raw`（3004）和 `aid_net_admin`（3005）。

**解决方法：** 通过 App 安装的容器已经包含这些组，root 也在 `aid_inet` 和 `aid_net_raw` 中。对于你自己准备的 rootfs，请把这些组加入 `/etc/group`，并把你的用户放进去。编译内核时，`CONFIG_ANDROID_PARANOID_NETWORK=n` 会移除该限制。

## 地址能通，但域名无法解析

**症状：** `ping 1.1.1.1` 正常，`ping google.com` 不行，即使 `/etc/resolv.conf` 中列出了 nameserver。最常见于移动数据网络。

**原因：** 部分运营商会封锁公共解析器。

**解决方法：** 把容器的 **DNS 服务器** 设置为运营商分配的地址。在手机上，可以用 root shell 打印出来：

```sh
dumpsys connectivity | sed 's/}}/\n/g' | grep 'InterfaceName: wlan0' | grep -o 'DnsAddresses: \[[^]]*\]' | grep -o '/[0-9]*\.[0-9]*\.[0-9]*\.[0-9]*' | tr -d '/'
```

使用蜂窝网络时，把 `wlan0` 换成移动数据接口，通常是 `rmnet_data0` 或类似名称。

## 早于 5.3 的内核上没有 IPv6 默认路由

**症状：** 容器有 IPv6 地址，但 `ip -6 route` 中没有默认路由，也访问不到 IPv6 互联网。`networkctl status eth0` 一直停在 "configuring"，`systemd-networkd` 的 journal 中有 `eth0: Could not set NDisc route: Operation not supported`。IPv4 正常。

**原因：** 从 257 版本起，systemd-networkd 会通过内核的 nexthop 对象安装它从路由器通告中得知的网关（systemd 提交 `0f8afaf94dd2`）。nexthop 对象随 Linux 5.3 引入（内核提交 `ab84be7e54fc`），因此更旧的内核会拒绝该请求。systemd 早于 257 或不使用 systemd-networkd 的容器不受影响。

**解决方法：** 目前还没有，在此期间所有流量都走 IPv4。在 NAT 模式下，路由器始终是 `fe80::1`，可以在容器内手动添加该路由，有效期到容器下次重启为止：

```sh
ip -6 route add default via fe80::1 dev eth0
```

## 容器启动时手机的 Wi-Fi 或移动数据断开

**症状：** 主机模式容器启动或停止时，手机自身的连接停止工作，有时只有重启才能恢复。

**原因：** 容器内的网络管理器（通常是 systemd-networkd 或 NetworkManager）正在配置手机的接口，因为在主机模式下，这些接口同时也是容器的接口。

**解决方法：** 改用 NAT 模式，容器拥有自己的接口，无法碰手机的接口。如果容器必须留在主机模式，就在容器内屏蔽网络管理器：在 App 的容器详情里通过 **Systemd 服务** 操作，或使用 `systemctl mask systemd-networkd`。

## 目录形式的容器中二进制文件随机崩溃

**症状：** 在 Android 上使用目录形式的 rootfs 时，符号链接的大小会变化，`dpkg` 对 `libstdc++.so.6` 发出警告，库加载失败，程序无故崩溃。

**原因：** `/data/local/Droidspaces` 下的目录会获得通用的 SELinux 标签，随后内核会干扰 rootfs 内的某些文件操作。一旦发生，损坏是永久性的。

**解决方法：** 安装到稀疏镜像中。镜像内部的标签属于镜像自己的文件系统，不受宿主机策略约束。App 的 **迁移至稀疏镜像** 可以对现有容器执行此操作，但已经损坏的 rootfs 需要重装。把 SELinux 切换为宽容模式只会隐藏新的拒绝记录，不会修复任何东西。

## rootfs 镜像在 Android 上挂载失败

**症状：** 容器无法启动，日志显示 loop 挂载失败。

**原因：** 镜像文件带有 loop 驱动无权读取的 SELinux 标签。

**解决方法：** Droidspaces 会在挂载前为镜像设置标签，因此保持后端为最新就不会遇到此问题。手动处理时，标签为 `chcon u:object_r:vold_data_file:s0 /path/to/rootfs.img`。

## 同名容器提示"已在运行"

**症状：** `start` 失败并报 `Container name '<name>' is already in use by PID <n>.`，但你已经停止了那个容器。

**原因：** 该容器上一次运行的 init 仍然存活。通常是它的监控进程（宿主机上管理它的进程）已经退出，把 init 留了下来。指向已退出进程的记录从不会阻止启动。

**解决方法：** 运行 `droidspaces scan`。它会恢复所有监控进程仍在运行的容器的记录；对于没有监控进程的 init，它会打印 `Container init PID <n> has no monitor and is not managed. Stop it with: kill -KILL <n>`。以 root 身份运行该 `kill` 命令，然后再次启动容器。

## 在 4.14 内核上 systemd 卡住，或容器无法停止

**症状：** 在 4.14 及相近内核上，systemd 在启动过程中冻结，或者 `stop` 运行超过十五秒后失败。

**原因：** 内核本身的 bug。这个年代的厂商内核各自带着不同的回移补丁，也各自缺少不同的上游修复；systemd 用到的内核功能比其他 init 系统多，所以通常最先撞上。不同内核卡在不同的地方，而进程卡在内核里时，Droidspaces 无法绕过。

**检查：** 处于 `D` 或 `R` 状态、对 `kill -9` 没有反应的进程就是卡在了内核里。在宿主上以 root 身份对其中一个执行 `cat /proc/<pid>/stack`，可以看到它卡住的函数。拿这个调用栈去上游搜索，或者交给维护你内核的人。

**解决方法：** 修复内核。为调用栈里的函数打上上游修复，或者换一个已经包含该修复的内核。

## Linux 宿主机关机需要一两分钟

**症状：** 有容器在运行时，关机或重启会等待 `droidspaces.service` 的停止任务，计时到 45 或 90 秒。随后还可能对存放 rootfs 或 bind 挂载的文件系统打印 `Failed unmounting`。

**原因：** 没有任何东西去停止容器。旧版本的守护进程单元让 systemd 向容器监控进程和守护进程一起发送信号并等待它们退出，而这些监控进程会忽略该信号。

**解决方法：** 更新 Droidspaces，重新复制 `droidspaces.service`，并添加 `droidspaces-containers.service`，步骤见 [Linux 安装](./Installation-Linux.md#可选关机时停止容器)。

## 删除文件后稀疏镜像没有收缩

**症状：** 你在容器内删除了几个 GB，但手机上的 `rootfs.img` 还是和以前一样大。

**原因：** 在文件系统告知之前，宿主机无法知道镜像内哪些块是空闲的。

**解决方法：** 在容器内以 root 运行 `fstrim -av`。它会告诉镜像哪些块是空闲的，手机就能收回这些空间。`ls -l` 仍会显示镜像的完整大小；在手机上运行 `du -h rootfs.img` 可以看到它实际占用的空间。

## LuCI 或其他工具在有限制时仍显示宿主机的内存和负载

**症状：** 容器设置了内存或 CPU 限制。容器内的 `free` 和 fastfetch 显示的是限制后的数字，但 OpenWrt 的 LuCI 显示的是手机的全部内存和真实负载。

**原因：** LuCI 通过 `sysinfo()` 系统调用向内核询问，而不是读取 `/proc/meminfo`，而系统调用无法用文件替换。

**解决方法：** 无需处理。限制无论如何都会执行；只是显示的数字不对。在宿主机上运行 `droidspaces -n <name> info` 可以看到真实用量。

## 内核选项已开启，但资源限制不可用

**症状：** `droidspaces check` 报告内存、CPU 或进程限制不受支持，或者启动时打印 `memory.max is not available on this kernel`，但 `/proc/config.gz` 中已有 `CONFIG_MEMCG`、`CONFIG_CFS_BANDWIDTH` 或 `CONFIG_CGROUP_PIDS`。

**原因：** 该控制器在启动时被关闭了。在 `/proc/cgroups` 中，控制器所在行最后一列为 `0`，表示内核命令行带有 `cgroup_disable=memory`、`cgroup_disable=cpu` 或 `cgroup_disable=pids`。`cat /proc/cmdline` 可以确认。厂商内核常常为了省一点内存而关闭内存控制器。

**解决方法：** 移除该参数。它位于内核配置的 `CONFIG_CMDLINE`、启动镜像头部或引导程序中。容器仍会启动；只是对应的限制会被跳过。

如果 `/proc/cgroups` 中根本没有该控制器的行，说明内核是 6.12 或更新版本，并且在构建时没有包含该控制器的 cgroup v1 代码。它在 cgroup v2 上仍然存在，Droidspaces 会从那里使用它。

## `docker exec` 或健康检查失败，报 "error executing setns process"

**症状：** 在容器内，对 Docker 的某个容器执行 `docker exec` 会失败并报 `OCI runtime exec failed: exec failed: unable to start container process: error executing setns process: exit status 1`，带健康检查的容器显示 `unhealthy`。同一环境中的其他 Docker 容器正常。

**原因：** 出错的容器以 root 以外的用户（例如 `node`）运行主进程。要进入它，runc 需要打开 `/proc/<pid>/ns` 下的命名空间链接，而对于其他用户的进程，root 只有拥有 `CAP_SYS_PTRACE` 才能这样做。除非打开[允许沙箱](./Features.md#允许沙箱)，否则 Droidspaces 会从容器中移除该能力。以 root 运行的 Docker 容器不受影响，所以只有一部分会失败。特权容器和非特权容器都会出现这种情况。

**解决方法：** 为该容器打开 **允许沙箱**，然后重启它。

## 在非特权容器中，挂载的文件夹显示 `nobody` 并拒绝访问

**症状：** 在[非特权容器](./Features.md#非特权容器)中，从宿主机挂载的文件夹里，文件的所有者显示为 `nobody`，即使以容器内的 root 身份，在那里执行 `ls` 或写入也会报 `Permission denied` 失败。

**原因：** 这些文件保留它们在宿主机上的所有者，而这些所有者不在容器的 ID 范围内，因此对这些文件来说，容器的用户（包括 root）都是"其他用户"。

**解决方法：** 在 Linux 5.12 或更新版本上，如果文件系统允许，用 `:owner` 挂载该文件夹，在 App 中对应 **为容器用户授予访问权限**。否则，在宿主机一侧用 ACL 为需要它的用户授权。两种方法都在 [Bind 挂载](./Features.md#bind-挂载)中有说明。

## 非特权容器在 4.x 内核上没有网络

**症状：** [非特权容器](./Features.md#非特权容器)能启动，但 `eth0` 没有 IPv4 地址。容器内的 journal 显示 `eth0: Failed to start IPv6 Router Discovery: Operation not permitted`，然后是 `eth0: Failed`，并且即使以 root 身份，`iptables` 也拒绝运行。同一个容器作为特权容器时正常。

**原因：** 手机的内核只允许设备自己的 root 打开原始网络 socket，而这个容器中的 root 不是那个 root。

**解决方法：** 按[内核指南](./Kernel-Configuration.md#4x-内核上的非特权容器)的说明给内核打补丁，或者把容器转换为特权容器。

## 非特权 OpenWrt 不分配地址

**症状：** OpenWrt 容器的 LAN 上，客户端得不到地址，也没有 DNS。容器内的 `logread` 反复出现 `jail: failed to build jail fs` 和 `Instance dnsmasq ... in a crash loop`。

**原因：** procd 在它的 `ujail` 沙箱中启动 dnsmasq 和 odhcpd，而该沙箱用 `mknod` 构建自己的 `/dev`。[非特权容器](./Features.md#非特权容器)无法创建设备节点，因此每个在 jail 中运行的服务都会失败。`/sbin/ujail` 不存在时，procd 会不使用 jail 直接运行服务。

**解决方法：** 通过 App 安装的 OpenWrt 容器带有一个启动脚本 `/etc/init.d/droidspaces-ujail`，它会在 `mknod` 被拒绝时把 `ujail` 移开，在 `mknod` 可用时再放回去，因此无论往哪个方向转换都能适应。对于在该脚本出现之前安装的 OpenWrt 容器，请在容器内运行 `mv /sbin/ujail /sbin/ujail.droidspaces-off` 并重启它；把容器转换为特权容器之前，再把它移回去。

## 终端中的图标显示为叉号或空方框

**症状：** `eza --icons` 或 `lsd` 的 `ls` 输出，或者 Powerlevel10k、Starship 之类的提示符，在每个名称前显示叉号或空方框。

**原因：** 这些工具会输出 Unicode 私有使用区中的 Nerd Font 字形，只有包含这些字形的字体才能显示它们。7.6.0 之后的版本默认使用包含它们的字体。更旧的版本，或者你导入的非 Nerd Font 自定义字体，则不包含。

**解决方法：** 更新 App，或者在终端外观设置中打开 **字体系列** 并选择默认字体，或者从 [nerdfonts.com](https://www.nerdfonts.com/font-downloads) 导入一个 Nerd Font Mono 的 `.ttf`。然后打开一个新会话，因为字体只对新会话生效。`printf '\uf07b \uf015\n'` 应该打印出一个文件夹和一座房子。不要选 "Propo" 变体，它们不是等宽字体。

## 更新后桌面不再出现

**症状：** 原本在 Termux:X11 应用里显示桌面的容器照常启动，但桌面没有出现，也没有声音。它的 Termux:X11、VirGL 和 PulseAudio 开关已不在配置里。

**原因：** 通过 Termux 提供的 Termux:X11、VirGL 和 PulseAudio 支持已被移除。它们的旧设置仍留在容器的 `container.config` 中，但会被忽略。

**解决方法：** 在 Android 10 或更新版本上改用 Zygone。它也能显示 XFCE 这类 X11 桌面：按[在手机屏幕上显示桌面](./Cool-things-you-can-do.md#desktop-on-screen)操作。

## 获取帮助

1. 运行 `droidspaces check`，记下所有标记为缺失的项。
2. 查看容器日志：App 中容器卡片上的日志图标，或工作目录中的 `Logs/<name>/`。
3. 在 CLI 上，用 `--foreground` 启动，以便在终端里观察启动过程，或者附着到运行中容器的[控制台](./Linux-CLI.md#console)。
4. 在 App 的 **设置** 中，**生成错误报告** 会把日志和设备信息收集到一个文件中。
5. 在 [Telegram 讨论组](https://t.me/DroidspacesDiscussion)提问，或附上该文件开一个 [GitHub issue](https://github.com/ravindu644/Droidspaces-OSS/issues)。

---

上一页：[实用配方](./Cool-things-you-can-do.md) | 下一页：[从零开始的网络基础](./Networking-From-Zero.md)
