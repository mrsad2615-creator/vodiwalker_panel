package com.hadaf.domain.psychometrics.quality

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EffortDetectionTest {

    private fun trial(correct: Boolean, rt: Double?, choice: Int?) = EffortDetection.Trial(correct, rt, choice)

    @Test
    fun aNormalRunPassesAllThreeIndices() {
        val trials = listOf(0, 1, 0, 1, 1, 0, 1, 0, 0, 1).mapIndexed { i, choice ->
            trial(correct = i % 3 != 0, rt = 700.0 + i * 40, choice = choice)
        }
        val verdict = EffortDetection.evaluate(trials)
        assertTrue(verdict.sufficientEffort, verdict.flagsEn.joinToString())
        assertTrue(verdict.summaryEn().contains("Sufficient"))
        assertTrue(verdict.longString <= 2)
    }

    @Test
    fun aHeldFingerIsFlaggedAndCannotReachTheTopEffortScore() {
        val trials = List(12) { trial(correct = true, rt = 320.0, choice = 0) }
        val verdict = EffortDetection.evaluate(trials)
        assertFalse(verdict.sufficientEffort)
        assertEquals(12, verdict.longString)
        assertTrue(verdict.flagsEn.any { it.contains("Long string") })
        assertTrue(EffortDetection.effortScore(trials) < 0.2)
    }

    @Test
    fun guessingFastIsFlaggedButSlowAnswersAreNot() {
        val fast = List(10) { trial(correct = true, rt = 180.0, choice = it % 2) }
        assertTrue(EffortDetection.evaluate(fast).fastGuessShare > 0.9)
        val slow = List(10) { trial(correct = true, rt = 1200.0, choice = it % 2) }
        assertEquals(0.0, EffortDetection.evaluate(slow).fastGuessShare)
    }

    @Test
    fun aContentlessResponderHasAnUninterpretableSplitHalf() {
        val first = listOf(true, false, true, false, true, false)
        val second = listOf(false, true, false, true, false, true)
        val verdict = EffortDetection.evaluate(
            List(12) { trial(true, 800.0, it % 2) },
            splitHalf = first to second
        )
        assertTrue(verdict.splitHalfReliability!! < 0.0)
        assertTrue(verdict.flagsEn.any { it.contains("consistency") })
    }

    @Test
    fun splitHalfCorrelationIsNullWhenAHalfHasNoVariance() {
        assertEquals(null, EffortDetection.splitHalfCorrelation(listOf(true, true, true, true), listOf(true, false, true, false)))
        assertEquals(null, EffortDetection.splitHalfCorrelation(listOf(true), listOf(false)))
    }

    @Test
    fun theEffortScoreWeightsCorrectnessAndSpeed() {
        val brisk = List(8) { trial(true, 1100.0, 0) }
        val sluggish = List(8) { trial(true, 400.0, 0) }
        val wrong = List(8) { trial(false, 1400.0, 0) }
        assertTrue(EffortDetection.effortScore(brisk) > EffortDetection.effortScore(sluggish))
        assertEquals(0.0, EffortDetection.effortScore(wrong))
        assertEquals(0.0, EffortDetection.effortScore(emptyList()))
    }

    @Test
    fun aPerfectlyAlternatingAccuracyIsTooRegularToBeThinking() {
        val alternating = List(20) { trial(it % 2 == 0, 900.0, it % 2) }
        assertTrue(EffortDetection.isTooRegular(alternating))
        assertFalse(EffortDetection.isTooRegular(List(4) { trial(it % 2 == 0, 900.0, 0) }))
    }
}
