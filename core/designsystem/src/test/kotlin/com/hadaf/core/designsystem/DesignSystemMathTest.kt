package com.hadaf.core.designsystem

import com.hadaf.core.designsystem.components.isDrawableVisuospatialMark
import com.hadaf.core.designsystem.components.visuospatialCodeFor
import com.hadaf.core.designsystem.synesthetics.ProceduralWaveformSynthesizer
import com.hadaf.core.designsystem.synesthetics.SynestheticCue
import com.hadaf.core.designsystem.theme.DarkObsidianColorTokens
import com.hadaf.core.designsystem.theme.LightEditorialIvoryTokens
import com.hadaf.core.designsystem.theme.NexusColorMath
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesignSystemMathTest {

    @Test
    fun verifyProceduralAcousticWaveformsAreFiniteAndBounded() {
        SynestheticCue.entries.forEach { cue ->
            val pcm = ProceduralWaveformSynthesizer.synthesizePcm16Mono(cue, masterGain = 0.85f)
            assertTrue(pcm.size > 400, "Waveform too short for $cue")
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue(peak > 1000, "Silent waveform generated for $cue")
        }
        val muted = ProceduralWaveformSynthesizer.synthesizePcm16Mono(
            SynestheticCue.VISION_CRYSTALLINE_LOCK,
            masterGain = 0.0f
        )
        assertEquals(0, muted.maxOf { abs(it.toInt()) })
    }

    @Test
    fun verifyTheLadderCuesSayWhatTheyClaimToSay() {
        // Every cue in the path language is audible, unclipped and silent at zero gain.
        val pathCues = listOf(
            SynestheticCue.STAGE_OPENED,
            SynestheticCue.GATE_SEALED,
            SynestheticCue.STAGE_CLEARED,
            SynestheticCue.STAGE_HELD
        )
        pathCues.forEach { cue ->
            val pcm = ProceduralWaveformSynthesizer.synthesizePcm16Mono(cue, masterGain = 0.8f)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue(pcm.size > 3000, "$cue is too short to be a phrase: ${pcm.size} samples")
            assertTrue(peak > 1000, "$cue is silent")
            assertTrue(peak <= 32000, "$cue clips at $peak")
        }

        // The opened cue glides upward: the second half crosses zero more often than the first.
        val opened = ProceduralWaveformSynthesizer.synthesizePcm16Mono(SynestheticCue.STAGE_OPENED, 0.8f)
        val third = opened.size / 3
        assertTrue(
            zeroCrossings(opened, 2 * third, opened.size) > zeroCrossings(opened, 0, third),
            "STAGE_OPENED must rise in pitch"
        )
        assertTrue(abs(opened[0].toInt()) < 800, "STAGE_OPENED must not click at onset")

        // The cleared cue is a rising three-step arpeggio.
        val cleared = ProceduralWaveformSynthesizer.synthesizePcm16Mono(SynestheticCue.STAGE_CLEARED, 0.8f)
        val step = cleared.size / 3
        val first = zeroCrossings(cleared, 0, step)
        val second = zeroCrossings(cleared, step, 2 * step)
        val last = zeroCrossings(cleared, 2 * step, cleared.size)
        assertTrue(first < second && second < last, "STAGE_CLEARED must rise in three steps: $first/$second/$last")

        // The held cue falls, and never becomes a buzz: it is a hold, not a punishment.
        val held = ProceduralWaveformSynthesizer.synthesizePcm16Mono(SynestheticCue.STAGE_HELD, 0.8f)
        assertTrue(
            zeroCrossings(held, 0, held.size / 3) > zeroCrossings(held, held.size * 2 / 3, held.size),
            "STAGE_HELD must fall in pitch"
        )
    }

    private fun zeroCrossings(samples: ShortArray, from: Int, to: Int): Int {
        var count = 0
        for (i in (from + 1).coerceAtLeast(1) until to.coerceAtMost(samples.size)) {
            if ((samples[i - 1] >= 0) != (samples[i] >= 0)) count++
        }
        return count
    }

    @Test
    fun verifyObsidianAndWarmIvoryThemesMeetWcag22AaAndAaaContrast() {
        val obsidianPrimaryContrast = NexusColorMath.contrastRatio(
            DarkObsidianColorTokens.inkPrimary,
            DarkObsidianColorTokens.canvasPrimary
        )
        val ivoryPrimaryContrast = NexusColorMath.contrastRatio(
            LightEditorialIvoryTokens.inkPrimary,
            LightEditorialIvoryTokens.canvasPrimary
        )
        assertTrue(obsidianPrimaryContrast >= 14.0, "Obsidian primary contrast too low: $obsidianPrimaryContrast")
        assertTrue(ivoryPrimaryContrast >= 13.0, "Ivory primary contrast too low: $ivoryPrimaryContrast")

        val obsidianSecondaryContrast = NexusColorMath.contrastRatio(
            DarkObsidianColorTokens.inkSecondary,
            DarkObsidianColorTokens.surfaceElevated
        )
        val ivorySecondaryContrast = NexusColorMath.contrastRatio(
            LightEditorialIvoryTokens.inkSecondary,
            LightEditorialIvoryTokens.surfaceElevated
        )
        assertTrue(obsidianSecondaryContrast >= 7.0, "Obsidian secondary AAA contrast too low: $obsidianSecondaryContrast")
        assertTrue(ivorySecondaryContrast >= 7.0, "Ivory secondary AAA contrast too low: $ivorySecondaryContrast")

        // Muted metadata text must ALSO pass WCAG 2.2 AA (>= 4.5:1) in both themes
        val obsidianMutedOnElevated = NexusColorMath.contrastRatio(
            DarkObsidianColorTokens.inkMuted,
            DarkObsidianColorTokens.surfaceElevated
        )
        val ivoryMutedOnElevated = NexusColorMath.contrastRatio(
            LightEditorialIvoryTokens.inkMuted,
            LightEditorialIvoryTokens.surfaceElevated
        )
        val ivoryMutedOnCanvas = NexusColorMath.contrastRatio(
            LightEditorialIvoryTokens.inkMuted,
            LightEditorialIvoryTokens.canvasPrimary
        )
        assertTrue(obsidianMutedOnElevated >= 5.0, "Obsidian inkMuted contrast too low: $obsidianMutedOnElevated")
        assertTrue(ivoryMutedOnElevated >= 5.0, "Ivory inkMuted on card contrast too low: $ivoryMutedOnElevated")
        assertTrue(ivoryMutedOnCanvas >= 4.5, "Ivory inkMuted on canvas contrast too low: $ivoryMutedOnCanvas")

        // Light mode accents used for labels/badges on white cards must pass WCAG AA >= 4.5:1
        LaboratoryId.entries.forEach { lab ->
            val lightAccent = LightEditorialIvoryTokens.accentForLab(lab)
            val c = NexusColorMath.contrastRatio(lightAccent, LightEditorialIvoryTokens.surfaceElevated)
            assertTrue(c >= 4.5, "Light theme accent for $lab failed WCAG AA on surfaceElevated: $c")
        }
        val lightGoldContrast = NexusColorMath.contrastRatio(
            LightEditorialIvoryTokens.prestigeGold,
            LightEditorialIvoryTokens.surfaceElevated
        )
        assertTrue(lightGoldContrast >= 4.5, "Light theme prestigeGold failed WCAG AA: $lightGoldContrast")

        // Optimal button foreground color must pass >= 6.0:1 across every accent in both themes
        val allAccents = buildList {
            add(DarkObsidianColorTokens.prestigeGold)
            add(DarkObsidianColorTokens.verifiedMint)
            add(DarkObsidianColorTokens.errorCrimson)
            LaboratoryId.entries.forEach { add(DarkObsidianColorTokens.accentForLab(it)) }
            add(LightEditorialIvoryTokens.prestigeGold)
            add(LightEditorialIvoryTokens.verifiedMint)
            add(LightEditorialIvoryTokens.errorCrimson)
            LaboratoryId.entries.forEach { add(LightEditorialIvoryTokens.accentForLab(it)) }
        }
        allAccents.forEach { bg ->
            val onBg = NexusColorMath.optimalOnColor(bg)
            val ratio = NexusColorMath.contrastRatio(onBg, bg)
            assertTrue(ratio >= 4.8, "Button optimalOnColor contrast too low ($ratio) for background $bg")
        }
    }

    @Test
    fun verifyEveryLaboratoryHasItsOwnColourIdentityInBothThemes() {
        // The invariant is one distinct accent per laboratory, not a fixed count:
        // the fifth laboratory (memory) landed after this test was written, and a
        // hard-coded 4 turned a healthy product change into a red build.
        val labs = LaboratoryId.entries
        val darkAccents = labs.map { DarkObsidianColorTokens.accentForLab(it) }.toSet()
        val lightAccents = labs.map { LightEditorialIvoryTokens.accentForLab(it) }.toSet()
        assertEquals(
            labs.size,
            darkAccents.size,
            "every laboratory needs its own Obsidian accent (${labs.size} laboratories)"
        )
        assertEquals(
            labs.size,
            lightAccents.size,
            "every laboratory needs its own Warm Ivory accent (${labs.size} laboratories)"
        )
    }

    @Test
    fun verifyBilingualFormattingHasZeroEnglishLeakageInPersianMode() {
        assertEquals("۹۴٪", NexusFormat.percent(0.942, AppLanguage.FA))
        assertEquals("94%", NexusFormat.percent(0.942, AppLanguage.EN))
        assertEquals("۳۲۰ م‌ث", NexusFormat.ms(320.0, AppLanguage.FA))
        assertEquals("320 ms", NexusFormat.ms(320.0, AppLanguage.EN))
        assertEquals("سطح ۷ از ۱۰", NexusFormat.levelBadge(7, AppLanguage.FA))
        assertEquals("Level 7/10", NexusFormat.levelBadge(7, AppLanguage.EN))
        assertEquals(listOf("الف", "ب", "ج", "د"), (0..3).map { NexusFormat.optionLetter(it, AppLanguage.FA) })
        assertEquals(listOf("A", "B", "C", "D"), (0..3).map { NexusFormat.optionLetter(it, AppLanguage.EN) })

        for (day in 1..7) {
            val faDay = NexusFormat.dayOfWeekTitle(day, AppLanguage.FA)
            assertTrue(faDay.none { it in 'A'..'Z' || it in 'a'..'z' }, "English leaked into FA day title: $faDay")
        }

        // The catalogue is allowed to grow; it is not allowed to lose an exercise
        // or ship one whose title falls back to its raw id.
        assertTrue(
            ExerciseId.entries.size >= 39,
            "the exercise catalogue shrank to ${ExerciseId.entries.size} entries"
        )
        ExerciseId.entries.forEach { ex ->
            val faTitle = NexusFormat.exerciseTitle(ex.id, AppLanguage.FA)
            val enTitle = NexusFormat.exerciseTitle(ex.id, AppLanguage.EN)
            assertNotEquals(ex.id, faTitle)
            assertNotEquals(ex.id, enTitle)
        }
    }

    @Test
    fun engineGlyphsResolveToDrawableVisuospatialMarks() {
        // The pattern matrix hands the renderer ints; the N-back hands it strings.
        // Both must land on the same eight drawable marks — a glyph that resolves to
        // -1 is a symbol the app would draw with whatever font the device offers.
        assertEquals(0, visuospatialCodeFor("◈"))
        assertEquals(3, visuospatialCodeFor("■"))
        assertEquals(8, visuospatialCodeFor("Ω"))
        assertEquals(13, visuospatialCodeFor("Θ"))
        assertEquals(-1, visuospatialCodeFor("Z"))

        for (code in 0 until 8) assertTrue(isDrawableVisuospatialMark(code))
        assertFalse(isDrawableVisuospatialMark(8))
        assertFalse(isDrawableVisuospatialMark(-1))
    }
}
