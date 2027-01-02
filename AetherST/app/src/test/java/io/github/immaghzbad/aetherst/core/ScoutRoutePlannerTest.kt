package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoutRoutePlannerTest {
    private val ips = ScoutRoutePlanner.edgeIps

    @Test
    fun directSearchBalancesProtocolAndTransportFamiliesBeforeFillingMoreEdges() {
        val config = AetherConfig(protocol = AetherProtocol.WG)
        val candidates = ScoutRoutePlanner.buildCandidates(
            config = config,
            seeds = emptyList(),
            shuffledIps = ips,
            maxCandidates = 12,
        )

        val familiesInFirstWave = candidates.take(5).map(ScoutRoutePlanner::familyKey).toSet()
        assertEquals(
            setOf(
                "wg|udp|direct",
                "masque|h2|direct",
                "masque|h3|direct",
                "gool|h2|direct",
                "gool|h3|direct",
            ),
            familiesInFirstWave,
        )
        assertTrue(candidates.all { it.endpoint.substringAfterLast(':').toIntOrNull() != null })
        assertTrue(candidates.any { it.protocol == "masque" })
        assertTrue(candidates.any { it.protocol == "gool" })
    }

    @Test
    fun configuredPsiphonChainKeepsItsPathAndOnlyComparesSupportedUnderlays() {
        val config = AetherConfig(protocol = AetherProtocol.WG, psiphonEnabled = true)
        val candidates = ScoutRoutePlanner.buildCandidates(config, emptyList(), ips, maxCandidates = 12)

        assertEquals(setOf(AetherProtocol.WG, AetherProtocol.GOOL), ScoutRoutePlanner.compatibleProtocols(config).toSet())
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.protocol in setOf("wg", "gool") })
        val gool = candidates.first { it.protocol == "gool" }
        val applied = ScoutRoutePlanner.applyCandidate(config, gool)

        assertNotNull(applied)
        assertEquals(AetherProtocol.GOOL, applied!!.protocol)
        assertTrue(applied.psiphonEnabled)
        assertEquals(gool.endpoint, applied.wiwOuter)
        assertNotEquals(applied.wiwOuter, applied.wiwInner)
        assertNull(ScoutRoutePlanner.applyCandidate(config, candidate(protocol = "masque", transport = "h2")))
    }

    @Test
    fun configuredPinnedEndpointIsIncludedAlongsideTheDefaultEdgePool() {
        val customEndpoint = "203.0.113.77:2408"
        val config = AetherConfig(protocol = AetherProtocol.WG, wgPeer = customEndpoint)
        val candidates = ScoutRoutePlanner.buildCandidates(config, emptyList(), ips, maxCandidates = 12)

        assertTrue(candidates.any { it.endpoint == customEndpoint && it.protocol == "wg" })
        assertTrue(candidates.any { it.endpoint != customEndpoint && it.protocol == "wg" })
    }

    @Test
    fun zeroTrustIsOnlyProbedWithSavedNonInteractiveCredentials() {
        val interactive = AetherConfig(
            protocol = AetherProtocol.WG,
            teamName = "example-team",
            accessEmail = "person@example.com",
            ztStaySignedIn = true,
        )
        assertFalse(ScoutRoutePlanner.buildCandidates(interactive, emptyList(), ips, 12).any { it.protocol == "zero_trust" })

        val serviceToken = interactive.copy(accessEmail = "", accessId = "client-id", accessSecret = "client-secret")
        val serviceCandidates = ScoutRoutePlanner.buildCandidates(serviceToken, emptyList(), ips, 12)
        assertTrue(serviceCandidates.any { it.protocol == "zero_trust" })
        assertTrue(serviceCandidates.filter { it.protocol == "zero_trust" }.all { it.endpoint == ScoutRoutePlanner.AUTO_ENDPOINT })

        val expiredToken = interactive.copy(
            accessEmail = "",
            accessToken = "expired-token",
            ztTokenExpiry = System.currentTimeMillis() - 1_000L,
        )
        assertFalse(ScoutRoutePlanner.buildCandidates(expiredToken, emptyList(), ips, 12).any { it.protocol == "zero_trust" })
        assertFalse(ScoutRoutePlanner.buildCandidates(serviceToken.copy(ztStaySignedIn = false), emptyList(), ips, 12).any { it.protocol == "zero_trust" })
    }

    @Test
    fun zeroTrustCredentialsSurviveTemporaryCrossProtocolRouteSelection() {
        val configured = AetherConfig(
            protocol = AetherProtocol.WG,
            teamName = "example-team",
            accessId = "client-id",
            accessSecret = "client-secret",
            ztStaySignedIn = true,
        )
        val zeroTrustRoute = candidate("zero_trust", "h2").copy(endpoint = ScoutRoutePlanner.AUTO_ENDPOINT)
        val zeroTrust = ScoutRoutePlanner.applyCandidate(configured, zeroTrustRoute)

        assertNotNull(zeroTrust)
        assertEquals(AetherProtocol.ZERO_TRUST, zeroTrust!!.protocol)
        assertEquals("client-id", zeroTrust.accessId)
        assertEquals("client-secret", zeroTrust.accessSecret)
        assertEquals("example-team", zeroTrust.teamName)
        assertTrue(zeroTrust.ztStaySignedIn)

        val restoredWireGuard = ScoutRoutePlanner.applyCandidate(zeroTrust, candidate("wg", "udp"))
        assertNotNull(restoredWireGuard)
        assertEquals("client-id", restoredWireGuard!!.accessId)
        assertEquals("client-secret", restoredWireGuard.accessSecret)
        assertNotEquals(zeroTrust.coreSignature(), zeroTrust.copy(accessSecret = "rotated-secret").coreSignature())
    }

    @Test
    fun protocolSpecificMasquePreferencesSurviveTemporarySwitchesThroughOtherProtocols() {
        val configured = AetherConfig(
            protocol = AetherProtocol.MASQUE,
            h2Fragment = true,
            echEnabled = true,
        )
        val gool = ScoutRoutePlanner.applyCandidate(configured, candidate(protocol = "gool", transport = "h2"))
        assertNotNull(gool)
        assertTrue(gool!!.h2Fragment)
        assertTrue(gool.echEnabled)

        val masque = ScoutRoutePlanner.applyCandidate(gool, candidate(protocol = "masque", transport = "h2"))
        assertNotNull(masque)
        assertTrue(masque!!.h2Fragment)
        assertTrue(masque.echEnabled)
    }

    @Test
    fun goolInnerHopPreferenceSurvivesSwitchesAwayAndBack() {
        val configured = AetherConfig(protocol = AetherProtocol.WG, wiwInner = "198.51.100.77:2408")
        val masque = ScoutRoutePlanner.applyCandidate(configured, candidate("masque", "h2"))
        assertNotNull(masque)
        assertEquals(configured.wiwInner, masque!!.wiwInner)

        val gool = ScoutRoutePlanner.applyCandidate(masque, candidate("gool", "h2"))
        assertNotNull(gool)
        assertEquals(configured.wiwInner, gool!!.wiwInner)
        assertEquals(candidate("gool", "h2").endpoint, gool.wiwOuter)
    }

    @Test
    fun applyingAProbeRoutePreservesConfiguredProxyCredentialsButNeverPutsThemInRouteIdentity() {
        val proxyUrl = "socks5://user:secret@example.invalid:1080"
        val config = AetherConfig(
            protocol = AetherProtocol.MASQUE,
            upstreamProxyEnabled = true,
            upstreamProxy = proxyUrl,
        )
        val candidate = ScoutRoutePlanner.buildCandidates(config, emptyList(), ips, maxCandidates = 6)
            .first { it.protocol == "masque" && it.transport == "h2" }
        val applied = ScoutRoutePlanner.applyCandidate(config, candidate)

        assertNotNull(applied)
        assertEquals(AetherProtocol.MASQUE, applied!!.protocol)
        assertEquals("h2", candidate.transport)
        assertTrue(applied.upstreamProxyEnabled)
        assertEquals(proxyUrl, applied.upstreamProxy)
        assertEquals(ScoutRoutePlanner.UPSTREAM_PATH, candidate.path)
        assertFalse(ScoutRoutePlanner.routeKey(candidate).contains("secret"))
        val rotatedProxy = config.copy(upstreamProxy = "socks5://new-user:rotated-secret@example.invalid:1080")
        val sameConfiguredRoute = ScoutRoutePlanner.buildCandidates(rotatedProxy, emptyList(), ips, maxCandidates = 6)
            .first { it.protocol == "masque" && it.transport == "h2" }
        assertEquals(ScoutRoutePlanner.routeKey(candidate), ScoutRoutePlanner.routeKey(sameConfiguredRoute))
        val goolCandidate = ScoutRoutePlanner.buildCandidates(config, emptyList(), ips, maxCandidates = 6)
            .first { it.protocol == "gool" && it.transport == "h2" }
        val gool = ScoutRoutePlanner.applyCandidate(config, goolCandidate)
        assertNotNull(gool)
        assertEquals(AetherProtocol.GOOL, gool!!.protocol)
        assertTrue(gool.upstreamProxyEnabled)
        assertEquals(proxyUrl, gool.upstreamProxy)
        assertEquals(ScoutRoutePlanner.UPSTREAM_PATH, goolCandidate.path)
        assertNull(ScoutRoutePlanner.applyCandidate(config, candidate.copy(path = ScoutRoutePlanner.DIRECT_PATH)))
        assertNull(ScoutRoutePlanner.applyCandidate(config.copy(upstreamProxyEnabled = false), candidate.copy(path = "unknown")))
    }

    @Test
    fun routeIdentityIncludesProtocolTransportAndConfiguredPath() {
        val masqueH2 = candidate(protocol = "masque", transport = "h2")
        val masqueH3 = masqueH2.copy(transport = "h3")
        val masqueUpstream = masqueH2.copy(path = ScoutRoutePlanner.UPSTREAM_PATH)
        val goolH2 = masqueH2.copy(protocol = "gool")

        assertNotEquals(ScoutRoutePlanner.routeKey(masqueH2), ScoutRoutePlanner.routeKey(masqueH3))
        assertNotEquals(ScoutRoutePlanner.routeKey(masqueH2), ScoutRoutePlanner.routeKey(masqueUpstream))
        assertNotEquals(ScoutRoutePlanner.routeKey(masqueH2), ScoutRoutePlanner.routeKey(goolH2))
        assertEquals(
            ScoutRoutePlanner.routeKey("zt", "h2", ScoutRoutePlanner.DIRECT_PATH, "auto"),
            ScoutRoutePlanner.routeKey("zero_trust", "h2", ScoutRoutePlanner.DIRECT_PATH, "auto"),
        )
    }

    @Test
    fun liveCrossProtocolSwitchRequiresMakeBeforeBreakButSameProtocolDoesNot() {
        val config = AetherConfig(protocol = AetherProtocol.WG)
        val sameProtocol = candidate(protocol = "wg", transport = "udp")
        val crossProtocol = candidate(protocol = "gool", transport = "h2")

        assertTrue(ScoutRoutePlanner.canSwitchLive(config, sameProtocol, makeBeforeBreakAvailable = false))
        assertFalse(ScoutRoutePlanner.canSwitchLive(config, crossProtocol, makeBeforeBreakAvailable = false))
        assertTrue(ScoutRoutePlanner.canSwitchLive(config, crossProtocol, makeBeforeBreakAvailable = true))
    }

    @Test
    fun savedRoutePathIsVersionedAndLegacyRecordsDefaultToDirect() {
        val now = System.currentTimeMillis()
        val legacy = ConnectionScout.parseSaved("wg|162.159.192.1:2408|udp|WireGuard|$now")
        val upstream = ConnectionScout.parseSaved("masque|162.159.192.1:443|h2|MASQUE H2|upstream|$now")

        assertNotNull(legacy)
        assertEquals(ScoutRoutePlanner.DIRECT_PATH, legacy!!.path)
        assertNotNull(upstream)
        assertEquals(ScoutRoutePlanner.UPSTREAM_PATH, upstream!!.path)
        assertEquals(ScoutRoutePlanner.UPSTREAM_PATH, ConnectionScout.savedAsCandidate(upstream)?.path)
        assertNull(ConnectionScout.parseSaved("masque|162.159.192.1:443|h2|MASQUE H2|unexpected|$now"))
    }

    @Test
    fun legacySavedCandidatesRemainProtocolCompatibleAndNeverBypassConfiguredProxyPath() {
        val direct = AetherConfig(protocol = AetherProtocol.WG)
        val remembered = ConnectionScout.SavedBest("gool", "162.159.192.1:443", "h2", "GOOL H2")
        val candidate = ConnectionScout.savedAsCandidate(remembered)

        assertNotNull(candidate)
        assertTrue(ScoutRoutePlanner.supportsCandidate(direct, candidate!!))
        assertFalse(ScoutRoutePlanner.supportsCandidate(direct.copy(upstreamProxyEnabled = true, upstreamProxy = "http://proxy.invalid:8080"), candidate))
    }

    @Test
    fun mergingSearchResultsDoesNotRenewUntouchedRememberedRouteTtl() {
        val now = System.currentTimeMillis()
        val originalTimestamp = now - ConnectionScout.TOP_TTL_MS + 60_000L
        val remembered = ConnectionScout.SavedBest(
            protocol = "wg",
            endpoint = "162.159.192.1:2408",
            transport = "udp",
            label = "WireGuard",
            savedAtMs = originalTimestamp,
        )
        val newlyMeasured = candidate("gool", "h2").copy(
            endpoint = "188.114.96.1:443",
            latencyMs = 300,
            kbps = 2_000,
            score = 0.8f,
            ok = true,
            samples = 3,
        )

        val merged = ConnectionScout.mergeRememberedTop(listOf(remembered), listOf(newlyMeasured), now)
        val retained = merged.first { it.protocol == "wg" }
        val refreshed = merged.first { it.protocol == "gool" }
        val serializedRetained = ConnectionScout.serializeSaved(retained)

        assertEquals(originalTimestamp, retained.savedAtMs)
        assertEquals(now, refreshed.savedAtMs)
        assertNotNull(ConnectionScout.parseSaved(serializedRetained, nowMs = originalTimestamp + ConnectionScout.TOP_TTL_MS - 1L))
        assertNull(ConnectionScout.parseSaved(serializedRetained, nowMs = originalTimestamp + ConnectionScout.TOP_TTL_MS + 1L))
    }

    private fun candidate(protocol: String, transport: String) = ScoutCandidate(
        label = "$protocol ${transport.uppercase()}",
        endpoint = "162.159.192.1:443",
        protocol = protocol,
        transport = transport,
    )
}
