#!/system/bin/sh
# convert_rootfs.sh - Convert a container between privileged and unprivileged
# Copyright (c) 2026 ravindu644
#
# Usage: convert_rootfs.sh <up|down> <name> [config]
#
#   up     to unprivileged: every owner in the rootfs moves up into the id range of its user
#          namespace. <config> is the finished container.config for it.
#   down   to privileged: back to the host's own ids
#
# The order is the safety. The backend refuses a shifted rootfs without unprivileged=1 and an
# unshifted one with it, so on the way up the rootfs is shifted first and the key written last, and
# on the way down the key is cleared first. Whatever stops in between leaves a container that does
# not start, never one that runs a rootfs on the wrong side.
#
# The work is BusyBox's idshift, and it is safe to run again after an interruption: what is already
# moved is left alone. No fallback to another busybox: idshift only exists in ours.

. "$(dirname "$0")/operation.sh"

TO="$1"
NEW_CONFIG="$3"
use_container "$2"
case "$TO" in
    up)   kind="an unprivileged" BACK=down ;;
    down) kind="a privileged" BACK=up ;;
    *)    fail "Usage: convert_rootfs.sh <up|down> <name> [config]" ;;
esac
echo "Converting $NAME to $kind container..."
ROOTFS=$(rootfs_path)
[ -n "$ROOTFS" ] || fail "Could not read where the rootfs of $NAME is."
"$BB" --list | "$BB" grep -qx idshift ||
    fail "This backend cannot convert a rootfs. Update it in Settings, then try again."

[ "$TO" = down ] || not_empty "$NEW_CONFIG" || fail "The new configuration is missing. Nothing was changed."

# Asked before the stop, so a container that cannot be converted keeps running. Of the rootfs
# itself: use_sparse_image is the app's key, and an image started from the command line has none.
# Volatile mode would get past the folder, but only until it is turned off, so it does not count.
if [ "$TO" = up ] && [ -d "$ROOTFS" ]; then
    closed=$(closed_folder "$(dirname "$ROOTFS")")
    [ -z "$closed" ] || fail "Its root could not enter $closed once it is an ordinary user. Nothing was changed. Migrate it to a sparse image, then convert."
fi

stop_container

if is_image "$ROOTFS"; then
    wait_until_free "$ROOTFS"
elif [ -d "$ROOTFS" ]; then
    # idshift stays on one filesystem, but a bind mount from that same filesystem looks like part
    # of the tree to it
    wait_until_unmounted "$ROOTFS"
else
    fail "There is no rootfs at $ROOTFS."
fi

# From here on things change. The note stays until the last step is done, so a conversion that stops
# in between can be offered again, the same way (ContainerManager.pendingConversion).
MARKER="$DIR/.converting"
unfinished=""
[ ! -f "$MARKER" ] || unfinished=1
echo "$TO" > "$OUT" && put_in_place "$OUT" "$MARKER" ||
    fail "The container's folder cannot be written to. Nothing was changed."
trap 'fail "It was interrupted, and $NAME does not start like this. Open Container type and convert once more to finish it."' HUP INT TERM

if [ "$TO" = down ]; then
    echo "Updating container configuration first, so that a half converted rootfs can never start..."
    if ! set_config unprivileged 0; then
        # The rootfs an earlier run left half converted still is, so its note has to stay
        [ -z "$unfinished" ] ||
            fail "The container's configuration could not be saved, and $NAME does not start like this. Open Container type and convert once more to finish it."
        rm -f "$MARKER"
        fail "The container's configuration could not be saved. Nothing was changed."
    fi
fi

# shift_owners <up|down>: 2 when it could not even begin, 1 when it stopped somewhere on the way, or
# the image stayed mounted. idshift prints a line per file it could not change, then its totals.
shift_owners() {
    # Resolved, because idshift does not follow a link to the folder
    TREE=$("$BB" readlink -f "$ROOTFS")
    if is_image "$ROOTFS"; then
        mount_image "$ROOTFS" rw || return 2
        TREE="$MNT"
    fi
    if [ "$1" = up ]; then
        echo "[SHIFT] Moving every owner up by $IDMAP_BASE..."
        run "$BB" idshift $IDMAP_BASE "$TREE"
    else
        echo "[SHIFT] Moving every owner back down by $IDMAP_BASE..."
        run "$BB" idshift -r $IDMAP_BASE "$TREE"
    fi || return 1
    "$BB" sync
    # An image that stays mounted here cannot be started
    [ "$TREE" != "$MNT" ] || unmount
}

shift_owners $TO
shifted=$?
if [ $shifted -eq 2 ]; then
    unmount
    # No owner moved, so there is nothing to undo but the key. Not when an earlier run stopped in
    # between: its rootfs is still half converted, and the note has to stay.
    if [ -z "$unfinished" ] && { [ "$TO" = up ] || set_config unprivileged 1; }; then
        rm -f "$MARKER"
        fail "The image could not be mounted, so nothing was changed. $NAME starts as before, unless its image is damaged."
    fi
    fail "The image could not be mounted, and $NAME does not start like this. Open Container type and convert once more to finish it."
fi
if [ $shifted -ne 0 ]; then
    # A file that refuses (chattr +i, which a privileged guest can set) refuses every rerun the same
    # way, but the way back never has to move it: it is still on the side it started on. So undo
    # what moved, and the container is the one it was before.
    error "The conversion did not finish. Putting the container back as it was..."
    unmount
    # Once the rootfs is back on its first side, a failure is finished by converting that way
    if shift_owners $BACK && echo $BACK > "$MARKER" && { [ "$TO" = up ] || set_config unprivileged 1; }; then
        rm -f "$MARKER"
        fail "Some files could not be changed, see the log. $NAME is as it was and starts as before."
    fi
    fail "Some files could not be changed, and $NAME does not start like this. Open Container type and convert once more to finish it."
fi

no_way_back
if [ "$TO" = up ]; then
    echo "Updating container configuration..."
    # With what an unprivileged container cannot have turned off, in the same write
    put_in_place "$NEW_CONFIG" "$CONFIG" ||
        fail "The rootfs is converted, but the container's configuration could not be saved. Open Container type and convert once more to finish it."
fi
rm -f "$MARKER"
echo "Conversion completed successfully!"
