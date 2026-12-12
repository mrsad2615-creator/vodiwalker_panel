package com.dynova.domain.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/** Gated K-weighted loudness used by the preview's offline audio master.
 * For stereo WAV, independent weighted channel energies are summed (no anti-phase
 * cancellation). This is integrated loudness, not a true-peak measurement.
 */
object MusicLoudness {
    enum class Target(val lufs: Double) { QUIET(-20.0), STREAMING(-16.0), CLUB(-11.0) }
    data class Measurement(val integratedLufs: Double, val peakDb: Double, val blocks: Int)
    private data class Filter(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)
    private const val OFFSET = -.691

    private fun filters(sampleRate: Double): Pair<Filter, Filter> {
        val f = 1681.974450955533
        val gain = 3.999843853973347
        val q = .7071752369554196
        val k = tan(PI * f / sampleRate)
        val v = 10.0.pow(gain / 20.0)
        val vb = v.pow(.4996667741545416)
        val denominator = 1 + k / q + k * k
        val pre = Filter((v + vb * k / q + k * k) / denominator,
            2 * (k * k - v) / denominator, (v - vb * k / q + k * k) / denominator,
            2 * (k * k - 1) / denominator, (1 - k / q + k * k) / denominator)
        val rlbK = tan(PI * 38.13547087602444 / sampleRate)
        val rlbQ = .5003270373238773
        val d = 1 + rlbK / rlbQ + rlbK * rlbK
        val rlb = Filter(1 / d, -2 / d, 1 / d, 2 * (rlbK * rlbK - 1) / d,
            (1 - rlbK / rlbQ + rlbK * rlbK) / d)
        return pre to rlb
    }

    fun measure(channels: List<FloatArray>, sampleRate: Int): Measurement {
        require(sampleRate in 8000..192000 && channels.size in 1..2)
        require(channels.map { it.size }.distinct().size == 1)
        val frames = channels.first().size
        if (frames == 0) return Measurement(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, 0)
        val (pre, rlb) = filters(sampleRate.toDouble())
        val x1 = DoubleArray(channels.size); val x2 = DoubleArray(channels.size)
        val y1 = DoubleArray(channels.size); val y2 = DoubleArray(channels.size)
        val z1 = DoubleArray(channels.size); val z2 = DoubleArray(channels.size)
        val w1 = DoubleArray(channels.size); val w2 = DoubleArray(channels.size)
        val block = (sampleRate * .4).roundToInt().coerceAtLeast(64)
        val hop = (block / 4).coerceAtLeast(1)
        val ring = DoubleArray(block)
        var running = 0.0
        var peak = 0.0
        val blocks = ArrayList<Double>()
        for (i in 0 until frames) {
            var energy = 0.0
            for (c in channels.indices) {
                val raw = channels[c][i].toDouble().let { if (it.isFinite()) it else 0.0 }
                peak = maxOf(peak, abs(raw))
                val first = pre.b0 * raw + pre.b1 * x1[c] + pre.b2 * x2[c] - pre.a1 * y1[c] - pre.a2 * y2[c]
                x2[c] = x1[c]; x1[c] = raw; y2[c] = y1[c]; y1[c] = first
                // The preview stores each filter stage in Float32Array.
                val intermediate = first.toFloat().toDouble()
                val second = rlb.b0 * intermediate + rlb.b1 * z1[c] + rlb.b2 * z2[c] - rlb.a1 * w1[c] - rlb.a2 * w2[c]
                z2[c] = z1[c]; z1[c] = intermediate; w2[c] = w1[c]; w1[c] = second
                val weighted = second.toFloat().toDouble()
                energy += weighted * weighted
            }
            val index = i % block
            running += energy - ring[index]
            ring[index] = energy
            if (i + 1 >= block && (i + 1 - block) % hop == 0) blocks.add((running / block).coerceAtLeast(0.0))
        }
        fun lufs(energy: Double): Double = if (energy > 0.0) OFFSET + 10 * log10(energy) else Double.NEGATIVE_INFINITY
        val absolute = blocks.filter { lufs(it) > -70.0 }
        val preliminary = if (absolute.isNotEmpty()) lufs(absolute.average()) else Double.NEGATIVE_INFINITY
        val gated = absolute.filter { lufs(it) > preliminary - 10.0 }.ifEmpty { absolute }
        val integrated = if (gated.isNotEmpty()) lufs(gated.average()) else Double.NEGATIVE_INFINITY
        // Browser preview rounds metrics to one decimal before applying normalization.
        fun tenth(value: Double) = if (value.isFinite()) floor(value * 10.0 + .5) / 10.0 else value
        return Measurement(tenth(integrated), tenth(20 * log10(peak.coerceAtLeast(1e-6))), gated.size)
    }

    fun normalizationGainDb(measurement: Measurement, target: Target): Double {
        if (!measurement.integratedLufs.isFinite()) return 0.0
        val desired = floor((target.lufs - measurement.integratedLufs) * 10.0 + .5) / 10.0
        return minOf(desired, -1.0 - measurement.peakDb).coerceIn(-12.0, 12.0)
    }
}
