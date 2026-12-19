package com.hadaf.core.designsystem.graphics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The geometry behind every HADAF graphic.
 *
 * Charts made of `drawLine` and `drawCircle` look like debug output: no curve, no
 * weight, no light. Everything here exists so a chart can have a spine — smoothed
 * paths, optical glow, specular sheen, grain, projection — and so the same maths is
 * reused by the radar, the histogram, the ladder map and the orb instead of being
 * re-derived badly in each of them.
 *
 * All helpers are pure functions over `DrawScope` or plain numbers; nothing here
 * keeps state, so they are safe to call from inside `Canvas` and from tests.
 */
object NexusGeometry {

    /** A point on a circle, angle in radians, zero at three o'clock. */
    fun polar(center: Offset, radius: Float, angle: Float): Offset =
        Offset(center.x + radius * cos(angle), center.y + radius * sin(angle))

    /** The angle that puts the first of [count] axes at twelve o'clock. */
    fun axisAngle(index: Int, count: Int): Float =
        (index.toFloat() / count.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2f

    fun lerp(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction

    fun lerpOffset(start: Offset, end: Offset, fraction: Float): Offset =
        Offset(lerp(start.x, end.x, fraction), lerp(start.y, end.y, fraction))

    /** Hermite ease; used for reveal animation so bars do not arrive on a straight line. */
    fun smoothstep(fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)

    /**
     * A curve through every point, Catmull-Rom converted to cubic Bézier.
     *
     * A polyline through noisy data reads as a mistake; a curve through the same data
     * reads as a trend. [tension] 0 gives straight segments, 1 gives a very loose curve.
     */
    fun smoothPath(points: List<Offset>, tension: Float = 0.22f): Path {
        val path = Path()
        if (points.isEmpty()) return path
        if (points.size == 1) {
            path.moveTo(points[0].x, points[0].y)
            return path
        }
        path.moveTo(points[0].x, points[0].y)
        for (index in 0 until points.size - 1) {
            val p0 = points[max(0, index - 1)]
            val p1 = points[index]
            val p2 = points[index + 1]
            val p3 = points[min(points.size - 1, index + 2)]

            val c1 = Offset(
                p1.x + (p2.x - p0.x) * tension,
                p1.y + (p2.y - p0.y) * tension
            )
            val c2 = Offset(
                p2.x - (p3.x - p1.x) * tension,
                p2.y - (p3.y - p1.y) * tension
            )
            path.cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
        }
        return path
    }

    /** Straight-edged polygon; a radar shape must not be smoothed or it lies about peaks. */
    fun polygonPath(points: List<Offset>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points[0].x, points[0].y)
        for (index in 1 until points.size) {
            path.lineTo(points[index].x, points[index].y)
        }
        path.close()
        return path
    }

    /** The same polygon with rounded shoulders, for filled areas that should feel cast. */
    fun roundedPolygonPath(points: List<Offset>, radius: Float): Path {
        if (points.size < 3) return polygonPath(points)
        val path = Path()
        points.indices.forEach { index ->
            val previous = points[(index - 1 + points.size) % points.size]
            val current = points[index]
            val next = points[(index + 1) % points.size]

            val toPrevious = normalise(previous - current)
            val toNext = normalise(next - current)
            val entry = current + toPrevious * min(radius, distance(current, previous) * 0.45f)
            val exit = current + toNext * min(radius, distance(current, next) * 0.45f)

            if (index == 0) path.moveTo(entry.x, entry.y) else path.lineTo(entry.x, entry.y)
            path.quadraticBezierTo(current.x, current.y, exit.x, exit.y)
        }
        path.close()
        return path
    }

    /** The area under a line, closed to [baselineY], ready for a gradient fill. */
    fun areaUnder(points: List<Offset>, baselineY: Float, tension: Float = 0.22f): Path {
        val area = Path()
        if (points.isEmpty()) return area
        val line = smoothPath(points, tension)
        val bounds = line.getBounds()
        area.addPath(line)
        area.lineTo(bounds.right, baselineY)
        area.lineTo(points.first().x, baselineY)
        area.close()
        return area
    }

    fun normalise(offset: Offset): Offset {
        val length = sqrt(offset.x * offset.x + offset.y * offset.y)
        if (length <= 0.0001f) return Offset.Zero
        return Offset(offset.x / length, offset.y / length)
    }

    fun distance(a: Offset, b: Offset): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Rotate a point on a sphere and project it, so the caller only sees 2D.
     *
     * [yaw] turns the sphere, [pitch] tilts it. Returns the projected position and a
     * depth in -1..1 where 1 is nearest the viewer, which is what alpha and size follow.
     */
    fun projectSphere(
        latitudeRad: Float,
        longitudeRad: Float,
        radius: Float,
        center: Offset,
        yaw: Float,
        pitch: Float,
        perspective: Float = 0.35f
    ): ProjectedSpherePoint {
        val x = cos(latitudeRad) * cos(longitudeRad)
        val y = sin(latitudeRad)
        val z = cos(latitudeRad) * sin(longitudeRad)

        val cosYaw = cos(yaw)
        val sinYaw = sin(yaw)
        val xYaw = x * cosYaw + z * sinYaw
        val zYaw = -x * sinYaw + z * cosYaw

        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)
        val yPitch = y * cosPitch - zYaw * sinPitch
        val zPitch = y * sinPitch + zYaw * cosPitch

        val scale = 1f / (1f + perspective * (1f - zPitch))
        return ProjectedSpherePoint(
            position = Offset(
                center.x + xYaw * radius * scale,
                center.y + yPitch * radius * scale
            ),
            depth = zPitch,
            scale = scale
        )
    }

    /** Depth-sorted list, far first, so occlusion looks intentional rather than random. */
    fun sortByDepth(points: List<ProjectedSpherePoint>): List<ProjectedSpherePoint> =
        points.sortedBy { it.depth }

    /** Deterministic pseudo-random in 0..1; the grain must not crawl between frames. */
    fun noise(seed: Int): Float {
        var x = seed * 374761393 + 668265263
        x = (x xor (x shr 13)) * 1274126177
        x = x xor (x shr 16)
        return (x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }

    /** Gaussian weight used by the density curve drawn over the reaction-time histogram. */
    fun gaussian(x: Float, mean: Float, sigma: Float): Float {
        val safeSigma = max(sigma, 0.0001f)
        val exponent = -((x - mean) * (x - mean)) / (2f * safeSigma * safeSigma)
        return (1f / (safeSigma * sqrt(2f * PI.toFloat()))) * kotlin.math.exp(exponent)
    }
}

/** A sphere point after rotation and perspective projection. */
data class ProjectedSpherePoint(
    val position: Offset,
    val depth: Float,
    val scale: Float
)

/**
 * Draws [path] three times with a widening translucent halo before the solid stroke.
 *
 * Layered alpha is the only glow that costs nothing at runtime: no blur pass, no
 * RenderEffect, no allocation per frame beyond the path the caller already built.
 */
fun DrawScope.drawGlowStroke(
    path: Path,
    color: Color,
    width: Float,
    haloSpread: Float = width * 1.6f,
    haloLayers: Int = 3
) {
    for (layer in haloLayers downTo 1) {
        val spread = haloSpread * (layer.toFloat() / haloLayers.toFloat())
        drawPath(
            path = path,
            color = color.copy(alpha = 0.075f * layer / haloLayers.toFloat()),
            style = Stroke(
                width = width + spread * 2f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/** A dot with a soft corona, the marker used at every data point worth pointing at. */
fun DrawScope.drawLuminousDot(
    center: Offset,
    radius: Float,
    color: Color,
    coronaScale: Float = 2.6f
) {
    drawCircle(
        color = color.copy(alpha = 0.10f),
        radius = radius * coronaScale,
        center = center
    )
    drawCircle(
        color = color.copy(alpha = 0.22f),
        radius = radius * 1.6f,
        center = center
    )
    drawCircle(color = color, radius = radius, center = center)
    drawCircle(
        color = Color.White.copy(alpha = 0.55f),
        radius = radius * 0.36f,
        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.22f)
    )
}

/** Dashed threshold line with a hairline body and a soft underglow. */
fun DrawScope.drawThresholdLine(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(strokeWidth * 3.2f, strokeWidth * 2.4f), 0f)
    drawLine(
        color = color.copy(alpha = 0.16f),
        start = start,
        end = end,
        strokeWidth = strokeWidth * 3f
    )
    drawLine(
        color = color.copy(alpha = 0.85f),
        start = start,
        end = end,
        strokeWidth = strokeWidth,
        pathEffect = dash
    )
}

/**
 * A diagonal band of light across a surface: the difference between a filled rectangle
 * and a material. Two gradients, no bitmaps.
 */
fun DrawScope.drawSpecularSheen(
    size: Size,
    cornerRadius: Float,
    intensity: Float = 1f,
    startY: Float = 0f
) {
    if (size.width <= 0f || size.height <= 0f) return
    val centre = size.width * 0.5f
    val sheen = Path().apply {
        moveTo(0f, startY + size.height * 0.02f)
        lineTo(size.width * 0.62f, startY)
        lineTo(size.width * 0.30f, startY + size.height * 0.46f)
        lineTo(0f, startY + size.height * 0.40f)
        close()
    }
    drawPath(
        path = sheen,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.10f * intensity),
                Color.White.copy(alpha = 0.015f * intensity)
            ),
            start = Offset(0f, startY),
            end = Offset(centre, startY + size.height * 0.5f)
        )
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.05f * intensity),
                Color.Transparent
            ),
            startY = startY,
            endY = startY + size.height * 0.30f
        ),
        size = size,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius)
    )
}

/**
 * Fine paper grain over a finished drawing.
 *
 * [density] is dots per thousand square dp; determinism comes from the seeded noise so
 * a static chart does not shimmer between recompositions, which is what a random grain
 * does and why random grain looks like noise rather than paper.
 */
fun DrawScope.drawGrain(
    seed: Int,
    density: Int = 900,
    color: Color = Color.Black,
    alpha: Float = 0.05f
) {
    if (size.width <= 0f || size.height <= 0f) return
    val count = (density * (size.width * size.height) / 100_000f).toInt().coerceIn(0, 2400)
    if (count <= 0) return
    for (index in 0 until count) {
        val x = NexusGeometry.noise(seed + index * 2) * size.width
        val y = NexusGeometry.noise(seed + index * 2 + 1) * size.height
        val r = 0.35f + NexusGeometry.noise(seed + index * 3) * 0.9f
        drawCircle(color = color.copy(alpha = alpha), radius = r, center = Offset(x, y))
    }
}

/** Draws a label centred on [anchor]; used by radar axes and gauge ticks. */
fun DrawScope.drawCenteredLabel(
    measurer: TextMeasurer,
    text: String,
    anchor: Offset,
    style: TextStyle
) {
    if (text.isEmpty()) return
    val layout = measurer.measure(AnnotatedString(text), style = style)
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(
            anchor.x - layout.size.width / 2f,
            anchor.y - layout.size.height / 2f
        )
    )
}

/** Draws a label with its baseline sitting on [anchorY], left-aligned at [anchorX]. */
fun DrawScope.drawInlineLabel(
    measurer: TextMeasurer,
    text: String,
    anchorX: Float,
    anchorY: Float,
    style: TextStyle
) {
    if (text.isEmpty()) return
    val layout = measurer.measure(AnnotatedString(text), style = style)
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(anchorX, anchorY - layout.size.height / 2f)
    )
}

/** Subtracts [hole] from [shape]; used for ring gauges and crest cut-outs. */
fun subtract(shape: Path, hole: Path): Path = Path.combine(PathOperation.Difference, shape, hole)

/** Convenience: absolute value without importing kotlin.math at each call site. */
fun magnitude(value: Float): Float = abs(value)

/** Convenience: 2^x, used by the particle radius falloff in the orb. */
fun falloff(exponent: Float): Float = 0.5f.pow(exponent)
