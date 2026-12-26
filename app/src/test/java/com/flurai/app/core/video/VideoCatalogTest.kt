package com.flurai.app.core.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCatalogTest {
    @Test
    fun everyLevelHasChannels() {
        (1..5).forEach { assertTrue("N$it", channelsFor(it).isNotEmpty()) }
    }

    @Test
    fun everyLevelHasEveryKindOfImmersion() {
        (1..5).forEach { assertEquals("N$it", ImmersionKind.entries.toList(), immersionFor(it).map { (kind, _) -> kind }) }
    }

    @Test
    fun aChannelIsListedOnceAndOnOneTab() {
        val names = videoChannels.map { it.name } + immersionChannels.map { it.channel.name }
        assertEquals(names.distinct(), names)
        (videoChannels + immersionChannels.map { it.channel }).forEach {
            assertTrue(it.name, it.query.isNotBlank() && it.levels.isNotEmpty() && it.levels.all { n -> n in 1..5 })
        }
    }

    @Test
    fun searchUrlEncodesTheQuery() {
        assertEquals("https://www.youtube.com/results?search_query=Tokini+Andy+Genki", searchUrl("Tokini Andy Genki"))
        assertTrue(searchUrl("日本語の森").startsWith("https://www.youtube.com/results?search_query=%E6%97%A5"))
    }

    @Test
    fun grammarQueryDropsTheTildeAndNotes() {
        assertEquals("たことがある Japanese grammar", grammarQuery("〜たことがある"))
        assertEquals("そうだ Japanese grammar", grammarQuery("〜そうだ (appearance)"))
        assertEquals("から Japanese grammar", grammarQuery("から"))
    }

    @Test
    fun normalizeUrlAddsSchemeAndRejectsJunk() {
        assertEquals("https://youtu.be/pSvH9vH60Ig", normalizeUrl(" youtu.be/pSvH9vH60Ig "))
        assertEquals("http://example.com/a?b=1", normalizeUrl("http://example.com/a?b=1"))
        assertEquals(null, normalizeUrl(""))
        assertEquals(null, normalizeUrl("not a link"))
        assertEquals(null, normalizeUrl("localhost"))
        assertEquals(null, normalizeUrl("https://.com"))
    }

    @Test
    fun featuredLessonIsOfferedAtBeginnerLevels() {
        assertTrue(featuredFor(5).isNotEmpty())
        assertTrue(featuredFor(1).isEmpty())
    }
}
