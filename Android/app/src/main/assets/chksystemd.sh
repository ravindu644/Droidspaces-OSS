#!/bin/sh
# chksystemd.sh - systemd service query tool
# Output, one line per service: name|state|running|description
# where state is systemctl's own word and running is running or the unit's other sub state.
# A later line about a service replaces an earlier one.

# An alias is a second name of a unit that is in here already
files=$(systemctl list-unit-files --type=service --no-legend --no-pager 2>/dev/null | awk '$2 != "alias" {print $1 "|" $2 "||"}')
printf '%s\n' "$files"

# One question for all of them. What runs is asked for by name first: an instance of a template
# (user@0.service) has no unit file of its own. The bare templates are left out, because show
# stops at the first name that is no unit.
# shellcheck disable=SC2046
systemctl show --no-pager -p Id -p UnitFileState -p SubState -p Description -- \
    $(systemctl list-units --type=service --state=running --plain --no-legend --no-pager 2>/dev/null | awk '{print $1}') \
    $(printf '%s\n' "$files" | sed 's/|.*//;/@\.service$/d') 2>/dev/null |
    awk '
        function flush() { if (p["Id"] != "") print p["Id"] "|" p["UnitFileState"] "|" p["SubState"] "|" p["Description"]; split("", p) }
        $0 == "" { flush(); next }
        { i = index($0, "="); p[substr($0, 1, i - 1)] = substr($0, i + 1) }
        END { flush() }'
