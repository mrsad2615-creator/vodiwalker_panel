package com.hadaf.domain.psychometrics.math

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The projection maths behind the app's spatial graphics.
 *
 * Geometry lives in the domain, not in the UI layer, for one reason: it can be tested. A ring that
 * silently collapses to a line, a grid whose vanishing point drifts, a point drawn behind the camera —
 * all three are geometry bugs, and geometry bugs are found by assertions, not by looking at a
 * screenshot on one screen size.
 *
 * The projection is deliberately small: a rotation about Y (spin), a tilt about X, and a perspective
 * divide with the camera on the +Z axis. Everything is expressed in **ring radii**, so the same
 * numbers draw a 44 dp badge and a full-screen orbit without rescaling.
 *
 * ```
 * point on the unit circle: (cos a, 0, sin a)
 * spin about Y:              x1 =  x0·cos s + z0·sin s
 *                            z1 = −x0·sin s + z0·cos s
 * tilt about X:              y2 = −z1·sin t
 *                            z2 =  z1·cos t
 * perspective:               scale = c / (c + z2)
 * screen:                    (x1·scale, y2·scale)
 * ```
 *
 * Sources: the standard pinhole model (Hartley & Zisserman, *Multiple View Geometry*, 2004), used
 * here in its cheapest useful form because it runs inside a Canvas draw on a phone.
 */
object Orbit3D {

    /** A point projected to 2D, with the depth inputs kept so callers can sort and size by them. */
    data class Projected(
        val x: Float,
        val y: Float,
        val depth: Float,
        val scale: Float
    ) {
        /** 0 at the far edge, 1 at the near edge, for size and alpha mapping. */
        fun nearness(minScale: Float = 0.62f, maxScale: Float = 1.48f): Float =
            ((scale - minScale) / (maxScale - minScale)).coerceIn(0f, 1f)
    }

    /** A point on the ring, spun and tilted, projected with a camera at [camera] radii. */
    fun project(angleRad: Float, spinRad: Float, tiltRad: Float, camera: Float = 3.0f): Projected {
        val x0 = cos(angleRad)
        val z0 = sin(angleRad)
        val x1 = x0 * cos(spinRad) + z0 * sin(spinRad)
        val z1 = -x0 * sin(spinRad) + z0 * cos(spinRad)
        val y2 = -z1 * sin(tiltRad)
        val z2 = z1 * cos(tiltRad)
        // Camera sits at +camera on the Z axis looking towards −Z, so a point with larger z2 is
        // nearer and must be drawn larger. Writing (camera + z2) here inverts the depth cue, which is
        // exactly how a ring ends up looking inside-out.
        val denominator = (camera - z2).coerceAtLeast(0.05f)
        val scale = camera / denominator
        return Projected(x = x1 * scale, y = y2 * scale, depth = z2, scale = scale)
    }

    /**
     * A point on a floor plane seen in perspective: `x` spans −1..1 across the view, `z` is depth in
     * the same units (0 at the viewer, 1 at the horizon). Used by the search and memory fields so
     * that items placed "further away" are genuinely smaller rather than merely dimmer.
     */
    fun projectFloor(
        x: Float,
        z: Float,
        tiltRad: Float = 0.62f,
        camera: Float = 3.0f,
        groundOffset: Float = 0.9f
    ): Projected {
        val zClamped = z.coerceIn(0f, 0.92f)
        // Depth 0 is at the viewer and depth 1 near the horizon; the camera distance is fixed, so the
        // scale is a plain reciprocal and the vertical position shrinks towards the horizon line.
        // The offset is how much of the frame the plane claims vertically: 0.55 gives a distant
        // strip of ground, 0.9 gives a floor a display can actually be laid out on.
        val scale = camera / (camera + zClamped * camera)
        val tiltFactor = 0.65f + 0.35f * cos(tiltRad)
        return Projected(
            x = x * scale,
            y = (1f - zClamped) * groundOffset * tiltFactor * scale,
            depth = zClamped,
            scale = scale
        )
    }

    /** Painter's order: far first. */
    fun sortedFarToNear(points: List<Projected>): List<Projected> = points.sortedBy { it.scale }

    /** The horizontal distance traced by a full revolution; used by the preview renderer's test. */
    fun circumference(camera: Float = 3.0f, samples: Int = 360, tiltRad: Float = 0.62f): Float {
        var total = 0f
        var previous = project(0f, 0f, tiltRad, camera)
        for (index in 1..samples) {
            val angle = (2.0 * Math.PI * index / samples).toFloat()
            val current = project(angle, 0f, tiltRad, camera)
            val dx = current.x - previous.x
            val dy = current.y - previous.y
            total += sqrt(dx * dx + dy * dy)
            previous = current
        }
        return total
    }

    /**
     * Whether a point is in front of the camera. A point at or beyond the camera plane has no sensible
     * projection; callers must not draw it, and this predicate is how they check.
     */
    fun isVisible(projected: Projected): Boolean = projected.scale.isFinite() && projected.scale > 0f && projected.scale < 12f
}
