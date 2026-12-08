package com.flurai.app.ui.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.flurai.app.core.story.storyShelf
import com.flurai.app.core.story.DownloadState
import com.flurai.app.core.story.Story
import com.flurai.app.core.story.StoryDownloads
import com.flurai.app.core.story.StoryRepository
import com.flurai.app.core.story.coverModel
import com.flurai.app.ui.components.LevelChips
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

/** "0.7 MB", the size of a story's download. */
internal fun downloadSize(bytes: Long): String = "%.1f MB".format(java.util.Locale.US, bytes / 1_000_000.0)

private fun levelText(jlpt: Int) = "N$jlpt"

// -- the Stories tab ---------------------------------------------------------------------------------

@HiltViewModel
class StoriesViewModel @Inject constructor(private val repository: StoryRepository, private val downloads: StoryDownloads) : ViewModel() {
    /** The published stories (null until the saved catalog is read); a newly fetched catalog replaces the list while the tab is open. */
    val stories: StateFlow<List<Story>?> = repository.stories
    val states: StateFlow<Map<Int, DownloadState>> = downloads.states

    /** The story to open as soon as its download is done (tapping a story that is not downloaded yet). */
    private val _opening = MutableStateFlow<Int?>(null)
    val opening: StateFlow<Int?> = _opening

    /** Whether the catalog is being fetched: with no stories yet, the tab waits for it instead of saying it is offline. */
    private val _fetching = MutableStateFlow(true)
    val fetching: StateFlow<Boolean> = _fetching

    init {
        fetch(force = false)
        viewModelScope.launch {
            stories.collect { list -> if (list != null) downloads.refresh(list) }
        }
    }

    /** Fetches the catalog again ("Try again" when the first fetch failed). */
    fun retry() {
        if (!_fetching.value) fetch(force = true)
    }

    private fun fetch(force: Boolean) {
        _fetching.value = true
        viewModelScope.launch {
            try {
                repository.refresh(force)
            } finally {
                _fetching.value = false
            }
        }
    }

    /** Opens [story] now when it is downloaded; otherwise downloads it and opens it when that is done. */
    fun open(story: Story, navigate: (Int) -> Unit) {
        if (states.value[story.id] == DownloadState.Downloaded) return navigate(story.id)
        _opening.value = story.id
        downloads.start(story)
    }

    fun opened() {
        _opening.value = null
    }
}

/** Reading's Stories tab: a card per story (its cover, title, level and length). */
@Composable
internal fun StoriesTab(
    jlpt: Int,
    onChooseLevel: (Int) -> Unit,
    onOpenStory: (Int) -> Unit,
    viewModel: StoriesViewModel = hiltViewModel(),
) {
    val stories by viewModel.stories.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val opening by viewModel.opening.collectAsStateWithLifecycle()
    val fetching by viewModel.fetching.collectAsStateWithLifecycle()
    LaunchedEffect(opening, states) {
        val id = opening ?: return@LaunchedEffect
        when (states[id]) {
            DownloadState.Downloaded -> { viewModel.opened(); onOpenStory(id) }
            is DownloadState.Failed -> viewModel.opened()
            else -> Unit
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val list = stories
        when {
            list.isNullOrEmpty() && fetching -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            list.isNullOrEmpty() -> NoStories(onRetry = viewModel::retry)
            else -> {
                val shelf = storyShelf(list, jlpt)
                LevelChips(jlpt, onChooseLevel)
                if (shelf.stories.isEmpty()) {
                    NoStoriesAtLevel(jlpt, shelf.levels)
                }
                shelf.stories.forEach { story ->
                    StoryCard(story, states[story.id] ?: DownloadState.NotDownloaded) { viewModel.open(story, onOpenStory) }
                }
            }
        }
    }
}

/** A level without stories (yet): says which levels have some. */
@Composable
private fun NoStoriesAtLevel(jlpt: Int, levels: List<Int>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("No N$jlpt stories yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "New stories are added from time to time. For now there are stories for " +
                levels.joinToString(" and ") { "N$it" } + ".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** The Stories tab before the story list could be fetched even once (the app carries no story). */
@Composable
private fun NoStories(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Couldn't load the stories", style = MaterialTheme.typography.titleMedium)
        Text(
            "Stories come from the internet. Check your connection; once loaded, the list stays on your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
private fun StoryCard(story: Story, media: DownloadState, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = coverModel(story),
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
                DownloadLine(story, media, onDownload = onClick)
            }
        }
    }
}

/** Under a story's card or on the reader: download its pictures and narration, the progress, or what went wrong. */
@Composable
private fun DownloadLine(story: Story, media: DownloadState, onDownload: () -> Unit) {
    when (media) {
        DownloadState.Downloaded -> Unit
        is DownloadState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Downloading…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { media.progress }, modifier = Modifier.fillMaxWidth())
        }
        is DownloadState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(media.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onDownload, contentPadding = PaddingValues(0.dp)) { Text("Try again") }
        }
        DownloadState.NotDownloaded -> TextButton(onClick = onDownload, contentPadding = PaddingValues(0.dp)) {
            Text("Download · ${downloadSize(story.mediaSize)}")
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
        BackTopAppBar(
            title = { Text(story?.titleEn ?: "Story") },
            onBack = onBack,
            actions = { if (state.mediaReady) DeleteDownloadMenu(onDelete = { viewModel.deleteDownload(); onBack() }) },
        )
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
private fun DeleteDownloadMenu(onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More about this story") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Delete download") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = { open = false; onDelete() },
            )
        }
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
        if (state.mediaReady) FilledTonalButton(onClick = {
            viewModel.playAll(pager.currentPage.coerceAtMost(pages)) { page -> scope.launch { pager.animateScrollToPage(page) } }
        }) {
            Icon(if (state.playingAll) Icons.Filled.Close else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (state.playingAll) "Stop" else "Play all")
        }
    }
    if (!state.mediaReady) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("The pictures and narration aren't on your phone.", style = MaterialTheme.typography.bodyMedium)
                DownloadLine(story, state.media, onDownload = viewModel::download)
            }
        }
    }
    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
        when (page) {
            0 -> CoverPage(story, state, viewModel, onPlay = { viewModel.playPage(0) }, onStart = { scope.launch { pager.animateScrollToPage(1) } })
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
private fun CoverPage(story: Story, state: StoryUiState, viewModel: StoryViewModel, onPlay: () -> Unit, onStart: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Picture(viewModel.picture(story.cover.image))
        FuriganaText(story.title, story.titleRuby, MaterialTheme.typography.headlineMedium.japanese(), show = state.showFurigana, centered = true)
        Text(story.titleEn, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LevelTag(story.jlpt)
            Text("${story.pages.size} pages", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.mediaReady) ListenButton(playing = state.playing == 0, onClick = onPlay)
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
        Picture(viewModel.picture(content.image))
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
        if (state.mediaReady) ListenButton(playing = state.playing == page, onClick = { viewModel.playPage(page) })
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
            "${story.questions.size} questions about the story, in Japanese.",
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
private fun Picture(file: java.io.File?) {
    if (file == null) return
    AsyncImage(
        model = file,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp).clip(RoundedCornerShape(16.dp)),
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
