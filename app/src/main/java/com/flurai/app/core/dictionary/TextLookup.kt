package com.flurai.app.core.dictionary

import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.content.SearchQuery
import com.flurai.app.core.content.WordCache
import com.flurai.app.core.content.WordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A word a piece of text may be; [forms] says which form of it the text is (empty: the word as it is). */
data class LookupMatch(val word: WordEntity, val forms: List<String>)

/** A piece of a looked-up text: a word with what it may be (best first), or text between words ([matches] empty). */
data class LookupPiece(val text: String, val matches: List<LookupMatch>)

/** A dictionary entry found by one of its spellings or readings ([text]). */
data class FormHit(val text: String, val entry: DictEntryEntity)

/** Finds entries by exact spelling or reading: the dictionary in the app, a list in tests. */
fun interface FormFinder {
    suspend fun find(texts: Collection<String>): List<FormHit>
}

/** The longest piece of text tried as one word. */
private const val MAX_WORD = 16

private fun isKanji(c: Char) = c in '一'..'鿿' || c == '々'
private fun isKana(c: Char) = c in 'ぁ'..'ゖ' || c in 'ァ'..'ヺ' || c == 'ー'
internal fun isJapanese(c: Char) = isKanji(c) || isKana(c)

/** After a word these are nearly always particles, not the start of a word written in kana. */
private const val PARTICLES = "はがをにへもの"

/**
 * Splits [text] into words the way a reader would look them up: from each position the longest piece the
 * dictionary knows, as it is or in one of its forms (食べました → 食べる). [resolve] turns an entry into the
 * word to show (the built-in word when there is one).
 */
suspend fun lookUpText(text: String, finder: FormFinder, resolve: suspend (DictEntryEntity) -> WordEntity): List<LookupPiece> {
    val pieces = mutableListOf<LookupPiece>()
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) pieces += LookupPiece(plain.toString(), emptyList()).also { plain.clear() }
    }
    var i = 0
    while (i < text.length) {
        var end = i
        while (end < text.length && end - i < MAX_WORD && isJapanese(text[end])) end++
        val afterWord = plain.isEmpty() && pieces.isNotEmpty()
        val found = if (end == i) null else longestWord(text, i, end, afterWord, finder, resolve)
        if (found == null) {
            plain.append(text[i])
            i++
        } else {
            flush()
            pieces += found
            i += found.text.length
        }
    }
    flush()
    return pieces
}

private suspend fun longestWord(
    text: String, start: Int, end: Int, afterWord: Boolean, finder: FormFinder, resolve: suspend (DictEntryEntity) -> WordEntity,
): LookupPiece? {
    val candidates = (end downTo start + 1).map { text.substring(start, it) }.associateWith { deinflect(it) }
    val hits = finder.find(candidates.values.flatten().map { it.base }.toSet()).groupBy { it.text }
    for ((piece, readings) in candidates) {
        val kanaOnly = piece.none(::isKanji)
        val whole = piece.length == text.length
        // A lone kana is a particle or an ending, unless it is all that was selected.
        if (kanaOnly && piece.length < 2 && !whole) continue
        val matches = readings.flatMap { reading ->
            hits[reading.base].orEmpty()
                .filter { reading.conjugation == null || reading.conjugation.fits(it.entry.partsOfSpeech) }
                // 食べ is a stem worth showing only as part of a longer text; a kana stem (し, い…) is noise.
                .filter { !(kanaOnly && !whole && reading.forms == listOf("stem")) }
                .map { Found(it.entry, resolve(it.entry), reading, it.entry.expression == reading.base) }
        }.filter { m ->
            if (!kanaOnly || whole) return@filter true
            val usual = m.word.isJlpt || m.entry.common
            // しんぶん may be 新聞, but は after a word is not the start of 橋.
            usual && (m.written || !(afterWord && piece[0] in PARTICLES))
        }
        if (matches.isEmpty()) continue
        val best = matches
            .sortedWith(
                // した is する before 舌; a word itself before a form of another; 食べられなかった is 食べる (JLPT)
                // before JMdict's own 食べられる.
                compareBy<Found> { !it.written }.thenBy { it.reading.forms.isNotEmpty() }.thenBy { !it.word.isJlpt }
                    .thenBy { it.reading.forms.size }.thenByDescending { it.word.jlpt }
                    .thenByDescending { it.entry.common }.thenBy { it.entry.id },
            )
            .distinctBy { it.word.id }
            .take(MAX_MATCHES)
        return LookupPiece(piece, best.map { LookupMatch(it.word, it.reading.forms) })
    }
    return null
}

/** [written]: the entry's usual spelling is the text itself, not just a reading or a rarer spelling of it. */
private class Found(val entry: DictEntryEntity, val word: WordEntity, val reading: Deinflection, val written: Boolean)

private const val MAX_MATCHES = 6

/** Looks up text selected in another app: Japanese word by word, anything else as a library search. */
@Singleton
class TextLookup @Inject constructor(
    private val dictionary: DictionaryDao,
    private val content: ContentDao,
    private val cache: WordCache,
    private val words: WordSource,
) {
    private val finder = FormFinder { texts ->
        texts.chunked(CHUNK).flatMap { chunk ->
            val wanted = chunk.toSet()
            val direct = dictionary.entriesWritten(chunk).flatMap { e -> listOf(e.expression, e.reading).distinct().filter { it in wanted }.map { FormHit(it, e) } }
            val forms = dictionary.forms(chunk)
            val byId = forms.map { it.entryId }.distinct().chunked(CHUNK).flatMap { dictionary.entries(it) }.associateBy { it.id }
            direct + forms.mapNotNull { f -> byId[f.entryId]?.let { FormHit(f.text, it) } }
        }
    }

    suspend fun lookUp(input: String): List<LookupPiece> = withContext(Dispatchers.Default) {
        val text = input.trim().take(MAX_TEXT)
        if (text.isEmpty()) return@withContext emptyList()
        if (text.none(::isJapanese)) {
            // English or romaji: the same search as the word library.
            val query = SearchQuery.of(text)
            val found = words.search(query, content.searchCandidates(query.text, query.kana).first()).take(MAX_SEARCH)
            return@withContext listOf(LookupPiece(text, found.map { LookupMatch(it, emptyList()) }))
        }
        val builtIn = cache.all().associateBy { it.id }
        val ids = cache.byJmdictId()
        lookUpText(text, finder) { entry -> ids[entry.id]?.let { builtIn[it] } ?: entry.asWord() }
    }

    companion object {
        /** A few sentences; more is a page, not a lookup. */
        const val MAX_TEXT = 200
        private const val MAX_SEARCH = 20
        private const val CHUNK = 400
    }
}
