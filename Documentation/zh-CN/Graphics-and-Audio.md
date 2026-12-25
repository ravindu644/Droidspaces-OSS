<!--
title: 显示、音频与桌面
section: Guides
order: 4
desc: 在 Android 和 Linux 上为 Droidspaces 容器配置 GPU 加速。
keywords: gpu, acceleration, droidspaces, turnip, adreno, container, graphics
-->

# 显示、音频与桌面

本页介绍在容器内使用 GPU 渲染。要在手机屏幕上显示桌面，见 [Anland](./Anland.md) 页面。

## Turnip

Turnip 是 Mesa 面向 Adreno 的开源 Vulkan 驱动，配合 Zink 还能提供 OpenGL。容器直接与 GPU 通信，因此需要 GPU 节点以及带 Turnip 的 Mesa 构建。

1. 在容器内安装带 Turnip 的 Mesa，步骤参见 [Mesa for Android Container](https://github.com/lfdevs/mesa-for-android-container)。
2. 在容器配置中打开 **GPU 访问**。
3. 在 **高级选项** 下添加两个环境变量：

   ```
   MESA_LOADER_DRIVER_OVERRIDE=kgsl
   TU_DEBUG=noconform
   ```

4. 启动容器。图形程序现在会在 GPU 上渲染。

非 root 用户需要加入 `droidspaces-gpu` 组才能打开 GPU 节点：在容器内执行 `usermod -aG droidspaces-gpu <user>`。

## Linux

在 Linux 宿主机上，GPU 加速不需要桥接：容器会像其他程序一样通过 Mesa 使用宿主机的 GPU。

1. 打开 **硬件访问**，或只映射渲染节点时打开 **GPU 访问**，对应 CLI 上的 `--hw-access` 或 `--gpu`。

---

上一页：[Linux CLI](./Linux-CLI.md) | 下一页：[Anland](./Anland.md)
