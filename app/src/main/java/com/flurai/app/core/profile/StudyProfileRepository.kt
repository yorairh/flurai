package com.flurai.app.core.profile

import com.flurai.app.core.prefs.UserKeys
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.PlanSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Study profiles in DataStore, keyed by uid. A missing profile means the user hasn't finished onboarding.
 *
 * The daily plan is stored as text under `dailyNewPlan`. A profile saved before plans existed has none; its plan
 * is worked out from the old `newCardsPerDay` and `studyDeckKey` ([DailyPlan.legacy]). Those two are still
 * written (the plan's total and its first deck), so an older version restoring this profile from the cloud
 * gets something close.
 */
@Singleton
class StudyProfileRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    fun profile(uid: String): Flow<StudyProfile?> = dataStore.data.map { prefs ->
        val keys = Keys(uid)
        val level = prefs[keys.level]?.let { name -> JlptLevel.entries.find { it.name == name } }
            ?: return@map null
        StudyProfile(
            level = level,
            dailyMinutes = prefs[keys.dailyMinutes] ?: StudyProfile.DEFAULT_DAILY_MINUTES,
            plan = prefs[keys.plan]?.let(DailyPlan::decode)
                ?: DailyPlan.legacy(prefs[keys.newCards] ?: StudyProfile.DEFAULT_NEW_CARDS, prefs[keys.studyDeck]),
            knowsHiragana = prefs[keys.knowsHiragana] ?: true,
            knowsKatakana = prefs[keys.knowsKatakana] ?: true,
        )
    }.distinctUntilChanged()

    suspend fun save(uid: String, profile: StudyProfile) {
        val keys = Keys(uid)
        dataStore.edit { prefs ->
            prefs[keys.level] = profile.level.name
            prefs[keys.dailyMinutes] = profile.dailyMinutes
            prefs[keys.plan] = profile.plan.encode()
            prefs[keys.newCards] = profile.plan.total
            prefs[keys.knowsHiragana] = profile.knowsHiragana
            prefs[keys.knowsKatakana] = profile.knowsKatakana
            val deck = profile.plan.firstDeckKey
            if (deck == null) prefs.remove(keys.studyDeck) else prefs[keys.studyDeck] = deck
        }
    }

    /** Sets how many new words a day come from [source] (null: none, it leaves the plan). Does nothing before onboarding. */
    suspend fun setPlanEntry(uid: String, source: PlanSource, perDay: Int?) {
        val profile = profile(uid).first() ?: return
        save(uid, profile.copy(plan = profile.plan.with(source, perDay)))
    }

    private class Keys(uid: String) {
        val level = UserKeys.string(uid, UserKeys.LEVEL)
        val dailyMinutes = UserKeys.int(uid, "dailyMinutes")
        val newCards = UserKeys.int(uid, "newCardsPerDay")
        val knowsHiragana = UserKeys.boolean(uid, "knowsHiragana")
        val knowsKatakana = UserKeys.boolean(uid, "knowsKatakana")
        val studyDeck = UserKeys.string(uid, "studyDeckKey")
        val plan = UserKeys.string(uid, "dailyNewPlan")
    }
}
