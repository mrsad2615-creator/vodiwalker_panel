package com.sukoon.dhikr.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.sukoon.dhikr.core.SukoonPalette
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cinematic atmosphere: layered depth, star dust, vignette and light pools.
 * Everything is drawn with gradients — no bitmaps, no blur dependencies.
 */
object Atmosphere {

    /** Deep sky gradient with an obsidian floor. */
    fun DrawScope.drawSky() {
        drawRect(
            Brush.verticalGradient(
                0f to SukoonPalette.MidnightBlueDeep,
                0.45f to SukoonPalette.Obsidian,
                1f to SukoonPalette.Obsidian,
            )
        )
    }

    /** Cool teal light pooling near the lower third. */
    fun DrawScope.drawPetrolPool(centerY: Float) {
        drawCircle(
            Brush.radialGradient(
                0f to SukoonPalette.PetrolTeal.copy(alpha = 0.34f),
                0.55f to SukoonPalette.PetrolMist.copy(alpha = 0.14f),
                1f to Color.Transparent,
                center = Offset(size.width / 2f, centerY),
                radius = size.width * 0.95f,
            ),
            radius = size.width * 0.95f,
            center = Offset(size.width / 2f, centerY),
        )
    }

    /** Warm amber light source behind the counter. */
    fun DrawScope.drawWarmCore(center: Offset, radius: Float, intensity: Float = 1f) {
        drawCircle(
            Brush.radialGradient(
                0f to SukoonPalette.WarmAmber.copy(alpha = 0.30f * intensity),
                0.35f to SukoonPalette.RefinedCopper.copy(alpha = 0.12f * intensity),
                1f to Color.Transparent,
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }

    /** Edge vignette for cinematic framing. */
    fun DrawScope.drawVignette() {
        val r = size.width * 1.1f
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.72f to Color.Transparent,
                1f to Color(0xE6030507),
                center = Offset(size.width / 2f, size.height * 0.46f),
                radius = r,
            ),
            radius = r,
            center = Offset(size.width / 2f, size.height * 0.46f),
        )
    }

    /** Deterministic star field (same positions every session). */
    fun DrawScope.drawStars(seed: Long = 20261223L, count: Int = 90, twinkle: Float = 0f) {
        val rnd = Random(seed)
        repeat(count) { i ->
            val x = rnd.nextFloat() * size.width
            val y = rnd.nextFloat() * size.height * 0.85f
            val base = 0.10f + rnd.nextFloat() * 0.30f
            val phase = rnd.nextFloat() * 6.28f
            val tw = if (twinkle > 0f) 0.85f + 0.15f * sin(twinkle * 1.6f + phase) else 1f
            val rad = (0.6f + rnd.nextFloat() * 1.3f) * (size.width / 1080f)
            drawCircle(SukoonPalette.Pearl.copy(alpha = base * tw), rad, Offset(x, y))
            if (i % 7 == 0) {
                drawCircle(
                    SukoonPalette.PetrolTealBright.copy(alpha = base * 0.5f * tw),
                    rad * 2.4f, Offset(x, y),
                )
            }
        }
    }
}

/**
 * A drifting particle field — cosmic dust with slow parallax motion.
 * The screen drives [tick] from a frame clock and [draw] from DrawScope.
 */
class ParticleField(
    private val count: Int = 42,
    seed: Long = 7_2026_1223L,
) {
    private class P(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var size: Float, var alpha: Float,
        var phase: Float, var warm: Boolean,
    )

    private val rnd = Random(seed)
    private val particles = ArrayList<P>(count)
    private var width = 1f
    private var height = 1f

    fun ensureSize(w: Float, h: Float) {
        if (width == w && height == h) return
        width = w; height = h
        if (particles.isEmpty()) {
            repeat(count) {
                particles.add(
                    P(
                        x = rnd.nextFloat() * w,
                        y = rnd.nextFloat() * h,
                        vx = (rnd.nextFloat() - 0.5f) * 0.12f * w / 60f,
                        vy = -(0.05f + rnd.nextFloat() * 0.16f) * h / 60f,
                        size = (1.1f + rnd.nextFloat() * 2.6f) * (w / 1080f),
                        alpha = 0.12f + rnd.nextFloat() * 0.34f,
                        phase = rnd.nextFloat() * 6.28f,
                        warm = rnd.nextFloat() < 0.22f,
                    )
                )
            }
        }
    }

    /** Advance the simulation by [dtMs]; wrap particles that leave the frame. */
    fun tick(dtMs: Float) {
        val dt = (dtMs / 16.7f).coerceIn(0.2f, 3f)
        for (p in particles) {
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.y < -20f) { p.y = height + 10f; p.x = rnd.nextFloat() * width }
            if (p.x < -20f) p.x = width + 10f
            if (p.x > width + 20f) p.x = -10f
        }
    }

    /** A gentle impulse from a counting action — pushes nearby dust outward. */
    fun impulse(center: Offset, strength: Float = 1f) {
        for (p in particles) {
            val dx = p.x - center.x
            val dy = p.y - center.y
            val d2 = dx * dx + dy * dy
            val r = width * 0.45f
            if (d2 < r * r && d2 > 1f) {
                val d = kotlin.math.sqrt(d2)
                val s = (1f - d / r) * strength * 0.9f
                p.vx += dx / d * s * (width / 1080f)
                p.vy += dy / d * s * (width / 1080f)
            }
        }
        // Dampen so the field returns to its calm drift.
        for (p in particles) {
            p.vx *= 0.55f
            p.vy = p.vy * 0.55f - 0.02f * height / 60f
        }
    }

    fun DrawScope.draw(timeSec: Float, motionReduced: Boolean) {
        ensureSize(size.width, size.height)
        for (p in particles) {
            val tw = if (motionReduced) 1f else 0.78f + 0.22f * sin(timeSec * 1.1f + p.phase)
            val a = p.alpha * tw
            val c = if (p.warm) SukoonPalette.WarmAmberBright else SukoonPalette.PearlDim
            drawCircle(c.copy(alpha = a * 0.35f), p.size * 2.6f, Offset(p.x, p.y))
            drawCircle(c.copy(alpha = a), p.size, Offset(p.x, p.y))
        }
    }
}

/** Small helper: soft glow disc used for bead halos and celebration sparks. */
fun DrawScope.drawGlow(center: Offset, radius: Float, color: Color, strength: Float) {
    drawCircle(
        Brush.radialGradient(
            0f to color.copy(alpha = 0.55f * strength),
            0.45f to color.copy(alpha = 0.18f * strength),
            1f to Color.Transparent,
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** A thin luminous arc segment (used by the counter ring glow). */
fun DrawScope.drawArcGlow(
    center: Offset,
    radius: Float,
    startAngle: Float,
    sweepAngle: Float,
    color: Color,
    strokePx: Float,
    strength: Float,
) {
    if (sweepAngle <= 0.01f) return
    drawArc(
        color = color.copy(alpha = 0.22f * strength),
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = strokePx * 2.6f),
    )
    drawArc(
        color = color.copy(alpha = 0.9f * strength),
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = strokePx),
    )
}
