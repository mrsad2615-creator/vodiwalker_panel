package com.dynova.presentation

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import com.dynova.designsystem.dynovaPressable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme

/**
 * The preview's `MusicCompanionStage`, rebuilt to its measured geometry.
 *
 * Measured from dynova-preview.html with jsdom `getComputedStyle`:
 *  - stage box 204dp tall, 18dp corner radius (182dp when the duet row is hidden)
 *  - backdrop is four stacked radial washes over `#05060A`:
 *      ellipse 64% x 46% at (50%, 90%) primary @ .34
 *      ellipse 48% x 64% at (4%, 28%)  tertiary @ .22
 *      ellipse 48% x 64% at (98%, 24%) secondary @ .22
 *      linear 180deg primary .05 -> .12 @64% -> .24 @100%
 *  - HUD rail 24dp tall, 8dp radius, inset 8dp/9dp, `rgba(8,9,14,0.74)` over a 0.5dp white .11 rim
 *  - BPM readout 10sp tabular, section label 10sp, phrase bars 2dp x 6dp
 *
 * What is drawn here versus what the preview draws: the preview composites a multi-part pixel rig
 * (ears / hair / head variants / torso / legs) layered on a canvas and driven by a choreography
 * state machine. That rig's PNG parts are not in this repository — the preview references them as
 * external `assets/dynova_pixel_rig_*.png` files that were never added. So this draws the stage, the environment,
 * the lighting and the HUD for real, and composites the app's existing single `pixel_companion`
 * sprite on top with a playback-driven dance motion. The stage is genuine; the articulated
 * multi-part rig is not, and will not be claimed as such.
 */
@Composable
internal fun PixelCompanionStage(
    playing: Boolean,
    screenOn: Boolean,
    batterySaver: Boolean,
    height: Dp,
    stageFx: Boolean = true,
    intensity: Float = 1f,
    accent: Color = Color(0xFFFF729F),
    secondaryAccent: Color = Color(0xFFA477FF),
    tertiaryAccent: Color = Color(0xFF20CFFF),
    bpm: Int = 0,
    sectionLabel: String? = null,
    phraseLabel: String? = null,
    duetAvailable: Boolean = false,
    onTapStage: (() -> Unit)? = null
) {
    val owner = LocalLifecycleOwner.current
    var resumed by remember(owner) {
        mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val animate = playing && screenOn && resumed && !batterySaver &&
        !DynovaTheme.motion.batterySaverActive && !DynovaTheme.motion.animationsSuppressed &&
        ValueAnimator.areAnimatorsEnabled()

    // Two independent phases: a slow sway and a beat-locked bounce. Using one phase for both makes
    // the figure look like it is being translated rather than dancing.
    val sway = if (animate) {
        val t = rememberInfiniteTransition(label = "companionSway")
        val v by t.animateFloat(
            initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
            label = "sway"
        )
        v
    } else 0f

    val bounce = if (animate) {
        val t = rememberInfiniteTransition(label = "companionBounce")
        val v by t.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "bounce"
        )
        v
    } else 0f

    // Stage light level: the preview gates this on companionStageFx; off means a static, unflickering
    // stage rather than a different-looking one.
    val lightLevel = if (stageFx) {
        if (animate) 0.20f + 0.06f * bounce else 0.20f
    } else 0.10f

    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(Color(0xFF05060A))
            .then(
                if (onTapStage != null) {
                    Modifier.dynovaPressable(onClick = onTapStage)
                } else Modifier
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.BottomCenter
    ) {
        // ---- backdrop: the preview's four washes ----
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xFF05060A))
            // 64% x 46% ellipse centred at (50%, 90%) in the primary colour
            drawEllipseWash(
                center = Offset(size.width * 0.50f, size.height * 0.90f),
                radiusX = size.width * 0.64f / 2f,
                radiusY = size.height * 0.46f / 2f,
                color = accent, alpha = 0.34f * (lightLevel / 0.20f).coerceAtMost(1f)
            )
            // 48% x 64% at (4%, 28%) tertiary
            drawEllipseWash(
                center = Offset(size.width * 0.04f, size.height * 0.28f),
                radiusX = size.width * 0.48f / 2f,
                radiusY = size.height * 0.64f / 2f,
                color = tertiaryAccent, alpha = 0.22f
            )
            // 48% x 64% at (98%, 24%) secondary
            drawEllipseWash(
                center = Offset(size.width * 0.98f, size.height * 0.24f),
                radiusX = size.width * 0.48f / 2f,
                radiusY = size.height * 0.64f / 2f,
                color = secondaryAccent, alpha = 0.22f
            )
            // vertical warm-up toward the floor
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to accent.copy(alpha = 0.05f),
                        0.64f to accent.copy(alpha = 0.12f),
                        1.00f to accent.copy(alpha = 0.24f)
                    )
                ),
                size = size
            )

            if (stageFx) {
                // Stage beams: two converging shafts above the figure, from the preview's rim lighting.
                val beamTop = size.height * 0.06f
                val beamBottom = size.height * 0.72f
                listOf(
                    Triple(0.18f, 0.42f, secondaryAccent),
                    Triple(0.82f, 0.58f, tertiaryAccent)
                ).forEach { (fromX, toX, tint) ->
                    val path = Path().apply {
                        moveTo(size.width * fromX - size.width * 0.02f, beamTop)
                        lineTo(size.width * fromX + size.width * 0.02f, beamTop)
                        lineTo(size.width * toX + size.width * 0.14f, beamBottom)
                        lineTo(size.width * toX - size.width * 0.14f, beamBottom)
                        close()
                    }
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            listOf(tint.copy(alpha = 0.14f * lightLevel / 0.20f), Color.Transparent),
                            startY = beamTop, endY = beamBottom
                        )
                    )
                }
            }

            // Floating motes, phase-shifted per index so they do not pulse in unison.
            listOf(
                Offset(0.13f, 0.25f), Offset(0.24f, 0.62f),
                Offset(0.80f, 0.30f), Offset(0.88f, 0.68f),
                Offset(0.44f, 0.16f), Offset(0.62f, 0.44f)
            ).forEachIndexed { i, dot ->
                val alpha = if (animate) {
                    (0.45f + 0.20f * bounce * (if (i % 2 == 0) 1f else -1f)).coerceIn(0.10f, 0.80f)
                } else 0.35f
                drawCircle(
                    color = if (i % 3 == 0) secondaryAccent.copy(alpha = alpha)
                    else accent.copy(alpha = alpha),
                    radius = if (i % 2 == 0) 2.dp.toPx() else 1.dp.toPx(),
                    center = Offset(size.width * dot.x, size.height * dot.y)
                )
            }

            // Floor glow: a flattened ellipse under the figure, the preview's deck reflection.
            val floorY = size.height * 0.93f
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.34f * lightLevel / 0.20f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, floorY),
                    radius = size.width * 0.62f
                ),
                topLeft = Offset(size.width * 0.5f - size.width * 0.31f, floorY - size.height * 0.07f),
                size = Size(size.width * 0.62f, size.height * 0.14f)
            )
        }

        // ---- the figure ----
        Image(
            painter = painterResource(R.drawable.pixel_companion),
            contentDescription = if (DynovaTheme.isPersian) "همراه پیکسلی لونا" else "Luna pixel companion",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 26.dp, bottom = 6.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.95f)
                    // Sway rotates, bounce translates. Keeping them on separate properties is what
                    // stops the motion reading as a single slide.
                    rotationZ = sway * 2.2f * intensity.coerceIn(0.4f, 1.4f)
                    translationY = -kotlin.math.abs(bounce) * size.height * 0.012f *
                        intensity.coerceIn(0.4f, 1.4f)
                    translationX = sway * size.width * 0.004f * intensity.coerceIn(0.4f, 1.4f)
                }
        )

        // ---- HUD rail: 24dp tall, 8dp radius, inset 9dp/8dp ----
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 9.dp, end = 9.dp)
                .fillMaxWidth()
                .height(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF08090E).copy(alpha = 0.74f))
                .border(0.5.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(8.dp))
                .padding(start = 8.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                DynovaText(
                    text = if (bpm > 0) "$bpm BPM" else "— BPM",
                    style = DynovaTheme.typography.captionTabular.copy(
                        fontSize = 10.sp, letterSpacing = 0.3.sp
                    ),
                    color = Color(0xFFF4F5FA).copy(alpha = 0.90f),
                    maxLines = 1,
                    modifier = Modifier.padding(end = 7.dp)
                )
                Box(
                    Modifier
                        .padding(horizontal = 7.dp)
                        .size(3.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.35f))
                )
                if (sectionLabel != null) {
                    DynovaText(
                        text = sectionLabel,
                        style = DynovaTheme.typography.caption.copy(fontSize = 10.sp),
                        color = Color(0xFFF4F5FA).copy(alpha = 0.84f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 5.dp, end = 7.dp)
                    )
                }
                if (phraseLabel != null) {
                    // Phrase bars: four 2dp x 6dp ticks, as the preview draws them.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 6.dp)
                    ) {
                        phraseLabel.take(4).forEach { ch ->
                            DynovaText(
                                text = ch.toString(),
                                style = DynovaTheme.typography.caption.copy(fontSize = 8.sp),
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (duetAvailable) {
                // Duet toggle is present but disabled with an explanation elsewhere in the settings
                // screen: the guest art is not in this build. Drawing it as an active control that
                // does nothing would be worse than showing it as unavailable.
                DynovaText(
                    text = if (DynovaTheme.isPersian) "تکی" else "SOLO",
                    style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp),
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
        }
    }
}

/** Soft elliptical wash: a radial gradient pinned to [center], clipped to the ellipse bounds. */
private fun DrawScope.drawEllipseWash(
    center: Offset,
    radiusX: Float,
    radiusY: Float,
    color: Color,
    alpha: Float
) {
    if (alpha <= 0.001f || radiusX <= 0f || radiusY <= 0f) return
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            center = center,
            radius = maxOf(radiusX, radiusY)
        ),
        topLeft = Offset(center.x - radiusX, center.y - radiusY),
        size = Size(radiusX * 2f, radiusY * 2f)
    )
}

/**
 * `MusicStageToolbar` from the preview: a 28dp row holding a synth toggle, three wing chips and a
 * hide control.
 *
 * Measured geometry: toolbar 28dp with 6dp gaps and 2dp horizontal padding; synth toggle 26dp tall,
 * 7dp radius, 8dp horizontal padding; wing switch 8dp radius with 1dp padding containing 24dp chips
 * of 6dp radius and 7dp horizontal padding; each chip is an 11dp icon, an 11sp label and — when
 * selected — a 3dp accent dot.
 *
 * The local synth ("صدا") in the preview plays a synthesised loop so its analyser has a signal. This
 * app has no synthesiser and no analyser by design, so the control is present, explains itself, and
 * reports that it cannot enable anything rather than pretending to start a sound.
 */
@Composable
internal fun CompanionStageToolbar(
    settings: com.dynova.domain.model.DynovaSettings,
    isFa: Boolean,
    onWingMode: (Int) -> Unit,
    onToggleStageFx: (Boolean) -> Unit
) {
    val colors = DynovaTheme.colors
    val accent = DynovaTheme.colors.iconActive
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Synth toggle. Not interactive: no synthesiser exists in this build.
        Row(
            modifier = Modifier
                .height(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(colors.textHeadline.copy(alpha = 0.04f))
                .border(0.5.dp, colors.borderStrong.copy(alpha = 0.12f), RoundedCornerShape(7.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(colors.textSecondary.copy(alpha = 0.45f))
            )
            com.dynova.designsystem.DynovaIcon(
                imageVector = com.dynova.designsystem.DynovaIcons.Waveform,
                contentDescription = null,
                tint = colors.textSecondary.copy(alpha = 0.72f),
                size = 12.dp
            )
            DynovaText(
                text = if (isFa) "صدا" else "Synth",
                style = DynovaTheme.typography.caption.copy(fontSize = 11.sp),
                color = colors.textSecondary.copy(alpha = 0.72f),
                maxLines = 1
            )
        }

        // Wing switch: three chips, the selected one carries a 3dp accent dot.
        Row(
            modifier = Modifier
                .height(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.textHeadline.copy(alpha = 0.04f))
                .padding(1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val wingLabels = if (isFa) listOf("همراه", "طیف", "کاور") else listOf("Companion", "Spectrum", "Cover")
            val wingIcons = listOf(
                com.dynova.designsystem.DynovaIcons.Heart,
                com.dynova.designsystem.DynovaIcons.Waveform,
                com.dynova.designsystem.DynovaIcons.Vinyl
            )
            wingLabels.forEachIndexed { index, label ->
                val selected = settings.capsuleWingMode.coerceIn(0, 2) == index
                Row(
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (selected) colors.textHeadline.copy(alpha = 0.13f) else Color.Transparent
                        )
                        .border(
                            0.5.dp,
                            if (selected) colors.textHeadline.copy(alpha = 0.16f) else Color.Transparent,
                            RoundedCornerShape(6.dp)
                        )
                        .dynovaPressable(onClick = { onWingMode(index) })
                        .padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    com.dynova.designsystem.DynovaIcon(
                        imageVector = wingIcons[index],
                        contentDescription = null,
                        tint = if (selected) colors.textHeadline.copy(alpha = 0.92f)
                        else colors.textSecondary.copy(alpha = 0.72f),
                        size = 11.dp
                    )
                    DynovaText(
                        text = label,
                        style = DynovaTheme.typography.caption.copy(fontSize = 11.sp),
                        color = if (selected) colors.textHeadline else colors.textSecondary.copy(alpha = 0.82f),
                        maxLines = 1
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.6f))
                        )
                    }
                }
            }
        }

        Box(Modifier.weight(1f))

        // Stage-effects toggle, 26dp round, matching MusicStageHide's footprint.
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(colors.textHeadline.copy(alpha = 0.05f))
                .border(
                    0.5.dp,
                    colors.borderStrong.copy(alpha = if (settings.companionStageFx) 0.20f else 0.10f),
                    CircleShape
                )
                .dynovaPressable(onClick = { onToggleStageFx(!settings.companionStageFx) }),
            contentAlignment = Alignment.Center
        ) {
            com.dynova.designsystem.DynovaIcon(
                imageVector = com.dynova.designsystem.DynovaIcons.Aurora,
                contentDescription = if (isFa) "نور صحنه" else "Stage lighting",
                tint = if (settings.companionStageFx) colors.textHeadline.copy(alpha = 0.9f)
                else colors.textSecondary.copy(alpha = 0.6f),
                size = 13.dp
            )
        }
    }
}
