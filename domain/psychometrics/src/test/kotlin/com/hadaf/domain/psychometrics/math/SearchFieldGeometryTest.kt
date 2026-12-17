package com.hadaf.domain.psychometrics.math

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SearchFieldGeometryTest {

    private val field = SearchFieldGeometry

    @Test
    fun placingMarkersKeepsEveryMarkerInTheOrderItWasGiven() {
        val targets = listOf(
            SearchFieldGeometry.Target(7, lateral = -0.4f, depth = 0.2f),
            SearchFieldGeometry.Target(3, lateral = 0.1f, depth = 0.6f),
            SearchFieldGeometry.Target(9, lateral = 0.7f, depth = 0.9f)
        )
        val placed = field.place(targets)
        assertEquals(3, placed.size)
        assertEquals(listOf(7, 3, 9), placed.map { it.id })
    }

    @Test
    fun aMarkerFurtherAwayIsDrawnSmallerAndHigher() {
        val near = field.place(listOf(SearchFieldGeometry.Target(0, 0f, 0.1f))).single()
        val far = field.place(listOf(SearchFieldGeometry.Target(1, 0f, 0.85f))).single()
        assertTrue(near.scale > far.scale)
        // Screen y grows downwards, so "higher on screen" is a smaller y.
        assertTrue(far.screenY < near.screenY)
    }

    @Test
    fun aMarkerDirectlyBehindANearerOneIsFlaggedOccluded() {
        val placed = field.place(
            listOf(
                SearchFieldGeometry.Target(0, lateral = 0f, depth = 0.20f),
                SearchFieldGeometry.Target(1, lateral = 0f, depth = 0.22f)
            )
        )
        val behind = placed.first { it.id == 1 }
        assertTrue(behind.occluded)
        assertFalse(placed.first { it.id == 0 }.occluded)
    }

    @Test
    fun aDistantMarkerOffTheLineOfSightStaysVisible() {
        val placed = field.place(
            listOf(
                SearchFieldGeometry.Target(0, lateral = 0f, depth = 0.20f),
                SearchFieldGeometry.Target(1, lateral = 0f, depth = 0.85f)
            )
        )
        assertFalse(placed.first { it.id == 1 }.occluded)
    }

    @Test
    fun occlusionIsAsymmetricBecauseDepthIsAsymmetric() {
        val near = field.place(listOf(SearchFieldGeometry.Target(0, 0f, 0.2f))).single()
        val far = field.place(listOf(SearchFieldGeometry.Target(1, 0f, 0.21f))).single()
        assertTrue(field.occludes(front = near, behind = far))
        assertFalse(field.occludes(front = far, behind = near))
    }

    @Test
    fun eccentricityIsZeroAtTheGazePointAndHalfTheFieldOfViewAtTheEdge() {
        assertEquals(0.0, field.eccentricityDegrees(0f, 0f, 62f).toDouble(), 1e-4)
        assertEquals(31.0, field.eccentricityDegrees(1f, 0f, 62f).toDouble(), 0.05)
    }

    @Test
    fun eccentricityRisesWithLateralOffset() {
        val values = listOf(0.1f, 0.3f, 0.6f, 0.9f).map { field.eccentricityDegrees(it, 0f) }
        values.zipWithNext().forEach { (a, b) -> assertTrue(b > a) }
    }

    @Test
    fun onlyTheCentreOfTheFieldIsFoveal() {
        val placed = field.place(
            listOf(
                SearchFieldGeometry.Target(0, lateral = 0f, depth = 0.5f),
                SearchFieldGeometry.Target(1, lateral = 0.8f, depth = 0.5f)
            )
        )
        val foveal = field.foveal(placed, withinDegrees = 12f)
        assertEquals(listOf(0), foveal.map { it.id })
    }

    @Test
    fun aGroundMarkerAtMidDepthIsBelowTheGazeEvenWhenItIsCentred() {
        // Gaze is straight ahead at the horizon; the field lies on the ground. A centred marker is
        // therefore not foveal just because it is centred — the honest reason to report eccentricity.
        val centred = field.place(listOf(SearchFieldGeometry.Target(0, lateral = 0f, depth = 0.5f))).single()
        assertTrue(centred.eccentricityDegrees > 2f)
        assertTrue(field.foveal(listOf(centred), withinDegrees = 2f).isEmpty())
    }

    @Test
    fun scanCostNeverFallsWhenAMarkerIsAdded() {
        val one = field.place(listOf(SearchFieldGeometry.Target(0, 0.6f, 0.3f)))
        val two = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0.6f, 0.3f),
                SearchFieldGeometry.Target(1, -0.7f, 0.7f)
            )
        )
        val single = field.scanLength(one)
        assertTrue(single > 0f)
        assertTrue(field.scanLength(two) >= single)
    }

    @Test
    fun theScanOrderSkipsHiddenMarkersAndVisitsEveryoneElseOnce() {
        val placed = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0f, 0.20f),
                SearchFieldGeometry.Target(1, 0f, 0.22f),
                SearchFieldGeometry.Target(2, 0.6f, 0.40f),
                SearchFieldGeometry.Target(3, -0.7f, 0.80f)
            )
        )
        val order = field.scanOrder(placed)
        // The route is greedy from the gaze point, so its order depends on the projection — but its
        // contents may not: everyone visible exactly once, the hidden marker never.
        assertEquals(setOf(0, 2, 3), order.toSet())
        assertEquals(order.size, order.toSet().size)
    }

    @Test
    fun anOccludedMarkerCostsNoScanTime() {
        val crowded = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0f, 0.20f),
                SearchFieldGeometry.Target(1, 0f, 0.22f)
            )
        )
        val onlyFront = field.place(listOf(SearchFieldGeometry.Target(0, 0f, 0.20f)))
        assertEquals(field.scanLength(onlyFront).toDouble(), field.scanLength(crowded).toDouble(), 1e-4)
    }

    @Test
    fun theScatterIsReproducibleFromItsSeed() {
        val a = field.scatter(count = 12, seed = 4242L)
        val b = field.scatter(count = 12, seed = 4242L)
        val c = field.scatter(count = 12, seed = 4243L)
        assertEquals(a, b)
        assertTrue(a != c)
    }

    @Test
    fun theScatterStaysInsideItsMargins() {
        val targets = field.scatter(count = 40, seed = 11L, margin = 0.08f)
        targets.forEach { target ->
            assertTrue(abs(target.lateral) <= 0.9201f, "lateral ${target.lateral} out of bounds")
            assertTrue(target.depth in 0.05f..0.9201f, "depth ${target.depth} out of bounds")
        }
    }

    @Test
    fun theNotchPatternIsReproducibleAndCarriesThroughProjection() {
        val first = field.scatter(count = 18, seed = 31L, notchedShare = 0.5f)
        val second = field.scatter(count = 18, seed = 31L, notchedShare = 0.5f)
        assertEquals(first, second)
        assertTrue(first.any { it.notched })
        assertTrue(first.any { !it.notched })

        val placed = field.place(first)
        assertEquals(first.map { it.notched }, placed.map { it.notched })
    }

    @Test
    fun aFieldWithoutANotchShareHasNoNotches() {
        val plain = field.scatter(count = 20, seed = 7L)
        assertTrue(plain.none { it.notched })
    }

    @Test
    fun aTargetCanBePlacedAwayFromTheDistractors() {
        val distractors = field.scatter(count = 9, seed = 99L)
        val target = field.placeTargetAmong(distractors, seed = 5L, minScreenSeparation = 0.12f)
        assertNotNull(target)
        assertEquals(SearchFieldGeometry.Kind.TARGET, target!!.kind)

        val placed = field.place(distractors + target)
        val placedTarget = placed.single { it.kind == SearchFieldGeometry.Kind.TARGET }
        assertFalse(placedTarget.occluded)
        val clearance = placed
            .filter { it.id != placedTarget.id || it.kind != SearchFieldGeometry.Kind.TARGET }
            .minOf { kotlin.math.hypot(it.screenX - placedTarget.screenX, it.screenY - placedTarget.screenY) }
        assertTrue(clearance >= 0.12f, "clearance $clearance")
    }

    @Test
    fun depthSpreadSeparatesASceneFromWallpaper() {
        val scene = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0f, 0.05f),
                SearchFieldGeometry.Target(1, 0f, 0.92f)
            )
        )
        val wallpaper = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0f, 0.50f),
                SearchFieldGeometry.Target(1, 0f, 0.51f)
            )
        )
        assertTrue(field.summarise(scene).depthSpread > 0.3f)
        assertTrue(field.summarise(wallpaper).depthSpread < 0.05f)
    }

    @Test
    fun theSummaryCountsWhatTheRendererWillDraw() {
        val placed = field.place(
            listOf(
                SearchFieldGeometry.Target(0, 0f, 0.20f),
                SearchFieldGeometry.Target(1, 0f, 0.22f),
                SearchFieldGeometry.Target(2, 0.5f, 0.60f, SearchFieldGeometry.Kind.TARGET)
            )
        )
        val summary = field.summarise(placed)
        assertEquals(3, summary.markers)
        assertEquals(1, summary.targets)
        assertEquals(1, summary.occluded)
        assertTrue(summary.maxEccentricityDegrees >= summary.meanEccentricityDegrees)
    }

    @Test
    fun neighbourCountsExcludeTheMarkerItself() {
        val placed = field.place(field.scatter(count = 6, seed = 21L))
        val counts = field.neighbourCounts(placed, radiusDegrees = 30f)
        assertEquals(6, counts.size)
        placed.forEach { marker ->
            val expected = placed.count { it.id != marker.id }
            assertEquals(expected, counts[marker.id])
        }
    }

    @Test
    fun theTiltGrowsWithTheVerticalBudget() {
        val shallow = field.tiltForVerticalBudget(0.15f)
        val deep = field.tiltForVerticalBudget(1.4f)
        assertTrue(deep > shallow)
        assertTrue(shallow >= 0.12f && deep <= 1.05f)
    }
}
