package ir.hadaf.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Palette

/**
 * The NEXUS CORE mark, drawn with the Canvas API so that it scales without a resample.
 *
 * Geometry is the same as `design/logo/nexus-core-master.svg`, expressed on a 512 unit grid and
 * mapped onto the requested size. The gap in each ring is the measurement tick of an aiming
 * target: it is a deliberate part of the mark, not a rendering artefact.
 *
 * Drawing it in code rather than inflating a vector keeps the splash animation cheap: the mark
 * animates its ring progress without rasterising a bitmap on every frame.
 *
 * @param progress 0 to 1. Rings are drawn up to this fraction. The splash animates it; every other
 * screen passes 1.
 */
@Composable
fun NexusCoreMark(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    progress: Float = 1f,
    monochrome: Boolean = false,
) {
    val colors = HadafTheme.colors
    val outer = if (monochrome) colors.textPrimary else Palette.VioletLine
    val middle = if (monochrome) colors.textPrimary else colors.accent
    val inner = if (monochrome) colors.textPrimary else colors.accentSoft
    val core = if (monochrome) colors.textPrimary else colors.gold

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "HADAF" },
    ) {
        val unit = this.size.minDimension / 512f
        fun x(value: Float) = value * unit
        val centre = Offset(x(256f), x(256f))

        fun ring(radius: Float, strokeWidth: Float, color: androidx.compose.ui.graphics.Color) {
            val arcSize = Size(x(radius * 2f), x(radius * 2f))
            val topLeft = Offset(centre.x - x(radius), centre.y - x(radius))
            val sweep = 296f * progress.coerceIn(0f, 1f)
            drawArc(
                color = color,
                startAngle = -148f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = x(strokeWidth), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = 212f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = x(strokeWidth), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }

        ring(radius = 172f, strokeWidth = 14f, color = outer)
        ring(radius = 116f, strokeWidth = 16f, color = middle)

        // The inner ring is complete: the trained habit is the one circle that closes.
        drawCircle(
            color = inner,
            radius = x(62f),
            center = centre,
            style = Stroke(width = x(10f)),
        )

        // Four-point focus star.
        val star = Path().apply {
            moveTo(centre.x, centre.y - x(70f))
            cubicTo(
                centre.x + x(10f), centre.y - x(30f),
                centre.x + x(30f), centre.y - x(10f),
                centre.x + x(70f), centre.y,
            )
            cubicTo(
                centre.x + x(30f), centre.y + x(10f),
                centre.x + x(10f), centre.y + x(30f),
                centre.x, centre.y + x(70f),
            )
            cubicTo(
                centre.x - x(10f), centre.y + x(30f),
                centre.x - x(30f), centre.y + x(10f),
                centre.x - x(70f), centre.y,
            )
            cubicTo(
                centre.x - x(30f), centre.y - x(10f),
                centre.x - x(10f), centre.y - x(30f),
                centre.x, centre.y - x(70f),
            )
            close()
        }
        drawPath(star, color = core)
        drawCircle(color = if (monochrome) colors.textPrimary else Palette.WarmIvory, radius = x(16f), center = centre)
    }
}
