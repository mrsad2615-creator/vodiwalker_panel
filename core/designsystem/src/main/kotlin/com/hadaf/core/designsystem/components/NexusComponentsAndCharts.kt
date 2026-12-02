package com.hadaf.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.adaptive.AdaptationDecisionSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.EvidenceTier
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.typing.KeyHeatmapCell
import java.util.Locale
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
 * Bespoke geometric Canvas vector iconography — zero generic Material icons.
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
        val stroke = Stroke(width = minOf(w, h) * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            NexusGlyph.NEXUS_HUB -> {
                val hex = Path()
                for (i in 0..5) {
                    val a = (PI / 3.0 * i - PI / 6.0).toFloat()
                    val px = cx + r * cos(a)
                    val py = cy + r * sin(a)
                    if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
                }
                hex.close()
                drawPath(hex, color = tint, style = stroke)
                drawCircle(color = tint, radius = r * 0.24f, center = Offset(cx, cy))
            }
            NexusGlyph.VISION -> {
                val eye = Path().apply {
                    moveTo(cx - r, cy)
                    quadraticTo(cx, cy - r * 0.85f, cx + r, cy)
                    quadraticTo(cx, cy + r * 0.85f, cx - r, cy)
                    close()
                }
                drawPath(eye, color = tint, style = stroke)
                drawCircle(color = tint, radius = r * 0.28f, center = Offset(cx, cy))
            }
            NexusGlyph.TYPE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - r, cy - r * 0.72f),
                    size = Size(r * 2f, r * 1.44f),
                    cornerRadius = CornerRadius(r * 0.22f, r * 0.22f),
                    style = stroke
                )
                drawLine(tint, Offset(cx - r * 0.5f, cy + r * 0.3f), Offset(cx + r * 0.5f, cy + r * 0.3f), stroke.width)
                drawCircle(tint, r * 0.11f, Offset(cx - r * 0.45f, cy - r * 0.2f))
                drawCircle(tint, r * 0.11f, Offset(cx, cy - r * 0.2f))
                drawCircle(tint, r * 0.11f, Offset(cx + r * 0.45f, cy - r * 0.2f))
            }
            NexusGlyph.READ -> {
                drawLine(tint, Offset(cx, cy - r * 0.75f), Offset(cx, cy + r * 0.8f), stroke.width)
                val leftPage = Path().apply {
                    moveTo(cx, cy - r * 0.7f)
                    lineTo(cx - r, cy - r * 0.85f)
                    lineTo(cx - r, cy + r * 0.65f)
                    lineTo(cx, cy + r * 0.8f)
                }
                val rightPage = Path().apply {
                    moveTo(cx, cy - r * 0.7f)
                    lineTo(cx + r, cy - r * 0.85f)
                    lineTo(cx + r, cy + r * 0.65f)
                    lineTo(cx, cy + r * 0.8f)
                }
                drawPath(leftPage, tint, style = stroke)
                drawPath(rightPage, tint, style = stroke)
            }
            NexusGlyph.BRAIN -> {
                drawCircle(tint, r * 0.88f, Offset(cx, cy), style = stroke)
                drawLine(tint, Offset(cx, cy - r * 0.85f), Offset(cx, cy + r * 0.85f), stroke.width)
                drawCircle(tint, r * 0.18f, Offset(cx - r * 0.42f, cy - r * 0.22f))
                drawCircle(tint, r * 0.18f, Offset(cx + r * 0.42f, cy - r * 0.22f))
                drawCircle(tint, r * 0.18f, Offset(cx - r * 0.36f, cy + r * 0.35f))
                drawCircle(tint, r * 0.18f, Offset(cx + r * 0.36f, cy + r * 0.35f))
            }
            NexusGlyph.ANALYTICS -> {
                drawLine(tint, Offset(cx - r, cy + r * 0.8f), Offset(cx + r, cy + r * 0.8f), stroke.width)
                val trend = Path().apply {
                    moveTo(cx - r * 0.85f, cy + r * 0.45f)
                    lineTo(cx - r * 0.25f, cy - r * 0.1f)
                    lineTo(cx + r * 0.25f, cy + r * 0.18f)
                    lineTo(cx + r * 0.85f, cy - r * 0.68f)
                }
                drawPath(trend, tint, style = stroke)
            }
            NexusGlyph.ASSESSMENT -> {
                val diamond = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(diamond, tint, style = stroke)
                drawCircle(tint, r * 0.24f, Offset(cx, cy))
            }
            NexusGlyph.LIBRARY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - r * 0.8f, cy - r * 0.9f),
                    size = Size(r * 1.6f, r * 1.8f),
                    cornerRadius = CornerRadius(r * 0.18f, r * 0.18f),
                    style = stroke
                )
                drawLine(tint, Offset(cx - r * 0.45f, cy - r * 0.35f), Offset(cx + r * 0.45f, cy - r * 0.35f), stroke.width)
                drawLine(tint, Offset(cx - r * 0.45f, cy + r * 0.10f), Offset(cx + r * 0.45f, cy + r * 0.10f), stroke.width)
            }
            NexusGlyph.SETTINGS -> {
                drawCircle(tint, r * 0.52f, Offset(cx, cy), style = stroke)
                for (i in 0..7) {
                    val a = (PI / 4.0 * i).toFloat()
                    drawLine(
                        tint,
                        Offset(cx + r * 0.62f * cos(a), cy + r * 0.62f * sin(a)),
                        Offset(cx + r * 0.92f * cos(a), cy + r * 0.92f * sin(a)),
                        stroke.width
                    )
                }
            }
            NexusGlyph.SHIELD_AIRGAP -> {
                val shield = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r * 0.82f, cy - r * 0.55f)
                    lineTo(cx + r * 0.68f, cy + r * 0.35f)
                    lineTo(cx, cy + r)
                    lineTo(cx - r * 0.68f, cy + r * 0.35f)
                    lineTo(cx - r * 0.82f, cy - r * 0.55f)
                    close()
                }
                drawPath(shield, tint, style = stroke)
            }
        }
    }
}

/**
 * Machined aluminum / optical glass surface card with 1dp specular linear-gradient border.
 */
@Composable
fun NexusSpecularCard(
    modifier: Modifier = Modifier,
    accentBorderOverride: Color? = null,
    cornerRadius: Dp = 18.dp,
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

    val borderModifier = if (accentBorderOverride != null) {
        Modifier.border(1.dp, accentBorderOverride.copy(alpha = 0.62f), shape)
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
            .clip(shape)
            .background(colors.surfaceElevated)
            .then(borderModifier)
            .then(clickMod)
            .padding(16.dp),
        content = content
    )
}

/**
 * WCAG 2.2 AAA & >=48dp touch-target bespoke action button with critically damped spring press.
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
    val shape = RoundedCornerShape(14.dp)
    val bgColor = when {
        !enabled -> colors.surfaceRecessed
        outlined -> Color.Transparent
        else -> accentColor
    }
    val textColor = when {
        !enabled -> colors.inkMuted
        outlined -> accentColor
        accentColor == NexusPalette.ChampagneGold || accentColor == NexusPalette.CryoIceBlue || accentColor == NexusPalette.LaserMint ->
            NexusPalette.ObsidianBlack
        else -> Color.White
    }

    Box(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (outlined) accentColor.copy(alpha = 0.8f) else accentColor.copy(alpha = 0.35f),
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = NexusTheme.typography.titleMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Psychometric Evidence Classification Badge (E1 - E4).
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
        EvidenceTier.E3 -> NexusPalette.ChampagneGold
        EvidenceTier.E4 -> NexusPalette.SoftLavender
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = badgeColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
    ) {
        Text(
            text = tier.label.resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = if (NexusTheme.colors.isDark) badgeColor else NexusTheme.colors.inkPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Mandatory Honest Scientific Disclaimer Banner differentiating Task Mastery, Near Transfer, and Far Transfer.
 */
@Composable
fun HonestTransferExpectationBanner(
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    NexusSpecularCard(
        modifier = modifier.fillMaxWidth(),
        accentBorderOverride = colors.prestigeGold.copy(alpha = 0.5f)
    ) {
        Text(
            text = BilingualText(
                fa = "چارچوب صداقت علمی هدف: تسلط بر تکلیف ≠ افزایش بهره هوشی کل",
                en = "HADAF Scientific Integrity: Task Mastery ≠ Guaranteed General IQ Gain"
            ).resolve(lang),
            style = NexusTheme.typography.titleMedium,
            color = colors.prestigeGold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = BilingualText(
                fa = "شواهد رده E1 بهبود پایدار در مهارت تمرین‌شده و انتقال نزدیک محدود را تایید می‌کنند؛ هدف هیچ‌گونه ادعای پزشکی یا افزایش تضمین‌شده عامل هوش عمومی (g) ندارد.",
                en = "Tier-E1 meta-analyses confirm strong practiced-task improvement and bounded near transfer. HADAF makes zero medical claims or g-factor promises."
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary
        )
    }
}

/**
 * Glass-Box Explainable Adaptation Card with 1-tap Inspect, Accept, and Override governance.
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
                    fa = "موتور تطبیقی شیشه‌ای (QUEST + پلکانی)",
                    en = "Glass-Box Bayesian Adaptation"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.luminousHighlight
            )
            Text(
                text = "L${decision.previousDifficulty} → L${decision.effectiveDifficulty}",
                style = NexusTheme.typography.metricTabularSmall,
                color = colors.prestigeGold
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = decision.rationale.resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                decision.factorBreakdown.forEach { factor ->
                    Text(
                        text = "• ${factor.resolve(lang)}",
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary,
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
                text = BilingualText("بررسی", "Inspect").resolve(lang),
                outlined = true,
                accentColor = colors.luminousHighlight,
                modifier = Modifier.weight(1f),
                onClick = {
                    expanded = !expanded
                    onInspect()
                }
            )
            NexusActionButton(
                text = BilingualText("تایید", "Accept").resolve(lang),
                accentColor = colors.kineticAccent,
                modifier = Modifier.weight(1f),
                onClick = onAccept
            )
            NexusActionButton(
                text = BilingualText("لغو تغییر", "Override").resolve(lang),
                outlined = true,
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = onOverrideRevert
            )
        }
        if (decision.userAction != AdaptationUserAction.PENDING) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    fa = "وضعیت فرمان کاربر: ${decision.userAction.name}",
                    en = "Governance State: ${decision.userAction.name}"
                ).resolve(lang),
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
 * Custom Floating NEXUS CORE Docked Navigation Bar.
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
    val shape = RoundedCornerShape(24.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(shape)
            .background(colors.surfaceElevated.copy(alpha = 0.96f))
            .border(BorderStroke(1.dp, colors.specularBorderBrush()), shape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = selectedRoute.startsWith(item.route)
            val tint = if (selected) colors.prestigeGold else colors.inkMuted
            Column(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) colors.kineticAccent.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelectRoute(item.route) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                NexusVectorIcon(
                    glyph = item.glyph,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.label.resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = tint,
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================================
// CUSTOM CANVAS SCIENTIFIC CHARTS (Performance Center & Post-Session Telemetry)
// ============================================================================

/**
 * 4-Axis Multi-Dimensional Spider/Radar Chart across VISION, TYPE, READ, and BRAIN.
 */
@Composable
fun NexusQuadDomainRadarChart(
    domainScoresNormalized: Map<LaboratoryId, Float>, // [0f .. 1f]
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val labs = listOf(LaboratoryId.VISION, LaboratoryId.TYPE, LaboratoryId.READ, LaboratoryId.BRAIN)

    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = minOf(size.width, size.height) * 0.40f

        // Concentric calibration rings (25%, 50%, 75%, 100%)
        for (ring in 1..4) {
            val r = maxR * (ring / 4f)
            drawCircle(
                color = colors.inkMuted.copy(alpha = 0.22f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Orthogonal axes
        val dataPath = Path()
        labs.forEachIndexed { idx, lab ->
            val angle = (-PI / 2.0 + idx * (PI / 2.0)).toFloat()
            val endX = cx + maxR * cos(angle)
            val endY = cy + maxR * sin(angle)
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.30f),
                start = Offset(cx, cy),
                end = Offset(endX, endY),
                strokeWidth = 1.dp.toPx()
            )

            val normVal = (domainScoresNormalized[lab] ?: 0.2f).coerceIn(0.08f, 1.0f)
            val vx = cx + maxR * normVal * cos(angle)
            val vy = cy + maxR * normVal * sin(angle)
            if (idx == 0) dataPath.moveTo(vx, vy) else dataPath.lineTo(vx, vy)
        }
        dataPath.close()

        drawPath(
            path = dataPath,
            color = colors.kineticAccent.copy(alpha = 0.26f)
        )
        drawPath(
            path = dataPath,
            color = colors.prestigeGold,
            style = Stroke(width = 2.4.dp.toPx(), join = StrokeJoin.Round)
        )

        labs.forEachIndexed { idx, lab ->
            val angle = (-PI / 2.0 + idx * (PI / 2.0)).toFloat()
            val normVal = (domainScoresNormalized[lab] ?: 0.2f).coerceIn(0.08f, 1.0f)
            val vx = cx + maxR * normVal * cos(angle)
            val vy = cy + maxR * normVal * sin(angle)
            drawCircle(
                color = colors.accentForLab(lab),
                radius = 5.dp.toPx(),
                center = Offset(vx, vy)
            )
        }
    }
}

/**
 * Custom Canvas Longitudinal Trend Line Chart.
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

        // Baseline grid
        for (i in 0..3) {
            val gy = h * (i / 3f)
            drawLine(
                color = colors.inkMuted.copy(alpha = 0.18f),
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
            drawCircle(color = accentColor, radius = 3.5.dp.toPx(), center = Offset(x, y))
        }
        if (series.size >= 2) {
            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Custom Canvas Reaction-Time Distribution Histogram (8 bins across observed latency range).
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
            val barH = (h * 0.85f * ratio).coerceAtLeast(3f)
            val x = i * (barWidth + gap) + gap * 0.5f
            drawRoundRect(
                color = accentColor.copy(alpha = 0.35f + 0.65f * ratio),
                topLeft = Offset(x, h - barH),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
        drawLine(
            color = colors.inkMuted.copy(alpha = 0.4f),
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 1.dp.toPx()
        )
    }
}

/**
 * Custom Canvas Speed-Accuracy Tradeoff (SAT) Scatter & Frontier Plot.
 */
@Composable
fun NexusSpeedAccuracyChart(
    pointsSpeedVsAccuracy: List<Pair<Float, Float>>, // (speedMetric, accuracy [0..1])
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        // 60% minimum validity threshold line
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
                radius = 4.5.dp.toPx(),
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
                fa = "نقشه گرمایی تاخیر و خطای کلیدها",
                en = "Per-Key Motor Latency & Error Heatmap"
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
                        .clip(RoundedCornerShape(10.dp))
                        .background(tileColor.copy(alpha = 0.22f))
                        .border(1.dp, tileColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (cell.character == '\u200C') "ZWNJ" else cell.character.toString(),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.0f", cell.meanLatencyMs)}ms",
                        style = NexusTheme.typography.metricTabularSmall,
                        color = colors.inkSecondary
                    )
                }
            }
        }
    }
}

/**
 * Live Chronometric Header Strip used inside 2D precision arenas.
 */
@Composable
fun ArenaPrecisionHeader(
    labTitle: String,
    exerciseName: String,
    progressLabel: String,
    accentColor: Color,
    onAbort: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = labTitle, style = NexusTheme.typography.captionLabel, color = accentColor)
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
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = progressLabel,
                style = NexusTheme.typography.metricTabularSmall,
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        NexusActionButton(
            text = BilingualText("خروج", "Exit").resolve(lang),
            outlined = true,
            accentColor = colors.inkMuted,
            onClick = onAbort
        )
    }
}
