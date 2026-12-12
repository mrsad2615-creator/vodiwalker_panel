package com.dynova.testing

import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.engine.MusicEqualizer.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MusicEqualizerTests {
    @Test fun previewPresetsAndHalfDbQuantizationAreStable() {
        assertEquals(listOf(6.0, 3.5, 0.0, -1.0, 0.0, 1.0), MusicEqualizer.presetGains(Preset.BASS_BOOST))
        assertEquals(Preset.LOFI, MusicEqualizer.identifyPreset(listOf(3.0, 1.5, .5, -2.0, -5.0, -8.0)))
        assertEquals(Preset.CUSTOM, MusicEqualizer.identifyPreset(listOf(1.0)))
        assertEquals(12.0, MusicEqualizer.normalizeGain(200.0), 0.0)
        assertEquals(-12.0, MusicEqualizer.normalizeGain(-200.0), 0.0)
        assertEquals(-1.0, MusicEqualizer.normalizeGain(-1.25), 0.0)
        assertEquals(0.0, MusicEqualizer.normalizeGain(Double.NaN), 0.0)
    }

    @Test fun centerResponseMatchesTheSelectedBandAndFlatIsNeutral() {
        assertEquals(0.0, MusicEqualizer.responseDb(emptyList(), 1000.0, 48000.0), 1e-9)
        val gains = listOf(0.0, 0.0, 0.0, 3.0, 0.0, 0.0)
        assertEquals(3.0, MusicEqualizer.responseDb(gains, 1400.0, 48000.0), .00001)
        assertTrue(MusicEqualizer.responseDb(gains, 100.0, 48000.0) < 1.0)
    }

    @Test fun responseMatchesPreviewReferenceAtFiveFrequencies() {
        // Golden values from _a() in dynova-preview.html at 48 kHz, logarithmic 40–16000 Hz.
        val frequencies = listOf(40.0, 178.88543819998318, 800.0, 3577.7087639996635, 16000.0)
        val expected = listOf(4.169558291234945, 4.476648891341423, -.24314292847103972,
            -.05842783529905127, .44855893580460443)
        frequencies.zip(expected).forEach { (frequency, db) ->
            assertEquals(db, MusicEqualizer.responseDb(MusicEqualizer.presetGains(Preset.BASS_BOOST), frequency, 48000.0), 1e-8)
        }
    }

    @Test fun processingDoesNotMutateInputOrLeakBetweenChannels() {
        val left = FloatArray(1024).apply { this[0] = .25f }
        val right = FloatArray(1024)
        val out = MusicEqualizer.process(listOf(left, right), 48000.0, MusicEqualizer.presetGains(Preset.VOCAL))
        assertEquals(.25f, left[0], 0f)
        assertTrue(out[0].drop(1).any { abs(it) > 1e-7 })
        assertTrue(out[1].all { it == 0f })
        assertFalse(out[0] === left)
        assertTrue(out[0].all { it.isFinite() })
    }

    @Test fun flatProcessingCopiesAndUnsupportedRatesAreRejected() {
        val input = floatArrayOf(.25f, -.5f, 1f)
        val result = MusicEqualizer.process(listOf(input), 44100.0, emptyList())
        assertTrue(input.contentEquals(result.single()))
        assertFalse(input === result.single())
        var rejected = false
        try { MusicEqualizer.process(listOf(input), 4000.0, emptyList()) }
        catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }
}
