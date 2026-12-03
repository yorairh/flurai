"""The grammar course: loading, checking and turning tools/content/course/*.json into database rows.

One file per course entry (a lesson with a test, or a study note), named NNN-slug.json; the file
order is the course order. The pipeline fails on any problem found by `problems`, so a broken
lesson never reaches the app. Stdlib only.

An entry is a list of `pages` (one per section of the original lesson, swiped through in the app)
and a table of `sentences`, each drawn as a train of `segments` with the roles the original course
uses (A-car, B-engine, zero, flag, white cars, white engines). Pages and questions name a sentence
by its key; the rows written to the database carry the whole sentence, so the app never looks one up.

`format` 2 marks an entry rewritten against the original lesson; `format` 1 is one converted from the
old block layout and not rewritten yet, which skips the stricter rules (a reason for every wrong option,
one B-engine at the end of every train, the source file).
"""

from __future__ import annotations

import json
import re
from pathlib import Path

LESSON_KINDS = ("lesson", "note")
FORMATS = (1, 2)
BLOCK_TYPES = ("heading", "text", "example", "train", "keypoints", "table", "dialogue")
#: The parts of a train, named as the original course names them.
ROLES = ("a", "zero", "flag", "white", "whiteEngine", "linked", "b", "plain", "particle")
ENGINE_TYPES = ("verb", "copula", "adjective")
#: Roles whose car is an engine (drawn as one, and grouped with the engines in the train builder).
ENGINE_ROLES = ("b", "whiteEngine", "linked")
QUESTION_TYPES = ("choice", "tap", "order", "train", "gap", "unmask")
#: Question types built on a sentence of the lesson: they drill the lesson's own sentences on purpose.
SENTENCE_QUESTIONS = ("train", "gap", "unmask")
GAP_PARTS = ("particle", "text", "end")
MIN_QUESTIONS = 20
#: A Japanese text of at least this many kana/kanji is a sentence: its question needs an English translation (`en`).
SENTENCE_LENGTH = 4
VIDEO_PREFIXES = ("https://www.youtube.com/watch?v=", "https://youtu.be/")
GAP = "＿＿"


def load(directory: Path) -> list[dict]:
    """Every entry in course order (file name order)."""
    entries = []
    for position, path in enumerate(sorted(directory.glob("*.json")), start=1):
        entry = json.loads(path.read_text(encoding="utf-8"))
        entry["_file"] = path.name
        entry["_position"] = position
        entries.append(entry)
    return entries


def _text(value) -> bool:
    return isinstance(value, str) and value.strip() != ""


# -- sentences ---------------------------------------------------------------------------------------


def segment_text(segment: dict) -> str:
    """What a segment says: its text and its particle. A zero car says nothing; an unseen car is in brackets."""
    if segment.get("role") == "zero":
        return ""
    said = segment.get("text", "") + segment.get("particle", "")
    return f"（{said}）" if segment.get("unseen") else said


def sentence_text(sentence: dict) -> str:
    """The sentence as written (unseen parts in brackets), without its closing 。."""
    return "".join(segment_text(s) for s in sentence["segments"])


def gap_answer(sentence: dict, blank: dict) -> str | None:
    """The text the blank of a gap question hides, or None when the blank does not fit the sentence."""
    segments = sentence["segments"]
    index = blank.get("segment")
    if not isinstance(index, int) or not 0 <= index < len(segments):
        return None
    segment = segments[index]
    part = blank.get("part")
    if part == "particle":
        return segment.get("particle") or None
    if part == "text":
        return segment.get("text") or None
    if part == "end":
        chars = blank.get("chars", 1)
        text = segment.get("text", "")
        return text[-chars:] if isinstance(chars, int) and 0 < chars < len(text) else None
    return None


def gap_prompt(sentence: dict, blank: dict) -> str:
    """The sentence with the blank shown as ＿＿."""
    out = []
    for i, segment in enumerate(sentence["segments"]):
        if i != blank["segment"]:
            out.append(segment_text(segment))
            continue
        text, particle = segment.get("text", ""), segment.get("particle", "")
        if blank["part"] == "particle":
            out.append(text + GAP)
        elif blank["part"] == "text":
            out.append(GAP + particle)
        else:
            out.append(text[: -blank.get("chars", 1)] + GAP + particle)
    return "".join(out)


def _segment_problems(where: str, segment: dict) -> list[str]:
    out: list[str] = []
    role = segment.get("role")
    if role not in ROLES:
        return [f"{where}: unknown role {role!r} (one of {', '.join(ROLES)})"]
    if role != "zero" and not _text(segment.get("text")):
        out.append(f"{where}: a {role} segment needs text")
    if role == "zero" and segment.get("text"):
        out.append(f"{where}: a zero car has no text (say who it is with `stands`)")
    if role == "flag" and segment.get("particle") not in ("は", "も"):
        out.append(f"{where}: a flag is は or も (its `particle`)")
    if role == "b" and segment.get("engine") is not None and segment["engine"] not in ENGINE_TYPES:
        out.append(f"{where}: engine must be one of {', '.join(ENGINE_TYPES)}")
    if role in ENGINE_ROLES and segment.get("particle"):
        out.append(f"{where}: an engine has no particle")
    return out


def _sentence_problems(where: str, sentence: dict, strict: bool) -> list[str]:
    segments = sentence.get("segments")
    if not isinstance(segments, list) or not segments:
        return [f"{where}: needs segments"]
    out: list[str] = []
    for i, segment in enumerate(segments):
        out += _segment_problems(f"{where} segment {i}", segment)
    if strict:
        engines = [s for s in segments if s.get("role") == "b"]
        if len(engines) != 1 or segments[-1].get("role") != "b":
            out.append(f"{where}: a train has one B-engine, at the end")
        elif engines[0].get("engine") not in ENGINE_TYPES:
            out.append(f"{where}: the B-engine needs its engine type ({', '.join(ENGINE_TYPES)})")
        if not _text(sentence.get("en")):
            out.append(f"{where}: needs en (the natural English)")
    return out


# -- pages -------------------------------------------------------------------------------------------


def _block_problems(where: str, block: dict, sentences: dict) -> list[str]:
    out: list[str] = []
    kind = block.get("type")
    if kind not in BLOCK_TYPES:
        return [f"{where}: unknown block type {kind!r}"]
    if kind in ("heading", "text") and not _text(block.get("text")):
        out.append(f"{where}: {kind} needs text")
    if kind == "example":
        if not _text(block.get("jp")) or not _text(block.get("en")):
            out.append(f"{where}: example needs jp and en")
    if kind == "train" and block.get("sentence") not in sentences:
        out.append(f"{where}: train names an unknown sentence {block.get('sentence')!r}")
    if kind == "dialogue":
        lines = block.get("lines") or []
        if len(lines) < 2 or len({line.get("who") for line in lines}) < 2:
            out.append(f"{where}: dialogue needs at least two lines by two speakers")
        for line in lines:
            if not (_text(line.get("who")) and _text(line.get("jp")) and _text(line.get("en"))):
                out.append(f"{where}: a dialogue line needs who, jp and en")
    if kind == "keypoints" and not block.get("items"):
        out.append(f"{where}: keypoints needs items")
    if kind == "table":
        rows = block.get("rows") or []
        if len(rows) < 2 or len({len(r) for r in rows}) != 1:
            out.append(f"{where}: table needs a header and rows of equal length")
    return out


def _page_problems(where: str, page: dict, sentences: dict) -> list[str]:
    out: list[str] = []
    if not _text(page.get("title")):
        out.append(f"{where}: needs a title")
    if page.get("train") is not None and page["train"] not in sentences:
        out.append(f"{where}: train names an unknown sentence {page['train']!r}")
    blocks = page.get("blocks") or []
    if not blocks and page.get("train") is None:
        out.append(f"{where}: is empty")
    for i, block in enumerate(blocks):
        out += _block_problems(f"{where} block {i}", block, sentences)
    return out


# -- questions ---------------------------------------------------------------------------------------


def _why_problems(where: str, q: dict, options: list[str], strict: bool) -> list[str]:
    why = q.get("why")
    if why is not None and (not isinstance(why, dict) or any(k not in options or not _text(v) for k, v in why.items())):
        return [f"{where}: why must map options to their reason"]
    if not strict:
        return []
    answer = q.get("answer")
    missing = [o for i, o in enumerate(options) if i != answer and o not in (why or {})]
    return [f"{where}: no reason (why) for the wrong option{'s' if len(missing) > 1 else ''} {', '.join(missing)}"] if missing else []


def _question_problems(where: str, q: dict, sentences: dict, strict: bool) -> list[str]:
    out: list[str] = []
    kind = q.get("type")
    if kind not in QUESTION_TYPES:
        return [f"{where}: unknown question type {kind!r}"]
    if not _text(q.get("instruction")):
        out.append(f"{where}: needs an instruction")
    if not _text(q.get("note")):
        out.append(f"{where}: needs a note (the one-line why)")
    sentence = None
    if kind in SENTENCE_QUESTIONS:
        sentence = sentences.get(q.get("sentence"))
        if sentence is None:
            return out + [f"{where}: names an unknown sentence {q.get('sentence')!r}"]
    if kind == "train":
        for i, segment in enumerate(q.get("distractors") or []):
            out += _segment_problems(f"{where} distractor {i}", segment)
        if not q.get("distractors"):
            out.append(f"{where}: a train builder needs at least one distractor")
        return out
    options = q.get("options")
    if not isinstance(options, list) or not all(_text(o) for o in options):
        return out + [f"{where}: options must be a list of non-empty strings"]
    if kind in ("choice", "gap", "unmask"):
        if not 2 <= len(options) <= 5:
            out.append(f"{where}: needs 2 to 5 options")
        if len(set(options)) != len(options):
            out.append(f"{where}: options repeat")
        if not isinstance(q.get("answer"), int) or not 0 <= q["answer"] < len(options):
            out.append(f"{where}: answer is not an option index")
        else:
            out += _why_problems(where, q, options, strict)
    if kind == "gap":
        blank = q.get("blank") or {}
        hidden = gap_answer(sentence, blank)
        if blank.get("part") not in GAP_PARTS or hidden is None:
            out.append(f"{where}: blank must name a segment and a part ({', '.join(GAP_PARTS)}) that exists")
        elif isinstance(q.get("answer"), int) and 0 <= q["answer"] < len(options) and options[q["answer"]] != hidden:
            out.append(f"{where}: the answer {options[q['answer']]!r} is not what the blank hides ({hidden!r})")
    if kind == "unmask" and not any(s.get("role") == "zero" for s in sentence["segments"]):
        out.append(f"{where}: unmask needs a sentence with a zero car")
    if kind == "tap":
        if len(options) < 2:
            out.append(f"{where}: tap needs at least 2 words")
        if not isinstance(q.get("answer"), int) or not 0 <= q["answer"] < len(options):
            out.append(f"{where}: answer is not a word index")
    if kind == "order":
        if not _text(q.get("prompt")):
            out.append(f"{where}: order needs a prompt (what to build)")
        if len(options) < 3:
            out.append(f"{where}: order needs at least 3 pieces")
        if len(set(options)) == 1:
            out.append(f"{where}: order pieces are all the same")
        for arrangement in q.get("alt", []):
            if sorted(arrangement) != sorted(options) or arrangement == options:
                out.append(f"{where}: an alt arrangement must reorder exactly the same pieces")
    elif q.get("alt"):
        out.append(f"{where}: only order questions have alt arrangements")
    return out


# -- new sentences, easy words -----------------------------------------------------------------------

_JAPANESE = re.compile(r"[぀-ヿ一-鿿々ー]")
_KANJI = re.compile(r"[一-鿿々]")
_GAP = re.compile(r"＿+")


def japanese_only(text: str) -> str:
    """Just the kana and kanji of [text]: no spaces, punctuation, brackets or English."""
    return "".join(_JAPANESE.findall(text))


def _without_brackets(text: str) -> str:
    return re.sub(r"[（(][^）)]*[）)]", "", text)


def question_japanese(q: dict, sentences: dict) -> list[str]:
    """The Japanese texts a question shows: its prompt or sentence, the pieces of a tap or order question joined, and every longer option."""
    if q.get("type") in SENTENCE_QUESTIONS:
        sentence = sentences.get(q.get("sentence"))
        texts = [sentence_text(sentence)] if sentence else []
        texts += [segment_text(d) for d in q.get("distractors") or []]
        texts += [o for o in q.get("options") or [] if japanese_only(o)]
        return [t for t in texts if japanese_only(t)]
    texts = [q.get("prompt", "")]
    options = q.get("options") or []
    if q.get("type") in ("tap", "order"):
        texts.append("".join(options))
    else:
        texts += [o for o in options if len(japanese_only(o)) >= SENTENCE_LENGTH + 1]
    return [t for t in texts if japanese_only(t)]


def has_sentence(q: dict) -> bool:
    """True when the question shows a Japanese sentence (so it needs an English translation)."""
    if q.get("type") in ("tap", "order"):
        return True
    return len(japanese_only(_GAP.sub("", q.get("prompt", "")))) >= SENTENCE_LENGTH


def reuses_example(text: str, examples: list[str]) -> str | None:
    """The example sentence of the lesson that [text] repeats (also with a gap, or inside a longer text), else None."""
    kind = _GAP.search(text)
    for example in examples:
        for form in {japanese_only(example), japanese_only(_without_brackets(example))}:
            if len(form) < SENTENCE_LENGTH:
                continue
            if kind:
                pieces = [japanese_only(p) for p in _GAP.split(text)]
                if re.fullmatch(".{0,8}?".join(re.escape(p) for p in pieces), form):
                    return example
            elif form in japanese_only(text):
                return example
    return None


def blocks_of(entry: dict) -> list[dict]:
    """Every block of every page, in order."""
    return [block for page in entry.get("pages", []) for block in page.get("blocks", [])]


def _shown_sentences(entry: dict) -> list[dict]:
    """The sentences the lesson draws as trains (on a page or in a block)."""
    sentences = entry.get("sentences", {})
    keys = [p["train"] for p in entry.get("pages", []) if p.get("train")]
    keys += [b["sentence"] for b in blocks_of(entry) if b.get("type") == "train"]
    return [sentences[k] for k in dict.fromkeys(keys) if k in sentences]


def _reuse_and_word_problems(name: str, entry: dict, easy_kanji: set[str] | None) -> list[str]:
    out: list[str] = []
    sentences = entry.get("sentences", {})
    blocks = blocks_of(entry)
    examples = [b["jp"] for b in blocks if b.get("type") == "example"]
    if entry.get("format") == 2:
        examples += [sentence_text(s) for s in _shown_sentences(entry)]
    seen = "".join(_KANJI.findall(" ".join(
        [b.get("text", "") + b.get("jp", "") + " ".join(b.get("items", [])) for b in blocks]
        + [sentence_text(s) for s in sentences.values() if s.get("segments")]
    )))
    allowed = None if easy_kanji is None else easy_kanji | set(seen) | set(entry.get("extraKanji", ""))
    for q in entry.get("questions", []):
        where = f"{name} question {q.get('id')}"
        if q.get("type") not in SENTENCE_QUESTIONS:
            for text in question_japanese(q, sentences):
                hit = reuses_example(text, examples)
                if hit:
                    out.append(f"{where}: repeats the lesson example {hit!r}; test with a new sentence")
            if has_sentence(q) and not _text(q.get("en")):
                out.append(f"{where}: a question with a Japanese sentence needs an English translation (en)")
        elif not _text(q.get("en")) and not _text((sentences.get(q.get("sentence")) or {}).get("en")):
            out.append(f"{where}: its sentence needs an English translation (en)")
        if allowed is not None:
            for text in question_japanese(q, sentences):
                hard = sorted(set(_KANJI.findall(text)) - allowed)
                if hard:
                    out.append(f"{where}: kanji above N4 and not in the lesson: {''.join(hard)} (use an easier word or add extraKanji)")
    return out


def problems(entries: list[dict], grammar_ids: set[int], easy_kanji: set[str] | None = None) -> list[str]:
    """Everything wrong with the course; empty when it can be built. [easy_kanji] are the kanji of N5 and N4 words: new
    questions may use those, the kanji the lesson itself shows and the lesson's `extraKanji`; None skips that check."""
    out: list[str] = []
    ids = [e.get("id") for e in entries]
    if len(set(ids)) != len(ids):
        out.append("course entry ids repeat")
    for entry in entries:
        name = entry.get("_file", str(entry.get("id")))
        if not isinstance(entry.get("id"), int):
            out.append(f"{name}: id must be a number")
            continue
        if entry.get("kind") not in LESSON_KINDS:
            out.append(f"{name}: kind must be lesson or note")
            continue
        if entry.get("format") not in FORMATS:
            out.append(f"{name}: format must be 1 (converted) or 2 (rewritten)")
            continue
        strict = entry["format"] == 2
        if "blocks" in entry:
            out.append(f"{name}: blocks belong in pages")
        for field in ("number", "title", "summary"):
            if not _text(entry.get(field)):
                out.append(f"{name}: needs {field}")
        if strict and not str(entry.get("source", "")).endswith(".md"):
            out.append(f"{name}: needs source (the original lesson's file, e.g. 1-the-basic-types-of-sentences.md)")
        is_lesson = entry["kind"] == "lesson"
        if is_lesson and entry.get("jlpt") not in (1, 2, 3, 4, 5):
            out.append(f"{name}: a lesson needs jlpt 1 to 5")
        video = entry.get("video")
        if video is not None and not str(video).startswith(VIDEO_PREFIXES):
            out.append(f"{name}: video must be a YouTube link")
        out += _readings_problems(name, entry.get("readings"))
        for gid in entry.get("related", []):
            if gid not in grammar_ids:
                out.append(f"{name}: related grammar point {gid} does not exist")
        sentences = entry.get("sentences", {})
        if not isinstance(sentences, dict):
            out.append(f"{name}: sentences must be an object of key -> sentence")
            sentences = {}
        for key, sentence in sentences.items():
            out += _sentence_problems(f"{name} sentence {key}", sentence, strict)
        pages = entry.get("pages") or []
        if not pages:
            out.append(f"{name}: no pages")
        for i, page in enumerate(pages):
            out += _page_problems(f"{name} page {i + 1}", page, sentences)
        questions = entry.get("questions") or []
        if is_lesson and len(questions) < MIN_QUESTIONS:
            out.append(f"{name}: a lesson needs at least {MIN_QUESTIONS} questions, has {len(questions)}")
        if not is_lesson and questions:
            out.append(f"{name}: a note has no questions")
        qids = [q.get("id") for q in questions]
        if len(set(qids)) != len(qids) or not all(isinstance(i, int) for i in qids):
            out.append(f"{name}: question ids must be unique numbers")
        for q in questions:
            out += _question_problems(f"{name} question {q.get('id')}", q, sentences, strict)
        out += _reuse_and_word_problems(name, entry, easy_kanji)
    return out


_MARKUP_WORD = re.compile(r"\{([^{}|]*)\|[^{}]*\}")


def _readings_problems(name: str, readings) -> list[str]:
    """`readings` maps a text to its furigana markup, for a spelling the dictionary would read the wrong way."""
    if readings is None:
        return []
    if not isinstance(readings, dict) or not readings:
        return [f"{name}: readings must be an object of text -> markup"]
    out = []
    for text, markup in readings.items():
        if not _text(markup) or _MARKUP_WORD.sub(r"\1", markup) != text:
            out.append(f"{name}: the markup of {text!r} must spell the same text, with {{word|reading}} parts")
    return out


def _with_readings(markup, readings: dict | None):
    """[markup] that uses the entry's own `readings` wherever one of those texts appears, and the dictionary elsewhere."""
    if not readings:
        return markup
    splitter = re.compile("(" + "|".join(re.escape(k) for k in sorted(readings, key=len, reverse=True)) + ")")

    def wrapped(text):
        if not text:
            return markup(text)
        pieces = splitter.split(text)
        if len(pieces) == 1:
            return markup(text)
        return "".join(readings[p] if p in readings else (markup(p) or p) if p else "" for p in pieces)

    return wrapped


def _packed(values: dict) -> str | None:
    """A JSON object of the furigana markups that exist, or None when there are none."""
    kept = {k: v for k, v in values.items() if v and (not isinstance(v, (list, dict)) or any(v))}
    return json.dumps(kept, ensure_ascii=False) if kept else None


def _segment_ruby(segment: dict, markup) -> None:
    if segment.get("text"):
        segment["ruby"] = markup(segment["text"])


def add_ruby(entries: list[dict], base_markup) -> None:
    """Adds furigana markup to everything a learner reads: `markup(text)` gives the markup or None.

    Blocks keep it next to their text (`ruby`, `itemsRuby`, `rowsRuby`), a segment next to its text, a sentence's
    gloss as `glossRuby`; a lesson's title and summary and a question's texts go into `_ruby`, stored as one JSON column.
    """
    for entry in entries:
        markup = _with_readings(base_markup, entry.get("readings"))
        entry["_ruby"] = _packed({"title": markup(entry["title"]), "summary": markup(entry["summary"])})
        for sentence in entry.get("sentences", {}).values():
            for segment in sentence["segments"]:
                _segment_ruby(segment, markup)
            if sentence.get("gloss"):
                sentence["glossRuby"] = markup(sentence["gloss"])
            if sentence.get("caption"):
                sentence["captionRuby"] = markup(sentence["caption"])
        for page in entry["pages"]:
            for block in page.get("blocks", []):
                kind = block["type"]
                if kind == "example":
                    block["ruby"] = markup(block["jp"])
                elif kind in ("text", "heading"):
                    block["ruby"] = markup(block["text"])
                elif kind == "dialogue":
                    for line in block["lines"]:
                        line["ruby"] = markup(line["jp"])
                elif kind == "keypoints":
                    block["itemsRuby"] = [markup(item) for item in block["items"]]
                elif kind == "table":
                    block["rowsRuby"] = [[markup(cell) for cell in row] for row in block["rows"]]
        for q in entry.get("questions", []):
            for segment in q.get("distractors") or []:
                _segment_ruby(segment, markup)
            options = q.get("options") or []
            q["_ruby"] = _packed({
                "instruction": markup(q["instruction"]),
                "prompt": markup(question_prompt(entry, q)),
                "hint": markup(q.get("hint")),
                "options": [markup(o) for o in options],
                "note": markup(q["note"]),
                "why": {o: markup(r) for o, r in (q.get("why") or {}).items() if markup(r)},
            })


# -- database rows -----------------------------------------------------------------------------------


def _sentence_row(entry: dict, key: str) -> dict:
    """A sentence as the app gets it: the stored one with its key."""
    return {"key": key, **entry["sentences"][key]}


def _page_row(entry: dict, page: dict) -> dict:
    row = {"title": page["title"], "blocks": []}
    if page.get("train"):
        row["train"] = _sentence_row(entry, page["train"])
    for block in page.get("blocks", []):
        if block["type"] == "train":
            row["blocks"].append({"type": "train", "sentence": _sentence_row(entry, block["sentence"])})
        else:
            row["blocks"].append(block)
    return row


def question_prompt(entry: dict, q: dict) -> str:
    """The text a question shows: a gap question's sentence with its blank, the sentence of an unmask question, the
    English of a train builder, else the question's own prompt."""
    kind = q["type"]
    if kind == "gap":
        return gap_prompt(entry["sentences"][q["sentence"]], q["blank"]) + "。"
    if kind == "unmask":
        return sentence_text(entry["sentences"][q["sentence"]]) + "。"
    if kind == "train":
        return entry["sentences"][q["sentence"]].get("en", "")
    return q.get("prompt", "")


def _question_data(entry: dict, q: dict) -> str | None:
    """The `data` column: what a sentence question needs beyond the shared columns, and every question's `why`."""
    data = {}
    if q["type"] in SENTENCE_QUESTIONS:
        data["sentence"] = _sentence_row(entry, q["sentence"])
    if q.get("blank"):
        data["blank"] = q["blank"]
    if q.get("distractors"):
        data["distractors"] = q["distractors"]
    if q.get("why"):
        data["why"] = q["why"]
    return json.dumps(data, ensure_ascii=False) if data else None


def lesson_rows(entries: list[dict]) -> list[tuple]:
    """Rows for course_lesson: id, position, number, kind, jlpt, title, summary, video, related, body, ruby.
    [body] is the JSON list of pages, each with its sentences in full."""
    return [
        (
            e["id"], e["_position"], e["number"], e["kind"], e.get("jlpt"), e["title"], e["summary"], e.get("video"),
            ",".join(str(g) for g in e.get("related", [])),
            json.dumps([_page_row(e, p) for p in e["pages"]], ensure_ascii=False), e.get("_ruby"),
        )
        for e in entries
    ]


def question_rows(entries: list[dict]) -> list[tuple]:
    """Rows for course_question: lesson_id, id, type, instruction, prompt, hint, options, answer, note, ruby, en, alt, data."""
    rows = []
    for e in entries:
        for q in e.get("questions", []):
            en = q.get("en")
            if en is None and q["type"] in SENTENCE_QUESTIONS:
                en = e["sentences"][q["sentence"]].get("en")
            rows.append((
                e["id"], q["id"], q["type"], q["instruction"], question_prompt(e, q), q.get("hint"),
                json.dumps(q.get("options") or [], ensure_ascii=False), q.get("answer", 0), q["note"], q.get("_ruby"), en,
                json.dumps(q["alt"], ensure_ascii=False) if q.get("alt") else None,
                _question_data(e, q),
            ))
    return rows
