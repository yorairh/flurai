package com.flurai.app.core.story

import android.media.MediaPlayer
import java.io.File
import javax.inject.Inject

/**
 * Plays a story's recorded narration: one downloaded MP3 per page ([StoryMediaStore]). One clip at a time; a new
 * [play] stops the one playing. [onDone] runs when a clip ends by itself (not when it is stopped).
 */
class StoryAudio @Inject constructor() {
    private var player: MediaPlayer? = null

    fun play(file: File, onDone: () -> Unit = {}) {
        stop()
        val created = runCatching {
            MediaPlayer().apply {
                setDataSource(file.path)
                setOnCompletionListener { stop(); onDone() }
                prepare()
                start()
            }
        }.getOrNull()
        player = created
    }

    fun stop() {
        player?.runCatching { stop() }
        player?.release()
        player = null
    }
}
