package com.flurai.app.core.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyPlanTest {
    private fun w(id: Int) = ItemRef(ItemType.Word, id)
    private fun words(vararg ids: Int) = ids.map(::w)

    @Test
    fun aPlanRoundTripsThroughItsStoredText() {
        val plan = DailyPlan(
            listOf(
                PlanEntry(PlanSource.YourLevel, 3),
                PlanEntry(PlanSource.Level(5), 7),
                PlanEntry(PlanSource.Kana(KanaScript.Katakana), 5),
                PlanEntry(PlanSource.Deck("2b8e-uuid"), 8),
            ),
        )
        assertEquals(plan, DailyPlan.decode(plan.encode()))
        assertEquals(23, plan.total)
        assertEquals("level=3;n5=7;kana:Katakana=5;deck:2b8e-uuid=8", plan.encode())
    }

    @Test
    fun unreadablePartsAreSkippedAndASourceIsListedOnce() {
        val plan = DailyPlan.decode("n5=7;bogus=3;n9=2;deck:=4;kana:Greek=1;n4=x;n5=2;n3=0;n2=500;")
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.Level(5), 7), PlanEntry(PlanSource.Level(2), DailyPlan.MAX_PER_DAY))), plan)
        assertEquals(DailyPlan(emptyList()), DailyPlan.decode(""))
    }

    @Test
    fun anOldProfileBecomesOneEntry() {
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.Deck("anime"), 15))), DailyPlan.legacy(15, "anime"))
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.YourLevel, 10))), DailyPlan.legacy(10, null))
    }

    @Test
    fun changingAnEntryKeepsItsPlaceAndRemovingTakesItOut() {
        val plan = DailyPlan.default(10).with(PlanSource.Deck("a"), 5).with(PlanSource.YourLevel, 3)
        assertEquals(listOf(PlanSource.YourLevel, PlanSource.Deck("a")), plan.entries.map { it.source })
        assertEquals(3, plan.perDay(PlanSource.YourLevel))
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.Deck("a"), 5))), plan.with(PlanSource.YourLevel, null))
        assertEquals(DailyPlan.MIN_PER_DAY, plan.with(PlanSource.Deck("a"), 0).perDay(PlanSource.Deck("a")))
        assertEquals("a", plan.firstDeckKey)
    }

    @Test
    fun sevenFromN5AndEightFromADeck() {
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Level(5), 7), PlanEntry(PlanSource.Deck("mine"), 8)))
        val sources = mapOf<PlanSource, SourceItems>(
            PlanSource.Level(5) to SourceItems((1..20).map(::w).toSet(), (1..20).map(::w)),
            PlanSource.Deck("mine") to SourceItems((101..120).map(::w).toSet(), (101..120).map(::w)),
        )
        val progress = allocateNewItems(plan, emptyList()) { sources.getValue(it) }
        assertEquals((1..7).map(::w), progress[0].picked)
        assertEquals((101..108).map(::w), progress[1].picked)
    }

    @Test
    fun todaysWordsCountForTheFirstSourceThatHoldsThem() {
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Deck("mine"), 3), PlanEntry(PlanSource.Level(5), 3)))
        // Word 2 is in both; it counts for the deck, listed first. Word 99 is in neither and counts for nothing.
        val sources = mapOf<PlanSource, SourceItems>(
            PlanSource.Deck("mine") to SourceItems(words(1, 2, 3, 4).toSet(), words(3, 4)),
            PlanSource.Level(5) to SourceItems(words(2, 10, 11, 12, 13).toSet(), words(10, 11, 12, 13)),
        )
        val progress = allocateNewItems(plan, words(1, 2, 99)) { sources.getValue(it) }
        assertEquals(2, progress[0].doneToday)
        assertEquals(words(3), progress[0].picked)
        assertEquals(0, progress[1].doneToday)
        assertEquals(words(10, 11, 12), progress[1].picked)
    }

    @Test
    fun aFinishedSourceGivesNothingAndItsShareIsNotMoved() {
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Deck("done"), 8), PlanEntry(PlanSource.Level(5), 2)))
        val sources = mapOf<PlanSource, SourceItems>(
            PlanSource.Deck("done") to SourceItems(words(1).toSet(), emptyList()),
            PlanSource.Level(5) to SourceItems(words(10, 11, 12).toSet(), words(10, 11, 12)),
        )
        val progress = allocateNewItems(plan, emptyList()) { sources.getValue(it) }
        assertFalse(progress[0].hasMoreNew)
        assertEquals(0, progress[0].leftToday)
        assertTrue(progress[1].hasMoreNew)
        assertEquals(words(10, 11), progress[1].picked)
    }

    @Test
    fun aWordInTwoSourcesIsGivenOnce() {
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Deck("a"), 2), PlanEntry(PlanSource.Deck("b"), 2)))
        val sources = mapOf<PlanSource, SourceItems>(
            PlanSource.Deck("a") to SourceItems(words(1, 2).toSet(), words(1, 2)),
            PlanSource.Deck("b") to SourceItems(words(2, 3, 4).toSet(), words(2, 3, 4)),
        )
        val picked = allocateNewItems(plan, emptyList()) { sources.getValue(it) }.flatMap { it.picked }
        assertEquals(words(1, 2, 3, 4), picked)
    }
}
