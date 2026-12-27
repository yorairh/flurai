package com.flurai.app.core.study

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.flurai.app.core.activity.SettingsRepository
import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.srs.FsrsScheduler
import com.flurai.app.core.srs.Rating
import com.flurai.app.core.srs.SrsCard
import com.flurai.app.core.srs.SrsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Where new cards come from. [Auto] follows the learner's level; the others are a chosen deck. */
sealed interface StudySource {
    data object Auto : StudySource
    data class Level(val jlpt: Int) : StudySource
    data class KanaDeck(val script: KanaScript) : StudySource

    /** One of the learner's own decks. */
    data class Deck(val id: Long) : StudySource

    /** Round-trips through navigation arguments. */
    fun encode(): String = when (this) {
        Auto -> "auto"
        is Level -> "n$jlpt"
        is KanaDeck -> script.name
        is Deck -> "deck-$id"
    }

    companion object {
        fun decode(value: String): StudySource = when {
            value == "auto" -> Auto
            value.startsWith("deck-") -> Deck(value.removePrefix("deck-").toLong())
            value.startsWith("n") -> Level(value.drop(1).toInt())
            else -> KanaDeck(KanaScript.valueOf(value))
        }
    }
}

/** First JLPT list to take new words from for a starting level (Beginner starts at N5). */
fun JlptLevel.firstWordList(): Int = jlpt ?: 5

data class SessionData(val cards: List<CardEntity>, val newItems: List<ItemRef>, val endOfDay: Instant)

@Singleton
class StudyRepository @Inject constructor(
    private val study: StudyDao,
    private val content: ContentDao,
    private val settings: SettingsRepository,
    private val deckWords: DeckWords,
    private val sentenceWords: SentenceWords = object : SentenceWords { override suspend fun isSentence(wordId: Int) = false },
) {
    private val scheduler = FsrsScheduler()

    private suspend fun listeningOn(uid: String) = settings.settings(uid).first().listeningCards

    /** Cards due today; moves on by itself when the study day rolls over while a screen is open. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun dueCount(uid: String): Flow<Int> =
        combine(settings.settings(uid).map { it.listeningCards }.distinctUntilChanged(), StudyDay.ticks()) { l, now -> l to now }
            .flatMapLatest { (listening, now) ->
                study.dueCount(uid, StudyDay.end(now).toEpochMilli(), now.toEpochMilli(), listening)
            }

    /** Cards added by hand and not answered yet: new words to learn today that do not use the daily allowance. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun unstartedCount(uid: String): Flow<Int> =
        combine(settings.settings(uid).map { it.listeningCards }.distinctUntilChanged(), StudyDay.ticks()) { l, now -> l to now }
            .flatMapLatest { (listening, now) ->
                study.unstartedCount(uid, StudyDay.end(now).toEpochMilli(), now.toEpochMilli(), listening)
            }

    fun introducedItems(uid: String): Flow<List<ItemRef>> = study.introducedItemsFlow(uid)

    /** Ids of the words that already have a card (started, added by hand, or in a deck being studied). */
    suspend fun startedWordIds(uid: String): Set<Int> =
        study.introducedItems(uid).filter { it.itemType == ItemType.Word }.map { it.itemId }.toSet()

    fun cardsForItem(uid: String, item: ItemRef): Flow<List<CardEntity>> =
        study.cardsForItem(uid, item.itemType, item.itemId)

    @Volatile
    private var levels: Map<Int, Int>? = null

    /** Word id → JLPT number, read once (the content never changes while the app runs). */
    suspend fun wordLevels(): Map<Int, Int> =
        levels ?: content.wordLevels().associate { it.id to it.jlpt }.also { levels = it }

    /** Due cards plus today's new items: for [StudySource.Auto] the daily plan's share of each source, else a batch from [source]. */
    suspend fun loadSession(uid: String, profile: StudyProfile, source: StudySource, now: Instant): SessionData {
        val endOfDay = StudyDay.end(now)
        val due = study.dueCards(uid, endOfDay.toEpochMilli(), now.toEpochMilli(), listeningOn(uid))
        // Studying one chosen deck: only that deck's cards come up, due or new.
        val cards = when (source) {
            StudySource.Auto -> due
            is StudySource.Level -> {
                val levels = wordLevels()
                due.filter { it.itemType == ItemType.Word && levels[it.itemId] == source.jlpt }
            }
            is StudySource.KanaDeck -> due.filter { it.itemType == ItemType.Kana && KanaData.byId(it.itemId)?.script == source.script }
            is StudySource.Deck -> {
                val inDeck = deckWords.wordIds(source.id).toSet()
                due.filter { it.itemType == ItemType.Word && it.itemId in inDeck }
            }
        }
        // The daily plan paces the automatic session. A deck you chose yourself always gets a batch.
        val newItems = if (source == StudySource.Auto) {
            planProgress(uid, profile, now).flatMap { it.picked }
        } else {
            // A batch the size of the day's total (an empty plan still gets the default batch).
            newCandidates(uid, profile, source).take(profile.newCardsPerDay.takeIf { it > 0 } ?: DailyPlan.DEFAULT_PER_DAY)
        }
        return SessionData(cards, newItems, endOfDay)
    }

    /** Extra new items past the daily allowance: the learner asked to keep going. */
    suspend fun loadMore(uid: String, profile: StudyProfile, source: StudySource, count: Int): List<ItemRef> =
        newCandidates(uid, profile, source).take(count)

    /** Whether [source] still has items that were never studied. */
    suspend fun hasMoreNew(uid: String, profile: StudyProfile, source: StudySource): Boolean =
        newCandidates(uid, profile, source).isNotEmpty()

    /** JLPT lists that still have words not yet studied, for the "learn more" picker. */
    suspend fun levelsWithNewWords(uid: String): Set<Int> {
        val introduced = study.introducedItems(uid).filter { it.itemType == ItemType.Word }.map { it.itemId }.toSet()
        return wordLevels().filterKeys { it !in introduced }.values.toSet()
    }

    /** Today's state of each entry of the learner's daily plan: how many it gave, what it still gives, whether it is finished. */
    suspend fun planProgress(uid: String, profile: StudyProfile, now: Instant): List<PlanProgress> {
        val introduced = study.introducedItems(uid).toSet()
        val today = study.introducedItemsSince(uid, StudyDay.start(now).toEpochMilli())
        val items = profile.plan.entries.associate { it.source to sourceItems(uid, profile, it.source, introduced) }
        return allocateNewItems(profile.plan, today) { items.getValue(it) }
    }

    /** New words the daily plan still gives today; follows answers, the rollover and plan changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun planLeftToday(uid: String, profile: StudyProfile): Flow<Int> =
        combine(study.introducedItemsFlow(uid), StudyDay.ticks()) { _, now -> now }
            .mapLatest { now -> planProgress(uid, profile, now).sumOf { it.leftToday } }

    /** The plan's sources that still have items never studied (a deleted deck is not one). */
    suspend fun openPlanSources(uid: String, profile: StudyProfile, extra: PlanSource? = null): Set<PlanSource> {
        val introduced = study.introducedItems(uid).toSet()
        return (profile.plan.entries.map { it.source } + listOfNotNull(extra)).distinct()
            .filter { sourceItems(uid, profile, it, introduced).fresh.isNotEmpty() }.toSet()
    }

    /**
     * The built-in deck "Your level's word list" takes its new words from right now: the kana a beginner can't read,
     * else the first JLPT list from the chosen level on that still has words. Null when every list is done.
     */
    suspend fun yourLevelDeck(uid: String, profile: StudyProfile): PlanSource? {
        val introduced = study.introducedItems(uid).toSet()
        if (profile.level == JlptLevel.Beginner) {
            for ((knows, script) in listOf(profile.knowsHiragana to KanaScript.Hiragana, profile.knowsKatakana to KanaScript.Katakana)) {
                if (!knows && KanaData.of(script).any { ItemRef(ItemType.Kana, it.id) !in introduced }) return PlanSource.Kana(script)
            }
        }
        return (profile.level.firstWordList() downTo 1).firstOrNull { jlpt ->
            levelWordIds(jlpt).any { ItemRef(ItemType.Word, it) !in introduced }
        }?.let { PlanSource.Level(it) }
    }

    /** Every item of one plan source, and the ones not studied yet in teaching order. */
    private suspend fun sourceItems(uid: String, profile: StudyProfile, source: PlanSource, introduced: Set<ItemRef>): SourceItems {
        fun of(all: List<ItemRef>) = SourceItems(all.toSet(), all.filter { it !in introduced })
        fun kana(script: KanaScript) = KanaData.of(script).map { ItemRef(ItemType.Kana, it.id) }
        suspend fun words(jlpt: Int) = levelWordIds(jlpt).map { ItemRef(ItemType.Word, it) }
        return when (source) {
            is PlanSource.Kana -> of(kana(source.script))
            is PlanSource.Level -> of(words(source.jlpt))
            is PlanSource.Deck -> of(deckWords.wordIdsByKey(uid, source.key).orEmpty().map { ItemRef(ItemType.Word, it) })
            PlanSource.YourLevel -> {
                // As before plans: unknown kana first (beginners), then the level's list, then the next harder ones, one at a time.
                val groups = buildList {
                    if (profile.level == JlptLevel.Beginner) {
                        if (!profile.knowsHiragana) add(kana(KanaScript.Hiragana))
                        if (!profile.knowsKatakana) add(kana(KanaScript.Katakana))
                    }
                    for (jlpt in profile.level.firstWordList() downTo 1) add(words(jlpt))
                }
                SourceItems(groups.flatten().toSet(), groups.firstNotNullOfOrNull { g -> g.filter { it !in introduced }.ifEmpty { null } }.orEmpty())
            }
        }
    }

    private val levelLists = java.util.concurrent.ConcurrentHashMap<Int, List<Int>>()

    /** A JLPT list's word ids in teaching order, read once (the content never changes while the app runs). */
    private suspend fun levelWordIds(jlpt: Int): List<Int> =
        levelLists[jlpt] ?: content.wordIdsInStudyOrder(jlpt).also { levelLists[jlpt] = it }

    /** Items not yet studied, in teaching order. For [StudySource.Auto]: every source of the daily plan, in its order. */
    private suspend fun newCandidates(uid: String, profile: StudyProfile, source: StudySource): List<ItemRef> {
        val introduced = study.introducedItems(uid).toSet()
        fun fresh(items: List<ItemRef>) = items.filter { it !in introduced }
        return when (source) {
            is StudySource.KanaDeck -> sourceItems(uid, profile, PlanSource.Kana(source.script), introduced).fresh
            is StudySource.Level -> sourceItems(uid, profile, PlanSource.Level(source.jlpt), introduced).fresh
            is StudySource.Deck -> fresh(deckWords.wordIds(source.id).map { ItemRef(ItemType.Word, it) })
            StudySource.Auto -> profile.plan.entries.flatMap { sourceItems(uid, profile, it.source, introduced).fresh }.distinct()
        }
    }

    fun preview(card: CardEntity?, now: Instant): Map<Rating, Duration> =
        scheduler.preview(card?.toSrs() ?: SrsCard(due = now), now)

    /**
     * Schedules an answer and saves it. Learning a word's recognition card for the first time
     * unlocks its production card (meaning → Japanese), due from tomorrow, and its listening card, due a day later.
     */
    suspend fun answer(
        uid: String,
        item: QueueItem,
        rating: Rating,
        now: Instant,
        duration: Duration,
    ): CardEntity {
        val previous = (item as? QueueItem.Existing)?.card
        val before = previous?.toSrs() ?: SrsCard(due = now)
        val after = scheduler.review(before, rating, now)
        val nowMs = now.toEpochMilli()
        val updated = CardEntity(
            uid = uid,
            itemType = item.item.itemType,
            itemId = item.item.itemId,
            kind = item.kind,
            state = after.state.value,
            step = after.step,
            stability = after.stability,
            difficulty = after.difficulty,
            due = after.due.toEpochMilli(),
            lastReview = nowMs,
            reps = (previous?.reps ?: 0) + 1,
            lapses = (previous?.lapses ?: 0) + if (before.state == SrsState.Review && rating == Rating.Again) 1 else 0,
            suspended = false,
            buriedUntil = null,
            createdAt = previous?.createdAt ?: nowMs,
        )
        val unlocked = if (
            item.item.itemType == ItemType.Word && item.kind == CardKind.Recognition &&
            before.state != SrsState.Review && after.state == SrsState.Review
        ) {
            val due = StudyDay.end(now)
            listOfNotNull(
                // Production asks to write the word; a sentence of the learner's own is only recognized and heard.
                if (sentenceWords.isSentence(item.item.itemId)) null else newCard(uid, item.item, CardKind.Production, due = due, now = now),
                // Listening cards are only added while the setting is on (turning it on later adds them as you learn more).
                // One day after the production card, so the two never arrive together (one would give the other away).
                if (listeningOn(uid)) newCard(uid, item.item, CardKind.Listening, due = StudyDay.end(due), now = now) else null,
            )
        } else {
            emptyList()
        }
        val log = ReviewLogEntity(
            uid = uid,
            itemType = item.item.itemType,
            itemId = item.item.itemId,
            kind = item.kind,
            rating = rating.value,
            reviewedAt = nowMs,
            stateBefore = if (previous == null) 0 else before.state.value,
            intervalMs = Duration.between(now, after.due).toMillis(),
            durationMs = duration.toMillis(),
        )
        study.recordReview(updated, log, unlocked)
        return updated
    }

    /** Every card of an item as it is now, to go back to with [undo]. */
    suspend fun cardsNow(uid: String, item: ItemRef): List<CardEntity> = study.cardsForItem(uid, item.itemType, item.itemId).first()

    /** Takes back what was last done to [item]: its cards become [before] again and the answer given at [answeredAt] is forgotten. */
    suspend fun undo(uid: String, item: ItemRef, before: List<CardEntity>, kind: CardKind, answeredAt: Instant?) =
        study.undo(uid, item, before, kind, answeredAt?.toEpochMilli())

    suspend fun setSuspended(uid: String, item: ItemRef, suspended: Boolean) =
        study.setSuspended(uid, item.itemType, item.itemId, suspended)

    suspend fun buryUntilTomorrow(uid: String, item: ItemRef, now: Instant) =
        study.bury(uid, item.itemType, item.itemId, StudyDay.end(now).toEpochMilli())

    suspend fun reset(uid: String, item: ItemRef) = study.resetItem(uid, item.itemType, item.itemId)

    /**
     * Starts studying an item now (from its word page, Reading, a quiz or Media). It does not use
     * up the daily allowance: only words first met in a session count (see StudyDao.introducedSince).
     */
    suspend fun addToStudy(uid: String, item: ItemRef, now: Instant) =
        study.insertCardIfAbsent(newCard(uid, item, CardKind.Recognition, due = now, now = now))

    private fun newCard(uid: String, item: ItemRef, kind: CardKind, due: Instant, now: Instant) = CardEntity(
        uid = uid, itemType = item.itemType, itemId = item.itemId, kind = kind,
        state = SrsState.Learning.value, step = 0, stability = null, difficulty = null,
        due = due.toEpochMilli(), lastReview = null, reps = 0, lapses = 0,
        suspended = false, buriedUntil = null, createdAt = now.toEpochMilli(),
    )
}

fun CardEntity.toSrs() = SrsCard(
    state = SrsState.of(state),
    step = step,
    stability = stability,
    difficulty = difficulty,
    due = Instant.ofEpochMilli(due),
    lastReview = lastReview?.let(Instant::ofEpochMilli),
)
