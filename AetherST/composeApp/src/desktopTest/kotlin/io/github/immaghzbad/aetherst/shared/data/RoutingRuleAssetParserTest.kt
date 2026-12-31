package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RoutingRuleAssetParserTest {
    @Test
    fun parsesBundledPairsAndIgnoresCommentsAndBlankLines() {
        val rules = RoutingRuleAssetParser.parse(
            """
            # generated list
            domain:ads.example
            -block

            ip:192.0.2.0/24
            -DIRECT
            """.trimIndent(),
        )

        assertEquals(2, rules.size)
        assertEquals("domain:ads.example", rules[0].pattern)
        assertEquals(RoutingMode.BLOCK, rules[0].mode)
        assertEquals("ip:192.0.2.0/24", rules[1].pattern)
        assertEquals(RoutingMode.DIRECT, rules[1].mode)
    }

    @Test
    fun parsesExistingJsonRuleExportsAndUtf8Bom() {
        val jsonRules = RoutingRuleAssetParser.parseImport(
            """[{"pattern":"domain:example.test","mode":"BLOCK"}]""",
        )
        val bomRules = RoutingRuleAssetParser.parseImport("\uFEFFdomain:legacy.example\n-direct")

        assertEquals(listOf(RoutingRule("domain:example.test", RoutingMode.BLOCK)), jsonRules)
        assertEquals(listOf(RoutingRule("domain:legacy.example", RoutingMode.DIRECT)), bomRules)
    }

    @Test
    fun rejectsIncompleteEntriesInsteadOfSilentlyDroppingThem() {
        assertFailsWith<IllegalArgumentException> {
            RoutingRuleAssetParser.parse("domain:ads.example\n-block\ndomain:orphan.example")
        }
    }

    @Test
    fun rejectsUnknownModesInsteadOfDefaultingToTunnel() {
        assertFailsWith<IllegalArgumentException> {
            RoutingRuleAssetParser.parse("domain:ads.example\n-UNKNOWN")
        }
    }
}
