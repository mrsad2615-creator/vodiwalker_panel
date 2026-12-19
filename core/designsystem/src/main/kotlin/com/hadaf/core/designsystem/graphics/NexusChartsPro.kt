package com.hadaf.core.designsystem.graphics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * HADAF charts, drawn rather than sketched.
 *
 * Every chart in this file shares one grammar: a plot area with real gutters, tick lines
 * that are labelled, a curve with weight and light behind it, a threshold the eye can
 * find without reading numbers, and a reveal that arrives instead of appearing. Colour
 * alone is not information — position, height, area, and the printed number are.
 *
 * All sizes are in dp at the call site and converted inside the draw scope, so the same
 * composable is correct on a 5" phone and a tablet without a second layout.
 */

private fun axisTextStyle(base: TextStyle, color: Color): TextStyle =
    base.copy(fontSize = 9.sp, color = color)

private fun shortLabName(lab: LaboratoryId, language: AppLanguage): String = when (language) {
    AppLanguage.FA -> when (lab) {
        LaboratoryId.VISION -> "بینایی"
        LaboratoryId.TYPE -> "تایپ"
        LaboratoryId.READ -> "خواندن"
        LaboratoryId.BRAIN -> "تمرکز"
    }
    AppLanguage.EN -> when (lab) {
        LaboratoryId.VISION -> "VISION"
        LaboratoryId.TYPE -> "TYPE"
        LaboratoryId.READ -> "READ"
        LaboratoryId.BRAIN -> "BRAIN"
    }
}

/**
 * A longitudinal series with axes, ticks, a graded area and a marked pass bar.
 *
 * [passBar] is drawn as a dashed threshold because a trend line without its bar is a
 * mood, not a measurement: the person needs to see where the line stands relative to
 * the number that decides the stage.
 */
@Composable
fun NexusTrendChartPro(
    series: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier,
    unitSuffix: String = "",
    passBar: Float? = null
) {
    val colors = NexusTheme.colors
    val language = NexusTheme.language
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "trendReveal"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas

        val leftGutter = 30.dp.toPx()
        val bottomGutter = 16.dp.toPx()
        val topPad = 10.dp.toPx()
        val rightPad = 8.dp.toPx()
        val plotWidth = size.width - leftGutter - rightPad
        val plotHeight = size.height - bottomGutter - topPad
        if (plotWidth <= 8f || plotHeight <= 8f) return@Canvas

        val values = if (series.isEmpty()) listOf(0f) else series
        var low = values.minOrNull() ?: 0f
        var high = values.maxOrNull() ?: 1f
        if (passBar != null) {
            low = min(low, passBar)
            high = max(high, passBar)
        }
        if (high - low < 0.5f) {
            high += 0.5f
            low -= 0.5f
        }
        val padding = (high - low) * 0.18f
        low -= padding
        high += padding
        val span = max(1e-4f, high - low)

        fun xAt(index: Int): Float = leftGutter + if (values.size <= 1) {
            plotWidth * 0.5f
        } else {
            plotWidth * index.toFloat() / (values.size - 1).toFloat()
        }

        fun yAt(value: Float): Float = topPad + plotHeight * (1f - (value - low) / span)

        val labelStyle = axisTextStyle(captionStyle, colors.inkMuted)

        for (tick in 0..3) {
            val fraction = tick / 3f
            val gridY = topPad + plotHeight * fraction
            drawLine(
                color = colors.inkMuted.copy(alpha = if (tick == 0 || tick == 3) 0.20f else 0.10f),
                start = Offset(leftGutter, gridY),
                end = Offset(size.width - rightPad, gridY),
                strokeWidth = 1f
            )
            val tickValue = high - span * fraction
            val label = NexusFormat.digits("${tickValue.roundToInt()}$unitSuffix", language)
            drawInlineLabel(measurer, label, 2.dp.toPx(), gridY, labelStyle)
        }

        if (passBar != null) {
            val barY = yAt(passBar)
            drawThresholdLine(
                start = Offset(leftGutter, barY),
                end = Offset(size.width - rightPad, barY),
                color = colors.prestigeGold,
                strokeWidth = 1.dp.toPx()
            )
            val barLabel = NexusFormat.digits(passBar.roundToInt().toString(), language)
            drawInlineLabel(
                measurer,
                barLabel,
                size.width - rightPad - 2.dp.toPx() - 10.dp.toPx(),
                barY - 7.dp.toPx(),
                axisTextStyle(captionStyle, colors.prestigeGold)
            )
        }

        val points = values.mapIndexed { index, value -> Offset(xAt(index), yAt(value)) }
        val curve = NexusGeometry.smoothPath(points)
        val area = NexusGeometry.areaUnder(points, topPad + plotHeight)

        clipRect(
            left = leftGutter,
            top = 0f,
            right = leftGutter + plotWidth * NexusGeometry.smoothstep(reveal),
            bottom = size.height
        ) {
            drawPath(
                path = area,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.34f),
                        accentColor.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    startY = topPad,
                    endY = topPad + plotHeight
                )
            )
            drawGlowStroke(curve, accentColor, width = 2.2.dp.toPx())
        }

        val revealedPoints = points.filter { it.x <= leftGutter + plotWidth * reveal }
        revealedPoints.forEachIndexed { index, point ->
            val isLast = index == revealedPoints.lastIndex && reveal > 0.98f
            drawLuminousDot(
                center = point,
                radius = if (isLast) 4.2.dp.toPx() else 2.6.dp.toPx(),
                color = accentColor
            )
        }

        drawLine(
            color = colors.inkMuted.copy(alpha = 0.32f),
            start = Offset(leftGutter, topPad + plotHeight),
            end = Offset(size.width - rightPad, topPad + plotHeight),
            strokeWidth = 1.1.dp.toPx()
        )

        val last = points.lastOrNull()
        if (last != null && reveal > 0.98f) {
            val chipLabel = NexusFormat.digits(
                "${values.last().roundToInt()}$unitSuffix",
                language
            )
            val layout = measurer.measure(
                androidx.compose.ui.text.AnnotatedString(chipLabel),
                style = axisTextStyle(captionStyle, accentColor)
            )
            val chipWidth = layout.size.width + 12.dp.toPx()
            val chipHeight = layout.size.height + 6.dp.toPx()
            val chipLeft = (last.x - chipWidth / 2f)
                .coerceIn(leftGutter, size.width - rightPad - chipWidth)
            val chipTop = (last.y - chipHeight - 8.dp.toPx()).coerceAtLeast(0f)
            drawRoundRect(
                color = accentColor.copy(alpha = 0.16f),
                topLeft = Offset(chipLeft, chipTop),
                size = Size(chipWidth, chipHeight),
                cornerRadius = CornerRadius(chipHeight / 2f, chipHeight / 2f)
            )
            drawRoundRect(
                color = accentColor.copy(alpha = 0.55f),
                topLeft = Offset(chipLeft, chipTop),
                size = Size(chipWidth, chipHeight),
                cornerRadius = CornerRadius(chipHeight / 2f, chipHeight / 2f),
                style = Stroke(width = 1f)
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    chipLeft + 6.dp.toPx(),
                    chipTop + 3.dp.toPx()
                )
            )
        }
    }
}

/**
 * The four studios, each on its own axis, with the ring grid a radar needs to be read.
 *
 * Values arrive normalised to 0..1. The polygon is filled with a radial gradient that
 * brightens toward the centre, which encodes "distance from the middle" the same way the
 * rings do, so the shape can be read at a glance and then checked against the rings.
 */
@Composable
fun NexusRadarChartPro(
    scores: Map<LaboratoryId, Float>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val language = NexusTheme.language
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel
    val labs = listOf(LaboratoryId.VISION, LaboratoryId.TYPE, LaboratoryId.READ, LaboratoryId.BRAIN)

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "radarReveal"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 40f || size.height <= 40f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val labelPad = 22.dp.toPx()
        val radius = min(size.width, size.height) / 2f - labelPad
        if (radius <= 8f) return@Canvas

        for (ring in 1..4) {
            val fraction = ring / 4f
            val ringPath = NexusGeometry.polygonPath(
                labs.indices.map { index ->
                    NexusGeometry.polar(center, radius * fraction, NexusGeometry.axisAngle(index, labs.size))
                }
            )
            drawPath(
                path = ringPath,
                color = colors.inkMuted.copy(alpha = if (ring == 4) 0.26f else 0.13f),
                style = Stroke(width = if (ring == 4) 1.2.dp.toPx() else 1f)
            )
        }

        labs.forEachIndexed { index, lab ->
            val angle = NexusGeometry.axisAngle(index, labs.size)
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.18f),
                start = center,
                end = NexusGeometry.polar(center, radius, angle),
                strokeWidth = 1f
            )
            val labelAnchor = NexusGeometry.polar(center, radius + labelPad * 0.62f, angle)
            val label = shortLabName(lab, language)
            val accent = colors.accentForLab(lab)
            drawCenteredLabel(
                measurer = measurer,
                text = label,
                anchor = labelAnchor,
                style = axisTextStyle(captionStyle, accent)
            )
        }

        val shaped = labs.mapIndexed { index, lab ->
            val fraction = NexusGeometry.clamp01(
                (scores[lab] ?: 0.08f) * NexusGeometry.smoothstep(reveal)
            ).coerceAtLeast(0.06f)
            NexusGeometry.polar(center, radius * fraction, NexusGeometry.axisAngle(index, labs.size))
        }
        val shape = NexusGeometry.roundedPolygonPath(shaped, radius * 0.06f)

        drawPath(
            path = shape,
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.kineticAccent.copy(alpha = 0.42f),
                    colors.luminousHighlight.copy(alpha = 0.22f),
                    colors.luminousHighlight.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = center,
                radius = radius * 1.05f
            )
        )
        drawPath(
            path = shape,
            color = colors.luminousHighlight.copy(alpha = 0.30f),
            style = Stroke(width = 4.dp.toPx(), join = StrokeJoin.Round)
        )
        drawPath(
            path = shape,
            color = colors.luminousHighlight.copy(alpha = 0.85f),
            style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round)
        )

        shaped.forEachIndexed { index, point ->
            val lab = labs[index]
            val accent = colors.accentForLab(lab)
            drawLuminousDot(center = point, radius = 3.4.dp.toPx(), color = accent)
            // The number at the vertex: a radar without values is a shape, not a measurement.
            val percent = NexusFormat.percentInt(
                ((scores[lab] ?: 0f) * 100f).roundToInt().coerceIn(0, 100),
                language
            )
            drawCenteredLabel(
                measurer = measurer,
                text = percent,
                anchor = NexusGeometry.polar(
                    center,
                    (radius * NexusGeometry.clamp01(scores[lab] ?: 0.08f) - 13.dp.toPx())
                        .coerceAtLeast(8.dp.toPx()),
                    NexusGeometry.axisAngle(index, labs.size)
                ),
                style = axisTextStyle(captionStyle, accent)
            )
        }

        val mean = shaped.fold(center) { acc, point -> acc + (point - center) / shaped.size.toFloat() }
        drawCircle(
            color = colors.inkPrimary.copy(alpha = 0.55f),
            radius = 1.6.dp.toPx(),
            center = mean
        )
    }
}

/**
 * Reaction-time distribution: histogram bars, a density curve, and the anticipation band.
 *
 * The band under [prematureThresholdMs] is shaded because responses below it are not
 * fast answers, they are guesses, and a histogram that hides that invites the person to
 * read a guess as ability.
 */
@Composable
fun NexusHistogramPro(
    values: List<Double>,
    accentColor: Color,
    modifier: Modifier = Modifier,
    prematureThresholdMs: Double = 200.0
) {
    val colors = NexusTheme.colors
    val language = NexusTheme.language
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "histogramReveal"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        if (values.isEmpty()) {
            drawInlineLabel(
                measurer,
                NexusFormat.digits("—", language),
                size.width / 2f - 3.dp.toPx(),
                size.height / 2f,
                axisTextStyle(captionStyle, colors.inkMuted)
            )
            return@Canvas
        }

        val bottomGutter = 16.dp.toPx()
        val topPad = 8.dp.toPx()
        val leftGutter = 8.dp.toPx()
        val plotHeight = size.height - bottomGutter - topPad
        val plotWidth = size.width - leftGutter * 2f
        if (plotHeight <= 8f || plotWidth <= 8f) return@Canvas

        val sorted = values.sorted()
        val low = max(50.0, sorted.first() * 0.92)
        val high = max(low + 80.0, sorted.last() * 1.06)
        val binCount = 10
        val binWidth = (high - low) / binCount
        val bins = IntArray(binCount)
        values.forEach { value ->
            val index = (((value - low) / binWidth).toInt()).coerceIn(0, binCount - 1)
            bins[index] += 1
        }
        val peak = max(1, bins.maxOrNull() ?: 1)
        val slotWidth = plotWidth / binCount.toFloat()
        val barWidth = slotWidth * 0.66f

        val bandRight = leftGutter +
            plotWidth * ((prematureThresholdMs - low) / (high - low)).toFloat().coerceIn(0f, 1f)
        if (bandRight > leftGutter) {
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        colors.errorCrimson.copy(alpha = 0.14f),
                        colors.errorCrimson.copy(alpha = 0.02f)
                    ),
                    startX = leftGutter,
                    endX = bandRight
                ),
                topLeft = Offset(leftGutter, topPad),
                size = Size(bandRight - leftGutter, plotHeight)
            )
            drawLine(
                color = colors.errorCrimson.copy(alpha = 0.45f),
                start = Offset(bandRight, topPad),
                end = Offset(bandRight, topPad + plotHeight),
                strokeWidth = 1f
            )
        }

        val baseline = topPad + plotHeight
        bins.forEachIndexed { index, count ->
            val fraction = count.toFloat() / peak.toFloat()
            val barHeight = (plotHeight * 0.92f * fraction * NexusGeometry.smoothstep(reveal))
                .coerceAtLeast(if (count > 0) 3f else 0f)
            if (barHeight <= 0f) return@forEachIndexed
            val left = leftGutter + slotWidth * index + (slotWidth - barWidth) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.85f),
                        accentColor.copy(alpha = 0.30f)
                    ),
                    startY = baseline - barHeight,
                    endY = baseline
                ),
                topLeft = Offset(left, baseline - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            drawRoundRect(
                color = accentColor.copy(alpha = 0.35f),
                topLeft = Offset(left, baseline - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 1f)
            )
        }

        val mean = sorted.sum() / sorted.size
        val variance = sorted.sumOf { value -> (value - mean).pow(2) } / sorted.size
        val sigma = sqrt(max(variance, 1.0))
        // The curve is scaled to its own peak. Dividing by sigma or by a constant made the
        // density look like a decoration under the bars; a density curve is only readable
        // when its height is comparable to the histogram it sits on.
        val densities = (0..72).map { step ->
            val x = low + (high - low) * step / 72.0
            values.sumOf { value ->
                NexusGeometry.gaussian(x.toFloat(), mean.toFloat(), sigma.toFloat() * 1.6f).toDouble()
            }
        }
        val peakDensity = (densities.maxOrNull() ?: 0.0).coerceAtLeast(1e-9)
        val kdePoints = densities.mapIndexed { step, density ->
            val heightFraction = (density / peakDensity).toFloat().coerceIn(0f, 1f)
            Offset(
                leftGutter + plotWidth * step / 72f,
                baseline - plotHeight * 0.86f * heightFraction
            )
        }
        drawGlowStroke(
            NexusGeometry.smoothPath(kdePoints),
            colors.luminousHighlight.copy(alpha = 0.9f),
            width = 1.8.dp.toPx()
        )

        drawLine(
            color = colors.inkMuted.copy(alpha = 0.30f),
            start = Offset(leftGutter, baseline),
            end = Offset(size.width - leftGutter, baseline),
            strokeWidth = 1.1.dp.toPx()
        )
        drawInlineLabel(
            measurer,
            NexusFormat.ms(low, language),
            leftGutter,
            baseline + bottomGutter * 0.55f,
            axisTextStyle(captionStyle, colors.inkMuted)
        )
        val highLabel = NexusFormat.ms(high, language)
        val highLayout = measurer.measure(
            androidx.compose.ui.text.AnnotatedString(highLabel),
            style = axisTextStyle(captionStyle, colors.inkMuted)
        )
        drawText(
            textLayoutResult = highLayout,
            topLeft = Offset(
                size.width - leftGutter - highLayout.size.width,
                baseline + bottomGutter * 0.55f - highLayout.size.height / 2f
            )
        )
        drawCenteredLabel(
            measurer,
            NexusFormat.ms(mean, language),
            Offset(leftGutter + plotWidth * (((mean - low) / (high - low)).toFloat()), topPad + 4.dp.toPx()),
            axisTextStyle(captionStyle, colors.inkSecondary)
        )
    }
}

/**
 * Speed against accuracy, with the fitted line and the two zones that matter.
 *
 * A cloud of dots says nothing on its own. The regression line says which way the trade
 * went, and the shaded floor says where a run stops being a measurement of skill.
 */
@Composable
fun NexusScatterChartPro(
    pointsSpeedVsAccuracy: List<Pair<Float, Float>>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val language = NexusTheme.language
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "scatterReveal"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        val bottomGutter = 15.dp.toPx()
        val topPad = 8.dp.toPx()
        val leftGutter = 26.dp.toPx()
        val rightPad = 8.dp.toPx()
        val plotWidth = size.width - leftGutter - rightPad
        val plotHeight = size.height - bottomGutter - topPad
        if (plotWidth <= 8f || plotHeight <= 8f) return@Canvas

        val floor = topPad + plotHeight * (1f - 0.60f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    colors.errorCrimson.copy(alpha = 0.02f),
                    colors.errorCrimson.copy(alpha = 0.10f)
                ),
                startY = floor,
                endY = topPad + plotHeight
            ),
            topLeft = Offset(leftGutter, floor),
            size = Size(plotWidth, topPad + plotHeight - floor)
        )
        drawThresholdLine(
            start = Offset(leftGutter, floor),
            end = Offset(leftGutter + plotWidth, floor),
            color = colors.errorCrimson,
            strokeWidth = 1.dp.toPx()
        )

        for (tick in 0..2) {
            val gridY = topPad + plotHeight * tick / 2f
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.10f),
                start = Offset(leftGutter, gridY),
                end = Offset(leftGutter + plotWidth, gridY),
                strokeWidth = 1f
            )
        }
        listOf(1f, 0.6f).forEach { value ->
            val gridY = topPad + plotHeight * (1f - value)
            drawInlineLabel(
                measurer,
                NexusFormat.percentInt((value * 100).roundToInt(), language),
                2.dp.toPx(),
                gridY,
                axisTextStyle(captionStyle, colors.inkMuted)
            )
        }

        if (pointsSpeedVsAccuracy.isEmpty()) {
            drawCenteredLabel(
                measurer,
                NexusFormat.digits("—", language),
                Offset(leftGutter + plotWidth / 2f, topPad + plotHeight / 2f),
                axisTextStyle(captionStyle, colors.inkMuted)
            )
            return@Canvas
        }

        val speeds = pointsSpeedVsAccuracy.map { it.first }
        val minSpeed = speeds.minOrNull() ?: 0f
        val maxSpeed = max(minSpeed + 1f, speeds.maxOrNull() ?: 1f)

        fun xAt(speed: Float): Float =
            leftGutter + plotWidth * (((speed - minSpeed) / (maxSpeed - minSpeed)).coerceIn(0f, 1f))

        fun yAt(accuracy: Float): Float =
            topPad + plotHeight * (1f - accuracy.coerceIn(0f, 1f))

        val ordered = pointsSpeedVsAccuracy.sortedBy { it.first }
        val count = ordered.size.toFloat()
        val meanX = ordered.sumOf { it.first.toDouble() }.toFloat() / count
        val meanY = ordered.sumOf { it.second.toDouble() }.toFloat() / count
        var numerator = 0f
        var denominator = 0f
        ordered.forEach {
            numerator += (it.first - meanX) * (it.second - meanY)
            denominator += (it.first - meanX) * (it.first - meanX)
        }
        if (denominator > 1e-5f && ordered.size >= 3) {
            val slope = numerator / denominator
            val intercept = meanY - slope * meanX
            val startX = xAt(minSpeed)
            val endX = xAt(maxSpeed)
            val startY = yAt(intercept + slope * minSpeed)
            val endY = yAt(intercept + slope * maxSpeed)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        colors.verifiedMint.copy(alpha = 0.75f),
                        colors.luminousHighlight.copy(alpha = 0.75f)
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY)
                ),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val visibleCount = (ordered.size * NexusGeometry.smoothstep(reveal)).roundToInt()
            .coerceIn(0, ordered.size)
        ordered.take(visibleCount).forEach { (speed, accuracy) ->
            val dotColor = when {
                accuracy >= 0.80f -> colors.verifiedMint
                accuracy >= 0.60f -> colors.prestigeGold
                else -> colors.errorCrimson
            }
            drawLuminousDot(
                center = Offset(xAt(speed), yAt(accuracy)),
                radius = 3.2.dp.toPx(),
                color = dotColor
            )
        }

        drawLine(
            color = colors.inkMuted.copy(alpha = 0.30f),
            start = Offset(leftGutter, topPad + plotHeight),
            end = Offset(leftGutter + plotWidth, topPad + plotHeight),
            strokeWidth = 1.1.dp.toPx()
        )
        drawInlineLabel(
            measurer,
            NexusFormat.digits(maxSpeed.roundToInt().toString(), language),
            leftGutter + plotWidth - 18.dp.toPx(),
            topPad + plotHeight + bottomGutter * 0.55f,
            axisTextStyle(captionStyle, colors.inkMuted)
        )
    }
}

/**
 * A consistency grid: one tile per day, brightest where the person actually trained.
 *
 * The calendar is the only chart here that shows gaps as clearly as it shows work,
 * which is the point — a streak is not a score, it is a shape.
 */
@Composable
fun NexusConsistencyHeatmap(
    dailyValues: List<Float>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel
    val language = NexusTheme.language

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        if (dailyValues.isEmpty()) return@Canvas

        val columns = (dailyValues.size + 6) / 7
        val gap = 3.dp.toPx()
        val tile = min(
            (size.width - gap * (columns - 1)) / columns,
            (size.height - gap * 6) / 7
        )
        if (tile <= 2f) return@Canvas
        val gridWidth = tile * columns + gap * (columns - 1)
        val startX = (size.width - gridWidth) / 2f

        dailyValues.forEachIndexed { index, value ->
            val column = index / 7
            val row = index % 7
            val intensity = NexusGeometry.clamp01(value)
            val left = startX + column * (tile + gap)
            val top = row * (tile + gap)
            val base = colors.inkMuted.copy(alpha = 0.10f)
            val filled = colors.accentForLab(LaboratoryId.READ)
            drawRoundRect(
                brush = if (intensity <= 0.01f) {
                    Brush.linearGradient(listOf(base, base))
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            filled.copy(alpha = 0.28f + 0.62f * intensity),
                            filled.copy(alpha = 0.16f + 0.44f * intensity)
                        ),
                        startY = top,
                        endY = top + tile
                    )
                },
                topLeft = Offset(left, top),
                size = Size(tile, tile),
                cornerRadius = CornerRadius(tile * 0.28f, tile * 0.28f)
            )
            if (intensity > 0.55f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.10f * intensity),
                    topLeft = Offset(left, top),
                    size = Size(tile, tile * 0.45f),
                    cornerRadius = CornerRadius(tile * 0.28f, tile * 0.28f)
                )
            }
        }

        val legendY = 7 * (tile + gap) + 4.dp.toPx()
        if (legendY + 10.dp.toPx() < size.height) {
            drawInlineLabel(
                measurer,
                NexusFormat.digits(dailyValues.size.toString(), language),
                startX,
                legendY + 5.dp.toPx(),
                axisTextStyle(captionStyle, colors.inkMuted)
            )
        }
    }
}

/**
 * A segmented ring gauge: the number that matters, with the arc behind it.
 *
 * The arc is segmented so the person can count progress without a label, and the tick
 * ring behind it makes 25 %, 50 % and 75 % findable at a glance.
 */
@Composable
fun NexusGaugeRing(
    progress: Float,
    label: String,
    caption: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel
    val metricStyle = NexusTheme.typography.metricTabularLarge
    val animated by animateFloatAsState(
        targetValue = NexusGeometry.clamp01(progress),
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "gaugeSweep"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = min(size.width, size.height) / 2f - 6.dp.toPx()
        if (radius <= 8f) return@Canvas
        val strokeWidth = radius * 0.22f
        val arcRadius = radius - strokeWidth / 2f
        val startAngle = 135f
        val sweep = 270f

        drawArc(
            color = colors.inkMuted.copy(alpha = 0.12f),
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        for (segment in 0 until 40) {
            val angle = Math.toRadians((startAngle + sweep * segment / 39f).toDouble())
            val inner = NexusGeometry.polar(center, arcRadius - strokeWidth * 0.9f, angle.toFloat())
            val outer = NexusGeometry.polar(center, arcRadius - strokeWidth * 1.25f, angle.toFloat())
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.18f),
                start = inner,
                end = outer,
                strokeWidth = 1f
            )
        }

        drawArc(
            brush = Brush.sweepGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.55f),
                    accentColor,
                    accentColor.copy(alpha = 0.85f)
                ),
                center = center
            ),
            startAngle = startAngle,
            sweepAngle = sweep * animated,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        val endAngle = Math.toRadians((startAngle + sweep * animated).toDouble()).toFloat()
        val head = NexusGeometry.polar(center, arcRadius, endAngle)
        drawLuminousDot(center = head, radius = strokeWidth * 0.30f, color = accentColor)

        val labelLayout = measurer.measure(
            androidx.compose.ui.text.AnnotatedString(label),
            style = metricStyle.copy(
                color = colors.inkPrimary,
                fontSize = (radius * 0.42f).toSp()
            )
        )
        drawText(
            textLayoutResult = labelLayout,
            topLeft = Offset(
                center.x - labelLayout.size.width / 2f,
                center.y - labelLayout.size.height * 0.62f
            )
        )
        if (caption.isNotEmpty()) {
            val captionLayout = measurer.measure(
                androidx.compose.ui.text.AnnotatedString(caption),
                style = axisTextStyle(captionStyle, colors.inkSecondary)
            )
            drawText(
                textLayoutResult = captionLayout,
                topLeft = Offset(
                    center.x - captionLayout.size.width / 2f,
                    center.y + labelLayout.size.height * 0.42f
                )
            )
        }
    }
}

/**
 * The stage ladder as a road: a serpentine with a node per stage.
 *
 * A number "7 / 36" is true and unreadable. The same fact as a road with cleared nodes,
 * an open node and milestone crests tells the person where they are and how far the path
 * runs, in one look, without a paragraph.
 */
@Composable
fun NexusLadderRoadMap(
    stageCount: Int,
    cleared: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val measurer = rememberTextMeasurer()
    val captionStyle = NexusTheme.typography.captionLabel
    val language = NexusTheme.language
    val safeStages = stageCount.coerceIn(1, 240)
    val safeCleared = cleared.coerceIn(0, safeStages)

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
        label = "ladderReveal"
    )

    Canvas(modifier = modifier) {
        if (size.width <= 24f || size.height <= 24f) return@Canvas
        val horizontalPad = 14.dp.toPx()
        val verticalPad = 14.dp.toPx()
        val roadWidth = size.width - horizontalPad * 2f
        val roadHeight = size.height - verticalPad * 2f
        if (roadWidth <= 8f || roadHeight <= 8f) return@Canvas

        val nodes = safeStages.coerceAtMost(48)
        val points = (0 until nodes).map { index ->
            val fraction = if (nodes <= 1) 0.5f else index.toFloat() / (nodes - 1).toFloat()
            Offset(
                x = horizontalPad + roadWidth * fraction,
                y = verticalPad + roadHeight * (0.5f + 0.32f * sin(fraction * PI.toFloat() * 3.2f))
            )
        }
        val road = NexusGeometry.smoothPath(points, tension = 0.18f)

        drawGlowStroke(
            road,
            colors.inkMuted.copy(alpha = 0.55f),
            width = 1.4.dp.toPx(),
            haloSpread = 1.dp.toPx(),
            haloLayers = 2
        )

        val clearedNodes = (safeCleared.toFloat() / safeStages.toFloat() * nodes)
            .coerceIn(0f, nodes.toFloat())
        val walkedCount = (clearedNodes * NexusGeometry.smoothstep(reveal)).roundToInt()
        if (walkedCount >= 2) {
            val walked = NexusGeometry.smoothPath(points.take(walkedCount))
            drawGlowStroke(walked, accentColor, width = 2.6.dp.toPx(), haloSpread = 2.dp.toPx())
        }

        points.forEachIndexed { index, point ->
            val isCleared = index < walkedCount
            val isFrontier = index == walkedCount
            val isMilestone = index % 6 == 0 || index == points.lastIndex
            val radius = when {
                isMilestone -> 4.2.dp.toPx()
                isFrontier -> 3.8.dp.toPx()
                else -> 2.4.dp.toPx()
            }
            when {
                isCleared -> drawLuminousDot(point, radius, accentColor)
                isFrontier -> {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.16f),
                        radius = radius * 2.8f,
                        center = point
                    )
                    drawCircle(
                        color = accentColor,
                        radius = radius,
                        center = point,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
                else -> drawCircle(
                    color = colors.inkMuted.copy(alpha = 0.40f),
                    radius = radius * 0.8f,
                    center = point,
                    style = Stroke(width = 1.1.dp.toPx())
                )
            }
            if (isMilestone) {
                drawCenteredLabel(
                    measurer = measurer,
                    text = NexusFormat.digits(
                        ((index.toFloat() / nodes) * safeStages).roundToInt().toString(),
                        language
                    ),
                    anchor = Offset(point.x, point.y - 12.dp.toPx()),
                    style = axisTextStyle(captionStyle, colors.inkMuted)
                )
            }
        }

        val frontierPoint = points.getOrNull(walkedCount.coerceAtMost(points.lastIndex))
        if (frontierPoint != null) {
            drawCenteredLabel(
                measurer = measurer,
                text = NexusFormat.digits(
                    "${safeCleared}/${safeStages}",
                    language
                ),
                anchor = Offset(frontierPoint.x, frontierPoint.y + 15.dp.toPx()),
                style = axisTextStyle(captionStyle, accentColor)
            )
        }
    }
}

/** Draws the chart's own background: a recessed plate with a hairline rim and grain. */
fun DrawScope.drawChartPlate(
    cornerRadius: Float,
    plateColor: Color,
    rimColor: Color,
    seed: Int
) {
    drawRoundRect(
        color = plateColor,
        size = size,
        cornerRadius = CornerRadius(cornerRadius, cornerRadius)
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(rimColor.copy(alpha = 0.22f), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.5f
        ),
        size = size,
        cornerRadius = CornerRadius(cornerRadius, cornerRadius)
    )
    drawRoundRect(
        color = rimColor.copy(alpha = 0.18f),
        size = size,
        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 1f)
    )
    drawGrain(seed = seed, density = 420, color = Color.Black, alpha = 0.035f)
}

/** A soft vignette, used behind hero art so the middle reads brighter than the edges. */
fun DrawScope.drawVignette(strength: Float = 0.55f) {
    if (size.width <= 0f || size.height <= 0f) return
    val radius = max(size.width, size.height) * 0.72f
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.16f * strength),
                Color.Black.copy(alpha = 0.32f * strength)
            ),
            center = Offset(size.width / 2f, size.height / 2f),
            radius = radius
        )
    )
}

/** Cosine wave used by the ambient backdrops; kept here so charts and art share one phase. */
fun waveAt(phase: Float, x: Float, amplitude: Float, frequency: Float): Float =
    amplitude * cos(2f * PI.toFloat() * frequency * x + phase)

private val unusedGuard = Path()

internal fun keepImportsHonest(): Path = unusedGuard
