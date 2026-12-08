---
name: flurai-course-lesson
description: How to write, fix or extend a lesson (or study note) of the FluRai grammar course (tools/content/course/*.json), which follows Cure Dolly's Organic Japanese lessons. Use whenever the user wants a new course lesson or note, wants to change a lesson's pages, trains, tables, summary or test questions (train builder, gap, who is ∅, choice, tap, order), or reports a bug in a course lesson (furigana, layout, wrong question, wrong answer, wrong train), even if they only say "lesson 5" or "fix the course test". Covers the file format, following the transcript, the train roles, the question rules, the checks, and how the rebuilt content reaches phones.
---

# Writing a FluRai grammar-course lesson

The course is one JSON file per entry in `tools/content/course/NNN-slug.json`; file name order is the course order. `tools/content/course.py` validates them and the pipeline turns them into `course_lesson` / `course_question` rows of `content.db`. `CLAUDE.md` ("Grammar course") has the rules in short; this skill is the working procedure.

Every entry (lessons 1-97 with 7.5 and 8.5, and the notes) is `"format": 2`: written against the original lesson, with the strict checks. Write every new or changed entry in format 2. Copy from an existing one: `010-basic-sentences.json` (lesson 1) for the basics, `030-topic-wa.json` (lesson 3) for flags and zero cars, `090-subject-and-desire.json` (lesson 9) for a long lesson, `920-loanwords-note.json` for a note.

**A course change is JSON only.** Edit the lesson file, run the pipeline, build. No Kotlin change and no `ContentDatabase.version` bump: the pipeline writes `content.db.stamp` and the app copies the new content by itself.

## 1. Follow the original lesson

The course follows Cure Dolly's lessons, transcribed at **https://kellenok.github.io/cure-script/** (source: github.com/Kellenok/cure-script, `config/docs/en/<n>-<slug>.md`, with the original pictures in `config/docs/media`). Clone it once and read the whole page of the lesson (the entry's `source` names the file), and the one before it.

- **Same order of ideas, same examples, same terms and images** as the transcript: A-car / main carriage, B-engine, zero (∅が), flags (は, も), white cars, white engines, logical particles, detectives, sticky stems, "is-red", the one-way equals sign. If the transcript has an example, use it; never invent one in its place. Add a sentence only where the transcript has none for a point, and keep it as simple as the transcript's.
- **Write it in your own short sentences.** The transcript and the video have no license, so never paste its wording. Short paragraphs, plain words, American English (practice, favor, license).
- **Teach only what the transcript teaches in that lesson.** A question may not test a rule or a word use the lesson never shows (lesson 8.5 teaches と only as "and", so no "together with" questions; lesson 96 shows 通り after a few words, so no questions on other noun or verb + 通り). Notes in the transcript by its editor (the `::: info` boxes) are not Cure Dolly's lesson: don't teach them.
- Where the transcript's model and everyday Japanese differ (水が飲みたい vs 水を飲みたい), teach the model and never mark the everyday form wrong: leave it out of the options.
- **Point only to lessons that exist.** "As in lesson 75" must name a course entry that teaches it; when the transcript refers to one of her other videos (のだ has none in the course), say "Cure Dolly made a separate video on it" instead of a lesson number.
- **Title** = the original lesson's title, cut of YouTube tails ("Helper verbs & the potential helper verb" → "Helper Verbs and the Potential Helper Verb"). `source` = the transcript's file name. Never remove `video` (the credit); keep `related`.

## 2. The file

```json
{
  "id": 10, "format": 2, "number": "1", "kind": "lesson", "jlpt": 5,
  "title": "...", "summary": "...", "video": "https://www.youtube.com/watch?v=...",
  "source": "1-the-basic-types-of-sentences.md", "related": [526],
  "readings": {"吾輩": "{吾輩|わがはい}"}, "extraKanji": "鷲",
  "sentences": {"s1": {"segments": [...], "gloss": "Sakura-が walks.", "en": "Sakura walks."}},
  "pages": [{"title": "Every sentence is a train", "train": "s1", "blocks": [...]}],
  "questions": [...]
}
```

- `id` = number x 10 (7.5 is 75, 8.5 is 85); file name `<id padded to 3>-<slug>.json`.
- A lesson has `kind: "lesson"`, `jlpt` 1-5 and at least 20 questions. A note has `kind: "note"`, `format` 2 and `source` like a lesson, but no `jlpt` and no questions.
- `summary`: a few sentences on what the lesson ended up teaching, in its order; update it whenever the pages change.
- `related`: ids of `grammar_point` rows (the Reference tab); the checker fails on an id that does not exist.
- `readings` (optional): text → furigana markup, for a spelling the dictionary reads the wrong way or splits badly. The markup must spell the same text (`{"立ち会う": "{立|た}ち{会|あ}う"}`). A value with no braces (`{"家": "家"}`) turns furigana off for that text: use it where the reading would give an answer away or where a kanji has two readings the lesson is contrasting (家 as いえ or うち).
- `extraKanji` (optional): **one string** of kanji above N4 that questions may use although the lesson doesn't show them (`"矢張"`). Only when the word is the lesson's point; otherwise use an easier word.

### Question ids never change

**Entry ids and question ids are stored in learners' progress.** When you change a lesson:
- Keep the id of every question that survives (same idea, maybe reworded).
- A dropped question's id is retired for good; never give it to another question.
- New questions get ids above **the highest question id the file has ever had**, including ids that exist only in git history. The checker only sees the current file, so look it up first:

```bash
f=tools/content/course/970-uchi.json
git log --all --follow --name-only --format=%h -- "$f" | awk 'NF' | paste - - \
  | while read h p; do git show "$h:$p" 2>/dev/null; echo; echo "%%%"; done \
  | python -X utf8 -c "import sys,json; print(max(q['id'] for t in sys.stdin.read().split('%%%') if t.strip() for q in json.loads(t).get('questions', [])))"
```

### Pages

**One page per `##` section of the transcript, in order** (an intro before the first `##` is a page too). A long section stays one page: the page scrolls; never split a section awkwardly. Each page: a `title` (the section's idea), an optional `train` (the key of the sentence the page is about, drawn at the top), then `blocks`:

`text` (`**bold**` only), `example` (`jp`, `en`), `train` (`sentence`: another sentence on the same page), `table` (`title`, `rows`, first row the header; short cells), `keypoints` (`title`, `items`; the "Remember" box on the last page, see below), `dialogue` (`lines` of `who`, `jp`, `en`), `heading` (a sub-section inside a page, rarely needed).

**The summary.** The app (`withSummaryPage` in `core/course/Course.kt`) takes the **last `keypoints` block of the last page**, whatever its title, off that page and shows it as a closing page of its own, "Summary", as a plain list without the box. A title other than "Remember" stays as the list's heading. So put the lesson's summary there, and only there: key points meant to stay inside a section go on an earlier page. Text on the last page must not lean on the box ("these are…", "below"), since the box is no longer under it. An entry without a closing box simply has no Summary page.

Give most pages a featured train: it is what the learner sees first. Explain the idea before its recipe, and every rule the learner must apply gets an example (a train, an `example` or a table row from the transcript).

### Sentences and the train

A sentence is a list of `segments`, drawn as the transcript draws its trains:

| role | what | fields |
|---|---|---|
| `a` | A-car, the main carriage (black, big A over it) | `text`, `particle` (が) |
| `b` | B-engine, last car (black, big B) | `text`, `engine`: `verb` / `copula` / `adjective` |
| `zero` | the invisible carriage ∅ (dashed) | `particle` (usually が; ∅を exists), `stands` ("I", "it, the dish") |
| `flag` | は or も, a flag on a pole over the noun | `text`, `particle` (は/も) |
| `white` | a white car: a noun with another logical particle (or none, like a time word or そのうち) | `text`, `particle` |
| `whiteEngine` | an engine that only describes (あかい before ペン, たべて before いる) | `text` |
| `linked` | a linked engine | `text` |
| `plain`, `particle` | loose pieces (stems, helpers) | `text` |

Any car may have `unseen: true` (understood, not said; drawn dashed, written in brackets) and a short `label`. The particle is a field of its car, never part of `text`. A noun + だ is one `b` (`日本人だ`, `copula`); a negative engine (ない, なかった, ではない) is an `adjective` engine, as the transcript says. **Every train ends with exactly one `b`, and that `b` has its `engine`.** Every sentence has a `gloss` in the transcript's literal style ("Pen-が is-red.", "As for me, (∅が) = eel.") and natural `en`.

## 3. Questions

All questions have `id`, `instruction` (one short line), `note` (the one-line why, shown under "Why"). Types:

- **`train`** (train builder): `sentence` + `distractors` (1-3 segments whose pieces tempt a real mistake: the wrong particle, the bare noun without だ, the wrong form like `あるく` for `あるいて`, `いる` where `ある` belongs). The learner builds the train from words, particles, flags and engines; the app accepts word+particle cars in another order unless the train has a white engine, and says what is wrong. Make one for each key sentence of the lesson (about 6).
- **`gap`**: `sentence` + `blank` + `options` + `answer` + `why`. The blank is `{"segment": i, "part": "particle"}` (the car's particle), `"text"` (the car's whole text), or `"end"` with `"chars": n` (the last n characters of the text, like the い of 赤い or the って of 待って). **`chars` counts characters, and a kanji is one**: for 来次第 hiding 次第 is `"chars": 2`. The answer option must be exactly what the blank hides, and every option must fit the same slot.
- **`unmask`**: a `sentence` with a `zero` car; `instruction` gives the context ("At a café your friend says:"); `options` are who ∅ is; `why`.
- **`choice`**: `prompt` (may be ""), `options` 2-5, `answer` index, `why`; `en` when the prompt is a Japanese sentence.
- **`tap`**: `options` are the words of a sentence, `answer` the one to tap, `en`.
- **`order`**: `prompt` (what to build), `options` = pieces in the right order (3+), optional `alt` (other natural orders), `en`.

**`why` is required**: for every wrong option of a choice, gap or unmask question, one sentence saying why *that* option is wrong, in the lesson's own terms ("だ belongs to the engine: it is the equals sign. It cannot link a carriage to an engine."). It is shown in the red banner when the learner picks it. Keys are the option texts exactly.

Rules `course.py` enforces (`check_course.py` lists every one it finds):
- At least 20 questions per lesson (about 6 train, 5-7 gap, a few unmask where the lesson has zero cars, the rest choice/tap/order).
- `train`, `gap` and `unmask` drill the lesson's own sentences on purpose. **choice, tap and order must use new sentences**: a prompt, the joined pieces of a tap or order, or a long option that repeats an `example` or a sentence the pages show fails. The comparison looks at kana and kanji only, so changing punctuation or spaces doesn't make a sentence new; change the words.
- Kanji above N4 that the lesson doesn't show fail, unless listed in `extraKanji`.
- A question that shows a Japanese sentence needs `en` (a sentence question can use its sentence's `en`).

Rules only you can check:
- **`en` must not give the answer away.** For a question asking what a word means, translate neutrally or leave the key word out; drop `en` from a choice whose prompt is English.
- **Furigana must not give the answer away.** Questions get furigana like the pages; if a reading would reveal the answer (a reading question, a word written two ways), switch it off with `readings` or ask another way.
- Never ask for a form of a word the learner wasn't given or a rule the lesson doesn't state (no godan て-forms before lesson 5; give the verb in the instruction when asking for its form).
- Wrong options are plausible mistakes of the same shape (particles among particles, endings among endings), never nonsense, and never a correct everyday form.
- The test asks 10 at random and missed ones come back once at the end, so every question must stand alone.
- No copyrighted text: no song lyrics, no quotes beyond a word or a title.

## 4. Check

```bash
python -X utf8 tools/content/check_course.py <id>...   # entries by id (970), no rebuild; prints every problem
python -X utf8 tools/content/build_content.py          # rebuilds content.db AND content.db.stamp (minutes)
python -X utf8 -m unittest discover tools/content      # incl. test_course.py and the stamp check
```

The pipeline also rewrites `app/src/main/assets/dictionary.db` and its stamp (Git LFS). A course change doesn't touch the dictionary, so restore them afterwards: `git checkout -- app/src/main/assets/dictionary.db app/src/main/assets/dictionary.db.stamp`.

## 5. Get it to a phone

1. Run the pipeline and the tests. Commit the lesson JSON, `app/src/main/assets/content.db` and `content.db.stamp` together (plus `tools/content/word_ids.tsv` if it changed).
2. Build with Android Studio's JDK (`CLAUDE.md`): `./gradlew testDebugUnitTest lintDebug assembleRelease`.
3. **Send the test build first.** As soon as the build passes, push and publish the release APK as a `test-<slug>` pre-release (`CLAUDE.md`, "Workflow and releases"; if the branch already has one, replace its APK with `gh release upload test-<slug> <apk> --clobber`), and give the user the link. The user then tests on the phone while you check on the emulator.
4. Then `adb install -r` the release APK on the emulator. Give the app a few seconds on its first start: it copies the new content then. Open Learn → Grammar → the lesson: swipe through every page to the Summary, then take the test and answer some questions wrong on purpose to see each `why` and the retry at the end. If you find a problem, fix it, push, replace the APK in the same pre-release (`--clobber`), and tell the user what changed.
5. Old text still showing? The stamp was not regenerated: re-run the pipeline.
6. For a release, see `CLAUDE.md` ("Workflow and releases"): `versionCode`/`versionName` and `docs/releases/<version>.md`. Only a change to a content table (a new column) needs a `ContentDatabase.version` bump: run `./gradlew kspDebugKotlin` **before** the pipeline and delete the previous schema file.

## 6. Looking at the result

Go through the transcript section by section next to the pages: every idea and example of the transcript is on a page, in the same order, and nothing is there that the transcript doesn't teach. Then the questions: each answer follows from something a page shows, each `why` is true for its option, and neither the `en` nor the furigana gives an answer away.

On screen (light and dark): every train fits or scrolls with the fade, the A and B line up, the gloss reads well, furigana is right (bold only whole words: `**食べて**いる`, never `食べ**て**`; fix a wrong reading with `readings`: `{"行いて": "{行|い}いて"}`), tables keep one line per row, and the title and summary match what the lesson ended up teaching.
