<!--
title: Android app guide
section: Guides
order: 1
desc: Every screen in the Droidspaces Android app: the Home, Containers and Panel tabs, the container menu, the rootfs repository, the terminal, service management and Settings.
keywords: droidspaces, android, app, guide, containers, panel, terminal, systemd, services, repository, settings, daemon, mode
-->

# Android app guide

The app has three tabs along the bottom, **Home**, **Containers** and **Panel**, and a gear icon in the top right for **Settings**. This page goes through them in that order. If you have not installed a container yet, start with the [installation guide](Installation-Android.md).

## Home

<p align="center">
  <img src="resources/gallery/01-home.png" width="30%">
</p>

The state of the backend and the device at a glance. Pull down to refresh.

- **Status card**: **Backend is ready**, with the backend's version and whether it runs in **daemon mode** or **direct mode**. After an app update, the app installs the new backend by itself the first time you open it, and the card says so. The daemon switches to it without a reboot, and running containers keep running. **Restart recommended** means a reboot finishes the update. **Backend not installed**, **Backend is damaged** and **Update failed**: tap the card to install the backend. **Root access needed**: tap it to check root access. **Kernel not supported**: tap it to open the **Requirements** page.
- **Containers** and **Running**: how many containers are installed and how many run. Tap one to open that tab.
- **This device**: the kernel, SELinux, Android version, architecture and supported ABIs.
- **New to Droidspaces?**: opens the installation guide.

## Containers

<p align="center">
  <img src="resources/gallery/02-containers.png" width="30%">
  <img src="resources/gallery/03-container-menu.png" width="30%">
  <img src="resources/gallery/15-start-logs.png" width="30%">
</p>

Every installed container, with the buttons to run it. A card shows the distribution's icon, the name, **Running** or **Stopped**, the network mode, the image size, the resource limits and the options that are turned on.

- **Start**, **Stop** and **Restart**: run the operation. The card says **Starting**, **Stopping** or **Restarting** meanwhile. **Restart** shows only while the container runs.
- **View logs**, the page icon on the card: opens the output of the last operation. It blinks while an operation runs, and then the output is live. After a failure it stays lit until you open it.
- **Tap a running card**: opens its [details](#container-details).
- **The three dots**: open the container's menu.
- **+**: adds a container, from the **Repository** or **Install from file**.

The menu. Migrate, Resize, Export and Uninstall stop a running container first.

- **Edit configuration**: the hostname and the same form as at install time. Every setting on it is explained in [container settings](Features.md). Changes apply at the next start. **Zygone display** and **Anland display**, under **Integration & hardware**, are the two ways to [a desktop on the phone's screen](Graphics-and-Audio.md). One row is only here: **Container type**, under **Security & boot**, which converts the container between [privileged and unprivileged](Features.md#unprivileged-container).
- **Migrate to sparse image**: converts a directory container to an ext4 image file.
- **Resize sparse image**: changes the ceiling of an image container. It replaces Migrate on image containers.
- **Export as tarball**: packs the rootfs and its settings into a `.tar.gz` you can install on another phone. A container with environment variables gets a dialog first: leave **Include environment variables** off for archives you share, since they often hold secrets.
- **Uninstall container**: deletes the container and all its data. A rootfs on a partition stays as it is. You type the name to confirm. See [uninstallation](Uninstallation.md) for what stays behind.

### Long operations

<p align="center">
  <img src="resources/gallery/26-install-progress.png" width="30%">
</p>

Installing, converting, exporting, migrating and resizing each run on a page of their own that shows the log. You cannot leave it until the operation ends: keep the app open. If it fails, the page says why, and **Copy logs** puts the whole log on the clipboard. The log stays under **View logs** on the container's card.

### Repository

<p align="center">
  <img src="resources/gallery/04-add-container.png" width="30%">
  <img src="resources/gallery/05-repository.png" width="30%">
</p>

A list of distributions built for Droidspaces, filtered to your device's architecture. Search by name. **Download** fetches the tarball into your Downloads folder and shows progress on the card; a notification tells you when it is done, and the button turns into **Install**. A download that fails gets a **Retry** button, and a tarball downloaded earlier is recognised the next time you open the sheet.

**Manage repositories** in the sheet's header lets you subscribe to other feeds that publish a `rootfs.json`. The Linux Containers mirror is the one worth adding, for distributions and versions the official repository does not build:

```
https://raw.githubusercontent.com/Droidspaces/linuxcontainers-mirror/refs/heads/main/rootfs.json
```

### Install from file

Picks a `.tar.xz` or `.tar.gz` rootfs archive from the phone's storage. A container exported from Droidspaces carries its settings and they are filled into the wizard, with a warning page first so you can review them. Any other rootfs tarball works too, as long as it has an init system.

### The setup wizard

<p align="center">
  <img src="resources/gallery/16-wizard-name.png" width="30%">
  <img src="resources/gallery/23-wizard-type-privileged.png" width="30%">
  <img src="resources/gallery/24-wizard-type-unprivileged.png" width="30%">
</p>
<p align="center">
  <img src="resources/gallery/17-wizard-config.png" width="30%">
  <img src="resources/gallery/18-wizard-network.png" width="30%">
  <img src="resources/gallery/19-wizard-limits.png" width="30%">
</p>
<p align="center">
  <img src="resources/gallery/20-wizard-storage.png" width="30%">
  <img src="resources/gallery/21-wizard-summary.png" width="30%">
</p>

Name and hostname, then the container type ([privileged or unprivileged](Features.md#unprivileged-container)), then the configuration form, then storage, then a summary. The [installation guide](Installation-Android.md#the-setup-wizard) walks through it, and [container settings](Features.md) explains every toggle.

## Panel

<p align="center">
  <img src="resources/gallery/09-panel.png" width="30%">
  <img src="resources/gallery/10-container-details.png" width="30%">
</p>

Live stats for the containers that are running: uptime, IP address, CPU and memory. With a memory or CPU limit set, usage is shown against the limit.

- **The container's name**: opens its details.
- **IP address**: the container's own address. When it has others too, such as the bridges Docker makes, an arrow stands beside it: tap the row to see them all, and again to fold them. Hold an address to copy it.
- **Anland desktop**: shows only for a container booted with that display. Tap it to open the container's desktop in the Anland app. If the app is not installed, a message says so. A container with **Zygone display** on has no button here: its desktop takes the phone's screen by itself, and [Zygone's app](https://github.com/ravindu644/zygone/blob/main/docs/INSTALL.md#the-app) brings it back.
- **Terminal**: opens a shell in the container, or brings back the sessions that are already open. It says how many there are.

### Container details

The page of one running container, top to bottom.

- **Its distribution and uptime**.
- **Anland desktop**: shows only for a container booted with that display, the same as on the Panel.
- **Console**: the container's boot messages and its login prompt. See [console](#console).
- **Terminal**: a shell, or the sessions that are already open.
- **Usage**: CPU and memory, and for image containers **Disk**, the space used out of the image's size.
- **Details**: the hostname and the IP address, which works as on the Panel.
- **Login user**: the user accounts in the rootfs. Pick one, then tap the copy button to get a `droidspaces enter` command for that user on the clipboard, for use in Termux or any other terminal app.
- **Systemd services**, **OpenWrt services**, **OpenRC services** or **Runit services**: how many services run. Tap it to control them. The row is missing when the container has none of the four init systems.

### Console

<p align="center">
  <img src="resources/gallery/25-console.png" width="30%">
</p>

The terminal the container's init writes its boot and shutdown messages on, with a login prompt if the container runs one there. It opens with the last lines of this run, then shows what comes, and passes on what you type.

**Detach** and the back button leave it. The container keeps running, and a login you leave open there is still open the next time. When the container stops, its last lines stay on the page until you leave. [`console`](Linux-CLI.md#console) is the same thing on the command line.

### Managing services

<p align="center">
  <img src="resources/gallery/11-systemd-services.png" width="30%">
</p>

The services in the container, filterable and searchable. Systemd has the filters **Running**, **Enabled**, **Disabled**, **Running, not enabled**, **Static**, **Masked** and **All**; swipe to move between them. The other init systems have fewer. A search leaves only the filters that have a match.

The three dots of a service open its menu. It holds only what applies to that service.

- **Start** or **Stop**: starts or stops the service. A systemd template such as `getty@.service` has neither, it needs an instance to start.
- **Restart**: while it runs. OpenWrt also has it for stopped services, and **Reload** beside it.
- **Enable** or **Disable**: whether it starts with the container. Static systemd units have neither.
- **Run at boot** or **Don't run at boot**, runit only: removes or adds the service's `down` file.

Systemd's menu also has:

- **Mask**: stops the service from being started at all. A masked one has only **Unmask** and **Inspect unit**.
- **Inspect unit**: the unit's properties, `systemctl status` output and dependencies.
- **View logs**: the unit's journal. Pick how many lines. **Copy logs** puts them on the clipboard, or only the end of a very long log.
- **Edit override**: writes a drop-in for the unit, so you can change a service's settings from the phone without a text editor in the container. Restart the unit to apply it.

## Terminal

<p align="center">
  <img src="resources/gallery/12-terminal.png" width="30%">
  <img src="resources/gallery/22-terminal-settings.png" width="30%">
</p>

A shell in the container, in tabs.

- **Tabs**: labelled `user@hostname`. Opening the terminal, or **+** at the top for another session, asks which user to enter as, unless root is the only one.
- **Notification**: sessions run in a foreground service, so they survive leaving the screen, switching apps and the screen turning off. **End sessions** closes them all. **Keep awake** keeps the CPU running while the screen is off, and **Let sleep** turns that off again. On Android 13 and newer, the terminal and the [console](#console) need the notification permission and do not open without it.
- **Pinch**: zooms the text of that session.
- **Tap**: opens the keyboard. With **Open keyboard on tap** turned off, a tap only moves the cursor and a keyboard button opens and closes the keyboard.

**Settings**, **Terminal** holds the terminal's own settings:

- **Font family**: the font, including a custom one you import.
- **Font size**: the starting text size for new sessions.
- **Terminal dark mode**: dark colours for the terminal and the console only.
- **Confirm before closing**: asks before a tab closes.
- **Open keyboard on tap**: turn it off when you work in an editor.
- **Keyboard button on the left**: moves the keyboard button to the bottom left. Shows only while **Open keyboard on tap** is off.

## Settings

<p align="center">
  <img src="resources/gallery/13-settings.png" width="30%">
  <img src="resources/gallery/14-requirements-check.png" width="30%">
</p>

**Backend**

- **Reinstall backend**: writes the binaries and the boot module again. Your containers and their settings are kept.
- **Daemon mode**: on by default. The backend runs as a system daemon started at boot, outside the root shell, which gets past the seccomp filter Magisk and APatch put on root shells. Leave it on; changing it needs a reboot.
- **Add to system path**: puts `droidspaces` on the `PATH` of every root shell through the boot module, so you can type `droidspaces` instead of `/data/local/Droidspaces/bin/droidspaces`. Needs a reboot. Read the warning that opens under the toggle: on OverlayFS-based module systems it causes a boot loop.
- **Auto boot priority**: the order in which containers with **Run at boot** start, top to bottom. Drag to reorder. A gateway container goes above the containers that route through it.
- **Requirements**: lists the kernel options Droidspaces needs, with **Copy** for kernel builders, and **Check requirements** runs every probe against the running kernel.

**Appearance**

- **Language**: the app's language.
- **Follow system theme**, **Dark theme** and **AMOLED mode**: light or dark, and pure black for OLED screens. **Dark theme** shows only when **Follow system theme** is off.
- **System colors**: Android 12 and newer. With it off, you pick an **Accent color**.
- **Use system font**: the font set on your phone in place of the app's own. The terminal and logs keep theirs.
- **Terminal**: the terminal settings above.

**Updates**: **Check for app updates** looks for a new release on GitHub when the app opens, and shows it on Home. It is off until you turn it on.

**Debugging**: **Generate a bug report** collects logs and device information into one file to attach to an issue.

**Experimental**: **Use the 64-bit backend** appears only when the OS is 32-bit on a 64-bit kernel, and switches to the 64-bit backend and 64-bit rootfs images.

**About**: the **About Droidspaces** row shows the version. Tap it for the developer, links to the source and the Telegram channel, and the contributors.

## Where the data is

Everything the backend creates is under `/data/local/Droidspaces`: the binaries in `bin/`, each container's `container.config`, and its rootfs or image unless you chose another folder at install, in `Containers/<name>/`, and logs in `Logs/`. The app only reads and writes there; uninstalling the app does not touch it, and the daemon keeps running.

## If something goes wrong

- **Reinstall backend** in **Settings** is safe to try first. Your containers stay.
- **View logs** on a container's card shows the output of its last start or stop. The backend's full log for it is `/data/local/Droidspaces/Logs/<name>/log`, and the daemon's is `Logs/droidspacesd.log`.
- [Troubleshooting](Troubleshooting.md) goes from the error you see to the fix.

---

Previous: [Linux installation](Installation-Linux.md) | Next: [Kernel configuration](Kernel-Configuration.md)
