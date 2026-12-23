#!/usr/bin/env bash
# Posts notifications with the app off and on, and saves what Android did.
set -x
PKG=com.gentlegiant2.temp
OUT=check-out; mkdir -p $OUT
adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1

snapshot() {
  adb shell dumpsys notification --noredact > $OUT/$1-notification.txt
  grep -E "mSoundNotificationKey|mVibrateNotificationKey|[Hh]int|DisablingEffects" $OUT/$1-notification.txt
}

# Before: Android alerts by itself.
adb logcat -c
adb shell "cmd notification post -t Before before hello"
sleep 3; snapshot before

# Turn the app on without ever opening it, as after a reboot.
echo "<map><boolean name=\"enabled\" value=\"true\" /></map>" > p.xml
adb push p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/p.xml shared_prefs/p.xml"
adb shell cmd notification allow_listener $PKG/$PKG.NotifyService
sleep 5
adb shell "cmd notification post -t After after hello"
sleep 4; snapshot after
adb shell dumpsys activity services $PKG > $OUT/services.txt
grep -E "isForeground|foregroundServiceType" $OUT/services.txt
adb shell dumpsys audio > $OUT/audio.txt
adb logcat -d > $OUT/logcat.txt
grep -E "temp-alerts|AudioHardening|ForegroundService.*$PKG|FATAL|AndroidRuntime" $OUT/logcat.txt | tail -60

# Screens, to look at the layout.
adb shell am start -W -n $PKG/.MainActivity; sleep 4
adb exec-out screencap -p > $OUT/main.png
bash tools/report.sh
exit 0
