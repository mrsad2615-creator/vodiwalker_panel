package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.core.IranBypass
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IranSplitTest {
    @Test
    fun chainClassifierIncludesCustomIranDomainsAndUserDirectRules() {
        val config = AetherConfig(
            iranBypass = true,
            iranCustomDomains = setOf("custom-chain-bypass.example.com"),
            routingRules = listOf(RoutingRule("full:manual-direct.example.net", RoutingMode.DIRECT)),
        )
        val classifier = IranSplit.classifier(config) { asset ->
            if (asset == IranBypass.SYSTEM_RULES_ASSET) "known-system.example.ir\n" else null
        }

        assertNotNull("Iran bypass should provide a classifier", classifier)
        val isIranian = requireNotNull(classifier)
        assertTrue(isIranian("known-system.example.ir", null))
        assertTrue(isIranian("cdn.known-system.example.ir", null))
        assertTrue(isIranian("custom-chain-bypass.example.com", null))
        assertTrue(isIranian("api.custom-chain-bypass.example.com", null))
        assertTrue(isIranian("manual-direct.example.net", null))
        assertFalse(isIranian("notcustom-chain-bypass.example.com", null))
        assertFalse(isIranian("manual-direct.example.net.attacker.invalid", null))
    }

    @Test
    fun userDirectRulesRemainAvailableWhenIranBypassIsOff() {
        val config = AetherConfig(
            iranBypass = false,
            routingRules = listOf(RoutingRule("full:manual-only.example.net", RoutingMode.DIRECT)),
        )
        val classifier = IranSplit.classifier(config) { null }

        assertNotNull("Explicit DIRECT rules do not depend on the Iran bypass toggle", classifier)
        assertTrue(requireNotNull(classifier)("manual-only.example.net", null))
    }
}
