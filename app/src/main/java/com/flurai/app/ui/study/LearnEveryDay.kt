package com.flurai.app.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.profile.StudyProfileRepository
import com.flurai.app.core.study.DailyPlan
import com.flurai.app.core.study.PlanSource
import com.flurai.app.core.study.StudySource
import com.flurai.app.ui.profile.PerDayStepper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Reads and changes one deck's place in the daily plan, saved straight away. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LearnEveryDayViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: StudyProfileRepository,
) : ViewModel() {
    val profile: Flow<StudyProfile?> = auth.currentUser.flatMapLatest { user -> user?.let { profiles.profile(it.uid) } ?: flowOf(null) }

    fun set(source: PlanSource, perDay: Int?) {
        val uid = auth.uid ?: return
        viewModelScope.launch { profiles.setPlanEntry(uid, source, perDay) }
    }
}

/** The daily-plan source a built-in or own deck screen stands for (null for the automatic session). */
fun StudySource.planSource(deckKey: String? = null): PlanSource? = when (this) {
    StudySource.Auto -> null
    is StudySource.Level -> PlanSource.Level(jlpt)
    is StudySource.KanaDeck -> PlanSource.Kana(script)
    is StudySource.Deck -> deckKey?.let { PlanSource.Deck(it) }
}

/** "Learn every day": a switch that puts this deck in the daily plan, and how many new words a day it gives. */
@Composable
fun LearnEveryDayCard(source: PlanSource, viewModel: LearnEveryDayViewModel = hiltViewModel()) {
    val profile by remember { viewModel.profile }.collectAsStateWithLifecycle(null)
    val plan = profile?.plan ?: return
    val perDay = plan.perDay(source)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Learn every day", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (perDay == null) "Take some of each day's new words from this deck."
                        else "Your daily new words: ${plan.total} in all (Me → Edit level & goals).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = perDay != null,
                    onCheckedChange = { on ->
                        val default = if (source is PlanSource.Deck) DailyPlan.DEFAULT_DECK_PER_DAY else DailyPlan.DEFAULT_PER_DAY
                        viewModel.set(source, if (on) default else null)
                    },
                )
            }
            if (perDay != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("New words a day", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    PerDayStepper(perDay) { viewModel.set(source, it) }
                }
            }
        }
    }
}
