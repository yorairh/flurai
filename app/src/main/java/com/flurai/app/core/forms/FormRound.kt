package com.flurai.app.core.forms

import com.flurai.app.core.activity.StudyClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An answered question, for the feedback and the result page. */
data class FormAnswer(val question: FormQuestion, val typed: String, val check: FormCheck, val hinted: Boolean)

data class FormRoundState(
    val loading: Boolean = true,
    /** Nothing to ask with these settings. */
    val empty: Boolean = false,
    val question: FormQuestion? = null,
    val number: Int = 0,
    val total: Int = 0,
    /** The learner asked for the form of a sentence. */
    val hinted: Boolean = false,
    val answer: FormAnswer? = null,
    /** A missed question asked once more, without a score. */
    val retry: Boolean = false,
    /** Every first answer, once the round is over. */
    val result: List<FormAnswer>? = null,
) {
    val right: Int get() = result.orEmpty().count { it.check.right }
}

/** What a round needs from the app; a fake in the tests. */
interface FormBackend {
    suspend fun questions(uid: String): List<FormQuestion>
    suspend fun record(uid: String, wordId: Int, results: Map<Form, Boolean>)

    /** [question] was asked and answered: it waits a while before it comes again. */
    suspend fun asked(uid: String, question: FormQuestion)
}

/**
 * One round of the Word forms exercise. Each first answer is saved as it is given, so leaving early loses nothing.
 * Missed questions come back once at the end, unscored.
 */
class FormRound(private val uid: String, private val backend: FormBackend, private val clock: StudyClock) {
    private val _state = MutableStateFlow(FormRoundState())
    val state: StateFlow<FormRoundState> = _state.asStateFlow()

    private var queue = emptyList<FormQuestion>()
    private val answers = mutableListOf<FormAnswer>()
    private var index = 0
    private var scored = 0

    suspend fun start() {
        queue = backend.questions(uid)
        scored = queue.size
        if (queue.isEmpty()) {
            _state.value = FormRoundState(loading = false, empty = true)
            return
        }
        clock.start()
        show()
    }

    fun hint() {
        clock.tap()
        if (_state.value.answer == null) _state.value = _state.value.copy(hinted = true)
    }

    suspend fun answer(text: String) {
        val now = _state.value
        val question = now.question ?: return
        if (now.answer != null || text.isBlank()) return
        val check = checkForm(question, text)
        val answer = FormAnswer(question, text.trim(), check, now.hinted)
        _state.value = now.copy(answer = answer)
        clock.tap(reviews = if (now.retry) 0 else 1)
        if (now.retry) return
        answers += answer
        backend.asked(uid, question)
        val results = when {
            // The hint gave the form away: right, but no proof that the form is known.
            check.right -> if (now.hinted) emptyMap() else question.forms.associateWith { true }
            else -> check.wrongForms.associateWith { false }
        }
        if (results.isNotEmpty()) backend.record(uid, question.word.id, results)
    }

    fun next() {
        if (_state.value.answer == null) return
        clock.tap()
        index++
        if (index == scored) queue = queue + answers.filter { !it.check.right }.map { it.question }
        if (index < queue.size) show() else {
            clock.finish()
            _state.value = _state.value.copy(question = null, answer = null, result = answers.toList())
        }
    }

    fun pause() = clock.pause()
    fun resume() = clock.resume()

    private fun show() {
        val retry = index >= scored
        _state.value = FormRoundState(
            loading = false, question = queue[index], retry = retry,
            number = if (retry) index - scored + 1 else index + 1, total = if (retry) queue.size - scored else scored,
        )
    }
}
