package com.hadaf.domain.psychometrics.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Orbit3DTest {

    @Test
    fun atZeroSpinTheRingIsAsymmetricOnlyInDepth() {
        val right = Orbit3D.project(0f, 0f, 0.62f)
        val left = Orbit3D.project(PI.toFloat(), 0f, 0.62f)
        val front = Orbit3D.project((PI / 2).toFloat(), 0f, 0.62f)
        val back = Orbit3D.project((-PI / 2).toFloat(), 0f, 0.62f)

        assertEquals(1.0f, right.x, 1e-4f)
        assertEquals(-1.0f, left.x, 1e-4f)
        assertEquals(0f, front.x, 1e-4f)
        assertTrue(front.scale > right.scale, "the near point must be larger than the side point")
        assertTrue(back.scale < left.scale, "the far point must be smaller than the side point")
        assertTrue(abs(front.y) > abs(right.y), "a tilted ring has vertical extent")
    }

    @Test
    fun aQuarterTurnMovesTheNearPointAndKeepsTheEllipse() {
        val nearSide = Orbit3D.project((PI / 2).toFloat(), 0f, 0.62f)
        val quarterLater = Orbit3D.project(0f, (PI / 2).toFloat(), 0.62f)
        // The same physical point travels to the far side, so it shrinks and its vertical offset
        // flips sign — that is the whole point of a spin.
        assertTrue(abs(nearSide.y) > abs(quarterLater.y))
        assertTrue(nearSide.scale > quarterLater.scale)
        assertEquals(0f, quarterLater.x, 1e-4f)
    }

    @Test
    fun aFullRevolutionReturnsToTheStartAndNeverLeavesTheFrame() {
        val start = Orbit3D.project(0f, 0.3f, 0.62f)
        val end = Orbit3D.project((2 * PI).toFloat(), 0.3f, 0.62f)
        assertEquals(start.x, end.x, 1e-3f)
        assertEquals(start.y, end.y, 1e-3f)

        val all = (0..360).map { Orbit3D.project((it * 2 * PI / 360).toFloat(), 1.1f, 0.62f) }
        assertTrue(all.all { abs(it.x) <= 1.5f && abs(it.y) <= 1.5f })
        assertTrue(all.all { Orbit3D.isVisible(it) })
    }

    @Test
    fun nearnessIsBoundedAndMonotoneInScale() {
        val low = Orbit3D.Projected(0f, 0f, 0f, 0.62f)
        val mid = Orbit3D.Projected(0f, 0f, 0f, 1.0f)
        val high = Orbit3D.Projected(0f, 0f, 0f, 1.48f)
        assertEquals(0f, low.nearness())
        assertEquals(1f, high.nearness())
        assertTrue(mid.nearness() in 0.2f..0.8f)
        assertEquals(1f, Orbit3D.Projected(0f, 0f, 0f, 9f).nearness())
    }

    @Test
    fun theFloorVanishesTowardsTheHorizon() {
        val near = Orbit3D.projectFloor(0f, 0.05f)
        val far = Orbit3D.projectFloor(0f, 0.85f)
        assertTrue(near.scale > far.scale, "a far floor point must be smaller")
        assertTrue(far.y < near.y, "a far floor point must sit higher on screen (smaller y)")
        val offset = Orbit3D.projectFloor(0.5f, 0.4f)
        assertEquals(0.5f * offset.scale, offset.x, 1e-5f)
    }

    @Test
    fun aFullRevolutionHasAStableTraceLength() {
        val cameraThree = Orbit3D.circumference(camera = 3.0f)
        val cameraTen = Orbit3D.circumference(camera = 10.0f)
        assertTrue(cameraThree > 4.0f && cameraThree < 7.0f, "trace $cameraThree")
        // A flatter camera shrinks the near-side magnification, so the traced length drops towards
        // the perimeter of the flattened ellipse (roughly five radii at a 0.62 rad tilt).
        assertTrue(cameraThree > cameraTen, "perspective must lengthen the trace: $cameraThree vs $cameraTen")
        assertTrue(abs(cameraTen - 5.05f) < 0.35f, "camera ten should be near a plain ellipse: $cameraTen")
    }

    @Test
    fun pointsAreSortedFarToNear() {
        val points = (0 until 12).map { Orbit3D.project((it * 0.5f), 0.4f, 0.62f) }
        val sorted = Orbit3D.sortedFarToNear(points)
        assertTrue(sorted.zipWithNext().all { (a, b) -> a.scale <= b.scale })
    }
}
