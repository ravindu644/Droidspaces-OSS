#!/system/bin/sh
# rootfs_jail.sh - Run our own BusyBox inside a rootfs that nobody vouches for yet
# Copyright (c) 2026 ravindu644
#
# Usage: rootfs_jail.sh <rootfs> <applet> [args...]
#
# Runs "busybox <applet> [args...]" with <rootfs> as its root, stdin passed
# through: the tarball for tar, nothing for the post-extract fixes.
#
# An archive is anyone's, and it is unpacked and fixed up by this device's
# root. So nothing from it ever runs: the only program in here is our static
# BusyBox, copied in under a name the archive cannot guess. And none of its
# paths can lead out: chrooted, every path resolves inside the tree, its
# absolute symlinks included. That runs in a mount namespace of its own, where
# the tree is bound nodev and nosuid, so a device node from the archive cannot
# be opened even by us, and in a pid namespace of its own, where nothing can
# reach a process of this device. The app is only offered on kernels with both
# namespaces, and if either cannot be made this fails: there is no unjailed
# fallback.

set -e

BB="${BUSYBOX_PATH:-/data/local/Droidspaces/bin/busybox}"

if [ $# -lt 2 ] || [ ! -d "$1" ]; then
    echo "[JAIL-ERROR] Usage: rootfs_jail.sh <rootfs> <applet> [args...]" >&2
    exit 1
fi
ROOTFS=$("$BB" readlink -f "$1")
shift
if [ "$ROOTFS" = / ]; then
    echo "[JAIL-ERROR] Refusing / as a rootfs" >&2
    exit 1
fi

# Top level of the tree, which is ours: only a name inside it is the archive's,
# and rm takes a planted link away rather than following it.
JAIL=".ds-jail-$("$BB" cat /proc/sys/kernel/random/uuid)"
"$BB" rm -rf "$ROOTFS/$JAIL"
"$BB" mkdir -m 700 "$ROOTFS/$JAIL"
trap '"$BB" rm -rf "$ROOTFS/$JAIL"' EXIT
"$BB" cp "$BB" "$ROOTFS/$JAIL/busybox"

# Not exec: the trap above still has to clean up.
# PATH is the jail's own directory, where the only file is not named like any
# command: an empty PATH would mean the current directory, the rootfs's /.
# The remount names the tree twice: given one path, BusyBox looks it up in
# /proc/mounts and gives up at the first line over ~500 bytes (#438).
PATH="/$JAIL" BUSYBOX_PATH="/$JAIL/busybox" "$BB" unshare -m -p -f -- "$BB" ash -c '
    bb=$1 root=$2 inside=$3
    shift 3
    "$bb" mount --bind "$root" "$root" &&
    "$bb" mount -o remount,bind,nodev,nosuid "$root" "$root" &&
    exec "$bb" chroot "$root" "$inside" "$@"
' jail "$BB" "$ROOTFS" "/$JAIL/busybox" "$@"
