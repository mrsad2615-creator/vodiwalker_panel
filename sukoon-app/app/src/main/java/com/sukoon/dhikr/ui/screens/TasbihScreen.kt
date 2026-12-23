package com.sukoon.dhikr.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.Motion
import com.sukoon.dhikr.core.MotionLevel
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.logic.CounterEvent
import com.sukoon.dhikr.render.Atmosphere
import com.sukoon.dhikr.render.BeadRenderer
import com.sukoon.dhikr.render.CelebrationBurst
import com.sukoon.dhikr.render.CounterDial
import com.sukoon.dhikr.render.ParticleField
import com.sukoon.dhikr.ui.TasbihUiState
import com.sukoon.dhikr.ui.TasbihViewModel
import com.sukoon.dhikr.ui.components.ConfirmDialog
import com.sukoon.dhikr.ui.components.GhostButton
import com.sukoon.dhikr.ui.components.PrimaryButton
import kotlin.math.min

/**
 * The SUKOON flagship screen: an interactive luminous tasbih.
 *
 * Composition:
 *  - deep atmosphere with drifting cosmic dust
 *  - a curved strand of dimensional pearls
 *  - a premium central counter with a living progress ring
 *  - tasteful celebration when a target completes
 */
@Composable
fun TasbihScreen(
    viewModel: TasbihViewModel,
    motionLevel: MotionLevel,
    beadStyle: com.sukoon.dhikr.core.BeadStyle,
    onChooseDhikr: () -> Unit,
    onCustomize: () -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val state by viewModel.state.collectAsState()

    var showResetDialog by remember { mutableStateOf(false) }
    var showComplete by remember { mutableStateOf(false) }

    // Celebration triggers on TargetReached.
    LaunchedEffect(state.eventSeq) {
        when (state.lastEvent) {
            is CounterEvent.TargetReached -> showComplete = true
            else -> Unit
        }
    }

    // Hardware volume keys count while the tasbih is on screen.
    androidx.compose.runtime.DisposableEffect(viewModel) {
        com.sukoon.dhikr.MainActivity.hardwareCountHandler =
            object : com.sukoon.dhikr.HardwareCountHandler {
                override fun onCount() = viewModel.increment()
                override fun onUndo() = viewModel.undo()
            }
        onDispose {
            com.sukoon.dhikr.MainActivity.hardwareCountHandler = null
        }
    }

    // Animations
    val swing = remember { Animatable(0f) }
    val pulse = remember { Animatable(0f) }
    val burst = remember { CelebrationBurst() }
    val particles = remember { ParticleField() }
    val reduced = motionLevel == MotionLevel.REDUCED
    val subtle = motionLevel == MotionLevel.SUBTLE

    // Count feedback: strand swing + light pulse + dust impulse.
    LaunchedEffect(state.count) {
        if (!reduced) {
            swing.animateTo(
                swing.value + 1f,
                tween(if (subtle) Motion.fast else Motion.base),
            )
            pulse.animateTo(0f, tween(if (subtle) Motion.fast else Motion.slow)) {
                // animate from 1 to 0
            }
        }
    }

    LaunchedEffect(state.eventSeq) {
        if (state.lastEvent is CounterEvent.TargetReached && !reduced) {
            burst.fire()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ————— background atmosphere —————
        Canvas(Modifier.fillMaxSize()) {
            with(Atmosphere) {
                drawSky()
                drawPetrolPool(size.height * 0.72f)
                drawWarmCore(
                    center = Offset(size.width / 2f, size.height * 0.42f),
                    radius = size.width * 0.72f,
                    intensity = 0.8f + state.roundProgress * 0.5f,
                )
                drawStars(twinkle = if (reduced) 0f else swing.value * 0.13f)
                drawVignette()
            }
            with(particles) {
                draw(timeSec = swing.value * 0.05f, motionReduced = reduced)
            }
        }

        // Frame loop: particle drift + burst physics.
        FrameLoop(
            onFrame = { dtMs ->
                if (!reduced) particles.tick(dtMs)
                burst.tick(dtMs)
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            viewModel.increment()
                            if (!reduced) {
                                particles.impulse(Offset(it.x, it.y), 0.5f)
                            }
                        },
                        onLongPress = { showResetDialog = true },
                    )
                }
                .padding(Spacing.lg),
        ) {
            // ————— dhikr header —————
            Spacer(Modifier.height(Spacing.lg))
            Text(
                state.dhikr?.arabic ?: strings.chooseDhikr,
                color = surfaces.accentBright,
                fontFamily = SukoonType.Arabic,
                fontWeight = FontWeight.Bold,
                fontSize = if (state.dhikr == null) 22.sp else 30.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                lineHeight = 46.sp,
            )
            if (state.dhikr != null) {
                Text(
                    state.dhikr!!.translationFa,
                    color = surfaces.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(Spacing.sm))

            // ————— bead strand + counter —————
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.42f
                    val material = BeadRenderer.material(beadStyle)

                    val arc = BeadRenderer.ArcGeometry(
                        center = Offset(cx, cy),
                        radiusX = size.width * 0.46f,
                        radiusY = size.height * 0.30f,
                        startAngleRad = Math.PI.toFloat() * 1.12f,
                        sweepRad = Math.PI.toFloat() * 0.76f,
                    )
                    with(BeadRenderer) {
                        drawStrand(arc, material.rim.copy(alpha = 0.5f))
                    }

                    val total = 15
                    val activeIndex =
                        if (state.target != null && state.target!! > 0 && state.roundProgress > 0f) {
                            (state.roundProgress * (total - 1)).toInt().coerceIn(0, total - 1)
                        } else {
                            (state.count % total)
                        }
                    for (i in 0 until total) {
                        val center = BeadRenderer.beadCenter(arc, i, total, swing.value * 0.12f)
                        val depth = BeadRenderer.depthScale(i, total)
                        val radius = size.width * 0.033f * depth
                        val isActive = i == activeIndex
                        val glow = when {
                            isActive && !reduced -> 0.85f + 0.15f * min(1f, state.roundProgress * 2f)
                            isActive -> 0.4f
                            else -> 0f
                        }
                        with(BeadRenderer) {
                            drawBead(center, radius, material, glow, isActive)
                        }
                    }

                    // ————— central counter dial —————
                    val dialRadius = size.width * 0.205f
                    val dialCenter = Offset(cx, cy)
                    with(CounterDial) {
                        drawRing(
                            center = dialCenter,
                            radius = dialRadius,
                            progress = state.roundProgress,
                            accent = surfaces.accent,
                            base = Color(0xFF223038),
                            glowBoost = if (state.isComplete) 0.4f else 0f,
                        )
                    }

                    if (burst.isActive) {
                        with(burst) {
                            draw(dialCenter, dialRadius * 0.2f, surfaces.accentBright)
                        }
                    }
                }

                // Center text stack over the dial
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatCount(state.count),
                        color = surfaces.accentBright,
                        fontFamily = SukoonType.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 64.sp,
                        lineHeight = 66.sp,
                    )
                    if (state.target != null) {
                        Text(
                            "${strings.targetLabel} ${state.target}",
                            color = surfaces.textFaint,
                            fontFamily = SukoonType.Body,
                            fontSize = 12.sp,
                        )
                        if (state.roundsPlanned > 1) {
                            Text(
                                strings.roundsOf
                                    .replace("{n}", (state.roundsCompleted + 1).coerceAtMost(state.roundsPlanned).toString())
                                    .replace("{total}", state.roundsPlanned.toString()),
                                color = surfaces.textMuted,
                                fontFamily = SukoonType.Body,
                                fontSize = 12.sp,
                            )
                        }
                    } else {
                        Text(
                            strings.freeCounting,
                            color = surfaces.textFaint,
                            fontFamily = SukoonType.Body,
                            fontSize = 12.sp,
                        )
                    }
                }

                // Restored-session notice
                if (state.restoredNotice) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(surfaces.accent.copy(alpha = 0.16f))
                            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    ) {
                        Text(
                            strings.sessionRestored,
                            color = surfaces.accentBright,
                            fontFamily = SukoonType.Body,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            // ————— hint —————
            Text(
                strings.tapToCount,
                color = surfaces.textFaint,
                fontFamily = SukoonType.Body,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(Spacing.md))

            // ————— controls —————
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GhostButton(strings.undo, enabled = state.canUndo, onClick = { viewModel.undo() })
                GhostButton(strings.reset, tint = surfaces.danger, onClick = { showResetDialog = true })
                PrimaryButton(strings.chooseDhikr, onClick = onChooseDhikr)
                GhostButton(strings.customize, onClick = onCustomize)
            }
            Spacer(Modifier.height(Spacing.sm))
        }
    }

    if (showResetDialog) {
        ConfirmDialog(
            title = strings.resetConfirmTitle,
            body = strings.resetConfirmBody,
            confirmText = strings.reset,
            cancelText = strings.cancel,
            onConfirm = { viewModel.reset() },
            onDismiss = { showResetDialog = false },
        )
    }

    if (showComplete) {
        TargetReachedDialog(
            title = strings.targetReachedTitle,
            body = strings.targetReachedBody,
            closeText = strings.close,
            onDismiss = { showComplete = false },
        )
    }
}

@Composable
private fun TargetReachedDialog(
    title: String,
    body: String,
    closeText: String,
    onDismiss: () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(surfaces.elevated, surfaces.deep)
                    )
                )
                .padding(Spacing.xl),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(Radius.pill))
                        .background(surfaces.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(44.dp)) {
                        val r = size.minDimension / 2f
                        drawGlowCentered(r, surfaces.accentBright)
                    }
                }
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    title,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Body,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    body,
                    color = surfaces.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                )
                Spacer(Modifier.height(Spacing.xl))
                PrimaryButton(closeText, onClick = onDismiss)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlowCentered(r: Float, color: Color) {
    drawCircle(color.copy(alpha = 0.35f), r, Offset(size.width / 2f, size.height / 2f))
    drawCircle(
        color.copy(alpha = 0.85f), r * 0.62f, Offset(size.width / 2f, size.height / 2f),
        style = Stroke(width = r * 0.14f, cap = StrokeCap.Round),
    )
    drawCircle(Color(0xFFFFF3DC), r * 0.16f, Offset(size.width / 2f, size.height / 2f))
}

/** Drives frame-time simulation for particles and celebration physics. */
@Composable
private fun FrameLoop(onFrame: (dtMs: Float) -> Unit) {
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    onFrame(((now - last) / 1_000_000f).coerceIn(4f, 48f))
                }
                last = now
            }
        }
    }
}

private fun formatCount(n: Int): String = n.toString()
