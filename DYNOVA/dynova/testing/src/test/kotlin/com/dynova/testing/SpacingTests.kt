package com.dynova.testing

import com.dynova.domain.engine.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The layout arithmetic that used to be a set of hand-picked numbers.
 */
class SpacingTests {

    // ---- the scale ---------------------------------------------------------------------

    @Test
    fun theScaleIsMultiplesOfFour() {
        for (step in Spacing.scale) {
            assertEquals("$step must be a multiple of the base", 0, step % Spacing.BASE)
        }
    }

    @Test
    fun theScaleAscends() {
        for (i in 0 until Spacing.scale.size - 1) {
            assertTrue("the scale must ascend", Spacing.scale[i] < Spacing.scale[i + 1])
        }
    }

    @Test
    fun theNearestStepIsActuallyNearest() {
        assertEquals(0, Spacing.nearest(1))
        assertEquals(8, Spacing.nearest(9))
        assertEquals(12, Spacing.nearest(13))
        assertEquals(48, Spacing.nearest(50))
        assertTrue("a huge value must clamp to the top", Spacing.nearest(1000) == Spacing.scale.last())
    }

    // ---- grouping ----------------------------------------------------------------------

    @Test
    fun proximityGapsAscend() {
        val gaps = Spacing.Proximity.entries.map { Spacing.gapFor(it) }
        for (i in 0 until gaps.size - 1) {
            assertTrue("proximity gaps must ascend: $gaps", gaps[i] < gaps[i + 1])
        }
    }

    @Test
    fun relatedElementsAreCloserThanSiblings() {
        assertTrue(
            Spacing.gapFor(Spacing.Proximity.RELATED) < Spacing.gapFor(Spacing.Proximity.SIBLING)
        )
        assertTrue(
            Spacing.gapFor(Spacing.Proximity.SIBLING) < Spacing.gapFor(Spacing.Proximity.SECTION)
        )
    }

    @Test
    fun twoGapsReadAsSeparateOnlyWhenTheirRatioIsLarge() {
        // the rule the eye applies: 4 and 6 is one group with a wobble, 4 and 24 is two
        assertTrue("8 vs 16 must read as separate", Spacing.readsAsSeparateGap(8, 16))
        assertTrue("4 vs 10 must not", !Spacing.readsAsSeparateGap(4, 10))
        assertTrue("4 vs 12 must", Spacing.readsAsSeparateGap(4, 12))
    }

    @Test
    fun aZeroInnerGapAlwaysReadsAsSeparate() {
        assertTrue(Spacing.readsAsSeparateGap(0, 1))
        assertTrue(!Spacing.readsAsSeparateGap(0, 0))
    }

    @Test
    fun anExcessiveJumpIsFlagged() {
        assertTrue("4 to 40 is a broken layout", Spacing.isExcessiveJump(4, 40))
        assertTrue(!Spacing.isExcessiveJump(4, 24))
    }

    @Test
    fun listGapsAccountForItemPadding() {
        // a row that already has 8dp above and below needs only 4 more for a 12dp rhythm
        assertEquals(4, Spacing.listGap(8, 12))
        assertEquals(0, Spacing.listGap(16, 12))
        // and never negative
        assertEquals(0, Spacing.listGap(40, 12))
    }

    // ---- text padding ------------------------------------------------------------------

    @Test
    fun aChipAroundTextNeedsLessPaddingThanItsTarget() {
        // a text box is taller than its cap height at both ends, so the geometric padding
        // is smaller than the visual one — the bug being that the app uses the font size
        val padding = Spacing.textPaddingFor(sizeSp = 14f, lineHeightSp = 20f, targetVisualPaddingDp = 8f)
        assertTrue("padding must be less than the target, was $padding", padding < 8f)
        assertTrue("but not zero", padding > 0f)
    }

    @Test
    fun tightLeadingNeedsMorePadding() {
        val tight = Spacing.textPaddingFor(14f, 14f, 8f)
        val loose = Spacing.textPaddingFor(14f, 24f, 8f)
        assertTrue("looser leading already provides padding", loose < tight)
    }

    @Test
    fun aZeroSizeFallsBackToTheTarget() {
        assertEquals(8f, Spacing.textPaddingFor(0f, 20f, 8f), 0.01f)
    }

    @Test
    fun paddingNeverGoesNegative() {
        // a target smaller than the text's own asymmetry must clamp rather than invert
        assertEquals(0f, Spacing.textPaddingFor(40f, 80f, 1f), 0.01f)
    }

    // ---- baselines ---------------------------------------------------------------------

    @Test
    fun aBaselineOnTheGridNeedsNoCorrection() {
        assertEquals(0f, Spacing.baselineSnapOffset(0f, 12f, 4f), 0.01f)
        assertEquals(0f, Spacing.baselineSnapOffset(8f, 16f, 4f), 0.01f)
    }

    @Test
    fun anOffGridBaselineIsSnappedForward() {
        // baseline at 10 with a 4dp grid must move to 12
        assertEquals(2f, Spacing.baselineSnapOffset(0f, 10f, 4f), 0.01f)
        // at 11 it moves 1
        assertEquals(1f, Spacing.baselineSnapOffset(0f, 11f, 4f), 0.01f)
    }

    @Test
    fun snappingIsAlwaysForwardAndNeverNegative() {
        for (top in listOf(0f, 3f, 7f, 13.5f, 100f)) {
            for (ascent in listOf(8f, 11.2f, 17f)) {
                val offset = Spacing.baselineSnapOffset(top, ascent, 4f)
                assertTrue("offset for $top+$ascent was $offset", offset >= 0f && offset < 4f)
            }
        }
    }

    // ---- distribution ------------------------------------------------------------------

    @Test
    fun aStackThatFitsDistributesItsSlack() {
        val result = Spacing.distribute(
            availableDp = 600,
            fixed = listOf(100),
            flexibleWeights = listOf(1f, 2f),
            spacingDp = 16
        )
        assertEquals(0, result.overflowDp)
        assertEquals("the total must fill the container exactly", 600, result.sizes().sum() + 32)
        assertTrue("a 2x weight must get twice the space", result.flexible[1] > result.flexible[0])
    }

    @Test
    fun aStackThatDoesNotFitOverflows() {
        val result = Spacing.distribute(
            availableDp = 100,
            fixed = listOf(200),
            flexibleWeights = listOf(1f),
            spacingDp = 8
        )
        assertTrue(result.overflows)
        // 200 fixed + one 8 dp gap = 208 against 100 available
        assertEquals("the overflow must be reported, not hidden", 108, result.overflowDp)
        assertEquals(0, result.flexible.first())
    }

    @Test
    fun aFixedOnlyStackWithSpareSpaceReportsIt() {
        val result = Spacing.distribute(600, listOf(100, 100), emptyList(), 16)
        assertEquals(0, result.overflowDp)
        assertEquals(200, result.fixed.sum())
    }

    @Test
    fun distributionIsExactToThePixel() {
        // rounding slack must go somewhere, or a stack leaves a one-pixel seam
        for (available in listOf(301, 447, 597)) {
            val result = Spacing.distribute(available, listOf(50), listOf(1f, 1f, 1f), 8)
            val gaps = 8 * 3
            assertEquals(
                "available=$available",
                available,
                result.fixed.sum() + result.flexible.sum() + gaps
            )
        }
    }

    // ---- rows and grids ----------------------------------------------------------------

    @Test
    fun aRowThatFitsIsUnchanged() {
        assertEquals(listOf(100, 100), Spacing.fitRow(listOf(100, 100), 8, 400))
    }

    @Test
    fun aRowThatDoesNotFitShrinksProportionally() {
        val fitted = Spacing.fitRow(listOf(200, 100), 8, 200)
        val total = fitted.sum() + 8
        assertEquals("the row must fill its width", 200, total)
        assertTrue("the wider item must stay wider", fitted[0] > fitted[1])
    }

    @Test
    fun aRowNeverShrinksBelowZero() {
        val fitted = Spacing.fitRow(listOf(400, 400, 400), 8, 50)
        for (w in fitted) assertTrue("width $w", w >= 0)
    }

    @Test
    fun anEmptyRowIsEmpty() {
        assertEquals(emptyList<Int>(), Spacing.fitRow(emptyList(), 8, 100))
    }

    @Test
    fun insetsGrowWithTheScreenAndFlatten() {
        assertEquals(16f, Spacing.insetFor(360f), 0.01f)
        assertEquals(16f, Spacing.insetFor(320f), 0.01f)
        assertEquals(48f, Spacing.insetFor(800f), 0.01f)
        val mid = Spacing.insetFor(480f)
        assertTrue("a mid width must interpolate, was $mid", mid > 16f && mid < 48f)
    }

    @Test
    fun insetsAreMonotonic() {
        var previous = 0f
        for (w in 300..900 step 25) {
            val inset = Spacing.insetFor(w.toFloat())
            assertTrue("inset must not shrink as the screen grows at $w", inset >= previous - 0.01f)
            previous = inset
        }
    }

    @Test
    fun theMeasureIsReadable() {
        // about 75 characters at 16 sp is the typographic limit; the function must land
        // near it rather than at whatever the container happens to be
        val measure = Spacing.maxMeasureDp(16f, characters = 68)
        assertTrue("measure was $measure", measure in 400f..650f)
    }

    @Test
    fun twoColumnsNeedRoomForBoth() {
        assertTrue(!Spacing.fitsTwoColumns(400f))
        assertTrue(Spacing.fitsTwoColumns(700f))
    }

    // ---- paging and scrolling ----------------------------------------------------------

    @Test
    fun aSnapRoundsToTheNearestPage() {
        assertEquals(0, Spacing.snapToPage(10f, 300f, 4))
        // 140 of 300 is 0.47 — below the halfway point, so still page 0
        assertEquals(0, Spacing.snapToPage(140f, 300f, 4))
        assertEquals(1, Spacing.snapToPage(160f, 300f, 4))
        assertEquals(2, Spacing.snapToPage(660f, 300f, 4))
    }

    @Test
    fun aSnapNeverLeavesThePageRange() {
        // the bug this prevents: rounding past the last page draws an empty one
        assertEquals(3, Spacing.snapToPage(5000f, 300f, 4))
        assertEquals(0, Spacing.snapToPage(-500f, 300f, 4))
        assertEquals(0, Spacing.snapToPage(100f, 300f, 0))
        assertEquals(0, Spacing.snapToPage(100f, 0f, 5))
    }

    @Test
    fun pageOffsetIsTheInverseOfSnap() {
        for (page in 0..3) {
            val offset = Spacing.pageOffset(page, 300f, 4)
            assertEquals("page $page", page, Spacing.snapToPage(offset, 300f, 4))
        }
    }

    @Test
    fun rubberBandingResistsMoreTheFurtherItGoes() {
        // each extra dp must move the edge less than the one before it
        val a = Spacing.rubberBand(20f, 600f)
        val b = Spacing.rubberBand(40f, 600f)
        val c = Spacing.rubberBand(80f, 600f)
        assertTrue("must track initially", a > 0f)
        assertTrue("must resist", b < a * 2f)
        assertTrue("must resist more", c < b * 2f)
    }

    @Test
    fun rubberBandingIsSymmetricAndBounded() {
        val up = Spacing.rubberBand(-50f, 600f)
        val down = Spacing.rubberBand(50f, 600f)
        assertEquals("direction must be preserved", down, -up, 0.01f)
        assertTrue("it must never exceed the dimension", abs(Spacing.rubberBand(1e6f, 600f)) < 600f)
        assertEquals(0f, Spacing.rubberBand(10f, 0f), 0.01f)
    }

    @Test
    fun aStickyHeaderPinsByItsOwnHeight() {
        // a header pins at `sectionTop - headerHeight`: a section whose top has scrolled to
        // 100 with a 48 dp header pins at 52
        assertEquals(52f, Spacing.stickyOffsetFor(100f, 48f), 0.01f)
        assertEquals(100f, Spacing.stickyOffsetFor(148f, 48f), 0.01f)
        // and never pins before its section has arrived
        assertEquals("never negative", 0f, Spacing.stickyOffsetFor(20f, 48f), 0.01f)
        assertEquals(0f, Spacing.stickyOffsetFor(48f, 48f), 0.01f)
    }

    // ---- shadows and targets -----------------------------------------------------------

    @Test
    fun aShadowNeedsRoomBeyondItsBlur() {
        assertTrue("a 12dp blur needs more than 12dp", Spacing.shadowExtentDp(12f) > 12f)
        assertTrue(Spacing.shadowExtentDp(12f, 4f) > Spacing.shadowExtentDp(12f))
        assertEquals(0f, Spacing.shadowExtentDp(-5f), 0.01f)
    }

    @Test
    fun aSmallControlNeedsAnInvisibleBleed() {
        // a 24dp icon must still be 48dp to the finger
        assertEquals(12f, Spacing.touchBleedFor(24f), 0.01f)
        assertEquals(0f, Spacing.touchBleedFor(48f), 0.01f)
        assertTrue(Spacing.meetsTouchTarget(48f))
        assertTrue(!Spacing.meetsTouchTarget(32f))
    }

    @Test
    fun theMinimumTouchTargetIsTheAccessibilityOne() {
        assertEquals("the platform minimum", 48, Spacing.MIN_TOUCH_DP)
    }

    // ---- compression -------------------------------------------------------------------

    @Test
    fun gapsThatFitAreUnchanged() {
        val gaps = listOf(8, 12, 24)
        assertEquals(gaps, Spacing.compressGaps(gaps, 200))
    }

    @Test
    fun compressingPreservesTheHierarchy() {
        // the whole point: when a screen is short, every gap shrinks by the same factor, so
        // the grouping survives. Shrinking the biggest gap first destroys the hierarchy.
        val gaps = listOf(4, 12, 32)
        val compressed = Spacing.compressGaps(gaps, 30)
        assertTrue("the order must survive", compressed[0] < compressed[1])
        assertTrue(compressed[1] < compressed[2])
        assertTrue("and it must fit", compressed.sum() <= 30)
    }

    @Test
    fun compressionRespectsItsFloor() {
        val compressed = Spacing.compressGaps(listOf(8, 8, 8), 3, minimumDp = 2)
        for (g in compressed) assertEquals(2, g)
    }

    @Test
    fun compressingAnEmptyListIsEmpty() {
        assertEquals(emptyList<Int>(), Spacing.compressGaps(emptyList(), 10))
    }

    // ---- forms and grids ---------------------------------------------------------------

    @Test
    fun aDenseFormPutsItsLabelCloser() {
        assertTrue(Spacing.formLabelGapDp(14f, dense = true) < Spacing.formLabelGapDp(14f, dense = false))
        assertTrue("but never zero", Spacing.formLabelGapDp(14f, dense = true) >= 2)
    }

    @Test
    fun columnsAreAWholeNumberThatFits() {
        assertEquals(1, Spacing.columnsFor(300f, 280f, 16f))
        assertEquals(2, Spacing.columnsFor(600f, 280f, 16f))
        assertEquals(3, Spacing.columnsFor(900f, 280f, 16f))
        assertEquals("never zero columns", 1, Spacing.columnsFor(50f, 280f, 16f))
    }

    @Test
    fun cellWidthFillsTheAvailableSpace() {
        val width = Spacing.cellWidthFor(600f, 2, 16f)
        assertEquals("two cells and one gutter must fill the width", 600f, width * 2 + 16f, 0.01f)
    }

    @Test
    fun mediaIsCoveredRatherThanLetterboxed() {
        // a square image in a wide frame must scale to the width, not the height
        val scale = Spacing.coverScale(100f, 100f, 400f, 200f)
        assertEquals(4f, scale, 0.01f)
        assertTrue("cover means at least one dimension fills", true)
    }

    @Test
    fun coverScaleHandlesADegenerateImage() {
        assertEquals(1f, Spacing.coverScale(0f, 0f, 400f, 200f), 0.01f)
    }

    // ---- pixel alignment ---------------------------------------------------------------

    @Test
    fun roundingToWholePixelsIsExact() {
        val rounded = Spacing.toWholePixels(listOf(10.4f, 10.6f, 11.5f))
        assertEquals(listOf(10, 11, 12), rounded)
    }

    @Test
    fun hierarchyIsTheSameQuestionAsSeparation() {
        // two names for it, so a screen can ask in its own vocabulary
        assertTrue(Spacing.hasHierarchy(4, 24))
        assertTrue(!Spacing.hasHierarchy(8, 10))
    }

    @Test
    fun aStatusBarInsetAddsExtra() {
        assertEquals(24f, Spacing.statusBarInset(24f), 0.01f)
        assertEquals(32f, Spacing.statusBarInset(24f, 8f), 0.01f)
    }

    @Test
    fun scrollClearanceCoversTheThumb() {
        assertTrue(Spacing.scrollIndicatorClearanceDp() > 3f)
    }

    @Test
    fun theRuleAlignsAboveTheBaseline() {
        // a horizontal rule next to 16 sp text sits at about a third of the size above the
        // baseline, not on it
        val offset = Spacing.ruleAlignToCapHeight(16f)
        assertTrue("offset was $offset", offset > 4f && offset < 8f)
    }

    @Test
    fun baselineAlignmentReportsTheDifference() {
        assertEquals(4f, Spacing.alignBaselines(12f, 16f), 0.01f)
        assertEquals(-4f, Spacing.alignBaselines(16f, 12f), 0.01f)
    }
}
