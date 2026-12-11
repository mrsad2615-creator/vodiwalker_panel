package com.dynova.domain.model

import kotlin.math.PI
import kotlin.math.sin

/** A finite decorative accent; it never carries information needed to understand an activity. */
data class CompactArrivalFrame(val center: Float, val spread: Float, val alpha: Float)

/** All coordinates are fractions of the capsule width. The effect is transparent at both ends. */
fun compactArrivalFrame(category: ActivityVisualCategory?, progress: Float): CompactArrivalFrame {
    val t = progress.coerceIn(0f, 1f)
    val (spread, cadence, reverse) = when (category) {
        ActivityVisualCategory.MUSIC -> Triple(.16f, 2f, false)
        ActivityVisualCategory.CALL -> Triple(.10f, 1f, false)
        ActivityVisualCategory.NOTIFICATION -> Triple(.09f, 1.5f, true)
        ActivityVisualCategory.BATTERY -> Triple(.13f, 2f, true)
        ActivityVisualCategory.TIMER -> Triple(.08f, 1f, true)
        else -> Triple(.11f, 1f, false)
    }
    val travel = if (reverse) 1f - t else t
    val envelope = sin(PI.toFloat() * t).coerceAtLeast(0f)
    val modulation = .82f + .18f * sin(PI.toFloat() * 2f * cadence * t)
    return CompactArrivalFrame(.12f + .76f * travel, spread, .42f * envelope * modulation)
}
