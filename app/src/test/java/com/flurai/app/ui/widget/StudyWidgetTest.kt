package com.flurai.app.ui.widget

import com.flurai.app.core.activity.StreakStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyWidgetTest {
    @Test
    fun showsTheStreakAndTodaysCards() {
        val text = widgetText(StreakStats(12, 20, todayMet = false), reviews = 34, newWords = 10)
        assertEquals(listOf("12", "day streak", "34", "10"), listOf(text.streak, text.streakLabel, text.reviews, text.newWords))
        assertTrue(text.toStudy)
        assertEquals("FluRai. Streak: 12 days. Today: 34 to review, 10 new.", text.description)
    }

    @Test
    fun aDayThatCountsIsCheckedOffAndNothingIsLeftToStudy() {
        val text = widgetText(StreakStats(1, 1, todayMet = true), reviews = 0, newWords = 0)
        assertEquals("day streak ✓", text.streakLabel)
        assertFalse(text.toStudy)
        assertEquals("FluRai. Streak: 1 day, today counts. Today: 0 to review, 0 new.", text.description)
    }
}
