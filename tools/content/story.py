"""Reading's stories: loading, checking and turning the story files into the story catalog.

The stories live in their own repository, yorairh/flurai-stories, checked out next to this one (`REPO`, or the folder
in the FLURAI_STORIES environment variable): one file per story in stories/NNNN-slug.json, named after its Global
Storybooks number, and its pictures and narration in media/NNNN/ (fetch_story.py writes the draft and the media; 01 is
the cover and title). Nothing of a story is in the app. The pipeline checks the stories against the words it builds and
writes the `catalog` (catalog.json in that repository); publish_story.py uploads it, with every story's media packed
by `media_zip` into NNNN.zip and its cover NNNN.jpg, to the `media` release of flurai-stories, where the app reads the
catalog and downloads a story's media, checking them against the story's `mediaSize`/`mediaSha256`. The pipeline fails
on any problem found by `problems`, so a broken story is never published. Stdlib only.

A story has a `cover` and `pages`, each with a picture, a narration file, the Japanese `text`, its English `en` and
`words`: the text split into segments, each a plain string (particles, punctuation) or [surface, dictionary form]
for a word the learner can look up. The dictionary form is how the word is listed (読む for 読んで), so inflected
words resolve even though the app's Lexicon has no deconjugation. Questions are multiple choice in Japanese with
their English (`promptEn`, `optionsEn`) and a `why` for every wrong option; their ids never change.
"""

from __future__ import annotations

import hashlib
import io
import json
import os
import re
import zipfile
from pathlib import Path

# The flurai-stories checkout: next to this repository unless FLURAI_STORIES names another folder.
REPO = Path(os.environ.get("FLURAI_STORIES") or Path(__file__).resolve().parents[3] / "flurai-stories")
STORIES = REPO / "stories"
MEDIA = REPO / "media"
CATALOG = REPO / "catalog.json"  # the built catalog, without minVersion
GITHUB = "yorairh/flurai-stories"
RELEASE = "media"  # the release the app reads; never delete it
RELEASE_URL = f"https://github.com/{GITHUB}/releases/download/{RELEASE}"

LICENSES = ("CC BY 3.0", "CC BY 4.0", "CC BY NC 3.0", "CC BY NC 4.0")
CREDIT_KEYS = ("text", "illustration", "translation", "narration")
LEVELS = (1, 2, 3, 4, 5)


def load(directory: Path) -> list[dict]:
    """Every story, in file name order."""
    stories = []
    for path in sorted(directory.glob("*.json")):
        story = json.loads(path.read_text(encoding="utf-8"))
        story["_file"] = path.name
        stories.append(story)
    return stories


def _text(value) -> bool:
    return isinstance(value, str) and value.strip() != ""


def segment_text(segment) -> str:
    return segment if isinstance(segment, str) else segment[0]


def _media_problems(name: str, item: dict, folder: Path | None) -> list[str]:
    out = []
    for key, ext in (("image", ".jpg"), ("audio", ".mp3")):
        file = item.get(key)
        if not _text(file) or not file.endswith(ext):
            out.append(f"{name}: needs an {key} file ending in {ext}")
        elif folder is not None and not (folder / file).is_file():
            out.append(f"{name}: {key} {file} is missing from {folder} (run fetch_story.py)")
    return out


def media_files(story: dict) -> list[str]:
    """The picture and narration files of [story] (cover and pages), each once, sorted."""
    items = [story.get("cover") or {}] + list(story.get("pages") or [])
    return sorted({item[key] for item in items for key in ("image", "audio") if _text(item.get(key))})


def media_zip(story: dict, folder: Path) -> bytes:
    """The story's pictures and narration as one zip, byte for byte the same on every build: sorted names, fixed
    times, stored (JPEG and MP3 are compressed already)."""
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_STORED) as archive:
        for name in media_files(story):
            info = zipfile.ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.external_attr = 0o644 << 16
            archive.writestr(info, (folder / name).read_bytes())
    return out.getvalue()


def _page_problems(name: str, page: dict, resolve) -> list[str]:
    out = []
    if not _text(page.get("text")):
        return [f"{name}: needs its Japanese text"]
    if not _text(page.get("en")):
        out.append(f"{name}: needs its English (en)")
    words = page.get("words")
    if not isinstance(words, list) or not words:
        return out + [f"{name}: needs its words"]
    for segment in words:
        if isinstance(segment, str):
            continue
        if not (isinstance(segment, list) and len(segment) == 2 and all(_text(s) for s in segment)):
            out.append(f"{name}: a word must be [surface, dictionary form], not {segment!r}")
            continue
        if resolve(segment[1]) is None:
            out.append(f"{name}: {segment[1]!r} (for {segment[0]!r}) is not a word of the dictionary")
    if "".join(segment_text(s) for s in words if isinstance(s, (str, list)) and s) != page["text"]:
        out.append(f"{name}: its words do not spell its text")
    elif not any(isinstance(s, list) for s in words):
        out.append(f"{name}: no word can be looked up; split the text into words")
    return out


def _question_problems(name: str, q: dict) -> list[str]:
    out = []
    for key in ("prompt", "promptEn"):
        if not _text(q.get(key)):
            out.append(f"{name}: needs {key}")
    options, english = q.get("options"), q.get("optionsEn")
    if not isinstance(options, list) or len(options) < 2 or not all(_text(o) for o in options):
        return out + [f"{name}: needs two or more options"]
    if len(set(options)) != len(options):
        out.append(f"{name}: has the same option twice")
    if not isinstance(english, list) or len(english) != len(options) or not all(_text(e) for e in english):
        out.append(f"{name}: needs the English of every option (optionsEn)")
    answer = q.get("answer")
    if not isinstance(answer, int) or not 0 <= answer < len(options):
        return out + [f"{name}: answer must be the index of an option"]
    why = q.get("why") or {}
    for index, option in enumerate(options):
        if index != answer and not _text(why.get(option)):
            out.append(f"{name}: needs a why for the wrong option {option!r}")
    for option in why:
        if option not in options or option == options[answer]:
            out.append(f"{name}: why names {option!r}, which is not a wrong option")
    return out


def problems(stories: list[dict], resolve, media: Path | None = None) -> list[str]:
    """Everything wrong with [stories]; `resolve(dictionary form)` gives a word id or None. With [media], the
    pictures and narration (the cover's too) must be in media/<NNNN>/."""
    out = []
    ids = [s.get("id") for s in stories]
    for story in stories:
        name = story.get("_file", f"story {story.get('id')}")
        if not isinstance(story.get("id"), int) or story["id"] <= 0:
            out.append(f"{name}: needs a positive id")
            continue
        if ids.count(story["id"]) > 1:
            out.append(f"{name}: id {story['id']} is used twice")
        if not str(name).startswith(f"{story['id']:04d}-") and "_file" in story:
            out.append(f"{name}: the file name must start with {story['id']:04d}-")
        for key in ("title", "titleEn", "source"):
            if not _text(story.get(key)):
                out.append(f"{name}: needs {key}")
        if story.get("jlpt") not in LEVELS:
            out.append(f"{name}: jlpt must be 1-5")
        if story.get("license") not in LICENSES:
            out.append(f"{name}: license must be one of {', '.join(LICENSES)}")
        credits = story.get("credits") or {}
        for key in CREDIT_KEYS:
            if not _text(credits.get(key)):
                out.append(f"{name}: credits need {key}")
        folder = media / f"{story['id']:04d}" if media is not None else None
        out += _media_problems(f"{name} cover", story.get("cover") or {}, folder)
        pages = story.get("pages")
        if not isinstance(pages, list) or not pages:
            out.append(f"{name}: needs pages")
            pages = []
        for number, page in enumerate(pages, start=1):
            out += _media_problems(f"{name} page {number}", page, folder)
            out += _page_problems(f"{name} page {number}", page, resolve)
        questions = story.get("questions") or []
        if len(questions) < 3:
            out.append(f"{name}: needs at least 3 questions")
        question_ids = [q.get("id") for q in questions]
        for q in questions:
            qname = f"{name} question {q.get('id')}"
            if not isinstance(q.get("id"), int) or question_ids.count(q.get("id")) > 1:
                out.append(f"{qname}: needs its own whole-number id")
            out += _question_problems(qname, q)
        for text, markup in (story.get("readings") or {}).items():
            if not _text(markup) or re.sub(r"\{([^|}]*)\|[^}]*\}", r"\1", markup) != text:
                out.append(f"{name}: the reading of {text!r} must spell the same text, with {{word|reading}} parts")
    return out


def _with_readings(markup, readings: dict | None):
    if not readings:
        return markup
    splitter = re.compile("(" + "|".join(re.escape(k) for k in sorted(readings, key=len, reverse=True)) + ")")

    def wrapped(text):
        pieces = splitter.split(text)
        if len(pieces) == 1:
            return markup(text)
        return "".join(readings[p] if p in readings else (markup(p) or p) if p else "" for p in pieces)

    return wrapped


def add_ruby(stories: list[dict], base_markup) -> None:
    """Furigana markup (or None) for every Japanese text a learner reads: titles, pages, prompts and options."""
    for story in stories:
        markup = _with_readings(base_markup, story.get("readings"))
        story["_titleRuby"] = markup(story["title"])
        for page in story["pages"]:
            page["_ruby"] = markup(page["text"])
        for q in story["questions"]:
            q["_promptRuby"] = markup(q["prompt"])
            q["_optionsRuby"] = [markup(o) for o in q["options"]]


def _page_row(page: dict, resolve) -> dict:
    segments = []
    for s in page["words"]:
        if isinstance(s, str):
            segments.append({"text": s})
        else:
            segments.append({"text": s[0], "word": resolve(s[1])})
    row = {"image": page["image"], "audio": page["audio"], "text": page["text"], "en": page["en"], "segments": segments}
    if page.get("_ruby"):
        row["ruby"] = page["_ruby"]
    return row


def _question_row(q: dict) -> dict:
    row = {
        "id": q["id"], "prompt": q["prompt"], "promptEn": q["promptEn"], "options": q["options"],
        "optionsEn": q["optionsEn"], "answer": q["answer"], "why": q.get("why") or {},
    }
    ruby = {}
    if q.get("_promptRuby"):
        ruby[q["prompt"]] = q["_promptRuby"]
    for option, markup in zip(q["options"], q.get("_optionsRuby") or []):
        if markup:
            ruby[option] = markup
    if ruby:
        row["ruby"] = ruby
    return row


CATALOG_FORMAT = 1
"""The catalog format this pipeline writes. An app ignores a catalog of a higher format than it reads."""

CATALOG_FIRST_VERSION = 67
"""The first app version (versionCode) that reads the story catalog: no story asks for an older one."""

FEATURE_VERSIONS: dict[str, int] = {}
"""A story feature added after CATALOG_FIRST_VERSION -> the first app version that draws it. A story that uses one
gets that version as its lowest `minVersion` (see `story_features`). Empty while every story uses format 1 only."""


def story_features(s: dict) -> set[str]:
    """The features of FEATURE_VERSIONS that story [s] uses (none yet)."""
    return set()


def catalog_story(s: dict, resolve, media: Path) -> dict:
    """One story of the catalog, in the shape of the app's Story: its pages with their words resolved to word ids,
    its questions, and the size and SHA-256 of its media zip (`media_zip` of media/<NNNN>/), which the app downloads
    and checks."""
    packed = media_zip(s, media / f"{s['id']:04d}")
    entry = {
        "id": s["id"], "title": s["title"], "titleEn": s["titleEn"], "jlpt": s["jlpt"], "cover": s["cover"],
        "pages": [_page_row(p, resolve) for p in s["pages"]], "questions": [_question_row(q) for q in s["questions"]],
        "credits": s["credits"], "license": s["license"], "sourceUrl": s["source"],
        "mediaSize": len(packed), "mediaSha256": hashlib.sha256(packed).hexdigest(),
    }
    if s.get("_titleRuby"):
        entry["titleRuby"] = s["_titleRuby"]
    return entry


def catalog(stories: list[dict], resolve, media: Path, min_versions: dict[int, int] | None = None) -> dict:
    """The story catalog the app reads (stories.json on the `media` release of flurai-stories), sorted by id.
    [min_versions] gives each story's `minVersion`, the oldest app that knows all its words; the pipeline's copy
    (catalog.json) has none, and publish_story.py works them out when it publishes."""
    out = []
    for s in sorted(stories, key=lambda s: s["id"]):
        entry = catalog_story(s, resolve, media)
        if min_versions and s["id"] in min_versions:
            entry["minVersion"] = min_versions[s["id"]]
        out.append(entry)
    return {"format": CATALOG_FORMAT, "stories": out}


def dump_catalog(value: dict) -> str:
    """The catalog as text: the same bytes for the same catalog."""
    return json.dumps(value, ensure_ascii=False, sort_keys=True, indent=1) + "\n"


def word_ids(entry: dict) -> set[int]:
    """Every word id a catalog story links to."""
    return {seg["word"] for page in entry["pages"] for seg in page["segments"] if seg.get("word") is not None}


def min_version(ids: set[int], versions: list[tuple[int, set[int]]], floor: int = CATALOG_FIRST_VERSION) -> int:
    """The oldest app version from which every later one knows all of [ids]. [versions] is (versionCode, the word
    ids of that version's content.db and dictionary.db), the last being the version still to be released; it must
    know them all. Never below [floor]."""
    ordered = sorted(versions)
    if not ordered or not ids <= ordered[-1][1]:
        raise ValueError("the newest version does not know every word of the story")
    lowest = ordered[-1][0]
    for code, known in reversed(ordered[:-1]):
        if not ids <= known:
            break
        lowest = code
    return max(lowest, floor)


def resolver(words, jmdict_words):
    """`resolve(dictionary form) -> word id | None`: a built-in word first (its expression, then another spelling,
    then its reading; the easiest level, then the lowest id, wins), else a JMdict entry with that form, stored as
    the built-in word when it is one (as the app's WordSource.resolve does)."""
    by_expression, by_form, by_reading = {}, {}, {}
    for w in sorted(words, key=lambda w: (-w.jlpt, w.id)):
        by_expression.setdefault(w.expression, w.id)
        for form in w.other_forms:
            by_form.setdefault(form, w.id)
        by_reading.setdefault(w.reading, w.id)
    built_in = {w.jmdict_id: w.id for w in words if w.jmdict_id is not None}
    cache: dict[str, int | None] = {}

    def from_jmdict(form: str) -> int | None:
        for entry in jmdict_words:
            if any(k["text"] == form for k in entry["kanji"]) or any(k["text"] == form for k in entry["kana"]):
                entry_id = int(entry["id"])
                return built_in.get(entry_id, entry_id)
        return None

    def resolve(form: str) -> int | None:
        if form not in cache:
            cache[form] = by_expression.get(form) or by_form.get(form) or by_reading.get(form) or from_jmdict(form)
        return cache[form]

    return resolve
