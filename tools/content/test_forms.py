"""Tests of the Word forms sentences (forms.py): the forms, the filters, and the built database."""

import sqlite3
import unittest
from pathlib import Path

import forms
from forms import BA, CAUSATIVE, NEGATIVE, ONGOING, PAST, POLITE, POTENTIAL, TARA, TE, WANT

DB = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "assets" / "content.db"
f = frozenset


class ConjugationTest(unittest.TestCase):
    def test_forms_of_each_kind(self):
        self.assertEqual("食べたくなかった", forms.conjugations("食べる", "ichidan")[f([WANT, NEGATIVE, PAST])][0])
        self.assertEqual("行った", forms.conjugations("行く", "iku")[f([PAST])][0])
        self.assertEqual("こなかった", forms.conjugations("くる", "kuru", kana=True)[f([NEGATIVE, PAST])][0])
        self.assertEqual("ない", forms.conjugations("ある", "aru")[f([NEGATIVE])][0])
        self.assertEqual("よくない", forms.conjugations("いい", "ii")[f([NEGATIVE])][0])
        self.assertIn("静かではありません", forms.conjugations("静か", "na")[f([POLITE, NEGATIVE])])

    def test_no_more_than_three_forms(self):
        self.assertTrue(all(len(s) <= 3 for s in forms.possible_sets()))


class FilterTest(unittest.TestCase):
    def test_the_translation_must_show_the_form(self):
        fits = forms.translation_fits
        self.assertTrue(fits("to eat", f([PAST]), "I ate an apple."))
        self.assertFalse(fits("to eat", f([PAST]), "I eat an apple."))
        self.assertFalse(fits("to eat", f([POLITE]), "I ate an apple."))
        self.assertFalse(fits("to eat", f([NEGATIVE]), "I eat apples."))
        self.assertFalse(fits("to eat", f([PAST]), "I had an apple."))  # not the meaning the app shows
        self.assertTrue(fits("to read", f([ONGOING]), "He is reading a book."))
        self.assertFalse(fits("to live in", f([ONGOING]), "I live in Tokyo."))  # nothing says 住んでいる
        self.assertTrue(fits("to swim", f([POTENTIAL]), "He can swim."))
        self.assertTrue(fits("to go", f([CAUSATIVE]), "She makes me go."))
        self.assertFalse(fits("to kill", f([PAST]), "He killed him."))

    def test_the_form_must_end_there(self):
        self.assertFalse(forms.follows_well(f([forms.COMMAND]), "godan", "そうだ。"))  # 書け|そうだ
        self.assertFalse(forms.follows_well(f([TARA]), "adjective", "しい。"))  # 貧しかったら|しい
        self.assertFalse(forms.follows_well(f([POLITE, NEGATIVE]), "ichidan", "でした。"))
        self.assertTrue(forms.follows_well(f([TE]), "ichidan", "ください。"))
        self.assertFalse(forms.follows_well(f([BA]), "na", "ない。"))


class BuiltDatabaseTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(f"file:{DB.as_posix()}?mode=ro", uri=True)
        self.addCleanup(self.db.close)

    def test_every_form_has_sentences(self):
        found = {form for (text,) in self.db.execute("SELECT DISTINCT forms FROM form_sentence") for form in text.split(",")}
        self.assertEqual(set(forms.ORDER), found)

    def test_levels_and_words(self):
        rows = self.db.execute("SELECT s.jlpt, w.jlpt FROM form_sentence s LEFT JOIN word w ON w.id = s.word_id").fetchall()
        self.assertGreater(len(rows), 3000)
        self.assertTrue(all(word is not None and 1 <= level <= word for level, word in rows))


if __name__ == "__main__":
    unittest.main()
