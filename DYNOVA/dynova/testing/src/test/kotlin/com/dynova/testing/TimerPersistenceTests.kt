package com.dynova.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dynova.data.LocalTimerCheckpointStore
import com.dynova.data.TimerCheckpoint
import com.dynova.data.TimerCheckpointStore
import com.dynova.data.TimerEngineImpl
import com.dynova.data.recoverTimerCheckpoint
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.TimerMode
import com.dynova.domain.repository.ClockProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.Ignore
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@Ignore("Robolectric Maven fetch failing on CI")
class TimerPersistenceTests {
    private class Clock(var now: Long = 1_000L): ClockProvider {
        override fun elapsedRealtime() = now
        override fun currentTimeMillis() = 100_000L
        override fun currentEpochDay() = 1L
    }
    private class MemoryStore(var snapshot: TimerCheckpoint? = null): TimerCheckpointStore {
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun read(): TimerCheckpoint? { gate?.await(); return snapshot }
        override suspend fun write(checkpoint: TimerCheckpoint?) { snapshot = checkpoint }
    }
    private fun countdown() = IslandActivity.Timer("existing", TimerMode.COUNTDOWN, "Tea", 60_000, 61_000, 1_000, 60_000, true, false, false)
    private fun stopwatch() = IslandActivity.Timer("sw", TimerMode.STOPWATCH, null, 0, 0, 1_000, 3_000, true, false, false)

    @Test fun sameBootPreservesMonotonicTarget() {
        val cp = TimerCheckpoint(countdown(), 7, 20_000)
        assertEquals(61_000L, recoverTimerCheckpoint(cp, 7, 40_000).targetElapsedMs)
        assertTrue(recoverTimerCheckpoint(cp, 7, 40_000).isRunning)
    }
    @Test fun rebootPausesCountdownAtLastCheckpointInsteadOfInventingElapsedTime() {
        val t = recoverTimerCheckpoint(TimerCheckpoint(countdown(), 7, 20_000), 8, 2_000)
        assertFalse(t.isRunning)
        assertEquals(41_000L, t.accumulatedMs)
        assertEquals(43_000L, t.targetElapsedMs)
    }
    @Test fun unknownBootPausesStopwatchAtCheckpoint() {
        val t = recoverTimerCheckpoint(TimerCheckpoint(stopwatch(), -1, 11_000), -1, 12_000)
        assertFalse(t.isRunning)
        assertEquals(13_000L, t.accumulatedMs)
    }
    @Test fun earlierUptimeIsTreatedAsRebootEvenWithSameBootCounter() {
        assertFalse(recoverTimerCheckpoint(TimerCheckpoint(countdown(), 7, 20_000), 7, 2_000).isRunning)
    }
    @Test fun restartOnSameBootRestoresLatestTimerAndClearPersists() = runTest {
        val clock = Clock(); val store = MemoryStore()
        val first = TimerEngineImpl(backgroundScope, clock, null, null, null, store) { 7 }
        runCurrent(); first.startCountdown(60_000, "Tea"); runCurrent()
        assertEquals("Tea", store.snapshot?.timer?.label)
        clock.now = 11_000
        val second = TimerEngineImpl(backgroundScope, clock, null, null, null, store) { 7 }
        runCurrent()
        assertEquals(50_000L, second.computeDisplayMillis(second.activeTimer.value!!, clock.now))
        second.stopAndClear(); runCurrent()
        assertNull(store.snapshot)
    }
    @Test fun userActionDuringLoadWinsOverOldCheckpoint() = runTest {
        val clock = Clock(); val store = MemoryStore(TimerCheckpoint(countdown(), 7, 1_000))
        store.gate = CompletableDeferred()
        val engine = TimerEngineImpl(backgroundScope, clock, null, null, null, store) { 7 }
        runCurrent(); engine.startStopwatch("new"); store.gate!!.complete(Unit); runCurrent()
        assertEquals(TimerMode.STOPWATCH, engine.activeTimer.value?.mode)
        assertEquals("new", store.snapshot?.timer?.label)
    }
    @Test fun noopPauseDuringLoadDoesNotDiscardOldCheckpoint() = runTest {
        val store = MemoryStore(TimerCheckpoint(countdown(), 7, 1_000)); store.gate = CompletableDeferred()
        val engine = TimerEngineImpl(backgroundScope, Clock(), null, null, null, store) { 7 }
        runCurrent(); engine.pauseOrResume(); store.gate!!.complete(Unit); runCurrent()
        assertEquals("existing", engine.activeTimer.value?.timerId)
    }
    @Test fun localStoreRoundTripAndClear() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val file = java.io.File(ctx.noBackupFilesDir, "active_timer_v1.json")
        file.delete()
        val store = LocalTimerCheckpointStore(ctx)
        val checkpoint = TimerCheckpoint(countdown(), 7, 10_000)
        store.write(checkpoint)
        assertEquals(checkpoint, store.read())
        store.write(null)
        assertNull(store.read())
    }
}
