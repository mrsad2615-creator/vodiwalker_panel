package com.hadaf.domain.psychometrics.math

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpatialStage3DTest {

    private val stage = SpatialStage3D

    @Test
    fun aCardNearerTheCameraIsBiggerAndMoreOpaque() {
        val near = stage.project(0f, 0f, 0.9f)
        val far = stage.project(0f, 0f, -0.9f)
        assertTrue(near.scale > far.scale)
        assertTrue(stage.alphaForDepth(1f) > stage.alphaForDepth(0f))
    }

    @Test
    fun opacityNeverOvershootsBecauseItIsNotSpringDriven() {
        listOf(-1f, 0f, 0.5f, 1f, 2f).forEach { depth ->
            val alpha = stage.alphaForDepth(depth)
            assertTrue(alpha in 0.34f..1f, "alpha $alpha at depth $depth")
        }
    }

    @Test
    fun theArcPutsTheCardAtTheYawInFrontAndTheRestAroundIt() {
        val poses = stage.arcPoses(count = 5, yawDeg = 0f, spreadDeg = 34f)
        assertEquals(5, poses.size)
        val centre = poses[2]
        assertEquals(0f, centre.x, 1e-4f)
        assertTrue(poses[1].x < centre.x && poses[3].x > centre.x)
        // The cards at the ends are further away than the one in the middle.
        assertTrue(poses[2].depth > poses[0].depth)
    }

    @Test
    fun turningTheArcMovesTheCardsAroundItRatherThanSideways() {
        val atZero = stage.arcPoses(count = 3, yawDeg = 0f, spreadDeg = 34f)
        val turned = stage.arcPoses(count = 3, yawDeg = 34f, spreadDeg = 34f)
        // Around, not sideways: the centre card swings away from the camera and to the side, while
        // its left neighbour swings towards it. A flat carousel would keep every z identical.
        // The left card swings towards the camera and takes the centre, the centre swings out to the
        // right, and the right swings further out. A flat carousel would keep all three z equal.
        assertTrue(turned[0].z > atZero[0].z, "left card should approach: ${turned[0].z} vs ${atZero[0].z}")
        assertTrue(turned[1].z < atZero[1].z, "centre card should recede: ${turned[1].z} vs ${atZero[1].z}")
        assertTrue(turned[2].z < turned[1].z, "the far card stays farthest")
        assertEquals(0f, turned[0].x, 0.02f)
        assertTrue(turned[1].x > 0f, "the former centre has moved right")
    }

    @Test
    fun focusDecaysWithDistanceAndPeaksAtTheFocus() {
        assertEquals(1f, stage.focusWeight(3, 3, 7), 1e-4f)
        assertTrue(stage.focusWeight(2, 3, 7) > stage.focusWeight(1, 3, 7))
        assertTrue(stage.focusWeight(0, 3, 7) < 0.12f)
        // Out-of-range focus is clamped rather than crashing mid-frame.
        assertTrue(stage.focusWeight(0, -5, 7) <= 1f)
    }

    @Test
    fun painterOrderDrawsFarCardsFirst() {
        val poses = stage.painterOrder(stage.arcPoses(count = 6, yawDeg = 10f))
        poses.zipWithNext().forEach { (a, b) -> assertTrue(a.depth <= b.depth) }
    }

    @Test
    fun aFlickThrowsPastTheNeighbourButASlowReleaseDoesNot() {
        val slow = stage.snapTarget(currentIndex = 2, velocityCardsPerSecond = 0.4f, count = 8)
        val fast = stage.snapTarget(currentIndex = 2, velocityCardsPerSecond = 6f, count = 8)
        assertEquals(2, slow)
        assertTrue(fast > slow)
        // A flick cannot throw the deck past its last card.
        assertEquals(7, stage.snapTarget(currentIndex = 6, velocityCardsPerSecond = 40f, count = 8))
    }

    @Test
    fun aSpringSettlesOnItsTargetAndStops() {
        var value = 0f
        var velocity = 0f
        var frames = 0
        while (frames < 240) {
            val (v, vel) = stage.springStep(value, velocity, 1f, stiffness = 700f, dampingRatio = 0.9f, dtSeconds = 1f / 60f)
            value = v
            velocity = vel
            frames++
            if (abs(value - 1f) < 1e-4f && abs(velocity) < 1e-4f) break
        }
        assertEquals(1f, value, 1e-3f)
        assertEquals(0f, velocity, 1e-3f)
        assertTrue(frames < 240, "the spring should settle well inside four seconds")
    }

    @Test
    fun aCriticallyDampedSpringDoesNotOvershoot() {
        var value = 0f
        var velocity = 0f
        repeat(120) {
            val (v, vel) = stage.springStep(value, velocity, 1f, stiffness = 1600f, dampingRatio = 1f, dtSeconds = 1f / 60f)
            value = v
            velocity = vel
            assertTrue(value <= 1.0005f, "critically damped spring overshot to $value")
        }
    }

    @Test
    fun anUnderdampedSpringDoesOvershootWhichIsWhyItCannotDriveAlpha() {
        var value = 0f
        var velocity = 0f
        var peak = 0f
        repeat(120) {
            val (v, vel) = stage.springStep(value, velocity, 1f, stiffness = 800f, dampingRatio = 0.6f, dtSeconds = 1f / 60f)
            value = v
            velocity = vel
            peak = maxOf(peak, value)
        }
        assertTrue(peak > 1f, "the expressive fast-spatial token should overshoot; peak was $peak")
    }

    @Test
    fun settleTimeGrowsAsTheSpringSoftens() {
        val fast = stage.settleMs(stiffness = 1400f, dampingRatio = 0.9f)
        val slow = stage.settleMs(stiffness = 300f, dampingRatio = 0.9f)
        assertTrue(slow > fast)
        assertTrue(fast in 100..400, "fast spatial settle was $fast ms")
    }

    @Test
    fun theLadderFansOutThenStopsSoAnEntranceIsNotAQueue() {
        val ladder = stage.ladder(count = 36, stepMs = 40, capMs = 420)
        assertEquals(36, ladder.size)
        assertEquals(0, ladder.first())
        assertEquals(420, ladder.last())
        assertTrue(ladder.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun ambientMotionMayNotSitInTheUncomfortableBand() {
        assertFalse(stage.isComfortableOscillation(5_000))
        assertFalse(stage.isComfortableOscillation(4_200))
        assertTrue(stage.isComfortableOscillation(stage.MIN_AMBIENT_BREATH_MS))
        assertTrue(stage.isComfortableOscillation(9_000))
    }

    @Test
    fun parallaxIsAttenuatedTowardsTheEdgeOfTheScreen() {
        assertEquals(1f, stage.peripheralAttenuation(0f), 1e-4f)
        assertTrue(stage.peripheralAttenuation(0.7f) < 0.75f)
        assertTrue(stage.peripheralAttenuation(1f) <= 0.16f)
    }

    @Test
    fun transitionFamilyIsChosenByDistanceNotByTaste() {
        assertEquals(SpatialStage3D.TravelFamily.NONE, stage.focusTravel(2, 2).family)
        assertEquals(SpatialStage3D.TravelFamily.SLIDE, stage.focusTravel(2, 3).family)
        assertEquals(SpatialStage3D.TravelFamily.DOLLY, stage.focusTravel(2, 4).family)
        assertEquals(SpatialStage3D.TravelFamily.FADE, stage.focusTravel(0, 9).family)
        assertEquals(-1, stage.focusTravel(5, 2).direction)
    }

    @Test
    fun aKeyboardCannotWalkOffEitherEndOfTheDeck() {
        assertEquals(0, stage.stepFocus(0, -1, 5))
        assertEquals(4, stage.stepFocus(4, 1, 5))
        assertEquals(1, stage.stepFocus(2, -1, 5))
        assertEquals(3, stage.stepFocus(2, 1, 5))
        assertEquals(0, stage.stepFocus(0, 0, 5))
        assertEquals(0, stage.stepFocus(3, 0, 0))
    }

    @Test
    fun pressingAKeyAtTheEndIsReportedAsNoMovement() {
        assertFalse(stage.focusMoves(4, 1, 5))
        assertFalse(stage.focusMoves(0, -1, 5))
        assertTrue(stage.focusMoves(0, 1, 5))
        assertFalse(stage.focusMoves(2, 0, 5))
    }
}
