#!/system/bin/sh
# tidy_container.sh - Clean up behind a script that was killed before it could
# Copyright (c) 2026 ravindu644
#
# Usage: tidy_container.sh <name>

. "$(dirname "$0")/operation.sh"

use_container "$1"
rm -f "${HERE:?}"/*.out "${HERE:?}"/*.out.new
