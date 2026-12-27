<!--
title: 实用配方
section: Recipes
order: 1
desc: 在手机上用 Droidspaces 搭建的东西：通过 Tailscale 让手机成为随处可访问的家庭服务器，并用 UFW 和 Fail2Ban 加固；在容器里运行 Docker；让 Wi-Fi 保持唤醒的看门狗；以及用 Zygone 在手机屏幕上显示桌面。
keywords: droidspaces, recipes, android, server, tailscale, ufw, fail2ban, docker, nested, container, wifi, power, save, desktop, zygone, wayland
-->

# 实用配方

四样人们会在手机上用 Droidspaces 搭建的东西。每一项都假设容器已经能启动并能上网，[安装指南](./Installation-Android.md)可以带你走到这一步。命令针对 Debian 和 Ubuntu；其他发行版也有相同的软件包，只是名称不同。

## 把手机变成随处可访问的家庭服务器

一个带 SSH 的容器，无论你在哪里都能通过 Tailscale 从笔记本访问它，并且不向互联网开放任何端口。Tailscale 会为你的账号下每台设备分配一个私有地址，并在它们之间建立加密隧道，因此你永远不需要在路由器上做端口转发。

**开始之前：** 容器必须处于 NAT 模式（默认）或网关模式。在主机模式下，容器内的防火墙会和手机自身的网络机制冲突。UFW 和 Fail2Ban 需要内核中额外的 netfilter 选项；[内核指南](./Kernel-Configuration.md#step-2-firewall-support-optional)列出了它们。以下所有操作都在容器内以 root 身份执行。

**1. 创建你自己的用户：** 发行版通常自带一个 UID 为 1000 的默认用户。把它替换成你的用户，授予 `sudo`，并设置密码：

```bash
DEFAULT_USER=$(getent passwd 1000 | cut -d: -f1)
[ -n "$DEFAULT_USER" ] && userdel -r "$DEFAULT_USER"
useradd -m -u 1000 -s /bin/bash alice
usermod -aG sudo alice
passwd alice
```

**2. SSH，并关闭 root 登录：**

```bash
apt update && apt install -y openssh-server
sed -i 's/^#\?PermitRootLogin.*/PermitRootLogin no/' /etc/ssh/sshd_config
systemctl restart ssh
```

**3. Tailscale：** 安装并登录；命令会打印一个链接，可在任意设备上打开：

```bash
curl -fsSL https://tailscale.com/install.sh | sh
tailscale up
```

此后，在你 Tailscale 账号下的任何其他设备上，都可以执行 `ssh alice@<container name>`，名称以 Tailscale 管理控制台中显示的为准。

**4. UFW：** 拒绝一切不是通过 Tailscale 到达的流量：

```bash
apt install -y ufw
ufw default deny incoming
ufw default allow outgoing
ufw allow in on tailscale0
ufw --force enable
```

UFW 会回复 `Firewall is active and enabled on system startup`。如果容器在禁用 IPv6 的情况下运行，请先在 `/etc/default/ufw` 中设置 `IPV6=no`，否则 UFW 无法启动。

**5. Fail2Ban**，在多次登录失败后封禁对应地址。把下面的内容放进 `/etc/fail2ban/jail.local`，并填好你的 Tailscale 地址和 LAN 子网，以免把自己锁在外面：

```ini
[DEFAULT]
bantime  = 1h
findtime = 10m
maxretry = 5
banaction = ufw
ignoreip = 100.x.y.z 172.28.0.0/16 192.168.1.0/24

[sshd]
enabled = true
port    = ssh
backend = systemd
```

```bash
apt install -y fail2ban
systemctl restart fail2ban
fail2ban-client status sshd
```

最后一条命令会打印 `Status for the jail: sshd`，以及失败次数和封禁数量。

在容器设置中打开 **开机自启动**，服务器就会随手机一起启动。

## 在容器里运行 Docker

在每个受支持的内核上，Docker 都能运行在 Droidspaces 容器里，因此 Portainer、Home Assistant、Pi-hole 或任何为 Docker 打包的软件都能跑在手机上。

仓库中的 Base 和 XFCE 镜像已经安装并配置好 Docker。安装一个、启动它，下面这条命令会立刻打印 `Hello from Docker!`：

```bash
docker run --rm hello-world
```

Minimal、bspwm 和 OpenWrt 镜像不包含它。本配方剩下的部分适用于这些镜像，以及你自己准备的 rootfs。

**开始之前：** 容器需要自己的网络栈，因此要用 NAT 模式（默认）或网关模式；在主机模式下 Docker 无法创建自己的网桥。它需要 ext4 文件系统来存放 Docker 的 `overlay2` 存储，稀疏镜像 rootfs 正好提供这一点。在 Debian 和 Ubuntu 上，App 的安装器已经把 `iptables` 切换到 legacy 后端，这是 Android 内核所要求的；对于你自己准备的 rootfs，请手动执行：

```bash
update-alternatives --set iptables /usr/sbin/iptables-legacy
update-alternatives --set ip6tables /usr/sbin/ip6tables-legacy
```

**1. 安装 Docker**，使用它自己的脚本，然后让你的用户无需 `sudo` 即可运行它：

```bash
curl -fsSL https://get.docker.com | sh
usermod -aG docker alice
```

**2. 检查：** 下面这条命令会打印 `Hello from Docker!`：

```bash
docker run --rm hello-world
```

**3. 可选：用户命名空间重映射：** 在容器设置中打开 **允许沙箱** 后，Docker 可以在重映射的用户范围内运行它的容器，这样 Docker 容器内的 root 就不再是 Droidspaces 容器内的 root。把下面的内容放进 `/etc/docker/daemon.json` 并重启 Docker：

```json
{ "userns-remap": "default" }
```

这是维护者手机上的配置：Ubuntu 24.04、稀疏镜像、网关模式、Docker 29（使用 `overlay2` 和 `userns-remap`），运行在 5.15 内核上。

**在[非特权容器](./Features.md#非特权容器)中**，Docker 的安装和运行方式相同，而且 Docker 容器内的 root 也不是设备的 root。有两件事取决于内核。`overlay2` 需要允许用户命名空间挂载 OverlayFS 的内核，主线内核从 5.11 开始支持；在更旧的内核上，Docker 会退回到较慢的 `vfs`，它会完整复制每一层。另外，许多 Android 4.x 内核需要[一个补丁](./Kernel-Configuration.md#4x-内核上的非特权容器)，Docker 才能配置自己的网络。`docker info` 会显示正在使用的存储驱动。

如果 Docker 守护进程无法启动，请在终端中手动运行 `dockerd`。它的输出会指出缺少的内核选项或失败的网络步骤。

**在早于 5.x 的内核上**，还有两个问题可能出现。Docker 的设备管理会使用这些内核没有的 BPF attach 类型，表现为 `Invalid argument`；请在 `daemon.json` 中放入 `"exec-opts": ["native.cgroupdriver=cgroupfs"]` 和 `"storage-driver": "vfs"`。另外，如果无法使用 NAT 模式而容器必须以主机模式运行，作为最后手段，可以关闭 Docker 自己的网络功能。此时 Docker 容器需要 `--network host` 才能访问互联网：

```json
{ "iptables": false, "ip6tables": false, "bridge": "none" }
```

## 让 Wi-Fi 保持唤醒

息屏后 Android 会让 Wi-Fi 无线电进入省电模式，容器里的服务器会变得迟钝或掉线。系统没有对应设置，所以用一个很小的容器每分钟把它关掉。

容器必须处于主机模式：其他任何模式都看不到手机的 `wlan0`。可以专门用一个最小的 Alpine 容器来做这件事。

**1. 安装 `iw`**：Alpine 上用 `apk add iw`，Debian 和 Ubuntu 上用 `apt install iw`。

**2. 看门狗脚本**，放在 `/usr/local/bin/wifi-watchdog.sh`，并用 `chmod +x` 赋予可执行权限：

```sh
#!/bin/sh
while true; do
    if iw dev wlan0 get power_save 2>/dev/null | grep -q on; then
        iw dev wlan0 set power_save off
    fi
    sleep 60
done
```

**3. 用服务让它持续运行：** 在 Alpine 上，创建 `/etc/init.d/wifi-watchdog`：

```sh
#!/sbin/openrc-run
name="Wi-Fi power save watchdog"
command="/usr/local/bin/wifi-watchdog.sh"
command_background=true
pidfile="/run/${RC_SVCNAME}.pid"
depend() {
    need networking
}
```

```bash
chmod +x /etc/init.d/wifi-watchdog
rc-update add wifi-watchdog default
rc-service wifi-watchdog start
```

在 systemd 发行版上，创建 `/etc/systemd/system/wifi-watchdog.service`：

```ini
[Unit]
Description=Wi-Fi power save watchdog
After=network.target

[Service]
ExecStart=/usr/local/bin/wifi-watchdog.sh
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
```

```bash
systemctl enable --now wifi-watchdog
```

一分钟之内，`iw dev wlan0 get power_save` 就会打印 `Power save: off`。这个容器也要打开 **开机自启动**。

<a id="desktop-on-screen"></a>

## 在手机屏幕上显示桌面

[Zygone](https://github.com/ravindu644/zygone) 把容器的桌面显示在手机自己的屏幕上，并带有触摸和声音。它是一个独立的 root 模块，需要 Android 10 或更新版本。

**开始之前。** 你需要一个以 systemd 启动的容器。仓库中的 XFCE 和 bspwm 镜像已经配置好桌面：使用它们时，跳过第 3 步。

**1. 安装 Zygone。** 在 KernelSU、Magisk 或 APatch 中把它的 zip 作为模块安装，然后重启。下载地址和对手机的测试见它的 [Getting started](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md) 页面。

**2. 打开 Zygone 显示。** 点容器卡片上的三个点，再点 **Edit configuration**（编辑配置），在集成与硬件下打开 **Zygone display**（Zygone 显示），然后保存。无法打开时，它下方的文字会[说明原因](./Features.md#zygone-display)。

**3. 在容器中配置桌面：** [Plasma](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma/README.md)、[Plasma Mobile](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma-mobile/README.md) 或 [XFCE](https://github.com/ravindu644/zygone/blob/main/docs/desktops/xfce/README.md)。每个页面都有软件包、让桌面随容器启动的服务文件，以及声音的配置。

**4. 启动容器，** 或者重启它。手机屏幕会切换到桌面，以后每次启动也是如此。

按住音量下键 5 秒可回到 Android。[Zygone 的应用](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md#the-app)可以把桌面带回来。

手机的 GPU，以及不以 root 运行的桌面，见[显示、音频与桌面](./Graphics-and-Audio.md)。

---

上一页：[Anland](./Anland.md) | 下一页：[故障排查](./Troubleshooting.md)
