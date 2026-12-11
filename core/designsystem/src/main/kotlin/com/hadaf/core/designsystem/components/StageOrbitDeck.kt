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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.motion.OrbitGeometry
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText

/**
 * The path as an orbit in space.
 *
 * This is the same information as [StageRingDeck] — 36 stages, six gates, one current position — but
 * presented as a shallow 3D ring that spins slowly. The reason to build it is not spectacle: a ring
 * tilted into depth communicates "this is a path you travel" in a way a flat disc cannot, and the
 * depth cue (nearer segments are larger and brighter) lets a person see where they are without
 * reading the number.
 *
 * The rules that keep it from becoming a toy:
 * - **It spins at 14°/s, not 60°.** Slow enough to read as breathing, not as a spinner.
 * - **Nothing spins during a measurement.** [MotionBudget] zeroes the rotation; the ring is drawn at a
 *   fixed angle and stays there.
 * - **The current stage never hides.** Its node is drawn last, larger, with a halo, and is clamped to
 *   the front half of the orbit so it cannot disappear behind the ring.
 * - **Gates are pegs, not ticks.** In depth, a taller mark survives perspective and foreshortening.
 *
 * Geometry lives in [OrbitGeometry] and is mirrored exactly by the preview renderer, so what a
 * designer approves is what ships.
 */
@Composable
fun StageOrbitDeck(
    stage: Int,
    totalStages: Int = 36,
    gateEvery: Int = 6,
    phaseLabel: BilingualText,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    modifier: Modifier = Modifier,
    diameter: Dp = 240.dp,
    spinDegreesPerSecond: Float = 14f,
    measurementRunning: Boolean = false
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    val clamped = stage.coerceIn(0, totalStages)

    // Rotation is ambient: allowed only when nothing is being timed and motion is not reduced.
    val spin: Float = if (budget.ambientAllowed) {
        val transition = rememberInfiniteTransition(label = "orbit-spin")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (360f / spinDegreesPerSecond * 1000f).toInt().coerceAtLeast(4_000),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit-angle"
        )
        value
    } else {
        // A still frame that still looks designed: the ring resting at 24° reads as a ring in space.
        24f
    }

    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val camera = 3.0f
            // 35° of tilt: a plate seen in three-quarter view. Anything near 0 reads as a line,
            // anything near 90 reads as a flat disc and the depth cue disappears.
            val tilt = 0.62f
            val radius = size.minDimension * 0.34f
            val center = Offset(size.width / 2f, size.height / 2f)
            val spinRad = Math.toRadians(spin.toDouble()).toFloat()

            // 1. The orbit track: sampled points, drawn as a continuous path so the far side is
            //    visible through the near side rather than clipped.
            val track = Path()
            val samples = 96
            for (index in 0..samples) {
                val angle = (2.0 * Math.PI * index / samples).toFloat()
                val projected = OrbitGeometry.project(angle, spinRad, tilt, camera)
                val point = Offset(center.x + projected.x * radius, center.y + projected.y * radius)
                if (index == 0) track.moveTo(point.x, point.y) else track.lineTo(point.x, point.y)
            }
            drawPath(
                path = track,
                color = colors.inkMuted.copy(alpha = 0.35f),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // 2. Nodes and gate pegs, far to near.
            data class Node(val projected: OrbitGeometry.Projected, val index: Int, val isGate: Boolean, val isCurrent: Boolean)

            val nodes = (0 until totalStages).map { index ->
                val angle = (2.0 * Math.PI * index / totalStages).toFloat()
                Node(
                    projected = OrbitGeometry.project(angle, spinRad, tilt, camera),
                    index = index,
                    isGate = index % gateEvery == 0,
                    isCurrent = index == clamped
                )
            }.sortedBy { it.projected.scale }

            nodes.forEach { node ->
                val point = Offset(center.x + node.projected.x * radius, center.y + node.projected.y * radius)
                // Depth maps to size and alpha: the only two cues that survive a flat screen.
                val depthScale = node.projected.scale.coerceIn(0.72f, 1.32f)
                val alpha = ((depthScale - 0.72f) / 0.60f).coerceIn(0.28f, 1f)

                if (node.isCurrent) {
                    drawCircle(color = accentColor.copy(alpha = 0.22f), radius = 11.dp.toPx() * depthScale, center = point)
                    drawCircle(color = accentColor, radius = 5.dp.toPx() * depthScale, center = point)
                } else if (node.index < clamped) {
                    drawCircle(color = accentColor.copy(alpha = 0.55f * alpha), radius = 3.dp.toPx() * depthScale, center = point)
                } else {
                    drawCircle(
                        color = colors.inkMuted.copy(alpha = 0.45f * alpha),
                        radius = 2.4.dp.toPx() * depthScale,
                        center = point,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }

                if (node.isGate) {
                    // A peg pointing away from the centre: taller on the near side, shorter on the far.
                    val directionX = node.projected.x * radius
                    val directionY = node.projected.y * radius
                    val length = kotlin.math.sqrt(directionX * directionX + directionY * directionY).coerceAtLeast(0.001f)
                    val outwardX = directionX / length
                    val outwardY = directionY / length
                    val start = Offset(point.x + outwardX * 6.dp.toPx(), point.y + outwardY * 6.dp.toPx())
                    val end = Offset(
                        point.x + outwardX * (10.dp.toPx() * depthScale),
                        point.y + outwardY * (10.dp.toPx() * depthScale)
                    )
                    drawLine(
                        color = colors.inkSecondary.copy(alpha = 0.9f * alpha),
                        start = start,
                        end = end,
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // 3. A soft floor glow, so the ring sits on something rather than floating in void.
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(center.x, center.y + radius * 0.55f),
                    radius = radius * 1.25f
                ),
                topLeft = Offset(center.x - radius * 1.3f, center.y + radius * 0.20f),
                size = androidx.compose.ui.geometry.Size(radius * 2.6f, radius * 0.85f)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = NexusFormat.int(clamped, lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Text(
                text = BilingualText("از ${NexusFormat.int(totalStages, lang)}", "of $totalStages").resolve(lang),
                style = NexusTheme.typography.technicalMetadata,
                color = colors.inkMuted
            )
            Text(
                text = phaseLabel.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accentColor
            )
        }
    }
}

/**
 * The sweep that marks a gate opening: one pass of light around the orbit, 900 ms, once per event.
 *
 * This is the app's single celebratory animation and it is deliberately spent here — a gate is the
 * only moment worth celebrating, and a celebration that happens every session stops being one.
 */
@Composable
fun GateSweepDeck(
    progress: Float,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier,
    diameter: Dp = 160.dp
) {
    val reduced = NexusTheme.isReducedMotion
    Canvas(modifier = modifier.size(diameter)) {
        if (reduced) return@Canvas
        val radius = size.minDimension * 0.34f
        val center = Offset(size.width / 2f, size.height / 2f)
        val tilt = 0.62f
        val spinRad = (progress * 2.0 * Math.PI).toFloat()
        val head = OrbitGeometry.project(0f, spinRad, tilt, 3.0f)
        // A trail of eight fading points behind the head.
        repeat(9) { index ->
            val angle = (-index * 0.06f)
            val point = OrbitGeometry.project(angle, spinRad, tilt, 3.0f)
            val alpha = (1f - index / 9f) * 0.55f
            drawCircle(
                color = accentColor.copy(alpha = alpha),
                radius = (3.4f - index * 0.28f).dp.toPx() * point.scale,
                center = Offset(center.x + point.x * radius, center.y + point.y * radius)
            )
        }
        drawCircle(
            color = accentColor,
            radius = 5.dp.toPx() * head.scale,
            center = Offset(center.x + head.x * radius, center.y + head.y * radius)
        )
    }
}

/** Persian dies not letter-space; a caption component that never does it is worth having. */
@Composable
fun OrbitCaption(text: BilingualText, accentColor: Color, modifier: Modifier = Modifier) {
    val lang = NexusTheme.language
    Text(
        text = text.resolve(lang),
        style = NexusTheme.typography.captionLabel,
        color = if (lang == AppLanguage.FA) accentColor else NexusTheme.colors.inkSecondary,
        modifier = modifier
    )
}
