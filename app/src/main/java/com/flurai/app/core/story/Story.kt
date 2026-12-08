package com.flurai.app.core.story

import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.content.StoryEntity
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

/**
 * A short story of Reading's Stories tab, as the content pipeline stores it (tools/content/story.py). Its pictures
 * and narration are downloaded on demand as one zip of [mediaSize] bytes with SHA-256 [mediaSha256]
 * ([StoryMediaStore]); only the cover picture is in the app (assets/story_covers/[folder].jpg).
 */
data class Story(
    val id: Int,
    val title: String,
    val titleEn: String,
    val titleRuby: String?,
    val jlpt: Int,
    val cover: StoryMedia,
    val pages: List<StoryPage>,
    val questions: List<StoryQuestion>,
    val credits: StoryCredits,
    val license: String,
    val sourceUrl: String,
    val mediaSize: Long,
    val mediaSha256: String,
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

private val json = Json { ignoreUnknownKeys = true }

fun parseStory(entity: StoryEntity): Story = Story(
    id = entity.id,
    title = entity.title,
    titleEn = entity.titleEn,
    titleRuby = entity.titleRuby,
    jlpt = entity.jlpt,
    cover = json.decodeFromString(entity.cover),
    pages = json.decodeFromString(entity.pages),
    questions = json.decodeFromString(entity.questions),
    credits = json.decodeFromString(entity.credits),
    license = entity.license,
    sourceUrl = entity.sourceUrl,
    mediaSize = entity.mediaSize,
    mediaSha256 = entity.mediaSha256,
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

/** The stories of the content database, with the words their pages link to. */
@Singleton
class StoryRepository @Inject constructor(
    private val content: ContentDao,
    private val words: WordSource,
) {
    suspend fun stories(): List<Story> = content.stories().map(::parseStory)

    suspend fun story(id: Int): Story? = content.story(id)?.let(::parseStory)

    /** The words [story] links to, by id (built-in and dictionary words alike). */
    suspend fun words(story: Story): Map<Int, WordEntity> = words.words(story.wordIds).associateBy { it.id }

    suspend fun questions(id: Int): List<Question> = story(id)?.let { storyQuestions(it) }.orEmpty()
}
