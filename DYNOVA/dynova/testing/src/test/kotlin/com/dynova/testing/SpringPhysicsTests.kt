package com.dynova.testing

import com.dynova.domain.engine.MotionKind
import com.dynova.domain.engine.MotionSprings
import com.dynova.domain.engine.SpringPhysics
import com.dynova.domain.engine.SpringSpec
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

/**
 * The spring behind every island morph.
 *
 * The motion tokens were two damping ratios and a stiffness, picked by eye, with a comment
 * claiming they were calibrated to iOS. Nothing connected them to a duration, an overshoot
 * or a settle time, so three questions a designer asks constantly had no answer in the
 * codebase at all.
 *
 * These tests are the closed form. They matter because writing it down found a real bug:
 * the speed multiplier was applied to the stiffness, which is the *square* of the natural
 * frequency, so asking for a faster animation made every one of them slower.
 */
class SpringPhysicsTests {

    private val capsule = MotionSprings.CAPSULE
    private val press = MotionSprings.PRESS
    private val noBounce = MotionSprings.NO_OVERSHOOT

    // ---------------------------------------------------------------- the shape of a spring

    @Test
    fun everySpringStartsAtZeroAndEndsAtOne() {
        // a spring that starts anywhere but zero pops on its first frame; one that ends
        // anywhere but one leaves the island the wrong size forever
        for (spec in listOf(capsule, press, noBounce, MotionSprings.SHEET, MotionSprings.METABALL)) {
            assertEquals("start of ${spec.character}", 0f, SpringPhysics.positionAt(spec, 0f), 1e-5f)
            assertEquals("end of ${spec.character}", 1f, SpringPhysics.positionAt(spec, 100_000f), 1e-4f)
        }
    }

    @Test
    fun aNegativeElapsedTimeIsZeroNotNegativeMotion() {
        assertEquals(0f, SpringPhysics.positionAt(capsule, -500f), 1e-6f)
        assertEquals(0f, SpringPhysics.positionAt(capsule, Float.NaN), 1e-6f)
    }

    @Test
    fun aSpringRisesMonotonicallyUntilItsFirstPeak() {
        // before the first crossing the motion must be one-way; a wobble here would be a
        // rendering artefact, not a bounce
        val peak = SpringPhysics.overshootPeakMs(capsule)!!
        var previous = -1f
        var t = 0f
        while (t <= peak) {
            val p = SpringPhysics.positionAt(capsule, t)
            assertTrue("fell at ${t}ms: $previous -> $p", p >= previous - 1e-4f)
            previous = p
            t += 5f
        }
    }

    @Test
    fun anUnderdampedSpringActuallyOvershoots() {
        val peak = SpringPhysics.overshootPeakMs(capsule)
        assertNotNull("a damping ratio below one must oscillate", peak)
        val atPeak = SpringPhysics.positionAt(capsule, peak!!)
        assertTrue("the peak is above the target: $atPeak", atPeak > 1f)
    }

    // ---------------------------------------------------------------- overshoot

    @Test
    fun theOvershootMatchesTheAnalyticEnvelope() {
        // e^(-z*pi/sqrt(1-z^2)) for the capsule's 0.78
        val expected = Math.exp(-0.78 * Math.PI / Math.sqrt(1 - 0.78 * 0.78))
        assertEquals(expected.toFloat(), SpringPhysics.overshoot(capsule), 1e-4f)
    }

    @Test
    fun aCriticallyDampedSpringNeverOvershoots() {
        assertEquals(0f, SpringPhysics.overshoot(noBounce), 1e-6f)
        assertNull("nothing to peak", SpringPhysics.overshootPeakMs(noBounce))
    }

    @Test
    fun anOverdampedSpringNeverOvershoots() {
        val heavy = SpringSpec(dampingRatio = 1.8f, stiffness = 300f)
        assertEquals(0f, SpringPhysics.overshoot(heavy), 1e-6f)
        assertFalse(heavy.isUnderdamped)
        assertTrue(heavy.isOverdamped)
        assertEquals("it still arrives", 1f, SpringPhysics.positionAt(heavy, 100_000f), 1e-4f)
    }

    @Test
    fun moreDampingMeansLessBounce() {
        val bounce = listOf(0.3f, 0.5f, 0.7f, 0.9f, 1.0f)
            .map { SpringPhysics.overshoot(SpringSpec(it, 380f)) }
        for (i in 1 until bounce.size) {
            assertTrue("more damping must not bounce more", bounce[i] <= bounce[i - 1] + 1e-6f)
        }
    }

    @Test
    fun theCapsuleBounceIsSmallEnoughToReadAsIntentional() {
        // 2 % is a settle, not a wobble; a two-digit percentage would read as a bug at
        // the sizes the capsule animates
        val o = SpringPhysics.overshoot(capsule)
        assertTrue("the capsule overshoots by ${o * 100}%", o in 0.005f..0.06f)
    }

    // ---------------------------------------------------------------- settle time

    @Test
    fun settleTimeIsWhenTheSpringStaysWithinTolerance() {
        for (spec in listOf(capsule, press, noBounce, MotionSprings.SHEET)) {
            val settle = SpringPhysics.settleTimeMs(spec)
            val after = abs(1f - SpringPhysics.positionAt(spec, settle + 50f))
            assertTrue("${spec.character} is still moving after settling: $after",
                after <= SpringPhysics.SETTLE_TOLERANCE * 1.5f)
        }
    }

    @Test
    fun theCapsuleSettlesInAboutHalfASecond() {
        // this is the number the old tokens could not produce
        val settle = SpringPhysics.settleTimeMs(capsule)
        assertTrue("settles in ${settle.toInt()}ms", settle in 380f..600f)
    }

    @Test
    fun aStifferSpringSettlesSooner() {
        val soft = SpringPhysics.settleTimeMs(SpringSpec(0.8f, 200f))
        val stiff = SpringPhysics.settleTimeMs(SpringSpec(0.8f, 800f))
        assertTrue("stiff $stiff must beat soft $soft", stiff < soft)
    }

    @Test
    fun aBouncierSpringSettlesLater() {
        val calm = SpringPhysics.settleTimeMs(SpringSpec(0.99f, 380f))
        val bouncy = SpringPhysics.settleTimeMs(SpringSpec(0.4f, 380f))
        assertTrue("bouncy $bouncy must outlast calm $calm", bouncy > calm)
    }

    @Test
    fun overshootPeakHappensBeforeSettle() {
        val peak = SpringPhysics.overshootPeakMs(capsule)!!
        assertTrue(peak < SpringPhysics.settleTimeMs(capsule))
    }

    @Test
    fun aTighterToleranceSettlesLater() {
        val loose = SpringPhysics.settleTimeMs(capsule, tolerance = 0.01f)
        val tight = SpringPhysics.settleTimeMs(capsule, tolerance = 0.0001f)
        assertTrue(tight > loose)
    }

    // ---------------------------------------------------------------- THE BUG

    @Test
    fun theSpeedMultiplierScalesTheNaturalFrequencyLinearly() {
        // This is the defect the closed form found. The old code did
        //   stiffness = base / multiplier
        // and stiffness is the *square* of the natural frequency, so a 2x request produced
        // a 1.41x *slower* animation — the "fast" preset made everything slower, and the
        // clamp to 300..500 then hid the extent of it.
        for (m in listOf(0.5f, 0.75f, 1f, 1.5f, 2f, 3f)) {
            val scaled = MotionSprings.atSpeed(capsule, m)
            val ratio = scaled.naturalFrequencyRad / capsule.naturalFrequencyRad
            assertEquals("multiplier $m", m, ratio, 0.02f)
        }
    }

    @Test
    fun theOldFormulaWasWrongInTheOppositeDirection() {
        // pinned so nobody "simplifies" it back: dividing k by 2 halves w0², not w0
        val old = SpringSpec(capsule.dampingRatio, capsule.stiffness / 2f)
        val ratio = old.naturalFrequencyRad / capsule.naturalFrequencyRad
        assertEquals("the old result was 1/sqrt(2), i.e. slower", 0.7071f, ratio, 0.01f)
        assertTrue("asking for 2x gave under 1x", ratio < 1f)
    }

    @Test
    fun aFasterMultiplierReallyDoesSettleSooner() {
        val slow = SpringPhysics.settleTimeMs(MotionSprings.atSpeed(capsule, 0.5f))
        val normal = SpringPhysics.settleTimeMs(capsule)
        val fast = SpringPhysics.settleTimeMs(MotionSprings.atSpeed(capsule, 2f))
        assertTrue("slow $slow > normal $normal", slow > normal)
        assertTrue("fast $fast < normal $normal", fast < normal)
    }

    @Test
    fun aNonsenseMultiplierIsIgnoredRatherThanBreakingTheSpring() {
        assertEquals(capsule, MotionSprings.atSpeed(capsule, 0f))
        assertEquals(capsule, MotionSprings.atSpeed(capsule, -2f))
        assertEquals(capsule, MotionSprings.atSpeed(capsule, Float.NaN))
    }

    @Test
    fun theSpeedSanityRangeIsRespected() {
        val insanelyFast = MotionSprings.atSpeed(capsule, 500f)
        assertTrue("stiffness is bounded", insanelyFast.stiffness <= 20_000f)
        val insanelySlow = MotionSprings.atSpeed(capsule, 0.0001f)
        assertTrue("stiffness is bounded below too", insanelySlow.stiffness >= 20f)
    }

    // ---------------------------------------------------------------- battery saver

    @Test
    fun batterySaverCalmsEverySpring() {
        // the old code only raised the damping on the capsule, so the metaball — the
        // animation that moves the most pixels — stayed at 0.70
        for (kind in MotionKind.values()) {
            val calm = MotionSprings.calmer(MotionSprings.forKind(kind))
            assertTrue("$kind is still bouncy in battery saver", calm.dampingRatio >= 0.92f)
            assertTrue(
                "$kind bounces more when calm",
                SpringPhysics.overshoot(calm) <= SpringPhysics.overshoot(MotionSprings.forKind(kind)) + 1e-6f
            )
        }
    }

    @Test
    fun batterySaverKeepsTheSpeed() {
        // calm must not mean slow: the user asked for less motion, not more waiting
        val calm = MotionSprings.calmer(capsule)
        assertEquals(capsule.stiffness, calm.stiffness, 1e-3f)
        assertTrue(SpringPhysics.settleTimeMs(calm) < SpringPhysics.settleTimeMs(capsule) * 1.2f)
    }

    // ---------------------------------------------------------------- frame tables

    @Test
    fun aFrameTableCoversTheWholeSettle() {
        val frames = SpringPhysics.frames(capsule, frameRateHz = 120)
        assertTrue("a few dozen frames", frames.size in 30..200)
        assertEquals("starts at zero", 0f, frames.first().second, 1e-5f)
        assertEquals("ends settled", 1f, frames.last().second, 1e-3f)
    }

    @Test
    fun aFrameTableIsMonotonicInTime() {
        val frames = SpringPhysics.frames(press, 120)
        for (i in 1 until frames.size) {
            assertTrue(frames[i].first > frames[i - 1].first)
        }
    }

    @Test
    fun theFrameRateChangesTheSamplingNotTheMotion() {
        val at60 = SpringPhysics.frames(capsule, 60)
        val at120 = SpringPhysics.frames(capsule, 120)
        assertTrue("120 Hz samples more often", at120.size > at60.size)
        // the value at the same absolute time must agree
        val t = at60[at60.size / 2].first
        val v60 = at60[at60.size / 2].second
        val v120 = SpringPhysics.positionAt(capsule, t)
        assertEquals(v60, v120, 2e-3f)
    }

    @Test
    fun aNonsenseFrameRateYieldsNoTable() {
        assertTrue(SpringPhysics.frames(capsule, 0).isEmpty())
        assertTrue(SpringPhysics.frames(capsule, 10_000).isEmpty())
    }

    // ---------------------------------------------------------------- aliasing

    @Test
    fun aSpringThatOscillatesFasterThanTheDisplayIsFlagged() {
        // a period of four frames cannot read as motion; it reads as flicker
        val frantic = SpringSpec(dampingRatio = 0.2f, stiffness = 20_000f)
        assertTrue(SpringPhysics.aliasesAt(frantic, 60))
    }

    @Test
    fun theRealSpringsDoNotAliasAtSixtyHertz() {
        for (kind in MotionKind.values()) {
            assertFalse("$kind aliases at 60 Hz", SpringPhysics.aliasesAt(MotionSprings.forKind(kind), 60))
        }
    }

    @Test
    fun aNonsenseFrameRateAlwaysAliases() {
        assertTrue(SpringPhysics.aliasesAt(capsule, 0))
        assertTrue(SpringPhysics.aliasesAt(capsule, -60))
    }

    // ---------------------------------------------------------------- the vocabulary

    @Test
    fun everySpringDescribesItself() {
        assertEquals("settling", capsule.character)
        assertEquals("critically damped", noBounce.character)
        assertEquals("very bouncy", SpringSpec(0.2f, 380f).character)
        assertEquals("sluggish", SpringSpec(2.5f, 380f).character)
    }

    @Test
    fun everyMotionKindHasASpring() {
        for (kind in MotionKind.values()) {
            val spec = MotionSprings.forKind(kind)
            assertTrue("$kind has no stiffness", spec.stiffness > 0f)
            assertTrue("$kind has no damping", spec.dampingRatio > 0f)
            assertEquals("$kind does not arrive", 1f, SpringPhysics.positionAt(spec, 100_000f), 1e-4f)
        }
    }

    @Test
    fun pressIsTheFastestOfTheSprings() {
        // feedback has to beat the finger; a press that settles after the tap reads as lag
        val pressSettle = SpringPhysics.settleTimeMs(press)
        for (kind in listOf(MotionKind.CAPSULE_MORPH, MotionKind.METABALL_DETACH, MotionKind.SHEET)) {
            assertTrue("$kind is faster than press feedback", SpringPhysics.settleTimeMs(MotionSprings.forKind(kind)) > pressSettle)
        }
    }

    @Test
    fun theEquivalentDurationIsUsableAsATweenLength() {
        // the overlay animates off a single animator with a known duration; this is the
        // number it needs
        val d = SpringPhysics.equivalentDurationMs(capsule)
        assertTrue("$d ms", d in 60..2_000)
        val exact = SpringPhysics.settleTimeMs(capsule)
        assertTrue("duration $d is not near the settle time ${exact.toInt()}",
            abs(d - exact.toInt()) <= 2)
    }

    @Test
    fun velocityIsZeroAtRestAndPositiveWhileRising() {
        assertTrue("velocity at rest must be zero", abs(SpringPhysics.velocityAt(capsule, 0f)) < 1e-5f)
        assertTrue("moving at 30 ms", SpringPhysics.velocityAt(capsule, 30f) > 0f)
        assertTrue("arrived at the end", abs(SpringPhysics.velocityAt(capsule, 100_000f)) < 1e-3f)
    }

    @Test
    fun aZeroStiffnessSpringDoesNotDivideByZero() {
        val broken = SpringSpec(dampingRatio = 0.8f, stiffness = 0f)
        assertEquals("instantly at the target is the only safe answer", 1f, SpringPhysics.positionAt(broken, 10f), 1e-5f)
        assertEquals(0f, SpringPhysics.settleTimeMs(broken), 1e-5f)
        assertEquals(0f, broken.naturalFrequencyRad, 1e-6f)
    }

    @Test
    fun aZeroMassSpringDoesNotDivideByZero() {
        val broken = SpringSpec(dampingRatio = 0.8f, stiffness = 380f, mass = 0f)
        assertEquals(0f, broken.naturalFrequencyRad, 1e-6f)
        assertEquals(1f, SpringPhysics.positionAt(broken, 10f), 1e-5f)
    }
}
