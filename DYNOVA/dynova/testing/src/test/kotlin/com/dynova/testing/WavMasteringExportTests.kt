package com.dynova.testing

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.engine.MusicLoudness
import com.dynova.media.WavMasteringExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WavMasteringExportTests {
    @Test fun readsProcessesAndWritesFilesThroughContentResolverWithoutOverwritingSource() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(ctx.cacheDir, "wav-mastering-test").apply { mkdirs() }
        val source = File(dir, "source.wav")
        val target = File(dir, "output.wav")
        try {
            val rate = 48000
            val byteCount = rate * 2
            val b = ByteBuffer.allocate(44 + byteCount).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + byteCount).put("WAVEfmt ".toByteArray())
            b.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
            b.putShort(2).putShort(16).put("data".toByteArray()).putInt(byteCount)
            repeat(rate) { b.putShort((3276 * sin(2 * PI * 440 * it / rate)).toInt().toShort()) }
            source.writeBytes(b.array())
            val before = source.readBytes()
            val result = WavMasteringExport.export(ctx.contentResolver, Uri.fromFile(source), Uri.fromFile(target),
                MusicEqualizer.presetGains(MusicEqualizer.Preset.VOCAL), true, MusicLoudness.Target.STREAMING)
            assertTrue(source.readBytes().contentEquals(before))
            assertTrue(target.readBytes().contentEquals(result.bytes))
            assertFalse(before.contentEquals(target.readBytes()))
            assertEquals(rate, result.sampleRate)
            val old = source.readBytes()
            var rejected = false
            try { WavMasteringExport.export(ctx.contentResolver, Uri.fromFile(source), Uri.fromFile(source), emptyList(), false, MusicLoudness.Target.STREAMING) }
            catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
            assertTrue(old.contentEquals(source.readBytes()))
        } finally { source.delete(); target.delete(); dir.delete() }
    }

    @Test fun invalidInputDoesNotTouchDestination() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val source = File(ctx.cacheDir, "invalid.wav").apply { writeText("not a wav") }
        val target = File(ctx.cacheDir, "preserve.wav").apply { writeText("existing") }
        try {
            try { WavMasteringExport.export(ctx.contentResolver, Uri.fromFile(source), Uri.fromFile(target), emptyList(), true, MusicLoudness.Target.STREAMING) }
            catch (_: IllegalArgumentException) { }
            assertEquals("existing", target.readText())
        } finally { source.delete(); target.delete() }
    }
}
