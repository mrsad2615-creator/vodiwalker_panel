package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * The 36-stage path as a ring, drawn rather than filled.
 *
 * Why a ring and not a list: the path has three properties a list hides — a phase structure (six
 * phases of six stages), gates that matter more than the stages between them, and a position that is
 * easier to feel than to read. A ring shows all three at once: the eye reads angle as progress.
 *
 * Design decisions, each with a reason:
 * - **Thirty-six segments, six heavier ticks.** Gates are marked by break in rhythm, not by colour
 *   alone, so the structure survives grayscale and colour-blindness.
 * - **One glow, never many.** Only the current stage glows; three glowing things mean none of them
 *   is current.
 * - **Counter-clockwise for Persian.** In an RTL reading culture the sweep starts at the top and runs
 *   counter-clockwise, matching where the eye enters a page.
 * - **No motion in a timed task.** The ring is a browsing component; if it ever appears next to a
 *   running trial the animation is zeroed by `NexusMotion.measurement`.
 * - **Reduced motion is a real state**, not a smaller animation: the ring simply appears at its value.
 *
 * Sources
 * - Gestalt continuity and closure: the ring reads as one object rather than 36 marks.
 * - WCAG 2.2 SC 1.4.1: gate structure must not rely on hue alone.
 */
@Composable
fun StageRingDeck(
    stage: Int,
    totalStages: Int = 36,
    gateEvery: Int = 6,
    phaseLabel: BilingualText,
    accentColor: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 196.dp,
    finishedColor: Color = NexusTheme.colors.verifiedMint
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val reduced = NexusTheme.isReducedMotion
    val clamped = stage.coerceIn(0, totalStages)
    val progress by animateFloatAsState(
        targetValue = clamped.toFloat() / totalStages.toFloat(),
        animationSpec = tween(
            durationMillis = if (reduced) NexusMotion.instant else NexusMotion.large,
            easing = NexusMotion.emphasis
        ),
        label = "stage-ring-progress"
    )

    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = size.minDimension * 0.075f
            val inset = strokeWidth * 1.4f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            // Persian sweeps counter-clockwise from the top; Latin sweeps clockwise.
            val direction = if (lang == AppLanguage.FA) -1f else 1f
            val startAngle = if (lang == AppLanguage.FA) 90f else -90f

            // Track: one continuous recessed ring, so the segments read as one path.
            drawArc(
                color = colors.surfaceRecessed,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Completed sweep.
            if (progress > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(accentColor.copy(alpha = 0.35f), accentColor, finishedColor)
                    ),
                    startAngle = startAngle,
                    sweepAngle = 360f * progress * direction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            // Segment separators: thin, muted, and skipped on gates where a heavier tick is drawn.
            val segmentStep = 360f / totalStages
            for (index in 0 until totalStages) {
                val isGate = index % gateEvery == 0
                val angle = startAngle + segmentStep * index * direction
                if (!isGate) {
                    val radians = Math.toRadians(angle.toDouble())
                    val outer = size.minDimension / 2f
                    val inner = outer - strokeWidth * 0.9f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawLine(
                        color = colors.inkMuted.copy(alpha = 0.18f),
                        start = Offset(
                            center.x + (inner * Math.cos(radians)).toFloat(),
                            center.y + (inner * Math.sin(radians)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outer * Math.cos(radians)).toFloat(),
                            center.y + (outer * Math.sin(radians)).toFloat()
                        ),
                        strokeWidth = strokeWidth * 0.12f
                    )
                } else {
                    // A gate: a short tick outside the ring, in ink, not in the accent colour, so it
                    // survives both grayscale and a colour-blind simulation.
                    val radians = Math.toRadians(angle.toDouble())
                    val outer = size.minDimension / 2f
                    val inner = outer + strokeWidth * 0.45f
                    val outerEnd = outer + strokeWidth * 1.05f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawLine(
                        color = colors.inkSecondary,
                        start = Offset(
                            center.x + (inner * Math.cos(radians)).toFloat(),
                            center.y + (inner * Math.sin(radians)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outerEnd * Math.cos(radians)).toFloat(),
                            center.y + (outerEnd * Math.sin(radians)).toFloat()
                        ),
                        strokeWidth = strokeWidth * 0.28f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // The current stage: a single glowing dot at its angle, with a soft halo.
            val currentAngle = startAngle + segmentStep * clamped * direction
            val radians = Math.toRadians(currentAngle.toDouble())
            val radius = size.minDimension / 2f - strokeWidth * 1.4f
            val dot = Offset(
                size.width / 2f + (radius * Math.cos(radians)).toFloat(),
                size.height / 2f + (radius * Math.sin(radians)).toFloat()
            )
            drawCircle(color = accentColor.copy(alpha = 0.22f), radius = strokeWidth * 2.1f, center = dot)
            drawCircle(color = accentColor, radius = strokeWidth * 0.9f, center = dot)

            // A dashed inner ring marks "the phase you are in" without adding another number.
            drawArc(
                color = colors.inkMuted.copy(alpha = 0.20f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset + strokeWidth * 2.2f, inset + strokeWidth * 2.2f),
                size = Size(arcSize.width - strokeWidth * 4.4f, arcSize.height - strokeWidth * 4.4f),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                )
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                text = NexusFormat.int(clamped, lang),
                style = NexusTheme.typography.displayHero,
                color = colors.inkPrimary
            )
            Text(
                text = BilingualText("از ${NexusFormat.int(totalStages, lang)}", "of $totalStages").resolve(lang),
                style = NexusTheme.typography.technicalMetadata,
                color = colors.inkMuted
            )
            Box(modifier = Modifier.width(2.dp))
            Text(
                text = phaseLabel.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accentColor,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * The compact form of the ring for a list row: a 44 dp arc, no labels, one number.
 * Same rules, fewer pixels — a component that only exists at one size always ends up redesigned
 * somewhere else.
 */
@Composable
fun StageRingBadge(
    stage: Int,
    totalStages: Int = 36,
    accentColor: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 44.dp
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val progress = (stage.toFloat() / totalStages.toFloat()).coerceIn(0f, 1f)
    val direction = if (lang == AppLanguage.FA) -1f else 1f
    val startAngle = if (lang == AppLanguage.FA) 90f else -90f

    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.14f
            val inset = stroke
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = colors.surfaceRecessed,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = accentColor,
                startAngle = startAngle,
                sweepAngle = 360f * progress * direction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = NexusFormat.int(stage, lang),
            style = NexusTheme.typography.metricTabularSmall,
            color = colors.inkPrimary
        )
    }
}
