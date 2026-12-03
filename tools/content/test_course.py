"""Checks on the grammar course: the rules in course.py, every entry file in tools/content/course, and the built database."""

from __future__ import annotations

import json
import sqlite3
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import build_content as bc  # noqa: E402
import course  # noqa: E402

GRAMMAR_IDS = {g["id"] for g in json.loads(bc.GRAMMAR.read_text(encoding="utf-8"))}


def good_lesson(**changes) -> dict:
    questions = [
        {"id": i, "type": "choice", "instruction": "Pick one", "prompt": "さくらが歩く", "en": "Sakura walks.", "options": ["a", "b", "c"], "answer": 1, "note": "Because."}
        for i in range(1, 21)
    ]
    entry = {
        "id": 10, "format": 1, "number": "1", "kind": "lesson", "jlpt": 5, "title": "T", "summary": "S", "video": "https://www.youtube.com/watch?v=abc",
        "related": [], "sentences": {}, "pages": [{"title": "P", "blocks": [{"type": "text", "text": "hello"}]}], "questions": questions,
        "_file": "001-x.json", "_position": 1,
    }
    entry.update(changes)
    return entry


class RulesTest(unittest.TestCase):
    def check(self, *entries) -> list[str]:
        return course.problems(list(entries), GRAMMAR_IDS)

    def test_a_good_lesson_has_no_problems(self):
        self.assertEqual([], self.check(good_lesson()))

    def test_a_lesson_needs_twenty_questions(self):
        short = good_lesson(questions=good_lesson()["questions"][:19])
        self.assertTrue(any("at least 20" in p for p in self.check(short)))

    def test_a_note_has_no_questions_and_no_level(self):
        note = good_lesson(kind="note", jlpt=None, questions=[])
        self.assertEqual([], self.check(note))
        self.assertTrue(any("no questions" in p for p in self.check(good_lesson(kind="note", jlpt=None))))

    def test_ids_must_be_unique(self):
        self.assertTrue(any("repeat" in p for p in self.check(good_lesson(), good_lesson())))

    def test_a_choice_answer_must_be_an_option(self):
        bad = good_lesson()
        bad["questions"][0]["answer"] = 3
        self.assertTrue(any("answer" in p for p in self.check(bad)))

    def test_options_must_not_repeat(self):
        bad = good_lesson()
        bad["questions"][0]["options"] = ["a", "a", "b"]
        self.assertTrue(any("repeat" in p for p in self.check(bad)))

    def test_order_questions_need_pieces_that_can_be_shuffled(self):
        bad = good_lesson()
        bad["questions"][0] = {"id": 1, "type": "order", "instruction": "Order", "prompt": "I eat", "options": ["は", "は", "は"], "note": "n"}
        self.assertTrue(any("same" in p for p in self.check(bad)))

    def test_an_alternative_arrangement_must_reorder_the_same_pieces(self):
        bad = good_lesson()
        bad["questions"][0] = {"id": 1, "type": "order", "instruction": "Order", "prompt": "I eat", "en": "I eat.", "options": ["a", "b", "c"], "alt": [["a", "b", "x"]], "note": "n"}
        self.assertTrue(any("alt arrangement" in p for p in self.check(bad)))
        bad["questions"][0]["alt"] = [["b", "a", "c"]]
        self.assertFalse(any("alt arrangement" in p for p in self.check(bad)))

    def test_related_points_must_exist(self):
        self.assertTrue(any("does not exist" in p for p in self.check(good_lesson(related=[1]))))

    def test_the_video_must_be_a_youtube_link(self):
        self.assertTrue(any("YouTube" in p for p in self.check(good_lesson(video="https://example.com/x"))))

    def test_every_question_needs_a_note(self):
        bad = good_lesson()
        bad["questions"][2]["note"] = ""
        self.assertTrue(any("note" in p for p in self.check(bad)))


class NewSentenceRulesTest(unittest.TestCase):
    def lesson_with(self, question: dict, example: str = "犬が走る。", **changes) -> dict:
        entry = good_lesson(pages=[{"title": "P", "blocks": [{"type": "example", "jp": example, "en": "x"}]}], **changes)
        entry["questions"][0] = {"id": 1, "instruction": "Pick", "note": "n", **question}
        return entry

    def check(self, entry, easy=None):
        return course.problems([entry], GRAMMAR_IDS, easy)

    def test_a_question_may_not_quote_a_lesson_example(self):
        q = {"type": "choice", "prompt": "犬が走る", "en": "The dog runs.", "options": ["a", "b"], "answer": 0}
        self.assertTrue(any("repeats the lesson example" in p for p in self.check(self.lesson_with(q))))

    def test_a_gap_sentence_that_is_an_example_with_a_blank_counts_as_quoting_it(self):
        q = {"type": "choice", "prompt": "犬＿走る。", "en": "The dog runs.", "options": ["が", "を"], "answer": 0}
        self.assertTrue(any("repeats the lesson example" in p for p in self.check(self.lesson_with(q))))

    def test_pieces_that_build_an_example_count_as_quoting_it(self):
        q = {"type": "order", "prompt": "The dog runs.", "en": "The dog runs.", "options": ["犬", "が", "走る"]}
        self.assertTrue(any("repeats" in p for p in self.check(self.lesson_with(q))))

    def test_a_new_sentence_is_fine(self):
        q = {"type": "choice", "prompt": "猫が歩く。", "en": "The cat walks.", "options": ["a", "b"], "answer": 0}
        self.assertEqual([], self.check(self.lesson_with(q)))

    def test_a_question_with_a_sentence_needs_its_translation(self):
        q = {"type": "choice", "prompt": "猫が歩く。", "options": ["a", "b"], "answer": 0}
        self.assertTrue(any("translation" in p for p in self.check(self.lesson_with(q))))

    def test_a_concept_question_needs_no_translation(self):
        q = {"type": "choice", "prompt": "Which verb is other-move?", "options": ["a", "b"], "answer": 0}
        self.assertEqual([], self.check(self.lesson_with(q)))

    def test_new_sentences_use_easy_kanji_the_lesson_shows_or_extra_kanji(self):
        q = {"type": "choice", "prompt": "猫が歩く。", "en": "The cat walks.", "options": ["a", "b"], "answer": 0}
        easy = set("犬走")
        self.assertTrue(any("above N4" in p and "猫" in p for p in self.check(self.lesson_with(q), easy)))
        self.assertEqual([], self.check(self.lesson_with(q, extraKanji="猫歩"), easy))


class ReadingsTest(unittest.TestCase):
    """An entry's own `readings` beat the dictionary for the texts they name."""

    @staticmethod
    def fake_markup(text):  # reads every 行 as おこな, like the dictionary would for 行いて
        return text.replace("行", "{行|おこな}") if text and "行" in text else None

    def entry(self, **changes):
        e = good_lesson(readings={"行いて": "{行|い}いて"}, sentences={"s1": {"segments": [{"role": "b", "text": "行く", "engine": "verb"}]}}, pages=[
            {"title": "P", "blocks": [{"type": "text", "text": "行くは行って、行いてではない"}, {"type": "train", "sentence": "s1"}]},
        ])
        e["questions"][0].update(options=["行って", "行いて", "行んで"], prompt="")
        e.update(changes)
        return e

    def test_the_override_is_used_where_its_text_appears_and_the_dictionary_elsewhere(self):
        e = self.entry()
        course.add_ruby([e], self.fake_markup)
        self.assertEqual("{行|おこな}くは{行|おこな}って、{行|い}いてではない", e["pages"][0]["blocks"][0]["ruby"])

    def test_options_and_captions_get_markup_too(self):
        e = self.entry()
        course.add_ruby([e], self.fake_markup)
        self.assertEqual("{行|おこな}く", e["sentences"]["s1"]["segments"][0]["ruby"])
        self.assertIn("{行|い}いて", json.loads(e["questions"][0]["_ruby"])["options"])

    def test_an_override_must_spell_the_same_text(self):
        bad = self.entry(readings={"行いて": "{行|い}って"})
        self.assertTrue(any("行いて" in p for p in course.problems([bad], GRAMMAR_IDS)))
        self.assertEqual([], [p for p in course.problems([self.entry()], GRAMMAR_IDS) if "行いて" in p])


def sakura() -> dict:
    return {"segments": [{"role": "a", "text": "さくら", "particle": "が"}, {"role": "b", "text": "あるく", "engine": "verb"}],
            "gloss": "Sakura-が walks.", "en": "Sakura walks."}


def rewritten(**changes) -> dict:
    """A format 2 lesson: a page with the train, and 20 gap questions on it."""
    gap = {"type": "gap", "instruction": "Fill the gap", "sentence": "s1", "blank": {"segment": 0, "part": "particle"},
           "options": ["が", "だ", "い"], "answer": 0, "note": "が couples A to B.",
           "why": {"だ": "だ belongs to the engine.", "い": "い ends a describing word."}}
    fields = dict(format=2, source="1-the-basic-types-of-sentences.md", sentences={"s1": sakura()},
                  pages=[{"title": "Every sentence is a train", "train": "s1", "blocks": [{"type": "text", "text": "A train."}]}],
                  questions=[{"id": i, **gap} for i in range(1, 21)])
    return good_lesson(**{**fields, **changes})


class FormatTwoTest(unittest.TestCase):
    def check(self, entry):
        return course.problems([entry], GRAMMAR_IDS)

    def test_a_good_rewritten_lesson_has_no_problems(self):
        self.assertEqual([], self.check(rewritten()))

    def test_blocks_outside_pages_are_refused(self):
        self.assertTrue(any("pages" in p for p in self.check(good_lesson(blocks=[]))))

    def test_a_rewritten_lesson_names_its_source(self):
        e = rewritten()
        del e["source"]
        self.assertTrue(any("source" in p for p in self.check(e)))

    def test_every_wrong_option_needs_a_reason(self):
        e = rewritten()
        e["questions"][3]["why"] = {"だ": "only this one"}
        found = self.check(e)
        self.assertTrue(any("question 4" in p and "い" in p for p in found), found)

    def test_a_converted_lesson_may_go_without_reasons(self):
        e = rewritten(format=1)
        for q in e["questions"]:
            del q["why"]
        self.assertEqual([], self.check(e))

    def test_the_gap_answer_must_be_what_the_blank_hides(self):
        e = rewritten()
        e["questions"][0]["blank"] = {"segment": 1, "part": "end", "chars": 1}
        self.assertTrue(any("blank hides" in p for p in self.check(e)))

    def test_a_train_has_one_b_engine_at_the_end(self):
        e = rewritten()
        e["sentences"]["s1"]["segments"].reverse()
        self.assertTrue(any("one B-engine" in p for p in self.check(e)))

    def test_a_flag_is_wa_or_mo(self):
        e = rewritten()
        e["sentences"]["s1"]["segments"][0] = {"role": "flag", "text": "さくら", "particle": "が"}
        self.assertTrue(any("flag" in p for p in self.check(e)))

    def test_unknown_sentences_and_roles_are_refused(self):
        e = rewritten()
        e["pages"][0]["train"] = "s9"
        e["sentences"]["s1"]["segments"][0]["role"] = "carriage"
        found = self.check(e)
        self.assertTrue(any("unknown sentence" in p for p in found))
        self.assertTrue(any("unknown role" in p for p in found))

    def test_a_train_builder_needs_distractors(self):
        e = rewritten()
        e["questions"][0] = {"id": 1, "type": "train", "instruction": "Build the train", "sentence": "s1", "note": "n"}
        self.assertTrue(any("distractor" in p for p in self.check(e)))
        e["questions"][0]["distractors"] = [{"role": "white", "text": "ペン", "particle": "を"}]
        self.assertEqual([], self.check(e))

    def test_unmask_needs_a_zero_car(self):
        e = rewritten()
        e["questions"][0] = {"id": 1, "type": "unmask", "instruction": "Who is ∅?", "sentence": "s1", "options": ["I", "you"],
                             "answer": 0, "note": "n", "why": {"you": "no"}}
        self.assertTrue(any("zero" in p for p in self.check(e)))

    def test_sentence_drills_may_use_the_lessons_own_sentences(self):
        # the gap questions above drill さくらがあるく, the sentence on the page: allowed
        self.assertFalse(any("repeats" in p for p in self.check(rewritten())))

    def test_other_questions_may_not_quote_a_train_sentence(self):
        e = rewritten()
        e["questions"][0] = {"id": 1, "type": "choice", "instruction": "Pick", "prompt": "さくらがあるく。", "en": "Sakura walks.",
                             "options": ["a", "b"], "answer": 0, "note": "n", "why": {"b": "no"}}
        self.assertTrue(any("repeats" in p for p in self.check(e)))


class RowsTest(unittest.TestCase):
    def test_pages_carry_their_sentences_and_questions_their_data(self):
        e = rewritten()
        course.add_ruby([e], lambda text: None)
        body = json.loads(course.lesson_rows([e])[0][9])
        self.assertEqual("さくら", body[0]["train"]["segments"][0]["text"])
        row = course.question_rows([e])[0]
        self.assertEqual("さくら＿＿あるく。", row[4])
        self.assertEqual("Sakura walks.", row[10])
        data = json.loads(row[12])
        self.assertEqual({"segment": 0, "part": "particle"}, data["blank"])
        self.assertEqual("あるく", data["sentence"]["segments"][1]["text"])

    def test_a_gap_can_hide_the_end_of_an_engine(self):
        s = {"segments": [{"role": "a", "text": "ペン", "particle": "が"}, {"role": "b", "text": "赤い", "engine": "adjective"}]}
        self.assertEqual("い", course.gap_answer(s, {"segment": 1, "part": "end", "chars": 1}))
        self.assertEqual("ペンが赤＿＿", course.gap_prompt(s, {"segment": 1, "part": "end", "chars": 1}))

class CourseFilesTest(unittest.TestCase):
    """The real entries in tools/content/course."""

    @classmethod
    def setUpClass(cls):
        cls.entries = course.load(bc.COURSE_DIR)

    def test_the_course_has_no_problems(self):
        easy = None
        if bc.OUTPUT.exists():
            import check_course
            easy = check_course.easy_kanji(bc.OUTPUT)
        self.assertEqual([], course.problems(self.entries, GRAMMAR_IDS, easy))

    def test_entries_are_in_course_order(self):
        numbers = [e["number"] for e in self.entries]
        self.assertEqual(len(numbers), len(set(numbers)), "a course number is used twice")
        ids = [e["id"] for e in self.entries]
        self.assertEqual(ids, sorted(ids), "file order must follow the entry ids")

    def test_order_questions_do_not_hide_the_answer_in_the_options(self):
        for entry in self.entries:
            for q in entry.get("questions", []):
                if q["type"] == "order":
                    self.assertGreaterEqual(len(set(q["options"])), 2, f"{entry['_file']} #{q['id']}")


class BuiltCourseTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.db = sqlite3.connect(bc.OUTPUT)

    @classmethod
    def tearDownClass(cls):
        cls.db.close()

    def test_every_lesson_made_it_into_the_database(self):
        built = self.db.execute("SELECT COUNT(*) FROM course_lesson").fetchone()[0]
        self.assertEqual(len(course.load(bc.COURSE_DIR)), built)

    def test_every_lesson_has_its_questions(self):
        rows = self.db.execute(
            "SELECT l.id, COUNT(q.id) FROM course_lesson l LEFT JOIN course_question q ON q.lesson_id = l.id WHERE l.kind = 'lesson' GROUP BY l.id"
        ).fetchall()
        for lesson_id, count in rows:
            self.assertGreaterEqual(count, course.MIN_QUESTIONS, f"lesson {lesson_id}")


if __name__ == "__main__":
    unittest.main()
