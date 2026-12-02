---
name: flurai-course-lesson
description: How to write, rewrite, fix or extend a lesson (or study note) of the FluRai grammar course (tools/content/course/*.json), which follows Cure Dolly's Organic Japanese lessons. Use whenever the user wants a new course lesson or note, wants to rewrite a batch of lessons against the original, wants to change a lesson's pages, trains, tables or test questions (train builder, gap, who is ∅, choice, tap, order), or reports a bug in a course lesson (furigana, layout, wrong question, wrong train), even if they only say "lesson 5", "rewrite lessons 11-22" or "fix the course test". Covers the file format, following the transcript, the train roles, the question rules, the checks, and how the rebuilt content reaches phones.
---

# Writing a FluRai grammar-course lesson

The course is one JSON file per entry in `tools/content/course/NNN-slug.json`; file name order is the course order. `tools/content/course.py` validates them and the pipeline turns them into `course_lesson` / `course_question` rows of `content.db`. `CLAUDE.md` ("Grammar course") has the rules in short; this skill is the working procedure. Copy from a rewritten lesson (`"format": 2`): `010-basic-sentences.json` (lesson 1) for the basics, `030-topic-wa.json` (lesson 3) for flags and zero cars, `090-subject-and-desire.json` (lesson 9) for a long lesson. The plan and the batches are in `docs/course-2.2/PLAN.md`.

**A course change is JSON only.** Edit the lesson file, run the pipeline, build. No Kotlin change and no `ContentDatabase.version` bump: the pipeline writes `content.db.stamp` and the app copies the new content by itself.

## 1. Follow the original lesson

The course follows Cure Dolly's lessons, transcribed at **https://kellenok.github.io/cure-script/** (source: github.com/Kellenok/cure-script, `config/docs/en/<n>-<slug>.md`, with the original pictures in `config/docs/media`). Clone it once and read the whole page of the lesson, and the one before it.

- **Same order of ideas, same examples, same terms and images** as the transcript: A-car / main carriage, B-engine, zero (∅が), flags (は, も), white cars, white engines, logical particles, detectives, sticky stems, "is-red", the one-way equals sign. If the transcript has an example, use it; never invent one in its place. Add a sentence only where the transcript has none for a point, and keep it as simple as the transcript's.
- **Write it in your own short sentences.** The transcript and the video have no license, so never paste its wording. Short paragraphs, plain words, American English (practice, favor, license).
- **Teach only what the transcript teaches in that lesson.** A question may not test a rule or a word use the lesson never shows (lesson 8.5 teaches と only as "and", so no "together with" questions). Notes in the transcript by its editor (the `::: info` boxes) are not Cure Dolly's lesson: don't teach them.
- Where the transcript's model and everyday Japanese differ (水が飲みたい vs 水を飲みたい), teach the model and never mark the everyday form wrong: leave it out of the options.
- **Title** = the original lesson's title, cut of YouTube tails ("Helper verbs & the potential helper verb" → "Helper Verbs and the Potential Helper Verb"). `source` = the transcript's file name. Keep `video` (the credit) and `related`.

## 2. The file

```json
{
  "id": 10, "format": 2, "number": "1", "kind": "lesson", "jlpt": 5,
  "title": "...", "summary": "...", "video": "https://www.youtube.com/watch?v=...",
  "source": "1-the-basic-types-of-sentences.md", "related": [526],
  "sentences": {"s1": {"segments": [...], "gloss": "Sakura-が walks.", "en": "Sakura walks."}},
  "pages": [{"title": "Every sentence is a train", "train": "s1", "blocks": [...]}],
  "questions": [...]
}
```

- `id` = number x 10 (7.5 is 75, 8.5 is 85); file name `<id padded to 3>-<slug>.json`. **Entry ids and question ids are stored in learners' progress and never change.** In a rewrite, keep the id of every question that survives (same idea, maybe reworded) and give new questions new, never-used ids.
- A lesson has `kind: "lesson"`, `jlpt` and at least 20 questions; a note has `kind: "note"`, no `jlpt`, no questions.
- `format: 2` = rewritten against the transcript (strict checks). `format: 1` = an old entry moved to pages as it was; it is rewritten in its batch.

### Pages

**One page per `##` section of the transcript, in order** (an intro before the first `##` is a page too). A long section stays one page: the page scrolls; never split a section awkwardly. Each page: a `title` (the section's idea), an optional `train` (the key of the sentence the page is about, drawn at the top), then `blocks`:

`text` (`**bold**` only), `example` (`jp`, `en`), `train` (`sentence`: another sentence on the same page), `table` (`title`, `rows`, first row the header; short cells), `keypoints` (`title`, `items`; one "Remember" box on the last page, see below), `dialogue` (`lines` of `who`, `jp`, `en`), `heading` (rarely needed).

**The summary.** The app (`withSummaryPage` in `core/course/Course.kt`) takes the **last `keypoints` block of the last page**, whatever its title, off that page and shows it as a closing page of its own, "Summary", as a plain list without the box. A title other than "Remember" stays as the list's heading. So put the lesson's summary there, and only there: key points meant to stay inside a section go on an earlier page. Text on the last page must not lean on the box ("these are…", "below"), since the box is no longer under it. Lessons without a closing box simply have no Summary page.

Give most pages a featured train: it is what the learner sees first. Explain the idea before its recipe, and every rule the learner must apply gets an example (a train, an `example` or a table row from the transcript).

### Sentences and the train

A sentence is a list of `segments`, drawn as the transcript draws its trains:

| role | what | fields |
|---|---|---|
| `a` | A-car, the main carriage (black, big A over it) | `text`, `particle` (が) |
| `b` | B-engine, last car (black, big B) | `text`, `engine`: `verb` / `copula` / `adjective` |
| `zero` | the invisible carriage ∅ (dashed) | `particle` (usually が; ∅を exists), `stands` ("I", "it, the dish") |
| `flag` | は or も, a flag on a pole over the noun | `text`, `particle` (は/も) |
| `white` | a white car: a noun with another logical particle (or none, like a time word) | `text`, `particle` |
| `whiteEngine` | an engine that only describes (あかい before ペン, たべて before いる) | `text` |
| `linked` | a linked engine | `text` |
| `plain`, `particle` | loose pieces (stems, helpers) | `text` |

Any car may have `unseen: true` (understood, not said; drawn dashed, written in brackets) and a short `label`. The particle is a field of its car, never part of `text`. A noun + だ is one `b` (`日本人だ`, `copula`); a negative engine (ない, なかった, ではない) is an `adjective` engine, as the transcript says. Every sentence has a `gloss` in the transcript's literal style ("Pen-が is-red.", "As for me, (∅が) = eel.") and natural `en`. In `format: 2` the train must end with exactly one `b`.

## 3. Questions

All questions have `id`, `instruction` (one short line), `note` (the one-line why, shown under "Why"). Types:

- **`train`** (train builder): `sentence` + `distractors` (1-3 segments whose pieces tempt a real mistake: the wrong particle, the bare noun without だ, the wrong form like `あるく` for `あるいて`, `いる` where `ある` belongs). The learner builds the train from words, particles, flags and engines; the app accepts word+particle cars in another order unless the train has a white engine, and says what is wrong. Make one for each key sentence of the lesson (about 6).
- **`gap`**: `sentence` + `blank` (`{"segment": i, "part": "particle"}`, `"text"`, or `"end"` with `"chars": n` for the end of a word like the い of 赤い or the って of 待って) + `options` + `answer` (its option must be exactly what the blank hides) + `why`.
- **`unmask`**: a `sentence` with a `zero` car; `instruction` gives the context ("At a café your friend says:"); `options` are who ∅ is; `why`.
- **`choice`**: `prompt` (may be ""), `options` 2-5, `answer` index, `why`; `en` when the prompt is a Japanese sentence.
- **`tap`**: `options` are the words of a sentence, `answer` the one to tap, `en`.
- **`order`**: `prompt` (what to build), `options` = pieces in the right order (3+), optional `alt`, `en`.

**`why` is required in format 2**: for every wrong option of a choice, gap or unmask question, one sentence saying why *that* option is wrong, in the lesson's own terms ("だ belongs to the engine: it is the equals sign. It cannot link a carriage to an engine."). It is shown in the red banner when the learner picks it.

Rules (`course.py` enforces the first four):
- At least 20 questions per lesson (about 6 train, 5-7 gap, a few unmask where the lesson has zero cars, the rest choice/tap/order).
- `train`, `gap` and `unmask` drill the lesson's own sentences on purpose. **choice, tap and order must use new sentences**: repeating a lesson example or train sentence fails.
- Kanji above N4 that the lesson does not show fail (`extraKanji` only when justified). A Japanese sentence needs `en`.
- Never ask for a form of a word the learner wasn't given or a rule the lesson doesn't state (no godan て-forms before lesson 5; give the verb in the instruction when asking for its form).
- Wrong options are plausible mistakes of the same shape (particles among particles, endings among endings), never nonsense.
- The test asks 10 at random and missed ones come back once at the end, so every question must stand alone.

## 4. Check

```bash
python -X utf8 tools/content/check_course.py <id>     # one entry, no rebuild; prints every problem
python -X utf8 tools/content/build_content.py         # rebuilds content.db AND content.db.stamp (minutes)
python -X utf8 -m unittest discover tools/content     # incl. test_course.py and the stamp check
```

## 5. Get it to a phone

1. Run the pipeline and the tests. Commit the lesson JSON, `app/src/main/assets/content.db` and `content.db.stamp` together (plus `tools/content/word_ids.tsv` if it changed).
2. Build with Android Studio's JDK (`CLAUDE.md`), `./gradlew assembleRelease`, `adb install -r` the APK.
3. On the emulator open Learn → Grammar → the lesson: swipe through every page, then take the test and answer some questions wrong on purpose.
4. Old text still showing? The stamp was not regenerated: re-run the pipeline.

For a release also bump `versionCode`/`versionName` and add `docs/releases/<version>.md`. Only a change to a content table (a new column) needs a `ContentDatabase.version` bump: run `./gradlew kspDebugKotlin` **before** the pipeline and delete the previous schema file.

## 6. Looking at the result

Go through the transcript section by section next to the pages: every idea and example of the transcript is on a page, in the same order, and nothing is there that the transcript doesn't teach. Then the questions: each answer follows from something a page shows, and each `why` is true for its option.

On screen (light and dark): every train fits or scrolls with the fade, the A and B line up, the gloss reads well, furigana is right (bold only whole words: `**食べて**いる`, never `食べ**て**`; fix a wrong reading with `readings`: `{"行いて": "{行|い}いて"}`), tables keep one line per row, and the title and summary match what the lesson ended up teaching.
