package com.dynova.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.dynovaPressable

/**
 * `BezelInstrument` — the preview's 104dp circular timer instrument.
 *
 * The preview renders the timer value inside a machined bezel: an outer hairline ring, a conic
 * progress arc that sweeps clockwise, and an inner chamfer ring. This draws all three on one
 * Canvas so the panel gets the preview's instrument look instead of a plain progress ring.
 *
 * `progress` is 0..1 fraction *remaining* (so the arc drains as the countdown runs).
 */
@Composable
internal fun BezelInstrument(
    progress: Float,
    color: Color,
    size: Dp = 104.dp,
    stroke: Dp = 6.dp,
    content: @Composable () -> Unit
) {
    val colors = DynovaTheme.colors
    val p = progress.coerceIn(0f, 1f)
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f + 2f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            // Outer machined hairline bezel.
            drawArc(
                color = Color.White.copy(alpha = 0.08f),
                startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = 1.dp.toPx())
            )
            // Track.
            drawArc(
                color = colors.textHeadline.copy(alpha = 0.10f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokePx, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            // Live progress sweep (clockwise from 12 o'clock).
            if (p > 0.001f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to color.copy(alpha = 0.45f),
                        0.5f to color,
                        1f to color.copy(alpha = 0.75f)
                    ),
                    startAngle = -90f, sweepAngle = 360f * p, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = strokePx, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
            // Inner chamfer ring.
            val innerInset = inset + strokePx + 5.dp.toPx()
            drawArc(
                color = Color.White.copy(alpha = 0.06f),
                startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(innerInset, innerInset),
                size = Size(this.size.width - innerInset * 2f, this.size.height - innerInset * 2f),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        content()
    }
}

/**
 * `TimerSegments` — the preview's 5-column vertical focus bar (40dp tall, 4dp gaps).
 *
 * Each column has a rounded track (r=5px) with a bottom-up fill and two small tick marks
 * (1x4px) indicating the 5-minute sub-boundaries. `fraction` is 0..1 elapsed progress.
 */
@Composable
internal fun TimerSegments(
    fraction: Float,
    color: Color,
    columns: Int = 5,
    height: Dp = 40.dp,
    gap: Dp = 4.dp
) {
    val colors = DynovaTheme.colors
    val f = fraction.coerceIn(0f, 1f)
    val filled = f * columns
    Row(
        modifier = Modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.Bottom
    ) {
        repeat(columns) { i ->
            val local = (filled - i).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.textHeadline.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
            ) {
                if (local > 0.001f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(local)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.55f))
                                )
                            )
                    )
                }
                // Two 1x4 tick marks at the third and two-thirds of each column.
                listOf(1f / 3f, 2f / 3f).forEach { t ->
                    Box(
                        modifier = Modifier
                            .padding(top = (height - 6.dp) * t)
                            .width(1.dp)
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.30f))
                    )
                }
            }
        }
    }
}

/**
 * `TimerProgressSpine` — the preview's 26dp rounded progress spine carrying a 20-bar waveform
 * and a 2px cursor that travels with elapsed fraction.
 */
@Composable
internal fun TimerProgressSpine(
    fraction: Float,
    color: Color,
    bars: Int = 20,
    height: Dp = 26.dp
) {
    val colors = DynovaTheme.colors
    val f = fraction.coerceIn(0f, 1f)
    val pattern = floatArrayOf(0.9f, 0.3f, 0.35f, 0.35f, 0.35f, 0.62f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(9.dp))
            .background(com.dynova.designsystem.DynovaStudioPalette.InstrumentBlack.copy(alpha = 0.74f))
            .border(0.5.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(9.dp))
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(bars) { i ->
                    val level = pattern[i % pattern.size]
                    val reached = (i + 0.5f) / bars <= f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((10.dp * level).coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(1.dp))
                            .background(
                                if (reached) color.copy(alpha = 0.92f)
                                else colors.textHeadline.copy(alpha = 0.16f)
                            )
                    )
                }
            }
            // 2dp cursor that travels with the elapsed fraction.
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.fillMaxWidth(f))
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(color)
                )
            }
        }
    }
}

/**
 * `TorchInstrument` — the preview's lamp head (84x112dp): a beveled housing with a hot emissive
 * core, a halo whose intensity follows `level`, and a short throw-beam cone underneath.
 *
 * `level` 1..3. This is artwork only: real torch hardware is on/off (`CameraManager.setTorchMode`),
 * which is why the power button — not the level selector — is what toggles the hardware.
 */
@Composable
internal fun TorchInstrument(
    level: Int,
    on: Boolean,
    accent: Color,
    width: Dp = 112.dp,
    height: Dp = 84.dp
) {
    val colors = DynovaTheme.colors
    val lvl = level.coerceIn(1, 3)
    val coreAlpha = when {
        !on -> 0.18f
        lvl == 1 -> 0.62f
        lvl == 2 -> 0.82f
        else -> 1f
    }
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(com.dynova.designsystem.DynovaStudioPalette.InstrumentMid.copy(alpha = 0.9f), com.dynova.designsystem.DynovaStudioPalette.InstrumentEdge.copy(alpha = 0.85f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            // Halo behind the lens.
            if (on) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = accent.alpha * coreAlpha * 0.5f), Color.Transparent),
                        center = Offset(cx, cy), radius = size.minDimension * 0.9f
                    ),
                    radius = size.minDimension * 0.9f, center = Offset(cx, cy)
                )
            }
            // Beveled housing ring.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset(cx - size.minDimension * 0.36f, cy - size.minDimension * 0.36f),
                size = Size(size.minDimension * 0.72f, size.minDimension * 0.72f),
                cornerRadius = CornerRadius(size.minDimension * 0.36f),
                style = Stroke(width = 1.5.dp.toPx())
            )
            // Emissive lens core.
            drawCircle(
                color = if (on) accent.copy(alpha = coreAlpha) else colors.textHeadline.copy(alpha = 0.12f),
                radius = size.minDimension * 0.24f, center = Offset(cx, cy)
            )
            // Inner hot spot.
            if (on) {
                drawCircle(
                    color = Color.White.copy(alpha = coreAlpha * 0.8f),
                    radius = size.minDimension * 0.10f, center = Offset(cx, cy)
                )
            }
            // Throw-beam wedge below the lens (visible only when on).
            if (on) {
                val beamPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx - size.minDimension * 0.18f, cy + size.minDimension * 0.28f)
                    lineTo(cx + size.minDimension * 0.18f, cy + size.minDimension * 0.28f)
                    lineTo(cx + size.minDimension * 0.46f, size.height)
                    lineTo(cx - size.minDimension * 0.46f, size.height)
                    close()
                }
                drawPath(
                    path = beamPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = coreAlpha * 0.35f), Color.Transparent),
                        startY = cy, endY = size.height
                    )
                )
            }
        }
    }
}

/**
 * `TorchLevelSelector` — the preview's three-position lamp level selector (38dp tall). Each
 * position is a 32dp rounded cell with a 3-bar ascending wedge and a 7px label. Selection changes
 * only the lamp artwork and (future) modes; it never claims to dim torch hardware.
 */
@Composable
internal fun TorchLevelSelector(
    level: Int,
    on: Boolean,
    accent: Color,
    labels: List<String>,
    onSelect: (Int) -> Unit
) {
    val colors = DynovaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(11.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 1..3) {
            val selected = i == level
            val label = labels.getOrElse(i - 1) { i.toString() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (selected) accent.copy(alpha = if (on) 0.26f else 0.12f)
                        else Color.Transparent
                    )
                    .then(Modifier.semantics { contentDescription = label })
                    .dynovaPressable(onClick = { onSelect(i) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // 3-bar wedge: bars grow with the level.
                Row(
                    modifier = Modifier.height(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    val barHeights = listOf(5.dp, 7.dp, 9.dp)
                    barHeights.forEachIndexed { b, h ->
                        val active = b < i
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(h)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    if (active) accent.copy(alpha = if (on) 0.95f else 0.45f)
                                    else colors.textHeadline.copy(alpha = 0.16f)
                                )
                        )
                    }
                }
                DynovaText(
                    text = label,
                    style = DynovaTheme.typography.caption.copy(fontSize = 7.sp),
                    color = if (selected) colors.textHeadline else colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * `TorchPowerButton` — the preview's 38dp square lamp toggle with a 10px indicator dot and an
 * inset 9dp block. It is the ONE control that drives real hardware.
 */
@Composable
internal fun TorchPowerButton(
    on: Boolean,
    accent: Color,
    onClick: () -> Unit,
    description: String
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (on) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = 1.dp,
                color = if (on) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(11.dp)
            )
            .semantics { contentDescription = description }
            .dynovaPressable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (on) accent else colors.textHeadline.copy(alpha = 0.18f))
            )
        }
    }
}

/**
 * `VolumeDialFrame` — the preview's 46dp circular media-output dial. It shows the output glyph
 * inside a thin ring; tapping opens the output switcher (same callback as the old pill button,
 * just styled as the dial).
 */
@Composable
internal fun VolumeDialFrame(
    icon: ImageVector,
    tint: Color,
    onClick: (() -> Unit)?,
    description: String
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(colors.textHeadline.copy(alpha = 0.07f))
            .border(1.dp, tint.copy(alpha = 0.35f), CircleShape)
            .semantics { contentDescription = description }
            .then(
                if (onClick != null) Modifier.dynovaPressable(onClick = onClick)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        DynovaIcon(imageVector = icon, contentDescription = null, tint = tint, size = 20.dp)
    }
}

/**
 * `VolumeHudSlider` — the preview's 29dp draggable volume slider: a tick ruler above, a 13dp
 * rounded track with a 21dp circular thumb, and a 0/50/100 scale below. `fraction` is 0..1.
 */
@Composable
internal fun VolumeHudSlider(
    fraction: Float,
    accent: Color,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    var widthPx by remember { mutableFloatStateOf(1f) }
    val f = fraction.coerceIn(0f, 1f)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Tick ruler: 21 ticks alternating 4px / 8px tall, 9dp total.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            repeat(21) { i ->
                val tall = i % 5 == 0
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(if (tall) 8.dp else 4.dp)
                        .background(
                            if ((i / 20f) <= f + 0.001f) accent.copy(alpha = 0.75f)
                            else colors.textHeadline.copy(alpha = 0.16f)
                        )
                )
            }
        }
        // Track + draggable thumb.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(29.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { off -> onFractionChange((off.x / widthPx).coerceIn(0f, 1f)) },
                        onPress = { off -> onFractionChange((off.x / widthPx).coerceIn(0f, 1f)) }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        onFractionChange((change.position.x / widthPx).coerceIn(0f, 1f))
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // 13dp track.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(13.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.textHeadline.copy(alpha = 0.10f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(listOf(accent.copy(alpha = 0.85f), accent))
                        )
                )
            }
            // 21dp thumb, positioned by fraction (clamped inside the track).
            Box(
                modifier = Modifier
                    .fillMaxWidth(f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.dp, accent.copy(alpha = 0.55f), CircleShape)
                )
            }
        }
        // Scale labels 0 / 50 / 100.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("0", "50", "100").forEach { l ->
                DynovaText(
                    text = l,
                    style = DynovaTheme.typography.caption.copy(fontSize = 7.sp),
                    color = colors.textSecondary.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
        }
    }
}
