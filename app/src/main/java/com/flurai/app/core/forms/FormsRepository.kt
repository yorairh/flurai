package com.flurai.app.core.forms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.content.FormSentenceEntity
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.prefs.UserKeys
import com.flurai.app.core.profile.StudyProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** The Word forms exercise's data: words and mined sentences, the learner's settings, and progress per form. */
@Singleton
class FormsRepository @Inject constructor(
    private val content: ContentDao,
    private val dao: FormProgressDao,
    private val dataStore: DataStore<Preferences>,
    private val profiles: StudyProfileRepository,
) : FormBackend {
    fun settings(uid: String): Flow<FormSettings> =
        dataStore.data.map { FormSettings.decode(it[key(uid)]) }.distinctUntilChanged()

    suspend fun update(uid: String, change: (FormSettings) -> FormSettings) {
        dataStore.edit { prefs -> prefs[key(uid)] = change(FormSettings.decode(prefs[key(uid)])).encode() }
    }

    /** The level asked about when the learner has not picked one: their own. */
    suspend fun ownLevel(uid: String): Int = profiles.profile(uid).first()?.level?.jlpt ?: 5

    fun progress(uid: String): Flow<Map<Form, FormProgressEntity>> =
        dao.all(uid).map { rows -> rows.mapNotNull { row -> Form.ofId(row.form)?.let { it to row } }.toMap() }

    override suspend fun questions(uid: String): List<FormQuestion> = withContext(Dispatchers.Default) {
        val settings = settings(uid).first()
        val recent = RecentQuestions.decode(dataStore.data.first()[recentKey(uid)])
        val material = formMaterial(content.allWords(), content.formSentences(), settings.jlpt ?: ownLevel(uid))
        FormPicker(material, settings, progress(uid).first(), recent = recent).pick(settings.count)
    }

    override suspend fun record(uid: String, wordId: Int, results: Map<Form, Boolean>) =
        dao.record(uid, wordId, results, Instant.now().toEpochMilli())

    override suspend fun asked(uid: String, question: FormQuestion) {
        dataStore.edit { prefs -> prefs[recentKey(uid)] = (RecentQuestions.decode(prefs[recentKey(uid)]) + question).encode() }
    }

    private fun recentKey(uid: String) = UserKeys.phoneString(uid, "wordFormsRecent")
    private fun key(uid: String) = UserKeys.string(uid, "wordForms")
}

/** The words and sentences no harder than [jlpt] (5 = N5, the easiest). */
internal fun formMaterial(words: List<WordEntity>, sentences: List<FormSentenceEntity>, jlpt: Int): FormMaterial {
    val formWords = words.filter { it.jlpt >= jlpt }.mapNotNull { FormWord.of(it) }
    val byId = formWords.associateBy { it.id }
    // A する noun with a real sentence is a verb for sure; without one it has to look like one (予算 is only a noun).
    val used = sentences.map { it.wordId }.toSet()
    return FormMaterial(
        words = formWords.filter { it.surelyAVerb || it.id in used },
        sentences = sentences.filter { it.jlpt >= jlpt }.mapNotNull { row ->
            val word = byId[row.wordId] ?: return@mapNotNull null
            SentenceItem(word, Form.decode(row.forms), FormSentence(row.id, row.before, row.answer, row.after, row.english, row.jlpt))
        },
    )
}
