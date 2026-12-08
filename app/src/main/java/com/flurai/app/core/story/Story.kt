package com.flurai.app.core.story

import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.dictionary.WordSource
import com.flurai.app.core.quiz.Question
import com.flurai.app.core.quiz.QuestionKind
import com.flurai.app.core.reading.Token
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A short story of Reading's Stories tab, as the story catalog holds it (tools/content/story.py, published on the
 * `media` release of yorairh/flurai-stories, see [StoryCatalogStore]; the app carries no story). Its pictures and
 * narration are downloaded on demand as one zip of [mediaSize] bytes with SHA-256 [mediaSha256] ([StoryMediaStore]).
 * [minVersion] is the oldest app version (versionCode) that knows all its words.
 */
@Serializable
data class Story(
    val id: Int,
    val title: String,
    val titleEn: String,
    val titleRuby: String? = null,
    val jlpt: Int,
    val cover: StoryMedia,
    val pages: List<StoryPage>,
    val questions: List<StoryQuestion>,
    val credits: StoryCredits,
    val license: String,
    val sourceUrl: String,
    val mediaSize: Long,
    val mediaSha256: String,
    val minVersion: Int = 0,
) {
    /** The story's number as its files are named, e.g. "0087". */
    val folder: String get() = id.toString().padStart(4, '0')

    /** The picture and narration files of the cover and pages, each once. */
    val mediaFiles: Set<String> get() = (listOf(cover.image, cover.audio) + pages.flatMap { listOf(it.image, it.audio) }).toSet()

    /** Every word id the story's pages link to. */
    val wordIds: Set<Int> get() = pages.flatMap { page -> page.segments.mapNotNull { it.word } }.toSet()
}

@Serializable
data class StoryMedia(val image: String, val audio: String)

/** One page: its picture and narration, the Japanese [text] split into [segments], its furigana markup and English. */
@Serializable
data class StoryPage(
    val image: String,
    val audio: String,
    val text: String,
    val en: String,
    val segments: List<StorySegment>,
    val ruby: String? = null,
)

/** A piece of a page's text; [word] is the id of the word it is a form of, null for particles and punctuation. */
@Serializable
data class StorySegment(val text: String, val word: Int? = null)

/** A multiple-choice question about the story, in Japanese with its English; [ruby] is furigana markup by plain text. */
@Serializable
data class StoryQuestion(
    val id: Int,
    val prompt: String,
    val promptEn: String,
    val options: List<String>,
    val optionsEn: List<String>,
    val answer: Int,
    val why: Map<String, String> = emptyMap(),
    val ruby: Map<String, String> = emptyMap(),
)

@Serializable
data class StoryCredits(val text: String, val illustration: String, val translation: String, val narration: String)

/** Every story of a catalog file; [format] is the catalog's layout ([CATALOG_FORMAT] is the one this app reads). */
@Serializable
data class StoryCatalog(val format: Int, val stories: List<Story>)

/** The catalog layout this app reads. A catalog of a higher format is ignored (an older app keeps what it has). */
const val CATALOG_FORMAT = 1

private val json = Json { ignoreUnknownKeys = true }

/** The catalog in [text], or null when it is broken or of a format this app does not read. */
fun parseCatalog(text: String): StoryCatalog? = runCatching {
    val format = json.parseToJsonElement(text).jsonObject["format"]?.jsonPrimitive?.intOrNull
    if (format == null || format > CATALOG_FORMAT) null else json.decodeFromString<StoryCatalog>(text)
}.getOrNull()

/** The stories of [catalog] that this app version ([versionCode]) can show: easiest level first, then by id. */
fun listedStories(catalog: StoryCatalog?, versionCode: Int): List<Story> =
    catalog?.stories.orEmpty()
        .filter { it.minVersion <= versionCode }
        .sortedWith(compareByDescending<Story> { it.jlpt }.thenBy { it.id })

/** The stories of one level, as the Stories tab shows them, and the levels that have any (easiest first). */
data class StoryShelf(val stories: List<Story>, val levels: List<Int>)

fun storyShelf(stories: List<Story>, jlpt: Int): StoryShelf = StoryShelf(
    stories = stories.filter { it.jlpt == jlpt },
    levels = stories.map { it.jlpt }.distinct().sortedDescending(),
)

/** A page's text as tokens for tap and long-press look-up: a segment with a word id becomes that word when it is in [words]. */
fun pageTokens(page: StoryPage, words: Map<Int, WordEntity>): List<Token> =
    page.segments.map { segment -> Token(segment.text, segment.word?.let(words::get)) }

/**
 * The story's comprehension check: every question, in the story's order, with its options shuffled ([random]); the
 * answer, the English of each option and the reasons follow their option.
 */
fun storyQuestions(story: Story, random: Random = Random.Default): List<Question> = story.questions.map { q ->
    val order = q.options.indices.shuffled(random)
    Question(
        kind = QuestionKind.StoryChoice,
        prompt = q.prompt,
        hint = null,
        options = order.map { q.options[it] },
        answer = order.indexOf(q.answer),
        level = story.jlpt,
        ruby = q.ruby,
        translation = q.promptEn,
        optionsEn = order.map { q.optionsEn.getOrElse(it) { "" } },
        why = q.why,
    )
}

/** The stories of the catalogs ([StoryCatalogStore]), with the words their pages link to. */
@Singleton
class StoryRepository @Inject constructor(
    private val catalogs: StoryCatalogStore,
    private val words: WordSource,
) {
    /** The stories to list; null until the catalogs on the phone are read. */
    val stories = catalogs.stories

    /**
     * Reads the saved catalog (once), then fetches the published one when it is time, or now with [force]
     * ([StoryCatalogStore.refresh]).
     */
    suspend fun refresh(force: Boolean = false) {
        catalogs.load()
        catalogs.refresh(force)
    }

    suspend fun story(id: Int): Story? = catalogs.load().firstOrNull { it.id == id }

    /** The words [story] links to, by id (built-in and dictionary words alike). */
    suspend fun words(story: Story): Map<Int, WordEntity> = words.words(story.wordIds).associateBy { it.id }

    suspend fun questions(id: Int): List<Question> = story(id)?.let { storyQuestions(it) }.orEmpty()
}
