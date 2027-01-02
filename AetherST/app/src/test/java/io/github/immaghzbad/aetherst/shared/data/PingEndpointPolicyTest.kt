package io.github.immaghzbad.aetherst.shared.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class PingEndpointPolicyTest {
    @Test
    fun selectedPsiphonRouteIsPingedInsteadOfTheUnderlyingCore() {
        val endpoint = PingEndpointPolicy.select(
            torActive = false,
            torProxyUrl = null,
            psiphonActive = true,
            psiphonProxyUrl = "socks5://127.0.0.1:3097",
            sessionSocksHost = "127.0.0.1",
            sessionSocksPort = 1820,
            configuredSocksHost = "127.0.0.1",
            configuredSocksPort = 1819,
        )

        assertEquals(PingEndpointPolicy.Endpoint("127.0.0.1", 3097), endpoint)
    }

    @Test
    fun selectedTorProxyTakesPriorityAndDoesNotFallBackToAnotherRoute() {
        val endpoint = PingEndpointPolicy.select(
            torActive = true,
            torProxyUrl = "socks5://127.0.0.1:3088",
            psiphonActive = true,
            psiphonProxyUrl = "socks5://127.0.0.1:3097",
            sessionSocksHost = "127.0.0.1",
            sessionSocksPort = 1820,
            configuredSocksHost = "127.0.0.1",
            configuredSocksPort = 1819,
        )

        assertEquals(PingEndpointPolicy.Endpoint("127.0.0.1", 3088), endpoint)
    }

    @Test
    fun unavailableOrMalformedSelectedProxyFailsClosed() {
        val unavailable = PingEndpointPolicy.select(
            torActive = false,
            torProxyUrl = null,
            psiphonActive = true,
            psiphonProxyUrl = null,
            sessionSocksHost = "127.0.0.1",
            sessionSocksPort = 1820,
            configuredSocksHost = "127.0.0.1",
            configuredSocksPort = 1819,
        )
        val malformed = PingEndpointPolicy.select(
            torActive = true,
            torProxyUrl = "http://127.0.0.1:3088",
            psiphonActive = true,
            psiphonProxyUrl = "socks5://127.0.0.1:3097",
            sessionSocksHost = "127.0.0.1",
            sessionSocksPort = 1820,
            configuredSocksHost = "127.0.0.1",
            configuredSocksPort = 1819,
        )

        assertNull(unavailable)
        assertNull(malformed)
    }

    @Test
    fun liveMuxEndpointWinsOverConfiguredCorePort() {
        val endpoint = PingEndpointPolicy.select(
            torActive = false,
            torProxyUrl = null,
            psiphonActive = false,
            psiphonProxyUrl = null,
            sessionSocksHost = "127.0.0.1",
            sessionSocksPort = 28_765,
            configuredSocksHost = "198.18.0.1",
            configuredSocksPort = 1819,
        )

        assertEquals(PingEndpointPolicy.Endpoint("127.0.0.1", 28_765), endpoint)
    }

    @Test
    fun configuredEndpointIsUsedBeforeTheSessionPublishesItsListener() {
        val endpoint = PingEndpointPolicy.select(
            torActive = false,
            torProxyUrl = null,
            psiphonActive = false,
            psiphonProxyUrl = null,
            sessionSocksHost = null,
            sessionSocksPort = null,
            configuredSocksHost = "proxy.local",
            configuredSocksPort = 1819,
        )

        assertEquals(PingEndpointPolicy.Endpoint("proxy.local", 1819), endpoint)
    }

    @Test
    fun socksUrlParserSupportsBracketedIpv6AndRejectsCredentials() {
        assertEquals(
            PingEndpointPolicy.Endpoint("2001:db8::1", 3097),
            PingEndpointPolicy.parseSocksProxyUrl("SOCKS5://[2001:db8::1]:3097"),
        )
        assertNull(PingEndpointPolicy.parseSocksProxyUrl("socks5://user:secret@127.0.0.1:3097"))
        assertNull(PingEndpointPolicy.parseSocksProxyUrl("socks5://127.0.0.1:70000"))
        assertNotNull(PingEndpointPolicy.parseSocksProxyUrl("socks://localhost:3080"))
    }
}
