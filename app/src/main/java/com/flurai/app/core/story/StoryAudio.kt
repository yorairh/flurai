package com.flurai.app.core.story

import android.content.Context
import android.media.MediaPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Plays a story's recorded narration: one MP3 per page in assets/stories/<folder>/. One clip at a time; a new
 * [play] stops the one playing. [onDone] runs when a clip ends by itself (not when it is stopped).
 */
class StoryAudio @Inject constructor(@param:ApplicationContext private val context: Context) {
    private var player: MediaPlayer? = null

    fun play(folder: String, file: String, onDone: () -> Unit = {}) {
        stop()
        val created = runCatching {
            context.assets.openFd("stories/$folder/$file").use { fd ->
                MediaPlayer().apply {
                    setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    setOnCompletionListener { stop(); onDone() }
                    prepare()
                    start()
                }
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
