package com.flurai.app.core.forms

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** How well the learner knows one form (UserDatabase v10). [form] is a [Form.id], so a form added later never breaks a row. */
@Entity(tableName = "form_progress", primaryKeys = ["uid", "form"])
data class FormProgressEntity(
    val uid: String,
    val form: String,
    val correct: Int,
    val wrong: Int,
    /** The last [FormRules.WINDOW] answers, oldest first, as "wordId:1" (right) or "wordId:0"; also stored in the backup. */
    val recent: String,
    @ColumnInfo(name = "last_at") val lastAt: Long,
) {
    /** (word id, right) of the last answers, oldest first. */
    fun answers(): List<Pair<Int, Boolean>> = recent.split(',').mapNotNull { entry ->
        val (id, right) = entry.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        id.toIntOrNull()?.let { it to (right == "1") }
    }
}

enum class FormStatus { New, Learning, Known }

object FormRules {
    /** Known: [KNOWN_RIGHT] right of the last [WINDOW] answers, about [KNOWN_WORDS] different words or more. */
    const val WINDOW = 10
    const val KNOWN_RIGHT = 8
    const val KNOWN_WORDS = 5

    fun status(progress: FormProgressEntity?): FormStatus {
        val answers = progress?.answers().orEmpty()
        if (answers.isEmpty()) return FormStatus.New
        val right = answers.filter { it.second }
        return if (right.size >= KNOWN_RIGHT && right.distinctBy { it.first }.size >= KNOWN_WORDS) FormStatus.Known else FormStatus.Learning
    }

    fun record(before: FormProgressEntity?, uid: String, form: Form, wordId: Int, right: Boolean, now: Long): FormProgressEntity {
        val answers = (before?.answers().orEmpty() + (wordId to right)).takeLast(WINDOW)
        return FormProgressEntity(
            uid = uid, form = form.id,
            correct = (before?.correct ?: 0) + if (right) 1 else 0,
            wrong = (before?.wrong ?: 0) + if (right) 0 else 1,
            recent = answers.joinToString(",") { (id, ok) -> "$id:${if (ok) 1 else 0}" },
            lastAt = now,
        )
    }

    /** How often to ask about a form: weak forms more, known ones now and then. */
    fun weight(progress: FormProgressEntity?): Double = when (status(progress)) {
        FormStatus.New -> 3.0
        FormStatus.Known -> 1.0
        FormStatus.Learning -> 2.0 + progress!!.answers().count { !it.second } * 0.5
    }
}

@Dao
interface FormProgressDao {
    @Query("SELECT * FROM form_progress WHERE uid = :uid")
    fun all(uid: String): Flow<List<FormProgressEntity>>

    @Query("SELECT * FROM form_progress WHERE uid = :uid AND form = :form")
    suspend fun get(uid: String, form: String): FormProgressEntity?

    @Query("SELECT * FROM form_progress WHERE uid = :uid AND last_at > :since")
    suspend fun since(uid: String, since: Long): List<FormProgressEntity>

    @Upsert
    suspend fun upsert(progress: FormProgressEntity)

    @Transaction
    suspend fun record(uid: String, wordId: Int, results: Map<Form, Boolean>, now: Long) {
        results.forEach { (form, right) -> upsert(FormRules.record(get(uid, form.id), uid, form, wordId, right, now)) }
    }
}
