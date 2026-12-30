package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.AetherNoise
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.AetherScanMode
import io.github.immaghzbad.aetherst.shared.model.MtuProbeResult
import io.github.immaghzbad.aetherst.shared.model.NoiseProbeResult
import io.github.immaghzbad.aetherst.shared.model.ProbeStatus
import io.github.immaghzbad.aetherst.shared.model.ProtocolProbeResult
import io.github.immaghzbad.aetherst.shared.model.ScanModeProbeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AutoDetectRecommendationPolicyTest {
    @Test
    fun skippedOrFailedProtocolProbesDoNotCreateARecommendation() {
        val results = listOf(
            ProtocolProbeResult(AetherProtocol.MASQUE, ProbeStatus.SKIPPED),
            ProtocolProbeResult(AetherProtocol.WG, ProbeStatus.FAILED, error = "No peer handshake"),
            ProtocolProbeResult(AetherProtocol.GOOL, ProbeStatus.SKIPPED),
        )

        assertNull(AutoDetectRecommendationPolicy.protocol(results))
    }

    @Test
    fun protocolRecommendationUsesOnlySuccessfulPositiveMeasurements() {
        val results = listOf(
            ProtocolProbeResult(AetherProtocol.MASQUE, ProbeStatus.SUCCESS, latencyMs = 30),
            ProtocolProbeResult(AetherProtocol.WG, ProbeStatus.SUCCESS, latencyMs = 20),
            ProtocolProbeResult(AetherProtocol.GOOL, ProbeStatus.SUCCESS, latencyMs = -1),
            ProtocolProbeResult(AetherProtocol.ZERO_TRUST, ProbeStatus.FAILED, latencyMs = 1),
        )

        assertEquals(AetherProtocol.WG, AutoDetectRecommendationPolicy.protocol(results))
    }

    @Test
    fun skippedNoiseAndScanProbesDoNotCreateRecommendations() {
        assertNull(
            AutoDetectRecommendationPolicy.noise(
                listOf(NoiseProbeResult(AetherNoise.GFW, ProbeStatus.SKIPPED, effective = false)),
            ),
        )
        assertNull(
            AutoDetectRecommendationPolicy.scanMode(
                listOf(ScanModeProbeResult(AetherScanMode.IRONCLAD, ProbeStatus.SKIPPED, gatewayFound = false)),
            ),
        )
    }

    @Test
    fun pathMtuProbeCannotCreateTunnelMtuRecommendationWithoutTunnelEvidence() {
        assertNull(AutoDetectRecommendationPolicy.mtu(MtuProbeResult(1100, ProbeStatus.SKIPPED)))
        assertNull(AutoDetectRecommendationPolicy.mtu(MtuProbeResult(1100, ProbeStatus.FAILED)))
        assertNull(AutoDetectRecommendationPolicy.mtu(MtuProbeResult(1330, ProbeStatus.SUCCESS)))
        assertEquals(
            1330,
            AutoDetectRecommendationPolicy.mtu(MtuProbeResult(1330, ProbeStatus.SUCCESS, tunnelVerified = true)),
        )
    }
}
