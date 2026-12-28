package com.flurai.app.core.forms

/*
 * Which forms of which words are worth asking for. Every verb has a potential on paper, but nobody says 降れる or
 * あられる. Sentences are not checked here: a real one was said by somebody.
 */

/** Verbs that describe a state rather than an act: no ongoing form to practice. */
private val STATES = setOf("ある", "いる", "要る", "できる", "出来る", "違う", "異なる", "足りる", "足る", "優れる", "分かる", "見える", "聞こえる")

/** Verbs with an object that still are not something one decides to do. */
private val NOT_WILLED = setOf("くれる", "失う", "無くす", "亡くす", "含む", "示す", "占める", "帯びる", "催す", "要する", "知る", "うなされる", "授かる", "被る")

/** Verbs without an object that one does on purpose, so they have "want to", "let's", "can" and "make do". */
private val WILLED = (
    "渡る 休む 働く 走る 入る 乗る 登る 寝る 並ぶ 飛ぶ 出る 出かける 立つ 座る 住む 答える 来る 帰る 降りる 泳ぐ 起きる 行く 歩く 遊ぶ 会う " +
        "集まる 上がる 眠る 別れる 戻る 勝つ 動く 移る 向かう 下りる 騒ぐ 笑う 引っ越す 泊まる 進む 通う 踊る 泣く 頑張る 逃げる 寄る 通る 怒る 生きる " +
        "離れる 上る 黙る 立ち上がる 戦う 叫ぶ 逆らう 暮らす 隠れる 争う 従う 去る 潜る 飛び込む 近寄る 立ち止まる しゃがむ 腰掛ける 囁く うなずく 暴れる " +
        "取り組む 歩む 立ち寄る 立ち去る 励む 抜け出す 逃げ出す 引き返す 付合う 微笑む " +
        "旅行 仕事 散歩 結婚 買い物 水泳 卒業 返事 会話 反対 アルバイト 注意 転校 挑戦 冒険 反抗 努力 登山 独立 読書 投票 デート 抵抗 通勤 通学 駐車 " +
        "ダンス 滞在 留学 離婚 婚約 行動 協力 休憩 休息 キャンプ 帰宅 活動 外出 お辞儀 演説 引退 握手 スケート 就職 参加 留守番 昼寝 仲直り 体操 乗車 " +
        "出張 出勤 じゃんけん 起床 着替え トレーニング 貢献"
    ).split(" ").toSet()

private val FormWord.dictionary: String get() = if (kind == WordKind.SuruNoun) written.removeSuffix("する") else written
private val FormWord.codes: List<String> get() = partsOfSpeech.split(",").map { it.trim() }
private val FormWord.takesObject: Boolean get() = "vt" in codes || type == WordClass.Suru && kind == WordKind.Verb
private val FormWord.willed: Boolean get() = (takesObject && dictionary !in NOT_WILLED) || dictionary in WILLED

/** Whether a する noun is really used as a verb, going by the word itself (a mined sentence is proof as well). */
internal val FormWord.surelyAVerb: Boolean get() = kind != WordKind.SuruNoun || "vt" in codes || dictionary in WILLED

fun askable(word: FormWord, forms: Set<Form>): Boolean {
    if (forms.isEmpty() || forms.size > Form.MAX_STACKED) return false
    val voice = forms.firstOrNull { it in listOf(Form.Potential, Form.Passive, Form.Causative, Form.CausativePassive) }
    if (word.isVerb) {
        val needsWill = setOf(Form.Want, Form.Volitional, Form.Command, Form.Potential, Form.Causative, Form.CausativePassive)
        if (forms.any { it in needsWill } && (!word.willed || word.written in STATES)) return false
        if (Form.Passive in forms && (!word.takesObject || word.written == "くれる" || word.written in STATES)) return false
        if (Form.Ongoing in forms && word.written in STATES) return false
    }
    if (voice != null) {
        if (Form.Want in forms || Form.Command in forms) return false
        if (Form.Volitional in forms && voice != Form.Causative) return false
    }
    if (Form.Ongoing in forms && (Form.Volitional in forms || Form.Command in forms)) return false
    return Conjugator.variants(word, forms).isNotEmpty()
}
