package com.flurai.app.core.forms

import com.flurai.app.core.content.Romaji
import com.flurai.app.core.quiz.firstGloss
import java.text.Normalizer

/** A real sentence with one word taken out, from Tatoeba. [before] and [after] carry furigana markup. */
data class FormSentence(val id: Int, val before: String, val answer: String, val after: String, val english: String, val jlpt: Int)

/** Put [word] into [forms]; with a [sentence], as the word missing from it. */
data class FormQuestion(val word: FormWord, val forms: Set<Form>, val sentence: FormSentence? = null) {

    /** Everything that is right, the usual form first. */
    val accepted: List<Variant> by lazy {
        val spellings = listOf(word) + word.otherWritten.map { word.copy(written = it) }
        val all = spellings.flatMap { Conjugator.variants(it, forms) }.distinct()
        // なくて and ないで are not interchangeable in a sentence (止めないで is not 止めなくて).
        val ending = sentence?.answer?.takeLast(2)?.takeIf { Form.Negative in forms && Form.Te in forms }
        if (ending == null) all else all.filter { it.written.endsWith(ending) }.ifEmpty { all }
    }

    /** The answer to show: the author's own form in a sentence, else the usual one. */
    val answer: Variant by lazy {
        val said = sentence?.answer ?: return@lazy accepted.first()
        accepted.firstOrNull { it.written == said } ?: accepted.firstOrNull { it.kana == said }?.copy(written = said) ?: Variant(said, said)
    }

    /** How [answer] is built, in the spelling it is shown in. */
    val steps: List<FormStep> by lazy {
        val spelled = (listOf(word) + word.otherWritten.map { word.copy(written = it) })
            .firstOrNull { spelling -> Conjugator.variants(spelling, forms).any { it.written == answer.written } }
        if (spelled != null) Conjugator.steps(spelled, forms, answer)
        // The author wrote it in kana, so every step is in kana too.
        else Conjugator.steps(word, forms, answer).map { it.copy(variant = it.variant.copy(written = it.variant.kana)) }
    }

    /** What stands in the gap of a sentence: the word's first meaning without its "(e.g., …)". Other brackets stay: "(humble)" tells おる from いる. */
    val gap: String get() = firstGloss(word.meaning).replace(Regex("""\s*\(e\.g\.[^)]*\)"""), "").trim()

    /** What English cannot tell in a sentence: how polite the form is, that it links to what follows, and which "if" is meant. */
    val tags: List<String> get() = buildList {
        add(if (Form.Polite in forms) "polite" else "casual")
        if (Form.Te in forms) add("use the て-form")
        if (Form.Tara in forms) add("use たら")
        if (Form.Ba in forms) add("use ば")
    }
}

/** What the learner's answer was. [message] says what went wrong, or what else to know about a right answer. */
data class FormCheck(val right: Boolean, val message: String? = null, val wrongForms: Set<Form> = emptySet())

/** Typed text as it is compared: no spaces or closing 。, romaji as kana, katakana as hiragana. */
internal fun normalizeAnswer(text: String): String {
    val clean = Normalizer.normalize(text, Normalizer.Form.NFKC).filterNot { it.isWhitespace() }.trimEnd('。', '.', '!', '！', '、').lowercase()
    return Romaji.typed(clean, finished = true).map { if (it in 'ァ'..'ヶ') it - 0x60 else it }.joinToString("")
}

private fun Variant.matches(typed: String) = normalizeAnswer(written) == typed || normalizeAnswer(kana) == typed

fun checkForm(question: FormQuestion, input: String): FormCheck {
    val typed = normalizeAnswer(input)
    val word = question.word
    question.accepted.firstOrNull { it.matches(typed) }?.let { said ->
        val message = when {
            said.casual && !question.answer.casual -> "That's the casual form. The textbook form is ${question.accepted.first { !it.casual }.written}."
            !question.answer.matches(typed) -> "Also right. Another way to say it is ${question.answer.written}."
            else -> null
        }
        return FormCheck(true, message)
    }
    if (Variant(word.written, word.kana).matches(typed)) {
        return FormCheck(false, "That's the dictionary form.", question.forms)
    }
    // The other negative て-form: right on its own, not in this sentence.
    if (Conjugator.variants(word, question.forms).any { it.matches(typed) }) {
        val message = if (question.answer.kana.endsWith("ないで")) "なくて gives a reason (\"not …, and so\"). This sentence needs ないで: \"without …ing\", \"instead of …ing\" or \"don't …\"."
        else "ないで means \"without …ing\" or \"don't …\". This sentence needs なくて: \"not …, and so\"."
        return FormCheck(false, message, setOf(Form.Te))
    }
    // Another real form of the word: name it, and blame only what differs.
    val other = Conjugator.possibleSets(word).filter { it != question.forms }
        .filter { set -> Conjugator.variants(word, set).any { it.matches(typed) } }
        .minByOrNull { set -> (set - question.forms).size + (question.forms - set).size }
    if (other != null) {
        val missing = question.forms - other
        val extra = other - question.forms
        val message = "You wrote: ${describe(other)}." + when {
            missing.isEmpty() -> " That's one form too many."
            extra.isEmpty() -> " Still missing: ${describe(missing)}."
            else -> ""
        } + if (question.sentence != null && Form.Te in question.forms && Form.Past in other) " $TE_HAS_NO_TENSE" else ""
        return FormCheck(false, message, missing.ifEmpty { question.forms })
    }
    // The right form of the wrong verb group: 帰る taken for an ichidan verb (帰た).
    val swapped = when (word.type) {
        WordClass.Ichidan -> WordClass.Godan
        WordClass.Godan, WordClass.Iku -> if (word.kana.endsWith("る")) WordClass.Ichidan else if (word.type == WordClass.Iku) WordClass.Godan else null
        else -> null
    }
    if (swapped != null && Conjugator.variants(word, swapped, question.forms).any { it.matches(typed) }) {
        val message = when (word.type) {
            WordClass.Ichidan -> "${word.written} is an ichidan verb: only る comes off."
            WordClass.Iku -> "${word.written} is the exception: its て- and た-forms are いって and いった."
            else -> "${word.written} is a godan verb, even though it ends in る: る changes instead of coming off."
        }
        return FormCheck(false, message, question.forms)
    }
    val pastForTe = question.sentence != null && Form.Te in question.forms && (typed.endsWith("た") || typed.endsWith("だ"))
    return FormCheck(false, if (pastForTe) TE_HAS_NO_TENSE else null, question.forms)
}

/** Why a past English sentence can have a て-form in its gap (行かないで、家にいた). */
private const val TE_HAS_NO_TENSE = "The て-form has no past of its own: the end of the sentence says when it happened."

/** "want to + negative + past" */
fun describe(forms: Set<Form>): String = Form.entries.filter { it in forms }
    .sortedBy { DESCRIBED.indexOf(it) }.joinToString(" + ") { it.label.replaceFirstChar { c -> c.lowercase() } }

/** The order forms are named in: the order they are added to the word. */
internal val DESCRIBED = listOf(
    Form.Potential, Form.Passive, Form.Causative, Form.CausativePassive, Form.Ongoing, Form.Want, Form.Polite, Form.Negative,
    Form.Past, Form.Te, Form.Tara, Form.Ba, Form.Volitional, Form.Command,
)
