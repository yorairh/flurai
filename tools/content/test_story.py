"""Checks on Reading's stories: the rules in story.py, every story file in tools/content/stories, and the built database."""

from __future__ import annotations

import hashlib
import io
import json
import sqlite3
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import build_content as bc  # noqa: E402
import story  # noqa: E402

KNOWN = {"本": 609, "読む": 689, "誰": 394}


def resolve(form: str) -> int | None:
    return KNOWN.get(form)


def good_story(**changes) -> dict:
    entry = {
        "id": 87, "title": "本", "titleEn": "Books", "jlpt": 5, "source": "https://example.org/0087", "license": "CC BY 3.0",
        "credits": {"text": "A", "illustration": "B", "translation": "C", "narration": "D"},
        "cover": {"image": "01.jpg", "audio": "01.mp3"},
        "pages": [{"image": "02.jpg", "audio": "02.mp3", "text": "本が読みたい。", "en": "I want to read.", "words": [["本", "本"], "が", ["読みたい", "読む"], "。"]}],
        "questions": [
            {"id": i, "prompt": "誰？", "promptEn": "Who?", "options": ["私", "妹"], "optionsEn": ["me", "sister"], "answer": 0, "why": {"妹": "She sleeps."}}
            for i in range(1, 4)
        ],
        "_file": "0087-books.json",
    }
    entry.update(changes)
    return entry


def with_page(**changes) -> dict:
    entry = good_story()
    entry["pages"][0].update(changes)
    return entry


def with_question(**changes) -> dict:
    entry = good_story()
    entry["questions"][0].update(changes)
    return entry


class RulesTest(unittest.TestCase):
    def check(self, *stories) -> list[str]:
        return story.problems(list(stories), resolve)

    def assertProblem(self, text: str, *stories):
        found = self.check(*stories)
        self.assertTrue(any(text in p for p in found), found)

    def test_a_good_story_has_no_problems(self):
        self.assertEqual([], self.check(good_story()))

    def test_the_words_must_spell_the_text(self):
        self.assertProblem("do not spell", with_page(words=[["本", "本"], "を", ["読みたい", "読む"], "。"]))

    def test_a_dictionary_form_must_be_a_word(self):
        self.assertProblem("not a word", with_page(words=[["本", "ほんほん"], "が", ["読みたい", "読む"], "。"]))

    def test_a_page_needs_a_word_to_look_up(self):
        self.assertProblem("no word", with_page(words=["本が読みたい。"]))

    def test_a_page_needs_english(self):
        self.assertProblem("English", with_page(en=""))

    def test_the_answer_must_be_an_option(self):
        self.assertProblem("answer", with_question(answer=2))

    def test_every_wrong_option_needs_a_why(self):
        self.assertProblem("needs a why", with_question(why={}))

    def test_a_why_must_name_a_wrong_option(self):
        self.assertProblem("not a wrong option", with_question(why={"妹": "x", "私": "y"}))

    def test_every_option_needs_its_english(self):
        self.assertProblem("optionsEn", with_question(optionsEn=["me"]))

    def test_three_questions_at_least(self):
        self.assertProblem("at least 3", good_story(questions=good_story()["questions"][:2]))

    def test_question_ids_are_unique(self):
        entry = good_story()
        entry["questions"][1]["id"] = 1
        self.assertProblem("own whole-number id", entry)

    def test_the_license_must_be_known(self):
        self.assertProblem("license", good_story(license="All rights reserved"))

    def test_the_file_name_starts_with_the_id(self):
        self.assertProblem("file name", good_story(_file="87-books.json"))

    def test_media_must_be_in_the_media_folder(self):
        found = story.problems([good_story()], resolve, Path(__file__).parent / "no-such-folder")
        self.assertTrue(any("missing" in p for p in found), found)

    def test_the_cover_must_be_in_the_app(self):
        with tempfile.TemporaryDirectory() as media:
            make_media(Path(media))
            found = story.problems([good_story()], resolve, Path(media), Path(media) / "no-covers")
        self.assertTrue(any("cover 0087.jpg" in p for p in found), found)

    def test_rows_carry_word_ids_and_ruby(self):
        entry = good_story()
        story.add_ruby([entry], lambda text: "{本|ほん}" + text[1:] if text.startswith("本") else None)
        with tempfile.TemporaryDirectory() as media:
            make_media(Path(media))
            (row,) = story.story_rows([entry], resolve, Path(media))
        pages = json.loads(row[6])
        self.assertEqual([609, None, 689, None], [s.get("word") for s in pages[0]["segments"]])
        self.assertEqual("{本|ほん}が読みたい。", pages[0]["ruby"])
        self.assertEqual("{本|ほん}", row[3])


def make_media(root: Path) -> None:
    """The media of good_story() in root/0087/."""
    folder = root / "0087"
    folder.mkdir()
    for name in ("01.jpg", "01.mp3", "02.jpg", "02.mp3"):
        (folder / name).write_bytes(name.encode() * 10)


class MediaZipTest(unittest.TestCase):
    def test_the_zip_holds_every_media_file_once(self):
        with tempfile.TemporaryDirectory() as media:
            make_media(Path(media))
            packed = story.media_zip(good_story(), Path(media) / "0087")
        with zipfile.ZipFile(io.BytesIO(packed)) as archive:
            self.assertEqual(["01.jpg", "01.mp3", "02.jpg", "02.mp3"], archive.namelist())
            self.assertEqual(b"02.mp3" * 10, archive.read("02.mp3"))

    def test_the_zip_is_the_same_on_every_build(self):
        with tempfile.TemporaryDirectory() as media:
            make_media(Path(media))
            first = story.media_zip(good_story(), Path(media) / "0087")
            (Path(media) / "0087" / "01.jpg").touch()  # a newer file time must not change the zip
            self.assertEqual(first, story.media_zip(good_story(), Path(media) / "0087"))

    def test_rows_carry_the_size_and_hash_of_the_zip(self):
        with tempfile.TemporaryDirectory() as media:
            make_media(Path(media))
            packed = story.media_zip(good_story(), Path(media) / "0087")
            (row,) = story.story_rows([good_story()], resolve, Path(media))
        self.assertEqual((len(packed), hashlib.sha256(packed).hexdigest()), row[11:13])


class Word:
    def __init__(self, id, expression, reading, jlpt, other_forms=(), jmdict_id=None):
        self.id, self.expression, self.reading, self.jlpt = id, expression, reading, jlpt
        self.other_forms, self.jmdict_id = list(other_forms), jmdict_id


class ResolverTest(unittest.TestCase):
    words = [Word(11, "上げる", "あげる", 5), Word(1177, "あげる", "あげる", 4), Word(44, "いい", "いい", 5, ["よい"], jmdict_id=1000100)]
    jmdict = [
        {"id": "2009460", "kanji": [{"text": "お婆ちゃん"}], "kana": [{"text": "おばあちゃん"}]},
        {"id": "1000100", "kanji": [], "kana": [{"text": "いい"}, {"text": "よい"}]},
    ]

    def test_the_spelling_wins_over_the_reading(self):
        self.assertEqual(1177, story.resolver(self.words, self.jmdict)("あげる"))
        self.assertEqual(11, story.resolver(self.words, self.jmdict)("上げる"))

    def test_another_spelling_of_a_built_in_word(self):
        self.assertEqual(44, story.resolver(self.words, self.jmdict)("よい"))

    def test_a_dictionary_word(self):
        self.assertEqual(2009460, story.resolver(self.words, self.jmdict)("お婆ちゃん"))

    def test_unknown(self):
        self.assertIsNone(story.resolver(self.words, self.jmdict)("ぬぬぬ"))


class ShippedStoriesTest(unittest.TestCase):
    """The story files themselves (their words are checked against the dictionary by the pipeline)."""

    def test_every_story_follows_the_rules_but_the_dictionary(self):
        stories = story.load(bc.STORY_DIR)
        self.assertTrue(stories)
        found = story.problems(stories, lambda form: 1, bc.STORY_MEDIA, bc.STORY_COVERS)
        self.assertEqual([], found)

    def test_no_story_media_in_the_app(self):
        """Pictures and narration are downloaded, so they must never be in the APK again (only the covers are)."""
        self.assertFalse(bc.OUTPUT.with_name("stories").exists())


@unittest.skipUnless(bc.OUTPUT.exists(), "content.db not built")
class BuiltDatabaseTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.db = sqlite3.connect(bc.OUTPUT)

    @classmethod
    def tearDownClass(cls):
        cls.db.close()

    def test_every_story_file_is_in_the_database(self):
        ids = {row[0] for row in self.db.execute("SELECT id FROM story")}
        self.assertEqual({s["id"] for s in story.load(bc.STORY_DIR)}, ids)

    def test_the_media_hash_matches_the_media_folder(self):
        stored = {row[0]: (row[1], row[2]) for row in self.db.execute("SELECT id, media_size, media_sha256 FROM story")}
        for s in story.load(bc.STORY_DIR):
            packed = story.media_zip(s, bc.STORY_MEDIA / f"{s['id']:04d}")
            self.assertEqual((len(packed), hashlib.sha256(packed).hexdigest()), stored[s["id"]],
                             f"story {s['id']}: media changed since the build; re-run the pipeline and publish_story.py")

    def test_pages_link_words_that_exist_and_carry_furigana(self):
        words = {row[0] for row in self.db.execute("SELECT id FROM word")}
        for story_id, pages in self.db.execute("SELECT id, pages FROM story"):
            for page in json.loads(pages):
                linked = [s["word"] for s in page["segments"] if s.get("word") is not None]
                self.assertTrue(linked, f"story {story_id}: a page without words")
                # a built-in word must exist; dictionary words (>= 1,000,000) live in dictionary.db
                self.assertTrue(all(w in words or w >= 1_000_000 for w in linked), f"story {story_id}: {linked}")
                if any("一" <= c <= "鿿" for c in page["text"]):
                    self.assertIn("{", page.get("ruby") or "", f"story {story_id}: no furigana on {page['text']}")


if __name__ == "__main__":
    unittest.main()
