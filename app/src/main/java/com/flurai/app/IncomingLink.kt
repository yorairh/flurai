package com.flurai.app

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow

/** A screen of the app that something outside it (the widget, the lookup sheet) asks to open. */
sealed interface AppLink {
    /** Today's flashcards. */
    data object Study : AppLink
    data class Word(val id: Int) : AppLink
}

/** The link the app was opened with, waiting for the app shell to go there once the learner is signed in. */
object IncomingLink {
    private const val ACTION_STUDY = "com.flurai.app.action.STUDY"
    private const val ACTION_WORD = "com.flurai.app.action.WORD"
    private const val EXTRA_WORD = "word"

    val link = MutableStateFlow<AppLink?>(null)

    fun take(intent: Intent?) {
        link.value = when (intent?.action) {
            ACTION_STUDY -> AppLink.Study
            ACTION_WORD -> intent.getIntExtra(EXTRA_WORD, 0).takeIf { it != 0 }?.let { AppLink.Word(it) }
            else -> null
        } ?: return
    }

    fun intent(context: Context, link: AppLink): Intent =
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            when (link) {
                AppLink.Study -> action = ACTION_STUDY
                is AppLink.Word -> { action = ACTION_WORD; putExtra(EXTRA_WORD, link.id) }
            }
        }
}
