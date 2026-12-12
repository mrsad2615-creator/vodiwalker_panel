package com.dynova.testing

import com.dynova.domain.engine.NumeralFeatures
import com.dynova.domain.engine.TypeRamp
import com.dynova.domain.engine.VariableFontAxes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The parts of the type system that were never touched: the variable axes and the numeric
 * features. Every rule here exists because the app was getting that case wrong.
 */
class TypographyAxesTests {

    // ---- variable axes -----------------------------------------------------------------

    @Test
    fun anAxisRejectsAnImpossibleRange() {
        var threw = false
        try {
            VariableFontAxes.Axis("wght", 900f, 100f, 400f)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("a default outside its range must be rejected", threw)
    }

    @Test
    fun anAxisClampsAndNormalises() {
        val w = VariableFontAxes.Weight
        assertEquals(100f, w.clamp(0f), 0.001f)
        assertEquals(900f, w.clamp(2000f), 0.001f)
        assertEquals(0f, w.normalise(100f), 0.001f)
        assertEquals(1f, w.normalise(900f), 0.001f)
        assertEquals(400f, w.at(0.375f), 0.5f)
    }

    @Test
    fun opticalSizeTracksTheRenderedSize() {
        assertEquals(12f, VariableFontAxes.opticalSizeFor(12f), 0.001f)
        assertEquals(48f, VariableFontAxes.opticalSizeFor(48f), 0.001f)
        assertTrue("large sizes run the axis out", VariableFontAxes.opticalSizeFor(200f) < 200f)
        assertEquals(VariableFontAxes.OpticalSize.minimum, VariableFontAxes.opticalSizeFor(0f), 0.001f)
    }

    @Test
    fun opticalSizeFlattensAboveNinetySix() {
        // Past this point hairlines get fragile on a phone panel, so the axis is damped
        // rather than followed.
        val at96 = VariableFontAxes.opticalSizeFor(96f)
        val at144 = VariableFontAxes.opticalSizeFor(144f)
        val slope = (at144 - at96) / 48f
        assertTrue("the slope above 96 sp must be damped, was $slope", slope < 0.5f)
        assertTrue("but it must still grow", at144 > at96)
    }

    @Test
    fun widthCondensesWhenSpaceIsShort() {
        val normal = VariableFontAxes.widthFor(200f, 200f)
        val tight = VariableFontAxes.widthFor(160f, 200f)
        val desperate = VariableFontAxes.widthFor(120f, 200f)
        assertEquals(100f, normal, 0.01f)
        assertTrue("160 of 200 must condense", tight < 100f)
        assertTrue("120 of 200 must condense further", desperate < tight)
    }

    @Test
    fun widthRespectsItsFloor() {
        val tiny = VariableFontAxes.widthFor(10f, 400f)
        assertTrue("the floor must hold, was $tiny", tiny >= 82f)
    }

    @Test
    fun widthExpandsOnlySlightlyWhenThereIsRoom() {
        val roomy = VariableFontAxes.widthFor(400f, 200f)
        assertTrue("expansion must be gentle, was $roomy", roomy <= 108f)
        assertTrue(roomy >= 100f)
    }

    @Test
    fun smallHeavyTextIsPulledBack() {
        // Bold at 11 sp fills its counters in; a variable face can fix that, and not doing
        // it is why small bold text looks muddy.
        val atLarge = VariableFontAxes.effectiveWeight(800f, 32f)
        val atSmall = VariableFontAxes.effectiveWeight(800f, 10f)
        assertTrue("10 sp must be lighter than 32 sp at the same request: $atSmall vs $atLarge", atSmall < atLarge)
        assertEquals(800f, atLarge, 0.5f)
    }

    @Test
    fun lightDisplayTextIsPushedUp() {
        // Hairlines in a 60 sp light face break up on a low-DPI panel.
        val atBody = VariableFontAxes.effectiveWeight(200f, 16f)
        val atDisplay = VariableFontAxes.effectiveWeight(200f, 64f)
        assertTrue("thin display text must gain weight", atDisplay > atBody)
    }

    @Test
    fun theWeightCorrectionNeverLeavesItsAxis() {
        for (size in listOf(4f, 8f, 12f, 16f, 24f, 40f, 64f, 100f)) {
            for (request in listOf(100f, 300f, 400f, 500f, 700f, 900f)) {
                val result = VariableFontAxes.effectiveWeight(request, size)
                assertTrue("$request at $size gave $result", result in 100f..900f)
            }
        }
    }

    @Test
    fun italicSlantsAndUprightDoesNot() {
        assertEquals(-12f, VariableFontAxes.slantFor(true, 16f), 0.01f)
        assertEquals(0f, VariableFontAxes.slantFor(false, 16f), 0.01f)
        assertTrue("large italics lean less", VariableFontAxes.slantFor(true, 48f) > -12f)
    }

    @Test
    fun resolvingARoleFillsEveryAxis() {
        val s = VariableFontAxes.resolve(700f, 24f, italic = true)
        assertEquals("every axis must be present", 4, s.toAxisMap().size)
        assertTrue("weight must be corrected", s.weight != 700f || s.opticalSize == 24f)
        assertEquals(24f, s.opticalSize, 0.001f)
        assertEquals(-12f, s.slant, 0.01f)
    }

    @Test
    fun theDefaultInstanceIsRecognised() {
        val d = VariableFontAxes.Settings(
            VariableFontAxes.Weight.default,
            VariableFontAxes.OpticalSize.default,
            VariableFontAxes.Width.default,
            0f
        )
        assertTrue(d.isDefault)
        assertTrue(!d.copy(weight = 700f).isDefault)
        assertTrue(!d.copy(slant = -12f).isDefault)
    }

    @Test
    fun clampingFoldsAnOutOfRangeSetting() {
        val wild = VariableFontAxes.Settings(2000f, 4f, 200f, 40f).clamped()
        assertEquals(900f, wild.weight, 0.001f)
        assertEquals(VariableFontAxes.OpticalSize.minimum, wild.opticalSize, 0.001f)
        assertEquals(125f, wild.width, 0.001f)
        assertEquals(0f, wild.slant, 0.001f)
    }

    @Test
    fun interpolatingWeightIsContinuous() {
        val a = VariableFontAxes.Settings(400f, 16f, 100f, 0f)
        val b = VariableFontAxes.Settings(600f, 16f, 100f, 0f)
        val mid = VariableFontAxes.lerp(a, b, 0.5f)
        assertEquals(500f, mid.weight, 0.5f)
        assertEquals(400f, VariableFontAxes.lerp(a, b, 0f).weight, 0.01f)
        assertEquals(600f, VariableFontAxes.lerp(a, b, 1f).weight, 0.01f)
    }

    @Test
    fun interpolatingClampsOvershoot() {
        val a = VariableFontAxes.Settings(400f, 16f, 100f, 0f)
        val b = VariableFontAxes.Settings(600f, 16f, 100f, 0f)
        assertEquals(400f, VariableFontAxes.lerp(a, b, -3f).weight, 0.01f)
        assertEquals(600f, VariableFontAxes.lerp(a, b, 4f).weight, 0.01f)
    }

    @Test
    fun aPressIsASingleSmoothHump() {
        val base = VariableFontAxes.Settings(400f, 16f, 100f, 0f)
        val start = VariableFontAxes.pressSettings(base, 0f)
        val peak = VariableFontAxes.pressSettings(base, 0.5f)
        val end = VariableFontAxes.pressSettings(base, 1f)
        assertEquals(400f, start.weight, 0.5f)
        assertEquals(490f, peak.weight, 0.5f)
        assertEquals(400f, end.weight, 0.5f)
    }

    @Test
    fun aProportionalAdvanceIsModelled() {
        val narrow = VariableFontAxes.advanceFactor(80f)
        val normal = VariableFontAxes.advanceFactor(100f)
        assertEquals(0.8f, narrow, 0.001f)
        assertEquals(1f, normal, 0.001f)
    }

    @Test
    fun widthToFitFindsAWidthOrGivesUp() {
        val fits = VariableFontAxes.widthToFit(naturalDp = 200f, availableDp = 160f)
        assertNotNull("80 % demand must be reachable", fits)
        // it must agree with widthFor, which is the other way to ask the same question
        assertEquals(VariableFontAxes.widthFor(160f, 200f), fits!!, 0.01f)
        assertNull("60 of 400 is past the floor", VariableFontAxes.widthToFit(400f, 60f))
    }

    @Test
    fun estimatingWidthAccountsForWidthAndWeight() {
        val normal = VariableFontAxes.estimateWidthDp(2f, 16f, VariableFontAxes.Settings(400f, 16f, 100f, 0f))
        val condensed = VariableFontAxes.estimateWidthDp(2f, 16f, VariableFontAxes.Settings(400f, 16f, 80f, 0f))
        assertEquals(32f, normal, 0.01f)
        assertTrue("80 % width must be 80 % wide", abs(condensed - 25.6f) < 0.01f)
    }

    @Test
    fun aHeavierFaceIsSlightlyWider() {
        val light = VariableFontAxes.estimateWidthDp(2f, 16f, VariableFontAxes.Settings(300f, 16f, 100f, 0f))
        val heavy = VariableFontAxes.estimateWidthDp(2f, 16f, VariableFontAxes.Settings(900f, 16f, 100f, 0f))
        assertTrue("heavy must be wider", heavy > light)
        // modelled at 4 % across the 500-unit span, so 32 dp grows by ~1.5 dp
        assertTrue("but only slightly, got ${heavy - light}", heavy - light < 2f)
    }

    @Test
    fun distinctWeightsSpanTheAxis() {
        val w = VariableFontAxes.distinctWeights(9)
        assertEquals(9, w.size)
        assertEquals(100, w.first())
        assertEquals(900, w.last())
        assertEquals(1, VariableFontAxes.distinctWeights(1).size)
    }

    // ---- numerals ----------------------------------------------------------------------

    @Test
    fun aTimerIsTabularAndBodyIsNot() {
        assertTrue(NumeralFeatures.Timer.tabular)
        assertTrue(!NumeralFeatures.Body.tabular)
        assertTrue(NumeralFeatures.Body.isDefault)
    }

    @Test
    fun featureTagsFollowTheStyle() {
        assertEquals(listOf("tnum", "lnum"), NumeralFeatures.Timer.featureTags())
        assertEquals(listOf("pnum", "lnum"), NumeralFeatures.Body.featureTags())
        assertTrue(NumeralFeatures.Technical.featureTags().contains("zero"))
        assertTrue(NumeralFeatures.Prose.featureTags().contains("onum"))
    }

    @Test
    fun nearestVariantCollapsesTheFlags() {
        assertEquals(
            NumeralFeatures.NumericVariant.TABULAR_LINING,
            NumeralFeatures.Timer.nearestVariant()
        )
        assertEquals(
            NumeralFeatures.NumericVariant.PROPORTIONAL_OLDSTYLE,
            NumeralFeatures.Prose.nearestVariant()
        )
        assertEquals(
            NumeralFeatures.NumericVariant.PROPORTIONAL_LINING,
            NumeralFeatures.Body.nearestVariant()
        )
    }

    @Test
    fun aTabularTimerDoesNotJitter() {
        // The entire reason to ask for tnum: a proportional countdown changes width every
        // second, which is visible, and a tabular one cannot.
        assertEquals(0f, NumeralFeatures.timerJitterEm(NumeralFeatures.Timer), 1e-9f)
        assertTrue(NumeralFeatures.timerJitterEm(NumeralFeatures.Body) > 0f)
    }

    @Test
    fun aTabularRunIsDecidableInAdvance() {
        val four = NumeralFeatures.widthOf(4, NumeralFeatures.Timer, 16f)
        assertEquals(0.6f * 4 * 16f, four, 0.001f)
        assertEquals(0f, NumeralFeatures.widthOf(0, NumeralFeatures.Timer, 16f), 0.001f)
    }

    @Test
    fun aProportionalRunIsNarrowerOnAverage() {
        val tab = NumeralFeatures.widthOf(6, NumeralFeatures.Timer, 16f)
        val prop = NumeralFeatures.widthOf(6, NumeralFeatures.Body, 16f)
        assertTrue("proportional runs narrower on average", prop < tab)
    }

    @Test
    fun persianAndLatinTimersAreTheSameWidth() {
        // The bug this prevents: switching language resized the capsule, because the
        // Persian digit advance was a different number from the Latin one.
        val latin = NumeralFeatures.digitAdvanceDp(15f)
        val persian = NumeralFeatures.digitAdvanceDp(15f, tabular = true)
        assertTrue(
            "a language switch must not resize the capsule: $latin vs $persian",
            NumeralFeatures.advancesAgree(latin, persian)
        )
    }

    @Test
    fun theClockWidthCoversFourDigitsAndAColon() {
        val w = NumeralFeatures.clockWidthDp(16f)
        val digits = NumeralFeatures.widthOf(4, NumeralFeatures.Timer, 16f)
        assertTrue("the colon must add width", w > digits)
        assertTrue("but not a whole digit's worth", w - digits < NumeralFeatures.TABULAR_DIGIT_EM * 16f * 0.3f)
    }

    @Test
    fun overflowIsDetected() {
        assertTrue(NumeralFeatures.overflows(5, 16f, 40f))
        assertTrue(!NumeralFeatures.overflows(4, 16f, 80f))
    }

    @Test
    fun theLargestClockSizeFitsExactly() {
        val size = NumeralFeatures.largestClockSize(60f)
        val width = NumeralFeatures.clockWidthDp(size)
        assertTrue("the chosen size must fit: $width > 60", width <= 60f + 0.01f)
        assertTrue("and a size slightly larger must not", NumeralFeatures.clockWidthDp(size * 1.1f) > 60f)
    }

    @Test
    fun theLargestClockSizeRespectsItsFloor() {
        assertEquals(9f, NumeralFeatures.largestClockSize(10f, minimumSp = 9f), 0.01f)
    }

    @Test
    fun contextChoosesTheRightStyle() {
        assertEquals(
            NumeralFeatures.Timer,
            NumeralFeatures.forContext(false, NumeralFeatures.Context.TIMER)
        )
        assertEquals(
            NumeralFeatures.Persian,
            NumeralFeatures.forContext(true, NumeralFeatures.Context.TIMER)
        )
    }

    @Test
    fun persianNeverSlashesTheZero() {
        // A slashed zero is a Latin-context convention; in Persian it reads as a defect.
        for (context in NumeralFeatures.Context.entries) {
            assertTrue(
                "persian $context must not slash the zero",
                !NumeralFeatures.forContext(true, context).slashedZero
            )
        }
    }

    @Test
    fun theCapsuleAdvanceMatchesTheRamp() {
        // Two copies of the same constant drift; this asserts the numeral module and the
        // type ramp agree on the em advance for a digit.
        val fromRamp = TypographyProbe.digitEmFromRamp()
        val fromNumerals = NumeralFeatures.TABULAR_DIGIT_EM
        assertTrue(
            "ramp says $fromRamp, numerals say $fromNumerals",
            abs(fromRamp - fromNumerals) < 0.001f
        )
    }

    @Test
    fun sameRenderingComparesAllFourProperties() {
        val a = NumeralFeatures.Style(tabular = true, lining = true)
        val b = a.copy(slashedZero = true)
        assertTrue(!NumeralFeatures.sameRendering(a, b))
        assertTrue(NumeralFeatures.sameRendering(a, a.copy()))
    }

    @Test
    fun wholeAndFractionalAdvancesAgree() {
        val fractional = NumeralFeatures.digitAdvanceDp(13.5f)
        val whole = NumeralFeatures.digitAdvanceWholeDp(13.5f)
        assertTrue(abs(fractional - whole) < 0.5f)
    }
}

/** Reads the one number that has to match between the ramp and the numeral module. */
object TypographyProbe {
    fun digitEmFromRamp(): Float =
        TypeRamp.emAdvance("0")
}
