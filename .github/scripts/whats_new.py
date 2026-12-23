"""The "What's new" line of a merged PR, for one app. release.sh (GitHub releases) and send_to_testers.py (Google Play)
both use this, so the two always say the same.

A PR description can have:
  What's new: <line>                    every app the PR changes
  What's new on Android: <line>         only the Android app
  What's new on Mac and Windows: <line> only the computer apps (or only "on Mac", "on Windows")
"none" leaves the PR out, and without any of these the PR's title is used.

Android's notes never mention the Mac and Windows apps (Shashank, 2026-12-23). Code in shared/ releases all three apps,
so a line or title about the computer apps is left out of Android's. An "on Android" line is always used as it is.

  whats_new.py <android|mac|windows> "<commit title>"    prints the line, or nothing. Needs GH_TOKEN and REPO.
"""
import os
import re
import subprocess
import sys

LINE = re.compile(r"[\s*]*what['’]?s new(?:\s+(?:on|for)\s+([a-z ,&]+?))?\s*\**\s*:[\s*]*(.+)", re.IGNORECASE)
ABOUT_COMPUTERS = re.compile(r"\b(mac|macs|macos|windows|desktop|computers?|pc|pcs)\b", re.IGNORECASE)


def line_for(app, title, body):
    """The line for this app, or None when the PR has nothing to say to its users."""
    found = [((m.group(1) or "").lower(), m.group(2).strip()) for m in map(LINE.match, (body or "").splitlines()) if m]
    own = [said for apps, said in found if app in re.findall(r"[a-z]+", apps)]
    shared = [said for apps, said in found if not apps]
    if own:
        said = own[0]
    elif shared:
        said = shared[0]
    elif found:
        return None  # only written for another app
    else:
        said = re.sub(r"\s*\(#\d+\)$", "", title).strip()
    if said.lower().rstrip(".") == "none":
        return None
    if app == "android" and not own and ABOUT_COMPUTERS.search(said):
        return None
    return said


def pr_line(app, title, repo):
    """The same for a squash-merged commit, whose title ends with its PR number."""
    pr = re.search(r"\(#(\d+)\)$", title)
    body = ""
    if pr and os.environ.get("GH_TOKEN"):
        out = subprocess.run(["gh", "api", f"repos/{repo}/pulls/{pr.group(1)}", "--jq", ".body"], capture_output=True, text=True)
        if out.returncode == 0:
            body = out.stdout
        else:
            print(f"Could not read PR {pr.group(1)}, using its title. {out.stderr.strip()}", file=sys.stderr)
    return line_for(app, title, body)


if __name__ == "__main__":
    line = pr_line(sys.argv[1], sys.argv[2], os.environ["REPO"])
    if line:
        print(line)
