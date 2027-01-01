<!--
title: Container settings
section: Guides
order: 4
desc: Every container setting in Droidspaces, in the order the app shows them: what each toggle or flag does, when to turn it on, and what it needs from the kernel.
keywords: droidspaces, settings, features, network, mode, hardware, access, gpu, volatile, bind, mount, resource, limits, privileged, unprivileged, user, namespace, sandboxing, run, at, boot
-->

# Container settings

Each setting below is one toggle in the app's container configuration, and one flag on the command line. They are listed in the order the app shows them. The CLI flag and the key it writes to the container's config file are given with each one, so this page serves both the app and the CLI.

## How settings are stored

Every container has a `container.config` file of `key=value` lines. The app writes it from the configuration form. On the CLI, the flags you pass to the first `start` are saved into it, so later starts only need `--name`. Flags passed to a later `start` or `restart` update the file; `--reset` returns it to defaults while keeping the name, the rootfs and whether the container is unprivileged.

A change takes effect the next time the container starts. In the app, the container's menu has **Edit configuration**.

## Networking

### Network mode

`--net=MODE`, key `net_mode`. The default is `nat`.

| Mode | What the container gets | Use it when |
|------|-------------------------|-------------|
| **NAT (default)** | Its own network stack and a private address, with internet through the host. Nothing to set up. The host's active connection is followed as it changes between Wi-Fi, mobile data and Ethernet. | You want a container with internet. This is the right choice for almost everything. |
| **Gateway (virtual router)** | Its own network stack, on a LAN owned by another running container, usually OpenWrt, which does DHCP, DNS, firewalling, routing and VPN for it. | You want a VPN kill switch, DNS filtering, or several containers on one isolated LAN behind one router. |
| **Macvlan (wired LAN)** | Its own MAC address on a wired network the phone is plugged into, and an address from that network's router. No NAT. | The container should be a first-class device on your home LAN, reachable without port forwarding. Needs a USB Ethernet adapter on a phone. |
| **Host** | The host's own network stack, shared. | A program needs an interface only the host has. Services bind host ports directly, and a network manager inside the container can break the phone's connectivity. |
| **None (air-gapped)** | A network stack with only loopback. | The container must be offline. |

[Networking from zero](Networking-From-Zero.md) explains all five in depth, including how to set up an OpenWrt gateway.

### Static IP address

`--nat-ip=IP`, key `static_nat_ip`. NAT mode only. The container's address in the `172.28.0.0/16` range, with each of the last two numbers between 1 and 254. Leave it empty and the first start picks a free address from the container's name and saves it here, so it stays the same on every start. Set it when you want a specific address.

### Upstream interface

`--upstream=IFACE[,IFACE...]`, key `upstream_interfaces`. NAT mode only. Leave it empty and the container follows whatever connection the host is using. Set it and the container's internet goes out through the listed interfaces only, the first one in the list that is up and has a route wins. Wildcards work, and `rmnet*` is the way to name mobile data, whose interface number changes between reconnects.

- `tun0`: the container can only reach the internet through a VPN app running on the phone. When the VPN is down, the container is offline.
- `rmnet*`: the container stays on mobile data while the phone uses Wi-Fi. Turn on "Mobile data always active" in Developer Options for this.
- `wlan0,rmnet*`: Wi-Fi when available, mobile data otherwise.
- `eth0`: on a PC with both connected, the container stays on Ethernet while the PC itself uses Wi-Fi.

### Port forwarding

`--port=[HOST:]CONTAINER[/tcp|udp|tcp6|udp6]`, key `port_forwards`. NAT mode only. Makes a service inside the container reachable on a port of the host, from the host itself and from any network it is on. `--port=22` maps the same port on both sides, `--port=8080:80` maps host 8080 to container 80, and `--port=1000-2000:1000-2000` maps a range of the same size. Without a protocol only TCP is forwarded; add `/udp` for UDP. Repeat the flag or separate entries with commas.

`/tcp6` and `/udp6` forward the same way over IPv6: `--port=2222:22/tcp6` makes port 22 of the container reachable on port 2222 of the host's routable IPv6 addresses. This needs IPv6 NAT (see [Disable IPv6](#disable-ipv6)), and unlike IPv4 it only answers connections that come from other machines, not from the host itself.

### Gateway container and gateway LAN

`--gateway=NAME`, key `gateway_container`. Gateway mode only. The container that routes for this one. In the app, **LAN** under **Gateway LAN** opens the three fields below. Their defaults work for one LAN behind one gateway:

- **Interface in the gateway**: `--gateway-iface=IFACE`, key `gateway_lan_ifname`, default `eth1`. The name this link gets inside the gateway container. It must be the interface the gateway serves DHCP on.
- **LAN name**: `--gateway-net=NAME`, key `gateway_net`, default `lan`. Containers on the same gateway with the same LAN name share one virtual switch. A different name makes a separate segment.
- **Host bridge**: `--gateway-bridge=BR`, key `gateway_bridge`, default `ds-` followed by the LAN name. The switch's name on the host, at most 15 characters.

### Host interface and macvlan mode

`--macvlan-parent=IF`, key `macvlan_parent`, and `--macvlan-mode=MODE`, key `macvlan_mode`. Macvlan mode only. **Host interface** is the wired interface the container sits on, usually the USB Ethernet adapter, by its exact name. **Macvlan mode** sets how containers on that interface reach each other:

- **Bridge (default)**: directly.
- **Private**: not at all, only the LAN.
- **VEPA**: through the LAN switch and back, which needs a switch with hairpin support.
- **Passthru**: the whole interface goes to this one container, and the phone loses network on it.

### Disable IPv6

`--disable-ipv6`, key `disable_ipv6`. Turns IPv6 off inside the container. In NAT mode the container normally gets IPv6 as well as IPv4, provided the kernel has IPv6 NAT; without it the app holds this toggle on. In host mode the setting reaches the host's own stack, which can break VPN apps on the phone.

### DNS servers

`--dns=SERVER[,SERVER...]`, key `dns_servers`. Without it, NAT, host and none mode containers use Cloudflare and Google's public resolvers: `1.1.1.1`, `8.8.8.8` and `2606:4700:4700::1111`. Gateway and macvlan containers use whatever DNS their LAN's DHCP server hands out, which is what you want when the gateway filters ads or resolves local names, so set this only to override that on purpose.

## Integration and hardware

### Android storage

`--enable-android-storage`, key `enable_android_storage`. Android only. Mounts the phone's shared storage at `/storage/emulated/0` inside the container, so your photos, downloads and documents are reachable from Linux.

### Hardware access

`--hw-access`, key `enable_hw_access`. Gives the container the host's real `/dev`: GPU, USB devices, sensors, input devices, and every block device, partitions and SD card included. The container behaves like a Linux machine with that hardware. Turn it on for USB peripherals, for a desktop with GPU acceleration on Linux, or for anything that needs a device node the GPU toggle does not cover.

> [!CAUTION]
>
> Raw block devices are in there. A wrong `dd` or `mkfs` inside the container destroys the phone's partitions. Use this only with a container you trust, and do not report bugs seen with it on. The app makes you type a confirmation for that reason.

The six host virtual terminals, `tty1` to `tty6`, stay hidden even with hardware access on, because a systemd container would otherwise put its login prompt on the host console. `--allow-vts` reveals them. The app has no toggle for it.

### GPU access

`--gpu`, key `enable_gpu_mode`. The middle ground. The container keeps its private `/dev` and only the GPU nodes are mirrored into it, so programs can use the GPU without seeing the rest of the host's devices. Mirrored nodes are owned by root and a `droidspaces-gpu` group; add other users to that group with `usermod`. Hardware access turns this on as well.

Known GPU families: Mesa DRI render nodes on Intel, AMD and most ARM SoCs, Qualcomm Adreno (`kgsl`), ARM Mali, NVIDIA, PowerVR and the DMA heaps these drivers need.

On Android, a privileged container also gets `binder`, `hwbinder`, `vndbinder` and `ashmem`. They are not GPU nodes: the first three reach Android's own services and `ashmem` is its old shared memory. Only libhybris needs them, to load the phone's own GPU driver. An [unprivileged container](#unprivileged-container) never gets them, so that setup needs a privileged one. Mesa drivers such as Turnip do not use them.

Hardware video codecs (`/dev/video*`) come along too. On a Linux host a privileged container gets every `/dev/video*` node, webcams and capture cards included; an unprivileged one gets only the codecs.

### Anland display

`--anland`, key `enable_anland`. Android only. Starts the Anland display daemon for the container, so a Wayland compositor patched for Anland can show its desktop in the Anland app. Needs GPU access or Hardware access, a patched compositor in the container and the Anland app on the phone, which needs Android 11 or newer. It cannot be on together with [Zygone display](#zygone-display). The [Anland guide](Anland.md) walks through it.

### Zygone display

`--zygone`, key `enable_zygone`. Android only. Shows the container's desktop on the phone's own screen, through [Zygone](https://github.com/ravindu644/zygone), a separate root module. When the container starts, Zygone's folder, `/data/local/zygone/guest`, is mounted at `/run/zygone` in it, with the Wayland socket a desktop connects to and a pipe for sound. [Display, audio and desktop](Graphics-and-Audio.md) has what the container needs next.

In the app the switch can be turned on when all of this holds, and the row says which part does not:

- The phone runs Android 10 or newer.
- The Zygone module is installed. Without it, **How to install Zygone** under the switch opens Zygone's install guide.
- Zygone's daemon is running.

A switch that is on can always be turned off. Turning it on turns **Anland display** off, and the other way round.

Any number of containers can have the switch on. Zygone shows one desktop at a time: the first one to connect keeps the screen until it is gone, and a desktop from another container is refused until then. [How Zygone works](https://github.com/ravindu644/zygone/blob/main/docs/USAGE.md#how-it-works) has the rule, and its [troubleshooting](https://github.com/ravindu644/zygone/blob/main/docs/TROUBLESHOOTING.md#the-screen) the line a refused desktop leaves in the log.

The container boots even when it cannot have the screen, with a warning:

- **No mount for that boot**: Zygone's folder is missing, or one of your own bind mounts puts something else at `/run/zygone`. The setting stays on.
- **Zygone's daemon is not running**: the folder is mounted, and the desktop shows once the daemon is up.
- **Anland display is on too**, from the flags or an imported config: neither display starts until one is turned off.

A bind mount of Zygone's folder at `/run/zygone` that you added yourself keeps working.

With the switch on, `/run/droidspaces/container.config` inside the container has `enable_zygone=1` when this boot got the folder, and `0` when it did not.

## Resource limits

`--memory=SIZE`, `--cpus=COUNT`, `--cpuset-cpus=LIST` and `--pids-limit=N`, keys `memory_limit`, `cpu_quota` with `cpu_period`, `cpuset_cpus`, and `pids_limit`. Off by default; a container shares everything the device has.

- **Limit memory**: `--memory=512M` or `--memory=2G`, at least `4M`. The container cannot grow past it into the device's swap, so at the limit its own OOM killer ends a process inside it instead of the phone slowing down as zram fills. Everything inside the container, `free` and fastfetch included, reports usage against this limit and no swap.
- **Allow swap**: `--allow-swap`, key `allow_swap`. Lets a memory-limited container use the device's swap past its limit, as it could before the cap, and shows it the device's swap. `droidspaces info` and `show --json` say whether a running container may swap.
- **Limit processes**: the most processes and threads the container may have at once, minimum 16. A systemd distribution needs a few hundred.
- **Limit CPU**: `--cpus=1.5` gives the container one and a half cores' worth of time, spread over all cores.
- **Pin to cores**: `--cpuset-cpus=0-3` runs the container only on cores 0 to 3, a list like `0-3,6` works too. Limit CPU sets how much time it gets, this sets where it runs, and the two combine. Inside, nproc, htop, fastfetch and `/proc/cpuinfo` see only the pinned cores, numbered from 0, with their real clock speeds. With Limit CPU as well they see as many of the pinned cores as the limit rounds up to. `--cpuset-cpus=` with nothing after it removes the pin.

Each limit needs its cgroup controller in the kernel: `CONFIG_MEMCG`, `CONFIG_CFS_BANDWIDTH`, `CONFIG_CPUSETS` and `CONFIG_CGROUP_PIDS`. The app greys out a limit the kernel cannot enforce and names the missing option; the CLI skips it at start with a warning. Stock Android kernels often lack the CPU and process ones. Android uses cpusets itself, so pinning works on every phone. A pin that names a core the device does not have, or on Android one that is offline at the time, is skipped the same way. On Android a pinned core that goes offline while the container runs is dropped from its pin until the next start, and if every pinned core goes offline the container runs on any core until then. `droidspaces info` prints the limits in force and current usage.

One gap: a program that asks the kernel directly through `sysinfo()` rather than reading `/proc` still sees the host's memory and load. OpenWrt's LuCI does this. The limit is enforced all the same.

## Security and boot

### Unprivileged container

`--unprivileged`, key `unprivileged`. The container runs in a user namespace: root inside is an ordinary user on the device, and its users 0 to 65535 are the host's 1024000000 to 1024065535. Every other container is privileged: root inside is the device's root, held back by Droidspaces. Use an unprivileged one for anything you do not fully trust. The [security policy](../SECURITY.md) says what each type promises.

This is not a switch, because it describes the rootfs: an unprivileged container's files have to be owned by that range. So the app asks where the rootfs is made, and converts it where it already exists.

- At install, the wizard's **Container type** step offers **Privileged** and **Unprivileged**. Privileged is selected.
- Afterwards, **Container type** at the top of Security & boot in **Edit configuration** shows which one it is and opens the same choice. Picking the other type turns on the button, **Convert to unprivileged** or **Convert to privileged**. The conversion stops the container, moves the owner of every file in the rootfs, and shows its log. It usually takes a few seconds, and it can be converted back from the same page. When a file cannot be moved, the conversion puts the container back as it was and names the file in the log. A conversion that is cut off, or cannot be put back, leaves a container that will not start, and the page then offers the same conversion again to finish it.

What you give up for it: files shared in from the device keep their owners, so most of them cannot be changed from inside until you give a container user access, with [the bind's owner option or ACLs](#bind-mounts). And five settings are turned off: **Hardware access**, **Android storage**, the **Host** network mode, **Force cgroup v1** and **Privileged mode**. The app greys them out, or leaves them out, for such a container. On the command line they go back to their default with a warning and are saved that way: `--net=host` becomes NAT, and `--hw-access`, `--force-cgroupv1`, `--privileged` and `--enable-android-storage` are skipped. Android gives shared storage only to its own uids.

Inside, the kernel refuses what needs the host's root. Three more calls are refused because the kernel leaves them to settings Android keeps loose: reading the host's kernel log (`dmesg`), BPF and `perf_event_open`, as systemd-nspawn and Docker do. The rootfs is mounted `nodev`, because a device node in it would be the container root's to open, and the app also removes device nodes when it moves a rootfs into the range, at install and at conversion; overlay whiteouts stay. The container cannot make new ones.

Needs `CONFIG_USER_NS`, `CONFIG_SECCOMP_FILTER` and a host with cgroup v2. Without them the app disables the choice and says which one is missing. Many Android 4.x kernels also need [a small patch](Kernel-Configuration.md#unprivileged-containers-on-4x-kernels) before such a container has a network.

The command line has no converter; the [Linux installation guide](Installation-Linux.md#optional-an-unprivileged-container) shows how to extract a rootfs for this mode. It starts only a rootfs whose files are already owned by that range, and refuses one that is not; a rootfs that is owned by that range is in turn refused without the option. Every directory above the rootfs must be searchable by others (`chmod o+x`), because that root has to walk to it; start names the first one that is not. With `--volatile` the same goes for the workspace directory instead.

A custom bind whose source has other filesystems mounted underneath it logs a failed unmount when the container shuts down, because the container cannot unmount its copies of those inner mounts; the shutdown still completes.

### SELinux permissive

`--selinux-permissive`, key `selinux_permissive`. For hosts with SELinux. Switches the host's SELinux to permissive when the container starts, and back to enforcing when the last running container that asked for it stops. A host that was already permissive before Droidspaces stays permissive.

### Allow sandboxing

`--allow-sandboxing`, key `allow_sandboxing`. Off by default. Turn it on when something inside the container builds its own sandbox: rootless Docker or Podman, Flatpak, bwrap, Firefox, Chromium. They all create a user namespace and mount their own `/proc` inside it, and a stock container blocks both. It is also what lets Docker `exec` into, and run healthchecks in, a container whose process runs as a user other than root: root needs `CAP_SYS_PTRACE` to enter another user's process, and the container keeps it only with this toggle on. With the toggle on, user namespaces are allowed and the container gets the pristine `/proc` and read-only `/sys` instances the kernel requires for that, under `/run/droidspaces/`.

The cost is that root in the container can reach the host's live sysctl tree through that pristine `/proc`, so this is a statement of trust in the container's root user.

On Android it is also a statement of trust in the container's first user. A privileged container shares the phone's user and group ids, and Android lets group `system`, id 1000, write to `/proc/sysrq-trigger`, which can reboot or crash the phone. 1000 is also the id most distributions give the first user you create, so a program running as that user, without root, can write to it as well: through `/run/droidspaces/proc`, or through a `/proc` it mounts in a user namespace of its own. An [unprivileged container](#unprivileged-container) has its own id range, so its user 1000 is not Android's `system`.

Needs `CONFIG_USER_NS`, reported by `droidspaces check` as **Sandboxing (user namespaces)**. [Docker inside a container](Cool-things-you-can-do.md#docker-inside-a-container) has the Docker setup.

### Volatile mode

`--volatile`, key `volatile_mode`. Every write goes to RAM and is thrown away when the container stops; the rootfs is never changed. Good for trying a package, for a clean environment on every boot, or for breaking things on purpose. Needs OverlayFS in the kernel. A directory rootfs on f2fs, which Android's data partition usually is, is refused as the base, so on Android use a sparse image.

### Force cgroup v1

`--force-cgroupv1`, key `force_cgroupv1`. Makes the container use the legacy cgroup v1 hierarchy even when the host offers v2. For old Android kernels, 4.9 and earlier, whose cgroup v2 is missing the controllers systemd expects, which makes systemd misread the environment and fail to boot. Leave it off unless a systemd container will not boot on such a kernel.

### Privileged mode

`--privileged=TAG[,TAG...]`, key `privileged`. Removes security barriers one at a time:

- `nomask`: `/proc` and `/sys` are not masked. `/sys` stays read-only unless Hardware access is on.
- `nocaps`: no capabilities are dropped; root in the container is full root.
- `noseccomp`: no system call filtering.
- `shared`: mounts made in the container propagate to the host.
- `full`: all of the above.

Each one is a hole in the container's isolation. Nothing in ordinary use needs them; Allow sandboxing covers Flatpak, bwrap and rootless Docker on its own. Bugs seen with privileged mode on are not accepted, and the app asks you to confirm that.

### Run at boot

Key `run_at_boot`, with `run_at_boot_priority`. App only. Starts the container when the phone boots, before the lock screen, through the boot module the app installed. Containers start in the order set under **Settings**, **Auto boot priority**; put a gateway container before the containers that route through it.

## Advanced options

### Environment variables

`--env=PATH`, key `env_file`. A file of `KEY=value` lines, one per line, `#` for comments. The variables are set for the container's init and for every `enter` and `run` session. The app edits the file for you.

Inside, they are in `/run/droidspaces.env`, and login shells read them through `/etc/profile.d`. In `zsh`, `fish` or another shell that skips it, run `source /run/droidspaces.env` once after the container boots. Services that systemd starts do not get them.

### Bind mounts

`--bind=SRC:DEST[:ro][:owner[=UID]]`, key `bind_mounts`. Makes a host directory visible inside the container at `DEST`, read-only with `:ro` (`:rw`, the default, is accepted too). Repeat the flag or separate entries with commas. The destination must be an absolute path inside the container and cannot be `/`, and the source cannot be the host's `/`. A source that is missing at start is skipped with a warning rather than failing the boot. An option it does not know is refused.

In an [unprivileged container](#unprivileged-container) the files of a bound folder keep their owners on the host, and those are not the container's, so inside they all show as `nobody` and its root can only do what "others" may. **Give a container user access** in the app, `:owner` on the command line, changes that for one owner: the owner of the folder on the host becomes the container's root (`:owner=1000` makes it user 1000 instead), and what that user writes there belongs to the folder's owner on the host. Everyone else still shows as `nobody`. It is systemd-nspawn's `rootidmap`.

- A folder that belongs to the host's root is not mapped: the container's root would write as the host's root. It is bound as usual, with a warning.
- It needs Linux 5.12 or newer and a filesystem that allows idmapped mounts: ext4 and vfat do from 5.12, f2fs (Android's `/data`) only from a later release, though Android's 5.15 kernels carry it. `droidspaces check` asks the kernel and reports `idmapped_binds`. Where it cannot be done the folder is bound as usual, with a warning.
- The bind is always `nosuid` and `nodev`, and a mount inside the folder does not show up. A setuid bit set from inside stays on the file, though, and on a Linux host whose filesystem is not mounted `nosuid` another local user could run that file as the folder's owner. That goes for Android's `/data` too: it is `nosuid` only until Droidspaces starts a container whose rootfs is a directory, because `sudo` and `su` would not work in it otherwise.
- The owner's uid is used for the group too, as systemd does: new files get that group, and a file whose group is another one shows as `nogroup`.
- The source path is taken as given and may not contain a symlink, or whoever can change a directory above it could point it at another folder. With one, the folder is bound as usual, with a warning: give the real path, such as `/storage/emulated/0/...` rather than `/sdcard/...` (shared storage is FUSE and cannot be mapped anyway).
- In a privileged container the option is ignored with a warning: its root is the host's own.

Where `:owner` cannot be used (an older kernel, a folder of the host's root, or more than one user inside who needs it), give the users who need the folder access with POSIX ACLs on the host side instead. A user with uid N inside an unprivileged container is uid 1024000000 + N on the host: a `jellyfin` user with uid 104 is 1024000104, root inside is 1024000000. Granting that uid read and write, and adding default entries so that new files carry the grant, keeps the folder usable whichever way the container is converted, with owners and modes left as they are:

```sh
setfacl -R -m u:1024000104:rwX /data/jellyfin
setfacl -R -d -m u:104:rwX,u:1024000104:rwX /data/jellyfin
```

The first line lets the container's `jellyfin` in now; the second makes every file and folder created later open to it both as the privileged container's uid 104 and as the unprivileged one's 1024000104. Inside, the files still show `nobody` as their owner, but the kernel checks the ACL against the real uid. The filesystem has to support ACLs (Android's `/data` is mounted with `acl`), and the commands have to run as the host's root: Android has no `setfacl`, so run them in a privileged container that has the folder bound, such as this one before converting it. Only the users named get in; the container's root and other users stay out unless they are added the same way.

### Custom init binary

`--init=PATH`, key `custom_init`. The program to run as PID 1 instead of `/sbin/init`. For a distribution that keeps its init elsewhere, or to start a shell as PID 1 when debugging a rootfs that will not boot.

## Storage

Chosen once, when the container is installed.

**Sparse image**: the rootfs lives in one ext4 image file that Droidspaces loop-mounts at start. The CLI equivalent is `--rootfs-img=PATH`, which also accepts a block device, and both can hold ext4 or btrfs. The image behaves the same whatever filesystem the host uses, which matters on Android's f2fs, and it is one file to copy when you move the container. Images are checked with `e2fsck` when their superblock says they need it. The size you pick is a ceiling; the file grows as the container uses space. In the app, **Resize sparse image** changes it later if the image is ext4, and **Migrate to sparse image** converts a directory container.

**Directory**: the rootfs is a plain directory, `--rootfs=PATH` on the CLI. Simpler to look into from the host. On Android, use it only if the image path is not possible.

**Storage location**: internal storage by default, or any folder you pick, including an SD card or USB drive. On exFAT, which most cards use, the image takes its full size at once, because exFAT has no sparse files. A location that cannot hold a directory rootfs forces the sparse image. For an [unprivileged container](#unprivileged-container) that includes any folder its root cannot enter, such as everything under `/data/media`, and converting a directory container kept in one is refused until it is migrated to a sparse image.

## Things with no toggle

**Init systems.** Any init that can run as PID 1 works: systemd, OpenRC, runit, s6, SysVinit, OpenWrt's procd. The container's `/sbin/init` must exist, or you name another with Custom init binary. A container's page in the app recognises systemd, OpenRC, procd and runit and lets you manage their services.

**Hostname.** `--hostname=NAME`, key `hostname`. Defaults to the container name.

**Foreground mode.** `--foreground` on the CLI attaches your terminal to the container's console for the whole boot, which is the best way to see why a container does not come up. A container that runs in the background has the same console: [`console`](Linux-CLI.md#console) attaches to it and leaves it again without stopping anything. In the app it is [**Console**](Usage-Android-App.md#console) on the container's page.

---

Previous: [Community-supported devices](community-supported-devices.md) | Next: [Command line reference](Linux-CLI.md)
