---
name: flurai-story
description: How to add, fix or extend a story in FluRai's Reading → Stories tab (tools/content/stories/NNNN-slug.json, picture books from Global Storybooks with pictures, recorded narration, furigana, English, long-press word lookup and a comprehension check). Use whenever the user wants a new story ("add a story", "add 0123", "another N5 story", "more stories for N4"), wants to change a story's pages, word splits, furigana, English or questions, or reports a bug in a story (wrong word in the bubble, wrong reading, wrong answer, missing picture or audio, a story that will not download). Covers choosing a story, fetching it, finishing the draft by hand, the question rules, the checks, publishing its pictures and narration for download, and getting it to a phone.
---

# Adding a FluRai story

One JSON file per story in `tools/content/stories/NNNN-slug.json`, where NNNN is the Global Storybooks number. The pictures and narration live in `tools/content/stories/media/NNNN/` and are **not in the app**: the pipeline packs them into a zip, `publish_story.py` uploads it to the permanent `stories-media` GitHub release, and the app downloads it when the learner taps the story. Only the cover is in the app, as `app/src/main/assets/story_covers/NNNN.jpg`. `tools/content/story.py` checks the stories, and the pipeline writes them to the `story` table of `content.db`. `CLAUDE.md` has the short version under "Stories"; this skill is the working procedure. Copy from `0087-i-like-to-read.json` (本を読むのが好き！, N5, 8 pages), the first story, built this way.

**A story is content only.** Add the JSON and the media, run the pipeline, publish the media, and build. There is no Kotlin change and no `ContentDatabase.version` bump. The app shows every row of the `story` table, sorted from easiest to hardest level and then by id.

## 1. Choose a story

The source is **Global Storybooks Japanese**: https://global-asp.github.io/storybooks-japan/ (CC BY; the story pages are `.../stories/ja/NNNN`). A story qualifies only if it has all of these:

- **Japanese text:** `global-asp/global-asp`, folder `ja/NNNN_*.md`.
- **English text:** `global-asp/asp-source`, folder `en/NNNN_*.md`. It must have the same number of `##` pages as the Japanese.
- **Pictures:** `gsn-imagebank/NNNN/01.jpg`… on raw.githubusercontent.com.
- **Japanese narration:** `globalstorybooks.net/media/audio/ja/NNNN/mp3/01.mp3`…. Not every story has audio. A story without it doesn't qualify, because the reader needs a narrator file for every page.

Global Storybooks levels run 1–5. Their level 1–2 stories suit N5, and level 3 suits N4. Above that the language gets hard, so judge each story by its words, not by the site's level (see 3). Prefer stories with short pages, a clear plot that questions can ask about, and everyday words. Avoid a story already in `tools/content/stories/`.

## 2. Fetch it

```bash
python -X utf8 tools/content/fetch_story.py 0123
```

This downloads the Japanese and English Markdown, the pictures and the MP3s (cached in `tools/content/.cache/stories`). It puts the media in `tools/content/stories/media/0123/`, copies the cover to `app/src/main/assets/story_covers/0123.jpg`, and writes a draft `tools/content/stories/0123-<english-slug>.json` (it never overwrites one that exists). **File 01 is the cover and title (picture and audio); 02 onwards are the pages in order.** Open a few pictures and listen to an MP3 or two to confirm they line up with the text. If the English and Japanese page counts differ, the script stops; compare the two Markdown files by hand.

## 3. Finish the draft by hand

The draft has the pages, their English and the credits. You still need to:

- **`jlpt`**: the draft says 5. Set the real level: the hardest common word and grammar on the pages (most N5 stories have one or two N4 words, like あげる in 0087; that is fine). After the build, list the level of every word (snippet in 8). A story full of words above its level belongs at the higher level.
- **`credits`**: the draft fills `text`, `illustration` and `translation` from the Markdown, and puts "Global Storybooks" as the narrator. Replace that with the narrator's name from the story's page on globalstorybooks.net (Japanese) when it is given. `license` must be one of `CC BY 3.0`, `CC BY 4.0`, `CC BY NC 3.0` or `CC BY NC 4.0`, written with spaces, not dashes.
- **`en`**: check that each page's English matches its Japanese. Global Storybooks translated the English into Japanese, so the two sometimes differ ("I like to read." for 本が読みたいな。). Keep the original English unless it is plainly wrong for the Japanese.
- **`words`** for every page. Split `text` into segments that join back to exactly `text`, punctuation and spaces included:
  - **a plain string** for particles, endings, punctuation and anything not worth looking up: `"が"`, `"かな？"`, `"んだ。"`
  - **`[surface, dictionary form]`** for a word: `["読みたい", "読む"]`, `["寝ている", "寝る"]`, `["忙しそう", "忙しい"]`, `["本", "本"]`. The dictionary form is how the word is listed. The app's `Lexicon` can't deconjugate, so this is what makes inflected words tappable.
  - Keep a verb's helper inside the word when it belongs to its meaning (`["寝ている", "寝る"]`). Split off a separate helper verb that is a word of its own (`["読んで", "読む"], ["あげよう", "あげる"]`).
  - The form resolves like `WordSource.resolve`: a built-in JLPT word by expression, then another spelling, then its reading (easiest level first), else a JMdict entry with that spelling (お婆ちゃん, お爺ちゃん). Use the spelling the story uses. If a form doesn't resolve, the build says so: try the kanji spelling, the kana or the plain dictionary form.
  - Every page needs at least one word that can be looked up.
- **`readings`** (optional) fixes a wrong furigana guess, like the course's: `{"四回": "{四|よん}{回|かい}"}`. The markup must spell the same text. It applies to the title, pages, prompts and options.
- **`questions`**: see 4.

## 4. Questions

The check is 5–7 multiple-choice questions (at least 3), all in Japanese at the story's level. Each one has:

- `id`: whole numbers from 1. They are stored in learners' results, so never renumber or reuse an id. A new question gets a new id.
- `prompt` (Japanese) and `promptEn`
- `options` (Japanese, 2–4) and `optionsEn`, the same length
- `answer`, the index of the right option. Put the right option first (0): the app shuffles the options.
- `why`: for **every wrong option**, one English sentence on why it is wrong, quoting the page that settles it (`"The page says 妹は寝ている: \"my sister is asleep.\""`). Keys are the option texts exactly.

The learner sees the questions in Japanese only. `promptEn` and `optionsEn` appear after answering (in the feedback and on the result screen), so they are still required.

What makes a good question:

- **The answer comes from the story**, not from general knowledge. Ask who, what and how about the plot, one question per main event, plus one about the ending. A counting or "why" question is fine when the pages settle it (0087 asks how many times the child asks 誰に読んであげようかな).
- **Use the story's own words and grammar**, in simple question forms: 何をしていますか, 誰に, どうですか, ～ですか (はい/いいえ). Don't use words or kanji harder than the story.
- **Wrong options are plausible**: things that happen to someone else in the story, or an action the picture suggests. Never nonsense, never a second right answer.
- **The furigana must not give the answer away**, and nor should the English, which the learner only sees after answering anyway.
- Each question stands alone: the app asks them in a shuffled order and repeats missed ones at the end.

## 5. Check and build

```bash
python -X utf8 tools/content/build_content.py         # rebuilds content.db and content.db.stamp (~6 min)
python -X utf8 -m unittest discover tools/content     # incl. test_story.py and the stamp check
```

The build stops with "The stories have problems:" and lists every problem: segments that don't spell the text, a form that doesn't resolve, a missing `en`, a missing `why`, a bad answer index, an `optionsEn` length that doesn't match, missing media or cover, or a wrong file name prefix. Fix them and run it again. Run it in the background; it takes minutes.

The pipeline also rewrites `app/src/main/assets/dictionary.db` and its stamp (Git LFS). A story doesn't change the dictionary, so restore them afterwards:

```bash
git checkout -- app/src/main/assets/dictionary.db app/src/main/assets/dictionary.db.stamp
```

## 6. Publish the media

The app downloads a story's pictures and narration from the `stories-media` GitHub release and checks them against the size and SHA-256 that the pipeline stored in `content.db`. So after every build that adds a story or changes its media, publish them:

```bash
python -X utf8 tools/content/publish_story.py 0123      # uploads 0123.zip (replaces an older one)
python -X utf8 tools/content/publish_story.py --check    # every story of content.db is published and matches
```

Do this before the test build: an unpublished story shows "This story isn't available to download yet", and a stale zip fails as "damaged". The zip is the same bytes on every build, so publishing again changes nothing unless the media changed. **Never delete the `stories-media` release.**

## 7. Send the test build first

As soon as the build, the checks and the publishing are done, get the story to the user's phone. Do this **before** the emulator check, so the user can test it while the emulator runs:

1. Commit together:
   - the story JSON
   - `tools/content/stories/media/NNNN/` and `app/src/main/assets/story_covers/NNNN.jpg`
   - `app/src/main/assets/content.db` and `content.db.stamp`
   - `tools/content/word_ids.tsv`, if it changed
2. Run `./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease` with Android Studio's JDK.
3. Push, and send the release APK through a `test-<slug>` pre-release (`CLAUDE.md`, "Workflow and releases"). If the branch already has one, replace its APK with `gh release upload test-<slug> <apk> --clobber`. Give the user the link right away, with what to check (the voice above all, since the emulator has no sound).
4. If the app still shows the old story list, the stamp was not regenerated: re-run the pipeline.

## 8. Look at the result (while the user tests)

The level of every word in a story, from the built db (here 87):

```bash
python -X utf8 - <<'EOF'
import sqlite3, json
db = sqlite3.connect('app/src/main/assets/content.db')
pages = json.loads(db.execute("select pages from story where id=87").fetchone()[0])
ids = sorted({s['word'] for p in pages for s in p['segments'] if s.get('word')})
for i in ids:
    print(i, db.execute("select expression, jlpt from word where id=?", (i,)).fetchone() or "JMdict entry (not JLPT)")
EOF
```

Then check the furigana of each page in the `ruby` field: one reading per kanji (`{四|よん}{回|かい}`), none over okurigana, and numbers and counters read correctly. Fix them with `readings`.

On the emulator (`CLAUDE.md`, "Running the app"), install the debug APK and open Explore → Reading → Stories:
- the card shows the cover, both titles, the level, the page count and "Download · x MB"
- tapping it shows the progress, then opens the story (this downloads from the real release)
- with the network off (`adb shell svc wifi disable; adb shell svc data disable`), another story's download fails with a message and "Try again" works once it is back on; the reader's ⋮ → Delete download returns the card to "Download"
- every page's picture and text match
- long-press a few words, inflected ones too: the bubble shows the right dictionary word
- the Furigana and English toggles work
- Play all turns the pages (the emulator has no sound, so the user checks the voice on a phone)
- the check: answer some questions wrong to see each `why`, then the result screen

Check both light and dark mode. If you find a problem, fix it, rebuild, commit and push, replace the APK in the same pre-release (`--clobber`), and tell the user what changed.

Credits are already handled: the end page of every story shows its credits and license, and Me → Data sources & licenses lists Global Storybooks. A story from **another source** needs more than this skill covers:
- a change to `fetch_story.py`
- a `source` and license it can credit
- an entry in `LicencesScreen.kt`
