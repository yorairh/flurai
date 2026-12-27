package com.flurai.app.core.dictionary

/** How a word conjugates; [Te] is not a word class but a て-form, which other endings (ている, てしまう) build on. */
enum class Conjugation {
    Ichidan, Godan, Suru, Kuru, Adjective, Te;

    /** Whether a word with these JMdict part-of-speech [codes] ("v5k,vt") conjugates this way. */
    fun fits(codes: String?): Boolean {
        val all = codes.orEmpty().split(",").map { it.trim() }
        return when (this) {
            Ichidan -> all.any { it == "v1" || it == "v1-s" }
            Godan -> all.any { it.startsWith("v5") }
            Suru -> all.any { it == "vs-i" || it == "vs-s" }
            Kuru -> "vk" in all
            Adjective -> all.any { it == "adj-i" || it == "adj-ix" || it == "aux-adj" }
            Te -> false
        }
    }
}

/**
 * A dictionary form that a piece of text may be a form of: 食べられなかった gives 食べる with [forms]
 * "potential or passive", "negative", "past" (in the order they were added to the verb). [conjugation] is what the
 * dictionary word must be for this to be right; null for the text itself, which can be any word.
 */
data class Deinflection(val base: String, val conjugation: Conjugation?, val forms: List<String>)

/** One step back: a text ending in [ending] is the [name] form of the word ending in [base]. */
private class Rule(
    val ending: String,
    val base: String,
    val name: String?,
    /** How the longer form itself conjugates on (食べない like an adjective); null when nothing follows it. */
    val from: Conjugation?,
    val to: Conjugation,
)

private val RULES: List<Rule> = buildList {
    fun add(ending: String, base: String, name: String?, from: Conjugation?, to: Conjugation) = add(Rule(ending, base, name, from, to))
    val ichidan = Conjugation.Ichidan
    val godan = Conjugation.Godan
    val adjective = Conjugation.Adjective

    // What follows the ます-stem, the same for every verb.
    val afterStem = listOf(
        Triple("ます", "polite", null), Triple("ました", "polite past", null), Triple("ません", "polite negative", null),
        Triple("ませんでした", "polite past negative", null), Triple("ましょう", "polite \"let's\"", null), Triple("まして", "polite て-form", null),
        Triple("たい", "want to", adjective), Triple("たがる", "seems to want to", godan), Triple("すぎる", "too much", ichidan), Triple("過ぎる", "too much", ichidan),
        Triple("やすい", "easy to", adjective), Triple("にくい", "hard to", adjective), Triple("そう", "looks like", null),
        Triple("ながら", "while", null), Triple("なさい", "polite command", null), Triple("つつ", "while", null),
        Triple("", "stem", null),
    )

    /** Every form of one kind of verb, from its stems. */
    fun verb(
        base: String, to: Conjugation, negative: String, stem: String, te: String, ta: String, conditional: String, volitional: String,
        commands: List<String>, passive: List<Pair<String, String>>, causative: List<String>,
    ) {
        add(negative + "ない", base, "negative", adjective, to)
        add(negative + "ず", base, "without", null, to)
        add(negative + "ずに", base, "without", null, to)
        add(negative + "ないで", base, "negative て-form", null, to)
        add(negative + "なきゃ", base, "must", null, to)
        add(negative + "ぬ", base, "negative", null, to)
        for ((ending, name, from) in afterStem) add(stem + ending, base, name, from, to)
        add(te, base, "て-form", Conjugation.Te, to)
        add(ta, base, "past", null, to)
        add(ta + "ら", base, "if/when", null, to)
        add(ta + "り", base, "things like", null, to)
        add(conditional + "ば", base, "if", null, to)
        add(volitional, base, "\"let's\"", null, to)
        commands.forEach { add(it, base, "command", null, to) }
        passive.forEach { (ending, name) -> add(ending, base, name, ichidan, to) }
        causative.forEach { add(it, base, "causative", ichidan, to) }
    }

    verb(
        "る", ichidan, negative = "", stem = "", te = "て", ta = "た", conditional = "れ", volitional = "よう", commands = listOf("ろ", "よ"),
        passive = listOf("られる" to "potential or passive", "れる" to "potential"), causative = listOf("させる"),
    )
    // Each う-verb ending with its あ, い, え and お rows and its て-form.
    listOf(
        listOf("う", "わ", "い", "え", "お", "って"), listOf("く", "か", "き", "け", "こ", "いて"), listOf("ぐ", "が", "ぎ", "げ", "ご", "いで"),
        listOf("す", "さ", "し", "せ", "そ", "して"), listOf("つ", "た", "ち", "て", "と", "って"), listOf("ぬ", "な", "に", "ね", "の", "んで"),
        listOf("ぶ", "ば", "び", "べ", "ぼ", "んで"), listOf("む", "ま", "み", "め", "も", "んで"), listOf("る", "ら", "り", "れ", "ろ", "って"),
    ).forEach { (u, a, i, e, o, te) ->
        verb(
            u, godan, negative = a, stem = i, te = te, ta = te.dropLast(1) + if (te.endsWith("で")) "だ" else "た", conditional = e, volitional = o + "う",
            commands = listOf(e), passive = listOf(a + "れる" to "passive", e + "る" to "potential"),
            causative = listOf(a + "せる"),
        )
        // 飲まされる: made to (the short causative passive).
        if (u != "す") add(a + "される", u, "causative passive", ichidan, godan)
    }
    // 行く is the one く-verb with って; くださる, なさる, いらっしゃる, ござる have い for り.
    for (kana in listOf("行", "い", "逝")) {
        add(kana + "って", kana + "く", "て-form", Conjugation.Te, godan)
        add(kana + "った", kana + "く", "past", null, godan)
        add(kana + "ったら", kana + "く", "if/when", null, godan)
        add(kana + "ったり", kana + "く", "things like", null, godan)
    }
    for (stem in listOf("くださ", "下さ", "なさ", "いらっしゃ", "ござ", "おっしゃ")) {
        for ((ending, name, from) in afterStem) add(stem + "い" + ending, stem + "る", if (ending.isEmpty()) "command" else name, from, godan)
    }
    verb(
        "する", Conjugation.Suru, negative = "し", stem = "し", te = "して", ta = "した", conditional = "すれ", volitional = "しよう",
        commands = listOf("しろ", "せよ"), passive = listOf("される" to "passive"), causative = listOf("させる"),
    )
    add("せず", "する", "without", null, Conjugation.Suru)
    add("せずに", "する", "without", null, Conjugation.Suru)
    for ((ko, ki, ku) in listOf(Triple("こ", "き", "く"), Triple("来", "来", "来"))) {
        verb(
            ku + "る", Conjugation.Kuru, negative = ko, stem = ki, te = ki + "て", ta = ki + "た", conditional = ku + "れ", volitional = ko + "よう",
            commands = listOf(ko + "い"), passive = listOf(ko + "られる" to "potential or passive", ko + "れる" to "potential"), causative = listOf(ko + "させる"),
        )
    }

    add("くない", "い", "negative", adjective, adjective)
    add("く", "い", "adverb", null, adjective)
    add("くて", "い", "て-form", Conjugation.Te, adjective)
    add("かった", "い", "past", null, adjective)
    add("かったら", "い", "if/when", null, adjective)
    add("かったり", "い", "things like", null, adjective)
    add("ければ", "い", "if", null, adjective)
    add("きゃ", "い", "if", null, adjective)
    add("さ", "い", "-ness", null, adjective)
    add("そう", "い", "looks", null, adjective)
    add("すぎる", "い", "too", ichidan, adjective)

    // What follows a て-form. The て-form itself is then not worth a name ("ている", not "て-form, ている").
    listOf(
        Triple("いる", "ongoing (ている)", ichidan), Triple("る", "ongoing (てる)", ichidan), Triple("おる", "ongoing (ておる)", godan),
        Triple("ある", "is done (てある)", godan), Triple("おく", "in advance (ておく)", godan), Triple("しまう", "completely (てしまう)", godan),
        Triple("みる", "try (てみる)", ichidan), Triple("くる", "come to (てくる)", Conjugation.Kuru), Triple("来る", "come to (てくる)", Conjugation.Kuru),
        Triple("いく", "go on (ていく)", godan), Triple("くれる", "for me (てくれる)", ichidan), Triple("もらう", "have it done (てもらう)", godan),
        Triple("あげる", "for someone (てあげる)", ichidan), Triple("ください", "please", null), Triple("下さい", "please", null), Triple("ほしい", "want you to", adjective),
        Triple("は", null, null), Triple("も", "even if", null), Triple("から", "after", null),
    ).forEach { (ending, name, from) ->
        add("て$ending", "て", name, from, Conjugation.Te)
        add("で$ending", "で", name, from, Conjugation.Te)
    }
    add("ちゃう", "て", "completely (ちゃう)", godan, Conjugation.Te)
    add("じゃう", "で", "completely (じゃう)", godan, Conjugation.Te)
    add("とく", "て", "in advance (とく)", godan, Conjugation.Te)
    add("どく", "で", "in advance (どく)", godan, Conjugation.Te)
}

private operator fun <T> List<T>.component6(): T = this[5]

private val RULES_BY_LAST: Map<Char, List<Rule>> = RULES.filter { it.ending.isNotEmpty() }.groupBy { it.ending.last() }

/** Rules with an empty ending: the bare ます-stem of an ichidan verb (食べ). */
private val BARE_RULES = RULES.filter { it.ending.isEmpty() }

private const val MAX_STEPS = 6

/**
 * Every dictionary form [text] could be a form of, [text] itself first, then by how many endings were taken off.
 * Most do not exist: the caller keeps those the dictionary has with a fitting part of speech ([Conjugation.fits]).
 */
fun deinflect(text: String): List<Deinflection> {
    class Node(val text: String, val type: Conjugation?, val names: List<String>)

    val found = mutableListOf(Deinflection(text, null, emptyList()))
    val seen = HashSet<Pair<String, Conjugation?>>()
    var layer = listOf(Node(text, null, emptyList()))
    repeat(MAX_STEPS) {
        val next = mutableListOf<Node>()
        for (node in layer) {
            if (node.text.isEmpty()) continue
            val rules = RULES_BY_LAST[node.text.last()].orEmpty() + BARE_RULES
            for (rule in rules) {
                // After the first step only an ending that conjugates like this one can have come before it.
                if (node.type != null && rule.from != node.type) continue
                if (!node.text.endsWith(rule.ending)) continue
                val base = node.text.dropLast(rule.ending.length) + rule.base
                // A bare る or い is no word; する and くる have nothing before them.
                if (base.length < 2 || !seen.add(base to rule.to)) continue
                // The て-form under ている has no name of its own.
                val name = rule.name.takeUnless { rule.to != Conjugation.Te && node.type == Conjugation.Te }
                val names = listOfNotNull(name) + node.names
                next += Node(base, rule.to, names)
                if (rule.to != Conjugation.Te) found += Deinflection(base, rule.to, names)
            }
        }
        layer = next
        if (next.isEmpty()) return found
    }
    return found
}
