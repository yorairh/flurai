package com.flurai.app.ui.reading

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.dictionary.levelLabel
import com.flurai.app.core.quiz.firstGloss
import com.flurai.app.ui.components.WordExpression
import com.flurai.app.ui.components.wordHasRuby
import com.flurai.app.ui.theme.japanese

/** A word looked up while reading: its meanings, level, "Add to flashcards" and a link to its full page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WordSheet(word: WordEntity, added: Boolean, onAdd: () -> Unit, onDetails: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WordExpression(word, MaterialTheme.typography.displaySmall.japanese())
            if (word.reading != word.expression && !wordHasRuby(word)) Text(word.reading, style = MaterialTheme.typography.titleLarge.japanese())
            Text(word.meanings, style = MaterialTheme.typography.bodyLarge)
            Text(word.levelLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Button(onClick = onAdd, enabled = !added, modifier = Modifier.fillMaxWidth()) {
                Text(if (added) "Added to flashcards" else "Add to flashcards")
            }
            TextButton(onClick = onDetails, modifier = Modifier.fillMaxWidth()) { Text("Full details and examples") }
        }
    }
}

/**
 * The bubble a long press on a word shows, just above the word ([anchor], window coordinates; below it when there
 * is no room): the word, its reading, its first meaning and its level. Tapping it opens [onMore]; a tap elsewhere
 * closes it.
 */
@Composable
internal fun WordBubble(word: WordEntity, anchor: Rect, onMore: () -> Unit, onDismiss: () -> Unit) {
    val position = object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            val gap = 8
            val x = (anchor.center.x - popupContentSize.width / 2f).toInt().coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width))
            val above = anchor.top.toInt() - popupContentSize.height - gap
            val y = if (above >= 0) above else anchor.bottom.toInt() + gap
            return IntOffset(x, y)
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Surface(
            onClick = onMore,
            shape = RoundedCornerShape(16.dp),
            // Follows the theme (dark in dark mode); the outline keeps it apart from the page and the pictures.
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 280.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                WordExpression(word, MaterialTheme.typography.titleLarge.japanese())
                if (word.reading != word.expression && !wordHasRuby(word)) Text(word.reading, style = MaterialTheme.typography.bodyLarge.japanese())
                Text(firstGloss(word.meanings), style = MaterialTheme.typography.bodyLarge)
                Text("${word.levelLabel} · tap for more", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
