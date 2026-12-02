#!/usr/bin/env bash
# Drives File Agent on the emulator and records the screen.
set -x
PKG=dev.fileagent.app
OUT=out; mkdir -p $OUT
T0=0
mark() { echo "$(( $(date +%s%3N) - T0 )) $1" >> $OUT/marks.txt; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }

# Taps the first on-screen element whose text or description matches $1 (exact), $2=long for long-press.
tap() {
  for i in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    XY=$(python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as ET
want=sys.argv[1]
try: root=ET.parse('/tmp/ui.xml').getroot()
except Exception: sys.exit(0)
for n in root.iter('node'):
    if want in (n.get('text'), n.get('content-desc')):
        x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
        print((x1+x2)//2,(y1+y2)//2); break
PY
)
    if [ -n "$XY" ]; then
      set -- "$@"; read X Y <<< "$XY"
      if [ "$2" = long ]; then adb shell input swipe $X $Y $X $Y 900; else adb shell input tap $X $Y; fi
      return 0
    fi
    sleep 1
  done
  echo "::warning::Could not find '$1' on screen"; cp /tmp/ui.xml "$OUT/missing-$(echo "$1" | tr -c 'a-zA-Z0-9' _).xml" 2>/dev/null
  return 1
}

adb wait-for-device
adb shell settings put global window_animation_scale 1
adb shell settings put system screen_off_timeout 600000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true

# Example files: a messy Download folder.
adb shell 'mkdir -p "/sdcard/Download/Holiday photos" "/sdcard/Download/Photos 2026"'
adb shell 'cd "/sdcard/Download/Holiday photos" && for i in $(seq -w 1 2000); do echo photo > IMG_$i.jpg; done'
adb shell 'for f in Invoice_March.pdf Boarding_pass.pdf Notes.txt; do echo x > /sdcard/Download/$f; done'

APK=$(ls androidApp/build/outputs/apk/play/debug/*.apk | head -1)
adb install -r -g "$APK"
adb shell appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true

# First launch creates the app's data folder; then mark onboarding as done.
adb shell am start -W -n $PKG/.MainActivity; sleep 6
adb shell am force-stop $PKG
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="onboarded" value="true" /></map>' > /tmp/prefs.xml
adb push /tmp/prefs.xml /data/local/tmp/prefs.xml
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/prefs.xml shared_prefs/file_agent.xml'"
adb shell "run-as $PKG cat shared_prefs/file_agent.xml"
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- recording starts
adb shell screenrecord --bit-rate 6000000 --time-limit 120 /sdcard/demo.mp4 &
REC=$!
T0=$(date +%s%3N); sleep 1
mark "Open File Agent"
adb shell am start -n $PKG/.MainActivity; sleep 4; shot 01-open
tap "Open chats"; sleep 2; shot 02-drawer
tap "Files"; sleep 2; shot 03-files
tap "Download"; sleep 2
mark "Pick 2,000 photos in Download"
tap "Holiday photos"; sleep 3; shot 04-holiday
tap "IMG_0001.jpg" long; sleep 1
tap "All"; sleep 2; shot 05-picked
tap "Move"; sleep 1
tap "Back"; sleep 2
tap "Photos 2026"; sleep 2; shot 06-target
mark "Tap Move: the transfer starts"
tap "Move 2000 here"
sleep 1.5; shot 07-moving
mark "Leave the app: the move keeps going"
adb shell input keyevent KEYCODE_HOME; sleep 2; shot 08-home
mark "Notification shows the files are still moving"
adb shell cmd statusbar expand-notifications; sleep 5; shot 09-notification
adb shell cmd statusbar collapse; sleep 1
mark "Back in the app: all files moved, background work stopped"
adb shell am start -n $PKG/.MainActivity; sleep 5; shot 10-back
adb shell cmd statusbar expand-notifications; sleep 3; shot 11-done-notification
adb shell cmd statusbar collapse; sleep 2
mark "end"

kill -INT $REC 2>/dev/null; sleep 4
adb pull /sdcard/demo.mp4 $OUT/raw.mp4 || true
adb shell ls "/sdcard/Download/Photos 2026" | wc -l > $OUT/moved-count.txt
adb shell ls "/sdcard/Download/Holiday photos" | wc -l > $OUT/left-count.txt
adb logcat -d | grep -iE "fileagent|AgentService|AndroidRuntime" | tail -200 > $OUT/logcat.txt
exit 0
