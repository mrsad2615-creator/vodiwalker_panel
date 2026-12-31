package io.github.immaghzbad.aetherst.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunStackPolicyTest {
    @Test
    fun triesBothDualStackAddressCandidatesBeforeIpv4OnlyFallback() {
        assertEquals(
            listOf("dual-stack", "dual-stack-alt", "ipv4-only"),
            TunStackPolicy.candidates.map { it.label },
        )
    }

    @Test
    fun enabledIpv6LeakProtectionNeverAcceptsIpv4OnlyFallback() {
        val ipv4Only = TunStackPolicy.candidates.single { it.ipv6 == null }

        assertFalse(TunStackPolicy.mayEstablish(ipv4Only, ipv6LeakProtection = true))
    }

    @Test
    fun ipv4OnlyFallbackRemainsAvailableWhenLeakProtectionIsDisabled() {
        val ipv4Only = TunStackPolicy.candidates.single { it.ipv6 == null }

        assertTrue(TunStackPolicy.mayEstablish(ipv4Only, ipv6LeakProtection = false))
    }

    @Test
    fun eitherDualStackCandidateIsAllowedWithLeakProtection() {
        TunStackPolicy.candidates.filter { it.ipv6 != null }.forEach { candidate ->
            assertTrue(TunStackPolicy.mayEstablish(candidate, ipv6LeakProtection = true))
        }
    }
}
