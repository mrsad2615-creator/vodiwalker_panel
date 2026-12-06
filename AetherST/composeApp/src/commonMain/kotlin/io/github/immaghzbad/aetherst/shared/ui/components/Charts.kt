package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.immaghzbad.aetherst.shared.ui.theme.Design

// ---------------------------------------------------------------------------
// Flagship charts: a live speed history (area chart with a glowing head), a
// ranked bar chart for measured edges, a latency sparkline and a ring gauge.
// Everything is drawn in one Canvas per chart, so a new sample invalidates one
// draw node — never the card around it. Gradients and paths are rebuilt only
// when the data or the size changes (drawWithCache), the only per-frame work is
// the head glow, which lives in its own graphics layer.
// ---------------------------------------------------------------------------

/** One second of a session: what went up and down through the tunnel. */
data class SpeedSample(val downBytesPerSec: Double, val upBytesPerSec: Double)

/**
 * Rolling window of the last [capacity] seconds. Updated once a second from the session
 * traffic flow; reads are O(1). Kept out of Compose state on purpose: the chart reads it
 * inside its draw phase, so a new sample redraws the chart and nothing else.
 *
 * [Stable], not [Immutable]: the buffer mutates, but every mutation is reported to Compose through the
 * chart's `tick` (a `State<Int>` keyed one recomposition per sample), which is exactly the contract of
 * [Stable] — "mutations will be notified to Compose". Marking it stable lets the compiler skip
 * [SpeedHistoryChart] when the caller recomposes with the same instance (it is a singleton).
 */
@Stable
class SpeedHistory(val capacity: Int = 60) {
    private val down = DoubleArray(capacity)
    private val up = DoubleArray(capacity)
    private var head = 0
    private var count = 0
    /** Peak inside the current window (not lifetime): a single burst must not flatten the next minute. */
    var peakDown: Double = 0.0
        private set
    var peakUp: Double = 0.0
        private set

    val size: Int get() = count
    val isFull: Boolean get() = count >= capacity

    /** Oldest → newest. */
    fun downSeries(): DoubleArray {
        val out = DoubleArray(count)
        for (i in 0 until count) out[i] = down[(head - count + i + capacity * 2) % capacity]
        return out
    }

    fun upSeries(): DoubleArray {
        val out = DoubleArray(count)
        for (i in 0 until count) out[i] = up[(head - count + i + capacity * 2) % capacity]
        return out
    }

    fun last(): SpeedSample = if (count == 0) SpeedSample(0.0, 0.0) else {
        val i = (head - 1 + capacity * 2) % capacity
        SpeedSample(down[i], up[i])
    }

    fun push(sample: SpeedSample) {
        down[head] = sample.downBytesPerSec.coerceAtLeast(0.0)
        up[head] = sample.upBytesPerSec.coerceAtLeast(0.0)
        head = (head + 1) % capacity
        if (count < capacity) count += 1
        // Re-scan the window (≤ 60 reads once a second) so the peak really is the window's.
        var pd = 0.0
        var pu = 0.0
        for (i in 0 until count) {
            pd = maxOf(pd, down[i]); pu = maxOf(pu, up[i])
        }
        peakDown = pd
        peakUp = pu
    }

    fun clear() {
        head = 0
        count = 0
        peakDown = 0.0
        peakUp = 0.0
    }
}

/**
 * Live area chart of the tunnel's throughput. Download is the lit curve (accent green),
 * upload the quiet one (accent blue), both under a soft gradient fill; the newest sample
 * carries a breathing head. The vertical scale is the window's peak with headroom so a
 * burst never clips, and it eases between values rather than snapping (the chart "breathes"
 * with the link). The chart draws a resting baseline while the session is idle.
 *
 * [tick] is a lambda returning any value that changes whenever [history] gained a sample (a
 * Compose state read). Reading it here re-composes this one composable — and nothing above it —
 * once a second, which re-reads the window peak and eases the vertical scale to it.
 */
@Composable
fun SpeedHistoryChart(
    history: SpeedHistory,
    tick: () -> Int,
    modifier: Modifier = Modifier,
    downColor: Color = Design.green,
    upColor: Color = Design.accent,
    live: Boolean = true,
    height: Dp = 64.dp,
) {
    // The vertical scale eases: a burst lifts the chart smoothly instead of jumping. It follows the
    // window's peak with headroom, so a new maximum never clips and the curve sits in the upper band.
    // Keyed on the tick: a new sample re-composes this one composable (nothing above it), which
    // re-reads the window peak and eases the scale toward it; the Canvas reads the eased value in
    // its draw phase, so each animation frame redraws only the chart.
    val rawMax = maxOf(history.peakDown, history.peakUp, 1.0)
    val scaleMax by animateFloatAsState(
        targetValue = rawMax.toFloat(),
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "chartScale",
    )
    tick() // the read that re-composes this composable once a second
    val glow = if (live) {
        rememberInfiniteTransition(label = "chartHead").animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(Motion.PERIOD_BREATH, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "chartHeadAlpha",
        )
    } else {
        remember { mutableStateOf(0.8f) }
    }
    // The clip is the layer: everything below invalidates inside it. The curves, their fill and the grid
    // are built in the cache block — re-built once per sample (the tick read) and for the ~700 ms the
    // vertical scale eases after a new peak — while the breathing head is read in the draw block only,
    // so its 60 fps cost is three circles, never a path or a gradient.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .drawWithCache {
                val w = size.width
                val h = size.height
                tick() // the read that re-composes this composable once a second (and re-builds this cache)
                val down = history.downSeries()
                val up = history.upSeries()
                val n = down.size
                val maxV = scaleMax.toDouble().coerceAtLeast(1.0)
                // Inset by the head's halo so the newest point (and its glow) is never cut by the edge.
                val padX = 6.dp.toPx()
                val innerW = (w - padX * 2f).coerceAtLeast(1f)
                // The line is right-anchored: the window fills from the right as the session ages, so the
                // chart "grows" into place over its first minute rather than sliding in from the left.
                val stepX = innerW / (history.capacity - 1).coerceAtLeast(1).toFloat()
                val startX = padX + innerW - stepX * (n - 1).coerceAtLeast(0)
                val y = { v: Double -> (h - (v / maxV).coerceIn(0.0, 1.0) * h * 0.92f).toFloat() }
                val grid = Color.White.copy(alpha = 0.06f)
                val gridYs = FloatArray(3) { i -> h * (i + 1) / 4f }
                val upPath = Path()
                val downPath = Path()
                val fill = Path()
                var headX = 0f
                var headY = h * 0.92f
                var leadIn = false
                var leadY = 0f
                if (n > 0) {
                    for (i in 0 until n) {
                        val x = startX + stepX * i
                        val yy = y(up[i])
                        if (i == 0) upPath.moveTo(x, yy) else upPath.lineTo(x, yy)
                    }
                    for (i in 0 until n) {
                        val x = startX + stepX * i
                        val yy = y(down[i])
                        if (i == 0) downPath.moveTo(x, yy) else downPath.lineTo(x, yy)
                    }
                    fill.addPath(downPath)
                    fill.lineTo(startX + stepX * (n - 1), h)
                    fill.lineTo(startX, h)
                    fill.close()
                    headX = startX + stepX * (n - 1)
                    headY = y(down[n - 1])
                    // Lead-in: while the window is still filling, a faint flat run from the left edge to the
                    // first sample keeps the chart reading as one curve instead of a floating fragment.
                    leadIn = startX - padX > 1f
                    leadY = y(down[0])
                }
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(downColor.copy(alpha = 0.32f), downColor.copy(alpha = 0.02f), Color.Transparent),
                    startY = 0f,
                    endY = h,
                )
                onDrawBehind {
                    if (w <= 0f || h <= 0f) return@onDrawBehind
                    for (gy in gridYs) drawLine(grid, Offset(0f, gy), Offset(w, gy), strokeWidth = 1.dp.toPx())
                    if (n == 0) {
                        // Idle: a flat line along the floor so the chart is never an empty box.
                        drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, h * 0.92f), Offset(w, h * 0.92f), strokeWidth = 1.dp.toPx())
                        return@onDrawBehind
                    }
                    if (leadIn) {
                        drawLine(downColor.copy(alpha = 0.22f), Offset(padX, leadY), Offset(startX, leadY), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                    }
                    // Upload — the quiet curve behind the download.
                    drawPath(upPath, color = upColor.copy(alpha = 0.55f), style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(fill, brush = fillBrush)
                    drawPath(downPath, color = downColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    // The head: a bright dot at the newest sample with a breathing halo (the only per-frame read).
                    val headR = 3.dp.toPx()
                    val c = Offset(headX, headY)
                    drawCircle(color = downColor.copy(alpha = 0.28f * glow.value), radius = headR * 3.2f, center = c)
                    drawCircle(color = downColor.copy(alpha = 0.22f), radius = headR * 1.9f, center = c)
                    drawCircle(color = Color.White.copy(alpha = 0.95f), radius = headR * 0.7f, center = c)
                }
            },
    )
}

/**
 * Ranked horizontal bars for the strongest measured edges (score 0..1). Bars glide to their
 * value (each in its own graphics layer), the active one carries a soft glow, and the rest are
 * matte. Built for the scout card: a list of (label, score, active) in ranked order.
 */
@Composable
fun RankedBars(
    entries: List<Pair<String, Float>>,
    activeLabel: String?,
    modifier: Modifier = Modifier,
    color: Color = Design.accent,
    activeColor: Color = Design.green,
    barHeight: Dp = 6.dp,
    labelWidth: Dp = 64.dp,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        entries.take(4).forEach { entry ->
            val label = entry.first
            val score = entry.second
            val active = label == activeLabel
            val f by animateFloatAsState(
                targetValue = score.coerceIn(0f, 1f),
                animationSpec = tween(650, easing = FastOutSlowInEasing),
                label = "rankBar",
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    color = if (active) activeColor else Design.secondaryText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(labelWidth),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(50))
                        .background(Design.trackIdle),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(f)
                            .height(barHeight)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) activeColor else color),
                    )
                }
            }
        }
    }
}

/**
 * Latency sparkline: the last [values] ping samples as one thin line with a dotted average.
 * Values are milliseconds; the scale is the window's max with headroom.
 */
@Composable
fun LatencySparkline(values: List<Long>, modifier: Modifier = Modifier, color: Color = Design.accent, height: Dp = 22.dp) {
    Canvas(modifier = modifier.height(height)) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val v = values.filter { it >= 0 }
        if (v.size < 2) {
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1.dp.toPx())
            return@Canvas
        }
        val maxV = v.max().toFloat().coerceAtLeast(1f) * 1.15f
        val stepX = w / (v.size - 1)
        val path = Path()
        v.forEachIndexed { i, ms ->
            val x = stepX * i
            val yy = h - (ms.toFloat() / maxV) * h
            if (i == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
        }
        val avg = v.average().toFloat()
        val avgY = h - (avg / maxV) * h
        drawLine(
            color.copy(alpha = 0.35f),
            Offset(0f, avgY),
            Offset(w, avgY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)),
        )
        drawPath(path, color, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lx = stepX * (v.size - 1)
        val ly = h - (v.last().toFloat() / maxV) * h
        drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(lx, ly))
    }
}

/**
 * Ring gauge: a 270° arc that fills to [fraction] (0..1) with a soft track, a rounded cap and
 * a faint inner glow. Used for the live link quality score. The value eases; the glow pulses
 * only while [live].
 */
@Composable
fun RingGauge(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = Design.green,
    live: Boolean = true,
    stroke: Dp = 5.dp,
    content: @Composable () -> Unit = {},
) {
    val f by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(800, easing = FastOutSlowInEasing),
        label = "gauge",
    )
    val pulse = if (live) {
        rememberInfiniteTransition(label = "gaugePulse").animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(Motion.PERIOD_BREATH, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "gaugePulseA",
        )
    } else {
        remember { mutableStateOf(0.8f) }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // The sweep brush and the geometry live in the cache block; the eased value and the breathing
        // glow are read in the draw block only, so a frame costs two arcs and nothing is allocated.
        Spacer(
            modifier = Modifier.fillMaxSize().drawWithCache {
                val r = size.minDimension / 2f - stroke.toPx()
                val topLeft = Offset(size.width / 2f - r, size.height / 2f - r)
                val arcSize = Size(r * 2f, r * 2f)
                val arcStroke = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
                val glowStroke = Stroke(width = stroke.toPx() * 2.4f, cap = StrokeCap.Round)
                val progress = Brush.sweepGradient(listOf(color.copy(alpha = 0.65f), color, color.copy(alpha = 0.85f)))
                onDrawBehind {
                    // Track
                    drawArc(
                        color = Design.trackIdle,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = arcStroke,
                    )
                    // Progress + its soft inner glow, breathing while live.
                    val v = f
                    if (v > 0.005f) {
                        drawArc(
                            brush = progress,
                            startAngle = 135f,
                            sweepAngle = 270f * v,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = arcStroke,
                        )
                        drawArc(
                            color = color.copy(alpha = 0.18f * pulse.value),
                            startAngle = 135f,
                            sweepAngle = 270f * v,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = glowStroke,
                        )
                    }
                }
            },
        )
        content()
    }
}
