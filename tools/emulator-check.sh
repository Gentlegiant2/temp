#!/usr/bin/env bash
# Runs the app on an emulator: posts notifications, reads what the app did, and takes screenshots.
PKG=com.gentlegiant2.temp
SVC=$PKG/$PKG.NotifyService
SMS=com.google.android.apps.messaging
OUT=check-out; mkdir -p $OUT; : > $OUT/results.txt
adb install -r app/build/outputs/apk/debug/app-debug.apk || { echo "FAIL install" >> $OUT/results.txt; exit 1; }

# Test phones ship without tones, so make two and register them.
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
adb shell cmd media_session volume --stream 5 --set 5
adb shell cmd media_session volume --stream 2 --set 5
adb shell cmd media_session volume --stream 4 --set 5

# Settings: a profile saved the old way for this shell, with rules added.
T1=$T1 T2=$T2 SMS=$SMS python3 - <<'P'
import json, os, html
t1, t2 = os.environ["T1"], os.environ["T2"]
def rule(word, **kw): return dict(words=[word], match="ANY", senderOnly=False, **kw)
shell = dict(sound=t2, vibration=[0,100,100,100], rules=[
    rule("Mom", sound=t1, vibration=[0,300,100,300]),
    rule("cool", cooldown=60),
    rule("urgent", sound=t1, breakThrough=True),
    rule("remindme", sound=t1, remind=1),
    rule("never", sound=t1, schedule={"days":0,"from":0,"to":0}),
    dict(rule("Bob", sound=t1), senderOnly=True),
])
sms = dict(sound=t2, rules=[
    dict(words=["Mom","Dad"], match="ANY", senderOnly=True, sound=t1, vibration=[0,200,100,200], breakThrough=True),
    rule("meeting", cooldown=300, remind=5, schedule={"days":31,"from":540,"to":1020}),
])
profiles = {"com.android.shell": shell, os.environ["SMS"]: sms, "com.android.chrome": {"vibration":[0,80,80,80,80,200]}}
open("p.xml","w").write('<map><boolean name="enabled" value="true" /><string name="profiles">%s</string></map>' % html.escape(json.dumps(profiles)))
P
adb push p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/p.xml shared_prefs/p.xml"
adb logcat -c
adb shell cmd notification allow_listener $SVC
sleep 6

applog() { adb shell run-as $PKG cat shared_prefs/p.xml | python3 -c 'import sys,xml.etree.ElementTree as E; print("".join(s.text or "" for s in E.fromstring(sys.stdin.read()).findall("string") if s.get("name")=="log"))'; }
post() { adb shell "cmd notification post $*" >/dev/null; sleep 3; }
# The newest thing done for our test notifications; other apps on the image post their own.
last() { applog | grep -m1 "  Shell"; }
pass() { echo "PASS $1" >> $OUT/results.txt; }
fail() { echo "FAIL $1 -- newest: $(last)" >> $OUT/results.txt; }
newest() { if last | grep -qE "$2"; then pass "$1"; else fail "$1"; fi; }

post -t Mom a hello;                newest "rule by name" "Shell \(rule 1\): your sound, your vibration"
post -t moment b hello;             newest "whole words only" "Shell: your sound, your vibration"
post -S messaging --conversation Family --message Mom:dinner c x; newest "rule by chat sender" "Shell \(rule 1\)"
post -t Carl d "'Bob was here'";    newest "sender-only ignores the text" "Shell: your sound"
post -t Bob e hi;                   newest "sender-only matches the sender" "Shell \(rule 6\)"
post -t never f x;                  newest "off-schedule rule skipped" "Shell: your sound"
post -t cool g one;                 newest "cooldown first alert" "Shell \(rule 2\): original sound"
post -t cool h two;                 newest "cooldown second is quiet" "rule 2\): quiet, cooling down"

adb shell cmd notification set_dnd priority; sleep 3
before=$(last)
post -t plain i x
if [ "$(last)" = "$before" ]; then pass "Do Not Disturb keeps others quiet"; else fail "Do Not Disturb keeps others quiet"; fi
post -t urgent j x;                 newest "breaks through Do Not Disturb" "rule 3\): broke through, your sound"
adb shell cmd notification set_dnd off; sleep 3

adb shell cmd audio set-ringer-mode SILENT >/dev/null 2>&1; sleep 3
if adb shell dumpsys audio | grep -qE "mode \(external\) = SILENT|mMode=SILENT|- mode \(internal\) = SILENT"; then
  post -t quiet k x;                newest "silent phone stays quiet" "nothing, phone is on silent"
  post -t urgent l x;               newest "breaks through silent" "rule 3\): broke through, your sound"
  adb shell cmd audio set-ringer-mode NORMAL >/dev/null 2>&1; sleep 3
else
  echo "SKIP silent ringer (no shell command on this version)" >> $OUT/results.txt
fi

post -t remindme m x;               newest "reminder rule alerts" "Shell \(rule 4\): your sound"
sleep 68;                           newest "reminds after a minute" "rule 4\), reminder: your sound"
key=$(adb shell cmd notification list | grep "|m|" | head -1 | tr -d '\r')
adb shell "cmd notification snooze --for 900000 '$key'"; sleep 2
n=$(applog | grep -c "reminder")
sleep 68
if [ -n "$key" ] && [ "$(applog | grep -c reminder)" = "$n" ]; then pass "reminders stop once it is gone"; else fail "reminders stop once it is gone (key $key)"; fi
applog > $OUT/app-log.txt

adb shell dumpsys audio > $OUT/audio.txt
uid=$(adb shell pm list packages -U $PKG | grep -o "uid:[0-9]*" | cut -d: -f2)
{ echo "uid $uid, players started: $(grep -cE "new player.*uid/pid:$uid/" $OUT/audio.txt)"
  ids=$(grep -E "new player.*uid/pid:$uid/" $OUT/audio.txt | grep -oE "piid:[0-9]+" | cut -d: -f2)
  echo "-- muted events for our players"
  for i in $ids; do grep -E "piid:$i .*(event:muted|source:opPlayAudio|source:appOps)" $OUT/audio.txt | cut -c1-200; done
} > $OUT/our-players.txt

# Screens.
adb root; adb wait-for-device; sleep 3
shot() { sleep 3; adb exec-out screencap -p > $OUT/$1.png; }
# Centre of the first element whose attribute matches, e.g. find text Save
find_() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb shell cat /sdcard/ui.xml | python3 -c '
import re,sys
for node in re.findall(r"<node [^>]*>", sys.stdin.read()):
    if re.search(r" %s=\"%s\"" % (sys.argv[1], re.escape(sys.argv[2])), node):
        a,b,c,d = map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", node).groups()); print((a+c)//2,(b+d)//2); break
' "$1" "$2"; }
up() { adb shell input swipe 540 1900 540 500 400; }

adb shell am start -W -n $PKG/.MainActivity >/dev/null; shot 1-main
xy=$(find_ content-desc "Handle notification alerts"); adb shell input tap $xy; shot 2-napping
if adb shell run-as $PKG cat shared_prefs/p.xml | grep -q 'name="enabled" value="false"'; then pass "switch turns off"; else fail "switch turns off"; fi
adb shell input tap $xy; sleep 2
adb shell am start -W -n $PKG/.ProfileActivity --es pkg $SMS >/dev/null; shot 3-app
adb shell am start -W -n $PKG/.RuleActivity --es pkg $SMS --ei index 0 >/dev/null; shot 4-rule
up; shot 5-rule-middle; up; up; shot 6-rule-end
if [ "$(md5sum < $OUT/4-rule.png)" != "$(md5sum < $OUT/6-rule-end.png)" ]; then pass "page scrolls from the pad"; else fail "page scrolls from the pad"; fi
adb shell am start -W -n $PKG/.PickerActivity >/dev/null; shot 7-picker

# Make a new rule through the screen itself.
adb shell am force-stop $PKG; sleep 1
adb shell am start -W -n $PKG/.RuleActivity --es pkg $SMS --ei index -2 >/dev/null; sleep 3
xy=$(find_ class android.widget.EditText); adb shell input tap $xy; sleep 1; adb shell input text Pizza; sleep 1
xy=$(find_ text Save); adb shell input tap $xy; sleep 3
if adb shell run-as $PKG cat shared_prefs/p.xml | grep -q Pizza; then pass "new rule saves from the screen"; else fail "new rule saves from the screen"; fi

# Hold the vibration pad for a second.
adb shell am start -W -n $PKG/.RuleActivity --es pkg com.android.shell --ei index -1 >/dev/null; sleep 4
xy=$(find_ content-desc "Tap pad"); adb shell input swipe $xy $xy 1000; shot 8-pad
adb shell dumpsys vibrator_manager > $OUT/vibrator.txt
if [ -n "$xy" ] && grep -q "gentlegiant2" $OUT/vibrator.txt; then pass "tap pad vibrates"; else fail "tap pad vibrates"; fi

adb logcat -d > $OUT/logcat.txt
if grep -q "FATAL EXCEPTION" $OUT/logcat.txt; then fail "no crashes"; else pass "no crashes"; fi
exit 0
