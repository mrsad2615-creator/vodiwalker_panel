package com.sukoon.dhikr.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.sukoon.dhikr.core.BeadStyle
import com.sukoon.dhikr.core.SukoonPalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * The SUKOON digital tasbih: luminous three-dimensional pearls along a
 * naturally curved strand, with depth, specular light and a living glow.
 *
 * The strand is an elliptical arc tilted like a held prayer-bead loop; beads
 * vary in scale with depth and the active bead radiates warm amber light.
 */
object BeadRenderer {

    /** Per-style material colors: body, shadow tint, rim, highlight, glow. */
    data class BeadMaterial(
        val bodyLight: Color,
        val bodyMid: Color,
        val bodyDeep: Color,
        val rim: Color,
        val specular: Color,
        val glow: Color,
    )

    fun material(style: BeadStyle): BeadMaterial = when (style) {
        BeadStyle.PEARL -> BeadMaterial(
            bodyLight = Color(0xFFF7F2E9),
            bodyMid = Color(0xFFD8D0C2),
            bodyDeep = Color(0xFF8E8677),
            rim = SukoonPalette.RefinedCopper,
            specular = Color(0xFFFFFDF7),
            glow = SukoonPalette.WarmAmberBright,
        )
        BeadStyle.AMBER -> BeadMaterial(
            bodyLight = Color(0xFFF2C177),
            bodyMid = Color(0xFFCE9247),
            bodyDeep = Color(0xFF7E5522),
            rim = Color(0xFFE8A33D),
            specular = Color(0xFFFFF1D6),
            glow = SukoonPalette.WarmAmber,
        )
        BeadStyle.TEAL -> BeadMaterial(
            bodyLight = Color(0xFF9FD3D6),
            bodyMid = Color(0xFF4E8F94),
            bodyDeep = Color(0xFF22505A),
            rim = Color(0xFF6FB3B8),
            specular = Color(0xFFE4F6F7),
            glow = Color(0xFF7FD1D6),
        )
    }

    /**
     * Positions along a tilted elliptical arc, like a bead loop seen at an
     * angle. [t] runs 0..1 along the arc; [swing] animates the strand when the
     * user counts (a soft advance of the beads).
     */
    fun beadCenter(
        arc: ArcGeometry,
        index: Int,
        total: Int,
        swing: Float,
    ): Offset {
        val t = (index.toFloat() / (total - 1).coerceAtLeast(1)) - swing * (1f / total)
        val angle = arc.startAngleRad + t * arc.sweepRad
        return Offset(
            arc.center.x + arc.radiusX * cos(angle),
            arc.center.y + arc.radiusY * sin(angle),
        )
    }

    data class ArcGeometry(
        val center: Offset,
        val radiusX: Float,
        val radiusY: Float,
        val startAngleRad: Float,
        val sweepRad: Float,
    )

    /** Depth factor 0.72..1.0 — beads toward the viewer are larger. */
    fun depthScale(index: Int, total: Int): Float {
        val t = index.toFloat() / (total - 1).coerceAtLeast(1)
        // Parabolic depth across the strand: middle beads are closest.
        val d = 1f - (t - 0.5f) * (t - 0.5f) * 1.15f
        return 0.74f + 0.26f * d
    }

    /**
     * Draws one pearl: contact shadow, deep body, mid body, rim light,
     * specular highlight. [glowStrength] 0..1 adds the active-bead halo.
     */
    fun DrawScope.drawBead(
        center: Offset,
        radius: Float,
        material: BeadMaterial,
        glowStrength: Float,
        active: Boolean,
    ) {
        // Contact shadow
        drawCircle(
            Brush.radialGradient(
                0f to Color(0x6603060A),
                1f to Color.Transparent,
                center = Offset(center.x, center.y + radius * 0.92f),
                radius = radius * 1.25f,
            ),
            radius = radius * 1.25f,
            center = Offset(center.x, center.y + radius * 0.92f),
        )
        // Outer halo for the active bead
        if (glowStrength > 0.01f) {
            drawGlow(center, radius * 2.9f, material.glow, glowStrength)
            drawGlow(center, radius * 1.7f, material.glow, glowStrength * 0.9f)
        }
        // Body base
        drawCircle(
            Brush.radialGradient(
                0f to material.bodyMid,
                1f to material.bodyDeep,
                center = Offset(center.x - radius * 0.32f, center.y - radius * 0.36f),
                radius = radius * 1.22f,
            ),
            radius = radius,
            center = center,
        )
        // Upper-left warm bounce
        drawCircle(
            Brush.radialGradient(
                0f to material.bodyLight.copy(alpha = 0.92f),
                0.55f to material.bodyLight.copy(alpha = 0.25f),
                1f to Color.Transparent,
                center = Offset(center.x - radius * 0.30f, center.y - radius * 0.34f),
                radius = radius * 0.85f,
            ),
            radius = radius,
            center = center,
        )
        // Rim light along the lower-right edge
        drawArc(
            color = material.rim.copy(alpha = 0.55f),
            startAngle = -22f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = radius * 0.12f, cap = StrokeCap.Round),
        )
        // Specular highlight
        drawCircle(
            Brush.radialGradient(
                0f to material.specular.copy(alpha = 0.95f),
                1f to Color.Transparent,
                center = Offset(center.x - radius * 0.36f, center.y - radius * 0.42f),
                radius = radius * 0.34f,
            ),
            radius = radius * 0.34f,
            center = Offset(center.x - radius * 0.36f, center.y - radius * 0.42f),
        )
        // Tiny secondary reflection for realism
        drawCircle(
            material.specular.copy(alpha = 0.22f),
            radius * 0.10f,
            Offset(center.x + radius * 0.34f, center.y + radius * 0.30f),
        )
        if (active) {
            drawCircle(
                material.glow.copy(alpha = 0.30f + 0.25f * glowStrength),
                radius = radius * 1.06f,
                center = center,
                style = Stroke(width = radius * 0.10f),
            )
        }
    }

    /** The strand thread — a faint metallic filament behind the beads. */
    fun DrawScope.drawStrand(arc: ArcGeometry, color: Color) {
        val steps = 64
        var prev: Offset? = null
        for (i in 0..steps) {
            val angle = arc.startAngleRad + (i.toFloat() / steps) * arc.sweepRad
            val p = Offset(
                arc.center.x + arc.radiusX * cos(angle),
                arc.center.y + arc.radiusY * sin(angle),
            )
            prev?.let {
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(color.copy(alpha = 0.05f), color.copy(alpha = 0.22f), color.copy(alpha = 0.05f)),
                        start = it,
                        end = p,
                    ),
                    start = it,
                    end = p,
                    strokeWidth = 2.2f,
                )
            }
            prev = p
        }
    }
}

/**
 * The premium central counting element: a luminous progress ring around the
 * live count, with a travelling light head and completion bloom.
 */
object CounterDial {

    fun DrawScope.drawRing(
        center: Offset,
        radius: Float,
        progress: Float,
        accent: Color,
        base: Color,
        glowBoost: Float = 0f,
    ) {
        val stroke = radius * 0.045f
        // Base ring
        drawCircle(base.copy(alpha = 0.5f), radius, center, style = Stroke(width = stroke))
        // Progress arc (starts at top, clockwise)
        val sweep = 360f * progress.coerceIn(0f, 1f)
        drawArcGlow(
            center = center,
            radius = radius,
            startAngle = -90f,
            sweepAngle = sweep,
            color = accent,
            strokePx = stroke,
            strength = (0.85f + glowBoost).coerceIn(0f, 1.4f),
        )
        // Travelling head
        if (progress > 0.001f && progress < 0.999f) {
            val a = Math.toRadians((-90.0 + sweep))
            val head = Offset(
                center.x + radius * cos(a).toFloat(),
                center.y + radius * sin(a).toFloat(),
            )
            drawGlow(head, radius * 0.16f, accent, 1f)
            drawCircle(Color(0xFFFFF6E2), stroke * 0.9f, head)
        }
        // Inner ambience
        drawGlow(center, radius * 1.02f, accent, 0.10f + glowBoost * 0.12f)
    }
}

/** Celebration: an expanding ring of warm sparks on target completion. */
class CelebrationBurst {
    private class Spark(var angle: Float, var dist: Float, var speed: Float, var life: Float)

    private val sparks = ArrayList<Spark>()
    private var active = false

    fun fire(count: Int = 26) {
        sparks.clear()
        val rnd = kotlin.random.Random(4242)
        repeat(count) {
            sparks.add(
                Spark(
                    angle = rnd.nextFloat() * 6.283f,
                    dist = 0.12f + rnd.nextFloat() * 0.1f,
                    speed = 0.011f + rnd.nextFloat() * 0.018f,
                    life = 1f,
                )
            )
        }
        active = true
    }

    fun tick(dtMs: Float) {
        if (!active) return
        val dt = dtMs / 16.7f
        var alive = false
        for (s in sparks) {
            s.dist += s.speed * dt
            s.life -= 0.016f * dt
            if (s.life > 0f) alive = true
        }
        active = alive
    }

    val isActive: Boolean get() = active

    fun DrawScope.draw(center: Offset, baseRadius: Float, color: Color) {
        if (!active) return
        for (s in sparks) {
            if (s.life <= 0f) continue
            val p = Offset(
                center.x + cos(s.angle) * baseRadius * (1f + s.dist * 6f),
                center.y + sin(s.angle) * baseRadius * (1f + s.dist * 6f),
            )
            val a = s.life * s.life
            drawGlow(p, baseRadius * 0.10f, color, a)
            drawCircle(Color(0xFFFFF3DC).copy(alpha = a * 0.9f), baseRadius * 0.018f, p)
        }
    }
}
