package com.dynova.testing

import com.dynova.domain.engine.ContrastAudit
import com.dynova.domain.engine.ExpressiveThemes
import com.dynova.domain.engine.ThemeColors
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.ThemeFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contrast, computed.
 *
 * The palette's four original themes were chosen by eye and carried a comment claiming
 * "above 8:1 WCAG AAA" that nothing calculated. These tests calculate it, and then hold
 * the four new themes to the same bar before they can ship.
 */
class ContrastAuditTests {

    // ---- the specification itself -------------------------------------------------------

    @Test
    fun blackOnWhiteIsTwentyOneToOne() {
        val ratio = ContrastAudit.ratio(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        assertTrue("black on white must be 21:1, got $ratio", kotlin.math.abs(ratio - 21.0) < 0.01)
    }

    @Test
    fun aColourOnItselfIsOneToOne() {
        val grey = 0xFF808080.toInt()
        val ratio = ContrastAudit.ratio(grey, grey)
        assertTrue("identical colours must be 1:1, got $ratio", kotlin.math.abs(ratio - 1.0) < 1e-9)
    }

    @Test
    fun ratioIsSymmetric() {
        val a = 0xFF1A1A1A.toInt()
        val b = 0xFFE0E0E0.toInt()
        val forward = ContrastAudit.ratio(a, b)
        val backward = ContrastAudit.ratio(b, a)
        assertTrue("order must not matter: $forward vs $backward", kotlin.math.abs(forward - backward) < 1e-9)
    }

    @Test
    fun theLuminanceOfWhiteIsOne() {
        assertTrue(kotlin.math.abs(ContrastAudit.luminance(0xFFFFFFFF.toInt()) - 1.0) < 1e-9)
    }

    @Test
    fun theLuminanceOfBlackIsZero() {
        assertTrue(kotlin.math.abs(ContrastAudit.luminance(0xFF000000.toInt())) < 1e-9)
    }

    @Test
    fun luminanceIsWeightedTowardsGreen() {
        // Pure green is far brighter than pure red at the same channel value; a plain
        // average gets this wrong and every downstream ratio with it.
        val red = ContrastAudit.luminance(0xFFFF0000.toInt())
        val green = ContrastAudit.luminance(0xFF00FF00.toInt())
        val blue = ContrastAudit.luminance(0xFF0000FF.toInt())
        assertTrue("green must exceed red", green > red)
        assertTrue("red must exceed blue", red > blue)
    }

    @Test
    fun midGreyIsJustAboveAAOnBothBlackAndWhite() {
        // #767676 is the canonical "darkest AA grey": 4.54:1 on white and 4.62:1 on black.
        // Both sit just over the 4.5 line, which is what makes the pair useful as a
        // reference — a correct implementation lands within a few hundredths of both.
        val onWhite = ContrastAudit.ratio(0xFF767676.toInt(), 0xFFFFFFFF.toInt())
        val onBlack = ContrastAudit.ratio(0xFF767676.toInt(), 0xFF000000.toInt())
        assertTrue("on white expected about 4.54, got $onWhite", onWhite > 4.50 && onWhite < 4.60)
        assertTrue("on black expected about 4.62, got $onBlack", onBlack > 4.58 && onBlack < 4.68)
        assertTrue("both must clear AA", ContrastAudit.passesAA(0xFF767676.toInt(), 0xFFFFFFFF.toInt()))
    }

    @Test
    fun translucentWhiteOverBlackRaisesContrastWithAlpha() {
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val atTen = ContrastAudit.ratioWithAlpha(white, 0.10f, black)
        val atFifty = ContrastAudit.ratioWithAlpha(white, 0.50f, black)
        val atHundred = ContrastAudit.ratioWithAlpha(white, 1.0f, black)
        assertTrue("10 % must be dimmer than 50 %", atTen < atFifty)
        assertTrue("50 % must be dimmer than opaque", atFifty < atHundred)
        assertTrue("opaque must be 21:1", kotlin.math.abs(atHundred - 21.0) < 0.01)
    }

    @Test
    fun zeroAlphaIsInvisible() {
        val ratio = ContrastAudit.ratioWithAlpha(0xFFFFFFFF.toInt(), 0f, 0xFF000000.toInt())
        assertTrue("fully transparent must be 1:1, got $ratio", kotlin.math.abs(ratio - 1.0) < 1e-9)
    }

    @Test
    fun minimumAlphaFindsARealBoundary() {
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val alpha = ContrastAudit.minimumAlphaFor(white, black, ContrastAudit.AA_NORMAL)
        assertNotNull("white on black can reach AA", alpha)
        val atBoundary = ContrastAudit.ratioWithAlpha(white, alpha!!, black)
        assertTrue("the boundary must actually be AA, got $atBoundary", atBoundary >= ContrastAudit.AA_NORMAL - 1e-6)
        // and a little below it must not be
        if (alpha > 0.02f) {
            val below = ContrastAudit.ratioWithAlpha(white, alpha - 0.02f, black)
            assertTrue("just below the boundary must fail, got $below", below < ContrastAudit.AA_NORMAL)
        }
    }

    @Test
    fun minimumAlphaIsNullWhenTheTargetIsUnreachable() {
        val grey = 0xFF808080.toInt()
        val black = 0xFF000000.toInt()
        // mid grey on black is about 5.3:1, so AAA at 7:1 is out of reach at any alpha
        assertEquals(null, ContrastAudit.minimumAlphaFor(grey, black, ContrastAudit.AAA_NORMAL))
    }

    @Test
    fun gradingFollowsTheThresholds() {
        assertEquals("AAA", ContrastAudit.grade(8.0))
        assertEquals("AA", ContrastAudit.grade(5.0))
        assertEquals("AA-large", ContrastAudit.grade(3.5))
        assertEquals("fail", ContrastAudit.grade(2.0))
        assertEquals("invisible", ContrastAudit.grade(1.1))
    }

    @Test
    fun largeTextHasALowerBar() {
        // 3.5:1 misses AA for body copy and clears AA for a headline. 5.0:1 is AA for body
        // copy and AAA for a headline, which is the whole point of having two thresholds.
        assertEquals("AA-large", ContrastAudit.grade(3.5, largeText = false))
        assertEquals("AA", ContrastAudit.grade(3.5, largeText = true))
        assertEquals("AA", ContrastAudit.grade(5.0, largeText = false))
        assertEquals("AAA", ContrastAudit.grade(5.0, largeText = true))
    }

    @Test
    fun formattingRoundsToOneDecimal() {
        assertEquals("21.0:1", ContrastAudit.format(21.0))
        assertEquals("4.5:1", ContrastAudit.format(4.54))
        assertEquals("3.2:1", ContrastAudit.format(3.16))
    }

    @Test
    fun indistinguishableColoursAreCaught() {
        assertTrue(ContrastAudit.isIndistinguishable(0xFF171717.toInt(), 0xFF181818.toInt()))
        assertTrue(!ContrastAudit.isIndistinguishable(0xFF171717.toInt(), 0xFFEEEEEE.toInt()))
    }

    @Test
    fun hueIsDistinguishedFromLuminance() {
        // Ember and Glacier have nearly identical luminance and are obviously different
        // colours. The old luminance-only check called them the same; the channel distance
        // does not.
        val ember = 0xFF0C0806.toInt()
        val glacier = 0xFF05080C.toInt()
        val contrast = ContrastAudit.ratio(ember, glacier)
        assertTrue("they are nearly the same brightness: $contrast", contrast < 1.05)
        assertTrue("but they are different colours", !ContrastAudit.isIndistinguishable(ember, glacier))
    }

    @Test
    fun anActualEchoIsCaught() {
        assertTrue(
            ContrastAudit.isIndistinguishable(0xFF171717.toInt(), 0xFF181818.toInt())
        )
        assertTrue(
            ContrastAudit.isIndistinguishable(0xFF171717.toInt(), 0xFF171717.toInt())
        )
    }

    @Test
    fun aVisibleStepIsDetected() {
        assertTrue(ContrastAudit.hasVisibleStep(0xFF000000.toInt(), 0xFF202020.toInt()))
        assertTrue(!ContrastAudit.hasVisibleStep(0xFF101010.toInt(), 0xFF111111.toInt()))
    }

    // ---- the four new themes must actually comply --------------------------------------

    @Test
    fun everyExpressiveThemeHasBodyTextAtAA() {
        for ((name, theme) in ExpressiveThemes.all()) {
            val failures = ContrastAudit.failures(ExpressiveThemes.textPairs(theme))
            assertTrue(
                "$name fails AA on: " +
                    failures.joinToString { "${it.name} ${it.grade} ${ContrastAudit.format(it.ratio)}" },
                failures.isEmpty()
            )
        }
    }

    @Test
    fun everyExpressiveThemeHasHeadlineTextAtAAA() {
        for ((name, theme) in ExpressiveThemes.all()) {
            val findings = ContrastAudit.audit(ExpressiveThemes.headlinePairs(theme))
            val failures = findings.filterNot { it.passesAAA }
            assertTrue(
                "$name fails AAA on: " +
                    failures.joinToString { "${it.name} ${ContrastAudit.format(it.ratio)}" },
                failures.isEmpty()
            )
        }
    }

    @Test
    fun everyExpressiveThemeHasVisibleBordersAndAccents() {
        for ((name, theme) in ExpressiveThemes.all()) {
            val failures = ContrastAudit.failures(ExpressiveThemes.borderPairs(theme), largeText = true)
            assertTrue(
                "$name has invisible UI on: " +
                    failures.joinToString { "${it.name} ${ContrastAudit.format(it.ratio)}" },
                failures.isEmpty()
            )
        }
    }

    @Test
    fun everyExpressiveThemeHasVisibleDividers() {
        // A divider is decorative, so the bar is visibility rather than the 3:1 component
        // rule — but 1.15:1 is not "subtle", it is absent.
        for ((name, theme) in ExpressiveThemes.all()) {
            for ((pair, fg, bg) in ExpressiveThemes.decorativePairs(theme)) {
                assertTrue(
                    "$name divider $pair is invisible at ${ContrastAudit.format(ContrastAudit.ratio(fg, bg))}",
                    ContrastAudit.isDividerVisible(fg, bg)
                )
            }
        }
    }

    @Test
    fun everyExpressiveThemeHasADistinguishableElevationRamp() {
        for ((name, theme) in ExpressiveThemes.all()) {
            val ramp = ExpressiveThemes.surfaceRamp(theme)
            for (i in 0 until ramp.size - 1) {
                val step = ContrastAudit.ratio(ramp[i], ramp[i + 1])
                assertTrue(
                    "$name elevation step $i is invisible at ${ContrastAudit.format(step)}",
                    ContrastAudit.hasVisibleStep(ramp[i], ramp[i + 1])
                )
            }
        }
    }

    @Test
    fun thePrimaryAndSecondaryTextsAreDistinguishable() {
        // Both are readable, but if they are the same grey the hierarchy is invisible. This
        // is the check a pure contrast audit misses.
        for ((name, theme) in ExpressiveThemes.all()) {
            assertTrue(
                "$name has indistinguishable primary/secondary text",
                !ContrastAudit.isIndistinguishable(theme.textPrimary, theme.textSecondary)
            )
        }
    }

    @Test
    fun onlySakuraIsALightTheme() {
        for ((name, theme) in ExpressiveThemes.all()) {
            val expectedLight = name == "Sakura"
            assertEquals("$name light/dark", expectedLight, theme.isLight)
            val family = ExpressiveThemes.byMode.getValue(
                DynovaThemeMode.valueOf(name.uppercase())
            )
            assertEquals("$name family", expectedLight, family.isLight)
        }
    }

    @Test
    fun everyNewModeIsMappedToATheme() {
        for (mode in listOf(
            DynovaThemeMode.EMBER,
            DynovaThemeMode.GLACIER,
            DynovaThemeMode.SAKURA,
            DynovaThemeMode.COBALT
        )) {
            assertNotNull("${mode.name} has no theme", ExpressiveThemes.byMode[mode])
        }
        assertEquals(4, ExpressiveThemes.byMode.size)
    }

    @Test
    fun theOriginalFourModesAreStillDarkExceptCrystal() {
        // The new family derivation must agree with the old hard-coded behaviour, or the
        // existing themes change how their shadows are drawn.
        assertEquals(ThemeFamily.DARK, ExpressiveThemes.familyOf(DynovaThemeMode.OBSIDIAN_CHROME))
        assertEquals(ThemeFamily.LIGHT, ExpressiveThemes.familyOf(DynovaThemeMode.CRYSTAL_WHITE))
        assertEquals(ThemeFamily.DARK, ExpressiveThemes.familyOf(DynovaThemeMode.PRISMATIC_MONO))
        assertEquals(ThemeFamily.DARK, ExpressiveThemes.familyOf(DynovaThemeMode.NOIR_GLASS))
    }

    @Test
    fun theNewModesDoNotDisturbTheOldOnes() {
        // There are eight modes now and the first four are unchanged in identity: a
        // returns to dark, and the two whites stay light.
        assertEquals(8, DynovaThemeMode.entries.size)
        assertEquals(DynovaThemeMode.OBSIDIAN_CHROME, DynovaThemeMode.entries[0])
        assertEquals(DynovaThemeMode.COBALT, DynovaThemeMode.entries[7])
    }

    @Test
    fun echoThemeDiffersFromTheOthersOnEverySurface() {
        // A theme that reuses another's surfaces is not a theme. Each background must be
        // visibly its own colour, checked by luminance and by hue.
        val backgrounds = ExpressiveThemes.all().map { it.first to it.second.background }
        for (i in backgrounds.indices) {
            for (j in i + 1 until backgrounds.size) {
                val (nameA, a) = backgrounds[i]
                val (nameB, b) = backgrounds[j]
                assertTrue(
                    "$nameA and $nameB share a background",
                    !ContrastAudit.isIndistinguishable(a, b)
                )
            }
        }
    }

    // ---- the claim in the concert visuals ----------------------------------------------

    @Test
    fun theConcertVignetteClaimIsTrue() {
        // DynovaConcertVisuals.kt asserts "above 8:1 WCAG AAA contrast" for white
        // typography on the velvet vignette. The vignette's darkest stop is #05050A and its
        // lightest is #14101E; white has to clear 8:1 against both.
        val white = 0xFFFFFFFF.toInt()
        val darkest = 0xFF05050A.toInt()
        val lightest = 0xFF14101E.toInt()
        val onDarkest = ContrastAudit.ratio(white, darkest)
        val onLightest = ContrastAudit.ratio(white, lightest)
        assertTrue("white on the darkest stop is ${ContrastAudit.format(onDarkest)}", onDarkest > 8.0)
        assertTrue("white on the lightest stop is ${ContrastAudit.format(onLightest)}", onLightest > 8.0)
    }

    private fun ThemeColors.commentSays(pair: String): String = pair
}
