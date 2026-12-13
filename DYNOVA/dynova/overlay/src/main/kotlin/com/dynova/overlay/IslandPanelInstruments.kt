package com.dynova.overlay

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
    onCollapse: (() -> Unit)?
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
        if (onCollapse != null) {
            Box(
                modifier = Modifier
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF5F5F5).copy(alpha = 0.06f))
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
    val amber = Color(0xFFFFB82E)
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
