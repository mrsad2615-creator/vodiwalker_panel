package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
    drawSoftGlow(color, radius) { alpha }
}

/**
 * Same glow with the alpha read while drawing: an animated glow changes every frame, and a lambda
 * keeps that change in the draw phase — the host is not recomposed (and its modifier chain rebuilt) per frame.
 */
fun Modifier.softGlow(color: Color, radius: Dp, alpha: () -> Float): Modifier = drawBehind {
    drawSoftGlow(color, radius, alpha)
}

private fun DrawScope.drawSoftGlow(color: Color, radius: Dp, alpha: () -> Float) {
    val r = radius.toPx()
    val a = alpha()
    if (r <= 0f || a <= 0f || color.alpha <= 0f) return
    val bleed = r * 0.45f
    val center = Offset(size.width / 2f, size.height / 2f)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = color.alpha * a.coerceIn(0f, 1f)), Color.Transparent),
            center = center,
            radius = r,
        ),
        topLeft = Offset(-bleed, -bleed),
        size = Size(size.width + bleed * 2f, size.height + bleed * 2f),
    )
}

// ---------------------------------------------------------------------------
// Locked controls answer
// ---------------------------------------------------------------------------

/** What a tap on a control locked while the tunnel is live does (the screen provides a toast + a haptic). */
val LocalLockedFeedback = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * A locked control (`enabled = false` while the tunnel is live) still answers its tap instead of
 * swallowing it: the gesture is taken on the control's root only while it is locked, so a tap explains itself.
 * A scroll that starts on the control is left to the list (the tap is cancelled when the pointer moves).
 */
fun Modifier.lockedFeedback(locked: Boolean): Modifier = composed {
    val feedback = LocalLockedFeedback.current
    if (!locked || feedback == null) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                down.consume()
                val up = waitForUpOrCancellation(pass = PointerEventPass.Initial) ?: return@awaitEachGesture
                up.consume()
                feedback()
            }
        }
    }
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

/**
 * Glass edge drawn on top of the content: a soft light band on the top ~38% (lit from above,
 * diffuse — matte, not specular) and a gradient hairline that is bright at the top-left and
 * fades towards the bottom-right.
 */
fun Modifier.glassEdge(cornerRadius: Dp, borderColor: Color = Design.glassBorder): Modifier = drawWithCache {
    val corner = CornerRadius(cornerRadius.toPx())
    val stroke = Stroke(width = 1.dp.toPx())
    val edge = Brush.linearGradient(
        colors = listOf(
            Design.edgeLight,
            borderColor.copy(alpha = maxOf(borderColor.alpha, 0.10f)),
            Design.glassEdgeBottom,
        ),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    val sheen = Brush.verticalGradient(
        colors = listOf(Color.White.copy(alpha = 0.045f), Color.Transparent),
        startY = 0f,
        endY = (size.height * 0.38f).coerceAtLeast(1f),
    )
    onDrawWithContent {
        drawContent()
        drawRect(sheen)
        drawRoundRect(brush = edge, cornerRadius = corner, style = stroke)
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
 * The primary surface of the flagship UI: a translucent graphite glass panel with a
 * two-tone soft shadow, a lit top edge, a gradient hairline border and an optional
 * steady coloured light behind it that bleeds onto the backdrop.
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
    // Glass: translucent fill over the volumetric backdrop, a steady light behind (optional),
    // two-tone soft shadow, a lit top edge and a gradient hairline. Matte — no specular sheen.
    // The glow is static on purpose: a breathing halo re-records the whole card every frame.
    Box(
        modifier = modifier
            .then(
                if (glowColor != null) {
                    Modifier.softGlow(color = glowColor, radius = cornerRadius * 2.4f, alpha = 0.32f)
                } else {
                    Modifier
                },
            )
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.7f),
            )
            .clip(shape)
            .background(containerColor)
            .glassEdge(cornerRadius = cornerRadius, borderColor = borderColor),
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
 * Volumetric dark backdrop. A status-tinted light source sits just above the top edge,
 * three soft graphite-family orbs rest behind the glass panels (accent upper right, slate
 * lower left, plum mid left) and a bottom vignette anchors the navigation bar. Painted once
 * per size and painted again only when the status tone changes: nothing here animates, so
 * an idle screen never costs a frame. With [intensity] 0 only the vignette is skipped and
 * the flat graphite base shows.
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
    // Static light sources. A drifting orb means five full-screen gradient fills
    // re-rendered on every frame for as long as the app is open — the single heaviest
    // thing the idle UI can do — so the orbs sit still and the backdrop redraws only
    // when the status tone changes.
    Box(
        modifier = modifier
            .fillMaxSize()
            // drawBehind (not drawWithCache): the only input that changes is the status tone,
            // and reading it here re-draws the backdrop exactly when that tone changes.
            .drawBehind {
                val w = size.width
                val h = size.height
                val i = intensity.coerceIn(0f, 1f)
                // Status light — only its soft falloff reaches the content area.
                val statusBrush = Brush.radialGradient(
                    colors = listOf(toneAnimated.copy(alpha = 0.11f * i), Color.Transparent),
                    center = Offset(w * 0.5f, -h * 0.10f),
                    radius = w * 1.05f,
                )
                // Accent orb — upper right.
                val accentBrush = Brush.radialGradient(
                    colors = listOf(Design.orbAccent.copy(alpha = 0.17f * i), Color.Transparent),
                    center = Offset(w * 0.87f, h * 0.135f),
                    radius = w * 0.72f,
                )
                // Slate orb — lower left.
                val slateBrush = Brush.radialGradient(
                    colors = listOf(Design.orbSlate.copy(alpha = 0.20f * i), Color.Transparent),
                    center = Offset(w * 0.08f, h * 0.98f),
                    radius = w * 0.85f,
                )
                // Plum orb — mid left.
                val plumBrush = Brush.radialGradient(
                    colors = listOf(Design.orbPlum.copy(alpha = 0.12f * i), Color.Transparent),
                    center = Offset(w * 0.23f, h * 0.54f),
                    radius = w * 0.62f,
                )
                // Vignette — deepens the bottom so the connect control and nav bar pop.
                val vignetteBrush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f * i)),
                    startY = h * 0.55f,
                    endY = h,
                )
                drawRect(brush = statusBrush)
                drawRect(brush = accentBrush)
                drawRect(brush = slateBrush)
                drawRect(brush = plumBrush)
                drawRect(brush = vignetteBrush)
            },
    )
}

// ---------------------------------------------------------------------------
// PulsingDot
// ---------------------------------------------------------------------------

/**
 * Status indicator with a breathing halo. Set [glow] to false for a static dot; with both
 * [glow] and [ripple] off no animation exists at all, so a resting screen never wakes for it.
 * The halo lives in its own layer, so its pulse never re-records the card around it.
 */
@Composable
fun PulsingDot(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    glow: Boolean = true,
    ripple: Boolean = false,
) {
    val pulse: State<Float> = if (glow || ripple) {
        rememberInfiniteTransition(label = "pulsingDot").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(Motion.PERIOD_BREATH, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulsingDotAlpha",
        )
    } else {
        remember { mutableStateOf(1f) }
    }
    Box(
        modifier = modifier
            .size(size * 2f)
            .graphicsLayer { },
        contentAlignment = Alignment.Center
    ) {
        if (ripple) {
            RippleRing(color = color, modifier = Modifier.fillMaxSize())
        }
        if (glow) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // The pulse is read while drawing: the dot's host (the hero card) is not recomposed 60x a second.
                    .softGlow(color = color, radius = size * 1.6f, alpha = { pulse.value * 0.45f }),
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
    val inset = 3.dp
    val gap = 3.dp
    BoxWithConstraints(
        modifier = modifier
            .lockedFeedback(locked = !enabled)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Design.inset)
            .padding(inset),
    ) {
        val n = options.size.coerceAtLeast(1)
        val cellW = ((maxWidth - gap * (n - 1)) / n).coerceAtLeast(0.dp)
        // The selection is one pill that glides between the options instead of each option recolouring.
        val indicatorX by animateDpAsState(
            targetValue = (cellW + gap) * selectedIndex.coerceIn(0, n - 1),
            animationSpec = tween(260, easing = FastOutSlowInEasing),
            label = "segmentIndicator",
        )
        Box(modifier = Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorX)
                    .width(cellW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Design.accentDeep),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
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
            .lockedFeedback(locked = !enabled)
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
