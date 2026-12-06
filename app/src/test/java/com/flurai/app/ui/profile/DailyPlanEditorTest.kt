package com.flurai.app.ui.profile

import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.KanaScript
import com.flurai.app.core.study.PlanEntry
import com.flurai.app.core.study.PlanSource
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyPlanEditorTest {
    private val all = allPlanSources(emptyList())
    private val n5 = PlanSource.Level(5)

    @Test
    fun theDeckYourLevelIsDrawingFromCannotBeAddedAgain() {
        val offered = addableSources(all, DailyPlan.legacy(10, null), yourLevelNow = n5)
        assertEquals(listOf(PlanSource.Kana(KanaScript.Hiragana), PlanSource.Kana(KanaScript.Katakana)) + (4 downTo 1).map { PlanSource.Level(it) }, offered)
    }

    @Test
    fun yourLevelCannotBeAddedWhileItsDeckIsInThePlan() {
        val offered = addableSources(all, DailyPlan(listOf(PlanEntry(n5, 7))), yourLevelNow = n5)
        assertEquals(false, PlanSource.YourLevel in offered)
        // Once it would draw from another deck, it can be added.
        assertEquals(true, PlanSource.YourLevel in addableSources(all, DailyPlan(listOf(PlanEntry(n5, 7))), yourLevelNow = PlanSource.Level(4)))
    }
}
