package com.hadaf.core.designsystem

import androidx.compose.ui.graphics.Color
import com.hadaf.core.designsystem.synesthetics.ProceduralWaveformSynthesizer
import com.hadaf.core.designsystem.synesthetics.SynestheticCue
import com.hadaf.core.designsystem.theme.DarkObsidianColorTokens
import com.hadaf.core.designsystem.theme.LightEditorialIvoryTokens
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesignSystemMathTest {

    private fun relativeLuminance(c: Color): Double {
        fun ch(v: Float): Double {
            val d = v.toDouble().coerceIn(0.0, 1.0)
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun wcagContrast(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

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
    fun verifyObsidianAndWarmIvoryThemesMeetAccessibilityContrast() {
        val obsidianPrimaryContrast = wcagContrast(
            DarkObsidianColorTokens.inkPrimary,
            DarkObsidianColorTokens.canvasPrimary
        )
        val ivoryPrimaryContrast = wcagContrast(
            LightEditorialIvoryTokens.inkPrimary,
            LightEditorialIvoryTokens.canvasPrimary
        )
        assertTrue(obsidianPrimaryContrast >= 12.0, "Obsidian primary contrast too low: $obsidianPrimaryContrast")
        assertTrue(ivoryPrimaryContrast >= 11.0, "Ivory primary contrast too low: $ivoryPrimaryContrast")

        val obsidianSecondaryContrast = wcagContrast(
            DarkObsidianColorTokens.inkSecondary,
            DarkObsidianColorTokens.surfaceElevated
        )
        val ivorySecondaryContrast = wcagContrast(
            LightEditorialIvoryTokens.inkSecondary,
            LightEditorialIvoryTokens.surfaceElevated
        )
        assertTrue(obsidianSecondaryContrast >= 5.5, "Obsidian secondary contrast too low: $obsidianSecondaryContrast")
        assertTrue(ivorySecondaryContrast >= 5.5, "Ivory secondary contrast too low: $ivorySecondaryContrast")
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
