#!/bin/sh
case "$1" in
--running)
systemctl list-units --type=service --state=running --plain --no-legend --no-pager 2>/dev/null | while read -r line; do
name=$(echo "$line" | awk '{print $1}')
desc=$(echo "$line" | awk '{$1=$2=$3=$4=""; print $0}' | sed 's/^[[:space:]]*//')
echo "${name}|${desc}"
done
;;
--states)
# What runs is asked for by name: an instance of a template (user@0.service) has no
# unit file of its own, so the list below does not have it.
systemctl show -p Id -p UnitFileState $(systemctl list-units --type=service --state=running --plain --no-legend --no-pager 2>/dev/null | awk '{print $1}') 2>/dev/null |
awk -F= '$1 == "Id" {name = $2} $1 == "UnitFileState" {print name "|" $2}'
# An alias is a second name of a unit that is in here already
systemctl list-unit-files --type=service --no-legend --no-pager 2>/dev/null | awk '$2 != "alias" {print $1 "|" $2}'
;;
esac
