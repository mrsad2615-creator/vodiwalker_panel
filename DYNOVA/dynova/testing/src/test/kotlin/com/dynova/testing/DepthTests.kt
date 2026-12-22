package com.dynova.testing

import com.dynova.domain.engine.Depth
import com.dynova.domain.engine.Depth.Layer
import com.dynova.domain.engine.Depth.Placement
import com.dynova.domain.engine.Depth.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The layer stack: what is in front of what, and why.
 */
class DepthTests {

    // ---- the stack ---------------------------------------------------------------------

    @Test
    fun theLayersAscendInZ() {
        val values = Layer.entries.map { it.z }
        for (i in 0 until values.size - 1) {
            assertTrue("layers must ascend: $values", values[i] < values[i + 1])
        }
    }

    @Test
    fun everyLayerLeavesRoomAboveIt() {
        // the gap is deliberate: siblings inside a layer need to overlap without escaping it
        for (layer in Layer.entries) {
            val next = Layer.entries.getOrNull(layer.ordinal + 1) ?: continue
            assertTrue(
                "${layer.name} has only ${next.z - layer.z} units before ${next.name}",
                next.z - layer.z >= 20
            )
        }
    }

    @Test
    fun aCeilingSitsBelowTheNextLayer() {
        assertEquals(Layer.CONTENT.z - 1, Layer.BACKGROUND.ceiling())
        assertEquals(Layer.BUBBLE.z - 1, Layer.ISLAND.ceiling())
        for (layer in Layer.entries) {
            val next = Layer.entries.getOrNull(layer.ordinal + 1) ?: continue
            assertTrue("${layer.name} ceiling must be under ${next.name}", layer.ceiling() < next.z)
        }
    }

    @Test
    fun theTopLayerIsNotCappedByItself() {
        assertTrue(Layer.SYSTEM.ceiling() > Layer.SYSTEM.z)
    }

    @Test
    fun isAboveComparesLayers() {
        assertTrue(Layer.DIALOG.isAbove(Layer.SHEET))
        assertTrue(!Layer.SHEET.isAbove(Layer.DIALOG))
        assertTrue(!Layer.SHEET.isAbove(Layer.SHEET))
    }

    @Test
    fun theModalLayersAreTheOnesThatBlock() {
        assertTrue(Layer.SHEET.isModal)
        assertTrue(Layer.DIALOG.isModal)
        assertTrue(Layer.SYSTEM.isModal)
        assertTrue("content is not a modal", !Layer.CONTENT.isModal)
        assertTrue("the island is not a modal", !Layer.ISLAND.isModal)
        assertTrue("a banner is transient, not modal", !Layer.BANNER.isModal)
    }

    @Test
    fun everyLayerKnowsWhatIsBeneathIt() {
        assertNull("nothing is beneath the background", Layer.BACKGROUND.below())
        assertEquals(Layer.ISLAND, Layer.BUBBLE.below())
        assertEquals(Layer.BANNER, Layer.SYSTEM.below())
    }

    // ---- placement ---------------------------------------------------------------------

    @Test
    fun aPlacementComputesItsZ() {
        assertEquals(200, Placement(Layer.ISLAND).z)
        assertEquals(212, Placement(Layer.ISLAND, 12).z)
    }

    @Test
    fun aPlacementRejectsAnOffsetPastItsLayer() {
        var threw = false
        try {
            Placement(Layer.ISLAND, 100)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("an offset of 100 would leave the layer", threw)
    }

    @Test
    fun nudgingStaysInsideTheLayer() {
        val p = Placement(Layer.ISLAND, 0)
        assertEquals(5, p.nudged(5).offset)
        assertEquals("the clamp is the layer band, not a shared 99", 49, p.nudged(500).offset)
        assertEquals(0, p.nudged(-500).offset)
    }

    @Test
    fun aNudgedPlacementRemainsLegal() {
        val p = Placement(Layer.BUBBLE, 40).nudged(20)
        assertTrue("the clamp must keep it legal", Depth.isLegal(p))
    }

    @Test
    fun placementsCompareByZNotByLayer() {
        // two bubbles at different offsets are ordered within their own layer
        val low = Placement(Layer.BUBBLE, 2)
        val high = Placement(Layer.BUBBLE, 40)
        assertTrue(high.isAbove(low))
        assertTrue(!low.isAbove(high))
    }

    @Test
    fun everySurfaceHasADefaultPlacement() {
        for (surface in Surface.entries) {
            val p = Depth.placementOf(surface)
            assertTrue("${surface.name} must be legal", Depth.isLegal(p))
        }
    }

    @Test
    fun theSurfaceTableMatchesTheLayerOrder() {
        // the ordering that matters: an island above content, a bubble above the island, a
        // sheet above chrome, a dialog above a sheet, a system prompt above everything
        fun z(s: Surface) = Depth.placementOf(s).z
        assertTrue(z(Surface.SCROLLING_CONTENT) < z(Surface.ISLAND))
        assertTrue(z(Surface.ISLAND) < z(Surface.DETACHED_BUBBLE))
        assertTrue(z(Surface.TOOLBAR) < z(Surface.BOTTOM_SHEET))
        assertTrue(z(Surface.BOTTOM_SHEET) < z(Surface.DIALOG))
        assertTrue(z(Surface.DIALOG) < z(Surface.TOAST))
        assertTrue(z(Surface.TOAST) < z(Surface.SYSTEM_PROMPT))
    }

    @Test
    fun aBubbleIsAboveTheIslandItDetachedFrom() {
        // the specific bug the layer stack prevents: a detached bubble drawn behind the
        // capsule that spawned it
        assertTrue(
            Depth.placementOf(Surface.DETACHED_BUBBLE).isAbove(Depth.placementOf(Surface.ISLAND))
        )
    }

    @Test
    fun aDialogIsAboveASheet() {
        assertTrue(
            Depth.placementOf(Surface.DIALOG).isAbove(Depth.placementOf(Surface.BOTTOM_SHEET))
        )
    }

    // ---- draw order --------------------------------------------------------------------

    @Test
    fun drawOrderSortsBottomToTop() {
        val placements = listOf(
            Placement(Layer.DIALOG),
            Placement(Layer.BACKGROUND),
            Placement(Layer.ISLAND)
        )
        val ordered = Depth.drawOrder(placements)
        assertEquals(Layer.BACKGROUND, ordered[0].layer)
        assertEquals(Layer.ISLAND, ordered[1].layer)
        assertEquals(Layer.DIALOG, ordered[2].layer)
    }

    @Test
    fun drawOrderIsStableForEquals() {
        // two rows in the same layer must not shuffle on recomposition
        val a = Placement(Layer.CONTENT, 5)
        val b = Placement(Layer.CONTENT, 5)
        assertEquals(listOf(a, b), Depth.drawOrder(listOf(a, b)))
        assertEquals(listOf(b, a), Depth.drawOrder(listOf(b, a)))
    }

    @Test
    fun theTopmostAndBottommostAreFound() {
        val placements = listOf(
            Placement(Layer.CONTENT),
            Placement(Layer.DIALOG),
            Placement(Layer.ISLAND)
        )
        assertEquals(Layer.DIALOG, Depth.topmost(placements)!!.layer)
        assertEquals(Layer.CONTENT, Depth.bottommost(placements)!!.layer)
        assertNull(Depth.topmost(emptyList()))
        assertNull(Depth.bottommost(emptyList()))
    }

    @Test
    fun onlyPlacementsInOneLayerCanInterleave() {
        assertTrue(Depth.canInterleave(Placement(Layer.BUBBLE, 1), Placement(Layer.BUBBLE, 9)))
        assertTrue(!Depth.canInterleave(Placement(Layer.BUBBLE, 1), Placement(Layer.SHEET, 1)))
        assertTrue(!Depth.canInterleave(Placement(Layer.BUBBLE, 1), Placement(Layer.BUBBLE, 1)))
    }

    // ---- the scrim ---------------------------------------------------------------------

    @Test
    fun aScrimSitsDirectlyBeneathItsModal() {
        val dialog = Placement(Layer.DIALOG, 10)
        val scrim = Depth.scrimFor(dialog)
        assertEquals(Layer.DIALOG, scrim.layer)
        assertEquals(9, scrim.offset)
        assertTrue(dialog.isAbove(scrim))
    }

    @Test
    fun aScrimAtTheBottomOfItsLayerDoesNotGoNegative() {
        val scrim = Depth.scrimFor(Placement(Layer.DIALOG, 0))
        assertEquals(0, scrim.offset)
        assertTrue(Depth.isLegal(scrim))
    }

    @Test
    fun dimmingGrowsWithDepthAndSaturates() {
        assertEquals(0f, Depth.dimmingFor(0), 0.001f)
        val one = Depth.dimmingFor(1)
        val three = Depth.dimmingFor(3)
        val nine = Depth.dimmingFor(9)
        assertTrue("one layer down must dim", one > 0f)
        assertTrue("deeper must dim more", three > one)
        assertTrue("but it must saturate", nine <= 0.56f)
    }

    @Test
    fun dimmingIsMonotonic() {
        var previous = -1f
        for (d in 0..8) {
            val v = Depth.dimmingFor(d)
            assertTrue("dimming must not fall at $d", v >= previous - 1e-6f)
            previous = v
        }
    }

    // ---- interaction -------------------------------------------------------------------

    @Test
    fun aScrimBlocksWhatIsBeneathIt() {
        val content = Placement(Layer.CONTENT)
        val dialog = Placement(Layer.DIALOG)
        assertTrue(
            "a dialog must make the content beneath it untouchable",
            !Depth.isInteractive(content, listOf(dialog))
        )
    }

    @Test
    fun aBannerDoesNotBlockWhatIsBeneathIt() {
        // the important distinction: a toast covers a corner, not the screen
        val content = Placement(Layer.CONTENT)
        val toast = Placement(Layer.BANNER)
        assertTrue(Depth.isInteractive(content, listOf(toast)))
    }

    @Test
    fun somethingAboveIsNotBlockedByWhatIsBelow() {
        val dialog = Placement(Layer.DIALOG)
        val sheet = Placement(Layer.SHEET)
        assertTrue(Depth.isInteractive(dialog, listOf(sheet)))
    }

    @Test
    fun nothingBlocksAnUnobstructedSurface() {
        assertTrue(Depth.isInteractive(Placement(Layer.CONTENT), emptyList()))
    }

    // ---- shadows and parallax ----------------------------------------------------------

    @Test
    fun aSurfaceOverAnotherLosesMostOfItsShadow() {
        val dialog = Placement(Layer.DIALOG)
        val sheet = Placement(Layer.SHEET)
        val overFlat = Depth.shadowStrengthFor(dialog, null)
        val overSheet = Depth.shadowStrengthFor(dialog, sheet)
        assertEquals(1f, overFlat, 0.01f)
        assertTrue("a nested surface casts almost nothing, was $overSheet", overSheet < 0.3f)
    }

    @Test
    fun aSurfaceBelowItsBackdropCastsNothing() {
        assertEquals(
            0f,
            Depth.shadowStrengthFor(Placement(Layer.SHEET), Placement(Layer.DIALOG)),
            0.001f
        )
    }

    @Test
    fun parallaxRatesDescendFromForegroundToBackground() {
        assertTrue("the background moves slowest", Depth.parallaxRate(Layer.BACKGROUND) < Depth.parallaxRate(Layer.CONTENT))
        assertTrue("the island moves faster than content", Depth.parallaxRate(Layer.ISLAND) > Depth.parallaxRate(Layer.CONTENT))
    }

    @Test
    fun overlaysDoNotScroll() {
        for (layer in listOf(Layer.SHEET, Layer.DIALOG, Layer.BANNER, Layer.SYSTEM, Layer.CHROME)) {
            assertTrue("${layer.name} must be fixed", Depth.isFixed(layer))
            assertEquals(0f, Depth.offsetFor(layer, 500f), 0.001f)
        }
    }

    @Test
    fun contentScrollsOppositeToTheScrollOffset() {
        val offset = Depth.offsetFor(Layer.CONTENT, 100f)
        assertEquals(-100f, offset, 0.01f)
        // the island moves slightly further, which is what makes the scroll feel like depth
        assertTrue(Depth.offsetFor(Layer.ISLAND, 100f) < offset)
    }

    @Test
    fun parallaxRatesAreBounded() {
        for (layer in Layer.entries) {
            val rate = Depth.parallaxRate(layer)
            assertTrue("${layer.name} rate $rate", rate in 0f..1.5f)
        }
    }

    @Test
    fun occlusionByChromeIsDetected() {
        assertTrue(Depth.isOccludedByChrome(contentTopDp = -60f, chromeHeightDp = 48f))
        assertTrue(!Depth.isOccludedByChrome(contentTopDp = 20f, chromeHeightDp = 48f))
    }

    // ---- assembly ----------------------------------------------------------------------

    @Test
    fun aLegalScreenAssembles() {
        val assembly = Depth.assemble(
            listOf(
                Placement(Layer.BACKGROUND),
                Placement(Layer.CONTENT),
                Placement(Layer.ISLAND)
            )
        )
        assertTrue(assembly.isValid)
        assertEquals(3, assembly.ordered.size)
        assertEquals(Layer.ISLAND, assembly.top!!.layer)
    }

    @Test
    fun anOutOfLayerPlacementCannotEvenBeBuilt() {
        // The strongest form of this: the constructor refuses, so the illegal placement the
        // first version of assemble() had to report can no longer exist. assemble() still
        // checks, because a Placement can arrive from elsewhere, but the primary guard is
        // the type.
        var threw = false
        try {
            Placement(Layer.ISLAND, 99)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("an offset past the layer band must be rejected at construction", threw)
    }

    @Test
    fun aLegalAssemblyHasNothingToReport() {
        val assembly = Depth.assemble(
            listOf(Placement(Layer.ISLAND, 0), Placement(Layer.ISLAND, 49), Placement(Layer.CONTENT))
        )
        assertTrue(assembly.isValid)
        assertEquals(0, assembly.illegal.size)
    }

    @Test
    fun layerCountCountsDistinctLayers() {
        val assembly = Depth.assemble(
            listOf(
                Placement(Layer.ISLAND, 0),
                Placement(Layer.ISLAND, 10),
                Placement(Layer.CONTENT)
            )
        )
        assertEquals(2, assembly.layerCount)
    }

    @Test
    fun backDismissesTheTopmostModal() {
        val placements = listOf(
            Placement(Layer.CONTENT),
            Placement(Layer.SHEET),
            Placement(Layer.DIALOG),
            Placement(Layer.BANNER)
        )
        val dismissible = Depth.dismissibleOnBack(placements)
        assertNotNull(dismissible)
        assertEquals("a dialog above a sheet is dismissed first", Layer.DIALOG, dismissible!!.layer)
    }

    @Test
    fun backDoesNothingWhenNothingIsModal() {
        assertNull(Depth.dismissibleOnBack(listOf(Placement(Layer.CONTENT), Placement(Layer.ISLAND))))
    }

    @Test
    fun aBannerIsNotDismissedByBack() {
        // a toast is transient; back should not be consumed by it
        assertNull(Depth.dismissibleOnBack(listOf(Placement(Layer.BANNER))))
    }

    @Test
    fun overStackingIsDetected() {
        val four = listOf(
            Placement(Layer.CONTENT),
            Placement(Layer.ISLAND),
            Placement(Layer.SHEET),
            Placement(Layer.DIALOG)
        )
        assertTrue("four layers is fine", !Depth.isOverStacked(four))
        val six = four + listOf(Placement(Layer.BANNER), Placement(Layer.SYSTEM))
        assertTrue("six layers leaves no content", Depth.isOverStacked(six))
    }

    @Test
    fun theOverStackLimitIsStatedOnce() {
        assertEquals(4, Depth.MAX_SIMULTANEOUS_SURFACES)
    }

    // ---- separation --------------------------------------------------------------------

    @Test
    fun aDetachedBubbleMeasuresItsGapToTheCapsule() {
        val capsule = Placement(Layer.ISLAND)
        val bubble = Placement(Layer.BUBBLE)
        assertEquals(Layer.BUBBLE.z - Layer.ISLAND.z, Depth.gapToAbove(capsule, bubble))
        assertNull(Depth.gapToAbove(bubble, capsule))
        assertNull(Depth.gapToAbove(bubble, null))
    }

    @Test
    fun stackingBubblesGoOnTopInOrder() {
        val zs = (0..5).map { Depth.bubbleZ(it) }
        for (i in 0 until zs.size - 1) {
            assertTrue("later bubbles must be above earlier ones: $zs", zs[i] < zs[i + 1])
        }
    }

    @Test
    fun bubbleZStaysInsideItsLayer() {
        for (i in listOf(0, 1, 50, 500)) {
            val z = Depth.bubbleZ(i)
            assertTrue("bubble $i at $z escaped its layer", z in Layer.BUBBLE.z..Layer.BUBBLE.ceiling())
        }
    }

    @Test
    fun stackingToastsGoOnTopInOrder() {
        val zs = (0..4).map { Depth.toastZ(it) }
        for (i in 0 until zs.size - 1) {
            assertTrue(zs[i] < zs[i + 1])
        }
    }

    @Test
    fun aPlacementCanBePlacedDirectlyAboveAnother() {
        val a = Placement(Layer.BUBBLE, 4)
        val b = Placement(Layer.BUBBLE, Depth.offsetAbove(a))
        assertTrue(b.isAbove(a))
        assertEquals(5, b.offset)
    }

    @Test
    fun offsetAboveIsCappedAtTheLayerTop() {
        assertEquals(Layer.BUBBLE.maxOffset(), Depth.offsetAbove(Placement(Layer.BUBBLE, Layer.BUBBLE.maxOffset())))
    }

    @Test
    fun everyLayerStaysInsideItsBand() {
        // the property that makes the whole model sound: whatever a layer's band is, its
        // offsets cannot leave it and cannot reach the layer above
        for (layer in Layer.entries) {
            val top = Placement(layer, layer.maxOffset())
            assertTrue("${layer.name} ceiling breached", top.z <= layer.ceiling())
            val above = Layer.entries.getOrNull(layer.ordinal + 1)
            if (above != null) {
                assertTrue("${layer.name} reaches ${above.name}", top.z < above.z)
            }
        }
    }

    @Test
    fun theBaseOfALayerIsRecognised() {
        assertTrue(Depth.isBaseOfLayer(Placement(Layer.SHEET)))
        assertTrue(!Depth.isBaseOfLayer(Placement(Layer.SHEET, 3)))
    }

    // ---- geometry ----------------------------------------------------------------------

    @Test
    fun overlapAreaIsComputed() {
        // two 10x10 squares offset by 5 in both axes overlap by 5x5
        assertEquals(25f, Depth.overlapArea(0f, 0f, 10f, 10f, 5f, 5f, 10f, 10f), 0.01f)
        assertEquals(0f, Depth.overlapArea(0f, 0f, 10f, 10f, 20f, 20f, 10f, 10f), 0.01f)
    }

    @Test
    fun aFullyContainedRectOverlapsFully() {
        assertEquals(4f, Depth.overlapArea(0f, 0f, 10f, 10f, 3f, 3f, 2f, 2f), 0.01f)
    }

    @Test
    fun separationIsOnlyPaidForWhenOverlapping() {
        assertTrue(Depth.needsSeparation(0f, 0f, 50f, 50f, 10f, 10f, 50f, 50f))
        assertTrue(!Depth.needsSeparation(0f, 0f, 50f, 50f, 200f, 200f, 50f, 50f))
    }

    @Test
    fun aSmallOverlapIsBelowTheThreshold() {
        // a single shared pixel is not worth a shadow
        assertTrue(!Depth.needsSeparation(0f, 0f, 10f, 10f, 9.8f, 0f, 10f, 10f, minimumOverlapDp2 = 4f))
    }

    @Test
    fun offScreenIsDetected() {
        assertTrue(Depth.isOffScreen(offsetX = -100f, width = 90f, screenWidth = 400f))
        assertTrue(Depth.isOffScreen(offsetX = 400f, width = 90f, screenWidth = 400f))
        assertTrue(!Depth.isOffScreen(offsetX = 100f, width = 90f, screenWidth = 400f))
    }

    @Test
    fun anEdgeTouchingSurfaceIsNotOffScreen() {
        assertTrue(!Depth.isOffScreen(offsetX = 0f, width = 100f, screenWidth = 400f))
        assertTrue(!Depth.isOffScreen(offsetX = 300f, width = 100f, screenWidth = 400f))
    }

    @Test
    fun layersBetweenCountsOrdinalDistance() {
        assertEquals(0, Depth.layersBetween(Placement(Layer.ISLAND), Placement(Layer.ISLAND)))
        assertEquals(1, Depth.layersBetween(Placement(Layer.ISLAND), Placement(Layer.BUBBLE)))
        // CONTENT -> ISLAND -> BUBBLE -> CHROME -> SHEET -> SCRIM -> DIALOG is six steps,
        // and the function is defined as ordinal distance rather than as a count of layers
        // in between, so this is the answer it must give
        assertEquals(6, Depth.layersBetween(Placement(Layer.CONTENT), Placement(Layer.DIALOG)))
    }

    @Test
    fun zDistanceIsAbsolute() {
        val a = Placement(Layer.CONTENT)
        val b = Placement(Layer.ISLAND)
        assertEquals(100, Depth.zDistance(a, b))
        assertEquals(100, Depth.zDistance(b, a))
    }

    @Test
    fun sameLayerIgnoresOffset() {
        assertTrue(Depth.sameLayer(Placement(Layer.SHEET, 0), Placement(Layer.SHEET, 40)))
        assertTrue(!Depth.sameLayer(Placement(Layer.SHEET), Placement(Layer.DIALOG)))
    }

    @Test
    fun aCollisionIsReportedOnlyAtTheCeiling() {
        assertNull(Depth.Placement(Layer.ISLAND, 0).collidesWith())
        assertNull(Depth.Placement(Layer.ISLAND, 48).collidesWith())
        assertEquals(Layer.BUBBLE, Depth.Placement(Layer.ISLAND, 49).collidesWith())
    }
}
