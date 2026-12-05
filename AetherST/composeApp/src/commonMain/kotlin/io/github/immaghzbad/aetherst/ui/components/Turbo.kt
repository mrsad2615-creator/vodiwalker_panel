package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.immaghzbad.aetherst.shared.ui.theme.Design
import kotlin.math.abs

/** Turbo accent: warm lightning amber, distinct from the link greens and the action blue. */
val TurboAmber: Color = Design.amber

/**
 * The turbo-connect switch: a compact pill with a lightning badge and an iOS-style toggle.
 * Off = matte; on = amber tint with an electric light lapping the outline (faster while a turbo
 * connect is in flight) and a bolt that flickers like a live wire. One tap toggles it.
 */
@Composable
fun TurboPill(
    active: Boolean,
    connecting: Boolean,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
) {
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        targetValue = if (active) TurboAmber.copy(alpha = 0.14f) else Design.surface,
        label = "turboTint",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) TurboAmber.copy(alpha = 0.55f) else Design.border,
        label = "turboBorder",
    )
    val boltAlpha = if (active) {
        rememberInfiniteTransition(label = "turboBolt").animateFloat(
            initialValue = if (connecting) 0.45f else 0.78f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(if (connecting) 420 else 1500, easing = FastOutSlowInEasing),
                RepeatMode.Reverse,
            ),
            label = "turboBoltA",
        )
    } else {
        remember { mutableStateOf(0.55f) }
    }
    Row(
        modifier = modifier
            .height((36 * scaleFactor).dp)
            .clip(RoundedCornerShape(50))
            .background(tint)
            .turboBorder(active = active, fast = connecting, color = TurboAmber)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            // Locked while the tunnel is live: the tap answers (haptic + a line) instead of vanishing.
            .lockedFeedback(locked = !enabled)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = (12 * scaleFactor).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((8 * scaleFactor).dp),
    ) {
        Box(
            modifier = Modifier
                .size((18 * scaleFactor).dp)
                .clip(CircleShape)
                .background(if (active) TurboAmber.copy(alpha = 0.22f) else Design.inset),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = null,
                tint = (if (active) TurboAmber else Design.secondaryText).copy(alpha = boltAlpha.value),
                modifier = Modifier.size((12 * scaleFactor).dp),
            )
        }
        Text(
            text = label,
            color = if (active) Design.white else Design.secondaryText.copy(alpha = if (enabled) 1f else 0.45f),
            fontSize = (11.5 * scaleFactor).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width((2 * scaleFactor).dp))
        TurboSwitch(active = active, enabled = enabled, scaleFactor = scaleFactor)
    }
}

/** The toggle inside the pill: track + knob that glides; matte when disabled. */
@Composable
private fun TurboSwitch(active: Boolean, enabled: Boolean, scaleFactor: Float) {
    val track: Dp = (30 * scaleFactor).dp
    val knob: Dp = (16 * scaleFactor).dp
    val trackColor by animateColorAsState(
        targetValue = if (active) TurboAmber else Design.trackIdle.copy(alpha = if (enabled) 1f else 0.6f),
        label = "turboTrack",
    )
    val knobX by animateDpAsState(
        targetValue = if (active) (track - knob - (2 * scaleFactor).dp) else (2 * scaleFactor).dp,
        animationSpec = tween(260),
        label = "turboKnob",
    )
    Box(
        modifier = Modifier
            .width(track)
            .height((20 * scaleFactor).dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobX)
                .size(knob)
                .clip(CircleShape)
                .background(Color.White)
                .turboGlow(active),
        )
    }
}

/**
 * Electric outline for a live turbo control: a short bright arc of light laps around the rounded
 * shape (faster while [fast]). One small gradient per frame, drawn after the content.
 */
fun Modifier.turboBorder(active: Boolean, fast: Boolean, color: Color): Modifier =
    composed {
        if (!active) return@composed Modifier
        val period = if (fast) 900 else 2200
        val t = rememberInfiniteTransition(label = "turboEdge")
        val a by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart),
            label = "turboEdgeA",
        )
        drawWithCache {
            val stroke = 1.6.dp.toPx()
            val corner = CornerRadius(size.height / 2f)
            val stops = mutableListOf<Pair<Float, Color>>()
            val steps = 24
            for (i in 0..steps) {
                val f = i.toFloat() / steps
                val d = minOf(abs(f - a), 1f - abs(f - a))
                val alpha = if (d < 0.14f) (1f - d / 0.14f) * 0.95f else 0f
                stops += f to color.copy(alpha = alpha)
            }
            val brush = Brush.sweepGradient(*stops.toTypedArray())
            onDrawWithContent {
                drawContent()
                drawRoundRect(brush = brush, cornerRadius = corner, style = Stroke(width = stroke))
            }
        }
    }

/** Soft glow behind an active knob (static; the pill's outline carries the motion). */
private fun Modifier.turboGlow(active: Boolean): Modifier = composed {
    if (!active) return@composed Modifier
    drawBehind {
        drawCircle(color = TurboAmber.copy(alpha = 0.35f), radius = size.minDimension * 0.9f)
    }
}
