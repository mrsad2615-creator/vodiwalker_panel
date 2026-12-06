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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.immaghzbad.aetherst.shared.ui.theme.Design
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Motion vocabulary for the flagship UI: press feedback, staggered entrances,
// ripple rings, radar sweeps and meters. Everything here is matte — soft light,
// no specular highlights — and nothing loops unless the state it describes is live.
// ---------------------------------------------------------------------------

// --------------------------------------------------------------------------- tokens
// One vocabulary, so every surface moves the same way: the same spring for the same job, the same
// durations for the same kind of change. Nothing here is slow: a spring settles in well under half a second
// (a stiffness of 200 took a full second to settle and read as «stuck»), and an infinite value is never a spring's target.
// ---------------------------------------------------------------------------
object Motion {
    /** Press / release, toggles, chips: crisp with a little overshoot. */
    val PressSpring = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 900f)
    val PressStiffness: Float = 900f
    /** Layout that grows or shrinks with content (cards, expanding sections). */
    val ContentSpring: FiniteAnimationSpec<IntSize> = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 600f)
    val ContentSpringDp: AnimationSpec<Dp> = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 600f)
    /** Position: the nav indicator, swipe rows snapping back. */
    val MoveSpring = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 700f)
    /** Snap back with no overshoot (swipe settled). */
    val SettleSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 800f)
    /** Colors, alpha, things that fade in place. */
    val FadeTween = tween<Float>(180, easing = FastOutSlowInEasing)
    const val DUR_INSTANT = 120
    const val DUR_QUICK = 180
    const val DUR_BASE = 260
    const val DUR_SLOW = 420
    /** Loops: one calm period for everything that breathes, one for everything that flows. */
    const val PERIOD_BREATH = 2400
    const val PERIOD_FLOW = 3200
    const val PERIOD_SWEEP = 4000
    const val PERIOD_SHIMMER = 1600
}

/** Scales the composable down slightly while pressed and springs back on release. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.97f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = Motion.PressSpring,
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
        animationSpec = infiniteRepeatable(animation = tween(Motion.PERIOD_SWEEP, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "radarA",
    )
    // The beam's brush depends on neither the size nor the frame: built once, only the rotation is per frame.
    val beam = remember(color) { Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, color.copy(alpha = 0.5f))) }
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f
        for (i in 1..3) {
            drawCircle(color = ringColor, radius = r * i / 3f, style = Stroke(width = 1.dp.toPx()))
        }
        rotate(degrees = angle) {
            drawArc(
                brush = beam,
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
    // The pulse is read where it is used (the layer's alpha and the draw), so a frame costs a redraw of this
    // small layer only — never a recomposition of the halo or of whatever hosts it.
    Canvas(
        modifier = modifier.graphicsLayer {
            alpha = if (active) (1f - pulse.value) * 0.55f else 0f
        },
    ) {
        if (!active) return@Canvas
        val r = size.minDimension * (0.55f + 0.45f * pulse.value)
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
        animationSpec = infiniteRepeatable(tween(Motion.PERIOD_SHIMMER, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "shimmerP",
    )
    drawWithCache {
        // The gradient is built once per size; a frame only translates it (a brush per frame used to be the cost).
        val w = size.width
        val band = w * 0.7f
        val brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
            startX = 0f,
            endX = band,
        )
        onDrawBehind {
            val x = size.width * p - band / 2f
            translate(left = x) {
                drawRect(brush = brush, size = Size(band, size.height))
            }
        }
    }
}

/**
 * One-shot celebration when the tunnel comes up: three rings expand and fade from the status dot
 * while eight sparks fly out (~1.1 s), then nothing. Re-fires whenever [trigger] turns true. Drawn
 * from a small box, so the rings extend past its bounds — the card around it clips them to its shape.
 */
@Composable
fun TurboBurst(color: Color, trigger: Boolean, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(Motion.DUR_SLOW * 2, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier = modifier) {
        // Read here, not in composition: the burst redraws its own layer for ~1.1 s and composes nothing.
        val p = progress.value
        if (p <= 0f || p >= 1f) return@Canvas
        val c = center
        val reach = size.minDimension * 2.2f
        for (i in 0 until 3) {
            val q = ((p - i * 0.12f) / 0.7f).coerceIn(0f, 1f)
            if (q <= 0f) continue
            drawCircle(
                color = color.copy(alpha = (1f - q) * 0.55f),
                radius = reach * q,
                center = c,
                style = Stroke(width = (2f - q).coerceAtLeast(0.6f) * 1.dp.toPx()),
            )
        }
        val sparks = 8
        val base = size.minDimension * (0.5f + 1.6f * p)
        val len = size.minDimension * 0.35f * (1f - p * 0.5f)
        for (i in 0 until sparks) {
            val ang = (i.toFloat() / sparks) * (2f * PI).toFloat() + 0.4f
            val dx = cos(ang)
            val dy = sin(ang)
            drawLine(
                color = color.copy(alpha = (1f - p) * 0.9f),
                start = Offset(c.x + dx * base, c.y + dy * base),
                end = Offset(c.x + dx * (base + len), c.y + dy * (base + len)),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * A soft band of light that crosses a card every few seconds while the tunnel is up: it travels
 * for ~3 s and rests for the rest of the 7 s period, so most frames draw nothing extra. One narrow
 * gradient, drawn after the content; the caller clips it to the card.
 */
fun Modifier.auroraSweep(active: Boolean, color: Color): Modifier = composed {
    if (!active) return@composed Modifier
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(Motion.PERIOD_FLOW, easing = LinearEasing), RepeatMode.Restart),
        label = "auroraP",
    )
    drawWithCache {
        // One gradient for the whole life of the modifier (per size); the sweep is a translation.
        val w = size.width
        val band = w * 0.28f
        val brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, color.copy(alpha = 0.10f), Color.Transparent),
            startX = 0f,
            endX = band,
        )
        onDrawWithContent {
            drawContent()
            val q = (p / 0.45f).coerceAtMost(1f)
            if (q < 1f) {
                val x = -band + (w + 2 * band) * q
                translate(left = x) {
                    drawRect(brush = brush, size = Size(band, size.height))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// v1.14 — one-shot accents (spin, pop, flash), contained overlays (aurora band,
// flow line, countdown ring) and a breathing glow. Every animated value here is
// read inside a graphics layer or a draw lambda, so a frame never recomposes
// the host and never redraws anything outside the element's own layer.
// ---------------------------------------------------------------------------

/**
 * One-shot 360° spin whenever [trigger] changes — a refresh that just landed. The rotation is read
 * in the layer only; nothing recomposes while it turns. Never spins on first composition.
 */
fun Modifier.spinOnce(trigger: Any?, durationMillis: Int = 720): Modifier = composed {
    val rotation = remember { Animatable(360f) }
    var lastTrigger by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != lastTrigger) {
            lastTrigger = trigger
            rotation.snapTo(0f)
            rotation.animateTo(360f, tween(durationMillis, easing = FastOutSlowInEasing))
        }
    }
    graphicsLayer { rotationZ = rotation.value }
}

/**
 * One-shot scale pop (0.9 → 1 on a soft spring) whenever [key] changes: a chip whose value just
 * updated reads as an event, not a text swap. Scale read in the layer; the host never recomposes.
 */
fun Modifier.popOnChange(key: Any?): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var lastKey by remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (key != lastKey) {
            lastKey = key
            scale.snapTo(0.9f)
            scale.animateTo(1f, Motion.PressSpring)
        }
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * One-shot soft flash of [color] over the composable when [key] changes (a measurement that landed,
 * a link that was just switched in). Drawn in its own layer beneath the content's input handling —
 * it never intercepts a tap — and fades out over ~650 ms.
 */
fun Modifier.flashOnChange(key: Any?, color: Color, strength: Float = 0.35f): Modifier = composed {
    val alpha = remember { Animatable(0f) }
    var lastKey by remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (key != lastKey) {
            lastKey = key
            alpha.snapTo(strength)
            alpha.animateTo(0f, tween(Motion.DUR_BASE, easing = FastOutSlowInEasing))
        }
    }
    Modifier
        .graphicsLayer { }
        .drawBehind {
            val a = alpha.value
            if (a > 0.001f) drawRect(color = color.copy(alpha = a))
        }
}

/**
 * Soft glow behind a live control that breathes slowly (alpha [minAlpha] ↔ [maxAlpha]) while
 * [active]; gone entirely while not. The pulse is read while drawing, inside its own layer, so the
 * control it lights is neither recomposed nor redrawn for it.
 */
fun Modifier.breathingGlow(
    color: Color,
    radius: Dp,
    active: Boolean,
    periodMillis: Int = 3200,
    minAlpha: Float = 0.3f,
    maxAlpha: Float = 0.7f,
): Modifier = composed {
    if (!active) return@composed Modifier
    val pulse = rememberInfiniteTransition(label = "breathingGlow").animateFloat(
        initialValue = minAlpha,
        targetValue = maxAlpha,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathingGlowA",
    )
    Modifier.graphicsLayer { }.softGlow(color = color, radius = radius, alpha = { pulse.value })
}

/**
 * A soft band of light that crosses a card every [periodMillis] while the tunnel is up: it travels
 * for ~45 % of the period and rests for the rest. Drawn OVER the card's content as a sheen of light
 * passing over glass, in its own layer — the card is neither recomposed nor redrawn for it, and
 * the band takes no input. Place it last inside a clipped Box with `Modifier.matchParentSize()`.
 */
@Composable
fun AuroraBand(active: Boolean, color: Color, modifier: Modifier = Modifier, periodMillis: Int = Motion.PERIOD_FLOW) {
    val p = if (active) {
        rememberInfiniteTransition(label = "auroraBand").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "auroraBandP",
        )
    } else {
        remember { mutableStateOf(1f) }
    }
    Box(
        modifier = modifier.graphicsLayer { }.drawWithCache {
            val w = size.width
            val band = (w * 0.32f).coerceAtLeast(1f)
            // One gradient for the whole life of the band (per size); a frame only translates it.
            val brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.09f), Color.Transparent),
                startX = 0f,
                endX = band,
            )
            onDrawBehind {
                val q = (p.value / 0.45f).coerceAtMost(1f)
                if (q >= 1f) return@onDrawBehind
                val x = -band + (w + 2 * band) * q
                translate(left = x) {
                    drawRect(brush = brush, size = Size(band, size.height))
                }
            }
        },
    )
}

/**
 * Hairline with a soft light travelling along it while [active] — "data is moving" under the status
 * row. Own layer; the gradient is built once per size and only the light's position changes per frame.
 */
@Composable
fun FlowLine(active: Boolean, color: Color, modifier: Modifier = Modifier, periodMillis: Int = 2600) {
    val p = if (active) {
        rememberInfiniteTransition(label = "flowLine").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "flowLineP",
        )
    } else {
        remember { mutableStateOf(0f) }
    }
    Box(
        modifier = modifier.graphicsLayer { }.drawWithCache {
            val w = size.width
            val h = size.height
            val band = (w * 0.3f).coerceAtLeast(1f)
            val brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.85f), Color.Transparent),
                startX = 0f,
                endX = band,
            )
            val track = Color.White.copy(alpha = 0.07f)
            onDrawBehind {
                val mid = h / 2f
                drawLine(track, Offset(0f, mid), Offset(w, mid), strokeWidth = 1.dp.toPx())
                if (!active) return@onDrawBehind
                val x = -band + (w + band) * p.value
                translate(left = x) {
                    drawRect(brush = brush, topLeft = Offset(0f, mid - 0.75.dp.toPx()), size = Size(band, 1.5.dp.toPx()))
                }
            }
        },
    )
}

/**
 * Thin ring that fills as [fraction] grows (0..1): the share of the re-check interval that has
 * elapsed, drawn around the scout badge. The eased value is read while drawing, inside the ring's
 * own layer — a per-second tick redraws a 40 dp ring and nothing else.
 */
@Composable
fun CountdownRing(fraction: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 2.dp) {
    val f by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(Motion.DUR_QUICK, easing = FastOutSlowInEasing),
        label = "countdownRing",
    )
    Box(
        modifier = modifier.graphicsLayer { }.drawBehind {
            val r = size.minDimension / 2f - stroke.toPx()
            if (r <= 0f) return@drawBehind
            val topLeft = Offset(center.x - r, center.y - r)
            val arc = Size(r * 2f, r * 2f)
            drawArc(
                color = Color.White.copy(alpha = 0.10f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arc,
                style = Stroke(width = stroke.toPx()),
            )
            if (f > 0.005f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arc,
                    style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round),
                )
            }
        },
    )
}
