package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.MtuProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * Measures only an ICMP packet-size observation on the current host route. It deliberately does not
 * estimate tunnel overhead or translate the result into a TUN/interface MTU.
 */
internal object PathMtuProbe {
    const val TARGET = "1.1.1.1"
    private const val IPV4_AND_ICMP_HEADERS = 28
    private const val MAX_IPV4_MTU = 1500
    private const val PING_TIMEOUT_MS = 900
    private const val PING_CALL_TIMEOUT_MS = 1800L
    private const val OVERSIZED_PROBE_MTU = 2000
    private const val BOUNDARY_CONFIRMATION_ATTEMPTS = 3
    private const val REQUIRED_BOUNDARY_CONFIRMATIONS = 2
    private const val DEFAULT_INTER_PROBE_DELAY_MS = 90L

    /**
     * [execPing] receives an ICMP payload size, not the full IP packet size. The callback is invoked
     * only for binary-search candidates and can update caller-owned progress state.
     */
    suspend fun measure(
        getInterfaceMtu: () -> Int,
        execPing: (host: String, payloadSize: Int, timeoutMs: Int, dontFragment: Boolean) -> Boolean,
        interProbeDelayMs: Long = DEFAULT_INTER_PROBE_DELAY_MS,
        onCandidate: suspend (candidateMtu: Int, bestMtu: Int, step: Int, totalSteps: Int) -> Unit = { _, _, _, _ -> },
    ): MtuProbeResult {
        return try {
            val interfaceMtu = getInterfaceMtu()
            val baselineMtu = PathMtuProbePolicy.MINIMUM_PROBE_MTU
            if (interfaceMtu < baselineMtu) {
                return failedResult()
            }

            suspend fun testMtu(totalSize: Int): Boolean =
                withTimeoutOrNull(PING_CALL_TIMEOUT_MS.milliseconds) {
                    execPing(
                        TARGET,
                        totalSize - IPV4_AND_ICMP_HEADERS,
                        PING_TIMEOUT_MS,
                        true,
                    )
                } ?: false

            // A reply at this size means the platform/path did not provide a trustworthy DF boundary.
            if (testMtu(OVERSIZED_PROBE_MTU)) {
                return PathMtuProbePolicy.result(
                    oversizedProbeReceived = true,
                    baselineProbeReceived = false,
                    confirmedPathMtu = null,
                    confirmationSuccesses = 0,
                )
            }

            if (!testMtu(baselineMtu)) {
                return failedResult()
            }

            var low = baselineMtu + 1
            var high = interfaceMtu.coerceAtMost(MAX_IPV4_MTU)
            var bestMtu = baselineMtu
            var step = 0
            val totalSteps = 10
            while (low <= high) {
                currentCoroutineContext().ensureActive()
                val candidate = (low + high) / 2
                step++
                onCandidate(candidate, bestMtu, step, totalSteps)
                if (testMtu(candidate)) {
                    bestMtu = candidate
                    low = candidate + 1
                } else {
                    high = candidate - 1
                }
                if (interProbeDelayMs > 0) delay(interProbeDelayMs.milliseconds)
            }

            var confirmationSuccesses = 0
            repeat(BOUNDARY_CONFIRMATION_ATTEMPTS) { attempt ->
                currentCoroutineContext().ensureActive()
                if (testMtu(bestMtu)) confirmationSuccesses++
                if (attempt < BOUNDARY_CONFIRMATION_ATTEMPTS - 1 && interProbeDelayMs > 0) {
                    delay(interProbeDelayMs.milliseconds)
                }
            }

            PathMtuProbePolicy.result(
                oversizedProbeReceived = false,
                baselineProbeReceived = true,
                confirmedPathMtu = bestMtu,
                confirmationSuccesses = confirmationSuccesses,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failedResult()
        }
    }

    private fun failedResult(): MtuProbeResult = PathMtuProbePolicy.result(
        oversizedProbeReceived = false,
        baselineProbeReceived = false,
        confirmedPathMtu = null,
        confirmationSuccesses = 0,
    )
}
