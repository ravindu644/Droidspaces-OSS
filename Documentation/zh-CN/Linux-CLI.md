<!--
title: 命令行参考
section: Guides
order: 5
desc: droidspaces 的每条命令和每个参数、配置文件中的键、JSON 输出以及退出码。
keywords: droidspaces, cli, linux, container, command, line, reference, flags, config, file
-->

# 命令行参考

本页介绍如何在终端或脚本中运行容器。想在应用里做同样的事，请看 [Android 应用指南](./Usage-Android-App.md)；完整的项目示例见[实用配方](./Cool-things-you-can-do.md)。

`droidspaces` 二进制在 Linux 和 Android 上是同一个，命令和参数也一样。在 Android 上，应用会把它安装到 `/data/local/Droidspaces/bin/droidspaces`；打开 **加入系统路径** 设置并重启后，它会被链接到 `/system/bin`，root shell 就能直接按名字找到它。多数命令需要 root，内核则需要具备命名空间和其他一些特性：`droidspaces check` 会列出你的内核有哪些。

```
droidspaces [options] <command> [args]
droidspaces [options] run [--] <cmd> [args]
```

参数和命令可以以任意顺序出现，短形式和长形式可以互换，`=` 是可选的：`droidspaces -n web start` 和 `droidspaces start --name=web` 等价。唯一的例外是 `run`：它之后的所有内容都属于要执行的命令，因此请把你的参数放在它前面。

| 全局参数 | 含义 |
|---------------|---------|
| `-n`, `--name=NAME` | 容器名。当恰好只有一个容器在运行时，`stop`、`restart`、`enter`、`console`、`run`、`info` 和 `pid` 可以省略它。 |
| `-C`, `--conf`, `--config=FILE` | 从这个文件加载容器的配置。 |
| `--json` | `show`、`info` 和 `check` 的 JSON 输出。 |
| `--help` | 与 `help` 相同。 |
| `--version` | 与 `version` 相同。 |
| `DS_NO_PROXY=1` | 这是环境变量，不是参数：二进制会自己完成工作，而不是交给守护进程。 |

## 命令

| 命令 | 作用 |
|---------|--------------|
| [`start`](#start) | 启动容器。 |
| [`stop`](#stop) | 关闭一个或多个容器。 |
| [`restart`](#restart) | 停止运行中的容器，然后再次启动。 |
| [`enter`](#enter) | 在运行中的容器里打开 shell。 |
| [`console`](#console) | 把终端连接到运行中容器的控制台。 |
| [`run`](#run) | 在运行中的容器里执行一条命令。 |
| [`show`](#show) | 列出正在运行的容器。 |
| [`info`](#info) | 显示运行中容器的设置和实时状态。 |
| [`pid`](#pid) | 打印容器 init 的 PID。 |
| [`scan`](#scan) | 重新登记宿主机侧记录丢失的运行中容器。 |
| [`check`](#check) | 探测内核是否具备 Droidspaces 使用的一切。 |
| [`daemon`](#daemon) | 启动后台守护进程。 |
| [`mode`](#mode) | 说明命令是否经由守护进程执行。 |
| [`help`, `version`](#help-version) | 参数摘要和版本。 |

## 工作原理

- **工作目录**存放每个容器的配置、PID 文件和日志：在 Linux 上是 `/var/lib/Droidspaces`，在 Android 上是 `/data/local/Droidspaces`。
- **参数会在 `start` 时保存。** 每次启动都会把容器的配置连同你给出的参数写入 `<workspace>/Containers/<name>/container.config`，因此之后的命令只需要容器名。见[配置文件](#配置文件)。
- **列表会累加。** `--bind`、`--port` 和 `--upstream` 会把新条目加到已保存的条目之后，与已保存条目重叠的 `--port` 会被跳过并给出警告。要去掉条目，先给该参数一个空值来清空这个列表：`--upstream= --upstream=wlan0` 只留下 `wlan0`，单独的 `--port=` 则删除所有转发。配置文件遵循同样的规则：`=` 后面什么都没有的键会清空该列表。
- **守护进程。** `droidspaces daemon` 正在运行时，除 `check`、`help`、`version` 和 `mode` 外，每个命令都会交给它执行。守护进程接受 root 和 `droidspaces` 组的成员，因此这些用户无需 `sudo`。没有守护进程时，二进制自己完成工作，并且需要 root。`mode` 会告诉你当前是哪种情况。
- **运行中的容器由它自己应答。** 命令从运行中容器的监控进程读取它的配置，也就是它启动时使用的配置，因此对 `container.config` 的修改要到下次启动或重启时才生效。

## start

```
droidspaces --name=NAME --rootfs=DIR [flags] start          # 第一次启动，使用目录
droidspaces --name=NAME --rootfs-img=IMAGE [flags] start    # 第一次启动，使用 ext4 镜像
droidspaces --name=NAME [flags] start                       # 之后的启动，使用已保存的配置
droidspaces --config=FILE [flags] start                     # 使用配置文件
```

接受[参数](#参数)中的每个参数，并保存其中用于配置容器的那些。第一次启动需要容器名和 rootfs；之后 rootfs 由已保存的配置提供。`start` 只接受一个容器名。容器的 init 运行起来后它就会返回，除非你在终端里传入了 `--foreground`。要观察在后台运行的容器，请使用 [`console`](#console)。

## stop

```
droidspaces --name=NAME stop          # 一个容器
droidspaces --name=a,b,c stop         # 多个容器，依次停止
droidspaces stop --all                # 所有运行中的容器，同时停止
```

按容器的 init 系统所期望的方式请求 init 关机，最多等待 15 秒，然后强制结束它。

`--all` 不接受容器名。所有容器都已停止或没有容器在运行时，它以 `0` 退出；有容器停止失败，或 35 秒后仍在停止时，以 `1` 退出。[关机单元](./Installation-Linux.md#可选关机时停止容器)运行的就是它。

## restart

```
droidspaces --name=NAME [flags] restart
```

容器必须正在运行。`restart` 停止容器后再次启动，期间其他操作无法介入；镜像 rootfs 会保持挂载，因此很快。它会重新读取 `container.config`，所以容器运行期间所做的修改会生效，参数的处理方式与 `start` 相同。在容器内执行 `reboot` 会像 LXC 那样，用它启动时的配置再次启动，因此修改要等到 `restart` 才生效。

## enter

```
droidspaces --name=NAME enter          # root shell
droidspaces --name=NAME enter USER     # 以 USER 身份登录的 shell
```

通过容器自己的 `su -l USER` 登录。没有 `su` 时，它会启动 `/etc/passwd` 中该用户的 shell，再不行则启动 `/bin/bash`、`/bin/ash` 和 `/bin/sh` 中第一个存在的。经由守护进程时，`enter` 需要终端。

## console

```
droidspaces --name=NAME console    # 连接，按 Ctrl+Alt+Q 断开
```

控制台是容器的 init 输出启动和关机消息的终端；如果 init 在那里运行登录程序，登录提示也在那里。`console` 先显示本次运行最后 16 KB 的输出，之后显示新内容，并把你的输入传过去。留在那里运行的全屏程序会重新绘制自己。它需要终端。

**Ctrl+Alt+Q** 会断开连接，关闭终端也一样。容器会继续运行，你可以随时再次连接，次数不限。你在控制台上留下的登录会话，对下一个连接的人来说仍然是打开的。在容器内执行 `reboot` 时控制台会保持连接，容器停止时则结束。

最多可以同时连接八个终端，`start --foreground` 也计算在内。它们显示同一个控制台，包括在其中任何一个里输入的内容。最后一个连接或调整大小的终端决定控制台的大小；它离开后，控制台会恢复为某个仍在连接的终端的大小。控制台有输出时，如果某个终端一秒内没有接收任何输出，它会被断开，这样就不会拖住容器。

由没有这条命令的版本启动的容器，需要先重启一次。

## run

```
droidspaces --name=NAME run CMD [ARGS]             # 运行一个程序
droidspaces --name=NAME run 'CMD | CMD'            # 含空格的单个参数会通过 /bin/sh -c 运行
droidspaces --name=NAME --user=USER run CMD        # 通过 su 以另一个账号运行
droidspaces --name=NAME --stdin run CMD < FILE     # 把你的输入送给命令
```

| 参数 | 含义 |
|--------|---------|
| `-u`, `--user=USER` | 通过容器的 `su - USER -c`，以这个账号运行。默认：root。 |
| `--stdin` | 把你的输入传给命令。经由守护进程且不在终端中运行时，不加它 `run` 就读不到任何输入。 |

命令从 `/` 开始运行，并会为 NixOS 把 `/run/current-system/sw/bin` 加入 `PATH`。紧跟在 `run` 后面的 `--` 会被去掉，与 `env` 的做法相同。`run` 以命令自身的状态码退出，见[退出码](#退出码)。

命令永远不会直接拿到你的终端。当你的输入和输出都是终端时，它会得到容器自己的一个终端，按键和输出在两者之间传递；命令留在后台的作业会在命令结束时被挂断，就像通过 ssh 那样，除非它自行脱离了终端（`setsid`、`nohup`）。在其他任何情况下，例如 `run CMD | less`，如果它的输入是终端，会被替换为 `/dev/null`；它的输出通过一个在命令结束时关闭的管道复制到你的输出；并且没有 `/dev/tty` 可供它打开。你重定向的管道和文件会原样交给它。

## show

```
droidspaces show              # 运行中容器的表格：名称和 PID
droidspaces --json show       # 同上，另有系统、地址、运行时间、CPU 和内存
```

## info

```
droidspaces --name=NAME info           # 设置和实时状态，文本形式
droidspaces --name=NAME --json info    # 同样的内容，JSON 形式
```

容器必须正在运行。

## pid

```
droidspaces --name=NAME pid    # 宿主机看到的容器 init 的 PID，或 NONE
```

## scan

```
droidspaces scan
```

找出宿主机侧配置或 PID 文件丢失的运行中容器并重新登记，依据是每个容器的监控进程所持有的信息：它启动时使用的配置和 init 的 PID。不会从容器内部读取任何内容。它还会删除过期的 PID 文件，卸载 `/mnt/Droidspaces` 下不再有容器使用的镜像 rootfs 挂载，并在发现没有监控进程的容器 init 时给出警告，附上用来停止它的 `kill -KILL` 命令。没有指定名称的命令在找不到任何运行中的容器时，会自动执行一次扫描。

## check

```
droidspaces check           # 报告，分为必须、推荐和可选三组
droidspaces --json check    # 每项探测为 0 或 1，见 JSON 输出
```

`check` 不需要 root，也从不经由守护进程。没有 root 时，`root` 以及若干命名空间和网络探测会报告为缺失，因此要得到真实结果请以 root 运行。

## daemon

```
droidspaces daemon                 # 在后台启动
droidspaces daemon --foreground    # 保持在前台，供服务管理器使用
```

需要 root；如果已经有守护进程在应答，它会拒绝启动。`init/` 中的 systemd 单元和 Android init 服务运行的都是 `droidspaces daemon --foreground`。

收到 `SIGUSR2` 时，守护进程会用磁盘上的二进制替换自己，前提是那个二进制能够运行。容器和已打开的会话会继续运行。应用在更新后端后会发送这个信号，因为从 Magisk 或 APatch 的 root shell 启动的守护进程会继承该 shell 的系统调用过滤器。在 Linux 上，`systemctl restart droidspaces` 的作用相同。

## mode

```
droidspaces mode    # 有守护进程在应答时打印 daemon，否则打印 direct
```

## help, version

```
droidspaces help       # 在一屏内列出每条命令和每个参数
droidspaces version    # 版本，例如 v7.2.0
```

## 参数

每个用于配置容器的参数都会在 `start` 时保存到其配置文件中，因此只需提供一次。[容器设置](./Features.md)说明了每个参数的作用和使用场景；这里的表格是语法。旧写法 `--allow-userns` 仍可代替 `--allow-sandboxing` 使用。

**常规**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `-n`, `--name` | 容器名；`stop` 时可用逗号分隔多个 | `name` |
| `-r`, `--rootfs` | 含 rootfs 的目录 | `rootfs_path` |
| `-i`, `--rootfs-img` | ext4 镜像文件或块设备 | `rootfs_path` |
| `-h`, `--hostname` | 容器内主机名，默认与容器名相同 | `hostname` |
| `-C`, `--conf`, `--config` | 要加载的配置文件 | |

**网络**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `--net` | `nat`（默认）、`gateway`、`macvlan`、`host`、`none` | `net_mode` |
| `--nat-ip` | `172.28.0.0/16` 内的固定地址，仅 NAT | `static_nat_ip` |
| `--upstream` | 发送 NAT 流量所用的接口，逗号分隔，支持通配符；会关闭自动检测 | `upstream_interfaces` |
| `--port` | `HOST[:CONTAINER][/tcp\|udp\|tcp6\|udp6]`，默认 `tcp`，范围写作 `a-b:a-b`，可重复或用逗号分隔，仅 NAT | `port_forwards` |
| `--gateway`, `--gateway-container` | 充当路由器的运行中容器，网关模式必需 | `gateway_container` |
| `--gateway-iface` | LAN 接口在网关内的名称，默认 `eth1` | `gateway_lan_ifname` |
| `--gateway-net` | LAN 网段名称，默认 `lan` | `gateway_net` |
| `--gateway-bridge` | 宿主机网桥名称，默认 `ds-<gateway-net>` | `gateway_bridge` |
| `--macvlan-parent` | 宿主机网卡，Macvlan 模式必需 | `macvlan_parent` |
| `--macvlan-mode` | `bridge`（默认）、`private`、`vepa`、`passthru` | `macvlan_mode` |
| `-I`, `--disable-ipv6` | | `disable_ipv6` |
| `-d`, `--dns` | 解析器，逗号分隔 | `dns_servers` |

**集成与硬件**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `-S`, `--enable-android-storage` | 仅 Android | `enable_android_storage` |
| `-H`, `--hw-access` | | `enable_hw_access` |
| `--allow-vts` | 配合 `--hw-access`，保留宿主机的 `tty1` 到 `tty6` 可见 | `allow_vts` |
| `--gpu` | | `enable_gpu_mode` |
| `--anland` | 仅 Android，通过 Anland 应用使用 Wayland 桌面 | `enable_anland` |
| `--zygone` | 仅 Android，通过 Zygone 模块在手机屏幕上显示桌面 | `enable_zygone` |

**资源限制**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `--memory` | 带 `K`、`M`、`G` 或 `T` 的大小，最小 `4M` | `memory_limit`，单位为字节 |
| `--allow-swap` | | `allow_swap` |
| `--pids-limit` | 进程数，16 到 4194304 | `pids_limit` |
| `--cpus` | 核心数，允许小数，最小 `0.01` | `cpu_quota` 和 `cpu_period`，单位为微秒 |
| `--cpuset-cpus` | CPU 编号和范围，例如 `0-3,6`；留空则取消固定 | `cpuset_cpus` |

**安全与启动**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `--unprivileged` | 在用户命名空间中运行；需要[为此准备的](./Installation-Linux.md#可选非特权容器) rootfs | `unprivileged` |
| `-P`, `--selinux-permissive` | | `selinux_permissive` |
| `--allow-sandboxing` | | `allow_sandboxing` |
| `-V`, `--volatile` | | `volatile_mode` |
| `--force-cgroupv1` | | `force_cgroupv1` |
| `--privileged` | `nomask`、`nocaps`、`noseccomp`、`shared`、`full`，逗号分隔 | `privileged` |

**高级选项**

| 参数 | 值 | 配置键 |
|------|-------|------------|
| `-E`, `--env` | 由 `KEY=value` 行组成的文件，每次启动、`enter` 和 `run` 时都会重新读取；含有 `.` 或 `..` 部分的路径会被拒绝 | `env_file` |
| `-B`, `--bind`, `--bind-mount` | `SRC:DEST[:ro][:owner[=UID]]`，可重复或用逗号分隔；再次给出已保存的 `SRC:DEST` 时，以这次的选项为准，这次没写的选项会被去掉；在非特权容器中，`:owner` 会[映射文件夹的所有者](./Features.md#bind-挂载) | `bind_mounts` |
| `--init` | init 二进制的绝对路径，不能含空格，默认 `/sbin/init` | `custom_init` |
| `-f`, `--foreground` | 把你的终端连接到容器的控制台；按 Ctrl+Alt+Q 会停止容器。不在终端中启动时会关闭它 | `foreground` |
| `--reset` | 将配置重置为默认值，保留容器名、rootfs 和 `--unprivileged` | |

**会话参数**，不会被保存

| 参数 | 作用 |
|------|--------------|
| `-u`, `--user` | `run` 使用的账号。 |
| `--stdin` | 把你的输入传给 `run` 命令。 |
| `--json` | `show`、`info` 和 `check` 的 JSON 输出。 |

## 配置文件

一个普通的 `key=value` 文件，每行一个键，键名来自上面的表格，另外还有第一次启动时添加的 `uuid`。Droidspaces 只读取一个文件：`--config` 指定的文件；没有指定时，如果给出了 `--rootfs` 或 `--rootfs-img`，则是 rootfs 所在目录中的 `container.config`；否则是 `<workspace>/Containers/<name>/container.config`。`start` 会保存到它所使用的文件，并且总会保存到工作目录中的那一份。

```ini
name=web
hostname=web
rootfs_path=/var/lib/Droidspaces/Containers/web/rootfs.img
net_mode=nat
port_forwards=80:80/tcp,443:443/tcp
bind_mounts=/srv/www:/var/www:ro
memory_limit=1073741824
cpu_quota=200000
cpu_period=100000
allow_sandboxing=1
```

Droidspaces 把布尔值写成 `0` 或 `1`，读取时也接受 `true`/`false`、`yes`/`no` 和 `on`/`off`。后端不认识的键（例如应用的 `run_at_boot`）会原样保留。容器运行时，它启动时使用的配置可以在容器内的 `/run/droidspaces/container.config` 看到。这份副本是只读的，供容器内的脚本读取：修改它不会产生任何效果，因为宿主机从不读取它。

## JSON 输出

每种 JSON 输出都是单行的一个扁平对象，只包含字符串和整数。开关类的值为 `0` 或 `1`，限制为 `0` 表示没有限制。

**`show --json`**，在一台装有三个容器、都没有运行的宿主机上：

```json
{"total":3,"ram_total_kb":16047624,"running":[]}
```

- `total`：工作目录中的容器数，无论是否在运行。`ram_total_kb`：宿主机的内存。
- `running`：每个运行中的容器对应一个对象，包含 `name`、`pid`、`os`（其 `os-release` 中的 `PRETTY_NAME`）、`hostname`、`ip` 和 `ip6`（它的地址，逗号分隔，不含环回地址和 IPv6 链路本地地址）、`anland_sock`、`uptime_sec`、`uptime`（文本形式）、`ram_used_kb`、`cpu_permill`（250 ms 内占宿主机 CPU 的份额，0 到 1000）、`ram_limit_kb`、`cpu_limit_permill`（它可以使用的宿主机在线 CPU 份额：取 CPU 限制与 init 可以运行的核心（例如固定核心后）两者中较小的一个，可以使用全部时为 0）和 `swap_allowed`。

**`info --json`** 包含上面 `running` 中单个容器的键，另外还有：

- `host_platform`（`Android` 或 `Linux`）、`host_arch`、`ram_total_kb`。
- `networking_mode`（`NAT`、`host`、`none`、`gateway` 或 `macvlan`），然后视模式而定：`nat_ip` 和 `upstream_interfaces`；`gateway_container`、`gateway_net`、`gateway_bridge` 和 `gateway_iface`；或 `macvlan_parent` 和 `macvlan_mode`。
- `disable_ipv6`、`hw_access`（`full`、`GPU` 或 `none`），在 Android 上还有 `android_storage`、`anland` 和 `zygone`。对于运行中的容器，只有这次启动得到了 Zygone 的文件夹时，`zygone` 才为 `1`。
- `selinux`（`Permissive` 或 `Enforcing`），仅在有 SELinux 的宿主机上。
- `volatile_mode`、`unprivileged`、`force_cgroup_v1`、`memory_limit`（字节）、`cpu_quota`、`cpu_period`、`cpuset_cpus`（固定了核心的容器所运行的 CPU，未固定时为空）、`pids_limit`、`sandboxing_allowed`、`vts_allowed`、`foreground_mode`、`dns_servers`、`port_forwards`、`privileged_mode`（设置时才有）、`bind_mount_count`、`env_var_count`。

不适用的键会被省略；各项限制读取自容器的 cgroup，而不是它的配置。

**`check --json`**，不以 root 运行，有删减：

```json
{"root":0,"kernel_version":1,"pid_ns":0,"mnt_ns":0, ... ,"user_ns":1,"version":"7.2.0","requirements_met":0}
```

每项探测一个键：`root`、`kernel_version`、`pid_ns`、`mnt_ns`、`uts_ns`、`ipc_ns`、`pivot_root`、`procfs`、`sysfs`、`seccomp` 是必需的；`epoll`、`signalfd`、`pty`、`devpts`、`loop`、`ext4`、`cgroup2`、`cgroup_ns`、`mount_api`、`idmapped_binds`、`devtmpfs` 是推荐的；`fuse`、`tun`、`overlayfs`、`net_ns`、`bridge`、`veth`、`macvlan`、`ipv6_nat`、`memory_limit`、`swap_limit`、`cpu_limit`、`cpu_accounting`、`pids_limit`、`cpu_pinning`、`user_ns` 是可选的。所有必需的探测都通过时，`requirements_met` 为 `1`。在 Android 上还有两个不属于内核探测的键：安装了 Zygone 模块时 `zygone` 为 `1`，它的守护进程正在提供屏幕时 `zygone_daemon` 为 `1`。

## 示例

```bash
# 第一次从镜像创建容器，并转发一个端口
sudo droidspaces --name=web --rootfs-img=/srv/web.img --port=8080:80 start

# 之后的启动只需要容器名
sudo droidspaces --name=web start

# 在控制台上观察启动过程
sudo droidspaces --name=web --foreground start

# 查看运行中容器的控制台，按 Ctrl+Alt+Q 离开
sudo droidspaces --name=web console

# 以指定用户进入 shell，以及带管道的单次命令
sudo droidspaces --name=web enter alice
sudo droidspaces --name=web run sh -c 'ps aux | grep nginx'

# 把脚本通过管道送进容器
sudo droidspaces --name=web --stdin run sh -s < setup.sh

# 一台 OpenWrt 路由器，以及一个位于它后面的客户端
sudo droidspaces --name=openwrt --rootfs=/srv/openwrt --net=nat start
sudo droidspaces --name=kali --rootfs=/srv/kali --net=gateway --gateway=openwrt start

# 接入有线 LAN 并拥有自己地址的容器
sudo droidspaces --name=ubuntu --rootfs=/srv/ubuntu --net=macvlan --macvlan-parent=eth0 start

# 试用一下，不保留
sudo droidspaces --name=scratch --rootfs=/srv/ubuntu --volatile start

# 以 JSON 查看正在运行的容器
sudo droidspaces --json show
```

## 文件位置

路径中的 `<name>` 会把容器名里的空格换成短横线。

| 路径 | 内容 |
|------|----------|
| `<workspace>/Containers/<name>/` | 容器的配置；对于由应用安装的容器，还包括其 rootfs |
| `<workspace>/Logs/<name>/log` | 每次启动、停止和重启的日志 |
| `<workspace>/Logs/<name>/console` | 容器在控制台上输出的内容 |
| `<workspace>/Logs/droidspacesd.log` | 守护进程日志 |
| `/mnt/Droidspaces/<name>` | 容器运行期间镜像 rootfs 的挂载位置 |

## 退出码

| 退出码 | 含义 |
|------|---------|
| `0` | 成功。`check --json` 总是以 `0` 退出：请改看 `requirements_met`。 |
| `1` | 参数值有误（例如 `--net=foo`）、没有 root、`check` 发现缺少必需特性、`start` 没有可启动的 rootfs、没有运行中的容器或有多个运行中的容器时未指定名称、`pid` 打印了 `NONE`、`stop` 列表或 `stop --all` 中有容器失败，或守护进程拒绝了你。 |
| `2` | 命令行输入有误：未知、有歧义或不完整的参数，或者缺少命令、命令未知。如果有相近的正确写法，错误信息会给出最接近的那个。 |
| `255` | `start`、`stop` 或 `restart` 失败，或者 `info`、`enter`、`console` 或 `run` 发现容器没有运行。 |

`run` 和 `enter` 则以命令或 shell 自身的状态码退出：被信号终止时为 `128` 加信号编号，命令不存在时为 `127`，命令存在但无法运行时为 `126`。如果命令自身以 `255` 退出，看起来就和 Droidspaces 的失败一样。

---

上一页：[容器设置](./Features.md) | 下一页：[显示、音频与桌面](./Graphics-and-Audio.md)
