package com.flurai.app.core.story

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoryMediaStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private val files = mapOf("01.jpg" to "cover", "01.mp3" to "title", "02.jpg" to "picture", "02.mp3" to "voice")

    private fun zip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A story whose expected size and hash are those of [expected] (the published zip). */
    private fun story(expected: ByteArray) = Story(
        id = 87, title = "本", titleEn = "Books", titleRuby = null, jlpt = 5,
        cover = StoryMedia("01.jpg", "01.mp3"),
        pages = listOf(StoryPage("02.jpg", "02.mp3", "本。", "A book.", listOf(StorySegment("本", 609), StorySegment("。")))),
        questions = emptyList(),
        credits = StoryCredits("A", "B", "C", "D"),
        license = "CC BY 3.0", sourceUrl = "https://example.org", mediaSize = expected.size.toLong(), mediaSha256 = sha256(expected),
    )

    private fun serving(bytes: ByteArray) = StoryMediaSource { MediaDownload(ByteArrayInputStream(bytes), bytes.size.toLong()) }

    private fun root() = File(temp.root, "stories")

    private fun leftovers() = root().listFiles().orEmpty().map { it.name }.filter { it.endsWith(".part") || it.endsWith(".tmp") }

    private fun assertFails(text: String, block: () -> Unit) {
        try {
            block()
            fail("expected a StoryMediaException")
        } catch (e: StoryMediaException) {
            assertTrue(e.message, e.message!!.contains(text))
        }
    }

    @Test
    fun aDownloadWritesEveryFileAndCountsAsDownloaded() {
        val published = zip(files)
        val story = story(published)
        val store = StoryMediaStore(root(), serving(published))
        assertFalse(store.isDownloaded(story))
        val progress = mutableListOf<Float>()
        store.download(story) { progress += it }
        assertTrue(store.isDownloaded(story))
        files.forEach { (name, text) -> assertEquals(text, store.file(story, name).readText()) }
        assertEquals(1f, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun aDamagedDownloadLeavesNothing() {
        val story = story(zip(files))
        val store = StoryMediaStore(root(), serving(zip(files + ("02.mp3" to "other voice"))))
        assertFails("damaged") { store.download(story) }
        assertFalse(store.isDownloaded(story))
        assertFalse(store.folder(story).exists())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun aFileWithAPathIsRejected() {
        val published = zip(files + ("../evil.jpg" to "x"))
        val story = story(published)
        assertFails("should not have") { StoryMediaStore(root(), serving(published)).download(story) }
        assertFalse(File(temp.root, "evil.jpg").exists())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun aMissingPageFileIsRejected() {
        val published = zip(files - "02.mp3")
        val story = story(published)
        assertFails("missing 02.mp3") { StoryMediaStore(root(), serving(published)).download(story) }
    }

    @Test
    fun noConnectionKeepsAnEarlierDownload() {
        val published = zip(files)
        val story = story(published)
        StoryMediaStore(root(), serving(published)).download(story)
        val offline = StoryMediaStore(root(), StoryMediaSource { throw IOException("no network") })
        assertFails("connection") { offline.download(story) }
        assertTrue(offline.isDownloaded(story))
        assertEquals("voice", offline.file(story, "02.mp3").readText())
    }

    @Test
    fun newMediaMakeTheStoryNotDownloaded() {
        val published = zip(files)
        val store = StoryMediaStore(root(), serving(published))
        store.download(story(published))
        assertFalse(store.isDownloaded(story(zip(files + ("02.jpg" to "new picture")))))
    }

    @Test
    fun deleteRemovesTheFiles() {
        val published = zip(files)
        val story = story(published)
        val store = StoryMediaStore(root(), serving(published))
        store.download(story)
        store.delete(story)
        assertFalse(store.isDownloaded(story))
        assertFalse(store.folder(story).exists())
    }
}
