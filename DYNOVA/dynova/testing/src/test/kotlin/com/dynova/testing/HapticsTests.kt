package com.dynova.testing

import com.dynova.domain.engine.Haptics
import com.dynova.domain.engine.Haptics.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The third feedback channel, and the restraint that makes it usable.
 */
class HapticsTests {

    // ---- the vocabulary ----------------------------------------------------------------

    @Test
    fun everyIntentHasAPerceptiblePulse() {
        for (intent in Intent.entries) {
            val pulse = Haptics.pulseFor(intent)
            assertTrue("${intent.name} would not be felt", pulse.isPerceptible)
        }
    }

    @Test
    fun aTickIsTheWeakestThingAvailable() {
        // the ordering the design depends on: a tick must never be felt as a thump
        for (other in Intent.entries) {
            if (other == Intent.TICK) continue
            assertTrue(
                "a tick must be weaker than ${other.name}",
                Haptics.pulseFor(Intent.TICK).intensity <= Haptics.pulseFor(other).intensity
            )
        }
    }

    @Test
    fun aThumpIsStrongerThanATick() {
        assertTrue(Haptics.isWeakerThan(Intent.TICK, Intent.THUMP))
        assertTrue(!Haptics.isWeakerThan(Intent.THUMP, Intent.TICK))
    }

    @Test
    fun anErrorIsTheStrongestSinglePulse() {
        val error = Haptics.pulseFor(Intent.ERROR)
        for (intent in listOf(Intent.TICK, Intent.EDGE, Intent.THUMP, Intent.SUCCESS, Intent.WARNING)) {
            assertTrue(
                "an error must outspeak ${intent.name}",
                error.intensity > Haptics.pulseFor(intent).intensity
            )
        }
    }

    @Test
    fun anErrorIsStillComfortable() {
        // a failure is a message, not an emergency
        assertTrue(Haptics.isComfortable(Haptics.pulseFor(Intent.ERROR)))
    }

    @Test
    fun aTickIsShortEnoughNotToRumble() {
        // anything much past 10 ms is felt as a buzz rather than a click
        assertTrue(Haptics.pulseFor(Intent.TICK).durationMs <= 12)
    }

    @Test
    fun onlyTheAlarmRepeats() {
        for (intent in Intent.entries) {
            val pulse = Haptics.pulseFor(intent)
            if (intent == Intent.ALARM) {
                assertTrue("the alarm must repeat", pulse.repeats)
            } else {
                assertTrue("${intent.name} must not repeat", !pulse.repeats)
            }
        }
    }

    @Test
    fun aPulseRejectsAnImpossibleIntensity() {
        var threw = false
        try {
            Haptics.Pulse(intensity = 1.5f, durationMs = 10)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun aPulseRejectsANegativeDuration() {
        var threw = false
        try {
            Haptics.Pulse(intensity = 0.5f, durationMs = -1)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun aZeroPulseIsNotPerceptible() {
        assertTrue(!Haptics.Pulse(0f, 10).isPerceptible)
        assertTrue(!Haptics.Pulse(0.5f, 0).isPerceptible)
    }

    @Test
    fun intensityCoarsensToPlatformLevels() {
        assertEquals(Haptics.Level.LIGHT, Haptics.Pulse(0.2f, 10).platformLevel())
        assertEquals(Haptics.Level.MEDIUM, Haptics.Pulse(0.5f, 10).platformLevel())
        assertEquals(Haptics.Level.HEAVY, Haptics.Pulse(0.8f, 10).platformLevel())
    }

    @Test
    fun aTickIsLightAndAnErrorIsHeavy() {
        assertEquals(Haptics.Level.LIGHT, Haptics.pulseFor(Intent.TICK).platformLevel())
        assertEquals(Haptics.Level.HEAVY, Haptics.pulseFor(Intent.ERROR).platformLevel())
    }

    // ---- settings ----------------------------------------------------------------------

    @Test
    fun disabledMeansSilent() {
        val pulse = Haptics.pulseFor(Intent.THUMP, enabled = false)
        assertTrue(!pulse.isPerceptible)
        assertEquals(0f, pulse.intensity, 0.001f)
        assertEquals(0, pulse.durationMs)
    }

    @Test
    fun enabledWithNoReductionsIsUnchanged() {
        val base = Haptics.pulseFor(Intent.THUMP)
        val same = Haptics.pulseFor(Intent.THUMP, enabled = true)
        assertEquals(base, same)
    }

    @Test
    fun reduceHapticsScalesRatherThanRemoving() {
        // a user who asked for less feedback, not none
        val full = Haptics.pulseFor(Intent.THUMP, enabled = true)
        val reduced = Haptics.pulseFor(Intent.THUMP, enabled = true, reduceHaptics = true)
        assertTrue("it must be weaker", reduced.intensity < full.intensity)
        assertTrue("but still felt", reduced.isPerceptible)
    }

    @Test
    fun batterySaverAlsoReducesButLessThanTheAccessibilitySetting() {
        val full = Haptics.pulseFor(Intent.THUMP, enabled = true)
        val saver = Haptics.pulseFor(Intent.THUMP, enabled = true, batterySaver = true)
        val reduced = Haptics.pulseFor(Intent.THUMP, enabled = true, reduceHaptics = true)
        assertTrue(saver.intensity < full.intensity)
        assertTrue("the accessibility setting must cut deeper", reduced.intensity < saver.intensity)
    }

    @Test
    fun theTwoReductionsStack() {
        val both = Haptics.pulseFor(Intent.THUMP, enabled = true, reduceHaptics = true, batterySaver = true)
        val one = Haptics.pulseFor(Intent.THUMP, enabled = true, reduceHaptics = true)
        assertTrue(both.intensity < one.intensity)
    }

    @Test
    fun aScaledPulseKeepsAShortDurationPerceptible() {
        // rounding a 8 ms tick down to zero would silently drop every tick in saver mode
        val scaled = Haptics.pulseFor(Intent.TICK, enabled = true, batterySaver = true, reduceHaptics = true)
        assertTrue("a scaled tick must survive rounding", scaled.durationMs >= 1)
    }

    @Test
    fun disabledOverridesEveryReduction() {
        val pulse = Haptics.pulseFor(Intent.ERROR, enabled = false, reduceHaptics = false, batterySaver = false)
        assertEquals(0f, pulse.intensity, 0.001f)
    }

    @Test
    fun intensityNeverLeavesItsRange() {
        for (intent in Intent.entries) {
            for (enabled in listOf(true, false)) {
                for (reduce in listOf(true, false)) {
                    for (saver in listOf(true, false)) {
                        val p = Haptics.pulseFor(intent, enabled, reduce, saver)
                        assertTrue("${intent.name} gave ${p.intensity}", p.intensity in 0f..1f)
                    }
                }
            }
        }
    }

    // ---- throttling --------------------------------------------------------------------

    @Test
    fun aFirstHapticIsAlwaysAllowed() {
        val tracker = Haptics.Tracker()
        assertTrue(tracker.allows(Intent.TICK, 0))
        assertTrue(tracker.allows(Intent.TICK, 1000))
    }

    @Test
    fun aSecondTickTooSoonIsSuppressed() {
        // the rule that keeps a scroll from buzzing
        val tracker = Haptics.Tracker().record(Intent.TICK, 1000)
        assertTrue("10 ms later is too soon", !tracker.allows(Intent.TICK, 1010))
        assertTrue("41 ms later is still too soon", !tracker.allows(Intent.TICK, 1041))
        assertTrue("past the window is fine", tracker.allows(Intent.TICK, 1000L + Haptics.minimumIntervalMs(Intent.TICK)))
    }

    @Test
    fun differentIntentsAreThrottledSeparately() {
        val tracker = Haptics.Tracker().record(Intent.TICK, 1000)
        assertTrue("a thump is not blocked by a recent tick", tracker.allows(Intent.THUMP, 1001))
    }

    @Test
    fun aThumpHasALongerWindowThanATick() {
        assertTrue(Haptics.minimumIntervalMs(Intent.THUMP) > Haptics.minimumIntervalMs(Intent.TICK))
        assertTrue(Haptics.minimumIntervalMs(Intent.ALARM) >= Haptics.minimumIntervalMs(Intent.THUMP))
    }

    @Test
    fun aClockThatWentBackwardsDoesNotLockOutHaptics() {
        // suspension or a time change must not silence the device until the clock catches up
        val tracker = Haptics.Tracker().record(Intent.THUMP, 5000)
        assertTrue(tracker.allows(Intent.THUMP, 100))
    }

    @Test
    fun countsAreTracked() {
        var tracker = Haptics.Tracker()
        assertEquals(0, tracker.countOf(Intent.TICK))
        tracker = tracker.record(Intent.TICK, 0)
        tracker = tracker.record(Intent.TICK, 100)
        assertEquals(2, tracker.countOf(Intent.TICK))
        assertEquals(2, tracker.total)
    }

    @Test
    fun firingReturnsANewTrackerAndAPulse() {
        val tracker = Haptics.Tracker()
        val (pulse, next) = tracker.fire(Intent.THUMP, 100, Haptics.pulseFor(Intent.THUMP))
        assertNotNull(pulse)
        assertEquals(1, next.countOf(Intent.THUMP))
        assertEquals("the original must be untouched", 0, tracker.countOf(Intent.THUMP))
    }

    @Test
    fun aSuppressedFireReturnsNoPulse() {
        val tracker = Haptics.Tracker().record(Intent.TICK, 100)
        val (pulse, next) = tracker.fire(Intent.TICK, 110, Haptics.pulseFor(Intent.TICK))
        assertNull(pulse)
        assertEquals("a suppressed haptic must not be recorded", 1, next.countOf(Intent.TICK))
    }

    @Test
    fun animperceptiblePulseIsNotFired() {
        val tracker = Haptics.Tracker()
        val (pulse, next) = tracker.fire(Intent.TICK, 0, Haptics.Pulse(0.01f, 0))
        assertNull(pulse)
        assertEquals(0, next.total)
    }

    @Test
    fun aFastScrollFiresFarFewerHapticsThanFrames() {
        // 200 frames of scrolling at 16 ms with the index changing 60 times must not produce
        // 60 haptics — the throttle has to cut it down
        var tracker = Haptics.Tracker()
        var fired = 0
        var previousIndex = 0
        for (frame in 0 until 200) {
            val now = frame * 16L
            val index = frame / 3
            if (Haptics.shouldTickOnScroll(previousIndex, index, enabled = true)) {
                val (pulse, next) = tracker.fire(Intent.TICK, now, Haptics.pulseFor(Intent.TICK))
                if (pulse != null) fired++
                tracker = next
            }
            previousIndex = index
        }
        // The bound is the arithmetic, not a feel: 3,200 ms of scroll cannot fit more than
        // 3,200 / minimumIntervalMs ticks. Asserting a smaller number than the policy allows
        // would be a test of my taste rather than of the throttle.
        val ceiling = 3200 / Haptics.minimumIntervalMs(Intent.TICK)
        assertTrue("fired $fired times; the policy allows at most $ceiling", fired <= ceiling)
        assertTrue("and it must actually fire", fired >= 4)
        assertTrue("but it must fire at all", fired > 0)
    }

    // ---- scroll and boundaries ---------------------------------------------------------

    @Test
    fun aScrollTicksOncePerItemCrossed() {
        assertTrue(Haptics.shouldTickOnScroll(3, 4, enabled = true))
        assertTrue(!Haptics.shouldTickOnScroll(3, 3, enabled = true))
        assertTrue("disabled means no tick", !Haptics.shouldTickOnScroll(3, 4, enabled = false))
    }

    @Test
    fun anEdgeTickGrowsWithOverscrollAndSaturates() {
        assertTrue(!Haptics.edgeIntensity(0f).let { it > 0f })
        val small = Haptics.edgeIntensity(10f)
        val large = Haptics.edgeIntensity(100f)
        val beyond = Haptics.edgeIntensity(500f)
        assertTrue(small > 0f)
        assertTrue(large > small)
        assertTrue("it must saturate", beyond <= 0.56f)
        assertEquals(0.55f, Haptics.edgeIntensity(120f), 0.01f)
    }

    @Test
    fun aDragTickIsBounded() {
        assertTrue(Haptics.dragTickIntensity(1) > 0f)
        assertTrue("a long drag must not become a jolt", Haptics.dragTickIntensity(50) <= 0.5f)
    }

    // ---- long press --------------------------------------------------------------------

    @Test
    fun aLongPressEscalatesExactlyOnce() {
        // crossing the threshold fires; continuing to hold does not keep firing
        assertTrue(Haptics.shouldEscalateLongPress(previousMs = 480, currentMs = 510))
        assertTrue(!Haptics.shouldEscalateLongPress(previousMs = 510, currentMs = 600))
        assertTrue(!Haptics.shouldEscalateLongPress(previousMs = 100, currentMs = 200))
    }

    @Test
    fun aLongPressPulseIsAThump() {
        assertEquals(Haptics.pulseFor(Intent.THUMP), Haptics.longPressPulse())
    }

    // ---- patterns ----------------------------------------------------------------------

    @Test
    fun anAlarmProducesAThreePartTimeline() {
        val pattern = Haptics.alarmPattern()
        assertEquals("delay, pulse, gap", 3, pattern.size)
        assertEquals(0, pattern[0])
        assertEquals(400, pattern[1])
        assertTrue("the gap must be positive", pattern[2] > 0)
    }

    @Test
    fun aNonRepeatingPulseProducesASingleTimeline() {
        assertEquals(listOf(18), Haptics.alarmPattern(Haptics.pulseFor(Intent.THUMP)))
    }

    @Test
    fun anAlarmCycleIsBounded() {
        assertTrue(Haptics.alarmCycleMs() in 200..30_000)
    }

    @Test
    fun aPatternNeedsMoreThanOnePulseToBeRecognised() {
        // one long pulse is a motor, two short ones are a pattern
        assertTrue(!Haptics.isRecognisablePattern(listOf(Haptics.pulseFor(Intent.ALARM))))
        assertTrue(
            Haptics.isRecognisablePattern(
                listOf(Haptics.pulseFor(Intent.ERROR), Haptics.pulseFor(Intent.ERROR))
            )
        )
    }

    @Test
    fun theMinimumPatternIsTwo() {
        assertEquals(2, Haptics.MIN_PATTERN_PULSES)
    }

    @Test
    fun hapticsTooCloseTogetherAreMerged() {
        // below 30 ms the actuator has not finished the first pulse
        assertTrue(Haptics.isMerged(10))
        assertTrue(!Haptics.isMerged(50))
        assertTrue(!Haptics.isMerged(30))
    }

    // ---- hardware ----------------------------------------------------------------------

    @Test
    fun aDeviceWithNoActuatorGetsNothing() {
        val adapted = Haptics.adapt(
            Haptics.pulseFor(Intent.THUMP),
            Haptics.Capabilities(hasActuator = false)
        )
        assertTrue(!adapted.isPerceptible)
    }

    @Test
    fun aShortPulseIsStretchedWhereItCannotBeRendered() {
        // an 8 ms tick on hardware that needs 20 ms would otherwise be sent and dropped
        val adapted = Haptics.adapt(
            Haptics.pulseFor(Intent.TICK),
            Haptics.Capabilities(supportsShortPulses = false)
        )
        assertEquals(20, adapted.durationMs)
    }

    @Test
    fun aLongPulseIsNotStretched() {
        val adapted = Haptics.adapt(
            Haptics.pulseFor(Intent.THUMP),
            Haptics.Capabilities(supportsShortPulses = false)
        )
        assertEquals(Haptics.pulseFor(Intent.THUMP).durationMs, adapted.durationMs)
    }

    @Test
    fun withoutAmplitudeControlAPulseIsEitherOnOrOff() {
        val caps = Haptics.Capabilities(amplitudeControl = false)
        val adapted = Haptics.adapt(Haptics.pulseFor(Intent.TICK), caps)
        assertEquals(1f, adapted.intensity, 0.001f)
        assertEquals(Haptics.Level.MEDIUM, caps.deliverable(Haptics.pulseFor(Intent.TICK)))
    }

    @Test
    fun aSupportedDeviceIsRecognised() {
        assertTrue(Haptics.isSupported(Haptics.Capabilities()))
        assertTrue(!Haptics.isSupported(Haptics.Capabilities(hasActuator = false)))
    }

    @Test
    fun hardwareWithoutControlReportsTheLevelItWillDeliver() {
        // every pulse becomes the same buzz, and the caller should know that
        val caps = Haptics.Capabilities(amplitudeControl = false)
        assertEquals(
            caps.deliverable(Haptics.pulseFor(Intent.TICK)),
            caps.deliverable(Haptics.pulseFor(Intent.ERROR))
        )
    }

    // ---- screens and comfort -----------------------------------------------------------

    @Test
    fun aPocketedDeviceStillFires() {
        // the inverse of the visual rule: a pocketed phone is exactly when a haptic matters
        assertTrue(Haptics.shouldFireWhileScreenOff(deviceSilenced = false))
        assertTrue(!Haptics.shouldFireWhileScreenOff(deviceSilenced = true))
    }

    @Test
    fun anOversizedPulseIsCoarsenedIntoTheComfortableRange() {
        val tooStrong = Haptics.Pulse(intensity = 1f, durationMs = 40)
        val comforted = Haptics.comfort(tooStrong)
        assertTrue(Haptics.isComfortable(comforted))
        assertEquals(Haptics.MAX_COMFORTABLE_INTENSITY, comforted.intensity, 0.001f)
    }

    @Test
    fun aComfortablePulseIsLeftAlone() {
        val fine = Haptics.pulseFor(Intent.THUMP)
        assertEquals(fine, Haptics.comfort(fine))
    }

    @Test
    fun theComfortCeilingIsBelowMaximum() {
        assertTrue(Haptics.MAX_COMFORTABLE_INTENSITY < 1f)
        assertTrue(Haptics.MAX_COMFORTABLE_INTENSITY > 0.6f)
    }

    @Test
    fun intensityGapIsAbsolute() {
        val a = Haptics.Pulse(0.8f, 10)
        val b = Haptics.Pulse(0.3f, 10)
        assertEquals(0.5f, Haptics.intensityGap(a, b), 0.001f)
        assertEquals(Haptics.intensityGap(a, b), Haptics.intensityGap(b, a), 0.001f)
    }

    @Test
    fun everyIntentIsWithinComfort() {
        // no intent the interface can express should ever be startling
        for (intent in Intent.entries) {
            assertTrue("${intent.name} is uncomfortable", Haptics.isComfortable(Haptics.pulseFor(intent)))
        }
    }

    @Test
    fun aTrackerIsImmutable() {
        // the data class copy the fire() contract relies on
        val tracker = Haptics.Tracker().record(Intent.TICK, 10)
        assertEquals(1, tracker.countOf(Intent.TICK))
        val next = tracker.record(Intent.TICK, 200)
        assertEquals("the old tracker must not be mutated", 1, tracker.countOf(Intent.TICK))
        assertEquals(2, next.countOf(Intent.TICK))
    }
}
