<!--
title: Linux 安装
section: Basics
order: 2
desc: 在 Linux 桌面或服务器上安装 Droidspaces：安装二进制、获取 rootfs、放进 ext4 镜像，并启动第一个容器。
keywords: install, droidspaces, linux, container, runtime, rootfs, tarball, deb, ext4, image, namespaces, unprivileged
-->

# Linux 安装

在 Linux 上，Droidspaces 就是一个静态二进制。任何当前发行版都具备它所需的依赖，唯一的要求是 root。

## 第 1 步：安装二进制

每个版本都会为 amd64、arm64、armhf、i386 和 riscv64 提供 `.deb` 包，以及一个包含各架构二进制的 tarball。

在 Debian、Ubuntu 及其衍生版上：

```bash
sudo dpkg -i droidspaces_*_amd64.deb
```

在其他系统上，解压 tarball，并把对应你 CPU 的二进制复制到 `PATH` 中的某个目录。`uname -m` 会告诉你该用哪一个：`x86_64`、`aarch64`、`armv7l`（用 `armhf`）、`i686`（用 `x86`）或 `riscv64`。

```bash
tar -xzf droidspaces-v*.tar.gz
sudo install -m 755 droidspaces-v*/x86_64/droidspaces /usr/local/bin/droidspaces
```

## 第 2 步：检查系统

```bash
sudo droidspaces check
```

`[MUST HAVE]` 下的每一行都必须通过。底部的 `[OPTIONAL]` 项涉及网桥、Macvlan、IPv6 NAT 和资源限制等功能；缺少某一项只会禁用对应功能。

## 第 3 步：获取 rootfs

容器需要一份你要运行的发行版的根文件系统（rootfs）。[Linux Containers 镜像服务器](https://images.linuxcontainers.org/images/)提供了大多数发行版的原版构建。浏览到其中一个，例如 `ubuntu/noble/amd64/default/`，下载 `rootfs.tar.xz`。

> [!IMPORTANT]
>
> 一定要用 `sudo` 解压。否则容器内的文件不属于 root，setuid 位会丢失，容器内的 `sudo` 和若干服务将无法工作。

rootfs 可以放在目录里，也可以放在 ext4 镜像文件中。镜像是一个文件，便于复制到另一台机器或手机，并且能让容器的文件系统与宿主机保持分离。用你喜欢的哪种都行。

**目录：**

```bash
mkdir ubuntu
sudo tar -xf rootfs.tar.xz -C ubuntu
```

**ext4 镜像**（文件是稀疏的，所以 16 GB 镜像只占用容器实际使用的空间）：

```bash
truncate -s 16G ubuntu.img
mkfs.ext4 -L ubuntu ubuntu.img
mkdir mnt
sudo mount ubuntu.img mnt
sudo tar -xf rootfs.tar.xz -C mnt
sudo umount mnt
rmdir mnt
```

## 第 4 步：启动、进入、停止

```bash
sudo droidspaces --name=ubuntu --rootfs=/path/to/ubuntu start
# 或者，使用镜像：
sudo droidspaces --name=ubuntu --rootfs-img=/path/to/ubuntu.img start

sudo droidspaces --name=ubuntu enter
sudo droidspaces --name=ubuntu stop
```

第一次 `start` 传入的参数会保存到容器的配置文件中，之后启动只需要 `--name`。`droidspaces show` 会列出正在运行的容器。

## 可选：非特权容器

在上面的容器中，容器内的 root 就是宿主机的 root。在[非特权容器](./Features.md#非特权容器)中，它只是宿主机上的一个普通用户，因此凡是你不完全信任的东西，都请用这种容器来运行。它的文件必须属于容器运行时所用的那段宿主机用户范围，在使用该范围的用户命名空间内解压 rootfs 就能做到这一点。

先检查两件事：

- `unshare --version` 显示 2.39 或更新。
- 其他用户可以进入你工作所在的文件夹。容器的 root 就是其中之一，而许多主目录不对它开放。`/srv` 没有问题。

```bash
sudo mkdir -p /srv/ubuntu/rootfs
cd /srv/ubuntu
sudo chown 1024000000:1024000000 rootfs
sudo unshare --user --map-users 0:1024000000:65536 --map-groups 0:1024000000:65536 \
    --setgroups allow -S 0 -G 0 \
    tar -xJpf - --numeric-owner -C rootfs < /path/to/rootfs.tar.xz

sudo droidspaces --name=ubuntu --rootfs=/srv/ubuntu/rootfs --unprivileged start
```

使用镜像时，用 `mkfs.ext4 -E root_owner=1024000000:1024000000` 把它的根目录交给同一个用户，在那个文件夹里挂载它，运行同样的 `unshare` 命令并在 `-C` 后面写挂载点，然后卸载它，再用 `--rootfs-img` 启动。

要确认结果，`sudo droidspaces --name=ubuntu run cat /proc/1/uid_map` 会打印 `0 1024000000 65536`。

## 可选：运行守护进程

在 Linux 上，CLI 无需守护进程也能工作。运行守护进程后，`droidspaces` 用户组的成员无需 `sudo` 即可使用 CLI，守护进程也会随系统正常重启。仓库中有一个 systemd 单元：

```bash
sudo groupadd droidspaces
sudo usermod -aG droidspaces "$USER"
sudo cp init/systemd-service/droidspaces.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now droidspaces
```

该单元期望二进制位于 `/usr/bin/droidspaces`，也就是 `.deb` 安装的位置。如果你的位置不同，请修改 `ExecStart`。注销并重新登录后用户组才会生效。

停止或重启守护进程不会影响运行中的容器。

## 可选：关机时停止容器

宿主机关机或重启时，仍在运行的容器会一直占用它的 rootfs 和 bind 挂载，关机过程就要等它。这第二个单元会先运行 [`droidspaces stop --all`](./Linux-CLI.md#stop)，同时关闭所有容器：

```bash
sudo cp init/systemd-service/droidspaces-containers.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now droidspaces-containers
```

它不需要守护进程。该单元同样期望二进制位于 `/usr/bin/droidspaces`，如果你的位置不同，请修改 `ExecStop`。`sudo systemctl stop droidspaces-containers` 可以手动停止所有容器；之后请再次启动该单元，因为只有当它处于活动状态时，systemd 才会在关机时运行它。

---

上一页：[Android 安装](./Installation-Android.md) | 下一页：[Android 应用指南](./Usage-Android-App.md)
