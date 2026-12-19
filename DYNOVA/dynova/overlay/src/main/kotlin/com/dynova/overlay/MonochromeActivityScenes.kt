package com.dynova.overlay

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import com.dynova.designsystem.DynovaPalette
import kotlin.random.Random

private val SceneShape = RoundedCornerShape(16.dp)

/** Static sky geometry is cached; the only continuous work is a draw-phase lunar drift. */
@Composable
internal fun FocusMoonScene(active: Boolean, animate: Boolean) {
    val drift = if (active && animate) {
        rememberInfiniteTransition(label = "lunar drift").animateFloat(
            initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(7600), RepeatMode.Reverse), label = "moon offset"
        )
    } else null
    Spacer(Modifier.fillMaxWidth().height(116.dp).clip(SceneShape).drawWithCache {
        val rng = Random(47)
        val stars = List(42) { Offset(rng.nextFloat() * size.width, rng.nextFloat() * size.height * .76f) }
        val sky = Brush.verticalGradient(listOf(DynovaPalette.Obsidian, DynovaPalette.SmokedCarbon))
        val lunarRadius = size.height * .23f
        val lunarFill = Brush.radialGradient(
            colors = listOf(DynovaPalette.OpalMist, DynovaPalette.ChromeSilver, DynovaPalette.BrushedPewter),
            center = Offset(-lunarRadius * .32f, -lunarRadius * .32f), radius = lunarRadius * 1.4f
        )
        val ridges = listOf(.78f, .86f, .94f).mapIndexed { index, base ->
            Path().apply {
                moveTo(0f, size.height * base)
                cubicTo(size.width * .23f, size.height * (base - .32f + index * .04f), size.width * .57f,
                    size.height * (base + .20f), size.width, size.height * (base - .13f))
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        }
        val terrainColors = listOf(DynovaPalette.Gunmetal, DynovaPalette.Graphite, DynovaPalette.Obsidian)
        onDrawBehind {
            drawRect(sky)
            stars.forEachIndexed { index, star ->
                val radius = if (index % 9 == 0) 1.2.dp.toPx() else .55.dp.toPx()
                drawCircle(Color.White.copy(alpha = if (index % 9 == 0) .68f else .28f), radius, star)
            }
            translate(size.width * .56f + (drift?.value ?: 0f) * size.width * .035f, size.height * .41f) {
                drawCircle(lunarFill, lunarRadius, Offset.Zero, alpha = if (active) 1f else .56f)
                drawCircle(DynovaPalette.BrushedPewter.copy(alpha = .19f), lunarRadius * .16f, Offset(lunarRadius * .32f, lunarRadius * .18f))
                drawCircle(DynovaPalette.BrushedPewter.copy(alpha = .16f), lunarRadius * .10f, Offset(-lunarRadius * .24f, -lunarRadius * .34f))
            }
            ridges.forEachIndexed { index, ridge -> drawPath(ridge, terrainColors[index]) }
        }
    })
}

/** Finite, state-driven motion: no idle oscillator or work while motion is suppressed. */
@Composable
internal fun RingerGlassScene(position: Int, animate: Boolean) {
    val pose = animateFloatAsState(position.toFloat(), if (animate) tween(420) else snap(), label = "ringer glass pose")
    Spacer(Modifier.fillMaxWidth().height(96.dp).clip(SceneShape).drawWithCache {
        val background = Brush.verticalGradient(listOf(DynovaPalette.SmokedCarbon, DynovaPalette.AbsoluteBlack))
        val edge = Brush.verticalGradient(listOf(DynovaPalette.ChromeSilver, DynovaPalette.BrushedPewter))
        val surfaces = List(5) { i ->
            Path().apply {
                moveTo(-size.width * .25f, 0f)
                quadraticBezierTo(0f, -size.height * (.25f + i * .03f), size.width * .25f, 0f)
                quadraticBezierTo(0f, size.height * (.16f + i * .015f), -size.width * .25f, 0f)
                close()
            }
        }
        onDrawBehind {
            drawRect(background)
            val amount = pose.value.coerceIn(0f, 2f)
            surfaces.forEachIndexed { index, surface ->
                val offset = (index - 2) * amount
                translate(size.width * .5f + offset * size.width * .028f, size.height * .50f + offset * size.height * .062f) {
                    drawPath(surface, edge, alpha = .16f + index * .065f)
                    drawPath(surface, DynovaPalette.SatinSilver.copy(alpha = .22f), style = androidx.compose.ui.graphics.drawscope.Stroke(.65.dp.toPx()))
                }
            }
        }
    })
}

/** The display beam starts on the lens; its width selection is not hardware telemetry. */
@Composable
internal fun TorchProductScene(on: Boolean, level: Int, animate: Boolean) {
    val beam = animateFloatAsState(if (on) 1f else 0f, if (animate) tween(420) else snap(), label = "torch beam")
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().height(116.dp).clip(SceneShape).drawWithCache {
            val charcoal = Brush.verticalGradient(listOf(DynovaPalette.Obsidian, DynovaPalette.AbsoluteBlack))
            onDrawBehind { drawRect(charcoal) }
        }
    ) {
        val imageWidth = maxWidth * .72f
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.dynova_torch_industrial),
            contentDescription = null,
            modifier = Modifier.width(imageWidth).height(116.dp).align(AbsoluteAlignment.CenterLeft)
                .graphicsLayer { alpha = if (on) 1f else .72f },
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds
        )
        Spacer(Modifier.matchParentSize().drawWithCache {
            val start = size.width * .62f
            val origin = start
            val end = size.width
            val spread = size.height * (.14f + level.coerceIn(1, 3) * .065f)
            val middle = size.height * .50f
            val shape = Path().apply {
                moveTo(origin, middle - size.height * .11f)
                lineTo(end, middle - spread)
                lineTo(end, middle + spread)
                lineTo(origin, middle + size.height * .11f)
                close()
            }
            val light = Brush.horizontalGradient(listOf(Color.White.copy(alpha = .70f), Color.Transparent), startX = origin, endX = end)
            onDrawBehind { if (beam.value > 0f) drawPath(shape, light, alpha = beam.value) }
        })
    }
}

/** Cached call field follows the web's sweeping five-ridge composition. */
internal fun Modifier.callSignalField(tint: Color, ringing: Boolean, lightEnabled: Boolean): Modifier =
    if (!lightEnabled) this else drawWithCache {
        val ridges = List(5) { index ->
            val y = index * .045f
            Path().apply {
                moveTo(size.width * .04f, size.height * (.69f + y))
                cubicTo(size.width * .31f, size.height * (.94f + y), size.width * .46f,
                    size.height * (.37f + y), size.width * .61f, size.height * (.34f + y))
                cubicTo(size.width * .73f, size.height * (.17f + y), size.width * .86f,
                    size.height * (.12f + y), size.width * .99f, size.height * (.30f + y))
            }
        }
        val ink = Brush.horizontalGradient(listOf(Color.Transparent, tint.copy(alpha = if (ringing) .40f else .19f), Color.Transparent))
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(.9.dp.toPx())
        onDrawBehind { ridges.forEach { drawPath(it, ink, style = stroke) } }
    }
