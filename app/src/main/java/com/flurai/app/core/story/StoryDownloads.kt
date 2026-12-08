package com.flurai.app.core.story

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether a story's pictures and narration are on the phone. */
sealed interface DownloadState {
    data object NotDownloaded : DownloadState
    data class Downloading(val progress: Float) : DownloadState
    data object Downloaded : DownloadState
    data class Failed(val message: String) : DownloadState
}

/**
 * The download state of every story, by id, for the Stories tab and the reader. Downloads run in their own scope,
 * so leaving the screen does not stop them; one story downloads at most once at a time.
 */
@Singleton
class StoryDownloads @Inject constructor(private val store: StoryMediaStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<Int, DownloadState>>(emptyMap())
    val states: StateFlow<Map<Int, DownloadState>> = _states

    /** Reads from the phone which of [stories] are downloaded (a download in progress keeps its state). */
    fun refresh(stories: List<Story>) {
        scope.launch {
            val found = stories.associate { it.id to if (store.isDownloaded(it)) DownloadState.Downloaded else DownloadState.NotDownloaded }
            _states.update { current ->
                current + found.filterKeys { current[it] !is DownloadState.Downloading }
            }
        }
    }

    fun start(story: Story) {
        if (_states.value[story.id] is DownloadState.Downloading) return
        set(story, DownloadState.Downloading(0f))
        scope.launch {
            var shown = 0f
            val result = runCatching {
                store.download(story) { progress ->
                    // A few dozen updates are plenty for a progress bar.
                    if (progress - shown >= 0.02f) {
                        shown = progress
                        set(story, DownloadState.Downloading(progress))
                    }
                }
            }
            set(
                story,
                result.fold(
                    onSuccess = { DownloadState.Downloaded },
                    onFailure = { DownloadState.Failed(it.message ?: StoryMediaStore.CONNECTION_PROBLEM) },
                ),
            )
        }
    }

    fun delete(story: Story) {
        scope.launch {
            store.delete(story)
            set(story, DownloadState.NotDownloaded)
        }
    }

    fun file(story: Story, name: String) = store.file(story, name)

    private fun set(story: Story, state: DownloadState) = _states.update { it + (story.id to state) }
}
