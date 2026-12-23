#!/usr/bin/env bash
# Prints the check results as annotations, which can be read through the GitHub API.
cd check-out || exit 0
note() { printf '::notice title=%s::%s\n' "$1" "$(sed 's/%/%25/g' | tail -c 30000 | awk '{printf "%s%%0A", $0}')"; }
cat setup.txt | note setup
for f in before after; do grep -E "mListenerHints|DisablingEffects" $f-notification.txt | note $f; done
for f in before after custom; do cut -c1-220 $f-players.txt | note players-$f; done
note prefs < prefs.txt
grep -E "isForeground" services.txt | note services
grep -E "temp-alerts|AudioHardening|ForegroundServiceStartNotAllowed|FATAL|AndroidRuntime: " logcat.txt | grep -v "	at " | cut -c1-200 | tail -25 | note logcat
convert main.png -resize 360x -quality 60 main.jpg && printf '::notice title=screen::%s\n' "$(base64 -w0 main.jpg)"
