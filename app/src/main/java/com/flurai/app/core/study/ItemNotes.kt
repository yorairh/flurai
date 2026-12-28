package com.flurai.app.core.study

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** An example sentence the learner wrote; [english] may be empty. */
@Serializable
data class OwnExample(val japanese: String, val english: String = "")

/** What the learner added to a word or kana: a free note and example sentences. */
data class ItemNote(val note: String = "", val examples: List<OwnExample> = emptyList()) {
    val isEmpty: Boolean get() = note.isEmpty() && examples.isEmpty()

    /** Without stray spaces, examples that have no Japanese, and repeated ones. */
    fun cleaned() = ItemNote(
        note.trim(),
        examples.map { OwnExample(it.japanese.trim(), it.english.trim()) }.filter { it.japanese.isNotEmpty() }.distinct(),
    )

    companion object {
        /** Limits of the editor, far below what a cloud document holds. */
        const val MAX_NOTE = 2_000
        const val MAX_SENTENCE = 300
        const val MAX_EXAMPLES = 10
    }
}

/**
 * The stored form of an [ItemNote] (UserDatabase v9), one row per user and item. A note the learner cleared
 * stays as an empty row, so the clearing reaches the backup and the learner's other phones.
 */
@Entity(tableName = "item_note", primaryKeys = ["uid", "item_type", "item_id"])
data class ItemNoteEntity(
    val uid: String,
    @ColumnInfo(name = "item_type") val itemType: ItemType,
    @ColumnInfo(name = "item_id") val itemId: Int,
    val note: String,
    /** The examples as JSON ([encodeExamples]); also the form in the backup, so its field names never change. */
    val examples: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    fun content() = ItemNote(note, decodeExamples(examples))
}

private val json = Json { ignoreUnknownKeys = true }

internal fun encodeExamples(examples: List<OwnExample>): String =
    if (examples.isEmpty()) "" else json.encodeToString(ListSerializer(OwnExample.serializer()), examples)

/** Unreadable text (a damaged backup) gives no examples rather than an error. */
internal fun decodeExamples(text: String): List<OwnExample> =
    if (text.isEmpty()) emptyList() else runCatching { json.decodeFromString(ListSerializer(OwnExample.serializer()), text) }.getOrDefault(emptyList())

/**
 * One note out of two for the same item (a dictionary word that became a built-in one, or guest progress moved
 * into an account): nothing the learner wrote is lost. It counts as newer than both, so it wins the next sync.
 */
internal fun joinNotes(kept: ItemNoteEntity, moved: ItemNoteEntity): ItemNoteEntity {
    val a = kept.content()
    val b = moved.content()
    return kept.copy(
        note = listOf(a.note, b.note).filter { it.isNotEmpty() }.distinct().joinToString("\n"),
        examples = encodeExamples((a.examples + b.examples).distinct()),
        updatedAt = maxOf(kept.updatedAt, moved.updatedAt) + 1,
    )
}

@Dao
interface ItemNoteDao {
    @Query("SELECT * FROM item_note WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId")
    fun flow(uid: String, itemType: ItemType, itemId: Int): Flow<ItemNoteEntity?>

    @Query("SELECT * FROM item_note WHERE uid = :uid AND updated_at > :since")
    suspend fun since(uid: String, since: Long): List<ItemNoteEntity>

    @Upsert
    suspend fun upsert(note: ItemNoteEntity)
}

@Singleton
class ItemNoteRepository @Inject constructor(private val dao: ItemNoteDao) {
    fun note(uid: String, item: ItemRef): Flow<ItemNote> =
        dao.flow(uid, item.itemType, item.itemId).map { it?.content() ?: ItemNote() }

    /** Saves what the learner wrote about [item]; an empty note clears it. */
    suspend fun save(uid: String, item: ItemRef, note: ItemNote, now: Instant) {
        val clean = note.cleaned()
        val stored = dao.flow(uid, item.itemType, item.itemId).first()
        if (clean == (stored?.content() ?: ItemNote())) return
        dao.upsert(
            ItemNoteEntity(
                uid, item.itemType, item.itemId, clean.note, encodeExamples(clean.examples),
                // Never older than what it replaces, even if the phone's clock was set back.
                updatedAt = maxOf(now.toEpochMilli(), (stored?.updatedAt ?: 0) + 1),
            ),
        )
    }
}
