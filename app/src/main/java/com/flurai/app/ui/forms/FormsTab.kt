package com.flurai.app.ui.forms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flurai.app.core.forms.Form
import com.flurai.app.core.forms.FormGroup
import com.flurai.app.core.forms.FormMode
import com.flurai.app.core.forms.FormProgressEntity
import com.flurai.app.core.forms.FormRules
import com.flurai.app.core.forms.FormSettings
import com.flurai.app.core.forms.FormStatus
import com.flurai.app.core.forms.WordKind
import com.flurai.app.ui.components.LevelChips
import com.flurai.app.ui.theme.japanese

/** Grammar's Word forms tab: what to practice, how each form is going, and the button that starts a round. */
@Composable
fun FormsTab(onStart: () -> Unit, onOpenGuide: (Form) -> Unit, viewModel: FormsTabViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value ?: return
    val settings = state.settings
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Put verbs and adjectives into the form you are asked for, on their own or inside a real sentence. You type the answer in kana, kanji or romaji.",
                style = MaterialTheme.typography.bodyMedium.japanese(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Choice("Words up to") {
                LevelChips(state.jlpt, { n -> viewModel.update { it.copy(jlpt = n) } })
            }
            Choice("Kinds of words") {
                Chips(WordKind.entries, { it.label }, { it in settings.kinds }) { kind ->
                    viewModel.update { it.copy(kinds = it.kinds.toggled(kind)) }
                }
            }
            Choice("Exercises") {
                Chips(FormMode.entries, { it.label }, { it == settings.mode }) { mode -> viewModel.update { it.copy(mode = mode) } }
            }
            Choice("Questions") {
                Chips(FormSettings.Counts, { "$it" }, { it == settings.count }) { count -> viewModel.update { it.copy(count = count) } }
            }
            Row(
                Modifier.fillMaxWidth().toggleable(settings.combine, role = Role.Switch) { on -> viewModel.update { it.copy(combine = on) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Combine forms", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Up to three in one answer, such as negative + past",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.combine, onCheckedChange = null)
            }
            Text("Forms", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
            Text(
                "Check the ones to practice. Tap a form to see how it is made.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FormGroup.entries.forEach { group ->
                Text(group.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Form.entries.filter { it.group == group }.forEachIndexed { i, form ->
                        if (i > 0) HorizontalDivider()
                        FormRow(
                            form, form in settings.forms, state.progress[form],
                            onToggle = { viewModel.update { it.copy(forms = it.forms.toggled(form)) } },
                            onOpen = { onOpenGuide(form) },
                        )
                    }
                }
            }
            Text(
                "A form is known after ${FormRules.KNOWN_RIGHT} right of the last ${FormRules.WINDOW} answers, with at least " +
                    "${FormRules.KNOWN_WORDS} different words and no hint. Sentences are from Tatoeba (CC BY 2.0 FR).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("Start ${settings.count} questions")
        }
    }
}

/** With [item] turned on or off; the last one stays on, because a round needs something to ask. */
internal fun <T> Set<T>.toggled(item: T): Set<T> = if (item !in this) this + item else (this - item).ifEmpty { this }

@Composable
private fun Choice(title: String, chips: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        chips()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(items: List<T>, label: (T) -> String, selected: (T) -> Boolean, onClick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            FilterChip(selected = selected(item), onClick = { onClick(item) }, label = { Text(label(item), style = MaterialTheme.typography.labelLarge.japanese(), maxLines = 1) })
        }
    }
}

@Composable
private fun FormRow(form: Form, on: Boolean, progress: FormProgressEntity?, onToggle: () -> Unit, onOpen: () -> Unit) {
    val status = FormRules.status(progress)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, onCheckedChange = { onToggle() }, modifier = Modifier.semantics { contentDescription = "Practice ${form.label}" })
        Row(Modifier.weight(1f).clickable(onClickLabel = "See how it is made", onClick = onOpen).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(form.label, style = MaterialTheme.typography.titleSmall.japanese())
                val answers = progress?.answers().orEmpty()
                if (answers.isNotEmpty()) {
                    Text(
                        "${answers.count { it.second }} right of the last ${answers.size}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                status.name, style = MaterialTheme.typography.labelLarge,
                color = if (status == FormStatus.Known) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        }
    }
}
