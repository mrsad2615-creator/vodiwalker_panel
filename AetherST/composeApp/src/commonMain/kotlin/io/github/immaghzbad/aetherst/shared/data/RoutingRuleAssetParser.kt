package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.RoutingRule
import kotlinx.serialization.json.Json

/** Strict parser for the bundled alternating pattern/mode `.astb` format. */
object RoutingRuleAssetParser {
    /** Accept the shipped alternating `.astb` format and the existing JSON rule-list export format. */
    fun parseImport(content: String): List<RoutingRule> {
        val normalized = content.removePrefix("\uFEFF")
        return if (normalized.trimStart().startsWith("[")) {
            Json.decodeFromString<List<RoutingRule>>(normalized)
        } else {
            parse(normalized)
        }
    }

    fun parse(content: String): List<RoutingRule> {
        val normalized = content.removePrefix("\uFEFF")
        val lines = normalized.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .toList()
        require(lines.size % 2 == 0) { "Routing asset must contain a pattern and mode for every entry" }

        return buildList(lines.size / 2) {
            for (index in lines.indices step 2) {
                val pattern = lines[index]
                require(pattern.none { it.isWhitespace() || it == '\u0000' }) {
                    "Routing asset contains an invalid pattern at entry ${index / 2 + 1}"
                }
                val modeText = lines[index + 1].removePrefix("-").uppercase()
                val mode = when (modeText) {
                    "TUNNEL" -> RoutingMode.TUNNEL
                    "DIRECT" -> RoutingMode.DIRECT
                    "BLOCK" -> RoutingMode.BLOCK
                    else -> throw IllegalArgumentException(
                        "Routing asset contains an unsupported mode at entry ${index / 2 + 1}",
                    )
                }
                add(RoutingRule(pattern, mode))
            }
        }
    }
}
