package com.dynova.overlay

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.compactArrivalFrame
import com.dynova.designsystem.ConcertPalette
import com.dynova.designsystem.DynovaColorScheme
import com.dynova.designsystem.DynovaPalette
import com.dynova.domain.model.ActivityMotionDesign
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.activityPanelAlpha
import kotlin.math.roundToInt

/**
 * Pre-resolved inputs for the morphing shell draw pass. Grouping these into one object keeps the
 * [DynovaIslandCapsule] draw lambda from capturing ~20 live composable locals in a single DEX frame.
 */
internal class IslandMorphSurfaceStyle(
    val morphState: State<Float>,
    val edgeGlowState: State<Float>,
    val arrivalSweepState: State<Float>,
    val compactSweepEnabled: Boolean,
    val activityCategory: ActivityVisualCategory?,
    val compactRadiusPx: Float,
    val expandedRadiusPx: Float,
    val surfaceColors: CapsuleSurfaceColors,
    val colors: DynovaColorScheme,
    val isNotificationPrimary: Boolean,
    val glassOpacity: Float,
    val activityColorsEnabled: Boolean,
    val surfacePalette: ConcertPalette?,
    val metallicRim: Boolean,
    val rimIntensity: Float,
    val accentColor: Color?,
    val titaniumDarkShell: Boolean
) {
    val titaniumFinish = if (titaniumDarkShell) Brush.verticalGradient(
        0f to lerpColor(Color.Black, DynovaPalette.ChromeSilver, .23f),
        0.16f to lerpColor(Color.Black, DynovaPalette.ChromeSilver, .13f),
        0.54f to lerpColor(Color.Black, DynovaPalette.ChromeSilver, .06f),
        1f to lerpColor(Color.Black, DynovaPalette.ChromeSilver, .13f)
    ) else null
}

/**
 * Solid anti-bleed shield + activity surface tint + expanded top sheen + Fresnel rim + arrival glow.
 * Strictly draw-phase reads of [IslandMorphSurfaceStyle.morphState] and [IslandMorphSurfaceStyle.edgeGlowState].
 */
internal fun Modifier.islandMorphSurface(style: IslandMorphSurfaceStyle): Modifier = drawWithContent {
    val m = style.morphState.value.coerceIn(0f, 1f)
    val maxR = minOf(size.width, size.height) * 0.5f
    val r = (style.compactRadiusPx + (style.expandedRadiusPx - style.compactRadiusPx) * m)
        .coerceIn(0f, maxR)
    val cr = CornerRadius(r, r)
    val colors = style.colors
    val surfaceColors = style.surfaceColors

    // 1. 100% solid anti-bleed optical shield core (#000000 in OLED dark mode)
    val normalFill = if (surfaceColors.compactCoreFill == surfaceColors.expandedCoreFill) {
        surfaceColors.compactCoreFill
    } else {
        lerpColor(surfaceColors.compactCoreFill, surfaceColors.expandedCoreFill, m)
    }
    // Subtle smoked glass for notification cards; the small 6.0.5 pill
    // stays unchanged. This does not claim to blur other apps' windows.
    val fill = if (style.isNotificationPrimary && !colors.isLight) {
        lerpColor(
            normalFill,
            DynovaPalette.DeepCharcoal.copy(alpha = style.glassOpacity.coerceIn(0.85f, 0.99f)),
            (m * 2f).coerceIn(0f, 1f)
        )
    } else normalFill
    // The glass tint sits over a solid shield, not over another app or
    // status-bar pixels. Transitions can fade, but a settled card is opaque.
    drawRoundRect(
        color = if (colors.isLight) DynovaPalette.CapsuleLight else Color.Black,
        cornerRadius = cr
    )
    drawRoundRect(color = fill, cornerRadius = cr)
    if (colors.mode == DynovaThemeMode.NOIR_GLASS && m > 0.01f) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, DynovaPalette.DeepCharcoal.copy(alpha = 0.24f * m))
            ),
            cornerRadius = cr
        )
    }

    // Keep the camera capsule black; the graphite finish resolves as the panel opens.
    val titaniumFinish = style.titaniumFinish
    if (titaniumFinish != null && m > 0.01f) {
        drawRoundRect(brush = titaniumFinish, cornerRadius = cr, alpha = m)
    }

    // A static, activity-specific colour field; the compact camera centre remains black.
    val surfacePalette = style.surfacePalette
    if (style.activityColorsEnabled && surfacePalette != null && m > 0.01f) {
        val amount = if (colors.isLight) .13f else .38f
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(
                    surfacePalette.primary.copy(alpha = amount * m),
                    surfacePalette.secondary.copy(alpha = amount * .52f * m),
                    Color.Transparent
                )
            ),
            cornerRadius = cr
        )
    }

    // 2. Zero-alloc top spatial glass sheen that blooms only when expanded (keeps compact pure 0-nit!)
    if (m > 0.04f) {
        val sheenH = (size.height * 0.44f).coerceAtLeast(1f)
        drawRect(
            brush = surfaceColors.sheenBrush,
            size = Size(size.width, sheenH),
            alpha = m
        )
    }

    // 3. Clipped slot contents (compact / summary / expanded).
    drawContent()
    // 4. Crisp 360° Fresnel hairline border + transient arrival accent glow
    val strokePx = (if (style.metallicRim) 1.15.dp else 0.75.dp + 0.20.dp * m).toPx()
    val half = strokePx * 0.5f
    if (size.width > strokePx && size.height > strokePx) {
        val insetSize = Size(size.width - strokePx, size.height - strokePx)
        val insetCr = CornerRadius((r - half).coerceAtLeast(0f))
        drawRoundRect(
            color = if (style.metallicRim) {
                DynovaPalette.ChromeSilver.copy(alpha = 0.16f + style.rimIntensity * 0.46f)
            } else {
                lerpColor(surfaceColors.compactRimColor, surfaceColors.expandedRimColor, m)
            },
            topLeft = Offset(half, half),
            size = insetSize,
            cornerRadius = insetCr,
            style = Stroke(width = strokePx)
        )
        // Keep the black compact body and the existing activity layout intact. A quiet
        // activity-coloured hairline fades out as the expanded surface takes over.
        val compactAccent = style.accentColor
        val compactAccentAlpha = (if (colors.isLight) 0.12f else 0.18f) * (1f - m)
        if (style.activityColorsEnabled && compactAccent != null && compactAccentAlpha > 0.001f) {
            drawRoundRect(
                color = compactAccent.copy(alpha = compactAccentAlpha),
                topLeft = Offset(half, half),
                size = insetSize,
                cornerRadius = insetCr,
                style = Stroke(width = strokePx)
            )
        }
        // A single moving glint on arrival. It never covers the content or camera gap,
        // and stops with the existing arrival animation rather than running continuously.
        val sweep = style.arrivalSweepState.value.coerceIn(0f, 1f)
        if (style.compactSweepEnabled && compactAccent != null && sweep > 0.001f && sweep < 0.999f) {
            val frame = compactArrivalFrame(style.activityCategory, sweep)
            val alpha = frame.alpha * (1f - m)
            if (alpha > 0.001f) {
                val center = size.width * frame.center
                val spread = size.width * frame.spread
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, compactAccent.copy(alpha = alpha), Color.Transparent),
                        startX = center - spread,
                        endX = center + spread
                    ),
                    start = Offset(size.width * 0.12f, half),
                    end = Offset(size.width * 0.88f, half),
                    strokeWidth = strokePx
                )
            }
        }
        if (style.activityColorsEnabled && surfacePalette != null && m > .01f) {
            drawRoundRect(
                color = surfacePalette.primary.copy(alpha = (if (colors.isLight) .34f else .58f) * m),
                topLeft = Offset(half, half),
                size = insetSize,
                cornerRadius = insetCr,
                style = Stroke(width = strokePx)
            )
        }
        val glow = style.edgeGlowState.value.coerceIn(0f, 1f)
        val accentColor = style.accentColor
        if (glow > 0.01f && accentColor != null) {
            val glowStroke = 1.65.dp.toPx()
            val gHalf = glowStroke * 0.5f
            drawRoundRect(
                color = accentColor.copy(alpha = 0.58f * glow),
                topLeft = Offset(gHalf, gHalf),
                size = Size(
                    (size.width - glowStroke).coerceAtLeast(1f),
                    (size.height - glowStroke).coerceAtLeast(1f)
                ),
                cornerRadius = CornerRadius((r - gHalf).coerceAtLeast(0f)),
                style = Stroke(width = glowStroke)
            )
        }
    }
}

/**
 * Zero-reflow 2-axis morph measure policy: measures compact at fixed pill size and expanded once at
 * full target width, interpolating shell bounds and crossfading/scaling layers from [morphState].
 */
internal class IslandMorphMeasurePolicy(
    private val morphState: State<Float>,
    private val compactWidthPx: Int,
    private val compactHeightPx: Int,
    private val expandedWidthPx: Int,
    private val cachedExpandedHeightPx: MutableIntState,
    private val hasExpandedHeightCallback: Boolean,
    private val expandedMeasureMaxHeightPx: Int,
    private val activityDesign: ActivityMotionDesign
) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints
    ): MeasureResult {
        val rawM = morphState.value
        val clampedM = rawM.coerceIn(0f, 1f)
        val maxW = constraints.maxWidth.coerceAtLeast(1)
        val maxH = constraints.maxHeight.coerceAtLeast(1)

        val cmpW = compactWidthPx.coerceIn(1, maxW)
        val cmpH = compactHeightPx.coerceIn(1, maxH)
        val expW = expandedWidthPx.coerceIn(cmpW, maxW)

        // Measure Compact at constant (cmpW x cmpH) and Expanded at constant full expW!
        // Compose's layout cache reuses child measurements across frames -> ZERO text reflow!
        val cmpMeasurable = measurables.firstOrNull { it.layoutId == SLOT_COMPACT }
        val expMeasurable = measurables.firstOrNull { it.layoutId == SLOT_EXPANDED }
        val cmpPlaceable = cmpMeasurable?.measure(Constraints.fixed(cmpW, cmpH))
        val expPlaceable = expMeasurable?.measure(
            Constraints(
                minWidth = expW,
                maxWidth = expW,
                minHeight = 0,
                // The window may already be shortened to the previous panel's height.
                // Measure against a generous bound so a newly taller panel can request growth.
                maxHeight = if (hasExpandedHeightCallback) {
                    maxOf(maxH, expandedMeasureMaxHeightPx)
                } else {
                    maxH
                }
            )
        )

        if (expPlaceable != null && expPlaceable.height > cmpH) {
            cachedExpandedHeightPx.intValue = expPlaceable.height
        }
        // The panel follows its own measured content. A universal 208dp floor
        // left large blank black areas under short call and battery panels.
        val expH = (expPlaceable?.height?.takeIf { it > cmpH } ?: cachedExpandedHeightPx.intValue)
            .coerceIn(cmpH, maxH)

        // Slight organic elastic allowance (up to 3% on spring settle) clamped safely to bounds
        val shellW = (cmpW + (expW - cmpW) * clampedM).roundToInt().coerceIn(1, maxW)
        val shellH = (cmpH + (expH - cmpH) * clampedM).roundToInt().coerceIn(1, maxH)

        return layout(shellW, shellH) {
            // Crossfade the live summary into its activity panel without an empty intermediate card.
            if (cmpPlaceable != null) {
                val cmpAlpha = 1f - activityPanelAlpha(activityDesign, clampedM)
                if (cmpAlpha > 0.004f) {
                    cmpPlaceable.placeWithLayer(
                        x = (shellW - cmpW) / 2,
                        y = 0
                    ) {
                        alpha = cmpAlpha
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        scaleX = 1f
                        scaleY = 1f
                    }
                }
            }

            // Expanded blooms out from top-center camera anchor at constant full width!
            if (expPlaceable != null) {
                val expAlpha = activityPanelAlpha(activityDesign, clampedM)
                if (expAlpha > 0.004f) {
                    val expScale = activityDesign.contentInitialScale +
                        (1f - activityDesign.contentInitialScale) * clampedM
                    expPlaceable.placeWithLayer(
                        x = (shellW - expW) / 2,
                        y = 0
                    ) {
                        alpha = expAlpha
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleX = expScale
                        scaleY = expScale
                    }
                }
            }
        }
    }
}
