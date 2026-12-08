"""Publishes stories' pictures and narration to the `stories-media` GitHub release, where the app downloads them.

    python -X utf8 tools/content/publish_story.py 0009 0087    # upload (or replace) these stories' zips
    python -X utf8 tools/content/publish_story.py --check      # is every story of content.db published, unchanged?

The app never carries a story's media: it downloads https://github.com/yorairh/flurai/releases/download/stories-media/
NNNN.zip and checks it against the size and SHA-256 that the pipeline stored in content.db (story.media_zip makes the
same bytes on every build). So publish after building content.db, and again whenever a story's media change.
`stories-media` is a permanent pre-release, separate from the app's v<version> releases: never delete it. Needs `gh`.
"""

from __future__ import annotations

import hashlib
import json
import sqlite3
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_content as bc  # noqa: E402
import story  # noqa: E402

RELEASE = "stories-media"
REPO = "yorairh/flurai"
NOTES = (
    "Pictures and narration for Reading → Stories, one zip per story. The app downloads them from here, "
    "so never delete this release. Published with tools/content/publish_story.py."
)


def gh(*args: str, check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(["gh", *args, "--repo", REPO], capture_output=True, text=True, encoding="utf-8", check=check)


def ensure_release() -> None:
    if gh("release", "view", RELEASE, check=False).returncode != 0:
        gh("release", "create", RELEASE, "--prerelease", "--latest=false", "--title", "Story media", "--notes", NOTES)
        print(f"created release {RELEASE}")


def stories_by_number() -> dict[str, dict]:
    return {f"{s['id']:04d}": s for s in story.load(bc.STORY_DIR)}


def publish(numbers: list[str]) -> None:
    stories = stories_by_number()
    unknown = [n for n in numbers if n not in stories]
    if unknown:
        sys.exit(f"no story file for {', '.join(unknown)}")
    ensure_release()
    with tempfile.TemporaryDirectory() as folder:
        for number in numbers:
            packed = story.media_zip(stories[number], bc.STORY_MEDIA / number)
            path = Path(folder) / f"{number}.zip"
            path.write_bytes(packed)
            gh("release", "upload", RELEASE, str(path), "--clobber")
            print(f"uploaded {path.name}: {len(packed):,} bytes, sha256 {hashlib.sha256(packed).hexdigest()[:12]}…")


def check() -> int:
    """Compares every story of the built content.db with the release; returns the number of problems."""
    db = sqlite3.connect(bc.OUTPUT)
    wanted = {f"{i:04d}.zip": (size, sha) for i, size, sha in db.execute("SELECT id, media_size, media_sha256 FROM story")}
    db.close()
    view = gh("release", "view", RELEASE, "--json", "assets", check=False)
    if view.returncode != 0:
        print(f"release {RELEASE} does not exist: run publish_story.py with the story numbers")
        return len(wanted)
    assets = {a["name"]: a for a in json.loads(view.stdout)["assets"]}
    problems = 0
    for name, (size, sha) in sorted(wanted.items()):
        asset = assets.get(name)
        digest = (asset or {}).get("digest") or ""
        if asset is None:
            print(f"{name}: not published")
        elif asset["size"] != size or (digest and digest != f"sha256:{sha}"):
            print(f"{name}: the published zip differs from content.db (publish it again)")
        else:
            continue
        problems += 1
    if not problems:
        print(f"all {len(wanted)} stories are published and match content.db")
    return problems


if __name__ == "__main__":
    args = sys.argv[1:]
    if args == ["--check"]:
        sys.exit(1 if check() else 0)
    if not args or not all(a.isdigit() for a in args):
        sys.exit(__doc__)
    publish([a.zfill(4) for a in args])
