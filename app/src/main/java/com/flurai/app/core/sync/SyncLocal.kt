package com.flurai.app.core.sync

import com.flurai.app.core.activity.StudyDayDao
import com.flurai.app.core.activity.StudyDayEntity
import com.flurai.app.core.course.CourseProgressDao
import com.flurai.app.core.course.CourseProgressEntity
import com.flurai.app.core.grammar.GrammarProgressDao
import com.flurai.app.core.grammar.GrammarProgressEntity
import com.flurai.app.core.quiz.TestResultDao
import com.flurai.app.core.quiz.TestResultEntity
import com.flurai.app.core.study.CardEntity
import com.flurai.app.core.study.CardKind
import com.flurai.app.core.study.CustomWordDao
import com.flurai.app.core.study.CustomWordEntity
import com.flurai.app.core.study.DeckDao
import com.flurai.app.core.study.DeckEntity
import com.flurai.app.core.forms.FormProgressDao
import com.flurai.app.core.forms.FormProgressEntity
import com.flurai.app.core.study.ItemNoteDao
import com.flurai.app.core.study.ItemNoteEntity
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.video.CustomChannelDao
import com.flurai.app.core.video.CustomChannelEntity
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * What the sync engine reads and writes on this phone: plain lookups and writes with no rules.
 * Which rows count as changed, and which copy wins, are decided by the engine, so they are tested
 * once. The "since" reads only narrow what is loaded: they return at least the rows changed after
 * that time and may return more (the in-memory copy returns everything). [RoomSyncLocal] in the app, an in-memory copy in tests.
 */
interface SyncLocal {
    suspend fun cardsSince(uid: String, since: Long): List<CardEntity>
    suspend fun card(uid: String, type: ItemType, id: Int, kind: CardKind): CardEntity?
    suspend fun upsertCard(card: CardEntity)

    suspend fun days(uid: String): List<StudyDayEntity>
    suspend fun day(uid: String, day: Long): StudyDayEntity?
    suspend fun upsertDay(day: StudyDayEntity)

    suspend fun testsSince(uid: String, since: Long): List<TestResultEntity>
    suspend fun hasTest(uid: String, type: String, takenAt: Long): Boolean
    suspend fun insertTest(result: TestResultEntity)

    suspend fun grammarSince(uid: String, since: Long): List<GrammarProgressEntity>
    suspend fun grammar(uid: String, id: Int): GrammarProgressEntity?
    suspend fun upsertGrammar(progress: GrammarProgressEntity)

    suspend fun courseSince(uid: String, since: Long): List<CourseProgressEntity>
    suspend fun course(uid: String, lessonId: Int): CourseProgressEntity?
    suspend fun upsertCourse(progress: CourseProgressEntity)

    suspend fun channels(uid: String): List<CustomChannelEntity>

    /** Makes [channels] the whole list of [uid]. */
    suspend fun replaceChannels(uid: String, channels: List<CustomChannelEntity>)

    suspend fun decks(uid: String): List<DeckEntity>
    suspend fun deckWordIds(deckId: Long): List<Int>

    /** Makes [decks] (each with its word ids) the whole list of [uid]. */
    suspend fun replaceDecks(uid: String, decks: List<Pair<DeckEntity, List<Int>>>)

    /** Makes [uid]'s deck with [deck]'s key exactly [deck] with [words], adding it when missing. */
    suspend fun putDeck(uid: String, deck: DeckEntity, words: List<Int>)

    suspend fun deleteDeck(uid: String, key: String)

    suspend fun customWordsSince(uid: String, since: Long): List<CustomWordEntity>
    suspend fun customWord(uid: String, id: Int): CustomWordEntity?
    suspend fun upsertCustomWord(word: CustomWordEntity)

    suspend fun notesSince(uid: String, since: Long): List<ItemNoteEntity>
    suspend fun note(uid: String, type: ItemType, id: Int): ItemNoteEntity?
    suspend fun upsertNote(note: ItemNoteEntity)

    suspend fun formsSince(uid: String, since: Long): List<FormProgressEntity>
    suspend fun form(uid: String, form: String): FormProgressEntity?
    suspend fun upsertForm(progress: FormProgressEntity)
}

/** [SyncLocal] on the user database. */
class RoomSyncLocal @Inject constructor(
    private val sync: SyncDao,
    private val studyDays: StudyDayDao,
    private val testResults: TestResultDao,
    private val grammarProgress: GrammarProgressDao,
    private val courseProgress: CourseProgressDao,
    private val customChannels: CustomChannelDao,
    private val deckDao: DeckDao,
    private val customWords: CustomWordDao,
    private val notes: ItemNoteDao,
    private val forms: FormProgressDao,
) : SyncLocal {
    override suspend fun cardsSince(uid: String, since: Long) = sync.cardsSince(uid, since)
    override suspend fun card(uid: String, type: ItemType, id: Int, kind: CardKind) = sync.card(uid, type, id, kind)
    override suspend fun upsertCard(card: CardEntity) = sync.upsertCard(card)

    override suspend fun days(uid: String) = studyDays.all(uid)
    override suspend fun day(uid: String, day: Long) = sync.day(uid, day)
    override suspend fun upsertDay(day: StudyDayEntity) = sync.upsertDay(day)

    override suspend fun testsSince(uid: String, since: Long) = sync.testsSince(uid, since)
    override suspend fun hasTest(uid: String, type: String, takenAt: Long) = sync.testCount(uid, type, takenAt) > 0
    override suspend fun insertTest(result: TestResultEntity) = testResults.insert(result)

    override suspend fun grammarSince(uid: String, since: Long) = sync.grammarSince(uid, since)
    override suspend fun grammar(uid: String, id: Int) = grammarProgress.get(uid, id)
    override suspend fun upsertGrammar(progress: GrammarProgressEntity) = grammarProgress.upsert(progress)

    override suspend fun courseSince(uid: String, since: Long) = sync.courseSince(uid, since)
    override suspend fun course(uid: String, lessonId: Int) = courseProgress.get(uid, lessonId)
    override suspend fun upsertCourse(progress: CourseProgressEntity) = courseProgress.upsert(progress)

    override suspend fun channels(uid: String) = sync.channels(uid)
    override suspend fun replaceChannels(uid: String, channels: List<CustomChannelEntity>) = customChannels.replaceAll(uid, channels)

    override suspend fun decks(uid: String) = deckDao.decksNow(uid)
    override suspend fun deckWordIds(deckId: Long) = deckDao.wordIds(deckId)
    override suspend fun replaceDecks(uid: String, decks: List<Pair<DeckEntity, List<Int>>>) = deckDao.replaceAll(uid, decks)
    override suspend fun putDeck(uid: String, deck: DeckEntity, words: List<Int>) = deckDao.put(uid, deck, words)
    override suspend fun deleteDeck(uid: String, key: String) = deckDao.deleteByKey(uid, key)

    override suspend fun customWordsSince(uid: String, since: Long) = customWords.since(uid, since)
    override suspend fun customWord(uid: String, id: Int) = customWords.get(uid, id)
    override suspend fun upsertCustomWord(word: CustomWordEntity) = customWords.upsert(word)

    override suspend fun notesSince(uid: String, since: Long) = notes.since(uid, since)
    override suspend fun note(uid: String, type: ItemType, id: Int) = notes.flow(uid, type, id).first()
    override suspend fun upsertNote(note: ItemNoteEntity) = notes.upsert(note)

    override suspend fun formsSince(uid: String, since: Long) = forms.since(uid, since)
    override suspend fun form(uid: String, form: String) = forms.get(uid, form)
    override suspend fun upsertForm(progress: FormProgressEntity) = forms.upsert(progress)
}
