<!--
title: Android 应用指南
section: Guides
order: 1
desc: Droidspaces Android 应用的每个界面：主页、容器和面板标签页，容器菜单，rootfs 仓库，终端，服务管理和设置。
keywords: droidspaces, android, app, guide, containers, panel, terminal, systemd, services, repository, settings, daemon, mode
-->

# Android 应用指南

应用底部有三个标签页：**主页**、**容器** 和 **面板**，右上角有一个齿轮图标用于打开 **设置**。本页按这个顺序介绍它们。如果你还没有安装容器，请先看[安装指南](./Installation-Android.md)。

## 主页

<p align="center">
  <img src="../resources/gallery/01-home.png" width="30%">
</p>

后端和设备的状态一目了然。下拉即可刷新。

- **状态卡片**：显示 **Backend is ready**（后端已就绪）、后端的版本号，以及它以守护进程模式（**daemon mode**）还是直接模式（**direct mode**）运行。应用更新后，第一次打开时它会自行安装新的后端，卡片上会有提示。守护进程无需重启手机即可切换到新后端，运行中的容器会继续运行。**Restart recommended**（建议重启）表示重启一次即可完成更新。显示 **Backend not installed**（后端未安装）、**Backend is damaged**（后端已损坏）或 **Update failed**（更新失败）时，点卡片即可安装后端。
- **容器** 和 **运行中**：已安装的容器数量和正在运行的数量。点其中一个会打开对应的标签页。
- **This device**（此设备）：内核、SELinux、Android 版本、架构和支持的 ABI。
- **首次使用 Droidspaces？**：打开安装指南。

## 容器

<p align="center">
  <img src="../resources/gallery/02-containers.png" width="30%">
  <img src="../resources/gallery/03-container-menu.png" width="30%">
  <img src="../resources/gallery/15-start-logs.png" width="30%">
</p>

这里列出每个已安装的容器，以及运行它们的按钮。卡片上显示发行版图标、名称、**正在运行** 或 **已停止**、网络模式、镜像大小和资源限制。

- **启动**、**停止** 和 **重新启动**：执行相应操作。操作进行时，卡片会显示 **Starting**（正在启动）、**Stopping**（正在停止）或 **Restarting**（正在重新启动）。**重新启动** 只在容器运行时显示。
- **查看日志**，即卡片上的页面图标：打开上一次操作的输出。操作进行时它会闪烁，此时输出是实时的。操作失败后它会一直亮着，直到你打开它。
- **点运行中的卡片**：打开它的[详情](#容器详情)。
- **三个点**：打开容器的菜单。
- **+**：添加容器，来源可以是 **仓库** 或 **从文件安装**。

菜单中有以下各项。迁移、调整容量、导出和卸载会先停止正在运行的容器。

- **Edit configuration**（编辑配置）：与安装时相同的表单。上面的每项设置都在[容器设置](./Features.md)中有说明。改动在下次启动时生效。**集成与硬件** 下的 **Zygone display**（Zygone 显示）和 **Anland 显示** 是[在手机屏幕上显示桌面](./Graphics-and-Audio.md)的两种方式。有一行只在这里出现：**安全与启动** 下的 **容器类型**，用于在[特权与非特权](./Features.md#非特权容器)之间转换容器。
- **迁移至稀疏镜像**：把目录形式的容器转换为 ext4 镜像文件。
- **调整稀疏镜像容量**：修改镜像容器的上限。在镜像容器上，它取代迁移这一项。
- **Export as tarball**（导出为 tar 归档包）：把 rootfs 及其设置打包成可在另一台手机上安装的 `.tar.gz`。如果容器设置了环境变量，会先弹出一个对话框：要分享的归档请保持 **包含环境变量** 关闭，因为其中常常含有敏感信息。
- **卸载容器**：删除容器及其全部数据。你需要输入容器名确认。残留内容见[卸载](./Uninstallation.md)。

### 耗时操作

<p align="center">
  <img src="../resources/gallery/26-install-progress.png" width="30%">
</p>

安装、转换、导出、迁移和调整容量会各自在单独的页面上运行，并显示日志。操作结束之前无法离开该页面，请保持应用打开。失败时，页面会说明原因，**复制日志** 会把完整日志复制到剪贴板。之后仍可通过容器卡片上的 **查看日志** 查看这份日志。

### 仓库

<p align="center">
  <img src="../resources/gallery/04-add-container.png" width="30%">
  <img src="../resources/gallery/05-repository.png" width="30%">
</p>

这里列出了为 Droidspaces 构建的发行版，并按你设备的架构过滤。可以按名称搜索。**下载** 会把 tarball 下载到你的下载文件夹，并在卡片上显示进度；完成后会有通知，按钮会变成 **安装**。下载失败会出现 **重试** 按钮；之前下载过的 tarball 会在下次打开该面板时被识别。

面板顶部的 **管理仓库** 让你订阅其他发布 `rootfs.json` 的源。值得添加的是 Linux Containers 镜像，它提供官方仓库没有构建的发行版和版本：

```
https://raw.githubusercontent.com/Droidspaces/linuxcontainers-mirror/refs/heads/main/rootfs.json
```

### 从文件安装

从手机存储中选择一个 `.tar.xz` 或 `.tar.gz` 的 rootfs 归档。从 Droidspaces 导出的容器会带上其设置，并自动填入向导，之前会有一个警告页供你检查。其他任何 rootfs tarball 也可以，只要它带有 init 系统。

### 设置向导

<p align="center">
  <img src="../resources/gallery/16-wizard-name.png" width="30%">
  <img src="../resources/gallery/23-wizard-type-privileged.png" width="30%">
  <img src="../resources/gallery/24-wizard-type-unprivileged.png" width="30%">
</p>
<p align="center">
  <img src="../resources/gallery/17-wizard-config.png" width="30%">
  <img src="../resources/gallery/18-wizard-network.png" width="30%">
  <img src="../resources/gallery/19-wizard-limits.png" width="30%">
</p>
<p align="center">
  <img src="../resources/gallery/20-wizard-storage.png" width="30%">
  <img src="../resources/gallery/21-wizard-summary.png" width="30%">
</p>

先填名称和主机名，然后是容器类型（[特权或非特权](./Features.md#非特权容器)），接着是配置表单和存储，最后是概要。[安装指南](./Installation-Android.md#设置向导)逐步介绍了整个过程，[容器设置](./Features.md)解释了每个开关。

## 面板

<p align="center">
  <img src="../resources/gallery/09-panel.png" width="30%">
  <img src="../resources/gallery/10-container-details.png" width="30%">
</p>

这里实时显示运行中容器的状态：运行时间、IP 地址、CPU 和内存。设置了内存或 CPU 限制时，用量会按限制显示。

- **容器的名称**：打开它的详情。
- **终端**：在容器中打开 shell，或回到已打开的会话，并显示会话的数量。
- **Anland desktop**（Anland 桌面）：仅当容器启动时开启了该显示才会出现。点它会在 Anland 应用中打开容器的桌面；如果没有安装该应用，会有消息提示。开启了 **Zygone display** 的容器在这里没有按钮：它的桌面会自己占用手机屏幕，之后由 [Zygone 的应用](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md#the-app)把它带回来。

### 容器详情

单个运行中容器的页面，从上到下依次是：

- **发行版和运行时间**。
- **Anland desktop**：仅当容器启动时开启了该显示才会出现，与面板上的相同。
- **Console**（控制台）：容器的启动消息和登录提示。见[控制台](#控制台)。
- **终端**：打开 shell，或回到已有的会话。
- **Usage**（用量）：CPU 和内存；使用镜像的容器还会显示 **Disk**（磁盘），即镜像大小中已用的空间。
- **Details**（详情）：主机名和 IP 地址。
- **Login user**（登录用户）：rootfs 中的用户账号。选择一个并点复制按钮，即可把该用户的 `droidspaces enter` 命令复制到剪贴板，供 Termux 或其他终端应用使用。
- **Systemd 服务**、**OpenWrt 服务**、**OpenRC 服务** 或 **Runit 服务**：正在运行的服务数量，点它可以控制服务。容器里没有这四种 init 系统时，不会显示这一行。

### 控制台

<p align="center">
  <img src="../resources/gallery/25-console.png" width="30%">
</p>

容器的 init 在这个终端上输出启动和关机消息；如果容器在那里运行登录程序，还会有登录提示。打开时先显示本次运行最近的输出，之后实时显示新内容，并把你的输入传给容器。

点 **Detach**（分离）或返回键即可离开，容器会继续运行，你在那里留下的登录会话下次仍然打开。容器停止后，最后的输出会留在页面上，直到你离开。命令行上对应的是 [`console`](./Linux-CLI.md#console)。

### 管理服务

<p align="center">
  <img src="../resources/gallery/11-systemd-services.png" width="30%">
</p>

这里列出容器中的服务，可以筛选和搜索。Systemd 的筛选项有 **运行中**、**已启用**、**已禁用**、**Running, not enabled**（运行中但未启用）、**静态**、**已屏蔽** 和 **全部**，左右滑动可以切换。其他 init 系统的筛选项较少。搜索时只保留有匹配结果的筛选项。

点服务的三个点可打开它的菜单，里面只有适用于该服务的操作。

- **启动** 或 **停止**：启动或停止服务。像 `getty@.service` 这样的 systemd 模板两者都没有，它需要一个实例才能启动。
- **重新启动**：在服务运行时可用。OpenWrt 上已停止的服务也有这一项，旁边还有 **Reload**（重载）。
- **启用** 或 **禁用**：服务是否随容器启动。静态的 systemd 单元两者都没有。
- **开机自启动** 或 **Don't run at boot**（开机不启动），仅限 runit：删除或添加该服务的 `down` 文件。

Systemd 的菜单还有：

- **Mask**（屏蔽）：让服务完全无法被启动。已屏蔽的服务只有 **取消屏蔽** 和 **检查单元**。
- **检查单元**：单元的属性、`systemctl status` 输出和依赖关系。
- **查看日志**：该单元的 journal。可以选择显示多少行。
- **编辑覆盖配置**：为该单元写入 drop-in，这样无需在容器里使用文本编辑器，就能在手机上修改服务设置。重启该单元后生效。

## 终端

<p align="center">
  <img src="../resources/gallery/12-terminal.png" width="30%">
  <img src="../resources/gallery/22-terminal-settings.png" width="30%">
</p>

容器中的 shell，以标签页的形式打开。

- **标签页**：以 `user@hostname` 命名。打开终端，或点顶部的 **+** 新建会话时，会询问以哪个用户进入，除非只有 root 一个用户。
- **通知**：会话运行在前台服务中，因此离开界面、切换应用和息屏都不会中断。**End sessions**（结束会话）会关闭所有会话。**Keep awake**（保持唤醒）会让 CPU 在息屏时继续运行，**Let sleep**（允许休眠）则取消它。
- **双指缩放**：改变该会话的文字大小。
- **轻触**：打开键盘。关闭 **轻触即可打开键盘** 后，轻触只会移动光标，键盘改由一个键盘按钮打开和关闭。

**设置** 下的 **终端** 是终端自己的设置：

- **字体系列**：终端的字体，也可以使用你导入的自定义字体。
- **字体大小**：新会话的初始文字大小。
- **终端深色模式**：仅对终端和控制台使用深色。
- **确认关闭提示**：关闭标签页前先询问。
- **轻触即可打开键盘**：在编辑器里工作时可以关掉它。
- **左侧的键盘按键**：把键盘按钮移到左下角。仅在 **轻触即可打开键盘** 关闭时显示。

## 设置

<p align="center">
  <img src="../resources/gallery/13-settings.png" width="30%">
  <img src="../resources/gallery/14-requirements-check.png" width="30%">
</p>

**后端**

- **重新安装后端**：重新写入二进制和启动模块。你的容器及其设置会保留。
- **守护进程模式**：默认开启。后端作为系统守护进程在开机时启动，位于 root shell 之外，从而绕过 Magisk 和 APatch 加在 root shell 上的 seccomp 过滤器。保持开启；修改后需要重启。
- **Add to system path**（加入系统路径）：通过启动模块把 `droidspaces` 放到每个 root shell 的 `PATH` 中，这样你可以直接输入 `droidspaces`，而不必输入 `/data/local/Droidspaces/bin/droidspaces`。需要重启。请阅读打开后开关下方出现的警告：在基于 OverlayFS 的模块系统上会导致无限重启。
- **自启动优先级**：设置了 **开机自启动** 的容器的启动顺序，从上到下。拖动即可调整。网关容器要排在使用它做路由的容器之上。
- **要求**：列出 Droidspaces 所需的内核选项，并提供供内核构建者使用的 **复制** 按钮；**检查要求** 会针对当前运行的内核执行全部探测。

**外观**

- **语言**：应用的语言。
- **跟随系统主题**、**深色模式** 和 **AMOLED 模式**：浅色或深色，以及适合 OLED 屏幕的纯黑色。**深色模式** 只在 **跟随系统主题** 关闭时显示。
- **System colors**（系统配色）：Android 12 及以上。关闭后，由你选择 **强调色**。
- **Use system font**（使用系统字体）：用手机上设置的字体代替应用自带的字体。终端和日志保持各自的字体。
- **终端**：上面的终端设置。

**更新**：**检查应用更新** 会在应用打开时到 GitHub 上查找新版本，并显示在主页上。它默认关闭，需要你自己打开。

**调试**：**生成错误报告** 会把日志和设备信息收集到一个文件中，方便附在 issue 里。

**实验性**：**使用 64 位后端** 仅在系统为 32 位而内核为 64 位时显示，它会切换到 64 位后端和 64 位 rootfs 镜像。

**关于**：**关于 Droidspaces** 显示版本、开发者、源码和 Telegram 频道的链接，以及贡献者。

## 数据在哪里

后端创建的所有内容都在 `/data/local/Droidspaces` 下：二进制在 `bin/`，每个容器的 `container.config` 在 `Containers/<name>/`，rootfs 或镜像也在那里，除非你安装时选择了其他文件夹，日志在 `Logs/`。应用只读写这里；卸载应用不会影响它，守护进程会继续运行。

## 如果出了问题

- **设置** 中的 **重新安装后端** 可以放心地先试一试，你的容器会保留。
- 容器卡片上的 **查看日志** 显示它上一次启动或停止的输出。后端为该容器记录的完整日志在 `/data/local/Droidspaces/Logs/<name>/log`，守护进程的日志在 `Logs/droidspacesd.log`。
- [故障排查](./Troubleshooting.md)从你看到的错误讲到解决办法。

---

上一页：[Linux 安装](./Installation-Linux.md) | 下一页：[内核配置](./Kernel-Configuration.md)
