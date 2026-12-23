package com.hadaf.core.chronometry

import com.hadaf.domain.psychometrics.model.RenderingTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChronometrySuiteTest {

    @Test
    fun verifyVsyncAnchoredImmutableLedgerAndReactionTimePrecision() {
        val testClock = DeterministicTestClock(initialNanos = 5_000_000_000L)
        val fakeVsync = FrameSyncDispatcher { callback ->
            // Simulate 8.33ms display pipeline latch after dispatch
            val latched = testClock.advanceNanos(8_333_333L)
            callback(latched)
        }
        val ledger = ImmutableTrialLedgerBuffer(clock = testClock, frameSyncDispatcher = fakeVsync)

        ledger.armTrialOnNextVsync()
        // Advance exact 342.5 milliseconds after VSYNC latch
        testClock.advanceNanos(342_500_000L)
        val obs = ledger.recordResponse(
            trialIndex = 0,
            isSignalTrial = true,
            userRespondedSignal = true,
            isCorrect = true,
            conditionTag = "SWITCH"
        )
        assertEquals(342_500_000L, obs.reactionTimeNanos)
        assertEquals(342.5, obs.reactionTimeMs ?: 0.0, 1e-4)

        // Verify timeout records null responseTimestampNanos without fabricating latency
        ledger.armTrialOnNextVsync()
        val timeoutObs = ledger.recordTimeout(trialIndex = 1, isSignalTrial = true)
        assertNull(timeoutObs.responseTimestampNanos)
        assertEquals(2, ledger.snapshot().size)
    }

    @Test
    fun verifyFramePacingTierAutoCalibration() {
        val ultraMonitor = FramePacingTelemetryMonitor()
        var t = 1_000_000_000L
        repeat(60) {
            t += 8_333_333L // Smooth 120Hz VSYNC
            ultraMonitor.onVsyncFrame(t)
        }
        val ultraReport = ultraMonitor.evaluate()
        assertEquals(120, ultraReport.estimatedRefreshHz)
        assertEquals(RenderingTier.ULTRA, ultraReport.recommendedTier)

        val jankMonitor = FramePacingTelemetryMonitor()
        repeat(40) { idx ->
            t += if (idx % 3 == 0) 42_000_000L else 16_666_667L
            jankMonitor.onVsyncFrame(t)
        }
        val jankReport = jankMonitor.evaluate()
        assertTrue(jankReport.jankFrameCount > 5)
        assertEquals(RenderingTier.CHRONOMETRIC_PURE, jankReport.recommendedTier)
    }
}
