package com.flurai.app.ui.grammar

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.flurai.app.core.activity.StudyActivityRepository
import com.flurai.app.core.activity.StudyClock
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.content.CourseLessonEntity
import com.flurai.app.core.content.GrammarPointEntity
import com.flurai.app.core.course.CHECKUP_ROW_BASE
import com.flurai.app.core.course.CoursePage
import com.flurai.app.core.course.CourseProgressEntity
import com.flurai.app.core.course.CourseRepository
import com.flurai.app.core.course.CourseStatus
import com.flurai.app.core.course.checkupGroups
import com.flurai.app.core.course.checkupId
import com.flurai.app.core.course.checkupUnlocked
import com.flurai.app.core.course.courseStatus
import com.flurai.app.core.course.isNote
import com.flurai.app.core.course.mistakeKeys
import com.flurai.app.core.course.nextCourseEntry
import com.flurai.app.core.course.parsePages
import com.flurai.app.core.course.passedLessons
import com.flurai.app.core.course.relatedPoints
import com.flurai.app.core.grammar.GrammarRepository
import com.flurai.app.core.speech.JapaneseSpeaker
import com.flurai.app.ui.CourseLessonRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One row of the course list. [best] is the best score text ("9 of 10") once a test was taken. */
data class CourseItem(val lesson: CourseLessonEntity, val status: CourseStatus, val best: String?)

/** One checkup: after lessons [first] to [last] (their numbers); [id] is the last lesson's id. [best] is "17 of 20". */
data class CheckupItem(val id: Int, val first: String, val last: String, val unlocked: Boolean, val status: CourseStatus, val best: String?)

/** A row of the course list: a lesson or note, or the checkup after five lessons. */
sealed interface CourseRow {
    val key: String

    data class Entry(val item: CourseItem) : CourseRow {
        override val key get() = "l${item.lesson.id}"
    }

    data class Checkup(val item: CheckupItem) : CourseRow {
        override val key get() = "c${item.id}"
    }
}

data class CourseListState(
    val loaded: Boolean = false,
    /** Every entry in course order, each checkup right after its fifth lesson. */
    val rows: List<CourseRow> = emptyList(),
    /** Lessons passed, and lessons in all (notes are not counted). */
    val passed: Int = 0,
    val lessons: Int = 0,
    val next: CourseLessonEntity? = null,
    /** "Test yourself" needs at least one lesson passed. */
    val canSelfTest: Boolean = false,
    /** Questions answered wrong and not answered right since: what "Check my mistakes" asks. */
    val mistakes: Int = 0,
)

private fun bestText(progress: CourseProgressEntity?): String? =
    progress?.takeIf { it.bestTotal > 0 }?.let { "${it.bestCorrect} of ${it.bestTotal}" }

/** The course list's rows: the entries in order, each checkup after the last lesson of its group. */
internal fun courseRows(lessons: List<CourseLessonEntity>, byId: Map<Int, CourseProgressEntity>): List<CourseRow> {
    val checkups = checkupGroups(lessons).associateBy { checkupId(it) }
    return lessons.flatMap { lesson ->
        val entry = CourseRow.Entry(CourseItem(lesson, courseStatus(byId[lesson.id]), bestText(byId[lesson.id])))
        val group = checkups[lesson.id] ?: return@flatMap listOf(entry)
        val row = byId[CHECKUP_ROW_BASE + lesson.id]
        listOf(entry, CourseRow.Checkup(CheckupItem(lesson.id, group.first().number, group.last().number, checkupUnlocked(group, byId), courseStatus(row), bestText(row))))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CourseListViewModel @Inject constructor(
    auth: AuthRepository,
    course: CourseRepository,
) : ViewModel() {
    /** The keys of every course question, read once: a remembered mistake only counts while its question exists. */
    private val questionKeys = flow { emit(course.questionKeys()) }

    val state: StateFlow<CourseListState> = auth.currentUser.flatMapLatest { user ->
        val progress = if (user == null) flowOf(emptyList()) else course.progress(user.uid)
        combine(course.lessons(), progress, questionKeys) { lessons, rows, keys ->
            val byId = rows.associateBy { it.lessonId }
            val passed = passedLessons(lessons, byId)
            CourseListState(
                loaded = true,
                rows = courseRows(lessons, byId),
                passed = passed.size,
                lessons = lessons.count { !it.isNote() },
                next = nextCourseEntry(lessons, byId),
                canSelfTest = passed.isNotEmpty(),
                mistakes = mistakeKeys(rows, keys).size,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CourseListState())
}

data class CourseLessonState(
    val lesson: CourseLessonEntity? = null,
    val pages: List<CoursePage> = emptyList(),
    val status: CourseStatus = CourseStatus.New,
    val best: String? = null,
    /** The grammar reference points the lesson links to. */
    val related: List<GrammarPointEntity> = emptyList(),
)

@HiltViewModel
class CourseLessonViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auth: AuthRepository,
    private val course: CourseRepository,
    private val grammar: GrammarRepository,
    activity: StudyActivityRepository,
    val speaker: JapaneseSpeaker,
) : ViewModel() {
    /** Reading a lesson counts as study time. */
    val clock = StudyClock(activity, { auth.uid })

    private val id = savedStateHandle.toRoute<CourseLessonRoute>().id
    private val _state = MutableStateFlow(CourseLessonState())
    val state: StateFlow<CourseLessonState> = _state

    fun speak(text: String, slow: Boolean) = speaker.speak(text, slow)

    /** Turning a page counts as studying. */
    fun pageTurned() = clock.tap()

    /** A note is done once the learner taps Done on its last page. */
    fun markRead() {
        val uid = auth.uid ?: return
        viewModelScope.launch { course.markRead(uid, id, System.currentTimeMillis()) }
    }

    init {
        clock.start()
        speaker.start()
        viewModelScope.launch {
            val lesson = course.lesson(id) ?: return@launch
            val related = lesson.relatedPoints().mapNotNull { grammar.point(it) }
            _state.update { it.copy(lesson = lesson, pages = parsePages(lesson.body), related = related) }
        }
        viewModelScope.launch {
            val uid = auth.uid ?: return@launch
            course.progress(uid).collect { rows ->
                val mine = rows.firstOrNull { it.lessonId == id }
                _state.update { it.copy(status = courseStatus(mine), best = bestText(mine)) }
            }
        }
    }
}
