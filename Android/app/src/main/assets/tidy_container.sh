#!/system/bin/sh
# tidy_container.sh - Clean up behind a script that was killed before it could
# Copyright (c) 2026 ravindu644
#
# Usage: tidy_container.sh <name>

. "$(dirname "$0")/operation.sh"

use_container "$1"
# The scratch file of a script that still runs, on another container, is not ours to take. Its pid
# is in the name, see OUT in operation.sh.
for scratch in "${HERE:?}"/*.out "${HERE:?}"/*.out.new; do
    pid="${scratch%.out*}"
    "$BB" grep -q /files/scripts/ "/proc/${pid##*.}/cmdline" 2>/dev/null || rm -f "$scratch"
done
