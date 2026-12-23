#!/usr/bin/env bash
# Prints the check results as annotations, which can be read through the GitHub API.
cd check-out || exit 0
note() { printf '::notice title=%s::%s\n' "$1" "$(sed 's/%/%25/g' | tail -c 30000 | awk '{printf "%s%%0A", $0}')"; }
cat setup.txt progress.txt | note setup
grep -E "mListenerHints|DisablingEffects" after-notification.txt | note hints
grep "gentlegiant2" vibrator.txt | grep -oE "([Ii]gnored[A-Za-z_]*|IGNORED[A-Z_]*|[Ff]inished|FINISHED[A-Z_]*|[Cc]ancelled[A-Za-z_]*|CANCELLED[A-Z_]*|FORWARDED[A-Z_]*)|usage=[A-Z_]+|[0-9]{2}:[0-9]{2}:[0-9]{2}" | paste -sd' ' | note vibrations
grep "gentlegiant2" vibrator.txt | cut -c1-400 | tail -8 | note vibration-lines
grep -iE "muted|mutestate|muteReason|appOps" audio.txt | cut -c1-200 | tail -20 | note audio-muted
grep -E "temp-alerts|AudioHardening|Vibrat.*(gentlegiant|10[0-9]{3}).*(ignor|Ignor)|Ignoring incoming vibration|FATAL|AndroidRuntime: " logcat2.txt | grep -v "	at " | cut -c1-220 | tail -30 | note logcat
{ echo "-- off"; grep -E "Sound|Vibrate" before-keys.txt; echo "-- on"; grep -E "Sound|Vibrate" after-keys.txt; echo "-- services"; grep -cE "isForeground=true" services.txt; echo "-- app log"; cat prefs.txt; } | cut -c1-300 | note state
cat our-players.txt | note our-players
