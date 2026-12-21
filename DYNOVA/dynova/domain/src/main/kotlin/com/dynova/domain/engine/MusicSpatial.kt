package com.dynova.domain.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Preview spatial geometry. The preview's offline WAV path applies distance gain;
 * panning, reflection and delay are part of its separate live audio graph. */
object MusicSpatial {
    data class Geometry(val left: Double, val right: Double, val gain: Double,
        val delayMs: Double, val reflectionGain: Double)

    fun geometry(enabled: Boolean, pan: Double, distance: Double, width: Double): Geometry {
        if (!enabled) return Geometry(sqrt(.5), sqrt(.5), 1.0, 0.0, 0.0)
        val p = (if (pan.isFinite()) pan else 0.0).coerceIn(-1.0, 1.0)
        val d = (if (distance.isFinite()) distance else 0.0).coerceIn(0.0, 1.0)
        val w = (if (width.isFinite()) width else 1.0).coerceIn(0.0, 1.0)
        val theta = (p + 1) / 2 * (PI / 2)
        val left = cos(theta); val right = sin(theta)
        val mid = .5 * sqrt(left * left + right * right)
        val l = w * left + (1 - w) * mid
        val r = w * right + (1 - w) * mid
        val magnitude = sqrt(l * l + r * r).takeIf { it > 0 } ?: 1.0
        fun round(value: Double, scale: Double) = floor(value * scale + .5) / scale
        return Geometry(round(l / magnitude, 10000.0), round(r / magnitude, 10000.0),
            round(1 / (1 + 1.35 * d), 10000.0), round(4 + 18 * d, 10.0),
            round(.22 * (1 - .55 * d) * (1 - d), 10000.0))
    }
}
