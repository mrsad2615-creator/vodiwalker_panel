package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
// Motion vocabulary for the flagship UI: press feedback, staggered entrances,
// ripple rings, radar sweeps and meters. Everything here is matte — soft light,
// no specular highlights — and nothing loops unless the state it describes is live.
// ---------------------------------------------------------------------------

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

// ---------------------------------------------------------------------------
// Numeric motion and state-change accents
// ---------------------------------------------------------------------------

/**
 * Number that glides to its new value instead of snapping: the speed readout on the status card
 * (a jump from 0 to 2.4 MB/s every second reads as noise; an eased 500 ms glide reads as a live
 * measurement). Returns the eased value; the caller draws it however it likes. Only the caller's
 * text re-composes per frame — the animation state lives in this call's own scope.
 */
@Composable
fun rememberAnimatedNumber(value: Double, durationMillis: Int = 600): Double {
    val animated = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value) {
        animated.animateTo(
            targetValue = value.toFloat(),
            animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
        )
    }
    return animated.value.toDouble()
}

/**
 * Breathing halo for a live indicator: a soft ring that expands outward and fades behind the
 * dot, in its own graphics layer. Runs only while [active]; a resting control never wakes for it.
 */
@Composable
fun BreathingHalo(color: Color, modifier: Modifier = Modifier, active: Boolean = true, periodMillis: Int = 2400) {
    val pulse = if (active) {
        rememberInfiniteTransition(label = "halo").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), repeatMode = RepeatMode.Restart),
            label = "haloP",
        )
    } else {
        remember { mutableStateOf(0f) }
    }
    val p = pulse.value
    Canvas(modifier = modifier.graphicsLayer { alpha = if (active) (1f - p) * 0.55f else 0f }) {
        if (!active) return@Canvas
        val r = size.minDimension * (0.55f + 0.45f * p)
        drawCircle(color = color, radius = r, style = Stroke(width = 2.dp.toPx()))
    }
}

/**
 * Soft shimmer sweep for a row whose value is still loading (exit country, ping): a faint light
 * band drifts across once every ~1.6 s. Lives in a graphics layer, so only that row redraws.
 */
fun Modifier.shimmerLoading(active: Boolean): Modifier = composed {
    if (!active) return@composed Modifier
    val t = rememberInfiniteTransition(label = "shimmer")
    val p by t.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "shimmerP",
    )
    drawBehind {
        val w = size.width
        val x = w * p
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
                startX = x - w * 0.35f,
                endX = x + w * 0.35f,
            ),
        )
    }
}
