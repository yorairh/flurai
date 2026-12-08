"""Fetches a Global Storybooks story for Reading's Stories tab: its text, pictures and narration.

    python -X utf8 tools/content/fetch_story.py 0087

Downloads the Japanese and English text (GitHub: global-asp/global-asp ja/, global-asp/asp-source en/), the
pictures (global-asp/gsn-imagebank) and the Japanese narration (globalstorybooks.net), keeps them in .cache,
puts the media in tools/content/stories/media/<id>/ and the cover picture in the app's
assets/story_covers/<id>.jpg, and writes a draft tools/content/stories/<id>-<slug>.json
(unless one exists) with the pages, their English and the credits. Finish the draft by hand: split every page into
`words`, set `jlpt` and write the `questions` (see story.py). File 01 of the pictures and audio is the cover/title;
02 onwards are the pages in order. Stdlib only.
"""

from __future__ import annotations

import json
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
CACHE = HERE / ".cache" / "stories"
STORIES = HERE / "stories"
MEDIA = STORIES / "media"
COVERS = HERE.parent.parent / "app" / "src" / "main" / "assets" / "story_covers"
API = "https://api.github.com/repos/global-asp/{repo}/contents/{path}"
RAW = "https://raw.githubusercontent.com/global-asp/{repo}/master/{path}"
IMAGE = "https://raw.githubusercontent.com/global-asp/gsn-imagebank/master/{id}/{n:02d}.jpg"
AUDIO = "https://globalstorybooks.net/media/audio/ja/{id}/mp3/{n:02d}.mp3"
SITE = "https://global-asp.github.io/storybooks-japan/stories/ja/{id}"


def download(url: str, name: str) -> bytes:
    """The cached bytes of [url], downloading them on first use."""
    path = CACHE / name
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        print(f"  downloading {url}", flush=True)
        request = urllib.request.Request(url, headers={"User-Agent": "FluRai-content-pipeline"})
        with urllib.request.urlopen(request) as response:
            path.write_bytes(response.read())
    return path.read_bytes()


def source_file(repo: str, folder: str, story: str) -> tuple[str, str]:
    """(file name, text) of the story's Markdown in [repo]/[folder]."""
    listing = json.loads(download(API.format(repo=repo, path=folder), f"{repo}-{folder}.json"))
    (name,) = [f["name"] for f in listing if f["name"].startswith(story + "_")]
    text = download(RAW.format(repo=repo, path=f"{folder}/{urllib.parse.quote(name)}"), f"{story}/{folder}.md")
    return name, text.decode("utf-8")


def parse_markdown(text: str) -> tuple[str, list[str], dict[str, str]]:
    """(title, pages, metadata) of a Global Storybooks Markdown story: `# title`, `##` page breaks, `* Key: value` credits."""
    title, pages, meta, current = "", [], {}, None
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("# "):
            title = line[2:].strip()
        elif line == "##":
            if current is not None:
                pages.append(current)
            current = ""
        elif line.startswith("* ") and ":" in line:
            key, value = line[2:].split(":", 1)
            meta[key.strip().lower()] = value.strip()
        elif line and current is not None:
            current = f"{current} {line}".strip() if current else line
    if current:
        pages.append(current)
    return title, [p for p in pages if p], meta


def media(story: str, count: int) -> None:
    """Copies pictures and narration 01..count to stories/media/<story>/ (they reach the app as a download, see
    publish_story.py), and the cover picture 01.jpg to the app's assets/story_covers/<story>.jpg."""
    target = MEDIA / story
    target.mkdir(parents=True, exist_ok=True)
    for n in range(1, count + 1):
        (target / f"{n:02d}.jpg").write_bytes(download(IMAGE.format(id=story, n=n), f"{story}/{n:02d}.jpg"))
        (target / f"{n:02d}.mp3").write_bytes(download(AUDIO.format(id=story, n=n), f"{story}/{n:02d}.mp3"))
    COVERS.mkdir(parents=True, exist_ok=True)
    (COVERS / f"{story}.jpg").write_bytes((target / "01.jpg").read_bytes())


def main(story: str) -> None:
    ja_name, ja_text = source_file("global-asp", "ja", story)
    en_name, en_text = source_file("asp-source", "en", story)
    title, pages, ja_meta = parse_markdown(ja_text)
    title_en, pages_en, en_meta = parse_markdown(en_text)
    if len(pages) != len(pages_en):
        sys.exit(f"{story}: {len(pages)} Japanese pages but {len(pages_en)} English ones")
    media(story, len(pages) + 1)
    slug = re.sub(r"^\d+_|\.md$", "", en_name)
    draft = STORIES / f"{story}-{slug}.json"
    if draft.exists():
        print(f"{draft.name} exists; media refreshed, draft not rewritten")
        return
    STORIES.mkdir(exist_ok=True)
    entry = {
        "id": int(story),
        "title": title,
        "titleEn": title_en,
        "jlpt": 5,
        "source": SITE.format(id=story),
        "license": ja_meta.get("license", "").strip("[]").replace("-", " "),
        "credits": {
            "text": ja_meta.get("text", ""),
            "illustration": ja_meta.get("illustration", ""),
            "translation": ja_meta.get("translation", ""),
            "narration": "Global Storybooks",
        },
        "cover": {"image": "01.jpg", "audio": "01.mp3"},
        "pages": [
            {"image": f"{n + 2:02d}.jpg", "audio": f"{n + 2:02d}.mp3", "text": jp, "en": en, "words": [jp]}
            for n, (jp, en) in enumerate(zip(pages, pages_en))
        ],
        "questions": [],
    }
    draft.write_text(json.dumps(entry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {draft.relative_to(HERE)}: split the pages into words and add questions")


if __name__ == "__main__":
    if len(sys.argv) != 2 or not sys.argv[1].isdigit():
        sys.exit("usage: fetch_story.py <story number, e.g. 0087>")
    main(sys.argv[1].zfill(4))
