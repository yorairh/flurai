# Grammar course 2.2: plan

Status: agreed on 2026-12-01. 2.2.0 to 2.2.6 (released) have the format, UI and lessons 1-82 with 7.5 and 8.5; 2.2.7 (branch `feature/course-2.2.7`) rewrites lessons 83-97 (note 92 included), the last ones: with it every entry of the course is format 2.

Built differently from the text below: the lesson body stays in `course_lesson.body` (now the JSON list of pages) and only `course_question` got a new column, `data`; `hides` on flags was not needed; the converter was run and deleted.

## Goal

Make the grammar course follow Cure Dolly's lessons (https://kellenok.github.io/cure-script/, source
github.com/Kellenok/cure-script `config/docs/en/*.md`) in their own terms and pictures, and make each lesson
a paged, visual lesson with a train-builder test and clear right/wrong feedback. The structure comes from
the "Organic Japanese" test APK (0.1.0); its colors and exact layout are not copied.

## Decisions (settled)

| # | Decision |
|---|---|
| Q1 | Same examples, same order of ideas, same terms and images as the transcript; written in our own short sentences (the transcript has no license, the repo is public). Never invent an example where the transcript has one. |
| Q2 | Use the transcript's vocabulary: A-car / main carriage, B-engine, zero (∅が), flag (は, も), white cars, white engines, logical particles, detectives. |
| Q2a | Remove our own course bans: train conventions (topic car, "zero is never the topic", 3-5 cars, "describer never the engine"), wording bans (A-car/B-engine, italics), our own titles. Titles become the transcript's lesson titles, trimmed of YouTube tails. Keep: every rule has an example, nothing shown twice, American English, `en` on Japanese questions, the kanji check. The "no lesson example in a question" check no longer applies to train and gap drills. |
| Q2b | Trains are segments with the transcript's roles (below). |
| Q2c | Our own Compose drawing of the transcript's pictures: A and B letters over the core cars, dark A-car and B-engine, white cars, a ghosted ∅ car, a flag on a pole, the particle as a vermilion badge. No transcript images shipped. |
| Q3, Q11 | A lesson is a pager of explicit pages that follow the transcript's `##` sections in order. A long page scrolls; pages are never split to fit. |
| Q5 | Question types: train builder (new), gap (new; every wrong option has its reason), unmask the flag (new), choice, tap, order. Snappers (stem/adjective) later. |
| Q6 | Pool of at least 20 per lesson, 10 asked, pass at 80%, checkups every 5 lessons, Test yourself. New: missed questions come back once at the end, unscored. |
| Q7, Q7a, Q7b | Rewrite in batches. 2.2.0: lessons 1-10 (12 entries: 1, 2, 3, 4, 5, 6, 7, 7.5, 8, 8.5, 9, 10). Then 12 entries per release: 2.2.1 = 11-22, 2.2.2 = 23-34, 2.2.3 = 35-46, 2.2.4 = 47-58, 2.2.5 = 59-70, 2.2.6 = 71-82, 2.2.7 = 83-94, 2.2.8 = 95-97 (notes count as entries). 2.2.0 converts every other entry mechanically so there is one format and one renderer. |
| 7a | Lesson 8b is renamed 8.5 (`number` and file name only; its id is already 85, so progress is safe). |
| Q8 | Out: units/locks, a drill Review tab, a furigana button on the lesson page. |
| Q8a | "Check my mistakes" card (below). |
| Q8b | Course tab redesign (below). |
| Q8c | Last page: "Take the test" (lesson) or "Done" (note, marks it read). Paging never jumps to another lesson. |
| Q9, Q9a | FluRai theme kept; all course colors are named tokens derived from the color scheme; light and dark both checked. A-car and B-engine stay dark in both modes. |
| Q10 | The `flurai-course-lesson` skill and CLAUDE.md's course section are rewritten in the same PR as the format. |
| Q12 | Surviving questions keep their ids; new questions get new, never reused ids. |
| Q13 | In a rewritten lesson, every wrong option of a gap/choice question needs its own reason (validator fails otherwise). Converted lessons fall back to the question's note. |

## 1. Content format (tools/content/course/*.json)

Lesson file, version 2 (`"format": 2` marks a rewritten lesson; converted ones get `"format": 1`, which
relaxes Q13 and the "follows the transcript" review):

```json
{
  "id": 10, "number": "1", "kind": "lesson", "jlpt": 5, "format": 2,
  "title": "The basic types of sentences",
  "summary": "...", "video": "https://www.youtube.com/watch?v=pSvH9vH60Ig",
  "source": "1-the-basic-types-of-sentences.md",
  "related": [526, 502, 529, 552],
  "sentences": {
    "s1": {"segments": [
             {"role": "a", "text": "さくら", "particle": "が"},
             {"role": "b", "text": "あるく", "engine": "verb"}],
           "gloss": "Sakura-が walks.", "en": "Sakura walks."}
  },
  "pages": [
    {"title": "Every sentence is a train", "train": "s1",
     "blocks": [{"type": "text", "text": "..."}]}
  ],
  "questions": [ ... ]
}
```

- `source` is the transcript file the lesson follows (checked to exist in a pinned list in `course.py`).
- **Segment roles** (from the transcript): `a` (A-car, the が car), `zero` (∅が, optional `stands` = "I"),
  `flag` (`flag`: は or も, optional `hides`: が/を…), `white` (a noun with another logical particle),
  `whiteEngine` (a describing or て-form engine), `linked` (linked engine), `b` (B-engine, `engine`: verb /
  copula / adjective). The particle is a field of the car, drawn as a badge. Furigana is added by the
  pipeline as today (`ruby` per segment).
- A page has a `title`, an optional featured `train` (a sentence id), and blocks: `text`, `example`,
  `table`, `keypoints`, `dialogue`, extra `train` blocks. A page scrolls when it is long.
- **Questions** (all keep `id`, `instruction`, `en`, `note`):
  - `train`: `sentence` (id) and `distractors` (segments). Answer = the sentence's segments in order.
  - `gap`: `sentence`, `blank` (segment index, or a particle of one), `options`, `answer`, `why`
    (map wrong option → reason).
  - `unmask`: `sentence` with a `flag`; options are what ∅ stands for; `why` per option.
  - `choice`, `tap`, `order` as today, `choice` with optional `why`.
- `course.py`: validate the new shape, the roles, a train's order (a B-engine is last), `why` coverage for
  format 2, the removed bans; `check_course.py` keeps working per entry.
- **Converter** (one-off script, `tools/content/convert_course_v2.py`, deleted after 2.2.0 lands): headings
  become page titles, the blocks under them the page; `diagram` cars become segments (`carriage`→`a`,
  `zero`→`zero`, `topic`→`flag` は, `white`→`white`/`whiteEngine` by whether it ends a clause, `engine`→`b`,
  splitting the trailing particle off a car's text); questions copied unchanged.

## 2. Database and logic

- Content db: `course_lesson` gets `pages` (JSON) and `sentences` (JSON) in place of `body`;
  `course_question` gets `sentence`, `blank`, `distractors`, `why`. Bump `ContentDatabase.version` (27 → 28),
  export the schema, re-run the pipeline. user.db: no change.
- `core/course/Course.kt`: parse pages, sentences and the new questions; pure and tested in `CourseTest`.
- `QuestionKind`: add `CourseTrain`, `CourseGap`, `CourseUnmask`; `Question` carries the segments,
  distractors and per-option reasons.
- `QuizRun`: answering a train (list of chosen pieces) and the end-of-test retry of missed questions
  (unscored, once); tested in `QuizRunTest`.
- Train-builder check (pure): compare the built train with the answer and name the first wrong part (the
  engine is missing / not last; the A-car or its particle is wrong; another car is wrong) for the feedback.
- **Check my mistakes:** `mistakesTest(progress, lessons, questions)` takes the missed ids of every lesson
  (oldest first, at most 20), skipping ids that no longer exist. A right answer removes the id, a wrong one
  keeps it. Lesson tests, checkups, Test yourself and this run all update `missed` (checkups do not today).
  `QuizKind.CourseMistakes`. No user.db or sync change (`missed` is already synced).

## 3. UI (ui/grammar, ui/tests, ui/components)

Visual direction: FluRai's indigo/vermilion/washi; the reference app's structure. Run `/impeccable` craft
rules on each screen; check every screen on the emulator in light and dark.

- **Course colors:** a `CourseColors` set (car, engine, white car, ghost car, flag, particle badge, track,
  right banner, wrong banner, and their on-colors) built from `MaterialTheme.colorScheme` in `ui/theme`,
  provided once; no hard-coded colors left in the course screens (today `TrainBlack`, `TrainWhite` and the
  lamp in `CourseScreens.kt`). Text contrast on banners and cars checked in both modes.
- **Train (`ui/components/Train.kt`):** one drawing used by the lesson, the builder and the feedback:
  A/B letters over the core cars, engine with a chimney, particle badge, ghosted ∅ car with what it stands
  for, a flag on a pole, white cars; under it the gloss line (italic) and the English. A train wider than the
  screen scrolls with the existing fade and arrow.
- **Lesson screen:** "LESSON 1" overline and a large title on top, the video credit kept; a
  `HorizontalPager` of page cards (swipe or Next), dots; the featured train at the top of a page; a long page
  scrolls inside the card; the last page shows "Take the test" or "Done". The header "Test" stays.
- **Question screens:** a type label ("TRAIN BUILDER", "FILL THE GAP", "WHO IS ∅?"), the English or the
  instruction, then the question:
  - Train builder: an empty track; pieces grouped as Words, Particles, Flags, Engines; tap a piece to put it
    on, tap a car on the track to take it off; Check.
  - Gap: the sentence with a blank box, options as tiles.
- **Feedback screen:** a full-width banner (right: green "Correct"; wrong: red "Not quite" plus the reason
  for the chosen option or the train-check message), "The answer" / "The train" with the train, gloss and
  English, then "Why" with the explanation and the grammar point. Continue.
- **Course tab:** "Next lesson" hero (number, title, summary, one button); "Test yourself" and "Check my
  mistakes (N)" side by side (the second hidden at 0); lesson rows with a status ring (new / tried / passed
  with a check and best score); checkups inline after every fifth lesson; notes labeled "Note".

## 4. Content rewrite (per batch)

For each entry of the batch, with its transcript page open:
1. Pages = the transcript's `##` sections in order; each page's train = the transcript's sentence for it.
2. Text: the transcript's ideas, examples and terms in our own short sentences; nothing it does not teach.
3. Questions: at least 20; a train builder for each key sentence, gaps with a reason for each wrong option,
   unmask for flag lessons, then choice/tap/order on new sentences.
4. Title = the transcript's title (trimmed); check the old title drifts noted in `docs/course-review/`
   (41, 43, 59 and others) as their batch comes up.
5. `check_course.py`, the pipeline, unit tests; open every page and the test on the emulator, light and dark.

## 5. Releases

| Version | Contents |
|---|---|
| 2.2.0 | Format 2, converter run on all entries, new lesson/test/feedback/course-tab UI, Check my mistakes, retry, course colors; lessons 1-10 (12 entries) rewritten; 8b → 8.5; skill and CLAUDE.md updated. |
| 2.2.1 - 2.2.8 | 12 entries rewritten per release (table in Q7 above); content only, no Kotlin change. |

Each release: one branch and PR, unit tests and lint, a signed test APK as a GitHub pre-release, install
over the previous version, approval, then `tools/release.sh`. `versionCode` +1, `docs/releases/<version>.md`.

## 6. Order of work for 2.2.0

1. Format and validator (`course.py`, tests) and the converter; run it; rebuild the db.
2. Kotlin parsing, `QuestionKind`s, `QuizRun` retry, train check, mistakes test (with tests).
3. Course colors and the train component.
4. Lesson pager, question screens, feedback screen, course tab.
5. Rewrite lessons 1-10 against the transcript.
6. Skill and CLAUDE.md; release notes; emulator pass in light and dark; test APK.

Steps 3-4 and step 5 can run in parallel once steps 1-2 have fixed the format.
