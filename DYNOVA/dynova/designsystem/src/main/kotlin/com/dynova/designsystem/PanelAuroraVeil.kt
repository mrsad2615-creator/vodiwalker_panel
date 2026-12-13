package com.dynova.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The preview's `PanelAuroraVeil`: four stacked radial/linaer washes that sit *behind* the expanded
 * panel content so the card reads as lit glass rather than a flat sheet.
 *
 * Preview geometry, ported exactly:
 *  - ellipse 105% x 88% at (10%, -8%) in the primary colour at full veil alpha
 *  - ellipse 58% x 50% at (14%, 6%) in primary at 0.55x that alpha
 *  - ellipse 92% x 76% at (102%, 106%) in the secondary colour at 0.62x
 *  - a 104deg linear sweep primary 0.34x -> secondary 0.52x -> primary 0.30x -> transparent
 *
 * The veil alpha is the preview's `(isLight ? 0.14 : 0.28) * intensity`.
 *
 * Why this exists rather than reusing `DynovaMusicAuroraBackdrop`: that one is a music-only mesh that
 * needs a playing track. The preview shows this veil on *every* expanded panel — call, notification,
 * timer, battery — tinted by the activity's own accent. So this takes a plain accent colour and a
 * secondary, and never asks what the activity is.
 *
 * The drift is a slow 12 s translation of the whole wash, matching the preview's `dynAuroraDrift`
 * keyframes (0% scale 1 -> 50% translate(-2.5%, 1.8%) scale 1.06 -> 100%). When [animate] is false the
 * wash is drawn once at phase 0, which is what the preview does under reduced motion.
 */
@Composable
fun PanelAuroraVeil(
    primary: Color,
    secondary: Color,
    intensity: Float = 1f,
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 28.dp,
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isLight = DynovaTheme.colors.isLight
    val veilAlpha = if (isLight) 0.14f else 0.28f
    val base = veilAlpha * intensity.coerceIn(0f, 1f)

    if (base <= 0.001f) return

    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "panelAuroraVeil")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "panelAuroraPhase"
        ).value
    } else {
        0f
    }

    Box(
        modifier = modifier.drawBehind {
            // Triangle wave so the drift eases out to 50% and back, like the preview's keyframes.
            val t = if (phase <= 0.5f) phase * 2f else (1f - phase) * 2f
            val driftX = -2.5f * t // preview: translate(-2.5%, 1.8%) at the half cycle
            val driftY = 1.8f * t
            val scale = 1f + 0.06f * t
            translate(left = driftX / 100f * size.width, top = driftY / 100f * size.height) {
                scaleWash(scale) {
                    val w = size.width
                    val h = size.height

                    // 1. warm primary pool, top-start
                    drawOvalBrush(
                        center = Offset(w * 0.10f, h * -0.08f),
                        radiusX = w * 1.05f / 2f,
                        radiusY = h * 0.88f / 2f,
                        color = primary, alpha = base
                    )
                    // 2. tight primary hotspot just inside it
                    drawOvalBrush(
                        center = Offset(w * 0.14f, h * 0.06f),
                        radiusX = w * 0.58f / 2f,
                        radiusY = h * 0.50f / 2f,
                        color = primary, alpha = base * 0.55f
                    )
                    // 3. secondary pool, bottom-end
                    drawOvalBrush(
                        center = Offset(w * 1.02f, h * 1.06f),
                        radiusX = w * 0.92f / 2f,
                        radiusY = h * 0.76f / 2f,
                        color = secondary, alpha = base * 0.62f
                    )
                    // 4. the 104deg sweep that ties the two pools together
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.00f to primary.copy(alpha = base * 0.34f),
                                0.46f to secondary.copy(alpha = base * 0.52f),
                                0.78f to primary.copy(alpha = base * 0.30f),
                                1.00f to Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.92f, h * 0.42f) // ~104deg across the card
                        ),
                        size = Size(w, h)
                    )
                }
            }
        }
    )
}

private inline fun DrawScope.scaleWash(scale: Float, block: DrawScope.() -> Unit) {
    scale(scale, scale, pivot = center, block = block)
}

private fun DrawScope.drawOvalBrush(
    center: Offset,
    radiusX: Float,
    radiusY: Float,
    color: Color,
    alpha: Float
) {
    if (alpha <= 0.001f || radiusX <= 0f || radiusY <= 0f) return
    // A radial gradient with the centre pinned to the pool gives soft edges on both axes.
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            center = center,
            radius = maxOf(radiusX, radiusY)
        ),
        topLeft = Offset(center.x - radiusX, center.y - radiusY),
        size = Size(radiusX * 2f, radiusY * 2f)
    )
}
