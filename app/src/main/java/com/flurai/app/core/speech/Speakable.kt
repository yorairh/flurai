package com.flurai.app.core.speech

/**
 * The text as it should be read aloud. Word-list entries mark where other words go with ～ and put what
 * usually comes with them in brackets: (かさを～) さす is read かさをさす, ～(に) よると is read によると.
 * The marks, and the spaces the lists put around them, are never spoken.
 */
fun speakable(text: String): String =
    text.filterNot { it in SILENT_MARKS || it.isWhitespace() }

private const val SILENT_MARKS = "～〜()（）"
