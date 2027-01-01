#!/system/bin/sh
# sparsemgr.sh - Move a container's rootfs into a sparse ext4 image, or change the size of its image
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Usage: sparsemgr.sh <migrate|resize> <name> <size in GB>

. "$(dirname "$0")/operation.sh"

COMMAND="$1"
SIZE="$3"

use_container "$2"
case "$SIZE" in
    ''|*[!0-9]*) fail "The size has to be a number of GB." ;;
esac
[ "$SIZE" -ge 4 ] && [ "$SIZE" -le 512 ] || fail "The size has to be between 4 and 512 GB."

ROOTFS=$(rootfs_path)
[ -n "$ROOTFS" ] || fail "Could not read where the rootfs of $NAME is."

# The original goes once this has worked, so a file that could not be read has to count too
copy_rootfs() {
    set -o pipefail
    "$BB" tar -cf - -C "$ROOTFS" . | "$BB" tar -xf - -C "$MNT"
}

migrate() {
    [ "$(basename "$ROOTFS")" = rootfs ] || fail "The rootfs at $ROOTFS is not a rootfs folder, so it cannot be migrated."
    command -v mkfs.ext4 >/dev/null 2>&1 || command -v mke2fs >/dev/null 2>&1 ||
        fail "This phone has no tool to make an ext4 filesystem (mkfs.ext4 or mke2fs)."
    stop_container

    echo "Starting migration..."
    IMAGE="$(dirname "$ROOTFS")/rootfs.img"
    [ -d "$ROOTFS" ] || fail "There is no rootfs folder at $ROOTFS."
    [ -n "$(ls -A "$ROOTFS")" ] || fail "The rootfs folder at $ROOTFS is empty."
    [ ! -e "$IMAGE" ] && [ ! -L "$IMAGE" ] || fail "There is already an image at $IMAGE. Remove it by hand, then try again."
    wait_until_unmounted "$ROOTFS"

    echo "[SPARSE] Source: $ROOTFS"
    echo "[SPARSE] Image:  $IMAGE"
    printf '%s\n' migrate "$IMAGE" "$ROOTFS" > "$NOTE" || fail "The container's folder cannot be written to. Nothing was changed."
    make_image "$IMAGE" "$SIZE"
    echo "[SPARSE] Mounting the image..."
    mount_image "$IMAGE" rw,nodelalloc,noatime,nodiratime,init_itable=0 ||
        fail "The image could not be mounted. The original rootfs is untouched."
    echo "[SPARSE] Copying the rootfs (this may take a while)..."
    if ! try copy_rootfs; then
        said 'no space left' && fail "The copy could not be finished: no space left. The original rootfs is untouched."
        fail "The copy could not be finished. The original rootfs is untouched."
    fi
    echo "[SPARSE] Finalizing..."
    unmount || fail "The image could not be unmounted. The original rootfs is untouched."

    # The config first and the old rootfs last, so whatever stops this leaves a container that starts
    echo "Updating container configuration..."
    set_config use_sparse_image 1 sparse_image_size_gb "$SIZE" rootfs_path "$IMAGE" ||
        fail "The container's configuration could not be saved. The original rootfs is untouched."
    no_way_back
    echo "Removing the old rootfs folder..."
    delete_tree "$ROOTFS" || warn "Something is left at $ROOTFS. Remove it by hand."
    rm -f "$NOTE"
    echo "[SPARSE] Migration complete: $IMAGE (${SIZE}GB)"
}

resize() {
    [ "$(basename "$ROOTFS")" = rootfs.img ] || fail "The rootfs at $ROOTFS is not a sparse image, so it cannot be resized."
    for tool in e2fsck resize2fs; do
        command -v $tool >/dev/null 2>&1 || fail "This phone has no $tool, which a resize needs."
    done
    [ "$(fs_type "$ROOTFS")" != btrfs ] || fail "The image at $ROOTFS is btrfs, and only an ext4 image can be resized. Nothing was changed."
    stop_container

    echo "Starting resizing..."
    [ -f "$ROOTFS" ] || fail "There is no image at $ROOTFS."
    wait_until_free "$ROOTFS"
    echo "[SPARSE] Image: $ROOTFS"
    echo "[SPARSE] $(image_size) now, $("$BB" du -h "$ROOTFS" | "$BB" cut -f1) of it on the disk"

    echo "[SPARSE] Checking filesystem integrity..."
    check_image "$ROOTFS" || fail "The image is damaged and could not be repaired (e2fsck), so it was not resized. Restore it from a backup."

    # Cut off in here the filesystem would be lost
    no_way_back
    echo "[SPARSE] Resizing filesystem to ${SIZE}G..."
    # No minimum or truncate of our own. resize2fs works out the real minimum from the filesystem
    # and refuses below it before it touches anything (we never pass -f), and it extends or
    # truncates an image file itself. It may also answer with an error after a resize that worked.
    if ! quietly resize2fs "$ROOTFS" "${SIZE}G"; then
        if ! said 'is now.*blocks long'; then
            logged '[ERROR] '
            said 'smaller than minimum' &&
                fail "$SIZE GB is too small for the data in this image. Nothing was changed, pick a larger size."
            fail "The image could not be resized. If the container does not start any more, restore it from a backup."
        fi
        logged ''
    fi

    echo "[SPARSE] Verifying the resized filesystem..."
    mount_image "$ROOTFS" ro || fail "The resized image cannot be mounted and may be damaged. Restore it from a backup."
    unmount

    echo "Updating container configuration..."
    set_config sparse_image_size_gb "$SIZE" ||
        fail "The image has its new size, but the container's configuration could not be saved."
    echo "[SPARSE] Resize complete: $(image_size)"
}

# The size it has for the container, which is more than it takes on the disk
image_size() { echo "$("$BB" stat -c %s "$ROOTFS" | "$BB" awk '{ print int($1 / 1073741824 + 0.5) }')G"; }

case "$COMMAND" in
    migrate) migrate ;;
    resize)  resize ;;
    *)       fail "Usage: sparsemgr.sh <migrate|resize> <name> <size in GB>" ;;
esac
