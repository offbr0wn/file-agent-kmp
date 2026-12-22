#!/usr/bin/env bash
# The notes of a Mac and Windows release: what's new since the last one, and how to open the app.
# "What's new" is the "What's new:" line of each merged PR that changed the Mac and Windows app.
# Needs GH_TOKEN, REPO and the desktop-<n> tags.
set -euo pipefail

LAST=$(git tag --list 'desktop-*' --sort=-v:refname | head -1)
if [ -n "$LAST" ]; then RANGE=("$LAST..HEAD"); else RANGE=(-1); fi

echo "**What's new**"
NEWS=$(git log --format=%s "${RANGE[@]}" -- desktopApp | while read -r TITLE; do
  PR=$(sed -nE 's/.*\(#([0-9]+)\)$/\1/p' <<< "$TITLE")
  LINE=""
  if [ -n "$PR" ]; then
    LINE=$(gh api "repos/$REPO/pulls/$PR" -q .body | tr -d '\r' | sed -nE "s/^[* ]*What'?s new:[* ]*(.+)/\1/p" | head -1)
  fi
  [ "$LINE" = none ] || echo "- ${LINE:-${TITLE% (#*}}"
done | awk '!seen[$0]++')
echo "${NEWS:-- 🛠️ Behind-the-scenes fixes}"

cat <<'NOTES'

**Which one to download**
- Mac with an Apple chip (M1 or newer): `FileAgent-Mac-Apple-chip.dmg`
- Mac with an Intel chip: `FileAgent-Mac-Intel.dmg`
- Windows 10 or 11: `FileAgent-Windows.exe`

**The first time you open it**
- Mac: drag File Agent into Applications and open it. Your Mac says it can't check the app. Go to System Settings, then Privacy & Security, scroll down and choose Open Anyway.
- Windows: if you see "Windows protected your PC", choose More info, then Run anyway.

The Android app has its own releases here, named "File Agent build".
NOTES
