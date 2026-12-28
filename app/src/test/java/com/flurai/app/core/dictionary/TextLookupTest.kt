package com.flurai.app.core.dictionary

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.SQLiteStatement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DeinflectTest {
    /** The ways back from [text] to [base] for a word of that class. */
    private fun forms(text: String, base: String, codes: String) =
        deinflect(text).filter { it.base == base && it.conjugation?.fits(codes) == true }.map { it.forms }

    private fun assertForm(text: String, base: String, codes: String, vararg names: String) =
        assertTrue("$text -> ${forms(text, base, codes)}", names.toList() in forms(text, base, codes))

    @Test
    fun theTextItselfComesFirst() {
        assertEquals(Deinflection("食べる", null, emptyList()), deinflect("食べる").first())
    }

    @Test
    fun ichidanForms() {
        assertForm("食べた", "食べる", "v1,vt", "past")
        assertForm("食べました", "食べる", "v1,vt", "polite past")
        assertForm("食べられなかった", "食べる", "v1,vt", "potential or passive", "negative", "past")
        assertForm("食べさせられた", "食べる", "v1,vt", "causative", "potential or passive", "past")
        assertForm("食べている", "食べる", "v1,vt", "ongoing (ている)")
        assertForm("食べちゃった", "食べる", "v1,vt", "completely (ちゃう)", "past")
        assertForm("食べたくない", "食べる", "v1,vt", "want to", "negative")
        assertForm("食べ", "食べる", "v1,vt", "stem")
    }

    @Test
    fun godanFormsOfEveryEnding() {
        listOf(
            "買う" to "買った", "書く" to "書いた", "泳ぐ" to "泳いだ", "話す" to "話した", "待つ" to "待った",
            "死ぬ" to "死んだ", "遊ぶ" to "遊んだ", "飲む" to "飲んだ", "帰る" to "帰った", "行く" to "行った",
        ).forEach { (base, past) -> assertForm(past, base, "v5", "past") }
        assertForm("買わない", "買う", "v5u", "negative")
        assertForm("飲めません", "飲む", "v5m", "potential", "polite negative")
        assertForm("飲まされた", "飲む", "v5m", "causative passive", "past")
        assertForm("読んでいました", "読む", "v5m", "ongoing (ている)", "polite past")
        assertForm("いらっしゃいます", "いらっしゃる", "v5aru", "polite")
    }

    @Test
    fun irregularVerbsAndAdjectives() {
        assertForm("しなかった", "する", "vs-i", "negative", "past")
        assertForm("来ない", "来る", "vk", "negative")
        assertForm("こられる", "くる", "vk", "potential or passive")
        assertForm("高くなかった", "高い", "adj-i", "negative", "past")
        assertForm("高ければ", "高い", "adj-i", "if")
        assertForm("美しさ", "美しい", "adj-i", "-ness")
    }

    @Test
    fun aFormOnlyFitsItsOwnKindOfWord() {
        // 帰る is a う-verb: 帰た is not a form of it.
        assertEquals(emptyList<List<String>>(), forms("帰た", "帰る", "v5r,vi"))
        assertEquals(emptyList<List<String>>(), forms("食べった", "食べる", "v1,vt"))
    }
}

/** Looking text up in the dictionary the app ships (skipped where Git LFS has not fetched it). */
class TextLookupTest {
    private val file = File("src/main/assets/dictionary.db")

    /** Words that stand in for the built-in JLPT words. */
    private val builtIn = setOf("食べる", "見る", "する", "舌", "昨日", "友達", "映画", "橋", "新聞", "猫")

    private fun lookUp(text: String): List<LookupPiece> {
        assumeTrue("dictionary.db is a Git LFS file", file.length() > 1_000_000)
        val db = BundledSQLiteDriver().open(file.path, SQLITE_OPEN_READONLY)
        fun SQLiteStatement.entry() = DictEntryEntity(
            getLong(0).toInt(), getText(1), getText(2), if (isNull(3)) null else getText(3), getText(4),
            if (isNull(5)) null else getText(5), if (isNull(6)) null else getText(6), getLong(7) != 0L,
        )
        val finder = FormFinder { texts ->
            val hits = mutableListOf<FormHit>()
            for (sql in listOf(
                "SELECT * FROM entry WHERE expression = ?", "SELECT * FROM entry WHERE reading = ? AND reading != expression",
                "SELECT e.* FROM form f JOIN entry e ON e.id = f.entry_id WHERE f.text = ?",
            )) db.prepare(sql).use { q ->
                for (t in texts) { q.bindText(1, t); while (q.step()) hits += FormHit(t, q.entry()); q.reset() }
            }
            hits
        }
        try {
            var result = emptyList<LookupPiece>()
            runTest { result = lookUpText(text, finder) { e -> e.asWord().let { if (it.expression in builtIn) it.copy(jlpt = 5) else it } } }
            return result
        } finally { db.close() }
    }

    /** "食べました=食べる" for each word, plain text as it is. */
    private fun read(text: String) = lookUp(text).map { p -> p.matches.firstOrNull()?.let { "${p.text}=${it.word.expression}" } ?: p.text }

    @Test
    fun aConjugatedWordIsFoundWithItsForms() {
        val piece = lookUp("食べられなかった").single()
        assertEquals("食べる", piece.matches.first().word.expression)
        assertEquals(listOf("potential or passive", "negative", "past"), piece.matches.first().forms)
    }

    @Test
    fun theLikelierOfTwoKanaReadingsComesFirst() {
        assertEquals("する", lookUp("した").single().matches.first().word.expression)
    }

    @Test
    fun aSentenceIsSplitIntoItsWords() {
        assertEquals(
            listOf("昨日=昨日", "、", "友達=友達", "と", "映画=映画", "を", "見ました=見る", "。"),
            read("昨日、友達と映画を見ました。"),
        )
    }

    @Test
    fun aParticleAfterAWordIsNotTheStartOfAnother() {
        assertEquals(listOf("橋=橋", "は", "しんぶん=新聞"), read("橋はしんぶん"))
    }

    @Test
    fun textAroundJapaneseIsKept() {
        assertEquals("「猫」 means cat", lookUp("「猫」 means cat").joinToString("") { it.text })
        assertEquals("猫", lookUp("「猫」 means cat").single { it.matches.isNotEmpty() }.matches.first().word.expression)
    }
}
