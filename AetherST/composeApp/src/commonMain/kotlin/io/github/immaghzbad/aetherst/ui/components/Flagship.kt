package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.immaghzbad.aetherst.shared.ui.theme.Design

// ---------------------------------------------------------------------------
// Modifier helpers
// ---------------------------------------------------------------------------

/**
 * Draws a soft radial glow behind the composable. The glow intentionally bleeds
 * past the layout bounds (drawing is not clipped) so it lights up whatever sits
 * behind the element — used for status dots, the connect switch and nav button.
 */
fun Modifier.softGlow(color: Color, radius: Dp, alpha: Float = 1f): Modifier = drawBehind {
    val r = radius.toPx()
    if (r <= 0f || alpha <= 0f || color.alpha <= 0f) return@drawBehind
    val bleed = r * 0.45f
    val center = Offset(size.width / 2f, size.height / 2f)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)), Color.Transparent),
            center = center,
            radius = r,
        ),
        topLeft = Offset(-bleed, -bleed),
        size = Size(size.width + bleed * 2f, size.height + bleed * 2f),
    )
}

/** Same idea as [softGlow] but the radius is a fraction of the element's largest side. */
private fun Modifier.cardGlow(color: Color, fraction: Float): Modifier = drawBehind {
    val radius = (maxOf(size.width, size.height) * fraction).coerceAtLeast(1f)
    val center = Offset(size.width / 2f, size.height / 2f)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color, Color.Transparent),
            center = center,
            radius = radius,
        ),
        topLeft = Offset(-radius, -radius),
        size = Size(size.width + radius * 2f, size.height + radius * 2f),
    )
}

/**
 * A hairline gradient border (top-left bright → bottom-right faint) that gives
 * glass cards their "lit from above" edge. Drawn on top of the content.
 */
fun Modifier.gradientBorder(
    colors: List<Color>,
    cornerRadius: Dp,
    strokeWidth: Dp = 1.dp,
): Modifier = drawWithCache {
    val corner = CornerRadius(cornerRadius.toPx())
    val stroke = Stroke(width = strokeWidth.toPx())
    val brush = Brush.linearGradient(
        colors = colors,
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    onDrawWithContent {
        drawContent()
        drawRoundRect(brush = brush, cornerRadius = corner, style = stroke)
    }
}

/** Faint white sheen across the top ~45% of a surface. Drawn beneath the content. */
fun Modifier.topHighlight(strength: Float = 0.08f): Modifier = drawWithCache {
    val brush = Brush.verticalGradient(
        colors = listOf(Color.White.copy(alpha = strength), Color.Transparent),
        startY = 0f,
        endY = (size.height * 0.45f).coerceAtLeast(1f),
    )
    onDrawWithContent {
        drawRect(brush)
        drawContent()
    }
}

// ---------------------------------------------------------------------------
// GlassCard
// ---------------------------------------------------------------------------

/**
 * The primary surface of the flagship UI: a translucent navy panel with a
 * soft drop shadow, a gradient hairline border, a subtle top sheen and an
 * optional coloured glow that bleeds onto the background.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Design.radiusLg,
    containerColor: Color = Design.glassFill,
    borderColor: Color = Design.glassBorder,
    glowColor: Color? = null,
    elevation: Dp = 18.dp,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val base = if (glowColor != null) modifier.cardGlow(glowColor, 0.78f) else modifier
    Box(
        modifier = base
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.65f),
            )
            .clip(shape)
            .background(containerColor)
            .gradientBorder(
                colors = listOf(borderColor, Design.glassBorderSoft),
                cornerRadius = cornerRadius,
            )
            .topHighlight(),
    ) {
        // Material Card/Surface provide a content colour; mirror that so any Text
        // without an explicit colour stays light on the dark glass.
        CompositionLocalProvider(LocalContentColor provides Design.white) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// AmbientBackground
// ---------------------------------------------------------------------------

/**
 * Calm dark-mode backdrop. A static status-tinted light source sits just above
 * the top edge, a faint brand tint warms the lower-left corner and a bottom
 * vignette anchors the navigation bar. Nothing drifts or pulses here, so the
 * surface never flickers and every screen rests on a true dark base.
 */
@Composable
fun AmbientBackground(
    tone: Color,
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val toneAnimated by animateColorAsState(
        targetValue = tone,
        animationSpec = tween(durationMillis = 900),
        label = "ambientTone",
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val i = intensity.coerceIn(0f, 1f)

        // Status light — only its soft falloff reaches the content area.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(toneAnimated.copy(alpha = 0.26f * i), Color.Transparent),
                center = Offset(w * 0.5f, -h * 0.10f),
                radius = w * 1.05f,
            ),
        )
        // Brand tint — keeps the lower frame from reading as flat black.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Design.indigo.copy(alpha = 0.12f * i), Color.Transparent),
                center = Offset(w * 0.05f, h * 1.05f),
                radius = w * 0.85f,
            ),
        )
        // Vignette — deepens the bottom so the connect control and nav bar pop.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f * i)),
                startY = h * 0.55f,
                endY = h,
            ),
        )
    }
}

// ---------------------------------------------------------------------------
// PulsingDot
// ---------------------------------------------------------------------------

/** Status indicator with a breathing halo. Set [glow] to false for a static dot. */
@Composable
fun PulsingDot(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    glow: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "pulsingDot")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulsingDotAlpha",
    )
    Box(modifier = modifier.size(size * 2f), contentAlignment = Alignment.Center) {
        if (glow) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .softGlow(color = color, radius = size * 1.6f, alpha = pulse),
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}
