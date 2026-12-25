<!--
title: Display, audio and desktop
section: Guides
order: 6
desc: GPU acceleration for Droidspaces containers on Android and Linux.
keywords: gpu, acceleration, droidspaces, turnip, adreno, container, graphics
-->

# Display, audio and desktop

This page covers rendering on the GPU from inside a container. For a desktop on the phone's screen, see the [Anland](Anland.md) page.

**GPU Access** works in privileged and [unprivileged](Features.md#unprivileged-container) containers alike. **Hardware Access** includes the GPU too, but an unprivileged container cannot use it.

A user other than root needs to be in the `droidspaces-gpu` group to open the GPU nodes: `usermod -aG droidspaces-gpu <user>` inside the container.

## Turnip on Android

Turnip is Mesa's open source Vulkan driver for Qualcomm Adreno, and with Zink on top it gives OpenGL as well. The container talks to the GPU directly, so it needs the GPU nodes and a Mesa build with Turnip.

1. Install Mesa with Turnip inside the container, following [Mesa for Android Container](https://github.com/lfdevs/mesa-for-android-container).
2. In the container's configuration, turn on **GPU Access**.
3. Add two variables in **Environment Variables** under **Advanced Options**:

   ```
   MESA_LOADER_DRIVER_OVERRIDE=kgsl
   TU_DEBUG=noconform
   ```

4. Start the container. Graphical programs now render on the GPU.

The variables are set for login shells through `/etc/profile.d`. In `zsh`, `fish` or another shell that skips it, run `source /run/droidspaces.env` once after the container boots.

## Linux

On a Linux host, the container uses the host's GPU through Mesa like any other program. Start it with `--hw-access`, or `--gpu` for the GPU nodes alone. An unprivileged container takes only `--gpu`.

---

Previous: [Command line reference](Linux-CLI.md) | Next: [Anland](Anland.md)
