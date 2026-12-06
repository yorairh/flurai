package com.flurai.app.ui.study

import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.PlanEntry
import com.flurai.app.core.study.PlanSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearnEveryDayTest {
    private val n5 = PlanSource.Level(5)

    @Test
    fun aDeckThatYourLevelsWordListIsDrawingFromShowsAsLearnedEveryDay() {
        // What a 2.2 profile becomes: the level's list with the old number.
        val plan = DailyPlan.legacy(10, null)
        assertEquals(PlanSource.YourLevel, planEntryFor(n5, plan, yourLevelDeck = n5))
        assertNull(planEntryFor(PlanSource.Level(4), plan, yourLevelDeck = n5))
    }

    @Test
    fun aDecksOwnEntryComesFirst() {
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.YourLevel, 5), PlanEntry(n5, 7)))
        assertEquals(n5, planEntryFor(n5, plan, yourLevelDeck = n5))
        assertNull(planEntryFor(n5, DailyPlan(emptyList()), yourLevelDeck = n5))
    }
}
