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
    fun oneSlowReplyIsNotEnoughToStartAnotherSearch() {
        assertFalse(LinkJudgement.slowRttRequiresSearch(0))
        assertFalse(LinkJudgement.slowRttRequiresSearch(1))
        assertTrue(LinkJudgement.slowRttRequiresSearch(LinkJudgement.SLOW_RTT_STREAK_REQUIRED))
        assertTrue(LinkJudgement.slowRttRequiresSearch(3))
    }

    @Test
    fun weakMeansTheMeasuredPathIsTooSlowNotMerelyUnmeasured() {
        assertTrue(LinkJudgement.weak(-1, -1))
        assertTrue(LinkJudgement.weak(966, 358)) // measured chain sample in the 1.18.10 device log
        assertTrue(LinkJudgement.weak(1_500, 8_000))
        assertTrue(LinkJudgement.weak(900, 499))
        assertFalse(LinkJudgement.weak(1_499, 500))
        assertFalse(LinkJudgement.weak(800, -1))
    }

    @Test
    fun sustainedRttRiseTriggersALightSearchBeforeTheAbsoluteSlowThreshold() {
        assertFalse(LinkJudgement.weak(500, -1)) // trend can prompt a comparison before the absolute slow-link floor
        assertTrue(LinkJudgement.risingRttRequiresSearch(
            baselineRttMs = 200,
            currentRttMs = 500,
            slopeMsPerTick = 60f,
            samples = LinkJudgement.RTT_TREND_MIN_SAMPLES,
        ))
        assertFalse(LinkJudgement.risingRttRequiresSearch(200, 500, 60f, samples = 4))
        assertFalse(LinkJudgement.risingRttRequiresSearch(200, 449, 60f, samples = 6))
        assertFalse(LinkJudgement.risingRttRequiresSearch(1_000, 1_250, 60f, samples = 6))
        assertFalse(LinkJudgement.risingRttRequiresSearch(200, 500, 49.9f, samples = 6))
        assertFalse(LinkJudgement.risingRttRequiresSearch(
            200,
            500,
            60f,
            samples = 6,
            elapsedSinceLastSearchMs = LinkJudgement.RTT_TREND_RECHECK_COOLDOWN_MS - 1,
        ))
        assertTrue(LinkJudgement.risingRttRequiresSearch(
            200,
            500,
            60f,
            samples = 6,
            elapsedSinceLastSearchMs = LinkJudgement.RTT_TREND_RECHECK_COOLDOWN_MS,
        ))
        assertFalse(LinkJudgement.risingRttRequiresSearch(0, 500, 60f, samples = 6))
    }

    @Test
    fun lowUserThroughputOnlyTriggersDuringSustainedRealTraffic() {
        assertFalse(LinkJudgement.userDownloadIsSlow(0))
        assertFalse(LinkJudgement.userDownloadIsSlow(19_999))
        assertTrue(LinkJudgement.userDownloadIsSlow(20_000))
        assertTrue(LinkJudgement.userDownloadIsSlow(45_000)) // 360 kbit/s from the live app flow
        assertFalse(LinkJudgement.userDownloadIsSlow(62_500))
        assertFalse(LinkJudgement.userDownloadIsSlow(100_000))
        assertFalse(LinkJudgement.slowUserDownloadRequiresSearch(1))
        assertTrue(LinkJudgement.slowUserDownloadRequiresSearch(2))
    }

    @Test
    fun failedRecoverySearchesRetrySoonThenBackOffToAtMostOneMinute() {
        assertEquals(20, LinkJudgement.fadedRetrySeconds(0))
        assertEquals(20, LinkJudgement.fadedRetrySeconds(1))
        assertEquals(40, LinkJudgement.fadedRetrySeconds(2))
        assertEquals(60, LinkJudgement.fadedRetrySeconds(3))
        assertEquals(60, LinkJudgement.fadedRetrySeconds(4))
        assertEquals(60, LinkJudgement.fadedRetrySeconds(8))
    }

    @Test
    fun onlySilentOrConfirmedWeakPathsAreReplaceable() {
        assertTrue(LinkJudgement.replaceable(silent = true, searchAuthorized = false, linkMeasuredWeak = false))
        assertTrue(LinkJudgement.replaceable(silent = false, searchAuthorized = true, linkMeasuredWeak = true))
        assertFalse(LinkJudgement.replaceable(silent = false, searchAuthorized = false, linkMeasuredWeak = true))
        assertFalse(LinkJudgement.replaceable(silent = false, searchAuthorized = true, linkMeasuredWeak = false))
    }

    @Test
    fun selectedPsiphonFallbackHonorsLayerRecoverySettingsAndTheConfiguredProvider() {
        assertTrue(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = true,
                replaceable = true,
                selectedPsiphonChain = true,
                dualLayerEnabled = true,
                smartChainEgress = false,
                lastResortFallback = true,
            ),
        )
        assertTrue(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = false,
                replaceable = true,
                selectedPsiphonChain = true,
                dualLayerEnabled = true,
                smartChainEgress = true,
                lastResortFallback = true,
            ),
        )
        assertFalse(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = true,
                replaceable = true,
                selectedPsiphonChain = true,
                dualLayerEnabled = false,
                smartChainEgress = true,
                lastResortFallback = true,
            ),
        )
        assertFalse(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = false,
                replaceable = true,
                selectedPsiphonChain = true,
                dualLayerEnabled = true,
                smartChainEgress = false,
                lastResortFallback = true,
            ),
        )
        assertFalse(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = true,
                replaceable = true,
                selectedPsiphonChain = true,
                dualLayerEnabled = true,
                smartChainEgress = true,
                lastResortFallback = false,
            ),
        )
        assertFalse(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = true,
                replaceable = true,
                selectedPsiphonChain = false,
                dualLayerEnabled = true,
                smartChainEgress = true,
                lastResortFallback = true,
            ),
        )
        assertFalse(
            LinkJudgement.shouldAttemptConfiguredPsiphonFallback(
                silent = false,
                replaceable = false,
                selectedPsiphonChain = true,
                dualLayerEnabled = true,
                smartChainEgress = true,
                lastResortFallback = true,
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
    fun onlyAnAlreadyStrongRouteMayEndTheRecoveryWaveEarly() {
        assertTrue(LinkJudgement.decisiveRecoveryCandidate(500, 6_000, 0.70f))
        assertFalse(LinkJudgement.decisiveRecoveryCandidate(1_000, 6_000, 0.70f))
        assertFalse(LinkJudgement.decisiveRecoveryCandidate(500, 1_999, 0.70f))
        assertFalse(LinkJudgement.decisiveRecoveryCandidate(500, 6_000, 0.619f))
    }
}
