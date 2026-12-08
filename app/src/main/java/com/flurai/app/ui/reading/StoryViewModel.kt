package com.flurai.app.ui.reading

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.flurai.app.core.activity.SettingsRepository
import com.flurai.app.core.activity.StudyActivityRepository
import com.flurai.app.core.activity.StudyClock
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.reading.RubyPart
import com.flurai.app.core.reading.Token
import com.flurai.app.core.reading.parseRuby
import com.flurai.app.core.reading.rubyPartsOf
import com.flurai.app.core.story.Story
import com.flurai.app.core.story.DownloadState
import com.flurai.app.core.story.StoryAudio
import com.flurai.app.core.story.StoryDownloads
import com.flurai.app.core.story.StoryRepository
import com.flurai.app.core.story.pageTokens
import com.flurai.app.core.study.ItemRef
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.study.StudyRepository
import com.flurai.app.ui.StoryRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/** One page of the story as drawn: its words for look-up and its furigana parts. */
data class StoryLine(val tokens: List<Token>, val parts: List<RubyPart>)

data class StoryUiState(
    val loading: Boolean = true,
    val story: Story? = null,
    /** One per page of [story], in order. */
    val lines: List<StoryLine> = emptyList(),
    val showFurigana: Boolean = true,
    val showEnglish: Boolean = false,
    /** The pager page whose narration is playing (0 is the cover), or null. */
    val playing: Int? = null,
    /** True while "Play all" reads page after page. */
    val playingAll: Boolean = false,
    /** The word of the long-press bubble, and where it is on screen. */
    val bubble: Pair<WordEntity, androidx.compose.ui.geometry.Rect>? = null,
    /** The word of the full word sheet. */
    val selected: WordEntity? = null,
    val addedWordIds: Set<Int> = emptySet(),
    /** Whether the story's pictures and narration are on the phone; without them the reader shows the text only. */
    val media: DownloadState = DownloadState.NotDownloaded,
) {
    val mediaReady: Boolean get() = media == DownloadState.Downloaded
}

@HiltViewModel
class StoryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auth: AuthRepository,
    private val stories: StoryRepository,
    private val settings: SettingsRepository,
    private val study: StudyRepository,
    private val audio: StoryAudio,
    private val downloads: StoryDownloads,
    activity: StudyActivityRepository,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<StoryRoute>().id
    private val _state = MutableStateFlow(StoryUiState())
    val state: StateFlow<StoryUiState> = _state

    /** Reading a story counts as study time: turning a page, looking up a word or listening keeps the clock going. */
    val clock = StudyClock(activity, { auth.uid })

    init {
        clock.start()
        viewModelScope.launch {
            val furigana = auth.uid?.let { settings.settings(it).first().showFurigana } ?: true
            val story = stories.story(id)
            if (story == null) {
                _state.update { it.copy(loading = false, showFurigana = furigana) }
                return@launch
            }
            val words = stories.words(story)
            val lines = story.pages.map { page ->
                val tokens = pageTokens(page, words)
                StoryLine(tokens, page.ruby?.let(::parseRuby) ?: rubyPartsOf(tokens))
            }
            _state.update { it.copy(loading = false, story = story, lines = lines, showFurigana = furigana) }
            downloads.refresh(listOf(story))
        }
        viewModelScope.launch {
            downloads.states.collect { states ->
                val media = states[id] ?: return@collect
                _state.update { it.copy(media = media) }
                if (media != DownloadState.Downloaded) audio.stop()
            }
        }
    }

    /** A picture of the story, from its downloaded media (null until they are on the phone). */
    fun picture(file: String): java.io.File? {
        val state = _state.value
        val story = state.story ?: return null
        return if (state.mediaReady) downloads.file(story, file) else null
    }

    /** Downloads the pictures and narration (from the reader's banner, when they are missing). */
    fun download() {
        clock.tap()
        _state.value.story?.let(downloads::start)
    }

    /** Deletes the downloaded pictures and narration; the story stays in the list and can be downloaded again. */
    fun deleteDownload() {
        stopAudio()
        _state.value.story?.let(downloads::delete)
    }

    /** The pager moved to [page] (0 is the cover): a narration of another page stops, unless "Play all" turns pages itself. */
    fun pageShown(page: Int) {
        clock.tap()
        val state = _state.value
        if (state.playing != null && state.playing != page && !state.playingAll) stopAudio()
        _state.update { it.copy(bubble = null) }
    }

    fun toggleFurigana() {
        clock.tap()
        _state.update { it.copy(showFurigana = !it.showFurigana) }
    }

    fun toggleEnglish() {
        clock.tap()
        _state.update { it.copy(showEnglish = !it.showEnglish) }
    }

    /** Plays the narration of pager page [page] (0 is the cover), or stops it when it is the one playing. */
    fun playPage(page: Int) {
        clock.tap()
        if (_state.value.playing == page) return stopAudio()
        play(page, all = false, onPage = {})
    }

    /**
     * "Play all": reads from [page] to the end, calling [turnTo] to show each next page as its narration starts.
     * Tapping it again stops.
     */
    fun playAll(page: Int, turnTo: (Int) -> Unit) {
        clock.tap()
        if (_state.value.playingAll) return stopAudio()
        play(page.coerceAtMost(lastPage()), all = true, onPage = turnTo)
    }

    private fun lastPage(): Int = _state.value.story?.pages?.size ?: 0

    private fun play(page: Int, all: Boolean, onPage: (Int) -> Unit) {
        val story = _state.value.story ?: return
        if (!_state.value.mediaReady) return
        val file = if (page == 0) story.cover.audio else story.pages.getOrNull(page - 1)?.audio ?: return
        _state.update { it.copy(playing = page, playingAll = all) }
        onPage(page)
        audio.play(downloads.file(story, file)) {
            clock.tap()
            if (all && page < lastPage()) play(page + 1, all = true, onPage = onPage)
            else _state.update { it.copy(playing = null, playingAll = false) }
        }
    }

    fun stopAudio() {
        audio.stop()
        _state.update { it.copy(playing = null, playingAll = false) }
    }

    fun longPress(word: WordEntity, at: androidx.compose.ui.geometry.Rect) {
        clock.tap()
        _state.update { it.copy(bubble = word to at) }
    }

    fun closeBubble() = _state.update { it.copy(bubble = null) }

    /** Opens the full word sheet ("Add to flashcards", "Full details"); null closes it. */
    fun select(word: WordEntity?) {
        clock.tap()
        _state.update { it.copy(selected = word, bubble = null) }
    }

    fun addToFlashcards(word: WordEntity) {
        clock.tap()
        val uid = auth.uid ?: return
        viewModelScope.launch {
            study.addToStudy(uid, ItemRef(ItemType.Word, word.id), Instant.now())
            _state.update { it.copy(addedWordIds = it.addedWordIds + word.id) }
        }
    }

    override fun onCleared() {
        audio.stop()
        clock.finish()
    }
}
