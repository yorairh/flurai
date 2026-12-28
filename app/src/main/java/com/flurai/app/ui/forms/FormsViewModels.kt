package com.flurai.app.ui.forms

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.flurai.app.core.activity.StudyActivityRepository
import com.flurai.app.core.activity.StudyClock
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.content.ContentDao
import com.flurai.app.core.forms.Form
import com.flurai.app.core.forms.FormGuide
import com.flurai.app.core.forms.FormProgressEntity
import com.flurai.app.core.forms.FormQuestion
import com.flurai.app.core.forms.FormRound
import com.flurai.app.core.forms.FormRoundState
import com.flurai.app.core.forms.FormSettings
import com.flurai.app.core.forms.FormsRepository
import com.flurai.app.core.forms.formGuide
import com.flurai.app.core.reading.parseRuby
import com.flurai.app.core.speech.JapaneseSpeaker
import com.flurai.app.core.study.ItemRef
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.study.StudyRepository
import com.flurai.app.ui.FormGuideRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class FormsTabState(val settings: FormSettings, val jlpt: Int, val progress: Map<Form, FormProgressEntity>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FormsTabViewModel @Inject constructor(private val auth: AuthRepository, private val forms: FormsRepository) : ViewModel() {
    /** Null until loaded. */
    val state: StateFlow<FormsTabState?> = auth.currentUser.flatMapLatest { user ->
        if (user == null) flowOf(null) else combine(forms.settings(user.uid), forms.progress(user.uid)) { settings, progress ->
            FormsTabState(settings, settings.jlpt ?: forms.ownLevel(user.uid), progress)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(change: (FormSettings) -> FormSettings) {
        val uid = auth.uid ?: return
        viewModelScope.launch { forms.update(uid, change) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FormRoundViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val forms: FormsRepository,
    private val study: StudyRepository,
    activity: StudyActivityRepository,
    val speaker: JapaneseSpeaker,
) : ViewModel() {
    val clock = StudyClock(activity) { auth.uid }
    private val round = MutableStateFlow(newRound())

    val state: StateFlow<FormRoundState> = round.flatMapLatest { it?.state ?: flowOf(FormRoundState()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, FormRoundState())

    /** Whether the word being asked about has a flashcard; null while that is not known. */
    val hasCard: StateFlow<Boolean?> = combine(state.map { it.question?.word?.id }.distinctUntilChanged(), auth.currentUser) { id, user -> id to user?.uid }
        .flatMapLatest { (id, uid) ->
            if (id == null || uid == null) flowOf(null) else study.cardsForItem(uid, ItemRef(ItemType.Word, id)).map { it.isNotEmpty() }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        speaker.start()
        start()
    }

    private fun newRound() = auth.uid?.let { FormRound(it, forms, clock) }

    private fun start() {
        val current = round.value ?: return
        viewModelScope.launch { current.start() }
    }

    fun again() {
        round.value = newRound()
        start()
    }

    fun hint() { round.value?.hint() }
    fun answer(text: String) { viewModelScope.launch { round.value?.answer(text) } }
    fun next() { round.value?.next() }
    fun typed() = clock.tap()

    fun speak(question: FormQuestion, slow: Boolean) {
        clock.tap()
        val sentence = question.sentence
        speaker.speak(if (sentence == null) question.answer.kana else plain(sentence.before) + sentence.answer + plain(sentence.after), slow)
    }

    fun addToFlashcards(wordId: Int) {
        val uid = auth.uid ?: return
        viewModelScope.launch { study.addToStudy(uid, ItemRef(ItemType.Word, wordId), Instant.now()) }
    }

    override fun onCleared() = clock.finish()
}

/** Furigana markup without the readings. */
internal fun plain(markup: String): String = parseRuby(markup).joinToString("") { it.text }

data class GuideLink(val id: Int, val title: String)
data class FormGuideState(val guide: FormGuide, val lessons: List<GuideLink> = emptyList(), val points: List<GuideLink> = emptyList())

@HiltViewModel
class FormGuideViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    auth: AuthRepository,
    activity: StudyActivityRepository,
    content: ContentDao,
) : ViewModel() {
    val clock = StudyClock(activity) { auth.uid }
    private val guide = formGuide(Form.ofId(savedStateHandle.toRoute<FormGuideRoute>().form) ?: Form.Polite)
    private val _state = MutableStateFlow(FormGuideState(guide))
    val state: StateFlow<FormGuideState> = _state

    init {
        clock.start()
        viewModelScope.launch {
            _state.value = FormGuideState(
                guide,
                guide.lessons.mapNotNull { id -> content.courseLesson(id)?.let { GuideLink(id, "Lesson ${it.number}: ${it.title}") } },
                guide.points.mapNotNull { id -> content.grammarPoint(id)?.let { GuideLink(id, it.pattern) } },
            )
        }
    }

    override fun onCleared() = clock.finish()
}
