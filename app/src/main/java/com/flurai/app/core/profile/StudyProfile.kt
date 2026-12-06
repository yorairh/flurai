package com.flurai.app.core.profile

import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.study.DailyPlan

/** What the learner chose at onboarding. Stored per account, so two people can share a phone. */
data class StudyProfile(
    val level: JlptLevel,
    val dailyMinutes: Int,
    /** Where the day's new words come from, with a number for each source (Me → Edit level & goals, or a deck's page). */
    val plan: DailyPlan,
    /** Only asked of beginners; used to decide whether to start with the kana decks. */
    val knowsHiragana: Boolean,
    val knowsKatakana: Boolean,
) {
    /** New words a day, all sources together. */
    val newCardsPerDay: Int get() = plan.total

    companion object {
        val DailyMinuteOptions = listOf(5, 10, 15, 30, 60)
        const val DEFAULT_DAILY_MINUTES = 15
        const val DEFAULT_NEW_CARDS = DailyPlan.DEFAULT_PER_DAY
    }
}
