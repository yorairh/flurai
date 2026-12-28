package com.flurai.app.ui.forms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flurai.app.core.content.Romaji
import com.flurai.app.core.forms.Conjugator
import com.flurai.app.core.forms.Form
import com.flurai.app.core.forms.FormAnswer
import com.flurai.app.core.forms.FormQuestion
import com.flurai.app.core.forms.FormRoundState
import com.flurai.app.core.forms.Variant
import com.flurai.app.core.forms.describe
import com.flurai.app.core.quiz.firstGloss
import com.flurai.app.core.reading.isKanji
import com.flurai.app.core.reading.rubyParts
import com.flurai.app.ui.components.BackTopAppBar
import com.flurai.app.ui.components.FuriganaText
import com.flurai.app.ui.components.LoadingBox
import com.flurai.app.ui.components.LocalFurigana
import com.flurai.app.ui.components.MissingVoiceBanner
import com.flurai.app.ui.components.SentenceSpeakButton
import com.flurai.app.ui.components.StudyClockEffects
import com.flurai.app.ui.components.StudyProgressBar
import com.flurai.app.ui.theme.japanese
import com.flurai.app.ui.theme.rememberCourseColors
import kotlinx.coroutines.flow.drop

/** One round of Word forms: question, typed answer, feedback, and the result. */
@Composable
fun FormRoundScreen(onBack: () -> Unit, onOpenGuide: (Form) -> Unit, viewModel: FormRoundViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasCard by viewModel.hasCard.collectAsStateWithLifecycle()
    StudyClockEffects(onResume = viewModel.clock::resume, onPause = viewModel.clock::pause)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackTopAppBar(
            title = {
                Text(
                    when {
                        state.question == null -> "Word forms"
                        state.retry -> "Once more: ${state.number} of ${state.total}"
                        else -> "${state.number} of ${state.total}"
                    },
                )
            },
            onBack = onBack,
        )
        MissingVoiceBanner(viewModel.speaker)
        val question = state.question
        val result = state.result
        when {
            state.loading -> LoadingBox()
            state.empty -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("No questions fit these settings.", style = MaterialTheme.typography.titleMedium)
                Text("Choose more forms, more kinds of words or a harder level.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onBack) { Text("Back") }
            }
            result != null -> ResultPage(state, result, onAgain = viewModel::again, onDone = onBack)
            question != null -> {
                StudyProgressBar({ (state.number - 1 + if (state.answer != null) 1 else 0) / state.total.toFloat() }, Modifier.fillMaxWidth())
                // Every question has a state of its own: an empty field, scrolled to the top.
                key(state.retry, state.number) { QuestionPage(state, question, hasCard, viewModel, onOpenGuide) }
            }
        }
    }
}

@Composable
private fun QuestionPage(state: FormRoundState, question: FormQuestion, hasCard: Boolean?, viewModel: FormRoundViewModel, onOpenGuide: (Form) -> Unit) {
    val input = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val answer = state.answer
    fun check() {
        if (input.text.isBlank()) return
        keyboard?.hide()
        viewModel.answer(input.text.toString())
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (question.sentence == null) WordPrompt(question) else SentencePrompt(question, state.hinted, answer != null, viewModel::hint)
        if (answer == null) {
            OutlinedTextField(
                state = input,
                inputTransformation = TypeInKana,
                label = { Text("Your answer") },
                placeholder = { Text("Kana, kanji or romaji") },
                textStyle = MaterialTheme.typography.titleLarge.japanese(),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                onKeyboardAction = { check() },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Button(onClick = ::check, enabled = input.text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Check") }
            LaunchedEffect(Unit) { focus.requestFocus() }
            // Typing counts as studying.
            LaunchedEffect(Unit) { snapshotFlow { input.text.toString() }.drop(1).collect { viewModel.typed() } }
        } else {
            Feedback(answer, onOpenGuide)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SentenceSpeakButton(onSpeak = { slow -> viewModel.speak(question, slow) })
                if (hasCard == false) TextButton(onClick = { viewModel.addToFlashcards(question.word.id) }) { Text("Add to flashcards") }
            }
            Button(onClick = viewModel::next, modifier = Modifier.fillMaxWidth()) { Text("Next") }
        }
    }
}

/**
 * Turns finished romaji before the cursor into kana as part of the edit itself. Replacing the text after the edit
 * instead (onValueChange) loses letters when somebody types fast.
 */
private object TypeInKana : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!selection.collapsed) return
        val cursor = selection.start
        val typed = asCharSequence().substring(0, cursor)
        val kana = Romaji.typed(typed)
        if (kana == typed) return
        replace(0, cursor, kana)
        selection = TextRange(kana.length)
    }
}

@Composable
private fun WordPrompt(question: FormQuestion) {
    val word = question.word
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormText(Variant(word.written, word.kana), MaterialTheme.typography.displaySmall.japanese())
        if (!LocalFurigana.current && word.kana != word.written) {
            Text(word.kana, style = MaterialTheme.typography.titleMedium.japanese(), color = MaterialTheme.colorScheme.secondary)
        }
        Text(word.meaning, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Tags(listOf(describe(question.forms).replaceFirstChar { it.uppercase() }))
    }
}

@Composable
private fun SentencePrompt(question: FormQuestion, hinted: Boolean, answered: Boolean, onHint: () -> Unit) {
    val sentence = question.sentence ?: return
    val gap = if (answered) null else "[${firstGloss(question.word.meaning)}]"
    val shown = if (answered) "**${markup(question.answer)}**" else " **$gap** "
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FuriganaText(
            plain(sentence.before) + (if (answered) "**${sentence.answer}**" else shown) + plain(sentence.after),
            sentence.before + shown + sentence.after,
            MaterialTheme.typography.headlineSmall.japanese(),
        )
        Text(sentence.english, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!answered) {
            Tags(question.tags)
            if (hinted) {
                Text("${describe(question.forms).replaceFirstChar { it.uppercase() }} of ${question.word.written}（${question.word.kana}）", style = MaterialTheme.typography.titleSmall.japanese())
            } else {
                TextButton(onClick = onHint) { Text("Show the form") }
            }
        }
    }
}

/** Furigana markup of a form: {読|よ}んだ. */
private fun markup(variant: Variant): String =
    if (variant.written.none(::isKanji)) variant.written
    else rubyParts(variant.written, variant.kana).joinToString("") { if (it.ruby == null) it.text else "{${it.text}|${it.ruby}}" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { tag ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(tag, style = MaterialTheme.typography.titleSmall.japanese(), color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Feedback(answer: FormAnswer, onOpenGuide: (Form) -> Unit) {
    val colors = rememberCourseColors()
    val question = answer.question
    val right = answer.check.right
    Surface(color = if (right) colors.right else colors.wrong, contentColor = if (right) colors.onRight else colors.onWrong, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (right) "Right" else "Not quite", style = MaterialTheme.typography.titleMedium)
            if (!right) Text("You wrote ${answer.typed}", style = MaterialTheme.typography.bodyMedium.japanese())
            answer.check.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium.japanese()) }
        }
    }
    FormText(question.answer, MaterialTheme.typography.headlineMedium.japanese())
    if (right) return
    val steps = remember(question) { Conjugator.steps(question.word, question.forms) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Step by step", style = MaterialTheme.typography.labelLarge)
            steps.forEach { step ->
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                    FormText(step.variant, MaterialTheme.typography.titleMedium.japanese(), Modifier.weight(1f))
                    Text(step.form?.label ?: "Dictionary form", style = MaterialTheme.typography.bodySmall.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Form.entries.filter { it in answer.check.wrongForms }.forEach { form ->
            OutlinedButton(onClick = { onOpenGuide(form) }) { Text("How it's made: ${form.label}", style = MaterialTheme.typography.labelLarge.japanese()) }
        }
    }
}

@Composable
private fun ResultPage(state: FormRoundState, result: List<FormAnswer>, onAgain: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("結果", style = MaterialTheme.typography.titleMedium.japanese(), color = MaterialTheme.colorScheme.secondary)
        Text("${state.right} / ${result.size}", style = MaterialTheme.typography.displayLarge)
        val hints = result.count { it.hinted }
        if (hints > 0) {
            Text(
                if (hints == 1) "You used the hint once." else "You used the hint $hints times.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        Button(onClick = onAgain, modifier = Modifier.fillMaxWidth()) { Text("Another round") }
        OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        val missed = result.filter { !it.check.right }
        if (missed.isNotEmpty()) Text("Missed", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        missed.forEach { miss ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${miss.question.word.written} · ${describe(miss.question.forms)}", style = MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FormText(miss.question.answer, MaterialTheme.typography.titleMedium.japanese())
                    Text("You wrote ${miss.typed}", style = MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
