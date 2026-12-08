package com.flurai.app.core.story

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryCatalogStoreTest {
    private val folder: File = Files.createTempDirectory("catalog").toFile()
    private var clock = 1_000_000_000L
    private var published: String? = null
    private var fetches = 0

    private val source = StoryCatalogSource {
        fetches++
        published ?: throw IOException("offline")
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun story(id: Int, minVersion: Int = 0) = """{"id": $id, "title": "t$id", "titleEn": "e$id", "jlpt": 5,
        "cover": {"image": "01.jpg", "audio": "01.mp3"}, "pages": [], "questions": [],
        "credits": {"text": "a", "illustration": "b", "translation": "c", "narration": "d"},
        "license": "CC BY 3.0", "sourceUrl": "u", "mediaSize": 1, "mediaSha256": "s", "minVersion": $minVersion}"""

    private fun catalog(vararg stories: String) = """{"format": 1, "stories": [${stories.joinToString()}]}"""

    private fun store() = StoryCatalogStore(folder, source, versionCode = 67, now = { clock })

    @Test
    fun beforeTheFirstFetchThereAreNoStories() = runTest {
        val store = store()
        assertNull(store.stories.value)
        assertEquals(emptyList<Story>(), store.load())
        assertEquals(0, fetches)
        assertFalse(store.refresh())
        assertEquals(emptyList<Story>(), store.stories.value)
    }

    @Test
    fun aFetchedCatalogAddsItsStoriesAndIsSaved() = runTest {
        published = catalog(story(1), story(2), story(3, minVersion = 99))
        val store = store()
        assertTrue(store.refresh())
        assertEquals(listOf(1, 2), store.stories.value!!.map { it.id })
        assertTrue(File(folder, StoryCatalogStore.CATALOG).isFile)
    }

    @Test
    fun theSavedCatalogIsUsedOffline() = runTest {
        published = catalog(story(1), story(2))
        store().refresh()
        published = null
        val later = store()
        assertFalse(later.refresh(force = true))
        assertEquals(listOf(1, 2), later.load().map { it.id })
    }

    @Test
    fun aRefreshWithinTheHourDoesNotFetch() = runTest {
        published = catalog(story(1))
        val store = store()
        store.refresh()
        clock += StoryCatalogStore.REFRESH_MILLIS - 1
        assertFalse(store.refresh())
        assertEquals(1, fetches)
        clock += 1
        assertTrue(store.refresh())
        assertEquals(2, fetches)
    }

    @Test
    fun aFailedOrUnreadableFetchKeepsTheList() = runTest {
        published = catalog(story(1), story(2))
        val store = store()
        store.refresh()
        published = """{"format": 9, "stories": []}"""
        assertFalse(store.refresh(force = true))
        published = null
        assertFalse(store.refresh(force = true))
        assertEquals(listOf(1, 2), store.stories.value!!.map { it.id })
    }
}
