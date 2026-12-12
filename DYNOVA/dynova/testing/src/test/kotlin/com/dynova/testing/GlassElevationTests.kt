package com.dynova.testing

import com.dynova.domain.engine.GlassElevationLadder as L
import com.dynova.domain.engine.GlassLevel
import org.junit.Assert.*
import org.junit.Test

/**
 * The glass elevation ladder.
 *
 * Twelve floats across five levels, and nothing ever checked them. Three were wrong: the
 * opacity delta was not monotonic, the border alpha *fell* from level 2 to level 3, and
 * level 3's specular was below level 4's while its shadow was already heavier. Every one
 * of those is invisible as a crash and visible as a card that looks less elevated than the
 * one beneath it.
 *
 * The ladder is now data in `domain` where it can be tested without Android. These tests
 * are the invariants a ladder must satisfy, plus the resolution helpers the renderer uses.
 */
class GlassElevationTests {

    private val depthAxes: List<Pair<String, (GlassLevel) -> Float>> = listOf(
        "blurMultiplier" to { it.blurMultiplier },
        "borderStartAlpha" to { it.borderStartAlpha },
        "borderEndAlpha" to { it.borderEndAlpha },
        "specularScale" to { it.specularScale },
        "innerGlowAlpha" to { it.innerGlowAlpha },
        "ambientShadowOffsetYDp" to { it.ambientShadowOffsetYDp },
        "ambientShadowBlurDp" to { it.ambientShadowBlurDp },
        "ambientShadowAlpha" to { it.ambientShadowAlpha },
        "contactShadowOffsetYDp" to { it.contactShadowOffsetYDp },
        "contactShadowAlpha" to { it.contactShadowAlpha }
    )

    // ---------------------------------------------------------------- shape

    @Test
    fun thereAreFiveLevels() {
        assertEquals(5, L.LEVELS.size)
        assertEquals(L.LEVEL_COUNT, L.LEVELS.size)
    }

    @Test
    fun theIndicesAreInOrder() {
        L.LEVELS.forEachIndexed { i, level -> assertEquals(i, level.levelIndex) }
    }

    @Test
    fun levelZeroIsFlat() {
        val flat = L.levelAt(0)
        assertEquals("no blur", 0f, flat.blurMultiplier, 1e-6f)
        assertEquals("no border", 0f, flat.borderStartAlpha + flat.borderEndAlpha, 1e-6f)
        assertEquals("no specular", 0f, flat.specularScale, 1e-6f)
        assertEquals("no glow", 0f, flat.innerGlowAlpha, 1e-6f)
        assertEquals("no shadow", 0f,
            flat.ambientShadowAlpha + flat.contactShadowAlpha + flat.ambientShadowBlurDp, 1e-6f)
    }

    // ---------------------------------------------------------------- the invariants

    @Test
    fun theLadderIsWellFormed() {
        assertEquals("the ladder breaks its own rules: ${L.violations()}", emptyList<String>(), L.violations())
        assertTrue(L.isWellFormed())
    }

    @Test
    fun everyDepthAxisRisesFromLevelOneToFour() {
        // this is the regression test for the actual bug: borderStartAlpha went 0.16,
        // 0.22, 0.20, 0.24 in the shipped enum
        val depths = L.LEVELS.drop(1)
        for ((name, read) in depthAxes) {
            for (i in 1 until depths.size) {
                assertTrue(
                    "$name must not fall from level ${i + 1} to level ${i + 2}: " +
                        "${read(depths[i - 1])} -> ${read(depths[i])}",
                    read(depths[i]) >= read(depths[i - 1])
                )
            }
        }
    }

    @Test
    fun opacityIsMonotonicAcrossTheWholeLadder() {
        // level 0 is the flat case and carries a full opacity delta of 1.0; the depth
        // ladder is 1..4, which is where the non-monotonic shipped values were
        val depths = L.LEVELS.drop(1)
        for (i in 1 until depths.size) {
            assertTrue(
                "opacityDelta must not fall from level ${i + 1} to level ${i + 2}",
                depths[i].opacityDelta >= depths[i - 1].opacityDelta
            )
        }
    }

    @Test
    fun everyLevelAboveZeroProducesSomeDepth() {
        for (level in L.LEVELS.drop(1)) {
            assertTrue("level ${level.levelIndex} has no blur", level.blurMultiplier > 0f)
            assertTrue("level ${level.levelIndex} has no border", level.borderStartAlpha > 0f)
            assertTrue("level ${level.levelIndex} has no shadow", level.ambientShadowAlpha > 0f)
        }
    }

    @Test
    fun noAlphaExceedsOne() {
        for (level in L.LEVELS) {
            assertTrue(level.borderStartAlpha in 0f..1f)
            assertTrue(level.borderEndAlpha in 0f..1f)
            assertTrue(level.ambientShadowAlpha in 0f..1f)
            assertTrue(level.contactShadowAlpha in 0f..1f)
            assertTrue(level.innerGlowAlpha in 0f..1f)
        }
    }

    @Test
    fun aBorderIsBrightestAtItsTopEdge() {
        // a border whose bottom is brighter than its top reads as inverted lighting
        for (level in L.LEVELS.drop(1)) {
            assertTrue("level ${level.levelIndex} inverts its border gradient",
                level.borderStartAlpha > level.borderEndAlpha)
        }
    }

    @Test
    fun theAmbientShadowIsAlwaysSofterThanTheContactShadow() {
        // contact shadow is the tight one under the card; ambient is the diffuse one
        for (level in L.LEVELS.drop(1)) {
            assertTrue("level ${level.levelIndex}: ambient must be blurrier than contact",
                level.ambientShadowBlurDp > level.contactShadowBlurDp)
            assertTrue("level ${level.levelIndex}: ambient must be further than contact",
                level.ambientShadowOffsetYDp > level.contactShadowOffsetYDp)
        }
    }

    // ---------------------------------------------------------------- resolution

    @Test
    fun levelLookupClampsOutOfRange() {
        assertEquals(0, L.levelAt(-5).levelIndex)
        assertEquals(4, L.levelAt(99).levelIndex)
        assertEquals(2, L.levelAt(2).levelIndex)
    }

    @Test
    fun opacityAddsToTheBaseButNeverReachesOne() {
        assertEquals("level 4 pushes 0.94 to the cap", 0.99f, L.resolvedOpacity(L.levelAt(4), 0.94f), 1e-6f)
        assertEquals("level 1 adds its delta", 0.96f, L.resolvedOpacity(L.levelAt(1), 0.94f), 1e-6f)
    }

    @Test
    fun levelZeroUsesTheBaseOpacityDirectly() {
        assertEquals(0.94f, L.resolvedOpacity(L.levelAt(0), 0.94f), 1e-6f)
        assertEquals("and is still clamped", 1f, L.resolvedOpacity(L.levelAt(0), 4f), 1e-6f)
    }

    @Test
    fun aNonFiniteBaseOpacityFallsBack() {
        assertEquals(0.94f, L.resolvedOpacity(L.levelAt(0), Float.NaN), 1e-6f)
    }

    @Test
    fun blurIsScaledAndClamped() {
        assertEquals("level 2 is 95%", 30.4f, L.resolvedBlurDp(L.levelAt(2), 32f, 1f), 1e-4f)
        assertEquals("level 0 has no blur", 0f, L.resolvedBlurDp(L.levelAt(0), 32f, 1f), 1e-6f)
        assertTrue("the result is always capped", L.resolvedBlurDp(L.levelAt(4), 500f, 1f) <= 64f)
    }

    @Test
    fun qualityFactorActuallyReducesCost() {
        // this is the whole point of the factor: low-end devices must get less blur
        val full = L.resolvedBlurDp(L.levelAt(3), 32f, 1f)
        val reduced = L.resolvedBlurDp(L.levelAt(3), 32f, 0.5f)
        assertTrue(reduced < full)
        assertEquals(0f, L.resolvedBlurDp(L.levelAt(3), 32f, 0f), 1e-6f)
    }

    @Test
    fun aNonFiniteQualityFactorFallsBackToFull() {
        assertEquals(L.resolvedBlurDp(L.levelAt(2), 32f, 1f), L.resolvedBlurDp(L.levelAt(2), 32f, Float.NaN), 1e-6f)
    }

    @Test
    fun aNegativeBlurBaseIsTreatedAsZero() {
        assertEquals(0f, L.resolvedBlurDp(L.levelAt(3), -50f, 1f), 1e-6f)
    }

    @Test
    fun theDepthSliderMapsToLevels() {
        assertEquals(0, L.nearestTo(0f).levelIndex)
        assertEquals(4, L.nearestTo(1f).levelIndex)
        assertEquals(2, L.nearestTo(0.5f).levelIndex)
    }

    @Test
    fun theDepthSliderClampsAndRejectsNaN() {
        assertEquals(0, L.nearestTo(-1f).levelIndex)
        assertEquals(4, L.nearestTo(9f).levelIndex)
        assertEquals("NaN must not crash the theme", 0, L.nearestTo(Float.NaN).levelIndex)
    }

    // ---------------------------------------------------------------- reporting

    @Test
    fun violationsAreEmptyForTheGoodLadder() {
        // the function exists so a future edit reports the problem instead of a card
        // quietly losing its shadow
        assertEquals(emptyList<String>(), L.violations())
    }

    @Test
    fun theCorrectedValuesAreTheOnesShipped() {
        // the enum in the Android-only design module mirrors these; if somebody edits one
        // and not the other this fails, which is the only guard that module can have
        assertEquals(0.02f, L.levelAt(1).opacityDelta, 1e-6f)
        assertEquals(0.03f, L.levelAt(2).opacityDelta, 1e-6f)
        assertEquals(0.20f, L.levelAt(2).borderStartAlpha, 1e-6f)
        assertEquals(0.22f, L.levelAt(3).borderStartAlpha, 1e-6f)
        assertEquals(0.12f, L.levelAt(4).borderEndAlpha, 1e-6f)
    }
}
