package com.dynova.media

import android.content.ContentResolver
import android.net.Uri
import com.dynova.domain.engine.MusicLoudness
import com.dynova.domain.engine.PcmWaveEqualizer
import java.io.ByteArrayOutputStream

/** File export through Android's document provider. Call from an IO dispatcher. */
object WavMasteringExport {
    fun export(
        resolver: ContentResolver,
        source: Uri,
        target: Uri,
        gains: List<Double>,
        normalize: Boolean,
        loudnessTarget: MusicLoudness.Target,
        spatialEnabled: Boolean = false,
        spatialDistance: Double = 0.0,
        spatialPan: Double = 0.0
    ): PcmWaveEqualizer.Result {
        require(source != target) { "Input and output must differ" }
        val inputBytes = resolver.openInputStream(source)?.use { input ->
            val output = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (true) {
                val count = input.read(chunk)
                if (count < 0) break
                require(output.size().toLong() + count <= PcmWaveEqualizer.MAX_BYTES) { "File too large" }
                output.write(chunk, 0, count)
            }
            output.toByteArray()
        } ?: error("Cannot open input")
        // Validation and processing complete before the output document is opened.
        val result = PcmWaveEqualizer.process(inputBytes, gains, normalize, loudnessTarget, spatialEnabled, spatialDistance, spatialPan)
        resolver.openOutputStream(target, "wt")?.use { it.write(result.bytes) } ?: error("Cannot open output")
        return result
    }
}
