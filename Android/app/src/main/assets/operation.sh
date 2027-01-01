#!/system/bin/sh
# operation.sh - What the scripts behind install, export, migrate, resize, convert and uninstall share
# Copyright (c) 2026 ravindu644
#
# Sourced by them, never run. What each of them promises the app:
#
#  - One command does the whole job, the stop included, and the exit code says how it went.
#  - When it fails, its last line is "[FAILED]" and one reason in plain words. The app shows that
#    in its red box and leaves it out of the log.
#  - A line of ours that is an error or a warning starts with [ERROR] or [WARN]. What a tool prints
#    is neither until the tool fails, whatever words are in it.
#  - It cleans up behind itself after a failure and after a signal. SIGKILL is the one it cannot
#    see coming, so it notes what is unfinished, and tidy() takes that away on the next run.
#
# /system/bin/sh is mksh, with toybox behind it. Our own BusyBox does the work wherever it can,
# because it is the same on every phone. It cannot run these scripts: its shell has no arithmetic.

DS_PATH="/data/local/Droidspaces"
CONTAINERS="$DS_PATH/Containers"
DS="$DS_PATH/bin/droidspaces"
BB="$DS_PATH/bin/busybox"
HERE=$(dirname "$0")
# Where an unprivileged container's ids start on the host: the backend's DS_IDMAP_BASE
IDMAP_BASE=1024000000
# An image needs this much around it, and so does any rootfs worth starting
MIN_FREE_GB=4

# What the last tool printed
OUT="$0.$$.out"

# For an app that Android killed meanwhile: it asks whether this process still runs
echo "[PID] $$"

warn()  { echo "[WARN] $1"; }
error() { echo "[ERROR] $1"; }

REASON=""
fail() { REASON="$1"; exit 1; }

ended() {
    code=$?
    trap '' HUP INT TERM
    # Whatever a signal left running would go on writing into what is cleaned up next. The app
    # starts us as the leader of a session of our own, so all of them carry our pid in it.
    for pid in $("$BB" pgrep -s $$); do
        [ "$pid" = $$ ] || kill -9 "$pid" 2>/dev/null
    done
    tidy
    rm -f "$OUT" "$OUT.new"
    trap - EXIT
    [ -z "$REASON" ] || echo "[FAILED] $REASON"
    exit $code
}

# From here on there is no way back, only to the end: a signal would leave more undone than it saves
no_way_back() { trap '' HUP INT TERM; }

trap ended EXIT
trap 'fail "It was interrupted before it was done."' HUP INT TERM

# quietly CMD [ARG...]: runs it and logs nothing, for a tool whose exit code alone does not say that
# it failed. The caller looks at the code and at $OUT, and then calls logged.
# In the background, because a shell acts on no signal while it waits for a command in front of it.
quietly() {
    "$@" > "$OUT" 2>&1 &
    wait $!
}

# try CMD [ARG...]: runs it, and logs what it printed only if it fails, as errors.
try() {
    quietly "$@" && return 0
    code=$?
    logged '[ERROR] '
    return $code
}

# run CMD [ARG...]: the same, and what it printed is logged when it works too.
run() {
    try "$@" || return $?
    logged ''
}

# What is in $OUT without its empty lines, each with $1 before it. mke2fs counts on one line,
# writing every number over the one before it with backspaces: only the last one is worth a log.
logged() {
    "$BB" tr '\r' '\n' < "$OUT" | "$BB" sed -e 's/[0-9]*\/[0-9]*\x08\x08*//g' \
        -e 's/   *done *$/ done/' -e '/^[[:space:]]*$/d' -e "s/^/$1/"
}

said() { "$BB" grep -qi "$1" "$OUT" 2>/dev/null; }

# Every script starts with this. The name becomes part of paths that are deleted, so it has to be
# exactly one folder.
use_container() {
    NAME="$1"
    [ -x "$BB" ] || fail "Droidspaces' BusyBox is missing. Reinstall the backend in Settings."
    folder=$(printf %s "$NAME" | "$BB" tr ' ' '-')
    case "$folder" in
        ''|.|..|*/*) fail "'$NAME' is not a container name." ;;
    esac
    # Two at once would each clean up what the other is working on, and a migration then ends with
    # neither the image nor the folder. The app runs one at a time, but a script outlives it, and
    # after its data was cleared it does not know of that one.
    for pid in $("$BB" pgrep -f "^sh [^ ]*/files/scripts/"); do
        # "sh", the script and what the script was given. Only the name in there counts, because a
        # size or a verb can be the name of another container. These two take a verb before it.
        busy=$("$BB" cat "/proc/$pid/cmdline" 2>/dev/null | "$BB" tr '\0' '\n' | "$BB" awk '
            NR == 2 { at = /\/(sparsemgr|convert_rootfs)\.sh$/ ? 4 : 3 }
            NR == at
        ')
        [ "$pid" = $$ ] || [ "$busy" != "$NAME" ] ||
            fail "Another job on $NAME is still running. Try again once it is done."
    done
    DIR="$CONTAINERS/$folder"
    CONFIG="$DIR/container.config"
    # Where an image is mounted while a script works on it. Always the same place, so a mount that
    # a killed run left behind is found again.
    MNT="$DIR/.mount"
    # What a run is in the middle of: its kind on the first line, then one or two paths
    NOTE="$DIR/.unfinished"
    tidy
}

# Takes away what a run that did not finish left behind. The note is only a note: the config says
# what the container is made of, and nothing that belongs to it is ever deleted.
tidy() {
    [ -d "$DIR" ] || return 0
    unmount
    rm -rf "${DIR:?}/.export-config" "$CONFIG.new" "$DIR/.env.new"
    [ -f "$NOTE" ] || return 0
    echo "Cleaning up what was not finished..."
    # Not with read: some shells hang in it when a signal brought them here
    kind=$("$BB" sed -n 1p "$NOTE")
    for line in 2 3; do
        path=$("$BB" sed -n ${line}p "$NOTE")
        [ -n "$path" ] || continue
        case "$kind" in
            install) [ -f "$CONFIG" ] || delete_new "$path" ;;
            # Both the folder and the image are noted. The one the config names stays.
            migrate)
                case "$(basename "$(rootfs_path)")/$(basename "$path")" in
                    rootfs/rootfs.img|rootfs.img/rootfs) delete_tree "$path" ;;
                esac ;;
            export)  rm -f "$path" ;;
        esac
    done
    rm -f "$NOTE"
    [ -f "$CONFIG" ] || [ "$kind" != install ] || rm -rf "${DIR:?}"
}

# A new rootfs, and the folder that was made for it outside ours. Plain rmdir, so a folder with
# anything else in it stays.
delete_new() {
    delete_tree "$1"
    rmdir "$(dirname "$1")" 2>/dev/null
}

# As the backend and the app read it: the last line counts, and white space around either part does
# not, a CR included.
config_value() { "$BB" sed -n "s/[[:space:]]*\$//; s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "${2:-$CONFIG}" 2>/dev/null | "$BB" tail -n 1; }

# The config is the only record of where a rootfs is: one in a custom place cannot be told from
# the container's name.
rootfs_path() { config_value rootfs_path; }

# put_in_place FILE TARGET: a power cut leaves the old file or the new one, never an empty one. A
# plain cp truncates in place, and on f2fs nobarrier mounts the data can sit in the page cache for
# seconds (#364).
put_in_place() {
    "$BB" cp "$1" "$2.new" && "$BB" chmod 644 "$2.new" && "$BB" sync &&
        "$BB" mv -f "$2.new" "$2" && "$BB" sync && return 0
    rm -f "$2.new"
    return 1
}

# set_config KEY VALUE [KEY VALUE...]: changes these lines of container.config and no other.
set_config() {
    "$BB" cp "$CONFIG" "$OUT" || return 1
    while [ $# -gt 1 ]; do
        # Through the environment, because awk -v would read a backslash in a path as an escape
        # and through cat, because awk does not notice a full disk
        (set -o pipefail; KEY="$1" VALUE="$2" "$BB" awk '
            BEGIN { line = ENVIRON["KEY"] "=" ENVIRON["VALUE"] }
            index($0, ENVIRON["KEY"] "=") == 1 { if (!done) print line; done = 1; next }
            { print }
            END { if (!done) print line }
        ' "$OUT" | "$BB" cat > "$OUT.new") && "$BB" mv -f "$OUT.new" "$OUT" || return 1
        shift 2
    done
    put_in_place "$OUT" "$CONFIG"
}

# Stops the container, or ends the script. No answer about it is not "stopped", and what follows
# moves, archives or deletes its rootfs: the stop is tried then, and fails if there is nothing to
# stop. NONE is the answer for a stopped one.
stop_container() {
    answer=$("$BB" timeout -s KILL 15 "$DS" --name="$NAME" pid 2>/dev/null)
    # 126 and 127 are a backend that did not even run, and from 128 up it was killed
    if [ $? -lt 126 ]; then
        case "$answer" in
            NONE) return 0 ;;
            # Without the daemon the backend only complains about a name it has no config for. With
            # a config, saying nothing is an error, and an error is no answer
            '') [ -e "$CONFIG" ] || return 0 ;;
        esac
    fi
    echo "Stopping the container..."
    # Its output is the backend's, not this job's, so only a failure shows it
    try "$BB" timeout -s KILL 300 "$DS" --name="$NAME" stop ||
        fail "The container could not be stopped. Nothing was changed."
    # The app writes "stopped" next to the name from here on
    echo "[STOPPED]"
    # stop returns when init has exited, and the monitor unmounts the rootfs after that
    sleep 1
}

# The topmost folder on the way to $1 that the root of an unprivileged container cannot enter, or
# nothing. That uid owns nothing outside its rootfs, so what "others" may do is the answer. The
# backend refuses to start a container past one (mapped_root_can_reach).
# shortcut: mode bits only, so a folder opened to that uid with an ACL still counts as closed. Ask as
# the uid, like the backend, if anyone sets one up.
closed_folder() {
    step=$("$BB" readlink -f "$1")
    [ -n "$step" ] || step="$1"
    closed=""
    while :; do
        if [ -e "$step" ]; then
            case "$("$BB" stat -c %a "$step")" in
                *[1357]) ;;
                *) closed="$step" ;;
            esac
        fi
        case "$step" in
            /|.) break ;;
        esac
        step=$(dirname "$step")
    done
    echo "$closed"
}

# The nearest folder on the way to $1 that is there already
existing() {
    at="$1"
    while [ ! -d "$at" ]; do at=$(dirname "$at"); done
    (cd "$at" && pwd -P)
}

# "<type> <options>" of the filesystem $1 is on: the longest mount point that is a prefix of it, and
# the last one mounted there. The kernel writes a space in a path as \040.
filesystem() {
    AT="$1" "$BB" awk '
        BEGIN { at = ENVIRON["AT"]; if (at != "/") at = at "/" }
        {
            dir = $2
            gsub(/\\040/, " ", dir); gsub(/\\011/, "\t", dir); gsub(/\\134/, "\\", dir)
            if (dir != "/") dir = dir "/"
            if (index(at, dir) == 1 && length(dir) >= best) { best = length(dir); found = $3 " " $4 }
        }
        END { print found }
    ' /proc/mounts
}

# not_empty FILE: whether it is there and holds something. Not [ -s ]: the sh of a 32-bit Android
# keeps a size in 32 bits, and takes an image of 4 or 8 GB, or an archive of 3, for an empty file.
not_empty() { "$BB" test -s "$1"; }

# The free space in GB where the folder $1 is, or nothing when that cannot be told
free_space() {
    at=$(existing "$1")
    # In awk, because the shell's numbers are too small for bytes
    free=$("$BB" stat -f -c '%a %S' "$at" 2>/dev/null | "$BB" awk 'NF == 2 { print int($1 * $2 / 1073741824) }')
    [ -n "$free" ] || free=$("$BB" df -k "$at" 2>/dev/null | "$BB" tail -n 1 | "$BB" awk '$4 > 0 { print int($4 / 1048576) }')
    echo "$free"
}

# What the folder $1 can hold, for an unprivileged container if $2 is 1. The wizard shows the answer,
# and the installer asks again before it writes anything. It is in
#   SUPPORT  full, image when only a sparse image works there, or none
#   WHY      what is wrong with it, for the user, unless it is full
#   FS       its filesystem
check_storage() {
    SUPPORT=none WHY=""
    at=$(existing "$1")
    mount=$(filesystem "$at")
    FS="${mount%% *}" options=",${mount#* },"
    # What it is goes before how it is mounted: sysfs is mostly read-only, and to say so would only
    # invite someone to remount it
    case "$FS" in
        '') FS=unknown WHY="Could not read the mount table for this path."; return ;;
        # The one people really end up on: root's /storage is an empty tmpfs that looks like a volume
        tmpfs) WHY="This is an in-memory tmpfs, not a real volume, and anything written here is lost on reboot."; return ;;
        ramfs|rootfs|devtmpfs|devpts|proc|sysfs|debugfs|tracefs|configfs|securityfs|selinuxfs|pstore|\
        cgroup|cgroup2|bpf|binder|binfmt_misc|functionfs|fusectl|mqueue|hugetlbfs)
            WHY="'$FS' is a kernel interface, not storage. Pick a real volume."; return ;;
    esac
    case "$options" in
        *,ro,*) WHY="This volume is mounted read-only."; return ;;
    esac
    # Its limit on a file leaves less than any useful image needs
    case "$FS" in
        vfat|msdos|fat|fat32|fuseblk.vfat)
            WHY="FAT32 cannot store a file larger than 4GB. Reformat the volume as ext4 or exFAT to use it."; return ;;
    esac
    SUPPORT=image
    # The ones with Linux owners and modes
    case "$FS" in
        ext2|ext3|ext4|f2fs|btrfs|xfs) ;;
        *) WHY="'$FS' does not support Linux ownership and permissions, so a rootfs directory cannot live here. A sparse image works, because it carries its own ext4 inside one file."; return ;;
    esac
    # Binaries run straight off this mount. An image is mounted separately. nodev does not matter: the
    # backend mounts a /dev of its own, and Android's /data is nodev itself.
    case "$options" in
        *,noexec,*) WHY="This volume is mounted noexec, so binaries in a rootfs directory cannot run from it. A sparse image works, because it is mounted separately."; return ;;
    esac
    if [ "$2" = 1 ]; then
        closed=$(closed_folder "$at")
        [ -z "$closed" ] || { WHY="The root of an unprivileged container is an ordinary user on this device and cannot enter $closed, so a rootfs directory cannot live here. A sparse image works, because it is mounted elsewhere."; return; }
    fi
    SUPPORT=full
}

# Whether something is mounted at $1 or in it. /proc/mounts spells the path of the kernel, with a
# space written as \040.
mounted_in() {
    real=$("$BB" readlink -f "$1" | "$BB" sed 's/ /\\040/g')
    [ -n "$real" ] && "$BB" grep -qF -e " $real " -e " $real/" /proc/mounts
}

# Ends the script if something stays mounted in $1. The monitor lets go a moment after the stop.
wait_until_unmounted() {
    tries=0
    while mounted_in "$1"; do
        tries=$((tries + 1))
        [ $tries -lt 20 ] || fail "Something is still mounted in $1, so nothing was changed. Unmount it, then try again."
        "$BB" sleep 0.5
    done
}

# rm -rf of a rootfs. A guest can leave immutable or append-only files behind (NixOS marks
# /var/empty) and not even root can delete those, so the flags go first. The guest wrote that tree,
# so this is our own chattr, which never follows a symlink. A mount in there leads out of it, to the
# photos of someone who bound their storage in by hand, so with one nothing is deleted.
delete_tree() {
    if [ -d "$1" ] && [ ! -L "$1" ]; then
        if mounted_in "$1"; then
            error "Something is mounted in $1, so it was not deleted."
            return 1
        fi
        "$BB" chattr -R -ia "$1" >/dev/null 2>&1
    fi
    try rm -rf "${1:?}"
}

# What the backend takes for an image: a file or a partition (load.c)
is_image() { [ -f "$1" ] || [ -b "$1" ]; }

# What the backend would mount the image $1 as, or nothing for one it does not know. The answers are
# those of detect_fs_type() in image.c, and tests/test_convert_rootfs.py fails when they are not.
fs_type() {
    case "$("$BB" blkid "$1" 2>/dev/null | "$BB" sed -n 's/.* TYPE="\([^"]*\)"$/\1/p')" in
        ext[234]) echo ext4 ;;
        btrfs)    echo btrfs ;;
    esac
}

# Ends the script if something still holds the image. A second mount of an image that is attached
# already corrupts it, and so does a repair or a resize under a mount. stop returns before the
# monitor has let go of it, so that gets ten seconds. A loop device with nothing on it, left by an
# old fallback mount, is told from one in use by detaching it: the kernel lets go of an idle one at
# once.
wait_until_free() {
    tries=0
    while detach_loops "$1"; [ -n "$(loops_of "$1")" ] || partition_mounted "$1"; do
        tries=$((tries + 1))
        [ $tries -lt 20 ] || fail "The image is still in use, so nothing was changed. Try again once the container has stopped."
        "$BB" sleep 0.5
    done
}

# Whether $1 is a partition that is mounted. Asked of the filesystems, because /proc/mounts does not
# show the monitor's mount namespace. By number, because vold's nodes have names of their own.
partition_mounted() {
    [ -b "$1" ] || return 1
    dev=$(basename "$("$BB" readlink -f "/sys/dev/block/$("$BB" mountpoint -x "$1")")")
    for held in "/sys/fs/ext4/$dev" /sys/fs/btrfs/*/devices/"$dev"; do
        [ ! -e "$held" ] || return 0
    done
    # btrfs lists its devices from Linux 3.14 on. Before that, every process is asked for its mounts.
    [ ! -e /sys/fs/btrfs/features ] &&
        "$BB" grep -qsF -e "$1 " -e "$("$BB" readlink -f "$1") " /proc/[0-9]*/mounts
}

# The loop devices the image $1 is attached to, by the file name the kernel shows for them
loops_of() {
    real=$("$BB" readlink -f "$1")
    for backing in /sys/block/loop*/loop/backing_file; do
        [ -r "$backing" ] && [ "$(cat "$backing" 2>/dev/null)" = "$real" ] || continue
        echo "/dev/block/$(basename "${backing%/loop/backing_file}")"
    done
}

detach_loops() {
    for dev in $(loops_of "$1"); do
        "$BB" losetup -d "$dev" 2>/dev/null || losetup -d "$dev" 2>/dev/null
    done
}

# e2fsck answers 0 for clean, 1 for repaired, 2 for repaired and reboot, which is about a mounted
# one, and 4 and up for what it could not repair. An image file of no known type may be an ext4 with
# a damaged superblock, which it repairs from a backup. On a partition that backup can be from an
# ext4 that was there before, and the repair would destroy what is there now: mount_image refuses it.
check_image() {
    case "$(fs_type "$1")" in
        btrfs) echo "The image is btrfs, which has no check to run first."; return 0 ;;
        '')    [ ! -b "$1" ] || return 0 ;;
    esac
    quietly e2fsck -fy "$1"
    code=$?
    [ $code -ne 0 ] || return 0
    [ $code -lt 4 ] || { logged '[ERROR] '; return 1; }
    logged ''
    echo "The check repaired the filesystem (e2fsck $code)."
}

# make_image IMAGE GB: a new sparse image with an empty ext4 in it, or the end of the script.
make_image() {
    echo "[SPARSE] Creating sparse image: ${2}GB"
    try "$BB" truncate -s "${2}G" "$1" || fail "The image could not be created at $1."
    # Samsung's and other strict kernels want the file settled before it is formatted and mounted
    "$BB" sync
    sleep 1
    echo "[SPARSE] Formatting sparse image as ext4..."
    # No BusyBox here: its mke2fs makes a bare ext2, which cannot hold SELinux labels or file
    # capabilities, and which the ext4 driver would mount all the same.
    if command -v mkfs.ext4 >/dev/null 2>&1; then
        run mkfs.ext4 -F -E lazy_itable_init=0,lazy_journal_init=0 -L rootfs "$1"
    else
        run mke2fs -t ext4 -F -E lazy_itable_init=0,lazy_journal_init=0 -L rootfs "$1"
    fi || fail "The image could not be formatted as ext4."
    echo "[SPARSE] Reclaiming reserved disk space (tune2fs -m 0)..."
    run tune2fs -m 0 "$1"
    echo "[SPARSE] Verifying filesystem integrity (e2fsck)..."
    check_image "$1" || fail "The new image did not pass its check (e2fsck)."
    echo "[SPARSE] Waiting for the filesystem to settle..."
    "$BB" sync
    "$BB" sleep 2.5
}

# mount_image IMAGE OPTIONS: at $MNT. nosuid and nodev, because it is a guest's tree, and while it
# is mounted here the host's users could run a setuid file in it. BusyBox attaches the loop device,
# because toybox's losetup refuses a path over 63 characters. A partition needs no loop and no label.
mount_image() {
    type=$(fs_type "$1")
    [ -n "$type" ] || { error "Unknown filesystem in $1. Only ext4 and btrfs are supported."; return 1; }
    how="nosuid,nodev,$2"
    MOUNTED="$1"
    mkdir -p "$MNT" || return 1
    if [ -f "$1" ]; then
        how="loop,$how"
        # An SD card's exFAT keeps no labels, and from there Android mounts the image without one
        chcon u:object_r:vold_data_file:s0 "$1" 2>/dev/null ||
            echo "The image could not be labelled, trying without."
    fi
    "$BB" mount -t "$type" -o "$how" "$1" "$MNT" 2>/dev/null ||
        try mount -t "$type" -o "$how" "$1" "$MNT"
}

# toybox's mount leaves its loop device bound after the unmount. Nothing else had the image when
# mount_image began, so what is still attached is ours.
MOUNTED=""
unmount() {
    if "$BB" mountpoint -q "$MNT" 2>/dev/null; then
        "$BB" sync
        # What was just killed in there may need a moment to be gone
        "$BB" umount "$MNT" 2>/dev/null || { sleep 1; "$BB" umount "$MNT" 2>/dev/null; } ||
            "$BB" umount -l "$MNT" 2>/dev/null || umount -l "$MNT" 2>/dev/null
    fi
    [ -z "$MOUNTED" ] || detach_loops "$MOUNTED"
    MOUNTED=""
    rmdir "$MNT" 2>/dev/null
    ! "$BB" mountpoint -q "$MNT" 2>/dev/null
}
