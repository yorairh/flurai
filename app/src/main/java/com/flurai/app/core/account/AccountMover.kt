package com.flurai.app.core.account

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.flurai.app.core.prefs.UserPreferences
import com.flurai.app.core.study.ItemNoteEntity
import com.flurai.app.core.study.joinNotes
import javax.inject.Inject
import javax.inject.Singleton

data class UidCount(val uid: String, val count: Int)

/** Moves one account's local rows to another account (all user tables). */
@Dao
interface AccountDao {
    @Query("SELECT uid, COUNT(*) AS count FROM card GROUP BY uid")
    suspend fun cardCounts(): List<UidCount>

    @Query("UPDATE OR IGNORE card SET uid = :to WHERE uid = :from")
    suspend fun moveCards(from: String, to: String)

    @Query("DELETE FROM card WHERE uid = :from")
    suspend fun dropCards(from: String)

    @Query("UPDATE review_log SET uid = :to WHERE uid = :from")
    suspend fun moveLogs(from: String, to: String)

    /** Days studied on both accounts keep their larger totals. */
    @Query(
        """
        UPDATE study_day SET
            seconds = MAX(seconds, (SELECT o.seconds FROM study_day o WHERE o.uid = :from AND o.day = study_day.day)),
            reviews = MAX(reviews, (SELECT o.reviews FROM study_day o WHERE o.uid = :from AND o.day = study_day.day))
        WHERE uid = :to AND day IN (SELECT day FROM study_day WHERE uid = :from)
        """,
    )
    suspend fun mergeDays(from: String, to: String)

    @Query("UPDATE OR IGNORE study_day SET uid = :to WHERE uid = :from")
    suspend fun moveDays(from: String, to: String)

    @Query("DELETE FROM study_day WHERE uid = :from")
    suspend fun dropDays(from: String)

    @Query("UPDATE test_result SET uid = :to WHERE uid = :from")
    suspend fun moveTests(from: String, to: String)

    @Query("UPDATE OR IGNORE grammar_progress SET uid = :to WHERE uid = :from")
    suspend fun moveGrammar(from: String, to: String)

    @Query("DELETE FROM grammar_progress WHERE uid = :from")
    suspend fun dropGrammar(from: String)

    @Query("UPDATE OR IGNORE course_progress SET uid = :to WHERE uid = :from")
    suspend fun moveCourse(from: String, to: String)

    @Query("DELETE FROM course_progress WHERE uid = :from")
    suspend fun dropCourse(from: String)

    @Query("UPDATE OR IGNORE form_progress SET uid = :to WHERE uid = :from")
    suspend fun moveForms(from: String, to: String)

    @Query("DELETE FROM form_progress WHERE uid = :from")
    suspend fun dropForms(from: String)

    @Query("UPDATE custom_channel SET uid = :to WHERE uid = :from")
    suspend fun moveChannels(from: String, to: String)

    /** Decks keep their ids, so their words follow without being touched. A deck [to] already has (same key) stays [from]'s copy apart under a new key. */
    @Query("UPDATE deck SET uid = :to, `key` = CASE WHEN `key` IN (SELECT `key` FROM deck WHERE uid = :to) THEN lower(hex(randomblob(16))) ELSE `key` END WHERE uid = :from")
    suspend fun moveDecks(from: String, to: String)

    @Query("DELETE FROM deck_word WHERE deck_id IN (SELECT id FROM deck WHERE uid = :uid)")
    suspend fun dropDeckWords(uid: String)

    @Query("DELETE FROM deck WHERE uid = :uid")
    suspend fun dropDeckRows(uid: String)

    @Query("UPDATE OR IGNORE custom_word SET uid = :to WHERE uid = :from")
    suspend fun moveCustomWords(from: String, to: String)

    @Query("DELETE FROM custom_word WHERE uid = :uid")
    suspend fun dropCustomWords(uid: String)

    @Query("SELECT * FROM item_note WHERE uid = :uid")
    suspend fun notes(uid: String): List<ItemNoteEntity>

    @Upsert
    suspend fun upsertNotes(notes: List<ItemNoteEntity>)

    @Query("UPDATE OR IGNORE item_note SET uid = :to WHERE uid = :from")
    suspend fun moveNotes(from: String, to: String)

    @Query("DELETE FROM item_note WHERE uid = :uid")
    suspend fun dropNotes(uid: String)

    @Query("DELETE FROM review_log WHERE uid = :uid")
    suspend fun dropLogs(uid: String)

    @Query("DELETE FROM test_result WHERE uid = :uid")
    suspend fun dropTests(uid: String)

    @Query("DELETE FROM custom_channel WHERE uid = :uid")
    suspend fun dropChannels(uid: String)

    /** Removes every row of [uid] (account deletion). */
    @Transaction
    suspend fun wipe(uid: String) {
        dropCards(uid); dropLogs(uid); dropDays(uid); dropTests(uid); dropGrammar(uid); dropCourse(uid); dropChannels(uid)
        dropDeckWords(uid); dropDeckRows(uid); dropCustomWords(uid); dropNotes(uid); dropForms(uid)
    }

    /**
     * Everything of [from] becomes [to]'s. Where both have the same card or grammar point, [to]'s
     * own copy is kept; notes on the same word are joined, so nothing the learner wrote is lost.
     */
    @Transaction
    suspend fun move(from: String, to: String) {
        moveCards(from, to); dropCards(from)
        moveLogs(from, to)
        mergeDays(from, to); moveDays(from, to); dropDays(from)
        moveTests(from, to)
        moveGrammar(from, to); dropGrammar(from)
        moveCourse(from, to); dropCourse(from)
        moveForms(from, to); dropForms(from)
        moveChannels(from, to)
        moveDecks(from, to)
        moveCustomWords(from, to); dropCustomWords(from)
        val theirs = notes(to).associateBy { it.itemType to it.itemId }
        upsertNotes(notes(from).mapNotNull { note -> theirs[note.itemType to note.itemId]?.let { joinNotes(it, note) } })
        moveNotes(from, to); dropNotes(from)
    }
}

/** Progress on this phone that belongs to a different account than the signed-in one. */
data class OtherProgress(val uid: String, val cards: Int, val level: String?)

/**
 * Finds and moves study data left on this phone by another account (for example one created with
 * a mistyped email): database rows through [AccountDao], settings through [UserPreferences].
 */
@Singleton
class AccountMover @Inject constructor(
    private val dao: AccountDao,
    private val prefs: UserPreferences,
) {
    suspend fun otherProgress(currentUid: String): List<OtherProgress> {
        val levels = prefs.levelsByUid()
        val cards = dao.cardCounts().associate { it.uid to it.count }
        return (levels.keys + cards.keys).filter { it != currentUid }.distinct()
            .map { OtherProgress(it, cards[it] ?: 0, levels[it]) }
            .filter { it.cards > 0 || it.level != null }
            .sortedByDescending { it.cards }
    }

    /** Deletes everything this phone holds for [uid]: database rows and settings. */
    suspend fun wipe(uid: String) {
        dao.wipe(uid)
        prefs.wipe(uid)
    }

    /** Moves [from]'s data to [to]; [to]'s profile and settings are replaced by [from]'s. */
    suspend fun move(from: String, to: String) {
        dao.move(from, to)
        prefs.move(from, to)
    }
}
