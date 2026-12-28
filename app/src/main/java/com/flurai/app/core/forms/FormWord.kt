package com.flurai.app.core.forms

import com.flurai.app.core.content.WordEntity

/** The kinds of word the learner can turn on and off. */
enum class WordKind(val id: String, val label: String) {
    Verb("verb", "Verbs"),
    IAdjective("i_adjective", "い-adjectives"),
    NaAdjective("na_adjective", "な-adjectives"),
    SuruNoun("suru_noun", "する nouns"),
    ;

    companion object {
        fun ofId(id: String): WordKind? = entries.firstOrNull { it.id == id }
    }
}

/** How a word changes. The odd ones out have a class of their own (行く, ある, くれる, いい). */
enum class WordClass { Ichidan, Godan, Iku, Aru, Kureru, Suru, Kuru, IAdjective, Ii, NaAdjective }

/** A word the exercise can ask about, in its dictionary form (勉強する for the noun 勉強). */
data class FormWord(
    val id: Int,
    val written: String,
    val kana: String,
    /** Other ways to write it, also accepted in an answer. */
    val otherWritten: List<String>,
    val meaning: String,
    val jlpt: Int,
    val type: WordClass,
    val kind: WordKind,
    val partsOfSpeech: String,
) {
    val isVerb: Boolean get() = kind == WordKind.Verb || kind == WordKind.SuruNoun

    companion object {
        /** Words the list writes with a kanji nobody uses (tools/content/forms.py has the same list). */
        private val KANA_WORDS = setOf("有る", "居る")

        /** Doubles of a word above, and words whose forms are special or not really used (the same in forms.py). */
        private val SKIPPED = setOf("在る", "為る", "無い", "ない", "如何", "おいでになる", "為さる")

        /** Null when the exercise leaves the word out. */
        fun of(word: WordEntity): FormWord? {
            val codes = word.partsOfSpeech.orEmpty().split(",").map { it.trim() }
            val first = codes.first()
            val expression = word.expression
            if (first.isEmpty() || '～' in expression || expression in SKIPPED) return null
            val type = when {
                "vk" in codes -> WordClass.Kuru
                "vs-i" in codes -> if (expression.endsWith("する")) WordClass.Suru else return null
                first == "v1-s" -> WordClass.Kureru
                first == "v1" -> WordClass.Ichidan
                first == "v5r-i" -> WordClass.Aru
                first == "v5k-s" -> WordClass.Iku
                first.length == 3 && first.startsWith("v5") && first[2] in "bgkmnrstu" -> WordClass.Godan
                first == "adj-ix" -> WordClass.Ii
                first == "adj-i" -> if (expression.endsWith("い")) WordClass.IAdjective else return null
                first == "adj-na" -> WordClass.NaAdjective
                "vs" in codes && (first == "n" || first == "vs") -> WordClass.Suru
                else -> return null
            }
            val suruNoun = type == WordClass.Suru && "vs-i" !in codes
            val tail = if (suruNoun) "する" else ""
            val written = if (expression in KANA_WORDS) word.reading else expression
            return FormWord(
                id = word.id,
                written = written + tail,
                kana = word.reading + tail,
                otherWritten = (word.otherForms.orEmpty().split("; ") + expression)
                    .filter { it.isNotBlank() && it != written && it.takeLast(1) == written.takeLast(1) || suruNoun && it.isNotBlank() && it != written }
                    .map { it + tail },
                meaning = word.meanings,
                jlpt = word.jlpt,
                type = type,
                kind = when {
                    suruNoun -> WordKind.SuruNoun
                    type == WordClass.IAdjective || type == WordClass.Ii -> WordKind.IAdjective
                    type == WordClass.NaAdjective -> WordKind.NaAdjective
                    else -> WordKind.Verb
                },
                partsOfSpeech = word.partsOfSpeech.orEmpty(),
            )
        }
    }
}
