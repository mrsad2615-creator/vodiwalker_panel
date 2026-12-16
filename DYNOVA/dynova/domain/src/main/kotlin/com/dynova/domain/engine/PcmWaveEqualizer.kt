package com.dynova.domain.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.roundToInt

/** Bounded, offline EQ for user-provided uncompressed PCM16 WAV data.
 * The caller owns file selection, background dispatch and output destination.
 * Chunks not containing audio are preserved byte-for-byte.
 */
object PcmWaveEqualizer {
    const val MAX_BYTES = 16 * 1024 * 1024
    data class Result(val bytes: ByteArray, val sampleRate: Int, val channels: Int, val clippedSamples: Int,
        val normalizedGainDb: Double = 0.0)

    fun process(input: ByteArray, gains: List<Double>, normalize: Boolean = false,
        loudnessTarget: MusicLoudness.Target = MusicLoudness.Target.STREAMING,
        spatialEnabled: Boolean = false, spatialDistance: Double = 0.0, spatialPan: Double = 0.0): Result {
        require(input.size in 44..MAX_BYTES) { "Unsupported WAV size" }
        val buffer = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(offset: Int, text: String) = offset >= 0 && offset + 4 <= input.size &&
            text.indices.all { input[offset + it].toInt() == text[it].code }
        require(tag(0, "RIFF") && tag(8, "WAVE")) { "Not a RIFF WAV file" }
        val riffSize = buffer.getInt(4).toLong() and 0xffffffffL
        require(riffSize >= 36 && riffSize + 8 <= input.size) { "Invalid RIFF size" }
        val end = (riffSize + 8).toInt()
        var cursor = 12
        var channels = 0
        var rate = 0
        var dataOffset = -1
        var dataSize = 0
        var formatFound = false
        while (cursor.toLong() + 8 <= end) {
            val size = buffer.getInt(cursor + 4).toLong() and 0xffffffffL
            val start = cursor.toLong() + 8
            val next = start + size + (size and 1L)
            require(next <= end && next > cursor && size <= MAX_BYTES) { "Invalid WAV chunk" }
            if (tag(cursor, "fmt ")) {
                require(!formatFound && size >= 16) { "Invalid WAV format" }
                val format = buffer.getShort((start + 0).toInt()).toInt() and 0xffff
                channels = buffer.getShort((start + 2).toInt()).toInt() and 0xffff
                rate = buffer.getInt((start + 4).toInt())
                val alignment = buffer.getShort((start + 12).toInt()).toInt() and 0xffff
                val bits = buffer.getShort((start + 14).toInt()).toInt() and 0xffff
                require(format == 1 && channels in 1..2 && rate in 8000..192000 && bits == 16 && alignment == channels * 2) {
                    "Only mono or stereo PCM16 WAV at 8–192 kHz is supported"
                }
                formatFound = true
            } else if (tag(cursor, "data")) {
                require(dataOffset < 0) { "Multiple WAV data chunks are not supported" }
                dataOffset = start.toInt(); dataSize = size.toInt()
            }
            cursor = next.toInt()
        }
        require(cursor == end && formatFound && dataOffset >= 0 && dataSize > 0 && dataSize % (channels * 2) == 0) {
            "Incomplete WAV audio"
        }
        val frames = dataSize / (channels * 2)
        val planar = List(channels) { FloatArray(frames) }
        for (frame in 0 until frames) for (channel in 0 until channels) {
            planar[channel][frame] = buffer.getShort(dataOffset + (frame * channels + channel) * 2) / 32768f
        }
        val filtered = MusicEqualizer.process(planar, rate.toDouble(), gains)
        val geo = MusicSpatial.geometry(spatialEnabled, spatialPan, spatialDistance, 1.0)
        if (spatialEnabled) {
            if (geo.gain != 1.0) for (channel in filtered) {
                for (i in channel.indices) channel[i] = (channel[i] * geo.gain).toFloat()
            }
            // Equal-power stereo balance: centre = unity gain on both channels, full-left/right
            // swings to one side at +3 dB; total power is constant across the pan range.
            if (channels == 2) {
                val p = (if (spatialPan.isFinite()) spatialPan else 0.0).coerceIn(-1.0, 1.0)
                val theta = (p + 1) / 2 * (Math.PI / 2)
                val leftGain = (sqrt(2.0) * Math.cos(theta)).toFloat()
                val rightGain = (sqrt(2.0) * Math.sin(theta)).toFloat()
                for (i in filtered[0].indices) filtered[0][i] = (filtered[0][i] * leftGain).toFloat()
                for (i in filtered[1].indices) filtered[1][i] = (filtered[1][i] * rightGain).toFloat()
            }
        }
        val gainDb = if (normalize) MusicLoudness.normalizationGainDb(MusicLoudness.measure(filtered, rate), loudnessTarget) else 0.0
        val multiplier = 10.0.pow(gainDb / 20.0)
        val out = input.copyOf()
        val writer = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        var clipped = 0
        for (frame in 0 until frames) for (channel in 0 until channels) {
            val value = filtered[channel][frame] * multiplier
            if (value < -1.0 || value > 32767.0 / 32768.0) clipped++
            val pcm = (value.coerceIn(-1.0, 32767.0 / 32768.0) * 32768.0).roundToInt().coerceIn(-32768, 32767)
            writer.putShort(dataOffset + (frame * channels + channel) * 2, pcm.toShort())
        }
        return Result(out, rate, channels, clipped, gainDb)
    }
}
