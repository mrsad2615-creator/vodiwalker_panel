package com.dynova.presentation

import android.animation.ValueAnimator
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dynova.designsystem.DynovaTheme

/** A local sprite responding to playback state. Motion is decorative, not beat analysis. */
@Composable
internal fun PixelCompanionStage(playing: Boolean, screenOn: Boolean, batterySaver: Boolean, height: Dp,
    stageFx: Boolean = true, intensity: Float = 1f, accent: Color = Color(0xFFFF729F)) {
    val owner = LocalLifecycleOwner.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ -> resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val animate = playing && screenOn && resumed && !batterySaver &&
        !DynovaTheme.motion.batterySaverActive && !DynovaTheme.motion.animationsSuppressed && ValueAnimator.areAnimatorsEnabled()
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "pixelCompanion")
        val value by transition.animateFloat(-1f, 1f,
            infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "dance")
        value
    } else 0f
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().height(height).clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF0B0A13), Color(0xFF251324), Color(0xFF08080D))))
        .border(0.5.dp, Color.White.copy(alpha = .12f), shape), contentAlignment = Alignment.BottomCenter) {
        if (stageFx) Canvas(Modifier.fillMaxSize()) {
            val glow = if (animate) .22f + .05f * phase else .22f
            drawCircle(brush = Brush.radialGradient(listOf(accent.copy(alpha = glow), Color.Transparent),
                center = Offset(size.width * .5f, size.height * .92f), radius = size.width * .65f),
                radius = size.width * .65f, center = Offset(size.width * .5f, size.height * .92f))
            listOf(Offset(.13f, .25f), Offset(.24f, .62f), Offset(.8f, .3f), Offset(.88f, .68f)).forEachIndexed { i, dot ->
                val alpha = if (animate) (.45f + .2f * phase * (if (i % 2 == 0) 1f else -1f)).coerceIn(.1f, .8f) else .35f
                drawCircle(accent.copy(alpha = alpha), radius = if (i % 2 == 0) 2.dp.toPx() else 1.dp.toPx(),
                    center = Offset(size.width * dot.x, size.height * dot.y))
            }
        }
        Image(painter = painterResource(R.drawable.pixel_companion),
            contentDescription = if (DynovaTheme.isPersian) "همراه پیکسلی لونا" else "Luna pixel companion",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(vertical = 8.dp).graphicsLayer {
                transformOrigin = TransformOrigin(.5f, .95f)
                rotationZ = phase * 2.2f * intensity.coerceIn(.4f, 1.4f)
                translationY = -kotlin.math.abs(phase) * size.height * .012f * intensity.coerceIn(.4f, 1.4f)
            })
    }
}
