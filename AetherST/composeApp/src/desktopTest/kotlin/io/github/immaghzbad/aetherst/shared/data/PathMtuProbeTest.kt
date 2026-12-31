package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.ProbeStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PathMtuProbeTest {
    @Test
    fun oversizedReplySkipsWithoutTryingToInferPathOrTunnelMtu() = runBlocking {
        val payloadSizes = mutableListOf<Int>()
        val result = PathMtuProbe.measure(
            getInterfaceMtu = { 1500 },
            execPing = { _, payloadSize, _, dontFragment ->
                payloadSizes += payloadSize
                assertTrue(dontFragment)
                true
            },
            interProbeDelayMs = 0,
        )

        assertEquals(ProbeStatus.SKIPPED, result.status)
        assertEquals(listOf(2000 - 28), payloadSizes)
        assertEquals(0, result.rawPathMtu)
        assertEquals(0, result.discoveredMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun successfulBoundaryIsOnlyAPathObservationAndNotTunnelMtu() = runBlocking {
        val observedTargets = mutableSetOf<String>()
        val result = PathMtuProbe.measure(
            getInterfaceMtu = { 1500 },
            execPing = { host, payloadSize, timeoutMs, dontFragment ->
                observedTargets += host
                assertEquals(900, timeoutMs)
                assertTrue(dontFragment)
                payloadSize + 28 <= 1380
            },
            interProbeDelayMs = 0,
        )

        assertEquals(ProbeStatus.SUCCESS, result.status)
        assertEquals(setOf(PathMtuProbe.TARGET), observedTargets)
        assertEquals(1380, result.rawPathMtu)
        assertEquals(0, result.discoveredMtu)
        assertFalse(result.tunnelVerified)
        assertEquals(null, AutoDetectRecommendationPolicy.mtu(result))
    }

    @Test
    fun unstableBoundaryIsRejectedAfterConfirmationPolicyIsApplied() = runBlocking {
        var boundaryAttempts = 0
        val result = PathMtuProbe.measure(
            getInterfaceMtu = { 1500 },
            execPing = { _, payloadSize, _, _ ->
                val totalSize = payloadSize + 28
                when {
                    totalSize == 2000 -> false
                    totalSize < 1380 -> true
                    totalSize > 1380 -> false
                    else -> {
                        boundaryAttempts++
                        boundaryAttempts <= 2 // One search success and only one of three confirmations.
                    }
                }
            },
            interProbeDelayMs = 0,
        )

        assertEquals(ProbeStatus.FAILED, result.status)
        assertEquals(0, result.rawPathMtu)
        assertEquals(0, result.discoveredMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun interfaceBelowBaselineRemainsUnknownAndDoesNotProbe() = runBlocking {
        var pingCalls = 0
        val result = PathMtuProbe.measure(
            getInterfaceMtu = { PathMtuProbePolicy.MINIMUM_PROBE_MTU - 1 },
            execPing = { _, _, _, _ ->
                pingCalls++
                true
            },
            interProbeDelayMs = 0,
        )

        assertEquals(ProbeStatus.FAILED, result.status)
        assertEquals(0, pingCalls)
        assertEquals(0, result.rawPathMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun cancellationIsPropagatedInsteadOfBeingConvertedToUnknown() = runBlocking {
        val cancellation = assertFailsWith<CancellationException> {
            PathMtuProbe.measure(
                getInterfaceMtu = { 1500 },
                execPing = { _, payloadSize, _, _ -> payloadSize + 28 != 2000 },
                interProbeDelayMs = 0,
                onCandidate = { _, _, _, _ -> throw CancellationException("test cancellation") },
            )
        }
        assertEquals("test cancellation", cancellation.message)
    }
}
