package com.hadaf.core.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.hadaf.core.designsystem.theme.NexusColorMath
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusSprings
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val NEXUS_ATMOSPHERIC_AGSL = """
    uniform float2 resolution;
    uniform float4 baseColor;
    uniform float4 glowColor;
    uniform float grainStrength;

    float hash21(float2 p) {
        p = fract(p * float2(123.34, 456.21));
        p += dot(p, p + 45.32);
        return fract(p.x * p.y);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float2 focal = float2(0.5, 0.06);
        float dist = distance(uv, focal);
        float radial = smoothstep(0.88, 0.0, dist);
        float grain = (hash21(fragCoord * 0.72) - 0.5) * grainStrength;
        float3 col = mix(baseColor.rgb, glowColor.rgb, radial * glowColor.a) + grain;
        return half4(clamp(col, 0.0, 1.0), 1.0);
    }
"""

/**
 * LAYER 01 — ENVIRONMENTAL BACKDROP
 * Renders calibrated focal radial depth and subtle optical calibration micro-dots (zero noisy ruled lines).
 * Automatically suspends shaders and backdrop embellishments during active chronometric VSYNC trials.
 */
@Composable
fun EnvironmentalBackdrop(
    accentColor: Color = NexusTheme.colors.prestigeGold,
    isChronometricQuarantined: Boolean = false,
    scrollParallaxPx: Float = 0f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = NexusTheme.colors
    val tier = NexusTheme.renderingTier
    val pureMode = isChronometricQuarantined || tier == RenderingTier.CHRONOMETRIC_PURE

    val agslShader = remember(Build.VERSION.SDK_INT, pureMode) {
        if (!pureMode && tier == RenderingTier.ULTRA && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(NEXUS_ATMOSPHERIC_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .drawBehind {
                if (pureMode) return@drawBehind

                if (agslShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    agslShader.setFloatUniform("resolution", size.width, size.height)
                    agslShader.setFloatUniform(
                        "baseColor",
                        colors.canvasPrimary.red,
                        colors.canvasPrimary.green,
                        colors.canvasPrimary.blue,
                        1f
                    )
                    val glowAlpha = if (colors.isDark) 0.12f else 0.07f
                    agslShader.setFloatUniform(
                        "glowColor",
                        accentColor.red,
                        accentColor.green,
                        accentColor.blue,
                        glowAlpha
                    )
                    agslShader.setFloatUniform("grainStrength", if (colors.isDark) 0.014f else 0.008f)
                    drawRect(brush = ShaderBrush(agslShader))
                } else {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (colors.isDark) 0.11f else 0.06f),
                                colors.canvasPrimary
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.06f - scrollParallaxPx * 0.06f),
                            radius = size.maxDimension * 0.68f
                        )
                    )
                }

                // Delicate optical instrument dot matrix (non-intrusive micro-texture)
                val dotAlpha = if (colors.isDark) 0.045f else 0.055f
                val step = 36.dp.toPx()
                val dotR = 0.85.dp.toPx()
                var y = (-(scrollParallaxPx * 0.08f) % step)
                if (y < 0f) y += step
                while (y < size.height) {
                    var x = step * 0.5f
                    while (x < size.width) {
                        drawCircle(
                            color = colors.inkMuted.copy(alpha = dotAlpha),
                            radius = dotR,
                            center = Offset(x, y)
                        )
                        x += step
                    }
                    y += step
                }
            }
    ) {
        content()
    }
}

/**
 * HADAF Original Geometric Brand Emblem — Concentric Focal Reticle & Sculpted 4-Point Star Prism.
 */
@Composable
fun HadafBrandSymbol(
    size: Dp = 44.dp,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Canvas(modifier = modifier.size(size).clearAndSetSemantics {}) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension / 2f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
        drawCircle(
            color = colors.surfaceElevated,
            radius = r * 0.84f,
            center = c
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.62f),
            radius = r * 0.84f,
            center = c,
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.25f),
            radius = r * 0.58f,
            center = c,
            style = Stroke(width = 1.dp.toPx())
        )
        val tickInner = r * 0.64f
        val tickOuter = r * 0.82f
        for (i in 0 until 4) {
            val angle = (i * 90.0) * PI / 180.0
            val p1 = Offset(c.x + (tickInner * cos(angle)).toFloat(), c.y + (tickInner * sin(angle)).toFloat())
            val p2 = Offset(c.x + (tickOuter * cos(angle)).toFloat(), c.y + (tickOuter * sin(angle)).toFloat())
            drawLine(accentColor, p1, p2, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        }
        val d = r * 0.34f
        val star = Path().apply {
            moveTo(c.x, c.y - d)
            quadraticTo(c.x + d * 0.22f, c.y - d * 0.22f, c.x + d, c.y)
            quadraticTo(c.x + d * 0.22f, c.y + d * 0.22f, c.x, c.y + d)
            quadraticTo(c.x - d * 0.22f, c.y + d * 0.22f, c.x - d, c.y)
            quadraticTo(c.x - d * 0.22f, c.y - d * 0.22f, c.x, c.y - d)
            close()
        }
        drawPath(star, color = accentColor)
    }
}

/**
 * LAYER 02 — SPATIAL PANEL (Multi-Plane Optical Shadow + Specular Top Bevel)
 */
@Composable
fun SpatialPanel(
    modifier: Modifier = Modifier,
    elevated: Boolean = true,
    cornerRadius: Dp = 20.dp,
    accentRim: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (elevated) {
        Brush.verticalGradient(
            colors = listOf(
                if (colors.isDark) Color(0xFF212128) else Color.White,
                colors.surfaceElevated
            )
        )
    } else {
        Brush.verticalGradient(listOf(colors.surfaceMatte, colors.surfaceMatte))
    }

    val rimBrush = if (accentRim != null) {
        Brush.verticalGradient(
            colors = listOf(accentRim.copy(alpha = 0.56f), colors.metallicBorder.copy(alpha = 0.55f))
        )
    } else {
        colors.specularBorderBrush()
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.985f else 1f,
        animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
        label = "spatialPanelScale"
    )

    Column(
        modifier = modifier
            .scale(scale)
            .nexusOpticalElevation(
                shape = shape,
                elevation = if (elevated) (if (colors.isDark) 10.dp else 6.dp) else 0.dp,
                accentTint = accentRim
            )
            .clip(shape)
            .background(bgBrush)
            .then(if (elevated) Modifier.nexusTopSpecularRim(cornerRadius) else Modifier)
            .border(width = 1.dp, brush = rimBrush, shape = shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(
                            interactionSource = interaction,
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
 * LAYER 02 — ADAPTIVE GLASS SURFACE (Controlled Frosted Glass for Floating Headers/Overlays)
 */
@Composable
fun AdaptiveGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    accentTint: Color = NexusTheme.colors.prestigeGold,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .nexusOpticalElevation(
                shape = shape,
                elevation = if (colors.isDark) 14.dp else 7.dp,
                accentTint = accentTint
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.surfaceFrostedGlass,
                        colors.surfaceElevated.copy(alpha = 0.96f)
                    )
                )
            )
            .nexusTopSpecularRim(cornerRadius)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentTint.copy(alpha = 0.45f),
                        colors.metallicBorder
                    )
                ),
                shape = shape
            )
            .padding(16.dp),
        content = content
    )
}

/**
 * LAYER 05 — DYNAMIC LIGHTING SURFACE (State-Driven Edge & Focal Specular Illumination)
 */
@Composable
fun DynamicLightingSurface(
    isIlluminated: Boolean,
    lightColor: Color = NexusTheme.colors.prestigeGold,
    cornerRadius: Dp = 18.dp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NexusTheme.colors
    val glowAlpha by animateFloatAsState(
        targetValue = if (isIlluminated) 1f else 0f,
        animationSpec = NexusSprings.cinematicTween(240, NexusTheme.isReducedMotion),
        label = "dynamicSurfaceLight"
    )
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .nexusOpticalElevation(
                shape = shape,
                elevation = if (isIlluminated) 6.dp else 2.dp,
                accentTint = if (isIlluminated) lightColor else null
            )
            .clip(shape)
            .background(
                if (glowAlpha > 0.01f) {
                    Brush.verticalGradient(
                        colors = listOf(
                            lightColor.copy(alpha = 0.14f * glowAlpha),
                            colors.surfaceElevated
                        )
                    )
                } else {
                    Brush.verticalGradient(listOf(colors.surfaceMatte, colors.surfaceMatte))
                }
            )
            .border(
                width = if (isIlluminated) 1.4.dp else 1.dp,
                color = if (isIlluminated) lightColor.copy(alpha = 0.72f) else colors.metallicBorder,
                shape = shape
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .padding(14.dp),
        content = content
    )
}

/**
 * LAYER 04 — PRECISION BUTTON
 * Uses exact sRGB luminance contrast (`NexusColorMath.optimalOnColor`) so filled buttons NEVER render
 * low-contrast white text over bright pastel/metallic accents.
 */
@Composable
fun PrecisionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    outlined: Boolean = false,
    enabled: Boolean = true,
    badgeText: String? = null,
    leadingGlyph: NexusGlyph? = null,
    maxLines: Int = 2
) {
    val colors = NexusTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
        label = "precisionBtnScale"
    )
    val shape = RoundedCornerShape(14.dp)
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
                    Modifier.nexusOpticalElevation(shape = shape, elevation = 4.dp, accentTint = accentColor)
                } else Modifier
            )
            .clip(shape)
            .background(
                when {
                    !enabled -> colors.surfaceRecessed
                    outlined -> accentColor.copy(alpha = if (colors.isDark) 0.12f else 0.08f)
                    else -> accentColor
                }
            )
            .border(
                width = 1.dp,
                color = if (enabled) accentColor.copy(alpha = if (outlined) 0.65f else 0.92f) else colors.metallicBorder,
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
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
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(textColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = NexusTheme.typography.metricTabularSmall,
                        color = textColor
                    )
                }
            }
        }
    }
}

enum class QuestionOptionVisualState {
    IDLE,
    SELECTED_CORRECT,
    SELECTED_WRONG,
    REVEALED_CORRECT,
    DIMMED
}

/**
 * PSYCHOMETRIC QUESTION OPTION CARD
 * Dedicated multi-line assessment/comprehension answer card with lettered squircle badge (`الف/ب/ج/د` or `A/B/C/D`),
 * full multi-line readability (never truncated to 1 line!), and accessible radio semantics.
 */
@Composable
fun PsychometricQuestionOptionCard(
    optionIndex: Int,
    optionText: String,
    accentColor: Color,
    visualState: QuestionOptionVisualState = QuestionOptionVisualState.IDLE,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val letter = NexusFormat.optionLetter(optionIndex, lang)
    val shape = RoundedCornerShape(16.dp)

    val containerBg = when (visualState) {
        QuestionOptionVisualState.IDLE -> colors.surfaceMatte
        QuestionOptionVisualState.SELECTED_CORRECT, QuestionOptionVisualState.REVEALED_CORRECT ->
            colors.verifiedMint.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
        QuestionOptionVisualState.SELECTED_WRONG ->
            colors.errorCrimson.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
        QuestionOptionVisualState.DIMMED -> colors.surfaceRecessed.copy(alpha = 0.65f)
    }

    val borderCol = when (visualState) {
        QuestionOptionVisualState.IDLE -> accentColor.copy(alpha = 0.42f)
        QuestionOptionVisualState.SELECTED_CORRECT, QuestionOptionVisualState.REVEALED_CORRECT -> colors.verifiedMint
        QuestionOptionVisualState.SELECTED_WRONG -> colors.errorCrimson
        QuestionOptionVisualState.DIMMED -> colors.metallicBorder.copy(alpha = 0.5f)
    }

    val badgeBg = when (visualState) {
        QuestionOptionVisualState.IDLE -> accentColor.copy(alpha = 0.16f)
        QuestionOptionVisualState.SELECTED_CORRECT, QuestionOptionVisualState.REVEALED_CORRECT -> colors.verifiedMint
        QuestionOptionVisualState.SELECTED_WRONG -> colors.errorCrimson
        QuestionOptionVisualState.DIMMED -> colors.surfaceElevated
    }

    val badgeFg = when (visualState) {
        QuestionOptionVisualState.IDLE -> accentColor
        QuestionOptionVisualState.SELECTED_CORRECT, QuestionOptionVisualState.REVEALED_CORRECT ->
            NexusColorMath.optimalOnColor(colors.verifiedMint)
        QuestionOptionVisualState.SELECTED_WRONG ->
            NexusColorMath.optimalOnColor(colors.errorCrimson)
        QuestionOptionVisualState.DIMMED -> colors.inkMuted
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(containerBg)
            .border(
                width = if (visualState == QuestionOptionVisualState.IDLE || visualState == QuestionOptionVisualState.DIMMED) 1.dp else 1.5.dp,
                color = borderCol,
                shape = shape
            )
            .selectable(
                selected = visualState == QuestionOptionVisualState.SELECTED_CORRECT || visualState == QuestionOptionVisualState.SELECTED_WRONG,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(badgeBg)
                .border(1.dp, borderCol.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            when (visualState) {
                QuestionOptionVisualState.SELECTED_CORRECT, QuestionOptionVisualState.REVEALED_CORRECT ->
                    NexusVectorIcon(NexusGlyph.CHECK, tint = badgeFg, modifier = Modifier.size(16.dp))
                QuestionOptionVisualState.SELECTED_WRONG ->
                    NexusVectorIcon(NexusGlyph.CLOSE, tint = badgeFg, modifier = Modifier.size(16.dp))
                else ->
                    Text(
                        text = letter,
                        style = NexusTheme.typography.captionLabel.copy(fontWeight = FontWeight.Bold),
                        color = badgeFg
                    )
            }
        }

        Text(
            text = optionText,
            style = NexusTheme.typography.bodyPrimary,
            color = if (visualState == QuestionOptionVisualState.DIMMED) colors.inkMuted else colors.inkPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * MOTION PROGRESS INDICATOR — Calibrated Linear Bar with Specular Leading Edge
 */
@Composable
fun MotionProgressIndicator(
    progress: Float,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    height: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = NexusSprings.criticallyDampedSpring(NexusTheme.isReducedMotion),
        label = "motionProgress"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .clearAndSetSemantics {}
    ) {
        val r = size.height / 2f
        drawRoundRect(
            color = colors.surfaceRecessed,
            cornerRadius = CornerRadius(r, r)
        )
        if (animated > 0.005f) {
            val fillW = (size.width * animated).coerceAtLeast(size.height)
            val startX = if (isRtl) size.width - fillW else 0f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = if (isRtl) {
                        listOf(accentColor, accentColor.copy(alpha = 0.72f))
                    } else {
                        listOf(accentColor.copy(alpha = 0.72f), accentColor)
                    }
                ),
                topLeft = Offset(startX, 0f),
                size = Size(fillW, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }
    }
}

/**
 * SCIENTIFIC METRIC DISPLAY — Tabular Psychometric Value + Calibrated Unit + Optional Trend Badge
 */
@Composable
fun ScientificMetricDisplay(
    label: String,
    value: String,
    unit: String? = null,
    deltaLabel: String? = null,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceRecessed.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .border(1.dp, colors.metallicBorder.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!deltaLabel.isNullOrBlank()) {
                Text(
                    text = deltaLabel,
                    style = NexusTheme.typography.metricTabularSmall,
                    color = accentColor
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = value,
                style = NexusTheme.typography.metricTabularLarge,
                color = colors.inkPrimary
            )
            if (!unit.isNullOrBlank()) {
                Text(
                    text = unit,
                    style = NexusTheme.typography.captionLabel,
                    color = accentColor,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

/**
 * ANIMATED STATUS INDICATOR — Live Readiness / Air-Gap / Calibration Pulse Dot + Label
 */
@Composable
fun AnimatedStatusIndicator(
    label: String,
    statusColor: Color = NexusTheme.colors.verifiedMint,
    pulsing: Boolean = true,
    modifier: Modifier = Modifier
) {
    val reduced = NexusTheme.isReducedMotion || !pulsing
    val pulseAlpha = if (reduced) {
        1f
    } else {
        val tr = rememberInfiniteTransition(label = "statusPulse")
        val a by tr.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1300, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        a
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(statusColor.copy(alpha = 0.13f))
            .border(1.dp, statusColor.copy(alpha = 0.48f), CircleShape)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(8.dp).clearAndSetSemantics {}) {
            drawCircle(color = statusColor.copy(alpha = pulseAlpha))
        }
        Text(
            text = label,
            style = NexusTheme.typography.captionLabel,
            color = statusColor
        )
    }
}

/**
 * LABORATORY HEADER — Distinct Studio Personality Header with Custom Layered Emblem & 48dp Back Chevron
 */
@Composable
fun LaboratoryHeader(
    laboratoryId: LaboratoryId?,
    title: String,
    subtitle: String,
    accentColor: Color,
    protocolSummaryBadge: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    AdaptiveGlassSurface(
        accentTint = accentColor,
        cornerRadius = 22.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (onBack != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceRecessed)
                        .border(1.dp, accentColor.copy(alpha = 0.50f), CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = onBack
                        )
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
            }

            if (laboratoryId != null) {
                val glyph = when (laboratoryId) {
                    LaboratoryId.VISION -> NexusGlyph.VISION
                    LaboratoryId.TYPE -> NexusGlyph.TYPE
                    LaboratoryId.READ -> NexusGlyph.READ
                    LaboratoryId.BRAIN -> NexusGlyph.BRAIN
                    LaboratoryId.MEMORY -> NexusGlyph.MEMORY
                }
                NexusShadowedIconMedallion(
                    glyph = glyph,
                    accentColor = accentColor,
                    boxSize = 48.dp,
                    iconSize = 23.dp,
                    cornerRadius = 15.dp
                )
            } else {
                HadafBrandSymbol(size = 46.dp, accentColor = accentColor)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!protocolSummaryBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.15f))
                        .border(1.dp, accentColor.copy(alpha = 0.48f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = protocolSummaryBadge,
                        style = NexusTheme.typography.metricTabularSmall,
                        color = accentColor
                    )
                }
            }
        }
    }
}

/**
 * CUSTOM SLIDER — Precision Instrument Track & Thumb with RTL-Aware Geometry, 48dp Target & Full TalkBack Support
 */
@Composable
fun CustomSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    formattedValue: String,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    fun resolveFromLogicalFraction(logicalFrac: Float): Float {
        val f = logicalFrac.coerceIn(0f, 1f)
        val snapped = if (steps > 0) {
            val intervals = steps + 1
            (f * intervals).roundToInt().toFloat() / intervals.toFloat()
        } else {
            f
        }
        return valueRange.start + snapped * span
    }

    fun screenXToLogicalFraction(xPx: Float, widthPx: Int): Float {
        val raw = (xPx / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        return if (isRtl) (1f - raw) else raw
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
            Text(
                text = formattedValue,
                style = NexusTheme.typography.metricTabularSmall,
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .progressSemantics(value = value, valueRange = valueRange, steps = steps)
                .semantics {
                    contentDescription = label
                    stateDescription = formattedValue
                    setProgress { targetValue ->
                        val frac = ((targetValue - valueRange.start) / span).coerceIn(0f, 1f)
                        onValueChange(resolveFromLogicalFraction(frac))
                        true
                    }
                }
                .pointerInput(valueRange, steps, isRtl) {
                    detectTapGestures { offset ->
                        onValueChange(resolveFromLogicalFraction(screenXToLogicalFraction(offset.x, size.width)))
                    }
                }
                .pointerInput(valueRange, steps, isRtl) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onValueChange(resolveFromLogicalFraction(screenXToLogicalFraction(change.position.x, size.width)))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics {}) {
                val trackH = 8.dp.toPx()
                val cy = size.height / 2f
                val thumbR = 11.dp.toPx()
                val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
                val thumbX = if (isRtl) {
                    size.width - thumbR - usableW * fraction
                } else {
                    thumbR + usableW * fraction
                }

                drawRoundRect(
                    color = colors.surfaceRecessed,
                    topLeft = Offset(thumbR, cy - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                )

                val fillWidth = (usableW * fraction).coerceAtLeast(trackH)
                val fillLeft = if (isRtl) (size.width - thumbR - fillWidth) else thumbR
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.70f), accentColor)
                    ),
                    topLeft = Offset(fillLeft, cy - trackH / 2f),
                    size = Size(fillWidth, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                )

                if (steps > 0) {
                    val intervals = steps + 1
                    for (i in 0..intervals) {
                        val stepFrac = i.toFloat() / intervals
                        val tx = if (isRtl) size.width - thumbR - usableW * stepFrac else thumbR + usableW * stepFrac
                        val covered = stepFrac <= fraction
                        drawCircle(
                            color = if (covered) colors.canvasPrimary.copy(alpha = 0.65f) else colors.inkMuted.copy(alpha = 0.40f),
                            radius = 2.dp.toPx(),
                            center = Offset(tx, cy)
                        )
                    }
                }

                drawCircle(
                    color = accentColor.copy(alpha = 0.24f),
                    radius = thumbR * 1.38f,
                    center = Offset(thumbX, cy)
                )
                drawCircle(
                    color = accentColor,
                    radius = thumbR,
                    center = Offset(thumbX, cy)
                )
                drawCircle(
                    color = NexusColorMath.optimalOnColor(accentColor),
                    radius = thumbR * 0.36f,
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}

/**
 * CONTEXTUAL CONTROL PANEL — Accessible Segmented Filter / Quick Configuration Deck
 */
@Composable
fun <T> ContextualControlPanel(
    title: String? = null,
    options: List<Pair<T, String>>,
    selected: T,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val activeFg = NexusColorMath.optimalOnColor(accentColor)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!title.isNullOrBlank()) {
            Text(text = title, style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .border(1.dp, colors.metallicBorder, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (item, label) ->
                val active = item == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) accentColor else Color.Transparent)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            onClick = { onSelect(item) }
                        )
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = NexusTheme.typography.captionLabel.copy(
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (active) activeFg else colors.inkSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * EXERCISE TIMER — Tabular Chronometric Progress & Trial Counter Header with 48dp Exit Control
 */
@Composable
fun ExerciseTimer(
    trialIndexOneBased: Int,
    totalTrials: Int,
    elapsedLabel: String? = null,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    onAbort: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val progress = trialIndexOneBased.toFloat() / totalTrials.coerceAtLeast(1).toFloat()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceMatte)
            .border(1.dp, colors.metallicBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText(
                    "گام ${NexusFormat.int(trialIndexOneBased, lang)} از ${NexusFormat.int(totalTrials, lang)}",
                    "Trial $trialIndexOneBased / $totalTrials"
                ).resolve(lang),
                style = NexusTheme.typography.metricTabularSmall,
                color = accentColor
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!elapsedLabel.isNullOrBlank()) {
                    Text(
                        text = elapsedLabel,
                        style = NexusTheme.typography.metricTabularSmall,
                        color = colors.inkSecondary
                    )
                }
                if (onAbort != null) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .background(colors.errorCrimson.copy(alpha = 0.12f))
                            .border(1.dp, colors.errorCrimson.copy(alpha = 0.45f), CircleShape)
                            .clickable(role = Role.Button, onClick = onAbort)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        NexusVectorIcon(
                            glyph = NexusGlyph.CLOSE,
                            tint = colors.errorCrimson,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = BilingualText("خروج", "Exit").resolve(lang),
                            style = NexusTheme.typography.captionLabel.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.errorCrimson
                        )
                    }
                }
            }
        }
        MotionProgressIndicator(progress = progress, accentColor = accentColor, height = 6.dp)
    }
}

/**
 * ADAPTIVE BOTTOM SHEET — Luxury Protocol Inspector & Briefing Sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NexusTheme.colors
    if (visible) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = colors.surfaceElevated,
            contentColor = colors.inkPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(44.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.55f))
                )
                content()
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * CUSTOM DIALOG — Destructive / Cryptographic Confirmation Modal
 */
@Composable
fun CustomDialog(
    visible: Boolean,
    title: String,
    body: String,
    confirmText: String,
    cancelText: String,
    accentColor: Color = NexusTheme.colors.errorCrimson,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val colors = NexusTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        SpatialPanel(
            elevated = true,
            cornerRadius = 24.dp,
            accentRim = accentColor
        ) {
            Text(text = title, style = NexusTheme.typography.titleLarge, color = accentColor)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = body, style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrecisionButton(
                    text = cancelText,
                    outlined = true,
                    accentColor = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss
                )
                PrecisionButton(
                    text = confirmText,
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                    onClick = onConfirm
                )
            }
        }
    }
}

/**
 * LOADING SEQUENCE — HADAF Calibrated Startup & Database Readiness Reveal
 */
@Composable
fun LoadingSequence(
    statusText: String,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvasPrimary),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            HadafBrandSymbol(size = 84.dp, accentColor = colors.prestigeGold)
            Text(
                text = "HADAF • NEXUS CORE v5.0",
                style = NexusTheme.typography.technicalMetadata,
                color = colors.prestigeGold
            )
            Text(
                text = statusText,
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * EMPTY STATE ILLUSTRATION — Custom Vector Scientific Artwork for Honest Zero-Session States
 */
@Composable
fun EmptyStateIllustration(
    title: String,
    description: String,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    SpatialPanel(
        elevated = false,
        cornerRadius = 20.dp,
        accentRim = accentColor.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(72.dp).clearAndSetSemantics {}) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.44f
                drawCircle(
                    color = accentColor.copy(alpha = 0.12f),
                    radius = r,
                    center = c
                )
                drawCircle(
                    color = accentColor.copy(alpha = 0.48f),
                    radius = r,
                    center = c,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                val wave = Path()
                val startX = c.x - r * 0.65f
                val endX = c.x + r * 0.65f
                val steps = 28
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = startX + (endX - startX) * t
                    val y = c.y - (sin(t * PI * 2.0) * r * 0.26).toFloat()
                    if (i == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                }
                drawPath(
                    path = wave,
                    color = accentColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Text(
                text = title,
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = description,
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                PrecisionButton(
                    text = actionLabel,
                    accentColor = accentColor,
                    outlined = true,
                    onClick = onAction
                )
            }
        }
    }
}

/**
 * ANIMATED ACHIEVEMENT — QUEST Milestone Medallion with Sculpted Octagonal Crest & Progress Bar
 */
@Composable
fun AnimatedAchievement(
    title: String,
    description: String,
    currentValue: Double,
    targetThreshold: Double,
    unlocked: Boolean,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val progress = (currentValue / targetThreshold.coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)

    DynamicLightingSurface(
        isIlluminated = unlocked,
        lightColor = accentColor,
        cornerRadius = 20.dp,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(54.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics {}) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension * 0.45f
                    val poly = Path()
                    for (i in 0 until 8) {
                        val a = (i * 45.0 - 90.0) * PI / 180.0
                        val px = c.x + (r * cos(a)).toFloat()
                        val py = c.y + (r * sin(a)).toFloat()
                        if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
                    }
                    poly.close()
                    drawPath(
                        path = poly,
                        color = if (unlocked) accentColor.copy(alpha = 0.20f) else colors.surfaceRecessed
                    )
                    drawPath(
                        path = poly,
                        color = if (unlocked) accentColor else colors.inkMuted.copy(alpha = 0.45f),
                        style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
                    )
                }
                NexusVectorIcon(
                    glyph = if (unlocked) NexusGlyph.CHECK else NexusGlyph.SYMBOL_SPARK,
                    tint = if (unlocked) accentColor else colors.inkMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = NexusTheme.typography.titleMedium,
                        color = if (unlocked) accentColor else colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (unlocked) {
                            BilingualText("تسلط کامل", "MASTERED").resolve(lang)
                        } else {
                            "${NexusFormat.int(currentValue.toInt(), lang)} / ${NexusFormat.int(targetThreshold.toInt(), lang)}"
                        },
                        style = NexusTheme.typography.metricTabularSmall,
                        color = if (unlocked) accentColor else colors.inkMuted
                    )
                }
                Text(
                    text = description,
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                MotionProgressIndicator(
                    progress = if (unlocked) 1f else progress,
                    accentColor = if (unlocked) accentColor else colors.inkMuted,
                    height = 6.dp
                )
            }
        }
    }
}

/**
 * INTERACTIVE TIMELINE — Weekly Protocol Regimen Timeline with Studio Accent Nodes & Launch Callback
 */
data class TimelineSlotModel(
    val dayTitle: String,
    val slotNumber: Int,
    val protocolTitle: String,
    val laboratoryId: LaboratoryId,
    val targetMinutes: Int,
    val completed: Boolean
)

@Composable
fun InteractiveTimeline(
    slots: List<TimelineSlotModel>,
    modifier: Modifier = Modifier,
    onSelectSlot: ((TimelineSlotModel) -> Unit)? = null
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        slots.forEachIndexed { idx, slot ->
            val labAccent = colors.accentForLab(slot.laboratoryId)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceMatte)
                    .border(1.dp, labAccent.copy(alpha = if (slot.completed) 0.70f else 0.35f), RoundedCornerShape(16.dp))
                    .then(
                        if (onSelectSlot != null) {
                            Modifier.clickable(role = Role.Button) { onSelectSlot(slot) }
                        } else Modifier
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(labAccent.copy(alpha = if (slot.completed) 0.26f else 0.14f))
                        .border(1.5.dp, labAccent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (slot.completed) {
                        NexusVectorIcon(NexusGlyph.CHECK, tint = labAccent, modifier = Modifier.size(16.dp))
                    } else {
                        Text(
                            text = NexusFormat.int(idx + 1, lang),
                            style = NexusTheme.typography.metricTabularSmall,
                            color = labAccent
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${slot.dayTitle} • ${slot.laboratoryId.title.resolve(lang)}",
                        style = NexusTheme.typography.captionLabel,
                        color = labAccent
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = slot.protocolTitle,
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                }
                Text(
                    text = BilingualText(
                        "${NexusFormat.int(slot.targetMinutes, lang)} دقیقه",
                        "${slot.targetMinutes} min"
                    ).resolve(lang),
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

/**
 * INTERACTIVE DATA CHART — Accessible Touch-Scrubbable Scientific Trajectory with Point Inspector
 */
@Composable
fun InteractiveDataChart(
    title: String,
    unitLabel: String,
    points: List<Double>,
    pointLabels: List<String> = emptyList(),
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var selectedIdx by remember(points.size) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }

    SpatialPanel(elevated = true, accentRim = accentColor.copy(alpha = 0.45f), modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
                if (points.isNotEmpty()) {
                    val safeIdx = selectedIdx.coerceIn(0, points.lastIndex)
                    val lbl = pointLabels.getOrNull(safeIdx)
                        ?: BilingualText("جلسه #${NexusFormat.int(safeIdx + 1, lang)}", "Session #${safeIdx + 1}").resolve(lang)
                    Text(
                        text = "$lbl: ${NexusFormat.decimal(points[safeIdx], 1, lang)} $unitLabel",
                        style = NexusTheme.typography.metricTabularSmall,
                        color = accentColor
                    )
                }
            }
            if (points.size >= 2) {
                val delta = points.last() - points.first()
                val sign = if (delta >= 0) "+" else ""
                Text(
                    text = "$sign${NexusFormat.decimal(delta, 1, lang)} $unitLabel",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = if (delta >= 0) colors.verifiedMint else colors.errorCrimson
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (points.isEmpty()) {
            Text(
                text = BilingualText(
                    "هنوز رکوردی ثبت نشده است؛ با تکمیل اولین جلسه نمودار تعاملی رسم می‌شود.",
                    "No recorded sessions yet. Complete your first session to plot live telemetry."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
        } else {
            val minVal = points.minOrNull() ?: 0.0
            val maxVal = points.maxOrNull() ?: 100.0
            val range = (maxVal - minVal).coerceAtLeast(1.0)
            val chartDesc = BilingualText(
                "$title، کمینه ${NexusFormat.decimal(minVal, 1, lang)} و بیشینه ${NexusFormat.decimal(maxVal, 1, lang)} $unitLabel",
                "$title, minimum ${NexusFormat.decimal(minVal, 1, lang)} and maximum ${NexusFormat.decimal(maxVal, 1, lang)} $unitLabel"
            ).resolve(lang)

            SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .semantics { contentDescription = chartDesc }
                        .pointerInput(points.size) {
                            detectTapGestures { offset ->
                                selectedIdx = if (points.size <= 1) {
                                    0
                                } else {
                                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    (frac * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                                }
                            }
                        }
                        .pointerInput(points.size) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                if (points.size > 1) {
                                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    selectedIdx = (frac * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                                }
                            }
                        }
                ) {
                    val padX = 12.dp.toPx()
                    val padY = 14.dp.toPx()
                    val w = (size.width - padX * 2f).coerceAtLeast(1f)
                    val h = (size.height - padY * 2f).coerceAtLeast(1f)

                    for (g in 0..3) {
                        val gy = padY + h * (g / 3f)
                        drawLine(
                            color = colors.inkMuted.copy(alpha = 0.15f),
                            start = Offset(padX, gy),
                            end = Offset(size.width - padX, gy),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val coords = points.mapIndexed { idx, v ->
                        val x = if (points.size == 1) size.width / 2f else padX + w * (idx.toFloat() / (points.size - 1))
                        val y = padY + h * (1f - ((v - minVal) / range).toFloat())
                        Offset(x, y)
                    }

                    if (coords.size >= 2) {
                        val fillPath = Path().apply {
                            moveTo(coords.first().x, size.height - padY)
                            coords.forEach { lineTo(it.x, it.y) }
                            lineTo(coords.last().x, size.height - padY)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(accentColor.copy(alpha = 0.25f), Color.Transparent)
                            )
                        )
                        val linePath = Path().apply {
                            coords.forEachIndexed { idx, p ->
                                if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                            }
                        }
                        drawPath(
                            path = linePath,
                            color = accentColor,
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    val safeSel = selectedIdx.coerceIn(0, coords.lastIndex)
                    val selPt = coords[safeSel]
                    drawLine(
                        color = accentColor.copy(alpha = 0.45f),
                        start = Offset(selPt.x, padY),
                        end = Offset(selPt.x, size.height - padY),
                        strokeWidth = 1.2.dp.toPx()
                    )
                    coords.forEachIndexed { idx, pt ->
                        val isSel = idx == safeSel
                        drawCircle(
                            color = if (isSel) accentColor else colors.surfaceElevated,
                            radius = if (isSel) 6.dp.toPx() else 3.8.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = accentColor,
                            radius = if (isSel) 6.dp.toPx() else 3.8.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = BilingualText("کمینه: ${NexusFormat.decimal(minVal, 1, lang)}", "Min: ${NexusFormat.decimal(minVal, 1, lang)}").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkMuted
                )
                Text(
                    text = BilingualText("لمس برای بررسی جلسات", "Drag to inspect sessions").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkMuted
                )
                Text(
                    text = BilingualText("بیشینه: ${NexusFormat.decimal(maxVal, 1, lang)}", "Max: ${NexusFormat.decimal(maxVal, 1, lang)}").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkMuted
                )
            }
        }
    }
}

/**
 * CONSISTENCY MATRIX CHART — Accessible 28-Day Real Session Activity Heatmap
 */
@Composable
fun ConsistencyMatrixChart(
    sessionTimestampsEpochMs: List<Long>,
    nowEpochMs: Long = System.currentTimeMillis(),
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val dayMillis = 86_400_000L
    val todayBucket = nowEpochMs / dayMillis

    val countsPerDay = remember(sessionTimestampsEpochMs, todayBucket) {
        IntArray(28) { offsetFromStart ->
            val targetBucket = todayBucket - (27 - offsetFromStart)
            sessionTimestampsEpochMs.count { (it / dayMillis) == targetBucket }
        }
    }
    val activeDays = countsPerDay.count { it > 0 }
    val matrixSummary = BilingualText(
        "ماتریس پیوستگی ۲۸ روز اخیر: ${NexusFormat.int(activeDays, lang)} روز فعال",
        "28-day consistency matrix: $activeDays active days"
    ).resolve(lang)

    SpatialPanel(
        elevated = false,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = matrixSummary }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText("ماتریس پیوستگی ۲۸ روز اخیر", "28-Day Training Consistency").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = BilingualText(
                    "${NexusFormat.int(activeDays, lang)} روز فعال",
                    "$activeDays / 28 active days"
                ).resolve(lang),
                style = NexusTheme.typography.metricTabularSmall,
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until 4) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (col in 0 until 7) {
                        val idx = row * 7 + col
                        val count = countsPerDay[idx]
                        val cellColor = when {
                            count <= 0 -> colors.surfaceRecessed
                            count == 1 -> accentColor.copy(alpha = 0.28f)
                            count == 2 -> accentColor.copy(alpha = 0.62f)
                            else -> accentColor
                        }
                        val cellTextCol = if (count >= 2) {
                            NexusColorMath.optimalOnColor(accentColor)
                        } else {
                            colors.inkPrimary
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(cellColor)
                                .border(
                                    width = 1.dp,
                                    color = if (count > 0) accentColor.copy(alpha = 0.68f) else colors.metallicBorder.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(6.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (count > 0) {
                                Text(
                                    text = NexusFormat.int(count, lang),
                                    style = NexusTheme.typography.captionLabel.copy(fontWeight = FontWeight.Bold),
                                    color = cellTextCol
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * DIFFICULTY HISTORY CHART — Accessible Bayesian QUEST+ Difficulty Adaptation Step Plot
 */
@Composable
fun DifficultyHistoryChart(
    levels: List<Int>,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    SpatialPanel(elevated = false, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText("تاریخچه تطبیق سطح دشواری (QUEST+)", "Adaptive Difficulty History (QUEST+)").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            if (levels.isNotEmpty()) {
                Text(
                    text = NexusFormat.levelBadge(levels.last(), lang),
                    style = NexusTheme.typography.metricTabularSmall,
                    color = accentColor
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (levels.isEmpty()) {
            Text(
                text = BilingualText(
                    "پس از اولین جلسه تطبیقی، مسیر تغییر سطح دشواری در اینجا ثبت می‌شود.",
                    "Complete an adaptive session to record QUEST+ difficulty transitions."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
        } else {
            val stepDesc = BilingualText(
                "نمودار پله‌ای سطح دشواری، آخرین سطح ${NexusFormat.int(levels.last(), lang)} از ۱۰",
                "Difficulty staircase chart, latest level ${levels.last()} of 10"
            ).resolve(lang)
            SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(105.dp)
                        .semantics { contentDescription = stepDesc }
                ) {
                    val pad = 10.dp.toPx()
                    val w = (size.width - pad * 2f).coerceAtLeast(1f)
                    val h = (size.height - pad * 2f).coerceAtLeast(1f)
                    val stepPath = Path()
                    levels.forEachIndexed { idx, lvl ->
                        val x = if (levels.size == 1) size.width / 2f else pad + w * (idx.toFloat() / (levels.size - 1))
                        val y = pad + h * (1f - ((lvl.coerceIn(1, 10) - 1) / 9f))
                        if (idx == 0) {
                            stepPath.moveTo(x, y)
                        } else {
                            val prevY = pad + h * (1f - ((levels[idx - 1].coerceIn(1, 10) - 1) / 9f))
                            stepPath.lineTo(x, prevY)
                            stepPath.lineTo(x, y)
                        }
                        drawCircle(color = accentColor, radius = 4.2.dp.toPx(), center = Offset(x, y))
                    }
                    if (levels.size >= 2) {
                        drawPath(
                            path = stepPath,
                            color = accentColor,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
    }
}

/**
 * LABORATORY COMPARISON BARS — Honest Cross-Domain Readiness & Session Volume Comparison
 */
@Composable
fun LaboratoryComparisonBars(
    domainScores: Map<LaboratoryId, Double>,
    domainSessionCounts: Map<LaboratoryId, Int>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    SpatialPanel(elevated = false, modifier = modifier.fillMaxWidth()) {
        Text(
            text = BilingualText("مقایسه عملکرد چهار آزمایشگاه", "Cross-Laboratory Performance Comparison").resolve(lang),
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LaboratoryId.entries.forEach { lab ->
                val accent = colors.accentForLab(lab)
                val count = domainSessionCounts[lab] ?: 0
                val score = if (count > 0) (domainScores[lab] ?: 0.0).coerceIn(0.0, 100.0) else 0.0
                Column(
                    modifier = Modifier.semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = lab.title.resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = if (count > 0) {
                                "${NexusFormat.decimal(score, 1, lang)} • ${NexusFormat.int(count, lang)} " +
                                    BilingualText("جلسه", "sessions").resolve(lang)
                            } else {
                                BilingualText("بدون جلسه ثبت‌شده", "Unmeasured").resolve(lang)
                            },
                            style = NexusTheme.typography.metricTabularSmall,
                            color = if (count > 0) accent else colors.inkMuted
                        )
                    }
                    MotionProgressIndicator(
                        progress = (score / 100.0).toFloat(),
                        accentColor = accent,
                        height = 7.dp
                    )
                }
            }
        }
    }
}

/**
 * CINEMATIC NAVIGATION BAR — Floating Luxury Dock with Unified 24×24 Geometric Vector Icons & Accessible Tab State
 */
data class CinematicNavDestination<T>(
    val route: T,
    val label: BilingualText,
    val iconKind: NavIconKind,
    val accentColor: Color
)

enum class NavIconKind {
    HOME_HUB,
    ANALYTICS,
    QUEST_LIBRARY,
    PROFILE_SETTINGS
}

@Composable
fun <T> CinematicNavigationBar(
    items: List<CinematicNavDestination<T>>,
    selectedRoute: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val dockShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .nexusOpticalElevation(
                shape = dockShape,
                elevation = if (colors.isDark) 18.dp else 10.dp,
                accentTint = colors.prestigeGold
            )
            .clip(dockShape)
            .background(colors.surfaceFrostedGlass)
            .nexusTopSpecularRim(28.dp)
            .border(
                width = 1.dp,
                brush = colors.champagneMetallicBrush(),
                shape = dockShape
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = item.route == selectedRoute
                val labelStr = item.label.resolve(lang)
                val pillScale by animateFloatAsState(
                    targetValue = if (selected) 1.0f else 0.95f,
                    animationSpec = NexusSprings.responsiveTactileSpring(NexusTheme.isReducedMotion),
                    label = "navItemScale"
                )
                val glyph = when (item.iconKind) {
                    NavIconKind.HOME_HUB -> NexusGlyph.NEXUS_HUB
                    NavIconKind.ANALYTICS -> NexusGlyph.ANALYTICS
                    NavIconKind.QUEST_LIBRARY -> NexusGlyph.LIBRARY
                    NavIconKind.PROFILE_SETTINGS -> NexusGlyph.SETTINGS
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .scale(pillScale)
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (selected) item.accentColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f)
                            else Color.Transparent
                        )
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = item.accentColor.copy(alpha = 0.48f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                            } else Modifier
                        )
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(item.route) }
                        )
                        .semantics { contentDescription = labelStr }
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        NexusVectorIcon(
                            glyph = glyph,
                            tint = if (selected) item.accentColor else colors.inkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Text(
                                text = labelStr,
                                style = NexusTheme.typography.captionLabel.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) item.accentColor else colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
