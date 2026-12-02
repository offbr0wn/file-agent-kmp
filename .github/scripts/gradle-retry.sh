#!/usr/bin/env bash
# Runs ./gradlew with the given arguments. If it fails because a download failed
# (Maven Central busy, HTTP 429/5xx, timeouts, reset connections), it tries again,
# up to 3 times in all. Real failures (a broken test, a compile error) fail at once.
set -uo pipefail

ATTEMPTS=3
LOG=$(mktemp)
NETWORK='(HTTP 429|Too Many Requests|status code 5[0-9][0-9]|Received status code 5|Could not GET|Could not HEAD|Could not download|Could not resolve all (files|dependencies)|Read timed out|Connect timed out|Connection reset|Connection refused|Remote host terminated|SocketException|SocketTimeoutException|UnknownHostException|SSLException|Premature end of Content-Length|Unable to resolve artifact|MavenArtifactFetcher|failed to fetch.*android-all)'

for i in $(seq 1 "$ATTEMPTS"); do
  ./gradlew "$@" 2>&1 | tee "$LOG"
  CODE=${PIPESTATUS[0]}
  if [ "$CODE" -eq 0 ]; then exit 0; fi
  if [ "$i" -lt "$ATTEMPTS" ] && grep -qE "$NETWORK" "$LOG"; then
    WAIT=$((i * 30))
    echo "::warning::A download failed (attempt $i of $ATTEMPTS). Trying again in ${WAIT}s."
    sleep "$WAIT"
    continue
  fi
  exit "$CODE"
done
