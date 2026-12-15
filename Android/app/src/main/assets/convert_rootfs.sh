#!/system/bin/sh
# convert_rootfs.sh - Move a container's rootfs into a user namespace's id range, or back
# Copyright (c) 2026 ravindu644
#
# Usage: convert_rootfs.sh <up|down|check> <base> <rootfs>
#
#   up     every owner moves up by <base>, for an unprivileged container
#   down   back to the host's own ids, for a normal one
#   check  only says whether a conversion could start, and changes nothing
#
# <rootfs> is a rootfs directory or a sparse image. An image is mounted beside
# itself for the conversion and unmounted after.
#
# The work is BusyBox's idshift, and it is safe to run again after an
# interruption: what is already moved is left alone. This script never touches
# container.config. The caller writes unprivileged=1 after "up" and clears it
# before "down", so a conversion that stops halfway is a rootfs the runtime
# refuses to start, in either direction.

set -e

# No fallback to another busybox: idshift only exists in ours.
BUSYBOX="/data/local/Droidspaces/bin/busybox"

log()   { echo "[SHIFT] $1"; }
error() { echo "[ERROR] $1"; }

TEMP_MOUNT=""
MOUNTED=""

# The fallback mount (toybox's) leaves its loop device bound after the
# unmount, without autoclear, and the next conversion then finds the image
# "in use". None was attached when this run began, the check below makes
# sure, so once this run has tried to mount the image any left is its own,
# a fallback that attached its loop and then failed included.
detach_loops() {
    [ -n "$MOUNTED" ] || return 0
    for backing in /sys/block/loop*/loop/backing_file; do
        [ -r "$backing" ] && [ "$(cat "$backing")" = "$IMG" ] || continue
        dev="/dev/block/$(basename "$(dirname "$(dirname "$backing")")")"
        "$BUSYBOX" losetup -d "$dev" 2>/dev/null || losetup -d "$dev" 2>/dev/null \
            || error "Could not detach $dev from $IMG"
    done
}

cleanup() {
    [ -n "$TEMP_MOUNT" ] || return 0
    if "$BUSYBOX" mountpoint -q "$TEMP_MOUNT" 2>/dev/null; then
        "$BUSYBOX" umount "$TEMP_MOUNT" 2>/dev/null \
            || "$BUSYBOX" umount -l "$TEMP_MOUNT" 2>/dev/null || true
    fi
    detach_loops
    rmdir "$TEMP_MOUNT" 2>/dev/null || true
}

trap cleanup EXIT
trap 'error "Interrupted. Run the conversion again to finish it."; exit 1' INT TERM

usage() {
    error "Usage: convert_rootfs.sh <up|down|check> <base> <rootfs>"
    exit 1
}

[ $# -eq 3 ] || usage
case "$1" in
    up|check) REVERSE="" ;;
    down)     REVERSE="-r" ;;
    *)        usage ;;
esac
MODE="$1"
BASE="$2"
case "$BASE" in
    ''|*[!0-9]*) usage ;;
esac
ROOTFS="${3%/}"
[ -n "$ROOTFS" ] || usage

if [ ! -x "$BUSYBOX" ] || ! "$BUSYBOX" --list 2>/dev/null | "$BUSYBOX" grep -qx idshift; then
    error "This BusyBox has no idshift. Update the Droidspaces backend and try again."
    exit 1
fi

if [ -d "$ROOTFS" ]; then
    ROOTFS=$("$BUSYBOX" readlink -f "$ROOTFS")
    # idshift stays on one filesystem, but a bind mount from that same
    # filesystem looks like part of the tree to it. /proc/mounts spells the
    # kernel's own path, with a space written as \040.
    MNT=$(printf '%s' "$ROOTFS" | "$BUSYBOX" sed 's/ /\\040/g')
    if "$BUSYBOX" grep -qF -e " $MNT " -e " $MNT/" /proc/mounts; then
        error "Something is mounted at or under $ROOTFS. Stop the container first."
        exit 1
    fi
    [ "$MODE" = check ] && exit 0
    TARGET="$ROOTFS"
elif [ -f "$ROOTFS" ]; then
    IMG=$("$BUSYBOX" readlink -f "$ROOTFS")
    # A run that was killed outright never reached its trap and left the image
    # mounted. The caller has stopped the container, so a mount point of this
    # name beside the image can only be ours.
    for stale in "$(dirname "$IMG")"/_convert_mnt_*; do
        [ -d "$stale" ] || continue
        "$BUSYBOX" umount "$stale" 2>/dev/null || true
        rmdir "$stale" 2>/dev/null || true
    done
    # A second mount of an image that is already attached corrupts it. An
    # export, a migration or an install that fell back to toybox's mount left
    # its loop device bound, though, with nothing on it. Detaching tells the
    # two apart: the kernel lets go of an idle one at once, and one that is in
    # use stays until its last user is gone.
    for backing in /sys/block/loop*/loop/backing_file; do
        [ -r "$backing" ] && [ "$(cat "$backing")" = "$IMG" ] || continue
        dev="/dev/block/$(basename "$(dirname "$(dirname "$backing")")")"
        "$BUSYBOX" losetup -d "$dev" 2>/dev/null || losetup -d "$dev" 2>/dev/null || true
        if [ "$(cat "$backing" 2>/dev/null)" = "$IMG" ]; then
            error "$IMG is in use. Stop the container first."
            exit 1
        fi
    done

    [ "$MODE" = check ] && exit 0

    TEMP_MOUNT="$(dirname "$IMG")/_convert_mnt_$$"
    mkdir -p "$TEMP_MOUNT" || { error "Failed to create a mount point beside the image."; exit 1; }

    # Same label and same order as the export: BusyBox attaches the loop device,
    # because toybox's losetup refuses a backing path over 63 characters. nosuid,
    # nodev because it is a guest's tree, and while it is mounted here the host's
    # users could run a setuid file in it.
    chcon u:object_r:vold_data_file:s0 "$IMG" 2>/dev/null || true
    MOUNTED=1
    if ! "$BUSYBOX" mount -t ext4 -o loop,nosuid,nodev "$IMG" "$TEMP_MOUNT" 2>/dev/null \
       && ! mount -t ext4 -o loop,nosuid,nodev "$IMG" "$TEMP_MOUNT" 2>/dev/null; then
        error "Failed to mount $IMG"
        exit 1
    fi
    TARGET="$TEMP_MOUNT"
else
    error "No rootfs at $ROOTFS"
    exit 1
fi

if [ -n "$REVERSE" ]; then
    log "Moving every owner back down by $BASE..."
else
    log "Moving every owner up by $BASE..."
fi

# idshift prints one line per file it could not change, then its totals.
if ! "$BUSYBOX" idshift $REVERSE "$BASE" "$TARGET"; then
    error "The conversion did not finish. It is safe to run it again."
    exit 1
fi

"$BUSYBOX" sync

if [ -n "$TEMP_MOUNT" ]; then
    # Not left to the trap: an image that stays mounted here cannot be started.
    if ! "$BUSYBOX" umount "$TEMP_MOUNT"; then
        error "Converted, but the image could not be unmounted from $TEMP_MOUNT"
        exit 1
    fi
    detach_loops
fi

log "Done."
