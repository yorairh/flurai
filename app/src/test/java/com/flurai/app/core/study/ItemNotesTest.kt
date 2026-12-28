package com.flurai.app.core.study

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ItemNotesTest {
    private val rows = MutableStateFlow<List<ItemNoteEntity>>(emptyList())
    private val dao = object : ItemNoteDao {
        override fun flow(uid: String, itemType: ItemType, itemId: Int): Flow<ItemNoteEntity?> =
            rows.map { all -> all.firstOrNull { it.uid == uid && it.itemType == itemType && it.itemId == itemId } }
        override suspend fun since(uid: String, since: Long) = rows.value.filter { it.uid == uid && it.updatedAt > since }
        override suspend fun upsert(note: ItemNoteEntity) {
            rows.value = rows.value.filterNot { it.uid == note.uid && it.itemType == note.itemType && it.itemId == note.itemId } + note
        }
    }
    private val notes = ItemNoteRepository(dao)
    private val word = ItemRef(ItemType.Word, 12)
    private val now = Instant.ofEpochMilli(5_000)

    @Test
    fun aNoteIsSavedTidyAndReadBack() = runTest {
        notes.save("u", word, ItemNote("  like a cat ", listOf(OwnExample(" 猫だ。 ", ""), OwnExample("", ""), OwnExample("猫だ。"))), now)
        assertEquals(ItemNote("like a cat", listOf(OwnExample("猫だ。"))), notes.note("u", word).first())
        assertTrue(notes.note("other", word).first().isEmpty)
        assertTrue(notes.note("u", ItemRef(ItemType.Kana, 12)).first().isEmpty)
    }

    @Test
    fun savingNothingNewWritesNothing() = runTest {
        notes.save("u", word, ItemNote(" "), now)
        assertTrue(rows.value.isEmpty())
        notes.save("u", word, ItemNote("a"), now)
        notes.save("u", word, ItemNote("a "), now.plusSeconds(60))
        assertEquals(5_000L, rows.value.single().updatedAt)
    }

    @Test
    fun aClearedNoteStaysAsANewerEmptyRowEvenWhenTheClockWentBack() = runTest {
        notes.save("u", word, ItemNote("a"), now)
        notes.save("u", word, ItemNote(), now.minusSeconds(3))
        assertEquals(5_001L, rows.value.single().updatedAt)
        assertTrue(rows.value.single().content().isEmpty)
    }

    @Test
    fun joiningTwoNotesKeepsEverythingOnce() {
        fun row(note: String, vararg examples: String, at: Long) =
            ItemNoteEntity("u", ItemType.Word, 12, note, encodeExamples(examples.map { OwnExample(it) }), at)
        val joined = joinNotes(row("a", "一", "二", at = 5), row("b", "二", "三", at = 9))
        assertEquals("a\nb", joined.note)
        assertEquals(listOf("一", "二", "三"), joined.content().examples.map { it.japanese })
        assertEquals(10L, joined.updatedAt)
        assertEquals("a", joinNotes(row("a", at = 5), row("a", at = 5)).note)
    }

    @Test
    fun damagedExamplesAreIgnored() {
        assertEquals(emptyList<OwnExample>(), decodeExamples("{oops"))
        assertEquals("", encodeExamples(emptyList()))
    }
}
