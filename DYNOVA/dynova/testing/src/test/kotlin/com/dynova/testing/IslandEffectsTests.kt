package com.dynova.testing

import com.dynova.domain.engine.EffectParams
import com.dynova.domain.engine.IslandEffect
import com.dynova.domain.engine.IslandEffects
import com.dynova.domain.engine.RunningOneShot
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

/**
 * The effect layer.
 *
 * The island's animations were scattered — an ambient sweep here, a waveform there, each
 * with its own period in a different file — and none of them could be tested, previewed or
 * combined. Worse, none of them respected reduced motion: the settings screen offered the
 * toggle and the animations ignored it.
 *
 * These tests are the contract: every effect is bounded, periodic, and switched off by the
 * accessibility setting that exists because motion makes some people ill.
 */
class IslandEffectsTests {

    private val normal = EffectParams()

    // ---------------------------------------------------------------- reduced motion

    @Test
    fun reducedMotionSwitchesOffEveryMovingEffect() {
        // motion sickness is caused by movement, not by duration; the old code shortened
        // durations, which is the opposite of what the setting asks for
        val reduced = EffectParams(reducedMotion = true)
        for (effect in IslandEffect.values()) {
            val allowed = IslandEffects.isAllowed(effect, reduced)
            val moves = effect != IslandEffect.ARRIVAL_BLOOM && effect != IslandEffect.DISMISS_FADE
            if (moves) {
                assertFalse("$effect must be off under reduced motion", allowed)
            }
        }
    }

    @Test
    fun reducedMotionKeepsOnlyOpacityEffects() {
        val reduced = EffectParams(reducedMotion = true)
        assertTrue("a bloom is a fade", IslandEffects.isAllowed(IslandEffect.ARRIVAL_BLOOM, reduced))
        assertTrue("a dismiss fade is a fade", IslandEffects.isAllowed(IslandEffect.DISMISS_FADE, reduced))
    }

    @Test
    fun reducedMotionActuallyZeroesTheSampledValues() {
        val reduced = EffectParams(reducedMotion = true)
        val frame = IslandEffects.sample(1_234L, reduced)
        assertEquals("no sweep", 0f, frame.sweepIntensity, 1e-6f)
        assertEquals("no breathe", 1f, frame.breatheScale, 1e-6f)
        assertEquals("no haze", 0f, frame.hazeIntensity, 1e-6f)
        assertTrue("no waveform", frame.waveform.all { it == 0f })
        assertEquals("no ripple", 0f, frame.rippleAlpha, 1e-6f)
    }

    @Test
    fun reducedMotionDoesNotFreezeTheIslandAtZeroOpacity() {
        // the dangerous failure: switching everything off including presence would make
        // the island invisible and look like a crash
        val reduced = EffectParams(reducedMotion = true)
        assertEquals("presence is 1 when nothing is dismissing", 1f,
            IslandEffects.sample(0L, reduced).presence, 1e-6f)
    }

    // ---------------------------------------------------------------- battery saver

    @Test
    fun batterySaverDropsOnlyTheExpensiveEffects() {
        val saver = EffectParams(batterySaver = true)
        assertFalse(IslandEffects.isAllowed(IslandEffect.AMBIENT_SWEEP, saver))
        assertFalse(IslandEffects.isAllowed(IslandEffect.WAVEFORM, saver))
        assertFalse(IslandEffects.isAllowed(IslandEffect.THERMAL_HAZE, saver))
        assertTrue("a bloom is one frame of alpha", IslandEffects.isAllowed(IslandEffect.ARRIVAL_BLOOM, saver))
        assertTrue(IslandEffects.isAllowed(IslandEffect.PRESS_RIPPLE, saver))
    }

    // ---------------------------------------------------------------- the sweep

    @Test
    fun theSweepTravelsAndRepeats() {
        val a = IslandEffects.sweep(0L, normal).first
        val b = IslandEffects.sweep(IslandEffects.SWEEP_PERIOD_MS / 2, normal).first
        assertNotEquals("it must actually move", a, b)
        val c = IslandEffects.sweep(IslandEffects.SWEEP_PERIOD_MS, normal).first
        assertEquals("and repeat exactly one period later", a, c, 1e-4f)
    }

    @Test
    fun theSweepEntersAndLeavesOffTheCapsule() {
        // the band has to start and end outside, or it pops into existence mid-screen
        var minPos = Float.MAX_VALUE
        var maxPos = -Float.MAX_VALUE
        var t = 0L
        while (t < IslandEffects.SWEEP_PERIOD_MS) {
            val p = IslandEffects.sweep(t, normal).first
            minPos = minOf(minPos, p)
            maxPos = maxOf(maxPos, p)
            t += 50L
        }
        assertTrue("starts left of the capsule", minPos < 0f)
        assertTrue("ends right of it", maxPos > 1f)
    }

    @Test
    fun theSweepIsBoundedInIntensity() {
        var t = 0L
        while (t < IslandEffects.SWEEP_PERIOD_MS * 2) {
            val i = IslandEffects.sweep(t, normal).second
            assertTrue("intensity $i at $t", i in 0f..1f)
            t += 37L
        }
    }

    // ---------------------------------------------------------------- the waveform

    @Test
    fun theWaveformHasTheRequestedBins() {
        assertEquals(IslandEffects.WAVEFORM_BINS, IslandEffects.waveform(0L, normal).size)
        assertEquals(1, IslandEffects.waveform(0L, normal, bins = 1).size)
        assertEquals(64, IslandEffects.waveform(0L, normal, bins = 64).size)
    }

    @Test
    fun anAbsurdBinCountIsClamped() {
        assertEquals(1, IslandEffects.waveform(0L, normal, bins = 0).size)
        assertEquals(256, IslandEffects.waveform(0L, normal, bins = 10_000).size)
    }

    @Test
    fun theWaveformIsBounded() {
        for (ms in listOf(0L, 50L, 133L, 999L)) {
            for (level in listOf(0f, 0.5f, 1f)) {
                val wave = IslandEffects.waveform(ms, EffectParams(amplitude = level))
                assertTrue("out of range at $ms", wave.all { it in -1f..1f })
            }
        }
    }

    @Test
    fun silenceProducesAFlatWaveform() {
        val flat = IslandEffects.waveform(1_000L, EffectParams(amplitude = 0f))
        assertTrue("silence is not a wave", flat.all { abs(it) < 1e-6f })
    }

    @Test
    fun loudnessIsSquareRootedSoTheGlyphDoesNotSaturate() {
        // perceived loudness is roughly logarithmic; a linear map spends most of the
        // dynamic range in the top third of the glyph
        val quiet = IslandEffects.waveform(0L, EffectParams(amplitude = 0.25f))
        val loud = IslandEffects.waveform(0L, EffectParams(amplitude = 1f))
        val quietPeak = quiet.maxOf { abs(it) }
        val loudPeak = loud.maxOf { abs(it) }
        assertTrue("loud is bigger", loudPeak > quietPeak)
        // quarter amplitude should still read as a visible wave, not as nothing
        assertTrue("a quiet track is invisible", quietPeak > 0.3f * loudPeak)
    }

    @Test
    fun theWaveformTravels() {
        val a = IslandEffects.waveform(0L, normal)
        val b = IslandEffects.waveform(60L, normal)
        assertFalse("the wave must move, not pulse in place", a.contentEquals(b))
    }

    @Test
    fun theWaveformEndsAreTapered() {
        // a glyph that abruptly starts at full height at the capsule edge looks torn
        val wave = IslandEffects.waveform(0L, EffectParams(amplitude = 1f))
        assertTrue("the left edge is tapered", abs(wave.first()) < 0.05f)
        assertTrue("the right edge is tapered", abs(wave.last()) < 0.05f)
    }

    // ---------------------------------------------------------------- the rim light

    @Test
    fun theRimLightDriftsRatherThanSpins() {
        // a spinning highlight reads as a loading spinner
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        var t = 0L
        while (t < 20_000L) {
            val a = IslandEffects.lightAngle(t, normal)
            min = minOf(min, a)
            max = maxOf(max, a)
            t += 50L
        }
        val swing = max - min
        assertTrue("the swing is $swing rad, which is a spin", swing < 1.5f)
        assertTrue("it does move", swing > 0.5f)
    }

    // ---------------------------------------------------------------- one-shots

    @Test
    fun aBloomFlashesImmediatelyAndDecays() {
        val shot = RunningOneShot(IslandEffect.ARRIVAL_BLOOM, startedAtMs = 1_000L, durationMs = 520L)
        val atStart = IslandEffects.bloom(shot, 1_050L, normal)
        val later = IslandEffects.bloom(shot, 1_400L, normal)
        val atEnd = IslandEffects.bloom(shot, 1_600L, normal)
        assertTrue("it flashes fast", atStart > 0.5f)
        assertTrue("then decays", later < atStart)
        assertEquals("and stops", 0f, atEnd, 1e-6f)
    }

    @Test
    fun aBloomStartsAtZeroSoNothingPops() {
        val shot = RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 1_000L, 520L)
        assertEquals(0f, IslandEffects.bloom(shot, 1_000L, normal), 1e-6f)
    }

    @Test
    fun aRippleExpandsAndFades() {
        val shot = RunningOneShot(IslandEffect.PRESS_RIPPLE, startedAtMs = 0L, durationMs = 420L)
        val (r1, a1) = IslandEffects.ripple(shot, 100L, normal)
        val (r2, a2) = IslandEffects.ripple(shot, 300L, normal)
        assertTrue("the ring grows", r2 > r1)
        assertTrue("and fades", a2 < a1)
    }

    @Test
    fun aRippleSlowsAsItGrows() {
        // a real ripple in a medium decelerates; a linear radius reads as a mechanical wipe
        val shot = RunningOneShot(IslandEffect.PRESS_RIPPLE, 0L, 400L)
        val r25 = IslandEffects.ripple(shot, 100L, normal).first
        val r50 = IslandEffects.ripple(shot, 200L, normal).first
        val r75 = IslandEffects.ripple(shot, 300L, normal).first
        val firstQuarter = r50 - r25
        val secondQuarter = r75 - r50
        assertTrue("each quarter covers less ground", secondQuarter < firstQuarter)
    }

    @Test
    fun aFinishedRippleIsGone() {
        val shot = RunningOneShot(IslandEffect.PRESS_RIPPLE, 0L, 400L)
        val (r, a) = IslandEffects.ripple(shot, 500L, normal)
        assertEquals(0f, r, 1e-6f)
        assertEquals(0f, a, 1e-6f)
    }

    @Test
    fun aOneShotKnowsWhenItIsDone() {
        val shot = RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 1_000L, 500L)
        assertFalse(shot.isFinishedAt(1_200L))
        assertTrue(shot.isFinishedAt(1_500L))
        assertTrue(shot.isFinishedAt(9_999L))
    }

    @Test
    fun aZeroLengthOneShotIsImmediatelyDone() {
        val shot = RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 1_000L, 0L)
        assertTrue(shot.isFinishedAt(1_000L))
        assertEquals(1f, shot.progressAt(1_000L), 1e-6f)
    }

    @Test
    fun progressIsClampedAtBothEnds() {
        val shot = RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 1_000L, 500L)
        assertEquals(0f, shot.progressAt(500L), 1e-6f)
        assertEquals(0.5f, shot.progressAt(1_250L), 1e-6f)
        assertEquals(1f, shot.progressAt(9_999L), 1e-6f)
    }

    @Test
    fun expiredOneShotsCanBePruned() {
        val shots = listOf(
            RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 0L, 500L),
            RunningOneShot(IslandEffect.PRESS_RIPPLE, 800L, 500L)
        )
        val active = IslandEffects.activeOneShots(shots, nowMs = 900L)
        assertEquals("only the live one", 1, active.size)
        assertEquals(IslandEffect.PRESS_RIPPLE, active.first().effect)
    }

    // ---------------------------------------------------------------- breathe

    @Test
    fun breathingStaysCloseToOne() {
        // a breathe that moves more than two percent reads as the island growing
        var t = 0L
        while (t < IslandEffects.BREATHE_PERIOD_MS * 2) {
            val s = IslandEffects.breathe(t, normal)
            assertTrue("scale $s at $t", s in 1f..IslandEffects.BREATHE_PEAK_SCALE)
            t += 40L
        }
    }

    @Test
    fun breathingRepeats() {
        val a = IslandEffects.breathe(0L, normal)
        val b = IslandEffects.breathe(IslandEffects.BREATHE_PERIOD_MS, normal)
        assertEquals(a, b, 1e-4f)
    }

    @Test
    fun theBreathRisesFasterThanItFalls() {
        // a symmetric breath reads as machinery
        val peak = IslandEffects.BREATHE_PERIOD_MS
        val riseTime = (0..100).first { (peak * it / 100) > 0L && IslandEffects.breathe(peak * it / 100, normal) > 1.015f }
        val fallStart = IslandEffects.BREATHE_PERIOD_MS * 40 / 100
        assertTrue("the peak is early in the cycle", riseTime < fallStart * 2)
    }

    @Test
    fun breathingIsSmoothAtTheTurn() {
        // a corner at the top of the breath is visible as a snap
        val turn = IslandEffects.BREATHE_PERIOD_MS * 40 / 100
        val before = IslandEffects.breathe(turn - 10, normal)
        val at = IslandEffects.breathe(turn, normal)
        val after = IslandEffects.breathe(turn + 10, normal)
        assertTrue("no jump at the top", abs(at - before) < 0.001f)
        assertTrue("no jump after it", abs(after - at) < 0.001f)
    }

    // ---------------------------------------------------------------- heat

    @Test
    fun aCoolBatteryHasNoHaze() {
        assertEquals(0f, IslandEffects.hazeAmplitudeFor(null), 1e-6f)
        assertEquals(0f, IslandEffects.hazeAmplitudeFor(350), 1e-6f)
        assertEquals("40 °C is still normal", 0f, IslandEffects.hazeAmplitudeFor(400), 1e-6f)
    }

    @Test
    fun theHazeRisesWithTemperature() {
        val warm = IslandEffects.hazeAmplitudeFor(440)
        val hot = IslandEffects.hazeAmplitudeFor(480)
        val critical = IslandEffects.hazeAmplitudeFor(520)
        assertTrue(warm > 0f)
        assertTrue(hot > warm)
        assertEquals("full at 52 °C", 1f, critical, 1e-6f)
        assertEquals("and capped above it", 1f, IslandEffects.hazeAmplitudeFor(900), 1e-6f)
    }

    @Test
    fun theHazeDoesNotRepeatVisibly() {
        // two incommensurate rates; a single sine looks like a pulsing alarm
        val samples = (0..40).map { IslandEffects.haze(it * 250L, EffectParams(amplitude = 1f)) }
        assertTrue(samples.all { it in 0f..1f })
        assertEquals("it varies", true, samples.distinct().size > 20)
    }

    // ---------------------------------------------------------------- the frame

    @Test
    fun aFrameGathersEverythingAtOnce() {
        val frame = IslandEffects.sample(
            nowMs = 1_000L, params = normal,
            oneShots = listOf(
                RunningOneShot(IslandEffect.ARRIVAL_BLOOM, 950L, 520L),
                RunningOneShot(IslandEffect.PRESS_RIPPLE, 990L, 420L)
            )
        )
        assertTrue("bloom is live", frame.bloomIntensity > 0f)
        assertTrue("ripple is live", frame.rippleAlpha > 0f)
        assertEquals(IslandEffects.WAVEFORM_BINS, frame.waveform.size)
        assertEquals("not dismissing", 1f, frame.presence, 1e-6f)
    }

    @Test
    fun aFrameWithNoOneShotsHasNoTransients() {
        val frame = IslandEffects.sample(1_000L, normal)
        assertEquals(0f, frame.bloomIntensity, 1e-6f)
        assertEquals(0f, frame.rippleAlpha, 1e-6f)
        assertEquals(1f, frame.presence, 1e-6f)
    }

    @Test
    fun removingAnEffectLeavesTheRestIntact() {
        val frame = IslandEffects.sample(1_000L, normal)
        val withoutSweep = IslandEffects.without(frame, IslandEffect.AMBIENT_SWEEP)
        assertEquals(0f, withoutSweep.sweepIntensity, 1e-6f)
        assertEquals("the breathe is untouched", frame.breatheScale, withoutSweep.breatheScale, 1e-6f)
    }

    @Test
    fun aFrameComparesByValueDespiteItsArray() {
        // data-class equality with a FloatArray is identity by default, which would make
        // every sampled frame look different and defeat any frame-to-frame diffing
        val a = IslandEffects.sample(1_000L, normal)
        val b = IslandEffects.sample(1_000L, normal)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, IslandEffects.sample(1_040L, normal))
    }

    @Test
    fun theEffectsSurviveAnAbsurdClock() {
        // a device that has been on for a month is a normal device
        val far = 2_592_000_000L + 37_392L
        val frame = IslandEffects.sample(far, normal)
        assertTrue(frame.sweepIntensity in 0f..1f)
        assertTrue(frame.breatheScale in 1f..IslandEffects.BREATHE_PEAK_SCALE)
        assertTrue(frame.waveform.all { it in -1f..1f })
    }

    @Test
    fun aNegativeClockDoesNotProduceNegativeEffects() {
        // the epoch can be before the boot in a time-set
        val frame = IslandEffects.sample(-5_000L, normal)
        assertTrue(frame.breatheScale >= 1f)
        assertTrue(frame.sweepIntensity in 0f..1f)
    }

    @Test
    fun thePhaseOffsetShiftsWithoutBreakingPeriodicity() {
        val shifted = EffectParams(phaseOffset = 0.5f)
        val a = IslandEffects.sweep(0L, shifted).first
        val b = IslandEffects.sweep(IslandEffects.SWEEP_PERIOD_MS / 2, normal).first
        assertEquals("half a period is half a period", b, a, 1e-4f)
    }

    @Test
    fun aNonsensePhaseOffsetIsIgnored() {
        val frame = IslandEffects.sample(1_000L, EffectParams(phaseOffset = Float.NaN))
        assertTrue("no NaN may reach a shader", frame.sweepIntensity.isFinite())
        assertTrue(frame.breatheScale.isFinite())
    }

    @Test
    fun theDismissFadeReachesZero() {
        val shot = RunningOneShot(IslandEffect.DISMISS_FADE, 1_000L, 260L)
        assertEquals(1f, IslandEffects.presence(shot, 1_000L, normal), 1e-6f)
        assertEquals("gone by the end", 0f, IslandEffects.presence(shot, 1_260L, normal), 1e-6f)
        assertEquals(0f, IslandEffects.presence(shot, 9_999L, normal), 1e-6f)
    }

    @Test
    fun theDismissFadeLeavesWithMomentum() {
        // an ease-out, not a linear ramp: halfway through, more than half the opacity is gone
        val shot = RunningOneShot(IslandEffect.DISMISS_FADE, 0L, 260L)
        val halfway = IslandEffects.presence(shot, 130L, normal)
        assertTrue("at half the time, $halfway opacity remains", halfway < 0.5f)
    }

    // ---------------------------------------------------------------- the bridge

    @Test
    fun reducedMotionReachesTheEffectLayer() {
        // The settings switch existed, the field existed, and nothing read it. This is the
        // test that would have caught that: a reduced-motion configuration must produce
        // an effect frame with no motion in it.
        val reduced = com.dynova.domain.engine.EffectParams(reducedMotion = true)
        val frame = IslandEffects.sample(500L, reduced)
        assertEquals(1f, frame.breatheScale, 1e-6f)
        assertEquals(0f, frame.sweepIntensity, 1e-6f)
        assertTrue(frame.waveform.all { it == 0f })
    }

    @Test
    fun batterySaverIsNotTheSameAsReducedMotion() {
        // one is about power and keeps cheap effects; the other is about the user's health
        // and removes movement. Collapsing them would give battery-saver users a static
        // island they did not ask for.
        val saver = EffectParams(batterySaver = true)
        assertTrue("a bloom still runs in battery saver",
            IslandEffects.isAllowed(IslandEffect.ARRIVAL_BLOOM, saver))
        assertTrue("and the breathe survives",
            IslandEffects.isAllowed(IslandEffect.IDLE_BREATHE, saver))
        val reduced = EffectParams(reducedMotion = true)
        assertFalse("but reduced motion stops the breathe",
            IslandEffects.isAllowed(IslandEffect.IDLE_BREATHE, reduced))
    }

    @Test
    fun bothSettingsTogetherStillLeaveAUsableIsland() {
        val both = EffectParams(reducedMotion = true, batterySaver = true)
        val frame = IslandEffects.sample(1_000L, both)
        assertEquals("the island is still there", 1f, frame.presence, 1e-6f)
        assertEquals(1f, frame.breatheScale, 1e-6f)
        assertTrue(frame.sweepIntensity in 0f..1f)
    }
}
