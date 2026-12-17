package com.hadaf.domain.psychometrics.quality

import com.hadaf.domain.psychometrics.model.RawTrialObservation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionQualityTest {

    private fun trials(rts: List<Double>, correct: List<Boolean>? = null): List<SessionQuality.Trial> =
        rts.mapIndexed { index, rt ->
            SessionQuality.Trial(index, rt, correct?.getOrNull(index) ?: true)
        }

    @Test
    fun aFlatSessionIsCleanAndItsSlopeIsZero() {
        val report = SessionQuality.analyse(trials(List(12) { 400.0 }))
        assertEquals(400.0, report.medianRtMs, 1e-9)
        assertEquals(0.0, report.robustSlopeMsPerTrial, 1e-9)
        assertTrue(report.flags.isEmpty())
        assertTrue(report.isUsableForLadder)
    }

    @Test
    fun aRisingSessionIsFlaggedAsFatigueAndASingleOutlierIsNot() {
        val rising = SessionQuality.analyse(trials(List(12) { 400.0 + 20.0 * it }))
        assertTrue(SessionQuality.Flag.FATIGUE in rising.flags)

        // One four-second stall in the middle: the median-of-slopes refuses to call it fatigue.
        val noisy = (0 until 12).map { if (it == 6) 4000.0 else 400.0 }
        val report = SessionQuality.analyse(trials(noisy))
        assertTrue(SessionQuality.Flag.FATIGUE !in report.flags, "an outlier was read as fatigue")
    }

    @Test
    fun prematureResponsesAreAnticipationNotSpeed() {
        val rts = List(12) { if (it < 4) 120.0 else 500.0 }
        val report = SessionQuality.analyse(trials(rts))
        assertTrue(SessionQuality.Flag.ANTICIPATION in report.flags)
        assertFalse(report.isUsableForLadder)
    }

    @Test
    fun tooFewTrialsIsItsOwnFlagAndBlocksTheLadder() {
        val report = SessionQuality.analyse(trials(listOf(400.0, 410.0, 420.0)))
        assertEquals(setOf(SessionQuality.Flag.TOO_FEW_TRIALS), report.flags)
        assertFalse(report.isUsableForLadder)
    }

    @Test
    fun answeringFasterWhileGettingWorseIsASpeedAccuracyTrade() {
        val rts = List(12) { if (it < 6) 600.0 else 380.0 }
        val correct = List(12) { it < 6 }
        val report = SessionQuality.analyse(trials(rts, correct))
        assertEquals(1.0, report.accuracyFirstHalf, 1e-9)
        assertEquals(0.0, report.accuracySecondHalf, 1e-9)
        assertTrue(SessionQuality.Flag.SPEED_ACCURACY_TRADE in report.flags)
    }

    @Test
    fun theilSenIgnoresTheOutlierThatLeastSquaresWouldFollow() {
        val rts = (0 until 10).map { 400.0 + (if (it == 9) 3000.0 else 0.0) }
        val slope = SessionQuality.theilSenSlope(trials(rts))
        // Nine flat points and one spike: the median pairwise slope is still zero.
        assertEquals(0.0, slope, 1e-9)
        assertEquals(420.0, SessionQuality.median(listOf(400.0, 440.0)), 1e-9)
    }

    @Test
    fun anUntimedProtocolIsNotPunishedForHavingNoClock() {
        val untimed = List(10) { index ->
            RawTrialObservation(
                trialIndex = index,
                stimulusOnsetNanos = 0L,
                responseTimestampNanos = null,
                isSignalTrial = true,
                userRespondedSignal = false,
                isCorrect = true
            )
        }
        val report = SessionQuality.gate(untimed)
        assertTrue(report.flags.isEmpty())
        assertTrue(report.isUsableForLadder)
    }

    @Test
    fun timedObservationsReachTheSameVerdictAsTheRawTrials() {
        val timed = (0 until 12).map { index ->
            RawTrialObservation(
                trialIndex = index,
                stimulusOnsetNanos = 0L,
                responseTimestampNanos = 100_000_000L + index.toLong() * 1_000_000L,
                isSignalTrial = true,
                userRespondedSignal = true,
                isCorrect = true
            )
        }
        val report = SessionQuality.gate(timed)
        // 100 ms responses: every one is premature, so the run cannot move the ladder.
        assertTrue(SessionQuality.Flag.ANTICIPATION in report.flags)
        assertFalse(report.isUsableForLadder)
    }
}
