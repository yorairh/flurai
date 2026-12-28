package com.flurai.app.core.forms

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.flurai.app.core.content.FormSentenceEntity
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.reading.parseRuby
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mined sentences and the word list as shipped: the app's engine must agree with the pipeline about every one of them. */
class FormSentencesTest {
    private val words = mutableListOf<WordEntity>()
    private val sentences = mutableListOf<FormSentenceEntity>()

    init {
        BundledSQLiteDriver().open("src/main/assets/content.db", SQLITE_OPEN_READONLY).use { db ->
            db.prepare("SELECT id, expression, reading, other_forms, meanings, jlpt, parts_of_speech FROM word").use { r ->
                fun text(i: Int) = if (r.isNull(i)) null else r.getText(i)
                while (r.step()) words += WordEntity(r.getInt(0), r.getText(1), r.getText(2), text(3), r.getText(4), r.getInt(5), null, null, text(6))
            }
            db.prepare("SELECT id, word_id, jlpt, forms, `before`, answer, `after`, english FROM form_sentence").use { r ->
                while (r.step()) sentences += FormSentenceEntity(r.getInt(0), r.getInt(1), r.getInt(2), r.getText(3), r.getText(4), r.getText(5), r.getText(6), r.getText(7))
            }
        }
    }

    private val material = formMaterial(words, sentences, jlpt = 1)

    @Test
    fun everySentenceIsUsable() {
        assertTrue("${sentences.size} sentences", sentences.size > 3_000)
        assertEquals(sentences.size, material.sentences.size)
    }

    @Test
    fun theEngineAcceptsWhatEveryAuthorWrote() {
        val wrong = material.sentences.filterNot { item ->
            val question = FormQuestion(item.word, item.forms, item.sentence)
            checkForm(question, item.sentence.answer).right && question.answer.written == item.sentence.answer
        }
        assertEquals(emptyList<String>(), wrong.take(20).map { "${it.word.written} ${it.forms}: ${it.sentence.answer}" })
    }

    @Test
    fun theStepsOfEverySentenceEndInItsAnswer() {
        val questions = material.sentences.map { FormQuestion(it.word, it.forms, it.sentence) }
        val wrong = questions.filter { q -> q.steps.last().variant.written != q.sentence!!.answer || q.steps.size < 2 }
        assertEquals(emptyList<String>(), wrong.take(20).map { q -> q.steps.joinToString(" → ") { it.variant.written } })
    }

    @Test
    fun theAnswerIsNotShownAroundTheGap() {
        val shown = sentences.filter { s -> (parseRuby(s.before) + parseRuby(s.after)).joinToString("") { it.text }.contains(s.answer) }
        assertEquals(emptyList<String>(), shown.map { it.before + it.answer })
    }

    @Test
    fun everyLevelHasEnoughForEveryFormAlone() {
        for (jlpt in 1..5) {
            val level = formMaterial(words, sentences, jlpt)
            for (form in Form.entries) {
                val askable = level.words.count { askable(it, setOf(form)) }
                assertTrue("N$jlpt $form: $askable words", askable >= 20)
            }
        }
    }

    @Test
    fun everyWordCanBePutInItsForms() {
        for (word in material.words) for (set in Conjugator.possibleSets(word)) {
            Conjugator.variants(word, set).forEach { assertTrue("${word.written} $set", it.written.isNotBlank() && it.kana.isNotBlank()) }
        }
    }
}
