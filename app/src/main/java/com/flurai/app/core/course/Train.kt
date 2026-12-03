package com.flurai.app.core.course

import kotlinx.serialization.Serializable
import kotlin.random.Random

/*
 * The course's train, as the original lessons draw it: the A-car (the main carriage, with が) and the
 * B-engine at its core, a zero car (∅が) where the carriage is not said, は and も as flags, and white
 * cars and white engines for everything that tells us more. Pure, tested in TrainTest.
 */

object Role {
    const val A = "a"
    const val ZERO = "zero"
    const val FLAG = "flag"
    const val WHITE = "white"
    const val WHITE_ENGINE = "whiteEngine"
    const val LINKED = "linked"
    const val B = "b"
    const val PLAIN = "plain"
    const val PARTICLE = "particle"

    /** Roles drawn as an engine (and offered with the engines in the train builder). */
    val engines = setOf(B, WHITE_ENGINE, LINKED)
}

/**
 * One car of a train. [text] is the word (empty for a zero car), [particle] the logical particle on it (が, を…,
 * or a flag's は/も), [engine] a B-engine's type ("verb", "copula", "adjective"), [stands] who a zero car stands
 * for, [unseen] a car that is understood but not said (drawn dashed, written in brackets).
 */
@Serializable
data class Segment(
    val role: String,
    val text: String = "",
    val particle: String? = null,
    val engine: String? = null,
    val stands: String? = null,
    val unseen: Boolean = false,
    val label: String? = null,
    val ruby: String? = null,
) {
    val isEngine: Boolean get() = role in Role.engines

    /** What the car says: its word and its particle; nothing for a zero car; brackets when unseen. */
    val said: String get() = if (role == Role.ZERO) "" else (text + particle.orEmpty()).let { if (unseen) "（$it）" else it }
}

/**
 * A sentence of a lesson drawn as a train. [gloss] reads it word by word ("Sakura-が walks."), [en] is the natural
 * English. A sentence converted from the old lesson layout may instead carry its Japanese as [jp] and a [caption].
 */
@Serializable
data class Sentence(
    val key: String = "",
    val segments: List<Segment>,
    val gloss: String? = null,
    val glossRuby: String? = null,
    val en: String? = null,
    val jp: String? = null,
    val caption: String? = null,
    val captionRuby: String? = null,
) {
    /** The sentence as written: unseen parts in brackets, a zero car left out. */
    val text: String get() = jp ?: (segments.joinToString("") { it.said } + "。")

    /** What is spoken aloud: only what is said. */
    val spoken: String get() = segments.filter { !it.unseen }.joinToString("") { it.said }

    /** Furigana markup of [text] from the segments' own markup. */
    val ruby: String get() = segments.joinToString("") { s ->
        if (s.role == Role.ZERO) "" else ((s.ruby ?: s.text) + s.particle.orEmpty()).let { if (s.unseen) "（$it）" else it }
    } + "。"

    /** The B-engine, whose type names the kind of sentence. */
    val engine: Segment? get() = segments.lastOrNull { it.role == Role.B }

    /** The zero car, if the sentence has one. */
    val zero: Segment? get() = segments.firstOrNull { it.role == Role.ZERO }
}

/** How the train names the kind of sentence an engine makes: "う · A does B", "だ · A = B", "い · A is B". */
fun engineCaption(engine: Segment?): String? = when (engine?.engine) {
    "verb" -> "Engine: う · A does B"
    "copula" -> "Engine: だ · A = B"
    "adjective" -> "Engine: い · A is B"
    else -> null
}

// -- the gap ---------------------------------------------------------------------------------------

/** What a gap question hides: a car's [part] ("particle", "text", or the last [chars] of the text, "end"). */
@Serializable
data class GapBlank(val segment: Int, val part: String, val chars: Int = 1)

/** One piece of a sentence shown with a gap: plain text, or the blank itself. */
data class GapPiece(val text: String, val ruby: String?, val isBlank: Boolean = false)

/** The sentence of a gap question cut around its blank, so the blank can be drawn as a box. */
fun gapPieces(sentence: Sentence, blank: GapBlank): List<GapPiece> = sentence.segments.flatMapIndexed { i, s ->
    val particle = s.particle.orEmpty()
    when {
        s.role == Role.ZERO -> emptyList()
        i != blank.segment -> listOf(GapPiece(s.said, if (s.unseen) null else s.ruby?.let { it + particle }))
        blank.part == "particle" -> listOf(GapPiece(s.text, s.ruby), GapPiece("", null, isBlank = true))
        blank.part == "text" -> listOf(GapPiece("", null, isBlank = true), GapPiece(particle, null))
        else -> {
            // 日本人[だ]: the markup loses the same kana at its end, so the kanji keep their readings
            val ending = s.text.takeLast(blank.chars)
            val ruby = s.ruby?.takeIf { it.endsWith(ending) }?.dropLast(blank.chars)
            listOf(GapPiece(s.text.dropLast(blank.chars), ruby), GapPiece("", null, isBlank = true), GapPiece(particle, null))
        }
    }.filter { it.isBlank || it.text.isNotEmpty() }
}

// -- the train builder -----------------------------------------------------------------------------

/** Where a piece waits in the train builder. */
enum class PieceKind { Word, Particle, Flag, Engine }

/** One piece of the train builder. [id] is unique in the question; pieces of the answer and the distractors look alike. */
data class TrainPiece(val id: Int, val text: String, val kind: PieceKind, val ruby: String? = null, val zero: Boolean = false)

/** The pieces a segment is built from: its word (or ∅) and its particle, or the engine as one piece. */
private fun piecesOf(segment: Segment): List<Pair<String, PieceKind>> = when {
    segment.isEngine -> listOf(segment.text to PieceKind.Engine)
    else -> listOfNotNull(
        (if (segment.role == Role.ZERO) ZERO_MARK else segment.text) to PieceKind.Word,
        segment.particle?.let { it to if (segment.role == Role.FLAG) PieceKind.Flag else PieceKind.Particle },
    )
}

const val ZERO_MARK = "∅"

/** The texts of the right train, piece by piece, in order. */
fun trainAnswer(sentence: Sentence): List<String> = sentence.segments.flatMap { piecesOf(it).map { (text, _) -> text } }

/**
 * Every piece on offer: the answer's pieces and the distractors' pieces, each text once (two cars of the answer
 * with the same particle need it twice, so a repeated answer piece is offered as often as it is used), shuffled.
 */
fun trainPieces(sentence: Sentence, distractors: List<Segment>, random: Random): List<TrainPiece> {
    val rubyOf = (sentence.segments + distractors).associate { it.text to it.ruby }
    val needed = sentence.segments.flatMap { piecesOf(it) }
    val extra = distractors.flatMap { piecesOf(it) }.filter { it !in needed }.distinct()
    return (needed + extra).shuffled(random).mapIndexed { i, (text, kind) ->
        TrainPiece(i, text, kind, rubyOf[text], zero = text == ZERO_MARK)
    }
}

/** The outcome of a built train: right, or wrong with what to say about it. */
data class TrainCheck(val right: Boolean, val message: String? = null)

/**
 * Checks a built train ([built], the texts of the pieces in the order they were put on the track) against the
 * sentence. Cars that are a word and its logical particle may change places with each other (the particles, not
 * the order, say who does what) as long as the engines stay where they are; a train with a white engine must be
 * built in order, because a white engine describes the car right after it.
 */
fun checkTrain(sentence: Sentence, built: List<String>): TrainCheck {
    val answer = trainAnswer(sentence)
    if (built == answer || sameCars(sentence, built)) return TrainCheck(true)
    val engine = sentence.segments.last()
    val lastBuilt = built.lastOrNull()
    val engineTexts = sentence.segments.filter { it.isEngine }.map { it.text }.toSet()
    return when {
        built.isEmpty() -> TrainCheck(false, "The track is empty. Every train needs its cars and an engine.")
        // a noun put last without its だ (先生 for 先生だ)
        engine.role == Role.B && engine.engine == "copula" && lastBuilt != null && lastBuilt != engine.text && engine.text.startsWith(lastBuilt) ->
            TrainCheck(false, "$lastBuilt alone can't pull the train: a noun needs だ to be an engine.")
        // something else at the end that looks like an engine (a wrong one on offer)
        engine.isEngine && lastBuilt != null && lastBuilt !in answer && lastBuilt !in engineTexts ->
            TrainCheck(false, "$lastBuilt is not the engine of this sentence. Look at what the sentence says it does or is.")
        engine.isEngine && lastBuilt != engine.text && lastBuilt !in engineTexts ->
            TrainCheck(false, "Every train ends with its engine. The engine is what makes the sentence move.")
        engine.isEngine && lastBuilt != engine.text -> TrainCheck(false, "The engine is in the wrong place: it always comes at the end of the train.")
        else -> {
            val a = sentence.segments.firstOrNull { it.role == Role.A }
            val aBuilt = a != null && built.windowed(2).any { it == listOf(a.text, a.particle) }
            when {
                a != null && !aBuilt -> TrainCheck(false, "The engine is right, but the main carriage (A) and its が are not.")
                a != null -> TrainCheck(false, "The engine and the が car are in place, but another car is wrong. The logical particles decide who does what to what.")
                else -> TrainCheck(false, "The engine is right, but a car is wrong or missing.")
            }
        }
    }
}

/** True when [built] has the same cars as the sentence, only with word-and-particle cars in another order. */
private fun sameCars(sentence: Sentence, built: List<String>): Boolean {
    if (sentence.segments.any { it.role == Role.WHITE_ENGINE || it.role == Role.LINKED }) return false
    val cars = sentence.segments.filter { !it.isEngine }
    if (cars.any { it.particle == null }) return false
    val engines = sentence.segments.filter { it.isEngine }.map { it.text }
    if (built.takeLast(engines.size) != engines) return false
    val front = built.dropLast(engines.size)
    if (front.size % 2 != 0) return false
    val builtCars = front.chunked(2).map { it[0] to it[1] }
    val wanted = cars.map { (if (it.role == Role.ZERO) ZERO_MARK else it.text) to it.particle!! }
    return builtCars.sortedBy { it.toString() } == wanted.sortedBy { it.toString() }
}

/** One car on the track of the train builder: how it is drawn, and the pieces it was built from. */
data class BuiltCar(val segment: Segment, val pieceIds: List<Int>)

/**
 * The cars a partly built train shows, grouped as the learner builds it: a word with the particle put on right after
 * it is one car; an engine is its own car (the B-engine when it is last, else a white engine). Used to draw the track.
 */
fun builtCars(pieces: List<TrainPiece>): List<BuiltCar> {
    val out = mutableListOf<BuiltCar>()
    var i = 0
    while (i < pieces.size) {
        val p = pieces[i]
        val next = pieces.getOrNull(i + 1)
        when (p.kind) {
            PieceKind.Engine -> {
                out += BuiltCar(Segment(if (i == pieces.lastIndex) Role.B else Role.WHITE_ENGINE, p.text, ruby = p.ruby), listOf(p.id))
                i++
            }
            PieceKind.Word -> {
                val particle = next?.takeIf { it.kind == PieceKind.Particle || it.kind == PieceKind.Flag }
                val role = when {
                    p.zero -> Role.ZERO
                    particle?.kind == PieceKind.Flag -> Role.FLAG
                    particle?.text == "が" -> Role.A
                    else -> Role.WHITE
                }
                out += BuiltCar(Segment(role, if (p.zero) "" else p.text, particle = particle?.text, ruby = p.ruby), listOfNotNull(p.id, particle?.id))
                i += if (particle != null) 2 else 1
            }
            else -> {
                out += BuiltCar(Segment(Role.PARTICLE, p.text), listOf(p.id))
                i++
            }
        }
    }
    return out
}
