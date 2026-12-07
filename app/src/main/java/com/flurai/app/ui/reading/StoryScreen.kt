package com.flurai.app.ui.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.flurai.app.core.reading.RubyPart
import com.flurai.app.core.story.Story
import com.flurai.app.core.story.StoryRepository
import com.flurai.app.ui.components.BackTopAppBar
import com.flurai.app.ui.components.FuriganaText
import com.flurai.app.ui.components.RubySentence
import com.flurai.app.ui.components.StudyClockEffects
import com.flurai.app.ui.theme.japanese
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** A picture of a story, from the app's assets. */
private fun Story.picture(file: String) = "file:///android_asset/stories/$folder/$file"

private fun levelText(jlpt: Int) = "N$jlpt"

// -- the Stories tab ---------------------------------------------------------------------------------

@HiltViewModel
class StoriesViewModel @Inject constructor(repository: StoryRepository) : ViewModel() {
    private val _stories = MutableStateFlow<List<Story>?>(null)
    val stories: StateFlow<List<Story>?> = _stories

    init {
        viewModelScope.launch { _stories.value = repository.stories() }
    }
}

/** Reading's Stories tab: a card per story (its cover, title, level and length). */
@Composable
internal fun StoriesTab(onOpenStory: (Int) -> Unit, viewModel: StoriesViewModel = hiltViewModel()) {
    val stories by viewModel.stories.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Short picture books, read aloud. Long-press a word to see what it means.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (val list = stories) {
            null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            else -> list.forEach { story -> StoryCard(story) { onOpenStory(story.id) } }
        }
        Text(
            "Stories come from Global Storybooks (Creative Commons).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StoryCard(story: Story, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = story.picture(story.cover.image),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(story.title, style = MaterialTheme.typography.titleLarge.japanese())
                Text(story.titleEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LevelTag(story.jlpt)
                    Text("${story.pages.size} pages", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LevelTag(jlpt: Int) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            levelText(jlpt),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp).semantics { contentDescription = "Level N$jlpt" },
        )
    }
}

// -- the reader --------------------------------------------------------------------------------------

/**
 * A story, one page per screen: the cover, then each page (picture, Japanese, English), then the end page with the
 * comprehension check and the credits. Long-press a word for its meaning; a tap on the bubble opens the full sheet.
 */
@Composable
fun StoryScreen(
    onBack: () -> Unit,
    onCheck: (storyId: Int, jlpt: Int) -> Unit,
    onOpenWord: (Int) -> Unit,
    viewModel: StoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    StudyClockEffects(onResume = viewModel.clock::resume, onPause = { viewModel.clock.pause(); viewModel.stopAudio() })
    val story = state.story
    Column(Modifier.fillMaxSize()) {
        BackTopAppBar(title = { Text(story?.titleEn ?: "Story") }, onBack = onBack)
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            story == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text("This story is not available.") }
            else -> Reader(story, state, viewModel, onCheck, onOpenWord)
        }
    }
    state.bubble?.let { (word, at) ->
        WordBubble(word, at, onMore = { viewModel.select(word) }, onDismiss = viewModel::closeBubble)
    }
    state.selected?.let { word ->
        WordSheet(
            word = word,
            added = word.id in state.addedWordIds,
            onAdd = { viewModel.addToFlashcards(word) },
            onDetails = { viewModel.select(null); onOpenWord(word.id) },
            onDismiss = { viewModel.select(null) },
        )
    }
}

@Composable
private fun ColumnScope.Reader(
    story: Story,
    state: StoryUiState,
    viewModel: StoryViewModel,
    onCheck: (Int, Int) -> Unit,
    onOpenWord: (Int) -> Unit,
) {
    val pages = story.pages.size
    // the cover, the pages, the end page
    val pager = rememberPagerState { pages + 2 }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { viewModel.pageShown(pager.currentPage) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(selected = state.showFurigana, onClick = viewModel::toggleFurigana, label = { Text("Furigana") })
        FilterChip(selected = state.showEnglish, onClick = viewModel::toggleEnglish, label = { Text("English") })
        Spacer(Modifier.weight(1f))
        FilledTonalButton(onClick = {
            viewModel.playAll(pager.currentPage.coerceAtMost(pages)) { page -> scope.launch { pager.animateScrollToPage(page) } }
        }) {
            Icon(if (state.playingAll) Icons.Filled.Close else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (state.playingAll) "Stop" else "Play all")
        }
    }
    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
        when (page) {
            0 -> CoverPage(story, state, onPlay = { viewModel.playPage(0) }, onStart = { scope.launch { pager.animateScrollToPage(1) } })
            pages + 1 -> EndPage(
                story,
                onCheck = { onCheck(story.id, story.jlpt) },
                onAgain = { scope.launch { pager.animateScrollToPage(0) } },
            )
            else -> StoryPageView(story, page, state, viewModel)
        }
    }
    PagePosition(pager.currentPage, pages)
}

@Composable
private fun CoverPage(story: Story, state: StoryUiState, onPlay: () -> Unit, onStart: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Picture(story, story.cover.image)
        FuriganaText(story.title, story.titleRuby, MaterialTheme.typography.headlineMedium.japanese(), show = state.showFurigana, centered = true)
        Text(story.titleEn, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LevelTag(story.jlpt)
            Text("${story.pages.size} pages", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ListenButton(playing = state.playing == 0, onClick = onPlay)
        Button(onClick = onStart) { Text("Start reading") }
        Text("Or swipe to turn the page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StoryPageView(story: Story, page: Int, state: StoryUiState, viewModel: StoryViewModel) {
    val content = story.pages[page - 1]
    val line = state.lines.getOrNull(page - 1) ?: return
    val parts = remember(line, state.showFurigana) {
        if (state.showFurigana) line.parts else line.parts.map { RubyPart(it.text, null) }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Picture(story, content.image)
        RubySentence(
            parts,
            MaterialTheme.typography.headlineSmall.japanese(),
            tokens = line.tokens,
            onWord = null,
            onWordLongPress = viewModel::longPress,
            highlighted = state.bubble?.first?.id ?: state.selected?.id,
            wholeWords = true,
        )
        if (state.showEnglish) {
            Text(content.en, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ListenButton(playing = state.playing == page, onClick = { viewModel.playPage(page) })
    }
}

@Composable
private fun EndPage(story: Story, onCheck: () -> Unit, onAgain: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("おわり", style = MaterialTheme.typography.displaySmall.japanese(), color = MaterialTheme.colorScheme.primary)
        Text("The end", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onCheck, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Check your understanding") }
        Text(
            "${story.questions.size} questions about the story, in Japanese with English.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onAgain, modifier = Modifier.fillMaxWidth()) { Text("Read it again") }
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("About this story", style = MaterialTheme.typography.titleSmall)
                Credit("Story", story.credits.text)
                Credit("Pictures", story.credits.illustration)
                Credit("Japanese translation", story.credits.translation)
                Credit("Narration", story.credits.narration)
                Credit("License", story.license)
                Text(
                    "From Global Storybooks (${story.sourceUrl.removePrefix("https://")}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Credit(label: String, value: String) {
    Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Picture(story: Story, file: String) {
    AsyncImage(
        model = story.picture(file),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(16.dp)),
    )
}

@Composable
private fun ListenButton(playing: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(if (playing) Icons.Filled.Close else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (playing) "Stop" else "Listen")
    }
}

/** "3 / 8" and a dot per page under the pager; the cover and the end page show their names. */
@Composable
private fun PagePosition(current: Int, pages: Int) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            when (current) {
                0 -> "Cover"
                pages + 1 -> "The end"
                else -> "$current / $pages"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (index in 0..pages + 1) {
                val on = index == current
                Box(
                    Modifier.size(if (on) 10.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
    }
}
