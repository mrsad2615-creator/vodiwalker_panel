package com.dynova.testing

import com.dynova.domain.engine.ColorSpaces
import com.dynova.domain.engine.ContrastAudit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Colour interpolation, in the spaces where it means something.
 */
class ColorSpacesTests {

    // ---- packing -----------------------------------------------------------------------

    @Test
    fun packingRoundTrips() {
        for (argb in listOf(0x00000000, 0xFFFFFFFF.toInt(), 0xFF17A2B8.toInt(), 0x80FF8800.toInt())) {
            assertEquals(argb, ColorSpaces.unpack(argb).toArgb())
        }
    }

    @Test
    fun unpackingGivesTheRightChannels() {
        val c = ColorSpaces.unpack(0xFF123456.toInt())
        assertEquals(0x12, c.r)
        assertEquals(0x34, c.g)
        assertEquals(0x56, c.b)
        assertEquals(255, c.a)
    }

    @Test
    fun packingClampsOutOfRangeChannels() {
        val c = ColorSpaces.pack(300, -5, 128)
        assertEquals(255, ColorSpaces.unpack(c).r)
        assertEquals(0, ColorSpaces.unpack(c).g)
    }

    // ---- Oklab round trip --------------------------------------------------------------

    @Test
    fun oklabRoundTripsWithinARoundTripTolerance() {
        // the matrices are not exact inverses, so a round trip moves a channel by a step
        for (argb in listOf(
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF0000.toInt(),
            0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF808080.toInt(),
            0xFFC23F5C.toInt(), 0xFF051020.toInt()
        )) {
            val back = ColorSpaces.fromOklab(ColorSpaces.toOklab(argb))
            for (shift in listOf(16, 8, 0)) {
                val original = (argb shr shift) and 0xFF
                val restored = (back shr shift) and 0xFF
                assertTrue(
                    "channel $shift of ${Integer.toHexString(argb)} came back as $restored",
                    abs(original - restored) <= 2
                )
            }
        }
    }

    @Test
    fun whiteHasUnitLuminanceInOklab() {
        val lab = ColorSpaces.toOklab(0xFFFFFFFF.toInt())
        assertEquals(1.0, lab.L, 0.01)
        assertTrue("white must be neutral", lab.chroma < 0.005)
    }

    @Test
    fun blackHasZeroLuminanceInOklab() {
        val lab = ColorSpaces.toOklab(0xFF000000.toInt())
        assertEquals(0.0, lab.L, 0.01)
    }

    @Test
    fun midGreyIsNearHalfLightness() {
        // Oklab's L is not sRGB's channel value: 50 % grey is about 0.6 in Oklab
        val lab = ColorSpaces.toOklab(0xFF808080.toInt())
        assertTrue("expected 0.55..0.65, got ${lab.L}", lab.L in 0.55..0.65)
    }

    @Test
    fun hueIsMeasuredInDegrees() {
        // a pure red sits near 29 degrees in Oklab; a pure blue near 264
        val red = ColorSpaces.toOklab(0xFFFF0000.toInt())
        val blue = ColorSpaces.toOklab(0xFF0000FF.toInt())
        assertTrue("red hue was ${red.hue}", red.hue in 20.0..40.0)
        assertTrue("blue hue was ${blue.hue}", blue.hue in 250.0..280.0)
    }

    @Test
    fun chromaSeparatesAGreyFromAColour() {
        val grey = ColorSpaces.toOklab(0xFF808080.toInt())
        val colourful = ColorSpaces.toOklab(0xFFFF0000.toInt())
        assertTrue("grey must have no chroma, was ${grey.chroma}", grey.chroma < 0.01)
        assertTrue("red must have chroma", colourful.chroma > 0.1)
    }

    // ---- HSL round trip ----------------------------------------------------------------

    @Test
    fun hslRoundTripsExactly() {
        for (argb in listOf(
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF808080.toInt(),
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(),
            0xFFC23F5C.toInt()
        )) {
            val back = ColorSpaces.fromHsl(ColorSpaces.toHsl(argb))
            assertEquals(
                "unpacked channels for ${Integer.toHexString(argb)}",
                ColorSpaces.unpack(argb),
                ColorSpaces.unpack(back)
            )
        }
    }

    @Test
    fun greyHasNoHue() {
        val hsl = ColorSpaces.toHsl(0xFF808080.toInt())
        assertEquals(0.0, hsl.h, 0.01)
        assertEquals(0.0, hsl.s, 0.001)
    }

    @Test
    fun redIsAtZeroDegrees() {
        val hsl = ColorSpaces.toHsl(0xFFFF0000.toInt())
        assertEquals(0.0, hsl.h, 1.0)
        assertEquals(1.0, hsl.s, 0.01)
        assertEquals(0.5, hsl.l, 0.01)
    }

    @Test
    fun hueRotationWraps() {
        val hsl = ColorSpaces.Hsl(350.0, 0.5, 0.5)
        assertEquals(10.0, hsl.rotated(20.0).h, 0.01)
        assertEquals(350.0, hsl.rotated(360.0).h, 0.01)
    }

    @Test
    fun lighteningClampsAtWhite() {
        val hsl = ColorSpaces.Hsl(20.0, 0.5, 0.9)
        assertEquals(1.0, hsl.lightened(0.5).l, 0.001)
    }

    // ---- interpolation -----------------------------------------------------------------

    @Test
    fun mixingAtTheEndpointsReturnsThem() {
        val a = 0xFF102030.toInt()
        val b = 0xFFA0B0C0.toInt()
        for (space in ColorSpaces.Space.entries) {
            assertEquals("${space} at 0", a, ColorSpaces.mix(a, b, 0f, space))
            assertEquals("${space} at 1", b, ColorSpaces.mix(a, b, 1f, space))
        }
    }

    @Test
    fun mixingIsClamped() {
        val a = 0xFF000000.toInt()
        val b = 0xFFFFFFFF.toInt()
        assertEquals(a, ColorSpaces.mix(a, b, -3f))
        assertEquals(b, ColorSpaces.mix(a, b, 4f))
    }

    @Test
    fun theMidpointInSrgbIsTheArithmeticMean() {
        // the behaviour the app currently has, made explicit so it can be compared against
        val mixed = ColorSpaces.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f, ColorSpaces.Space.SRGB)
        assertEquals(128, ColorSpaces.unpack(mixed).r)
        assertEquals(128, ColorSpaces.unpack(mixed).g)
    }

    @Test
    fun theOklabMidpointIsPerceptuallyHalfwayAndThereforeDarkerInLinearLight() {
        // This test first asserted the opposite and was wrong, in an instructive way.
        // WCAG luminance is *linear light*, not perceptual lightness: half the light is not
        // half the brightness to the eye. An Oklab-correct midpoint between black and white
        // is about #636363, whose luminance is 0.125, while the sRGB average #808080 has
        // 0.216 — so the perceptual midpoint is the darker one in linear terms, and that is
        // exactly the correction the perceptual space exists to make.
        val srgbMid = ColorSpaces.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f, ColorSpaces.Space.SRGB)
        val oklabMid = ColorSpaces.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f, ColorSpaces.Space.OKLAB)
        assertEquals("sRGB's midpoint is the arithmetic byte mean", 128, ColorSpaces.unpack(srgbMid).r)
        assertEquals("Oklab's midpoint is perceptual half-lightness", 0.5, ColorSpaces.toOklab(oklabMid).L, 0.01)
        val srgbLinear = ContrastAudit.luminance(srgbMid)
        val oklabLinear = ContrastAudit.luminance(oklabMid)
        assertTrue(
            "the perceptual midpoint is darker in linear light: $oklabLinear vs $srgbLinear",
            oklabLinear < srgbLinear
        )
        // and it must be neutral in both cases
        val c = ColorSpaces.unpack(oklabMid)
        assertEquals(c.r, c.g)
        assertEquals(c.g, c.b)
    }

    @Test
    fun oklabInterpolatesLightnessLinearlyAcrossAHueChange() {
        // Also written wrong the first time: this asserted the midpoint keeps *red's*
        // lightness, which would only be true if red and blue were equally light. They are
        // not — pure red is 0.628 in Oklab and pure blue 0.452, because blue is genuinely
        // dark. The property that holds is that the midpoint sits exactly between them,
        // while sRGB's midpoint falls *below* both because it loses light to the mix.
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val redL = ColorSpaces.toOklab(red).L
        val blueL = ColorSpaces.toOklab(blue).L
        val average = (redL + blueL) / 2.0
        val oklabMidL = ColorSpaces.toOklab(ColorSpaces.mix(red, blue, 0.5f, ColorSpaces.Space.OKLAB)).L
        assertEquals("Oklab's midpoint must be the arithmetic mean of L", average, oklabMidL, 0.01)
        val srgbMidL = ColorSpaces.toOklab(ColorSpaces.mix(red, blue, 0.5f, ColorSpaces.Space.SRGB)).L
        assertTrue(
            "sRGB's midpoint must fall below the mean: $srgbMidL vs $average",
            srgbMidL < average - 0.05
        )
    }

    @Test
    fun hslTakesTheShortestHuePath() {
        // 350 degrees to 10 degrees must pass through 0, not through 180
        val a = ColorSpaces.fromHsl(ColorSpaces.Hsl(350.0, 1.0, 0.5))
        val b = ColorSpaces.fromHsl(ColorSpaces.Hsl(10.0, 1.0, 0.5))
        val mid = ColorSpaces.mix(a, b, 0.5f, ColorSpaces.Space.HSL)
        val hue = ColorSpaces.toHsl(mid).h
        assertTrue("the midpoint hue must be near 0, was $hue", hue < 5.0 || hue > 355.0)
    }

    @Test
    fun alphaIsInterpolatedInEverySpace() {
        val opaque = 0xFFFF0000.toInt()
        val transparent = 0x00FF0000
        for (space in ColorSpaces.Space.entries) {
            val mid = ColorSpaces.mix(opaque, transparent, 0.5f, space)
            val alpha = ColorSpaces.unpack(mid).a
            assertTrue("$space alpha was $alpha", abs(alpha - 128) <= 2)
        }
    }

    @Test
    fun aFadeToTransparentKeepsItsColour() {
        // the bug alpha-in-the-wrong-space causes: fading red to transparent outdrifts its
        // hue. Mixing only alpha must leave the channels untouched.
        val mid = ColorSpaces.mix(0xFFFF0000.toInt(), 0x00FF0000, 0.5f, ColorSpaces.Space.OKLAB)
        val c = ColorSpaces.unpack(mid)
        assertEquals("red must stay red", 255, c.r)
        assertEquals(0, c.g)
        assertEquals(0, c.b)
    }

    @Test
    fun gradientsSampleTheirStops() {
        val stops = listOf(0f to 0xFF000000.toInt(), 0.5f to 0xFFFF0000.toInt(), 1f to 0xFFFFFFFF.toInt())
        assertEquals(0xFF000000.toInt(), ColorSpaces.gradient(stops, 0f))
        assertEquals(0xFFFF0000.toInt(), ColorSpaces.gradient(stops, 0.5f))
        assertEquals(0xFFFFFFFF.toInt(), ColorSpaces.gradient(stops, 1f))
    }

    @Test
    fun gradientsClampOutsideTheirRange() {
        val stops = listOf(0.2f to 0xFF000000.toInt(), 0.8f to 0xFFFFFFFF.toInt())
        assertEquals(0xFF000000.toInt(), ColorSpaces.gradient(stops, 0f))
        assertEquals(0xFFFFFFFF.toInt(), ColorSpaces.gradient(stops, 1f))
    }

    @Test
    fun aGradientOfOneStopIsThatStop() {
        val only = 0xFF123456.toInt()
        assertEquals(only, ColorSpaces.gradient(listOf(0.5f to only), 0.9f))
    }

    @Test
    fun anEmptyGradientDoesNotCrash() {
        assertEquals(0xFF000000.toInt(), ColorSpaces.gradient(emptyList(), 0.5f))
    }

    @Test
    fun gradientStopsAreSortedRatherThanDemanded() {
        // a caller writing stops out of order is a common slip and never worth a crash
        val unsorted = listOf(1f to 0xFFFFFFFF.toInt(), 0f to 0xFF000000.toInt())
        assertEquals(0xFF000000.toInt(), ColorSpaces.gradient(unsorted, 0f))
        assertEquals(0xFFFFFFFF.toInt(), ColorSpaces.gradient(unsorted, 1f))
    }

    // ---- derived colours ---------------------------------------------------------------

    @Test
    fun aShadowKeepsItsSurfaceHue() {
        // a warm surface must cast a warm shadow; the fixed black the app uses now makes
        // every theme's shadows identical, which is why none of them look lit
        val warm = 0xFF302017.toInt()
        val shadow = ColorSpaces.shadowFor(warm, 0.5f)
        val surfaceHue = ColorSpaces.toOklab(warm).hue
        val shadowHue = ColorSpaces.toOklab(shadow).hue
        assertTrue(
            "shadow hue $shadowHue must follow surface hue $surfaceHue",
            abs(shadowHue - surfaceHue) < 30.0 || ColorSpaces.toOklab(shadow).chroma < 0.01
        )
    }

    @Test
    fun aShadowIsDarkerThanItsSurface() {
        val surface = 0xFF302017.toInt()
        val shadow = ColorSpaces.shadowFor(surface, 0.5f)
        assertTrue(
            "the shadow must be darker",
            ColorSpaces.toOklab(shadow).L < ColorSpaces.toOklab(surface).L
        )
    }

    @Test
    fun aHighlightIsLighterAndMostlyTransparent() {
        val surface = 0xFF101010.toInt()
        val highlight = ColorSpaces.highlightFor(surface, 0.2f)
        assertEquals("a highlight must be an alpha, not a colour", true, ColorSpaces.unpack(highlight).a < 255)
        assertTrue(
            "and it must be light",
            ColorSpaces.toOklab(highlight).L > ColorSpaces.toOklab(surface).L
        )
    }

    @Test
    fun aSaturatedColourGainsChroma() {
        val muted = 0xFF8A6E59.toInt()
        val vivid = ColorSpaces.saturated(muted, 1.6)
        assertTrue(
            "chroma must rise",
            ColorSpaces.toOklab(vivid).chroma > ColorSpaces.toOklab(muted).chroma
        )
    }

    @Test
    fun saturationPreservesLightness() {
        val muted = 0xFF8A6E59.toInt()
        val vivid = ColorSpaces.saturated(muted, 1.5)
        assertTrue(
            "lightness must hold",
            abs(ColorSpaces.toOklab(vivid).L - ColorSpaces.toOklab(muted).L) < 0.05
        )
    }

    @Test
    fun aFullyDesaturatedColourIsGrey() {
        val colour = 0xFFC23F5C.toInt()
        val grey = ColorSpaces.desaturated(colour, 1.0)
        assertTrue(
            "must have no chroma, was ${ColorSpaces.toOklab(grey).chroma}",
            ColorSpaces.toOklab(grey).chroma < 0.005
        )
        // and it must not have gone dark, which a blend toward grey would do
        assertTrue(
            "desaturation must not darken",
            ColorSpaces.toOklab(grey).L > ColorSpaces.toOklab(colour).L - 0.02
        )
    }

    // ---- perception --------------------------------------------------------------------

    @Test
    fun aJustNoticeableDifferenceIsAboutTwoHundredths() {
        // the standard threshold; a palette whose adjacent steps fall below it is a palette
        // with invisible steps
        val a = 0xFF808080.toInt()
        val b = 0xFF8A8A8A.toInt()
        val d = ColorSpaces.perceptualDistance(a, b)
        assertTrue("a ten-step grey difference should be noticeable, was $d", d > 0.02)
        assertEquals(0.0, ColorSpaces.perceptualDistance(a, a), 1e-9)
    }

    @Test
    fun emberAndGlacierArePerceptuallyDifferent() {
        // the pair the luminance test could not separate, judged by the space that is
        // designed to judge it
        val ember = 0xFF0C0806.toInt()
        val glacier = 0xFF051020.toInt()
        assertTrue(
            "distance ${ColorSpaces.perceptualDistance(ember, glacier)}",
            !ColorSpaces.isImperceptible(ember, glacier, 0.02)
        )
    }

    @Test
    fun aColourIsImperceptiblyDifferentFromItself() {
        assertTrue(ColorSpaces.isImperceptible(0xFF17A2B8.toInt(), 0xFF17A2B8.toInt()))
    }

    @Test
    fun lightnessOnlyPairsAreRecognised() {
        // the case sRGB interpolation is actually right for
        assertTrue(ColorSpaces.differOnlyInLightness(0xFF202020.toInt(), 0xFF606060.toInt()))
        assertTrue(!ColorSpaces.differOnlyInLightness(0xFF202020.toInt(), 0xFFC23F5C.toInt()))
    }

    @Test
    fun everyExpressiveAccentIsDistinguishableFromItsBackground() {
        // a stronger claim than the contrast audit makes: not just readable, but visible as
        // a colour rather than as a slightly different grey
        for ((name, theme) in com.dynova.domain.engine.ExpressiveThemes.all()) {
            val distance = ColorSpaces.perceptualDistance(theme.accent, theme.background)
            assertTrue("$name's accent is lost in its background at $distance", distance > 0.1)
        }
    }

    @Test
    fun everyExpressiveThemeHasAPerceptiblyDifferentAccent() {
        val accents = com.dynova.domain.engine.ExpressiveThemes.all().map { it.first to it.second.accent }
        for (i in accents.indices) {
            for (j in i + 1 until accents.size) {
                val (nameA, a) = accents[i]
                val (nameB, b) = accents[j]
                assertTrue(
                    "$nameA and $nameB share an accent",
                    !ColorSpaces.isImperceptible(a, b, 0.03)
                )
            }
        }
    }
}
