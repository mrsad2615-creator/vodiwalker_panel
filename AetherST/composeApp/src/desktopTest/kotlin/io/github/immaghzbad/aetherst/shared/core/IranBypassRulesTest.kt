package io.github.immaghzbad.aetherst.shared.core

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import kotlin.test.Test
import kotlin.test.assertEquals

class IranBypassRulesTest {
    @Test
    fun directRulesRetainPrivateKeywordAndKeepNetworkEntriesAheadOfNames() {
        val asset = """
            [direct]
            private
            ip:192.0.2.0/24
            example.ir
        """.trimIndent()

        val readAsset: (String) -> String? = { name ->
            if (name == IranBypass.SYSTEM_RULES_ASSET) asset else null
        }
        val config = AetherConfig(iranBypass = true)

        assertEquals(
            listOf("ip:192.0.2.0/24", "private", "example.ir"),
            IranBypass.directRuleLines(config, readAsset),
        )
        assertEquals(IranBypass.Stats(domains = 1, networks = 2, apps = 0), IranBypass.stats(config, readAsset))
    }
}
