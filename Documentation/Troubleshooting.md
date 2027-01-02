<!--
title: Troubleshooting
section: Reference
order: 1
desc: Fixes for common Droidspaces problems: a modern distribution that will not boot on an old kernel, no network inside the container, DNS failures, SELinux damage, sparse images that do not shrink, and resource limits that do not apply.
keywords: droidspaces, troubleshooting, systemd, hang, fix, network, dns, selinux, overlayfs, f2fs, container, errors, sparse, image, limits, desktop, termux, x11, zygone
-->

# Troubleshooting

Each entry is a symptom, what causes it, and what to do. If yours is not here, the [last section](#getting-help) says how to collect what a bug report needs.

## A modern distribution will not boot on an old kernel

**Symptom.** Arch, Fedora or another current distribution crashes early, or hangs with services that never start, on a 4.x or 5.4 kernel. systemd warns at boot that the kernel `is older than systemd's required baseline kernel version`.

**Cause.** systemd 258, released in September 2025, raised its minimum kernel to 5.4. systemd 260, released in March 2026, raised it to 5.10 and removed its code for older kernels. On an older kernel systemd only warns and carries on, then fails where the kernel lacks a feature it now assumes.

**Fix.** Pick one:

- **Keep the kernel.** Use a distribution with systemd 257 or older, such as Ubuntu 22.04 or 24.04 or Debian 12 or 13, or one with another init, such as Alpine with OpenRC or Void with runit.
- **Patch the kernel.** [droidspaces-backports](https://github.com/Droidspaces/droidspaces-backports) has the patches that boot systemd 258 to 262 on 4.9, 4.14, 4.19 and 5.4 kernels, and the steps. It needs Droidspaces 7.2.0 or newer.

## "Required key not available"

**Symptom.** On a phone with file-based encryption and a kernel older than 5.0, the container crashes or file operations fail with this message.

**Cause.** systemd creates new session keyrings for its services, and on these kernels a process that does so loses access to Android's encryption keys.

**Fix.** On kernels before 5.0, Droidspaces makes the `keyctl` system call fail inside the container, so systemd keeps the keyring it inherited. That filter needs `CONFIG_SECCOMP_FILTER` in the kernel, which `droidspaces check` reports as **Seccomp support**, and it is skipped when the container runs with `--privileged=noseccomp`. If you still see the error, check both; the container log shows `Failed to apply the keyring seccomp filter` when the kernel refused it. A sparse image rootfs avoids the problem entirely.

## Volatile mode fails on f2fs

**Symptom.** Starting a directory container with volatile mode fails with an OverlayFS error.

**Cause.** Most phones keep `/data` on f2fs, and OverlayFS on most Android kernels refuses f2fs as its lower layer.

**Fix.** Use a sparse image rootfs. The ext4 inside it is a lower layer OverlayFS accepts.

## No network at all, "socket: permission denied"

**Symptom.** Even `ping` as root fails at once with `socket: permission denied`.

**Cause.** Android's paranoid networking, present in many kernels up to 4.14, lets only processes in certain groups open network sockets: `aid_inet` (3003), `aid_net_raw` (3004) and `aid_net_admin` (3005).

**Fix.** Containers installed by the app already have these groups, and root is in `aid_inet` and `aid_net_raw`. For a rootfs you prepared yourself, add the groups to `/etc/group` and put your users in them. When building a kernel, `CONFIG_ANDROID_PARANOID_NETWORK=n` removes the restriction.

## Root has network, but a user or a service does not

**Symptom.** On Android, `curl` works as root, but times out as one of the users, in a systemd service or in a Docker container. A server running that way answers on localhost, but cannot be reached from outside.

**Cause.** Android's firewall goes by the user ID of whoever opened the socket, so NAT mode and Docker's own networks are affected as much as host mode. It takes the IDs from 10000 up for apps. Android 15 gives the IDs from 10000 to 65533 no network at any time, and Android 12 cuts them off while the phone is in Doze. A systemd service with `DynamicUser=yes` gets an ID between 61184 and 65519, which is in that range.

**Fix.** Use an ID below 10000.

- For a user, `id -u NAME` shows the ID. Pick a free one from 1000 to 9999 when you create it: `useradd -m -u 1001 NAME`.
- For a service with `DynamicUser=yes`, create a system user with the name in its `User=` line, or with the service's own name when it has no such line: `useradd --system NAME`. systemd uses an existing user instead of making one up. Then restart the service.
- For a Docker image that runs as a high ID, such as 65532 in distroless `nonroot` images, set a lower one: `--user 1000:1000`, or `user: "1000:1000"` in a compose file. The folders it writes to have to belong to that ID.

## Addresses work but names do not resolve

**Symptom.** `ping 1.1.1.1` works, `ping google.com` does not, even though `/etc/resolv.conf` lists a nameserver. Most often on mobile data.

**Cause.** Some carriers block public resolvers.

**Fix.** Set the container's **DNS servers** to the ones the carrier assigned. On the phone, a root shell prints them:

```sh
dumpsys connectivity | sed 's/}}/\n/g' | grep 'InterfaceName: wlan0' | grep -o 'DnsAddresses: \[[^]]*\]' | grep -o '/[0-9]*\.[0-9]*\.[0-9]*\.[0-9]*' | tr -d '/'
```

Swap `wlan0` for the mobile data interface, usually `rmnet_data0` or similar, when on cellular.

## No IPv6 default route on a kernel older than 5.3

**Symptom.** The container has an IPv6 address, but `ip -6 route` shows no default route and nothing reaches the IPv6 internet. `networkctl status eth0` stays at "configuring", and the journal of `systemd-networkd` has `eth0: Could not set NDisc route: Operation not supported`. IPv4 works.

**Cause.** From version 257 on, systemd-networkd installs the gateway it learns from a router advertisement through a kernel nexthop object (systemd commit `0f8afaf94dd2`). Nexthop objects came with Linux 5.3 (kernel commit `ab84be7e54fc`), so an older kernel refuses the request. A container whose systemd is older than 257, or that does not use systemd-networkd, is not affected.

**Fix.** There is none yet, and IPv4 carries everything in the meantime. In NAT mode, where the router is always `fe80::1`, the route can be added by hand inside the container until its next restart:

```sh
ip -6 route add default via fe80::1 dev eth0
```

## Wi-Fi or mobile data drops on the phone when a container starts

**Symptom.** The phone's own connection stops working when a host mode container starts or stops, and sometimes only a reboot brings it back.

**Cause.** A network manager inside the container, usually systemd-networkd or NetworkManager, is configuring the phone's interfaces, because in host mode they are the container's interfaces too.

**Fix.** Use NAT mode, where the container has its own interfaces and cannot touch the phone's. If the container must stay in host mode, mask the network manager inside it: from **Systemd services** on the container's page in the app, or with `systemctl mask systemd-networkd`.

## Binaries crash at random in a directory container

**Symptom.** In a directory rootfs on Android, symlinks change size, `dpkg` warns about `libstdc++.so.6`, libraries fail to load, programs crash for no reason.

**Cause.** The directory under `/data/local/Droidspaces` gets a generic SELinux label, and the kernel then interferes with some file operations inside the rootfs. The damage is permanent once it has happened.

**Fix.** Install into a sparse image. The labels inside the image belong to the image's own filesystem, out of the host policy's reach. The app's **Migrate to sparse image** does this for an existing container, but a rootfs that is already damaged needs reinstalling. Switching SELinux to permissive hides new denials and repairs nothing.

## A rootfs image fails to mount on Android

**Symptom.** The container does not start and the log shows the loop mount failing.

**Cause.** The image file has an SELinux label the loop driver may not read.

**Fix.** Droidspaces labels images before mounting them, so an up-to-date backend does not hit this. By hand, the label is `chcon u:object_r:vold_data_file:s0 /path/to/rootfs.img`.

## A container with the same name is "already running"

**Symptom.** `start` fails with `Container name '<name>' is already in use by PID <n>.`, but you stopped that container.

**Cause.** The container's init from an earlier run is still alive. Usually its monitor, the host process that manages it, died and left the init behind. A record pointing at a process that has exited never blocks a start.

**Fix.** Run `droidspaces scan`. It restores the record of every container whose monitor still runs, and for an init without one it prints `Container init PID <n> has no monitor and is not managed. Stop it with: kill -KILL <n>`. Run that `kill` as root, then start the container again.

## systemd hangs, or a container will not stop, on a 4.14 kernel

**Symptom.** On kernel 4.14 and neighbours, systemd freezes during boot, or `stop` runs for more than fifteen seconds and fails.

**Cause.** A bug in the kernel itself. Vendor kernels of this age carry their own mix of backports and missing upstream fixes, and systemd exercises more of the kernel than other init systems do, so it is usually the first thing to hit one. Different kernels hang in different places, and Droidspaces cannot work around a task that is stuck inside the kernel.

**Check.** Processes that sit in `D` or `R` state and ignore `kill -9` are stuck in the kernel. As root on the host, `cat /proc/<pid>/stack` for one of them shows the function it is stuck in. That stack is what to search for upstream, or to take to whoever maintains your kernel.

**Fix.** Fix the kernel. Apply the upstream fix for the function in that stack, or use a kernel that already carries it.

## A Linux host takes a minute or two to shut down

**Symptom.** With a container running, shutdown or reboot waits on a stop job for `droidspaces.service` and counts to 45 or 90 seconds. It may then print `Failed unmounting` for the filesystem that holds a rootfs or a bind mount.

**Cause.** Nothing stopped the containers. The daemon unit of older releases let systemd signal the container monitors along with the daemon and wait for them, and those monitors ignored the signal.

**Fix.** Update Droidspaces, copy `droidspaces.service` again and add `droidspaces-containers.service`, as in [Linux installation](Installation-Linux.md#optional-stop-containers-at-shutdown).

## The sparse image does not shrink after deleting files

**Symptom.** You removed gigabytes inside the container, but `rootfs.img` on the phone is as large as before.

**Cause.** The host cannot know which blocks inside the image are free until the filesystem says so.

**Fix.** Run `fstrim -av` as root inside the container. It tells the image which blocks are free, and the phone gets that space back. `ls -l` still shows the image at its full size; `du -h rootfs.img` on the phone shows the space it really takes.

## LuCI, or another tool, shows the host's RAM and load despite a limit

**Symptom.** A container has a memory or CPU limit. `free` and fastfetch inside it show the limited figures, but OpenWrt's LuCI shows the phone's full RAM and real load.

**Cause.** LuCI asks the kernel through the `sysinfo()` system call rather than reading `/proc/meminfo`, and a system call cannot be replaced with a file.

**Fix.** None needed. The limit is enforced either way; only the number displayed is wrong. `droidspaces -n <name> info` on the host shows the real usage.

## A resource limit is unavailable although the kernel option is on

**Symptom.** `droidspaces check` reports memory, CPU or process limit support missing, or a start prints `memory.max is not available on this kernel`, yet `/proc/config.gz` has `CONFIG_MEMCG`, `CONFIG_CFS_BANDWIDTH` or `CONFIG_CGROUP_PIDS`.

**Cause.** The controller was switched off at boot. In `/proc/cgroups`, a `0` in the last column of the controller's row means the kernel command line carries `cgroup_disable=memory`, `cgroup_disable=cpu` or `cgroup_disable=pids`. `cat /proc/cmdline` confirms it. Vendor kernels often disable the memory controller to save a little memory.

**Fix.** Remove the argument. It lives in `CONFIG_CMDLINE` in the kernel config, in the boot image header, or in the bootloader. The container starts either way; only the limit is skipped.

If the controller has no row at all in `/proc/cgroups`, the kernel is 6.12 or newer and was built without that controller's cgroup v1 code. It is still there on cgroup v2, and Droidspaces uses it from there.

## `docker exec` or a healthcheck fails with "error executing setns process"

**Symptom.** Inside a container, `docker exec` into one of Docker's containers fails with `OCI runtime exec failed: exec failed: unable to start container process: error executing setns process: exit status 1`, and a container with a healthcheck shows `unhealthy`. Other Docker containers in the same place work.

**Cause.** The failing container's main process runs as a user other than root, such as `node`. To enter it, runc opens the namespace links under `/proc/<pid>/ns`, and root may only do that for another user's process with `CAP_SYS_PTRACE`. Droidspaces removes that capability from the container unless [Allow sandboxing](Features.md#allow-sandboxing) is on. The Docker containers that run as root are not affected, which is why only some fail. It happens in privileged and unprivileged containers alike.

**Fix.** Turn on **Allow sandboxing** for the container and restart it.

## A bound folder shows `nobody` and refuses access in an unprivileged container

**Symptom.** In an [unprivileged container](Features.md#unprivileged-container), a folder bound from the host lists its files as owned by `nobody`, and `ls` or writing there fails with `Permission denied`, even as root inside.

**Cause.** The files keep their owners on the host, which are outside the container's id range, so its users, root included, are "others" to them.

**Fix.** On Linux 5.12 or newer with a filesystem that allows it, bind the folder with `:owner`, **Give a container user access** in the app. Otherwise grant the users who need it with ACLs on the host side. [Bind mounts](Features.md#bind-mounts) explains both.

## An unprivileged container has no network on a 4.x kernel

**Symptom.** An [unprivileged container](Features.md#unprivileged-container) boots but `eth0` has no IPv4 address. The journal inside says `eth0: Failed to start IPv6 Router Discovery: Operation not permitted`, then `eth0: Failed`, and `iptables` refuses to run even as root. The same container works as a privileged one.

**Cause.** The phone's kernel only lets the device's own root open raw network sockets, and root in this container is not that root.

**Fix.** Patch the kernel, as [the kernel guide](Kernel-Configuration.md#unprivileged-containers-on-4x-kernels) explains, or convert the container to privileged.

## An unprivileged OpenWrt hands out no addresses

**Symptom.** Clients on the OpenWrt container's LAN get no address and no DNS. `logread` inside repeats `jail: failed to build jail fs` and `Instance dnsmasq ... in a crash loop`.

**Cause.** procd starts dnsmasq and odhcpd in its `ujail` sandbox, which builds the sandbox's `/dev` with `mknod`. An [unprivileged container](Features.md#unprivileged-container) cannot make device nodes, so every jailed service fails. procd runs a service unjailed when `/sbin/ujail` is missing.

**Fix.** An OpenWrt container installed by the app has a boot script, `/etc/init.d/droidspaces-ujail`, that sets `ujail` aside when `mknod` is refused and puts it back when it works, so it follows a conversion either way. For an OpenWrt container installed before that script existed, run inside it `mv /sbin/ujail /sbin/ujail.droidspaces-off` and restart it; move it back before converting the container to privileged.

## Crosses or empty boxes instead of icons in the terminal

**Symptom.** `ls` from `eza --icons` or `lsd`, or a prompt such as Powerlevel10k or Starship, shows a cross or an empty box in front of each name.

**Cause.** Those tools print Nerd Font glyphs from the Unicode private use area. A font draws them only if it contains them. Builds after 7.6.0 default to a font that does. An older build, or a custom font you imported that is not a Nerd Font, does not.

**Fix.** Update the app, or open **Settings**, **Terminal**, **Font family** and select the default, or import a Nerd Font Mono `.ttf` from [nerdfonts.com](https://www.nerdfonts.com/font-downloads). Open a new session, because the font applies to new sessions only. `printf '\uf07b \uf015\n'` should print a folder and a house. Skip the "Propo" variants, they are not fixed width.

## The desktop no longer comes up after an update

**Symptom.** A container that showed its desktop in the Termux:X11 app starts as before, but the desktop does not appear and there is no sound. Its Termux:X11, VirGL and PulseAudio switches are no longer in the configuration.

**Cause.** Support for Termux:X11, VirGL and PulseAudio through Termux was removed. Their old settings stay in the container's `container.config`, and are ignored.

**Fix.** Use Zygone, on Android 10 or newer. It shows X11 desktops such as XFCE too: follow [a desktop on the phone's screen](Cool-things-you-can-do.md#a-desktop-on-the-phones-screen).

## Getting help

1. Run `droidspaces check` and note anything marked missing.
2. Read the container's log: the log icon on its card in the app, or `Logs/<name>/` in the workspace.
3. From the CLI, start with `--foreground` to watch the boot on your terminal, or attach to a running container's [console](Linux-CLI.md#console).
4. In the app, **Settings**, **Generate a bug report** collects logs and device details into one file.
5. Ask in the [Telegram discussion group](https://t.me/DroidspacesDiscussion) or open a [GitHub issue](https://github.com/ravindu644/Droidspaces-OSS/issues) with that file attached.

---

Previous: [Recipes](Cool-things-you-can-do.md) | Next: [Networking from zero](Networking-From-Zero.md)
