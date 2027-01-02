package com.flurai.app.core.forms

import com.flurai.app.core.activity.StudyClock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FormRoundTest {
    private class FakeBackend(val questions: List<FormQuestion>) : FormBackend {
        val recorded = mutableListOf<Pair<Int, Map<Form, Boolean>>>()
        override suspend fun questions(uid: String) = questions
        override suspend fun record(uid: String, wordId: Int, results: Map<Form, Boolean>) { recorded += wordId to results }
        val asked = mutableListOf<FormQuestion>()
        override suspend fun asked(uid: String, question: FormQuestion) { asked += question }
    }

    private var now = Instant.ofEpochSecond(1_000_000)
    private var reviews = 0
    private fun round(backend: FormBackend) = FormRound("u", backend, StudyClock({ "u" }, { now }) { _, _, _, r -> reviews += r })

    private val past = FormQuestion(taberu, setOf(Form.Past))
    private val negativePast = FormQuestion(nomu, setOf(Form.Negative, Form.Past))
    private val sentence = FormQuestion(iku, setOf(Form.Want), FormSentence(3, "海に", "行きたい", "。", "I want to go to the sea.", 5))

    @Test
    fun rightAnswersCountForEveryFormInThem() = runTest {
        val backend = FakeBackend(listOf(negativePast))
        val round = round(backend)
        round.start()
        round.answer("nomanakatta")
        assertTrue(round.state.value.answer!!.check.right)
        assertEquals(listOf(2 to mapOf(Form.Negative to true, Form.Past to true)), backend.recorded)
        round.next()
        assertEquals(1, round.state.value.right)
        assertEquals(1, reviews)
    }

    @Test
    fun aMissCountsOnlyAgainstTheFormThatWasWrong() = runTest {
        val backend = FakeBackend(listOf(negativePast))
        val round = round(backend)
        round.start()
        round.answer("飲んだ")
        assertEquals(listOf(2 to mapOf(Form.Negative to false)), backend.recorded)
    }

    @Test
    fun missedQuestionsComeBackOnceWithoutAScore() = runTest {
        val backend = FakeBackend(listOf(past, negativePast))
        val round = round(backend)
        round.start()
        round.answer("食べる"); round.next()
        round.answer("飲まなかった"); round.next()
        val retry = round.state.value
        assertTrue(retry.retry)
        assertEquals(past, retry.question)
        assertEquals(1 to 1, retry.number to retry.total)
        round.answer("また違う"); round.next()
        assertEquals(1, round.state.value.right)
        assertEquals(2, round.state.value.result!!.size)
        assertEquals(2, backend.recorded.size)
        assertEquals(listOf(past, negativePast), backend.asked)
    }

    @Test
    fun aHintKeepsTheAnswerRightButProvesNothing() = runTest {
        val backend = FakeBackend(listOf(sentence))
        val round = round(backend)
        round.start()
        round.hint()
        round.answer("いきたい")
        assertTrue(round.state.value.answer!!.let { it.check.right && it.hinted })
        assertTrue(backend.recorded.isEmpty())
        assertEquals(listOf(sentence), backend.asked)
        round.next()
        assertEquals(1, round.state.value.right)
    }

    @Test
    fun blankAndSecondAnswersAreIgnoredAndAnEmptyRoundSaysSo() = runTest {
        val backend = FakeBackend(listOf(past))
        val round = round(backend)
        round.start()
        round.answer("  ")
        assertNull(round.state.value.answer)
        round.answer("食べた")
        round.answer("食べる")
        assertEquals("食べた", round.state.value.answer!!.typed)
        assertNotNull(round.state.value.question)

        val empty = round(FakeBackend(emptyList()))
        empty.start()
        assertTrue(empty.state.value.empty)
    }
}
