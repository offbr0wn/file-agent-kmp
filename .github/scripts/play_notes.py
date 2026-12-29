"""Google Play's "What's new" text for the changes between two builds. send_to_testers.py and
release_to_everyone.py both use it. Needs the repo's build-<n> tags, and GH_TOKEN to read PRs.
"""
import os
import re
import subprocess

from whats_new import pr_line

LIMIT = 500
REPO = os.environ.get("GITHUB_REPOSITORY", "offbr0wn/file-agent-kmp")
# What the Android app is made of. The rest of shared/ is only in the Mac and Windows apps.
APP_CODE = ["androidApp", "shared", ":!shared/src/desktopMain", ":!shared/src/desktopTest"]


def play_len(text):
    """Play counts UTF-16 units, so most emoji count as 2 characters."""
    return len(text.encode("utf-16-le")) // 2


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
        ["git", "log", "--format=%s", rng, "--", *APP_CODE],
        capture_output=True, text=True,
    )
    if out.returncode != 0:
        print(f"Could not read the changes ({out.stderr.strip()}). Using a general note.")
        titles = []
    else:
        commits = [t.strip() for t in out.stdout.splitlines() if t.strip()]
        if not commits:
            return None
        titles = [t for t in (pr_line("android", c, REPO) for c in commits) if t]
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
