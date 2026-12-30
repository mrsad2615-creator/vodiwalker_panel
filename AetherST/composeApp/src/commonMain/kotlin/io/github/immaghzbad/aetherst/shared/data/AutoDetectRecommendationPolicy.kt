package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.AetherNoise
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import io.github.immaghzbad.aetherst.shared.model.AetherScanMode
import io.github.immaghzbad.aetherst.shared.model.MtuProbeResult
import io.github.immaghzbad.aetherst.shared.model.NoiseProbeResult
import io.github.immaghzbad.aetherst.shared.model.ProbeStatus
import io.github.immaghzbad.aetherst.shared.model.ProtocolProbeResult
import io.github.immaghzbad.aetherst.shared.model.ScanModeProbeResult

/** Converts measured evidence into optional recommendations; missing evidence never selects a default. */
internal object AutoDetectRecommendationPolicy {
    fun protocol(results: List<ProtocolProbeResult>): AetherProtocol? =
        results.asSequence()
            .filter { it.status == ProbeStatus.SUCCESS && it.latencyMs > 0 }
            .minByOrNull { it.latencyMs }
            ?.protocol

    fun noise(results: List<NoiseProbeResult>): AetherNoise? =
        results.firstOrNull { it.status == ProbeStatus.SUCCESS && it.effective }?.noise

    fun scanMode(results: List<ScanModeProbeResult>): AetherScanMode? =
        results.firstOrNull { it.status == ProbeStatus.SUCCESS && it.gatewayFound }?.scanMode

    fun mtu(result: MtuProbeResult): Int? =
        result.discoveredMtu.takeIf { result.status == ProbeStatus.SUCCESS && result.tunnelVerified && it > 0 }

}
