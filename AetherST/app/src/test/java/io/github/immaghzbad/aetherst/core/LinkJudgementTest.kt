package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkJudgementTest {
    @Test
    fun heartbeatWaitScalesToTheObservedRoundTripAndIsBounded() {
        assertEquals(4, LinkJudgement.heartbeatTimeoutSec(0))
        assertEquals(4, LinkJudgement.heartbeatTimeoutSec(1_500))
        assertEquals(6, LinkJudgement.heartbeatTimeoutSec(2_000))
        assertEquals(8, LinkJudgement.heartbeatTimeoutSec(2_739))
        assertEquals(12, LinkJudgement.heartbeatTimeoutSec(4_000))
        assertEquals(12, LinkJudgement.heartbeatTimeoutSec(20_000))
    }

    @Test
    fun weakQualityIsDescriptiveAndDoesNotAuthorizeAComparison() {
        assertTrue(LinkJudgement.weak(-1, -1))
        assertTrue(LinkJudgement.weak(966, 358))
        assertTrue(LinkJudgement.weak(1_500, 8_000))
        assertTrue(LinkJudgement.weak(900, 499))
        assertFalse(LinkJudgement.weak(1_499, 500))
        assertFalse(LinkJudgement.weak(800, -1))

        // Search and handoff authorization depend only on the selected schedule, not on a weak sample.
        assertFalse(LinkJudgement.mayRunSearch(scheduledSearch = false))
        assertFalse(LinkJudgement.replaceable(scheduledSearch = false))
    }

    @Test
    fun onlyTheSelectedThirtyOrSixtyMinuteScheduleMakesAComparisonDue() {
        assertFalse(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 1_799, intervalMinutes = 30))
        assertTrue(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 1_800, intervalMinutes = 30))
        assertTrue(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 3_600, intervalMinutes = 60))
        assertFalse(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 3_599, intervalMinutes = 60))
        assertFalse(LinkJudgement.scheduledSearchDue(false, elapsedSeconds = 9_999, intervalMinutes = 30))
        assertFalse(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 1_799, intervalMinutes = 1))
        assertFalse(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 1_800, intervalMinutes = 90))
        assertFalse(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 3_599, intervalMinutes = 90))
        assertTrue(LinkJudgement.scheduledSearchDue(true, elapsedSeconds = 3_600, intervalMinutes = 90))
        assertTrue(LinkJudgement.mayRunSearch(scheduledSearch = true))
        assertTrue(LinkJudgement.replaceable(scheduledSearch = true))
    }

    @Test
    fun oneMeasurementCanLowerTheCandidateSampleBarOnlyWhenItConfirmsWeakness() {
        assertTrue(
            LinkJudgement.singleSampleScheduledHandoffAllowed(
                currentMeasurementAnswered = true,
                latencyMs = LinkJudgement.WEAK_RTT_MS,
                kbps = 4_000,
            ),
        )
        assertTrue(
            LinkJudgement.singleSampleScheduledHandoffAllowed(
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = LinkJudgement.WEAK_KBPS - 1,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleScheduledHandoffAllowed(
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = LinkJudgement.WEAK_KBPS,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleScheduledHandoffAllowed(
                currentMeasurementAnswered = false,
                latencyMs = -1,
                kbps = -1,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleScheduledHandoffAllowed(
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = -1,
            ),
        )
    }

    @Test
    fun usableDataPlaneRequiresACompletedDownloadAboveTheSpeedAndLatencyFloors() {
        assertTrue(LinkJudgement.hasUsableDataPlane(1_499, LinkJudgement.USABLE_KBPS))
        assertFalse(LinkJudgement.hasUsableDataPlane(500, -1))
        assertFalse(LinkJudgement.hasUsableDataPlane(500, LinkJudgement.USABLE_KBPS - 1))
        assertFalse(LinkJudgement.hasUsableDataPlane(LinkJudgement.WEAK_RTT_MS, 2_000))
        assertFalse(LinkJudgement.hasUsableDataPlane(-1, 2_000))
        assertTrue(LinkJudgement.hasUsableLatency(LinkJudgement.WEAK_RTT_MS - 1))
        assertFalse(LinkJudgement.hasUsableLatency(LinkJudgement.WEAK_RTT_MS))
        assertFalse(LinkJudgement.hasUsableLatency(-1))
    }

    @Test
    fun aWeakPathNeedsARealFasterMeasuredReplacement() {
        assertTrue(LinkJudgement.candidateCanReplaceWeakLink(358, 900, 430))
        assertTrue(LinkJudgement.candidateCanReplaceWeakLink(-1, 900, LinkJudgement.USABLE_KBPS))
        assertFalse(LinkJudgement.candidateCanReplaceWeakLink(358, 1_500, 2_000))
        assertFalse(LinkJudgement.candidateCanReplaceWeakLink(358, 900, 429))
        assertFalse(LinkJudgement.candidateCanReplaceWeakLink(1_000, 900, 1_199))
        assertTrue(LinkJudgement.candidateCanReplaceWeakLink(1_000, 900, 1_200))
    }

    @Test
    fun onlyAnAlreadyDecisiveCandidateMayEndAScheduledComparisonEarly() {
        assertTrue(LinkJudgement.decisiveBetterCandidate(500, 6_000, 0.70f))
        assertFalse(LinkJudgement.decisiveBetterCandidate(1_000, 6_000, 0.70f))
        assertFalse(LinkJudgement.decisiveBetterCandidate(500, 1_999, 0.70f))
        assertFalse(LinkJudgement.decisiveBetterCandidate(500, 6_000, 0.619f))
    }
}
