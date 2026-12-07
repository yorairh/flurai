package com.flurai.app.ui.tests

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.flurai.app.core.course.PieceKind
import com.flurai.app.core.course.Sentence
import com.flurai.app.core.course.TrainPiece
import com.flurai.app.core.course.builtCars
import com.flurai.app.core.course.gapPieces
import com.flurai.app.core.quiz.Question
import com.flurai.app.core.quiz.QuestionKind
import com.flurai.app.core.quiz.QuizRunState
import com.flurai.app.ui.components.FuriganaText
import com.flurai.app.ui.components.LocalFurigana
import com.flurai.app.ui.components.SentenceSpeakButton
import com.flurai.app.ui.components.SentenceTrain
import com.flurai.app.ui.components.StudyProgressBar
import com.flurai.app.ui.components.Train
import com.flurai.app.ui.grammar.spokenText
import com.flurai.app.ui.theme.CourseColors
import com.flurai.app.ui.theme.japanese
import com.flurai.app.ui.theme.rememberCourseColors

/*
 * A question of the grammar course, then its feedback: a colored banner (right or not quite, and why the option
 * picked is wrong), the answer drawn as a train, and the reason. One main button stays in the same place at the
 * bottom: Check (train builder, order), then Continue.
 */

@Composable
fun CourseQuestionView(
    state: QuizRunState,
    question: Question,
    onChoose: (Int) -> Unit,
    onArrange: (List<Int>) -> Unit,
    onBuild: (List<Int>) -> Unit,
    onNext: () -> Unit,
    onSpeak: (String, Boolean) -> Unit,
) {
    val answered = state.selected != null
    // the last question of the first pass is not the end when missed ones come back
    val last = state.total != null && state.number >= state.total && (state.retry || state.retriesAhead == 0)
    // what is on the track or in the answer row before Check
    var placed by remember(question) { mutableStateOf(listOf<Int>()) }
    val needsCheck = question.kind == QuestionKind.CourseTrain || question.kind == QuestionKind.CourseOrder
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Progress(state)
            Spacer(Modifier.height(20.dp))
            if (answered) {
                Feedback(state, question, onSpeak)
            } else {
                Text(typeLabel(question).uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(4.dp))
                question.instruction?.let { QText(it, question, MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.height(12.dp))
                when (question.kind) {
                    QuestionKind.CourseTrain -> TrainBuilder(question, placed) { placed = it }
                    QuestionKind.CourseGap -> GapQuestion(question, onChoose)
                    QuestionKind.CourseUnmask -> UnmaskQuestion(question, onChoose)
                    QuestionKind.CourseTap -> TapSentence(question, null, onChoose)
                    QuestionKind.CourseOrder -> OrderTiles(question, false, placed) { placed = it }
                    else -> ChoiceQuestion(question, onChoose)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (answered || needsCheck) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                when {
                    answered -> Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(if (last) "See result" else "Continue") }
                    question.kind == QuestionKind.CourseTrain ->
                        Button(onClick = { onBuild(placed) }, enabled = placed.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Check") }
                    else -> Button(
                        onClick = { onArrange(placed) },
                        enabled = placed.size == question.tiles.orEmpty().size,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Check") }
                }
            }
        }
    }
}

@Composable
private fun Progress(state: QuizRunState) {
    val total = state.total ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        // an answered question counts as done
        val done = state.number - if (state.selected == null) 1f else 0f
        StudyProgressBar(progress = { done / total }, modifier = Modifier.weight(1f))
        Text(
            if (state.retry) "Second try · ${state.number}/$total" else "${state.number}/$total",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
    if (state.retry && state.selected == null) {
        Text(
            "You missed this one earlier. It does not count toward your score.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private fun typeLabel(question: Question): String = when (question.kind) {
    QuestionKind.CourseTrain -> "Train builder"
    QuestionKind.CourseGap -> "Fill the gap"
    QuestionKind.CourseUnmask -> "Who is ∅?"
    QuestionKind.CourseTap -> "Tap the word"
    QuestionKind.CourseOrder -> "Put it in order"
    else -> "Choose"
}

// -- the questions ---------------------------------------------------------------------------------

@Composable
private fun Prompt(text: String, question: Question) {
    QText(text, question, MaterialTheme.typography.headlineSmall.japanese(), Modifier.fillMaxWidth())
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = rememberCourseColors().panel) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

/** Build the train: tap a word, then its particle (or its flag); the engine goes last. Tap a car to take it off. */
@Composable
private fun TrainBuilder(question: Question, placed: List<Int>, onPlaced: (List<Int>) -> Unit) {
    val pieces = question.pieces.orEmpty()
    val byId = pieces.associateBy { it.id }
    val onTrack = placed.mapNotNull { byId[it] }
    val cars = builtCars(onTrack)
    Prompt(question.prompt, question)
    Spacer(Modifier.height(16.dp))
    Panel {
        // the track keeps its height, so the pieces under it never jump while building
        Box(Modifier.heightIn(min = 132.dp), contentAlignment = Alignment.CenterStart) {
        if (cars.isEmpty()) {
            Text(
                "Tap a word, then its particle. Finish with the engine.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 72.dp).padding(vertical = 20.dp),
            )
        } else {
            Train(cars.map { it.segment }, onCarClick = { index -> onPlaced(placed - cars[index].pieceIds.toSet()) })
        }
        }
    }
    val waitingForParticle = onTrack.lastOrNull()?.kind == PieceKind.Word && !onTrack.last().zero
    // always one line, so nothing under it moves
    Text(
        when {
            cars.isEmpty() -> " "
            waitingForParticle -> "Now give that word its particle, or its flag."
            else -> "Tap a car to take it off the track."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(4.dp))
    // a piece on the track leaves an empty slot, so the others stay where they are
    val pick = { piece: TrainPiece -> if (piece.id !in placed) onPlaced(placed + piece.id) }
    PieceGroup("Words", pieces.filter { it.kind == PieceKind.Word }, placed, question, onPick = pick)
    PieceGroup("Particles", pieces.filter { it.kind == PieceKind.Particle }, placed, question, particle = true, onPick = pick)
    PieceGroup("Flags", pieces.filter { it.kind == PieceKind.Flag }, placed, question, particle = true, onPick = pick)
    PieceGroup("Engines", pieces.filter { it.kind == PieceKind.Engine }, placed, question, engine = true, onPick = pick)
}

@Composable
private fun PieceGroup(
    title: String,
    pieces: List<TrainPiece>,
    placed: List<Int>,
    question: Question,
    particle: Boolean = false,
    engine: Boolean = false,
    onPick: (TrainPiece) -> Unit,
) {
    if (pieces.isEmpty()) return
    val colors = rememberCourseColors()
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        pieces.forEach { piece ->
            val used = piece.id in placed
            val (fill, content, border) = when {
                particle -> Triple(colors.particle, colors.onParticle, null)
                engine -> Triple(colors.coreCar, colors.onCoreCar, BorderStroke(1.5.dp, colors.coreBorder))
                else -> Triple(colors.whiteCar, colors.onWhiteCar, BorderStroke(1.5.dp, colors.whiteBorder))
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = fill,
                contentColor = content,
                border = border,
                modifier = Modifier.heightIn(min = 56.dp).widthIn(min = 56.dp).alpha(if (used) 0f else 1f).clickable(enabled = !used) { onPick(piece) },
            ) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    FuriganaText(
                        piece.text, piece.ruby,
                        MaterialTheme.typography.headlineSmall.japanese().let { if (particle) it.copy(fontWeight = FontWeight.Bold) else it },
                        color = content,
                    )
                }
            }
        }
    }
}

/** The sentence with a box where the blank is; the options under it. */
@Composable
private fun GapQuestion(question: Question, onChoose: (Int) -> Unit) {
    val sentence = question.sentence
    val blank = question.blank
    question.translation?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Spacer(Modifier.height(12.dp))
    Panel {
        if (sentence == null || blank == null) {
            Prompt(question.prompt, question)
        } else {
            GapSentence(sentence, question)
        }
    }
    Spacer(Modifier.height(20.dp))
    Text("Choose one", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
    OptionTiles(question, onChoose)
}

@Composable
private fun GapSentence(sentence: Sentence, question: Question, filled: String? = null) {
    val show = LocalFurigana.current && question.furigana
    val style = MaterialTheme.typography.headlineSmall.japanese()
    FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.Bottom) {
        gapPieces(sentence, question.blank!!).forEach { piece ->
            if (piece.isBlank) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Transparent,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.padding(horizontal = 4.dp).widthIn(min = 52.dp).heightIn(min = 48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(filled ?: "", style = style.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.secondary)
                    }
                }
            } else {
                // the gap box sits right next to it: a reading must not reach over the box
                FuriganaText(piece.text, piece.ruby, style, show = show, contained = true)
            }
        }
    }
}

/** The train with its zero car: who does ∅ stand for? */
@Composable
private fun UnmaskQuestion(question: Question, onChoose: (Int) -> Unit) {
    val sentence = question.sentence
    if (sentence != null) {
        // the zero car shows no answer yet
        Panel { Train(sentence.segments.map { if (it.stands != null) it.copy(stands = "?") else it }) }
    } else {
        Prompt(question.prompt, question)
    }
    Spacer(Modifier.height(20.dp))
    Text("∅ stands for…", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        question.options.forEachIndexed { index, option ->
            OutlinedButton(onClick = { onChoose(index) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                QText(option, question, MaterialTheme.typography.titleMedium.japanese(), centered = true)
            }
        }
    }
}

@Composable
private fun ChoiceQuestion(question: Question, onChoose: (Int) -> Unit) {
    if (question.kind == QuestionKind.StoryChoice) return StoryChoiceQuestion(question, onChoose)
    if (question.prompt.isNotBlank()) {
        Panel { Prompt(question.prompt, question) }
        Spacer(Modifier.height(20.dp))
    }
    question.hint?.let {
        QText(it, question, MaterialTheme.typography.titleMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
    }
    val short = question.options.all { it.length <= 4 }
    if (short) {
        OptionTiles(question, onChoose)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            question.options.forEachIndexed { index, option ->
                OutlinedButton(onClick = { onChoose(index) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    QText(option, question, MaterialTheme.typography.titleMedium.japanese(), centered = true)
                }
            }
        }
    }
}

/** A story question: the Japanese prompt and options, each with its English under it. */
@Composable
private fun StoryChoiceQuestion(question: Question, onChoose: (Int) -> Unit) {
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Prompt(question.prompt, question)
            question.translation?.let { English(it, MaterialTheme.typography.titleMedium) }
        }
    }
    Spacer(Modifier.height(20.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        question.options.forEachIndexed { index, option ->
            OutlinedButton(onClick = { onChoose(index) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 6.dp)) {
                    QText(option, question, MaterialTheme.typography.titleMedium.japanese(), centered = true)
                    question.optionsEn.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { English(it, MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun English(text: String, style: TextStyle) {
    Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

/** Short options (a particle, an ending) as big tiles side by side. */
@Composable
private fun OptionTiles(question: Question, onChoose: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        question.options.forEachIndexed { index, option ->
            OutlinedButton(
                onClick = { onChoose(index) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 64.dp).widthIn(min = 72.dp),
            ) {
                QText(option, question, MaterialTheme.typography.headlineSmall.japanese())
            }
        }
    }
}

// -- the feedback ----------------------------------------------------------------------------------

@Composable
private fun Feedback(state: QuizRunState, question: Question, onSpeak: (String, Boolean) -> Unit) {
    val colors = rememberCourseColors()
    val right = state.right == true
    val chosen = when (question.kind) {
        QuestionKind.CourseTrain, QuestionKind.CourseOrder -> null
        else -> state.selected?.let { question.options.getOrNull(it) }
    }
    val reason = when {
        right -> null
        question.kind == QuestionKind.CourseTrain -> state.trainMessage
        else -> chosen?.let { question.why[it] }
    }
    Banner(right, reason, question, colors)
    Spacer(Modifier.height(20.dp))
    val sentence = question.sentence
    Row(verticalAlignment = Alignment.CenterVertically) {
        // "The train" only over a drawn train
        SectionLabel(if (right && sentence != null) "The train" else "The answer", Modifier.weight(1f))
        spoken(question)?.let { text -> SentenceSpeakButton(onSpeak = { slow -> onSpeak(text, slow) }) }
    }
    if (sentence != null) {
        // an unmask question's answer is who ∅ stands for: show it on the zero car
        val shown = if (question.kind == QuestionKind.CourseUnmask) {
            // the car keeps its own short label (it, the drink); the option's full wording would stretch the car
            sentence.copy(segments = sentence.segments.map { if (it.role == "zero" && it.stands == null) it.copy(stands = question.correctOption) else it })
        } else {
            sentence
        }
        SentenceTrain(shown.copy(en = shown.en ?: question.translation))
    } else {
        AnswerPanel(state, question, right, chosen)
    }
    question.note?.let { note ->
        Spacer(Modifier.height(20.dp))
        SectionLabel("Why")
        QText(note, question, MaterialTheme.typography.bodyLarge.japanese(), Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Banner(right: Boolean, reason: String?, question: Question, colors: CourseColors) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (right) colors.right else colors.wrong,
        contentColor = if (right) colors.onRight else colors.onWrong,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (right) Icons.Filled.Check else Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(30.dp))
                Text(if (right) "Correct" else "Not quite", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            }
            reason?.let { QText(it, question, MaterialTheme.typography.bodyLarge.japanese(), color = if (right) colors.onRight else colors.onWrong) }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(bottom = 8.dp))
}

/** The answer of a question with no train: the right answer (in the gap when there is one), what was chosen, the English. */
@Composable
private fun AnswerPanel(state: QuizRunState, question: Question, right: Boolean, chosen: String?) {
    val colors = rememberCourseColors()
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val filled = filledGap(question)
            when {
                filled != null -> FuriganaText(filled.first, filled.second, MaterialTheme.typography.headlineSmall.japanese(), show = LocalFurigana.current && question.furigana)
                question.kind == QuestionKind.CourseOrder -> {
                    QText(question.correctText.orEmpty(), question, MaterialTheme.typography.headlineSmall.japanese())
                    if (right && state.arranged != question.correctText) {
                        Text("Your order is right too; this is the usual one.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                question.kind == QuestionKind.CourseTap -> {
                    QText(question.prompt, question, MaterialTheme.typography.titleLarge.japanese())
                    Row(verticalAlignment = Alignment.Bottom) { Text("The word: ", style = MaterialTheme.typography.titleMedium); QText(question.correctOption, question, MaterialTheme.typography.titleMedium.japanese()) }
                }
                else -> {
                    // the question itself, so the answer makes sense on its own ("Which two parts…?")
                    question.instruction?.let { QText(it, question, MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (question.prompt.isNotBlank()) QText(question.prompt, question, MaterialTheme.typography.titleLarge.japanese())
                    if (question.kind == QuestionKind.StoryChoice) question.translation?.let { English(it, MaterialTheme.typography.bodyMedium) }
                    QText(question.correctOption, question, MaterialTheme.typography.headlineSmall.japanese().copy(fontWeight = FontWeight.Bold))
                    if (question.kind == QuestionKind.StoryChoice) question.optionsEn.getOrNull(question.answer)?.let { English(it, MaterialTheme.typography.bodyLarge) }
                }
            }
            if (!right) {
                val mine = chosen ?: state.arranged
                mine?.let {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("You chose: ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        QText(it, question, MaterialTheme.typography.bodyMedium.japanese().copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (question.kind != QuestionKind.StoryChoice) question.translation?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** The sentence of a "fill the gap" choice question with the gap filled: plain text with **bold** around the answer, and its markup. */
internal fun filledGap(question: Question): Pair<String, String?>? {
    if (question.kind != QuestionKind.CourseChoice || '＿' !in question.prompt) return null
    val answer = question.options.getOrNull(question.answer) ?: return null
    val gap = Regex("＿+")
    val plain = question.prompt.replace(gap, Regex.escapeReplacement("**$answer**"))
    val markup = question.ruby[question.prompt]?.replace(gap, Regex.escapeReplacement("**${question.ruby[answer] ?: answer}**"))
    return plain to markup
}

/** The whole Japanese sentence of an answered course question (for the audio), or null when there is none. */
private fun spoken(question: Question): String? {
    val text = when (question.kind) {
        QuestionKind.CourseTrain, QuestionKind.CourseGap, QuestionKind.CourseUnmask -> question.sentence?.spoken
        QuestionKind.CourseOrder -> question.correctText
        QuestionKind.CourseTap -> question.prompt
        QuestionKind.CourseChoice -> filledGap(question)?.first?.replace("**", "")
        else -> null
    } ?: return null
    return spokenText(text).takeIf { s -> s.any { it.code >= 0x3040 } }
}

// -- tap and order (kept from the older course questions) --------------------------------------------

/** Tap the one word of a sentence that answers the question. */
@Composable
internal fun TapSentence(question: Question, selected: Int?, onChoose: (Int) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        question.options.forEachIndexed { index, word ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.clickable(enabled = selected == null) { onChoose(index) },
            ) {
                QText(word, question, MaterialTheme.typography.headlineSmall.japanese(), Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
    }
}

/**
 * Build the sentence from its pieces: tap a piece to place it, tap a placed piece to take it back. A placed piece
 * leaves an empty slot in the bank, so the others stay put.
 */
@Composable
internal fun OrderTiles(question: Question, answered: Boolean, placed: List<Int>, onPlaced: (List<Int>) -> Unit) {
    val tiles = question.tiles.orEmpty()
    question.prompt.takeIf { it.isNotBlank() }?.let {
        Prompt(it, question)
        Spacer(Modifier.height(16.dp))
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = rememberCourseColors().panel,
            modifier = Modifier.fillMaxWidth(),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(12.dp),
            ) {
                placed.forEach { i -> Tile(tiles[i], question) { if (!answered) onPlaced(placed - i) } }
            }
        }
        if (!answered) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            tiles.indices.forEach { i ->
                val used = i in placed
                Tile(tiles[i], question, enabled = !used, modifier = Modifier.alpha(if (used) 0f else 1f)) { onPlaced(placed + i) }
            }
        }
    }
}

@Composable
private fun Tile(text: String, question: Question, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 60.dp)) {
        QText(text, question, MaterialTheme.typography.titleMedium.japanese())
    }
}

