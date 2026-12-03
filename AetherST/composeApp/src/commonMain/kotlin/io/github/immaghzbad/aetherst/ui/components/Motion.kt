package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.immaghzbad.aetherst.shared.ui.theme.Design

// ---------------------------------------------------------------------------
// Motion vocabulary for the flagship UI: breathing light, press feedback,
// staggered entrances, sheen sweeps, ripple rings, radar sweeps and meters.
// Everything here is matte — soft light, no specular highlights.
// ---------------------------------------------------------------------------

/**
 * Smoothly breathing factor in [min, max]. Drives glows and halos so panels feel lit by
 * a living light source rather than painted with a static colour.
 */
@Composable
fun rememberBreathing(
    min: Float = 0.55f,
    max: Float = 1f,
    periodMillis: Int = 3200,
    label: String = "breathing",
): State<Float> {
    val transition = rememberInfiniteTransition(label = label)
    return transition.animateFloat(
        initialValue = min,
        targetValue = max,
        animationSpec = infiniteRepeatable(
            animation = tween(periodMillis, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = label,
    )
}

/** Scales the composable down slightly while pressed and springs back on release. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.97f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Staggered entrance: fades in while rising [distance], delayed by [index] * [stepMillis]
 * so a column of cards arrives one after another instead of all at once.
 */
@Composable
fun StaggeredAppear(
    index: Int,
    modifier: Modifier = Modifier,
    stepMillis: Int = 70,
    distance: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delay = (index.coerceAtMost(8)) * stepMillis
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 380, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "staggerAlpha",
    )
    val translationY by animateDpAsState(
        targetValue = if (shown) 0.dp else distance,
        animationSpec = tween(durationMillis = 460, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "staggerY",
    )
    Box(modifier = modifier.graphicsLayer {
        this.alpha = alpha
        this.translationY = translationY.toPx()
    }) {
        content()
    }
}

/** Soft light band that sweeps across the surface every [periodMillis] (locked/hovered emphasis). */
fun Modifier.sheenSweep(color: Color = Color.White.copy(alpha = 0.09f), periodMillis: Int = 3600): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "sheen")
    val x by transition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(animation = tween(periodMillis, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "sheenX",
    )
    drawWithContent {
        drawContent()
        val w = size.width
        val start = w * x
        val band = w * 0.32f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, color, Color.Transparent),
                start = Offset(start, 0f),
                end = Offset(start + band, size.height * 0.6f),
            ),
            blendMode = BlendMode.Plus,
        )
    }
}

/** Ring that expands and fades — the "live" halo behind status dots. */
@Composable
fun RippleRing(color: Color, modifier: Modifier = Modifier, periodMillis: Int = 1900) {
    val transition = rememberInfiniteTransition(label = "ripple")
    val p by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(periodMillis, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "rippleP",
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val r = size.minDimension * (0.22f + 0.78f * p)
        drawCircle(color = color.copy(alpha = (1f - p) * 0.32f), radius = r, style = Stroke(width = 1.5.dp.toPx()))
    }
}

/**
 * Radar: faint concentric rings, a rotating beam and a progress arc along the rim.
 * Used by the best-connection card while it is searching the edges.
 */
@Composable
fun RadarSweep(color: Color, modifier: Modifier = Modifier, progress: Float = 0f, ringColor: Color = Color.White.copy(alpha = 0.10f)) {
    val transition = rememberInfiniteTransition(label = "radar")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(2600, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "radarA",
    )
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f
        for (i in 1..3) {
            drawCircle(color = ringColor, radius = r * i / 3f, style = Stroke(width = 1.dp.toPx()))
        }
        rotate(degrees = angle) {
            drawArc(
                brush = Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, color.copy(alpha = 0.5f))),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = true,
            )
        }
        drawCircle(color = color, radius = 2.dp.toPx())
        val f = progress.coerceIn(0f, 1f)
        if (f > 0.01f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * f,
                useCenter = false,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/** Animated horizontal meter; [fraction] eases to its new value so bars glide, not jump. */
@Composable
fun MeterBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    track: Color = Design.trackIdle,
) {
    val f by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "meter",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.65f), color))),
        )
    }
}
