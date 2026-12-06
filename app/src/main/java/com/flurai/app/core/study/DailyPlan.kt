package com.flurai.app.core.study

/**
 * One place new words can come from in the daily plan. Decks are named by their lasting [Deck.key], never by
 * this phone's row id, so a plan restored on another phone still points at the same deck.
 */
sealed interface PlanSource {
    /** The word list of the learner's chosen level, then the next harder lists (kana first for a beginner who can't read it). */
    data object YourLevel : PlanSource

    /** Exactly one JLPT list. */
    data class Level(val jlpt: Int) : PlanSource

    data class Kana(val script: KanaScript) : PlanSource

    /** One of the learner's own decks. */
    data class Deck(val key: String) : PlanSource

    /** A stored format: never change what an existing source writes. */
    fun encode(): String = when (this) {
        YourLevel -> "level"
        is Level -> "n$jlpt"
        is Kana -> "kana:${script.name}"
        is Deck -> "deck:$key"
    }

    companion object {
        fun decode(value: String): PlanSource? = when {
            value == "level" -> YourLevel
            value.startsWith("deck:") -> value.removePrefix("deck:").takeIf { it.isNotBlank() }?.let(::Deck)
            value.startsWith("kana:") -> KanaScript.entries.find { it.name == value.removePrefix("kana:") }?.let(::Kana)
            value.startsWith("n") -> value.drop(1).toIntOrNull()?.takeIf { it in 1..5 }?.let(::Level)
            else -> null
        }
    }
}

data class PlanEntry(val source: PlanSource, val perDay: Int)

/**
 * Where the day's new words come from: each entry gives a number of new words a day from its source, and
 * the day's total is their sum. Stored in the profile as [encode]d text.
 */
data class DailyPlan(val entries: List<PlanEntry>) {
    val total: Int get() = entries.sumOf { it.perDay }

    fun perDay(source: PlanSource): Int? = entries.firstOrNull { it.source == source }?.perDay

    /** Sets [source]'s number (an entry already there keeps its place; a new one goes last); null takes it out. */
    fun with(source: PlanSource, perDay: Int?): DailyPlan = when {
        perDay == null -> DailyPlan(entries.filter { it.source != source })
        entries.any { it.source == source } -> DailyPlan(entries.map { if (it.source == source) it.copy(perDay = clamp(perDay)) else it })
        else -> DailyPlan(entries + PlanEntry(source, clamp(perDay)))
    }

    fun encode(): String = entries.joinToString(";") { "${it.source.encode()}=${it.perDay}" }

    /** The key of the first deck in the plan, written for older app versions that know only one study deck. */
    val firstDeckKey: String? get() = entries.firstNotNullOfOrNull { (it.source as? PlanSource.Deck)?.key }

    companion object {
        const val MIN_PER_DAY = 1
        const val MAX_PER_DAY = 50
        const val DEFAULT_PER_DAY = 10
        const val DEFAULT_DECK_PER_DAY = 5

        fun clamp(perDay: Int) = perDay.coerceIn(MIN_PER_DAY, MAX_PER_DAY)

        fun default(perDay: Int = DEFAULT_PER_DAY) = DailyPlan(listOf(PlanEntry(PlanSource.YourLevel, perDay)))

        /**
         * The plan of a profile saved before plans existed: its one "take new words from a deck first" deck,
         * or else the level's word list, with its one daily number.
         */
        fun legacy(newCardsPerDay: Int, studyDeckKey: String?) = DailyPlan(
            listOf(PlanEntry(studyDeckKey?.let { PlanSource.Deck(it) } ?: PlanSource.YourLevel, newCardsPerDay.coerceAtLeast(MIN_PER_DAY))),
        )

        /** Reads a stored plan; parts it can't read (from a newer version, or damaged) are skipped, and a source is listed once. */
        fun decode(value: String): DailyPlan = DailyPlan(
            value.split(';').mapNotNull { part ->
                val at = part.lastIndexOf('=')
                if (at <= 0) return@mapNotNull null
                val source = PlanSource.decode(part.substring(0, at)) ?: return@mapNotNull null
                val perDay = part.substring(at + 1).toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                PlanEntry(source, clamp(perDay))
            }.distinctBy { it.source },
        )
    }
}

/** What one source holds: every item in it (to know which of today's new words it gave) and its unstudied items, in teaching order. */
data class SourceItems(val members: Set<ItemRef>, val fresh: List<ItemRef>)

/** Today's state of one plan entry. */
data class PlanProgress(
    val entry: PlanEntry,
    /** New items from this source started today. */
    val doneToday: Int,
    /** The new items it still gives today (as many as its number allows and it has). */
    val picked: List<ItemRef>,
    /** The source still has items never studied (false: finished, or a deleted deck). */
    val hasMoreNew: Boolean,
) {
    val leftToday: Int get() = picked.size
}

/**
 * Shares out today's new items. Each item first studied today counts for the first entry whose source holds it
 * (an item in no source uses no entry's number). An entry then gives what is left of its number from its
 * unstudied items, never one an earlier entry already gave. A source with nothing left gives nothing: its share
 * is not moved to another source.
 */
fun allocateNewItems(
    plan: DailyPlan,
    introducedToday: List<ItemRef>,
    items: (PlanSource) -> SourceItems,
): List<PlanProgress> {
    val unclaimed = introducedToday.distinct().toMutableSet()
    val taken = HashSet<ItemRef>()
    return plan.entries.map { entry ->
        val source = items(entry.source)
        val done = unclaimed.filter { it in source.members }
        unclaimed -= done.toSet()
        val left = (entry.perDay - done.size).coerceAtLeast(0)
        val picked = source.fresh.asSequence().filter { it !in taken }.take(left).toList()
        taken += picked
        PlanProgress(entry, done.size, picked, source.fresh.isNotEmpty())
    }
}
