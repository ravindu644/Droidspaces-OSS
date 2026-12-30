<!--
title: Uninstallation
section: Reference
order: 4
desc: Remove Droidspaces from Android or Linux: containers, the backend and its data, the boot module, and the app.
keywords: uninstall, droidspaces, remove, android, delete, rootfs, cleanup, container, runtime, backend, data
-->

# Uninstallation

This page undoes the [Android installation](Installation-Android.md) or the [Linux installation](Installation-Linux.md): your containers, the backend and its data, the boot module or daemon unit, and the app or binary.

## Android

Uninstalling the app removes only the app. The backend and every container stay under `/data/local/Droidspaces`, the boot module stays in `/data/adb/modules/droidspaces`, and containers keep running. That is by design, so an app update or reinstall never touches your containers. To remove everything:

1. In the **Containers** tab, tap the three dots on a container's card and choose **Uninstall container**. A running one is stopped first. This deletes the container's rootfs and settings. Repeat for every container.
2. In a root shell, Termux with `su` or any other, delete the backend and its data:

   ```sh
   rm -rf /data/local/Droidspaces
   ```

3. Remove the "Droidspaces: Daemon & Init" module in your root manager, KernelSU, Magisk or APatch. It is the boot module that starts the daemon and containers at boot.
4. Uninstall the app.
5. Reboot.

If you added Droidspaces to your vendor image for native init integration, undo that as well, following [init/README.md](../init/README.md).

Rootfs tarballs the app downloaded are still in your Downloads folder.

## Linux

```bash
sudo droidspaces stop --all               # every running container
sudo systemctl disable --now droidspaces droidspaces-containers  # the units you installed
sudo rm -f /etc/systemd/system/droidspaces.service /etc/systemd/system/droidspaces-containers.service
sudo systemctl daemon-reload
sudo groupdel droidspaces                 # if you created it for the daemon
sudo rm -rf /var/lib/Droidspaces
sudo apt remove droidspaces               # if installed from the .deb
sudo rm -f /usr/local/bin/droidspaces     # if installed from the tarball
```

Rootfs directories and images you created yourself are wherever you put them.

---

Previous: [Networking from zero](Networking-From-Zero.md)
