#!/usr/bin/env bash
# The GitHub releases page: every release of the three apps gets its name, notes and downloads from here.
#
#   release.sh publish <android|mac|windows> <build number> <folder with the files>
#   release.sh notes   <android|mac|windows> <build number>    only prints the notes, also for an older release
#
# "What's new" is the "What's new:" line of each merged PR that changed that app since its last release ("none" leaves
# the PR out, and without a line its title is used). Needs GH_TOKEN, REPO, and the tags (fetch-depth 0).
set -euo pipefail
DO=$1 APP=$2 BUILD=$3 FILES=${4:-}
PAGE="https://github.com/$REPO/releases"

# The Android app and "Send to testers" know a release by its "build-" tag and its files by their names: keep both.
case "$APP" in
  android) TAG=build NAME=Android; CODE=(androidApp shared ':!shared/src/desktopMain' ':!shared/src/desktopTest') ;;
  mac)     TAG=mac NAME=Mac; CODE=(desktopApp) ;;
  windows) TAG=windows NAME=Windows; CODE=(desktopApp) ;;
  *) echo "Unknown app: $APP"; exit 1 ;;
esac
git rev-parse -q --verify "refs/tags/$TAG-$BUILD" >/dev/null && AT="$TAG-$BUILD" || AT=HEAD # an older release, or the next one
file() { echo "[$1]($PAGE/download/$TAG-$BUILD/$1)"; }

how() {
  local android=10
  # Older releases needed Android 11 (30).
  [ "$APP" != android ] || ! git show "$AT:androidApp/build.gradle.kts" | grep -q 'minSdk = 30' || android=11
  case "$APP" in
    android) cat <<TEXT
**Download**
- Android $android or newer: $(file FileAgent.apk)

Open it on your phone. If Android asks, allow installs from your browser. After that, updates arrive inside the app.

Also for [Mac]($PAGE?q=%22for+Mac%22) and [Windows]($PAGE?q=%22for+Windows%22).
TEXT
      ;;
    mac) cat <<TEXT
**Download**
- Apple chip (M1 or newer): $(file FileAgent-Mac-Apple-chip.dmg)
- Intel chip: $(file FileAgent-Mac-Intel.dmg)

Not sure? Open the Apple menu, then About This Mac.

**The first time you open it**
1. Open the download and drag File Agent into Applications.
2. Open File Agent. Your Mac says it can't check the app.
3. Go to System Settings, then Privacy & Security, scroll down and choose Open Anyway.

Also for [Android]($PAGE/latest) and [Windows]($PAGE?q=%22for+Windows%22).
TEXT
      ;;
    windows) cat <<TEXT
**Download**
- Windows 10 or 11: $(file FileAgent-Windows.exe)

**The first time you open it**
If you see "Windows protected your PC", choose More info, then Run anyway.

Also for [Android]($PAGE/latest) and [Mac]($PAGE?q=%22for+Mac%22).
TEXT
      ;;
  esac
}

news() {
  local last title pr line range
  last=$({ git tag --list "$TAG-*"; echo "$TAG-$BUILD"; } | sort -uV | grep -B1 -x -- "$TAG-$BUILD" | sed '$d')
  if [ -n "$last" ]; then range=("$last..$AT"); else range=("$AT"); fi # an app's first release: everything so far
  git log --format=%s "${range[@]}" -- "${CODE[@]}" | while read -r title; do
    pr=$(sed -nE 's/.*\(#([0-9]+)\)$/\1/p' <<< "$title")
    line=""
    [ -z "$pr" ] || line=$(gh api "repos/$REPO/pulls/$pr" -q .body | tr -d '\r' | sed -nE "s/^[* ]*What'?s new:[* ]*(.+)/\1/p" | sed -n 1p)
    [ "$line" = none ] || echo "- ${line:-${title% (#*}}"
  done | awk '!seen[$0]++'
}
NEWS=$(news)
NOTES="**What's new**
${NEWS:-- 🛠️ Behind-the-scenes fixes}

$(how)"
echo "$NOTES"
[ "$DO" = publish ] || exit 0

# What the page shows for each file. Its real name stays the same.
declare -A LABEL=(
  [FileAgent.apk]="File Agent for Android (.apk)"
  [FileAgent-play.aab]="Only for Google Play, not for phones (.aab)"
  [mapping.txt]="Only for crash reports (mapping.txt)"
  [FileAgent-Mac-Apple-chip.dmg]="File Agent for Mac, Apple chip (.dmg)"
  [FileAgent-Mac-Intel.dmg]="File Agent for Mac, Intel chip (.dmg)"
  [FileAgent-Windows.exe]="File Agent for Windows (.exe)"
)
UPLOAD=()
for f in "$FILES"/*; do UPLOAD+=("$f#${LABEL[$(basename "$f")]:-$(basename "$f")}"); done

# The Android app looks for its updates in the "latest" release, and the README's APK link points there.
LATEST_FLAG=--latest=false
[ "$APP" != android ] || LATEST_FLAG=--latest
gh release create "$TAG-$BUILD" "${UPLOAD[@]}" --repo "$REPO" --target "$(git rev-parse HEAD)" \
  --title "File Agent for $NAME 1.0.$BUILD" --notes "$NOTES" "$LATEST_FLAG"

LATEST=$(gh api "repos/$REPO/releases/latest" -q .tag_name)
echo "Latest release: $LATEST"
case "$LATEST" in build-*) exit 0 ;; esac
ANDROID=$(gh api "repos/$REPO/releases?per_page=100" -q '[.[] | select((.tag_name | startswith("build-")) and (.draft | not))][0].tag_name')
gh release edit "$ANDROID" --repo "$REPO" --latest
echo "::error::$LATEST had become the latest release. Set it back to $ANDROID."
exit 1
