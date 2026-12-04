"""Send the newest Alpha draft to Google for review, with a plain-language "What's new".

Each merge to main uploads a build to the Alpha track as a draft, and build-apk.yml then runs
this script, so every merged build goes to review and reaches testers once Google approves it
(Shashank, 2026-12-04: "every change I make I want available for testers right away").
A new send replaces a build still in review. If there is no draft, it does nothing.

"What's new" is made from the titles of the merged PRs that changed the app (androidApp/ or
shared/) since the last build sent, styled as one short line per change with a fitting emoji
(see EMOJI below). The previous release's notes are kept below the new lines,
because that release may be replaced before testers get it. PR titles are written as plain sentences
("Make AI chat replies short and visual"). A PR can give its own tester-facing line instead: a
line in the PR description starting "What's new:" wins over the title, and "What's new: none"
leaves that PR out (for changes testers won't notice). Play allows 500 characters, so the
oldest lines are dropped first, with a "...and more" line.

Reads the service account JSON from GOOGLE_PLAY_SA. Needs the repo's build-<n> tags (fetch-depth 0).
"""
import json
import os
import re
import subprocess
import sys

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


def changelog(old_code, new_code, previous_notes=""):
    """Bullet list of app changes between two builds, newest first, then the previous notes, at most LIMIT characters."""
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
        titles = [pr_line(t.strip()) for t in out.stdout.splitlines() if t.strip()]
        titles = [t for t in titles if t]
    lines = [styled(t) for t in titles]
    for ln in previous_notes.splitlines():
        ln = styled(ln)
        if ln and ln not in lines and "and more" not in ln:
            lines.append(ln)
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


def call(method, url, **kw):
    r = s.request(method, url, **kw)
    if r.status_code >= 400:
        sys.exit(f"{method} {url.replace(API, '')} -> {r.status_code}\n{r.text}")
    return r.json() if r.text else {}


eid = call("POST", API)["id"]
track = call("GET", f"{API}/{eid}/tracks/{TRACK}")
releases = track.get("releases", [])
draft = next((r for r in releases if r.get("status") == "draft"), None)
if draft is None:
    print("No draft on the Alpha track. Nothing to send.")
    call("DELETE", f"{API}/{eid}")
    sys.exit(0)

new_code = max(int(v) for v in draft["versionCodes"])
sent = [r for r in releases if r.get("status") != "draft"]
old_code = max((int(v) for r in sent for v in r.get("versionCodes", [])), default=None)
previous = next((n["text"] for r in sent for n in r.get("releaseNotes", []) if n.get("language") == LANG), "")
notes = changelog(old_code, new_code, previous)
print(f"Sending build {new_code} ({draft.get('name')}) for review. What's new:\n{notes}")

draft["status"] = "completed"
draft["releaseNotes"] = [{"language": LANG, "text": notes}]
call("PUT", f"{API}/{eid}/tracks/{TRACK}", json={"track": TRACK, "releases": [draft]})
call("POST", f"{API}/{eid}:commit")
print("Sent. Testers get it once Google approves it (usually a few hours).")

summary = os.environ.get("GITHUB_STEP_SUMMARY")
if summary:
    with open(summary, "a", encoding="utf-8") as f:
        f.write(f"## Sent build {new_code} to Alpha testers for review\n\n{notes}\n")
