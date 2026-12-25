package com.flurai.app.ui.components

import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.reading.RubyPart
import com.flurai.app.core.reading.Token
import com.flurai.app.core.reading.parseRuby
import org.junit.Assert.assertEquals
import org.junit.Test

class RubyCellsTest {
    private fun cells(markup: String) = rubyCells(parseRuby(markup), emptyList()).map { it.text + it.tail }

    @Test
    fun aKanjiWordKeepsItsOkuriganaAndClosingPunctuation() {
        assertEquals(listOf("私が", "ボール", "を", "投げる。"), cells("{私|わたし}がボールを{投|な}げる。"))
    }

    @Test
    fun aKatakanaWordIsOnePiece() {
        assertEquals(listOf("ボール"), cells("ボール"))
        // a short plain ending stays together
        assertEquals(listOf("ボールを"), cells("ボールを"))
    }

    @Test
    fun plainKanaBreakBetweenCharacters() {
        // the last four plain characters stay together (a lone 「だ。」 never hangs under a sentence)
        assertEquals(listOf("こ", "れが本だ"), rubyCells(listOf(RubyPart("これが", null), RubyPart("本", "ほん").let { RubyPart("本", null) }, RubyPart("だ", null)), emptyList()).map { it.text })
    }

    private fun word(id: Int) = WordEntity(id, "w$id", "w$id", null, "m", 5, null, null, null, null)

    @Test
    fun wholeWordsKeepAWordsKanaTogetherButNotWhatFollows() {
        val busy = word(55)
        val tokens = listOf(Token("忙しそう", busy), Token("。", null))
        val plain = "忙しそう。".map { RubyPart(it.toString(), null) }
        val whole = rubyCells(plain, tokens, wholeWords = true)
        assertEquals(listOf("忙しそう。"), whole.map { it.text + it.tail })
        assertEquals(3, whole[0].wordTail)
        // without it, a line may break inside the word
        assertEquals(listOf("忙", "し", "そ", "う。"), rubyCells(plain, tokens).map { it.text + it.tail })
        // with furigana the kanji keeps its reading and all of its kana
        val ruby = rubyCells(parseRuby("{忙|いそが}しそう。"), tokens, wholeWords = true)
        assertEquals(listOf("忙しそう。"), ruby.map { it.text + it.tail })
        assertEquals("いそが", ruby[0].ruby)
    }

    /** A long press finds a kanji by its place in the whole sentence, so the cells must hold every character in order. */
    @Test
    fun cellsHoldEveryCharacterInOrder() {
        listOf("「{人|ひと}{々|びと}は（{東京|とうきょう}）でコーヒーを{飲|の}んだ。」", "{食|た}べ{物|もの}", "ああ「").forEach { markup ->
            val parts = parseRuby(markup)
            assertEquals(parts.joinToString("") { it.text }, rubyCells(parts, emptyList()).joinToString("") { it.lead + it.text + it.tail })
        }
    }
}
