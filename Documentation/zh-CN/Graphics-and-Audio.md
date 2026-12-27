<!--
title: 显示、音频与桌面
section: Guides
order: 6
desc: 用 Zygone 在手机屏幕上显示 Linux 桌面：Droidspaces 为容器提供什么，以及 Zygone 关于桌面、GPU 驱动和声音的指南在哪里。
keywords: zygone, wayland, desktop, display, gpu, access, turnip, adreno, mali, virgl, sound, audio, droidspaces, container, graphics
-->

# 显示、音频与桌面

[Zygone](https://github.com/ravindu644/zygone) 是一个独立的 root 模块，把容器的桌面显示在手机自己的屏幕上，并带有触摸、鼠标、键盘和声音。它需要 Android 10 或更新版本。Droidspaces 把屏幕和 GPU 交给容器。桌面、GPU 驱动和声音按 [Zygone 自己的指南](#指南在哪里)配置。

[Anland](./Anland.md) 是另一条显示路径，通过 Anland 应用和为它打过补丁的合成器实现。一个容器只用其中一条，不能两条同时用。

## Droidspaces 提供什么

与桌面有关的[容器设置](./Features.md)有三项：

- **[Zygone display](./Features.md#zygone-显示)**（Zygone 显示）把手机的屏幕和扬声器交给容器。多个容器可以同时开启它，但同一时间只显示一个桌面。
- **[GPU 访问](./Features.md#gpu-访问)** 把 GPU 的设备节点交给容器，供自己打开 GPU 的驱动使用，例如 Adreno 上的 Turnip。VirGL 和 CPU 渲染不需要它。它在特权容器和[非特权](./Features.md#非特权容器)容器中都能用。**硬件访问** 也包含 GPU，但非特权容器不能使用它。
- **[环境变量](./Features.md#环境变量)** 用 `DESKTOP_USER` 指定运行桌面的用户：见[不以 root 运行的桌面](https://github.com/ravindu644/zygone/blob/main/docs/DESKTOPS.md#a-desktop-that-is-not-root)。GPU 驱动的变量不要放在这里，因为桌面是一个 systemd 服务。Zygone 的 GPU 页面有专门的文件。

非 root 用户需要加入 `droidspaces-gpu` 组才能打开 GPU 节点：在容器内执行 `usermod -aG droidspaces-gpu <user>`。

## 指南在哪里

Zygone 的页面，按阅读顺序排列。

| 用途 | Zygone 的页面 |
|------|---------------|
| 安装模块并测试手机 | [Getting started](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md) |
| 随容器启动的桌面 | [Desktops](https://github.com/ravindu644/zygone/blob/main/docs/DESKTOPS.md)：[Plasma](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma/README.md)、[Plasma Mobile](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma-mobile/README.md) 或 [XFCE](https://github.com/ravindu644/zygone/blob/main/docs/desktops/xfce/README.md) |
| 用手机的 GPU 渲染 | [GPU](https://github.com/ravindu644/zygone/blob/main/docs/GPU.md)：Adreno 上的 [Turnip](https://github.com/ravindu644/zygone/blob/main/docs/gpu/turnip/README.md)、[Mali](https://github.com/ravindu644/zygone/blob/main/docs/gpu/mali/README.md)，或用于 XFCE 和单个程序的 [VirGL](https://github.com/ravindu644/zygone/blob/main/docs/gpu/virgl/README.md) |
| 触摸、鼠标、键盘和 Zygone 的菜单 | [Touch, mouse and keyboard](https://github.com/ravindu644/zygone/blob/main/docs/INPUT.md) |
| 从手机扬声器出声 | [Sound](https://github.com/ravindu644/zygone/blob/main/docs/SOUND.md)：[PulseAudio](https://github.com/ravindu644/zygone/blob/main/docs/sound/pulseaudio/README.md) 或 [PipeWire](https://github.com/ravindu644/zygone/blob/main/docs/sound/pipewire/README.md) |
| 回到 Android 后把桌面带回来 | [The app](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md#the-app) |
| 桌面没有出现 | [Troubleshooting](https://github.com/ravindu644/zygone/blob/main/docs/TROUBLESHOOTING.md#the-screen) |

[在手机屏幕上显示桌面](./Cool-things-you-can-do.md#在手机屏幕上显示桌面)是走完这些页面的捷径。

## Linux

Zygone 和 Anland 仅限 Android。在 Linux 宿主机上，容器会像其他程序一样通过 Mesa 使用宿主机的 GPU。用 `--hw-access` 启动它，只需要 GPU 节点时用 `--gpu`。非特权容器只能用 `--gpu`。

---

上一页：[命令行参考](./Linux-CLI.md) | 下一页：[Anland](./Anland.md)
