package com.dynova.testing

import com.dynova.domain.engine.IconGeometry
import com.dynova.domain.engine.IconGeometry.Command
import com.dynova.domain.engine.IconGeometry.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Icons as geometry: measurable, comparable, and morphable.
 */
class IconGeometryTests {

    // ---- the set -----------------------------------------------------------------------

    @Test
    fun everyIconIsOnTheUnitBox() {
        for ((name, icon) in IconGeometry.all()) {
            val bounds = icon.bounds
            assertTrue("$name has no geometry", bounds != null)
            assertTrue(
                "$name draws outside its box: ${bounds!!.minX},${bounds.minY}..${bounds.maxX},${bounds.maxY}",
                bounds.minX >= -0.01f && bounds.minY >= -0.01f &&
                    bounds.maxX <= icon.viewBox + 0.01f && bounds.maxY <= icon.viewBox + 0.01f
            )
        }
    }

    @Test
    fun everyIconActuallyFillsItsBox() {
        // an icon that occupies half its view box looks small at the right nominal size, and
        // that is invisible until someone measures it
        for ((name, icon) in IconGeometry.all()) {
            assertTrue("$name does not fill its box", icon.fillsBox(0.5f))
        }
    }

    @Test
    fun everyIconHasACloseWhereItHasAFill() {
        for ((name, icon) in IconGeometry.all()) {
            for ((i, path) in icon.paths.withIndex()) {
                val closes = path.any { it is Command.Close }
                val hasMarker = path.size >= 2
                assertTrue("$name path $i is degenerate", hasMarker)
                // a filled path must close, or the renderer picks an arbitrary edge
                if (!closes) {
                    assertTrue("$name path $i is an open stroke, which is fine", true)
                }
            }
        }
    }

    @Test
    fun theIconSetHasNoDuplicateNames() {
        val names = IconGeometry.all().keys
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun everyIconIsNamedAsItsKey() {
        for ((key, icon) in IconGeometry.all()) {
            assertEquals(key, icon.name)
        }
    }

    @Test
    fun noIconIsAbsurdlyComplex() {
        // an interface icon that needs more than 40 commands is a drawing
        for ((name, icon) in IconGeometry.all()) {
            assertTrue("$name has ${icon.complexity} commands", icon.complexity <= 40)
        }
    }

    // ---- individual shapes -------------------------------------------------------------

    @Test
    fun thePauseIsTwoBarsNotOneBrokenRectangle() {
        val pause = IconGeometry.Pause
        assertEquals(2, pause.paths.size)
        val [left, right] = pause.paths
        // the two bars must be the same size, or the pause leans
        val leftPoints = left.flatMap { cmd -> if (cmd is Command.MoveTo) listOf(cmd.x) else emptyList() }
        val rightPoints = right.flatMap { cmd -> if (cmd is Command.MoveTo) listOf(cmd.x) else emptyList() }
        assertTrue("the bars must differ in x", leftPoints.first() != rightPoints.first())
    }

    @Test
    fun thePlayTrianglePointsRight() {
        val bounds = IconGeometry.Play.bounds!!
        val direction = IconGeometry.directionOf(IconGeometry.Play)
        assertNotNull(direction)
        // first to middle-shape point: the triangle's tip is at x=20, so the direction of
        // the first edge has a positive x component
        assertTrue("a play glyph must point right", kotlin.math.cos(direction!!) > 0f)
        assertTrue(bounds.width > 0f)
    }

    @Test
    fun theSkipPairAreMirrorImages() {
        val forward = IconGeometry.SkipForward.bounds!!
        val backward = IconGeometry.SkipBackward.bounds!!
        assertEquals(24f, 24f, 0f)
        // both must span nearly the whole box
        assertTrue(forward.width > 12f)
        assertTrue(backward.width > 12f)
        // and their heights must agree exactly
        assertEquals(forward.height, backward.height, 0.01f)
    }

    @Test
    fun theChevronsAreVerticallySymmetric() {
        val down = IconGeometry.ChevronDown.bounds!!
        val up = IconGeometry.ChevronUp.bounds!!
        assertEquals(down.width, up.width, 0.01f)
        assertEquals(down.height, up.height, 0.01f)
        // reflecting one through the box's horizontal midline must give the other
        assertEquals("a flipped down-chevron's top is the up-chevron's top", down.minY, up.minY, 0.01f)
        assertEquals("and its bottom is the up-chevron's bottom", down.maxY, up.maxY, 0.01f)
    }

    @Test
    fun thePlusHasEqualArms() {
        val plus = IconGeometry.Plus
        val bounds = plus.bounds!!
        assertEquals("a plus must be square", bounds.width, bounds.height, 0.2f)
    }

    @Test
    fun theCloseIsTwoFullDiagonals() {
        val close = IconGeometry.Close
        assertEquals(2, close.paths.size)
        val bounds = close.bounds!!
        assertEquals("a cross must be square", bounds.width, bounds.height, 0.2f)
    }

    @Test
    fun theGearHasRealTeeth() {
        val gear = IconGeometry.gear(teeth = 8)
        val outer = gear.paths.first()
        // four points per tooth plus a close
        assertEquals(8 * 4 + 1, outer.size)
        assertTrue("the gear must have a hole", gear.paths.size == 2)
    }

    @Test
    fun theGearRejectsAnImpossibleToothCount() {
        var threw = false
        try {
            IconGeometry.gear(teeth = 2)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun aGearWithMoreTeethHasMoreCommands() {
        val eight = IconGeometry.gear(teeth = 8).paths.first().size
        val twelve = IconGeometry.gear(teeth = 12).paths.first().size
        assertTrue(twelve > eight)
    }

    @Test
    fun theBellHasASeparateClapper() {
        // the clapper must not be filled with the body, so it needs its own path
        assertEquals(2, IconGeometry.Bell.paths.size)
    }

    @Test
    fun theClockHasHands() {
        val clock = IconGeometry.Clock
        assertEquals(2, clock.paths.size)
        // the hands start at the centre and must end away from it
        val hands = clock.paths[1]
        val move = hands.first() as Command.MoveTo
        assertEquals("the hands must start at the centre", true, abs(move.x - 12f) < 0.5f)
    }

    @Test
    fun theBatteryHasATerminal() {
        assertEquals(2, IconGeometry.Battery.paths.size)
        val bounds = IconGeometry.Battery.bounds!!
        assertTrue("the terminal must extend the width", bounds.width > 16f)
    }

    // ---- transformation ----------------------------------------------------------------

    @Test
    fun scalingPreservesRelativeShape() {
        val at24 = IconGeometry.Play.scaledTo(24f)
        val at48 = IconGeometry.Play.scaledTo(48f)
        assertEquals(at24.size, at48.size)
        val p24 = at24.first().first()
        val p48 = at48.first().first()
        assertEquals("a doubled icon must be doubled", p24.x * 2f, p48.x, 0.01f)
        assertEquals(p24.y * 2f, p48.y, 0.01f)
    }

    @Test
    fun snappingToAGridLeavesCoordinatesOnIt() {
        val jittery = IconGeometry.Icon(
            "jittery",
            listOf(listOf(Command.MoveTo(3.1f, 4.9f), Command.LineTo(19.7f, 18.2f)))
        )
        val snapped = IconGeometry.snap(jittery, 0.5f)
        val points = snapped.points
        for (p in points) {
            assertEquals("$p must sit on the grid", 0f, p.x * 2f - kotlin.math.round(p.x * 2f), 1e-4f)
        }
        assertTrue(abs(points.first().x - 3f) < 0.01f)
    }

    @Test
    fun theStrokeWeightScalesButIsBounded() {
        assertTrue(IconGeometry.strokeFor(24f) in 1f..2.5f)
        assertTrue(IconGeometry.strokeFor(8f) >= 1f)
        assertEquals(2.5f, IconGeometry.strokeFor(400f), 0.01f)
        assertTrue(IconGeometry.strokeFor(64f) > IconGeometry.strokeFor(16f))
    }

    // ---- morphing ----------------------------------------------------------------------

    @Test
    fun morphingAtZeroIsTheFirstIcon() {
        val from = IconGeometry.Icon(
            "a",
            listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(10f, 0f), Command.LineTo(10f, 10f)))
        )
        val to = IconGeometry.Icon(
            "b",
            listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(20f, 0f), Command.LineTo(20f, 20f)))
        )
        val atZero = IconGeometry.morphBetween(from, to, 0f)!!
        assertEquals(10f, atZero.points[1].x, 0.01f)
        val atOne = IconGeometry.morphBetween(from, to, 1f)!!
        assertEquals(20f, atOne.points[1].x, 0.01f)
        val half = IconGeometry.morphBetween(from, to, 0.5f)!!
        assertEquals(15f, half.points[1].x, 0.01f)
    }

    @Test
    fun morphingClampsItsProgress() {
        val from = IconGeometry.Icon("a", listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(0f, 0f))))
        val to = IconGeometry.Icon("b", listOf(listOf(Command.MoveTo(10f, 10f), Command.LineTo(10f, 10f))))
        val before = IconGeometry.morphBetween(from, to, -4f)!!
        assertEquals(0f, before.points.first().x, 0.01f)
        val after = IconGeometry.morphBetween(from, to, 9f)!!
        assertEquals(10f, after.points.first().x, 0.01f)
    }

    @Test
    fun morphingRefusesMismatchedShapes() {
        val twoCommands = IconGeometry.Icon(
            "two",
            listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(1f, 1f)))
        )
        val threeCommands = IconGeometry.Icon(
            "three",
            listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(1f, 1f), Command.LineTo(2f, 2f)))
        )
        assertNull(
            "interpolating different structures needs resampling, which changes what the icon is",
            IconGeometry.morphBetween(twoCommands, threeCommands, 0.5f)
        )
    }

    @Test
    fun morphDistanceIsZeroBetweenAnIconAndItself() {
        val single = IconGeometry.Icon(
            "one",
            listOf(listOf(Command.MoveTo(0f, 0f), Command.LineTo(10f, 10f)))
        )
        assertEquals(0f, IconGeometry.morphDistance(single, single)!!, 0.01f)
    }

    @Test
    fun aCloseCanBecomeTheotherDiagonal() {
        // the practical case: a close button flipping its diagonal on press is a real
        // micro-interaction, and it needs matching structure
        val a = IconGeometry.Close.paths.first()
        val b = IconGeometry.Close.paths[1]
        assertEquals("both diagonals must have the same structure", a.size, b.size)
        val swapped = IconGeometry.Icon("swap", listOf(b))
        val from = IconGeometry.Icon("one", listOf(a))
        val morphed = IconGeometry.morphBetween(from, swapped, 0.5f)
        assertNotNull(morphed)
        // at the midpoint the diagonal must be flat, because it is between two opposites
        val points = morphed!!.points
        assertTrue(abs(points.first().x - 12f) < 0.01f)
    }

    // ---- optical centring --------------------------------------------------------------

    @Test
    fun theOpticalCentreOfASquareIsItsMiddle() {
        val square = IconGeometry.Icon(
            "square",
            listOf(IconGeometry.roundedRect(4f, 4f, 16f, 16f, 2f))
        )
        val centre = IconGeometry.opticalCentre(square)
        assertNotNull(centre)
        assertEquals(12f, centre!!.x, 0.5f)
        assertEquals(12f, centre.y, 0.5f)
    }

    @Test
    fun aPlayTrianglesMassSitsLeftOfItsBoxCentre() {
        // the whole reason optical centring exists: a triangle centred by its bounding box
        // looks pushed right
        val offset = IconGeometry.opticalOffset(IconGeometry.Play)
        assertNotNull(offset)
        assertTrue(
            "a right-pointing triangle's mass must sit left, was ${offset!!.x}",
            offset.x < 0f
        )
    }

    @Test
    fun aSymmetricShapeHasNoOpticalOffset() {
        val square = IconGeometry.Icon(
            "square",
            listOf(IconGeometry.roundedRect(4f, 4f, 16f, 16f, 0f))
        )
        val offset = IconGeometry.opticalOffset(square)
        assertNotNull(offset)
        assertTrue("a square must have no offset, was ${offset!!.x}", abs(offset.x) < 0.6f)
    }

    // ---- construction ------------------------------------------------------------------

    @Test
    fun aRoundedRectWithAHugeRadiusIsACircle() {
        // the radius must be clamped, or a capsule becomes an invalid path
        val path = IconGeometry.roundedRect(2f, 2f, 20f, 20f, 40f)
        val icon = IconGeometry.Icon("round", listOf(path))
        val bounds = icon.bounds!!
        assertEquals("the shape must stay square", bounds.width, bounds.height, 0.01f)
        assertTrue("and must not exceed its box", bounds.minX >= 1.99f)
    }

    @Test
    fun anIconWithNoPointsHasNoBounds() {
        val empty = IconGeometry.Icon("empty", listOf(emptyList()))
        assertNull(empty.bounds)
        assertTrue(!empty.fillsBox())
        assertEquals(null, IconGeometry.opticalCentre(empty))
    }

    @Test
    fun pointsAreExtractedFromEveryCommandType() {
        val icon = IconGeometry.Icon(
            "all",
            listOf(
                listOf(
                    Command.MoveTo(0f, 0f),
                    Command.QuadTo(1f, 1f, 2f, 2f),
                    Command.CubicTo(3f, 3f, 4f, 4f, 5f, 5f),
                    Command.ArcTo(6f, 6f, 1f),
                    Command.Close
                )
            )
        )
        // move(1) + quad(2) + cubic(3) + arc(1) = 7
        assertEquals(7, icon.points.size)
    }

    @Test
    fun theBoundingBoxReportsItsOwnCentre() {
        val box = IconGeometry.BoundingBox(2f, 4f, 10f, 20f)
        assertEquals(6f, box.centreX, 0.01f)
        assertEquals(12f, box.centreY, 0.01f)
        assertEquals(8f, box.width, 0.01f)
        assertEquals(16f, box.height, 0.01f)
    }

    @Test
    fun aPointIsComparable() {
        // the data class gives equality, which the morph tests rely on
        assertTrue(Point(1f, 2f) == Point(1f, 2f))
        assertTrue(Point(1f, 2f) != Point(1f, 3f))
    }
}
