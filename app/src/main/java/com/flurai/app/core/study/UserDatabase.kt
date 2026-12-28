package com.flurai.app.core.study

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.flurai.app.core.activity.StudyDayDao
import com.flurai.app.core.activity.StudyDayEntity
import com.flurai.app.core.course.CourseProgressDao
import com.flurai.app.core.course.CourseProgressEntity
import com.flurai.app.core.grammar.GrammarProgressDao
import com.flurai.app.core.grammar.GrammarProgressEntity
import com.flurai.app.core.quiz.TestResultDao
import com.flurai.app.core.video.CustomChannelDao
import com.flurai.app.core.video.CustomChannelEntity
import com.flurai.app.core.quiz.TestResultEntity
import kotlinx.coroutines.flow.Flow

/**
 * The learner's own data (cards, review history). Separate from the read-only ContentDatabase so
 * a content update never touches progress. Schema changes here need real migrations.
 */
@Database(entities = [CardEntity::class, ReviewLogEntity::class, StudyDayEntity::class, TestResultEntity::class, GrammarProgressEntity::class, CustomChannelEntity::class, DeckEntity::class, DeckWordEntity::class, CourseProgressEntity::class, CustomWordEntity::class, ItemNoteEntity::class, com.flurai.app.core.forms.FormProgressEntity::class], version = 10, exportSchema = true)
abstract class UserDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao
    abstract fun wordMergeDao(): WordMergeDao
    abstract fun studyDayDao(): StudyDayDao
    abstract fun testResultDao(): TestResultDao
    abstract fun grammarProgressDao(): GrammarProgressDao
    abstract fun customChannelDao(): CustomChannelDao
    abstract fun deckDao(): DeckDao
    abstract fun customWordDao(): CustomWordDao
    abstract fun itemNoteDao(): ItemNoteDao
    abstract fun formProgressDao(): com.flurai.app.core.forms.FormProgressDao
    abstract fun courseProgressDao(): CourseProgressDao
    abstract fun accountDao(): com.flurai.app.core.account.AccountDao
    abstract fun syncDao(): com.flurai.app.core.sync.SyncDao
}

/** 9 → 10: progress per word form ([com.flurai.app.core.forms.FormProgressEntity]). */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `form_progress` (`uid` TEXT NOT NULL, `form` TEXT NOT NULL, `correct` INTEGER NOT NULL, " +
                "`wrong` INTEGER NOT NULL, `recent` TEXT NOT NULL, `last_at` INTEGER NOT NULL, PRIMARY KEY(`uid`, `form`))",
        )
    }
}

/** 8 → 9: the learner's own notes and example sentences ([ItemNoteEntity]). */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `item_note` (`uid` TEXT NOT NULL, `item_type` TEXT NOT NULL, `item_id` INTEGER NOT NULL, " +
                "`note` TEXT NOT NULL, `examples` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, " +
                "PRIMARY KEY(`uid`, `item_type`, `item_id`))",
        )
    }
}

/**
 * 7 → 8: decks get a lasting [DeckEntity.key] (the same on every phone for an existing deck, see
 * [legacyDeckKey]) and a [DeckEntity.source]; the learner's own words ([CustomWordEntity]).
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `deck` ADD COLUMN `key` TEXT NOT NULL DEFAULT ''")
        connection.execSQL("ALTER TABLE `deck` ADD COLUMN `source` TEXT")
        val keys = mutableListOf<Triple<Long, String, String>>()
        connection.prepare("SELECT `id`, `uid`, `name`, `created_at` FROM `deck`").use { row ->
            while (row.step()) keys += Triple(row.getLong(0), row.getText(1), legacyDeckKey(row.getText(2), row.getLong(3)))
        }
        val used = HashSet<Pair<String, String>>()
        connection.prepare("UPDATE `deck` SET `key` = ? WHERE `id` = ?").use { update ->
            for ((id, uid, derived) in keys) {
                // Two decks of one account with the same name and creation time stay apart.
                val key = if (used.add(uid to derived)) derived else newDeckKey()
                update.bindText(1, key)
                update.bindLong(2, id)
                update.step()
                update.reset()
            }
        }
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_deck_uid_key` ON `deck` (`uid`, `key`)")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_word` (`uid` TEXT NOT NULL, `id` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                "`expression` TEXT NOT NULL, `reading` TEXT NOT NULL, `meaning` TEXT NOT NULL, `anki_guid` TEXT, " +
                "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`uid`, `id`))",
        )
    }
}

/** 6 → 7: progress through the grammar course. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `course_progress` (`uid` TEXT NOT NULL, `lesson_id` INTEGER NOT NULL, " +
                "`best_correct` INTEGER NOT NULL, `best_total` INTEGER NOT NULL, `passed_at` INTEGER, " +
                "`attempts` INTEGER NOT NULL, `missed` TEXT NOT NULL, `last_at` INTEGER NOT NULL, " +
                "PRIMARY KEY(`uid`, `lesson_id`))",
        )
    }
}

/** 5 → 6: the learner's own word decks. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `deck` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`uid` TEXT NOT NULL, `name` TEXT NOT NULL, `created_at` INTEGER NOT NULL)",
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `deck_word` (`deck_id` INTEGER NOT NULL, `word_id` INTEGER NOT NULL, " +
                "`added_at` INTEGER NOT NULL, PRIMARY KEY(`deck_id`, `word_id`))",
        )
    }
}

/** 4 → 5: channels the learner added. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_channel` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`uid` TEXT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `level` INTEGER NOT NULL, " +
                "`added_at` INTEGER NOT NULL)",
        )
    }
}

/** 3 → 4: how well each grammar point is known. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `grammar_progress` (`uid` TEXT NOT NULL, `grammar_id` INTEGER NOT NULL, " +
                "`correct` INTEGER NOT NULL, `wrong` INTEGER NOT NULL, `last_correct` INTEGER NOT NULL, " +
                "`last_at` INTEGER NOT NULL, PRIMARY KEY(`uid`, `grammar_id`))",
        )
    }
}

/** 2 → 3: test results (placement, checkpoints, quick quizzes). */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `test_result` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`uid` TEXT NOT NULL, `type` TEXT NOT NULL, `level` INTEGER, `correct` INTEGER NOT NULL, " +
                "`total` INTEGER NOT NULL, `taken_at` INTEGER NOT NULL)",
        )
    }
}

/** 1 → 2: daily study time (streaks). */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `study_day` (`uid` TEXT NOT NULL, `day` INTEGER NOT NULL, " +
                "`seconds` INTEGER NOT NULL, `reviews` INTEGER NOT NULL, PRIMARY KEY(`uid`, `day`))",
        )
    }
}

data class ItemRef(
    val itemType: ItemType,
    val itemId: Int,
)

@Dao
interface StudyDao {
    /**
     * Cards to study before [until] (the end of the study day, exclusive: a card unlocked "for tomorrow"
     * is due exactly then and must not count today): not suspended, not buried.
     */
    @Query(
        """
        SELECT * FROM card
        WHERE uid = :uid AND due < :until AND NOT suspended AND (buried_until IS NULL OR buried_until <= :now)
            AND (:listening OR kind != 'Listening')
        ORDER BY due
        """,
    )
    suspend fun dueCards(uid: String, until: Long, now: Long, listening: Boolean): List<CardEntity>

    /** Cards to review: due and answered before (a card added by hand and never answered is "new", see [unstartedCount]). */
    @Query(
        """
        SELECT COUNT(*) FROM card
        WHERE uid = :uid AND due < :until AND reps > 0 AND NOT suspended AND (buried_until IS NULL OR buried_until <= :now)
            AND (:listening OR kind != 'Listening')
        """,
    )
    fun dueCount(uid: String, until: Long, now: Long, listening: Boolean): Flow<Int>

    /** Cards that exist but were never answered (a word added from its page, Reading or Media). They count as new, not as reviews. */
    @Query(
        """
        SELECT COUNT(*) FROM card
        WHERE uid = :uid AND due < :until AND reps = 0 AND NOT suspended AND (buried_until IS NULL OR buried_until <= :now)
            AND (:listening OR kind != 'Listening')
        """,
    )
    fun unstartedCount(uid: String, until: Long, now: Long, listening: Boolean): Flow<Int>

    /** Items that already have a card of any kind (so they aren't introduced again). */
    @Query("SELECT DISTINCT item_type AS itemType, item_id AS itemId FROM card WHERE uid = :uid")
    suspend fun introducedItems(uid: String): List<ItemRef>

    @Query("SELECT DISTINCT item_type AS itemType, item_id AS itemId FROM card WHERE uid = :uid")
    fun introducedItemsFlow(uid: String): Flow<List<ItemRef>>

    /**
     * New items first studied in a session since [since] (counts against the daily new-card limit).
     * A first answer is logged with state_before 0. A word the learner added by hand already has
     * a card by then, so it never counts: picking a word yourself doesn't use up the allowance.
     */
    @Query("SELECT COUNT(*) FROM review_log WHERE uid = :uid AND kind = 'Recognition' AND state_before = 0 AND reviewed_at >= :since")
    fun introducedSince(uid: String, since: Long): Flow<Int>

    /** The items counted by [introducedSince], to tell which source of the daily plan each came from. */
    @Query("SELECT DISTINCT item_type AS itemType, item_id AS itemId FROM review_log WHERE uid = :uid AND kind = 'Recognition' AND state_before = 0 AND reviewed_at >= :since")
    suspend fun introducedItemsSince(uid: String, since: Long): List<ItemRef>

    @Query("SELECT * FROM card WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId ORDER BY kind")
    fun cardsForItem(uid: String, itemType: ItemType, itemId: Int): Flow<List<CardEntity>>

    /** Every card of the user, for progress statistics. */
    @Query("SELECT * FROM card WHERE uid = :uid")
    fun allCards(uid: String): Flow<List<CardEntity>>

    @Upsert
    suspend fun upsertCard(card: CardEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCardIfAbsent(card: CardEntity)

    @Insert
    suspend fun insertLog(log: ReviewLogEntity)

    @Transaction
    suspend fun recordReview(updated: CardEntity, log: ReviewLogEntity, unlocked: List<CardEntity>) {
        upsertCard(updated)
        insertLog(log)
        unlocked.forEach { insertCardIfAbsent(it) }
    }

    @Query("UPDATE card SET suspended = :suspended WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId")
    suspend fun setSuspended(uid: String, itemType: ItemType, itemId: Int, suspended: Boolean)

    @Query("UPDATE card SET buried_until = :until WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId")
    suspend fun bury(uid: String, itemType: ItemType, itemId: Int, until: Long)

    /** Forget an item: its cards go, so it's introduced again as new. Review history is kept. */
    @Query("DELETE FROM card WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId")
    suspend fun resetItem(uid: String, itemType: ItemType, itemId: Int)

    @Query("DELETE FROM review_log WHERE uid = :uid AND item_type = :itemType AND item_id = :itemId AND kind = :kind AND reviewed_at = :reviewedAt")
    suspend fun deleteLog(uid: String, itemType: ItemType, itemId: Int, kind: CardKind, reviewedAt: Long)

    /**
     * Puts an item's cards back exactly as they were ([before]; cards made since, such as an unlocked Production
     * card, go) and removes the answer given at [answeredAt] (null: it was hidden or suspended, not answered).
     */
    @Transaction
    suspend fun undo(uid: String, item: ItemRef, before: List<CardEntity>, kind: CardKind, answeredAt: Long?) {
        resetItem(uid, item.itemType, item.itemId)
        before.forEach { upsertCard(it) }
        if (answeredAt != null) deleteLog(uid, item.itemType, item.itemId, kind, answeredAt)
    }
}

/** Merging a dictionary word into the built-in word it became (see WordMerger). Covers every user on the phone. */
@Dao
interface WordMergeDao {
    @Upsert
    suspend fun upsertCard(card: CardEntity)

    /** Word ids at or above [start] that some card, of any user, refers to. */
    @Query("SELECT DISTINCT item_id FROM card WHERE item_type = 'Word' AND item_id >= :start")
    suspend fun cardWordIdsFrom(start: Int): List<Int>

    /** Word ids at or above [start] that some deck holds. */
    @Query("SELECT DISTINCT word_id FROM deck_word WHERE word_id >= :start")
    suspend fun deckWordIdsFrom(start: Int): List<Int>

    /** Word ids at or above [start] that some learner wrote a note about. */
    @Query("SELECT DISTINCT item_id FROM item_note WHERE item_type = 'Word' AND item_id >= :start")
    suspend fun noteWordIdsFrom(start: Int): List<Int>

    @Query("SELECT * FROM item_note WHERE item_type = 'Word' AND item_id = :id")
    suspend fun wordNotesOfAllUsers(id: Int): List<ItemNoteEntity>

    @Query("DELETE FROM item_note WHERE item_type = 'Word' AND item_id = :id")
    suspend fun deleteWordNotesOfAllUsers(id: Int)

    @Upsert
    suspend fun upsertNote(note: ItemNoteEntity)

    @Query("SELECT * FROM card WHERE item_type = 'Word' AND item_id = :id")
    suspend fun wordCardsOfAllUsers(id: Int): List<CardEntity>

    @Query("SELECT * FROM card WHERE uid = :uid AND item_type = 'Word' AND item_id = :id AND kind = :kind")
    suspend fun wordCard(uid: String, id: Int, kind: CardKind): CardEntity?

    @Query("DELETE FROM card WHERE item_type = 'Word' AND item_id = :id")
    suspend fun deleteWordCardsOfAllUsers(id: Int)

    @Query("UPDATE review_log SET item_id = :to WHERE item_type = 'Word' AND item_id = :from")
    suspend fun moveWordLogs(from: Int, to: Int)

    @Query("UPDATE OR IGNORE deck_word SET word_id = :to WHERE word_id = :from")
    suspend fun moveDeckWord(from: Int, to: Int)

    @Query("DELETE FROM deck_word WHERE word_id = :id")
    suspend fun deleteDeckWord(id: Int)

    /**
     * Makes word [from] word [to] everywhere: cards (where both exist, the one with more reviews is kept,
     * the newer on a tie), review history, deck lists and the learner's notes (both are kept, as one).
     */
    @Transaction
    suspend fun mergeWord(from: Int, to: Int) {
        for (card in wordCardsOfAllUsers(from)) {
            val existing = wordCard(card.uid, to, card.kind)
            val keepMoved = existing == null || card.reps > existing.reps ||
                (card.reps == existing.reps && (card.lastReview ?: card.createdAt) > (existing.lastReview ?: existing.createdAt))
            if (keepMoved) upsertCard(card.copy(itemId = to))
        }
        deleteWordCardsOfAllUsers(from)
        moveWordLogs(from, to)
        moveDeckWord(from, to)
        deleteDeckWord(from)
        val notes = wordNotesOfAllUsers(to).associateBy { it.uid }
        for (note in wordNotesOfAllUsers(from)) {
            val moved = note.copy(itemId = to)
            upsertNote(notes[note.uid]?.let { joinNotes(it, moved) } ?: moved)
        }
        deleteWordNotesOfAllUsers(from)
    }
}
