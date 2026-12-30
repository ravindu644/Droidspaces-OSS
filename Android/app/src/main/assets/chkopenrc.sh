#!/bin/sh
# chkopenrc.sh - OpenRC service query tool
# Output, one line per service: name|enabled|running|description
# where enabled is enabled/disabled and running is running/stopped.

# Each source answers for all services at once and tags its lines, and awk puts them together.
# rc-status lists the stopped ones too, so its word counts and not that a service is there.
{
    ls /etc/init.d 2>/dev/null | sed 's/^/service|/'
    find /etc/runlevels -maxdepth 2 -type l 2>/dev/null | sed 's|.*/|enabled\||'
    rc-status -f ini -s 2>/dev/null | sed -n 's/^\([^ ]*\) = *started.*/running|\1/p'
    grep -H -m1 '^description=' /etc/init.d/* 2>/dev/null | sed 's|^[^:]*/|description\||'
} | awk -F'|' '
    $1 == "description" {
        line = substr($0, 13)
        i = index(line, ":description=")
        text = substr(line, i + 13)
        gsub(/^["\047]|["\047]$/, "", text)
        description[substr(line, 1, i - 1)] = text
        next
    }
    { all[$2] }
    $1 == "enabled" { enabled[$2] }
    $1 == "running" { running[$2] }
    END {
        for (s in all)
            print s "|" (s in enabled ? "enabled" : "disabled") "|" (s in running ? "running" : "stopped") "|" description[s]
    }'
