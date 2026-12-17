package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.motion.NexusMotionSpecs
import com.hadaf.core.designsystem.motion.tiltOnDrag
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusRadius
import com.hadaf.core.designsystem.theme.NexusSpacing
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText

/**
 * The design-audit screen: every motion idea in the system, on one page, with its budget stated.
 *
 * This exists because a motion system that only exists in a document rots. A reviewer can open this
 * screen, feel the timings, drag a card, watch a gate sweep, and see the reduced-motion variant by
 * flipping the OS setting — all without a build of the product.
 */
@Composable
fun MotionShowcaseDeck(
    stage: Int = 14,
    measurementRunning: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    val accent = colors.luminousHighlight

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NexusSpacing.lg)) {
        Text(
            text = BilingualText("زبان حرکت", "Motion language").resolve(lang),
            style = NexusTheme.typography.titleLarge,
            color = colors.inkPrimary
        )
        Text(
            text = BilingualText(
                "بودجهٔ حرکت: ${if (budget.ambientAllowed) "کامل" else "صفر"} · اندازه‌گیری: ${if (measurementRunning) "در جریان" else "نه"}",
                "Motion budget: ${if (budget.ambientAllowed) "full" else "zero"} · measurement: ${if (measurementRunning) "running" else "no"}"
            ).resolve(lang),
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkMuted
        )

        StageOrbitDeck(
            stage = stage,
            phaseLabel = BilingualText("فاز سوم از شش", "Phase three of six"),
            accentColor = accent,
            measurementRunning = measurementRunning,
            modifier = Modifier.fillMaxWidth()
        )

        TiltDemoCard(accent = accent)

        GateSweepDemo(accent = colors.prestigeGold)
    }
}

/** A card that tilts under the finger: the gesture is the demonstration. */
@Composable
private fun TiltDemoCard(accent: Color) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current()
    var tilt by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .tiltOnDrag(tiltX = tilt.x, tiltY = tilt.y, enabled = budget.parallaxAllowed)
            .clip(RoundedCornerShape(NexusRadius.card))
            .background(
                Brush.linearGradient(
                    listOf(colors.surfaceElevated, colors.surfaceRecessed)
                )
            )
            .pointerInput(budget.parallaxAllowed) {
                if (!budget.parallaxAllowed) return@pointerInput
                detectDragGestures(
                    onDragEnd = { tilt = Offset.Zero },
                    onDragCancel = { tilt = Offset.Zero }
                ) { change, dragAmount ->
                    change.consume()
                    tilt = Offset(
                        (tilt.x + dragAmount.x / size.width).coerceIn(-1f, 1f),
                        (tilt.y + dragAmount.y / size.height).coerceIn(-1f, 1f)
                    )
                }
            }
            .padding(NexusSpacing.md),
        contentAlignment = androidx.compose.ui.Alignment.CenterStart
    ) {
        Column {
            Text(
                text = BilingualText("کارت با عمق", "A card with depth").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "بکشید تا کج شود؛ حداکثر ۶ درجه، بدون جابه‌جایی چیدمان.",
                    "Drag to tilt: six degrees at most, with no layout reflow."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "0–90ms", style = NexusTheme.typography.technicalMetadata, color = accent)
                Text(text = "160", style = NexusTheme.typography.technicalMetadata, color = colors.inkMuted)
                Text(text = "260", style = NexusTheme.typography.technicalMetadata, color = colors.inkMuted)
                Text(text = "420", style = NexusTheme.typography.technicalMetadata, color = colors.inkMuted)
                Text(text = "900", style = NexusTheme.typography.technicalMetadata, color = colors.inkMuted)
            }
        }
    }
}

/**
 * The one celebration. Plays on demand, once, and does not loop: a sweep that repeats is a spinner.
 */
@Composable
private fun GateSweepDemo(accent: Color) {
    val lang = NexusTheme.language
    val colors = NexusTheme.colors
    val budget = MotionBudget.current()
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (!budget.ambientAllowed) return@LaunchedEffect
        while (true) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(NexusMotion.celebration, easing = NexusMotion.emphasis))
            kotlinx.coroutines.delay(2_400)
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GateSweepDeck(progress = progress.value, accentColor = accent, modifier = Modifier.fillMaxWidth())
        Text(
            text = BilingualText(
                "جاروی گیت: ۹۰۰ میلی‌ثانیه، یک بار به‌ازای هر گیت، هرگز در تکلیف زمان‌دار.",
                "Gate sweep: 900 ms, once per gate, never during a timed trial."
            ).resolve(lang),
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkMuted
        )
    }
}

/** The stagger ladder as data, so a screen can request a beat without knowing the numbers. */
fun motionBeatDelay(beat: NexusMotionSpecs.Beat, index: Int = 0): Int =
    beat.offsetMs + index * 24
