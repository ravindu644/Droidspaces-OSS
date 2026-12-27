[English](../../README.md) | 简体中文

<img src="../resources/readme/hero-zh.png" alt="真正的 Linux，运行在 Android 上，systemd 等功能一应俱全。Droidspaces 直接在手机自身的内核上运行完整的 Linux 发行版。" width="100%">

[![Latest release](https://img.shields.io/github/v/release/ravindu644/Droidspaces-OSS?label=Release&style=for-the-badge)](https://github.com/ravindu644/Droidspaces-OSS/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=for-the-badge)](../../LICENSE)
[![Website](https://img.shields.io/badge/Website-droidspaces.org-1F6FEB?style=for-the-badge&logo=googlechrome&logoColor=white)](https://www.droidspaces.org)
[![Telegram channel](https://img.shields.io/badge/Telegram-Channel-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/Droidspaces)

# Droidspaces

Droidspaces 在已 root 的 Android 手机或 Linux PC 上，以容器方式运行完整的 Linux 发行版。每个容器都在宿主机内核上启动自己的 init 系统，无论是 systemd、OpenRC 还是其他。

**这并非模拟器，也不是虚拟机**，程序以原生速度运行。所有功能都由一个约 450 KB 的静态二进制完成，Android 应用则负责驱动它，让你无需终端即可上手。

- **真正的 Linux 系统，不是 chroot，不是 PRoot，也不是虚拟机：** Ubuntu、Debian、Fedora、Arch、Alpine、NixOS、OpenWrt 等发行版都以自己的 init 作为 PID 1 启动。服务、定时器、在容器内执行 `reboot`，一切都能正常工作。
- **开箱即用的网络：** NAT 模式让每个容器无需任何配置就拥有自己的地址和互联网访问。网关模式让容器经由一个路由器容器（例如 OpenWrt）上网，macvlan 则让容器直接接入你的有线局域网。
- **运行在手机上的桌面环境：** 借助独立的 root 模块 [Zygone](https://github.com/ravindu644/zygone)，容器的桌面会显示在手机自己的屏幕上，并带有触摸、声音和手机的 GPU。[Anland](Anland.md) 是另一种方式，通过它的应用显示。
- **容器里还能跑容器：** Docker 和 Podman 可以在容器内运行，**允许沙箱** 还能让 rootless Docker 和 Podman、Flatpak 以及 bwrap 构建自己的沙箱。
- **容器内的 root 不必是容器外的 root：** [非特权容器](Features.md#非特权容器)运行在用户命名空间中，因此它的 root 在设备上只是一个普通用户。可以在安装时选择，也可以之后在应用里转换容器。
- **需要时能访问硬件：** 一个开关就能让容器获得真正的 `/dev`：GPU、USB 和块设备。同一个二进制也能在 Linux 上运行，支持 x86_64、aarch64、armhf、x86 和 riscv64。
- **长期运行的容器：** 在 Android 上，容器可以在开机时启动，早于你解锁手机，并且持续运行，无论应用是打开、关闭还是已卸载。

## 系统要求

**Android**

- 已 root 的设备。**推荐 KernelSU**，Magisk 和 APatch 也可以。
- 内核需启用 Droidspaces 所需的选项。多数原厂内核都没有。参见[内核配置指南](Kernel-Configuration.md)，或从[社区支持的设备](community-supported-devices.md)列表中挑选手机，该列表会链接到现成的内核。
- 内核 3.10 或更新。如果发行版带有较新的 systemd，参见[该选哪个内核版本](Kernel-Configuration.md#该选哪个内核版本)。
- 可选，用于在手机屏幕上显示桌面：[Zygone](https://github.com/ravindu644/zygone)，它需要 Android 10 或更新版本。

**Linux**

- 内核 3.10 或更新，并具备 root 权限。任何当前的主流桌面发行版都已具备其余条件。运行 `sudo droidspaces check` 确认。

## 快速开始

**Android**

1. 从[最新发行版](https://github.com/ravindu644/Droidspaces-OSS/releases/latest)安装 APK，授予 root 权限，打开应用，让它安装后端。它提示时重启。
2. 打开 **容器** 标签页，点击 **+**，再点 **仓库**。选择一个发行版，点 **下载**，再点 **安装**，然后按向导完成设置。
3. 点击 **启动**。打开 **面板** 标签页，点 **终端** 即可获得一个 shell。

[Android 安装指南](Installation-Android.md)详细介绍了每一步。

**Linux**

[Linux 安装指南](Installation-Linux.md)介绍如何安装 Droidspaces、从哪里获取 rootfs，以及如何把它放进镜像文件。

## 截图

<table>
  <tr>
    <td width="33%" align="center"><img src="../resources/gallery/01-home.png" width="100%"><br>主页</td>
    <td width="33%" align="center"><img src="../resources/gallery/02-containers.png" width="100%"><br>容器</td>
    <td width="33%" align="center"><img src="../resources/gallery/09-panel.png" width="100%"><br>面板</td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="../resources/gallery/27-edit-configuration.png" width="100%"><br>Edit configuration（编辑配置）</td>
    <td width="33%" align="center"><img src="../resources/gallery/25-console.png" width="100%"><br>Console（控制台）</td>
    <td width="33%" align="center"><img src="../resources/gallery/11-systemd-services.png" width="100%"><br>Systemd 服务</td>
  </tr>
</table>

> [!WARNING]
> 容器默认是**特权**的：容器内的 root 就是设备上的 root，因此恶意的 root 进程可以触达宿主机。
> 不要在这样的容器中运行你不信任的代码，日常操作请使用普通用户配合 `sudo`，硬件访问和特权模式只在需要时开启。
>
> 对于你不信任的代码，请把容器设为[**非特权**](Features.md#非特权容器)：这样容器内的 root 就只是设备上的普通用户。[安全策略](../../SECURITY.md)说明了每种类型承诺什么。

## 文档

以下所有内容也在[文档站点](https://www.droidspaces.org/docs/)上，可直接阅读和搜索。

| 页面 | 内容 |
|------|------|
| [Android 安装](Installation-Android.md) | 从已 root 的手机，到在应用里跑起一个容器。 |
| [Linux 安装](Installation-Linux.md) | 在 PC 上安装二进制并准备 rootfs。 |
| [Android 应用指南](Usage-Android-App.md) | 应用中的每个界面及其作用。 |
| [内核配置](Kernel-Configuration.md) | 构建支持 Droidspaces 的 Android 内核。 |
| [社区支持的设备](community-supported-devices.md) | 已知可运行 Droidspaces 的手机及其内核源码。 |
| [容器设置](Features.md) | 每个开关和参数：做什么，什么时候用。 |
| [命令行参考](Linux-CLI.md) | 每条命令和选项、配置文件以及 JSON 输出。 |
| [显示、音频与桌面](Graphics-and-Audio.md) | 用 Zygone 在手机屏幕上显示桌面，以及它关于桌面、GPU 驱动和声音的指南在哪里。 |
| [Anland](Anland.md) | 通过 Anland 应用在 Android 上运行 Wayland 桌面，适用于 KDE Plasma 等 Wayland 合成器。 |
| [实用配方](Cool-things-you-can-do.md) | 用 Tailscale 把手机变成家庭服务器、在容器里跑 Docker，以及更多。 |
| [故障排查](Troubleshooting.md) | 症状、原因和解决办法。 |
| [从零开始的网络基础](Networking-From-Zero.md) | 网络模式如何工作，从 IP 地址一直讲到 OpenWrt 网关。 |
| [卸载](Uninstallation.md) | 从 Android 或 Linux 上移除 Droidspaces。 |

提问和求助请到 [Telegram 讨论组](https://t.me/DroidspacesDiscussion)，Bug 和功能请求请提交到 [GitHub issues](https://github.com/ravindu644/Droidspaces-OSS/issues)。代码贡献请先阅读 [CONTRIBUTING.md](./CONTRIBUTING.md)，应用翻译在 [Weblate](https://hosted.weblate.org/engage/droidspaces/) 上。

<a href="https://hosted.weblate.org/engage/droidspaces/">
<img src="https://hosted.weblate.org/widget/droidspaces/open-graph.png" alt="翻译状态" />
</a>

## 致谢

- [LXC](https://github.com/lxc/lxc)，架构上的灵感来源。
- [BusyBox](https://busybox.net/)，应用用于解压和初始化的静态二进制（[我们的构建](https://github.com/Droidspaces/busybox-droidspaces)，即 `external/busybox` 子模块）。
- [ReTerminal](https://github.com/RohitKushvaha01/ReTerminal)、[Termux](https://github.com/termux/termux-app) 和 [LXC-Manager](https://github.com/Container-On-Android/LXC-Manager)，终端模拟器后端。
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex)，应用的字体，遵循 [SIL Open Font License](https://openfontlicense.org)。
- [JetBrains Mono](https://www.jetbrains.com/legalforms/fonts/)，应用中的等宽字体，以及为终端提供图标字形的 [Nerd Fonts](https://www.nerdfonts.com/) 补丁版本，两者均遵循 [SIL Open Font License 1.1](https://scripts.sil.org/OFL)。
- [Anthropic](https://www.anthropic.com/)，通过 [Claude for Open Source Program](https://claude.com/contact-sales/claude-for-oss) 提供了六个月的 Claude Ultra。

## 许可证

[GNU General Public License v3.0](../../LICENSE)。版权所有 (C) 2026 [ravindu644](https://github.com/ravindu644) 及贡献者。
