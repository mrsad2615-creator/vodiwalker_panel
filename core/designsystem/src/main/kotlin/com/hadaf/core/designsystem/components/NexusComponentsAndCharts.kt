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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusColorMath
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusSprings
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
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified 24×24 Optical-Grid Vector Glyph Registry for HADAF v5.0.
 * Eliminates raw Unicode arrows/emojis and guarantees razor-sharp geometric consistency.
 */
enum class NexusGlyph {
    NEXUS_HUB,
    ANALYTICS,
    VISION,
    TYPE,
    READ,
    BRAIN,
    MEMORY,
    ASSESSMENT,
    LIBRARY,
    SETTINGS,
    SHIELD_AIRGAP,
    CHEVRON_BACK,
    CHEVRON_FORWARD,
    PLAY,
    PAUSE,
    CLOSE,
    CHECK,
    UNDO,
    SLIDER_TUNE,
    SPATIAL_NODE,
    SYMBOL_SPARK,
    TARGET_CROSSHAIR,
    THEME_CONTRAST,
    GLOBE_LANG
}

/**
 * Multi-plane optical shadow & top specular bevel modifier calibrated separately for
 * Sovereign Obsidian (dark) and Editorial Alabaster (light) physics.
 */
@Composable
fun Modifier.nexusOpticalElevation(
    shape: RoundedCornerShape,
    elevation: Dp,
    accentTint: Color? = null
): Modifier {
    val colors = NexusTheme.colors
    if (elevation <= 0.dp) return this

    val ambient = if (colors.isDark) {
        Color.Black.copy(alpha = 0.52f)
    } else {
        NexusPalette.WarmShadowEspresso.copy(alpha = 0.11f)
    }
    val spot = if (colors.isDark) {
        (accentTint ?: Color.Black).copy(alpha = if (accentTint != null) 0.28f else 0.62f)
    } else {
        (accentTint ?: NexusPalette.WarmShadowEspresso).copy(alpha = if (accentTint != null) 0.18f else 0.16f)
    }

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = ambient,
            spotColor = spot
        )
}

/**
 * Draws a subtle top-edge specular catchlight on elevated cards & buttons for tactile realism.
 */
@Composable
fun Modifier.nexusTopSpecularRim(
    cornerRadius: Dp,
    highlightAlpha: Float = if (NexusTheme.colors.isDark) 0.14f else 0.85f
): Modifier {
    val topLight = Color.White.copy(alpha = highlightAlpha)
    return this.drawWithContent {
        drawContent()
        val inset = 1.dp.toPx()
        val r = cornerRadius.toPx()
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    topLight,
                    topLight,
                    Color.Transparent
                )
            ),
            start = Offset(r * 0.7f, inset),
            end = Offset((size.width - r * 0.7f).coerceAtLeast(r * 0.7f + 1f), inset),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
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
 * Jewel-bezel Atelier Medallion Icon for studio cards, headers, and feature rows.
 * Calibrated for both Sovereign Obsidian (anodized dark glass inset) and Editorial Alabaster (porcelain inset).
 */
@Composable
fun NexusShadowedIconMedallion(
    glyph: NexusGlyph,
    accentColor: Color,
    modifier: Modifier = Modifier,
    boxSize: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    cornerRadius: Dp = 15.dp
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val cushionBrush = Brush.verticalGradient(
        colors = if (colors.isDark) {
            listOf(
                accentColor.copy(alpha = 0.22f),
                colors.surfaceRecessed.copy(alpha = 0.92f)
            )
        } else {
            listOf(
                Color.White,
                accentColor.copy(alpha = 0.12f)
            )
        }
    )

    Box(
        modifier = modifier
            .size(boxSize)
            .nexusOpticalElevation(
                shape = shape,
                elevation = if (colors.isDark) 6.dp else 4.dp,
                accentTint = accentColor
            )
            .clip(shape)
            .background(cushionBrush)
            .border(
                BorderStroke(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            if (colors.isDark) accentColor.copy(alpha = 0.52f) else Color.White,
                            accentColor.copy(alpha = if (colors.isDark) 0.20f else 0.34f)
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
 * Precision 24×24 Optical-Grid Vector Iconography with RTL-aware directional chevrons.
 */
@Composable
fun NexusVectorIcon(
    glyph: NexusGlyph,
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.41f
        val strokeW = (minOf(w, h) * 0.088f).coerceAtLeast(1.4.dp.toPx())
        val softFill = tint.copy(alpha = 0.15f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            NexusGlyph.NEXUS_HUB -> {
                // Precision Focal Compass: Outer calibrated ring + sculpted 4-point star prism
                drawCircle(color = softFill, radius = r * 0.92f, center = Offset(cx, cy))
                drawCircle(color = tint, radius = r * 0.92f, center = Offset(cx, cy), style = stroke)
                val star = Path().apply {
                    moveTo(cx, cy - r * 0.58f)
                    quadraticTo(cx + r * 0.14f, cy - r * 0.14f, cx + r * 0.58f, cy)
                    quadraticTo(cx + r * 0.14f, cy + r * 0.14f, cx, cy + r * 0.58f)
                    quadraticTo(cx - r * 0.14f, cy + r * 0.14f, cx - r * 0.58f, cy)
                    quadraticTo(cx - r * 0.14f, cy - r * 0.14f, cx, cy - r * 0.58f)
                    close()
                }
                drawPath(star, color = tint)
            }

            NexusGlyph.VISION -> {
                val eye = Path().apply {
                    moveTo(cx - r * 1.02f, cy)
                    quadraticTo(cx, cy - r * 0.86f, cx + r * 1.02f, cy)
                    quadraticTo(cx, cy + r * 0.86f, cx - r * 1.02f, cy)
                    close()
                }
                drawPath(eye, color = softFill)
                drawPath(eye, color = tint, style = stroke)
                drawCircle(color = tint, radius = r * 0.34f, center = Offset(cx, cy), style = stroke)
                drawCircle(color = tint, radius = r * 0.14f, center = Offset(cx, cy))
            }

            NexusGlyph.TYPE -> {
                val topLeft = Offset(cx - r * 0.96f, cy - r * 0.72f)
                val boxSz = Size(r * 1.92f, r * 1.44f)
                val cr = CornerRadius(r * 0.30f, r * 0.30f)
                drawRoundRect(color = softFill, topLeft = topLeft, size = boxSz, cornerRadius = cr)
                drawRoundRect(color = tint, topLeft = topLeft, size = boxSz, cornerRadius = cr, style = stroke)
                for (col in -1..1) {
                    drawCircle(tint, r * 0.11f, Offset(cx + col * r * 0.44f, cy - r * 0.22f))
                }
                drawLine(tint, Offset(cx - r * 0.46f, cy + r * 0.28f), Offset(cx + r * 0.46f, cy + r * 0.28f), strokeW, StrokeCap.Round)
            }

            NexusGlyph.READ -> {
                val book = Path().apply {
                    moveTo(cx, cy - r * 0.66f)
                    quadraticTo(cx - r * 0.52f, cy - r * 0.90f, cx - r * 0.96f, cy - r * 0.70f)
                    lineTo(cx - r * 0.96f, cy + r * 0.66f)
                    quadraticTo(cx - r * 0.50f, cy + r * 0.48f, cx, cy + r * 0.76f)
                    quadraticTo(cx + r * 0.50f, cy + r * 0.48f, cx + r * 0.96f, cy + r * 0.66f)
                    lineTo(cx + r * 0.96f, cy - r * 0.70f)
                    quadraticTo(cx + r * 0.52f, cy - r * 0.90f, cx, cy - r * 0.66f)
                    close()
                }
                drawPath(book, softFill)
                drawPath(book, tint, style = stroke)
                drawLine(tint, Offset(cx, cy - r * 0.64f), Offset(cx, cy + r * 0.74f), strokeW, StrokeCap.Round)
            }

            NexusGlyph.MEMORY -> {
                // Struck bell and one echo: recall is a return to a place, not a new event.
                drawCircle(softFill, r * 0.62f, Offset(cx, cy - r * 0.30f))
                drawCircle(tint, r * 0.34f, Offset(cx, cy - r * 0.30f), style = stroke)
                drawCircle(tint.copy(alpha = 0.55f), r * 0.60f, Offset(cx, cy - r * 0.30f), style = stroke)
                drawLine(
                    tint.copy(alpha = 0.70f),
                    Offset(cx - r * 0.24f, cy + r * 0.18f),
                    Offset(cx + r * 0.24f, cy + r * 0.18f),
                    strokeW * 0.9f,
                    StrokeCap.Round
                )
                drawLine(
                    tint.copy(alpha = 0.40f),
                    Offset(cx - r * 0.40f, cy + r * 0.52f),
                    Offset(cx + r * 0.40f, cy + r * 0.52f),
                    strokeW * 0.8f,
                    StrokeCap.Round
                )
            }
            NexusGlyph.BRAIN -> {
                // Neural Symmetry Network: Dual cortical lobes + synaptic bridge
                drawCircle(softFill, r * 0.88f, Offset(cx, cy))
                drawCircle(tint, r * 0.88f, Offset(cx, cy), style = stroke)
                drawLine(tint, Offset(cx, cy - r * 0.84f), Offset(cx, cy + r * 0.84f), strokeW * 0.9f, StrokeCap.Round)
                val nodes = listOf(
                    Offset(cx - r * 0.42f, cy - r * 0.26f),
                    Offset(cx + r * 0.42f, cy - r * 0.26f),
                    Offset(cx - r * 0.36f, cy + r * 0.32f),
                    Offset(cx + r * 0.36f, cy + r * 0.32f)
                )
                drawLine(tint.copy(alpha = 0.55f), nodes[0], nodes[2], strokeW * 0.75f)
                drawLine(tint.copy(alpha = 0.55f), nodes[1], nodes[3], strokeW * 0.75f)
                nodes.forEach { pt -> drawCircle(tint, r * 0.15f, pt) }
            }

            NexusGlyph.ANALYTICS -> {
                val area = Path().apply {
                    moveTo(cx - r * 0.88f, cy + r * 0.76f)
                    lineTo(cx - r * 0.88f, cy + r * 0.36f)
                    lineTo(cx - r * 0.28f, cy - r * 0.10f)
                    lineTo(cx + r * 0.22f, cy + r * 0.14f)
                    lineTo(cx + r * 0.86f, cy - r * 0.62f)
                    lineTo(cx + r * 0.86f, cy + r * 0.76f)
                    close()
                }
                drawPath(area, softFill)
                val trend = Path().apply {
                    moveTo(cx - r * 0.88f, cy + r * 0.36f)
                    lineTo(cx - r * 0.28f, cy - r * 0.10f)
                    lineTo(cx + r * 0.22f, cy + r * 0.14f)
                    lineTo(cx + r * 0.86f, cy - r * 0.62f)
                }
                drawPath(trend, tint, style = stroke)
                drawLine(tint.copy(alpha = 0.5f), Offset(cx - r * 0.92f, cy + r * 0.78f), Offset(cx + r * 0.92f, cy + r * 0.78f), strokeW * 0.85f, StrokeCap.Round)
                drawCircle(tint, r * 0.18f, Offset(cx + r * 0.86f, cy - r * 0.62f))
            }

            NexusGlyph.ASSESSMENT -> {
                val oct = Path()
                for (i in 0 until 8) {
                    val a = (i * 45.0 - 90.0) * PI / 180.0
                    val px = cx + (r * 0.92f * cos(a)).toFloat()
                    val py = cy + (r * 0.92f * sin(a)).toFloat()
                    if (i == 0) oct.moveTo(px, py) else oct.lineTo(px, py)
                }
                oct.close()
                drawPath(oct, softFill)
                drawPath(oct, tint, style = stroke)
                val check = Path().apply {
                    moveTo(cx - r * 0.34f, cy + r * 0.02f)
                    lineTo(cx - r * 0.08f, cy + r * 0.28f)
                    lineTo(cx + r * 0.38f, cy - r * 0.24f)
                }
                drawPath(check, tint, style = stroke)
            }

            NexusGlyph.LIBRARY -> {
                val tl = Offset(cx - r * 0.80f, cy - r * 0.88f)
                val sz = Size(r * 1.60f, r * 1.76f)
                val cr = CornerRadius(r * 0.26f, r * 0.26f)
                drawRoundRect(softFill, tl, sz, cr)
                drawRoundRect(tint, tl, sz, cr, style = stroke)
                drawLine(tint, Offset(cx - r * 0.40f, cy - r * 0.34f), Offset(cx + r * 0.40f, cy - r * 0.34f), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx - r * 0.40f, cy + r * 0.06f), Offset(cx + r * 0.40f, cy + r * 0.06f), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx - r * 0.40f, cy + r * 0.44f), Offset(cx + r * 0.14f, cy + r * 0.44f), strokeW, StrokeCap.Round)
            }

            NexusGlyph.SETTINGS, NexusGlyph.SLIDER_TUNE -> {
                drawLine(tint, Offset(cx - r * 0.84f, cy - r * 0.42f), Offset(cx + r * 0.84f, cy - r * 0.42f), strokeW, StrokeCap.Round)
                drawCircle(softFill, r * 0.28f, Offset(cx + r * 0.28f, cy - r * 0.42f))
                drawCircle(tint, r * 0.23f, Offset(cx + r * 0.28f, cy - r * 0.42f))

                drawLine(tint, Offset(cx - r * 0.84f, cy + r * 0.42f), Offset(cx + r * 0.84f, cy + r * 0.42f), strokeW, StrokeCap.Round)
                drawCircle(softFill, r * 0.28f, Offset(cx - r * 0.28f, cy + r * 0.42f))
                drawCircle(tint, r * 0.23f, Offset(cx - r * 0.28f, cy + r * 0.42f))
            }

            NexusGlyph.SHIELD_AIRGAP -> {
                val shield = Path().apply {
                    moveTo(cx, cy - r * 0.94f)
                    lineTo(cx + r * 0.80f, cy - r * 0.54f)
                    quadraticTo(cx + r * 0.76f, cy + r * 0.44f, cx, cy + r * 0.94f)
                    quadraticTo(cx - r * 0.76f, cy + r * 0.44f, cx - r * 0.80f, cy - r * 0.54f)
                    close()
                }
                drawPath(shield, softFill)
                drawPath(shield, tint, style = stroke)
                val check = Path().apply {
                    moveTo(cx - r * 0.30f, cy + r * 0.02f)
                    lineTo(cx - r * 0.06f, cy + r * 0.26f)
                    lineTo(cx + r * 0.34f, cy - r * 0.20f)
                }
                drawPath(check, tint, style = stroke)
            }

            NexusGlyph.CHEVRON_BACK -> {
                val dir = if (isRtl) 1f else -1f
                val p = Path().apply {
                    moveTo(cx - dir * r * 0.28f, cy - r * 0.58f)
                    lineTo(cx + dir * r * 0.34f, cy)
                    lineTo(cx - dir * r * 0.28f, cy + r * 0.58f)
                }
                drawPath(p, tint, style = stroke)
            }

            NexusGlyph.CHEVRON_FORWARD -> {
                val dir = if (isRtl) -1f else 1f
                val p = Path().apply {
                    moveTo(cx - dir * r * 0.28f, cy - r * 0.58f)
                    lineTo(cx + dir * r * 0.34f, cy)
                    lineTo(cx - dir * r * 0.28f, cy + r * 0.58f)
                }
                drawPath(p, tint, style = stroke)
            }

            NexusGlyph.PLAY -> {
                val dir = if (isRtl) -1f else 1f
                val tri = Path().apply {
                    moveTo(cx - dir * r * 0.42f, cy - r * 0.58f)
                    lineTo(cx + dir * r * 0.56f, cy)
                    lineTo(cx - dir * r * 0.42f, cy + r * 0.58f)
                    close()
                }
                drawPath(tri, tint)
            }

            NexusGlyph.PAUSE -> {
                val barW = r * 0.34f
                val barH = r * 1.16f
                drawRoundRect(tint, Offset(cx - r * 0.52f, cy - barH / 2f), Size(barW, barH), CornerRadius(barW / 2f, barW / 2f))
                drawRoundRect(tint, Offset(cx + r * 0.18f, cy - barH / 2f), Size(barW, barH), CornerRadius(barW / 2f, barW / 2f))
            }

            NexusGlyph.CLOSE -> {
                val d = r * 0.48f
                drawLine(tint, Offset(cx - d, cy - d), Offset(cx + d, cy + d), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx + d, cy - d), Offset(cx - d, cy + d), strokeW, StrokeCap.Round)
            }

            NexusGlyph.CHECK -> {
                val p = Path().apply {
                    moveTo(cx - r * 0.56f, cy + r * 0.04f)
                    lineTo(cx - r * 0.14f, cy + r * 0.46f)
                    lineTo(cx + r * 0.60f, cy - r * 0.42f)
                }
                drawPath(p, tint, style = stroke)
            }

            NexusGlyph.UNDO -> {
                drawArc(
                    color = tint,
                    startAngle = 210f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(cx - r * 0.72f, cy - r * 0.62f),
                    size = Size(r * 1.44f, r * 1.36f),
                    style = stroke
                )
                val head = Path().apply {
                    moveTo(cx - r * 0.76f, cy - r * 0.64f)
                    lineTo(cx - r * 0.66f, cy - r * 0.16f)
                    lineTo(cx - r * 0.22f, cy - r * 0.38f)
                }
                drawPath(head, tint, style = stroke)
            }

            NexusGlyph.SPATIAL_NODE -> {
                val cr = CornerRadius(r * 0.22f, r * 0.22f)
                drawRoundRect(softFill, Offset(cx - r * 0.78f, cy - r * 0.78f), Size(r * 1.56f, r * 1.56f), cr)
                drawRoundRect(tint, Offset(cx - r * 0.78f, cy - r * 0.78f), Size(r * 1.56f, r * 1.56f), cr, style = stroke)
                drawCircle(tint, r * 0.26f, Offset(cx, cy))
            }

            NexusGlyph.SYMBOL_SPARK -> {
                val d = r * 0.78f
                val p = Path().apply {
                    moveTo(cx, cy - d)
                    quadraticTo(cx + d * 0.18f, cy - d * 0.18f, cx + d, cy)
                    quadraticTo(cx + d * 0.18f, cy + d * 0.18f, cx, cy + d)
                    quadraticTo(cx - d * 0.18f, cy + d * 0.18f, cx - d, cy)
                    quadraticTo(cx - d * 0.18f, cy - d * 0.18f, cx, cy - d)
                    close()
                }
                drawPath(p, softFill)
                drawPath(p, tint, style = stroke)
            }

            NexusGlyph.TARGET_CROSSHAIR -> {
                drawCircle(softFill, r * 0.72f, Offset(cx, cy))
                drawCircle(tint, r * 0.72f, Offset(cx, cy), style = stroke)
                drawCircle(tint, r * 0.20f, Offset(cx, cy))
                drawLine(tint, Offset(cx, cy - r * 0.98f), Offset(cx, cy - r * 0.46f), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx, cy + r * 0.46f), Offset(cx, cy + r * 0.98f), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx - r * 0.98f, cy), Offset(cx - r * 0.46f, cy), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(cx + r * 0.46f, cy), Offset(cx + r * 0.98f, cy), strokeW, StrokeCap.Round)
            }

            NexusGlyph.THEME_CONTRAST -> {
                drawCircle(softFill, r * 0.84f, Offset(cx, cy))
                drawCircle(tint, r * 0.84f, Offset(cx, cy), style = stroke)
                drawArc(
                    color = tint,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(cx - r * 0.84f, cy - r * 0.84f),
                    size = Size(r * 1.68f, r * 1.68f)
                )
            }

            NexusGlyph.GLOBE_LANG -> {
                drawCircle(softFill, r * 0.86f, Offset(cx, cy))
                drawCircle(tint, r * 0.86f, Offset(cx, cy), style = stroke)
                drawLine(tint, Offset(cx - r * 0.84f, cy), Offset(cx + r * 0.84f, cy), strokeW * 0.85f, StrokeCap.Round)
                drawOval(
                    color = tint,
                    topLeft = Offset(cx - r * 0.42f, cy - r * 0.86f),
                    size = Size(r * 0.84f, r * 1.72f),
                    style = stroke
                )
            }
        }
    }
}

/**
 * Unified Specular Surface Card delegating to v5.0 optical shadow + top specular bevel physics.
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
        targetValue = if (isPressed && onClick != null) 0.985f else 1.0f,
        animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
        label = "cardSpringScale"
    )

    val bgBrush = if (accentBorderOverride != null) {
        Brush.verticalGradient(
            colors = listOf(
                if (colors.isDark) accentBorderOverride.copy(alpha = 0.09f) else Color.White,
                colors.surfaceElevated
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                if (colors.isDark) Color(0xFF212128) else Color.White,
                colors.surfaceElevated
            )
        )
    }

    val borderBrush = if (accentBorderOverride != null) {
        Brush.verticalGradient(
            listOf(
                accentBorderOverride.copy(alpha = 0.52f),
                colors.metallicBorder.copy(alpha = 0.55f)
            )
        )
    } else {
        colors.specularBorderBrush()
    }

    Column(
        modifier = modifier
            .scale(scale)
            .nexusOpticalElevation(
                shape = shape,
                elevation = if (colors.isDark) 10.dp else 6.dp,
                accentTint = accentBorderOverride
            )
            .clip(shape)
            .background(bgBrush)
            .nexusTopSpecularRim(cornerRadius)
            .border(BorderStroke(1.dp, borderBrush), shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick
                        )
                } else Modifier
            )
            .padding(18.dp),
        content = content
    )
}

/**
 * Tactile multi-layered action button with automatic WCAG luminance-calibrated ink contrast (`onAccent`)
 * and optional leading/trailing vector icon.
 */
@Composable
fun NexusActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.kineticAccent,
    outlined: Boolean = false,
    enabled: Boolean = true,
    leadingGlyph: NexusGlyph? = null,
    maxLines: Int = 2
) {
    val colors = NexusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1.0f,
        animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
        label = "btnSpring"
    )
    val shape = RoundedCornerShape(15.dp)
    val bgColor = when {
        !enabled -> colors.surfaceRecessed
        outlined -> accentColor.copy(alpha = if (colors.isDark) 0.13f else 0.09f)
        else -> accentColor
    }

    val textColor = when {
        !enabled -> colors.inkMuted
        outlined -> if (NexusColorMath.contrastRatio(accentColor, colors.surfaceElevated) >= 4.5) {
            accentColor
        } else {
            colors.inkPrimary
        }
        else -> NexusColorMath.optimalOnColor(accentColor)
    }

    Box(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .then(
                if (enabled && !outlined) {
                    Modifier.nexusOpticalElevation(shape = shape, elevation = 5.dp, accentTint = accentColor)
                } else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (!enabled) colors.metallicBorder
                else if (outlined) accentColor.copy(alpha = 0.62f)
                else accentColor.copy(alpha = 0.92f),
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingGlyph != null) {
                NexusVectorIcon(
                    glyph = leadingGlyph,
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = NexusTheme.typography.titleMedium,
                color = textColor,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Clean Top Navigation Bar for all Laboratories & Sub-Screens with 48dp accessible back target
 * and crisp RTL-mirrored geometric chevron.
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

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(1.dp, accentColor.copy(alpha = 0.50f), CircleShape)
                .clickable(role = Role.Button, onClick = onBack)
                .semantics {
                    contentDescription = BilingualText("بازگشت", "Navigate Back").resolve(lang)
                },
            contentAlignment = Alignment.Center
        ) {
            NexusVectorIcon(
                glyph = NexusGlyph.CHEVRON_BACK,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Accessible 1..10 Difficulty Selector Bar with 48dp +/- controls and full TalkBack announcements.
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
        clamped <= 3 -> BilingualText("پایه (گرم‌کردن)", "Foundational").resolve(lang)
        clamped <= 6 -> BilingualText("استاندارد کالیبره", "Calibrated").resolve(lang)
        clamped <= 8 -> BilingualText("پیشرفته", "Advanced").resolve(lang)
        else -> BilingualText("نخبه (آستانه بالا)", "Mastery").resolve(lang)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, accentColor.copy(alpha = 0.34f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText("سطح دشواری پروتکل", "Protocol Difficulty").resolve(lang),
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
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, accentColor.copy(alpha = 0.50f), CircleShape)
                    .clickable(
                        enabled = clamped > 1,
                        role = Role.Button,
                        onClick = { onLevelChange(clamped - 1) }
                    )
                    .semantics {
                        contentDescription = BilingualText("کاهش سطح دشواری", "Decrease difficulty").resolve(lang)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("−", style = NexusTheme.typography.titleLarge, color = if (clamped > 1) accentColor else colors.inkMuted)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (step in 1..10) {
                    val active = step <= clamped
                    val stepDesc = NexusFormat.levelBadge(step, lang)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = step == clamped,
                                role = Role.RadioButton,
                                onClick = { onLevelChange(step) }
                            )
                            .semantics { contentDescription = stepDesc },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (step == clamped) 28.dp else 20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) accentColor else colors.surfaceElevated)
                                .border(
                                    width = 1.dp,
                                    color = if (active) accentColor else colors.metallicBorder,
                                    shape = RoundedCornerShape(6.dp)
                                )
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.dp, accentColor.copy(alpha = 0.50f), CircleShape)
                    .clickable(
                        enabled = clamped < 10,
                        role = Role.Button,
                        onClick = { onLevelChange(clamped + 1) }
                    )
                    .semantics {
                        contentDescription = BilingualText("افزایش سطح دشواری", "Increase difficulty").resolve(lang)
                    },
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
                accentColor = colors.inkSecondary,
                leadingGlyph = NexusGlyph.CLOSE,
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
                    .size(136.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(2.5.dp, accentColor, CircleShape)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (count > 0) NexusFormat.int(count, lang) else BilingualText("شروع", "GO").resolve(lang),
                    style = NexusTheme.typography.displayHero,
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
            text = BilingualText("قرنطینه کرونومتریک فعال • آماده باشید", "Chronometric VSYNC Quarantine Ready").resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}

/**
 * Accessible Tactile Feedback Pill shown at the top of arenas after each answer.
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
        Spacer(modifier = Modifier.height(30.dp))
        return
    }

    val pillColor = if (lastWasCorrect == true) colors.verifiedMint else colors.errorCrimson
    val glyph = if (lastWasCorrect == true) NexusGlyph.CHECK else NexusGlyph.CLOSE
    val label = if (lastWasCorrect == true) {
        if (streakCount >= 2) {
            BilingualText("عالی • زنجیره ${NexusFormat.int(streakCount, lang)} پاسخ دقیق", "Locked • ${streakCount}x clean streak").resolve(lang)
        } else {
            BilingualText("پاسخ دقیق ثبت شد", "Accurate response").resolve(lang)
        }
    } else {
        BilingualText("خطا — تمرکز روی محرک بعدی", "Error — refocus on next stimulus").resolve(lang)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillColor.copy(alpha = 0.15f))
                .border(1.dp, pillColor.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NexusVectorIcon(glyph = glyph, tint = pillColor, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = NexusTheme.typography.captionLabel.copy(fontWeight = FontWeight.SemiBold),
                color = pillColor
            )
        }
    }
}

/**
 * Calibrated Psychometric Evidence Badge with WCAG-verified contrast in both themes.
 */
@Composable
fun EvidenceBadgeChip(
    tier: EvidenceTier,
    modifier: Modifier = Modifier
) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    val badgeColor = when (tier) {
        EvidenceTier.E1 -> colors.verifiedMint
        EvidenceTier.E2 -> colors.accentForLab(LaboratoryId.VISION)
        EvidenceTier.E3 -> colors.prestigeGold
        EvidenceTier.E4 -> colors.accentForLab(LaboratoryId.BRAIN)
    }
    val shortText = when (tier) {
        EvidenceTier.E1 -> BilingualText("سطح شواهد E1 • استاندارد طلایی", "Tier E1 • Gold Standard").resolve(lang)
        EvidenceTier.E2 -> BilingualText("سطح شواهد E2 • معتبر علمی", "Tier E2 • Validated").resolve(lang)
        EvidenceTier.E3 -> BilingualText("سطح شواهد E3 • کاربردی", "Tier E3 • Applied").resolve(lang)
        EvidenceTier.E4 -> BilingualText("سطح شواهد E4 • اکتشافی", "Tier E4 • Exploratory").resolve(lang)
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = badgeColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.48f))
    ) {
        Text(
            text = shortText,
            style = NexusTheme.typography.captionLabel,
            color = badgeColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Compact, Non-Intrusive Expandable Scientific Note Banner.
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
        cornerRadius = 18.dp,
        onClick = { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                NexusVectorIcon(
                    glyph = NexusGlyph.SHIELD_AIRGAP,
                    tint = colors.verifiedMint,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = BilingualText(
                        fa = "۱۰۰٪ آفلاین • شفافیت علمی و حاکمیت کامل داده",
                        en = "100% Air-Gapped • Scientific Honesty & Local Sovereignty"
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
            NexusVectorIcon(
                glyph = if (expanded) NexusGlyph.CLOSE else NexusGlyph.CHEVRON_FORWARD,
                tint = colors.prestigeGold,
                modifier = Modifier.size(16.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = BilingualText(
                    fa = "تمام داده‌ها منحصراً روی دستگاه شما ذخیره می‌شوند (صفر مجوز شبکه). تمرین‌ها مهارت تخصصی همان حوزه و انتقال نزدیک را تقویت می‌کنند و هرگز ادعای شبه‌علمی افزایش هوش عمومی (عامل g) ندارند.",
                    en = "All telemetry remains strictly on-device (zero network permissions). Protocols train domain-specific mastery and bounded near transfer without pseudoscientific g-factor inflation."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/**
 * Clean, Human-Friendly Adaptive Level Recommendation Card with scientific breakdown.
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
        AdaptationUserAction.ACCEPTED -> BilingualText("تأیید و ثبت شد", "Calibration Accepted").resolve(lang)
        AdaptationUserAction.OVERRIDDEN -> BilingualText("سطح پیشین حفظ شد", "Kept Previous Level").resolve(lang)
        AdaptationUserAction.INSPECTED -> BilingualText("جزئیات علمی بررسی شد", "Rationale Inspected").resolve(lang)
        AdaptationUserAction.PENDING -> null
    }

    NexusSpecularCard(
        modifier = modifier.fillMaxWidth(),
        accentBorderOverride = colors.prestigeGold
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText(
                    fa = "کالیبراسیون بیزی سطح بعدی (QUEST+)",
                    en = "Bayesian QUEST+ Next-Level Calibration"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = "${NexusFormat.int(decision.previousDifficulty, lang)} → ${NexusFormat.int(decision.effectiveDifficulty, lang)}",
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
                leadingGlyph = NexusGlyph.CHECK,
                modifier = Modifier.weight(1f),
                onClick = onAccept
            )
            NexusActionButton(
                text = BilingualText("حفظ قبلی", "Keep Old").resolve(lang),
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
            .nexusOpticalElevation(shape = shape, elevation = if (colors.isDark) 16.dp else 10.dp)
            .clip(shape)
            .background(colors.surfaceFrostedGlass)
            .border(BorderStroke(1.dp, colors.champagneMetallicBrush()), shape)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = selectedRoute.startsWith(item.route)
            val activeAccent = colors.prestigeGold
            val itemScale by animateFloatAsState(
                targetValue = if (selected) 1.03f else 1.0f,
                animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
                label = "navItemScale"
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .scale(itemScale)
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selected) activeAccent.copy(alpha = 0.16f) else Color.Transparent)
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelectRoute(item.route) }
                    )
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
                    style = NexusTheme.typography.captionLabel.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) activeAccent else colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Accessible 4-Axis Spider/Radar Chart across VISION, TYPE, READ, and BRAIN with axis legends.
 */
@Composable
fun NexusQuadDomainRadarChart(
    domainScoresNormalized: Map<LaboratoryId, Float?>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    // Every laboratory the app has, in enum order. This used to be a hand-written list of four, so
    // the fifth laboratory — added later — was computed by the view model and then silently dropped
    // by the chart. A balance view that cannot show one of its axes is not a balance view.
    val labs = LaboratoryId.entries
    val step = (2.0 * PI / labs.size).toFloat()
    val a11ySummary = remember(domainScoresNormalized, lang) {
        labs.joinToString(" • ") { lab ->
            val score = domainScoresNormalized[lab]
            // Absent is spoken as absent: a laboratory nobody has trained is not "0%".
            if (score == null) {
                BilingualText("${lab.title.resolve(lang)}: بدون داده", "${lab.title.resolve(lang)}: no data")
                    .resolve(lang)
            } else {
                val pct = (score * 100f).roundToInt().coerceIn(0, 100)
                "${lab.title.resolve(lang)}: ${NexusFormat.percentInt(pct, lang)}"
            }
        }
    }

    Column(
        modifier = modifier.semantics { contentDescription = a11ySummary },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = minOf(size.width, size.height) * 0.42f

            for (ring in 1..4) {
                val r = maxR * (ring / 4f)
                drawCircle(
                    color = colors.inkMuted.copy(alpha = if (ring == 4) 0.28f else 0.14f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            val dataPath = Path()
            labs.forEachIndexed { idx, lab ->
                val angle = (-PI / 2.0 + idx * step).toFloat()
                val endX = cx + maxR * cos(angle)
                val endY = cy + maxR * sin(angle)
                drawLine(
                    color = colors.inkMuted.copy(alpha = 0.24f),
                    start = Offset(cx, cy),
                    end = Offset(endX, endY),
                    strokeWidth = 1.dp.toPx()
                )

                // No session, no point: the polygon is drawn from the measured domains only, and a
                // hollow marker on the axis says "not measured yet" rather than "measured low".
                val score = domainScoresNormalized[lab]
                val normVal = (score ?: 0f).coerceIn(0f, 1f)
                val vx = cx + maxR * normVal * cos(angle)
                val vy = cy + maxR * normVal * sin(angle)
                // The polygon is closed over every laboratory. An unmeasured domain pulls its vertex
                // to the centre, which reads truthfully as "nothing here yet", and carries a hollow
                // marker instead of a filled one. Connecting across the gap instead would draw a
                // value where none exists.
                if (idx == 0) dataPath.moveTo(vx, vy) else dataPath.lineTo(vx, vy)
                if (score == null) {
                    drawCircle(
                        color = colors.inkMuted.copy(alpha = 0.55f),
                        radius = 5.dp.toPx(),
                        center = Offset(vx, vy),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
            }
            dataPath.close()

            drawPath(
                path = dataPath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.prestigeGold.copy(alpha = 0.30f),
                        colors.luminousHighlight.copy(alpha = 0.14f)
                    ),
                    center = Offset(cx, cy),
                    radius = maxR
                )
            )
            drawPath(
                path = dataPath,
                color = colors.prestigeGold,
                style = Stroke(width = 2.4.dp.toPx(), join = StrokeJoin.Round)
            )

            labs.forEachIndexed { idx, lab ->
                val angle = (-PI / 2.0 + idx * step).toFloat()
                val score = domainScoresNormalized[lab] ?: return@forEachIndexed
                val normVal = score.coerceIn(0f, 1f)
                val vx = cx + maxR * normVal * cos(angle)
                val vy = cy + maxR * normVal * sin(angle)
                drawCircle(color = colors.surfaceElevated, radius = 6.5.dp.toPx(), center = Offset(vx, vy))
                drawCircle(color = colors.accentForLab(lab), radius = 4.8.dp.toPx(), center = Offset(vx, vy))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            labs.forEach { lab ->
                val accent = colors.accentForLab(lab)
                val score = domainScoresNormalized[lab]
                val label = if (score == null) {
                    BilingualText("${lab.shortCode(lang)} —", "${lab.shortCode(lang)} —").resolve(lang)
                } else {
                    val pct = (score * 100f).roundToInt().coerceIn(0, 100)
                    "${lab.shortCode(lang)} ${NexusFormat.percentInt(pct, lang)}"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Canvas(modifier = Modifier.size(7.dp)) {
                        drawCircle(color = accent)
                    }
                    Text(
                        text = label,
                        style = NexusTheme.typography.captionLabel,
                        color = if (score == null) colors.inkMuted else colors.inkSecondary
                    )
                }
            }
        }
    }
}

private fun LaboratoryId.shortCode(lang: AppLanguage): String = when (this) {
    LaboratoryId.VISION -> if (lang == AppLanguage.FA) "بینایی" else "Vision"
    LaboratoryId.TYPE -> if (lang == AppLanguage.FA) "تایپ" else "Type"
    LaboratoryId.READ -> if (lang == AppLanguage.FA) "مطالعه" else "Read"
    LaboratoryId.BRAIN -> if (lang == AppLanguage.FA) "شناخت" else "Brain"
    LaboratoryId.MEMORY -> if (lang == AppLanguage.FA) "حافظه" else "Memory"
}

/**
 * Longitudinal Trend Line Chart with screen-reader summary.
 */
@Composable
fun NexusLongitudinalTrendChart(
    series: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val desc = if (series.isEmpty()) {
        BilingualText("بدون داده روند", "No trend series").resolve(lang)
    } else {
        BilingualText(
            "نمودار روند با ${NexusFormat.int(series.size, lang)} نقطه",
            "Trend chart with ${series.size} sessions"
        ).resolve(lang)
    }

    Canvas(modifier = modifier.semantics { contentDescription = desc }) {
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
 * Accessible Reaction-Time Distribution Histogram.
 */
@Composable
fun NexusRtHistogramChart(
    reactionTimesMs: List<Double>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val desc = remember(reactionTimesMs, lang) {
        if (reactionTimesMs.isEmpty()) {
            BilingualText("هیستوگرام زمان واکنش خالی است", "Reaction time histogram empty").resolve(lang)
        } else {
            val minRt = reactionTimesMs.minOrNull() ?: 0.0
            val maxRt = reactionTimesMs.maxOrNull() ?: 0.0
            BilingualText(
                "توزیع زمان واکنش از ${NexusFormat.ms(minRt, lang)} تا ${NexusFormat.ms(maxRt, lang)}",
                "Reaction time distribution from ${NexusFormat.ms(minRt, lang)} to ${NexusFormat.ms(maxRt, lang)}"
            ).resolve(lang)
        }
    }

    Canvas(modifier = modifier.semantics { contentDescription = desc }) {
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
 * Calibrated Per-Key Motor Latency & Error Heatmap Strip for Lab 2 (TYPE).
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
                fa = "گلوگاه‌های کلیدزنی و تأخیر انگشتان",
                en = "Keystroke Latency & Bottleneck Heatmap"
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
                val tileColor = when {
                    heat >= 0.68f -> colors.errorCrimson
                    heat >= 0.40f -> colors.prestigeGold
                    else -> colors.verifiedMint
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tileColor.copy(alpha = 0.14f))
                        .border(1.dp, tileColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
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
                        style = NexusTheme.typography.metricTabularSmall,
                        color = tileColor
                    )
                }
            }
        }
    }
}

/**
 * Live Arena HUD Header with animated progress bar & 48dp accessible exit control.
 */
@Composable
fun ArenaPrecisionHeader(
    labTitle: String,
    exerciseName: String,
    progressLabel: String,
    accentColor: Color,
    onAbort: () -> Unit,
    progressFraction: Float? = null,
    /**
     * Whether the run on screen is scored.
     *
     * Null means "this caller did not say", and then nothing is printed — an unlabelled run is
     * better than a run mislabelled as scored. When the caller does say, the chip says it in words,
     * because a person is entitled to know whether what they are doing will count before they do it.
     */
    isScored: Boolean? = null
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val animProgress by animateFloatAsState(
        targetValue = (progressFraction ?: 0f).coerceIn(0f, 1f),
        animationSpec = NexusSprings.criticallyDampedSpring(NexusTheme.isReducedMotion),
        label = "arenaHudProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceElevated)
            .border(1.dp, accentColor.copy(alpha = 0.38f), RoundedCornerShape(18.dp))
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
                    .background(accentColor.copy(alpha = 0.15f))
                    .border(1.dp, accentColor.copy(alpha = 0.42f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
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
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.errorCrimson.copy(alpha = 0.45f), CircleShape)
                    .clickable(role = Role.Button, onClick = onAbort)
                    .semantics {
                        contentDescription = BilingualText("توقف و خروج از تمرین", "Exit active exercise").resolve(lang)
                    },
                contentAlignment = Alignment.Center
            ) {
                NexusVectorIcon(
                    glyph = NexusGlyph.CLOSE,
                    tint = colors.errorCrimson,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isScored != null) {
            val chipAccent = if (isScored) colors.verifiedMint else colors.prestigeGold
            Text(
                text = if (isScored) {
                    BilingualText(
                        "جلسهٔ سنجیده — در سوابق، آهنگ هفته و امتیاز شمرده می‌شود",
                        "Scored run — counts in your record, the week's pace and XP"
                    ).resolve(lang)
                } else {
                    BilingualText(
                        "تمرین آزاد — سنجیده نمی‌شود و صفر امتیاز دارد",
                        "Practice — not scored, and pays zero XP"
                    ).resolve(lang)
                },
                style = NexusTheme.typography.technicalMetadata,
                color = chipAccent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(chipAccent.copy(alpha = 0.18f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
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
