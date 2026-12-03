package com.flurai.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flurai.app.core.course.Role
import com.flurai.app.core.course.Segment
import com.flurai.app.core.course.Sentence
import com.flurai.app.core.course.ZERO_MARK
import com.flurai.app.core.course.engineCaption
import com.flurai.app.ui.theme.CourseColors
import com.flurai.app.ui.theme.japanese
import com.flurai.app.ui.theme.rememberCourseColors

/*
 * The course's train, drawn after the original lessons' pictures: the A-car and the B-engine dark, with a big A
 * and B over them; white cars and white engines light; the zero car (∅) dashed and see-through; a flag (は, も)
 * on a pole over its car; the logical particle as a red badge on the car. One drawing for the lesson, the train
 * builder and the feedback after an answer.
 */

/**
 * A sentence's train with what it says under it: the kind of engine, the word-by-word gloss and the English.
 * [onSpeak] adds a play button by the English line, as on an example sentence (`slow` on a long press).
 */
@Composable
fun SentenceTrain(sentence: Sentence, modifier: Modifier = Modifier, panel: Boolean = true, onSpeak: ((slow: Boolean) -> Unit)? = null) {
    val colors = rememberCourseColors()
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(if (panel) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Train(sentence.segments)
            Spacer(Modifier.height(2.dp))
            engineCaption(sentence.engine)?.let {
                Text(it, style = MaterialTheme.typography.labelLarge.japanese(), color = colors.letter)
            }
            if (sentence.gloss != null) {
                FuriganaText(sentence.gloss, sentence.glossRuby, MaterialTheme.typography.bodyLarge.japanese().copy(fontStyle = FontStyle.Italic))
            } else if (sentence.jp != null) {
                FuriganaText(sentence.jp, null, MaterialTheme.typography.titleMedium.japanese())
            }
            // every train on a page has its own play button, by its English line (under the train, so it never
            // covers a car)
            if (sentence.en != null || onSpeak != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(sentence.en.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    if (onSpeak != null) {
                        Spacer(Modifier.width(8.dp))
                        SentenceSpeakButton(onSpeak = onSpeak)
                    }
                }
            }
            sentence.caption?.let {
                FuriganaText(it, sentence.captionRuby, MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (panel) {
        Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.panel) { content() }
    } else {
        Box(modifier) { content() }
    }
}

/**
 * The cars of a train on their track. [onCarClick] makes each car tappable (the train builder takes a car off the
 * track). A train a little wider than the space is drawn a little smaller ([MIN_TRAIN_SCALE] at the least); a longer
 * one goes on over a second track under the first, so the engine is never hidden.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Train(segments: List<Segment>, modifier: Modifier = Modifier, onCarClick: ((Int) -> Unit)? = null) {
    val colors = rememberCourseColors()
    // the A and B letters only over a real train: one with a B-engine
    val letters = segments.any { it.role == Role.B }
    val flags = segments.any { it.role == Role.FLAG }
    val engines = segments.any { it.isEngine }
    val cars: @Composable () -> Unit = {
        segments.forEachIndexed { index, segment ->
            // a car with the coupling before it is one piece, each on its own bit of track, so a line can break
            // between any two cars
            Row(
                Modifier
                    .drawBehind {
                        val y = size.height - 3.dp.toPx()
                        drawLine(colors.track, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                    }
                    .height(IntrinsicSize.Max),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (index > 0) Coupling(colors)
                val click = onCarClick?.let { { it(index) } }
                Car(segment, colors, letters, flags, engines, click)
            }
        }
    }
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        val line = subcompose("line") { Row(verticalAlignment = Alignment.Bottom) { cars() } }.first().measure(Constraints())
        val width = constraints.maxWidth
        val scale = width.toFloat() / line.width
        when {
            line.width <= width -> layout(width, line.height) { line.place(0, 0) }
            scale >= MIN_TRAIN_SCALE -> layout(width, (line.height * scale).roundToInt()) {
                line.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
            else -> {
                val flow = subcompose("flow") {
                    FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) { cars() }
                }.first().measure(constraints.copy(minHeight = 0))
                layout(width, flow.height) { flow.place(0, 0) }
            }
        }
    }
}

/** How much smaller a train may be drawn to keep it on one line. */
private const val MIN_TRAIN_SCALE = 0.8f

/** A fade and an arrow at the right edge while there is more to scroll to, so nothing is cut off silently. */
@Composable
fun ScrollFade(scroll: ScrollState, modifier: Modifier = Modifier, background: Color = rememberCourseColors().panel) {
    if (!scroll.canScrollForward) return
    Box(
        modifier.fillMaxHeight().width(40.dp).background(Brush.horizontalGradient(listOf(background.copy(alpha = 0f), background))),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Scroll for more", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Coupling(colors: CourseColors) {
    Box(Modifier.padding(bottom = 22.dp).width(8.dp).height(4.dp).background(colors.chimney))
}

private val CarHeight = 52.dp
private val WheelSize = 10.dp

/** The text on a car and its badges: a little under titleMedium, so a train wraps less often. */
@Composable
private fun carText() = MaterialTheme.typography.titleMedium.japanese().copy(fontSize = 15.sp, lineHeight = 20.sp)

@Composable
private fun Car(segment: Segment, colors: CourseColors, letters: Boolean, flags: Boolean, engines: Boolean, onClick: (() -> Unit)?) {
    val role = segment.role
    val engine = segment.isEngine
    val core = role == Role.A || role == Role.B
    val ghost = role == Role.ZERO || segment.unseen
    val (fill, content) = when {
        ghost -> Color.Transparent to colors.ghost
        core -> colors.coreCar to colors.onCoreCar
        role == Role.PLAIN || role == Role.PARTICLE -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface
        else -> colors.whiteCar to colors.onWhiteCar
    }
    val border = when {
        ghost -> null // drawn dashed below
        core -> BorderStroke(1.5.dp, colors.coreBorder)
        role == Role.PLAIN || role == Role.PARTICLE -> null
        else -> BorderStroke(1.5.dp, colors.whiteBorder)
    }
    val shape = if (engine) RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomEnd = 8.dp, bottomStart = 8.dp) else RoundedCornerShape(8.dp)
    val description = describe(segment)
    Column(
        Modifier
            .fillMaxHeight()
            .semantics { contentDescription = description }
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        // the A and B over the core cars; the room is kept over every car so the cars line up
        if (letters) {
            Text(
                when (role) {
                    Role.A -> "A"
                    // the invisible carriage with が is the A-car, just not said
                    Role.ZERO -> if (segment.particle == "が") "A" else " "
                    Role.B -> "B"
                    else -> " "
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                color = colors.letter,
            )
        }
        // only the flag car is taller: the cars stand on the track (bottom-aligned), so the other cars' letters still
        // line up, and a second line of a long train gets no empty room for a flag
        if (flags && role == Role.FLAG) FlagPole(segment.particle, colors)
        // the chimney's room is kept over every car of a train with an engine, so the A and B line up
        if (engine) Chimney(colors) else if (engines) Spacer(Modifier.height(10.dp))
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = shape,
                color = fill,
                contentColor = content,
                border = border,
                modifier = Modifier
                    .heightIn(min = CarHeight)
                    .widthIn(min = if (engine) 50.dp else 42.dp)
                    .then(if (ghost) Modifier.dashedBorder(colors.ghost, 8.dp) else Modifier),
            ) {
                Row(
                    Modifier.padding(start = 8.dp, end = if (engine) 14.dp else 5.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val text = when {
                        role == Role.ZERO -> ZERO_MARK
                        else -> segment.text
                    }
                    // a reading may be wider than its kanji: keep it clear of the particle badge
                    val readingRoom = if (segment.ruby != null && segment.particle != null && role != Role.FLAG) 6.dp else 0.dp
                    Column(Modifier.padding(horizontal = readingRoom), horizontalAlignment = Alignment.CenterHorizontally) {
                        FuriganaText(text, segment.ruby, carText(), color = content, centered = true)
                        // who a zero stands for is said in the lines under the train, so the car stays its own size
                        segment.label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = content) }
                    }
                    // a flag's particle is on its flag, not on the car
                    if (segment.particle != null && role != Role.FLAG) ParticleBadge(segment.particle, colors, faded = ghost && role != Role.ZERO)
                }
            }
            if (engine) {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(7.dp).clip(CircleShape).background(colors.lamp))
            }
        }
        Wheels(if (engine) 3 else 2, colors, ghost)
    }
}

/** What a car is, read out by a screen reader. */
private fun describe(segment: Segment): String {
    val said = segment.text + segment.particle.orEmpty()
    return when (segment.role) {
        Role.A -> "A-car, main carriage: $said"
        Role.B -> "B-engine: ${segment.text}"
        Role.ZERO -> "zero carriage${segment.stands?.let { ", standing for $it" } ?: ""}"
        Role.FLAG -> "${segment.particle} flag on ${segment.text}"
        Role.WHITE_ENGINE, Role.LINKED -> "white engine: ${segment.text}"
        else -> "car: $said"
    }
}

@Composable
private fun ParticleBadge(particle: String, colors: CourseColors, faded: Boolean) {
    Surface(shape = RoundedCornerShape(8.dp), color = if (faded) colors.particle.copy(alpha = 0.6f) else colors.particle, contentColor = colors.onParticle) {
        Text(
            particle,
            style = carText().copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** A flag on a pole over its car (は or も), or an empty space of the same height over the other cars. */
@Composable
private fun FlagPole(particle: String?, colors: CourseColors) {
    Box(Modifier.height(38.dp).widthIn(min = 48.dp)) {
        if (particle == null) return@Box
        Box(Modifier.align(Alignment.BottomStart).padding(start = 14.dp).width(3.dp).fillMaxHeight().background(colors.pole))
        Surface(
            Modifier.padding(start = 17.dp, top = 0.dp),
            shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 2.dp),
            color = colors.flag,
            contentColor = colors.onFlag,
        ) {
            Text(particle, style = carText().copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp))
        }
    }
}

@Composable
private fun Chimney(colors: CourseColors) {
    Box(Modifier.width(48.dp).height(10.dp)) {
        Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp).width(10.dp).height(10.dp).background(colors.chimney, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)))
    }
}

@Composable
private fun Wheels(count: Int, colors: CourseColors, ghost: Boolean) {
    Row(Modifier.offset(y = (-4).dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) {
            Box(Modifier.size(WheelSize).clip(CircleShape).background(if (ghost) colors.ghost.copy(alpha = 0.5f) else colors.wheel))
        }
    }
}

private fun Modifier.dashedBorder(color: Color, radius: Dp): Modifier = drawBehind {
    val stroke = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())))
    drawRoundRect(color, size = Size(size.width, size.height), cornerRadius = CornerRadius(radius.toPx()), style = stroke)
}
