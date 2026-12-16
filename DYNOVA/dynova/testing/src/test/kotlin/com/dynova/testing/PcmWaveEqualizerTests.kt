package com.dynova.testing

import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.engine.PcmWaveEqualizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class PcmWaveEqualizerTests {
    private fun wav(channels: Int = 2, frames: Int = 64): ByteArray {
        val size = frames * channels * 2
        val b = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(channels.toShort()).putInt(48000).putInt(48000 * channels * 2)
        b.putShort((channels * 2).toShort()).putShort(16).put("data".toByteArray()).putInt(size)
        repeat(frames * channels) { b.putShort(if (it == 0) 16000 else 0) }
        return b.array()
    }

    @Test fun flatCopyPreservesAllBytesAndDoesNotMutateInput() {
        val source = wav()
        val before = source.copyOf()
        val output = PcmWaveEqualizer.process(source, emptyList())
        assertTrue(source.contentEquals(before))
        assertTrue(source.contentEquals(output.bytes))
        assertFalse(source === output.bytes)
        assertEquals(48000, output.sampleRate)
        assertEquals(2, output.channels)
        assertEquals(0, output.clippedSamples)
    }

    @Test fun boostedSignalChangesOnlyTheAudioChunk() {
        val source = wav()
        val output = PcmWaveEqualizer.process(source, MusicEqualizer.presetGains(MusicEqualizer.Preset.BASS_BOOST))
        assertTrue(source.copyOfRange(0, 44).contentEquals(output.bytes.copyOfRange(0, 44)))
        assertFalse(source.contentEquals(output.bytes))
        val decoded = ByteBuffer.wrap(output.bytes).order(ByteOrder.LITTLE_ENDIAN)
        repeat(64) { assertEquals(0, decoded.getShort(44 + (it * 2 + 1) * 2).toInt()) }
    }

    @Test fun loudnessProcessingChangesRealPcmAndKeepsRiffIntact() {
        val rate = 48000
        val source = wav(channels = 1, frames = rate)
        val buffer = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN)
        repeat(rate) { frame -> buffer.putShort(44 + frame * 2, (3276 * sin(2 * PI * 440 * frame / rate)).toInt().toShort()) }
        val output = PcmWaveEqualizer.process(source, emptyList(), normalize = true)
        assertTrue(output.normalizedGainDb > 7.0 && output.normalizedGainDb < 8.5)
        assertTrue(source.copyOfRange(0, 44).contentEquals(output.bytes.copyOfRange(0, 44)))
        assertFalse(source.contentEquals(output.bytes))
        assertEquals(0, output.clippedSamples)
    }

    @Test fun previewDistanceAttenuationAppliesToWavAndCanBeDisabled() {
        val source = wav(channels = 1, frames = 64)
        val original = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN).getShort(44).toInt()
        val processed = PcmWaveEqualizer.process(source, emptyList(), spatialEnabled = true, spatialDistance = 1.0)
        val sample = ByteBuffer.wrap(processed.bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(44).toInt()
        assertEquals((original * .4255).toInt(), sample)
        val disabled = PcmWaveEqualizer.process(source, emptyList(), spatialEnabled = false, spatialDistance = 1.0)
        assertTrue(source.contentEquals(disabled.bytes))
    }

    @Test fun rejectsTruncationUnsupportedFormatsAndOversizedChunks() {
        fun rejected(input: ByteArray): Boolean = try { PcmWaveEqualizer.process(input, emptyList()); false }
            catch (_: IllegalArgumentException) { true }
        assertTrue(rejected(byteArrayOf(1, 2, 3)))
        val truncated = wav().copyOf(50)
        assertTrue(rejected(truncated))
        val unsupported = wav(); ByteBuffer.wrap(unsupported).order(ByteOrder.LITTLE_ENDIAN).putShort(20, 3)
        assertTrue(rejected(unsupported))
        val malformed = wav(); ByteBuffer.wrap(malformed).order(ByteOrder.LITTLE_ENDIAN).putInt(40, Int.MAX_VALUE)
        assertTrue(rejected(malformed))
    }
}
