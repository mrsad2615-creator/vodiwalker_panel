package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.math.Orbit3D
import com.hadaf.domain.psychometrics.math.SearchFieldGeometry
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText

/**
 * The search display, drawn as a ground plane rather than a grid.
 *
 * What changed and why. The old search screen scattered equally sized circles at random on a flat
 * rectangle. Every marker then had the same visual weight at every position, so the display carried
 * no information beyond "count": a person could not tell a near marker from a far one, and the task
 * looked like a lottery rather than a search. Laying the same array on a receding plane gives depth
 * three jobs at once — size, vertical position and occlusion — so the eye gets a scene, and the
 * difficulty of a trial is visible instead of merely configured.
 *
 * Three rules this component will not break:
 *
 * 1. **Shape is the task; colour is the answer.** A target is always a diamond and a distractor is
 *    always a ring, in the same ink and the same weight, because a search task needs a target that
 *    differs from its distractors and a search that is not solved by colour. [revealAnswer] is what
 *    adds the accent glow, and a screen may only pass it after the response is committed.
 * 2. **Hidden markers stay visible but are not clickable.** A marker whose centre is occluded is
 *    still drawn (it is part of the scene), dimmed, and it is excluded from hit testing — the
 *    geometry decides that with [SearchFieldGeometry.Placed.occluded], not the composable.
 * 3. **Nothing animates while the clock is running.** [MotionBudget] gates the found-pulse; a
 *    search display that breathes during a timed trial is measuring reaction time against an
 *    animation.
 *
 * Sources
 * - Treisman & Gelade (1980), *Cognitive Psychology* 12(1), 97–136 — pop-out versus serial search.
 * - Wolfe (2021), *Psychonomic Bulletin & Review* 28, 1060–1094 — guided search.
 * - Bouma (1970), *Nature* 226, 177–178 — crowding grows with eccentricity.
 */
@Composable
fun VisionSearchFieldDeck(
    placed: List<SearchFieldGeometry.Placed>,
    modifier: Modifier = Modifier,
    fieldRadius: Float = 0.055f,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    highlightId: Int? = null,
    foundIds: Set<Int> = emptySet(),
    revealAnswer: Boolean = false,
    filledTargets: Boolean = false,
    showGrid: Boolean = true,
    showScanTrace: Boolean = false,
    measurementRunning: Boolean = false
) {
    val colors = NexusTheme.colors
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    val foundPulse: Float by animateFloatAsState(
        targetValue = if (foundIds.isEmpty()) 0.34f else 1f,
        animationSpec = tween(
            durationMillis = if (budget.durationFactor == 0f) 0 else 220,
            easing = FastOutSlowInEasing
        ),
        label = "found-pulse"
    )

    // A wide, shallow box: the plane's vertical extent is about 0.75 of its half-width, so a square
        // canvas would either clip the near row or leave a third of the card empty beneath it. 1.55 is
        // the aspect at which the horizon sits near the top, the near row lands just above the bottom
        // edge, and the whole field is visible at once — which a search task requires.
        Canvas(modifier = modifier.fillMaxWidth().aspectRatio(1.55f)) {
        // The gaze point (straight ahead, at the horizon) sits above the centre of the box; the
        // ground then falls away below it. Placing the horizon at the centre is what makes the
        // array read as a floor rather than as a poster.
        val horizon = Offset(size.width / 2f, size.height * 0.20f)
        val unit = size.width * 0.425f

        if (showGrid) {
            searchGroundPlane(horizon = horizon, unit = unit, gridColor = colors.inkMuted)
        }

        if (showScanTrace) {
            drawScanTrace(placed = placed, horizon = horizon, unit = unit, color = accentColor)
        }

        // Painter's order: far first, so a nearer marker covers a further one exactly as the
        // geometry said it would.
        SearchFieldGeometry.farToNear(placed).forEach { marker ->
            val center = Offset(horizon.x + marker.screenX * unit, horizon.y + marker.screenY * unit)
            val radius = marker.screenRadius(fieldRadius) * unit
            // Depth drives opacity in a narrow band: enough to separate a near marker from a far
            // one, never so much that the far half of the field looks disabled.
            val depthAlpha = ((marker.scale - 0.52f) / 0.65f).coerceIn(0.42f, 1f)
            val baseAlpha = if (marker.occluded) depthAlpha * 0.28f else depthAlpha

            when {
                marker.id in foundIds -> drawMarker(
                    center = center,
                    radius = radius,
                    color = colors.verifiedMint,
                    alpha = foundPulse,
                    filled = true,
                    isTarget = true
                )

                marker.id == highlightId -> {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.30f),
                        radius = radius * 2.1f,
                        center = center
                    )
                    drawMarker(
                        center = center,
                        radius = radius,
                        color = accentColor,
                        alpha = 1f,
                        filled = filledTargets,
                        isTarget = marker.kind == SearchFieldGeometry.Kind.TARGET
                    )
                }

                revealAnswer && marker.kind == SearchFieldGeometry.Kind.TARGET -> drawMarker(
                    center = center,
                    radius = radius,
                    color = accentColor,
                    alpha = baseAlpha,
                    filled = filledTargets,
                    isTarget = true
                )

                else -> drawMarker(
                    center = center,
                    radius = radius,
                    color = colors.inkPrimary,
                    // Shape carries the difference, so every marker is drawn at the same weight: a
                    // dimmer distractor would be a second cue (luminance) the task did not ask for.
                    alpha = baseAlpha * 0.88f,
                    filled = marker.kind == SearchFieldGeometry.Kind.TARGET && filledTargets,
                    isTarget = marker.kind == SearchFieldGeometry.Kind.TARGET,
                    notched = marker.notched
                )
            }
        }

        // A horizon haze, not a gaze cone. An earlier version drew a translucent wedge from the
        // horizon down, and at any alpha strong enough to see it looked like a stain on the field;
        // at any alpha weak enough to ignore it was not worth drawing. A single soft line at the
        // horizon does the whole job: it says "the field ends here, distance continues".
        horizonHaze(horizon = horizon, color = accentColor)
    }
}

internal fun DrawScope.searchGroundPlane(horizon: Offset, unit: Float, gridColor: Color) {
    val depths = listOf(0.06f, 0.20f, 0.36f, 0.54f, 0.74f, 0.92f)
    // Cross lines: one per depth, drawn as a short polyline so each segment can fade.
    depths.forEach { depth ->
        var previous: Offset? = null
        var index = 0
        while (index <= 16) {
            val lateral = -1f + index * 0.125f
            val projected = Orbit3D.projectFloor(lateral, depth)
            val point = Offset(horizon.x + projected.x * unit, horizon.y + projected.y * unit)
            previous?.let { start ->
                val fade = (0.34f - depth * 0.20f).coerceIn(0.05f, 0.34f)
                drawLine(
                    color = gridColor.copy(alpha = fade),
                    start = start,
                    end = point,
                    strokeWidth = 1f.dp.toPx()
                )
            }
            previous = point
            index++
        }
    }

    // Depth lines: constant lateral, receding. These are the lines that make the plane read as a
    // plane, so they get slightly more presence than the cross lines. The rails at ±1.0 close the
    // plane's edges; without them the near cross lines appear to float in the void.
    val laterals = listOf(-1f, -0.8f, -0.4f, 0f, 0.4f, 0.8f, 1f)
    laterals.forEach { lateral ->
        var previous: Offset? = null
        var step = 0
        while (step <= 12) {
            val depth = 0.02f + step * 0.076f
            val projected = Orbit3D.projectFloor(lateral, depth)
            val point = Offset(horizon.x + projected.x * unit, horizon.y + projected.y * unit)
            previous?.let { start ->
                val fade = (0.30f - depth * 0.16f).coerceIn(0.04f, 0.30f)
                drawLine(
                    color = gridColor.copy(alpha = fade),
                    start = start,
                    end = point,
                    strokeWidth = 1f.dp.toPx()
                )
            }
            previous = point
            step++
        }
    }
}

private fun DrawScope.drawScanTrace(
    placed: List<SearchFieldGeometry.Placed>,
    horizon: Offset,
    unit: Float,
    color: Color
) {
    val order = SearchFieldGeometry.scanOrder(placed)
    if (order.size < 2) return
    val byId = placed.associateBy { it.id }
    val path = Path()
    var first = true
    order.forEach { id ->
        val marker = byId[id] ?: return@forEach
        val point = Offset(horizon.x + marker.screenX * unit, horizon.y + marker.screenY * unit)
        if (first) {
            path.moveTo(point.x, point.y)
            first = false
        } else {
            path.lineTo(point.x, point.y)
        }
    }
    drawPath(
        path = path,
        color = color.copy(alpha = 0.22f),
        style = Stroke(width = 1.1f.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawMarker(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
    filled: Boolean,
    isTarget: Boolean,
    notched: Boolean = false
) {
    val clamped = radius.coerceAtLeast(1.2f)
    if (isTarget) {
        // A diamond reads as "different" without relying on hue: shape is the carrier, so the cue
        // survives a monochrome screen and every form of colour blindness.
        val half = clamped * 1.05f
        if (filled) {
            val diamond = Path().apply {
                moveTo(center.x, center.y - half)
                lineTo(center.x + half, center.y)
                lineTo(center.x, center.y + half)
                lineTo(center.x - half, center.y)
                close()
            }
            drawPath(path = diamond, color = color.copy(alpha = alpha))
            return
        }
        // Outline, optionally with the top vertex broken out. The notch is drawn by leaving the gap
        // rather than by painting over the background, because a painted gap breaks on a gradient.
        val path = Path().apply {
            val gap = if (notched) 0.34f else 0f
            moveTo(center.x + half * gap, center.y - half * (1f - gap))
            lineTo(center.x + half, center.y)
            lineTo(center.x, center.y + half)
            lineTo(center.x - half, center.y)
            if (notched) {
                lineTo(center.x - half * gap, center.y - half * (1f - gap))
            } else {
                lineTo(center.x, center.y - half)
                close()
            }
        }
        drawPath(
            path = path,
            color = color.copy(alpha = alpha),
            style = Stroke(width = 1.4f.dp.toPx(), cap = StrokeCap.Round)
        )
        return
    }
    if (filled) {
        drawCircle(color = color.copy(alpha = alpha), radius = clamped, center = center)
    } else {
        if (notched) {
            // A 300° arc: the same ring, with a wedge missing. At the sizes a far marker reaches
            // this is one pixel of difference, which is exactly the level at which a conjunction
            // search becomes hard — and exactly why it must not be mistaken for a rendering bug.
            drawArc(
                color = color.copy(alpha = alpha),
                // A 110° gap, not a 60° one. At the radius a far marker reaches, 60° is under a
                // pixel of arc and the "notched" distractor becomes a plain ring — a stimulus that
                // silently changes with depth is worse than a coarse one.
                startAngle = 235f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(center.x - clamped, center.y - clamped),
                size = androidx.compose.ui.geometry.Size(clamped * 2f, clamped * 2f),
                style = Stroke(width = 1.3f.dp.toPx())
            )
        } else {
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = clamped,
                center = center,
                style = Stroke(width = 1.3f.dp.toPx())
            )
        }
        // A faint core, so a far marker is still a mark and not an empty ring.
        drawCircle(color = color.copy(alpha = alpha * 0.35f), radius = clamped * 0.36f, center = center)
    }
}

internal fun DrawScope.horizonHaze(horizon: Offset, color: Color) {
    // Two stacked gradients rather than one: a wide, almost invisible base and a narrow bright core.
    // A single gradient at 6% either disappears on an OLED-black field or bands visibly; the pair
    // gives a soft falloff without banding.
    val base = Brush.radialGradient(
        colors = listOf(color.copy(alpha = 0.05f), Color.Transparent),
        center = Offset(horizon.x, horizon.y),
        radius = size.width * 0.55f
    )
    drawRect(
        brush = base,
        topLeft = Offset(0f, horizon.y - size.height * 0.16f),
        size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.32f)
    )
    drawLine(
        color = color.copy(alpha = 0.10f),
        start = Offset(size.width * 0.18f, horizon.y),
        end = Offset(size.width * 0.82f, horizon.y),
        strokeWidth = 1f.dp.toPx()
    )
}

/**
 * The line under the field that reports what the geometry decided.
 *
 * It exists because occlusion is invisible in a still: a person looking at a dense array cannot tell
 * whether two markers were drawn overlapping on purpose or whether the renderer hid one. Printing
 * "3 of 24 hidden" turns a suspicion into a fact, and the percentage is computed from the placed
 * markers rather than estimated.
 */
@Composable
fun SearchFieldCaption(
    summary: SearchFieldGeometry.Summary,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    val hiddenShare = if (summary.markers == 0) {
        0
    } else {
        (summary.occluded * 100.0 / summary.markers).toInt()
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (lang == AppLanguage.FA) {
                "چیدمان: ${summary.markers} نشانه، ${summary.occluded} پنهان (${hiddenShare}٪)"
            } else {
                "Field: ${summary.markers} markers, ${summary.occluded} hidden ($hiddenShare%)"
            },
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkMuted
        )
        Box(
            modifier = Modifier
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (lang == AppLanguage.FA) {
                    "زاویهٔ مرکزی ${(summary.meanEccentricityDegrees * 10).toInt() / 10.0}°"
                } else {
                    "Mean eccentricity ${(summary.meanEccentricityDegrees * 10).toInt() / 10.0}°"
                },
                style = NexusTheme.typography.technicalMetadata,
                color = accentColor
            )
        }
    }
}

/**
 * A whole search trial surface: the field, a caption, and the target spec in words.
 *
 * This is the composable a laboratory screen embeds. It owns the frame — hairline rule, caption,
 * instruction — so four laboratories cannot each invent a slightly different frame around the same
 * task, which is how a product starts to look assembled rather than designed.
 */
@Composable
fun SearchTrialSurface(
    placed: List<SearchFieldGeometry.Placed>,
    instruction: BilingualText,
    targetDescription: BilingualText,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    revealAnswer: Boolean = false,
    filledTargets: Boolean = false,
    measurementRunning: Boolean = false
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val summary = SearchFieldGeometry.summarise(placed)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = instruction.resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = targetDescription.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accentColor
            )
        }
        Box(modifier = Modifier.padding(top = 6.dp)) {
            VisionSearchFieldDeck(
                placed = placed,
                fieldRadius = 0.055f,
                accentColor = accentColor,
                revealAnswer = revealAnswer,
                filledTargets = filledTargets,
                measurementRunning = measurementRunning
            )
        }
        SearchFieldCaption(summary = summary, accentColor = accentColor)
    }
}
