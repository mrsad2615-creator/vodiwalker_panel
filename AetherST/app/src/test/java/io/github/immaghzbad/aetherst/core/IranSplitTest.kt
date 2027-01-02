package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.core.IranBypass
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IranSplitTest {
    private val systemRules: (String) -> String? = { asset ->
        if (asset == IranBypass.SYSTEM_RULES_ASSET) "known-system.example.ir\n" else null
    }

    @Test
    fun chainClassifierIncludesSystemAndCustomIranDomainsAndUserDirectRules() {
        val config = AetherConfig(
            iranBypass = true,
            iranCustomDomains = setOf("custom-chain-bypass.example.com"),
            routingRules = listOf(RoutingRule("full:manual-direct.example.net", RoutingMode.DIRECT)),
        )
        val classifier = IranSplit.classifier(config, systemRules)

        assertNotNull("Iran bypass should provide a classifier", classifier)
        val staysOnCore = requireNotNull(classifier)
        assertTrue(staysOnCore("known-system.example.ir", null, 443))
        assertTrue(staysOnCore("cdn.known-system.example.ir", null, 443))
        assertTrue(staysOnCore("custom-chain-bypass.example.com", null, 443))
        assertTrue(staysOnCore("api.custom-chain-bypass.example.com", null, 443))
        assertTrue(staysOnCore("manual-direct.example.net", null, 443))
        assertFalse(staysOnCore("notcustom-chain-bypass.example.com", null, 443))
        assertFalse(staysOnCore("manual-direct.example.net.attacker.invalid", null, 443))
    }

    @Test
    fun userDirectRulesRemainAvailableWhenIranBypassIsOff() {
        val config = AetherConfig(
            iranBypass = false,
            routingRules = listOf(RoutingRule("full:manual-only.example.net", RoutingMode.DIRECT)),
        )
        val classifier = IranSplit.classifier(config) { null }

        assertNotNull("Explicit DIRECT rules do not depend on the Iran bypass toggle", classifier)
        val staysOnCore = requireNotNull(classifier)
        assertTrue(staysOnCore("manual-only.example.net", null, 443))
        assertFalse(staysOnCore("other.example.net", null, 443))
    }

    @Test
    fun directPortRulesAreMatchedByTheChainClassifier() {
        val config = AetherConfig(
            iranBypass = false,
            routingRules = listOf(RoutingRule("port:8443", RoutingMode.DIRECT)),
        )
        val staysOnCore = requireNotNull(IranSplit.classifier(config) { null })

        assertTrue(staysOnCore("service.example.net", null, 8443))
        assertFalse(staysOnCore("service.example.net", null, 443))
    }

    @Test
    fun blockedRulesStayOnCoreAndExplicitTunnelRulesOverrideIranBypass() {
        val blockedConfig = AetherConfig(
            iranBypass = false,
            routingRules = listOf(RoutingRule("full:blocked.example.net", RoutingMode.BLOCK)),
        )
        val blockClassifier = requireNotNull(IranSplit.classifier(blockedConfig) { null })
        assertTrue(blockClassifier("blocked.example.net", null, 443))

        val tunnelConfig = AetherConfig(
            iranBypass = true,
            routingRules = listOf(RoutingRule("full:known-system.example.ir", RoutingMode.TUNNEL)),
        )
        val tunnelClassifier = requireNotNull(IranSplit.classifier(tunnelConfig, systemRules))
        assertFalse(tunnelClassifier("known-system.example.ir", null, 443))
        assertTrue(tunnelClassifier("cdn.known-system.example.ir", null, 443))
    }

    @Test
    fun customIranDomainsArePerConfigAndRespectTheIranBypassToggle() {
        val custom = "only-this-config.example.net"
        val enabled = IranSplit.classifier(
            AetherConfig(iranBypass = true, iranCustomDomains = setOf(custom)),
            systemRules,
        )
        assertTrue(requireNotNull(enabled)(custom, null, 443))

        val absent = requireNotNull(IranSplit.classifier(AetherConfig(iranBypass = true), systemRules))
        assertFalse(absent(custom, null, 443))

        val disabled = IranSplit.classifier(
            AetherConfig(iranBypass = false, iranCustomDomains = setOf(custom)),
        ) { null }
        assertNull("Custom Iran domains are inactive when the Iran bypass toggle is off", disabled)
    }
}
