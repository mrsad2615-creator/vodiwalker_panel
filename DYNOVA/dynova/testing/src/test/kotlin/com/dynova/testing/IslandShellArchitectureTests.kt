package com.dynova.testing

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the DEX/ART register-pressure budget of the island shell. On Android 12 (API 31) POCO
 * devices a monolithic DynovaIslandCapsuleKt method with dozens of capture lambdas historically
 * hit VerifyError (269 registers in 0.2). Keep the public entry point small and delegate drawing,
 * measuring, motion controllers, palettes and expanded content to focused top-level units.
 *
 * Note: JVM/source budgets do NOT replace on-device ART verification on physical API 31 hardware.
 */
class IslandShellArchitectureTests {
    private fun overlayDir(): File = File(
        File("..").canonicalFile,
        "overlay/src/main/kotlin/com/dynova/overlay"
    )

    private fun extractFunctionBody(source: String, signature: String): Pair<Int, String> {
        val sigIdx = source.indexOf(signature)
        assertTrue("Missing $signature", sigIdx >= 0)
        val startLine = source.take(sigIdx).count { it == '\n' } + 1
        val open = source.indexOf('{', sigIdx)
        assertTrue("Missing body for $signature", open > sigIdx)
        var depth = 0
        var inString = false
        var inChar = false
        var inLineComment = false
        var i = open
        while (i < source.length) {
            val c = source[i]
            val next = source.getOrNull(i + 1)
            if (inLineComment) {
                if (c == '\n') inLineComment = false
                i++
                continue
            }
            if (inString) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inString = false
                i++
                continue
            }
            if (inChar) {
                if (c == '\\') { i += 2; continue }
                if (c == '\'') inChar = false
                i++
                continue
            }
            if (c == '/' && next == '/') { inLineComment = true; i += 2; continue }
            if (c == '"') { inString = true; i++; continue }
            if (c == '\'') { inChar = true; i++; continue }
            if (c == '{') depth++
            if (c == '}') {
                depth--
                if (depth == 0) {
                    return startLine to source.substring(open + 1, i)
                }
            }
            i++
        }
        error("Unbalanced braces in $signature")
    }

    @Test fun rootCapsuleStaysWithinRegisterFriendlySizeAndLambdaBudget() {
        val capsule = File(overlayDir(), "DynovaIslandCapsule.kt").readText()
        val (_, body) = extractFunctionBody(capsule, "fun DynovaIslandCapsule(")
        val withoutComments = body.lines().joinToString("\n") { it.substringBefore("//") }
        val codeOnly = withoutComments.replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")
        val lines = codeOnly.lines().count { it.isNotBlank() }
        val lambdas = Regex("->").findAll(codeOnly).count()
        val rememberCalls = Regex("\\bremember\\s*\\(").findAll(codeOnly).count()

        assertTrue("DynovaIslandCapsule body unexpectedly empty ($lines lines)", lines > 120)
        assertTrue(
            "DynovaIslandCapsule grew to $lines code lines (budget <= 470); extract a focused unit",
            lines <= 470
        )
        assertTrue(
            "DynovaIslandCapsule has $lambdas lambdas (budget <= 20); heavy capture lambdas risk API 31 VerifyError",
            lambdas <= 20
        )
        assertTrue(
            "DynovaIslandCapsule has $rememberCalls remember calls (budget <= 18)",
            rememberCalls <= 18
        )
    }

    @Test fun shellResponsibilitiesAreSplitIntoFocusedUnitsAndKeepOpaqueShieldContract() {
        val dir = overlayDir()
        for (name in listOf("IslandShellMotion.kt", "IslandShellPalette.kt", "IslandMorphSurface.kt")) {
            assertTrue("$name must exist", File(dir, name).isFile)
        }
        val capsule = File(dir, "DynovaIslandCapsule.kt").readText()
        assertTrue(capsule.contains("drawOuterShadow = false"))
        for (helper in listOf(
            "ExpandedPanelSlot(", "ExpandedActivityBody(", "SampleScenarioBadge(",
            "ExpandedMusicHeaderRow(", "ExpandedMusicTransportConsole(", "ExpandedMusicVolumeDrawer(",
            "ExpandedNotificationHeader(", "ExpandedNotificationReplyComposer(", "ExpandedNotificationActions("
        )) {
            assertTrue("Missing extracted $helper", capsule.contains(helper))
        }

        for ((signature, maxLines, maxLambdas) in listOf(
            Triple("private fun CompactCapsuleContent(", 120, 12),
            Triple("private fun ExpandedMusicContent(", 110, 12),
            Triple("private fun ExpandedNotificationContent(", 110, 12)
        )) {
            val (_, body) = extractFunctionBody(capsule, signature)
            val code = body.lines().joinToString("\n") { it.substringBefore("//") }
            val lines = code.lines().count { it.isNotBlank() }
            val lambdas = Regex("->").findAll(code).count()
            assertTrue("$signature must stay a thin dispatcher ($lines lines)", lines <= maxLines)
            assertTrue("$signature lambda budget exceeded ($lambdas)", lambdas <= maxLambdas)
        }
    }
}
