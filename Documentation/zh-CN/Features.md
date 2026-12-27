<!--
title: 容器设置
section: Guides
order: 4
desc: 按 App 显示顺序介绍 Droidspaces 的每一项容器设置：每个开关或参数做什么、什么时候打开，以及它对内核有什么要求。
keywords: droidspaces, settings, features, network, mode, hardware, access, gpu, volatile, bind, mount, resource, limits, privileged, unprivileged, user, namespace, sandboxing, run, at, boot
-->

# 容器设置

下面每一项设置在 App 的容器配置里是一个开关，在命令行上是一个参数。它们按 App 显示的顺序排列。每一项都给出 CLI 参数，以及它写入容器配置文件的键名，因此本页同时服务于 App 和 CLI 用户。

## 设置如何保存

每个容器都有一个 `container.config` 文件，内容由若干 `key=value` 行组成。App 根据配置表单写入它。在 CLI 上，第一次 `start` 传入的参数会被保存进该文件，之后启动只需要 `--name`。之后的 `start` 或 `restart` 传入的参数会更新该文件；`--reset` 会把它恢复为默认值，同时保留容器名、rootfs，以及容器是否为非特权容器。

改动在容器下次启动时生效。在 App 中，容器菜单里有 **Edit configuration**（编辑配置）。

## 网络

### 网络模式

`--net=MODE`，键 `net_mode`。默认是 `nat`。

| 模式 | 容器获得什么 | 什么时候用 |
|------|-------------------------|-------------|
| **NAT（默认）** | 独立的网络栈和私有地址，通过宿主机上网。无需任何配置。会跟随宿主机当前连接在 Wi-Fi、移动数据和以太网之间的切换。 | 你只想让容器能上网。几乎所有场景都该选它。 |
| **网关（虚拟路由器）** | 独立的网络栈，位于另一个运行中的容器（通常是 OpenWrt）所拥有的 LAN 上，由后者为它提供 DHCP、DNS、防火墙、路由和 VPN。 | 你想要 VPN 断网保护、DNS 过滤，或者让多个容器处于同一台路由器后面的同一个隔离 LAN 中。 |
| **Macvlan（有线局域网）** | 手机所接入的有线网络上的独立 MAC 地址，以及来自该网络路由器的地址。没有 NAT。 | 容器应当成为家庭 LAN 上的一等设备，无需端口转发即可访问。手机端需要 USB 以太网适配器。 |
| **主机** | 直接共享宿主机自身的网络栈。 | 某个程序需要只有宿主机才有的接口。服务会直接绑定宿主机端口，而容器内的网络管理器可能破坏手机的连接。 |
| **无（完全隔离）** | 只有 loopback 的网络栈。 | 容器必须离线。 |

[从零开始的网络基础](./Networking-From-Zero.md)详细讲解了这五种模式，包括如何搭建 OpenWrt 网关。

### 静态 IP 地址

`--nat-ip=IP`，键 `static_nat_ip`。仅限 NAT 模式。容器在 `172.28.0.0/16` 范围内的地址。留空时，第一次启动会根据容器名选一个空闲地址并保存在这里，因此之后每次启动都保持不变。想要某个特定地址时再设置它。

### 上行接口

`--upstream=IFACE[,IFACE...]`，键 `upstream_interfaces`。仅限 NAT 模式。留空时容器跟随宿主机当前使用的连接。设置后，容器的互联网只经列出的接口出去，使用列表中第一个已启用且有路由的接口。支持通配符，`rmnet*` 是给移动数据接口命名的方式，它的编号每次重连后都会变化。

- `tun0`：容器只能通过手机上运行的 VPN 应用访问互联网。VPN 断开时，容器即离线。
- `rmnet*`：手机用着 Wi-Fi，但容器留在移动数据上。为此需要在开发者选项中打开"始终保持移动数据连接"。
- `wlan0,rmnet*`：有 Wi-Fi 时走 Wi-Fi，否则走移动数据。

### 端口转发

`--port=[HOST:]CONTAINER[/tcp|udp|tcp6|udp6]`，键 `port_forwards`。仅限 NAT 模式。让容器内的服务可以通过宿主机的某个端口访问，无论是从宿主机自身，还是从它所在的任何网络。`--port=22` 表示两端使用相同的端口，`--port=8080:80` 把宿主机的 8080 映射到容器的 80，`--port=1000-2000:1000-2000` 映射长度相同的端口范围。不写协议时只转发 TCP；要转发 UDP 请加上 `/udp`。可以重复该参数，或用逗号分隔多个条目。

`/tcp6` 和 `/udp6` 以同样的方式在 IPv6 上转发：`--port=2222:22/tcp6` 让容器的 22 端口可以通过宿主机可路由 IPv6 地址的 2222 端口访问。这需要 IPv6 NAT（见[禁用 IPv6](#禁用-ipv6)），而且与 IPv4 不同，它只响应来自其他机器的连接，不响应来自宿主机自身的连接。

### 网关容器与网关 LAN

`--gateway=NAME`，键 `gateway_container`。仅限网关模式。为本容器做路由的那个容器。在 App 中，**局域网网关** 下的 **LAN** 会打开下面三个字段。对于一个网关后面只有一个 LAN 的情况，它们的默认值就够用：

- **Interface in the gateway**（网关内的接口）：`--gateway-iface=IFACE`，键 `gateway_lan_ifname`，默认 `eth1`。这条链路在网关容器内的名称。它必须是网关提供 DHCP 服务的那个接口。
- **局域网名称**：`--gateway-net=NAME`，键 `gateway_net`，默认 `lan`。同一网关上 LAN 名称相同的容器共享一台虚拟交换机。换一个名称就会得到一个独立的网段。
- **主机桥**：`--gateway-bridge=BR`，键 `gateway_bridge`，默认为 `ds-` 加上 LAN 名称。这台交换机在宿主机上的名称，最多 15 个字符。

### 宿主机接口与 Macvlan 模式

`--macvlan-parent=IF`，键 `macvlan_parent`；`--macvlan-mode=MODE`，键 `macvlan_mode`。仅限 Macvlan 模式。**主机接口** 是容器所在的有线接口，通常是 USB 以太网适配器，要填写它的准确名称。**Macvlan 模式** 决定该接口上的容器之间如何互相访问：

- **桥接（默认）**：直接互通。
- **专用网络**：完全不互通，只能访问 LAN。
- **VEPA**：经由 LAN 交换机再返回，需要交换机支持 hairpin。
- **穿透**：整个接口都交给这一个容器，手机会失去该接口上的网络。

### 禁用 IPv6

`--disable-ipv6`，键 `disable_ipv6`。在容器内关闭 IPv6。在 NAT 模式下，只要内核支持 IPv6 NAT，容器通常同时获得 IPv6 和 IPv4；不支持时 App 会强制打开此开关。在主机模式下，该设置会作用于宿主机自身的网络栈，可能破坏手机上的 VPN 应用。

### DNS 服务器

`--dns=SERVER[,SERVER...]`，键 `dns_servers`。不设置时，NAT、主机和无模式的容器使用 Cloudflare 和 Google 的公共解析器：`1.1.1.1`、`8.8.8.8` 和 `2606:4700:4700::1111`。网关和 Macvlan 容器使用其 LAN 的 DHCP 服务器下发的 DNS；当网关负责过滤广告或解析本地名称时，这正是你想要的，所以只有确实要覆盖它时才设置这里。

## 集成与硬件

### Android 存储

`--enable-android-storage`，键 `enable_android_storage`。仅限 Android。把手机的共享存储挂载到容器内的 `/storage/emulated/0`，这样你的照片、下载内容和文档在 Linux 中也能访问。

<a id="hardware-access-mode"></a>

### 硬件访问

`--hw-access`，键 `enable_hw_access`。把宿主机真实的 `/dev` 交给容器：GPU、USB 设备、传感器、输入设备，以及所有块设备，包括分区和 SD 卡。容器表现得像一台拥有这些硬件的 Linux 机器。需要 USB 外设、在 Linux 上需要带 GPU 加速的桌面，或需要任何 GPU 开关覆盖不到的设备节点时，就打开它。

> [!CAUTION]
>
> 这里面包含裸块设备。容器内一次错误的 `dd` 或 `mkfs` 会毁掉手机的分区。只对信任的容器使用它，并且不要上报在开启它时出现的问题。App 要求你输入确认语句，正是出于这个原因。

即使打开硬件访问，六个宿主机虚拟终端 `tty1` 到 `tty6` 仍然隐藏，因为 systemd 容器否则会把登录提示打到宿主机控制台上。`--allow-vts` 可以暴露它们，App 没有对应开关。

### GPU 访问

`--gpu`，键 `enable_gpu_mode`。折中方案。容器保留私有的 `/dev`，只把 GPU 节点镜像进去，因此程序可以使用 GPU，而宿主机上的其他设备都不会暴露。镜像进来的节点归 root 和 `droidspaces-gpu` 组所有；用 `usermod` 把其他用户加入该组。硬件访问也会一并打开它。

已知支持的 GPU 系列：Intel、AMD 和多数 ARM SoC 上的 Mesa DRI 渲染节点，高通 Adreno（`kgsl`），ARM Mali，NVIDIA，PowerVR，以及这些驱动所需的 DMA heap。

在 Android 上，特权容器还会得到 `binder`、`hwbinder`、`vndbinder` 和 `ashmem`。它们不是 GPU 节点：前三个通往 Android 自身的服务，`ashmem` 是它旧的共享内存机制。只有 libhybris 需要它们，用来加载手机自带的 GPU 驱动。[非特权容器](#非特权容器)永远得不到它们，因此这种配置需要特权容器。Turnip 等 Mesa 驱动不使用它们。

硬件视频编解码器（`/dev/video*`）也会一并提供。在 Linux 宿主机上，特权容器会得到所有 `/dev/video*` 节点，包括摄像头和采集卡；非特权容器只会得到编解码器。

### Anland 显示

`--anland`，键 `enable_anland`。仅限 Android。为容器启动 Anland 显示守护进程，这样为 Anland 打过补丁的 Wayland 合成器就能把桌面显示在 Anland 应用里。需要 GPU 访问或硬件访问、容器内打过补丁的合成器，以及手机上的 Anland 应用，该应用需要 Android 11 或更新版本。它不能与 [Zygone 显示](#zygone-display)同时开启。[Anland 指南](./Anland.md)有完整步骤。

<a id="zygone-display"></a>

### Zygone 显示

`--zygone`，键 `enable_zygone`。仅限 Android。通过独立的 root 模块 [Zygone](https://github.com/ravindu644/zygone)，把容器的桌面显示在手机自己的屏幕上。容器启动时，Zygone 的文件夹 `/data/local/zygone/guest` 会挂载到容器内的 `/run/zygone`，里面有供桌面连接的 Wayland 套接字和声音管道。容器接下来需要什么，见[显示、音频与桌面](./Graphics-and-Audio.md)。

在 App 中，只有满足以下全部条件才能打开这个开关，这一行会说明缺的是哪一项：

- 手机运行 Android 10 或更新版本。
- 已安装 Zygone 模块。没有安装时，开关下方的 **How to install Zygone**（如何安装 Zygone）会打开 Zygone 的安装指南。
- Zygone 的守护进程正在运行。

已经打开的开关随时可以关闭。打开它会关闭 **Anland 显示**，反过来也一样。

打开这个开关的容器数量不限。Zygone 一次只显示一个桌面：最先连接的桌面会一直占用屏幕，直到它消失，在此之前来自其他容器的桌面会被拒绝。规则见 [Zygone 的工作原理](https://github.com/ravindu644/zygone/blob/main/docs/USAGE.md#how-it-works)，被拒绝的桌面在日志中留下的那一行见它的[故障排查](https://github.com/ravindu644/zygone/blob/main/docs/TROUBLESHOOTING.md#the-screen)。

容器得不到屏幕时也会照常启动，并给出警告：

- **这次启动不挂载**：Zygone 的文件夹不存在，或者你自己的某个 bind 挂载把别的东西放在了 `/run/zygone`。设置保持开启。
- **Zygone 的守护进程没有运行**：文件夹照样挂载，守护进程起来后桌面就会显示。
- **Anland 显示也开启了**（来自命令行参数或导入的配置）：两个显示都不启动，直到关闭其中一个。

你自己添加的、把 Zygone 文件夹绑定到 `/run/zygone` 的挂载照常工作。

开关打开时，如果这次启动得到了该文件夹，容器内的 `/run/droidspaces/container.config` 中有 `enable_zygone=1`，没有得到时则为 `0`。

## 资源限制

`--memory=SIZE`、`--cpus=COUNT`、`--cpuset-cpus=LIST` 和 `--pids-limit=N`，键分别为 `memory_limit`、`cpu_quota`（配合 `cpu_period`）、`cpuset_cpus` 和 `pids_limit`。默认关闭；容器共享设备的全部资源。

- **内存限制**：`--memory=512M` 或 `--memory=2G`，最小为 `4M`。容器无法越过该上限使用设备的 swap，因此到达上限时，是容器自己的 OOM killer 终止容器内的某个进程，而不是让手机随着 zram 被填满而变慢。容器内的一切，包括 `free` 和 fastfetch，都会依据该上限报告用量，并且看不到 swap。
- **允许交换空间（swap）**：`--allow-swap`，键 `allow_swap`。让受内存限制的容器越过上限使用设备的 swap，就像设置上限之前那样，并让它看到设备的 swap。`droidspaces info` 和 `show --json` 会显示运行中的容器是否可以使用 swap。
- **限制进程数**：容器同时可以拥有的最大进程和线程数，最小为 16。一个 systemd 发行版需要几百个。
- **限制 CPU**：`--cpus=1.5` 给容器一个半核心的计算时间，分摊到所有核心上。
- **固定核心**：`--cpuset-cpus=0-3` 让容器只在 0 到 3 号核心上运行，`0-3,6` 这样的列表也可以。限制 CPU 决定它得到多少时间，这一项决定它在哪里运行，两者可以组合使用。在容器内，nproc、htop、fastfetch 和 `/proc/cpuinfo` 只能看到固定的核心，从 0 开始编号，并显示它们的真实频率。如果同时设置了限制 CPU，它们看到的固定核心数量等于该限制向上取整的结果。`--cpuset-cpus=` 后面什么都不写会取消固定。

每个限制都需要内核中对应的 cgroup 控制器：`CONFIG_MEMCG`、`CONFIG_CFS_BANDWIDTH`、`CONFIG_CPUSETS` 和 `CONFIG_CGROUP_PIDS`。内核无法执行某项限制时，App 会把它置灰并指出缺少的选项；CLI 会在启动时跳过它并给出警告。原厂 Android 内核常常缺少 CPU 和进程这两项。Android 自身就使用 cpuset，因此固定核心在每部手机上都可用。如果固定的核心在设备上不存在，或者在 Android 上当时处于离线状态，也会以同样的方式跳过。在 Android 上，容器运行期间离线的固定核心会从固定列表中去掉，直到下次启动；如果所有固定核心都离线，容器在下次启动之前会在任意核心上运行。`droidspaces info` 会打印当前生效的限制和当前用量。

有一个缺口：直接通过 `sysinfo()` 向内核查询、而不读取 `/proc` 的程序，看到的仍是宿主机的内存和负载。OpenWrt 的 LuCI 就是这样。限制本身依然照常执行。

## 安全与启动

### 非特权容器

`--unprivileged`，键 `unprivileged`。容器在用户命名空间中运行：容器内的 root 在设备上只是普通用户，容器内的用户 0 到 65535 对应宿主机的 1024000000 到 1024065535。其他容器都是特权容器：容器内的 root 就是设备的 root，由 Droidspaces 加以限制。凡是你不完全信任的东西，都用非特权容器运行。[安全策略](../../SECURITY.md)说明了每种类型的承诺。

这不是一个开关，因为它描述的是 rootfs：非特权容器的文件必须归该范围内的用户所有。因此 App 会在创建 rootfs 时询问，对已经存在的 rootfs 则进行转换。

- 安装时，向导的 **容器类型** 步骤提供 **特权** 和 **无特权** 两个选项。默认选中特权。
- 安装之后，**Edit configuration** 中安全与启动顶部的 **容器类型** 会显示当前是哪一种，点它可以打开同样的选择。选中另一种类型后，**转换为非特权模式** 或 **转换为特权模式** 按钮会变为可用。转换会停止容器，更改 rootfs 中每个文件的所有者，并显示日志。通常只需几秒钟，并且可以在同一页面转换回去。如果某个文件无法更改，转换会把容器恢复原状，并在日志中指出该文件。如果转换被中断，或者无法恢复原状，容器将无法启动，此时该页面会再次提供同样的转换，以便完成它。

你需要为此放弃的是：从设备共享进来的文件保留原来的所有者，因此其中大多数无法从容器内修改，除非你通过[挂载的 owner 选项或 ACL](#bind-挂载) 为某个容器用户授予访问权限。另外有五项设置会被关闭：**硬件访问**、**Android 存储**、**主机** 网络模式、**强制 Cgroup V1** 和 **特权模式**。对于这样的容器，App 会把它们置灰或不显示。在命令行上，它们会恢复为默认值并给出警告，而且会这样保存：`--net=host` 变为 NAT，`--hw-access`、`--force-cgroupv1`、`--privileged` 和 `--enable-android-storage` 会被跳过。Android 只把共享存储提供给它自己的 uid。

在容器内，内核会拒绝需要宿主机 root 的操作。还有三类调用也会被拒绝，因为内核把它们交给一些设置来控制，而 Android 对这些设置放得很宽：读取宿主机的内核日志（`dmesg`）、BPF 和 `perf_event_open`，systemd-nspawn 和 Docker 也是这样做的。rootfs 以 `nodev` 挂载，因为其中的设备节点会归容器的 root 所有，可以被它打开；App 在安装和转换时把 rootfs 移入该范围，也会同时删除设备节点；overlay whiteout 会保留。容器无法创建新的设备节点。

需要 `CONFIG_USER_NS`、`CONFIG_SECCOMP_FILTER`，以及使用 cgroup v2 的宿主机。缺少时，App 会禁用该选项并说明缺的是哪一项。许多 Android 4.x 内核还需要[一个小补丁](./Kernel-Configuration.md#4x-内核上的非特权容器)，这样的容器才能有网络。

命令行没有转换工具；[Linux 安装指南](./Installation-Linux.md#可选非特权容器)介绍了如何为这种模式解压 rootfs。它只启动文件已经归该范围所有的 rootfs，否则会拒绝；反过来，归该范围所有的 rootfs 在没有这个选项时也会被拒绝。rootfs 上层的每个目录都必须允许其他用户进入（`chmod o+x`），因为容器的 root 必须逐级走到那里；启动时会指出第一个不满足的目录。使用 `--volatile` 时，同样的要求改为针对工作目录。

如果某个自定义 bind 挂载的源目录下面还挂载着其他文件系统，容器关机时会记录一次卸载失败，因为容器无法卸载这些内层挂载在它那里的副本；关机仍会完成。

### SELinux 宽容模式

`--selinux-permissive`，键 `selinux_permissive`。用于带有 SELinux 的宿主机。容器启动时把宿主机的 SELinux 切换为宽容模式，并在最后一个请求它的运行中容器停止后恢复为强制模式。如果宿主机在 Droidspaces 之前就已经是宽容模式，则保持宽容模式。

<a id="sandboxing"></a>

### 允许沙箱

`--allow-sandboxing`，键 `allow_sandboxing`。默认关闭。当容器内的程序要构建自己的沙箱时打开：rootless Docker 或 Podman、Flatpak、bwrap、Firefox、Chromium。它们都会创建用户命名空间，并在其中挂载自己的 `/proc`，而默认配置的容器会同时拦截这两步。Docker 要对以非 root 用户运行进程的容器执行 `exec` 或健康检查，也要靠它：root 需要 `CAP_SYS_PTRACE` 才能进入其他用户的进程，而只有打开这个开关，容器才会保留该能力。打开后，用户命名空间被允许，容器会获得内核为此所需的干净 `/proc` 和只读 `/sys` 实例，位于 `/run/droidspaces/` 下。

代价是容器内的 root 可以通过那份干净的 `/proc` 触达宿主机实时的 sysctl 树，因此这相当于对容器 root 用户的信任声明。

在 Android 上，这也相当于对容器第一个用户的信任声明。特权容器与手机共用用户 ID 和组 ID，而 Android 允许 `system` 组（ID 1000）写入 `/proc/sysrq-trigger`，这可以让手机重启或崩溃。1000 也是多数发行版分配给你创建的第一个用户的 ID，因此以该用户身份运行的程序，无需 root 也能写入它：通过 `/run/droidspaces/proc`，或者通过它在自己的用户命名空间中挂载的 `/proc`。[非特权容器](#非特权容器)有自己的 ID 范围，因此它的用户 1000 不是 Android 的 `system`。

需要 `CONFIG_USER_NS`，`droidspaces check` 中对应的项目是 **Sandboxing (user namespaces)**。Docker 的配置见[在容器里运行 Docker](./Cool-things-you-can-do.md#在容器里运行-docker)。

### 易失模式

`--volatile`，键 `volatile_mode`。所有写入都进入 RAM，并在容器停止时丢弃；rootfs 永远不会改变。适合试用软件包、每次启动都要干净环境，或者故意搞坏东西。需要内核支持 OverlayFS。位于 f2fs 上的目录形式 rootfs 不能作为基底，会被拒绝，而 Android 的数据分区通常就是 f2fs，因此在 Android 上请使用稀疏镜像。

### 强制使用 Cgroup V1

`--force-cgroupv1`，键 `force_cgroupv1`。即使宿主机提供 v2，也让容器使用旧版 cgroup v1 层级。用于旧的 Android 内核（4.9 及更早），它们的 cgroup v2 缺少 systemd 期望的控制器，会导致 systemd 误判环境并启动失败。除非 systemd 容器在这类内核上无法启动，否则不要打开。

### 特权模式

`--privileged=TAG[,TAG...]`，键 `privileged`。逐个移除安全防线：

- `nomask`：不遮蔽 `/proc` 和 `/sys`。除非打开硬件访问，`/sys` 仍为只读。
- `nocaps`：不丢弃任何 capabilities；容器内的 root 是完整的 root。
- `noseccomp`：不做系统调用过滤。
- `shared`：容器内的挂载会传播到宿主机。
- `full`：以上全部。

每一项都是容器隔离上的一个洞。日常使用都不需要它们；Flatpak、bwrap 和 rootless Docker 单独用允许沙箱就够了。开启特权模式时发现的问题我们不予受理，App 也会要求你确认这一点。

### 开机自启动

键 `run_at_boot`，配合 `run_at_boot_priority`。仅限 App。手机开机时、在锁屏之前，通过 App 安装的启动模块拉起容器。容器按 **设置**、**自启动优先级** 中设定的顺序启动；把网关容器排在使用它做路由的容器之前。

## 高级选项

### 环境变量

`--env=PATH`，键 `env_file`。一个由 `KEY=value` 行组成的文件，每行一个，`#` 开头为注释。这些变量会为容器的 init 以及每个 `enter` 和 `run` 会话设置。App 会替你编辑该文件。

在容器内，它们位于 `/run/droidspaces.env`，登录 shell 通过 `/etc/profile.d` 读取。在 `zsh`、`fish` 或其他跳过它的 shell 中，容器启动后执行一次 `source /run/droidspaces.env`。由 systemd 启动的服务拿不到这些变量。

### Bind 挂载

`--bind=SRC:DEST[:ro][:owner[=UID]]`，键 `bind_mounts`。让宿主机的目录在容器内 `DEST` 处可见，加 `:ro` 则为只读（也接受默认的 `:rw`）。可以重复该参数，或用逗号分隔多个条目。目标必须是容器内的绝对路径，且不能是 `/`，源也不能是宿主机的 `/`。启动时缺失的源会被跳过并给出警告，而不是让启动失败。无法识别的选项会被拒绝。

在[非特权容器](#非特权容器)中，挂载进来的文件夹里的文件保留它们在宿主机上的所有者，而这些所有者不属于容器，因此在容器内它们全都显示为 `nobody`，容器的 root 也只能做"其他用户"可以做的事。App 中的 **为容器用户授予访问权限**，即命令行上的 `:owner`，可以为其中一个所有者改变这一点：该文件夹在宿主机上的所有者会成为容器的 root（`:owner=1000` 则让它成为用户 1000），该用户在那里写入的内容在宿主机上归文件夹的所有者所有。其他所有者仍显示为 `nobody`。这就是 systemd-nspawn 的 `rootidmap`。

- 属于宿主机 root 的文件夹不会被映射：否则容器的 root 就会以宿主机 root 的身份写入。它会照常挂载，并给出警告。
- 它需要 Linux 5.12 或更新版本，以及允许 idmapped mount 的文件系统：ext4 和 vfat 从 5.12 开始支持，f2fs（Android 的 `/data`）要到更晚的版本才支持，不过 Android 的 5.15 内核已经带有该支持。`droidspaces check` 会向内核查询，并报告为 `idmapped_binds`。无法做到时，文件夹会照常挂载，并给出警告。
- 这种挂载始终是 `nosuid` 和 `nodev`，文件夹内部的其他挂载不会显示出来。不过，从容器内设置的 setuid 位会留在文件上，如果 Linux 宿主机上的文件系统没有以 `nosuid` 挂载，另一个本地用户就可以以文件夹所有者的身份运行该文件。Android 的 `/data` 也是如此：它只在 Droidspaces 启动目录形式 rootfs 的容器之前是 `nosuid`，因为否则 `sudo` 和 `su` 在这样的容器里无法工作。
- 所有者的 uid 也会用作组 ID，与 systemd 的做法一致：新文件会得到该组，而属于其他组的文件显示为 `nogroup`。
- 源路径按原样使用，不能包含符号链接，否则能修改其上层目录的人就可以把它指向另一个文件夹。包含符号链接时，文件夹会照常挂载，并给出警告：请填写真实路径，例如用 `/storage/emulated/0/...` 而不是 `/sdcard/...`（共享存储是 FUSE，本来就无法映射）。
- 在特权容器中，该选项会被忽略并给出警告：它的 root 就是宿主机自己的 root。

无法使用 `:owner` 时（内核较旧、文件夹属于宿主机的 root，或者容器内有不止一个用户需要它），改为在宿主机一侧用 POSIX ACL 为需要该文件夹的用户授予访问权限。非特权容器内 uid 为 N 的用户，在宿主机上的 uid 是 1024000000 + N：uid 为 104 的 `jellyfin` 用户是 1024000104，容器内的 root 是 1024000000。为该 uid 授予读写权限，并添加默认条目让新文件也带上这项授权，这样无论容器转换成哪种类型，文件夹都能继续使用，而所有者和权限模式保持不变：

```sh
setfacl -R -m u:1024000104:rwX /data/jellyfin
setfacl -R -d -m u:104:rwX,u:1024000104:rwX /data/jellyfin
```

第一行让容器的 `jellyfin` 现在就能访问；第二行让以后创建的每个文件和文件夹都对它开放，无论它是特权容器的 uid 104，还是非特权容器的 1024000104。在容器内，这些文件的所有者仍显示为 `nobody`，但内核会用真实的 uid 检查 ACL。文件系统必须支持 ACL（Android 的 `/data` 以 `acl` 挂载），而且命令必须以宿主机的 root 身份运行：Android 没有 `setfacl`，因此请在挂载了该文件夹的特权容器中运行，例如转换之前的这个容器。只有列出的用户能够访问；容器的 root 和其他用户仍被挡在外面，除非用同样的方式添加。

### 自定义 init 二进制

`--init=PATH`，键 `custom_init`。用来代替 `/sbin/init` 作为 PID 1 运行的程序。适用于 init 放在别处的发行版，或在调试无法启动的 rootfs 时以 shell 作为 PID 1 启动。

## 存储

安装容器时选定一次。

**稀疏镜像**：rootfs 存放在一个 ext4 镜像文件里，由 Droidspaces 在启动时 loop 挂载。CLI 上对应 `--rootfs-img=PATH`，也可以接受块设备。无论宿主机使用什么文件系统，镜像的行为都一致，这在 Android 的 f2fs 上很重要；迁移容器时也只有一个文件需要复制。镜像的超级块表明需要时，会用 `e2fsck` 检查。你选择的大小是上限；文件随容器占用空间增长。App 之后可以 **调整稀疏镜像容量**，也可以用 **迁移至稀疏镜像** 把目录形式的容器转换过去。

**目录**：rootfs 就是一个普通目录，CLI 上是 `--rootfs=PATH`。从宿主机查看更简单。在 Android 上，只有在无法使用镜像时才用它。

**存储位置**：默认内部存储，或你选择的任何文件夹，包括 SD 卡和 U 盘。在多数存储卡使用的 exFAT 上，镜像会立即占满全部大小，因为 exFAT 不支持稀疏文件。无法容纳目录形式 rootfs 的位置会强制使用稀疏镜像。对于[非特权容器](#非特权容器)，这也包括它的 root 无法进入的任何文件夹，例如 `/data/media` 下的所有内容；存放在这种位置的目录形式容器，在迁移至稀疏镜像之前无法转换。

## 没有开关的设置项

**init 系统：** 任何能作为 PID 1 运行的 init 都可以：systemd、OpenRC、runit、s6、SysVinit、OpenWrt 的 procd。容器的 `/sbin/init` 必须存在，或者你用自定义 init 二进制指定另一个。App 的容器详情能识别 systemd、OpenRC、procd 和 runit，并让你管理它们的服务。

**主机名：** `--hostname=NAME`，键 `hostname`。默认为容器名。

**前台模式：** CLI 上的 `--foreground` 会把你的终端在整个启动过程中附着到容器控制台，这是排查容器起不来的最佳方式。在后台运行的容器有同样的控制台：[`console`](./Linux-CLI.md#console) 可以附着上去，再离开，不会停止任何东西。在 App 中，它是容器详情页上的 [**Console**（控制台）](./Usage-Android-App.md#控制台)。

---

上一页：[社区支持的设备](./community-supported-devices.md) | 下一页：[命令行参考](./Linux-CLI.md)
