package com.dynova.testing

import com.dynova.domain.engine.MusicLoudness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MusicLoudnessTests {
    @Test fun matchesPreviewMonoLoudnessAndGain() {
        val sampleRate = 48000
        val samples = FloatArray(sampleRate * 2) { (.1 * sin(2 * PI * 440 * it / sampleRate)).toFloat() }
        val result = MusicLoudness.measure(listOf(samples), sampleRate)
        assertEquals(-23.7, result.integratedLufs, .001)
        assertEquals(-20.0, result.peakDb, .001)
        assertEquals(17, result.blocks)
        assertEquals(7.7, MusicLoudness.normalizationGainDb(result, MusicLoudness.Target.STREAMING), .001)
    }

    @Test fun stereoDoesNotCancelOppositePolarityAndSilenceIsNotBoosted() {
        val sampleRate = 48000
        val a = FloatArray(sampleRate) { (.1 * sin(2 * PI * 440 * it / sampleRate)).toFloat() }
        val b = FloatArray(a.size) { -a[it] }
        val mono = MusicLoudness.measure(listOf(a), sampleRate)
        val stereo = MusicLoudness.measure(listOf(a, b), sampleRate)
        assertEquals(3.0, stereo.integratedLufs - mono.integratedLufs, .2)
        val silence = MusicLoudness.measure(listOf(FloatArray(sampleRate)), sampleRate)
        assertTrue(silence.integratedLufs.isInfinite())
        assertEquals(0.0, MusicLoudness.normalizationGainDb(silence, MusicLoudness.Target.CLUB), 0.0)
    }

    @Test fun limitsExcessiveGainAndDoesNotBoostVeryShortAudio() {
        val sampleRate = 48000
        val quiet = FloatArray(sampleRate) { (.001 * sin(2 * PI * 440 * it / sampleRate)).toFloat() }
        val measured = MusicLoudness.measure(listOf(quiet), sampleRate)
        assertEquals(12.0, MusicLoudness.normalizationGainDb(measured, MusicLoudness.Target.STREAMING), 0.0)
        val short = MusicLoudness.measure(listOf(floatArrayOf(.2f, -.2f)), sampleRate)
        assertEquals(0, short.blocks)
        assertEquals(0.0, MusicLoudness.normalizationGainDb(short, MusicLoudness.Target.STREAMING), 0.0)
    }
}
