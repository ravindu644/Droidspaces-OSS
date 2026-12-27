<!--
title: 卸载
section: Reference
order: 4
desc: 从 Android 或 Linux 上移除 Droidspaces：容器、后端及其数据、启动模块，以及应用。
keywords: uninstall, droidspaces, remove, android, delete, rootfs, cleanup, container, runtime, backend, data
-->

# 卸载

本页撤销 [Android 安装](./Installation-Android.md)或 [Linux 安装](./Installation-Linux.md)所做的一切：你的容器、后端及其数据、启动模块或守护进程单元，以及应用或二进制。

## Android

卸载应用只会移除应用本身。后端和所有容器仍保留在 `/data/local/Droidspaces` 下，启动模块仍在 `/data/adb/modules/droidspaces`，容器也会继续运行。这是有意设计的，因此更新或重装应用永远不会影响你的容器。若要彻底删除：

1. 在 **容器** 标签页中点容器卡片上的三个点并选择 **卸载容器**。正在运行的容器会先被停止。这会删除该容器的 rootfs 和设置。对每个容器重复此操作。
2. 在 root shell（Termux 配合 `su` 或其他方式）中删除后端及其数据：

   ```sh
   rm -rf /data/local/Droidspaces
   ```

3. 在你的 Root 管理器（KernelSU、Magisk 或 APatch）中移除 "Droidspaces: Daemon & Init" 模块。它是在启动时拉起守护进程和容器的启动模块。
4. 卸载应用。
5. 重启。

如果你曾把 Droidspaces 加入 vendor 镜像以做原生 init 集成，也需要一并撤销，参见 [init/README_CN.md](../../init/README_CN.md)。

应用下载的 rootfs tarball 仍留在你的下载文件夹中。

## Linux

```bash
sudo droidspaces stop --all               # 所有正在运行的容器
sudo systemctl disable --now droidspaces droidspaces-containers  # 你安装的单元
sudo rm -f /etc/systemd/system/droidspaces.service /etc/systemd/system/droidspaces-containers.service
sudo systemctl daemon-reload
sudo groupdel droidspaces                 # 如果你为守护进程创建过它
sudo rm -rf /var/lib/Droidspaces
sudo apt remove droidspaces               # 如果是从 .deb 安装的
sudo rm -f /usr/local/bin/droidspaces     # 如果是从 tarball 安装的
```

你自己创建的 rootfs 目录和镜像仍在你当初存放的位置。

---

上一页：[从零开始的网络基础](./Networking-From-Zero.md)
