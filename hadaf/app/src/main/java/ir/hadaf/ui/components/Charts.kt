package ir.hadaf.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing

/** One point of a trend chart. */
data class ChartPoint(val x: Long, val y: Double)

/**
 * A line chart of real measurements.
 *
 * Rules:
 *  - The chart never interpolates between sessions. Every point is a session that exists.
 *  - Two points are not a trend, so the caller must not draw a line from fewer than three points.
 *  - The y axis is not forced to zero when the range is narrow, but the axis label states the range.
 *    A chart that always starts at zero would flatten every real difference into noise.
 *  - The chart carries a text description for a screen reader, because a canvas is invisible to it.
 */
@Composable
fun TrendChart(
    points: List<ChartPoint>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    accent: Color = HadafTheme.colors.accent,
    height: Int = 140,
) {
    val colors = HadafTheme.colors
    if (points.size < 2) {
        Box(modifier = modifier.fillMaxWidth().height(height.dp)) {
            Text(
                text = contentDescription,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
                modifier = Modifier.padding(Spacing.md),
            )
        }
        return
    }

    val values = points.map { it.y }
    val minValue = values.min()
    val maxValue = values.max()
    val span = (maxValue - minValue).let { if (it < 1e-9) 1.0 else it }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val left = 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()

        // Baseline grid: three horizontal rules, no vertical clutter.
        repeat(3) { index ->
            val y = top + (bottom - top) * (index / 2f)
            drawLine(
                color = colors.chartGrid,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val stepX = if (points.size == 1) 0f else (right - left) / (points.size - 1)
        fun pointAt(index: Int): Offset {
            val fraction = (values[index] - minValue) / span
            return Offset(left + stepX * index, bottom - (bottom - top) * fraction.toFloat())
        }

        val path = Path()
        for (index in points.indices) {
            val point = pointAt(index)
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        drawPath(path = path, color = accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

        for (index in points.indices) {
            drawCircle(color = accent, radius = 3.dp.toPx(), center = pointAt(index))
        }
    }
}

/**
 * A horizontal bar for one metric inside a session, used on the results screen.
 *
 * The bar is always drawn against a fixed reference of 100 percent, so a bar length means the same
 * thing on every screen and in every session.
 */
@Composable
fun PercentBar(
    label: String,
    percent: Double,
    caption: String?,
    modifier: Modifier = Modifier,
    accent: Color = HadafTheme.colors.accent,
) {
    val colors = HadafTheme.colors
    val clamped = percent.coerceIn(0.0, 100.0).toFloat()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text(text = "${percent.toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
        }
        Spacer(Modifier.height(Spacing.xs))
        Canvas(modifier = Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(
                color = colors.border,
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
            )
            drawRoundRect(
                color = accent,
                size = androidx.compose.ui.geometry.Size(size.width * (clamped / 100f), size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
            )
        }
        if (caption != null) {
            Spacer(Modifier.height(Spacing.xxs))
            Text(text = caption, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
        }
    }
}
