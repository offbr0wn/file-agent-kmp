#!/usr/bin/env bash
# Installs the Play release build on the running emulator, opens it and checks it is still
# running 30 seconds later with no crash. Run by the "Release build starts (R8)" PR check.
set -u
PKG=dev.fileagent.app
APK=$(ls androidApp/build/outputs/apk/play/release/*.apk | head -1)
adb install -r -g "$APK" || exit 1
adb logcat -c
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 30
adb logcat -d > /tmp/logcat.txt
if grep -q "FATAL EXCEPTION" /tmp/logcat.txt && grep -A3 "FATAL EXCEPTION" /tmp/logcat.txt | grep -q "$PKG"; then
  echo "::error::The release build crashed on start. The crash is below and in the release-smoke-logcat download."
  grep -A30 "FATAL EXCEPTION" /tmp/logcat.txt
  exit 1
fi
if [ -z "$(adb shell pidof "$PKG")" ]; then
  echo "::error::The release build is not running 30 seconds after opening it."
  grep -E "AndroidRuntime|$PKG" /tmp/logcat.txt | tail -60
  exit 1
fi
echo "The release build opened and is still running."
