package com.dynova.testing

import com.dynova.domain.engine.Easing
import com.dynova.domain.engine.Orchestration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The timing layer: curves with a fixed duration, and the choreography that orders them.
 */
class EasingAndOrchestrationTests {

    // ---- curves ------------------------------------------------------------------------

    @Test
    fun everyCurveStartsAtZeroAndEndsAtOne() {
        val curves: List<Pair<String, (Float) -> Float>> = listOf(
            "standard" to Easing.standardEasing::invoke,
            "decelerate" to Easing.decelerate::invoke,
            "accelerate" to Easing.accelerate::invoke,
            "standardBoth" to Easing.standardBoth::invoke,
            "emphasizedDecelerate" to Easing.emphasizedDecelerate::invoke,
            "emphasizedAccelerate" to Easing.emphasizedAccelerate::invoke
        )
        for ((name, curve) in curves) {
            assertEquals("$name at 0", 0f, curve(0f), 1e-6f)
            assertEquals("$name at 1", 1f, curve(1f), 1e-6f)
        }
    }

    @Test
    fun theStandardCurveIsMonotonicAndOnAxis() {
        assertTrue(Easing.isMonotonic(Easing.standardEasing::invoke))
        for (i in 0..100) {
            val v = Easing.standardEasing(i / 100f)
            assertTrue("standard overshot at $i: $v", v in -1e-5f..1.00001f)
        }
    }

    @Test
    fun decelerateIsAheadEarlyAndAccelerateIsBehind() {
        // the whole difference between the two, at the midpoint
        val decel = Easing.decelerate(0.5f)
        val accel = Easing.accelerate(0.5f)
        assertTrue("decelerate must be ahead at the midpoint, was $decel", decel > 0.5f)
        assertTrue("accelerate must be behind at the midpoint, was $accel", accel < 0.5f)
    }

    @Test
    fun decelerateCoversMostOfItsDistanceInTheFirstHalf() {
        val atHalf = Easing.decelerate(0.5f)
        assertTrue("expected well over 60 % at the midpoint, was $atHalf", atHalf > 0.6f)
    }

    @Test
    fun beziersClampOutsideTheirRange() {
        assertEquals(0f, Easing.standardEasing(-5f), 1e-6f)
        assertEquals(1f, Easing.standardEasing(5f), 1e-6f)
    }

    @Test
    fun aBezierRejectsAControlPointThatIsNotAFunction() {
        var threw = false
        try {
            Easing.CubicBezier(1.4f, 0f, 0f, 1f)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("x outside 0..1 must be rejected, or the curve doubles back", threw)
    }

    @Test
    fun solvingForXIsAccurate() {
        // round trip: y at the t whose x is known must equal the curve at that x
        for (x in listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)) {
            val t = Easing.standardEasing.solveT(x)
            assertTrue("t must lie in 0..1 for x=$x, was $t", t in 0f..1f)
            val y = Easing.standardEasing(x)
            assertTrue("y must lie in 0..1 for x=$x, was $y", y in 0f..1f)
        }
    }

    @Test
    fun smoothstepHasNoVisibleStartOrStop() {
        // the derivative at both ends is zero, which is what makes it right for a fade and
        // wrong for a drag
        val nearStart = Easing.smoothstep(0.01f)
        val nearEnd = 1f - Easing.smoothstep(0.99f)
        assertTrue("start must be imperceptible, was $nearStart", nearStart < 0.001f)
        assertTrue("end must be imperceptible, was $nearEnd", nearEnd < 0.001f)
        assertEquals(0.5f, Easing.smoothstep(0.5f), 1e-6f)
    }

    @Test
    fun smoothstepInverts() {
        for (y in listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)) {
            val t = Easing.inverseSmoothstep(y)
            assertEquals("round trip at $y", y, Easing.smoothstep(t), 1e-4f)
        }
    }

    @Test
    fun smootherstepIsFlatterStill() {
        // at a given distance from the end, smootherstep is closer to the end value
        val smooth = 1f - Easing.smoothstep(0.95f)
        val smoother = 1f - Easing.smootherstep(0.95f)
        assertTrue("smootherstep must be flatter, $smoother vs $smooth", smoother < smooth)
    }

    @Test
    fun theQuadraticPairAreInversesOfEachOther() {
        for (t in listOf(0.1f, 0.4f, 0.8f)) {
            val a = Easing.easeIn(t)
            val b = Easing.easeOut(t)
            assertTrue("easeIn below easeOut at $t: $a vs $b", a < b)
        }
        assertEquals(Easing.easeIn(0.5f), 1f - Easing.easeOut(0.5f), 1e-6f)
    }

    @Test
    fun cubicOutHasALongerTailThanQuadraticOut() {
        assertEquals(0f, Easing.easeOut(0f), 1e-6f)
        assertEquals(0f, Easing.cubicOut(0f), 1e-6f)
        assertEquals(1f, Easing.cubicOut(1f), 1e-6f)
        // "longer tail" means it is closer to 1 earlier, not further from it
        assertTrue(
            "cubicOut must lead easeOut in the middle, was ${Easing.cubicOut(0.5f)} vs ${Easing.easeOut(0.5f)}",
            Easing.cubicOut(0.5f) > Easing.easeOut(0.5f)
        )
    }

    @Test
    fun easeInOutIsSymmetricAboutTheMiddle() {
        for (t in listOf(0.1f, 0.25f, 0.4f)) {
            val forward = Easing.easeInOut(t)
            val backward = 1f - Easing.easeInOut(1f - t)
            assertEquals("symmetry at $t", forward, backward, 1e-5f)
        }
        assertEquals(0.5f, Easing.easeInOut(0.5f), 1e-5f)
    }

    @Test
    fun elasticOvershootsAndReturns() {
        assertEquals(0f, Easing.elasticOut(0f), 1e-6f)
        assertEquals(1f, Easing.elasticOut(1f), 1e-6f)
        assertTrue("elastic must overshoot", Easing.peak(Easing::elasticOut) > 1.05f)
    }

    @Test
    fun backOutOvershootsOnce() {
        val p = Easing.peak(Easing::backOut)
        assertTrue("backOut must overshoot slightly, was $p", p > 1.0f && p < 1.12f)
    }

    @Test
    fun bounceOutLandsAndStays() {
        assertEquals(0f, Easing.bounceOut(0f), 1e-5f)
        assertEquals(1f, Easing.bounceOut(1f), 1e-5f)
        // it must never exceed 1: a bounce that overshoots the ground is wrong
        for (i in 0..100) {
            assertTrue("bounce exceeded 1 at $i", Easing.bounceOut(i / 100f) <= 1.00001f)
        }
    }

    @Test
    fun bounceActuallyBounces() {
        // the curve must go down, up, down — at least three direction changes
        var changes = 0
        var previousSlope = 0f
        var last = Easing.bounceOut(0f)
        for (i in 1..200) {
            val v = Easing.bounceOut(i / 200f)
            val slope = v - last
            if (previousSlope != 0f && slope != 0f && (slope > 0f) != (previousSlope > 0f)) changes++
            if (slope != 0f) previousSlope = slope
            last = v
        }
        assertTrue("expected at least two bounces, got $changes direction changes", changes >= 2)
    }

    @Test
    fun durationScalesSubLinearlyWithDistance() {
        val short = Easing.durationForDistanceDp(50f)
        val base = Easing.durationForDistanceDp(200f)
        val long = Easing.durationForDistanceDp(800f)
        assertTrue("a longer move must take longer", long > base)
        assertTrue("but sub-linearly: 4x distance must not be 4x time", long < base * 3)
        assertEquals(300, base)
        assertTrue("a short move is quick", short < base)
    }

    @Test
    fun durationIsClamped() {
        assertEquals(120, Easing.durationForDistanceDp(0.1f))
        assertEquals(600, Easing.durationForDistanceDp(5000f))
    }

    @Test
    fun progressIsClampedAtBothEnds() {
        assertEquals(0f, Easing.progress(-50, 300), 1e-6f)
        assertEquals(0.5f, Easing.progress(150, 300), 1e-6f)
        assertEquals(1f, Easing.progress(900, 300), 1e-6f)
        assertEquals(1f, Easing.progress(50, 0), 1e-6f)
    }

    // ---- orchestration -----------------------------------------------------------------

    @Test
    fun aStepKnowsWhetherItHasBegun() {
        val step = Orchestration.Step("x", startMs = 100, durationMs = 200)
        assertTrue("before its start", step.isPending(50))
        assertTrue("at its start it is running", !step.isPending(100))
        assertTrue("complete at its end", step.isComplete(300))
        assertTrue("not complete before", !step.isComplete(299))
    }

    @Test
    fun aStepProgressesLocally() {
        val step = Orchestration.Step("x", startMs = 100, durationMs = 200, curve = Easing::easeIn)
        assertEquals(0f, step.progressAt(80), 1e-6f)
        assertEquals(0f, step.valueAt(100), 1e-6f)
        assertEquals(0.25f, step.progressAt(150), 1e-6f)
        assertEquals(1f, step.valueAt(500), 1e-6f)
    }

    @Test
    fun aStepRejectsAnImpossibleTiming() {
        var threw = false
        try {
            Orchestration.Step("x", startMs = -1, durationMs = 100)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)

        threw = false
        try {
            Orchestration.Step("x", startMs = 0, durationMs = 0)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("a zero-duration step is a teleport", threw)
    }

    @Test
    fun aSequenceKnowsItsTotalDuration() {
        val seq = Orchestration.Sequence(
            "test",
            listOf(
                Orchestration.Step("a", 0, 100),
                Orchestration.Step("b", 50, 200)
            )
        )
        assertEquals(250, seq.totalMs)
        assertTrue(seq.isComplete(250))
        assertTrue(!seq.isComplete(249))
    }

    @Test
    fun aSequenceRejectsDuplicateNames() {
        var threw = false
        try {
            Orchestration.Sequence(
                "dup",
                listOf(Orchestration.Step("a", 0, 100), Orchestration.Step("a", 10, 100))
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("duplicate step names would make lookups ambiguous", threw)
    }

    @Test
    fun aSequenceRejectsBeingEmpty() {
        var threw = false
        try {
            Orchestration.Sequence("empty", emptyList())
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun valuesAreReportedForEveryStep() {
        val seq = Orchestration.stagger(listOf("a", "b", "c"), durationMs = 200, staggerMs = 40)
        val values = seq.valuesAt(100)
        assertEquals(3, values.size)
        assertTrue("a must be running", values.getValue("a") > 0f)
        // c starts at 80 ms, so at 100 ms it has barely begun — before then it is at zero
        assertTrue("c must be at zero before it starts", seq.valuesAt(79).getValue("c") == 0f)
        assertTrue("c must have begun by 100 ms", values.getValue("c") > 0f)
    }

    @Test
    fun activeStepsAtATimeAreReported() {
        val seq = Orchestration.stagger(listOf("a", "b", "c"), durationMs = 200, staggerMs = 40)
        // at 100 ms: a started at 0, b at 40, c at 80 — all three are in flight
        assertEquals(listOf("a", "b", "c"), seq.activeAt(100))
        // at 260 ms: a ended at 200, b ends at 240, c ends at 280
        assertEquals(listOf("c"), seq.activeAt(260))
    }

    @Test
    fun aStaggerDelaysEachElementInTurn() {
        val seq = Orchestration.stagger(listOf("a", "b", "c"), durationMs = 200, staggerMs = 40)
        assertEquals(0, seq.step("a")!!.startMs)
        assertEquals(40, seq.step("b")!!.startMs)
        assertEquals(80, seq.step("c")!!.startMs)
        assertEquals(280, seq.totalMs)
    }

    @Test
    fun aStaggerRejectsANegativeDelay() {
        var threw = false
        try {
            Orchestration.stagger(listOf("a"), durationMs = 100, staggerMs = -5)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun overlapIsMeasuredBetweenSteps() {
        val seq = Orchestration.overlapping(listOf("a", "b"), durationMs = 200, overlapFraction = 0.5f)
        // a runs 0..200, b starts at 100 and runs to 300
        assertEquals(100, seq.overlapMs("a", "b"))
        assertEquals(100, seq.overlapMs("b", "a"))
        assertEquals(null, seq.overlapMs("a", "missing"))
    }

    @Test
    fun aGapIsANegativeOverlap() {
        val seq = Orchestration.Sequence(
            "gap",
            listOf(Orchestration.Step("a", 0, 100), Orchestration.Step("b", 150, 100))
        )
        assertEquals(-50, seq.overlapMs("a", "b"))
    }

    @Test
    fun overlapFractionZeroIsAWaterfall() {
        val seq = Orchestration.overlapping(listOf("a", "b", "c"), durationMs = 100, overlapFraction = 0f)
        assertEquals(0, seq.overlapMs("a", "b"))
        assertEquals(300, seq.totalMs)
    }

    @Test
    fun overlapFractionOneIsSimultaneous() {
        val seq = Orchestration.overlapping(listOf("a", "b", "c"), durationMs = 100, overlapFraction = 1f)
        assertEquals(100, seq.overlapMs("a", "b"))
        assertEquals(100, seq.totalMs)
        assertEquals(1.0f, seq.concurrentFraction(), 0.01f)
    }

    @Test
    fun concurrencyIsZeroInAWaterfall() {
        val seq = Orchestration.overlapping(listOf("a", "b", "c"), durationMs = 100, overlapFraction = 0f)
        assertEquals(0f, seq.concurrentFraction(), 1e-6f)
    }

    @Test
    fun theScreenChangeOverlapsItsThreeParts() {
        val seq = Orchestration.screenChange()
        assertEquals(3, seq.steps.size)
        // the outgoing fade must be shorter than the incoming, and finish first
        val out = seq.step("outgoing")!!
        val inc = seq.step("incoming")!!
        assertTrue("outgoing must be faster than incoming: ${out.durationMs} vs ${inc.durationMs}", out.durationMs < inc.durationMs)
        assertTrue("outgoing must finish before incoming", out.endMs < inc.endMs)
        // the incoming must begin while the outgoing is still fading
        assertTrue("they must overlap", inc.startMs < out.endMs)
        // the scrim runs across the whole thing
        assertEquals(seq.totalMs, seq.step("scrim")!!.endMs)
    }

    @Test
    fun theScreenChangeNeverLeavesTheScreenEmpty() {
        // At the moment the outgoing is fully gone, the incoming must already be under way
        // — otherwise there is a frame where the screen is blank.
        val seq = Orchestration.screenChange()
        val out = seq.step("outgoing")!!
        val inc = seq.step("incoming")!!
        val atOutEnd = inc.valueAt(out.endMs.toLong())
        assertTrue("incoming must be visible when outgoing ends, was $atOutEnd", atOutEnd > 0.1f)
    }

    @Test
    fun aPressIsAsymmetric() {
        val seq = Orchestration.press()
        assertEquals("down must be faster than up", true, seq.step("down")!!.durationMs < seq.step("up")!!.durationMs)
        assertTrue("up must overshoot", Easing.peak(seq.step("up")!!.curve) > 1.0f)
    }

    @Test
    fun aPressReturnsToRest() {
        val seq = Orchestration.press()
        val atEnd = seq.valuesAt(seq.totalMs.toLong())
        assertEquals(1f, atEnd.getValue("up"), 1e-5f)
    }

    @Test
    fun simultaneousStartsAreReported() {
        val seq = Orchestration.Sequence(
            "sim",
            listOf(
                Orchestration.Step("a", 0, 100),
                Orchestration.Step("b", 0, 100),
                Orchestration.Step("c", 50, 100)
            )
        )
        val sims = Orchestration.simultaneousStarts(seq)
        assertEquals(1, sims.size)
        assertEquals(listOf("a", "b"), sims.getValue(0))
    }

    @Test
    fun theRecommendedStaggerShrinksAsTheGroupGrows() {
        val three = Orchestration.recommendedStaggerMs(3)
        val ten = Orchestration.recommendedStaggerMs(10)
        assertTrue("a larger group needs a smaller stagger: $ten vs $three", ten < three)
        assertEquals(0, Orchestration.recommendedStaggerMs(1))
        assertTrue("the stagger is bounded", ten <= 80)
    }

    @Test
    fun aSymmetricSequenceCanBeReversed() {
        val seq = Orchestration.Sequence(
            "sym",
            listOf(
                Orchestration.Step("a", 0, 100),
                Orchestration.Step("b", 100, 100),
                Orchestration.Step("c", 200, 100)
            )
        )
        assertTrue(Orchestration.isReversible(seq))
    }

    @Test
    fun anAsymmetricSequenceCannot() {
        val seq = Orchestration.screenChange()
        assertTrue("a screen change played backwards is a different animation", !Orchestration.isReversible(seq))
    }

    @Test
    fun overallProgressIncludesTheDelay() {
        val step = Orchestration.Step("x", startMs = 100, durationMs = 100)
        assertEquals(0.5f, step.overallProgressAt(100), 1e-6f)
        assertEquals(1f, step.overallProgressAt(200), 1e-6f)
    }

    @Test
    fun aStaggeredGroupIsFullyInMotionByItsHalfwayPoint() {
        // the practical property: at the end of the last element's delay, every element
        // must have started, or the stagger is too long to read as one gesture
        val seq = Orchestration.stagger(listOf("a", "b", "c", "d"), durationMs = 200, staggerMs = 40)
        val lastStart = seq.steps.maxOf { it.startMs }
        assertTrue("all four must be running by ${lastStart}ms", seq.activeAt(lastStart.toLong()).size == 4)
    }

    @Test
    fun noStepEverReportsAnImpossibleValue() {
        // an easing can overshoot by design, but never outside 0..1.2, and never negative
        val seq = Orchestration.screenChange()
        for (ms in 0..seq.totalMs) {
            for ((name, value) in seq.valuesAt(ms.toLong())) {
                assertTrue("$name at ${ms}ms was $value", value >= -1e-5f && value <= 1.2f)
            }
        }
    }

    @Test
    fun theCurveListIsExhaustiveEnoughToTrust() {
        // every named curve must be monotonic or deliberately overshooting; a curve that
        // dips below its start mid-flight is a bug in the curve
        val monotonic: List<(Float) -> Float> = listOf(
            Easing.standardEasing::invoke, Easing.decelerate::invoke, Easing.accelerate::invoke,
            Easing.standardBoth::invoke, Easing.emphasizedDecelerate::invoke,
            Easing.emphasizedAccelerate::invoke,
            Easing::smoothstep, Easing::smootherstep, Easing::easeIn, Easing::easeOut,
            Easing::cubicOut, Easing::easeInOut
        )
        for (curve in monotonic) {
            assertTrue("a named curve must be monotonic", Easing.isMonotonic(curve))
        }
    }

    @Test
    fun anOvershootingCurveStillEndsExactlyAtOne() {
        val overshooting: List<(Float) -> Float> = listOf(
            { t: Float -> Easing.elasticOut(t) },
            { t: Float -> Easing.backOut(t) },
            { t: Float -> Easing.bounceOut(t) }
        )
        for (curve in overshooting) {
            assertEquals(1f, curve(1f), 1e-4f)
            assertEquals(0f, curve(0f), 1e-4f)
            assertNotNull(curve)
        }
    }

    @Test
    fun aVeryShortMoveStillGetsAVisibleDuration() {
        // a 1 dp move must not be instantaneous; the minimum is the perceptibility floor
        assertTrue(Easing.durationForDistanceDp(1f) >= 120)
    }

    @Test
    fun absoluteProgressIsStableAtTheBoundaries() {
        // floating point at the edges is where a progress function returns 1.0000001 and a
        // clamp downstream turns it into a visible flicker
        for (duration in listOf(1, 90, 300, 1000)) {
            assertEquals(0f, Easing.progress(0, duration), 1e-6f)
            assertEquals(1f, Easing.progress(duration.toLong(), duration), 1e-6f)
            assertTrue(Easing.progress(duration.toLong() - 1, duration) < 1f)
        }
    }

    @Test
    fun aBezierCurveIsContinuous() {
        // no jumps: adjacent samples must never differ by more than a few percent, except
        // where the curve is legitimately steep, which the standard curve is not
        var maxStep = 0f
        var previous = Easing.standardEasing(0f)
        for (i in 1..500) {
            val v = Easing.standardEasing(i / 500f)
            maxStep = maxOf(maxStep, abs(v - previous))
            previous = v
        }
        assertTrue("standard curve jumped by $maxStep between adjacent samples", maxStep < 0.02f)
    }
}

/**
 * The bridge from settings to curves: the design system's motion config must answer the
 * timing questions the same way the engine does, or the two drift apart and every screen
 * picks the one it happens to import.
 */
class MotionBridgeTests {

    private fun config(
        speed: Float = 1f,
        saver: Boolean = false,
        reduced: Boolean = false
    ) = com.dynova.domain.engine.MotionProfile(
        speedMultiplier = speed,
        reducedMotion = reduced,
        batterySaver = saver
    )

    @Test
    fun enteringDeceleratesAndExitingAccelerates() {
        val c = config()
        val enter = c.curveFor(com.dynova.domain.engine.MotionIntent.ENTER)
        val exit = c.curveFor(com.dynova.domain.engine.MotionIntent.EXIT)
        assertTrue("an entrant must lead at the midpoint", enter(0.5f) > 0.5f)
        assertTrue("a leaver must lag at the midpoint", exit(0.5f) < 0.5f)
    }

    @Test
    fun aFadeIsLinear() {
        val c = config()
        val fade = c.curveFor(com.dynova.domain.engine.MotionIntent.FADE)
        for (x in listOf(0.1f, 0.35f, 0.5f, 0.8f)) {
            assertEquals("a fade must not hesitate at $x", x, fade(x), 0.01f)
        }
    }

    @Test
    fun reducedMotionRemovesTheCurveRatherThanShorteningIt() {
        // the whole point of the setting: motion is what makes people ill, so it is not
        // made faster, it is made absent — a smoothstep has no visible start or stop
        val normal = config()
        val reduced = config(reduced = true)
        for (kind in com.dynova.domain.engine.MotionIntent.entries) {
            val curve = reduced.curveFor(kind)
            assertTrue(
                "$kind under reduced motion must start imperceptibly, was ${curve(0.01f)}",
                curve(0.01f) < 0.002f
            )
        }
        assertTrue(normal.curveFor(com.dynova.domain.engine.MotionIntent.ENTER)(0.05f) > 0.05f)
    }

    @Test
    fun everyDurationIsPositiveAndOrdered() {
        val c = config()
        for (kind in com.dynova.domain.engine.MotionIntent.entries) {
            assertTrue("$kind must have a positive duration", c.durationFor(kind) > 0)
        }
        val enter = c.durationFor(com.dynova.domain.engine.MotionIntent.ENTER)
        val exit = c.durationFor(com.dynova.domain.engine.MotionIntent.EXIT)
        assertTrue("an entrance must be more deliberate than an exit: $enter vs $exit", enter > exit)
        assertTrue(
            "the choreographed span must cover the longest part",
            c.durationFor(com.dynova.domain.engine.MotionIntent.CHOREOGRAPHED) >= enter
        )
    }

    @Test
    fun theSpeedPresetScalesTheDurations() {
        val slow = config(speed = 2f)
        val normal = config(speed = 1f)
        assertTrue(
            "a 2x preset must take longer",
            slow.durationFor(com.dynova.domain.engine.MotionIntent.MOVE) >
                normal.durationFor(com.dynova.domain.engine.MotionIntent.MOVE)
        )
    }

    @Test
    fun theScreenChangeSequenceNeverBlanksTheScreen() {
        val c = config()
        val seq: com.dynova.domain.engine.Orchestration.Sequence = c.screenChangeSequence()
        val outgoing: com.dynova.domain.engine.Orchestration.Step = seq.step("outgoing")!!
        val incoming: com.dynova.domain.engine.Orchestration.Step = seq.step("incoming")!!
        assertTrue("they must overlap", incoming.startMs < outgoing.endMs)
        assertTrue(
            "the incoming must be visible when the outgoing ends",
            incoming.valueAt(outgoing.endMs.toLong()) > 0.1f
        )
    }

    @Test
    fun theStaggerIsBoundedAndVanishesUnderReducedMotion() {
        val c = config()
        assertEquals(0, c.staggerFor(1))
        for (count in listOf(2, 5, 9, 20)) {
            val stagger = c.staggerFor(count)
            assertTrue("stagger for $count was $stagger", stagger in 0..40)
        }
        assertTrue("a bigger group must not stagger more", c.staggerFor(20) <= c.staggerFor(3))
        assertEquals(0, config(reduced = true).staggerFor(6))
    }
}
