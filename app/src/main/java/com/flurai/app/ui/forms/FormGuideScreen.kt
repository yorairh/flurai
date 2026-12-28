package com.flurai.app.ui.forms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flurai.app.core.content.WordEntity
import com.flurai.app.core.forms.FormWord
import com.flurai.app.core.forms.Conjugator
import com.flurai.app.core.forms.Variant
import com.flurai.app.core.forms.describe
import com.flurai.app.core.forms.formTable
import com.flurai.app.core.forms.surelyAVerb
import com.flurai.app.core.reading.isKanji
import com.flurai.app.core.reading.rubyParts
import com.flurai.app.ui.components.BackTopAppBar
import com.flurai.app.ui.components.LocalFurigana
import com.flurai.app.ui.components.RubySentence
import com.flurai.app.ui.components.rememberStudyScroll
import com.flurai.app.ui.theme.japanese

/** A written form with its reading over the kanji (or only the spelling when furigana is off). */
@Composable
internal fun FormText(variant: Variant, style: TextStyle, modifier: Modifier = Modifier) {
    if (LocalFurigana.current && variant.written.any(::isKanji)) {
        Column(modifier) { RubySentence(remember(variant) { rubyParts(variant.written, variant.kana) }, style, wholeWords = true) }
    } else {
        Text(variant.written, style = style, modifier = modifier)
    }
}

/** "How it's made": the rule of one form for every kind of word, with examples, and where to read more. */
@Composable
fun FormGuideScreen(onBack: () -> Unit, onOpenLesson: (Int) -> Unit, onOpenPoint: (Int) -> Unit, viewModel: FormGuideViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guide = state.guide
    Column(Modifier.fillMaxSize()) {
        BackTopAppBar(title = { Text(guide.form.label, style = MaterialTheme.typography.titleLarge.japanese()) }, onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberStudyScroll(viewModel.clock)).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(guide.idea, style = MaterialTheme.typography.bodyLarge.japanese())
            guide.rules.forEach { rule ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(rule.group, style = MaterialTheme.typography.titleSmall.japanese(), color = MaterialTheme.colorScheme.primary)
                        Text(rule.how, style = MaterialTheme.typography.bodyMedium.japanese())
                        rule.examples.forEach { word ->
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val style = MaterialTheme.typography.titleMedium.japanese()
                                FormText(Variant(word.written, word.kana), style)
                                Text("→", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FormText(Conjugator.variants(word, setOf(guide.form)).first(), style)
                            }
                        }
                    }
                }
            }
            guide.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (state.lessons.isNotEmpty() || state.points.isNotEmpty()) Text("Read more", style = MaterialTheme.typography.titleMedium)
            state.lessons.forEach { link ->
                OutlinedButton(onClick = { onOpenLesson(link.id) }, modifier = Modifier.fillMaxWidth()) { Text(link.title, style = MaterialTheme.typography.labelLarge.japanese()) }
            }
            state.points.forEach { link ->
                OutlinedButton(onClick = { onOpenPoint(link.id) }, modifier = Modifier.fillMaxWidth()) { Text("Reference: ${link.title}", style = MaterialTheme.typography.labelLarge.japanese()) }
            }
        }
    }
}

/** Every form of a verb or adjective, folded until asked for. Nothing for other words. */
@Composable
fun WordFormsCard(word: WordEntity) {
    val rows = remember(word) { FormWord.of(word)?.takeIf { it.surelyAVerb }?.let(::formTable).orEmpty() }
    if (rows.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Forms", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Show all ${rows.size}") }
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { (forms, variant) ->
                Column {
                    Text(
                        describe(forms).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelMedium.japanese(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FormText(variant, MaterialTheme.typography.titleMedium.japanese())
                }
            }
        }
    }
}
