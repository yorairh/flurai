package com.flurai.app.core.story

import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.quiz.QuestionKind
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryTest {
    private val catalogText = """{"format": 1, "stories": [{"id": 87, "title": "本を読むのが好き！",
        "titleEn": "I like to read!", "titleRuby": "{本|ほん}を{読|よ}むのが{好|す}き！", "jlpt": 5,
        "cover": {"image": "01.jpg", "audio": "01.mp3"},
        "pages": [{"image": "02.jpg", "audio": "02.mp3", "text": "本が読みたいな。", "en": "I like to read.",
            "ruby": "{本|ほん}が{読|よ}みたいな。",
            "segments": [{"text": "本", "word": 609}, {"text": "が"}, {"text": "読みたい", "word": 689}, {"text": "な。"}]}],
        "questions": [{"id": 1, "prompt": "妹は何をしていますか。", "promptEn": "What is the sister doing?",
            "options": ["寝ています", "食べています", "読んでいます"], "optionsEn": ["sleeping", "eating", "reading"], "answer": 0,
            "why": {"食べています": "Nobody eats.", "読んでいます": "The child wants to read."},
            "ruby": {"妹は何をしていますか。": "{妹|いもうと}は{何|なに}をしていますか。"}}],
        "credits": {"text": "Letta Machoga", "illustration": "Wiehan de Jager", "translation": "Tetsuya Okabe", "narration": "Yumi Okano"},
        "license": "CC BY 3.0", "sourceUrl": "https://global-asp.github.io/storybooks-japan/stories/ja/0087",
        "mediaSize": 1234, "mediaSha256": "abc123", "minVersion": 67, "somethingNew": true}]}"""

    private val catalog = parseCatalog(catalogText)!!
    private val parsed = catalog.stories.single()

    private fun story(id: Int, jlpt: Int = 5, title: String = "t$id", minVersion: Int = 0) =
        parsed.copy(id = id, jlpt = jlpt, title = title, minVersion = minVersion)

    private fun catalogOf(vararg stories: Story) = StoryCatalog(CATALOG_FORMAT, stories.toList())

    private fun word(id: Int, expression: String) = WordEntity(id, expression, expression, null, "m", 5, null, null, null, null)

    @Test
    fun aStoryIsReadFromTheCatalog() {
        val story = parsed
        assertEquals("0087", story.folder)
        assertEquals(StoryMedia("01.jpg", "01.mp3"), story.cover)
        assertEquals(1, story.pages.size)
        assertEquals("{本|ほん}が{読|よ}みたいな。", story.pages[0].ruby)
        assertEquals(setOf(609, 689), story.wordIds)
        assertEquals(1234L, story.mediaSize)
        assertEquals("abc123", story.mediaSha256)
        assertEquals(setOf("01.jpg", "01.mp3", "02.jpg", "02.mp3"), story.mediaFiles)
        assertEquals("Yumi Okano", story.credits.narration)
        assertEquals(67, story.minVersion)
        assertEquals("{本|ほん}を{読|よ}むのが{好|す}き！", story.titleRuby)
    }

    @Test
    fun aCatalogOfANewerFormatOrBrokenIsIgnored() {
        assertNull(parseCatalog(catalogText.replaceFirst("\"format\": 1", "\"format\": 2")))
        assertNull(parseCatalog("{\"format\": 1, \"stories\": [{\"id\": 1}]}"))
        assertNull(parseCatalog("not json"))
        assertEquals(emptyList<Story>(), parseCatalog("{\"format\": 1, \"stories\": []}")!!.stories)
    }

    @Test
    fun storiesThatNeedANewerAppAreLeftOut() {
        val catalog = catalogOf(story(1, minVersion = 70), story(2), story(3, minVersion = 67))
        assertEquals(listOf(2, 3), listedStories(catalog, versionCode = 67).map { it.id })
        assertEquals(emptyList<Story>(), listedStories(null, versionCode = 67))
    }

    @Test
    fun easiestLevelFirstThenById() {
        val listed = listedStories(catalogOf(story(5, jlpt = 4), story(9), story(3)), versionCode = 67)
        assertEquals(listOf(3, 9, 5), listed.map { it.id })
    }

    @Test
    fun theShelfShowsOneLevelAndNamesTheLevelsThatHaveStories() {
        val listed = listedStories(catalogOf(story(5, jlpt = 4), story(9), story(3), story(7, jlpt = 2)), versionCode = 67)
        val n5 = storyShelf(listed, 5)
        assertEquals(listOf(3, 9), n5.stories.map { it.id })
        assertEquals(listOf(5, 4, 2), n5.levels)
        val n3 = storyShelf(listed, 3)
        assertEquals(emptyList<Int>(), n3.stories.map { it.id })
        assertEquals(listOf(5, 4, 2), n3.levels)
    }

    @Test
    fun aPageBecomesTokensOfItsWords() {
        val story = parsed
        val tokens = pageTokens(story.pages[0], mapOf(609 to word(609, "本"), 689 to word(689, "読む")))
        assertEquals(listOf("本", "が", "読みたい", "な。"), tokens.map { it.text })
        assertEquals(listOf(609, null, 689, null), tokens.map { it.word?.id })
    }

    @Test
    fun aWordMissingFromTheDictionaryIsPlainText() {
        val tokens = pageTokens(parsed.pages[0], mapOf(609 to word(609, "本")))
        assertNull(tokens[2].word)
    }

    @Test
    fun shuffledOptionsKeepTheAnswerItsEnglishAndTheReasons() {
        val story = parsed
        repeat(20) { seed ->
            val q = storyQuestions(story, Random(seed)).single()
            assertEquals(QuestionKind.StoryChoice, q.kind)
            assertEquals("寝ています", q.options[q.answer])
            assertEquals("sleeping", q.optionsEn[q.answer])
            q.options.forEachIndexed { i, option ->
                assertEquals(story.questions[0].optionsEn[story.questions[0].options.indexOf(option)], q.optionsEn[i])
            }
            assertEquals("What is the sister doing?", q.translation)
            assertEquals("Nobody eats.", q.why["食べています"])
            assertEquals(5, q.level)
        }
    }
}
