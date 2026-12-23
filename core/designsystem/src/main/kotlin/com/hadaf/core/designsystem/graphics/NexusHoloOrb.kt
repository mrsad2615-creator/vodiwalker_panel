package com.hadaf.core.designsystem.graphics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The observatory: a sphere with a real wireframe and real depth.
 *
 * This is not a spinning circle with dots on it. The meridian and parallel lines are
 * points on a sphere, rotated by yaw and pitch, projected with perspective, split into
 * front and back halves and drawn in depth order, so the back of the sphere is visibly
 * behind it. Satellites orbit the same sphere and are sorted by the same depth, which is
 * why they pass behind the equator instead of sliding over it.
 *
 * The rotation is slow on purpose — about one turn every 40 seconds — because this sits
 * behind body copy and a faster object would compete with reading.
 */
@Composable
fun NexusHoloOrb(
    accentColor: Color,
    modifier: Modifier = Modifier,
    progress: Float = 0.62f,
    particleCount: Int = 54,
    radiusFraction: Float = 0.36f
) {
    val colors = NexusTheme.colors
    val phase by rememberInfiniteTransition(label = "orbPhase").animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 40_000, easing = LinearEasing)
        ),
        label = "orbYaw"
    )
    val breathe by rememberInfiniteTransition(label = "orbBreath").animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_200, easing = LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "orbBreathScale"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = minOf(size.width, size.height) * radiusFraction.coerceIn(0.12f, 0.46f) * breathe
        if (baseRadius <= 4f) return@Canvas

        drawOrbAura(center, baseRadius, accentColor)
        drawOrbSphere(center, baseRadius, accentColor, colors.canvasPrimary)
        drawOrbWireframe(center, baseRadius, accentColor, yaw = phase, pitch = 0.38f)
        drawOrbSatellites(center, baseRadius * 1.34f, accentColor, phase, particleCount)
        drawOrbSpecular(center, baseRadius, accentColor)
        drawOrbCore(center, baseRadius, accentColor, progress)
    }
}

/** The halo outside the sphere: the light a glass object throws onto the paper behind it. */
private fun DrawScope.drawOrbAura(center: Offset, radius: Float, accent: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = 0.26f),
                accent.copy(alpha = 0.10f),
                Color.Transparent
            ),
            center = center,
            radius = radius * 2.05f
        ),
        radius = radius * 2.05f,
        center = center
    )
    for (ring in 1..3) {
        drawCircle(
            color = accent.copy(alpha = 0.10f / ring),
            radius = radius * (1.18f + ring * 0.16f),
            center = center,
            style = Stroke(width = 1f)
        )
    }
}

/** Body of the sphere: a lit gradient plus the shadow crescent that makes it a ball. */
private fun DrawScope.drawOrbSphere(
    center: Offset,
    radius: Float,
    accent: Color,
    backdrop: Color
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = 0.62f),
                accent.copy(alpha = 0.34f),
                accent.copy(alpha = 0.12f),
                backdrop.copy(alpha = 0.88f)
            ),
            center = Offset(center.x - radius * 0.30f, center.y - radius * 0.34f),
            radius = radius * 1.28f
        ),
        radius = radius,
        center = center
    )
    // A terminator: the far side of the ball is not the near side, and the eye needs
    // the falloff to believe the depth the wireframe is drawing.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                Color.Transparent,
                Color.Black.copy(alpha = 0.34f)
            ),
            center = Offset(center.x + radius * 0.30f, center.y + radius * 0.34f),
            radius = radius * 1.12f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.26f)
            ),
            center = Offset(center.x + radius * 0.42f, center.y + radius * 0.46f),
            radius = radius * 1.15f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = accent.copy(alpha = 0.30f),
        radius = radius,
        center = center,
        style = Stroke(width = radius * 0.035f)
    )
}

/**
 * Latitude and longitude lines, projected and depth-split.
 *
 * A point belongs to the "front" half when its projected depth is positive. Drawing the
 * back segments at a third of the alpha is what gives the object volume without a shader.
 */
private fun DrawScope.drawOrbWireframe(
    center: Offset,
    radius: Float,
    accent: Color,
    yaw: Float,
    pitch: Float
) {
    fun sampleRing(latitudeRad: Float, steps: Int): List<ProjectedSpherePoint> {
        // steps + 1 closes the loop: the last sample is the first longitude again, so the
        // ring joins without a gap where it passes its own start.
        return (0..steps).map { step ->
            val longitude = (step.toFloat() / steps) * 2f * PI.toFloat()
            NexusGeometry.projectSphere(
                latitudeRad = latitudeRad,
                longitudeRad = longitude,
                radius = radius,
                center = center,
                yaw = yaw,
                pitch = pitch
            )
        }
    }

    fun sampleMeridian(longitudeRad: Float, steps: Int): List<ProjectedSpherePoint> =
        (0..steps).map { step ->
            val latitude = -PI.toFloat() / 2f + (step.toFloat() / steps) * PI.toFloat()
            NexusGeometry.projectSphere(
                latitudeRad = latitude,
                longitudeRad = longitudeRad,
                radius = radius,
                center = center,
                yaw = yaw,
                pitch = pitch
            )
        }

    val parallels = listOf(-60f, -40f, -20f, 0f, 20f, 40f, 60f)
    parallels.forEach { degrees ->
        val latitude = Math.toRadians(degrees.toDouble()).toFloat()
        drawDepthSplitPolyline(
            samples = sampleRing(latitude, steps = 72),
            accent = accent,
            frontAlpha = if (degrees == 0f) 0.62f else 0.44f,
            backAlpha = if (degrees == 0f) 0.24f else 0.13f,
            frontWidth = radius * 0.016f,
            backWidth = radius * 0.011f
        )
    }

    val meridianCount = 10
    for (meridian in 0 until meridianCount) {
        val longitude = meridian.toFloat() / meridianCount.toFloat() * 2f * PI.toFloat()
        drawDepthSplitPolyline(
            samples = sampleMeridian(longitude, steps = 48),
            accent = accent,
            frontAlpha = 0.34f,
            backAlpha = 0.11f,
            frontWidth = radius * 0.014f,
            backWidth = radius * 0.010f
        )
    }
}

/**
 * One ring of the wireframe, drawn as several polylines instead of one.
 *
 * The first version collected the front-facing samples into a single path, which
 * connected the two ends of the visible half with a straight chord across the face of
 * the sphere — the mesh looked scratched rather than spherical. The run is now broken
 * wherever the surface passes behind the silhouette, so every stroke is a real arc.
 */
private fun DrawScope.drawDepthSplitPolyline(
    samples: List<ProjectedSpherePoint>,
    accent: Color,
    frontAlpha: Float,
    backAlpha: Float,
    frontWidth: Float,
    backWidth: Float
) {
    if (samples.size < 2) return
    var isFront = samples.first().depth >= 0f
    var path = Path()
    var started = false

    fun flush() {
        if (started) {
            drawPath(
                path = path,
                color = accent.copy(alpha = if (isFront) frontAlpha else backAlpha),
                style = Stroke(
                    width = if (isFront) frontWidth else backWidth,
                    cap = StrokeCap.Round
                )
            )
        }
        path = Path()
        started = false
    }

    samples.forEach { sample ->
        val sampleFront = sample.depth >= 0f
        if (sampleFront != isFront) {
            if (started) {
                path.lineTo(sample.position.x, sample.position.y)
                flush()
            }
            isFront = sampleFront
            path.moveTo(sample.position.x, sample.position.y)
            started = true
        } else {
            if (!started) {
                path.moveTo(sample.position.x, sample.position.y)
                started = true
            } else {
                path.lineTo(sample.position.x, sample.position.y)
            }
        }
    }
    flush()
}

/** Satellites on their own orbits, sorted far to near so occlusion is honest. */
private fun DrawScope.drawOrbSatellites(
    center: Offset,
    orbitRadius: Float,
    accent: Color,
    phase: Float,
    particleCount: Int
) {
    val satellites = (0 until particleCount).map { index ->
        val seed = NexusGeometry.noise(index * 7 + 13)
        val latitude = (seed - 0.5f) * PI.toFloat() * 0.86f
        val longitudeBase = NexusGeometry.noise(index * 31 + 5) * 2f * PI.toFloat()
        val speed = 0.35f + NexusGeometry.noise(index * 17 + 3) * 0.9f
        NexusGeometry.projectSphere(
            latitudeRad = latitude,
            longitudeRad = longitudeBase + phase * speed,
            radius = orbitRadius,
            center = center,
            yaw = phase * 0.35f,
            pitch = 0.30f
        ) to index
    }.sortedBy { it.first.depth }

    satellites.forEach { (point, index) ->
        val depth01 = (point.depth + 1f) / 2f
        val dotRadius = (0.9f + depth01 * 2.4f) * (size.minDimension / 260f).coerceAtLeast(0.6f)
        val alpha = 0.18f + depth01 * 0.72f
        val tint = if (index % 7 == 0) Color.White.copy(alpha = alpha * 0.9f) else accent.copy(alpha = alpha)
        drawCircle(color = tint, radius = dotRadius, center = point.position)
        if (depth01 > 0.86f) {
            drawCircle(
                color = tint.copy(alpha = 0.18f),
                radius = dotRadius * 2.6f,
                center = point.position
            )
        }
    }
}

/** Two highlights: a soft window on the upper left and a hard grain of light on the rim. */
private fun DrawScope.drawOrbSpecular(center: Offset, radius: Float, accent: Color) {
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.30f),
                Color.White.copy(alpha = 0.04f),
                Color.Transparent
            ),
            center = Offset(center.x - radius * 0.34f, center.y - radius * 0.42f),
            radius = radius * 0.62f
        ),
        topLeft = Offset(center.x - radius * 0.78f, center.y - radius * 0.86f),
        size = Size(radius * 0.94f, radius * 0.62f)
    )
    rotate(degrees = -28f, pivot = center) {
        drawArc(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.42f),
                    Color.Transparent
                ),
                center = center
            ),
            startAngle = 200f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.995f, center.y - radius * 0.995f),
            size = Size(radius * 1.99f, radius * 1.99f),
            style = Stroke(width = radius * 0.05f, cap = StrokeCap.Round)
        )
    }
    drawArc(
        color = accent.copy(alpha = 0.55f),
        startAngle = 24f,
        sweepAngle = 58f,
        useCenter = false,
        topLeft = Offset(center.x - radius * 0.99f, center.y - radius * 0.99f),
        size = Size(radius * 1.98f, radius * 1.98f),
        style = Stroke(width = radius * 0.022f, cap = StrokeCap.Round)
    )
}

/** The measurable core: a bright disc whose size is the caller's [progress]. */
private fun DrawScope.drawOrbCore(center: Offset, radius: Float, accent: Color, progress: Float) {
    val filled = NexusGeometry.clamp01(progress)
    val coreRadius = radius * (0.16f + 0.22f * filled)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f),
                accent.copy(alpha = 0.45f),
                Color.Transparent
            ),
            center = center,
            radius = coreRadius * 2.4f
        ),
        radius = coreRadius * 2.4f,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.55f),
        radius = coreRadius * 0.34f,
        center = center
    )
    drawArc(
        color = Color.White.copy(alpha = 0.35f),
        startAngle = 0f,
        sweepAngle = 360f * filled,
        useCenter = false,
        topLeft = Offset(center.x - coreRadius * 1.7f, center.y - coreRadius * 1.7f),
        size = Size(coreRadius * 3.4f, coreRadius * 3.4f),
        style = Stroke(width = 1.4f)
    )
}

/**
 * A constellation backdrop for empty states and hero shelves.
 *
 * Stars are placed by the deterministic noise, then a few of them are linked into a
 * constellation by nearest-neighbour walking. It is the cheapest way to make an empty
 * panel feel like a sky instead of a blank.
 */
@Composable
fun NexusConstellationBackdrop(
    accentColor: Color,
    modifier: Modifier = Modifier,
    starCount: Int = 46,
    constellationLinks: Int = 9
) {
    val colors = NexusTheme.colors
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing)
        ),
        label = "starDrift"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 16f || size.height <= 16f) return@Canvas
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.72f, size.height * 0.28f),
                radius = maxOf(size.width, size.height) * 0.75f
            )
        )
        drawGrain(seed = 41, density = 700, color = colors.inkPrimary, alpha = 0.03f)

        val stars = (0 until starCount).map { index ->
            val x = NexusGeometry.noise(index * 3 + 1) * size.width
            val y = NexusGeometry.noise(index * 5 + 2) * size.height
            val radiusPx = (0.7f + NexusGeometry.noise(index * 11 + 7) * 1.7f)
            val twinkle = 0.35f + 0.55f * kotlin.math.abs(
                sin((drift * 2f * PI.toFloat()) + index.toFloat())
            )
            Triple(Offset(x, y), radiusPx, twinkle)
        }

        stars.forEach { (position, radiusPx, twinkle) ->
            drawCircle(
                color = colors.inkSecondary.copy(alpha = 0.10f + 0.22f * twinkle),
                radius = radiusPx * 2.6f,
                center = position
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.20f + 0.42f * twinkle),
                radius = radiusPx,
                center = position
            )
        }

        val links = stars.take(constellationLinks + 1)
        for (index in 0 until links.lastIndex) {
            val start = links[index].first
            val end = links[index + 1].first
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.30f),
                        accentColor.copy(alpha = 0.06f)
                    ),
                    start = start,
                    end = end
                ),
                start = start,
                end = end,
                strokeWidth = 1f
            )
        }
    }
}

/** A recessed plate for charts: the surface every graphic in the app sits on. */
@Composable
fun NexusChartPlate(
    accentColor: Color,
    modifier: Modifier = Modifier,
    cornerRadiusDp: Int = 18,
    seed: Int = 7,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = NexusTheme.colors
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawChartPlate(
                cornerRadius = cornerRadiusDp.dp.toPx(),
                plateColor = colors.surfaceRecessed,
                rimColor = accentColor,
                seed = seed
            )
        }
        content()
    }
}
