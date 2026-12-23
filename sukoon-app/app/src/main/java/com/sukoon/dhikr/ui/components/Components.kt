package com.sukoon.dhikr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType

/** Elevated surface with the SUKOON material language. */
@Composable
fun SukoonCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(Spacing.lg),
    content: @Composable () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(
                Brush.verticalGradient(
                    listOf(surfaces.elevated, surfaces.raised)
                )
            )
            .border(1.dp, surfaces.divider.copy(alpha = 0.55f), RoundedCornerShape(Radius.md))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
    ) {
        content()
    }
}

/** Section header with optional trailing slot. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val surfaces = LocalSukoonSurfaces.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = surfaces.textMuted,
            fontFamily = SukoonType.Body,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 1.2.sp,
        )
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Primary pill button — amber gradient. */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.pill))
            .background(
                if (enabled) Brush.horizontalGradient(
                    listOf(surfaces.accent, surfaces.copper)
                ) else Brush.horizontalGradient(
                    listOf(surfaces.divider, surfaces.divider)
                )
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) surfaces.onAccent else surfaces.textFaint,
            fontFamily = SukoonType.Body,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
    }
}

/** Quiet outline button. */
@Composable
fun GhostButton(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    val c = tint ?: surfaces.textMuted
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.pill))
            .border(1.dp, c.copy(alpha = if (enabled) 0.35f else 0.15f), RoundedCornerShape(Radius.pill))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) c else c.copy(alpha = 0.4f),
            fontFamily = SukoonType.Body,
            fontSize = 14.sp,
        )
    }
}

/** Small stat block: big number + label. */
@Composable
fun StatBlock(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    val surfaces = LocalSukoonSurfaces.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            color = accent ?: surfaces.accentBright,
            fontFamily = SukoonType.Display,
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = surfaces.textFaint,
            fontFamily = SukoonType.Body,
            fontSize = 11.5.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** A slim divider with the SUKOON tint. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val surfaces = LocalSukoonSurfaces.current
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(surfaces.divider.copy(alpha = 0.5f))
    )
}

/** Empty-state message. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    val surfaces = LocalSukoonSurfaces.current
    Box(modifier.fillMaxWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = surfaces.textFaint,
            fontFamily = SukoonType.Body,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** Rounded tag chip. */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.pill))
            .background(
                if (selected) surfaces.accent.copy(alpha = 0.18f)
                else surfaces.raised
            )
            .border(
                1.dp,
                if (selected) surfaces.accent.copy(alpha = 0.65f) else surfaces.divider,
                RoundedCornerShape(Radius.pill),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Text(
            text,
            color = if (selected) surfaces.accentBright else surfaces.textMuted,
            fontFamily = SukoonType.Body,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Faux toggle (simple two-state control, fully stylized). */
@Composable
fun Toggle(
    checked: Boolean,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    val trackColor = if (checked) surfaces.accent.copy(alpha = 0.55f) else surfaces.divider
    val knobColor = if (checked) surfaces.accentBright else surfaces.textFaint
    Box(
        modifier = modifier
            .width(46.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(Radius.pill))
            .background(trackColor)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(knobColor),
        )
    }
}

/** Dialog shell with title, body, and actions row. */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        SukoonCard {
            Column {
                Text(
                    title,
                    color = LocalSukoonSurfaces.current.accentBright,
                    fontFamily = SukoonType.Body,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.height(Spacing.md))
                Text(
                    body,
                    color = LocalSukoonSurfaces.current.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.height(Spacing.xl))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    GhostButton(cancelText, onClick = onDismiss)
                    Spacer(Modifier.width(Spacing.md))
                    PrimaryButton(confirmText, onClick = {
                        onConfirm()
                        onDismiss()
                    })
                }
            }
        }
    }
}

/** Time-ago style duration formatting shared by history rows. */
fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${sec}s"
        else -> "${sec}s"
    }
}
