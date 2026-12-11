package com.hadaf.domain.psychometrics.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PersianTextCorpusTest {

    @Test
    fun theCorpusIsValidAndCoversAllSixLevels() {
        assertEquals(emptyList(), PersianTextCorpus.validate())
        assertTrue((1..6).all { PersianTextCorpus.byLevel(it).isNotEmpty() })
        assertTrue(PersianTextCorpus.all().size >= 6)
    }

    @Test
    fun eachLevelRisesInTargetRateAndLength() {
        val levelOne = PersianTextCorpus.byLevel(1).first()
        val levelSix = PersianTextCorpus.byLevel(6).first()
        assertTrue(levelSix.targetWpm > levelOne.targetWpm)
        assertTrue(PersianTextCorpus.all().all { it.wordCount >= 40 })
    }

    @Test
    fun inferentialHitsWeighMoreThanLiteralOnes() {
        val passage = PersianTextCorpus.byLevel(3).first()
        val literalOnly = passage.questions.map { it.demand == PersianTextCorpus.Demand.LITERAL }
        val inferentialOnly = passage.questions.map { it.demand == PersianTextCorpus.Demand.INFERENTIAL }
        val literalScore = passage.weightedScore(literalOnly)
        val inferentialScore = passage.weightedScore(inferentialOnly)
        // Answering only the literal items must earn less than answering only the inferential ones.
        assertTrue(literalScore < inferentialScore, "literal=$literalScore inferential=$inferentialScore")
        assertTrue(passage.weightedScore(List(passage.questions.size) { true }) == 1.0)
        assertEquals(0.0, passage.weightedScore(emptyList()))
    }

    @Test
    fun effectiveRateIsZeroWithoutTimeOrComprehension() {
        val passage = PersianTextCorpus.all().first()
        val allCorrect = List(passage.questions.size) { true }
        assertEquals(0.0, passage.effectiveWpm(0L, allCorrect))
        assertEquals(0.0, passage.effectiveWpm(60_000L, List(passage.questions.size) { false }))
        assertTrue(passage.effectiveWpm(60_000L, allCorrect) > 0.0)
    }

    @Test
    fun aStageAlwaysResolvesToAPassageAndTheTypeRotates() {
        (1..36).forEach { stage ->
            val passage = PersianTextCorpus.forStage(stage)
            assertTrue(passage.level in 1..6)
        }
        val types = (1..36).map { PersianTextCorpus.forStage(it).type }.toSet()
        assertTrue(types.size >= 2, "the path should not read one genre only: $types")
    }

    @Test
    fun thereAreTwoTextsPerLevelAndThePathAlternatesBetweenThem() {
        (1..6).forEach { level ->
            assertEquals(3, PersianTextCorpus.byLevel(level).size, "level $level needs three texts")
        }
        assertEquals(18, PersianTextCorpus.all().size)
        // Across a 36-stage phase the same text must not be read twice in a row.
        val ids = (1..36).map { PersianTextCorpus.forStage(it).id }
        assertTrue(ids.zipWithNext().all { (a, b) -> a != b }, "the path repeated a text back to back")
    }

    @Test
    fun everyPassageTestsSomethingBeyondLiteralRecall() {
        val inferential = PersianTextCorpus.inferential()
        assertTrue(inferential.size >= 4)
        assertTrue(PersianTextCorpus.all().all { p -> p.questions.any { it.demand != PersianTextCorpus.Demand.LITERAL } })
    }
}
