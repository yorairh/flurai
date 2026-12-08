"""Publishes Reading's stories on the `media` release of yorairh/flurai-stories, where the app finds and downloads them.

    python -X utf8 tools/content/publish_story.py 0009 0087    # upload these stories' media and cover, then the preview catalog
    python -X utf8 tools/content/publish_story.py --live       # after the user approved: the preview catalog goes live
    python -X utf8 tools/content/publish_story.py --check      # is everything published and the same as the build?

What is on the release:
- NNNN.zip: a story's pictures and narration (story.media_zip, the same bytes on every build). The app downloads it
  and checks it against the size and SHA-256 in the catalog.
- NNNN.jpg: a story's cover (its media/NNNN/01.jpg), shown on the story's card before anything is downloaded.
- stories-preview.json: the catalog (story.catalog) as built, read by debug builds and test builds
  (`./gradlew assembleRelease -PstoriesPreview`), so a new story is tested on a phone first.
- stories.json: the catalog every released app reads. `--live` copies the preview over it.

The app carries no story, so a new story reaches every installed app without a new APK: build content (which checks
the stories and writes flurai-stories' catalog.json), publish, test, go live. Each story of the published catalog gets
a `minVersion`: the oldest app version from which every released version knows all its words (their content.db and
dictionary.db, read from this repository's v* tags), so an older app never lists a story it cannot look words up in.
`media` is a permanent pre-release, the only place the app gets stories from: never delete it. Needs `gh` and `git lfs`.
"""

from __future__ import annotations

import hashlib
import json
import re
import sqlite3
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_content as bc  # noqa: E402
import story  # noqa: E402

RELEASE = story.RELEASE
REPO = story.GITHUB
PREVIEW = "stories-preview.json"
LIVE = "stories.json"
ROOT = HERE.parent.parent
GRADLE = "app/build.gradle.kts"
CONTENT_DB = "app/src/main/assets/content.db"
DICTIONARY_DB = "app/src/main/assets/dictionary.db"
WORDS_CACHE = bc.CACHE / "app_words"
NOTES = (
    "FluRai's Reading → Stories: the story catalog (stories.json, and stories-preview.json for test builds), and each "
    "story's pictures and narration (NNNN.zip) and cover (NNNN.jpg). The app reads and downloads them from here, so "
    "never delete this release. Published with tools/content/publish_story.py of yorairh/flurai."
)


def gh(*args: str, check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(["gh", *args, "--repo", REPO], capture_output=True, text=True, encoding="utf-8", check=check)


def git(*args: str, binary: bool = False, stdin: bytes | None = None):
    done = subprocess.run(["git", *args], cwd=ROOT, input=stdin, capture_output=True, check=True)
    return done.stdout if binary else done.stdout.decode("utf-8")


def ensure_release() -> None:
    if gh("release", "view", RELEASE, check=False).returncode != 0:
        gh("release", "create", RELEASE, "--prerelease", "--latest=false", "--title", "Stories", "--notes", NOTES)
        print(f"created release {RELEASE}")


def version_code(gradle: str) -> int:
    return int(re.search(r"versionCode\s*=\s*(\d+)", gradle).group(1))


def db_word_ids(content: Path, dictionary: Path) -> set[int]:
    ids = set()
    for path, query in ((content, "SELECT id FROM word"), (dictionary, "SELECT id FROM entry")):
        db = sqlite3.connect(path)
        ids |= {row[0] for row in db.execute(query)}
        db.close()
    return ids


def tag_word_ids(tag: str) -> set[int]:
    """The word ids of the content.db and dictionary.db that version [tag] shipped (cached)."""
    cached = WORDS_CACHE / f"{tag}.txt"
    if cached.exists():
        return {int(line) for line in cached.read_text().split()}
    with tempfile.TemporaryDirectory() as folder:
        content, dictionary = Path(folder) / "content.db", Path(folder) / "dictionary.db"
        content.write_bytes(git("show", f"{tag}:{CONTENT_DB}", binary=True))
        pointer = git("show", f"{tag}:{DICTIONARY_DB}", binary=True)
        dictionary.write_bytes(git("lfs", "smudge", DICTIONARY_DB, binary=True, stdin=pointer))
        ids = db_word_ids(content, dictionary)
    WORDS_CACHE.mkdir(parents=True, exist_ok=True)
    cached.write_text("\n".join(map(str, sorted(ids))))
    return ids


def app_versions() -> list[tuple[int, set[int]]]:
    """(versionCode, word ids) of every released version that reads the catalog, then of the version being built
    (this checkout's databases), which counts as the next release."""
    released = []
    for tag in git("tag", "--list", "v*").split():
        code = version_code(git("show", f"{tag}:{GRADLE}"))
        if code >= story.CATALOG_FIRST_VERSION:
            released.append((code, tag))
    versions = [(code, tag_word_ids(tag)) for code, tag in sorted(released)]
    newest = max([code for code, _ in released], default=0)
    current = max(version_code((ROOT / GRADLE).read_text(encoding="utf-8")), newest + 1)
    versions.append((current, db_word_ids(bc.OUTPUT, bc.OUTPUT.with_name("dictionary.db"))))
    return versions


def published_catalog() -> dict:
    """The built catalog (flurai-stories' catalog.json, as the pipeline wrote it) with every story's minVersion."""
    built = json.loads(story.CATALOG.read_text(encoding="utf-8"))
    versions = app_versions()
    for entry in built["stories"]:
        lowest = story.min_version(story.word_ids(entry), versions)
        features = story.story_features(entry)
        entry["minVersion"] = max([lowest] + [story.FEATURE_VERSIONS[f] for f in features])
    return built


def cover_bytes(entry: dict) -> bytes:
    """The cover picture of a story (file or catalog entry): its cover image in media/NNNN/."""
    return (story.MEDIA / f"{entry['id']:04d}" / entry["cover"]["image"]).read_bytes()


def upload(path: Path) -> None:
    gh("release", "upload", RELEASE, str(path), "--clobber")


def publish(numbers: list[str]) -> None:
    stories = {f"{s['id']:04d}": s for s in story.load(story.STORIES)}
    unknown = [n for n in numbers if n not in stories]
    if unknown:
        sys.exit(f"no story file for {', '.join(unknown)}")
    catalog = published_catalog()
    built = {f"{s['id']:04d}" for s in catalog["stories"]}
    if set(stories) != built:
        sys.exit(f"{story.CATALOG} does not match the story files: run build_content.py first")
    ensure_release()
    with tempfile.TemporaryDirectory() as folder:
        for number in numbers:
            packed = story.media_zip(stories[number], story.MEDIA / number)
            path = Path(folder) / f"{number}.zip"
            path.write_bytes(packed)
            upload(path)
            print(f"uploaded {path.name}: {len(packed):,} bytes, sha256 {hashlib.sha256(packed).hexdigest()[:12]}…")
            cover = Path(folder) / f"{number}.jpg"
            cover.write_bytes(cover_bytes(stories[number]))
            upload(cover)
            print(f"uploaded {cover.name}")
        # The catalog goes last, so it never names a story whose media are not there yet.
        path = Path(folder) / PREVIEW
        path.write_bytes(story.dump_catalog(catalog).encode("utf-8"))
        upload(path)
    for entry in catalog["stories"]:
        print(f"  {entry['id']:04d} {entry['title']}: from app version {entry['minVersion']}")
    print(f"uploaded {PREVIEW}; test it with a preview build, then run publish_story.py --live")


def download(name: str) -> str | None:
    with tempfile.TemporaryDirectory() as folder:
        done = gh("release", "download", RELEASE, "--pattern", name, "--dir", folder, check=False)
        path = Path(folder) / name
        return path.read_text(encoding="utf-8") if done.returncode == 0 and path.exists() else None


def go_live() -> None:
    preview = download(PREVIEW)
    if preview is None:
        sys.exit(f"{PREVIEW} is not published yet")
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / LIVE
        path.write_bytes(preview.encode("utf-8"))
        upload(path)
    print(f"{LIVE} is now the preview catalog: {len(json.loads(preview)['stories'])} stories, live in every app")


def check() -> int:
    """Compares the release with the build; returns the number of problems."""
    view = gh("release", "view", RELEASE, "--json", "assets", check=False)
    if view.returncode != 0:
        print(f"release {RELEASE} does not exist: run publish_story.py with the story numbers")
        return 1
    assets = {a["name"]: a for a in json.loads(view.stdout)["assets"]}
    catalog = published_catalog()
    problems = 0

    def same(name: str, size: int, sha: str) -> bool:
        asset = assets.get(name)
        digest = (asset or {}).get("digest") or ""
        return asset is not None and asset["size"] == size and (not digest or digest == f"sha256:{sha}")

    for entry in catalog["stories"]:
        number = f"{entry['id']:04d}"
        if not same(f"{number}.zip", entry["mediaSize"], entry["mediaSha256"]):
            print(f"{number}.zip: not published, or different from the build (publish {number} again)")
            problems += 1
        cover = cover_bytes(entry)
        if not same(f"{number}.jpg", len(cover), hashlib.sha256(cover).hexdigest()):
            print(f"{number}.jpg: not published, or different from the build (publish {number} again)")
            problems += 1
    text = story.dump_catalog(catalog)
    preview, live = download(PREVIEW), download(LIVE)
    if preview != text:
        print(f"{PREVIEW}: not the built catalog (publish the changed stories again)")
        problems += 1
    if live != preview:
        print(f"note: {LIVE} is not the preview yet; run --live once the user has approved the preview")
    if not problems:
        print(f"all {len(catalog['stories'])} stories are published and match the build")
    return problems


if __name__ == "__main__":
    args = sys.argv[1:]
    if args == ["--check"]:
        sys.exit(1 if check() else 0)
    if args == ["--live"]:
        go_live()
        sys.exit(0)
    if not args or not all(a.isdigit() for a in args):
        sys.exit(__doc__)
    publish([a.zfill(4) for a in args])
