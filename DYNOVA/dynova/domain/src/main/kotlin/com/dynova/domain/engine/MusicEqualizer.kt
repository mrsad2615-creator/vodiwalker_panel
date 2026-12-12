package com.dynova.domain.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** Six-band peak equalizer shared by the approved preview's audio-master model.
 *
 * This is PCM processing for audio the app can actually access. It does not claim to
 * affect another application's MediaSession, whose PCM/session id is not exposed by
 * MediaController. Connecting it to a player/export flow is a separate responsibility.
 */
object MusicEqualizer {
    data class Band(val id: String, val frequencyHz: Double, val q: Double)
    enum class Preset { FLAT, BASS_BOOST, VOCAL, CLUB, LOFI, NIGHT, CUSTOM }
    data class Coefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    val bands = listOf(
        Band("low", 60.0, .85), Band("lowmid", 170.0, 1.0),
        Band("mid", 480.0, .9), Band("uppermid", 1400.0, .9),
        Band("presence", 4200.0, .85), Band("air", 11000.0, .75)
    )
    private val presets = mapOf(
        Preset.FLAT to listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        Preset.BASS_BOOST to listOf(6.0, 3.5, 0.0, -1.0, 0.0, 1.0),
        Preset.VOCAL to listOf(-2.0, -1.0, 1.0, 3.0, 4.5, 2.0),
        Preset.CLUB to listOf(4.5, 2.0, 0.0, -1.5, 1.0, 2.5),
        Preset.LOFI to listOf(3.0, 1.5, .5, -2.0, -5.0, -8.0),
        Preset.NIGHT to listOf(-3.0, -1.0, 0.0, 1.5, 2.0, 1.0)
    )

    /** Same half-dB quantization and bounds as the browser preview. */
    fun normalizeGain(value: Double): Double =
        if (!value.isFinite()) 0.0 else (floor(value / .5 + .5) * .5).coerceIn(-12.0, 12.0)

    fun normalizeGains(values: List<Double>): List<Double> =
        bands.indices.map { normalizeGain(values.getOrElse(it) { 0.0 }) }

    fun presetGains(preset: Preset): List<Double> = (presets[preset] ?: presets.getValue(Preset.FLAT)).toList()

    fun identifyPreset(values: List<Double>): Preset {
        val normalized = normalizeGains(values)
        return presets.entries.firstOrNull { it.value == normalized }?.key ?: Preset.CUSTOM
    }

    fun coefficients(band: Band, gainDb: Double, sampleRate: Double): Coefficients? {
        val gain = normalizeGain(gainDb)
        if (!sampleRate.isFinite() || sampleRate < 8000.0 || gain == 0.0 ||
            !band.frequencyHz.isFinite() || band.frequencyHz <= 0.0 || !band.q.isFinite()) return null
        val omega = 2.0 * PI * band.frequencyHz.coerceAtMost(sampleRate * .47) / sampleRate
        val alpha = sin(omega) / (2.0 * band.q.coerceAtLeast(.2))
        val a = 10.0.pow(gain / 40.0)
        val a0 = 1.0 + alpha / a
        return Coefficients((1.0 + alpha * a) / a0, -2.0 * cos(omega) / a0,
            (1.0 - alpha * a) / a0, -2.0 * cos(omega) / a0, (1.0 - alpha / a) / a0)
    }

    /** Frequency response in dB, with the same magnitude floor as the preview. */
    fun responseDb(values: List<Double>, frequencyHz: Double, sampleRate: Double): Double {
        require(sampleRate.isFinite() && sampleRate >= 8000.0)
        require(frequencyHz.isFinite() && frequencyHz >= 0.0 && frequencyHz <= sampleRate / 2.0)
        val omega = 2.0 * PI * frequencyHz / sampleRate
        val c = cos(omega); val c2 = cos(2.0 * omega)
        val s = sin(omega); val s2 = sin(2.0 * omega)
        return bands.zip(normalizeGains(values)).sumOf { (band, gain) ->
            val f = coefficients(band, gain, sampleRate) ?: return@sumOf 0.0
            val numerator = hypot(f.b0 + f.b1 * c + f.b2 * c2, -(f.b1 * s + f.b2 * s2))
            val denominator = hypot(1.0 + f.a1 * c + f.a2 * c2, -(f.a1 * s + f.a2 * s2))
            20.0 * log10((numerator / denominator.coerceAtLeast(1e-9)).coerceAtLeast(1e-6))
        }
    }

    /** Process independent planar PCM channels without mutating the caller's buffers.
     * No hard clip is applied: the caller must supply a limiter or appropriate headroom.
     */
    fun process(channels: List<FloatArray>, sampleRate: Double, values: List<Double>): List<FloatArray> {
        require(sampleRate.isFinite() && sampleRate >= 8000.0)
        val filters = bands.zip(normalizeGains(values)).mapNotNull { (b, g) -> coefficients(b, g, sampleRate) }
        return channels.map { channel ->
            val output = channel.copyOf()
            for (i in output.indices) if (!output[i].isFinite()) output[i] = 0f
            for (f in filters) {
                var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
                for (i in output.indices) {
                    val x = output[i].toDouble().let { if (it.isFinite()) it else 0.0 }
                    val y = f.b0 * x + f.b1 * x1 + f.b2 * x2 - f.a1 * y1 - f.a2 * y2
                    x2 = x1; x1 = x; y2 = y1; y1 = y
                    output[i] = y.toFloat()
                }
            }
            output
        }
    }
}
