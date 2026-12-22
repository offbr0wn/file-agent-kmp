#!/usr/bin/env bash
# Which parts of the project a change touches. Reads file names, one per line, and prints name=true or name=false.
# Used by pr-checks.yml (what to check, and what to release after the merge) and ci-doctor.yml (what was never released).
#
#   lint     Kotlin or build files changed: check the code style
#   phone    the Android app needs its checks
#   desktop  the Mac and Windows app needs its tests
#   android, mac, windows    that app gets a new release
#   server, website          that part is deployed
#
# Android, Mac and Windows each have their own pipeline (build-apk.yml, mac-app.yml, windows-app.yml).
# Code in shared/ is in all three apps, so changing it releases all three.
set -euo pipefail
FILES=$(cat)
any() { grep -qE "$1" <<< "$FILES"; }   # some file matches
other() { grep -qvE "$1" <<< "$FILES"; } # some file doesn't match
say() { local name=$1; shift; if "$@"; then echo "$name=true"; else echo "$name=false"; fi; }

NOT_CODE='^(server/|website/|docs/|.*\.md$|\.github/workflows/deploy-website\.yml$)'
DESKTOP_ONLY='desktopApp/|shared/src/desktop(Main|Test)/|\.github/workflows/(mac-app|windows-app|local-ai|desktop-apps)\.yml$|\.github/scripts/release-desktop\.sh$'
# These run the project, but aren't part of any app.
PIPELINE='\.github/workflows/(pr-checks|ci-doctor|tidy-branch|deploy-server)\.yml$|\.github/scripts/what-changed\.sh$'
COMPUTER='shared/src/(commonMain|jvmSharedMain|desktopMain)/|(shared/)?build\.gradle\.kts$|settings\.gradle\.kts$|gradle/|gradle\.properties$|\.github/scripts/release-desktop\.sh$'

say lint other "$NOT_CODE"
say phone other "${NOT_CODE%)}|$DESKTOP_ONLY)"
say desktop any "^(desktopApp/|shared/|$COMPUTER|$PIPELINE|\.github/workflows/(mac|windows)-app\.yml$)"
say android other "${NOT_CODE%)}|$DESKTOP_ONLY|$PIPELINE)"
# desktopApp/ is both apps, except for each one's icon. A change to only their pipeline releases nothing: the app is the same.
say mac any "^(desktopApp/(src/|build\.gradle\.kts$|icons/icon\.icns$)|$COMPUTER)"
say windows any "^(desktopApp/(src/|build\.gradle\.kts$|icons/icon\.ico$)|$COMPUTER)"
say server any '^(server/|\.github/workflows/deploy-server\.yml$)'
say website any '^(website/|\.github/workflows/deploy-website\.yml$)'
