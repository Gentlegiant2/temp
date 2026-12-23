#!/usr/bin/env bash
# Both screens side by side, sent back in small pieces as annotations.
cd check-out || exit 0
sudo apt-get install -y -qq imagemagick >/dev/null 2>&1
convert main.png profile.png +append -resize 640x -quality 45 screens.jpg || exit 0
base64 -w0 screens.jpg | split -b 3500 - part-
n=0; for f in part-*; do n=$((n+1)); [ $n -le 10 ] && printf '::notice title=screen%02d::%s\n' $n "$(cat $f)"; done
ls -l screens.jpg
