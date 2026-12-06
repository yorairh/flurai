package com.flurai.app.ui.study

import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.dictionary.WordSource
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.quiz.firstGloss
import com.flurai.app.core.study.DeckRepository
import com.flurai.app.core.study.KanaData
import com.flurai.app.core.study.PlanSource
import com.flurai.app.core.study.firstWordList
import com.flurai.app.ui.profile.planSourceName
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A word floating on the "You finished" page: what it says and what it means. */
data class FloatingWord(val text: String, val meaning: String)

/** The "You finished" page of one source of the daily plan. */
data class FinishedDeck(
    val source: PlanSource,
    val name: String,
    val total: Int,
    val words: List<FloatingWord>,
    /** The deck is in the daily plan (it adds no new words by itself now); else it was studied on its own. */
    val inPlan: Boolean = true,
)

/** Names a finished plan source and picks some of its words to float around its page. */
class FinishedDeckSource @Inject constructor(
    private val decks: DeckRepository,
    private val content: ContentDao,
    private val words: WordSource,
) {
    /** Null when the source is gone (a deck deleted meanwhile). */
    suspend fun describe(uid: String, profile: StudyProfile, source: PlanSource): FinishedDeck? {
        if (source is PlanSource.Kana) {
            val kana = KanaData.of(source.script)
            val name = planSourceName(source, profile.level, emptyList()) ?: return null
            return FinishedDeck(source, name, kana.size, kana.shuffled().take(MAX_WORDS).map { FloatingWord(it.kana, it.romaji) }, inPlan(profile, source))
        }
        val (name, ids) = when (source) {
            is PlanSource.Deck -> {
                val deck = decks.byKey(uid, source.key) ?: return null
                deck.name to decks.wordIds(deck.id).first()
            }
            is PlanSource.Level -> "N${source.jlpt} words" to content.wordIdsInStudyOrder(source.jlpt)
            PlanSource.YourLevel -> "your level's word list" to content.wordIdsInStudyOrder(profile.level.firstWordList())
            is PlanSource.Kana -> return null
        }
        val picked = words.words(ids.shuffled().take(MAX_WORDS)).map { FloatingWord(it.expression, firstGloss(it.meanings)) }
        return FinishedDeck(source, name, ids.size, picked, inPlan(profile, source))
    }

    private fun inPlan(profile: StudyProfile, source: PlanSource) =
        profile.plan.perDay(source) != null || source == PlanSource.YourLevel

    private companion object {
        const val MAX_WORDS = 36
    }
}
