package com.flurai.app.core.forms

import kotlin.math.sqrt
import kotlin.random.Random

/** A mined sentence with the word and forms it asks for. */
data class SentenceItem(val word: FormWord, val forms: Set<Form>, val sentence: FormSentence)

/** Everything a round can be made of, already limited to the learner's level. */
data class FormMaterial(val words: List<FormWord>, val sentences: List<SentenceItem>)

/** Chooses the questions of a round: weak forms more often, no word twice while others are left, and what was asked lately waits. */
class FormPicker(
    private val material: FormMaterial,
    private val settings: FormSettings,
    private val progress: Map<Form, FormProgressEntity>,
    private val random: Random = Random,
    recent: RecentQuestions = RecentQuestions(),
) {
    private val words = material.words.filter { it.kind in settings.kinds }.groupBy { it.kind }
    private val sentences = material.sentences.filter { item ->
        item.word.kind in settings.kinds && settings.forms.containsAll(item.forms) && (settings.combine || item.forms.size == 1)
    }

    private val waitingSentences = waiting(recent.sentences, sentences.map { it.sentence.id })
    private val lastAsked = recent.sentences.withIndex().associate { (at, id) -> id to at }
    private val waitingWords = words.values.flatMap { kind -> waiting(recent.words, kind.map { it.id }) }.toSet()
    private val lastWords = recent.words.takeLast(LAST_WORDS).toSet()

    /** The sets of forms to ask for, by size, that hold each form. */
    private val sets: List<Set<Form>> = buildList {
        val forms = settings.forms.sortedBy { it.ordinal }
        for (a in forms.indices) {
            add(setOf(forms[a]))
            if (!settings.combine) continue
            for (b in a + 1 until forms.size) {
                add(setOf(forms[a], forms[b]))
                for (c in b + 1 until forms.size) add(setOf(forms[a], forms[b], forms[c]))
            }
        }
    }

    fun pick(count: Int): List<FormQuestion> {
        val questions = mutableListOf<FormQuestion>()
        val asked = HashMap<Form, Int>()
        val pool = settings.forms.toMutableSet()
        while (questions.size < count && pool.isNotEmpty()) {
            val target = weighted(pool.toList()) { FormRules.weight(progress[it]) / (1 + (asked[it] ?: 0)) }
            val question = question(target, questions)
            if (question == null) { pool -= target; continue }
            questions += question
            question.forms.forEach { asked[it] = (asked[it] ?: 0) + 1 }
        }
        return questions
    }

    private fun question(target: Form, before: List<FormQuestion>): FormQuestion? {
        val usedWords = before.map { it.word.id }.toSet()
        fun fresh() = sentence(target, before, usedWords, repeat = false)
        fun anySentence() = sentence(target, before, usedWords, repeat = true)
        fun word() = word(target, usedWords)
        return when (settings.mode) {
            FormMode.Words -> word()
            FormMode.Sentences -> fresh() ?: anySentence() ?: word()
            // A word rather than a sentence seen a short while ago.
            FormMode.Both -> if (random.nextBoolean()) fresh() ?: word() ?: anySentence() else word() ?: fresh() ?: anySentence()
        }
    }

    /** A sentence that asks for [target]; with [repeat], one that should still wait, out of those seen longest ago. */
    private fun sentence(target: Form, before: List<FormQuestion>, usedWords: Set<Int>, repeat: Boolean): FormQuestion? {
        val usedSentences = before.mapNotNull { it.sentence?.id }.toSet()
        val all = sentences.filter { target in it.forms && it.sentence.id !in usedSentences }
        val fitting = if (repeat) all.sortedBy { lastAsked[it.sentence.id] ?: -1 }.take((all.size + 3) / 4) else all.filter { it.sentence.id !in waitingSentences }
        if (fitting.isEmpty()) return null
        val fresh = fitting.filter { it.word.id !in usedWords && it.word.id !in lastWords }
            .ifEmpty { fitting.filter { it.word.id !in usedWords } }.ifEmpty { fitting }
        // First the forms, then a sentence, so that past does not crowd out past + want to. But forms with only a
        // sentence or two (negative + て-form) come up that much less, or the same sentence would be asked all the time.
        val group = weighted(fresh.groupBy { it.forms }.values.toList()) { minOf(it.size, COMMON).toDouble() }
        // One never asked, else the one asked longest ago.
        val item = group.shuffled(random).minBy { lastAsked[it.sentence.id] ?: -1 }
        return FormQuestion(item.word, item.forms, item.sentence)
    }

    private fun word(target: Form, usedWords: Set<Int>): FormQuestion? {
        val withTarget = sets.filter { target in it }.groupBy { it.size }
        // There are far fewer adjectives than verbs, so an equal share would repeat them.
        val left = words.values.toMutableList()
        val kinds = List(left.size) { weighted(left) { sqrt(it.size.toDouble()) }.also { left -= it } }
        // New words first, then the ones that should still wait, and words of this round only when nothing else is left.
        val turns = listOf<(FormWord) -> Boolean>(
            { it.id !in usedWords && it.id !in waitingWords },
            { it.id !in usedWords && it.id in waitingWords },
            { it.id in usedWords },
        )
        for (turn in turns) for (kind in kinds) {
            for (word in kind.filter(turn).shuffled(random).take(TRIES)) {
                // One, two or three forms about as often; the size may not exist for this word.
                for (size in withTarget.keys.shuffled(random)) {
                    val fitting = withTarget.getValue(size).filter { askable(word, it) }
                    if (fitting.isNotEmpty()) return FormQuestion(word, fitting.random(random))
                }
            }
        }
        return null
    }

    /** The ids of [recent] that wait before they are asked again: at most half of [all], so there is always a choice. */
    private fun waiting(recent: List<Int>, all: Collection<Int>): Set<Int> {
        val ids = all.toSet()
        return recent.filter { it in ids }.takeLast(ids.size / 2).toSet()
    }

    private fun <T> weighted(items: List<T>, weight: (T) -> Double): T {
        var left = random.nextDouble() * items.sumOf(weight)
        for (item in items) {
            left -= weight(item)
            if (left < 0) return item
        }
        return items.last()
    }

    private companion object {
        const val TRIES = 40

        /** From this many sentences on, a set of forms is as common as any other. */
        const val COMMON = 20

        /** A sentence about one of the last words waits too, when there are others. */
        const val LAST_WORDS = 30
    }
}
