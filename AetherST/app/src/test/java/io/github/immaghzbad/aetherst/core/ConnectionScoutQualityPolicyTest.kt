package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionScoutQualityPolicyTest {
    @Test
    fun startupSearchNeedsRepeatableLatencyAndUsableThroughputBeforeStoppingEarly() {
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 30_000, score = 0.9f, samples = 1), tested = 1))
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 1_500, kbps = 30_000, score = 0.9f, samples = 3), tested = 12))
        assertFalse(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 399, score = 0.9f, samples = 3), tested = 12))
        assertTrue(ConnectionScout.strongEnough(candidate(latencyMs = 400, kbps = 30_000, score = 0.7f, samples = 2), tested = 1))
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
