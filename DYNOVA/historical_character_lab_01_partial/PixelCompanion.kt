package com.dynova.overlay

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.dynova.designsystem.R
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.IslandActivity

/** A 2D sprite approximation. The music state controls the dance; no beat or audio PCM is read. */
enum class PixelMood { IDLE, MUSIC, ALERT, TIMER, POWER, OTHER }
fun pixelMood(activity: IslandActivity?): PixelMood = when (activity) {
    is IslandActivity.Music -> if (activity.isPlaying) PixelMood.MUSIC else PixelMood.IDLE
    is IslandActivity.Call, is IslandActivity.Notification -> PixelMood.ALERT
    is IslandActivity.Timer -> PixelMood.TIMER
    is IslandActivity.Battery -> PixelMood.POWER
    is IslandActivity.Connectivity -> PixelMood.OTHER
    null -> PixelMood.IDLE
}

/** Render a separately cropped face in the island and a layered full-body preview at home. */
@Composable
fun PixelCompanion(modifier: Modifier = Modifier, mood: PixelMood = PixelMood.IDLE,
    animate: Boolean = true, compact: Boolean = false) {
    // Do not start a continuous animation while reduced motion or screen-off is active.
    val phase: Float = if (animate) {
        val transition = rememberInfiniteTransition(label = "companionDance")
        val value by transition.animateFloat(initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(if (mood == PixelMood.MUSIC) 650 else 1800,
                easing = LinearEasing), repeatMode = RepeatMode.Reverse), label = "companionPhase")
        value
    } else 0f
    val amount = when (mood) { PixelMood.MUSIC -> 1f; PixelMood.ALERT -> .38f;
        PixelMood.TIMER -> .20f; PixelMood.POWER -> .26f; PixelMood.OTHER -> .22f; PixelMood.IDLE -> .16f }
    val accent = when (mood) { PixelMood.MUSIC -> DynovaIslandSignals.Rose; PixelMood.ALERT -> DynovaIslandSignals.Coral;
        PixelMood.TIMER -> DynovaIslandSignals.Amber; PixelMood.POWER -> DynovaIslandSignals.Emerald;
        else -> DynovaIslandSignals.Rose }
    Box(modifier.testTag(if (compact) "pixel_companion_compact" else "pixel_companion_preview")
        .clip(RoundedCornerShape(18))
        .background(Brush.radialGradient(listOf(accent.copy(alpha = .19f), DynovaTheme.colors.surfaceBase, DynovaTheme.colors.capsuleBase))),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val glow = if (animate) (.35f + (phase + 1f) * .18f) else .32f
            val dots = listOf(Offset(.17f, .19f), Offset(.78f, .24f), Offset(.13f, .66f), Offset(.84f, .71f))
            dots.forEachIndexed { i, p ->
                drawCircle(accent.copy(alpha = glow * if (i % 2 == 0) 1f else .65f),
                    radius = size.minDimension * if (i == 0) .012f else .007f,
                    center = Offset(size.width * p.x, size.height * p.y))
            }
        }
        if (compact) {
            Image(painterResource(R.drawable.dynova_pixel_face), contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    rotationZ = phase * amount * 3f
                    translationX = size.width * phase * amount * .025f
                }, contentScale = ContentScale.Fit)
        } else {
            Image(painterResource(R.drawable.dynova_pixel_lower), contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(.5f, .55f)
                    rotationZ = -phase * amount * 2.0f
                    translationX = size.width * phase * amount * .015f
                }, contentScale = ContentScale.Fit)
            Image(painterResource(R.drawable.dynova_pixel_upper), contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(.5f, .55f)
                    rotationZ = phase * amount * 3.5f
                    translationX = size.width * phase * amount * .02f
                    translationY = -kotlin.math.abs(phase) * amount * size.height * .008f
                }, contentScale = ContentScale.Fit)
        }
    }
}
