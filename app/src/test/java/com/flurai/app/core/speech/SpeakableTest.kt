package com.flurai.app.core.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakableTest {
    @Test
    fun wordListMarksAreNotSpoken() {
        assertEquals("かさをさす", speakable("(かさを～) さす"))
        assertEquals("によると", speakable("～(に) よると"))
        assertEquals("ほん", speakable("～ほん"))
        assertEquals("なが", speakable("なが〜"))
    }

    @Test
    fun plainTextIsUnchanged() {
        assertEquals("明日は十時から会社にいます。", speakable("明日は十時から会社にいます。"))
    }
}
