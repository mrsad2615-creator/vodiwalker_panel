package ir.hadaf.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.hadaf.domain.model.EvidenceLevel
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.LatinInlineStyle
import ir.hadaf.ui.theme.MinimumTouchTarget
import ir.hadaf.ui.theme.NumeralStyle
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.theme.laboratoryAccent

/**
 * The primary action of a screen.
 *
 * One primary button per screen. A screen with two primary buttons has no primary action, and the
 * user has to read both to find out which one matters.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HadafTheme.colors
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinimumTouchTarget),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.surfaceRaised,
            disabledContentColor = colors.textTertiary,
        ),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HadafTheme.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinimumTouchTarget),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

/** A card with the HADAF surface, border, and radius. */
@Composable
fun HadafCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = HadafTheme.colors
    val shape = MaterialTheme.shapes.large
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(colors.surface)
        .then(
            if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
        )
        .padding(Spacing.lg)

    Box(modifier = base) {
        Column { content() }
    }
}

/** A section title with an optional trailing action. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = HadafTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(text = action, style = MaterialTheme.typography.labelMedium, color = colors.accentSoft)
            }
        }
    }
}

/**
 * One measured value.
 *
 * The unit is never optional: a number without a unit is the most common way an application
 * misleads a user. The tile also carries the sample count, because a value from four trials is not
 * the same number as a value from forty.
 */
@Composable
fun StatTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    accent: Color? = null,
) {
    val colors = HadafTheme.colors
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceRaised)
            .padding(Spacing.md),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Spacer(Modifier.height(Spacing.xs))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = NumeralStyle,
                color = accent ?: colors.textPrimary,
            )
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = unit,
                    style = LatinInlineStyle,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        if (caption != null) {
            Spacer(Modifier.height(Spacing.xxs))
            Text(text = caption, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
        }
    }
}

/** The evidence level badge. The label is always spelled out, never a bare letter. */
@Composable
fun EvidenceBadge(level: EvidenceLevel, modifier: Modifier = Modifier) {
    val colors = HadafTheme.colors
    val tint = when (level) {
        EvidenceLevel.E1, EvidenceLevel.E2 -> colors.success
        EvidenceLevel.E3 -> colors.warning
        EvidenceLevel.E4 -> colors.textTertiary
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = level.code,
            style = LatinInlineStyle,
            color = tint,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(text = level.labelEn, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

/** The laboratory card of the home and training screens. */
@Composable
fun LaboratoryCard(
    laboratory: Laboratory,
    title: String,
    tagline: String,
    sessionCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HadafTheme.colors
    val accent = laboratoryAccent(laboratory)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        accent.primary.copy(alpha = 0.16f),
                        colors.surface,
                    ),
                ),
            )
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The vertical ribbon is the laboratory identity. It is not decoration: it is the only
            // colour that distinguishes the four laboratories at a glance.
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.verticalGradient(listOf(accent.primary, accent.secondary))),
            )
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            if (sessionCount > 0) {
                Text(
                    text = sessionCount.toString(),
                    style = LatinInlineStyle,
                    color = accent.primary,
                )
            }
        }
    }
}

/** An honest empty state: what is missing, and the one action that creates the first data. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = HadafTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NexusCoreMark(size = 56.dp, progress = 0.35f)
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A load state that does not hide the layout behind a spinner without a message. */
@Composable
fun LoadingState(message: String, modifier: Modifier = Modifier) {
    val colors = HadafTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(Spacing.md))
        Text(text = message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}

/** An error state that says what failed and offers one recovery action. */
@Composable
fun ErrorState(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HadafTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.error)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.lg))
        SecondaryButton(text = actionLabel, onClick = onAction)
    }
}

/** A confirmation dialog. Destructive actions need an explicit verb, not "OK". */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = HadafTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text = body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) colors.error else colors.accent,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = dismissLabel, color = colors.textSecondary) }
        },
        containerColor = colors.surface,
    )
}

/** A thin divider that matches the theme border. */
@Composable
fun HadafDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, thickness = 1.dp, color = HadafTheme.colors.border)
}

/**
 * A labelled progress bar for a session.
 *
 * The text label is part of the accessibility tree, so a screen reader announces the trial index
 * instead of reading a bare percentage.
 */
@Composable
fun SessionProgress(
    current: Int,
    total: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = HadafTheme.colors
    val fraction = if (total <= 0) 0f else (current.toFloat() / total).coerceIn(0f, 1f)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics { contentDescription = label },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Text(
                text = "${(fraction * 100).toInt()}%",
                style = LatinInlineStyle,
                color = colors.textTertiary,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.border),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.accent),
            )
        }
    }
}

/** A small pill that marks a session as incomplete or interrupted. */
@Composable
fun StatusPill(text: String, tint: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        )
    }
}
