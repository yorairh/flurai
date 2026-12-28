package com.flurai.app.core.forms

/** One way to write a form. [casual]: used in speech, but not the form textbooks give (食べれる for 食べられる). */
data class Variant(val written: String, val kana: String, val casual: Boolean = false)

/** One step on the way to a form: [form] was added, giving [variant]. The first step has no form (the dictionary form). */
data class FormStep(val form: Form?, val variant: Variant)

/**
 * Puts words into their forms. A form is built the way the course explains it: a helper is put on a stem of the word, and
 * the helper (たい like an adjective, られる like an ichidan verb) then takes the next one.
 *
 * tools/content/forms.py holds the same rules for finding forms in real sentences; `FormSentencesTest` compares the two.
 */
object Conjugator {
    private val VOICES = setOf(Form.Potential, Form.Passive, Form.Causative, Form.CausativePassive)
    private val FINALS = setOf(Form.Past, Form.Te, Form.Tara, Form.Ba, Form.Volitional, Form.Command)

    /** Every way to write [word] with all of [forms], the usual one first; empty when they do not go together. */
    fun variants(word: FormWord, forms: Set<Form>): List<Variant> = variants(word, word.type, forms)

    /** The same, conjugating the word as if it were a [type] (to recognize that mistake). */
    internal fun variants(word: FormWord, type: WordClass, forms: Set<Form>): List<Variant> {
        if (type == WordClass.Godan && word.kana.last() !in ROWS) return emptyList()
        val base = Stage(word.written, word.kana, type)
        if (forms.isEmpty()) return listOf(base.variant())
        val voices = forms.filter { it in VOICES }
        val finals = forms.filter { it in FINALS }
        if (voices.size > 1 || finals.size > 1) return emptyList()
        var stages = listOf(base)
        val adjective = type == WordClass.IAdjective || type == WordClass.Ii || type == WordClass.NaAdjective
        if (voices.isNotEmpty() || Form.Ongoing in forms || Form.Want in forms) {
            if (adjective || type == WordClass.Aru) return emptyList()
            if (Form.Ongoing in forms && Form.Want in forms) return emptyList()
            voices.firstOrNull()?.let { voice -> stages = stages.flatMap { it.voice(voice) } }
            if (Form.Potential in forms && (Form.Ongoing in forms || Form.Want in forms)) return emptyList()
            if (Form.Ongoing in forms) stages = stages.map { it.stems().te + Stage("いる", "いる", WordClass.Ichidan, it.casual) }
            if (Form.Want in forms) stages = stages.map { it.stems().masu + Stage("たい", "たい", WordClass.IAdjective, it.casual) }
        }
        return stages.flatMap { it.ending(Form.Polite in forms, Form.Negative in forms, finals.firstOrNull()) }.distinct()
    }

    /**
     * How the form is built, one helper at a time: 食べる, 食べたい, 食べたくない, 食べたくなかった. It ends in [answer], one of the
     * form's variants, and gets there by the spellings that lead to it (では for ではなかった, 飲まない for 飲まないです).
     */
    fun steps(word: FormWord, forms: Set<Form>, answer: Variant? = variants(word, forms).firstOrNull()): List<FormStep> {
        val start = FormStep(null, Variant(word.written, word.kana))
        if (answer == null || forms.isEmpty()) return listOf(start)
        var order = buildOrder(word, forms)
        // 飲まないです is 飲まない with です on it, unlike 飲みません.
        if (Form.Negative in forms && answer.kana.endsWith("です")) order = order - Form.Polite + Form.Polite
        val steps = mutableListOf(FormStep(order.last(), answer))
        for (n in order.size - 1 downTo 1) {
            val next = steps.first().variant
            val variant = variants(word, order.take(n).toSet()).maxByOrNull { it.kana.commonPrefixWith(next.kana).length * 100 + it.written.commonPrefixWith(next.written).length } ?: continue
            if (variant.kana == next.kana) steps[0] = steps[0].copy(form = order[n - 1]) else steps.add(0, FormStep(order[n - 1], variant))
        }
        return listOf(start) + steps
    }

    /** The order the helpers are added in. です closes an adjective, while ます goes on a verb before its negative and past. */
    fun buildOrder(word: FormWord, forms: Set<Form>): List<Form> {
        val adjectiveEnd = !word.isVerb || Form.Want in forms
        val order = VOICES.toList() + Form.Ongoing + Form.Want +
            (if (adjectiveEnd) emptyList() else listOf(Form.Polite)) + Form.Negative + FINALS + listOf(Form.Polite)
        return order.distinct().filter { it in forms }
    }

    /** Every set of up to [Form.MAX_STACKED] forms that [word] can be put in, whether or not anyone would say it. */
    fun possibleSets(word: FormWord): List<Set<Form>> = ALL_SETS.filter { variants(word, it).isNotEmpty() }

    private val ALL_SETS: List<Set<Form>> = buildList {
        val all = Form.entries
        for (a in all.indices) {
            add(setOf(all[a]))
            for (b in a + 1 until all.size) {
                add(setOf(all[a], all[b]))
                for (c in b + 1 until all.size) add(setOf(all[a], all[b], all[c]))
            }
        }
    }

    // あ, い, え and お rows of each godan ending.
    private val ROWS = mapOf(
        'う' to "わいえお", 'く' to "かきけこ", 'ぐ' to "がぎげご", 'す' to "さしせそ", 'つ' to "たちてと",
        'ぬ' to "なにねの", 'ぶ' to "ばびべぼ", 'む' to "まみめも", 'る' to "らりれろ",
    )
    private val TE = mapOf(
        'う' to "って", 'つ' to "って", 'る' to "って", 'く' to "いて", 'ぐ' to "いで", 'す' to "して", 'ぬ' to "んで", 'ぶ' to "んで", 'む' to "んで",
    )

    /** A piece of a word, as it is written and as it is read. */
    private data class Part(val written: String, val kana: String) {
        operator fun plus(end: String) = Part(written + end, kana + end)
        operator fun plus(helper: Stage) = helper.copy(written = written + helper.written, kana = kana + helper.kana)
        fun drop(n: Int) = Part(written.dropLast(n), kana.dropLast(n))
    }

    private class Stems(val neg: Part, val masu: Part, val te: Part, val ta: Part, val ba: Part, val volitional: Part, val command: Part)

    /** A word on its way to a form: a base that takes the next helper like any [type] word. */
    private data class Stage(val written: String, val kana: String, val type: WordClass, val casual: Boolean = false) {
        private val part get() = Part(written, kana)

        fun variant() = Variant(written, kana, casual)

        fun stems(): Stems = when (type) {
            WordClass.Ichidan, WordClass.Kureru -> part.drop(1).let {
                Stems(it, it, it + "て", it + "た", it + "れば", it + "よう", if (type == WordClass.Kureru) it else it + "ろ")
            }
            WordClass.Suru -> part.drop(2).let { Stems(it + "し", it + "し", it + "して", it + "した", it + "すれば", it + "しよう", it + "しろ") }
            WordClass.Kuru -> {
                // 来る keeps its kanji and changes its reading: こ, き, く.
                val w = written.dropLast(1)
                val k = kana.dropLast(2)
                val ko = Part(w, k + "こ")
                val ki = Part(w, k + "き")
                Stems(ko, ki, ki + "て", ki + "た", Part(w, k + "く") + "れば", ko + "よう", ko + "い")
            }
            else -> {
                val last = kana.last()
                val (a, i, e, o) = ROWS.getValue(last).map { it.toString() }
                val te = if (type == WordClass.Iku) "って" else TE.getValue(last)
                val s = part.drop(1)
                Stems(s + a, s + i, s + te, s + (te.dropLast(1) + if (te.endsWith("で")) "だ" else "た"), s + e + "ば", s + o + "う", s + e)
            }
        }

        /** Potential, passive, causative: each makes a new ichidan verb. */
        fun voice(form: Form): List<Stage> {
            fun Part.verb(casual: Boolean = false) = Stage(written, kana, WordClass.Ichidan, casual)
            val neg = stems().neg
            return when (type) {
                WordClass.Ichidan, WordClass.Kureru, WordClass.Kuru -> when (form) {
                    Form.Potential -> listOf((neg + "られる").verb(), (neg + "れる").verb(casual = true))
                    Form.Passive -> listOf((neg + "られる").verb())
                    Form.Causative -> listOf((neg + "させる").verb())
                    else -> listOf((neg + "させられる").verb())
                }
                WordClass.Suru -> part.drop(2).let { s ->
                    when (form) {
                        Form.Potential -> listOf((s + "できる").verb(), Stage(s.written + "出来る", s.kana + "できる", WordClass.Ichidan))
                        Form.Passive -> listOf((s + "される").verb())
                        Form.Causative -> listOf((s + "させる").verb())
                        else -> listOf((s + "させられる").verb())
                    }
                }
                else -> when (form) {
                    Form.Potential -> listOf((part.drop(1) + ROWS.getValue(kana.last())[2].toString() + "る").verb())
                    Form.Passive -> listOf((neg + "れる").verb())
                    Form.Causative -> listOf((neg + "せる").verb())
                    // 飲まされる is what people say; verbs in す only have 話させられる.
                    else -> listOfNotNull((neg + "される").verb().takeIf { !kana.endsWith("す") }, (neg + "せられる").verb())
                }
            }
        }

        fun ending(polite: Boolean, negative: Boolean, final: Form?): List<Variant> {
            fun List<Part>.variants() = map { Variant(it.written, it.kana, casual) }
            if (polite && final != null && final != Form.Past && final != Form.Volitional) return emptyList()
            if (negative && (final == Form.Volitional || final == Form.Command)) return emptyList()
            return when (type) {
                WordClass.IAdjective, WordClass.Ii -> adjective(polite, negative, final).variants()
                WordClass.NaAdjective -> naAdjective(polite, negative, final).map { part + it }.variants()
                else -> verb(polite, negative, final).variants()
            }
        }

        private fun verb(polite: Boolean, negative: Boolean, final: Form?): List<Part> {
            val godanLike = if (type == WordClass.Aru) copy(type = WordClass.Godan) else this
            val s = godanLike.stems()
            val nai = if (type == WordClass.Aru) part.drop(2) else s.neg // ある: ない, not あらない
            return when {
                polite && negative && final == null -> listOf(s.masu + "ません", nai + "ないです")
                polite && negative && final == Form.Past -> listOf(s.masu + "ませんでした", nai + "なかったです")
                polite && negative -> emptyList()
                polite -> when (final) {
                    null -> listOf(s.masu + "ます")
                    Form.Past -> listOf(s.masu + "ました")
                    else -> if (type == WordClass.Aru) emptyList() else listOf(s.masu + "ましょう")
                }
                negative -> when (final) {
                    null -> listOf(nai + "ない")
                    Form.Past -> listOf(nai + "なかった")
                    Form.Te -> listOfNotNull(nai + "なくて", (nai + "ないで").takeIf { type != WordClass.Aru })
                    Form.Tara -> listOf(nai + "なかったら")
                    else -> listOf(nai + "なければ")
                }
                else -> when (final) {
                    null -> listOf(part)
                    Form.Past -> listOf(s.ta)
                    Form.Te -> listOf(s.te)
                    Form.Tara -> listOf(s.ta + "ら")
                    Form.Ba -> listOf(s.ba)
                    Form.Volitional -> if (type == WordClass.Aru) emptyList() else listOf(s.volitional)
                    else -> if (type == WordClass.Aru) emptyList() else listOf(s.command)
                }
            }
        }

        private fun adjective(polite: Boolean, negative: Boolean, final: Form?): List<Part> {
            if (final == Form.Volitional || final == Form.Command) return emptyList()
            // いい goes through よい: よくない, よかった.
            val s = if (type != WordClass.Ii) part.drop(1) else {
                Part(if (written.endsWith("いい")) written.dropLast(2) + "よ" else written.dropLast(1), if (kana.endsWith("いい")) kana.dropLast(2) + "よ" else kana.dropLast(1))
            }
            val ku = if (negative) s + "くな" else s
            return when {
                polite && final == null -> if (negative) listOf(s + "くないです", s + "くありません") else listOf(part + "です")
                polite -> if (negative) listOf(s + "くなかったです", s + "くありませんでした") else listOf(s + "かったです")
                else -> when (final) {
                    null -> listOf(if (negative) ku + "い" else part)
                    Form.Past -> listOf(ku + "かった")
                    Form.Te -> listOf(ku + "くて")
                    Form.Tara -> listOf(ku + "かったら")
                    else -> listOf(ku + "ければ")
                }
            }
        }

        private fun naAdjective(polite: Boolean, negative: Boolean, final: Form?): List<String> {
            fun not(vararg ends: String) = ends.flatMap { listOf("じゃ$it", "では$it") }
            return when {
                final == Form.Volitional || final == Form.Command -> emptyList()
                polite && negative -> if (final == null) not("ないです", "ありません") else not("なかったです", "ありませんでした")
                polite -> listOf(if (final == null) "です" else "でした")
                negative -> when (final) {
                    null -> not("ない")
                    Form.Past -> not("なかった")
                    Form.Te -> not("なくて")
                    Form.Tara -> not("なかったら")
                    else -> not("なければ") + "でなければ"
                }
                else -> when (final) {
                    null -> listOf("")
                    Form.Past -> listOf("だった")
                    Form.Te -> listOf("で")
                    Form.Tara -> listOf("だったら")
                    else -> listOf("なら", "ならば", "であれば")
                }
            }
        }
    }
}
