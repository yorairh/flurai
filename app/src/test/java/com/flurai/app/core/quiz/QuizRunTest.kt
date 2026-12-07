package com.flurai.app.core.quiz

import com.flurai.app.core.activity.StudyClock
import com.flurai.app.core.course.CourseAnswer
import com.flurai.app.core.model.JlptLevel
import com.flurai.app.core.profile.StudyProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** A whole test from the learner's side: what is on screen after each tap, and what gets saved. */
class QuizRunTest {
    private var time = Instant.parse("2026-03-10T10:00:00Z")
    private val profile = StudyProfile(JlptLevel.N4, 15, com.flurai.app.core.study.DailyPlan.default(10), true, true)
    private val credited = mutableListOf<Pair<Int, Int>>()

    private class FakeBackend : QuizBackend {
        var questions: List<Question> = emptyList()
        val stagesAsked = mutableListOf<Int>()
        val saved = mutableListOf<TestResultEntity>()
        val grammar = mutableListOf<Triple<Int, Boolean, Long>>()
        val flashcards = mutableListOf<Int>()
        var savedProfile: StudyProfile? = null

        override suspend fun questions(uid: String, kind: QuizKind, profileLevel: JlptLevel, stageLevel: Int): List<Question> {
            if (kind != QuizKind.Placement) return questions
            stagesAsked += stageLevel
            return (0 until 6).map { question(100 * stageLevel + it, level = stageLevel) }
        }

        override suspend fun recordGrammar(uid: String, grammarId: Int, correct: Boolean, at: Long) { grammar += Triple(grammarId, correct, at) }
        override suspend fun saveResult(result: TestResultEntity) { saved += result }
        override suspend fun addWordsToFlashcards(uid: String, wordIds: List<Int>, now: Instant) { flashcards += wordIds }
        /** Word ids that already have a flashcard in this fake. */
        val alreadyStudied = mutableSetOf<Int>()
        override suspend fun withoutFlashcards(uid: String, wordIds: List<Int>): List<Int> = wordIds.filter { it !in alreadyStudied }
        override suspend fun saveProfile(uid: String, profile: StudyProfile) { savedProfile = profile }

        val course = mutableListOf<CourseAnswer>()
        var nextLesson: Int? = null
        override suspend fun recordCourse(uid: String, kind: QuizKind, answers: List<CourseAnswer>, at: Long): Int? {
            course += answers
            return nextLesson
        }
    }

    private val backend = FakeBackend()

    private fun run(kind: QuizKind) = QuizRun(
        "u", kind, profile, backend,
        StudyClock({ "u" }, { time }) { _, _, seconds, reviews -> credited += seconds to reviews },
        now = { time },
    )

    /** Answers the current question right (index 0 is the answer) or wrong, then moves on. */
    private suspend fun QuizRun.answer(right: Boolean) {
        time = time.plusSeconds(5)
        choose(if (right) 0 else 1)
        next()
    }

    /** Answers the missed course questions that come back at the end, until the result is there. */
    private suspend fun QuizRun.finishRetries(right: Boolean = true) {
        var guard = 0
        while (state.value.result == null && guard++ < 100) answer(right)
    }

    // -- a checkpoint ----------------------------------------------------------------------------------

    @Test
    fun aCheckpointIsPassedAtEightyPercentAndSavedAgainstItsLevel() = runTest {
        backend.questions = (1..10).map { question(it) }
        val run = run(QuizKind.Checkpoint(5))
        run.start()
        assertEquals("N5 checkpoint", run.state.value.title)
        assertEquals(10, run.state.value.total)
        assertEquals(1, run.state.value.number)

        repeat(10) { run.answer(right = it < 8) }

        val result = run.state.value.result!!
        assertEquals(8, result.correct)
        assertEquals(true, result.passed)
        assertNull(run.state.value.question)
        val saved = backend.saved.single()
        assertEquals(TestType.Checkpoint, saved.type)
        assertEquals(5, saved.level)
        assertEquals(8, saved.correct)
        assertEquals(10, saved.total)
    }

    @Test
    fun sevenOutOfTenFailsACheckpoint() = runTest {
        backend.questions = (1..10).map { question(it) }
        val run = run(QuizKind.Checkpoint(3))
        run.start()
        repeat(10) { run.answer(right = it < 7) }

        assertEquals(false, run.state.value.result!!.passed)
    }

    @Test
    fun aQuickQuizHasNoPassMarkAndNoLevel() = runTest {
        backend.questions = (1..3).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()
        repeat(3) { run.answer(right = true) }

        assertNull(run.state.value.result!!.passed)
        assertNull(backend.saved.single().level)
        assertEquals(TestType.Quick, backend.saved.single().type)
    }

    @Test
    fun theNumberAndProgressFollowTheQuestions() = runTest {
        backend.questions = (1..3).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()
        assertEquals(1, run.state.value.number)
        run.answer(true)
        assertEquals(2, run.state.value.number)
        assertNull(run.state.value.selected)
    }

    // -- taps ----------------------------------------------------------------------------------------

    @Test
    fun aSecondAnswerToTheSameQuestionIsIgnored() = runTest {
        backend.questions = (1..2).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()

        run.choose(0)
        run.choose(1)
        run.next()
        run.next() // moves on only once; this one answers nothing yet
        run.choose(0)
        run.next()

        val saved = backend.saved.single()
        assertEquals(2, saved.total)
        assertEquals(2, saved.correct)
    }

    @Test
    fun tappingNextTwiceOnTheLastQuestionSavesOnce() = runTest {
        backend.questions = listOf(question(1))
        val run = run(QuizKind.Quick)
        run.start()
        run.choose(0)

        run.next()
        run.next()

        assertEquals(1, backend.saved.size)
    }

    @Test
    fun nextDoesNothingUntilAnAnswerWasChosen() = runTest {
        backend.questions = (1..2).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()

        run.next()

        assertEquals(1, run.state.value.number)
        assertTrue(backend.saved.isEmpty())
    }

    @Test
    fun withoutQuestionsTheRunSaysSoInsteadOfLoadingForever() = runTest {
        val run = run(QuizKind.Quick)
        run.start()

        assertFalse(run.state.value.loading)
        assertNotNull(run.state.value.error)
        assertTrue(backend.saved.isEmpty())
    }

    // -- what is done with the answers ---------------------------------------------------------------

    @Test
    fun missedWordsCanBeAddedToTheFlashcardsOnce() = runTest {
        backend.questions = listOf(question(1, wordId = 11), question(2, wordId = 12), question(3, wordId = 11))
        val run = run(QuizKind.Quick)
        run.start()
        run.answer(false)
        run.answer(true)
        run.answer(false)

        assertEquals(listOf(11), run.state.value.result!!.missedWordIds) // listed once even if missed twice
        run.addMissedToFlashcards()
        assertEquals(listOf(11), backend.flashcards)
        assertTrue(run.state.value.result!!.missedAdded)
    }

    @Test
    fun theResultListsWhatWasMissedWithTheRightAnswerAndTheChoice() = runTest {
        backend.questions = listOf(question(1, wordId = 11), question(2, wordId = 12), question(3, wordId = 13))
        val run = run(QuizKind.Quick)
        run.start()
        run.answer(true)
        run.answer(false)  // option 1 ("wrong") is picked by the helper
        run.answer(false)

        val missed = run.state.value.result!!.missed
        assertEquals(listOf("q2", "q3"), missed.map { it.prompt })
        assertEquals(listOf("right", "right"), missed.map { it.correct })
        assertEquals(listOf("wrong", "wrong"), missed.map { it.chosen })
    }

    @Test
    fun onlyMissedWordsWithoutAFlashcardAreOfferedToAdd() = runTest {
        backend.alreadyStudied += 11
        backend.questions = listOf(question(1, wordId = 11), question(2, wordId = 12))
        val run = run(QuizKind.Quick)
        run.start()
        run.answer(false)
        run.answer(false)

        val result = run.state.value.result!!
        assertEquals(listOf(11, 12), result.missedWordIds)
        assertEquals(listOf(12), result.missedNewWordIds) // 11 already has a card
        run.addMissedToFlashcards()
        assertEquals(listOf(12), backend.flashcards)
    }

    @Test
    fun aGrammarAnswerIsRecordedAgainstItsPoint() = runTest {
        backend.questions = listOf(question(1, grammarId = 501), question(2, grammarId = 502))
        val run = run(QuizKind.Grammar(5))
        run.start()
        run.answer(true)
        run.answer(false)

        assertEquals(listOf(501 to true, 502 to false), backend.grammar.map { it.first to it.second })
        assertEquals(TestType.Grammar, backend.saved.single().type)
        assertEquals(5, backend.saved.single().level)
    }

    @Test
    fun everyAnswerCountsAsAReviewAndTheFinishStopsTheClock() = runTest {
        backend.questions = (1..3).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()
        repeat(3) { run.answer(true) }

        assertEquals(3, credited.sumOf { it.second })
        assertTrue(credited.sumOf { it.first } >= 15)
        val before = credited.size
        time = time.plusSeconds(600)
        run.resume() // finished: the clock stays stopped
        run.pause()
        assertEquals(before, credited.size)
    }

    // -- the placement test ----------------------------------------------------------------------------

    @Test
    fun answeringEverythingRightClimbsFromN5ToN1() = runTest {
        val run = run(QuizKind.Placement)
        run.start()
        assertNull(run.state.value.total) // the length is not known in advance

        repeat(30) { run.answer(true) }

        assertEquals(listOf(5, 4, 3, 2, 1), backend.stagesAsked)
        assertEquals(JlptLevel.N1, run.state.value.result!!.placementLevel)
        assertEquals(1, backend.saved.single().level)
        assertEquals(TestType.Placement, backend.saved.single().type)
    }

    @Test
    fun failingN5EndsAtBeginnerAfterOneStage() = runTest {
        val run = run(QuizKind.Placement)
        run.start()

        repeat(6) { run.answer(false) }

        assertEquals(listOf(5), backend.stagesAsked)
        assertEquals(JlptLevel.Beginner, run.state.value.result!!.placementLevel)
        assertEquals(0, backend.saved.single().level)
    }

    @Test
    fun passingN5AndN4ButFailingN3PlacesTheLearnerAtN4() = runTest {
        val run = run(QuizKind.Placement)
        run.start()

        repeat(12) { run.answer(true) }
        assertFalse(run.state.value.loading)
        assertEquals(3, run.state.value.question!!.level)
        repeat(6) { run.answer(false) }

        assertEquals(JlptLevel.N4, run.state.value.result!!.placementLevel)
        assertEquals(listOf(5, 4, 3), backend.stagesAsked)
    }

    @Test
    fun aPlacementResultOnlyChangesTheProfileWhenTheLearnerChoosesToStudyFromIt() = runTest {
        val run = run(QuizKind.Placement)
        run.start()
        repeat(12) { run.answer(it < 6) } // N5 passed, N4 failed: the suggestion is N5

        assertEquals(JlptLevel.N5, run.state.value.result!!.placementLevel)
        assertNull(backend.savedProfile) // finishing the test changes nothing

        run.applyPlacementLevel()

        assertEquals(profile.copy(level = JlptLevel.N5), backend.savedProfile)
        assertTrue(run.state.value.result!!.levelApplied)
    }

    // -- the kinds themselves ----------------------------------------------------------------------------

    // -- the grammar course -----------------------------------------------------------------------------

    private fun courseQuestion(n: Int, lesson: Int = 3) = question(n).copy(
        kind = QuestionKind.CourseChoice, instruction = "Pick the subject", courseLesson = lesson, courseQuestion = n,
    )

    @Test
    fun aCourseLessonTestIsPassedAtEightyPercentAndEveryAnswerIsRecordedAgainstItsQuestion() = runTest {
        backend.questions = (1..10).map { courseQuestion(it) }
        backend.nextLesson = 40
        val run = run(QuizKind.CourseLesson(3))
        run.start()

        repeat(10) { run.answer(right = it < 8) }
        run.finishRetries()

        val result = run.state.value.result!!
        assertEquals(true, result.passed)
        assertEquals(40, result.nextLessonId)
        assertEquals(10, backend.course.size)
        assertEquals(listOf(9, 10), backend.course.filter { !it.correct }.map { it.questionId })
        assertTrue(backend.course.all { it.lessonId == 3 })
        val saved = backend.saved.single()
        assertEquals(TestType.Course, saved.type)
        assertNull(saved.level)
    }

    @Test
    fun aCheckupIsScoredOverAllItsQuestionsAndPassesAtEightyPercent() = runTest {
        backend.questions = (1..20).map { courseQuestion(it, lesson = 1 + it % 5) }
        val run = run(QuizKind.CourseCheckup(50))
        run.start()
        repeat(20) { run.answer(right = it < 16) }
        run.finishRetries()

        val result = run.state.value.result!!
        assertEquals(16, result.correct)
        assertEquals(20, result.total)
        assertEquals(true, result.passed)
        assertEquals("Checkup", result.title)
        assertEquals(4, backend.course.count { !it.correct })
    }

    @Test
    fun aCourseLessonTestUnderEightyPercentIsNotPassed() = runTest {
        backend.questions = (1..10).map { courseQuestion(it) }
        val run = run(QuizKind.CourseLesson(3))
        run.start()
        repeat(10) { run.answer(right = it < 7) }
        run.finishRetries()
        assertEquals(false, run.state.value.result!!.passed)
    }

    @Test
    fun testYourselfHasNoPassMarkButStillRecordsWhatWasMissed() = runTest {
        backend.questions = (1..4).map { courseQuestion(it, lesson = it) }
        val run = run(QuizKind.CourseReview(10))
        run.start()
        repeat(4) { run.answer(right = it != 2) }
        run.finishRetries()
        assertNull(run.state.value.result!!.passed)
        assertEquals(listOf(3), backend.course.filter { !it.correct }.map { it.lessonId })
    }

    @Test
    fun anOrderQuestionIsRightOnlyWhenThePiecesAreInTheRightOrder() = runTest {
        val order = Question(
            kind = QuestionKind.CourseOrder, prompt = "I eat sushi.", hint = null, options = listOf("私は", "すしを", "食べる"), answer = 0,
            level = 5, instruction = "Put the pieces in order", tiles = listOf("食べる", "私は", "すしを"), correctText = "私はすしを食べる",
            courseLesson = 3, courseQuestion = 1,
        )
        backend.questions = listOf(order, order.copy(courseQuestion = 2))
        val run = run(QuizKind.CourseLesson(3))
        run.start()

        run.arrange(listOf(0, 0, 1)) // not every piece exactly once: ignored
        assertNull(run.state.value.selected)
        run.arrange(listOf(1, 2, 0))
        assertEquals("私はすしを食べる", run.state.value.arranged)
        run.next()
        run.arrange(listOf(0, 1, 2)) // 食べる first: wrong
        run.next()
        // the missed question comes back once, unscored
        assertTrue(run.state.value.retry)
        run.arrange(listOf(1, 2, 0))
        run.next()

        val result = run.state.value.result!!
        assertEquals(1, result.correct)
        assertEquals("食べる私はすしを", result.missed.single().chosen)
        assertEquals("私はすしを食べる", result.missed.single().correct)
    }

    @Test
    fun aMissedCourseQuestionWithoutAPromptShowsItsInstructionAsWhatWasAsked() = runTest {
        backend.questions = listOf(courseQuestion(1).copy(prompt = ""), courseQuestion(2).copy(prompt = "さくらが歩く"))
        val run = run(QuizKind.CourseLesson(3))
        run.start()
        run.answer(right = false)
        run.answer(right = false)
        run.finishRetries(right = false)

        val missed = run.state.value.result!!.missed
        assertEquals("Pick the subject", missed[0].prompt)
        assertNull(missed[0].hint)
        assertEquals("さくらが歩く", missed[1].prompt)
        assertEquals("Pick the subject", missed[1].hint)
    }

    @Test
    fun aMissedCourseQuestionComesBackOnceAtTheEndAndDoesNotCount() = runTest {
        backend.questions = (1..3).map { courseQuestion(it) }
        val run = run(QuizKind.CourseLesson(3))
        run.start()
        run.answer(right = true)
        run.answer(right = false)
        run.answer(right = true)

        val again = run.state.value
        assertNull(again.result)
        assertTrue(again.retry)
        assertEquals(2, again.question!!.courseQuestion)
        assertEquals(1, again.number)
        assertEquals(1, again.total)
        run.answer(right = true)

        val result = run.state.value.result!!
        assertEquals(2, result.correct)
        assertEquals(3, result.total)
        assertEquals(3, backend.course.size) // the second try is not saved
        assertEquals(listOf(2), backend.course.filter { !it.correct }.map { it.questionId })
    }

    @Test
    fun theLastQuestionKnowsMissedOnesComeBackAfterIt() = runTest {
        // so its button says Continue, not See result
        backend.questions = (1..2).map { courseQuestion(it) }
        val run = run(QuizKind.CourseLesson(3))
        run.start()
        run.answer(right = false)
        run.choose(0)
        assertEquals(1, run.state.value.retriesAhead)
        run.next()
        assertTrue(run.state.value.retry)
    }

    @Test
    fun aQuizThatIsNotPartOfTheCourseHasNoSecondTry() = runTest {
        backend.questions = (1..2).map { question(it) }
        val run = run(QuizKind.Quick)
        run.start()
        run.answer(right = false)
        run.answer(right = false)
        assertEquals(0, run.state.value.result!!.correct)
    }

    @Test
    fun aTrainBuilderIsRightWhenTheTrainIsAndSaysWhatIsWrongWhenNot() = runTest {
        val sentence = com.flurai.app.core.course.Sentence(
            segments = listOf(
                com.flurai.app.core.course.Segment("a", "さくら", particle = "が"),
                com.flurai.app.core.course.Segment("b", "あるく", engine = "verb"),
            ),
        )
        val pieces = com.flurai.app.core.course.trainPieces(sentence, listOf(com.flurai.app.core.course.Segment("b", "赤い")), kotlin.random.Random(1))
        fun id(text: String) = pieces.first { it.text == text }.id
        val train = Question(
            kind = QuestionKind.CourseTrain, prompt = "Sakura walks.", hint = null, options = emptyList(), answer = 0, level = 5,
            courseLesson = 3, courseQuestion = 1, sentence = sentence, pieces = pieces, correctText = "さくらがあるく",
        )
        backend.questions = listOf(train, train.copy(courseQuestion = 2))
        val run = run(QuizKind.CourseLesson(3))
        run.start()

        run.buildTrain(listOf(id("さくら"), id("が"), id("あるく")))
        assertEquals(true, run.state.value.right)
        run.next()
        run.buildTrain(listOf(id("さくら"), id("が"), id("赤い")))
        assertEquals(false, run.state.value.right)
        assertTrue(run.state.value.trainMessage!!.contains("engine"))
        run.next()
        run.buildTrain(listOf(id("さくら"), id("が"), id("あるく")))
        run.next()

        assertEquals(1, run.state.value.result!!.correct)
        assertEquals("さくらが赤い", run.state.value.result!!.missed.single().chosen)
    }

    @Test
    fun checkMyMistakesRecordsLikeTestYourself() {
        assertEquals("Check my mistakes", QuizKind.CourseMistakes.title)
        assertNull(QuizKind.CourseMistakes.passed(3, 3))
        assertTrue(QuizKind.CourseMistakes.isCourse)
    }

    @Test
    fun courseKindsHaveTheirOwnTitlesAndNoLevel() {
        assertEquals("Lesson test", QuizKind.CourseLesson(3).title)
        assertEquals("Test yourself", QuizKind.CourseReview(20).title)
        assertEquals(TestType.Course, QuizKind.CourseReview(20).testType)
        assertNull(QuizKind.CourseLesson(3).savedLevel(null))
        assertEquals(true, QuizKind.CourseLesson(3).passed(8, 10))
        assertEquals(false, QuizKind.CourseLesson(3).passed(7, 10))
        assertNull(QuizKind.CourseReview(20).passed(20, 20))
    }

    @Test
    fun everyKindSurvivesTheRouteRoundTrip() {
        val kinds = listOf(
            QuizKind.Placement, QuizKind.Quick, QuizKind.Listening, QuizKind.Checkpoint(3),
            QuizKind.Grammar(4), QuizKind.Grammar(2, 777), QuizKind.Reading(1),
            QuizKind.CourseLesson(750), QuizKind.CourseReview(20), QuizKind.CourseCheckup(50), QuizKind.CourseMistakes,
            QuizKind.Story(87, 5),
        )
        kinds.forEach { assertEquals(it, QuizKind.decode(it.encode())) }
    }

    @Test
    fun anUnknownRouteTextFallsBackToAQuickQuiz() {
        assertEquals(QuizKind.Quick, QuizKind.decode("nonsense"))
    }

    @Test
    fun eachKindKnowsItsTitleTypeAndLevel() {
        assertEquals("Placement test", QuizKind.Placement.title)
        assertEquals("N3 checkpoint", QuizKind.Checkpoint(3).title)
        assertEquals("N5 grammar", QuizKind.Grammar(5, 12).title)
        assertEquals("N2 reading", QuizKind.Reading(2).title)
        assertEquals(TestType.Listening, QuizKind.Listening.testType)
        assertEquals(TestType.Reading, QuizKind.Reading(2).testType)
        assertEquals(2, QuizKind.Reading(2).savedLevel(null))
        assertNull(QuizKind.Listening.savedLevel(null))
        assertEquals(0, QuizKind.Placement.savedLevel(null))
        assertEquals(3, QuizKind.Placement.savedLevel(JlptLevel.N3))
        assertEquals(TestType.Reading, QuizKind.Story(87, 5).testType)
        assertEquals(5, QuizKind.Story(87, 5).savedLevel(null))
        assertEquals(true, QuizKind.Story(87, 5).passed(5, 6))
        assertEquals(false, QuizKind.Story(87, 5).passed(4, 6))
        assertFalse(QuizKind.Story(87, 5).isCourse)
        assertTrue(QuizKind.Placement.adaptive)
        assertFalse(QuizKind.Quick.adaptive)
    }
}

private fun question(n: Int, level: Int = 5, wordId: Int? = null, grammarId: Int? = null) = Question(
    kind = QuestionKind.WordMeaning, prompt = "q$n", hint = null, options = listOf("right", "wrong", "x", "y"), answer = 0,
    level = level, wordId = wordId, grammarId = grammarId,
)
