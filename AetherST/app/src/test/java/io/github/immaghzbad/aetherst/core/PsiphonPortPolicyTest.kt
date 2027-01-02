package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PsiphonPortPolicyTest {
    @Test
    fun keepsConfiguredPortWhenItDoesNotOverlapAnyLocalProxyPort() {
        assertEquals(
            3_080,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "3080", socksPort = "1819", httpPort = "1820"),
        )
    }

    @Test
    fun usesOsAllocationWhenConfiguredPortOverlapsAnAppProxyPortOrOffset() {
        assertEquals(
            0,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "1820", socksPort = "1819", httpPort = "1820"),
        )
        assertEquals(
            0,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "1821", socksPort = "1819", httpPort = "1820"),
        )
    }

    @Test
    fun preservesAnExplicitAutomaticPortAndMovesAnAlreadyBoundFixedPortToOsAllocation() {
        assertEquals(
            0,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "0", socksPort = "1819", httpPort = "1820"),
        )
        assertEquals(3_080, PsiphonPortPolicy.selectAvailableSocksPort(3_080, requestedPortBindable = true))
        assertEquals(0, PsiphonPortPolicy.selectAvailableSocksPort(3_080, requestedPortBindable = false))
        assertEquals(0, PsiphonPortPolicy.selectAvailableSocksPort(0, requestedPortBindable = false))
        assertEquals(0, PsiphonPortPolicy.automaticRetryPort(3_080, listenerReady = false, retryAllowed = true))
        assertNull(PsiphonPortPolicy.automaticRetryPort(0, listenerReady = false, retryAllowed = true))
        assertNull(PsiphonPortPolicy.automaticRetryPort(3_080, listenerReady = true, retryAllowed = true))
        assertNull(PsiphonPortPolicy.automaticRetryPort(3_080, listenerReady = false, retryAllowed = false))
    }

    @Test
    fun invalidConfiguredPortFallsBackToTheDocumentedDefault() {
        assertEquals(
            3_080,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "65536", socksPort = "1819", httpPort = "1820"),
        )
        assertEquals(
            3_080,
            PsiphonPortPolicy.requestedSocksPort(configuredPort = "not-a-port", socksPort = "1819", httpPort = "1820"),
        )
    }
}
