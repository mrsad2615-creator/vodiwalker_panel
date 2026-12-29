package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.NetworkCapability
import io.github.immaghzbad.aetherst.shared.model.NetworkFingerprint
import java.util.concurrent.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NetworkCapabilityPolicyTest {
    @Test
    fun onlyPositiveReachabilityEvidenceIsReportedAsSupported() {
        assertEquals(NetworkCapability.SUPPORTED, NetworkCapabilityPolicy.probe { true })
        assertEquals(NetworkCapability.UNKNOWN, NetworkCapabilityPolicy.probe { false })
        assertEquals(NetworkCapability.UNKNOWN, NetworkCapabilityPolicy.probe { throw java.io.IOException("timeout") })
    }

    @Test
    fun unsupportedRequiresAnExplicitPlatformCapabilityFailure() {
        assertEquals(
            NetworkCapability.UNSUPPORTED,
            NetworkCapabilityPolicy.probe { throw UnsupportedOperationException("protocol unavailable") },
        )
    }

    @Test
    fun cancellationIsNotConvertedIntoAnUnknownProbeResult() {
        assertFailsWith<CancellationException> {
            NetworkCapabilityPolicy.probe { throw CancellationException("cancelled") }
        }
    }

    @Test
    fun dpiProbeOnlyClassifiesExpectedConnectivityResponses() {
        assertEquals(NetworkCapability.UNSUPPORTED, NetworkCapabilityPolicy.dpiResponse(204))
        assertEquals(NetworkCapability.SUPPORTED, NetworkCapabilityPolicy.dpiResponse(403))
        assertEquals(NetworkCapability.SUPPORTED, NetworkCapabilityPolicy.dpiResponse(407))
        assertEquals(NetworkCapability.UNKNOWN, NetworkCapabilityPolicy.dpiResponse(200))
        assertEquals(NetworkCapability.UNKNOWN, NetworkCapabilityPolicy.dpiResponse(500))
    }

    @Test
    fun observationsPreferPositiveEvidenceAndKeepEmptyEvidenceUnknown() {
        assertEquals(
            NetworkCapability.SUPPORTED,
            NetworkCapabilityPolicy.combine(listOf(NetworkCapability.UNKNOWN, NetworkCapability.SUPPORTED)),
        )
        assertEquals(
            NetworkCapability.UNSUPPORTED,
            NetworkCapabilityPolicy.combine(listOf(NetworkCapability.UNKNOWN, NetworkCapability.UNSUPPORTED)),
        )
        assertEquals(NetworkCapability.UNKNOWN, NetworkCapabilityPolicy.combine(emptyList()))
        assertEquals(NetworkCapability.UNKNOWN, NetworkFingerprint().supportsUDP)
        assertEquals("restricted", NetworkCapabilityPolicy.networkType(NetworkCapability.SUPPORTED))
        assertEquals("open", NetworkCapabilityPolicy.networkType(NetworkCapability.UNSUPPORTED))
        assertEquals("unknown", NetworkCapabilityPolicy.networkType(NetworkCapability.UNKNOWN))
    }
}
