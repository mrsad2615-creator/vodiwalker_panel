@file:Suppress("UNUSED_PARAMETER", "SameParameterValue")

package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.platform.getSystemUtils
import io.github.immaghzbad.aetherst.shared.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.time.Duration.Companion.milliseconds

object AutoDetectRepository {
    private val _state = MutableStateFlow(AutoDetectState())
    val state: StateFlow<AutoDetectState> = _state.asStateFlow()
    private var detectJob: Job? = null
    private val mutex = kotlinx.coroutines.sync.Mutex()
    private const val UDP_TARGET_HOST = "1.1.1.1"
    private const val UDP_TARGET_PORT = 53

    fun cancel() {
        detectJob?.cancel()
        // Clear results as well as the phase so cancelled scans cannot leave stale data visible.
        _state.value = AutoDetectState()
    }

    fun reset() {
        cancel()
    }

    fun startDetection(platformContext: PlatformContext) {
        if (detectJob?.isActive == true) return
        if (!mutex.tryLock()) return
        val job = CoroutineScope(Dispatchers.Default + SupervisorJob()).launch(start = CoroutineStart.LAZY) {
            try {
                val configured = AetherConfigRepository.getInstance(getSettings(platformContext)).config.value
                updateState(
                    AutoDetectState(
                        phase = AutoDetectPhase.FINGERPRINTING,
                        currentStep = "Checking network availability...",
                        progressPercent = 3
                    )
                )
                if (!getSystemUtils(platformContext).isNetworkConnected()) {
                    updateState(
                        _state.value.copy(
                            phase = AutoDetectPhase.ERROR,
                            currentStep = "No active network is available.",
                            progressPercent = 0,
                            error = "No active network"
                        )
                    )
                    return@launch
                }
                updateState(_state.value.copy(currentStep = "Checking IPv6 connectivity...", progressPercent = 5))
                val hasIPv6 = detectIPv6WithRetries()
                val hasUdp = withTimeoutOrNull(7000.milliseconds) {
                    withContext(Dispatchers.IO) { detectUdp() }
                } ?: NetworkCapability.UNKNOWN
                val dpiEvidence = NetworkCapabilityPolicy.unverifiedDpiEvidence()
                val fingerprint = NetworkFingerprint(
                    networkType = NetworkCapabilityPolicy.networkType(dpiEvidence),
                    supportsDPI = dpiEvidence,
                    supportsUDP = hasUdp,
                    supportsIPv6 = hasIPv6,
                    // ISP and public IP lookups require sending the user's public IP to a third party. Auto-Detect
                    // deliberately does not collect that data.
                    carrierOrIsp = "",
                    ipAddress = ""
                )
                updateState(
                    _state.value.copy(
                        liveFingerprint = fingerprint,
                        // Generic reachability cannot identify DPI, and no external IP lookup is performed.
                        currentStep = "DPI status unverified by generic connectivity checks",
                        progressPercent = 15
                    )
                )
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.PROTOCOL_SCAN,
                        currentStep = "Checking the configured MASQUE endpoint...",
                        progressPercent = 20
                    )
                )
                val protocolResults = probeAllProtocols(configured.peer)
                updateState(_state.value.copy(progressPercent = 50))
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.MTU_PROBE,
                        currentStep = "Measuring path MTU...",
                        progressPercent = 55
                    )
                )
                val mtuResult = probeMtu(platformContext)
                updateState(_state.value.copy(progressPercent = 65))
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.NOISE_PROBE,
                        currentStep = "Noise modes need the core; recorded as unverified",
                        progressPercent = 70
                    )
                )
                val noiseResults = probeNoiseModes(configured.noise)
                updateState(_state.value.copy(progressPercent = 82))
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.SCAN_MODE_PROBE,
                        currentStep = "Scan modes need the core; recorded as unverified",
                        progressPercent = 85
                    )
                )
                val scanModeResults = probeScanModes(configured.scanMode)
                updateState(_state.value.copy(progressPercent = 92))
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.ANALYZING,
                        currentStep = "Summarizing measured results...",
                        progressPercent = 95
                    )
                )
                val result = analyzeResults(protocolResults, mtuResult, noiseResults, scanModeResults, fingerprint)
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.COMPLETE,
                        currentStep = "Detection complete; unverified settings stay unchanged",
                        progressPercent = 100,
                        finalResult = result
                    )
                )
                LogRepository.i(
                    "Auto-Detect complete: " +
                        "protocol=${result.recommendedProtocol?.name ?: "unverified"}, " +
                        "mtu=${result.recommendedMtu?.toString() ?: "unverified"}, " +
                        "noise=${result.recommendedNoise?.name ?: "unverified"}, " +
                        "scan=${result.recommendedScanMode?.name ?: "unverified"}",
                    "AutoDetect"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.e("Auto-Detect failed: ${e.message}", "AutoDetect")
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.ERROR,
                        currentStep = "Detection failed",
                        error = e.message ?: "Unknown error"
                    )
                )
            }
        }
        detectJob = job
        // Job completion handlers run even if the lazy coroutine is cancelled before its block starts.
        job.invokeOnCompletion { mutex.unlock() }
        job.start()
    }

    private suspend fun detectIPv6WithRetries(): NetworkCapability {
        val observations = mutableListOf<NetworkCapability>()
        repeat(3) { attempt ->
            updateState(
                _state.value.copy(
                    currentStep = "Checking IPv6... attempt ${attempt + 1}/3",
                    progressPercent = 5 + attempt
                )
            )
            val result = withTimeoutOrNull(3500.milliseconds) {
                withContext(Dispatchers.IO) { detectIPv6() }
            } ?: NetworkCapability.UNKNOWN
            observations += result
            if (result == NetworkCapability.SUPPORTED || result == NetworkCapability.UNSUPPORTED) return result
            if (attempt < 2) delay(350.milliseconds)
        }
        return NetworkCapabilityPolicy.combine(observations)
    }

    private fun detectIPv6(): NetworkCapability = NetworkCapabilityPolicy.probe {
        try {
            Socket().use { it.connect(InetSocketAddress("2606:4700:4700::1111", 443), 2500) }
            true
        } catch (unsupported: UnsupportedOperationException) {
            throw unsupported
        } catch (_: Exception) {
            Socket().use { it.connect(InetSocketAddress("2606:4700:4700::1111", 80), 2500) }
            true
        }
    }

    private fun detectUdp(): NetworkCapability = NetworkCapabilityPolicy.probe {
        hasUdpDnsResponse(UDP_TARGET_HOST, UDP_TARGET_PORT, attempts = 2)
    }

    /**
     * Checks only for an answer from this DNS endpoint over UDP/53 on the current route;
     * silence is inconclusive and does not establish that all UDP is blocked.
     */
    private fun hasUdpDnsResponse(host: String, port: Int, attempts: Int): Boolean {
        repeat(attempts) {
            try {
                val query = buildDnsQuery("example.com")
                DatagramSocket().use { socket ->
                    socket.soTimeout = 1200
                    socket.connect(InetSocketAddress(host, port))
                    socket.send(DatagramPacket(query, query.size))
                    val buffer = ByteArray(512)
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    val matchingDnsReply = response.length >= 12 &&
                        buffer[0] == query[0] && buffer[1] == query[1] &&
                        (buffer[2].toInt() and 0x80) != 0
                    if (matchingDnsReply) return true
                }
            } catch (unsupported: UnsupportedOperationException) {
                throw unsupported
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A timeout or failed public DNS endpoint is inconclusive, not proof that all UDP is blocked.
            }
        }
        return false
    }

    private fun buildDnsQuery(domain: String): ByteArray {
        val parts = domain.split(".")
        val queryId = System.nanoTime().toInt() and 0xffff
        val out = mutableListOf<Byte>()
        out.add((queryId shr 8).toByte()); out.add(queryId.toByte())
        out.add(0x01); out.add(0x00); out.add(0x00); out.add(0x01); out.add(0x00); out.add(0x00); out.add(0x00); out.add(0x00); out.add(0x00); out.add(0x00)
        for (part in parts) {
            out.add(part.length.toByte())
            for (character in part) out.add(character.code.toByte())
        }
        out.add(0x00); out.add(0x00); out.add(0x01); out.add(0x00); out.add(0x01)
        return out.toByteArray()
    }

    /**
     * Real measurements where this screen can make them, without the core:
     * - MASQUE (HTTP/2 over TCP, the default `h2Mode`): a real TCP connect to the configured endpoint, timed.
     * - WireGuard and Gool are UDP-only. A probe packet is silently dropped by the server when it is not a valid
     *   handshake, so silence proves nothing. They stay SKIPPED and are verified only by a real core connection.
     */
    private suspend fun probeAllProtocols(peerEndpoint: String): List<ProtocolProbeResult> {
        val masque = probeMasqueEndpoint(peerEndpoint)
        val results = listOf(
            masque,
            ProtocolProbeResult(AetherProtocol.WG, ProbeStatus.SKIPPED, error = "WireGuard uses UDP; its handshake is verified only by a real core connection"),
            ProtocolProbeResult(AetherProtocol.GOOL, ProbeStatus.SKIPPED, error = "Gool uses UDP; its handshake is verified only by a real core connection"),
        )
        updateState(
            _state.value.copy(
                protocolResults = results,
                currentStep = "Protocol probe finished",
                progressPercent = 50,
            )
        )
        return results
    }

    private suspend fun probeMasqueEndpoint(peerEndpoint: String): ProtocolProbeResult {
        val endpoint = parseEndpoint(peerEndpoint)
            ?: return ProtocolProbeResult(AetherProtocol.MASQUE, ProbeStatus.SKIPPED, error = "No MASQUE endpoint configured")
        val started = System.nanoTime()
        return try {
            withContext(Dispatchers.IO) {
                Socket().use { it.connect(InetSocketAddress(endpoint.first, endpoint.second), 3000) }
            }
            val latencyMs = (System.nanoTime() - started) / 1_000_000
            ProtocolProbeResult(
                AetherProtocol.MASQUE,
                ProbeStatus.SUCCESS,
                latencyMs = latencyMs,
                error = "TCP endpoint reachable; the tunnel handshake is not verified",
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            ProtocolProbeResult(AetherProtocol.MASQUE, ProbeStatus.FAILED, error = "Endpoint not reachable (${e.javaClass.simpleName})")
        }
    }

    /** Parses `host:port`, `[v6]:port`, or a bare host (port 443). Returns null for a blank or "auto" value. */
    private fun parseEndpoint(raw: String): Pair<String, Int>? {
        val text = raw.trim()
        if (text.isBlank() || text.equals("auto", ignoreCase = true)) return null
        if (text.startsWith("[")) {
            val close = text.indexOf(']')
            if (close <= 1) return null
            val host = text.substring(1, close)
            val rest = text.substring(close + 1)
            val port = if (rest.isEmpty()) 443 else rest.removePrefix(":").toIntOrNull() ?: return null
            return if (port in 1..65_535) host to port else null
        }
        // More than one colon without brackets is a bare IPv6 address with no port.
        if (text.count { it == ':' } > 1) return text to 443
        val colon = text.indexOf(':')
        if (colon < 0) return text to 443
        val host = text.substring(0, colon)
        val port = text.substring(colon + 1).toIntOrNull() ?: return null
        return if (host.isNotBlank() && port in 1..65_535) host to port else null
    }

    private suspend fun probeMtu(context: PlatformContext): MtuProbeResult {
        val systemUtils = getSystemUtils(context)
        return withContext(Dispatchers.IO) {
            val interfaceMtu = try {
                systemUtils.getInterfaceMtu()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                0
            }
            LogRepository.i("Path MTU probe: interface reports MTU = $interfaceMtu", "AutoDetect")
            val result = PathMtuProbe.measure(
                getInterfaceMtu = { interfaceMtu },
                execPing = { host, payloadSize, timeoutMs, dontFragment ->
                    systemUtils.execPing(host, payloadSize, timeoutMs, dontFragment)
                },
                onCandidate = { candidateMtu, bestMtu, step, totalSteps ->
                    updateState(
                        _state.value.copy(
                            currentStep = "Probing MTU $candidateMtu bytes... best $bestMtu",
                            progressPercent = 55 + (step * 10 / totalSteps).coerceIn(0, 10),
                        )
                    )
                },
            )
            when (result.status) {
                ProbeStatus.SUCCESS -> LogRepository.i(
                    "Path MTU probe: confirmed packet-size lower bound >= ${result.rawPathMtu}; tunnel MTU unchanged",
                    "AutoDetect",
                )
                ProbeStatus.SKIPPED -> LogRepository.w(
                    "Path MTU probe: oversized DF probe replied; no reliable path boundary established",
                    "AutoDetect",
                )
                else -> LogRepository.w("Path MTU probe: no reliable current-route result", "AutoDetect")
            }
            result
        }
    }

    private suspend fun probeNoiseModes(currentNoise: AetherNoise): List<NoiseProbeResult> {
        // Obfuscation is applied inside the core; without a real core connection the setting stays unverified.
        val results = listOf(NoiseProbeResult(currentNoise, ProbeStatus.SKIPPED, effective = false))
        updateState(
            _state.value.copy(
                noiseResults = results,
                currentStep = "Live protocol verification unavailable",
                progressPercent = 82,
            )
        )
        return results
    }

    private suspend fun probeScanModes(currentScanMode: AetherScanMode): List<ScanModeProbeResult> {
        // Scan modes rank real configured routes inside the core; they stay unverified here.
        val results = listOf(ScanModeProbeResult(currentScanMode, ProbeStatus.SKIPPED, gatewayFound = false))
        updateState(
            _state.value.copy(
                scanModeResults = results,
                currentStep = "Live protocol verification unavailable",
                progressPercent = 92,
            )
        )
        return results
    }

    private fun analyzeResults(
        protocolResults: List<ProtocolProbeResult>,
        mtuResult: MtuProbeResult,
        noiseResults: List<NoiseProbeResult>,
        scanModeResults: List<ScanModeProbeResult>,
        fingerprint: NetworkFingerprint,
    ): AutoDetectResult = AutoDetectResult(
        recommendedProtocol = AutoDetectRecommendationPolicy.protocol(protocolResults),
        recommendedNoise = AutoDetectRecommendationPolicy.noise(noiseResults),
        recommendedScanMode = AutoDetectRecommendationPolicy.scanMode(scanModeResults),
        recommendedMtu = AutoDetectRecommendationPolicy.mtu(mtuResult),
        // Host-route IPv6 reachability does not prove tunnel IPv6 routing or leak protection.
        recommendedIpMode = null,
        // None of these toggles was exercised through a configured tunnel/data-plane handshake.
        recommendedH2Mode = null,
        recommendedEch = null,
        recommendedFragment = null,
        recommendedNoDataCheck = null,
        confidence = null,
        networkFingerprint = fingerprint,
    )

    private fun updateState(newState: AutoDetectState) {
        _state.value = newState
    }
}
