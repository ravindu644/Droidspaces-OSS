#!/system/bin/sh
# uninstall_container.sh - Delete a container
# Copyright (c) 2026 ravindu644
#
# Usage: uninstall_container.sh <name> [rootfs]
#
# [rootfs] is where the app last saw it, for a container whose config is gone.

. "$(dirname "$0")/operation.sh"

use_container "$1"
echo "Uninstalling $NAME"
[ -d "$DIR" ] || fail "There is no container folder at $DIR."
ROOTFS=$(rootfs_path)
[ -n "$ROOTFS" ] || ROOTFS="$2"

stop_container
wait_until_unmounted "$DIR"
case "$ROOTFS" in
    */rootfs) [ -L "$ROOTFS" ] || wait_until_unmounted "$ROOTFS" ;;
esac
no_way_back

# A partition is nobody's to delete, whatever its name: rm would take its node or its by-name link
if [ -b "$ROOTFS" ]; then
    warn "The rootfs is the partition $ROOTFS, so it stays as it is. Only the container is removed."
    ROOTFS=""
fi

# The path comes out of a config file, so what is deleted here is not fully under our control. Only
# ever an entry with one of the two names the installer creates: someone's own image that a config
# points at stays, and "/" or "/data" can never match.
case "$ROOTFS" in
    ''|"$DIR"/*) ;;
    # As in a folder that was copied by hand
    "$CONTAINERS"/*) warn "The rootfs at $ROOTFS is in the folder of another container, so it stays." ;;
    */rootfs|*/rootfs.img)
        echo "Deleting the rootfs at $ROOTFS..."
        if delete_tree "$ROOTFS"; then
            # Plain rmdir, so a folder shared with anything else stays
            rmdir "$(dirname "$ROOTFS")" 2>/dev/null
        else
            # Its card may just be out. Refusing would leave a container nobody can remove.
            warn "Could not delete $ROOTFS. If its storage is disconnected, delete it by hand once it is back."
        fi ;;
    *)
        warn "The rootfs at $ROOTFS was not created by Droidspaces, so it stays. Remove it by hand if you no longer need it." ;;
esac

echo "Deleting $DIR..."
# The rootfs first: cut off in the middle, the config still lists the container to delete it again
delete_tree "$DIR/rootfs" && delete_tree "$DIR" || fail "The container's folder could not be deleted: $DIR"
echo "Uninstalled."
