package com.flurai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.flurai.app.core.activity.SettingsRepository
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.reading.ReadingRepository
import com.flurai.app.core.reading.RubyPart
import com.flurai.app.core.reading.isKanji
import com.flurai.app.core.reading.Token
import com.flurai.app.core.reading.parseRuby
import com.flurai.app.core.reading.rubyParts
import com.flurai.app.core.reading.rubyPartsOf
import com.flurai.app.ui.theme.japanese
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The learner's "show furigana" setting, provided once for the whole app (on until it is known). */
val LocalFurigana = staticCompositionLocalOf { true }

/**
 * A sentence with the reading above each kanji word. Text cannot draw ruby by itself, so each piece is a
 * small two-line cell (reading over text) in a flow layout; kana and symbols are one cell per character,
 * so the sentence wraps like normal text. [parts] come from the furigana markup of the database. With
 * [tokens] and [onWord] the words you can tap are underlined and open [onWord]; without them the sentence
 * is only for reading.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RubySentence(
    parts: List<RubyPart>,
    main: TextStyle,
    tokens: List<Token> = emptyList(),
    onWord: ((WordEntity) -> Unit)? = null,
    /** True for running text: the first reading starts where the text starts, so the line is not indented. False for a single word, whose readings are centered over their kanji. */
    startAligned: Boolean = true,
    /** A long press on a word: the word and where its piece is on screen (window coordinates). Null: no long press. */
    onWordLongPress: ((WordEntity, Rect) -> Unit)? = null,
    /** The id of a word to highlight (the one being looked up), or null. */
    highlighted: Int? = null,
    /** True: a word's kana never break from it across lines (with [tokens]), however many there are. */
    wholeWords: Boolean = false,
    /** A long press on one kanji (not for text whose words are pressed). Null: no long press. */
    onKanji: ((String) -> Unit)? = null,
) {
    val ruby = MaterialTheme.typography.labelSmall.japanese().copy(fontSize = 10.sp, lineHeight = 11.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    val rubyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val text = parts.joinToString("") { it.text }
    val cells = remember(parts, tokens, wholeWords) { rubyCells(parts, tokens, wholeWords) }
    // The cells are drawn one by one, so a screen reader would read them one kana at a time: describe the sentence once instead.
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = text
            // The tappable words stay reachable for a screen reader as actions.
            if (onWord != null) {
                customActions = cells.mapNotNull { c -> c.word?.let { w -> CustomAccessibilityAction("Look up ${c.text}") { onWord(w); true } } }
                    .distinctBy { it.label }
            } else if (onKanji != null) {
                customActions = kanjiActions(text, onKanji)
            }
        },
    ) {
        val rooms = remember(cells, main.fontSize) {
            rubyRooms(cells.map { RubyRoomCell(it.text, it.ruby, it.tail) }, ruby.fontSize.value / main.fontSize.value, firstAtStart = startAligned)
        }
        // where each cell begins in the text: the cells hold every character of it, in order
        val starts = remember(cells) { cells.runningFold(0) { at, c -> at + c.lead.length + c.text.length + c.tail.length } }
        cells.forEachIndexed { index, cell ->
            val tappable = cell.word != null && (onWord != null || onWordLongPress != null)
            var bounds by remember { mutableStateOf(Rect.Zero) }
            val press = when {
                !tappable -> Modifier
                onWordLongPress != null -> Modifier
                    .onGloballyPositioned { bounds = it.boundsInWindow() }
                    .combinedClickable(onClick = { onWord?.invoke(cell.word!!) }, onLongClick = { onWordLongPress(cell.word!!, bounds) })
                else -> Modifier.clickable { onWord?.invoke(cell.word!!) }
            }
            val mark = if (highlighted != null && cell.word?.id == highlighted) {
                Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(4.dp))
            } else {
                Modifier
            }
            Row(mark.then(press)) {
                if (cell.lead.isNotEmpty()) RubyCell(cell.lead, null, main, ruby, rubyColor, underline = false)
                RubyCell(cell.text, cell.ruby, main, ruby, rubyColor, underline = tappable, room = rooms[index], atStart = startAligned && index == 0, onKanji = onKanji, whole = text, start = starts[index] + cell.lead.length)
                // the kana of the word itself are underlined with it; a particle or punctuation after it is not
                val own = cell.tail.take(cell.wordTail)
                if (own.isNotEmpty()) RubyCell(own, null, main, ruby, rubyColor, underline = tappable)
                if (cell.tail.length > own.length) RubyCell(cell.tail.drop(own.length), null, main, ruby, rubyColor, underline = false)
            }
        }
    }
}

/**
 * One piece of a sentence on screen that never breaks across lines: a word with kanji and its reading (or a
 * katakana word, or one character) and its [tail], the kana and closing punctuation that stay with it.
 */
internal data class RubyCellData(
    val text: String,
    val ruby: String?,
    val word: WordEntity?,
    val tail: String = "",
    val lead: String = "",
    /** How many characters at the start of [tail] belong to [word] (kept together with [rubyCells]' wholeWords). */
    val wordTail: Int = 0,
)

/** Kana that stay with the kanji before them when a line breaks (okurigana and a particle): at most this many. */
internal const val KANA_TAIL = 2

internal const val CLOSING = "。、．，！？!?」』）)…"

/** Small kana and the long-vowel mark: a line may not start with them, so they stay with the character before. */
internal const val SMALL_KANA = "ぁぃぅぇぉっゃゅょゎゕゖァィゥェォッャュョヮヵヶー"

/** Opening brackets: a line may not end with them, so they stay with the word after. */
internal const val OPENING = "「『（(【〈《"

/** Characters that never start a line (kinsoku). */
internal fun isNoLineStart(c: Char) = c in CLOSING || c in SMALL_KANA

/** A run of plain Japanese this short is kept on one line (a lone 「た。」 never hangs under a sentence). */
internal const val KEEP_TOGETHER = 4

private fun isJapaneseChar(c: Char) = c.code >= 0x2E80

internal fun isHiragana(c: Char) = c in 'ぁ'..'ゟ'
internal fun isKatakana(c: Char) = c in 'ァ'..'ヿ' && c != '・'

/**
 * Splits [parts] into cells so a line never breaks inside a word: a kanji word keeps up to [KANA_TAIL] kana that
 * follow it (投げ|る is one piece), a katakana word is one piece, and closing punctuation sticks to the piece
 * before it, so a lone 。 never lands on a line of its own. With [tokens], kana only join the word they belong to.
 */
internal fun rubyCells(parts: List<RubyPart>, tokens: List<Token>, wholeWords: Boolean = false): List<RubyCellData> {
    // Which word (if any) covers each character, from the tokens.
    val wordAt = HashMap<Int, WordEntity>()
    var offset = 0
    tokens.forEach { token ->
        token.word?.let { w -> for (k in offset until offset + token.text.length) wordAt[k] = w }
        offset += token.text.length
    }
    val cells = mutableListOf<RubyCellData>()
    offset = 0
    parts.forEach { part ->
        if (part.ruby != null) {
            cells += RubyCellData(part.text, part.ruby, wordAt[offset])
        } else {
            part.text.forEachIndexed { k, c ->
                val word = wordAt[offset + k]
                val last = cells.lastOrNull()
                val tailKana = last?.tail.orEmpty().count { !it.isClosing() }
                when {
                    // the rest of a word stays with its start, however long (wholeWords)
                    wholeWords && word != null && last != null && last.word == word && last.wordTail == last.tail.length && !c.isClosing() ->
                        cells[cells.lastIndex] = last.copy(tail = last.tail + c, wordTail = last.wordTail + 1)
                    // a katakana word is one piece
                    isKatakana(c) && last != null && last.ruby == null && last.tail.isEmpty() && last.text.all(::isKatakana) && last.word == word ->
                        cells[cells.lastIndex] = RubyCellData(last.text + c, null, last.word)
                    isNoLineStart(c) && last != null -> cells[cells.lastIndex] = last.copy(tail = last.tail + c)
                    // okurigana and a particle stay with the kanji word before them
                    isHiragana(c) && last != null && last.ruby != null && last.tail.none { it.isClosing() } &&
                        tailKana < KANA_TAIL && last.word == word ->
                        cells[cells.lastIndex] = last.copy(tail = last.tail + c)
                    else -> cells += RubyCellData(c.toString(), null, word)
                }
            }
        }
        offset += part.text.length
    }
    return keepEndingTogether(attachLeads(cells))
}

/** An opening bracket joins the cell after it, so a line never ends with one. */
private fun attachLeads(cells: List<RubyCellData>): List<RubyCellData> {
    val out = ArrayList<RubyCellData>()
    var pending = ""
    for (cell in cells) {
        if (cell.ruby == null && cell.tail.isEmpty() && cell.lead.isEmpty() && cell.text.isNotEmpty() && cell.text.all { it in OPENING }) {
            pending += cell.text
            continue
        }
        out += if (pending.isEmpty()) cell else cell.copy(lead = pending + cell.lead)
        pending = ""
    }
    if (pending.isNotEmpty()) out += RubyCellData(pending, null, null)
    return out
}

/** The last plain, untappable characters of a sentence (「た。」) become one cell, so they are never left alone on a line. */
private fun keepEndingTogether(cells: List<RubyCellData>): List<RubyCellData> {
    var start = cells.size
    var chars = 0
    while (start > 0) {
        val c = cells[start - 1]
        val full = c.text + c.tail
        if (c.ruby != null || c.word != null || c.lead.isNotEmpty() || !full.all(::isJapaneseChar)) break
        if (chars + full.length > KEEP_TOGETHER) break
        chars += full.length
        start--
    }
    if (cells.size - start < 2) return cells
    return cells.take(start) + RubyCellData(cells.drop(start).joinToString("") { it.text + it.tail }, null, null)
}

private fun Char.isClosing() = this in CLOSING

/** A cell for [rubyRooms]: its text, its reading (null for plain text) and the kana that stay with it. */
internal class RubyRoomCell(val text: String, val ruby: String?, val tail: String = "")

/** How far a cell's reading may reach over its left and right neighbors, in ems of the text's font size. */
internal data class RubyRoom(val left: Float, val right: Float) {
    companion object { val NONE = RubyRoom(0f, 0f) }
}

/** Rough width in ems: Japanese characters are square, others about half as wide. */
internal fun emWidth(text: String): Float = text.sumOf { c -> if (c.code >= 0x2E80) 1.0 else 0.55 }.toFloat()

/**
 * Where each reading may reach. Between two words with readings lie the first word's [RubyRoomCell.tail] and any
 * plain cells: the first word's reading takes what it needs of that gap and the next word's reading only the
 * rest (店に卵: みせ already covers part of に, so たまご may not), so readings never run into each other and no
 * gap opens between the words. Next to plain text only, a reading may reach freely (the drawing caps it at one
 * text width). [rubyScale] is the reading's font size over the text's; with [firstAtStart] the first reading
 * starts where the text starts and takes all its extra width on the right.
 */
internal fun rubyRooms(cells: List<RubyRoomCell>, rubyScale: Float, firstAtStart: Boolean = true, contained: Boolean = false): List<RubyRoom> {
    val free = Float.MAX_VALUE
    fun extra(c: RubyRoomCell) = c.ruby?.let { (emWidth(it) * rubyScale - emWidth(c.text)).coerceAtLeast(0f) } ?: 0f
    // what each reading takes on its right
    val wantRight = cells.mapIndexed { i, c ->
        val e = extra(c)
        if (i == 0 && firstAtStart) minOf(e, emWidth(c.text) * 1.2f) else minOf(e / 2, emWidth(c.text))
    }
    val withReading = cells.indices.filter { cells[it].ruby != null }
    // the width between the reading of cell [a] and the next one at [b]: the tail of [a] and the plain cells between
    fun gap(a: Int, b: Int) = emWidth(cells[a].tail) + (a + 1 until b).sumOf { emWidth(cells[it].text + cells[it].tail).toDouble() }.toFloat()
    return cells.indices.map { i ->
        if (cells[i].ruby == null) return@map RubyRoom.NONE
        val k = withReading.indexOf(i)
        val prev = withReading.getOrNull(k - 1)
        val next = withReading.getOrNull(k + 1)
        val left = when {
            prev != null -> (gap(prev, i) - wantRight[prev]).coerceAtLeast(0f)
            i == 0 -> 0f
            // [contained]: something else is drawn right next to this text, so a reading stays over its own text
            contained -> (0 until i).sumOf { emWidth(cells[it].text + cells[it].tail).toDouble() }.toFloat()
            else -> free
        }
        val right = when {
            next != null -> gap(i, next)
            contained -> gap(i, cells.size)
            else -> free
        }
        RubyRoom(left, right)
    }
}

/** The base text's line height: close to the font size, so a paragraph with readings is not much looser than one without. */
internal fun tightLineHeight(style: TextStyle): TextUnit =
    if (style.fontSize.isSpecified) style.fontSize * 1.25f else style.lineHeight

/**
 * A reading stacked over its text. The cell is as wide as the text; a reading wider than that reaches over its
 * neighbors, at most [leftRoom] / [rightRoom] pixels (see [rubyRooms]) and one text width, and widens the cell by
 * what does not fit. Without this a long reading over one kanji leaves a gap on both sides. [atStart] (the first
 * word of a text) puts the reading where the text starts, so the line is not indented.
 */
@Composable
internal fun RubyStack(
    reading: String?,
    rubyStyle: TextStyle,
    rubyColor: Color,
    leftRoom: Float,
    rightRoom: Float,
    modifier: Modifier = Modifier,
    reserveLine: Boolean = true,
    atStart: Boolean = false,
    base: @Composable () -> Unit,
) {
    Layout(
        content = {
            // A space keeps the line, so cells without a reading line up with the ones that have it
            // (unless the caller bottom-aligns its cells and wants plain words to take no line at all).
            if (reading != null || reserveLine) Text(reading ?: " ", style = rubyStyle, color = rubyColor, maxLines = 1, softWrap = false)
            base()
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = Constraints(0, constraints.maxWidth, 0, Constraints.Infinity)
        if (measurables.size == 1) {
            val only = measurables[0].measure(loose)
            return@Layout layout(only.width, only.height) { only.place(0, 0) }
        }
        val r = measurables[0].measure(loose)
        val b = measurables[1].measure(loose)
        val extra = (r.width - b.width).coerceAtLeast(0)
        if (atStart) {
            // the first word of a text: the reading starts where the text starts, so the line is not indented
            // a reading narrower than its text is centered over it, like every other reading
            val rightOver = minOf(extra, (b.width * 1.2f).toInt(), rightRoom.toInt())
            return@Layout layout(b.width + extra - rightOver, r.height + b.height) {
                r.place(if (extra == 0) (b.width - r.width) / 2 else 0, 0)
                b.place(0, r.height)
            }
        }
        val half = extra / 2
        val leftOver = minOf(half, b.width, leftRoom.toInt())
        val rightOver = minOf(extra - half, b.width, rightRoom.toInt())
        val leftPad = half - leftOver
        val rightPad = extra - half - rightOver
        val width = b.width + leftPad + rightPad
        layout(width, r.height + b.height) {
            r.place(leftPad + (b.width - r.width) / 2, 0)
            b.place(leftPad, r.height)
        }
    }
}

@Composable
private fun RubyCell(
    text: String,
    reading: String?,
    main: TextStyle,
    ruby: TextStyle,
    rubyColor: Color,
    underline: Boolean,
    room: RubyRoom = RubyRoom.NONE,
    atStart: Boolean = false,
    onKanji: ((String) -> Unit)? = null,
    whole: String = text,
    start: Int = 0,
) {
    val px = with(LocalDensity.current) { main.fontSize.toPx() }
    RubyStack(reading, ruby, rubyColor, room.left * px, room.right * px, atStart = atStart) {
        KanjiPressText(
            text,
            style = main.copy(lineHeight = tightLineHeight(main)),
            onKanji = onKanji,
            whole = whole,
            start = start,
            textDecoration = if (underline) TextDecoration.Underline else null,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@HiltViewModel
class FuriganaViewModel @Inject constructor(
    private val reading: ReadingRepository,
    auth: AuthRepository,
    settings: SettingsRepository,
) : ViewModel() {
    /** The learner's "show furigana" setting (on until it is known). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val showFurigana: StateFlow<Boolean> = auth.currentUser
        .flatMapLatest { user -> if (user == null) flowOf(true) else settings.settings(user.uid).map { it.showFurigana } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    suspend fun tokens(text: String): List<Token> = reading.lexicon().tokenize(text)
}

/**
 * An example sentence for reading, with furigana over its kanji unless the learner turned furigana off. [ruby] is the
 * markup from the database; without it the sentence is read with the app's own word list. [style] is the Japanese
 * text style (already `.japanese()`). [onKanji] is called with the kanji the learner long-presses.
 */
@Composable
fun ExampleSentence(
    japanese: String,
    ruby: String?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onKanji: ((String) -> Unit)? = null,
    viewModel: FuriganaViewModel = hiltViewModel(),
) {
    val show = LocalFurigana.current
    if (!show) return KanjiPressText(japanese, style, onKanji, modifier)
    if (ruby != null) return Box(modifier) { RubySentence(parseRuby(ruby), style, onKanji = onKanji) }
    val tokens: State<List<Token>?> = produceState<List<Token>?>(null, japanese) { value = viewModel.tokens(japanese) }
    val loaded = tokens.value
    if (loaded != null) Box(modifier) { RubySentence(rubyPartsOf(loaded), style, onKanji = onKanji) } else KanjiPressText(japanese, style, onKanji, modifier)
}


// -- mixed English / Japanese text ------------------------------------------------------------------

/**
 * One piece of a mixed text on screen that never breaks across lines: an English word (with the spaces after
 * it), or a Japanese word (a kanji word with its reading, a katakana word, or one character) with its [tail]:
 * the kana, closing punctuation and glued English that stay with it.
 */
internal data class MixedCell(val text: String, val ruby: String?, val bold: Boolean, val tail: String = "", val lead: String = "") {
    val full: String get() = lead + text + tail
}

private fun isLatin(c: Char) = c.code < 0x2E80 && c != '＿'

/**
 * Splits furigana markup that may contain English, `**bold**` and Japanese into cells: an English word stays
 * whole (so it wraps by word); a Japanese word is one cell: a kanji word with its reading keeps the [KANA_TAIL]
 * kana after it (投げ|る), a katakana word is one cell, other Japanese is one cell per character; closing
 * punctuation sticks to the cell before it, and English written straight after Japanese ("う-row") stays with it.
 * The markers `**` only switch bold and are not drawn.
 */
internal fun mixedCells(markup: String): List<MixedCell> {
    val cells = mutableListOf<MixedCell>()
    var bold = false
    var word = StringBuilder()
    var wordBold = false
    // true while English written straight after a Japanese cell is being glued to it
    var glue = false
    fun flushWord() {
        if (word.isNotEmpty()) cells += MixedCell(word.toString(), null, wordBold).also { word = StringBuilder() }
    }
    fun lastIsJapanese() = cells.lastOrNull()?.let { it.ruby != null || !isLatin(it.text.last()) } == true
    fun appendToTail(c: Char) {
        cells[cells.lastIndex] = cells.last().let { MixedCell(it.text, it.ruby, it.bold, it.tail + c) }
    }
    for (part in parseRuby(markup)) {
        if (part.ruby != null) {
            flushWord()
            glue = false
            cells += MixedCell(part.text, part.ruby, bold)
            continue
        }
        val pieces = part.text.split("**")
        pieces.forEachIndexed { index, piece ->
            if (index > 0) { flushWord(); bold = !bold; glue = false }
            for (c in piece) {
                val last = cells.lastOrNull()
                when {
                    // a space after a bold switch belongs to the word before it, so a line never starts with one
                    c == ' ' && !glue && word.isEmpty() && last != null && last.ruby == null && isLatin(last.text.last()) && last.text.last() != ' ' ->
                        cells[cells.lastIndex] = MixedCell(last.text + c, null, last.bold)
                    // English straight after Japanese, up to the next space ("う-row"), stays with the Japanese
                    glue && c != ' ' && isLatin(c) -> appendToTail(c)
                    glue && c == ' ' -> { appendToTail(c); glue = false }
                    c != ' ' && isLatin(c) && word.isEmpty() && lastIsJapanese() && last != null && last.bold == bold && last.tail.none { it in CLOSING } && last.tail.lastOrNull() != ' ' -> {
                        glue = true
                        appendToTail(c)
                    }
                    isLatin(c) -> {
                        // spaces end a word but stay with it
                        if (word.isNotEmpty() && word.last() == ' ' && c != ' ') flushWord()
                        if (word.isEmpty()) wordBold = bold
                        else if (wordBold != bold && c != ' ') { flushWord(); wordBold = bold }
                        word.append(c)
                    }
                    // a katakana word is one piece
                    isKatakana(c) && word.isEmpty() && last != null && last.ruby == null && last.tail.isEmpty() &&
                        last.bold == bold && last.text.all(::isKatakana) ->
                        cells[cells.lastIndex] = MixedCell(last.text + c, null, last.bold)
                    isNoLineStart(c) && last != null && word.isEmpty() && (c in CLOSING || !isLatin(c)) -> appendToTail(c)
                    // okurigana and a particle stay with the kanji word before them
                    isHiragana(c) && word.isEmpty() && last != null && last.ruby != null && last.bold == bold &&
                        last.tail.none { it in CLOSING } && last.tail.length < KANA_TAIL -> appendToTail(c)
                    else -> { flushWord(); glue = false; cells += MixedCell(c.toString(), null, bold) }
                }
            }
        }
    }
    flushWord()
    return keepShortRunsTogether(attachMixedLeads(cells))
}

/** An opening bracket (even an ASCII one, which the text buffer made a word of its own) joins the Japanese word after it. */
private fun attachMixedLeads(cells: List<MixedCell>): List<MixedCell> {
    val out = ArrayList<MixedCell>()
    var i = 0
    while (i < cells.size) {
        val cell = cells[i]
        val next = cells.getOrNull(i + 1)
        val trimmed = cell.text.trimEnd()
        val open = cell.ruby == null && cell.tail.isEmpty() && trimmed.lastOrNull()?.let { it in OPENING } == true
        val nextJapanese = next != null && (next.ruby != null || !isLatin(next.text.first()))
        if (open && next != null && nextJapanese) {
            val before = trimmed.dropLast(1)
            if (before.isNotEmpty()) out += cell.copy(text = before)
            out += next.copy(lead = trimmed.last() + next.lead)
            i += 2
        } else {
            out += cell
            i++
        }
    }
    return out
}

/** A run of plain Japanese characters at most [KEEP_TOGETHER] long becomes one cell: a short word or phrase never splits. */
private fun keepShortRunsTogether(cells: List<MixedCell>): List<MixedCell> {
    val out = ArrayList<MixedCell>()
    fun plainJapanese(c: MixedCell) = c.ruby == null && c.lead.isEmpty() && !c.bold && c.full.all(::isJapaneseChar)
    var i = 0
    while (i < cells.size) {
        if (!plainJapanese(cells[i])) { out += cells[i]; i++; continue }
        var j = i
        var length = 0
        while (j < cells.size && plainJapanese(cells[j])) { length += cells[j].full.length; j++ }
        if (length <= KEEP_TOGETHER && j - i > 1) out += MixedCell(cells.subList(i, j).joinToString("") { it.full }, null, false)
        else out += cells.subList(i, j)
        i = j
    }
    return out
}

/** The plain text of markup: no readings and no bold markers (for a screen reader). */
internal fun plainOf(markup: String): String = parseRuby(markup).joinToString("") { it.text }.replace("**", "")

/**
 * Text that mixes English and Japanese, with furigana over the kanji words. Without [ruby] markup (no kanji, or
 * the learner turned furigana off) it is a normal `Text`; `**bold**` is honored either way. [style] is the body
 * style (add `.japanese()` where the text is Japanese). Use it for lesson paragraphs, options, hints and notes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FuriganaText(
    text: String,
    ruby: String?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    show: Boolean = LocalFurigana.current,
    centered: Boolean = false,
    contained: Boolean = false,
) {
    if (!show || ruby == null) {
        Text(boldText(text), style = style, color = color, modifier = modifier, textAlign = if (centered) TextAlign.Center else null)
        return
    }
    val cells = remember(ruby) { mixedCells(ruby) }
    val small = MaterialTheme.typography.labelSmall.japanese().copy(fontSize = 10.sp, lineHeight = 11.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    val smallColor = (if (color == Color.Unspecified) LocalContentColor.current else color).copy(alpha = 0.75f)
    FlowRow(
        modifier.clearAndSetSemantics { contentDescription = plainOf(ruby) },
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(0.dp),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        val rooms = remember(cells, style.fontSize, contained) {
            rubyRooms(cells.map { RubyRoomCell(it.text, it.ruby, it.tail) }, small.fontSize.value / style.fontSize.value, firstAtStart = !centered, contained = contained)
        }
        val px = with(LocalDensity.current) { style.fontSize.toPx() }
        cells.forEachIndexed { index, cell ->
            // A word with a reading gets a tight line under it; plain words keep the style's own line, so a line
            // without readings is as tall as in a normal paragraph.
            val withReading = cell.ruby != null
            val cellStyle = (if (cell.bold) style.copy(fontWeight = FontWeight.Bold) else style)
                .let { if (withReading) it.copy(lineHeight = tightLineHeight(style)) else it }
            // a reading reaches left only over a plain word: the kana after a word with a reading may already be
            // under that word's own reading (店に卵: みせ reaches over に, so たまご must not)
            val room = rooms[index]
            Row(verticalAlignment = Alignment.Bottom) {
                if (cell.lead.isNotEmpty()) {
                    RubyStack(null, small, smallColor, 0f, 0f, reserveLine = false) { Text(cell.lead, style = cellStyle, color = color, maxLines = 1, softWrap = false) }
                }
                RubyStack(cell.ruby, small, smallColor, room.left * px, room.right * px, reserveLine = false, atStart = index == 0 && !centered) {
                    Text(cell.text, style = cellStyle, color = color, maxLines = 1, softWrap = false)
                }
                if (cell.tail.isNotEmpty()) {
                    RubyStack(null, small, smallColor, 0f, 0f, reserveLine = false) {
                        Text(cell.tail, style = cellStyle, color = color, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** [text] with **bold** markers turned into bold spans. */
fun boldText(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}


// -- words ---------------------------------------------------------------------------------------------------

/** True when [word] is drawn with its reading over the kanji (furigana on and the word has kanji), so no separate reading line is needed. */
@Composable
fun wordHasRuby(word: WordEntity): Boolean =
    LocalFurigana.current && word.reading != word.expression && word.expression.any(::isKanji)

/** A word's spelling; with furigana on, the reading sits over its kanji. Where it returns [wordHasRuby], the reading line is left out. [onKanji] is called with the kanji the learner long-presses. */
@Composable
fun WordExpression(word: WordEntity, style: TextStyle, modifier: Modifier = Modifier, onKanji: ((String) -> Unit)? = null) {
    if (wordHasRuby(word)) {
        Box(modifier) { RubySentence(remember(word.id, word.reading, word.ruby) { word.ruby?.let(::parseRuby) ?: rubyParts(word.expression, word.reading) }, style, startAligned = false, onKanji = onKanji) }
    } else {
        KanjiPressText(word.expression, style, onKanji, modifier)
    }
}
