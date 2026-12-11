package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.math.SpatialStage3D
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A holographic instrument: a wireframe sphere whose meridians turn, with one arc of light that says
 * how full the thing is.
 *
 * This replaces a percentage printed above a progress bar. The bar is honest and forgettable; the
 * sphere is honest *and* legible as an object, which matters because the number it carries — a
 * composite readiness score — is the one number a person will look at first and trust longest.
 *
 * What keeps it from becoming a toy:
 * - **The wireframe is the data's frame, not decoration.** Latitudes and meridians are drawn with
 *   depth-shaded alpha so the front hemisphere reads nearer; the back is dimmed, not hidden, because
 *   a sphere with its back erased is a circle.
 * - **The arc is the value.** It runs along the equator from −90° to the angle the value implies, so
 *   "half full" is a half-lit ring seen at an angle — a shape, not a length.
 * - **Nothing spins during a measurement.** [MotionBudget] freezes the sphere at a fixed angle; the
 *   arc keeps its position, because the arc is information and the spin is not.
 * - **The breath is slow.** Ambient light pulses at 6.4 s or slower: Apple's HIG names ~0.2 Hz (one
 *   cycle per five seconds) as the frequency people are most sensitive to, and a "breathing" halo at
 *   exactly that rate is a comfort hazard rather than a mood.
 *
 * Sources
 * - Apple, *HIG — Motion*: avoid sustained oscillation around 0.2 Hz; keep motion out of the
 *   periphery; let people cancel motion.
 * - Material 3 motion specs: ambient motion on effects (opacity), never on spatial layout.
 * - Willenskomer (2017): *dimensionality* — a rotating frame gives the eye a spatial model for a
 *   number that would otherwise be flat.
 */
@Composable
fun HoloOrbDeck(
    value01: Float,
    label: BilingualText,
    modifier: Modifier = Modifier,
    sublabel: BilingualText? = null,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    diameter: Dp = 208.dp,
    measurementRunning: Boolean = false,
    meridians: Int = 8,
    latitudes: Int = 5
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    val clamped = value01.coerceIn(0f, 1f)

    val rotation: Float = if (budget.ambientAllowed) {
        val transition = rememberInfiniteTransition(label = "orb-spin")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                // 24 s per revolution: ~0.04 Hz, two orders of magnitude below the sensitive band.
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb-angle"
        )
        value
    } else {
        22f
    }

    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.40f
            val centre = Offset(size.width / 2f, size.height / 2f)
            drawHalo(centre, radius, accentColor)
            drawLimb(centre, radius, accentColor, colors.inkMuted)
            drawHoloSphere(
                centre = centre,
                radius = radius,
                yawDeg = rotation,
                meridians = meridians,
                latitudes = latitudes,
                accentColor = accentColor,
                mutedColor = colors.inkMuted
            )
            drawValueArc(
                centre = centre,
                radius = radius,
                yawDeg = rotation,
                value01 = clamped,
                accentColor = accentColor
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = NexusFormat.decimal(clamped * 100.0, 0, lang),
                style = NexusTheme.typography.editorialDisplay,
                color = colors.inkPrimary
            )
            Text(
                text = label.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accentColor
            )
            sublabel?.let {
                Text(
                    text = it.resolve(lang),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
            }
        }
    }
}

/**
 * How far the globe is tipped back, in radians (~22°).
 *
 * A sphere whose grid is drawn in the camera plane projects its equator onto a single horizontal
 * line: the value ring collapses into a ruler lying across the numbers. Tipping the whole globe back
 * turns that ring into an ellipse, which is the only way a flat screen can say "this is a ring seen at
 * an angle" — and it also gives the poles somewhere to go.
 */
private const val ORB_CAMERA: Float = 4.2f

/**
 * Perspective normalisation.
 *
 * `project` divides by (camera − z), so a point near the limb lands 1.03× further out than a point on
 * the sphere's nearest point — the wireframe then balloons past the circle it is supposed to fill.
 * The exact limb scale of a unit sphere is camera / sqrt(camera² − 1); dividing by it pins the widest
 * point of the wireframe to exactly [radius] and lets the front hemisphere bulge inward from there,
 * which is the difference between perspective that reads as curvature and perspective that reads as a
 * bug. (For camera 4.2 the factor is 1.0296, so the normalisation is 0.9712.)
 */
private const val ORB_NORM: Float = sqrt(ORB_CAMERA * ORB_CAMERA - 1f) / ORB_CAMERA

private fun orbProject(x: Float, y: Float, z: Float): SpatialStage3D.Projected {
    val projected = SpatialStage3D.project(x, y, z, camera = ORB_CAMERA)
    return projected.copy(x = projected.x * ORB_NORM, y = projected.y * ORB_NORM)
}

private const val ORB_TILT_RAD: Float = 0.385f
private val ORB_TILT_SIN: Float = sin(ORB_TILT_RAD)
private val ORB_TILT_COS: Float = cos(ORB_TILT_RAD)

private fun DrawScope.drawHalo(centre: Offset, radius: Float, tint: Color) {
    // Three concentric fills instead of a radial gradient: a gradient over a large area is the one
    // thing on this screen that could drop a frame, and at these alphas nobody can tell the difference.
    repeat(3) { ring ->
        val spread = radius * (1.55f - ring * 0.18f)
        drawCircle(
            color = tint.copy(alpha = 0.035f + ring * 0.012f),
            radius = spread,
            center = centre
        )
    }
}

/**
 * The silhouette.
 *
 * A globe drawn only from meridians looks like a basket: the eye needs the limb (the edge of the
 * sphere as seen from the camera) to resolve it into a solid, so the limb is drawn once, very faintly,
 * as a plain circle at exactly the radius the grid is normalised to.
 */
private fun DrawScope.drawLimb(centre: Offset, radius: Float, tint: Color, muted: Color) {
    drawCircle(color = tint.copy(alpha = 0.16f), radius = radius, center = centre, style = Stroke(width = 1.4f))
    drawCircle(color = muted.copy(alpha = 0.06f), radius = radius * 1.16f, center = centre, style = Stroke(width = 1f))
}

private fun DrawScope.drawHoloSphere(
    centre: Offset,
    radius: Float,
    yawDeg: Float,
    meridians: Int,
    latitudes: Int,
    accentColor: Color,
    mutedColor: Color
) {
    val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()

    // Meridians: great circles through the poles. Each is sampled in depth so every segment can be
    // shaded by how close to the camera it is — the whole reason the sphere reads as a sphere.
    repeat(meridians) { index ->
        val longitude = yawRad + index * (Math.PI.toFloat() * 2f / meridians)
        var previous: Offset? = null
        var previousDepth = 0f
        var step = 0
        while (step <= 24) {
            val phi = -Math.PI.toFloat() / 2f + step * (Math.PI.toFloat() / 24f)
            val x = cos(phi) * sin(longitude)
            val y = sin(phi)
            val z = cos(phi) * cos(longitude)
            val tiltedY = y * ORB_TILT_COS - z * ORB_TILT_SIN
            val tiltedZ = y * ORB_TILT_SIN + z * ORB_TILT_COS
            val projected = SpatialStage3D.project(x, tiltedY, tiltedZ)
            val point = Offset(
                centre.x + projected.x * radius,
                centre.y + projected.y * radius
            )
            previous?.let { start ->
                val depth = (previousDepth + projected.depth) * 0.5f
                val alpha = if (depth >= 0f) 0.20f + 0.16f * depth else 0.10f + 0.08f * (depth + 1f)
                drawLine(
                    color = (if (depth >= 0f) accentColor else mutedColor).copy(alpha = alpha),
                    start = start,
                    end = point,
                    strokeWidth = if (depth >= 0f) 1.2f else 1f
                )
            }
            previous = point
            previousDepth = projected.depth
            step++
        }
    }

    // Latitudes: smaller and smaller circles as they approach the poles.
    repeat(latitudes) { band ->
        val phi = -Math.PI.toFloat() / 2f + (band + 1) * (Math.PI.toFloat() / (latitudes + 1))
        val ringRadius = cos(phi)
        val y = sin(phi)
        var previous: Offset? = null
        var previousDepth = 0f
        var step = 0
        while (step <= 36) {
            val theta = step * (Math.PI.toFloat() * 2f / 36f)
            val x = cos(theta) * ringRadius
            val z = sin(theta) * ringRadius
            val tiltedY = y * ORB_TILT_COS - z * ORB_TILT_SIN
            val tiltedZ = y * ORB_TILT_SIN + z * ORB_TILT_COS
            val projected = orbProject(x, tiltedY, tiltedZ)
            val point = Offset(
                centre.x + projected.x * radius,
                centre.y + projected.y * radius
            )
            previous?.let { start ->
                val depth = (previousDepth + projected.depth) * 0.5f
                val alpha = if (depth >= 0f) 0.16f + 0.14f * depth else 0.08f + 0.06f * (depth + 1f)
                drawLine(
                    color = (if (depth >= 0f) accentColor else mutedColor).copy(alpha = alpha),
                    start = start,
                    end = point,
                    strokeWidth = 1f
                )
            }
            previous = point
            previousDepth = projected.depth
            step++
        }
    }

    // The equator is the value's track, so it gets a slightly stronger line even before the arc.
    var previous: Offset? = null
    var step = 0
    while (step <= 48) {
        val theta = Math.PI.toFloat() * 2f * step / 48f
        val projected = orbProject(cos(theta), -sin(theta) * ORB_TILT_SIN, sin(theta) * ORB_TILT_COS)
        val point = Offset(centre.x + projected.x * radius, centre.y + projected.y * radius)
        previous?.let { start ->
            drawLine(
                color = accentColor.copy(alpha = 0.18f),
                start = start,
                end = point,
                strokeWidth = 1f
            )
        }
        previous = point
        step++
    }
}

private fun DrawScope.drawValueArc(
    centre: Offset,
    radius: Float,
    yawDeg: Float,
    value01: Float,
    accentColor: Color
) {
    if (value01 <= 0f) return
    val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
    val sweep = Math.PI.toFloat() * 2f * value01
    var previous: Offset? = null
    var previousDepth = 0f
    var step = 0
    val steps = (36 * value01).toInt().coerceAtLeast(6)
    while (step <= steps) {
        val theta = -Math.PI.toFloat() / 2f + sweep * step / steps
        val x = cos(theta)
        val z = sin(theta)
        // The arc lies just outside the sphere's surface, so it never hides behind a meridian.
        val spinX = x * cos(yawRad) + z * sin(yawRad)
        val spinZ = -x * sin(yawRad) + z * cos(yawRad)
        val projected = orbProject(spinX * 1.04f,
            -spinZ * ORB_TILT_SIN * 1.04f,
            spinZ * ORB_TILT_COS * 1.04f)
        val point = Offset(centre.x + projected.x * radius, centre.y + projected.y * radius)
        previous?.let { start ->
            val depth = (previousDepth + projected.depth) * 0.5f
            // Behind the sphere the arc is dimmer but never gone: the value must stay readable at
            // every spin angle, which is the difference between an instrument and a decoration.
            val alpha = if (depth >= 0f) 0.95f else 0.34f
            drawLine(
                color = accentColor.copy(alpha = alpha),
                start = start,
                end = point,
                strokeWidth = if (depth >= 0f) 3f else 2f,
                cap = StrokeCap.Round
            )
        }
        previous = point
        previousDepth = projected.depth
        step++
    }
}

/**
 * The orb's caption line: what the number is, and what it is not.
 *
 * A composite score is the easiest thing in this app to over-read, so the caption states the sample
 * it rests on rather than leaving the reader to assume it is a verdict.
 */
@Composable
fun HoloOrbCaption(
    sessions: Int,
    lang: AppLanguage = NexusTheme.language,
    demonstration: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val text = when {
        // A demonstration caption has one job: to make a cropped screenshot of the orb useless as
        // evidence. It states the sample *and* that the sample is not real.
        demonstration && lang == AppLanguage.FA ->
            "مقدار نمایشی بر پایهٔ ${NexusFormat.int(sessions, lang)} جلسهٔ فرضی؛ شاخص ترکیبی، نه نمرهٔ هوش."
        demonstration ->
            "Illustrative value on ${NexusFormat.int(sessions, lang)} placeholder sessions; " +
                "a composite, not an IQ score."
        lang == AppLanguage.FA ->
            "بر پایهٔ ${NexusFormat.int(sessions, lang)} جلسهٔ ثبت‌شده؛ شاخص ترکیبی، نه نمرهٔ هوش."
        else ->
            "Based on ${NexusFormat.int(sessions, lang)} recorded sessions; a composite, not an IQ score."
    }
    Text(
        text = text,
        style = NexusTheme.typography.technicalMetadata,
        color = colors.inkMuted,
        modifier = modifier
    )
}
