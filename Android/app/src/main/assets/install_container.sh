#!/system/bin/sh
# install_container.sh - Install a container from a rootfs archive
# Copyright (c) 2026 ravindu644
#
# Usage: install_container.sh <name> <archive> <config> [env]
#
# <config> is the finished container.config, and where the rootfs goes, whether it is a sparse
# image and whether the container is unprivileged all come from it. It is put in place last, so a
# container that is there at all is a whole one.

. "$(dirname "$0")/operation.sh"

ARCHIVE="$2"
NEW_CONFIG="$3"
NEW_ENV="$4"

echo "Starting container installation..."
use_container "$1"
ROOTFS=$(config_value rootfs_path "$NEW_CONFIG")
PARENT=$(dirname "$ROOTFS")
UNPRIVILEGED=$(config_value unprivileged "$NEW_CONFIG")
SPARSE=$(config_value use_sparse_image "$NEW_CONFIG")
case "$ROOTFS" in
    /*/rootfs|/*/rootfs.img) ;;
    *) fail "The new container's configuration has no place for its rootfs." ;;
esac
echo "Container: $NAME"
echo "Hostname: $(config_value hostname "$NEW_CONFIG")"

jail() { sh "$HERE/rootfs_jail.sh" "$@"; }

# tar is jailed in the new rootfs: the archive is anyone's, and none of its links may lead a file
# out of the tree. An exported archive carries its host config, and maybe its .env, as the first
# members. Those are for the wizard, and here they would leave the old host's settings and secrets
# in the guest's root. Owners are taken as the numbers in the archive: a name would be looked up in
# a passwd the same archive is still writing.
#
# tar decompresses itself: it fails on a corrupt or cut stream, and a decompressor ahead of it in
# the pipe would fail alone, with only tar's status coming back.
unpack() {
    case "$(echo "$ARCHIVE" | "$BB" tr 'A-Z' 'a-z')" in
        *.xz) z=J ;;
        *)    z=z ;;
    esac
    "$BB" cat "$ARCHIVE" | jail "$TREE" tar "-x${z}pf" - --numeric-owner \
        --exclude=container.config --exclude=./container.config --exclude=container.env --exclude=./container.env
}

# Handed in as text: the jail is the rootfs, and the script is not in it
post_extract_fixes() {
    jail "$TREE" ash -c "$("$BB" cat "$HERE/post_extract_fixes.sh")" \
        fixes / "$("$BB" cat /proc/sys/kernel/random/uuid)" "$(getprop persist.sys.timezone)"
}

fill() {
    echo "Extracting the archive to $TREE..."
    if ! try unpack; then
        said 'no space left' && fail "The archive could not be unpacked: no space left. Nothing was installed."
        fail "The archive could not be unpacked. Nothing was installed."
    fi
    echo "Archive extracted successfully"

    # What the archive says it is, for the icon. In the jail too: os-release is a link in most.
    # Without backslashes, because the echo of mksh would make lines of its own out of \n.
    os=$(jail "$TREE" cat /etc/os-release 2>/dev/null | "$BB" sed -n 's/^PRETTY_NAME=//p' | "$BB" tail -n 1 | "$BB" tr -d "\"'\\\\")
    [ -z "$os" ] || echo "[DISTRO] $os"

    echo "Applying post-extraction fixes..."
    if ! run post_extract_fixes; then
        warn "Post-extraction fixes failed, but continuing installation"
        rm -rf "$TREE"/.ds-jail-*
    fi

    # An unprivileged container needs every owner moved up into its id range. After the fixes,
    # which run as this phone's root: what they create has to move with the rest.
    #
    # A privileged one runs it the other way, which finds nothing to move in an ordinary archive
    # and brings one exported from an unprivileged container back down. Whether an archive is
    # shifted is not something its config can be trusted to say, so the tree is asked.
    if [ "$UNPRIVILEGED" = 1 ]; then
        echo "[SHIFT] Moving every owner up by $IDMAP_BASE for an unprivileged container..."
        run "$BB" idshift $IDMAP_BASE "$TREE" || fail "The owners in the rootfs could not be changed for an unprivileged container."
    elif ! try "$BB" idshift -r $IDMAP_BASE "$TREE"; then
        warn "Owners were not checked. Update the backend if this container does not start."
    elif ! said '^0 moved'; then
        echo "[SHIFT] This archive came from an unprivileged container. Its owners were moved back down:"
        logged '[SHIFT] '
    fi
}

[ ! -e "$CONFIG" ] || fail "There is already a container named $NAME."
# Without its config that folder may still hold a rootfs, and a failure here deletes all of it
[ ! -d "$DIR" ] || rmdir "$DIR" 2>/dev/null || fail "There is already something at $DIR. Pick another name."
# The wizard refused an unusable destination already, but that can be out of date by now
check_storage "$PARENT" "$UNPRIVILEGED"
case "$SUPPORT/$SPARSE" in
    full/*|image/1) ;;
    *) fail "$WHY" ;;
esac
echo "Destination $PARENT is $FS"
FREE=$(free_space "$PARENT")
if [ -z "$FREE" ]; then
    # Unknown is not too little: refusing here would make the app useless on a phone where both fail
    warn "Unable to determine free space. Proceeding anyway..."
else
    echo "$PARENT has ${FREE}GB free space"
    [ "$FREE" -ge $MIN_FREE_GB ] || fail "Not enough space at $PARENT: at least ${MIN_FREE_GB}GB free is required."
fi
# Never over something that is there: an image would be formatted, and a failure would delete it
[ ! -e "$ROOTFS" ] && [ ! -L "$ROOTFS" ] || fail "There is already something at $ROOTFS. Pick another name or another place."

echo "Creating container directory: $DIR"
mkdir -p "$DIR" && printf '%s\n' install "$ROOTFS" > "$NOTE" || fail "The container's folder could not be created at $DIR."
[ -d "$PARENT" ] || echo "Creating storage directory: $PARENT"
try mkdir -p "$PARENT" || fail "The storage folder could not be created at $PARENT."

echo "Archive: $ARCHIVE"
echo "Inspecting the archive to verify it is a Linux rootfs..."
# It is started as root later, so an archive that could not be checked is never installed
if ! BUSYBOX_PATH="$BB" sh "$HERE/validate_rootfs.sh" "$ARCHIVE" > "$OUT" 2>&1; then
    why=$("$BB" sed '/^[[:space:]]*$/d' "$OUT" | "$BB" head -n 1)
    fail "${why:-The archive could not be checked.}"
fi

if [ "$SPARSE" = 1 ]; then
    make_image "$ROOTFS" "$(config_value sparse_image_size_gb "$NEW_CONFIG")"
    echo "[SPARSE] Mounting the image..."
    mount_image "$ROOTFS" rw,nodelalloc,noatime,nodiratime,init_itable=0 ||
        fail "The image could not be mounted. Your kernel might not support loop mounts here."
    TREE="$MNT"
    fill
    echo "[SPARSE] Unmounting the image..."
    unmount || fail "The image could not be unmounted."
else
    try mkdir -p "$ROOTFS" || fail "The rootfs folder could not be created at $ROOTFS."
    TREE="$ROOTFS"
    fill
fi

if [ -n "$NEW_ENV" ]; then
    echo "Writing environment variables (.env)..."
    put_in_place "$NEW_ENV" "$DIR/.env" || warn "The environment variables could not be saved."
fi

echo "Verifying installation..."
not_empty "$ROOTFS" || fail "The rootfs is missing after it was unpacked."

no_way_back
echo "Writing container configuration..."
put_in_place "$NEW_CONFIG" "$CONFIG" || fail "The container's configuration could not be saved."
rm -f "$NOTE"
echo "Container installed successfully!"
