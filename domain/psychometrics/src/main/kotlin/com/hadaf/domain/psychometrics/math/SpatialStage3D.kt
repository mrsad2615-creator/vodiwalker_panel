package com.hadaf.domain.psychometrics.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry and timing for a spatial (3-D) deck of cards.
 *
 * Everything the interface needs to place a card in perspective, to know how strongly it is in focus,
 * to pick the card a flick is aimed at, and to integrate a spring, lives here rather than in a
 * composable — because all of it is testable, and none of it is.
 *
 * The rules encoded below are the ones this project keeps re-learning, so they are written down:
 *
 * 1. **Depth has exactly three cues that survive a flat screen**: size, vertical position and
 *    occlusion. Light, blur and shadow are decoration; they must never be the only thing that says
 *    "nearer". ([arcPoses] returns size and alpha from the same depth value, so they cannot disagree.)
 * 2. **A spring that may overshoot must never drive opacity.** An underdamped curve drives alpha past
 *    1.0 and the interface shimmers at the settle (Makiola, 2026). [springStep] is used for position
 *    only; alpha follows [alphaForDepth], a monotone function of depth.
 * 3. **Sustained oscillation near 0.2 Hz is a comfort hazard**, not a mood (Apple HIG). The ambient
 *    breath is therefore capped at [MIN_AMBIENT_BREATH_MS]; see [isComfortableOscillation].
 * 4. **A flick aims at where the finger was going**, not at the nearest card to where it stopped
 *    (Kowalski; Apple's projection function). See [snapTarget].
 *
 * Sources
 * - Material Design 3, *Motion — specs* (spring physics: damping ratio and stiffness; spatial versus
 *   effects springs; expressive and standard schemes).
 * - Makiola, J.-L. (2026). *What Material 3 Expressive actually changes in Compose* — an underdamped
 *   spatial spring driving a fade makes the settle shimmer; effects springs are critically damped.
 * - Apple, *Human Interface Guidelines — Motion*: avoid sustained oscillation around 0.2 Hz, keep
 *   motion out of the periphery, let people cancel motion.
 * - Kowalski, E. (2026). *Interruptible UI* / *Apple design notes*: animate from the current value,
 *   hand the gesture's velocity to the spring, project before snapping.
 * - Willenskomer, I. (2017). *The UX in Motion Manifesto*: offset and delay, dimensionality, dolly and
 *   zoom — the vocabulary this file implements.
 */
object SpatialStage3D {

    /** Compose's `graphicsLayer` speaks degrees; the maths prefers radians. */
    const val DEGREES_PER_RADIAN: Float = 57.29578f

    /**
     * Move the focus one card, without wrapping and without leaving the deck.
     *
     * A deck that wraps from the last card to the first tells a keyboard user they have arrived back
     * at the beginning when they have in fact gone past the end; a deck that runs off the end silently
     * swallows the key. Both are worse than a key that simply does nothing at the end.
     */
    fun stepFocus(current: Int, delta: Int, count: Int): Int {
        if (count <= 0) return 0
        return (current + delta).coerceIn(0, count - 1)
    }

    /** True when the card a key press would land on is a different card from the current one. */
    fun focusMoves(current: Int, delta: Int, count: Int): Boolean =
        count > 0 && stepFocus(current, delta, count) != current.coerceIn(0, count - 1)

    /**
     * Apple's HIG names 0.2 Hz (one oscillation per five seconds) as the frequency people are most
     * sensitive to. A "breathing" glow slower than this is fine; one inside the band is not.
     */
    const val UNCOMFORTABLE_PERIOD_MS: Int = 5_000

    /** Everything ambient is at least this slow: ~0.16 Hz, below the sensitive band. */
    const val MIN_AMBIENT_BREATH_MS: Int = 6_400

    /** One projected card-centre on screen, in card-width units. */
    data class Projected(val x: Float, val y: Float, val depth: Float, val scale: Float)

    /**
     * A card's full placement.
     *
     * @param depth 0 for the furthest card, 1 for the nearest — normalised so a renderer can
     *   feed it into any depth ramp without knowing the camera distance.
     * @param focusWeight 1 when this card is the focus, decaying with index distance. Drives scale
     *   emphasis and the sheen, never opacity of the card's contents.
     */
    data class Pose(
        val index: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val scale: Float,
        val rotationYDeg: Float,
        val rotationXDeg: Float,
        val alpha: Float,
        val depth: Float,
        val focusWeight: Float
    )

    /**
     * Pinhole projection of a point in front of the camera.
     *
     * The camera sits at `z = camera` on the +Z axis looking towards −Z, which matches Compose's
     * `graphicsLayer(cameraDistance)` convention: a larger z is nearer, so it must project larger.
     */
    fun project(x: Float, y: Float, z: Float, camera: Float = 3.4f): Projected {
        val denominator = (camera - z).coerceAtLeast(0.12f)
        val scale = camera / denominator
        return Projected(x = x * scale, y = y * scale, depth = z, scale = scale)
    }

    /**
     * Lay [count] cards on a shallow arc around the camera.
     *
     * @param yawDeg how far the whole arc has been spun; a flick changes this, and the cards then
     *   travel around the arc rather than sliding sideways — that is the "dimensionality" of the
     *   motion, and it is the reason the deck does not read as a flat carousel.
     * @param spreadDeg angular distance between neighbouring cards. 34° keeps five cards visible
     *   with the outer two turned away far enough to read as "there is more deck".
     * @param focusIndex the card that is conceptually in front. Used only for [focusWeight], so a
     *   card can be emphasised before the spin has finished — the emphasis leads, the position
     *   follows, which is what makes the transition feel intentional rather than mechanical.
     */
    /**
     * A long lens, on purpose. At a short camera distance (3.4, the orb's value) the outer cards of a
     * five-card arc are almost entirely swallowed by their inner neighbours: the neighbour is 40%
     * nearer, so it is 40% wider, and the pitch is barely wider still. Backing the camera off to ~7.6
     * keeps enough size difference to read as depth while letting every card keep a visible edge —
     * "there are five of these" has to be legible before it is physical.
     */
    fun arcPoses(
        count: Int,
        yawDeg: Float,
        spreadDeg: Float = 30f,
        radius: Float = 1.15f,
        camera: Float = 7.6f,
        focusIndex: Int = 0,
        tiltDeg: Float = 4.5f
    ): List<Pose> {
        if (count <= 0) return emptyList()
        val mid = (count - 1) * 0.5f
        val coarse = (0 until count).map { index ->
            val angleRad = (yawDeg + (index - mid) * spreadDeg) / DEGREES_PER_RADIAN
            val x = sin(angleRad) * radius
            val z = cos(angleRad) * radius
            val projected = project(x, 0f, z, camera)
            Pose(
                index = index,
                x = projected.x,
                y = 0f,
                z = z,
                scale = projected.scale,
                // A card on the arc faces the camera; the further it is turned, the more its own
                // face reads as a plane seen edge-on — which is the cue that sells the arc.
                rotationYDeg = -angleRad * DEGREES_PER_RADIAN,
                rotationXDeg = -tiltDeg,
                alpha = 0f,
                depth = 0f,
                focusWeight = 0f
            )
        }
        val depths = coarse.map { it.z }
        val minDepth = depths.min()
        val maxDepth = depths.max()
        val span = (maxDepth - minDepth).coerceAtLeast(1e-4f)
        return coarse.map { pose ->
            val depth01 = (pose.z - minDepth) / span
            pose.copy(
                depth = depth01,
                // Alpha is a monotone function of depth, never of a spring: see rule 2 at the top.
                alpha = alphaForDepth(depth01),
                focusWeight = focusWeight(pose.index, focusIndex, count)
            )
        }
    }

    /**
     * Depth → opacity.
     *
     * The far end is not invisible (0.34) because a card that has faded out reads as "unavailable";
     * the far end is merely *further*. Nothing here may overshoot 1.0.
     */
    fun alphaForDepth(depth01: Float): Float = 0.34f + 0.66f * depth01.coerceIn(0f, 1f)

    /**
     * How strongly a card is "the one". Exponential decay with a half-life of roughly one card, so
     * the neighbouring card keeps about a third of the emphasis and the card after that almost none.
     */
    fun focusWeight(index: Int, focusIndex: Int, count: Int): Float {
        if (count <= 0) return 0f
        val distance = abs(index - focusIndex.coerceIn(0, count - 1))
        return exp(-distance / 1.4f)
    }

    /** Far to near, so a renderer can draw without sorting again. */
    fun painterOrder(poses: List<Pose>): List<Pose> = poses.sortedBy { it.depth }

    /**
     * Which card a flick is aimed at.
     *
     * @param velocityCardsPerSecond the drag velocity in card widths per second, positive to the
     *   right. A release at 3 cards/s should throw past the immediate neighbour even if the finger
     *   only moved a fifth of a card — that is the whole point of projecting.
     * @param deceleration the projection constant; 0.998 is a normal scroll feel, 0.99 is snappier
     *   (Apple's *Designing Fluid Interfaces* sample).
     */
    fun snapTarget(
        currentIndex: Int,
        velocityCardsPerSecond: Float,
        count: Int,
        deceleration: Double = 0.998
    ): Int {
        if (count <= 0) return 0
        val projection = (velocityCardsPerSecond / 1000.0) * deceleration / (1.0 - deceleration)
        val projected = currentIndex + projection.toFloat()
        return projected.toInt().coerceIn(0, count - 1)
    }

    /**
     * One step of a damped harmonic oscillator, semi-implicit Euler.
     *
     * @param stiffness k, @param dampingRatio ζ where 1 is critical. Mass is 1, matching the Material
     *   tokens so a spring copied from the spec behaves as the spec says.
     * @param dtSeconds the frame time. The integrator is stable at 60 Hz for the token range; at
     *   30 Hz a stiff spring (k = 3800) approaches its stability limit, so the step is clamped.
     */
    fun springStep(
        value: Float,
        velocity: Float,
        target: Float,
        stiffness: Float,
        dampingRatio: Float,
        dtSeconds: Float
    ): Pair<Float, Float> {
        val dt = dtSeconds.coerceIn(0f, 1f / 60f)
        val omega = sqrt(stiffness)
        val damping = 2f * dampingRatio * omega
        val acceleration = -stiffness * (value - target) - damping * velocity
        val nextVelocity = velocity + acceleration * dt
        val nextValue = value + nextVelocity * dt
        // Snap when the residual is below a tenth of a pixel-equivalent: continuing to integrate a
        // settled spring burns frames for nothing.
        if (abs(nextValue - target) < 0.001f && abs(nextVelocity) < 0.01f) {
            return target to 0f
        }
        return nextValue to nextVelocity
    }

    /**
     * Settle time of a spring to within 0.1 % of the target.
     *
     * For an underdamped spring the envelope decays as `e^(−ζ·ω·t)`, so the 0.1 % crossing is at
     * `6.9 / (ζ·ω)`. This is deliberately a stricter tolerance than "looks still": a shared-axis
     * transition that is still moving at 30 % of an amplitude is still visible.
     */
    fun settleMs(stiffness: Float, dampingRatio: Float): Int {
        if (stiffness <= 0f || dampingRatio <= 0f) return 0
        val omega = sqrt(stiffness)
        val seconds = 6.9 / (dampingRatio * omega)
        return (seconds * 1000f).toInt().coerceAtLeast(0)
    }

    /**
     * Offset & delay: a ladder of start times for a group of elements.
     *
     * The cap matters more than the step. With 36 rows at 40 ms the last row would start after
     * 1.4 seconds, which turns an entrance into a queue. Past [capMs] the ladder stops fanning out
     * and the remainder arrives together — the group gets the *idea* of sequence without the cost.
     */
    fun ladder(count: Int, baseMs: Int = 0, stepMs: Int = 40, capMs: Int = 420): List<Int> {
        if (count <= 0) return emptyList()
        return (0 until count).map { index ->
            (baseMs + index * stepMs).coerceAtMost(capMs)
        }
    }

    /** Whether a periodic motion sits in the frequency band people find uncomfortable. */
    fun isComfortableOscillation(periodMs: Int): Boolean =
        periodMs <= 0 || periodMs >= MIN_AMBIENT_BREATH_MS

    /**
     * A parallax offset that never leaves the centre of the screen.
     *
     * Motion at the edges of the field of view is the kind that makes people unwell (Apple HIG), so
     * the amplitude falls off with distance from the centre: the same drag that moves a card 6 px in
     * the middle moves it 1 px at the edge. The falloff is returned as a multiplier in 0.15 … 1.
     */
    fun peripheralAttenuation(distanceFromCentre01: Float): Float {
        val d = distanceFromCentre01.coerceIn(0f, 1f)
        return (1f - 0.85f * d * d)
    }

    /**
     * How far a shared-axis transition has to travel, in card widths, and in which direction.
     *
     * A transition that moves one card is a nudge; one that moves six is a journey. The caller uses
     * this to choose between a slide, a dolly (scale the destination up from depth) and a plain
     * cross-fade — the three transition families Material names, chosen by distance instead of taste.
     */
    fun focusTravel(fromIndex: Int, toIndex: Int): Travel {
        val delta = toIndex - fromIndex
        return Travel(
            cards = abs(delta),
            direction = delta.compareTo(0),
            family = when {
                delta == 0 -> TravelFamily.NONE
                abs(delta) <= 1 -> TravelFamily.SLIDE
                abs(delta) <= 4 -> TravelFamily.DOLLY
                else -> TravelFamily.FADE
            }
        )
    }

    enum class TravelFamily { NONE, SLIDE, DOLLY, FADE }

    data class Travel(val cards: Int, val direction: Int, val family: TravelFamily)
}
