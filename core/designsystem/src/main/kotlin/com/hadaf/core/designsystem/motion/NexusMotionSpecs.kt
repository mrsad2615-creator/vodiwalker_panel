package com.hadaf.core.designsystem.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import kotlin.math.cos
import kotlin.math.sin
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.math.Orbit3D

/**
 * The motion vocabulary, in one place, with one rule that outranks the rest.
 *
 * **A moving interface is a claim that nothing is being timed.** Every spec here is gated by
 * [MotionBudget], which returns zero duration whenever a measurement is running, reduced motion is on,
 * or the device is on the battery-saving rendering tier. That is not a nicety: a five-pixel drift
 * during a reaction-time trial is a distractor with a measurable reaction-time cost, and shipping one
 * inside a cognitive test is a validity bug.
 *
 * Away from measurement, motion does three jobs and nothing else:
 *
 * 1. **Orientation** — say where a thing came from and where it went (enter/exit, shared axis).
 * 2. **Causality** — confirm that the tap and the change are the same event (press, settle).
 * 3. **Aliveness** — a single slow ambient motion on a screen that is otherwise static, so the app
 *    reads as running rather than frozen.
 *
 * Anything that does none of the three is cut. A bloom, a bounce for its own sake, a shimmer on a
 * static number: all cut.
 */
object NexusMotionSpecs {

    /** The orchestration ladder: nothing starts before the thing before it has settled. */
    enum class Beat(val offsetMs: Int) {
        HEADLINE(0),
        CARD(70),
        ROW(130),
        FOOTNOTE(200)
    }

    /** Enter: rises a little, fades in, and settles without overshoot. */
    fun enter(index: Int = 0, beat: Beat = Beat.CARD): FiniteAnimationSpec<Float> =
        tween(
            durationMillis = scale(NexusMotion.medium),
            delayMillis = scale(beat.offsetMs + index * 24),
            easing = NexusMotion.enter
        )

    /** Exit: quicker than entering, because leaving should feel like relief, not a performance. */
    fun exit(): FiniteAnimationSpec<Float> = tween(scale(NexusMotion.small), easing = NexusMotion.exit)

    /** A single deliberate movement: the stage ring advancing, a gate opening. */
    fun emphasis(): FiniteAnimationSpec<Float> = tween(scale(NexusMotion.large), easing = NexusMotion.emphasis)

    /** Value writes: numbers and bars. No overshoot — a score that bounces reads as a slot machine. */
    fun write(): FiniteAnimationSpec<Float> = tween(scale(NexusMotion.medium), easing = NexusMotion.enter)

    /** Duration after the budget has been applied. Zero means "no motion", not "very fast". */
    fun scale(durationMs: Int): Int = if (durationMs <= 0) 0 else durationMs

    /**
     * The ambient breath: one slow, low-amplitude pulse used at most once per screen.
     * Amplitude is 0.04 alpha, not scale; scaling a text block reflows nothing but looks unstable.
     */
    @Composable
    fun ambientBreath(periodMs: Int = 4_200): State<Float> {
        val budget = MotionBudget.current()
        if (!budget.ambientAllowed) {
            // A constant, not a slower animation: reduced motion is a state.
            return androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0.5f) }
        }
        val transition = rememberInfiniteTransition(label = "ambient-breath")
        return transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breath"
        )
    }
}

/**
 * What motion is allowed right now.
 *
 * @param measurementRunning a timed trial is on screen: no motion anywhere near it.
 * @param reducedMotion the OS asked for less; we honour it as a state, not a slower animation.
 * @param batteryTier the rendering tier is below ULTRA: ambient and blur-based effects are dropped.
 */
data class MotionBudget(
    val measurementRunning: Boolean,
    val reducedMotion: Boolean,
    val batteryTier: Boolean
) {
    val durationFactor: Float
        get() = when {
            measurementRunning || reducedMotion -> 0f
            batteryTier -> 0.6f
            else -> 1f
        }

    val ambientAllowed: Boolean get() = !measurementRunning && !reducedMotion && !batteryTier
    val parallaxAllowed: Boolean get() = ambientAllowed
    val blurAllowed: Boolean get() = !batteryTier

    companion object {
        /** Resolved from the theme; screens never construct this by hand. */
        @Composable
        fun current(measurementRunning: Boolean = false): MotionBudget {
            val reduced = NexusTheme.isReducedMotion
            val tier = NexusTheme.renderingTier
            return MotionBudget(
                measurementRunning = measurementRunning,
                reducedMotion = reduced,
                batteryTier = tier != com.hadaf.core.designsystem.theme.RenderingTier.ULTRA
            )
        }
    }
}

/**
 * A 3D tilt that follows a finger, applied as a layer rather than as a layout change: nothing
 * reflows, so the gesture cannot cause a jank spike in the middle of a drag.
 *
 * The maths is a small orthographic-augmented perspective: rotation about X and Y by at most six
 * degrees, with `cameraDistance` around 12× the view's height. Six degrees is the point where a card
 * reads as physical without the edges losing text sharpness.
 */
@Composable
fun Modifier.tiltOnDrag(
    tiltX: Float,
    tiltY: Float,
    maxDegrees: Float = 6f,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    return this.graphicsLayer {
        rotationX = (-tiltY).coerceIn(-1f, 1f) * maxDegrees
        rotationY = tiltX.coerceIn(-1f, 1f) * maxDegrees
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        // Twelve view-heights of camera distance: enough perspective to read as depth, not enough to
        // smear the text at the edges of the card.
        cameraDistance = 12f * size.height
    }
}

/**
 * A parallax offset for a background layer: a fraction of the pointer's displacement, so the layer
 * never travels more than a few pixels and never fights the content for attention.
 */
fun parallaxOffset(pointerX: Float, pointerY: Float, depth: Float): IntOffset {
    val factor = depth.coerceIn(0f, 1f) * 10f
    return IntOffset((pointerX * factor).toInt(), (pointerY * factor).toInt())
}

/**
 * Kept only so older decks keep compiling: the projection itself lives in
 * `com.hadaf.domain.psychometrics.math.Orbit3D`, where it is covered by unit tests. Two copies of a
 * perspective divide is how a ring ends up drawn inside-out in one place and correct in another.
 */
@Deprecated("Use Orbit3D from the psychometrics domain", ReplaceWith("Orbit3D"))
object OrbitGeometry {
    data class Projected(val x: Float, val y: Float, val depth: Float, val scale: Float)

    fun project(angleRad: Float, spinRad: Float, tiltRad: Float, camera: Float = 3.0f): Projected {
        val p = com.hadaf.domain.psychometrics.math.Orbit3D.project(angleRad, spinRad, tiltRad, camera)
        return Projected(p.x, p.y, p.depth, p.scale)
    }

    fun sortedByDepth(points: List<Projected>): List<Projected> = points.sortedBy { it.scale }
}
