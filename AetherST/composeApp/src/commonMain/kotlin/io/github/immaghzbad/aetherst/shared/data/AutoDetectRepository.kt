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
    private const val ICMP_TARGET = "1.1.1.1"
    private const val UDP_TARGET_HOST = "1.1.1.1"
    private const val UDP_TARGET_PORT = 53

    fun cancel() {
        detectJob?.cancel()
        _state.value = _state.value.copy(phase = AutoDetectPhase.IDLE)
    }

    fun reset() {
        detectJob?.cancel()
        _state.value = AutoDetectState()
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
                        currentStep = "Live protocol verification unavailable",
                        progressPercent = 20
                    )
                )
                val protocolResults = probeAllProtocols()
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
                        currentStep = "Live protocol verification unavailable",
                        progressPercent = 70
                    )
                )
                val noiseResults = probeNoiseModes(configured.noise)
                updateState(_state.value.copy(progressPercent = 82))
                updateState(
                    _state.value.copy(
                        phase = AutoDetectPhase.SCAN_MODE_PROBE,
                        currentStep = "Live protocol verification unavailable",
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

    private suspend fun probeAllProtocols(): List<ProtocolProbeResult> {
        val protocols = listOf(AetherProtocol.MASQUE, AetherProtocol.WG, AetherProtocol.GOOL)
        // This screen has no configured peer/core data-plane handshake. Public TCP, DNS, or HTTPS reachability
        // cannot prove a tunnel protocol, so these candidates are explicitly unverified rather than ranked.
        val results = protocols.map {
            ProtocolProbeResult(it, ProbeStatus.SKIPPED, error = "Live protocol verification unavailable")
        }
        updateState(
            _state.value.copy(
                protocolResults = results,
                currentStep = "Live protocol verification unavailable",
                progressPercent = 50,
            )
        )
        return results
    }

    private suspend fun probeMtu(context: PlatformContext): MtuProbeResult {
        val systemUtils = getSystemUtils(context)
        return withContext(Dispatchers.IO) {
            try {
                val localMtu = systemUtils.getInterfaceMtu()
                LogRepository.i("MTU Probe: interface reports MTU = $localMtu", "AutoDetect")
                val baselineMtu = PathMtuProbePolicy.MINIMUM_PROBE_MTU
                if (localMtu < baselineMtu) {
                    LogRepository.w("MTU Probe: interface MTU is below the supported probe baseline; result is unknown", "AutoDetect")
                    return@withContext PathMtuProbePolicy.result(
                        oversizedProbeReceived = false,
                        baselineProbeReceived = false,
                        confirmedPathMtu = null,
                        confirmationSuccesses = 0,
                    )
                }
                suspend fun testMtu(totalSize: Int): Boolean {
                    val payloadSize = totalSize - 28 // IPv4 header + ICMP header
                    return withTimeoutOrNull(1800.milliseconds) {
                        systemUtils.execPing(ICMP_TARGET, payloadSize, 900, dontFragment = true)
                    } ?: false
                }

                // If even this oversized packet receives a reply, this platform/endpoint combination did not
                // establish a trustworthy DF boundary (for example, DF may have been ignored).
                val oversizedProbeReceived = testMtu(2000)
                if (oversizedProbeReceived) {
                    LogRepository.w("MTU Probe: oversized DF probe received a reply; skipping because a trustworthy boundary was not established", "AutoDetect")
                    return@withContext PathMtuProbePolicy.result(
                        oversizedProbeReceived = true,
                        baselineProbeReceived = false,
                        confirmedPathMtu = null,
                        confirmationSuccesses = 0,
                    )
                }

                val baselineProbeReceived = testMtu(baselineMtu)
                if (!baselineProbeReceived) {
                    LogRepository.w("MTU Probe: minimum probe did not receive a reply; path MTU remains unknown", "AutoDetect")
                    return@withContext PathMtuProbePolicy.result(
                        oversizedProbeReceived = false,
                        baselineProbeReceived = false,
                        confirmedPathMtu = null,
                        confirmationSuccesses = 0,
                    )
                }

                var low = baselineMtu + 1
                var high = localMtu.coerceAtMost(1500)
                var bestPathMtu = baselineMtu
                var probeStep = 0
                val totalSteps = 10
                while (low <= high) {
                    ensureActive()
                    val mid = (low + high) / 2
                    probeStep++
                    updateState(_state.value.copy(currentStep = "Probing MTU $mid bytes... best $bestPathMtu", progressPercent = 55 + (probeStep * 10 / totalSteps).coerceIn(0, 10)))
                    val ok = testMtu(mid)
                    if (ok) {
                        bestPathMtu = mid
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                    delay(90.milliseconds)
                }

                // A single success is not stable boundary evidence on a lossy path. Confirm at least two of three.
                var confirmationSuccesses = 0
                repeat(3) { index ->
                    ensureActive()
                    if (testMtu(bestPathMtu)) confirmationSuccesses++
                    if (index < 2) delay(90.milliseconds)
                }
                if (confirmationSuccesses < 2) {
                    LogRepository.w("MTU Probe: boundary confirmation failed ($confirmationSuccesses/3); path MTU remains unknown", "AutoDetect")
                } else {
                    LogRepository.i("MTU Probe: confirmed path MTU lower bound >= $bestPathMtu", "AutoDetect")
                }
                PathMtuProbePolicy.result(
                    oversizedProbeReceived = false,
                    baselineProbeReceived = true,
                    confirmedPathMtu = bestPathMtu,
                    confirmationSuccesses = confirmationSuccesses,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.e("MTU Probe failed: ${e.message}", "AutoDetect")
                PathMtuProbePolicy.result(
                    oversizedProbeReceived = false,
                    baselineProbeReceived = false,
                    confirmedPathMtu = null,
                    confirmationSuccesses = 0,
                )
            }
        }
    }

    private suspend fun probeNoiseModes(currentNoise: AetherNoise): List<NoiseProbeResult> {
        // No route-specific obfuscation handshake is available here; record the current setting as unverified.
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
        // Scan modes require testing actual configured routes, not a public reachability endpoint.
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
