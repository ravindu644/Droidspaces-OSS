<!--
title: Display, audio and desktop
section: Guides
order: 6
desc: A Linux desktop on the phone's screen with Zygone: what Droidspaces gives the container, and where Zygone's guides for desktops, GPU drivers and sound are.
keywords: zygone, wayland, desktop, display, gpu, access, turnip, adreno, mali, virgl, sound, audio, droidspaces, container, graphics
-->

# Display, audio and desktop

[Zygone](https://github.com/ravindu644/zygone), a separate root module, puts a container's desktop on the phone's own screen, with touch, mouse, keyboard and sound. It needs Android 10 or newer. Droidspaces gives the container the screen and the GPU. The desktop, the GPU driver and the sound are set up with [Zygone's own guides](#where-the-guides-are).

[Anland](Anland.md) is the other display path, through the Anland app and a compositor patched for it. A container uses one of the two, never both.

## What Droidspaces gives

Three [container settings](Features.md) matter for a desktop:

- **[Zygone Display](Features.md#zygone-display)** gives the container the phone's screen and speaker. Several containers can have it on, and one desktop is shown at a time.
- **[GPU Access](Features.md#gpu-access)** gives it the GPU's device nodes, for a driver that opens the GPU itself, such as Turnip on an Adreno. VirGL and drawing on the CPU do not need it. It works in privileged and [unprivileged](Features.md#unprivileged-container) containers alike. **Hardware Access** includes the GPU too, but an unprivileged container cannot use it.
- **[Environment Variables](Features.md#environment-variables)** pick the desktop's user, with `DESKTOP_USER`: see [a desktop that is not root](https://github.com/ravindu644/zygone/blob/main/docs/DESKTOPS.md#a-desktop-that-is-not-root). A GPU driver's variables do not go here, because the desktop is a systemd service. Zygone's GPU pages have a file for them.

A user other than root needs to be in the `droidspaces-gpu` group to open the GPU nodes: `usermod -aG droidspaces-gpu <user>` inside the container.

## Where the guides are

Zygone's pages, in the order to go through them.

| For | Zygone's page |
|-----|---------------|
| Installing the module and testing the phone | [Getting started](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md) |
| A desktop that starts with the container | [Desktops](https://github.com/ravindu644/zygone/blob/main/docs/DESKTOPS.md): [Plasma](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma/README.md), [Plasma Mobile](https://github.com/ravindu644/zygone/blob/main/docs/desktops/plasma-mobile/README.md) or [XFCE](https://github.com/ravindu644/zygone/blob/main/docs/desktops/xfce/README.md) |
| Drawing on the phone's GPU | [GPU](https://github.com/ravindu644/zygone/blob/main/docs/GPU.md): [Turnip](https://github.com/ravindu644/zygone/blob/main/docs/gpu/turnip/README.md) on an Adreno, [Mali](https://github.com/ravindu644/zygone/blob/main/docs/gpu/mali/README.md), or [VirGL](https://github.com/ravindu644/zygone/blob/main/docs/gpu/virgl/README.md) for XFCE and single programs |
| Touch, mouse, keyboard and Zygone's menu | [Touch, mouse and keyboard](https://github.com/ravindu644/zygone/blob/main/docs/INPUT.md) |
| Sound from the phone's speaker | [Sound](https://github.com/ravindu644/zygone/blob/main/docs/SOUND.md): [PulseAudio](https://github.com/ravindu644/zygone/blob/main/docs/sound/pulseaudio/README.md) or [PipeWire](https://github.com/ravindu644/zygone/blob/main/docs/sound/pipewire/README.md) |
| Bringing the desktop back after Android | [The app](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md#the-app) |
| A desktop that does not come up | [Troubleshooting](https://github.com/ravindu644/zygone/blob/main/docs/TROUBLESHOOTING.md#the-screen) |

[A desktop on the phone's screen](Cool-things-you-can-do.md#a-desktop-on-the-phones-screen) is the short way through them.

## Linux

Zygone and Anland are Android only. On a Linux host, the container uses the host's GPU through Mesa like any other program. Start it with `--hw-access`, or `--gpu` for the GPU nodes alone. An unprivileged container takes only `--gpu`.

---

Previous: [Command line reference](Linux-CLI.md) | Next: [Anland](Anland.md)
