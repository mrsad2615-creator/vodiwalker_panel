package com.dynova.testing

import com.dynova.domain.engine.TypeRamp
import com.dynova.domain.engine.TypeRole
import com.dynova.domain.engine.TypeScript
import org.junit.Assert.*
import org.junit.Test

/**
 * The type scale, and the measurement the layout never had.
 *
 * Thirteen `TextStyle`s with hand-picked sizes, and no way to answer the two questions the
 * layout needs: will this string fit, and how wide will this number be so I can reserve the
 * space now. Both were answered after drawing, which is why the capsule resized when a
 * countdown gained a digit and why the notification label clipped on some devices only.
 */
class TypeRampTests {

    // ---------------------------------------------------------------- the ramp

    @Test
    fun theRampDescendsFromDisplayToCaption() {
        val sizes = listOf(
            TypeRole.DISPLAY, TypeRole.DISPLAY_COMPACT, TypeRole.TITLE_LARGE,
            TypeRole.TITLE, TypeRole.BODY, TypeRole.LABEL, TypeRole.CAPTION
        ).map { TypeRamp.step(it, TypeScript.LATIN).sizeSp }
        for (i in 1 until sizes.size) {
            assertTrue("size ${sizes[i]} must be under ${sizes[i - 1]}", sizes[i] < sizes[i - 1])
        }
    }

    @Test
    fun bothScriptsShareSizesSoALanguageChangeDoesNotReflowTheLayout() {
        for (role in TypeRole.values()) {
            val latin = TypeRamp.step(role, TypeScript.LATIN)
            val persian = TypeRamp.step(role, TypeScript.PERSIAN)
            assertEquals("$role size must not depend on the language", latin.sizeSp, persian.sizeSp, 1e-6f)
            assertEquals("$role line height must not either", latin.lineHeightSp, persian.lineHeightSp, 1e-6f)
            assertEquals(latin.weight, persian.weight)
        }
    }

    @Test
    fun lineHeightNeverCropsADescender() {
        // anything under 1.1 clips a Persian descender, which is the most common way a
        // bilingual app breaks on one language and not the other
        for (role in TypeRole.values()) {
            val step = TypeRamp.step(role, TypeScript.PERSIAN)
            assertTrue("$role leading is ${step.leading}", step.leading >= 1.10f)
        }
    }

    @Test
    fun displayTextIsTighterThanBodyText() {
        // optical truth: big text needs negative tracking, small text needs positive
        val display = TypeRamp.step(TypeRole.DISPLAY, TypeScript.LATIN)
        val body = TypeRamp.step(TypeRole.BODY, TypeScript.LATIN)
        assertTrue("display should be tighter", display.trackingEm < body.trackingEm)
    }

    // ---------------------------------------------------------------- tracking

    @Test
    fun persianIsNeverTracked() {
        // Arabic letters join; tracking breaks the joins and the word visibly falls apart
        for (role in TypeRole.values()) {
            assertEquals("$role must not be tracked in Persian",
                0f, TypeRamp.step(role, TypeScript.PERSIAN).trackingEm, 1e-6f)
            assertEquals(0f, TypeRamp.step(role, TypeScript.PERSIAN).trackingSp, 1e-6f)
        }
    }

    @Test
    fun trackingIsZeroAtTheOpticalNeutralSize() {
        assertEquals(0f, TypeRamp.tracking(TypeRamp.OPTICAL_NEUTRAL_SP, TypeScript.LATIN), 1e-5f)
    }

    @Test
    fun trackingClosesAboveTheNeutralSizeAndOpensBelowIt() {
        assertTrue(TypeRamp.tracking(24f, TypeScript.LATIN) < 0f)
        assertTrue(TypeRamp.tracking(48f, TypeScript.LATIN) < 0f)
        assertTrue(TypeRamp.tracking(14f, TypeScript.LATIN) > 0f)
        assertTrue(TypeRamp.tracking(12f, TypeScript.LATIN) > 0f)
    }

    @Test
    fun trackingIsBoundedAtBothEnds() {
        for (size in listOf(1f, 8f, 12f, 48f, 200f, 1_000f)) {
            val t = TypeRamp.tracking(size, TypeScript.LATIN)
            assertTrue("$size sp tracked $t", t in TypeRamp.MAX_TRACKING_EM..TypeRamp.MIN_TRACKING_EM)
        }
    }

    @Test
    fun trackingIsMonotonicInSize() {
        // a curve that reverses would put a seam where two roles share a size
        var previous = TypeRamp.tracking(8f, TypeScript.LATIN)
        var size = 9f
        while (size <= 64f) {
            val t = TypeRamp.tracking(size, TypeScript.LATIN)
            assertTrue("tracking reversed at $size sp: $previous -> $t", t <= previous + 1e-6f)
            previous = t
            size += 1f
        }
    }

    @Test
    fun aNonsenseSizeGetsNoTracking() {
        assertEquals(0f, TypeRamp.tracking(0f, TypeScript.LATIN), 1e-6f)
        assertEquals(0f, TypeRamp.tracking(-10f, TypeScript.LATIN), 1e-6f)
        assertEquals(0f, TypeRamp.tracking(Float.NaN, TypeScript.LATIN), 1e-6f)
    }

    @Test
    fun trackingScalesWithSizeSoItStaysOpticallyConstant() {
        // the old scale added -0.3 sp at 22 sp and -0.15 sp at 17 sp, which is a different
        // optical amount at each size because the numbers were picked by eye
        val big = TypeRamp.step(TypeRole.DISPLAY, TypeScript.LATIN)
        val small = TypeRamp.step(TypeRole.LABEL, TypeScript.LATIN)
        // em is the unit, so trackingSp / sizeSp must equal trackingEm exactly
        assertEquals(big.trackingEm, big.trackingSp / big.sizeSp, 1e-5f)
        assertEquals(small.trackingEm, small.trackingSp / small.sizeSp, 1e-5f)
    }

    // ---------------------------------------------------------------- fitting

    @Test
    fun textFitsWhenThereIsRoom() {
        assertTrue(TypeRamp.fits("Ready", TypeRole.BODY, TypeScript.LATIN, 400f, 2.75f))
    }

    @Test
    fun textDoesNotFitInAnImpossibleSpace() {
        assertFalse(TypeRamp.fits("A very long notification title", TypeRole.TITLE, TypeScript.LATIN, 60f, 2.75f))
    }

    @Test
    fun theDisplayRoleIsTooBigForTheCapsule() {
        // the real case: "88:88" at 48 sp is far wider than a 44 dp capsule pillar
        assertFalse(TypeRamp.fits("88:88", TypeRole.DISPLAY, TypeScript.LATIN, 96f, 2.75f))
    }

    @Test
    fun theMeasuringIsConservativelyGenerous() {
        // a shrink for no reason is invisible; a clip is not
        val width = TypeRamp.textWidthDp("Ready", TypeRole.BODY, TypeScript.LATIN, 2.75f)
        assertTrue("the fit decision allows a margin", width < 400f)
        assertTrue(TypeRamp.SAFETY_MARGIN > 0f)
    }

    @Test
    fun aZeroAvailableWidthFitsOnlyEmptyText() {
        assertTrue(TypeRamp.fits("", TypeRole.BODY, TypeScript.LATIN, 0f, 2.75f))
        assertFalse(TypeRamp.fits("x", TypeRole.BODY, TypeScript.LATIN, 0f, 2.75f))
    }

    @Test
    fun aNonsenseScaleFactorYieldsZeroWidth() {
        assertEquals(0f, TypeRamp.textWidthDp("abc", TypeRole.BODY, TypeScript.LATIN, 0f), 1e-5f)
        assertEquals(0f, TypeRamp.textWidthDp("abc", TypeRole.BODY, TypeScript.LATIN, -1f), 1e-5f)
        assertEquals(0f, TypeRamp.textWidthDp("abc", TypeRole.BODY, TypeScript.LATIN, Float.NaN), 1e-5f)
    }

    // ---------------------------------------------------------------- advance widths

    @Test
    fun everyDigitHasTheSameWidth() {
        // this is what "tabular" means, and the whole reason a timer does not jitter
        val widths = (0..9).map { TypeRamp.emAdvance("$it") }
        assertEquals(1, widths.distinct().size)
    }

    @Test
    fun aColonIsNarrowerThanADigit() {
        assertTrue(TypeRamp.emAdvance(":") < TypeRamp.emAdvance("0"))
    }

    @Test
    fun aSpaceHasWidth() {
        assertTrue("a space is not zero", TypeRamp.emAdvance(" ") > 0f)
    }

    @Test
    fun persianDigitsMeasureLikeLatinOnes() {
        // ۸۸ must reserve what 88 does, or switching language resizes the timer
        val latin = TypeRamp.emAdvance("88:88")
        val persian = TypeRamp.emAdvance("۸۸:۸۸")
        assertEquals("Persian digits are allowed to differ a little", latin, persian, 0.15f)
    }

    @Test
    fun aPersianWordIsWiderThanItsLatinEquivalent() {
        // joined script, wider average advance; the estimate has to know this or every
        // Persian label overflows
        val persian = TypeRamp.emAdvance("سلام")
        val latin = TypeRamp.emAdvance("hola")
        assertTrue("$persian vs $latin", persian >= latin)
    }

    @Test
    fun anUnknownGlyphIsMeasuredWideRatherThanNarrow() {
        // underestimating an emoji reserved too little space and clipped the label
        val emoji = TypeRamp.emAdvance("🎵")
        assertTrue(emoji >= 1f)
    }

    @Test
    fun anEmptyStringIsZeroWidth() {
        assertEquals(0f, TypeRamp.emAdvance(""), 1e-6f)
    }

    // ---------------------------------------------------------------- shrink-to-fit

    @Test
    fun fittingWalksTheRampDown() {
        // a title in a narrow chip lands on a smaller role rather than clipping
        // 180 dp is about seven characters at the title size
        val role = TypeRamp.fitRole("Long title", TypeRole.TITLE, TypeScript.LATIN, 200f, 2.75f)
        assertNotNull(role)
        assertTrue("it had to shrink", role!!.let { TypeRamp.step(it, TypeScript.LATIN).sizeSp } < 17f)
    }

    @Test
    fun fittingReturnsNullRatherThanGoingBelowTheCaption() {
        // a caption-sized line that still does not fit is a content problem, and silently
        // rendering it at 8 sp would be worse than clipping it
        assertNull(TypeRamp.fitRole("A very long string indeed".repeat(4), TypeRole.CAPTION, TypeScript.LATIN, 10f, 2.75f))
    }

    @Test
    fun fittingPrefersTheRequestedRoleWhenItFits() {
        assertEquals(TypeRole.BODY,
            TypeRamp.fitRole("hi", TypeRole.BODY, TypeScript.LATIN, 500f, 2.75f))
    }

    @Test
    fun smallerThanWalksDownAndStopsAtTheBottom() {
        assertEquals(TypeRole.DISPLAY_COMPACT, TypeRamp.smallerThan(TypeRole.DISPLAY))
        assertEquals(TypeRole.CAPTION, TypeRamp.smallerThan(TypeRole.LABEL))
        assertNull("nothing below caption", TypeRamp.smallerThan(TypeRole.CAPTION))
    }

    // ---------------------------------------------------------------- THE RESERVATION

    @Test
    fun aReservedWidthCoversTheWidestPossibleReading() {
        // the fix for the resizing capsule: reserve "88:88" once, and the layout never
        // moves even though the digits change every second
        val reserved = TypeRamp.reservedWidthDp(digits = 4, separators = 1, role = TypeRole.DISPLAY_COMPACT, spToDp = 2.75f)
        val widest = TypeRamp.textWidthDp("88:88", TypeRole.DISPLAY_COMPACT, TypeScript.LATIN, 2.75f)
        assertEquals(widest, reserved, 0.5f)
    }

    @Test
    fun aReservedWidthIsWiderThanAnyActualReading() {
        // "1:01" must never exceed the reservation, or the capsule grows when a ten
        // appears — which is exactly the bug this replaced
        val reserved = TypeRamp.reservedWidthDp(4, 1, TypeRole.DISPLAY_COMPACT, 2.75f)
        for (reading in listOf("00:00", "59:59", "1:01", "10:10", "88:88")) {
            val width = TypeRamp.textWidthDp(reading, TypeRole.DISPLAY_COMPACT, TypeScript.LATIN, 2.75f)
            assertTrue("$reading is wider than the reservation", width <= reserved + 1e-3f)
        }
    }

    @Test
    fun aReservedWidthHandlesDegenerateInput() {
        assertEquals(0f, TypeRamp.reservedWidthDp(-1, -1, TypeRole.BODY, 2.75f), 1e-5f)
        assertTrue(TypeRamp.reservedWidthDp(0, 0, TypeRole.BODY, 2.75f) >= 0f)
    }

    // ---------------------------------------------------------------- every role usable

    @Test
    fun everyRoleHasAPositiveSizeAndWeight() {
        for (role in TypeRole.values()) {
            val s = TypeRamp.step(role, TypeScript.LATIN)
            assertTrue("$role size", s.sizeSp > 0f)
            assertTrue("$role weight", s.weight in 100..900)
            assertTrue("$role line height", s.lineHeightSp > s.sizeSp)
        }
    }

    @Test
    fun theRampHasAStepForEveryRoleInBothScripts() {
        assertEquals(TypeRole.values().size * TypeScript.values().size, TypeRamp.allSteps().size)
    }

    @Test
    fun theLargestFittingRoleRespectsTheSpace() {
        assertNotNull(TypeRamp.largestFitting(18f, TypeScript.LATIN))
        assertEquals("17.9 sp admits the 17 sp title but not the 22 sp one",
            TypeRole.TITLE, TypeRamp.largestFitting(17.9f, TypeScript.LATIN)!!.role)
        assertEquals("13 sp admits the 13 sp label",
            TypeRole.LABEL, TypeRamp.largestFitting(13f, TypeScript.LATIN)!!.role)
        assertNull("nothing in the ramp is 5 sp", TypeRamp.largestFitting(5f, TypeScript.LATIN))
    }
}
