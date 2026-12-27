English | [简体中文](./Documentation/zh-CN/README.md)

<img src="Documentation/resources/readme/hero.png" alt="Real Linux on Android, systemd and all. Droidspaces runs full Linux distributions directly on your phone's own kernel." width="100%">

[![Latest release](https://img.shields.io/github/v/release/ravindu644/Droidspaces-OSS?label=Release&style=for-the-badge)](https://github.com/ravindu644/Droidspaces-OSS/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=for-the-badge)](./LICENSE)
[![Website](https://img.shields.io/badge/Website-droidspaces.org-1F6FEB?style=for-the-badge&logo=googlechrome&logoColor=white)](https://www.droidspaces.org)
[![Telegram channel](https://img.shields.io/badge/Telegram-Channel-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/Droidspaces)

# Droidspaces

Droidspaces runs full Linux distributions as containers on a rooted Android phone or a Linux PC. Each container boots its own init system, whether systemd, OpenRC or any other, on the host's kernel.

**There is no emulation and no virtual machine**, so programs run at native speed. One static binary of about 450 KB does all of it, and the Android app drives that binary so you never need a terminal to get started.

- **A real Linux system, not a chroot, not PRoot, not a virtual machine.** Ubuntu, Debian, Fedora, Arch, Alpine, NixOS, OpenWrt and more boot with their own init as PID 1. Services, timers, `reboot` from inside the container, all of it works.
- **Networking that works out of the box.** NAT mode gives every container its own address and internet, with no setup. Gateway mode routes containers through a router container such as OpenWrt, and macvlan puts one straight on your wired LAN.
- **A desktop on your phone.** With [Zygone](https://github.com/ravindu644/zygone), a separate root module, a container's desktop comes up on the phone's own screen, with touch, sound and the phone's GPU. [Anland](Documentation/Anland.md) is the other way, through its app.
- **Containers inside containers.** Docker and Podman run inside a container, and **Allow sandboxing** lets rootless Docker and Podman, Flatpak and bwrap build their own sandboxes too.
- **Root inside does not have to be root outside.** An [unprivileged container](Documentation/Features.md#unprivileged-container) runs in a user namespace, so its root is an ordinary user on the device. Pick it when you install, or convert a container later in the app.
- **Hardware when you want it.** One toggle gives a container the real `/dev`: GPU, USB and block devices. The same binary runs on Linux for x86_64, aarch64, armhf, x86 and riscv64.
- **Containers that stay up.** On Android a container can start at boot, before you unlock the phone, and keeps running whether the app is open, closed or uninstalled.

## Requirements

**Android**

- A rooted device with Android 8.0 or newer. **KernelSU is recommended**. Magisk and APatch work too.
- A kernel built with the options Droidspaces needs. Most stock kernels lack them. See the [kernel configuration guide](Documentation/Kernel-Configuration.md), or pick a phone from the [community-supported devices](Documentation/community-supported-devices.md) list, which links to ready-made kernels.
- Kernel 3.10 or newer. For distributions with a current systemd, see [which kernel version to aim for](Documentation/Kernel-Configuration.md#which-kernel-version-to-aim-for).
- Optional, for a desktop on the phone's screen: [Zygone](https://github.com/ravindu644/zygone), which needs Android 10 or newer.

**Linux**

- Kernel 3.10 or newer and root. Any current desktop distribution has everything else. Run `sudo droidspaces check` to confirm.

## Get started

**Android**

1. Install the APK from the [latest release](https://github.com/ravindu644/Droidspaces-OSS/releases/latest), grant root, open it, and let it install the backend. Reboot when it asks.
2. Open the **Containers** tab, tap **+**, then **Repository**. Pick a distribution, tap **Download**, then **Install**, and walk through the setup.
3. Tap **Start**. Open the **Panel** tab and tap **Terminal** to get a shell.

The [Android installation guide](Documentation/Installation-Android.md) covers each step in detail.

**Linux**

The [Linux installation guide](Documentation/Installation-Linux.md) shows how to install Droidspaces, where to get a rootfs and how to put it in an image file.

## Screenshots

<table>
  <tr>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/01-home.png" width="100%"><br>Home</td>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/02-containers.png" width="100%"><br>Containers</td>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/09-panel.png" width="100%"><br>Panel</td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/27-edit-configuration.png" width="100%"><br>Edit configuration</td>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/25-console.png" width="100%"><br>Console</td>
    <td width="33%" align="center"><img src="Documentation/resources/gallery/11-systemd-services.png" width="100%"><br>Systemd services</td>
  </tr>
</table>

> [!WARNING]
> Containers are **privileged** by default: root inside one is root on the device, so a hostile root process can reach the host.
> Do not run code you do not trust in one, use a normal user with `sudo` for daily work, and turn on Hardware access or Privileged mode only when you need them.
>
> For code you do not trust, make the container [**unprivileged**](Documentation/Features.md#unprivileged-container): root inside is then an ordinary user on the device. The [security policy](SECURITY.md) says what each type promises.

## Documentation

Everything below is also on the [documentation site](https://www.droidspaces.org/docs/), rendered and searchable.

| Page | What it covers |
|------|----------------|
| [Android installation](Documentation/Installation-Android.md) | From a rooted phone to a running container, in the app. |
| [Linux installation](Documentation/Installation-Linux.md) | Installing the binary and preparing a rootfs on a PC. |
| [Android app guide](Documentation/Usage-Android-App.md) | Every screen in the app and what it does. |
| [Kernel configuration](Documentation/Kernel-Configuration.md) | Building an Android kernel with Droidspaces support. |
| [Community-supported devices](Documentation/community-supported-devices.md) | Phones known to run Droidspaces, with kernel sources. |
| [Container settings](Documentation/Features.md) | Each toggle and flag: what it does and when to use it. |
| [Command line reference](Documentation/Linux-CLI.md) | Every command and option, the config file and JSON output. |
| [Display, audio and desktop](Documentation/Graphics-and-Audio.md) | A desktop on the phone's screen with Zygone, and where its guides for desktops, GPU drivers and sound are. |
| [Anland](Documentation/Anland.md) | A Wayland desktop on Android through the Anland app, for KDE Plasma and other Wayland compositors. |
| [Recipes](Documentation/Cool-things-you-can-do.md) | A phone as a home server with Tailscale, Docker inside a container, and more. |
| [Troubleshooting](Documentation/Troubleshooting.md) | Symptoms, causes and fixes. |
| [Networking from zero](Documentation/Networking-From-Zero.md) | How the network modes work, from IP addresses up to an OpenWrt gateway. |
| [Uninstallation](Documentation/Uninstallation.md) | Removing Droidspaces from Android or Linux. |

Questions and help go to the [Telegram discussion group](https://t.me/DroidspacesDiscussion), bugs and feature requests to [GitHub issues](https://github.com/ravindu644/Droidspaces-OSS/issues). Code contributions start with [CONTRIBUTING.md](CONTRIBUTING.md), and app translations are on [Weblate](https://hosted.weblate.org/engage/droidspaces/).

<a href="https://hosted.weblate.org/engage/droidspaces/">
<img src="https://hosted.weblate.org/widget/droidspaces/open-graph.png" alt="Translation status" />
</a>

## Credits

- [LXC](https://github.com/lxc/lxc), the architectural inspiration.
- [BusyBox](https://busybox.net/), the static binary the app uses for extraction and setup ([our build](https://github.com/Droidspaces/busybox-droidspaces), the `external/busybox` submodule).
- [ReTerminal](https://github.com/RohitKushvaha01/ReTerminal), [Termux](https://github.com/termux/termux-app) and [LXC-Manager](https://github.com/Container-On-Android/LXC-Manager), the terminal emulator backend.
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), the typeface of the app, under the [SIL Open Font License](https://openfontlicense.org).
- [JetBrains Mono](https://www.jetbrains.com/legalforms/fonts/), the monospace typeface in the app, and its patched [Nerd Fonts](https://www.nerdfonts.com/) build that gives the terminal its icon glyphs, both under the [SIL Open Font License 1.1](https://scripts.sil.org/OFL).
- [Anthropic](https://www.anthropic.com/), for six months of Claude Ultra through the [Claude for Open Source Program](https://claude.com/contact-sales/claude-for-oss).

## License

[GNU General Public License v3.0](./LICENSE). Copyright (C) 2026 [ravindu644](https://github.com/ravindu644) and contributors.
