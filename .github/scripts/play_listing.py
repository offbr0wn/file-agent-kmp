"""Send the store listing in play-listing/<lang>/ to Google Play.

Text: title.txt, short_description.txt, full_description.txt, and video.txt (a YouTube link, optional).
Images: images/<type>/ for each Play image type (phoneScreenshots, featureGraphic, ...), sent in file name order.
A type is only replaced when its files differ from what Play has.

Reads the service account JSON from GOOGLE_PLAY_SA. Never cancels changes already in review.
"""
import hashlib
import json
import os
import pathlib
import sys

from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PACKAGE = "dev.fileagent.app"
LANG = "en-GB"
LIMITS = {"title": 30, "shortDescription": 80, "fullDescription": 4000}
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}/edits"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}/edits"
IMAGE_TYPES = ["phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots", "featureGraphic", "icon"]

root = pathlib.Path(__file__).resolve().parents[2] / "play-listing" / LANG
listing = {
    "title": (root / "title.txt").read_text(encoding="utf-8").strip(),
    "shortDescription": (root / "short_description.txt").read_text(encoding="utf-8").strip(),
    "fullDescription": (root / "full_description.txt").read_text(encoding="utf-8").strip(),
}
video = root / "video.txt"
if video.exists():
    listing["video"] = video.read_text(encoding="utf-8").strip()
for key, limit in LIMITS.items():
    if len(listing[key]) > limit:
        sys.exit(f"{key} is {len(listing[key])} characters, over the {limit} limit.")

creds = service_account.Credentials.from_service_account_info(
    json.loads(os.environ["GOOGLE_PLAY_SA"]),
    scopes=["https://www.googleapis.com/auth/androidpublisher"],
)
s = AuthorizedSession(creds)


def call(method, url, **kw):
    r = s.request(method, url, **kw)
    if r.status_code >= 400:
        print(f"{method} {url.replace(API, '')} -> {r.status_code}\n{r.text}")
        return None
    return r.json() if r.text else {}


edit = call("POST", API)
if edit is None:
    sys.exit("Could not open an edit.")
eid = edit["id"]

current = call("GET", f"{API}/{eid}/listings/{LANG}") or {}
changed = [k for k in listing if current.get(k, "").strip() != listing[k]]


def local_images(kind):
    folder = root / "images" / kind
    return sorted(folder.glob("*.png")) + sorted(folder.glob("*.jpg")) if folder.is_dir() else []


image_changes = {}
for kind in IMAGE_TYPES:
    files = local_images(kind)
    if not files:
        continue
    on_play = (call("GET", f"{API}/{eid}/listings/{LANG}/{kind}") or {}).get("images", [])
    want = [hashlib.sha256(f.read_bytes()).hexdigest() for f in files]
    if [i.get("sha256") for i in on_play] != want:
        image_changes[kind] = files

if not changed and not image_changes:
    print("The listing on Play already matches. Nothing to send.")
    call("DELETE", f"{API}/{eid}")
    sys.exit(0)
print("Changing:", ", ".join(changed + list(image_changes)))

if changed and call("PATCH", f"{API}/{eid}/listings/{LANG}", json={"language": LANG, **listing}) is None:
    call("DELETE", f"{API}/{eid}")
    sys.exit("Could not update the listing.")

for kind, files in image_changes.items():
    if call("DELETE", f"{API}/{eid}/listings/{LANG}/{kind}") is None:
        call("DELETE", f"{API}/{eid}")
        sys.exit(f"Could not clear {kind}.")
    for f in files:
        mime = "image/png" if f.suffix == ".png" else "image/jpeg"
        url = f"{UPLOAD}/{eid}/listings/{LANG}/{kind}"
        if call("POST", url, params={"uploadType": "media"}, data=f.read_bytes(), headers={"Content-Type": mime}) is None:
            call("DELETE", f"{API}/{eid}")
            sys.exit(f"Could not upload {f.name} to {kind}.")
    print(f"Uploaded {len(files)} to {kind}.")

# ERROR_IF_IN_REVIEW: if an update is already in review, fail instead of cancelling it.
done = call("POST", f"{API}/{eid}:commit", params={"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"})
if done is None:
    call("DELETE", f"{API}/{eid}")
    sys.exit("Play did not accept the change. If an update is in review, run this again once that review is done.")
print("Sent to Google Play for review.")
