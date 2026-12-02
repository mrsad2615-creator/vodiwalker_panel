package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
// AuroraBackground
// ---------------------------------------------------------------------------

/**
 * Slowly drifting ambient light field that sits behind the dashboard. The two
 * brand blobs (indigo / violet) are constant; the third one takes [tone] and
 * is animated whenever the connection state changes colour.
 *
 * Rendering cost is three radial gradients per frame — cheap enough for a
 * 60 fps infinite transition, but keep [intensity] modest so content stays legible.
 */
@Composable
fun AuroraBackground(
    tone: Color,
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val toneAnimated by animateColorAsState(
        targetValue = tone,
        animationSpec = tween(durationMillis = 900),
        label = "auroraTone",
    )
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraPhase",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val p = phase * 2f * PI.toFloat()
        val i = intensity.coerceIn(0f, 1f)

        fun blob(color: Color, cx: Float, cy: Float, radius: Float, alpha: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = color.alpha * alpha * i),
                        color.copy(alpha = color.alpha * alpha * 0.35f * i),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }

        // Brand indigo — top-left, behind the title.
        blob(
            color = Design.indigo,
            cx = w * (0.08f + 0.05f * sin(p)),
            cy = h * (0.10f + 0.03f * cos(p)),
            radius = w * 0.62f,
            alpha = 0.50f,
        )
        // Status tone — top-right, behind the hero card.
        blob(
            color = toneAnimated,
            cx = w * (0.90f - 0.06f * sin(p + 1.3f)),
            cy = h * (0.20f + 0.04f * cos(p + 0.7f)),
            radius = w * 0.58f,
            alpha = 0.42f,
        )
        // Violet — lower half, behind the connect control.
        blob(
            color = Design.violet,
            cx = w * (0.50f + 0.08f * cos(p + 2.1f)),
            cy = h * (0.82f + 0.03f * sin(p + 2.1f)),
            radius = w * 0.70f,
            alpha = 0.26f,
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
