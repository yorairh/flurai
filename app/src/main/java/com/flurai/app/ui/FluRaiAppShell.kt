package com.flurai.app.ui

import com.flurai.app.AppLink
import com.flurai.app.IncomingAnkiFile
import com.flurai.app.IncomingLink
import com.flurai.app.ui.study.AnkiImportScreen
import com.flurai.app.ui.study.NoteEditorScreen
import androidx.compose.runtime.LaunchedEffect
import com.flurai.app.ui.study.SourceDeckScreen
import com.flurai.app.ui.study.DeckScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavBackStackEntry
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.flurai.app.core.auth.AuthUser
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.study.StudySource
import com.flurai.app.ui.explore.ExploreScreen
import com.flurai.app.ui.home.HomeScreen
import com.flurai.app.ui.learn.LearnScreen
import com.flurai.app.ui.library.LibraryScreen
import com.flurai.app.ui.library.WordDetailScreen
import com.flurai.app.ui.profile.EditProfileScreen
import com.flurai.app.ui.profile.LicencesScreen
import com.flurai.app.ui.profile.ProfileScreen
import com.flurai.app.ui.progress.ProgressScreen
import com.flurai.app.ui.progress.WordBrowserScreen
import com.flurai.app.ui.settings.SettingsScreen
import com.flurai.app.ui.study.ReviewScreen
import com.flurai.app.ui.tests.TestsHubScreen
import com.flurai.app.ui.tests.QuizScreen
import com.flurai.app.core.quiz.QuizKind
import com.flurai.app.ui.forms.FormGuideScreen
import com.flurai.app.ui.forms.FormRoundScreen
import com.flurai.app.ui.grammar.CourseLessonScreen
import com.flurai.app.ui.grammar.GrammarDetailScreen
import com.flurai.app.ui.grammar.GrammarListScreen
import com.flurai.app.ui.reading.ReadingScreen
import com.flurai.app.ui.reading.StoryScreen
import com.flurai.app.ui.explore.VideosScreen
import com.flurai.app.ui.explore.MediaScreen
import com.flurai.app.ui.explore.MediaDetailScreen
import com.flurai.app.ui.study.VocabHubScreen
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable object HomeRoute
@Serializable object LearnRoute
@Serializable object ExploreRoute
@Serializable object ProfileRoute
@Serializable object EditProfileRoute
@Serializable data class LibraryRoute(val deckId: Long = 0)
@Serializable data class WordRoute(val id: Int)

/** Edit the learner's own note and examples of an item; [itemType] is an ItemType name. */
@Serializable data class NoteRoute(val itemType: String, val itemId: Int)
@Serializable object LicencesRoute
@Serializable object VocabHubRoute
@Serializable data class DeckRoute(val id: Long)

/** Import an Anki package; [uri] is the content URI of the file (from the picker or "Open with"). */
@Serializable data class AnkiImportRoute(val uri: String)

/** A built-in deck (an N level or a kana script); [source] is StudySource.encode(). */
@Serializable data class SourceDeckRoute(val source: String)
@Serializable object ProgressRoute
@Serializable object WordBrowserRoute
@Serializable object SettingsRoute
@Serializable object TestsRoute
@Serializable object GrammarListRoute
@Serializable object ReadingRoute
@Serializable data class StoryRoute(val id: Int)
@Serializable object VideosRoute
@Serializable object MediaRoute
@Serializable data class MediaDetailRoute(val deckId: Int)
@Serializable data class GrammarRoute(val id: Int)
@Serializable data class CourseLessonRoute(val id: Int)
@Serializable object FormRoundRoute

/** [form] is a Form.id. */
@Serializable data class FormGuideRoute(val form: String)

/** [kind] is a QuizKind.encode() value. */
@Serializable data class QuizRoute(val kind: String)

/** [source] is a StudySource.encode() value. */
@Serializable data class StudyRoute(val source: String)

private enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val label: String,
    val icon: ImageVector,
) {
    Home(HomeRoute, HomeRoute::class, "Home", Icons.Filled.Home),
    Learn(LearnRoute, LearnRoute::class, "Learn", Icons.Filled.Star),
    Explore(ExploreRoute, ExploreRoute::class, "Explore", Icons.Filled.PlayArrow),
    Profile(ProfileRoute, ProfileRoute::class, "Me", Icons.Filled.Person),
}

@Composable
fun FluRaiAppShell(user: AuthUser, profile: StudyProfile, onSignOut: () -> Unit) {
    val navController = rememberNavController()
    // An Anki file opened from another app ("Open with" / "Share"): go straight to its import.
    LaunchedEffect(navController) {
        IncomingAnkiFile.uri.collect { uri ->
            if (uri != null) {
                IncomingAnkiFile.uri.value = null
                navController.navigate(AnkiImportRoute(uri))
            }
        }
    }
    // The widget and the lookup sheet open a screen of the app; Back then leads to Home.
    LaunchedEffect(navController) {
        IncomingLink.link.collect { link ->
            if (link == null) return@collect
            IncomingLink.link.value = null
            when (link) {
                // Already studying: carry on with that session.
                AppLink.Study -> if (navController.currentDestination?.hasRoute(StudyRoute::class) != true) {
                    navController.navigate(StudyRoute(StudySource.Auto.encode())) { popUpTo(HomeRoute) }
                }
                is AppLink.Word -> navController.navigate(WordRoute(link.id))
            }
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // Progress and the word browser are reachable from Home and from Me: the tab you came from stays selected.
    val openedFromProfile = navController.previousBackStackEntry?.destination?.hasRoute(ProfileRoute::class) == true

    Scaffold(
        bottomBar = bottomBar@{
            // Reviews get the whole screen.
            if (currentDestination?.hasRoute(StudyRoute::class) == true || currentDestination?.hasRoute(QuizRoute::class) == true) return@bottomBar
            // Writing a note needs the room above the keyboard.
            if (currentDestination?.hasRoute(NoteRoute::class) == true || currentDestination?.hasRoute(FormRoundRoute::class) == true) return@bottomBar
            // A course lesson is read like a page: the whole screen, with its test in the top bar.
            if (currentDestination?.hasRoute(CourseLessonRoute::class) == true) return@bottomBar
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentDestination?.hierarchy?.any {
                        it.hasRoute(destination.routeClass) ||
                            (destination == TopLevelDestination.Profile && (it.hasRoute(EditProfileRoute::class) || it.hasRoute(LicencesRoute::class) || it.hasRoute(SettingsRoute::class) || (openedFromProfile && (it.hasRoute(ProgressRoute::class) || it.hasRoute(WordBrowserRoute::class))))) ||
                            (destination == TopLevelDestination.Home && !openedFromProfile && (it.hasRoute(ProgressRoute::class) || it.hasRoute(WordBrowserRoute::class))) ||
                            (destination == TopLevelDestination.Learn && (it.hasRoute(LibraryRoute::class) || it.hasRoute(WordRoute::class) || it.hasRoute(VocabHubRoute::class) || it.hasRoute(DeckRoute::class) || it.hasRoute(AnkiImportRoute::class) || it.hasRoute(SourceDeckRoute::class) || it.hasRoute(TestsRoute::class) || it.hasRoute(GrammarListRoute::class) || it.hasRoute(GrammarRoute::class) || it.hasRoute(CourseLessonRoute::class) || it.hasRoute(FormGuideRoute::class))) ||
                            (destination == TopLevelDestination.Explore && (it.hasRoute(ReadingRoute::class) || it.hasRoute(StoryRoute::class) || it.hasRoute(VideosRoute::class) || it.hasRoute(MediaRoute::class) || it.hasRoute(MediaDetailRoute::class)))
                    } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(destination.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 10 } },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) },
            // The back gesture would otherwise shrink the screen like a minimising window.
            predictivePopEnterTransition = { fadeIn(tween(220)) },
            predictivePopExitTransition = { fadeOut(tween(160)) },
        ) {
            screen<HomeRoute> {
                HomeScreen(
                    user = user,
                    profile = profile,
                    onStudy = { navController.navigate(StudyRoute(StudySource.Auto.encode())) },
                    onOpenProgress = { navController.navigate(ProgressRoute) },
                )
            }
            screen<LearnRoute> {
                LearnScreen(
                    onOpenFlashcards = { navController.navigate(VocabHubRoute) },
                    onOpenLibrary = { navController.navigate(LibraryRoute()) },
                    onOpenTests = { navController.navigate(TestsRoute) },
                    onOpenGrammar = { navController.navigate(GrammarListRoute) },
                )
            }
            screen<VocabHubRoute> {
                VocabHubScreen(
                    onBack = { navController.popBackStack() },
                    onStudy = { navController.navigate(StudyRoute(it.encode())) },
                    onOpenDeck = { navController.navigate(DeckRoute(it)) },
                    onOpenSource = { navController.navigate(SourceDeckRoute(it.encode())) },
                    onImportAnki = { navController.navigate(AnkiImportRoute(it)) },
                )
            }
            screen<AnkiImportRoute> {
                AnkiImportScreen(
                    onBack = { navController.popBackStack() },
                    onDone = {
                        // Back to the flashcards screen (opened from Learn, or from another app's "Open with").
                        if (!navController.popBackStack(VocabHubRoute, inclusive = false)) {
                            navController.navigate(VocabHubRoute) { popUpTo(HomeRoute) }
                        }
                    },
                )
            }
            screen<SourceDeckRoute> {
                SourceDeckScreen(
                    onBack = { navController.popBackStack() },
                    onStudy = { navController.navigate(StudyRoute(it.encode())) },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                )
            }
            screen<DeckRoute> {
                DeckScreen(
                    onBack = { navController.popBackStack() },
                    onStudy = { navController.navigate(StudyRoute(it.encode())) },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                    onAddWords = { navController.navigate(LibraryRoute(it)) },
                )
            }
            screen<ProgressRoute> {
                ProgressScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                    onBrowseWords = { navController.navigate(WordBrowserRoute) },
                    onStudy = { navController.navigate(StudyRoute(StudySource.Auto.encode())) },
                )
            }
            screen<WordBrowserRoute> {
                WordBrowserScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                )
            }
            screen<ReadingRoute> {
                ReadingScreen(
                    onBack = { navController.popBackStack() },
                    onCheck = { navController.navigate(QuizRoute(QuizKind.Reading(it).encode())) },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                    onOpenStory = { navController.navigate(StoryRoute(it)) },
                )
            }
            screen<StoryRoute> {
                StoryScreen(
                    onBack = { navController.popBackStack() },
                    onCheck = { id, jlpt -> navController.navigate(QuizRoute(QuizKind.Story(id, jlpt).encode())) },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                )
            }
            screen<GrammarListRoute> {
                GrammarListScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPoint = { navController.navigate(GrammarRoute(it)) },
                    onPractice = { navController.navigate(QuizRoute(QuizKind.Grammar(it).encode())) },
                    onOpenLesson = { navController.navigate(CourseLessonRoute(it)) },
                    onSelfTest = { navController.navigate(QuizRoute(QuizKind.CourseReview(it).encode())) },
                    onCheckup = { navController.navigate(QuizRoute(QuizKind.CourseCheckup(it).encode())) },
                    onMistakes = { navController.navigate(QuizRoute(QuizKind.CourseMistakes.encode())) },
                    onStartForms = { navController.navigate(FormRoundRoute) },
                    onOpenFormGuide = { navController.navigate(FormGuideRoute(it.id)) },
                )
            }
            screen<FormRoundRoute> {
                FormRoundScreen(
                    onBack = { navController.popBackStack() },
                    onOpenGuide = { navController.navigate(FormGuideRoute(it.id)) },
                )
            }
            screen<FormGuideRoute> {
                FormGuideScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLesson = { navController.navigate(CourseLessonRoute(it)) },
                    onOpenPoint = { navController.navigate(GrammarRoute(it)) },
                )
            }
            screen<CourseLessonRoute> {
                CourseLessonScreen(
                    onBack = { navController.popBackStack() },
                    onTakeTest = { navController.navigate(QuizRoute(QuizKind.CourseLesson(it).encode())) },
                    onOpenPoint = { navController.navigate(GrammarRoute(it)) },
                )
            }
            screen<GrammarRoute> {
                GrammarDetailScreen(
                    onBack = { navController.popBackStack() },
                    onPractice = { jlpt, id -> navController.navigate(QuizRoute(QuizKind.Grammar(jlpt, id).encode())) },
                    // The next lesson takes this one's place, so Back returns to the list.
                    onNextLesson = { navController.navigate(GrammarRoute(it)) { popUpTo<GrammarRoute> { inclusive = true } } },
                    onOpenCourseLesson = { navController.navigate(CourseLessonRoute(it)) },
                )
            }
            screen<TestsRoute> {
                TestsHubScreen(
                    onBack = { navController.popBackStack() },
                    onStart = { navController.navigate(QuizRoute(it.encode())) },
                )
            }
            screen<QuizRoute> {
                QuizScreen(
                    onBack = { navController.popBackStack() },
                    onTakeCheckpoint = { jlpt ->
                        navController.navigate(QuizRoute(QuizKind.Checkpoint(jlpt).encode())) { popUpTo<QuizRoute> { inclusive = true } }
                    },
                    // A new run of the same test (a fresh set of questions) takes this one's place.
                    onRetry = { kind -> navController.navigate(QuizRoute(kind)) { popUpTo<QuizRoute> { inclusive = true } } },
                    onOpenLesson = { id -> navController.navigate(CourseLessonRoute(id)) { popUpTo<QuizRoute> { inclusive = true } } },
                )
            }
            screen<StudyRoute> {
                ReviewScreen(
                    onBack = { navController.popBackStack() },
                    onChooseDecks = { navController.navigate(EditProfileRoute) },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                    onEditNote = { navController.navigate(NoteRoute(it.itemType.name, it.itemId)) },
                )
            }
            screen<ExploreRoute> { ExploreScreen(onOpenReading = { navController.navigate(ReadingRoute) }, onOpenVideos = { navController.navigate(VideosRoute) }, onOpenMedia = { navController.navigate(MediaRoute) }) }
            screen<MediaRoute> {
                MediaScreen(onBack = { navController.popBackStack() }, onOpen = { navController.navigate(MediaDetailRoute(it)) })
            }
            screen<MediaDetailRoute> { MediaDetailScreen(onBack = { navController.popBackStack() }) }
            screen<VideosRoute> { VideosScreen(onBack = { navController.popBackStack() }) }
            screen<ProfileRoute> {
                ProfileScreen(
                    user = user,
                    profile = profile,
                    onEditProfile = { navController.navigate(EditProfileRoute) },
                    onOpenProgress = { navController.navigate(ProgressRoute) },
                    onOpenLicences = { navController.navigate(LicencesRoute) },
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    onSignOut = onSignOut,
                )
            }
            screen<LibraryRoute> {
                LibraryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                )
            }
            screen<WordRoute> {
                WordDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWord = { navController.navigate(WordRoute(it)) },
                    onEditNote = { navController.navigate(NoteRoute(it.itemType.name, it.itemId)) },
                )
            }
            screen<NoteRoute> { NoteEditorScreen(onBack = { navController.popBackStack() }) }
            screen<SettingsRoute> {
                SettingsScreen(
                    profile = profile,
                    onBack = { navController.popBackStack() },
                    onEditProfile = { navController.navigate(EditProfileRoute) },
                )
            }
            screen<LicencesRoute> { LicencesScreen(onBack = { navController.popBackStack() }) }
            screen<EditProfileRoute> {
                EditProfileScreen(user = user, profile = profile, onDone = { navController.popBackStack() })
            }
        }
    }
}


/**
 * A destination with an opaque background. Without it the screen underneath shows through while a
 * screen slides or shrinks away (the "window minimising on top of the page" look when going back).
 */
private inline fun <reified T : Any> NavGraphBuilder.screen(noinline content: @Composable (NavBackStackEntry) -> Unit) {
    composable<T> { entry ->
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content(entry) }
    }
}
