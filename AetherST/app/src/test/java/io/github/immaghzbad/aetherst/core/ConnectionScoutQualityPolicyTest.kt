package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionScoutQualityPolicyTest {
    @Test
    fun startupSearchNeedsRepeatableLatencyAndUsableThroughputBeforeStoppingEarly() {
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 30_000, score = 0.9f, samples = 1), tested = 1))
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 1_500, kbps = 30_000, score = 0.9f, samples = 3), tested = 12))
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 399, score = 0.9f, samples = 3), tested = 12))
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = -1, score = 0.9f, samples = 3), tested = 12))
        assertTrue(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 30_000, score = 0.7f, samples = 2), tested = 1))
    }

    @Test
    fun startupLatencyConfidenceRemainsSeparateFromLiveHandoffThroughputConfirmation() {
        val oneDownload = candidate(latencyMs = 400, kbps = 30_000, score = 0.7f, samples = 2).copy(throughputSamples = 1)

        assertTrue(ConnectionScout.strongEnough(oneDownload, tested = 1))
        assertTrue(LinkIntelligence.isPromotionEligible(oneDownload))
        assertFalse(LinkIntelligence.isSafeHandoffEligible(oneDownload))
    }

    @Test
    fun singleSampleRecoveryRequiresSilenceOrAConfirmedWeakLiveMeasurement() {
        assertTrue(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = true,
                currentMeasurementAnswered = false,
                latencyMs = -1,
                kbps = -1,
            ),
        )
        assertTrue(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = true,
                latencyMs = LinkJudgement.WEAK_RTT_MS,
                kbps = 4_000,
            ),
        )
        assertTrue(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = LinkJudgement.WEAK_KBPS - 1,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = LinkJudgement.WEAK_KBPS,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = false,
                latencyMs = -1,
                kbps = -1,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = -1,
            ),
        )
        assertFalse(
            LinkJudgement.singleSampleRecoveryAllowed(
                silent = false,
                currentMeasurementAnswered = true,
                latencyMs = 500,
                kbps = 2_000,
            ),
        )
        val recoveryMinimum = LinkIntelligence.handoffMinimumThroughputSamples(currentPathUnsuitable = true)
        val ordinaryMinimum = LinkIntelligence.handoffMinimumThroughputSamples(currentPathUnsuitable = false)
        assertEquals(1, recoveryMinimum)
        assertEquals(2, ordinaryMinimum)
        assertFalse(LinkProbe.needsMoreThroughputSamples(samplesTaken = 1, minimumSamples = recoveryMinimum))
        assertTrue(LinkProbe.needsMoreThroughputSamples(samplesTaken = 1, minimumSamples = ordinaryMinimum))
    }

    @Test
    fun startupDoesNotSpendDownloadPayloadOnAnRttThatCannotBePromoted() {
        assertTrue(LinkJudgement.hasUsableLatency(LinkJudgement.WEAK_RTT_MS - 1))
        assertFalse(LinkJudgement.hasUsableLatency(LinkJudgement.WEAK_RTT_MS))
        assertFalse(LinkJudgement.hasUsableLatency(-1))
    }

    @Test
    fun clearlyStrongStartupRouteCanEndBeforeAllFamiliesButGoodTierStillComparesThem() {
        val strong = candidate(latencyMs = 350, kbps = 12_000, score = ConnectionScout.STRONG_LINK_SCORE, samples = 2)
        val requiredFamilies = setOf(
            ScoutRoutePlanner.familyKey(strong),
            ScoutRoutePlanner.familyKey(strong.copy(protocol = "masque", transport = "h2")),
        )

        assertTrue(
            ConnectionScout.shouldStopPreconnectSearch(
                best = strong,
                tested = 1,
                measured = listOf(strong),
                requiredFamilies = requiredFamilies,
            ),
        )

        val good = strong.copy(score = ConnectionScout.GOOD_LINK_SCORE)
        assertFalse(
            ConnectionScout.shouldStopPreconnectSearch(
                best = good,
                tested = ConnectionScout.MIN_TESTED_FOR_GOOD,
                measured = listOf(good),
                requiredFamilies = requiredFamilies,
            ),
        )
        assertTrue(
            ConnectionScout.shouldStopPreconnectSearch(
                best = good,
                tested = ConnectionScout.MIN_TESTED_FOR_GOOD,
                measured = listOf(good, good.copy(protocol = "masque", transport = "h2")),
                requiredFamilies = requiredFamilies,
            ),
        )
    }

    @Test
    fun preconnectEndsWhenProbesAreDoneOrWhenNoUsableRouteCanStillFinish() {
        val slowAnswered = candidate(latencyMs = LinkJudgement.WEAK_RTT_MS, kbps = 3_775, score = 0.6f, samples = 1)
        val usable = candidate(latencyMs = 350, kbps = 2_000, score = 0.6f, samples = 2)

        assertFalse(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(slowAnswered),
                listeningProbes = 0,
                activeProbes = 1,
                giveUpReached = false,
            ),
        )
        assertTrue(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(slowAnswered),
                listeningProbes = 0,
                activeProbes = 0,
                giveUpReached = false,
            ),
        )
        assertFalse(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(slowAnswered),
                listeningProbes = 1,
                activeProbes = 1,
                giveUpReached = true,
            ),
        )
        assertTrue(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(slowAnswered),
                listeningProbes = 0,
                activeProbes = 1,
                giveUpReached = true,
            ),
        )
        assertTrue(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(usable),
                listeningProbes = 0,
                activeProbes = 0,
                giveUpReached = false,
            ),
        )
        assertFalse(
            ConnectionScout.shouldEndPreconnectSearch(
                listOf(usable),
                listeningProbes = 0,
                activeProbes = 1,
                giveUpReached = true,
            ),
        )
    }

    @Test
    fun meteredCandidatesKeepOneDownloadForConfirmedRecoveryNotOrdinaryHandoffs() {
        assertNull(ConnectionScout.preconnectConfirmAboveScore(metered = true))
        assertTrue(ConnectionScout.preconnectConfirmAboveScore(metered = false) == ConnectionScout.GOOD_LINK_SCORE)
        assertEquals(1, ConnectionScout.METERED_DOWNLOAD_REQUEST_LIMIT)
        assertEquals(1, ConnectionScout.candidateDownloadRequestLimit(metered = true))
        assertEquals(3, ConnectionScout.candidateDownloadRequestLimit(metered = false))
        val oneMeteredDownload = candidate(latencyMs = 400, kbps = 30_000, score = 0.9f, samples = 3)
            .copy(throughputSamples = ConnectionScout.METERED_DOWNLOAD_REQUEST_LIMIT)
        assertFalse(LinkIntelligence.isSafeHandoffEligible(oneMeteredDownload))
        assertEquals(3, ConnectionScout.UNMETERED_DOWNLOAD_REQUEST_LIMIT)
        assertEquals(
            ConnectionScout.METERED_MAX_CANDIDATES.toLong() * ConnectionScout.METERED_PROBE_BYTES,
            ConnectionScout.preconnectPayloadBudgetBytes(metered = true, candidateCount = 20),
        )
        assertEquals(
            ConnectionScout.UNMETERED_DOWNLOAD_REQUEST_LIMIT.toLong() * ConnectionScout.UNMETERED_PROBE_BYTES,
            ConnectionScout.preconnectPayloadBudgetBytes(metered = false, candidateCount = 1),
        )
    }

    @Test
    fun incompleteOrWeakRoutesAreNotSavedAsPreviouslyProvenCandidates() {
        val usable = candidate(latencyMs = 300, kbps = 2_000, score = 0.8f, samples = 3).copy(
            endpoint = "162.159.192.1:2408",
            ok = true,
        )
        val incomplete = usable.copy(endpoint = "188.114.96.1:2408", kbps = -1)
        val belowFloor = usable.copy(endpoint = "162.159.193.1:2408", kbps = LinkJudgement.USABLE_KBPS - 1)
        val tooSlow = usable.copy(endpoint = "188.114.97.1:2408", latencyMs = LinkJudgement.WEAK_RTT_MS)

        val saved = ConnectionScout.mergeRememberedTop(
            existing = emptyList(),
            ranked = listOf(usable, incomplete, belowFloor, tooSlow),
            nowMs = 1_000L,
        )

        assertEquals(
            listOf(ScoutRoutePlanner.routeKey(usable)),
            saved.mapNotNull { savedRoute ->
                ConnectionScout.savedAsCandidate(savedRoute)?.let { ScoutRoutePlanner.routeKey(it) }
            },
        )
    }

    @Test
    fun routeUtilityDiscountsSparseSamplesAtEqualRawScore() {
        val oneSample = LinkIntelligence.utility(score = 0.8f, samples = 1, reliability = 0.5f)
        val repeatable = LinkIntelligence.utility(score = 0.8f, samples = 3, reliability = 0.5f)

        assertTrue(repeatable > oneSample)
    }

    private fun candidate(latencyMs: Int, kbps: Int, score: Float, samples: Int) = ScoutCandidate(
        label = "WG UDP",
        endpoint = "162.159.192.1:2408",
        protocol = "wg",
        transport = "udp",
        path = ScoutRoutePlanner.DIRECT_PATH,
        latencyMs = latencyMs,
        kbps = kbps,
        score = score,
        ok = true,
        samples = samples,
    )
}
