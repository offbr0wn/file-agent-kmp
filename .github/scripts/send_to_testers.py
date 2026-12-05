"""Send the newest build to Alpha testers through Google's review, one build at a time.

Shashank, 2026-12-04: every merged change should reach testers right away, but one build at a
time. Sending a build while another is in review cancels that review and starts it again, so a
stream of merges kept anything from getting through. So:

- After each merge to main, build-apk.yml runs this with AAB (and MAPPING) set. If Google is
  not reviewing anything, the build is uploaded and sent straight away.
- If Google is still reviewing an earlier build, Play refuses the send (ERROR_IF_IN_REVIEW) and
  nothing changes. The build waits as a GitHub release (build-<n>, with its .aab and mapping).
- send-to-testers.yml runs this with no AAB (started by build-apk.yml when a build waits, and
  hourly as a backup), retrying every 5 minutes for up to WAIT_MINUTES. It takes the newest GitHub release; if
  Play doesn't have it yet and nothing is in review, it sends it. Builds that waited behind it
  are skipped, since the newest one has all their changes.

"What's new" is made from the titles of the merged PRs that changed the app (androidApp/ or
shared/) since the last build sent, styled as one short line per change with a fitting emoji
(see EMOJI below). Builds go out one at a time, so the last build sent is the one testers already
have, and the notes list exactly what is new for them. A build with no app changes since then
(CI or tooling only) is not sent at all. PR titles are written as plain sentences
("Make AI chat replies short and visual"). A PR can give its own tester-facing line instead: a
line in the PR description starting "What's new:" wins over the title, and "What's new: none"
leaves that PR out (for changes testers won't notice). Play allows 500 characters, so the
oldest lines are dropped first, with a "...and more" line.

Reads the service account JSON from GOOGLE_PLAY_SA, and uses GH_TOKEN to read PRs and download
releases. Needs the repo's build-<n> tags (fetch-depth 0).
"""
import json
import os
import re
import subprocess
import sys
import tempfile
import time

from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PACKAGE = "dev.fileagent.app"
TRACK = "alpha"
LANG = "en-GB"
LIMIT = 500


def play_len(text):
    """Play counts UTF-16 units, so most emoji count as 2 characters."""
    return len(text.encode("utf-16-le")) // 2
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}/edits"


def pr_line(title):
    """The tester-facing line for one squash-merged PR: its "What's new:" line, else its title."""
    m = re.search(r"\(#(\d+)\)$", title)
    clean = re.sub(r"\s*\(#\d+\)$", "", title).strip()
    if not m or not os.environ.get("GH_TOKEN"):
        return clean
    out = subprocess.run(
        ["gh", "api", f"repos/{os.environ.get('GITHUB_REPOSITORY', '')}/pulls/{m.group(1)}", "--jq", ".body"],
        capture_output=True, text=True,
    )
    for line in (out.stdout or "").splitlines():
        found = re.match(r"\s*\**what'?s new:?\**\s*:?\s*(.*)", line, re.IGNORECASE)
        if found and found.group(1).strip():
            said = found.group(1).strip()
            return None if said.lower().rstrip(".") == "none" else said
    return clean


# Release notes style (Shashank, 2026-12-04): one short plain line per change, each starting
# with a fitting emoji, no full stops. A "What's new:" line that already starts with an emoji
# is used as it is; otherwise the first matching emoji below is added.
EMOJI = [
    (r"\bundo\b", "↩️"),
    (r"\b(crash|bug|error|freeze)", "🛠"),
    (r"\b(key|keys|encrypt|privacy|private|secure|security|password|sign.?in)\b", "🔒"),
    (r"\b(ai|chat|repl(y|ies)|model|provider|assistant)\b", "✨"),
    (r"\b(share|sharing)\b", "📤"),
    (r"\b(search)\b", "🔍"),
    (r"\b(nas|network|smb|server|backup|cloud|sync)\b", "🌐"),
    (r"\b(text|font|fonts|phone|phones|screen|readable|dark|theme|look|button|tap)\b", "📱"),
    (r"\b(file|files|folder|folders|filter|filters|sort|grid|tidy|photo|photos)\b", "🗂"),
    (r"\b(fast|faster|speed|battery|smaller)\b", "⚡"),
]
STARTS_WITH_EMOJI = re.compile(r"^[^\w\s(\"'“‘]")


def styled(text):
    """'Make AI chat replies short and visual.' -> '✨ Make AI chat replies short and visual'."""
    text = text.strip().lstrip("•-* ").rstrip(".").strip()
    if not text or STARTS_WITH_EMOJI.match(text):
        return text
    for pattern, emoji in EMOJI:
        if re.search(pattern, text, re.IGNORECASE):
            return f"{emoji} {text}"
    return f"🛠 {text}"


def changelog(old_code, new_code):
    """Lines for the app changes between two builds, newest first, at most LIMIT characters.
    None if no PR in between touched the app."""
    # build-apk.yml runs this before the new build's tag exists, so it passes NEW_REF=HEAD.
    new = os.environ.get("NEW_REF") or f"build-{new_code}"
    rng = f"build-{old_code}..{new}" if old_code else f"{new}~10..{new}"
    out = subprocess.run(
        ["git", "log", "--format=%s", rng, "--", "androidApp", "shared"],
        capture_output=True, text=True,
    )
    if out.returncode != 0:
        print(f"Could not read the changes ({out.stderr.strip()}). Using a general note.")
        titles = []
    else:
        commits = [t.strip() for t in out.stdout.splitlines() if t.strip()]
        if not commits:
            return None
        titles = [t for t in (pr_line(c) for c in commits) if t]
    lines = [styled(t) for t in titles]
    if not lines:
        return "🛠 Small fixes and improvements"
    more = "🛠 And more small fixes"
    while play_len("\n".join(lines)) > LIMIT:
        lines.pop()  # drop the oldest
        if play_len("\n".join(lines + [more])) <= LIMIT:
            lines.append(more)
            break
    return "\n".join(lines)


creds = service_account.Credentials.from_service_account_info(
    json.loads(os.environ["GOOGLE_PLAY_SA"]),
    scopes=["https://www.googleapis.com/auth/androidpublisher"],
)
s = AuthorizedSession(creds)
UPLOAD = API.replace("/androidpublisher/v3/", "/upload/androidpublisher/v3/")
REPO = os.environ.get("GITHUB_REPOSITORY", "offbr0wn/file-agent-kmp")


def call(method, url, ok_in_review=False, **kw):
    r = s.request(method, url, timeout=600, **kw)
    if r.status_code >= 400:
        if ok_in_review and "review" in r.text.lower():
            print(r.text)
            return None
        sys.exit(f"{method} {url.replace(API, '').replace(UPLOAD, '')} -> {r.status_code}\n{r.text}")
    return r.json() if r.text else {}


def newest_release():
    """(build number, its assets by name) for the newest build-<n> GitHub release."""
    out = subprocess.run(["gh", "api", f"repos/{REPO}/releases/latest"], capture_output=True, text=True)
    rel = json.loads(out.stdout or "{}")
    tag = rel.get("tag_name", "")
    if not tag.startswith("build-"):
        sys.exit(f"No build release found ({tag or out.stderr.strip()}).")
    return int(tag.removeprefix("build-")), {a["name"]: a["id"] for a in rel.get("assets", [])}


def download(asset_id, path):
    with open(path, "wb") as f:
        got = subprocess.run(
            ["gh", "api", "-H", "Accept: application/octet-stream", f"repos/{REPO}/releases/assets/{asset_id}"],
            stdout=f, stderr=subprocess.PIPE, text=False,
        )
    if got.returncode != 0:
        sys.exit(f"Could not download {path}: {got.stderr.decode().strip()}")
    return path


def attempt():
    """One try at sending the newest build. Returns (message, notes); message is None when
    Google is still reviewing an earlier build, so nothing was sent."""
    if os.environ.get("AAB"):
        code, aab, mapping, assets = int(os.environ["BUILD"]), os.environ["AAB"], os.environ.get("MAPPING"), None
    else:
        code, assets = newest_release()
        aab = mapping = None
        if "FileAgent-play.aab" not in assets:
            sys.exit(f"build-{code} has no Play bundle.")

    eid = call("POST", API)["id"]
    track = call("GET", f"{API}/{eid}/tracks/{TRACK}")
    sent = [r for r in track.get("releases", []) if r.get("status") != "draft"]
    old_code = max((int(v) for r in sent for v in r.get("versionCodes", [])), default=None)
    if old_code and code <= old_code:
        print(f"Play already has build {old_code}, so build {code} has nothing new to send.")
        call("DELETE", f"{API}/{eid}")
        sys.exit(0)

    notes = changelog(old_code, code)
    if notes is None:
        print(f"Build {code} has no app changes since build {old_code}, which testers have. Not sending it.")
        call("DELETE", f"{API}/{eid}")
        sys.exit(0)

    if assets is not None:
        folder = tempfile.mkdtemp()
        aab = download(assets["FileAgent-play.aab"], os.path.join(folder, "FileAgent-play.aab"))
        if "mapping.txt" in assets:
            mapping = download(assets["mapping.txt"], os.path.join(folder, "mapping.txt"))

    print(f"Uploading build {code}. What's new:\n{notes}")

    with open(aab, "rb") as f:
        call("POST", f"{UPLOAD}/{eid}/bundles", params={"uploadType": "media"},
             headers={"Content-Type": "application/octet-stream"}, data=f)
    if mapping and os.path.exists(mapping):
        # R8 renames the code. Play uses this file to turn crash reports back into real names.
        with open(mapping, "rb") as f:
            call("POST", f"{UPLOAD}/{eid}/apks/{code}/deobfuscationFiles/proguard", params={"uploadType": "media"},
                 headers={"Content-Type": "application/octet-stream"}, data=f)
    release = {"name": f"1.0.{code}", "versionCodes": [str(code)], "status": "completed",
               "releaseNotes": [{"language": LANG, "text": notes}]}
    call("PUT", f"{API}/{eid}/tracks/{TRACK}", json={"track": TRACK, "releases": [release]})

    if call("POST", f"{API}/{eid}:commit", ok_in_review=True,
            params={"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"}) is None:
        call("DELETE", f"{API}/{eid}")
        print(f"Google is still reviewing an earlier build, so build {code} waits.")
        return None, notes, code
    return f"Sent build {code} to Alpha testers. They get it once Google approves it (usually under an hour).", notes, code


# GitHub's hourly schedule only fires every few hours on this repo, so a build that waited
# behind a review could sit for hours. With WAIT_MINUTES set (send-to-testers.yml), keep trying
# every 5 minutes until the review is done. Each try takes the newest build again.
deadline = time.time() + 60 * int(os.environ.get("WAIT_MINUTES") or 0)
while True:
    message, notes, code = attempt()
    if message or time.time() + 300 > deadline:
        break
    time.sleep(300)
if message is None:
    message = (f"Google is still reviewing an earlier build, so build {code} waits. "
               "The Send to testers run sends the newest build once that review is done.")
    if os.environ.get("AAB") and os.environ.get("GH_TOKEN"):
        # Start a Send to testers run that keeps checking until the review is done.
        out = subprocess.run(["gh", "workflow", "run", "send-to-testers.yml", "--repo", REPO, "--ref", "main"],
                             capture_output=True, text=True)
        print(out.stdout + out.stderr if out.returncode else "Started Send to testers to send it after the review.")
print(message)

summary = os.environ.get("GITHUB_STEP_SUMMARY")
if summary:
    with open(summary, "a", encoding="utf-8") as f:
        f.write(f"## Play: build {code}\n\n{message}\n\nWhat's new:\n\n{notes}\n")
