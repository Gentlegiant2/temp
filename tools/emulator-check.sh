#!/usr/bin/env bash
# Posts notifications with the app off and on, and saves what Android did.
set -x
PKG=com.gentlegiant2.temp
OUT=check-out; mkdir -p $OUT
step() { echo "$(date +%T) $1" >> $OUT/progress.txt; }
step install
adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1

snapshot() {
  adb shell dumpsys notification --noredact > $OUT/$1-notification.txt
  grep -E "mSoundNotificationKey|mVibrateNotificationKey|[Hh]int|DisablingEffects" $OUT/$1-notification.txt
}

# Test phones ship without a default tone, so make two and register them.
python3 - <<'P'
import wave, struct, math
for name, hz in (("tone1", 440), ("tone2", 880)):
    with wave.open(name + ".wav", "wb") as w:
        w.setparams((1, 2, 22050, 0, "NONE", ""))
        w.writeframes(b"".join(struct.pack("<h", int(9000 * math.sin(2 * math.pi * hz * i / 22050))) for i in range(22050)))
P
adb shell mkdir -p /sdcard/Notifications
for f in tone1 tone2; do
  adb push $f.wav /sdcard/Notifications/$f.wav
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Notifications/$f.wav
done
sleep 5
id_of() { adb shell content query --uri content://media/external/audio/media --projection _id:_display_name | grep "$1.wav" | grep -o "_id=[0-9]*" | cut -d= -f2; }
T1=content://media/external/audio/media/$(id_of tone1)
T2=content://media/external/audio/media/$(id_of tone2)
adb shell settings put system notification_sound "$T1"
# Android 13 split the storage permission; the other grant just fails.
adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
echo "tones: $T1 $T2" > $OUT/setup.txt
adb shell cmd media_session volume --stream 5 --set 5
adb shell cmd media_session volume --stream 2 --set 5

players() { adb shell dumpsys audio | grep -E "new player|player piid:.*event:started" | tail -6 > $OUT/$1-players.txt; }

# Before: Android alerts by itself.
step before
adb logcat -c
adb shell "cmd notification post -t Before before hello"
sleep 3; snapshot before > $OUT/before-keys.txt; players before

step after
# Turn the app on without ever opening it, as after a reboot.
echo "<map><boolean name=\"enabled\" value=\"true\" /></map>" > p.xml
adb push p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/p.xml shared_prefs/p.xml"
adb shell cmd notification allow_listener $PKG/$PKG.NotifyService
sleep 5
adb shell "cmd notification post -t After after hello"
sleep 4; snapshot after > $OUT/after-keys.txt; players after

step custom
# A profile with its own tone and rhythm.
cat > p.xml <<X
<map><boolean name="enabled" value="true" /><string name="profiles">{"com.android.shell":{"sound":"$T2","vibration":[0,100,100,100]}}</string></map>
X
adb shell am force-stop $PKG
adb push p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG cp /data/local/tmp/p.xml shared_prefs/p.xml"
adb shell cmd notification disallow_listener $PKG/$PKG.NotifyService
adb shell cmd notification allow_listener $PKG/$PKG.NotifyService
sleep 5
adb shell "cmd notification post -t Custom custom hello"
sleep 4; players custom
adb shell "run-as $PKG cat shared_prefs/p.xml" > $OUT/prefs.txt
adb shell dumpsys activity services $PKG > $OUT/services.txt
grep -E "isForeground|foregroundServiceType" $OUT/services.txt
adb shell dumpsys audio > $OUT/audio.txt
adb logcat -d > $OUT/logcat.txt
grep -E "temp-alerts|AudioHardening|ForegroundService.*$PKG|FATAL|AndroidRuntime" $OUT/logcat.txt | tail -60

step screens
# Screens, to look at the layout.
adb shell am start -W -n $PKG/.MainActivity; sleep 4
adb exec-out screencap -p > $OUT/main.png
adb root; adb wait-for-device; sleep 2
adb shell am start -W -n $PKG/.ProfileActivity --es pkg com.android.shell; sleep 4
adb exec-out screencap -p > $OUT/profile.png

step pad
# Hold the vibration pad for a second while the app is muting.
adb shell uiautomator dump /sdcard/ui.xml
xy=$(adb shell cat /sdcard/ui.xml | python3 -c 'import re,sys; m=re.search(r'"'"'text="TAP HERE"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'"'"',sys.stdin.read()); a,b,c,d=map(int,m.groups()); print((a+c)//2,(b+d)//2)')
adb shell input swipe $xy $xy 1000; sleep 2
adb shell dumpsys vibrator_manager > $OUT/vibrator.txt
adb logcat -d > $OUT/logcat2.txt
adb shell dumpsys audio > $OUT/audio.txt
uid=$(adb shell pm list packages -U $PKG | grep -o "uid:[0-9]*" | cut -d: -f2)
{ echo "uid $uid"
  ids=$(grep -E "new player.*uid/pid:$uid/" $OUT/audio.txt | grep -oE "piid:[0-9]+" | sort -u)
  for i in $ids; do grep -E "$i( |$)" $OUT/audio.txt | cut -c1-220; done
  echo "-- any muted events"; grep -E "event:muted|source:opPlayAudio|source:appOps" $OUT/audio.txt | cut -c1-200 | tail -15
} > $OUT/our-players.txt
step done
exit 0
