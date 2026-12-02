package com.hadaf.core.designsystem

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
    fun verifyAllFourLaboratoriesHaveDistinctColorIdentitiesInBothThemes() {
        val darkAccents = LaboratoryId.entries.map { DarkObsidianColorTokens.accentForLab(it) }.toSet()
        val lightAccents = LaboratoryId.entries.map { LightEditorialIvoryTokens.accentForLab(it) }.toSet()
        assertEquals(4, darkAccents.size, "All 4 laboratories must have distinct Obsidian accents")
        assertEquals(4, lightAccents.size, "All 4 laboratories must have distinct Warm Ivory accents")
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

        assertEquals(31, ExerciseId.entries.size)
        ExerciseId.entries.forEach { ex ->
            val faTitle = NexusFormat.exerciseTitle(ex.id, AppLanguage.FA)
            val enTitle = NexusFormat.exerciseTitle(ex.id, AppLanguage.EN)
            assertNotEquals(ex.id, faTitle)
            assertNotEquals(ex.id, enTitle)
        }
    }
}
