package io.github.immaghzbad.aetherst.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProbeStatus {
    IDLE,
    RUNNING,
    SUCCESS,
    FAILED,
    SKIPPED
}

@Serializable
data class ProtocolProbeResult(
    val protocol: AetherProtocol,
    val status: ProbeStatus = ProbeStatus.IDLE,
    val latencyMs: Long = -1,
    val error: String? = null
)

@Serializable
data class MtuProbeResult(
    val discoveredMtu: Int = 0,
    val status: ProbeStatus = ProbeStatus.IDLE,
    /** Largest ICMP packet size confirmed on the current route; this is only a lower bound, not an exact PMTU. */
    val rawPathMtu: Int = 0,
    /** True only when the configured tunnel itself carried a successful data-plane size probe. */
    val tunnelVerified: Boolean = false
)

@Serializable
data class NoiseProbeResult(
    val noise: AetherNoise,
    val status: ProbeStatus = ProbeStatus.IDLE,
    val effective: Boolean = false
)

@Serializable
data class ScanModeProbeResult(
    val scanMode: AetherScanMode,
    val status: ProbeStatus = ProbeStatus.IDLE,
    val gatewayFound: Boolean = false
)

@Serializable
enum class NetworkCapability {
    SUPPORTED,
    UNSUPPORTED,
    UNKNOWN,
}

@Serializable
data class NetworkFingerprint(
    val networkType: String = "unknown",
    val supportsDPI: NetworkCapability = NetworkCapability.UNKNOWN,
    /**
     * SUPPORTED means the selected public DNS endpoint answered over UDP/53 on the current route;
     * silence is UNKNOWN, not proof that all UDP is blocked.
     */
    val supportsUDP: NetworkCapability = NetworkCapability.UNKNOWN,
    val supportsIPv6: NetworkCapability = NetworkCapability.UNKNOWN,
    val dnsServers: List<String> = emptyList(),
    val carrierOrIsp: String = "",
    val ipAddress: String = ""
)

@Serializable
data class AutoDetectResult(
    /** Null means no route-specific evidence exists; consumers must retain the configured value. */
    val recommendedProtocol: AetherProtocol? = null,
    val recommendedNoise: AetherNoise? = null,
    val recommendedScanMode: AetherScanMode? = null,
    val recommendedMtu: Int? = null,
    val recommendedIpMode: AetherIpMode? = null,
    val recommendedH2Mode: Boolean? = null,
    val recommendedEch: Boolean? = null,
    val recommendedFragment: Boolean? = null,
    val recommendedNoDataCheck: Boolean? = null,
    /** Null when the available measurements do not justify a comparable confidence score. */
    val confidence: Float? = null,
    val networkFingerprint: NetworkFingerprint = NetworkFingerprint()
)

@Serializable
data class AutoDetectState(
    val phase: AutoDetectPhase = AutoDetectPhase.IDLE,
    val currentStep: String = "",
    val protocolResults: List<ProtocolProbeResult> = emptyList(),
    val mtuResult: MtuProbeResult = MtuProbeResult(),
    val noiseResults: List<NoiseProbeResult> = emptyList(),
    val scanModeResults: List<ScanModeProbeResult> = emptyList(),
    val finalResult: AutoDetectResult? = null,
    val liveFingerprint: NetworkFingerprint? = null,
    val error: String? = null,
    val progressPercent: Int = 0
)

@Serializable
enum class AutoDetectPhase {
    IDLE,
    FINGERPRINTING,
    PROTOCOL_SCAN,
    MTU_PROBE,
    NOISE_PROBE,
    SCAN_MODE_PROBE,
    ANALYZING,
    COMPLETE,
    ERROR
}
