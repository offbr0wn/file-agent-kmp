"""Release the version testers have to everyone on Google Play.

Shashank, 2026-12-29: "Always. Release the android fixes" to everyone, without asking each time.
A version goes public when all of this is true:
- Testers (Alpha) can install it, so Google has already approved it once.
- Its build is at least SOAK_HOURS old, which leaves time to notice a bad one.
- It is newer than the public version, and the public release isn't halted or part-way.
- Google isn't reviewing anything. Sending then would restart that review, so Play is asked to
  refuse it (ERROR_IF_IN_REVIEW) and the next run tries again.

To stop it, set the repository variable PUBLIC_RELEASES to "off" or disable the workflow.

GOOGLE_PLAY_SA needs the Play Console permission "Release to production, exclude devices, and use
Play App Signing". Without it Play answers 403 and nothing is sent. DRY_RUN=1 checks everything
with Play but sends nothing.
"""
import json
import os
import subprocess
import sys
from datetime import datetime, timedelta, timezone

from play_notes import REPO, changelog

PACKAGE = "dev.fileagent.app"
LANG = "en-GB"
SOAK_HOURS = 12
APP = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
PUBLISHED = "RELEASE_LIFECYCLE_STATE_PUBLISHED"


def newest(releases):
    """The highest version code among Play's release summaries, with its state."""
    found = [(int(a["versionCode"]), r["releaseLifecycleState"]) for r in releases for a in r.get("activeArtifacts", [])]
    return max(found, default=(0, None))


def why_wait(testers, public, public_track, built, now):
    """Why the testers' version shouldn't go public now, or None when it should.
    testers and public are Play's release summaries, public_track the production track's releases."""
    code, state = newest(testers)
    public_code, public_state = newest(public)
    if not code or state != PUBLISHED:
        return "Testers can't install the newest version yet."
    if public_code >= code:
        return f"Build {public_code} is the newest public version already (state {public_state})."
    if any(r.get("status") in ("halted", "inProgress") for r in public_track):
        return "The public release is halted or part-way, so a person decides what happens next."
    if now - built < timedelta(hours=SOAK_HOURS):
        return f"Build {code} is less than {SOAK_HOURS} hours old."
    return None


def built_at(code):
    out = subprocess.run(["gh", "api", f"repos/{REPO}/releases/tags/build-{code}", "--jq", ".published_at"],
                         capture_output=True, text=True)
    if out.returncode != 0:
        sys.exit(f"Could not read when build {code} was made. {out.stderr.strip()}")
    return datetime.fromisoformat(out.stdout.strip().replace("Z", "+00:00"))


def main():
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account

    if os.environ.get("PUBLIC_RELEASES", "").lower() == "off":
        return "Public releases are switched off (repository variable PUBLIC_RELEASES)."
    s = AuthorizedSession(service_account.Credentials.from_service_account_info(
        json.loads(os.environ["GOOGLE_PLAY_SA"]), scopes=["https://www.googleapis.com/auth/androidpublisher"]))

    def call(method, url, **kw):
        r = s.request(method, url, timeout=120, **kw)
        if r.status_code >= 400:
            sys.exit(f"{method} {url.removeprefix(APP)} -> {r.status_code}\n{r.text}")
        return r.json() if r.text else {}

    testers = call("GET", f"{APP}/tracks/alpha/releases").get("releases", [])
    public = call("GET", f"{APP}/tracks/production/releases").get("releases", [])
    code, public_code = newest(testers)[0], newest(public)[0]
    edit = f"{APP}/edits/{call('POST', f'{APP}/edits')['id']}"
    sent = False
    try:
        track = call("GET", f"{edit}/tracks/production").get("releases", [])
        built = built_at(code) if code else datetime.now(timezone.utc)
        wait = why_wait(testers, public, track, built, datetime.now(timezone.utc))
        if wait:
            return wait
        notes = changelog(public_code, code)
        if notes is None:
            return f"Build {code} changes nothing in the app since build {public_code}, which is public."
        call("PUT", f"{edit}/tracks/production", json={"track": "production", "releases": [{
            "name": f"1.0.{code}", "versionCodes": [str(code)], "status": "completed",
            "releaseNotes": [{"language": LANG, "text": notes}]}]})
        dry = bool(os.environ.get("DRY_RUN"))
        r = s.post(f"{edit}:validate" if dry else f"{edit}:commit", timeout=120,
                   params={} if dry else {"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"})
        if r.status_code == 403:
            return ("Not sent: the Play service account may not release to production. In Play Console, Users and "
                    "permissions, give it \"Release to production, exclude devices, and use Play App Signing\".")
        if r.status_code >= 400:
            if "review" in r.text.lower():
                return f"Google is reviewing something else, so build {code} waits for the next run."
            sys.exit(f"Play refused build {code}: {r.status_code}\n{r.text}")
        sent = not dry
        done = "Play accepts" if dry else "Sent to Google for everyone:"
        return f"{done} build {code}.\n\nWhat's new:\n\n{notes}"
    finally:
        if not sent:
            s.delete(edit, timeout=120)


if __name__ == "__main__":
    message = main()
    print(message)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as f:
            f.write(f"## Google Play, everyone\n\n{message}\n")
