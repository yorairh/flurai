package com.flurai.app.core.forms

import com.flurai.app.core.content.Romaji
import com.flurai.app.core.content.WordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

internal fun formWord(expression: String, reading: String, codes: String, id: Int = expression.hashCode(), jlpt: Int = 5, other: String? = null) =
    FormWord.of(WordEntity(id, expression, reading, other, "meaning of $expression", jlpt, null, null, codes))!!

internal val taberu = formWord("食べる", "たべる", "v1,vt", 1)
internal val nomu = formWord("飲む", "のむ", "v5m,vt", 2)
internal val kaeru = formWord("帰る", "かえる", "v5r,vi", 3)
internal val iku = formWord("行く", "いく", "v5k-s,vi", 4)
internal val kuru = formWord("来る", "くる", "vk,vi", 5)
internal val suru = formWord("する", "する", "vs-i", 6)
internal val aru = formWord("有る", "ある", "v5r-i,vi", 7)
internal val takai = formWord("高い", "たかい", "adj-i", 8)
internal val ii = formWord("いい", "いい", "adj-ix", 9)
internal val shizuka = formWord("静か", "しずか", "adj-na", 10)
internal val benkyou = formWord("勉強", "べんきょう", "n,vs,vt", 11)
internal val hanasu = formWord("話す", "はなす", "v5s,vt", 12)

class ConjugatorTest {
    private fun written(word: FormWord, vararg forms: Form) = Conjugator.variants(word, forms.toSet()).map { it.written }
    private fun assertForm(expected: String, word: FormWord, vararg forms: Form) = assertEquals(expected, written(word, *forms).first())

    @Test
    fun ichidanVerbs() {
        assertForm("食べます", taberu, Form.Polite)
        assertForm("食べなかった", taberu, Form.Negative, Form.Past)
        assertForm("食べませんでした", taberu, Form.Polite, Form.Negative, Form.Past)
        assertForm("食べたくなかった", taberu, Form.Want, Form.Negative, Form.Past)
        assertForm("食べられる", taberu, Form.Potential)
        assertForm("食べさせられた", taberu, Form.CausativePassive, Form.Past)
        assertForm("食べていました", taberu, Form.Ongoing, Form.Polite, Form.Past)
        assertForm("食べれば", taberu, Form.Ba)
        assertForm("食べろ", taberu, Form.Command)
        assertEquals("くれ", written(formWord("くれる", "くれる", "v1-s,vt"), Form.Command).single())
    }

    @Test
    fun godanVerbsOfEveryEnding() {
        val past = mapOf(
            formWord("買う", "かう", "v5u,vt") to "買った", formWord("書く", "かく", "v5k,vt") to "書いた", formWord("泳ぐ", "およぐ", "v5g,vi") to "泳いだ",
            hanasu to "話した", formWord("待つ", "まつ", "v5t,vt") to "待った", formWord("死ぬ", "しぬ", "v5n,vi") to "死んだ",
            formWord("遊ぶ", "あそぶ", "v5b,vi") to "遊んだ", nomu to "飲んだ", kaeru to "帰った", iku to "行った",
        )
        past.forEach { (word, form) -> assertForm(form, word, Form.Past) }
        assertForm("買わない", past.keys.first(), Form.Negative)
        assertForm("飲もう", nomu, Form.Volitional)
        assertForm("飲みましょう", nomu, Form.Polite, Form.Volitional)
        assertForm("飲めなかった", nomu, Form.Potential, Form.Negative, Form.Past)
        assertEquals(listOf("飲まされる", "飲ませられる"), written(nomu, Form.CausativePassive))
        assertEquals(listOf("話させられる"), written(hanasu, Form.CausativePassive))
    }

    @Test
    fun irregularWords() {
        assertEquals(Variant("来なかった", "こなかった"), Conjugator.variants(kuru, setOf(Form.Negative, Form.Past)).first())
        assertEquals(Variant("来ました", "きました"), Conjugator.variants(kuru, setOf(Form.Polite, Form.Past)).first())
        assertEquals(Variant("来れば", "くれば"), Conjugator.variants(kuru, setOf(Form.Ba)).first())
        assertEquals("こい", Conjugator.variants(kuru, setOf(Form.Command)).first().kana)
        assertForm("しない", suru, Form.Negative)
        assertForm("できる", suru, Form.Potential)
        assertForm("勉強させられた", benkyou, Form.CausativePassive, Form.Past)
        assertForm("ない", aru, Form.Negative)
        assertForm("ありません", aru, Form.Polite, Form.Negative)
        assertTrue(written(aru, Form.Want).isEmpty())
    }

    @Test
    fun adjectives() {
        assertForm("高くなかった", takai, Form.Negative, Form.Past)
        assertEquals(listOf("高くないです", "高くありません"), written(takai, Form.Polite, Form.Negative))
        assertForm("よくない", ii, Form.Negative)
        assertForm("いいです", ii, Form.Polite)
        assertForm("静かじゃない", shizuka, Form.Negative)
        assertTrue("静かではありませんでした" in written(shizuka, Form.Polite, Form.Negative, Form.Past))
        assertForm("静かなら", shizuka, Form.Ba)
        assertTrue(written(takai, Form.Volitional).isEmpty())
    }

    @Test
    fun formsThatDoNotGoTogetherGiveNothing() {
        assertTrue(written(taberu, Form.Past, Form.Te).isEmpty())
        assertTrue(written(taberu, Form.Passive, Form.Causative).isEmpty())
        assertTrue(written(taberu, Form.Polite, Form.Te).isEmpty())
    }

    @Test
    fun stepsAddOneHelperAtATime() {
        fun steps(word: FormWord, vararg forms: Form) = Conjugator.steps(word, forms.toSet()).map { it.variant.written }
        assertEquals(listOf("食べる", "食べたい", "食べたくない", "食べたくなかった"), steps(taberu, Form.Want, Form.Negative, Form.Past))
        assertEquals(listOf("飲む", "飲みます", "飲みません", "飲みませんでした"), steps(nomu, Form.Polite, Form.Negative, Form.Past))
        assertEquals(listOf("高い", "高くない", "高くなかった", "高くなかったです"), steps(takai, Form.Polite, Form.Negative, Form.Past))
        assertEquals(listOf("帰る", "帰っている", "帰っています"), steps(kaeru, Form.Ongoing, Form.Polite))
    }

    @Test
    fun everyPossibleSetHasStepsThatEndInTheAnswer() {
        for (word in listOf(taberu, nomu, kaeru, iku, kuru, suru, aru, takai, ii, shizuka, benkyou)) {
            for (set in Conjugator.possibleSets(word)) {
                assertEquals("$word $set", Conjugator.variants(word, set).first(), Conjugator.steps(word, set).last().variant)
            }
        }
    }
}

class FormAnswersTest {
    private fun check(word: FormWord, input: String, vararg forms: Form) = checkForm(FormQuestion(word, forms.toSet()), input)

    @Test
    fun kanjiKanaAndRomajiAreAllRight() {
        listOf("読んだ", "よんだ", "yonda", "Yonda ", "よnda", "読んだ。").forEach {
            assertTrue(it, check(formWord("読む", "よむ", "v5m,vt"), it, Form.Past).right)
        }
        assertTrue(check(benkyou, "benkyoushita", Form.Past).right)
        assertTrue(check(kuru, "konakatta", Form.Negative, Form.Past).right)
        assertTrue(check(formWord("会う", "あう", "v5u,vi", other = "逢う"), "逢った", Form.Past).right)
    }

    @Test
    fun otherStandardFormsAreRightAndSaySo() {
        assertTrue(check(shizuka, "静かではない", Form.Negative).let { it.right && it.message!!.contains("静かじゃない") })
        val casual = check(taberu, "食べれる", Form.Potential)
        assertTrue(casual.right)
        assertTrue(casual.message!!.contains("textbook") && casual.message!!.contains("食べられる"))
        assertNull(check(taberu, "食べられる", Form.Potential).message)
    }

    @Test
    fun oneWrongKanaIsWrong() {
        val check = check(nomu, "のんた", Form.Past)
        assertFalse(check.right)
        assertEquals(setOf(Form.Past), check.wrongForms)
    }

    @Test
    fun anotherRealFormIsNamedAndOnlyTheMissingFormIsBlamed() {
        val check = check(taberu, "食べた", Form.Negative, Form.Past)
        assertEquals(setOf(Form.Negative), check.wrongForms)
        assertTrue(check.message!!, check.message!!.startsWith("You wrote: past.") && check.message!!.contains("missing: negative"))
        assertEquals("That's the dictionary form.", check(taberu, "taberu", Form.Past).message)
    }

    @Test
    fun theWrongVerbGroupIsExplained() {
        assertTrue(check(kaeru, "帰た", Form.Past).message!!.contains("godan"))
        assertTrue(check(taberu, "食べった", Form.Past).message!!.contains("ichidan"))
        assertTrue(check(iku, "行いた", Form.Past).message!!.contains("exception"))
    }

    @Test
    fun inASentenceTheAuthorsFormIsTheAnswer() {
        val question = FormQuestion(shizuka, setOf(Form.Polite, Form.Negative), FormSentence(1, "ここは", "静かではありません", "。", "It is not quiet here.", 5))
        assertEquals("静かではありません", question.answer.written)
        assertEquals("しずかではありません", question.answer.kana)
        assertTrue(checkForm(question, "静かじゃないです").right)
        assertEquals(listOf("polite"), question.tags)

        val naide = FormQuestion(formWord("止める", "とめる", "v1,vt"), setOf(Form.Negative, Form.Te), FormSentence(2, "「", "止めないで", "」", "Don't stop.", 5))
        assertTrue(checkForm(naide, "とめないで").right)
        assertFalse(checkForm(naide, "とめなくて").right)
        assertTrue(checkForm(naide, "とめなくて").message!!.contains("needs ないで"))
    }

    private fun inSentence(word: FormWord, answer: String, vararg forms: Form) =
        FormQuestion(word, forms.toSet(), FormSentence(1, "", answer, "。", "", 5))

    @Test
    fun theStepsLeadToTheAnswerShown() {
        fun steps(word: FormWord, answer: String, vararg forms: Form) = inSentence(word, answer, *forms).steps.map { it.variant.written }
        assertEquals(listOf("行く", "行かない", "行かないで"), steps(iku, "行かないで", Form.Negative, Form.Te))
        assertEquals(listOf("静か", "静かではない", "静かではなかった"), steps(shizuka, "静かではなかった", Form.Negative, Form.Past))
        assertEquals(listOf("飲む", "飲まない", "飲まないです"), steps(nomu, "飲まないです", Form.Polite, Form.Negative))
        assertEquals(listOf("くる", "こない", "こなかった"), steps(kuru, "こなかった", Form.Negative, Form.Past))
        assertEquals(listOf("食べる", "食べれる", "食べれない"), steps(taberu, "食べれない", Form.Potential, Form.Negative))
    }

    @Test
    fun aSentenceSaysWhenItWantsTheTeFormAndWhyItIsNotPast() {
        val question = inSentence(iku, "行かないで", Form.Negative, Form.Te)
        assertEquals(listOf("casual", "use the て-form"), question.tags)
        listOf("いかなかった", "いてくなかった").forEach { assertTrue(it, checkForm(question, it).message!!.contains("no past of its own")) }
        assertNull(checkForm(question, "いかないて").message)
    }
}

class FormGapTest {
    private fun gap(meaning: String) = FormQuestion(taberu.copy(meaning = meaning), setOf(Form.Past)).gap

    @Test
    fun theGapShowsTheFirstMeaningWithoutItsExplanation() {
        assertEquals("to turn on", gap("to turn on (e.g., a light); to attach"))
        assertEquals("to eat", gap("to eat"))
        assertEquals("(humble) to be", gap("(humble) to be, to exist"))
    }
}

class TypedRomajiTest {
    @Test
    fun syllablesTurnIntoKanaWhileTyping() {
        val shown = listOf("y" to "y", "yo" to "よ", "よn" to "よn", "よnd" to "よんd", "よんda" to "よんだ")
        shown.forEach { (typed, expected) -> assertEquals(expected, Romaji.typed(typed)) }
        assertEquals("いっt", Romaji.typed("いっt"))
        assertEquals("いtt", Romaji.typed("いtt"))
        assertEquals("いった", Romaji.typed("いtta"))
        assertEquals("たべませn", Romaji.typed("tabemasen"))
        assertEquals("たべません", Romaji.typed("tabemasen", finished = true))
        assertEquals("こんにち", Romaji.typed("konnichi"))
        assertEquals("しゃべった", Romaji.typed("shabetta"))
        assertEquals("食べた", Romaji.typed("食べta"))
    }

    @Test
    fun typingLetterByLetterEndsInTheSameKana() {
        listOf("yonde" to "よんで", "tabemasendeshita" to "たべませんでした", "ikanakatta" to "いかなかった", "benkyoushiteiru" to "べんきょうしている", "shinnakatta" to "しんなかった", "kaette" to "かえって").forEach { (romaji, kana) ->
            var text = ""
            romaji.forEach { text = Romaji.typed(text + it) }
            assertEquals(kana, Romaji.typed(text, finished = true))
        }
    }

    @Test
    fun whatIsNotRomajiStays() {
        assertEquals("読んだ", Romaji.typed("読んだ"))
        assertEquals("xq", Romaji.typed("xq"))
    }
}

class FormProgressTest {
    private fun after(vararg answers: Pair<Int, Boolean>) =
        answers.fold(null as FormProgressEntity?) { p, (word, right) -> FormRules.record(p, "u", Form.Past, word, right, 1) }

    @Test
    fun aFormIsKnownAfterEightOfTenWithFiveWords() {
        assertEquals(FormStatus.New, FormRules.status(null))
        assertEquals(FormStatus.Learning, FormRules.status(after(1 to true)))
        assertEquals(FormStatus.Known, FormRules.status(after(*(1..8).map { it to true }.toTypedArray())))
        assertEquals(FormStatus.Learning, FormRules.status(after(*(1..10).map { it % 3 to true }.toTypedArray())))
    }

    @Test
    fun aKnownFormIsLostByMissingIt() {
        val known = (1..10).map { it to true }
        assertEquals(FormStatus.Known, FormRules.status(after(*(known + (11 to false) + (12 to false)).toTypedArray())))
        assertEquals(FormStatus.Learning, FormRules.status(after(*(known + (11 to false) + (12 to false) + (13 to false)).toTypedArray())))
    }

    @Test
    fun weakFormsAreAskedMoreOften() {
        val weak = after(1 to false, 2 to false, 3 to true)
        val known = after(*(1..10).map { it to true }.toTypedArray())
        assertTrue(FormRules.weight(weak) > FormRules.weight(known))
    }
}

class FormSettingsTest {
    @Test
    fun settingsSurviveStorage() {
        val settings = FormSettings(3, setOf(WordKind.Verb), setOf(Form.Te, Form.CausativePassive), combine = false, mode = FormMode.Sentences, count = 20)
        assertEquals(settings, FormSettings.decode(settings.encode()))
        assertEquals(FormSettings(), FormSettings.decode(FormSettings().encode()))
    }

    @Test
    fun missingOrUnknownValuesTakeTheDefaults() {
        assertEquals(FormSettings(), FormSettings.decode(null))
        assertEquals(FormSettings(forms = setOf(Form.Past)), FormSettings.decode("forms=past,keigo;level=9;count=7;mode=x;kinds="))
    }
}

class FormPickerTest {
    private val words = listOf(taberu, nomu, kaeru, iku, kuru, suru, aru, takai, ii, shizuka, benkyou, hanasu)
    private val sentences = listOf(
        SentenceItem(taberu, setOf(Form.Past), FormSentence(1, "昨日", "食べた", "。", "I ate it yesterday.", 5)),
        SentenceItem(nomu, setOf(Form.Negative, Form.Past), FormSentence(2, "何も", "飲まなかった", "。", "I drank nothing.", 5)),
        SentenceItem(iku, setOf(Form.Want), FormSentence(3, "海に", "行きたい", "。", "I want to go to the sea.", 5)),
    )

    private fun pick(settings: FormSettings, count: Int = 30, seed: Int = 1, words: List<FormWord> = this.words) =
        FormPicker(FormMaterial(words, sentences), settings, emptyMap(), Random(seed)).pick(count)

    @Test
    fun onlyChosenFormsAreAskedAndStackedAtMostThreeHigh() {
        repeat(20) { seed ->
            pick(FormSettings(forms = Form.Basic), seed = seed).forEach {
                assertTrue(Form.Basic.containsAll(it.forms) && it.forms.size in 1..3)
                assertNotNull(it.answer)
            }
        }
        assertTrue(pick(FormSettings()).any { it.forms.size > 1 })
        assertTrue(pick(FormSettings(combine = false)).all { it.forms.size == 1 })
    }

    @Test
    fun theModeDecidesBetweenWordsAndSentences() {
        assertTrue(pick(FormSettings(mode = FormMode.Words)).all { it.sentence == null })
        assertTrue(pick(FormSettings()).any { it.sentence != null })
        // No sentence for these forms: the question becomes a single word.
        val command = pick(FormSettings(forms = setOf(Form.Command), mode = FormMode.Sentences), 5)
        assertEquals(5, command.size)
        assertTrue(command.all { it.sentence == null })
    }

    @Test
    fun sentencesAreNotRepeatedAndKindsAreRespected() {
        val ids = pick(FormSettings(forms = Form.entries.toSet())).mapNotNull { it.sentence?.id }
        assertEquals(ids.distinct(), ids)
        assertTrue(pick(FormSettings(kinds = setOf(WordKind.IAdjective))).all { it.word.kind == WordKind.IAdjective })
    }

    @Test
    fun recentSentencesAndWordsWait() {
        val many = (1..10).map { SentenceItem(taberu, setOf(Form.Past), FormSentence(it, "", "食べた", "。", "", 5)) }
        repeat(20) { seed ->
            val sentence = FormPicker(
                FormMaterial(words, many), FormSettings(forms = setOf(Form.Past), mode = FormMode.Sentences), emptyMap(), Random(seed),
                RecentQuestions(sentences = (1..5).toList()),
            ).pick(5)
            assertEquals((6..10).toSet(), sentence.map { it.sentence!!.id }.toSet())
            // Everything was asked already: the older half comes again.
            val all = FormPicker(
                FormMaterial(words, many), FormSettings(forms = setOf(Form.Past), mode = FormMode.Sentences), emptyMap(), Random(seed),
                RecentQuestions(sentences = (1..10).toList()),
            ).pick(5)
            assertEquals((1..5).toSet(), all.map { it.sentence!!.id }.toSet())
            val word = FormPicker(
                FormMaterial(listOf(taberu, nomu, kaeru, iku), emptyList()), FormSettings(mode = FormMode.Words), emptyMap(), Random(seed),
                RecentQuestions(words = listOf(taberu.id, nomu.id)),
            ).pick(2)
            assertEquals(setOf(kaeru.id, iku.id), word.map { it.word.id }.toSet())
        }
    }

    @Test
    fun recentQuestionsSurviveStorageAndMoveToTheEndWhenAskedAgain() {
        val sentence = FormQuestion(taberu, setOf(Form.Past), sentences[0].sentence)
        val recent = RecentQuestions(listOf(1, 9), listOf(taberu.id, 99)) + sentence
        assertEquals(RecentQuestions(listOf(9, 1), listOf(99, taberu.id)), recent)
        assertEquals(recent, RecentQuestions.decode(recent.encode()))
        assertEquals(RecentQuestions(), RecentQuestions.decode(null))
        assertEquals(RecentQuestions(), RecentQuestions.decode(RecentQuestions().encode()))
        assertEquals(RecentQuestions.KEPT, (RecentQuestions(words = (1000..1400).toList()) + sentence).words.size)
    }

    @Test
    fun noQuestionsWhenNothingFits() {
        assertTrue(pick(FormSettings(kinds = setOf(WordKind.NaAdjective), forms = setOf(Form.Passive))).isEmpty())
    }

    @Test
    fun formsNobodyUsesAreNotAsked() {
        assertFalse(askable(aru, setOf(Form.Want)))
        assertFalse(askable(formWord("降る", "ふる", "v5r,vi"), setOf(Form.Potential)))
        assertFalse(askable(kaeru, setOf(Form.Passive)))
        assertFalse(askable(formWord("分かる", "わかる", "v5r,vi"), setOf(Form.Ongoing)))
        assertTrue(askable(kaeru, setOf(Form.Want, Form.Negative, Form.Past)))
        assertTrue(askable(takai, setOf(Form.Negative, Form.Past)))
    }
}
