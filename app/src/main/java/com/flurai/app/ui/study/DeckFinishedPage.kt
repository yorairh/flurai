package com.flurai.app.ui.study

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flurai.app.ui.theme.japanese
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * "You finished <deck>!": a celebration once a deck of the daily plan has no new words left. The deck's words
 * float around the page (tap one to see its meaning), sakura petals fall, and the page recommends adding more
 * decks, since a finished deck gives no new words by itself. With animations turned off on the phone, it is still.
 */
@Composable
fun DeckFinishedPage(deck: FinishedDeck, onChooseDecks: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(colors.surface, colors.primaryContainer.copy(alpha = 0.55f), colors.surface))),
        ) {
            key(deck.source) {
                FloatingWords(deck.words, still)
                if (!still) Petals()
                Celebration(deck, still, onChooseDecks, onLater)
            }
        }
    }
}

/** Where and how one word drifts: all fixed from its index, so the layout stays put across recompositions. */
private class Drift(index: Int) {
    private val random = Random(index * 7919 + 17)
    val x = random.nextFloat()
    val y = random.nextFloat()
    val swayX = 0.03f + random.nextFloat() * 0.05f
    val swayY = 0.02f + random.nextFloat() * 0.04f
    val speed = 0.6f + random.nextFloat() * 0.9f
    val phase = random.nextFloat()
    val drift = (if (random.nextBoolean()) 1 else -1) * (0.015f + random.nextFloat() * 0.03f)
    val tilt = -10f + random.nextFloat() * 20f
    val size = 15 + random.nextInt(16)
    val alpha = 0.35f + random.nextFloat() * 0.4f
    val tone = random.nextInt(3)
}

@Composable
private fun FloatingWords(words: List<FloatingWord>, still: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tones = listOf(colors.primary, colors.secondary, colors.tertiary)
    val drifts = remember(words.size) { List(words.size) { Drift(it) } }
    // One clock for every word: a slow loop of one minute; each word turns it into its own path.
    val time = if (still) null else rememberInfiniteTransition(label = "float").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart),
        label = "float-time",
    )
    // Words fade in one after another.
    val appear = remember { Animatable(if (still) words.size.toFloat() else 0f) }
    LaunchedEffect(Unit) { if (!still) appear.animateTo(words.size.toFloat(), tween(words.size * 90 + 400, easing = LinearEasing)) }
    var tapped by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(tapped) { if (tapped != null) { delay(2_200); tapped = null } }
    val pops = remember(words.size) { List(words.size) { Animatable(1f) } }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        words.forEachIndexed { i, word ->
            val d = drifts[i]
            val color = tones[d.tone]
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .graphicsLayer {
                        val t = time?.value ?: 0f
                        val angle = 2 * PI.toFloat() * (t * d.speed * 6 + d.phase)
                        // A slow sideways drift that wraps around the screen, with a gentle figure-eight sway on top.
                        val fx = wrap(d.x + d.drift * t * 6 + d.swayX * sin(angle))
                        val fy = (0.06f + d.y * 0.86f) + d.swayY * cos(angle * 0.7f)
                        translationX = fx * width - with(density) { 40.dp.toPx() }
                        translationY = fy * height - with(density) { 16.dp.toPx() }
                        rotationZ = d.tilt + 4f * sin(angle * 0.5f)
                        val pop = pops[i].value
                        scaleX = pop
                        scaleY = pop
                        alpha = (appear.value - i).coerceIn(0f, 1f) * (if (tapped == i) 1f else d.alpha)
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        tapped = i
                        scope.launch {
                            pops[i].snapTo(1f)
                            pops[i].animateTo(1.45f, tween(140))
                            pops[i].animateTo(1.15f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
                        }
                    },
            ) {
                Text(
                    word.text,
                    style = MaterialTheme.typography.titleLarge.japanese().copy(fontSize = d.size.sp, fontWeight = FontWeight.SemiBold),
                    color = color,
                )
                AnimatedVisibility(visible = tapped == i) {
                    Surface(shape = RoundedCornerShape(8.dp), color = colors.inverseSurface) {
                        Text(
                            word.meaning,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inverseOnSurface,
                            maxLines = 2,
                            modifier = Modifier.widthIn(max = 160.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun wrap(x: Float): Float = ((x % 1f) + 1f) % 1f

/** Sakura petals falling once across the page as it opens. */
@Composable
private fun Petals() {
    val colors = MaterialTheme.colorScheme
    val petalColors = listOf(colors.secondary.copy(alpha = 0.55f), colors.secondaryContainer, colors.tertiary.copy(alpha = 0.45f), Color(0xFFF6B8C8))
    val petals = remember {
        val random = Random(2026)
        List(32) {
            floatArrayOf(random.nextFloat(), random.nextFloat() * 0.6f, 0.6f + random.nextFloat() * 0.8f, random.nextFloat(), random.nextFloat() * 360f, random.nextInt(4).toFloat())
        }
    }
    val fall = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fall.animateTo(1f, tween(5_500, easing = LinearEasing)) }
    Canvas(Modifier.fillMaxSize()) {
        val t = fall.value
        if (t >= 1f) return@Canvas
        petals.forEach { (x, delayShare, speed, sway, spin, tone) ->
            val local = ((t - delayShare * 0.4f) / 0.6f * speed).coerceIn(0f, 1.2f)
            if (local <= 0f) return@forEach
            val px = (x + 0.06f * sin(local * 9f + sway * 6f)) * size.width
            val py = -40f + local * (size.height + 80f)
            val petal = Size(18.dp.toPx(), 11.dp.toPx())
            rotate(spin + local * 540f, pivot = Offset(px, py)) {
                drawOval(petalColors[tone.toInt()], topLeft = Offset(px - petal.width / 2, py - petal.height / 2), size = petal)
            }
        }
    }
}

private operator fun FloatArray.component6() = this[5]

@Composable
private fun Celebration(deck: FinishedDeck, still: Boolean, onChooseDecks: () -> Unit, onLater: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val pop = remember { Animatable(if (still) 1f else 0.4f) }
    val fade = remember { Animatable(if (still) 1f else 0f) }
    val counted = remember { Animatable(if (still) deck.total.toFloat() else 0f) }
    var showButtons by remember { mutableStateOf(still) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        launch { fade.animateTo(1f, tween(500)) }
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        counted.animateTo(deck.total.toFloat(), tween((deck.total * 4).coerceIn(600, 1_600), easing = FastOutSlowInEasing))
        showButtons = true
    }

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                    alpha = fade.value
                },
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh.copy(alpha = 0.94f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        ) {
            Column(
                Modifier.padding(24.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("おめでとう！", style = MaterialTheme.typography.titleMedium.japanese(), color = colors.secondary)
                Text(
                    "You finished ${deck.name}!",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "${counted.value.toInt()}",
                    style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    modifier = Modifier.offset(y = 2.dp),
                )
                Text(
                    "words, every one now in your flashcards",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                AnimatedVisibility(
                    visible = showButtons,
                    enter = fadeIn(tween(400)) + slideInVertically(tween(450, easing = FastOutSlowInEasing)) { it / 2 },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (deck.inPlan) "This deck has no new words left, so it won't add any by itself. Add another deck to keep new words coming each day."
                            else "Every word in this deck is now in your flashcards. Pick decks to learn from every day to keep new words coming.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = onChooseDecks, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Choose more decks") }
                        TextButton(onClick = onLater) { Text("Later") }
                    }
                }
            }
        }
    }
}
