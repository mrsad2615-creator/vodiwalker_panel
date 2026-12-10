package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertEquals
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

    private fun candidate(protocol: String, transport: String, path: String) = ScoutCandidate(
        label = "$protocol ${transport.uppercase()}",
        endpoint = "162.159.192.1:443",
        protocol = protocol,
        transport = transport,
        path = path,
    )
}
