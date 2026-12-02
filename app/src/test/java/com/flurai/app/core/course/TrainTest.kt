package com.flurai.app.core.course

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TrainTest {
    private val sakura = Sentence(
        segments = listOf(Segment(Role.A, "さくら", particle = "が"), Segment(Role.B, "あるく", engine = "verb")),
        en = "Sakura walks.",
    )

    /** 私がケーキを食べる: two cars with logical particles and an engine. */
    private val cake = Sentence(
        segments = listOf(Segment(Role.A, "私", particle = "が"), Segment(Role.WHITE, "ケーキ", particle = "を"), Segment(Role.B, "食べる", engine = "verb")),
    )

    /** 私は（∅が）学生だ: a flag, a zero car and a copula engine. */
    private val student = Sentence(
        segments = listOf(Segment(Role.FLAG, "私", particle = "は"), Segment(Role.ZERO, particle = "が", stands = "I"), Segment(Role.B, "学生だ", engine = "copula")),
    )

    @Test
    fun theAnswerIsEveryWordParticleAndEngineInOrder() {
        assertEquals(listOf("さくら", "が", "あるく"), trainAnswer(sakura))
        assertEquals(listOf("私", "は", ZERO_MARK, "が", "学生だ"), trainAnswer(student))
    }

    @Test
    fun theRightTrainIsRight() {
        assertTrue(checkTrain(sakura, listOf("さくら", "が", "あるく")).right)
        assertTrue(checkTrain(student, listOf("私", "は", ZERO_MARK, "が", "学生だ")).right)
    }

    @Test
    fun carsWithLogicalParticlesMayChangePlaces() {
        assertTrue(checkTrain(cake, listOf("ケーキ", "を", "私", "が", "食べる")).right)
    }

    @Test
    fun aWhiteEngineKeepsTheTrainInOrder() {
        val red = Sentence(
            segments = listOf(Segment(Role.WHITE_ENGINE, "赤い"), Segment(Role.A, "ペン", particle = "が"), Segment(Role.B, "ある", engine = "verb")),
        )
        assertTrue(checkTrain(red, listOf("赤い", "ペン", "が", "ある")).right)
        assertFalse(checkTrain(red, listOf("ペン", "が", "赤い", "ある")).right)
    }

    @Test
    fun aWrongTrainSaysWhatIsWrong() {
        assertTrue(checkTrain(sakura, listOf("さくら", "が")).message!!.contains("ends with its engine"))
        assertTrue(checkTrain(sakura, listOf("あるく", "さくら", "が")).message!!.contains("ends with its engine"))
        assertTrue(checkTrain(sakura, listOf("ペン", "が", "あるく")).message!!.contains("main carriage"))
        assertTrue(checkTrain(cake, listOf("私", "が", "ペン", "を", "食べる")).message!!.contains("another car"))
        assertTrue(checkTrain(sakura, emptyList()).message!!.contains("empty"))
        // a wrong engine at the end is named, not called a missing one
        assertTrue(checkTrain(sakura, listOf("さくら", "が", "赤い")).message!!.startsWith("赤い is not the engine"))
        assertTrue(checkTrain(student, listOf("私", "は", ZERO_MARK, "が", "学生")).message!!.contains("学生 alone can't pull the train"))
    }

    @Test
    fun theBuilderOffersEachPieceInItsGroupOnce() {
        val pieces = trainPieces(sakura, listOf(Segment(Role.WHITE, "ペン", particle = "が"), Segment(Role.B, "赤い")), Random(3))
        assertEquals(listOf("さくら", "が", "あるく", "ペン", "赤い").sorted(), pieces.map { it.text }.sorted())
        assertEquals(pieces.indices.toList(), pieces.map { it.id })
        assertEquals(PieceKind.Flag, trainPieces(student, emptyList(), Random(1)).first { it.text == "は" }.kind)
    }

    @Test
    fun aBuiltTrainIsDrawnCarByCar() {
        val pieces = trainPieces(student, emptyList(), Random(5))
        fun piece(text: String) = pieces.first { it.text == text }
        val cars = builtCars(listOf(piece("私"), piece("は"), piece(ZERO_MARK), piece("が"), piece("学生だ")))
        assertEquals(listOf(Role.FLAG, Role.ZERO, Role.B), cars.map { it.segment.role })
        assertEquals(listOf(piece("私").id, piece("は").id), cars[0].pieceIds)
        // a word whose particle has not come yet is a car of its own
        assertEquals(listOf(Role.WHITE), builtCars(listOf(piece("私"))).map { it.segment.role })
    }

    @Test
    fun aGapCanHideAParticleAWordOrTheEndOfAWord() {
        val red = Sentence(segments = listOf(Segment(Role.A, "ペン", particle = "が"), Segment(Role.B, "赤い", engine = "adjective")))
        assertEquals(listOf("ペン", "", "赤い"), gapPieces(red, GapBlank(0, "particle")).map { it.text })
        assertEquals(listOf("ペンが", "赤", ""), gapPieces(red, GapBlank(1, "end", 1)).map { it.text })
        assertEquals(listOf("", "が", "赤い"), gapPieces(red, GapBlank(0, "text")).map { it.text })
        // the word before a blank ending keeps its readings
        val japanese = Sentence(segments = listOf(Segment(Role.A, "さくら", particle = "が"), Segment(Role.B, "日本人だ", engine = "copula", ruby = "{日|に}{本|ほん}{人|じん}だ")))
        assertEquals("{日|に}{本|ほん}{人|じん}", gapPieces(japanese, GapBlank(1, "end", 1))[1].ruby)
    }

    @Test
    fun aSentenceIsWrittenWithUnseenPartsInBracketsAndSpokenWithout() {
        val unseen = Sentence(segments = listOf(Segment(Role.FLAG, "私", particle = "は", unseen = true), Segment(Role.B, "学生だ", engine = "copula")))
        assertEquals("（私は）学生だ。", unseen.text)
        assertEquals("学生だ", unseen.spoken)
        assertEquals("Engine: だ · A = B", engineCaption(unseen.engine))
    }
}
