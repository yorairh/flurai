package com.flurai.app.core.forms

import kotlin.random.Random

/** A mined sentence with the word and forms it asks for. */
data class SentenceItem(val word: FormWord, val forms: Set<Form>, val sentence: FormSentence)

/** Everything a round can be made of, already limited to the learner's level. */
data class FormMaterial(val words: List<FormWord>, val sentences: List<SentenceItem>)

/** Chooses the questions of a round: weak forms more often, no word twice while others are left. */
class FormPicker(
    private val material: FormMaterial,
    private val settings: FormSettings,
    private val progress: Map<Form, FormProgressEntity>,
    private val random: Random = Random,
) {
    private val words = material.words.filter { it.kind in settings.kinds }.groupBy { it.kind }
    private val sentences = material.sentences.filter { item ->
        item.word.kind in settings.kinds && settings.forms.containsAll(item.forms) && (settings.combine || item.forms.size == 1)
    }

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
        val inSentence = when (settings.mode) {
            FormMode.Both -> random.nextBoolean()
            FormMode.Words -> false
            FormMode.Sentences -> true
        }
        return if (inSentence) sentence(target, before, usedWords) ?: word(target, usedWords)
        else word(target, usedWords) ?: if (settings.mode == FormMode.Both) sentence(target, before, usedWords) else null
    }

    private fun sentence(target: Form, before: List<FormQuestion>, usedWords: Set<Int>): FormQuestion? {
        val usedSentences = before.mapNotNull { it.sentence?.id }.toSet()
        val fitting = sentences.filter { target in it.forms && it.sentence.id !in usedSentences }
        val fresh = fitting.filter { it.word.id !in usedWords }.ifEmpty { fitting }
        if (fresh.isEmpty()) return null
        // First the forms, then a sentence: a common form (past) does not crowd out a rare one (past + want to).
        val item = fresh.groupBy { it.forms }.values.random(random).random(random)
        return FormQuestion(item.word, item.forms, item.sentence)
    }

    private fun word(target: Form, usedWords: Set<Int>): FormQuestion? {
        val withTarget = sets.filter { target in it }.groupBy { it.size }
        val kinds = words.values.toList().shuffled(random)
        for (kind in kinds) {
            repeat(TRIES) {
                val word = kind.random(random)
                if (word.id in usedWords && kind.size > usedWords.size) return@repeat
                // One, two or three forms about as often; the size may not exist for this word.
                for (size in withTarget.keys.shuffled(random)) {
                    val fitting = withTarget.getValue(size).filter { askable(word, it) }
                    if (fitting.isNotEmpty()) return FormQuestion(word, fitting.random(random))
                }
            }
        }
        return null
    }

    private fun <T> weighted(items: List<T>, weight: (T) -> Double): T {
        var left = random.nextDouble() * items.sumOf(weight)
        for (item in items) {
            left -= weight(item)
            if (left < 0) return item
        }
        return items.last()
    }

    private companion object { const val TRIES = 40 }
}
