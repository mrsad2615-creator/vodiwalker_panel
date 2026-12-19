package com.dynova.overlay

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.visualCategory

/**
 * The preview's expanded-panel header: a 24dp datum row with a 22dp orb, the activity label and a
 * 21dp collapse button.
 *
 * Ported from `PanelDatumRow` / `PanelOrbIcon` / `IslandCollapseButton` in dynova-preview.html.
 * The Android panel previously opened straight into content with only an optional movie-mode pill,
 * so the panel had no "which activity am I looking at" line and no in-panel collapse control — the
 * only way out was the gesture. Geometry is the preview's: 22dp orb, 21dp button, 24dp row.
 */
@Composable
internal fun PanelDatumRow(
    activity: IslandActivity?,
    accent: Color,
    isFa: Boolean,
    onCollapse: (() -> Unit)?,
    trailingDatum: String? = null
) {
    val colors = DynovaTheme.colors
    val label = when (activity?.visualCategory()) {
        ActivityVisualCategory.MUSIC -> if (isFa) "موسیقی" else "Music"
        ActivityVisualCategory.CALL -> if (isFa) "تماس" else "Call"
        ActivityVisualCategory.NOTIFICATION -> if (isFa) "اعلان" else "Notification"
        ActivityVisualCategory.BATTERY -> if (isFa) "باتری و شارژ" else "Battery"
        ActivityVisualCategory.TIMER -> if (isFa) "تایمر" else "Timer"
        ActivityVisualCategory.CONNECTIVITY -> if (isFa) "اتصال" else "Connectivity"
        ActivityVisualCategory.VOLUME -> if (isFa) "صدا" else "Volume"
        ActivityVisualCategory.DND -> if (isFa) "تمرکز" else "Focus"
        ActivityVisualCategory.RINGER -> if (isFa) "زنگ" else "Ringer"
        ActivityVisualCategory.FLASHLIGHT -> if (isFa) "چراغ‌قوه" else "Flashlight"
        null -> if (isFa) "جزیره" else "Island"
    }
    val icon = when (activity?.visualCategory()) {
        ActivityVisualCategory.MUSIC -> DynovaIcons.MusicNote
        ActivityVisualCategory.CALL -> DynovaIcons.Phone
        ActivityVisualCategory.NOTIFICATION -> DynovaIcons.Bell
        ActivityVisualCategory.BATTERY -> DynovaIcons.Battery
        ActivityVisualCategory.TIMER -> DynovaIcons.Timer
        ActivityVisualCategory.CONNECTIVITY -> DynovaIcons.Headphones
        ActivityVisualCategory.VOLUME -> DynovaIcons.Volume
        ActivityVisualCategory.DND -> DynovaIcons.FocusMoon
        ActivityVisualCategory.RINGER -> DynovaIcons.Silent
        ActivityVisualCategory.FLASHLIGHT -> DynovaIcons.Flashlight
        null -> DynovaIcons.Island
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // PanelOrbIcon: a radial highlight over the activity accent, ringed with a hairline.
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                Color.White.copy(alpha = 0.30f),
                                accent.copy(alpha = 0.55f),
                                accent.copy(alpha = 0.22f)
                            )
                        )
                    )
                    .border(0.75.dp, accent.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(icon, contentDescription = null, tint = Color.White, size = 11.dp)
            }
            DynovaText(
                text = label,
                style = DynovaTheme.typography.label,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Preview parity: a live datum on the right of the heading («پایان 11:42» for a timer,
            // «01:08 / 03:44» for music) sits between the title and the collapse control.
            if (trailingDatum != null) {
                DynovaText(
                    text = trailingDatum,
                    style = DynovaTheme.typography.captionTabular.copy(fontSize = 8.5.sp),
                    color = colors.textSecondary,
                    maxLines = 1)
            }
            if (onCollapse != null) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(com.dynova.designsystem.DynovaStudioPalette.PearlWhite.copy(alpha = 0.06f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .dynovaPressable(onClick = onCollapse),
                    contentAlignment = Alignment.Center
                ) {
                    DynovaIcon(DynovaIcons.ChevronUp, contentDescription = if (isFa) "بستن" else "Collapse",
                        tint = colors.textSecondary, size = 11.dp)
                }
            }
        }
    }
}

/**
 * The preview's keycap: an 86dp tall, 14dp rounded instrument key with a status dot top-end, the
 * label at the bottom and a 19dp icon above it.
 *
 * Ported from `KeypadKey`. The Android quick actions were 44dp circles in a row, which is a
 * different control entirely: no room for a two-word label, no active-state glow, and no per-action
 * colour. Colours follow the preview's assignment (torch amber, audio cyan, timer violet, focus
 * mint, lock/screenshot ice, hide coral).
 */
@Composable
internal fun RowScope.KeypadKey(
    label: String,
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    val hot = Color.White
    Box(
        modifier = Modifier
            .weight(1f)
            .height(86.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (active) {
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.15f), accent.copy(alpha = 0.08f))
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.115f), accent.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.18f))
                    )
                }
            )
            .border(
                width = 0.8.dp,
                color = if (active) accent.copy(alpha = 0.66f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(14.dp)
            )
            .dynovaPressable(onClick = onClick)
    ) {
        // Status dot, top-end. RTL-safe: kept at the visual end of the key.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 7.dp, end = 7.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(if (active) hot else Color.White.copy(alpha = 0.22f))
        )
        Column(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DynovaIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) hot else accent.copy(alpha = 0.92f),
                size = 19.dp
            )
            DynovaText(
                text = label,
                style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                color = if (active) hot.copy(alpha = 0.96f) else accent.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * The preview's timer preset pill: a 38dp-tall capsule showing the count and its unit side by side,
 * with the 25-minute option highlighted amber.
 *
 * Ported from `QuickTimerPreset`. Android rendered one chip per preset with the unit mashed into the
 * label ("۲۵د پومودورو"), which the preview does not do.
 */
@Composable
internal fun RowScope.QuickTimerPreset(
    number: String,
    unit: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val colors = DynovaTheme.colors
    val amber = com.dynova.designsystem.DynovaStudioPalette.SignalAmber
    Row(
        modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(colors.textHeadline.copy(alpha = 0.10f), colors.textHeadline.copy(alpha = 0.055f))
                )
            )
            .border(0.65.dp, colors.borderStrong.copy(alpha = 0.14f), CircleShape)
            .dynovaPressable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        DynovaText(
            text = number,
            style = DynovaTheme.typography.labelTabular.copy(fontSize = 15.5.sp),
            color = if (highlighted) amber else colors.textHeadline.copy(alpha = 0.94f),
            maxLines = 1
        )
        DynovaText(
            text = unit,
            style = DynovaTheme.typography.caption.copy(fontSize = 8.sp),
            color = colors.textSecondary.copy(alpha = 0.78f),
            maxLines = 1,
            modifier = Modifier.padding(start = 2.5.dp)
        )
    }
}

/**
 * `PanelPulseDot` from the preview: a 6dp accent dot that breathes a soft halo when active, with an
 * optional 10sp trailing label.
 *
 * The preview uses this in the call datum row ("در تماس"), under the caller name ("تماس ورودی") and
 * beside the connected-device line. Android had no equivalent — live state was conveyed only by
 * static text.
 */
@Composable
internal fun PanelPulseDot(
    color: Color,
    size: Dp = 6.dp,
    active: Boolean = true,
    label: String? = null,
    labelColor: Color = DynovaTheme.colors.textSecondary
) {
    val haloAlpha by if (active) {
        val t = rememberInfiniteTransition(label = "pulseDotHalo")
        t.animateFloat(
            initialValue = 0.55f, targetValue = 0f,
            animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "halo"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val haloScale by if (active) {
        val t = rememberInfiniteTransition(label = "pulseDotScale")
        t.animateFloat(
            initialValue = 0.72f, targetValue = 2.15f,
            animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "scale"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
            if (active) {
                Box(
                    Modifier
                        .size(size)
                        .graphicsLayer { scaleX = haloScale; scaleY = haloScale }
                        .clip(CircleShape)
                        .background(color.copy(alpha = color.alpha * 0.42f * haloAlpha * 2f))
                )
            }
            Box(
                Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(color)
                    .shadow(if (active) 3.dp else 1.dp, CircleShape, ambientColor = color, spotColor = color)
            )
        }
        if (label != null) {
            DynovaText(text = label, style = DynovaTheme.typography.caption.copy(fontSize = 10.sp),
                color = labelColor, maxLines = 1)
        }
    }
}

/**
 * `PanelWaveBars`: a fixed-width set of rounded bars whose heights are the supplied 0..1 levels.
 * Bar colour fades to [secondary] across the last 38% of the row, which is what makes the preview's
 * call ring-trace read as a travelling wave rather than a static spectrum.
 */
@Composable
internal fun PanelWaveBars(
    levels: List<Float>,
    color: Color,
    secondary: Color? = null,
    width: Dp = 92.dp,
    height: Dp = 26.dp,
    gap: Dp = 2.dp,
    radius: Dp = 1.5.dp
) {
    if (levels.isEmpty()) return
    Row(
        modifier = Modifier.width(width).height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        val n = levels.size
        val barWidth = ((width - gap * (n - 1)) / n).coerceAtLeast(1.dp)
        levels.forEachIndexed { i, raw ->
            val level = raw.coerceIn(0.02f, 1f)
            val blendStart = 0.62f
            val t = if (secondary != null && i > n * blendStart) {
                ((i - n * blendStart) / (n * (1f - blendStart))).coerceIn(0f, 1f)
            } else 0f
            val c = if (secondary != null && t > 0f) androidx.compose.ui.graphics.lerp(color, secondary, t) else color
            Box(
                Modifier
                    .width(barWidth)
                    .height((height * level).coerceAtLeast(2.dp))
                    .clip(RoundedCornerShape(radius))
                    .background(
                        Brush.verticalGradient(
                            listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.55f))
                        )
                    )
            )
        }
    }
}

/**
 * `PanelStreakBars`: a full-width bar row for history/streak data. Heights normalise against the
 * largest sample; near-zero samples fall back to a dim colour so gaps stay visible.
 */
@Composable
internal fun PanelStreakBars(
    values: List<Float>,
    color: Color,
    dimColor: Color = Color.White.copy(alpha = 0.08f),
    height: Dp = 14.dp,
    gap: Dp = 1.5.dp
) {
    if (values.isEmpty()) return
    val peak = values.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6f)
    Row(
        modifier = Modifier.fillMaxWidth().height(height),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        values.forEach { v ->
            val d = (kotlin.math.abs(v) / peak).coerceIn(0f, 1f)
            Box(
                Modifier
                    .weight(1f)
                    .height((height * d).coerceAtLeast(2.dp))
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (d > 0.04f) color.copy(alpha = 0.45f + 0.55f * d) else dimColor)
            )
        }
    }
}

/**
 * `CallAvatar`: the caller's initial in a 58dp ringed orb, with the preview's sonar pulse while the
 * call is ringing and a 22-bar sine ring-trace beneath it (`CallRingTrace`).
 *
 * The Android call panel showed a generic phone icon in a 52dp rounded square, so an incoming call
 * and an active call looked identical.
 */
@Composable
internal fun CallAvatarStage(
    initial: String,
    accent: Color,
    ringing: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    val sonar by if (ringing) {
        val t = rememberInfiniteTransition(label = "callSonar")
        t.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "sonar"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    Box(modifier.size(58.dp), contentAlignment = Alignment.Center) {
        if (ringing) {
            // dynCallSonar: a ring that expands to 9dp and fades, 1.8s, forever.
            Box(
                Modifier
                    .size(58.dp + (18.dp * sonar))
                    .clip(CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.5f * (1f - sonar)), CircleShape)
            )
        }
        Box(
            Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to accent.copy(alpha = 0.46f),
                            0.52f to accent.copy(alpha = 0.16f),
                            1.00f to colors.background.copy(alpha = 0.90f)
                        ),
                        center = Offset(0.32f * 58f, 0.26f * 58f),
                        radius = 58f
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            DynovaText(
                text = initial,
                style = DynovaTheme.typography.title.copy(fontSize = 23.sp),
                color = colors.textHeadline,
                maxLines = 1
            )
        }
    }
}
