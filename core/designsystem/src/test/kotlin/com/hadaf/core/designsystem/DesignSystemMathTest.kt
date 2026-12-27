package com.hadaf.core.designsystem

import com.hadaf.core.designsystem.synesthetics.ProceduralWaveformSynthesizer
import com.hadaf.core.designsystem.synesthetics.SynestheticCue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesignSystemMathTest {

    @Test
    fun verifyProceduralAcousticWaveformsAreFiniteAndBounded() {
        SynestheticCue.entries.forEach { cue ->
            val pcm = ProceduralWaveformSynthesizer.synthesizePcm16Mono(cue, masterGain = 0.85f)
            assertTrue(pcm.size > 400, "Waveform too short for $cue")
            val peak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
            assertTrue(peak > 1000, "Silent waveform generated for $cue")
        }
        val muted = ProceduralWaveformSynthesizer.synthesizePcm16Mono(
            SynestheticCue.VISION_CRYSTALLINE_LOCK,
            masterGain = 0.0f
        )
        assertEquals(0, muted.maxOf { kotlin.math.abs(it.toInt()) })
    }
}
