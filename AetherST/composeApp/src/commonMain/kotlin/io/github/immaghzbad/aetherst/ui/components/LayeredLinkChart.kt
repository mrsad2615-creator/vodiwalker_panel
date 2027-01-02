package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.immaghzbad.aetherst.shared.model.ScoutSample
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** One point of a series (x in 0..1 of the window, y in 0..1 of its own scale). */
data class ChartPoint(val x: Float, val y: Float)

/**
 * A professional multi-layer chart for the agent's link history: a line for the round trip, a soft area for the
 * throughput, a dashed reference for the RTT the link was locked on at, and a grid behind all of it. Every layer
 * is its own path with a cached gradient; the whole picture draws on once (left to right) when data first appears
 * and afterwards only the newest point arrives, so the chart is alive without ever flashing. Pure Canvas with the
 * progress read in the draw phase: no recomposition per frame.
 */
@Composable
fun LayeredLinkChart(
    samples: List<ScoutSample>,
    baselineRttMs: Int,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
    accent: Color = MaterialTheme.colorScheme.primary,
    throughputColor: Color = Color(0xFF34C759),
    referenceColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    gridColor: Color = MaterialTheme.colorScheme.outlineVariant,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val drawProgress = remember { Animatable(0f) }
    LaunchedEffect(samples.isNotEmpty()) {
        if (samples.isNotEmpty()) {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(1f, tween(Motion.DUR_SLOW * 2, easing = FastOutSlowInEasing))
        }
    }

    // Two independent scales in one picture: RTT on the left axis, throughput on the right.
    val rttMax = remember(samples, baselineRttMs) {
        val live = samples.maxOfOrNull { it.rttMs }?.coerceAtLeast(0) ?: 0
        cleanMax(maxOf(live.toFloat(), max(baselineRttMs, 0) * 1.25f, 600f))
    }
    val kbpsMax = remember(samples) {
        cleanMax((samples.maxOfOrNull { if (it.kbps > 0) it.kbps else 0 } ?: 0).toFloat().coerceAtLeast(1000f))
    }
    val linePoints = remember(samples, rttMax) {
        val n = (samples.size - 1).coerceAtLeast(1)
        samples.mapIndexed { i, s -> ChartPoint(i.toFloat() / n, (s.rttMs.coerceAtLeast(0) / rttMax).coerceIn(0f, 1f)) }
    }
    val tpPoints = remember(samples, kbpsMax) {
        val n = (samples.size - 1).coerceAtLeast(1)
        samples.mapIndexed { i, s -> ChartPoint(i.toFloat() / n, if (s.kbps > 0) (s.kbps / kbpsMax).coerceIn(0f, 1f) else Float.NaN) }
    }
    val reference = (baselineRttMs / rttMax).coerceIn(0f, 1f)

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember(labelColor) { TextStyle(fontSize = 9.sp, color = labelColor) }
    val tpLabelStyle = remember(throughputColor) { TextStyle(fontSize = 9.sp, color = throughputColor.copy(alpha = 0.85f)) }
    val dash = 6.dp
    val gap = 6.dp

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f || linePoints.isEmpty()) return@Canvas
            val labelW = 34.dp.toPx()
            val plotW = (w - 2 * labelW).coerceAtLeast(1f)
            val plotH = (h - 6.dp.toPx()).coerceAtLeast(1f)
            val top = 3.dp.toPx()
            val left = labelW
            fun px(x: Float) = left + x * plotW
            fun py(y: Float) = top + (1f - y) * plotH
            val progress = drawProgress.value
            val linePx = 2.dp.toPx()
            val dotPx = 3.dp.toPx()

            // Layer 0 — grid: three horizontal guides.
            for (g in 0..2) {
                val y = top + plotH * g / 2f
                drawLine(gridColor.copy(alpha = 0.35f), Offset(left, y), Offset(left + plotW, y), strokeWidth = 0.75.dp.toPx())
            }

            // Layer 1 — throughput: a light gradient area with its own line, behind the RTT.
            val tp = tpPoints.filter { !it.y.isNaN() }
            if (tp.size >= 2) {
                val area = Path()
                area.moveTo(px(tp.first().x), py(0f))
                tp.forEach { area.lineTo(px(it.x), py(it.y)) }
                area.lineTo(px(tp.last().x), py(0f))
                area.close()
                val brush = Brush.verticalGradient(
                    colors = listOf(throughputColor.copy(alpha = 0.32f), throughputColor.copy(alpha = 0.02f)),
                    startY = top,
                    endY = top + plotH,
                )
                clipRect(left = left, right = left + plotW * progress) { drawPath(area, brush) }
                val tpLine = Path()
                tpLine.moveTo(px(tp.first().x), py(tp.first().y))
                tp.drop(1).forEach { tpLine.lineTo(px(it.x), py(it.y)) }
                clipRect(left = left, right = left + plotW * progress) {
                    drawPath(tpLine, throughputColor.copy(alpha = 0.9f), style = Stroke(width = linePx * 0.75f, cap = StrokeCap.Round))
                }
            }

            // Layer 2 — the locked-on reference: the «still fine» band above the dashed line.
            if (baselineRttMs > 0) {
                val y = py(reference)
                val band = Brush.verticalGradient(listOf(referenceColor.copy(alpha = 0.07f), Color.Transparent), startY = top, endY = y)
                clipRect(left = left, right = left + plotW * progress) { drawRect(brush = band, topLeft = Offset(left, top), size = Size(plotW, (y - top).coerceAtLeast(0f))) }
                var x = left
                val endX = left + plotW * progress
                while (x < endX) {
                    drawLine(referenceColor.copy(alpha = 0.55f), Offset(x, y), Offset(minOf(x + dash.toPx(), endX), y), strokeWidth = 0.75.dp.toPx())
                    x += dash.toPx() + gap.toPx()
                }
            }

            // Layer 3 — the round trip: a soft glow, the hero line (lightly curved), and a dot on the live end.
            if (linePoints.size >= 2) {
                val line = Path()
                line.moveTo(px(linePoints.first().x), py(linePoints.first().y))
                for (i in 1 until linePoints.size) {
                    val a = linePoints[i - 1]
                    val b = linePoints[i]
                    val cx = (px(a.x) + px(b.x)) / 2f
                    line.cubicTo(cx, py(a.y), cx, py(b.y), px(b.x), py(b.y))
                }
                clipRect(left = left, right = left + plotW * progress) {
                    drawPath(line, accent.copy(alpha = 0.16f), style = Stroke(width = linePx * 3.5f, cap = StrokeCap.Round))
                    drawPath(line, accent, style = Stroke(width = linePx, cap = StrokeCap.Round))
                }
                val last = linePoints.last()
                if (px(last.x) <= left + plotW * progress) {
                    drawCircle(accent.copy(alpha = 0.25f), radius = dotPx * 2.2f, center = Offset(px(last.x), py(last.y)))
                    drawCircle(accent, radius = dotPx, center = Offset(px(last.x), py(last.y)))
                }
            } else {
                drawCircle(accent, radius = dotPx, center = Offset(px(linePoints[0].x), py(linePoints[0].y)))
            }

            // Layer 4 — axes: RTT scale left, throughput scale right (drawn last so they sit on top of nothing).
            fun label(text: String, at: Offset, style: TextStyle, right: Boolean) {
                val layout = textMeasurer.measure(text, style)
                val x = if (right) at.x - layout.size.width else at.x
                drawText(layout, topLeft = Offset(x, at.y - layout.size.height / 2f))
            }
            label("${rttMax.toInt()}", Offset(left - 4.dp.toPx(), top), labelStyle, right = true)
            label("${(rttMax / 2f).toInt()}", Offset(left - 4.dp.toPx(), top + plotH / 2f), labelStyle, right = true)
            label("0", Offset(left - 4.dp.toPx(), top + plotH), labelStyle, right = true)
            if (tp.size >= 2) {
                label("${(kbpsMax / 1000f).roundToInt()}M", Offset(left + plotW + 4.dp.toPx(), top), tpLabelStyle, right = false)
                label("0", Offset(left + plotW + 4.dp.toPx(), top + plotH), tpLabelStyle, right = false)
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendSwatch(accent, "rtt")
            Spacer(Modifier.width(14.dp))
            LegendSwatch(throughputColor, "kb/s")
            Spacer(Modifier.width(14.dp))
            LegendSwatch(referenceColor, "ref", dashed = true)
        }
    }
}

@Composable
private fun LegendSwatch(color: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(14.dp).height(8.dp)) {
            val mid = size.height / 2f
            if (dashed) {
                drawLine(color, Offset(0f, mid), Offset(size.width * 0.45f, mid), strokeWidth = 2f, cap = StrokeCap.Round)
                drawLine(color, Offset(size.width * 0.65f, mid), Offset(size.width, mid), strokeWidth = 2f, cap = StrokeCap.Round)
            } else {
                drawLine(color, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 3f, cap = StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(5.dp))
        androidx.compose.material3.Text(label, fontSize = 10.sp, color = color, fontWeight = FontWeight.Medium)
    }
}

private fun cleanMax(v: Float): Float = when {
    v <= 500f -> 500f
    v <= 1000f -> 1000f
    v <= 2000f -> 2000f
    else -> ceil(v / 1000f) * 1000f
}
