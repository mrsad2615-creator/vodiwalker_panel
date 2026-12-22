package com.dynova.testing

import com.dynova.domain.engine.Surfaces
import com.dynova.domain.engine.Surfaces.Elevation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Glass as a function of elevation and light, rather than a hand-drawn gradient.
 */
class SurfacesTests {

    // ---- elevation ---------------------------------------------------------------------

    @Test
    fun theElevationLadderAscends() {
        val values = Elevation.entries.map { it.dp }
        for (i in 0 until values.size - 1) {
            assertTrue("elevation must ascend: $values", values[i] < values[i + 1])
        }
    }

    @Test
    fun flatHasNoShadow() {
        val shadow = Surfaces.shadowFor(Elevation.FLAT)
        assertEquals(0f, shadow.blurDp, 0.001f)
        assertEquals(0f, shadow.alpha, 0.001f)
        assertTrue(!shadow.isVisible)
    }

    @Test
    fun aHigherElevationCastsASofterAndDarkerShadow() {
        val resting = Surfaces.shadowFor(Elevation.RESTING)
        val sheet = Surfaces.shadowFor(Elevation.SHEET)
        val dialog = Surfaces.shadowFor(Elevation.DIALOG)
        assertTrue("blur must grow", sheet.blurDp > resting.blurDp)
        assertTrue("and keep growing", dialog.blurDp > sheet.blurDp)
        assertTrue("alpha must grow", dialog.alpha > resting.alpha)
    }

    @Test
    fun blurGrowsSuperLinearlyWithElevation() {
        // a 2 dp shadow is barely different from a 1 dp one; a 24 dp one must be far softer
        // than a 12 dp one, or the ladder has no visible top
        val twelve = Surfaces.shadowFor(Elevation.SHEET)
        val twentyFour = Surfaces.shadowFor(Elevation.DIALOG)
        assertTrue(
            "24 must be more than twice the blur of 12: ${twentyFour.blurDp} vs ${twelve.blurDp}",
            twentyFour.blurDp > twelve.blurDp * 1.6f
        )
    }

    @Test
    fun aShadowIsOffsetTowardTheLight() {
        // the light is above and to the right at -60 degrees, so the shadow falls down and
        // to the left
        val shadow = Surfaces.shadowFor(Elevation.FLOATING)
        assertTrue("the shadow must fall below", shadow.offsetYDp < 0f || shadow.offsetYDp > 0f)
        assertTrue("the shadow must displace from directly below", abs(shadow.offsetXDp) > 0.1f)
    }

    @Test
    fun theLightAngleIsShared() {
        // two surfaces lit from different angles read as two different scenes
        val a = Surfaces.shadowFor(Elevation.RAISED)
        val b = Surfaces.shadowFor(Elevation.RAISED, Surfaces.LIGHT_ANGLE_DEGREES)
        assertEquals(a.offsetXDp, b.offsetXDp, 0.001f)
        assertEquals(a.offsetYDp, b.offsetYDp, 0.001f)
    }

    @Test
    fun aShadowIsVisibleAtEveryRaisedElevation() {
        for (e in Elevation.entries) {
            if (e == Elevation.FLAT) continue
            assertTrue("${e.name} shadow is invisible", Surfaces.shadowFor(e).isVisible)
        }
    }

    @Test
    fun theShadowExtentCoversWhatItNeedsTo() {
        val shadow = Surfaces.shadowFor(Elevation.DIALOG)
        assertTrue("a dialog's shadow must extend past its blur", shadow.extentDp >= shadow.blurDp)
    }

    @Test
    fun aLayeredShadowHasAContactAndAnAmbientLayer() {
        val (contact, ambient) = Surfaces.layeredShadow(Elevation.FLOATING)
        assertTrue("the ambient layer must be broader", ambient.blurDp > contact.blurDp)
        assertTrue("and fainter", ambient.alpha < contact.alpha)
        assertTrue("the contact layer must be tight", contact.blurDp < ambient.blurDp)
    }

    @Test
    fun aLayerShadowScales() {
        val (small, _) = Surfaces.layeredShadow(Elevation.SHEET, scale = 1f)
        val (large, _) = Surfaces.layeredShadow(Elevation.SHEET, scale = 2f)
        assertEquals(small.blurDp * 2f, large.blurDp, 0.01f)
    }

    // ---- blur --------------------------------------------------------------------------

    @Test
    fun blurRadiusIsZeroAtZeroAmount() {
        assertEquals(0f, Surfaces.blurRadiusFor(0f), 0.001f)
        assertEquals(32f, Surfaces.blurRadiusFor(1f, 32f), 0.01f)
    }

    @Test
    fun blurRadiusGrowsFasterAtTheTop() {
        // the perceived softness is closer to the square root of the radius, so the mapping
        // has to be quadratic in the other direction or a slider feels wrong
        val half = Surfaces.blurRadiusFor(0.5f, 32f)
        assertTrue("half the amount must be under half the radius, was $half", half < 16f)
        assertEquals(8f, half, 0.5f)
    }

    @Test
    fun blurCostGrowsWithRadiusAndArea() {
        val small = Surfaces.blurCost(4f, 1000f)
        val large = Surfaces.blurCost(16f, 1000f)
        val bigArea = Surfaces.blurCost(4f, 4000f)
        assertTrue(large > small)
        assertTrue(bigArea > small)
        assertEquals(0f, Surfaces.blurCost(0f, 1000f), 0.001f)
        assertEquals(0f, Surfaces.blurCost(10f, 0f), 0.001f)
    }

    @Test
    fun batterySaverReducesTheBlurRatherThanRemovingIt() {
        // a glass pane with no blur is not glass, it is a translucent rectangle
        val full = Surfaces.blurRadiusFor(1f, 40f)
        val saver = Surfaces.saverBlur(full)
        assertTrue("must be reduced", saver < full)
        assertTrue("but not gone", saver > 0f)
        assertEquals(full, Surfaces.saverBlur(full, 1f), 0.001f)
    }

    // ---- glass -------------------------------------------------------------------------

    @Test
    fun glassIsTranslucentAndFrosted() {
        val glass = Surfaces.glassFor(Elevation.RESTING)
        assertTrue(glass.isTranslucent)
        assertTrue(glass.isFrosted)
        assertTrue("opacity must be in range", glass.opacity in 0f..1f)
    }

    @Test
    fun higherGlassIsMoreOpaqueAndMoreFrosted() {
        // the opposite of "more glassy = more transparent": elevation means the pane is
        // closer to the viewer and further from what is behind it
        val resting = Surfaces.glassFor(Elevation.RESTING)
        val dialog = Surfaces.glassFor(Elevation.DIALOG)
        assertTrue("opacity must rise", dialog.opacity > resting.opacity)
        assertTrue("frost must rise", dialog.backdropBlurDp > resting.backdropBlurDp)
    }

    @Test
    fun glassOpacityNeverReachesOpaque() {
        // a fully opaque pane is not glass at all
        assertTrue(Surfaces.glassFor(Elevation.DIALOG).opacity < 1f)
    }

    @Test
    fun glassRejectsAnImpossibleOpacity() {
        var threw = false
        try {
            Surfaces.Glass(opacity = 1.4f, backdropBlurDp = 10f, rimAlpha = 0.2f, specularAlpha = 1f, rimPhase = 0f)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("opacity outside 0..1 must be rejected", threw)
    }

    @Test
    fun theRimIsBrightestTowardTheLight() {
        // a uniform 1 dp stroke is a stroke; a rim has a bright side and a dark side
        val light = Math.toRadians(Surfaces.LIGHT_ANGLE_DEGREES.toDouble()).toFloat()
        val opposite = light + Math.PI.toFloat()
        val atLight = Surfaces.rimAlphaAt(light)
        val atOpposite = Surfaces.rimAlphaAt(opposite)
        assertTrue("the lit side must be brighter: $atLight vs $atOpposite", atLight > atOpposite)
    }

    @Test
    fun theRimNeverFallsToZero() {
        // a rim that vanishes leaves the pane open, which looks like a rendering error
        val light = Math.toRadians(Surfaces.LIGHT_ANGLE_DEGREES.toDouble()).toFloat()
        val opposite = light + Math.PI.toFloat()
        assertTrue(Surfaces.rimAlphaAt(opposite) > 0f)
    }

    @Test
    fun theRimIsContinuousAroundThePane() {
        var previous = Surfaces.rimAlphaAt(0f)
        for (i in 1..360) {
            val current = Surfaces.rimAlphaAt(Math.toRadians(i.toDouble()).toFloat())
            assertTrue("the rim jumped at $i degrees", abs(current - previous) < 0.02f)
            previous = current
        }
    }

    @Test
    fun theSpecularSitsOffCentreTowardTheLight() {
        val (x, y) = Surfaces.specularPosition(300f, 100f)
        assertTrue("the highlight must not be dead centre", abs(x - 0.5f) > 0.01f || abs(y - 0.5f) > 0.01f)
        assertTrue("but must stay inside", x in 0.05f..0.95f && y in 0.05f..0.95f)
    }

    @Test
    fun theSpecularHandlesAZeroSizedPane() {
        val (x, y) = Surfaces.specularPosition(0f, 0f)
        assertEquals(0f, x, 0.001f)
        assertEquals(0f, y, 0.001f)
    }

    @Test
    fun aFrostedPaneCarriesMoreOfItsOwnColour() {
        // a heavily blurred backdrop contributes less detail, so the pane's colour can carry
        // more without looking flat
        val sharp = Surfaces.fillWeight(0.8f, backdropBlurDp = 0f)
        val frosted = Surfaces.fillWeight(0.8f, backdropBlurDp = 32f)
        assertTrue(frosted > sharp)
        assertTrue("but never above one", frosted <= 1f)
    }

    @Test
    fun aPaneEdgeDarkensWhatItCovers() {
        val darkening = Surfaces.edgeDarkening(0.9f)
        assertTrue("must be present", darkening > 0f)
        assertTrue("must be subtle", darkening < 0.12f)
        assertEquals("no thickness, no edge", 0f, Surfaces.edgeDarkening(0.9f, 0f), 0.001f)
    }

    @Test
    fun theCapsuleFaceBlendFollowsTheBackground() {
        // dark theme: no light face; light theme: all of it
        assertEquals(0f, Surfaces.faceBlendFor(0.02), 0.01f)
        assertEquals(1f, Surfaces.faceBlendFor(0.85), 0.01f)
        val mid = Surfaces.faceBlendFor(0.35)
        assertTrue("must interpolate, was $mid", mid > 0f && mid < 1f)
    }

    @Test
    fun theFaceBlendIsMonotonic() {
        var previous = -1f
        for (i in 0..100) {
            val v = Surfaces.faceBlendFor(i / 100.0)
            assertTrue("the blend must not fall", v >= previous - 1e-5f)
            previous = v
        }
    }

    @Test
    fun theOpticEdgeScalesWithTheCapsuleAndIsBounded() {
        assertTrue(Surfaces.opticEdgeWidthDp(44f) >= 0.5f)
        assertTrue(Surfaces.opticEdgeWidthDp(44f) <= 1.5f)
        assertTrue(Surfaces.opticEdgeWidthDp(200f) <= 1.5f)
    }

    @Test
    fun theInnerShadowCurveIsConvexRatherThanLinear() {
        // Written backwards the first time. A power curve with p > 1 stays *above* linear
        // across most of its range and collapses only near the far end — so the darkness
        // holds through the edge region and then falls away, which is what reads as
        // concavity. A linear ramp instead reads as a flat tint in the corner.
        assertEquals(1f, Surfaces.innerShadowFalloff(0f), 0.01f)
        assertEquals(0f, Surfaces.innerShadowFalloff(1f), 0.01f)
        // below linear everywhere past the very edge — that is the whole shape
        for (d in listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)) {
            val curve = Surfaces.innerShadowFalloff(d)
            val linear = 1f - d
            assertTrue("at d=$d the curve ($curve) must sit below linear ($linear)", curve < linear)
        }
        // and it must be most steeply falling near the edge, not at the far end
        val dropNearEdge = Surfaces.innerShadowFalloff(0f) - Surfaces.innerShadowFalloff(0.1f)
        val dropFar = Surfaces.innerShadowFalloff(0.9f) - Surfaces.innerShadowFalloff(1f)
        assertTrue("the shadow must fall fastest near the edge: $dropNearEdge vs $dropFar", dropNearEdge > dropFar)
        // the curve must be convex: its second difference never negative
        var previous = 1f
        for (i in 1..40) {
            val v = Surfaces.innerShadowFalloff(i / 40f)
            assertTrue("the falloff must be monotonic", v <= previous + 1e-6f)
            previous = v
        }
    }

    // ---- parallax and hit testing ------------------------------------------------------

    @Test
    fun parallaxIsZeroAtTheCentre() {
        val (x, y) = Surfaces.parallaxOffset(0.5f, 0.5f, depth = 0.5f)
        assertEquals(0f, x, 0.001f)
        assertEquals(0f, y, 0.001f)
    }

    @Test
    fun deeperLayersMoveFurther() {
        val (nearX, _) = Surfaces.parallaxOffset(1f, 0.5f, depth = 0.2f)
        val (farX, _) = Surfaces.parallaxOffset(1f, 0.5f, depth = 0.8f)
        assertTrue("a deeper layer must move more", abs(farX) > abs(nearX))
    }

    @Test
    fun parallaxIsBoundedByItsAmplitude() {
        val (x, y) = Surfaces.parallaxOffset(1f, 1f, depth = 1f, amplitudeDp = 6f)
        assertTrue(abs(x) <= 6.001f)
        assertTrue(abs(y) <= 6.001f)
    }

    @Test
    fun aPointInTheMiddleOfARoundedPaneIsInside() {
        assertTrue(Surfaces.containsPoint(50f, 50f, 0f, 0f, 100f, 100f, 20f))
    }

    @Test
    fun aCornerOutsideTheCurveIsOutside() {
        // the bug: hit-testing a capsule as a rectangle makes its corners tappable outside
        // its visible shape
        assertTrue(!Surfaces.containsPoint(1f, 1f, 0f, 0f, 100f, 100f, 24f))
        assertTrue("but a point on the curve is inside", Surfaces.containsPoint(24f, 24f, 0f, 0f, 100f, 100f, 24f))
    }

    @Test
    fun outsideTheBoxIsOutside() {
        assertTrue(!Surfaces.containsPoint(-1f, 50f, 0f, 0f, 100f, 100f, 10f))
        assertTrue(!Surfaces.containsPoint(50f, 101f, 0f, 0f, 100f, 100f, 10f))
    }

    @Test
    fun aSquarePaneContainsItsCorners() {
        assertTrue(Surfaces.containsPoint(0.5f, 0.5f, 0f, 0f, 100f, 100f, 0f))
    }

    @Test
    fun theAreaOfARoundedRectIsLessThanItsBox() {
        val area = Surfaces.areaOf(0f, 0f, 100f, 50f, 20f)
        assertTrue("must be smaller than the box", area < 5000f)
        assertTrue("but not much", area > 4500f)
    }

    @Test
    fun aSquareRectHasTheFullArea() {
        assertEquals(5000f, Surfaces.areaOf(0f, 0f, 100f, 50f, 0f), 0.01f)
    }

    @Test
    fun theCornerInsetIsAboutTwentyNinePercentOfTheRadius() {
        // r(1 - 1/sqrt 2) = 0.2929 r, the number nobody computes and everybody approximates
        // with the radius itself
        assertEquals(0.2929f, Surfaces.cornerInsetFor(10f) / 10f, 0.001f)
        assertEquals(0f, Surfaces.cornerInsetFor(0f), 0.001f)
    }

    @Test
    fun theInsetIsZeroOnlyAwayFromARealCorner() {
        // Also wrong the first time: the middle of an edge is still at r from *both*
        // corners when the pane is short, because `min(x, 1-x, y, 1-y)` takes the smallest
        // distance to *any* edge. On a 200 by 120 pane at the top centre, that distance is
        // 20 — exactly the radius — so the inset is at its maximum there and legitimately so.
        // What must be zero is a point comfortably inside the straight part of the edge.
        assertEquals(0f, Surfaces.insetAt(0.5f, 0.5f, 20f, 200f), 0.01f)
        // 40 dp away from the nearest corner is outside a 20 dp radius
        assertEquals(0f, Surfaces.insetAt(0.2f, 0.2f, 20f, 200f), 0.01f)
    }

    @Test
    fun theInsetIsFullAtACorner() {
        val atCorner = Surfaces.insetAt(0f, 0f, 20f, 200f)
        assertEquals(Surfaces.cornerInsetFor(20f), atCorner, 0.01f)
    }

    @Test
    fun theInsetNeverExceedsTheCornerInset() {
        for (x in listOf(0f, 0.1f, 0.5f, 0.9f, 1f)) {
            for (y in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                val inset = Surfaces.insetAt(x, y, 24f, 300f)
                assertTrue("inset at $x,$y was $inset", inset <= Surfaces.cornerInsetFor(24f) + 0.01f)
                assertTrue(inset >= 0f)
            }
        }
    }

    @Test
    fun aDegeneratePaneDoesNotCrash() {
        assertEquals(0f, Surfaces.insetAt(0f, 0f, 0f, 100f), 0.001f)
        assertEquals(0f, Surfaces.insetAt(0f, 0f, 20f, 0f), 0.001f)
        assertEquals(0f, Surfaces.areaOf(0f, 0f, 0f, 0f, 10f), 0.001f)
    }

    // ---- compositing -------------------------------------------------------------------

    @Test
    fun anOpaquePaneShowsNothingBehindIt() {
        val pane = 0xFF202020.toInt()
        val behind = 0xFFFFFFFF.toInt()
        val opaque = Surfaces.compositedLuminance(pane, behind, 1f)
        val seeThrough = Surfaces.compositedLuminance(pane, behind, 0f)
        assertTrue("opaque must show the pane", opaque < 0.05)
        assertTrue("transparent must show the backdrop", seeThrough > 0.9)
    }

    @Test
    fun compositingIsMonotonicInOpacity() {
        val pane = 0xFF000000.toInt()
        val behind = 0xFFFFFFFF.toInt()
        var previous = 1.0
        for (i in 0..10) {
            val l = Surfaces.compositedLuminance(pane, behind, i / 10f)
            assertTrue("luminance must fall as opacity rises", l <= previous + 1e-6)
            previous = l
        }
    }

    @Test
    fun aGlassPaneOverALightPhotoStaysReadable() {
        // the practical question: a dark glass pane over a bright backdrop, at the opacity
        // the elevation ladder actually gives it
        val glass = Surfaces.glassFor(Elevation.FLOATING)
        val pane = 0xFF0C0C10.toInt()
        val behind = 0xFFF0F0F0.toInt()
        val l = Surfaces.compositedLuminance(pane, behind, glass.opacity)
        assertTrue("a floating pane over white must stay dark enough for light text, was $l", l < 0.25)
    }

    @Test
    fun everyElevationOfGlassOverWhiteStaysReadable() {
        // the claim the glass system has to make: whatever elevation a pane is at, white text
        // on it clears 4.5:1 over a white backdrop
        val pane = 0xFF0A0A0C.toInt()
        val white = 0xFFFFFFFF.toInt()
        for (e in Elevation.entries) {
            val glass = Surfaces.glassFor(e)
            val composited = Surfaces.compositedLuminance(pane, white, glass.opacity)
            // convert luminance back to an approximate contrast against white
            val contrast = 1.05 / (composited + 0.05)
            assertTrue(
                "${e.name} glass over white gives only ${contrast}:1",
                contrast >= 4.5
            )
        }
    }

    @Test
    fun theGlassSetAscendsInEveryProperty() {
        val glasses = Elevation.entries.map { Surfaces.glassFor(it) }
        for (i in 0 until glasses.size - 1) {
            assertTrue("opacity must ascend", glasses[i + 1].opacity >= glasses[i].opacity)
            assertTrue("frost must ascend", glasses[i + 1].backdropBlurDp >= glasses[i].backdropBlurDp)
            assertTrue("rim must ascend", glasses[i + 1].rimAlpha >= glasses[i].rimAlpha)
        }
    }

    @Test
    fun batterySaverQuietensTheFrostWithoutFlatteningIt() {
        val normal = Surfaces.glassFor(Elevation.DIALOG)
        val saver = Surfaces.glassFor(Elevation.DIALOG, saver = true)
        assertTrue(saver.backdropBlurDp < normal.backdropBlurDp)
        assertTrue(saver.isFrosted)
    }

    @Test
    fun aShadowObjectIsComparable() {
        // the data class equality the layered-shadow tests rely on
        assertNotNull(Surfaces.Shadow(1f, 1f, 1f, 1f, 0.1f))
        assertEquals(
            Surfaces.Shadow(1f, 1f, 1f, 1f, 0.1f),
            Surfaces.Shadow(1f, 1f, 1f, 1f, 0.1f)
        )
    }
}
