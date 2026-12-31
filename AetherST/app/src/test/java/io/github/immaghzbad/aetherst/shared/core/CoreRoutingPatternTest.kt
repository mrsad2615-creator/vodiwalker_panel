package io.github.immaghzbad.aetherst.shared.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreRoutingPatternTest {
    @Test
    fun exactDomainAndPortPrefixesSurviveCoreRuleSerialization() {
        assertEquals("full:blocked.example.net", formatCoreRoutingPattern(" full:blocked.example.net "))
        assertEquals("port:443", formatCoreRoutingPattern("port:443"))
        assertEquals("port:3000-3010", formatCoreRoutingPattern("port:3000-3010"))
    }

    @Test
    fun unprefixedDomainsAndIpLiteralsKeepTheirExpectedCoreSyntax() {
        assertEquals("domain:blocked.example.net", formatCoreRoutingPattern("blocked.example.net"))
        assertEquals("ip:192.0.2.10", formatCoreRoutingPattern("192.0.2.10"))
        assertEquals("ip:2001:db8::1", formatCoreRoutingPattern("2001:db8::1"))
    }
}
