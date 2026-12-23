#!/usr/bin/env bash
# Prints the check results as annotations, which can be read through the GitHub API.
cd check-out || exit 0
note() { printf '::notice title=%s::%s\n' "$1" "$(sed 's/%/%25/g' | tail -c 30000 | awk '{printf "%s%%0A", $0}')"; }
cat results.txt | note results
cat app-log.txt | note app-log
cat our-players.txt | note our-players
grep "gentlegiant2" vibrator.txt | cut -c1-260 | tail -12 | note vibrations
grep -E "FATAL|AndroidRuntime: |temp-alerts.*(failed|Could not)" logcat.txt | grep -E -B2 -A14 "FATAL|temp-alerts" | cut -c1-240 | head -40 | note errors
