package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.ProbeStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PathMtuProbePolicyTest {
    @Test
    fun oversizedSuccessfulProbeIsNotReportedAsMeasuredPathMtu() {
        val result = PathMtuProbePolicy.result(
            oversizedProbeReceived = true,
            baselineProbeReceived = false,
            confirmedPathMtu = null,
            confirmationSuccesses = 0,
        )

        assertEquals(ProbeStatus.SKIPPED, result.status)
        assertEquals(0, result.discoveredMtu)
        assertEquals(0, result.rawPathMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun failedBaselineCannotBecomeAPathMtuSuccess() {
        val result = PathMtuProbePolicy.result(
            oversizedProbeReceived = false,
            baselineProbeReceived = false,
            confirmedPathMtu = PathMtuProbePolicy.MINIMUM_PROBE_MTU,
            confirmationSuccesses = 3,
        )

        assertEquals(ProbeStatus.FAILED, result.status)
        assertEquals(0, result.discoveredMtu)
        assertEquals(0, result.rawPathMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun fewerThanTwoBoundaryConfirmationsCannotBecomeAPathMtuSuccess() {
        val result = PathMtuProbePolicy.result(
            oversizedProbeReceived = false,
            baselineProbeReceived = true,
            confirmedPathMtu = 1390,
            confirmationSuccesses = 1,
        )

        assertEquals(ProbeStatus.FAILED, result.status)
        assertEquals(0, result.rawPathMtu)
        assertFalse(result.tunnelVerified)
    }

    @Test
    fun confirmedCurrentRouteSizeIsNotConvertedIntoTunnelMtu() {
        val result = PathMtuProbePolicy.result(
            oversizedProbeReceived = false,
            baselineProbeReceived = true,
            confirmedPathMtu = 1390,
            confirmationSuccesses = 2,
        )

        assertEquals(ProbeStatus.SUCCESS, result.status)
        assertEquals(0, result.discoveredMtu)
        assertEquals(1390, result.rawPathMtu)
        assertFalse(result.tunnelVerified)
        assertEquals(null, AutoDetectRecommendationPolicy.mtu(result))
    }
}
