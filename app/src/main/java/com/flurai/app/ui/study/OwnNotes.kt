package com.flurai.app.ui.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.dictionary.WordSource
import com.flurai.app.core.study.ItemNote
import com.flurai.app.core.study.ItemNoteRepository
import com.flurai.app.core.study.ItemRef
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.study.KanaData
import com.flurai.app.core.study.OwnExample
import com.flurai.app.ui.NoteRoute
import com.flurai.app.ui.components.BackTopAppBar
import com.flurai.app.ui.components.ExampleSentence
import com.flurai.app.ui.components.LoadingBox
import com.flurai.app.ui.components.SentenceSpeakButton
import com.flurai.app.ui.theme.japanese
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/** What the learner added to a word: their note and example sentences, with a button to write or change them. */
@Composable
fun OwnNotes(
    note: ItemNote,
    onEdit: () -> Unit,
    onSpeak: (text: String, slow: Boolean) -> Unit,
    onKanji: (String) -> Unit,
) {
    if (note.isEmpty) {
        TextButton(onClick = onEdit) { Text("Add a note or example") }
        return
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text("Edit") }
            }
            if (note.note.isNotEmpty()) Text(note.note, style = MaterialTheme.typography.bodyLarge.japanese())
            note.examples.forEach { example ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ExampleSentence(example.japanese, null, MaterialTheme.typography.titleMedium.japanese(), onKanji = onKanji)
                        if (example.english.isNotEmpty()) Text(example.english, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.width(8.dp))
                    SentenceSpeakButton(onSpeak = { slow -> onSpeak(example.japanese, slow) })
                }
            }
        }
    }
}

/** The note being edited: [title] is the word or kana it is about, [saved] what was stored when the editor opened. */
data class NoteToEdit(val title: String, val saved: ItemNote)

@HiltViewModel
class NoteEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auth: AuthRepository,
    private val notes: ItemNoteRepository,
    private val words: WordSource,
) : ViewModel() {
    private val item = savedStateHandle.toRoute<NoteRoute>().let { ItemRef(ItemType.valueOf(it.itemType), it.itemId) }
    private val _editing = MutableStateFlow<NoteToEdit?>(null)
    val editing: StateFlow<NoteToEdit?> = _editing.asStateFlow()

    init {
        viewModelScope.launch {
            val title = when (item.itemType) {
                ItemType.Word -> words.word(item.itemId)?.expression
                ItemType.Kana -> KanaData.byId(item.itemId)?.kana
            }
            val saved = auth.uid?.let { notes.note(it, item).first() } ?: ItemNote()
            _editing.value = NoteToEdit(title.orEmpty(), saved)
        }
    }

    fun save(note: ItemNote, onSaved: () -> Unit) {
        val uid = auth.uid ?: return
        viewModelScope.launch {
            notes.save(uid, item, note, Instant.now())
            onSaved()
        }
    }
}

/** Write a note and example sentences for a word or kana. */
@Composable
fun NoteEditorScreen(onBack: () -> Unit, viewModel: NoteEditorViewModel = hiltViewModel()) {
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    val loaded = editing ?: return LoadingBox()
    NoteEditor(loaded, onSave = { viewModel.save(it, onSaved = onBack) }, onBack = onBack)
}

@Composable
private fun NoteEditor(editing: NoteToEdit, onSave: (ItemNote) -> Unit, onBack: () -> Unit) {
    var note by rememberSaveable { mutableStateOf(editing.saved.note) }
    // Japanese and English of each example, one after the other (a plain list survives a rotation).
    var fields by rememberSaveable { mutableStateOf(ArrayList(editing.saved.examples.ifEmpty { listOf(OwnExample("")) }.flatMap { listOf(it.japanese, it.english) })) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    val examples = fields.chunked(2).map { (japanese, english) -> OwnExample(japanese, english) }
    val current = ItemNote(note, examples)
    val changed = current.cleaned() != editing.saved
    val leave = { if (changed) confirmLeave = true else onBack() }
    // A translation without its Japanese sentence would be dropped, so it is pointed out instead.
    val unfinished = examples.any { it.japanese.isBlank() && it.english.isNotBlank() }
    fun set(index: Int, value: String) { fields = ArrayList(fields).also { it[index] = value } }

    BackHandler(onBack = leave)
    Column(Modifier.fillMaxSize().imePadding()) {
        BackTopAppBar(
            title = { Text("Your notes: ${editing.title}", style = MaterialTheme.typography.titleLarge.japanese(), maxLines = 1) },
            onBack = leave,
            actions = { TextButton(onClick = { onSave(current) }, enabled = changed && !unfinished) { Text("Save") } },
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(ItemNote.MAX_NOTE) },
                label = { Text("Note") },
                placeholder = { Text("A memory hint, where you met the word…") },
                textStyle = MaterialTheme.typography.bodyLarge.japanese(),
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Your example sentences", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            examples.forEachIndexed { i, example ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val missing = example.japanese.isBlank() && example.english.isNotBlank()
                        OutlinedTextField(
                            value = example.japanese,
                            onValueChange = { set(2 * i, it.take(ItemNote.MAX_SENTENCE)) },
                            label = { Text("Japanese") },
                            isError = missing,
                            supportingText = if (missing) { { Text("Write the Japanese sentence too") } } else null,
                            textStyle = MaterialTheme.typography.bodyLarge.japanese(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = example.english,
                            onValueChange = { set(2 * i + 1, it.take(ItemNote.MAX_SENTENCE)) },
                            label = { Text("English (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            onClick = { fields = ArrayList(fields).also { it.removeAt(2 * i + 1); it.removeAt(2 * i) } },
                            modifier = Modifier.align(Alignment.End),
                        ) { Text("Remove") }
                    }
                }
            }
            if (examples.size < ItemNote.MAX_EXAMPLES) {
                OutlinedButton(onClick = { fields = ArrayList(fields + listOf("", "")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Add an example sentence")
                }
            }
            Text(
                "Your notes show on the word's page and with the answer on its flashcards.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave without saving?") },
            text = { Text("What you wrote here will be lost.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep writing") } },
        )
    }
}
