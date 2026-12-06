package com.flurai.app.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.DeckEntity
import com.flurai.app.core.study.DeckRepository
import com.flurai.app.core.study.KanaScript
import com.flurai.app.core.study.PlanSource
import com.flurai.app.core.study.StudyRepository
import com.flurai.app.ui.theme.japanese
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** What the daily plan editor needs: the learner's decks and which sources still have new words. */
@HiltViewModel
class DailyPlanViewModel @Inject constructor(
    private val decks: DeckRepository,
    private val study: StudyRepository,
) : ViewModel() {
    fun decks(uid: String): Flow<List<DeckEntity>> = decks.decks(uid)

    /** The sources of [profile]'s plan that still have words never studied. */
    suspend fun openSources(uid: String, profile: StudyProfile): Set<PlanSource> = study.openPlanSources(uid, profile)

    /** The deck "Your level's word list" is taking its words from now. */
    suspend fun yourLevelDeck(uid: String, profile: StudyProfile): PlanSource? = study.yourLevelDeck(uid, profile)
}

/** Every source the plan can take words from, in the order the Flashcards screen lists them. */
fun allPlanSources(decks: List<DeckEntity>): List<PlanSource> =
    listOf(PlanSource.YourLevel) +
        KanaScript.entries.map { PlanSource.Kana(it) } +
        (5 downTo 1).map { PlanSource.Level(it) } +
        decks.map { PlanSource.Deck(it.key) }

/**
 * The sources "Add a deck" offers: those not in [plan] yet, and never two that give the same deck's words. While
 * "Your level's word list" is in the plan, the deck it draws from now ([yourLevelNow]) is not offered; while that
 * deck is in the plan, "Your level's word list" is not.
 */
fun addableSources(all: List<PlanSource>, plan: DailyPlan, yourLevelNow: PlanSource?): List<PlanSource> {
    val hasYourLevel = plan.perDay(PlanSource.YourLevel) != null
    val hasItsDeck = yourLevelNow != null && plan.perDay(yourLevelNow) != null
    return all.filter { source ->
        plan.perDay(source) == null &&
            !(hasYourLevel && source == yourLevelNow) &&
            !(hasItsDeck && source == PlanSource.YourLevel)
    }
}

/** What a source is called on screen; null for a deck that no longer exists. */
fun planSourceName(source: PlanSource, level: JlptLevel, decks: List<DeckEntity>): String? = when (source) {
    PlanSource.YourLevel -> "Your level's word list (${level.label})"
    is PlanSource.Level -> "N${source.jlpt} words"
    is PlanSource.Kana -> "${source.script.japanese} ${source.script.label}"
    is PlanSource.Deck -> decks.firstOrNull { it.key == source.key }?.name
}

/** "N5 words × 7, Anime × 8": the plan in one line. */
fun planSummary(plan: DailyPlan, level: JlptLevel, decks: List<DeckEntity>): String =
    plan.entries.mapNotNull { e -> planSourceName(e.source, level, decks)?.let { "$it × ${e.perDay}" } }
        .joinToString(", ")
        .ifEmpty { "No new words" }

/**
 * The daily plan: each source with its number of new words a day, a way to change or remove it, and "Add a deck".
 * [onChange] sets a source's number (null removes it). Sources that have no new words left are marked finished.
 */
@Composable
fun DailyPlanEditor(
    uid: String,
    profile: StudyProfile,
    plan: DailyPlan,
    onChange: (PlanSource, Int?) -> Unit,
    viewModel: DailyPlanViewModel = hiltViewModel(),
) {
    val decks by remember(uid) { viewModel.decks(uid) }.collectAsStateWithLifecycle(emptyList())
    val open by produceState<Set<PlanSource>?>(null, uid, plan, profile.level, decks) {
        value = viewModel.openSources(uid, profile.copy(plan = plan))
    }
    val yourLevelNow by produceState<PlanSource?>(null, uid, profile.level, profile.knowsHiragana, profile.knowsKatakana) {
        value = viewModel.yourLevelDeck(uid, profile)
    }
    var adding by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("New words each day", style = MaterialTheme.typography.titleMedium)
        Text(
            "Choose the decks new words come from and how many a day each gives. A deck with no new words left gives none until you add more decks.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        plan.entries.forEach { entry ->
            val name = planSourceName(entry.source, profile.level, decks) ?: return@forEach
            PlanRow(
                name = name,
                japanese = entry.source is PlanSource.Kana,
                perDay = entry.perDay,
                finished = open?.let { entry.source !in it } ?: false,
                note = if (entry.source == PlanSource.YourLevel) {
                    yourLevelNow?.let { "Now from ${planSourceName(it, profile.level, decks)}, then the next level" }
                } else null,
                onSet = { onChange(entry.source, it) },
                onRemove = { onChange(entry.source, null) },
            )
        }
        val total = plan.entries.filter { planSourceName(it.source, profile.level, decks) != null }.sumOf { it.perDay }
        Text(
            if (total == 0) "No new words will be added each day." else "Total: $total new words a day",
            style = MaterialTheme.typography.titleSmall,
            color = if (total == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Add a deck")
        }
    }

    if (adding) {
        val choices = addableSources(allPlanSources(decks), plan, yourLevelNow)
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add a deck") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (choices.isEmpty()) Text("Every deck is already in your list.")
                    choices.forEachIndexed { i, source ->
                        if (i > 0) HorizontalDivider()
                        Text(
                            planSourceName(source, profile.level, decks).orEmpty(),
                            style = MaterialTheme.typography.bodyLarge.let { if (source is PlanSource.Kana) it.japanese() else it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onChange(source, if (source is PlanSource.Deck) DailyPlan.DEFAULT_DECK_PER_DAY else DailyPlan.DEFAULT_PER_DAY)
                                    adding = false
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PlanRow(name: String, japanese: Boolean, perDay: Int, finished: Boolean, note: String?, onSet: (Int) -> Unit, onRemove: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall.let { if (japanese) it.japanese() else it })
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (finished) {
                    Text("Finished: no new words left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }
            PerDayStepper(perDay, onSet)
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Remove $name") }
        }
    }
}

/** − n + for a number of new words a day, within [DailyPlan.MIN_PER_DAY]..[DailyPlan.MAX_PER_DAY]. */
@Composable
fun PerDayStepper(perDay: Int, onSet: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onSet(perDay - 1) }, enabled = perDay > DailyPlan.MIN_PER_DAY, modifier = Modifier.size(36.dp)) {
            Text("−", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "$perDay",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 36.dp),
        )
        FilledTonalIconButton(onClick = { onSet(perDay + 1) }, enabled = perDay < DailyPlan.MAX_PER_DAY, modifier = Modifier.size(36.dp)) {
            Text("+", style = MaterialTheme.typography.titleMedium)
        }
    }
}
