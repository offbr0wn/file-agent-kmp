#!/usr/bin/env bash
# Publishes the Mac or the Windows app as a GitHub release: release-desktop.sh <mac|windows> <build number> <folder>
#
# "What's new" is the "What's new:" line of each merged PR that changed the Mac and Windows app since that app's last
# release. Needs GH_TOKEN, REPO, and the tags (fetch-depth 0).
set -euo pipefail
APP=$1 BUILD=$2 FILES=$3

case "$APP" in
  mac) NAME="Mac"; read -r -d '' HOW <<'TEXT' || true
**Which one to download**
- Apple chip (M1 or newer): `FileAgent-Mac-Apple-chip.dmg`
- Intel chip: `FileAgent-Mac-Intel.dmg`

**The first time you open it**
Open the download and drag File Agent into Applications, then open it. Your Mac says it can't check the app. Go to System Settings, then Privacy & Security, scroll down and choose Open Anyway.
TEXT
    ;;
  windows) NAME="Windows"; read -r -d '' HOW <<'TEXT' || true
**Download**
Windows 10 or 11: `FileAgent-Windows.exe`

**The first time you open it**
If you see "Windows protected your PC", choose More info, then Run anyway.
TEXT
    ;;
  *) echo "Unknown app: $APP"; exit 1 ;;
esac

news() {
  local last title pr line range=(-1)
  last=$(git tag --list "$APP-*" --sort=-v:refname | head -1)
  [ -z "$last" ] || range=("$last..HEAD")
  git log --format=%s "${range[@]}" -- desktopApp | while read -r title; do
    pr=$(sed -nE 's/.*\(#([0-9]+)\)$/\1/p' <<< "$title")
    line=""
    [ -z "$pr" ] || line=$(gh api "repos/$REPO/pulls/$pr" -q .body | tr -d '\r' | sed -nE "s/^[* ]*What'?s new:[* ]*(.+)/\1/p" | sed -n 1p)
    [ "$line" = none ] || echo "- ${line:-${title% (#*}}"
  done | awk '!seen[$0]++'
}
NEWS=$(news)
NOTES="**What's new**
${NEWS:-- 🛠️ Behind-the-scenes fixes}

$HOW"
echo "$NOTES"
[ -z "${DRY_RUN:-}" ] || exit 0

gh release create "$APP-$BUILD" "$FILES"/* --repo "$REPO" --target "$(git rev-parse HEAD)" \
  --title "File Agent for $NAME 1.0.$BUILD" --notes "$NOTES" --latest=false

# The Android app looks for its updates in the "latest" release, and the README's APK link points there.
LATEST=$(gh api "repos/$REPO/releases/latest" -q .tag_name)
echo "Latest release: $LATEST"
case "$LATEST" in build-*) exit 0 ;; esac
ANDROID=$(gh api "repos/$REPO/releases?per_page=100" -q '[.[] | select((.tag_name | startswith("build-")) and (.draft | not))][0].tag_name')
gh release edit "$ANDROID" --repo "$REPO" --latest
echo "::error::$LATEST had become the latest release. Set it back to $ANDROID."
exit 1
