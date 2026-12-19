package com.hadaf.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.adaptive.AdaptationDecisionSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.EvidenceTier
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.typing.KeyHeatmapCell
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

enum class NexusGlyph {
    NEXUS_HUB,
    ANALYTICS,
    VISION,
    TYPE,
    READ,
    BRAIN,
    ASSESSMENT,
    LIBRARY,
    SETTINGS,
    SHIELD_AIRGAP
}

/**
 * Wraps spatial 2D coordinates & physical Left/Right choice buttons in strict LTR physical geometry
 * so Persian RTL mode NEVER mirrors physical Left to Right.
 */
@Composable
fun SpatialLtrContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier = modifier) {
            content()
        }
    }
}

/**
 * Multi-layered, soft-shadowed Atelier Medallion Icon for studio cards, headers, and feature rows.
 */
@Composable
fun NexusShadowedIconMedallion(
    glyph: NexusGlyph,
    accentColor: Color,
    modifier: Modifier = Modifier,
    boxSize: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    cornerRadius: Dp = 16.dp
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val cushionBrush = Brush.linearGradient(
        colors = if (colors.isDark) {
            listOf(
                accentColor.copy(alpha = 0.28f),
                accentColor.copy(alpha = 0.12f)
            )
        } else {
            listOf(
                Color.White,
                accentColor.copy(alpha = 0.18f)
            )
        }
    )

    Box(
        modifier = modifier
            .size(boxSize)
            .shadow(
                elevation = if (colors.isDark) 8.dp else 6.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.38f),
                spotColor = accentColor.copy(alpha = 0.46f)
            )
            .clip(shape)
            .background(cushionBrush)
            .border(
                BorderStroke(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (colors.isDark) 0.22f else 0.90f),
                            accentColor.copy(alpha = 0.34f)
                        )
                    )
                ),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        NexusVectorIcon(
            glyph = glyph,
            tint = accentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Bespoke multi-layered Canvas vector iconography with subtle depth shadow pass and organic curves.
 */
@Composable
fun NexusVectorIcon(
    glyph: NexusGlyph,
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.42f
        val strokeW = minOf(w, h) * 0.095f
        val shadowDy = h * 0.06f
        val shadowCol = tint.copy(alpha = 0.22f)
        val softFill = tint.copy(alpha = 0.16f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            NexusGlyph.NEXUS_HUB -> {
                // Organic Sanctuary Arch & Warm Hearth Dot (Zero robotic hexagon)
                val arch = Path().apply {
                    moveTo(cx - r * 0.82f, cy + r * 0.78f)
                    lineTo(cx - r * 0.82f, cy - r * 0.05f)
                    quadraticTo(cx, cy - r * 1.05f, cx + r * 0.82f, cy - r * 0.05f)
                    lineTo(cx + r * 0.82f, cy + r * 0.78f)
                    close()
                }
                drawCircle(shadowCol, r * 0.36f, Offset(cx, cy + r * 0.22f + shadowDy))
                drawPath(arch, color = softFill)
                drawPath(arch, color = tint, style = stroke)
                drawCircle(color = tint, radius = r * 0.24f, center = Offset(cx, cy + r * 0.18f))
            }
            NexusGlyph.VISION -> {
                val eye = Path().apply {
                    moveTo(cx - r, cy)
                    quadraticTo(cx, cy - r * 0.88f, cx + r, cy)
                    quadraticTo(cx, cy + r * 0.88f, cx - r, cy)
                    close()
                }
                drawCircle(shadowCol, r * 0.42f, Offset(cx, cy + shadowDy))
                drawPath(eye, color = softFill)
                drawPath(eye, color = tint, style = stroke)
                drawCircle(color = tint, radius = r * 0.30f, center = Offset(cx, cy))
                drawCircle(color = Color.White.copy(alpha = 0.75f), radius = r * 0.10f, center = Offset(cx - r * 0.10f, cy - r * 0.10f))
            }
            NexusGlyph.TYPE -> {
                // 3D Tactile Sculpted Keycap
                drawRoundRect(
                    color = shadowCol,
                    topLeft = Offset(cx - r * 0.96f, cy - r * 0.58f + shadowDy * 1.4f),
                    size = Size(r * 1.92f, r * 1.42f),
                    cornerRadius = CornerRadius(r * 0.32f, r * 0.32f)
                )
                drawRoundRect(
                    color = softFill,
                    topLeft = Offset(cx - r * 0.96f, cy - r * 0.72f),
                    size = Size(r * 1.92f, r * 1.42f),
                    cornerRadius = CornerRadius(r * 0.32f, r * 0.32f)
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - r * 0.96f, cy - r * 0.72f),
                    size = Size(r * 1.92f, r * 1.42f),
                    cornerRadius = CornerRadius(r * 0.32f, r * 0.32f),
                    style = stroke
                )
                drawLine(tint, Offset(cx - r * 0.46f, cy + r * 0.28f), Offset(cx + r * 0.46f, cy + r * 0.28f), strokeW)
                drawCircle(tint, r * 0.12f, Offset(cx - r * 0.44f, cy - r * 0.20f))
                drawCircle(tint, r * 0.12f, Offset(cx, cy - r * 0.20f))
                drawCircle(tint, r * 0.12f, Offset(cx + r * 0.44f, cy - r * 0.20f))
            }
            NexusGlyph.READ -> {
                val book = Path().apply {
                    moveTo(cx, cy - r * 0.68f)
                    quadraticTo(cx - r * 0.55f, cy - r * 0.92f, cx - r * 0.96f, cy - r * 0.72f)
                    lineTo(cx - r * 0.96f, cy + r * 0.66f)
                    quadraticTo(cx - r * 0.50f, cy + r * 0.50f, cx, cy + r * 0.78f)
                    quadraticTo(cx + r * 0.50f, cy + r * 0.50f, cx + r * 0.96f, cy + r * 0.66f)
                    lineTo(cx + r * 0.96f, cy - r * 0.72f)
                    quadraticTo(cx + r * 0.55f, cy - r * 0.92f, cx, cy - r * 0.68f)
                    close()
                }
                drawPath(book, softFill)
                drawPath(book, tint, style = stroke)
                drawLine(tint, Offset(cx, cy - r * 0.66f), Offset(cx, cy + r * 0.76f), strokeW)
            }
            NexusGlyph.BRAIN -> {
                drawCircle(shadowCol, r * 0.88f, Offset(cx, cy + shadowDy))
                drawCircle(softFill, r * 0.86f, Offset(cx, cy))
                drawCircle(tint, r * 0.86f, Offset(cx, cy), style = stroke)
                val curve = Path().apply {
                    moveTo(cx, cy - r * 0.84f)
                    quadraticTo(cx + r * 0.22f, cy, cx, cy + r * 0.84f)
                }
                drawPath(curve, tint, style = stroke)
                drawCircle(tint, r * 0.16f, Offset(cx - r * 0.40f, cy - r * 0.22f))
                drawCircle(tint, r * 0.16f, Offset(cx + r * 0.40f, cy - r * 0.22f))
                drawCircle(tint, r * 0.16f, Offset(cx - r * 0.34f, cy + r * 0.32f))
                drawCircle(tint, r * 0.16f, Offset(cx + r * 0.34f, cy + r * 0.32f))
            }
            NexusGlyph.ANALYTICS -> {
                val area = Path().apply {
                    moveTo(cx - r * 0.86f, cy + r * 0.75f)
                    lineTo(cx - r * 0.86f, cy + r * 0.42f)
                    quadraticTo(cx - r * 0.30f, cy - r * 0.15f, cx + r * 0.18f, cy + r * 0.12f)
                    quadraticTo(cx + r * 0.55f, cy - r * 0.35f, cx + r * 0.86f, cy - r * 0.66f)
                    lineTo(cx + r * 0.86f, cy + r * 0.75f)
                    close()
                }
                drawPath(area, softFill)
                val trend = Path().apply {
                    moveTo(cx - r * 0.86f, cy + r * 0.42f)
                    quadraticTo(cx - r * 0.30f, cy - r * 0.15f, cx + r * 0.18f, cy + r * 0.12f)
                    quadraticTo(cx + r * 0.55f, cy - r * 0.35f, cx + r * 0.86f, cy - r * 0.66f)
                }
                drawPath(trend, tint, style = stroke)
                drawCircle(tint, r * 0.20f, Offset(cx + r * 0.86f, cy - r * 0.66f))
            }
            NexusGlyph.ASSESSMENT -> {
                val seal = Path().apply {
                    moveTo(cx, cy - r * 0.94f)
                    lineTo(cx + r * 0.90f, cy)
                    lineTo(cx, cy + r * 0.94f)
                    lineTo(cx - r * 0.90f, cy)
                    close()
                }
                drawPath(seal, softFill)
                drawPath(seal, tint, style = stroke)
                drawCircle(tint, r * 0.25f, Offset(cx, cy))
            }
            NexusGlyph.LIBRARY -> {
                drawRoundRect(
                    color = softFill,
                    topLeft = Offset(cx - r * 0.82f, cy - r * 0.90f),
                    size = Size(r * 1.64f, r * 1.80f),
                    cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - r * 0.82f, cy - r * 0.90f),
                    size = Size(r * 1.64f, r * 1.80f),
                    cornerRadius = CornerRadius(r * 0.26f, r * 0.26f),
                    style = stroke
                )
                drawLine(tint, Offset(cx - r * 0.42f, cy - r * 0.32f), Offset(cx + r * 0.42f, cy - r * 0.32f), strokeW)
                drawLine(tint, Offset(cx - r * 0.42f, cy + r * 0.14f), Offset(cx + r * 0.26f, cy + r * 0.14f), strokeW)
            }
            NexusGlyph.SETTINGS -> {
                // Tactile Studio Sliders (Calm & Human, non-robotic)
                drawLine(tint, Offset(cx - r * 0.82f, cy - r * 0.42f), Offset(cx + r * 0.82f, cy - r * 0.42f), strokeW)
                drawCircle(softFill, r * 0.28f, Offset(cx + r * 0.28f, cy - r * 0.42f))
                drawCircle(tint, r * 0.24f, Offset(cx + r * 0.28f, cy - r * 0.42f))

                drawLine(tint, Offset(cx - r * 0.82f, cy + r * 0.42f), Offset(cx + r * 0.82f, cy + r * 0.42f), strokeW)
                drawCircle(softFill, r * 0.28f, Offset(cx - r * 0.28f, cy + r * 0.42f))
                drawCircle(tint, r * 0.24f, Offset(cx - r * 0.28f, cy + r * 0.42f))
            }
            NexusGlyph.SHIELD_AIRGAP -> {
                val shield = Path().apply {
                    moveTo(cx, cy - r * 0.95f)
                    lineTo(cx + r * 0.82f, cy - r * 0.52f)
                    quadraticTo(cx + r * 0.78f, cy + r * 0.46f, cx, cy + r * 0.96f)
                    quadraticTo(cx - r * 0.78f, cy + r * 0.46f, cx - r * 0.82f, cy - r * 0.52f)
                    close()
                }
                drawPath(shield, softFill)
                drawPath(shield, tint, style = stroke)
            }
        }
    }
}

/**
 * Refined Slate-Glass Surface Card with subtle top-lit ambient glow and tactile spring press.
 */
@Composable
fun NexusSpecularCard(
    modifier: Modifier = Modifier,
    accentBorderOverride: Color? = null,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.982f else 1.0f,
        animationSpec = NexusMotion.responsiveTactileSpring(),
        label = "cardSpringScale"
    )

    val bgBrush = if (accentBorderOverride != null) {
        Brush.verticalGradient(
            colors = listOf(
                if (colors.isDark) accentBorderOverride.copy(alpha = 0.11f) else Color.White,
                colors.surfaceElevated
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                if (colors.isDark) Color(0xFF28231F) else Color.White,
                colors.surfaceElevated
            )
        )
    }

    val shadowTint = accentBorderOverride ?: Color(0xFF2B221A)
    val borderModifier = if (accentBorderOverride != null) {
        Modifier.border(
            BorderStroke(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        accentBorderOverride.copy(alpha = 0.45f),
                        accentBorderOverride.copy(alpha = 0.18f)
                    )
                )
            ),
            shape
        )
    } else {
        Modifier.border(BorderStroke(1.dp, colors.specularBorderBrush()), shape)
    }

    val clickMod = if (onClick != null) {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .scale(scale)
            .shadow(
                elevation = if (colors.isDark) 8.dp else 5.dp,
                shape = shape,
                ambientColor = shadowTint.copy(alpha = if (colors.isDark) 0.42f else 0.16f),
                spotColor = shadowTint.copy(alpha = if (colors.isDark) 0.50f else 0.22f)
            )
            .clip(shape)
            .background(bgBrush)
            .then(borderModifier)
            .then(clickMod)
            .padding(18.dp),
        content = content
    )
}

/**
 * Tactile multi-layered action button with soft colored shadow and warm raw contrast.
 */
@Composable
fun NexusActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.kineticAccent,
    outlined: Boolean = false,
    enabled: Boolean = true
) {
    val colors = NexusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.965f else 1.0f,
        animationSpec = NexusMotion.responsiveTactileSpring(),
        label = "btnSpring"
    )
    val shape = RoundedCornerShape(16.dp)
    val bgColor = when {
        !enabled -> colors.surfaceRecessed
        outlined -> accentColor.copy(alpha = if (colors.isDark) 0.14f else 0.10f)
        else -> accentColor
    }

    val textColor = when {
        !enabled -> colors.inkMuted
        outlined -> if (colors.isDark) accentColor else colors.inkPrimary
        accentColor == NexusPalette.StroopYellow -> Color(0xFF231E1A)
        else -> Color(0xFFFFFCF7)
    }

    Box(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .then(
                if (enabled && !outlined) {
                    Modifier.shadow(
                        elevation = 5.dp,
                        shape = shape,
                        ambientColor = accentColor.copy(alpha = 0.36f),
                        spotColor = accentColor.copy(alpha = 0.45f)
                    )
                } else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (!enabled) colors.inkMuted.copy(alpha = 0.2f)
                else if (outlined) accentColor.copy(alpha = 0.55f)
                else Color.White.copy(alpha = 0.24f),
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = NexusTheme.typography.titleMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Clean Top Navigation Bar for all Laboratories & Sub-Screens with instant Back navigation.
 */
@Composable
fun LabTopAppBar(
    title: String,
    subtitle: String? = null,
    accentColor: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val backArrow = if (lang == AppLanguage.FA) "→" else "←"

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = backArrow,
                style = NexusTheme.typography.titleLarge,
                color = accentColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Interactive 1..10 Difficulty Selector Bar giving the user effortless manual control before starting.
 */
@Composable
fun QuickDifficultySelector(
    level: Int,
    accentColor: Color,
    onLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val clamped = level.coerceIn(1, 10)
    val difficultyTitle = when {
        clamped <= 3 -> BilingualText("آسان (گرم‌کردن)", "Beginner").resolve(lang)
        clamped <= 6 -> BilingualText("متوسط (استاندارد)", "Intermediate").resolve(lang)
        clamped <= 8 -> BilingualText("پیشرفته (سریع)", "Advanced").resolve(lang)
        else -> BilingualText("نخبه (حداکثر چالش)", "Master").resolve(lang)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, accentColor.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText("سطح دشواری تمرین", "Difficulty Level").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = "${NexusFormat.levelBadge(clamped, lang)} • $difficultyTitle",
                style = NexusTheme.typography.captionLabel,
                color = accentColor
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, accentColor.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = clamped > 1) { onLevelChange(clamped - 1) },
                contentAlignment = Alignment.Center
            ) {
                Text("−", style = NexusTheme.typography.titleLarge, color = if (clamped > 1) accentColor else colors.inkMuted)
            }

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (step in 1..10) {
                    val active = step <= clamped
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) accentColor else colors.surfaceElevated)
                            .clickable { onLevelChange(step) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, accentColor.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = clamped < 10) { onLevelChange(clamped + 1) },
                contentAlignment = Alignment.Center
            ) {
                Text("+", style = NexusTheme.typography.titleLarge, color = if (clamped < 10) accentColor else colors.inkMuted)
            }
        }
    }
}

/**
 * Smooth 3-2-1 Preparation Countdown Overlay before chronometric arenas start.
 */
@Composable
fun ArenaCountdownOverlay(
    exerciseTitle: String,
    quickRule: String,
    accentColor: Color,
    onFinished: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var count by remember { mutableIntStateOf(3) }

    LaunchedEffect(Unit) {
        while (count > 0) {
            delay(650L)
            count--
        }
        onFinished()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            NexusActionButton(
                text = BilingualText("انصراف", "Cancel").resolve(lang),
                outlined = true,
                accentColor = colors.inkMuted,
                onClick = onCancel
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = exerciseTitle,
                style = NexusTheme.typography.titleLarge,
                color = accentColor,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(3.dp, accentColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (count > 0) NexusFormat.int(count, lang) else BilingualText("شروع!", "GO!").resolve(lang),
                    style = NexusTheme.typography.editorialDisplay,
                    color = accentColor
                )
            }
            Text(
                text = quickRule,
                style = NexusTheme.typography.bodyReading,
                color = colors.inkPrimary,
                textAlign = TextAlign.Center
            )
        }

        Text(
            text = BilingualText("آماده باشید...", "Get ready...").resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}

/**
 * Instant Tactile Feedback Pill shown at the top of arenas after each answer.
 */
@Composable
fun ArenaFeedbackBanner(
    lastWasCorrect: Boolean?,
    streakCount: Int,
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    if (lastWasCorrect == null && streakCount < 2) {
        Spacer(modifier = Modifier.height(28.dp))
        return
    }

    val pillColor = if (lastWasCorrect == true) colors.verifiedMint else colors.errorCrimson
    val label = if (lastWasCorrect == true) {
        if (streakCount >= 2) {
            BilingualText("✓ عالی! (${NexusFormat.int(streakCount, lang)} پاسخ پیاپی)", "✓ Spot on! (${streakCount}x streak)").resolve(lang)
        } else {
            BilingualText("✓ پاسخ درست", "✓ Correct").resolve(lang)
        }
    } else {
        BilingualText("✕ خطا — روی مورد بعدی تمرکز کن", "✕ Missed — stay focused").resolve(lang)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillColor.copy(alpha = 0.16f))
                .border(1.dp, pillColor.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = label,
                style = NexusTheme.typography.captionLabel,
                color = pillColor
            )
        }
    }
}

/**
 * Subtle Psychometric Evidence Badge.
 */
@Composable
fun EvidenceBadgeChip(
    tier: EvidenceTier,
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val badgeColor = when (tier) {
        EvidenceTier.E1 -> NexusPalette.LaserMint
        EvidenceTier.E2 -> NexusPalette.CryoIceBlue
        EvidenceTier.E3 -> NexusPalette.AmberReadGold
        EvidenceTier.E4 -> NexusPalette.SoftLavender
    }
    val shortText = when (tier) {
        EvidenceTier.E1 -> BilingualText("استاندارد طلایی", "Gold Standard").resolve(lang)
        EvidenceTier.E2 -> BilingualText("معتبر علمی", "Validated").resolve(lang)
        EvidenceTier.E3 -> BilingualText("کاربردی", "Applied").resolve(lang)
        EvidenceTier.E4 -> BilingualText("آزمایشی", "Experimental").resolve(lang)
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = badgeColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
    ) {
        Text(
            text = shortText,
            style = NexusTheme.typography.captionLabel,
            color = if (NexusTheme.colors.isDark) badgeColor else NexusTheme.colors.inkPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

/**
 * Compact, Non-Intrusive Expandable Scientific Note Banner (never clutters main view).
 */
@Composable
fun HonestTransferExpectationBanner(
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    var expanded by remember { mutableStateOf(false) }

    NexusSpecularCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        onClick = { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText(
                    fa = "۱۰۰٪ آفلاین • شفافیت علمی و حفظ حریم خصوصی",
                    en = "100% Offline • Scientific Transparency"
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Text(
                text = if (expanded) "▴" else "▾",
                style = NexusTheme.typography.titleMedium,
                color = colors.prestigeGold
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = BilingualText(
                    fa = "تمام داده‌ها منحصراً روی گوشی شما ذخیره می‌شوند (بدون دسترسی اینترنت). تمرین‌ها مهارت تخصصی همان حوزه و انتقال نزدیک را تقویت می‌کنند و ادعای شبه‌علمی افزایش جادویی بهره هوشی ندارند.",
                    en = "All records stay strictly on-device (zero internet permission). Training strengthens practiced skills and bounded near transfer without pseudoscientific IQ claims."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/**
 * Clean, Human-Friendly Adaptive Level Recommendation Card with optional scientific breakdown.
 */
@Composable
fun GlassBoxAdaptationCard(
    decision: AdaptationDecisionSpec,
    onInspect: () -> Unit,
    onAccept: () -> Unit,
    onOverrideRevert: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    var expanded by remember { mutableStateOf(false) }

    val actionLabel = when (decision.userAction) {
        AdaptationUserAction.ACCEPTED -> BilingualText("تأیید شد ✓", "Accepted ✓").resolve(lang)
        AdaptationUserAction.OVERRIDDEN -> BilingualText("سطح قبلی حفظ شد", "Kept Previous Level").resolve(lang)
        AdaptationUserAction.INSPECTED -> BilingualText("جزئیات بررسی شد", "Inspected").resolve(lang)
        AdaptationUserAction.PENDING -> null
    }

    NexusSpecularCard(
        modifier = modifier.fillMaxWidth(),
        accentBorderOverride = colors.kineticAccent
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText(
                    fa = "پیشنهاد هوشمند سطح بعدی",
                    en = "Smart Next-Level Calibration"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = "${NexusFormat.int(decision.previousDifficulty, lang)} ← ${NexusFormat.int(decision.effectiveDifficulty, lang)}",
                style = NexusTheme.typography.metricTabularSmall,
                color = colors.prestigeGold
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = decision.rationale.resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkSecondary
        )

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                decision.factorBreakdown.forEach { factor ->
                    Text(
                        text = "• ${factor.resolve(lang)}",
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NexusActionButton(
                text = BilingualText("جزئیات", "Details").resolve(lang),
                outlined = true,
                accentColor = colors.luminousHighlight,
                modifier = Modifier.weight(1f),
                onClick = {
                    expanded = !expanded
                    onInspect()
                }
            )
            NexusActionButton(
                text = BilingualText("تأیید سطح", "Accept").resolve(lang),
                accentColor = colors.verifiedMint,
                modifier = Modifier.weight(1f),
                onClick = onAccept
            )
            NexusActionButton(
                text = BilingualText("تغییر نده", "Keep Old").resolve(lang),
                outlined = true,
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = onOverrideRevert
            )
        }
        if (actionLabel != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = actionLabel,
                style = NexusTheme.typography.captionLabel,
                color = colors.verifiedMint
            )
        }
    }
}

@Immutable
data class NavDestinationItem(
    val route: String,
    val label: BilingualText,
    val glyph: NexusGlyph
)

/**
 * Multi-Layered Cashmere & Velvet Floating Navigation Dock with Spring Scale & Shadowed Icons.
 */
@Composable
fun NexusFloatingNavigationBar(
    items: List<NavDestinationItem>,
    selectedRoute: String,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .shadow(
                elevation = if (colors.isDark) 14.dp else 10.dp,
                shape = shape,
                ambientColor = Color(0xFF231E1A).copy(alpha = if (colors.isDark) 0.55f else 0.18f),
                spotColor = Color(0xFF231E1A).copy(alpha = if (colors.isDark) 0.65f else 0.24f)
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (colors.isDark) Color(0xFF2A2420) else Color.White,
                        colors.surfaceElevated
                    )
                )
            )
            .border(BorderStroke(1.dp, colors.specularBorderBrush()), shape)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = selectedRoute.startsWith(item.route)
            val activeAccent = colors.kineticAccent
            val itemScale by animateFloatAsState(
                targetValue = if (selected) 1.04f else 1.0f,
                animationSpec = NexusMotion.responsiveTactileSpring(),
                label = "navItemScale"
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .scale(itemScale)
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selected) activeAccent.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelectRoute(item.route) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                NexusVectorIcon(
                    glyph = item.glyph,
                    tint = if (selected) activeAccent else colors.inkMuted,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.label.resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = if (selected) colors.inkPrimary else colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 4-Axis Spider/Radar Chart across VISION, TYPE, READ, and BRAIN.
 */
@Composable
fun NexusQuadDomainRadarChart(
    domainScoresNormalized: Map<LaboratoryId, Float>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val labs = listOf(LaboratoryId.VISION, LaboratoryId.TYPE, LaboratoryId.READ, LaboratoryId.BRAIN)

    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = minOf(size.width, size.height) * 0.40f

        for (ring in 1..4) {
            val r = maxR * (ring / 4f)
            drawCircle(
                color = colors.inkMuted.copy(alpha = 0.20f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        val dataPath = Path()
        labs.forEachIndexed { idx, lab ->
            val angle = (-PI / 2.0 + idx * (PI / 2.0)).toFloat()
            val endX = cx + maxR * cos(angle)
            val endY = cy + maxR * sin(angle)
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.28f),
                start = Offset(cx, cy),
                end = Offset(endX, endY),
                strokeWidth = 1.dp.toPx()
            )

            val normVal = (domainScoresNormalized[lab] ?: 0.2f).coerceIn(0.10f, 1.0f)
            val vx = cx + maxR * normVal * cos(angle)
            val vy = cy + maxR * normVal * sin(angle)
            if (idx == 0) dataPath.moveTo(vx, vy) else dataPath.lineTo(vx, vy)
        }
        dataPath.close()

        drawPath(
            path = dataPath,
            color = colors.luminousHighlight.copy(alpha = 0.22f)
        )
        drawPath(
            path = dataPath,
            color = colors.luminousHighlight,
            style = Stroke(width = 2.4.dp.toPx(), join = StrokeJoin.Round)
        )

        labs.forEachIndexed { idx, lab ->
            val angle = (-PI / 2.0 + idx * (PI / 2.0)).toFloat()
            val normVal = (domainScoresNormalized[lab] ?: 0.2f).coerceIn(0.10f, 1.0f)
            val vx = cx + maxR * normVal * cos(angle)
            val vy = cy + maxR * normVal * sin(angle)
            drawCircle(
                color = colors.accentForLab(lab),
                radius = 5.5.dp.toPx(),
                center = Offset(vx, vy)
            )
        }
    }
}

/**
 * Longitudinal Trend Line Chart.
 */
@Composable
fun NexusLongitudinalTrendChart(
    series: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        for (i in 0..3) {
            val gy = h * (i / 3f)
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.16f),
                start = Offset(0f, gy),
                end = Offset(w, gy),
                strokeWidth = 1f
            )
        }

        if (series.isEmpty()) return@Canvas
        val minVal = series.minOrNull() ?: 0f
        val maxVal = max(minVal + 1e-3f, series.maxOrNull() ?: 1f)
        val path = Path()

        series.forEachIndexed { index, value ->
            val x = if (series.size == 1) w * 0.5f else w * (index.toFloat() / (series.size - 1).toFloat())
            val norm = ((value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
            val y = h * (0.88f - norm * 0.76f)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = accentColor, radius = 4.dp.toPx(), center = Offset(x, y))
        }
        if (series.size >= 2) {
            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Reaction-Time Distribution Histogram.
 */
@Composable
fun NexusRtHistogramChart(
    reactionTimesMs: List<Double>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (reactionTimesMs.isEmpty() || w <= 4f || h <= 4f) return@Canvas

        val binCount = 8
        val minRt = (reactionTimesMs.minOrNull() ?: 150.0).coerceAtLeast(50.0)
        val maxRt = max(minRt + 80.0, reactionTimesMs.maxOrNull() ?: 800.0)
        val span = (maxRt - minRt) / binCount.toDouble()
        val bins = IntArray(binCount)
        for (rt in reactionTimesMs) {
            val b = (((rt - minRt) / span).toInt()).coerceIn(0, binCount - 1)
            bins[b]++
        }
        val peak = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
        val barWidth = (w / binCount.toFloat()) * 0.74f
        val gap = (w / binCount.toFloat()) * 0.26f

        for (i in 0 until binCount) {
            val ratio = bins[i].toFloat() / peak.toFloat()
            val barH = (h * 0.85f * ratio).coerceAtLeast(4f)
            val x = i * (barWidth + gap) + gap * 0.5f
            drawRoundRect(
                color = accentColor.copy(alpha = 0.35f + 0.65f * ratio),
                topLeft = Offset(x, h - barH),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(8f, 8f)
            )
        }
        drawLine(
            color = colors.inkMuted.copy(alpha = 0.35f),
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 1.dp.toPx()
        )
    }
}

/**
 * Speed-Accuracy Tradeoff Plot.
 */
@Composable
fun NexusSpeedAccuracyChart(
    pointsSpeedVsAccuracy: List<Pair<Float, Float>>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val y60 = h * (1f - 0.60f)
        drawLine(
            color = colors.errorCrimson.copy(alpha = 0.45f),
            start = Offset(0f, y60),
            end = Offset(w, y60),
            strokeWidth = 1.2.dp.toPx()
        )

        if (pointsSpeedVsAccuracy.isEmpty()) return@Canvas
        val minSpd = pointsSpeedVsAccuracy.minOf { it.first }
        val maxSpd = max(minSpd + 1f, pointsSpeedVsAccuracy.maxOf { it.first })

        for ((spd, acc) in pointsSpeedVsAccuracy) {
            val nx = ((spd - minSpd) / (maxSpd - minSpd)).coerceIn(0.05f, 0.95f)
            val ny = (1f - acc.coerceIn(0f, 1f)).coerceIn(0.06f, 0.94f)
            val dotColor = if (acc >= 0.80f) colors.verifiedMint else if (acc >= 0.60f) colors.prestigeGold else colors.errorCrimson
            drawCircle(
                color = dotColor,
                radius = 5.dp.toPx(),
                center = Offset(w * nx, h * ny)
            )
        }
    }
}

/**
 * Per-Key Motor Latency & Error Heatmap Strip for Lab 2 (TYPE).
 */
@Composable
fun KeystrokeHeatmapPanel(
    cells: List<KeyHeatmapCell>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = BilingualText(
                fa = "کلیدهای نیازمند تمرین بیشتر",
                en = "Keys Needing Practice"
            ).resolve(lang),
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            cells.take(6).forEach { cell ->
                val heat = ((cell.meanLatencyMs / 320.0) + cell.errorRate * 1.5).coerceIn(0.15, 1.0).toFloat()
                val tileColor = Color(
                    red = (0.25f + 0.70f * heat).coerceIn(0f, 1f),
                    green = (0.78f - 0.55f * heat).coerceIn(0f, 1f),
                    blue = 0.55f
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tileColor.copy(alpha = 0.20f))
                        .border(1.dp, tileColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = when (cell.character) {
                            '\u200C' -> BilingualText("نیم‌فاصله", "ZWNJ").resolve(lang)
                            ' ' -> BilingualText("فاصله", "Space").resolve(lang)
                            else -> cell.character.toString()
                        },
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = NexusFormat.ms(cell.meanLatencyMs, lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                }
            }
        }
    }
}

/**
 * Live Arena HUD Header with animated progress bar & clean bilingual exit control.
 */
@Composable
fun ArenaPrecisionHeader(
    labTitle: String,
    exerciseName: String,
    progressLabel: String,
    accentColor: Color,
    onAbort: () -> Unit,
    progressFraction: Float? = null
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val animProgress by animateFloatAsState(
        targetValue = (progressFraction ?: 0f).coerceIn(0f, 1f),
        animationSpec = NexusMotion.criticallyDampedSpring(),
        label = "arenaHudProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceElevated)
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (labTitle.isNotBlank()) {
                    Text(text = labTitle, style = NexusTheme.typography.captionLabel, color = accentColor)
                }
                Text(
                    text = exerciseName,
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = NexusFormat.digits(progressLabel, lang),
                    style = NexusTheme.typography.metricTabularSmall,
                    color = accentColor
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.inkMuted.copy(alpha = 0.35f), CircleShape)
                    .clickable(role = Role.Button, onClick = onAbort),
                contentAlignment = Alignment.Center
            ) {
                Text("✕", style = NexusTheme.typography.titleMedium, color = colors.inkSecondary)
            }
        }

        if (progressFraction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceRecessed)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animProgress)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }
    }
}
