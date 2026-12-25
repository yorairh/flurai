package com.flurai.app.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import com.flurai.app.core.reading.kanjiAt

/**
 * Japanese text whose kanji can be looked up: a long press on a kanji calls [onKanji] with that one kanji, even inside
 * a word of several. With a null [onKanji] it is a normal `Text`. When this is only a piece of a longer text, [whole]
 * is that text and [start] where the piece begins in it, so 々 finds the kanji it repeats in the piece before.
 */
@Composable
internal fun KanjiPressText(
    text: String,
    style: TextStyle,
    onKanji: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    whole: String = text,
    start: Int = 0,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val haptic = LocalHapticFeedback.current
    val lookUp by rememberUpdatedState(onKanji)
    val pressable = onKanji != null && text.indices.any { kanjiAt(whole, start + it) != null }
    val press = if (!pressable) {
        Modifier
    } else {
        Modifier
            .semantics { customActions = kanjiActions(text) { lookUp?.invoke(it) } }
            .pointerInput(text, whole, start) {
                detectTapGestures(onLongPress = { at ->
                    val index = layout?.let { l -> text.indices.firstOrNull { l.getBoundingBox(it).contains(at) } }
                    index?.let { kanjiAt(whole, start + it) }?.let { kanji ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        lookUp?.invoke(kanji)
                    }
                })
            }
    }
    Text(
        text,
        style = style,
        modifier = modifier.then(press),
        textAlign = textAlign,
        textDecoration = textDecoration,
        maxLines = maxLines,
        softWrap = softWrap,
        onTextLayout = { layout = it },
    )
}

/** The kanji of [text] as screen reader actions, since a screen reader cannot press one character. */
internal fun kanjiActions(text: String, onKanji: (String) -> Unit): List<CustomAccessibilityAction> =
    text.indices.mapNotNull { kanjiAt(text, it) }.distinct()
        .map { kanji -> CustomAccessibilityAction("Look up kanji $kanji") { onKanji(kanji); true } }
