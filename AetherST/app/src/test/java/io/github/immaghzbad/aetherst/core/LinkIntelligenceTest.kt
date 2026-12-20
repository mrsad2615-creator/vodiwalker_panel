package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkIntelligenceTest {
    @Test
    fun routeMemoryDoesNotMergeDifferentProtocolsOrPathsAtTheSameEndpoint() {
        val memory = LinkIntelligence.Memory()
        val wg = candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH)
        val masque = candidate("masque", "h2", ScoutRoutePlanner.DIRECT_PATH)
        val proxiedMasque = candidate("masque", "h2", ScoutRoutePlanner.UPSTREAM_PATH)

        memory.record(wg.copy(ok = true, latencyMs = 80, kbps = 3_000, score = 0.8f))

        assertNotNull(memory[wg])
        assertNull(memory[masque])
        assertNull(memory[proxiedMasque])
        assertTrue(ScoutRoutePlanner.routeKey(wg) != ScoutRoutePlanner.routeKey(masque))
    }

    @Test
    fun rememberedRankingRoundRobinsCompatibleRouteFamilies() {
        val wgBest = candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH).copy(ok = true, score = 0.99f, latencyMs = 30, kbps = 9_000)
        val wgSecond = wgBest.copy(endpoint = "188.114.96.1:2408", score = 0.95f)
        val masque = candidate("masque", "h2", ScoutRoutePlanner.DIRECT_PATH).copy(ok = true, score = 0.30f, latencyMs = 900, kbps = 300)
        val gool = candidate("gool", "h3", ScoutRoutePlanner.DIRECT_PATH).copy(ok = true, score = 0.20f, latencyMs = 1_100, kbps = 200)
        val ranked = LinkIntelligence.Memory().rank(listOf(wgBest, wgSecond, masque, gool), System.currentTimeMillis(), width = 4)

        assertEquals(ScoutRoutePlanner.familyKey(wgBest), ScoutRoutePlanner.familyKey(ranked[0]))
        assertEquals(3, ranked.take(3).map(ScoutRoutePlanner::familyKey).toSet().size)
        assertEquals(ScoutRoutePlanner.routeKey(wgSecond), ScoutRoutePlanner.routeKey(ranked[3]))
    }

    @Test
    fun coolingDoesNotEraseTheOnlyCandidateForACompatibleRouteFamily() {
        val now = System.currentTimeMillis()
        val memory = LinkIntelligence.Memory()
        val coolingMasqueH3 = candidate("masque", "h3", ScoutRoutePlanner.DIRECT_PATH)
        repeat(3) { memory.record(coolingMasqueH3, now) }
        val liveFamilies = listOf(
            candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH),
            candidate("masque", "h2", ScoutRoutePlanner.DIRECT_PATH),
            candidate("gool", "h2", ScoutRoutePlanner.DIRECT_PATH),
            candidate("gool", "h3", ScoutRoutePlanner.DIRECT_PATH),
        )

        val ranked = memory.rank(liveFamilies + coolingMasqueH3, now, width = 12)

        assertTrue(ranked.any { ScoutRoutePlanner.familyKey(it) == ScoutRoutePlanner.familyKey(coolingMasqueH3) })
    }

    @Test
    fun switchMarginAndChainHandoffCostStillProtectAHealthyLiveRoute() {
        val current = candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH).copy(
            ok = true,
            latencyMs = 300,
            kbps = 1_000,
            score = 0.30f,
            samples = 3,
            throughputSamples = 2,
        )
        val contender = current.copy(endpoint = "188.114.96.1:2408", kbps = 1_300, score = 0.45f)
        val direct = LinkIntelligence.decide(
            current = current,
            currentSamples = 3,
            best = contender,
            bestSamples = 3,
            bestReliability = 1f,
            faded = false,
            busy = false,
            chainUp = false,
        )
        val chained = LinkIntelligence.decide(
            current = current,
            currentSamples = 3,
            best = contender,
            bestSamples = 3,
            bestReliability = 1f,
            faded = false,
            busy = false,
            chainUp = true,
        )

        assertTrue(direct.switch)
        assertFalse(chained.switch)
        assertEquals("not enough gain", chained.reason)
    }

    @Test
    fun healthyLiveHandoffRequiresIndependentThroughputSamplesWithoutReinterpretingLatencySamples() {
        val current = candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH).copy(
            ok = true,
            latencyMs = 300,
            kbps = 1_000,
            score = 0.30f,
            samples = 3,
            throughputSamples = 2,
        )
        val oneDownload = current.copy(
            endpoint = "188.114.96.1:2408",
            latencyMs = 180,
            kbps = 2_000,
            score = 0.9f,
            samples = 3,
            throughputSamples = 1,
        )

        assertEquals(3, oneDownload.samples)
        assertEquals(1, oneDownload.throughputSamples)
        assertTrue(LinkIntelligence.isPromotionEligible(oneDownload))
        assertFalse(LinkIntelligence.isSafeHandoffEligible(oneDownload))
        val rejected = LinkIntelligence.decide(
            current = current,
            currentSamples = 3,
            best = oneDownload,
            bestSamples = oneDownload.samples,
            bestReliability = 1f,
            faded = false,
            busy = false,
        )
        assertFalse(rejected.switch)
        assertEquals("candidate throughput lacks independent confirmation", rejected.reason)

        val unansweredCurrent = LinkIntelligence.decide(
            current = current.copy(ok = false),
            currentSamples = 0,
            best = oneDownload,
            bestSamples = oneDownload.samples,
            bestReliability = 1f,
            faded = true,
            busy = false,
            allowSingleSampleRecovery = false,
        )
        assertFalse("a missing reply is not positive proof that permits a one-download handoff", unansweredCurrent.switch)
        assertEquals("candidate throughput lacks independent confirmation", unansweredCurrent.reason)

        val weakButResponsive = current.copy(latencyMs = LinkJudgement.WEAK_RTT_MS)
        val oneSampleRecovery = LinkIntelligence.decide(
            current = weakButResponsive,
            currentSamples = 1,
            best = oneDownload,
            bestSamples = oneDownload.samples,
            bestReliability = 1f,
            faded = true,
            busy = false,
            allowSingleSampleRecovery = true,
        )
        assertTrue("one download may recover a directly measured route beyond the RTT floor", oneSampleRecovery.switch)
        assertEquals("current path confirmed unsuitable; one usable recovery sample", oneSampleRecovery.reason)
        assertEquals("unsuitable_path_one_sample", ConnectionQualityDiagnostics.decisionReasonCode(oneSampleRecovery.reason))
        assertFalse("one-sample recovery is not sufficient evidence for a hot standby", LinkIntelligence.isSafeHandoffEligible(oneDownload))

        val inconclusiveCurrent = LinkIntelligence.decide(
            current = current.copy(ok = false, latencyMs = -1, kbps = -1),
            currentSamples = 0,
            best = oneDownload,
            bestSamples = oneDownload.samples,
            bestReliability = 1f,
            faded = true,
            busy = false,
        )
        assertFalse("a single failed measurement is unknown, not permission to weaken the handoff bar", inconclusiveCurrent.switch)
        assertEquals("candidate throughput lacks independent confirmation", inconclusiveCurrent.reason)

        val repeatedRecovery = LinkIntelligence.decide(
            current = current.copy(ok = false, latencyMs = -1, kbps = -1),
            currentSamples = 0,
            best = oneDownload.copy(throughputSamples = 2),
            bestSamples = oneDownload.samples,
            bestReliability = 1f,
            faded = true,
            busy = false,
        )
        assertTrue("an inconclusive current measurement retains the two-download recovery threshold", repeatedRecovery.switch)
        assertEquals("current measurement inconclusive; two-sample recovery", repeatedRecovery.reason)
        assertEquals("current_probe_inconclusive", ConnectionQualityDiagnostics.decisionReasonCode(repeatedRecovery.reason))

        val repeated = oneDownload.copy(throughputSamples = 2)
        assertTrue(LinkIntelligence.isSafeHandoffEligible(repeated))
        assertTrue(
            LinkIntelligence.decide(
                current = current,
                currentSamples = 3,
                best = repeated,
                bestSamples = repeated.samples,
                bestReliability = 1f,
                faded = false,
                busy = false,
            ).switch,
        )
    }

    @Test
    fun incompleteOrSubFloorCandidatesCannotBePromotedEvenWhenTheCurrentLinkIsSilent() {
        val route = candidate("wg", "udp", ScoutRoutePlanner.DIRECT_PATH)
        val incomplete = route.copy(ok = true, latencyMs = 120, kbps = -1, score = 0.9f, samples = 3)
        val belowSpeedFloor = incomplete.copy(kbps = LinkJudgement.USABLE_KBPS - 1)
        val tooSlow = incomplete.copy(latencyMs = LinkJudgement.WEAK_RTT_MS, kbps = 3_000)

        for (measured in listOf(incomplete, belowSpeedFloor, tooSlow)) {
            assertFalse(LinkIntelligence.isPromotionEligible(measured))
            val decision = LinkIntelligence.decide(
                current = route.copy(ok = false),
                currentSamples = 0,
                best = measured,
                bestSamples = measured.samples,
                bestReliability = 1f,
                faded = true,
                busy = false,
            )

            assertFalse("latency-only or unusable evidence must not replace even a silent path", decision.switch)
            assertEquals("candidate has no usable data-plane measurement", decision.reason)
        }

        val usable = incomplete.copy(kbps = LinkJudgement.USABLE_KBPS, throughputSamples = 2)
        assertTrue(LinkIntelligence.isPromotionEligible(usable))
        assertTrue(
            LinkIntelligence.decide(
                current = null,
                currentSamples = 0,
                best = usable,
                bestSamples = usable.samples,
                bestReliability = 1f,
                faded = true,
                busy = false,
            ).switch,
        )
    }

    private fun candidate(protocol: String, transport: String, path: String) = ScoutCandidate(
        label = "$protocol ${transport.uppercase()}",
        endpoint = "162.159.192.1:443",
        protocol = protocol,
        transport = transport,
        path = path,
    )
}
