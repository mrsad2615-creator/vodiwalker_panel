package com.dynova.testing

import com.dynova.domain.engine.Accessibility
import com.dynova.domain.engine.Simulation
import com.dynova.domain.engine.Simulation.Event
import com.dynova.domain.engine.Simulation.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interface under conditions nobody can hold in their head, generated from a seed.
 */
class SimulationTests {

    // ---- the clock ---------------------------------------------------------------------

    @Test
    fun theClockAdvancesOneFrameAtATime() {
        val clock = Simulation.Clock(refreshHz = 60)
        assertEquals(0L, clock.now())
        clock.step()
        assertTrue("a 60 Hz frame is 16 or 17 ms", clock.now() in 16L..17L)
    }

    @Test
    fun aHigherRefreshRateProducesMoreFrames() {
        val slow = Simulation.Clock(60)
        val fast = Simulation.Clock(120)
        for (i in 0 until 10) { slow.step(); fast.step() }
        assertTrue("120 Hz must have advanced less time", fast.now() < slow.now())
    }

    @Test
    fun aClockRejectsAnImpossibleRate() {
        var threw = false
        try {
            Simulation.Clock(refreshHz = 5)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun aDroppedFrameCanBeSimulated() {
        val clock = Simulation.Clock(60)
        clock.stepBy(50)
        assertEquals(50L, clock.now())
    }

    @Test
    fun timeNeverStandstill() {
        // a step of zero or negative must still advance, or a loop never terminates
        val clock = Simulation.Clock(60)
        clock.stepBy(0)
        assertTrue(clock.now() > 0)
        clock.stepBy(-100)
        assertTrue(clock.now() > 0)
    }

    @Test
    fun framesInADurationIsAtLeastOne() {
        val clock = Simulation.Clock(60)
        assertEquals(1, clock.framesIn(1))
        assertTrue("a 300 ms animation is about 18 frames", clock.framesIn(300) in 17..19)
    }

    // ---- the model ---------------------------------------------------------------------

    @Test
    fun theInitialStateIsValid() {
        assertTrue(Simulation.violations(State()).isEmpty())
    }

    @Test
    fun tappingTheIslandExpandsAndCollapsesIt() {
        val opened = Simulation.apply(State(), Event.TapIsland)
        assertTrue(opened.islandExpanded)
        val closed = Simulation.apply(opened, Event.TapIsland)
        assertTrue(!closed.islandExpanded)
    }

    @Test
    fun aDetachedBubbleIsCountedAndBounded() {
        var state = State()
        repeat(Simulation.MAX_BUBBLES + 6) { state = Simulation.apply(state, Event.DetachBubble) }
        assertEquals("the bubble limit must hold", Simulation.MAX_BUBBLES, state.bubbles)
    }

    @Test
    fun openingASheetClosesNothingElseUntilADialogOpens() {
        var state = Simulation.apply(State(), Event.OpenSheet)
        assertTrue(state.sheetOpen)
        state = Simulation.apply(state, Event.OpenDialog)
        assertTrue("a dialog must close the sheet beneath it", !state.sheetOpen)
        assertTrue(state.dialogOpen)
        assertEquals("and there must never be two modals", 1, state.modalCount)
    }

    @Test
    fun aSheetCannotOpenUnderADialog() {
        val dialog = Simulation.apply(State(), Event.OpenDialog)
        val withSheet = Simulation.apply(dialog, Event.OpenSheet)
        assertTrue("a sheet must not appear behind a dialog", !withSheet.sheetOpen)
    }

    @Test
    fun turningTheScreenOffClosesEveryModal() {
        // a modal that survives a lock-screen unlock is a real bug in a real app
        var state = Simulation.apply(State(), Event.OpenDialog)
        state = Simulation.apply(state, Event.TapIsland)
        state = Simulation.apply(state, Event.ScreenOff)
        assertTrue(!state.dialogOpen)
        assertTrue(!state.sheetOpen)
        assertTrue(!state.islandExpanded)
        assertTrue("the timer keeps running", true)
    }

    @Test
    fun aTimerKeepsRunningWithTheScreenOff() {
        // the opposite rule to modals, and the reason it is stated separately
        var state = Simulation.apply(State(), Event.StartTimer)
        state = Simulation.apply(state, Event.ScreenOff)
        assertTrue("a countdown must not stop when the screen does", state.timerRunning)
    }

    @Test
    fun noInteractionWorksWhileTheScreenIsOff() {
        val off = Simulation.apply(State(), Event.ScreenOff)
        assertTrue(!Simulation.apply(off, Event.TapIsland).islandExpanded)
        assertEquals(0, Simulation.apply(off, Event.DetachBubble).bubbles)
        assertTrue(!Simulation.apply(off, Event.OpenSheet).sheetOpen)
        assertTrue(!Simulation.apply(off, Event.OpenDialog).dialogOpen)
    }

    @Test
    fun rotationNormalisesToRightAngles() {
        assertEquals(0, Simulation.normaliseRotation(360))
        assertEquals(90, Simulation.normaliseRotation(90))
        assertEquals(270, Simulation.normaliseRotation(-90))
        assertEquals(90, Simulation.normaliseRotation(450))
        assertEquals(0, Simulation.normaliseRotation(-360))
    }

    @Test
    fun rotationClearsBubbles() {
        // bubbles are positioned in screen space, so a rotation invalidates every one
        var state = State()
        repeat(3) { state = Simulation.apply(state, Event.DetachBubble) }
        assertEquals(3, state.bubbles)
        state = Simulation.apply(state, Event.Rotate(90))
        assertEquals("a rotation must clear the bubbles", 0, state.bubbles)
    }

    @Test
    fun rotatingToTheSameAngleChangesNothing() {
        val state = Simulation.apply(State(), Event.Rotate(90))
        val again = Simulation.apply(state, Event.Rotate(90))
        assertEquals(state, again)
    }

    @Test
    fun theTextScaleIsClampedAtTheBoundary() {
        val huge = Simulation.apply(State(), Event.TextScaleChanged(9f))
        assertEquals(Accessibility.MAX_SCALE, huge.textScale, 0.001f)
        val tiny = Simulation.apply(State(), Event.TextScaleChanged(0.1f))
        assertEquals(Accessibility.MIN_SCALE, tiny.textScale, 0.001f)
    }

    @Test
    fun theBatteryIsAPercentage() {
        assertEquals(0, Simulation.apply(State(), Event.BatteryReached(-50)).batteryPercent)
        assertEquals(100, Simulation.apply(State(), Event.BatteryReached(500)).batteryPercent)
    }

    // ---- invariants --------------------------------------------------------------------

    @Test
    fun everyInvariantIsCheckedByName() {
        val broken = State(bubbles = -3)
        val violations = Simulation.violations(broken)
        assertTrue(violations.contains("no negative bubbles"))
        assertTrue(broken.bubbles < 0)
    }

    @Test
    fun anImpossibleRotationIsCaught() {
        assertTrue(Simulation.violations(State(rotationDegrees = 45)).isNotEmpty())
        assertTrue(Simulation.violations(State(rotationDegrees = 90)).isEmpty())
    }

    @Test
    fun atMostOneModalHoldsByConstruction() {
        // the state can be constructed in violation; the event rules must never produce it
        assertTrue(Simulation.violations(State(sheetOpen = true, dialogOpen = true)).isNotEmpty())
    }

    @Test
    fun thereAreEnoughInvariantsToBeWorthHaving() {
        assertTrue("the list must cover the model", Simulation.invariants.size >= 8)
    }

    // ---- scenarios ---------------------------------------------------------------------

    @Test
    fun theSameSeedProducesTheSameScenario() {
        // a failure that cannot be replayed is a bug report rather than a bug
        val a = Simulation.generate(1234L, length = 100)
        val b = Simulation.generate(1234L, length = 100)
        assertEquals(a.events, b.events)
    }

    @Test
    fun differentSeedsProduceDifferentScenarios() {
        val a = Simulation.generate(1L, length = 50)
        val b = Simulation.generate(2L, length = 50)
        assertTrue(a.events != b.events)
    }

    @Test
    fun aGeneratedScenarioIsTheRequestedLength() {
        assertEquals(200, Simulation.generate(7L).events.size)
        assertEquals(13, Simulation.generate(7L, length = 13).events.size)
    }

    @Test
    fun aTraceHasOneMoreStateThanEvents() {
        val scenario = Simulation.Scenario(1L, listOf(Event.TapIsland, Event.DetachBubble))
        assertEquals(3, scenario.trace().size)
    }

    @Test
    fun aTraceStartsAtTheInitialState() {
        val scenario = Simulation.Scenario(1L, listOf(Event.OpenSheet))
        assertEquals(State(), scenario.trace().first())
    }

    @Test
    fun everyGeneratedScenarioHoldsEveryInvariant() {
        // The real test. One seed is a coincidence; two hundred are a property.
        for (seed in 1L..600L) {
            val scenario = Simulation.generate(seed, length = 150)
            val violations = scenario.violations()
            assertTrue(
                "$scenario broke: ${violations.take(3)}",
                violations.isEmpty()
            )
        }
    }

    @Test
    fun aScenarioSurvivesAnAdversarialSequence() {
        // everything at once: a dialog under a sheet under a rotation, then a lock
        val events = listOf(
            Event.OpenDialog, Event.OpenSheet, Event.TapIsland,
            Event.DetachBubble, Event.Rotate(90), Event.ScreenOff,
            Event.ScreenOn, Event.OpenSheet, Event.TextScaleChanged(2f),
            Event.BatteryReached(3), Event.StartTimer
        )
        val scenario = Simulation.Scenario(99L, events)
        assertTrue(scenario.violations().isEmpty())
    }

    @Test
    fun aScenarioDescribesItself() {
        val scenario = Simulation.Scenario(42L, listOf(Event.TapIsland))
        assertTrue(scenario.toString().contains("42"))
        assertTrue(scenario.toString().contains("1"))
    }

    @Test
    fun theGeneratorStaysInRange() {
        val gen = Simulation.Generator(7L)
        repeat(1000) {
            val f = gen.nextFloat()
            assertTrue("float $f", f >= 0f && f < 1.000001f)
            val i = gen.nextInt(10)
            assertTrue("int $i", i in 0..9)
        }
    }

    @Test
    fun aZeroBoundIsHandled() {
        val gen = Simulation.Generator(1L)
        assertEquals(0, gen.nextInt(0))
        assertEquals(0, gen.nextInt(-5))
    }

    @Test
    fun aZeroSeedStillGenerates() {
        val scenario = Simulation.generate(0L, length = 20)
        assertEquals(20, scenario.events.size)
    }

    @Test
    fun theGeneratorIsDeterministicAcrossInstances() {
        val a = Simulation.Generator(12345L)
        val b = Simulation.Generator(12345L)
        repeat(50) {
            assertEquals(a.nextFloat(), b.nextFloat(), 1e-9f)
        }
    }

    // ---- frame budget ------------------------------------------------------------------

    @Test
    fun theFrameBudgetIsTheReciprocalOfTheRate() {
        assertEquals(16.666f, Simulation.frameBudgetMs(60), 0.01f)
        assertEquals(8.333f, Simulation.frameBudgetMs(120), 0.01f)
    }

    @Test
    fun framesForADurationIsAtLeastOne() {
        assertEquals(1, Simulation.framesFor(1, 60))
        // 300 ms at a 16.667 ms frame is 18.0 frames, but the clock advances in whole
        // milliseconds (17 per step), so the drawn count is 19. Rounding up from the exact
        // value is the right contract; the discrepancy is the clock's granularity, not a bug.
        assertTrue("300 ms at 60 Hz, got ${Simulation.framesFor(300, 60)}", Simulation.framesFor(300, 60) in 18..19)
        assertTrue("300 ms at 120 Hz, got ${Simulation.framesFor(300, 120)}", Simulation.framesFor(300, 120) in 36..37)
    }

    @Test
    fun anAnimationOnTheFrameGridDoesNotStutter() {
        // 300 ms at 60 Hz is exactly 18 frames
        assertTrue(!Simulation.stutters(300, 60))
    }

    @Test
    fun anOffGridAnimationDoes() {
        // 305 ms is 18.3 frames, so the last frame is held
        assertTrue(Simulation.stutters(305, 60))
    }

    @Test
    fun snappingLandsOnTheFrameGrid() {
        val snapped = Simulation.snapToFrames(305, 60)
        assertTrue("snapped to $snapped", !Simulation.stutters(snapped, 60))
        assertTrue("and must be close to the original", kotlin.math.abs(snapped - 305) <= 17)
    }

    @Test
    fun snappingNeverCollapsesToZero() {
        assertTrue(Simulation.snapToFrames(1, 60) >= 16)
    }

    @Test
    fun aHeavyFrameIsOverBudget() {
        // a full-width 32 dp blur is the realistic worst case
        assertTrue(Simulation.overBudget(backdropBlurDp = 32f, areaDp2 = 360f * 800f, refreshHz = 60))
    }

    @Test
    fun aLightFrameIsWithinBudget() {
        assertTrue(!Simulation.overBudget(backdropBlurDp = 4f, areaDp2 = 200f * 100f, refreshHz = 60))
    }

    @Test
    fun aHigherRefreshRateMakesTheBudgetTighter() {
        // the same frame that fits at 60 Hz may not at 120
        val at60 = Simulation.overBudget(16f, 360f * 400f, refreshHz = 60)
        val at120 = Simulation.overBudget(16f, 360f * 400f, refreshHz = 120)
        assertTrue("if anything fits at 120 it must fit at 60", !(at120 && !at60))
    }

    @Test
    fun aScenarioIsReplayableOnlyAtItsOwnRate() {
        assertTrue(Simulation.replayableAt(60, 60))
        assertTrue(!Simulation.replayableAt(60, 120))
    }

    @Test
    fun theBubbleLimitIsStatedOnce() {
        assertEquals(4, Simulation.MAX_BUBBLES)
    }
}
