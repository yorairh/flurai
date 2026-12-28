package com.flurai.app.core.forms

import com.flurai.app.core.content.WordEntity

/** How one group of words makes a form, with words to show it on. */
data class GuideRule(val group: String, val how: String, val examples: List<FormWord>)

/**
 * The "How it's made" page of a form, in the course's way of seeing it: a helper joins a stem. [lessons] are course lessons
 * (course_lesson ids) and [points] reference points (grammar_point ids) about the form.
 */
data class FormGuide(val form: Form, val idea: String, val rules: List<GuideRule>, val note: String?, val lessons: List<Int>, val points: List<Int>)

private fun sample(written: String, kana: String, codes: String) =
    FormWord.of(WordEntity(0, written, kana, null, "", 5, null, null, codes))!!

private val taberu = sample("食べる", "たべる", "v1,vt")
private val miru = sample("見る", "みる", "v1,vt")
private val kau = sample("買う", "かう", "v5u,vt")
private val kaku = sample("書く", "かく", "v5k,vt")
private val oyogu = sample("泳ぐ", "およぐ", "v5g,vi")
private val hanasu = sample("話す", "はなす", "v5s,vt")
private val matsu = sample("待つ", "まつ", "v5t,vt")
private val shinu = sample("死ぬ", "しぬ", "v5n,vi")
private val asobu = sample("遊ぶ", "あそぶ", "v5b,vi")
private val nomu = sample("飲む", "のむ", "v5m,vt")
private val toru = sample("取る", "とる", "v5r,vt")
private val iku = sample("行く", "いく", "v5k-s,vi")
private val suru = sample("する", "する", "vs-i")
private val kuru = sample("来る", "くる", "vk,vi")
private val aru = sample("ある", "ある", "v5r-i,vi")
private val takai = sample("高い", "たかい", "adj-i")
private val ii = sample("いい", "いい", "adj-ix")
private val shizuka = sample("静か", "しずか", "adj-na")

private const val ICHIDAN = "Ichidan verbs"
private const val GODAN = "Godan verbs"
private const val IRREGULAR = "する and 来る"
private const val I_ADJ = "い-adjectives"
private const val NA_ADJ = "な-adjectives"

fun formGuide(form: Form): FormGuide = when (form) {
    Form.Polite -> FormGuide(
        form,
        "The helper verb ます joins the い-stem of a verb. It adds no meaning of its own, only politeness. Adjectives take です instead.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add ます.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the い-row and add ます: く becomes き, む becomes み.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes します, 来る (くる) becomes 来ます (きます).", listOf(suru, kuru)),
            GuideRule(I_ADJ, "Add です. The adjective itself still carries the past and the negative: 高かったです, 高くないです.", listOf(takai)),
            GuideRule(NA_ADJ, "Add です in place of だ.", listOf(shizuka)),
        ),
        "ます has forms of its own: ました (past), ません (negative), ませんでした (negative past), ましょう (let's).",
        lessons = listOf(170), points = listOf(549),
    )
    Form.Negative -> FormGuide(
        form,
        "The helper adjective ない joins the あ-stem. The result is an い-adjective, so it changes like one: 食べない, 食べなかった, 食べなくて.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add ない.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the あ-row and add ない: く becomes か, む becomes ま. A verb in う takes わ, not あ.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes しない, 来る becomes 来ない (こない).", listOf(suru, kuru)),
            GuideRule("ある", "The negative of ある is simply ない.", listOf(aru)),
            GuideRule(I_ADJ, "Change い to く and add ない. いい goes back to its older form よい.", listOf(takai, ii)),
            GuideRule(NA_ADJ, "Add じゃない, or ではない in writing.", listOf(shizuka)),
        ),
        "With the て-form there are two: なくて (\"not …, and so\") and ないで (\"without …ing\", \"don't …\").",
        lessons = listOf(70, 380), points = listOf(521, 523),
    )
    Form.Past -> FormGuide(
        form,
        "The helper た says that something is done. It joins a verb exactly the way て does, so if you know the て-form you know the past.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add た.", listOf(taberu, miru)),
            GuideRule("Godan verbs in う, つ, る", "The ending becomes った.", listOf(kau, matsu, toru)),
            GuideRule("Godan verbs in む, ぶ, ぬ", "The ending becomes んだ.", listOf(nomu, asobu, shinu)),
            GuideRule("Godan verbs in く, ぐ", "く becomes いた, ぐ becomes いだ. 行く is the one exception: 行った.", listOf(kaku, oyogu, iku)),
            GuideRule("Godan verbs in す", "す becomes した.", listOf(hanasu)),
            GuideRule(IRREGULAR, "する becomes した, 来る becomes 来た (きた).", listOf(suru, kuru)),
            GuideRule(I_ADJ, "Change い to かった. いい becomes よかった.", listOf(takai, ii)),
            GuideRule(NA_ADJ, "Add だった.", listOf(shizuka)),
        ),
        null, lessons = listOf(50, 70), points = listOf(551, 513),
    )
    Form.Te -> FormGuide(
        form,
        "て joins a word to what comes next: another action, a request with ください, or a helper such as いる.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add て.", listOf(taberu, miru)),
            GuideRule("Godan verbs in う, つ, る", "The ending becomes って.", listOf(kau, matsu, toru)),
            GuideRule("Godan verbs in む, ぶ, ぬ", "The ending becomes んで.", listOf(nomu, asobu, shinu)),
            GuideRule("Godan verbs in く, ぐ", "く becomes いて, ぐ becomes いで. 行く is the one exception: 行って.", listOf(kaku, oyogu, iku)),
            GuideRule("Godan verbs in す", "す becomes して.", listOf(hanasu)),
            GuideRule(IRREGULAR, "する becomes して, 来る becomes 来て (きて).", listOf(suru, kuru)),
            GuideRule(I_ADJ, "Change い to くて. いい becomes よくて.", listOf(takai, ii)),
            GuideRule(NA_ADJ, "Add で, the て-form of だ.", listOf(shizuka)),
        ),
        null, lessons = listOf(50), points = listOf(578, 534),
    )
    Form.Want -> FormGuide(
        form,
        "The helper adjective たい joins the い-stem, the same stem ます uses. The result is an い-adjective: 食べたい, 食べたくない, 食べたかった.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add たい.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the い-row and add たい.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes したい, 来る becomes 来たい (きたい).", listOf(suru, kuru)),
        ),
        "たい is about your own wish, or a question about the listener's.",
        lessons = listOf(90), points = listOf(514, 575),
    )
    Form.Potential -> FormGuide(
        form,
        "\"Can do\" is a helper verb on the え-stem. The result is a new ichidan verb, so everything after it is easy: 飲める, 飲めない, 飲めた.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add られる. In casual speech many people say れる (食べれる).", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the え-row and add る: く becomes け, む becomes め.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes できる, 来る becomes 来られる (こられる).", listOf(suru, kuru)),
        ),
        "What you can do is usually marked with が: 漢字が読める.",
        lessons = listOf(100), points = listOf(432),
    )
    Form.Volitional -> FormGuide(
        form,
        "The helper う joins the お-stem. It sets your will on something: \"let's\", \"shall we\", \"I'll\".",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add よう.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the お-row and add う, which makes it long: く becomes こう.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes しよう, 来る becomes 来よう (こよう).", listOf(suru, kuru)),
        ),
        "The polite form is ましょう: 飲みましょう.",
        lessons = listOf(170), points = listOf(433),
    )
    Form.Tara -> FormGuide(
        form,
        "Make the past and add ら. It says \"if\" or \"when\": once the first thing is done, the second follows.",
        listOf(
            GuideRule("Every verb", "The past form + ら.", listOf(taberu, nomu, kaku, suru, kuru)),
            GuideRule(I_ADJ, "かった + ら.", listOf(takai, ii)),
            GuideRule(NA_ADJ, "だった + ら.", listOf(shizuka)),
        ),
        null, lessons = listOf(320), points = listOf(417),
    )
    Form.Ba -> FormGuide(
        form,
        "The helper ば joins the え-stem and makes a condition: \"if this holds, then…\".",
        listOf(
            GuideRule("Every verb", "Move the last kana to the え-row and add ば. Ichidan verbs do the same: る becomes れば.", listOf(taberu, nomu, kaku, suru, kuru)),
            GuideRule(I_ADJ, "Change い to ければ. いい becomes よければ. ない works the same way: なければ.", listOf(takai, ii)),
            GuideRule(NA_ADJ, "Add なら, or ならば in writing.", listOf(shizuka)),
        ),
        null, lessons = listOf(310), points = listOf(418),
    )
    Form.Ongoing -> FormGuide(
        form,
        "The て-form + いる (\"be\"): to be in the state of doing something, or of having done it. いる is an ichidan verb and takes the endings.",
        listOf(GuideRule("Every verb", "The て-form + いる.", listOf(taberu, nomu, kaku, suru, kuru))),
        "In speech the い often drops: 食べてる. That is accepted here too.",
        lessons = listOf(210), points = listOf(515),
    )
    Form.Passive -> FormGuide(
        form,
        "The helper verb れる / られる joins the あ-stem and means \"receive\" the action: 書かれる is \"get written\". The result is an ichidan verb.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add られる. It looks the same as \"can do\"; the sentence tells which.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the あ-row and add れる. A verb in う takes わ.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes される, 来る becomes 来られる (こられる).", listOf(suru, kuru)),
        ),
        "Whoever does it is marked with に: 先生に呼ばれた.",
        lessons = listOf(130), points = listOf(415),
    )
    Form.Causative -> FormGuide(
        form,
        "The helper verb せる / させる joins the あ-stem and means to make or let somebody do it. The result is an ichidan verb.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add させる.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the あ-row and add せる. A verb in う takes わ.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes させる, 来る becomes 来させる (こさせる).", listOf(suru, kuru)),
        ),
        null, lessons = listOf(190), points = listOf(431),
    )
    Form.CausativePassive -> FormGuide(
        form,
        "Two helpers in a row: させる (make do) and then られる (receive). Together: to be made to do something.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add させられる.", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the あ-row and add される, short for せられる. Verbs in す keep the long one.", listOf(kaku, nomu, hanasu)),
            GuideRule(IRREGULAR, "する becomes させられる, 来る becomes 来させられる (こさせられる).", listOf(suru, kuru)),
        ),
        null, lessons = listOf(190), points = listOf(717),
    )
    Form.Command -> FormGuide(
        form,
        "A blunt order. You will hear it in stories, sports and signs more often than you will say it.",
        listOf(
            GuideRule(ICHIDAN, "Take off る and add ろ (よ in writing).", listOf(taberu, miru)),
            GuideRule(GODAN, "Move the last kana to the え-row, and that is all.", listOf(kaku, nomu, kau)),
            GuideRule(IRREGULAR, "する becomes しろ, 来る becomes 来い (こい).", listOf(suru, kuru)),
        ),
        null, lessons = listOf(830), points = listOf(461),
    )
}

/** The rows of the forms table on a word's page; only those people use with this word. */
fun formTable(word: FormWord): List<Pair<Set<Form>, Variant>> {
    val sets = listOf(
        setOf(Form.Negative), setOf(Form.Past), setOf(Form.Negative, Form.Past), setOf(Form.Te), setOf(Form.Polite),
        setOf(Form.Polite, Form.Negative), setOf(Form.Polite, Form.Past), setOf(Form.Polite, Form.Negative, Form.Past),
    ) + Form.entries.filter { it.group != FormGroup.Basic }.map { setOf(it) }
    return sets.filter { askable(word, it) }.map { it to Conjugator.variants(word, it).first() }
}
