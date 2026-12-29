#!/system/bin/sh
# check_storage.sh - Say what a folder can hold, for the wizard's storage page. Changes nothing.
# Copyright (c) 2026 ravindu644
#
# Usage: check_storage.sh <folder> <1 for an unprivileged container>

. "$(dirname "$0")/operation.sh"

check_storage "$1" "$2"
printf '%s\n' "[SUPPORT] $SUPPORT" "[WHY] $WHY" "[FS] $FS" "[NEEDED] $MIN_FREE_GB"
# Last, because a dying card can take longer to count its space than the app waits: the rest is out by then
echo "[FREE] $(free_space "$1")"
