package com.flurai.app.ui.grammar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flurai.app.core.content.CourseLessonEntity
import com.flurai.app.core.course.CourseBlock
import com.flurai.app.core.course.CoursePage
import com.flurai.app.core.course.CourseStatus
import com.flurai.app.core.course.SELF_TEST_SIZES
import com.flurai.app.core.course.SUMMARY_BLOCK
import com.flurai.app.core.course.isNote
import com.flurai.app.core.course.tableLayout
import com.flurai.app.ui.components.BackTopAppBar
import com.flurai.app.ui.components.ExampleSentence
import com.flurai.app.ui.components.FuriganaText
import com.flurai.app.ui.components.MissingVoiceBanner
import com.flurai.app.ui.components.ScrollFade
import com.flurai.app.ui.components.SentenceSpeakButton
import com.flurai.app.ui.components.SentenceTrain
import com.flurai.app.ui.components.StudyClockEffects
import com.flurai.app.ui.theme.japanese
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val CREDIT = "Written for FluRai after Cure Dolly's Organic Japanese video course."

// -- the Course tab --------------------------------------------------------------------------------

/** The recommended course: progress, the next lesson, Test yourself, Check my mistakes and every entry in order. */
@Composable
fun CourseTab(
    onOpenLesson: (Int) -> Unit,
    onSelfTest: (count: Int) -> Unit,
    onCheckup: (lastLessonId: Int) -> Unit,
    onMistakes: () -> Unit,
    viewModel: CourseListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Nothing until the lessons are loaded (a list that starts with only its footer opens scrolled to the bottom).
    if (!state.loaded) return
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "header") { CourseProgressHeader(state) }
        item(key = "next") { NextLessonHero(state, onOpenLesson) }
        item(key = "practice") { PracticeCards(state, onSelfTest, onMistakes) }
        item(key = "all") {
            Text(
                "All lessons",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
            )
        }
        items(state.rows, key = { it.key }) { row ->
            when (row) {
                is CourseRow.Entry -> LessonRow(row.item) { onOpenLesson(row.item.lesson.id) }
                is CourseRow.Checkup -> CheckupRow(row.item) { onCheckup(row.item.id) }
            }
        }
        item(key = "footer") {
            Text(
                CREDIT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun CourseProgressHeader(state: CourseListState) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text("Recommended course", style = MaterialTheme.typography.titleLarge)
        Text(
            "After Cure Dolly's Organic Japanese · ${state.passed} of ${state.lessons} lessons passed",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { if (state.lessons == 0) 0f else state.passed.toFloat() / state.lessons },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun NextLessonHero(state: CourseListState, onOpenLesson: (Int) -> Unit) {
    val next = state.next
    // the next lesson's own state: a lesson already tried says so, and the button goes back to it
    val tried = state.rows.filterIsInstance<CourseRow.Entry>().firstOrNull { it.item.lesson.id == next?.id }?.item?.best
    val first = state.passed == 0 && next?.position == 1 && tried == null
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            if (next == null) {
                Text("You have finished the course", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text("Test yourself now and then to keep it fresh.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Text(
                when {
                    first -> "START HERE"
                    next.isNote() -> "NEXT · NOTE ${next.number}"
                    else -> "NEXT · LESSON ${next.number}"
                },
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(6.dp))
            Text(next.title, style = MaterialTheme.typography.headlineSmall.japanese().copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            Text(next.summary, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onOpenLesson(next.id) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(
                    when {
                        first -> "Start the first lesson"
                        next.isNote() -> "Read the note"
                        tried != null -> "Continue the lesson"
                        else -> "Start the lesson"
                    },
                )
            }
        }
    }
}

/** Test yourself and Check my mistakes, side by side (Test yourself alone while there are no mistakes). */
@Composable
private fun PracticeCards(state: CourseListState, onSelfTest: (Int) -> Unit, onMistakes: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Test yourself", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (state.canSelfTest) "Questions from the lessons you passed." else "Opens after your first passed lesson.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SELF_TEST_SIZES.forEach { size ->
                        FilledTonalButton(
                            onClick = { onSelfTest(size) },
                            enabled = state.canSelfTest,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text("$size") }
                    }
                }
            }
        }
        if (state.mistakes > 0) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.weight(1f).clickable(onClick = onMistakes),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Check my mistakes", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${state.mistakes} ${if (state.mistakes == 1) "question" else "questions"} to answer again.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                    )
                    Button(onClick = onMistakes, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Start") }
                }
            }
        }
    }
}

@Composable
private fun LessonRow(item: CourseItem, onClick: () -> Unit) {
    val lesson = item.lesson
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusRing(lesson.number, item.status, note = lesson.isNote())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(lesson.title, style = MaterialTheme.typography.titleMedium.japanese())
            Text(
                listOfNotNull(
                    if (lesson.isNote()) "Note ${lesson.number}" else "Lesson ${lesson.number}",
                    if (lesson.isNote()) null else lesson.jlpt?.let { "N$it" },
                    item.best?.let { "best $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The lesson's number in a ring: an open ring when new, half filled when tried, full with a check when passed. */
@Composable
private fun StatusRing(number: String, status: CourseStatus, note: Boolean) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.primary
    val description = when (status) {
        CourseStatus.Done -> if (note) "read" else "passed"
        CourseStatus.Tried -> "tried"
        CourseStatus.New -> "new"
    }
    Box(Modifier.size(48.dp).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        if (status == CourseStatus.Done) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            return@Box
        }
        Canvas(Modifier.size(48.dp)) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2
            drawArc(track, 0f, 360f, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
            if (status == CourseStatus.Tried) {
                drawArc(fill, -90f, 180f, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Text(number, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CheckupRow(item: CheckupItem, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = item.unlocked, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                when {
                    item.status == CourseStatus.Done -> Icons.Filled.Check
                    item.unlocked -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                    else -> Icons.Filled.Lock
                },
                contentDescription = null,
                tint = if (item.unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Checkup · lessons ${item.first} to ${item.last}", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        !item.unlocked -> "20 questions. Opens when you have passed these five lessons."
                        item.best != null -> "Best ${item.best}"
                        else -> "20 questions about these five lessons. Ready."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// -- a lesson --------------------------------------------------------------------------------------

/**
 * A lesson: its number and title on top, then one page per section of the original lesson (swipe, or Next). The last
 * page ends with "Take the test" (a lesson) or "Done" (a note, which marks it read).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseLessonScreen(
    onBack: () -> Unit,
    onTakeTest: (lessonId: Int) -> Unit,
    onOpenPoint: (grammarId: Int) -> Unit,
    viewModel: CourseLessonViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    StudyClockEffects(onResume = viewModel.clock::resume, onPause = viewModel.clock::pause)
    val lesson = state.lesson
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize()) {
        // the top bar carries the lesson number, level and state; only the title sits under it, so the page gets
        // the room
        BackTopAppBar(
            title = {
                if (lesson != null) Text(
                    lessonLine(lesson, state),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                )
            },
            onBack = onBack,
            actions = {
                // the test is one tap away on every page
                if (lesson != null && !lesson.isNote()) TextButton(onClick = { onTakeTest(lesson.id) }) { Text("Test") }
                if (lesson != null) LessonMenu(state, onOpenPoint) {
                    lesson.video?.let { video -> context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(video))) }
                }
            },
        )
        MissingVoiceBanner(viewModel.speaker)
        if (lesson == null) return@Column
        Text(
            lesson.title,
            style = MaterialTheme.typography.titleLarge.japanese().copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        val pages = state.pages
        if (pages.isEmpty()) return@Column
        val pager = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()
        LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { viewModel.pageTurned() } }
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.weight(1f).padding(top = 12.dp),
        ) { index ->
            val page = pages[index]
            PageCard(page, viewModel::speak)
        }
        val last = pager.currentPage == pages.lastIndex
        // the dots and the button share one row
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PageDots(pages.size, pager.currentPage, Modifier.weight(1f))
            Button(
                onClick = {
                    when {
                        !last -> scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                        lesson.isNote() -> { viewModel.markRead(); onBack() }
                        else -> onTakeTest(lesson.id)
                    }
                },
                modifier = Modifier.height(48.dp),
            ) {
                Text(
                    when {
                        !last -> "Next"
                        lesson.isNote() -> "Done"
                        state.status == CourseStatus.Done -> "Take the test again"
                        else -> "Take the test"
                    },
                )
            }
        }
    }
}

/** The top bar's line: "Lesson 1 · N5 · Passed · 9/10" (the best score), "Lesson 1 · N5 · best 6/10", or "Note 8.5". */
private fun lessonLine(lesson: CourseLessonEntity, state: CourseLessonState): String {
    if (lesson.isNote()) return "Note ${lesson.number}"
    return listOfNotNull(
        "Lesson ${lesson.number}",
        lesson.jlpt?.let { "N$it" },
        "Passed".takeIf { state.status == CourseStatus.Done },
        state.best?.replace(" of ", "/")?.let { if (state.status == CourseStatus.Done) it else "best $it" },
    ).joinToString(" · ")
}

/** One page: its title, the sentence it is about drawn as a train, then its blocks. A long page scrolls. */
@Composable
private fun PageCard(page: CoursePage, speak: (String, Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(page.title, style = MaterialTheme.typography.titleLarge.japanese().copy(fontWeight = FontWeight.Bold))
            page.train?.let { train -> SentenceTrain(train, onSpeak = { slow -> speak(train.spoken, slow) }) }
            page.blocks.forEach { block -> BlockView(block, speak) }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.semantics { contentDescription = "Page ${current + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count < 2) return@Row
        repeat(count) { i ->
            Box(
                Modifier.size(if (i == current) 10.dp else 8.dp).clip(CircleShape)
                    .background(if (i == current) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

/**
 * The top bar's menu: the original lesson's video (always there, it is the credit), the grammar reference points the
 * lesson links to, and the credit line.
 */
@Composable
private fun LessonMenu(state: CourseLessonState, onOpenPoint: (Int) -> Unit, onOpenVideo: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More about this lesson") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        if (state.lesson?.video != null) {
            DropdownMenuItem(
                text = { Text("Watch the original lesson") },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                onClick = { open = false; onOpenVideo() },
            )
        }
        if (state.related.isNotEmpty()) {
            HorizontalDivider()
            Text(
                "In the grammar reference",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            state.related.forEach { point ->
                DropdownMenuItem(
                    text = { Text(point.pattern, style = MaterialTheme.typography.bodyLarge.japanese()) },
                    onClick = { open = false; onOpenPoint(point.id) },
                )
            }
        }
        HorizontalDivider()
        Text(
            CREDIT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 260.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Text with **bold** parts. */
internal fun boldMarkup(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

@Composable
private fun BlockView(block: CourseBlock, speak: (String, Boolean) -> Unit) {
    when (block.type) {
        "heading" -> Text(block.text.orEmpty().replace("**", ""), style = MaterialTheme.typography.titleMedium.japanese(), modifier = Modifier.padding(top = 4.dp))
        "text" -> FuriganaText(block.text.orEmpty(), block.ruby, MaterialTheme.typography.bodyLarge.japanese())
        "example" -> Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            // the sentence takes the whole width; the English line and the play button share the row under it
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 8.dp)) {
                ExampleSentence(block.jp.orEmpty(), block.ruby, MaterialTheme.typography.titleLarge.japanese())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(block.en.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    SentenceSpeakButton(onSpeak = { slow -> speak(spokenText(block.jp.orEmpty()), slow) })
                }
            }
        }
        "dialogue" -> DialogueView(block, speak)
        "train" -> block.sentence?.let { train -> SentenceTrain(train, onSpeak = { slow -> speak(train.spoken, slow) }) }
        "keypoints" -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(0.dp, MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(block.title ?: "Key points", style = MaterialTheme.typography.labelLarge)
                block.items.orEmpty().forEachIndexed { i, item ->
                    FuriganaText("•  $item", block.itemsRuby?.getOrNull(i)?.let { "•  $it" }, MaterialTheme.typography.bodyLarge.japanese())
                }
            }
        }
        "table" -> TableView(block)
        // the closing page's points: the page is the frame, so they are a plain list
        SUMMARY_BLOCK -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            block.title?.let { Text(it, style = MaterialTheme.typography.titleMedium.japanese(), fontWeight = FontWeight.SemiBold) }
            block.items.orEmpty().forEachIndexed { i, item ->
                FuriganaText("•  $item", block.itemsRuby?.getOrNull(i)?.let { "•  $it" }, MaterialTheme.typography.bodyLarge.japanese())
            }
        }
    }
}

/** An example may mark an unspoken part in brackets, e.g. "(私が)食べる"; the audio says only what is written outside them. */
internal fun spokenText(jp: String): String = jp.replace(Regex("[（(][^）)]*[）)]"), "")

@Composable
private fun TableView(block: CourseBlock) {
    val rows = block.rows.orEmpty()
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        block.title?.let { Text(it, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp)) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // columns sized to their content and stretched to the full width; a wider table scrolls, with a hint
            val layout = remember(rows, maxWidth.value) { tableLayout(rows, maxWidth.value) }
            val scroll = rememberScrollState()
            val background = MaterialTheme.colorScheme.surfaceContainerHigh
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = background) {
                Box {
                    Column(Modifier.horizontalScroll(scroll)) {
                        rows.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider()
                            // bottom-aligned: a cell with readings over it keeps its text on the same line as the others
                            Row(verticalAlignment = Alignment.Bottom) {
                                row.forEachIndexed { col, cell ->
                                    val base = (if (index == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium).japanese()
                                    FuriganaText(
                                        cell,
                                        block.rowsRuby?.getOrNull(index)?.getOrNull(col),
                                        if (index == 0) base.copy(fontWeight = FontWeight.Bold) else base,
                                        Modifier.width(layout.widths[col].dp).padding(horizontal = 10.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (layout.scrolls) ScrollFade(scroll, Modifier.align(Alignment.CenterEnd), background)
                }
            }
        }
    }
}

@Composable
private fun DialogueView(block: CourseBlock, speak: (String, Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            block.lines.orEmpty().forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(line.who, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        ExampleSentence(line.jp, line.ruby, MaterialTheme.typography.titleMedium.japanese())
                        Text(line.en, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SentenceSpeakButton(onSpeak = { slow -> speak(spokenText(line.jp), slow) })
                }
            }
        }
    }
}
