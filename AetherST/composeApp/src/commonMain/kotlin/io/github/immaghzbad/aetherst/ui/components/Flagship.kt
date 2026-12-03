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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    // Matte surface: opaque fill, hairline border, soft shadow. No sheen, no glow.
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.5f),
                spotColor = Color.Black.copy(alpha = 0.6f),
            )
            .clip(shape)
            .background(containerColor)
            .border(1.dp, borderColor, shape),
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
                colors = listOf(toneAnimated.copy(alpha = 0.10f * i), Color.Transparent),
                center = Offset(w * 0.5f, -h * 0.10f),
                radius = w * 1.05f,
            ),
        )
        // Brand tint — keeps the lower frame from reading as flat black.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Design.indigo.copy(alpha = 0.06f * i), Color.Transparent),
                center = Offset(w * 0.05f, h * 1.05f),
                radius = w * 0.85f,
            ),
        )
        // Vignette — deepens the bottom so the connect control and nav bar pop.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f * i)),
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
                    .softGlow(color = color, radius = size * 1.6f, alpha = pulse * 0.45f),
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

// ---------------------------------------------------------------------------
// Segmented options / layer chips (matte, popup-free)
// ---------------------------------------------------------------------------

/**
 * Inline segmented selector — the popup-free replacement for dropdown pickers in
 * Settings › Appearance. Tapping an option applies it immediately.
 */
@Composable
fun IosSegmentedOptions(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Design.inset)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) Design.accentDeep else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 6.dp)
                    .testTag("segment_option_$index"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) Design.white else Design.secondaryText.copy(alpha = if (enabled) 1f else 0.4f),
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One-tap toggle chip for an extra tunnel layer (ECH, Cloak, …). */
@Composable
fun LayerChip(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
) {
    Row(
        modifier = modifier
            .heightIn(min = (40 * scaleFactor).dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Design.accentDeep else Design.surface)
            .border(1.dp, if (active) Design.accent else Design.border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = (10 * scaleFactor).dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) Design.white else Design.violet)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = if (active) Design.white else Design.secondaryText.copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = (12 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
