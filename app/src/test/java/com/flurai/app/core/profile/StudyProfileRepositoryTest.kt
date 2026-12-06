package com.flurai.app.core.profile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.prefs.InMemoryPrefs
import com.flurai.app.core.prefs.UserKeys
import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.KanaScript
import com.flurai.app.core.study.PlanEntry
import com.flurai.app.core.study.PlanSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StudyProfileRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repository(scope: CoroutineScope) = StudyProfileRepository(
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("test.preferences_pb").also { it.delete() } },
    )

    @Test
    fun missingProfileMeansNotOnboarded() = runTest(UnconfinedTestDispatcher()) {
        assertNull(repository(backgroundScope).profile("uid-1").first())
    }

    @Test
    fun profilesAreSavedPerUser() = runTest(UnconfinedTestDispatcher()) {
        val repo = repository(backgroundScope)
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Deck("anime"), 8), PlanEntry(PlanSource.Level(5), 7)))
        val profile = StudyProfile(JlptLevel.N4, 30, plan, knowsHiragana = true, knowsKatakana = false)

        repo.save("uid-1", profile)

        assertEquals(profile, repo.profile("uid-1").first())
        assertNull(repo.profile("uid-2").first())
    }

    @Test
    fun aProfileFromBeforePlansKeepsItsDeckAndDailyNumber() = runTest(UnconfinedTestDispatcher()) {
        val store = InMemoryPrefs()
        // What 2.2 wrote: one daily number and the "deck first" key.
        store.edit {
            it[UserKeys.string("u", UserKeys.LEVEL)] = "N5"
            it[UserKeys.int("u", "newCardsPerDay")] = 15
            it[UserKeys.string("u", "studyDeckKey")] = "anime"
            it[UserKeys.string("v", UserKeys.LEVEL)] = "N4"
            it[UserKeys.int("v", "newCardsPerDay")] = 20
        }
        val repo = StudyProfileRepository(store)
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.Deck("anime"), 15))), repo.profile("u").first()!!.plan)
        assertEquals(DailyPlan(listOf(PlanEntry(PlanSource.YourLevel, 20))), repo.profile("v").first()!!.plan)
    }

    @Test
    fun savingAPlanStillWritesTheOldKeysForOlderVersions() = runTest(UnconfinedTestDispatcher()) {
        val store = InMemoryPrefs() // several writes: the file-backed store can't do that on Windows
        val repo = StudyProfileRepository(store)
        val plan = DailyPlan(listOf(PlanEntry(PlanSource.Level(5), 7), PlanEntry(PlanSource.Deck("anime"), 8)))
        repo.save("u", StudyProfile(JlptLevel.N5, 15, plan, knowsHiragana = true, knowsKatakana = true))
        val prefs = store.data.first()
        assertEquals(15, prefs[UserKeys.int("u", "newCardsPerDay")])
        assertEquals("anime", prefs[UserKeys.string("u", "studyDeckKey")])
        assertEquals(plan.encode(), prefs[UserKeys.string("u", "dailyNewPlan")])

        // Changing one deck's number from its page, more than once.
        repo.setPlanEntry("u", PlanSource.Deck("anime"), 3)
        repo.setPlanEntry("u", PlanSource.Kana(KanaScript.Hiragana), 5)
        repo.setPlanEntry("u", PlanSource.Deck("anime"), null)
        assertEquals(
            DailyPlan(listOf(PlanEntry(PlanSource.Level(5), 7), PlanEntry(PlanSource.Kana(KanaScript.Hiragana), 5))),
            repo.profile("u").first()!!.plan,
        )
        assertNull(store.data.first()[UserKeys.string("u", "studyDeckKey")])
    }
}
