package com.flurai.app.core.quiz

import com.flurai.app.core.activity.StudyClock
import com.flurai.app.core.course.COURSE_PASS_FRACTION
import com.flurai.app.core.course.CourseAnswer
import com.flurai.app.core.course.CourseRepository
import com.flurai.app.core.course.checkTrain
import com.flurai.app.core.grammar.GrammarRepository
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.profile.StudyProfile
import com.flurai.app.core.profile.StudyProfileRepository
import com.flurai.app.core.reading.ReadingRepository
import com.flurai.app.core.story.StoryRepository
import com.flurai.app.core.study.ItemRef
import com.flurai.app.core.study.ItemType
import com.flurai.app.core.study.StudyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import javax.inject.Inject

/**
 * Which test a run is. Everything that differs between kinds is answered here: the [TestType] it
 * is saved as and the level it is about (given when the kind is declared), how it is written in a
 * navigation route, its title, and whether it is passed. A new kind is one declaration plus its
 * route text and title.
 */
sealed class QuizKind(
    /** How the result is stored (and synced). */
    val testType: TestType,
) {
    /** The JLPT number the test is about, for the kinds that are about one level. */
    open val jlpt: Int? get() = null

    data object Placement : QuizKind(TestType.Placement)
    data class Checkpoint(override val jlpt: Int) : QuizKind(TestType.Checkpoint)
    data object Quick : QuizKind(TestType.Quick)

    /** Hear a word and pick its meaning. */
    data object Listening : QuizKind(TestType.Listening)

    /** Fill-in-the-blank grammar practice over the points of one level the learner has started, or one point when [pointId] is not 0. */
    data class Grammar(override val jlpt: Int, val pointId: Int = 0) : QuizKind(TestType.Grammar)

    /** "What does this sentence mean?" over Tatoeba sentences of one level. */
    data class Reading(override val jlpt: Int) : QuizKind(TestType.Reading)

    /** The comprehension check after a story of Reading's Stories tab; saved as a reading result of the story's level. */
    data class Story(val storyId: Int, override val jlpt: Int) : QuizKind(TestType.Reading)

    /** The test after one course lesson (its hand-written questions). */
    data class CourseLesson(val lessonId: Int) : QuizKind(TestType.Course)

    /** The checkup after five lessons: 20 questions over them; the last of the five is [lastLessonId]. */
    data class CourseCheckup(val lastLessonId: Int) : QuizKind(TestType.Course)

    /** "Test yourself": [count] random questions over every course lesson passed. */
    data class CourseReview(val count: Int) : QuizKind(TestType.Course)

    /** "Check my mistakes": the course questions answered wrong and not yet answered right since. */
    data object CourseMistakes : QuizKind(TestType.Course)

    /** A test of the grammar course: a question missed comes back once at the end, unscored. */
    val isCourse: Boolean get() = this is CourseLesson || this is CourseCheckup || this is CourseReview || this == CourseMistakes

    /** Round-trips through navigation arguments. */
    fun encode(): String = when (this) {
        Placement -> "placement"
        is Checkpoint -> "checkpoint-$jlpt"
        Quick -> "quick"
        Listening -> "listening"
        is Grammar -> "grammar-$jlpt-$pointId"
        is Reading -> "reading-$jlpt"
        is Story -> "story-$storyId-$jlpt"
        is CourseLesson -> "course-$lessonId"
        is CourseReview -> "courseself-$count"
        is CourseCheckup -> "coursecheck-$lastLessonId"
        CourseMistakes -> "coursemistakes"
    }

    val title: String
        get() = when (this) {
            Placement -> "Placement test"
            is Checkpoint -> "N$jlpt checkpoint"
            Quick -> "Quick quiz"
            Listening -> "Listening quiz"
            is Grammar -> "N$jlpt grammar"
            is Reading -> "N$jlpt reading"
            is Story -> "Story check"
            is CourseLesson -> "Lesson test"
            is CourseReview -> "Test yourself"
            is CourseCheckup -> "Checkup"
            CourseMistakes -> "Check my mistakes"
        }

    /**
     * The JLPT number the result is stored against: the level the test is about, or for a
     * placement test the level it ended at ([placementLevel]; 0 = Beginner).
     */
    fun savedLevel(placementLevel: JlptLevel?): Int? = if (this == Placement) placementLevel?.jlpt ?: 0 else jlpt

    /** Only a checkpoint and a course lesson test are passed or failed. */
    fun passed(correct: Int, total: Int): Boolean? = when (this) {
        is Checkpoint -> total > 0 && correct.toDouble() / total >= CHECKPOINT_PASS_FRACTION
        is CourseLesson, is CourseCheckup -> total > 0 && correct.toDouble() / total >= COURSE_PASS_FRACTION
        is Story -> total > 0 && correct.toDouble() / total >= STORY_PASS_FRACTION
        else -> null
    }

    /** A course lesson test or a checkup: passed or failed, and worth taking again. */
    val isCourseGraded: Boolean get() = this is CourseLesson || this is CourseCheckup

    /**
     * The line under the score of a test that is passed or failed ([passed] from [passed]).
     * [resultTitle] is the saved result's title ("N5 checkpoint").
     */
    fun resultMessage(passed: Boolean, total: Int, resultTitle: String): String {
        val name = if (this is CourseCheckup) "checkup" else "lesson"
        return when {
            this is Story && passed -> "Well read! You understood the story."
            this is Story -> "Not yet. Read the story again, then try once more."
            isCourseGraded && passed -> "${name.replaceFirstChar { it.uppercase() }} passed!"
            isCourseGraded -> "Not yet: ${kotlin.math.ceil(total * COURSE_PASS_FRACTION).toInt()} right out of $total passes the $name. Look over what you missed, then try again."
            passed -> "Passed! You know ${resultTitle.substringBefore(' ')} well."
            else -> "Not yet. Keep studying and try again."
        }
    }

    /** The number of questions is not known up front. */
    val adaptive: Boolean get() = this == Placement

    companion object {
        fun decode(value: String): QuizKind = when {
            value == "placement" -> Placement
            value == "listening" -> Listening
            value == "coursemistakes" -> CourseMistakes
            value.startsWith("checkpoint-") -> Checkpoint(value.removePrefix("checkpoint-").toInt())
            value.startsWith("grammar-") -> value.removePrefix("grammar-").split("-").let { Grammar(it[0].toInt(), it[1].toInt()) }
            value.startsWith("reading-") -> Reading(value.removePrefix("reading-").toInt())
            value.startsWith("story-") -> value.removePrefix("story-").split("-").let { Story(it[0].toInt(), it[1].toInt()) }
            value.startsWith("coursecheck-") -> CourseCheckup(value.removePrefix("coursecheck-").toInt())
            value.startsWith("courseself-") -> CourseReview(value.removePrefix("courseself-").toInt())
            value.startsWith("course-") -> CourseLesson(value.removePrefix("course-").toInt())
            else -> Quick
        }
    }
}

/** What a [QuizRun] needs from the rest of the app: questions, and places to put the outcome. */
interface QuizBackend {
    /**
     * The questions of [kind]. [profileLevel] is the learner's level (quick and listening quizzes);
     * [stageLevel] is the JLPT number the adaptive placement test is asking about right now.
     */
    suspend fun questions(uid: String, kind: QuizKind, profileLevel: JlptLevel, stageLevel: Int): List<Question>

    suspend fun recordGrammar(uid: String, grammarId: Int, correct: Boolean, at: Long)

    /**
     * Saves the answers of a course test ([kind] is a course kind). Returns the course entry to take
     * next, when the kind has one to suggest.
     */
    suspend fun recordCourse(uid: String, kind: QuizKind, answers: List<CourseAnswer>, at: Long): Int? = null

    suspend fun saveResult(result: TestResultEntity)
    suspend fun addWordsToFlashcards(uid: String, wordIds: List<Int>, now: Instant)

    /** The ids in [wordIds] that do not have a flashcard yet. */
    suspend fun withoutFlashcards(uid: String, wordIds: List<Int>): List<Int>
    suspend fun saveProfile(uid: String, profile: StudyProfile)
}

/** [QuizBackend] on the app's repositories. */
class RepositoryQuizBackend @Inject constructor(
    private val quizzes: QuizRepository,
    private val grammar: GrammarRepository,
    private val course: CourseRepository,
    private val reading: ReadingRepository,
    private val stories: StoryRepository,
    private val study: StudyRepository,
    private val profiles: StudyProfileRepository,
) : QuizBackend {
    override suspend fun questions(uid: String, kind: QuizKind, profileLevel: JlptLevel, stageLevel: Int): List<Question> = when (kind) {
        QuizKind.Placement -> (
            quizzes.placementStage(stageLevel, PLACEMENT_WORDS) +
                grammar.practice(uid, stageLevel, null, PLACEMENT_GRAMMAR, favorUnknown = false)
            ).shuffled()
        is QuizKind.Checkpoint -> (
            quizzes.checkpoint(kind.jlpt) + grammar.practice(uid, kind.jlpt, null, CHECKPOINT_GRAMMAR, favorUnknown = false)
            ).shuffled()
        QuizKind.Quick -> quizzes.quick(uid, profileLevel)
        QuizKind.Listening -> quizzes.listening(uid, profileLevel)
        is QuizKind.Reading -> reading.questions(kind.jlpt)
        is QuizKind.Story -> stories.questions(kind.storyId)
        is QuizKind.Grammar -> grammar.practice(uid, kind.jlpt, kind.pointId.takeIf { it != 0 }, learnedOnly = true)
        is QuizKind.CourseLesson -> course.lessonTest(uid, kind.lessonId)
        is QuizKind.CourseReview -> course.selfTest(uid, kind.count)
        is QuizKind.CourseCheckup -> course.checkupTest(uid, kind.lastLessonId)
        QuizKind.CourseMistakes -> course.mistakesTest(uid)
    }

    override suspend fun recordCourse(uid: String, kind: QuizKind, answers: List<CourseAnswer>, at: Long): Int? = when (kind) {
        is QuizKind.CourseLesson -> course.recordLessonTest(uid, kind.lessonId, answers, at)
        is QuizKind.CourseReview, QuizKind.CourseMistakes -> { course.recordSelfTest(uid, answers, at); null }
        is QuizKind.CourseCheckup -> { course.recordCheckup(uid, kind.lastLessonId, answers, at); null }
        else -> null
    }

    override suspend fun recordGrammar(uid: String, grammarId: Int, correct: Boolean, at: Long) = grammar.record(uid, grammarId, correct, at)
    override suspend fun saveResult(result: TestResultEntity) = quizzes.save(result)
    override suspend fun addWordsToFlashcards(uid: String, wordIds: List<Int>, now: Instant) =
        wordIds.forEach { study.addToStudy(uid, ItemRef(ItemType.Word, it), now) }

    override suspend fun withoutFlashcards(uid: String, wordIds: List<Int>): List<Int> {
        val started = study.startedWordIds(uid)
        return wordIds.filter { it !in started }
    }

    override suspend fun saveProfile(uid: String, profile: StudyProfile) = profiles.save(uid, profile)

    private companion object {
        /** A placement stage: words and grammar of one level (see [PlacementTest]). */
        const val PLACEMENT_WORDS = 4
        const val PLACEMENT_GRAMMAR = 2

        /** A checkpoint: 12 words and 6 kanji from [QuizRepository.checkpoint], plus this many grammar blanks. */
        const val CHECKPOINT_GRAMMAR = 12
    }
}

/** A question that was answered wrong: what was asked, what was right and what the learner picked. */
data class MissedQuestion(
    val prompt: String,
    val hint: String?,
    val correct: String,
    val chosen: String,
    val note: String?,
    /** Furigana markup of the texts above, by plain text (see [Question.ruby]). */
    val ruby: Map<String, String> = emptyMap(),
    val furigana: Boolean = true,
    /** The English translation of the sentence asked about (course questions). */
    val translation: String? = null,
)

data class QuizResult(
    val title: String,
    val correct: Int,
    val total: Int,
    /** Checkpoint only: reached the pass mark. */
    val passed: Boolean?,
    /** Placement only: the hardest level passed. */
    val placementLevel: JlptLevel?,
    val missedWordIds: List<Int>,
    /** The questions answered wrong, in order. */
    val missed: List<MissedQuestion> = emptyList(),
    /** The missed words that are not in the flashcards yet: what "add missed words" would add. */
    val missedNewWordIds: List<Int> = missedWordIds,
    val currentLevel: JlptLevel?,
    val missedAdded: Boolean = false,
    val levelApplied: Boolean = false,
    /** Course lesson test: the entry to take next, if any. */
    val nextLessonId: Int? = null,
)

data class QuizRunState(
    val title: String = "",
    val loading: Boolean = true,
    val question: Question? = null,
    /** 1-based number of the current question. */
    val number: Int = 0,
    /** Known total, or null for the adaptive placement test. */
    val total: Int? = null,
    val selected: Int? = null,
    /** An order question that was answered: the arrangement the learner made, pieces joined. */
    val arranged: String? = null,
    val result: QuizResult? = null,
    val error: String? = null,
    /** Goes up by one each time a question is put on screen (so a listening question's audio plays once). */
    val shown: Int = 0,
    /** Whether the answer just given was right; null before answering. */
    val right: Boolean? = null,
    /** A train builder that was answered: the ids of the pieces put on the track, in order. */
    val built: List<Int>? = null,
    /** A train builder answered wrong: what is wrong with the train. */
    val trainMessage: String? = null,
    /** A course question missed earlier in this test, asked again at the end (unscored). */
    val retry: Boolean = false,
    /** Course tests on the first pass: how many missed questions come back after the last one. */
    val retriesAhead: Int = 0,
)

/**
 * One test taken by one learner: building the questions, answering them, the adaptive placement
 * stages, scoring, saving the result, and what can be done with it afterwards (add missed words to
 * the flashcards, adopt the placement level). Everything on screen is in [state]; speech and the
 * screen's lifecycle stay outside. Call [start] once.
 */
class QuizRun(
    private val uid: String,
    private val kind: QuizKind,
    private val profile: StudyProfile?,
    private val backend: QuizBackend,
    private val clock: StudyClock,
    private val now: () -> Instant = Instant::now,
) {
    private val _state = MutableStateFlow(QuizRunState(title = kind.title))
    val state: StateFlow<QuizRunState> = _state.asStateFlow()

    private val queue = ArrayDeque<Question>()
    private val answered = mutableListOf<Answered>()

    /** Course tests: the questions missed on the first pass, asked once more at the end; [retrying] while they are. */
    private val retries = mutableListOf<Question>()
    private var retrying = false
    private var retryCount = 0
    private val placement = PlacementTest()
    private val profileLevel = profile?.level ?: JlptLevel.N5
    private var advancing = false

    suspend fun start() {
        val questions = backend.questions(uid, kind, profileLevel, placement.level)
        if (questions.isEmpty()) {
            _state.update { it.copy(loading = false, error = "Not enough material to build this test yet.") }
            return
        }
        queue.addAll(questions)
        clock.start()
        showNext(total = if (kind.adaptive) null else questions.size)
    }

    suspend fun choose(index: Int) {
        val current = _state.value.question ?: return
        if (_state.value.selected != null || index !in current.options.indices) return
        val correct = index == current.answer
        record(current, correct, current.options[index])
        if (kind.adaptive) placement.answer(correct)
        _state.update { it.copy(selected = index, right = correct) }
        if (!retrying) current.grammarId?.let { backend.recordGrammar(uid, it, correct, now().toEpochMilli()) }
    }

    /**
     * Answers a train builder: [pieceIds] are the ids of the pieces in the order the learner put them on the track
     * (not every piece is used: some are distractors).
     */
    suspend fun buildTrain(pieceIds: List<Int>) {
        val current = _state.value.question ?: return
        val pieces = current.pieces ?: return
        val sentence = current.sentence ?: return
        if (_state.value.selected != null || pieceIds.isEmpty() || pieceIds.distinct() != pieceIds) return
        val byId = pieces.associateBy { it.id }
        val texts = pieceIds.map { byId[it]?.text ?: return }
        val check = checkTrain(sentence, texts)
        record(current, check.right, texts.joinToString(""))
        _state.update { it.copy(selected = 0, right = check.right, built = pieceIds, trainMessage = check.message) }
    }

    /** Counts an answer: on the first pass it is scored (and a missed course question will come back); a retry is not. */
    private fun record(question: Question, correct: Boolean, chosen: String) {
        clock.tap(reviews = 1)
        if (retrying) return
        answered += Answered(question, correct, chosen)
        if (!correct && kind.isCourse) retries += question
        _state.update { it.copy(retriesAhead = retries.size) }
    }

    /** Answers an order question: [order] holds the indexes of its tiles in the order the learner put them. */
    suspend fun arrange(order: List<Int>) {
        val current = _state.value.question ?: return
        val tiles = current.tiles ?: return
        if (_state.value.selected != null || order.sorted() != tiles.indices.toList()) return
        val text = order.joinToString("") { tiles[it] }
        val correct = current.isArrangementRight(text)
        record(current, correct, text)
        _state.update { it.copy(selected = 0, arranged = text, right = correct) }
    }

    suspend fun next() {
        if (_state.value.selected == null || advancing) return
        advancing = true // a second tap while the result saves must not finish the test twice
        clock.tap()
        if (queue.isNotEmpty()) return showNext(_state.value.total)
        if (!retrying && retries.isNotEmpty()) {
            // the missed ones once more, in a new order, before the result
            retrying = true
            queue.addAll(retries.shuffled())
            retryCount = retries.size
            retries.clear()
            return showNext(retryCount)
        }
        if (kind.adaptive && !placement.finished) {
            _state.update { it.copy(loading = true) }
            queue.addAll(backend.questions(uid, kind, profileLevel, placement.level))
            if (queue.isNotEmpty()) return showNext(null)
        }
        finish()
    }

    /** Puts the words that were missed into the flashcards, as new cards for today. */
    suspend fun addMissedToFlashcards() {
        val result = _state.value.result ?: return
        backend.addWordsToFlashcards(uid, result.missedNewWordIds, now())
        _state.update { it.copy(result = result.copy(missedAdded = true)) }
    }

    /** Placement only: make the placement result the learner's study level. */
    suspend fun applyPlacementLevel() {
        val current = profile ?: return
        val result = _state.value.result ?: return
        val level = result.placementLevel ?: return
        backend.saveProfile(uid, current.copy(level = level))
        _state.update { it.copy(result = result.copy(levelApplied = true)) }
    }

    fun pause() = clock.pause()

    fun resume() = clock.resume()

    private fun showNext(total: Int?) {
        advancing = false
        val question = queue.removeFirst()
        val number = if (retrying) retryCount - queue.size else answered.size + 1
        _state.update {
            it.copy(
                loading = false, question = question, number = number, total = total, selected = null, arranged = null,
                shown = it.shown + 1, right = null, built = null, trainMessage = null, retry = retrying,
            )
        }
    }

    private suspend fun finish() {
        val correct = answered.count { it.correct }
        val total = answered.size
        val missedAnswers = answered.filter { !it.correct }
        val missed = missedAnswers.mapNotNull { it.question.wordId }.distinct()
        val missedNew = if (missed.isEmpty()) emptyList() else backend.withoutFlashcards(uid, missed)
        val missedList = missedAnswers.map { (q, _, chosen) ->
            // A course question may have no prompt text, only an instruction ("Spot the mistake"): that is then what was asked.
            val asked = q.prompt.ifBlank { q.instruction.orEmpty() }
            val detail = if (q.prompt.isBlank()) q.hint else listOfNotNull(q.instruction, q.hint).joinToString(" · ").ifBlank { null }
            MissedQuestion(q.note?.takeIf { q.kind == QuestionKind.WordListening } ?: asked, detail, q.correctOption, chosen, q.note?.takeIf { q.kind != QuestionKind.WordListening }, q.ruby, q.furigana, q.translation)
        }
        val placementLevel = if (kind.adaptive) placement.result else null
        backend.saveResult(
            TestResultEntity(
                uid = uid, type = kind.testType, level = kind.savedLevel(placementLevel),
                correct = correct, total = total, takenAt = now().toEpochMilli(),
            ),
        )
        val courseAnswers = answered.mapNotNull { a ->
            val lesson = a.question.courseLesson ?: return@mapNotNull null
            val id = a.question.courseQuestion ?: return@mapNotNull null
            CourseAnswer(lesson, id, a.correct)
        }
        val nextLessonId = if (courseAnswers.isEmpty()) null else backend.recordCourse(uid, kind, courseAnswers, now().toEpochMilli())
        clock.finish()
        _state.update {
            it.copy(
                loading = false,
                question = null,
                result = QuizResult(
                    title = kind.title, correct = correct, total = total, passed = kind.passed(correct, total),
                    placementLevel = placementLevel, missedWordIds = missed, missed = missedList, missedNewWordIds = missedNew,
                    currentLevel = profile?.level, nextLessonId = nextLessonId,
                ),
            )
        }
    }
}

/** One answered question: [chosen] is the text of the option picked, or of the arrangement made. */
private data class Answered(val question: Question, val correct: Boolean, val chosen: String)
