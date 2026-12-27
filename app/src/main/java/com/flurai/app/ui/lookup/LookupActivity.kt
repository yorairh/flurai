package com.flurai.app.ui.lookup

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.flurai.app.AppLink
import com.flurai.app.IncomingLink
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.dictionary.LookupMatch
import com.flurai.app.core.dictionary.LookupPiece
import com.flurai.app.core.dictionary.TextLookup
import com.flurai.app.core.dictionary.levelLabel
import com.flurai.app.core.speech.JapaneseSpeaker
import com.flurai.app.core.study.ItemRef
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.study.StudyRepository
import com.flurai.app.ui.components.FuriganaViewModel
import com.flurai.app.ui.components.LocalFurigana
import com.flurai.app.ui.components.WordExpression
import com.flurai.app.ui.components.wordHasRuby
import com.flurai.app.ui.theme.FluRaiTheme
import com.flurai.app.ui.theme.japanese
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/**
 * "Look up in FluRai": the entry other apps show for selected text (and "Share" for text). A sheet over that
 * app with the text split into words; closing it goes straight back to reading.
 */
@AndroidEntryPoint
class LookupActivity : ComponentActivity() {
    private val viewModel: LookupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val extra = if (intent.action == Intent.ACTION_SEND) Intent.EXTRA_TEXT else Intent.EXTRA_PROCESS_TEXT
        val text = intent.getCharSequenceExtra(extra)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return finish()
        viewModel.lookUp(text)
        setContent {
            FluRaiTheme {
                val furigana: FuriganaViewModel = hiltViewModel()
                val show by furigana.showFurigana.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalFurigana provides show) {
                    LookupSheet(
                        viewModel,
                        onOpenWord = { startActivity(IncomingLink.intent(this, AppLink.Word(it))); finish() },
                        onDismiss = ::finish,
                    )
                }
            }
        }
    }
}

data class LookupState(
    /** Null while looking up. */
    val pieces: List<LookupPiece>? = null,
    /** Index of the piece whose meanings are shown. */
    val selected: Int = -1,
    /** Words that already have a flashcard. */
    val added: Set<Int> = emptySet(),
    val signedIn: Boolean = false,
)

@HiltViewModel
class LookupViewModel @Inject constructor(
    private val lookup: TextLookup,
    private val auth: AuthRepository,
    private val study: StudyRepository,
    private val speaker: JapaneseSpeaker,
) : ViewModel() {
    private val _state = MutableStateFlow(LookupState())
    val state: StateFlow<LookupState> = _state.asStateFlow()
    private var text: String? = null

    fun lookUp(text: String) {
        if (text == this.text) return // the phone was turned
        this.text = text
        speaker.start()
        viewModelScope.launch {
            val uid = auth.uid
            val added = uid?.let { study.startedWordIds(it) }.orEmpty()
            val pieces = lookup.lookUp(text)
            _state.value = LookupState(pieces, pieces.indexOfFirst { it.matches.isNotEmpty() }, added, signedIn = uid != null)
        }
    }

    fun select(index: Int) = _state.update { it.copy(selected = index) }

    fun speak(match: LookupMatch) = speaker.speak(match.word.reading)

    fun add(match: LookupMatch) {
        val uid = auth.uid ?: return
        viewModelScope.launch {
            study.addToStudy(uid, ItemRef(ItemType.Word, match.word.id), Instant.now())
            _state.update { it.copy(added = it.added + match.word.id) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LookupSheet(viewModel: LookupViewModel, onOpenWord: (Int) -> Unit, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 200.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val pieces = state.pieces
            if (pieces == null) {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            val matches = pieces.getOrNull(state.selected)?.matches.orEmpty()
            if (matches.isEmpty()) {
                Text("No words found in this text.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            // One word needs no text to choose from.
            if (pieces.count { it.matches.isNotEmpty() } > 1) {
                FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    pieces.forEachIndexed { i, piece ->
                        val style = MaterialTheme.typography.titleLarge.japanese()
                        if (piece.matches.isEmpty()) {
                            Text(piece.text, style = style, modifier = Modifier.padding(vertical = 4.dp))
                        } else {
                            Surface(
                                onClick = { viewModel.select(i) },
                                shape = MaterialTheme.shapes.small,
                                color = if (i == state.selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            ) { Text(piece.text, style = style, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) }
                        }
                    }
                }
                HorizontalDivider()
            }
            val best = matches.first()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    WordExpression(best.word, MaterialTheme.typography.displaySmall.japanese())
                    if (best.word.reading != best.word.expression && !wordHasRuby(best.word)) {
                        Text(best.word.reading, style = MaterialTheme.typography.titleLarge.japanese(), color = MaterialTheme.colorScheme.secondary)
                    }
                }
                FilledTonalIconButton(onClick = { viewModel.speak(best) }) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play audio") }
            }
            if (best.forms.isNotEmpty()) {
                Text("Form: ${best.forms.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.primary)
            }
            Text(best.word.meanings, style = MaterialTheme.typography.bodyLarge)
            Text(best.word.levelLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.signedIn) {
                val added = best.word.id in state.added
                Button(onClick = { viewModel.add(best) }, enabled = !added, modifier = Modifier.fillMaxWidth()) {
                    Text(if (added) "In your flashcards" else "Add to flashcards")
                }
            }
            TextButton(onClick = { onOpenWord(best.word.id) }, modifier = Modifier.fillMaxWidth()) { Text("Open in FluRai") }
            if (matches.size > 1) {
                Text("It could also be", style = MaterialTheme.typography.titleSmall)
                matches.drop(1).forEach { match ->
                    Column(Modifier.fillMaxWidth().clickable { onOpenWord(match.word.id) }.padding(vertical = 6.dp)) {
                        val reading = if (match.word.reading != match.word.expression) "（${match.word.reading}）" else ""
                        Text(match.word.expression + reading, style = MaterialTheme.typography.titleMedium.japanese())
                        Text(match.word.meanings, style = MaterialTheme.typography.bodyMedium, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
