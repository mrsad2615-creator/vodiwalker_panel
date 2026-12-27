package com.hadaf.core.chronometry

import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import com.hadaf.domain.psychometrics.model.RawTrialObservation
import com.hadaf.domain.psychometrics.model.RenderingTier
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Hardware monotonic nanosecond clock contract.
 * Explicitly bans System.currentTimeMillis() wall-clock drift from psychometric timing.
 */
fun interface MonotonicNanosecondClock {
    fun nowNanos(): Long
}

/**
 * Production Android clock backed strictly by SystemClock.elapsedRealtimeNanos(),
 * including deep-sleep monotonic continuity.
 */
object AndroidMonotonicClock : MonotonicNanosecondClock {
    override fun nowNanos(): Long = SystemClock.elapsedRealtimeNanos()
}

/**
 * Deterministic JVM test clock for sub-nanosecond chronometric unit verification.
 */
class DeterministicTestClock(initialNanos: Long = 10_000_000_000L) : MonotonicNanosecondClock {
    private val current = AtomicLong(initialNanos)
    override fun nowNanos(): Long = current.get()
    fun advanceMillis(ms: Long): Long = current.addAndGet(ms * 1_000_000L)
    fun advanceNanos(ns: Long): Long = current.addAndGet(ns)
}

/**
 * VSYNC-synchronized stimulus onset anchor using Android hardware Choreographer.FrameCallback.
 *
 * Records the exact display VSYNC timestamp (`frameTimeNanos`) when the stimulus frame is latched
 * rather than when state was mutated on a coroutine dispatcher, eliminating UI pipeline offset bias.
 */
fun interface FrameSyncDispatcher {
    fun postOnNextVsync(onFrameLatched: (vsyncTimestampNanos: Long) -> Unit)
}

object ChoreographerFrameSyncDispatcher : FrameSyncDispatcher {
    override fun postOnNextVsync(onFrameLatched: (vsyncTimestampNanos: Long) -> Unit) {
        if (Looper.myLooper() != null) {
            Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                // Choreographer supplies frameTimeNanos in the System.nanoTime()/elapsedRealtime monotonic domain;
                // fall back to AndroidMonotonicClock if 0L in headless environments.
                val anchor = if (frameTimeNanos > 0L) frameTimeNanos else AndroidMonotonicClock.nowNanos()
                onFrameLatched(anchor)
            }
        } else {
            onFrameLatched(AndroidMonotonicClock.nowNanos())
        }
    }
}

/**
 * Append-only, thread-safe, immutable raw trial ledger collector for active laboratory arenas.
 * Once a trial response is committed, its raw timestamps are sealed and can never be mutated.
 */
class ImmutableTrialLedgerBuffer(
    private val clock: MonotonicNanosecondClock = AndroidMonotonicClock,
    private val frameSyncDispatcher: FrameSyncDispatcher = ChoreographerFrameSyncDispatcher
) {
    private val sealedObservations = CopyOnWriteArrayList<RawTrialObservation>()
    private val activeStimulusOnsetNanos = AtomicLong(0L)
    private val trialArmed = AtomicBoolean(false)

    /**
     * Arms a stimulus presentation and anchors `activeStimulusOnsetNanos` to the exact VSYNC frame latch.
     */
    fun armTrialOnNextVsync(onLatched: ((Long) -> Unit)? = null) {
        frameSyncDispatcher.postOnNextVsync { vsyncNanos ->
            activeStimulusOnsetNanos.set(vsyncNanos)
            trialArmed.set(true)
            onLatched?.invoke(vsyncNanos)
        }
    }

    /**
     * Direct synchronous arming when driven inside Compose `withFrameNanos` VSYNC loop.
     */
    fun armAtExactVsyncNanos(vsyncNanos: Long) {
        activeStimulusOnsetNanos.set(vsyncNanos)
        trialArmed.set(true)
    }

    /**
     * Captures user touch/key response immediately at hardware input dispatch time,
     * seals an immutable RawTrialObservation, and appends it to the ledger.
     */
    fun recordResponse(
        trialIndex: Int,
        isSignalTrial: Boolean,
        userRespondedSignal: Boolean,
        isCorrect: Boolean,
        conditionTag: String = "STANDARD",
        eccentricityDegrees: Double = 0.0,
        setSize: Int = 4,
        explicitResponseNanos: Long? = clock.nowNanos()
    ): RawTrialObservation {
        val onset = activeStimulusOnsetNanos.get().let {
            if (it > 0L) it else clock.nowNanos()
        }
        trialArmed.set(false)
        val observation = RawTrialObservation(
            trialIndex = trialIndex,
            stimulusOnsetNanos = onset,
            responseTimestampNanos = explicitResponseNanos,
            isSignalTrial = isSignalTrial,
            userRespondedSignal = userRespondedSignal,
            isCorrect = isCorrect,
            conditionTag = conditionTag,
            eccentricityDegrees = eccentricityDegrees,
            setSize = setSize
        )
        sealedObservations.add(observation)
        return observation
    }

    /**
     * Records a timeout (omission) trial without fabricating a response timestamp.
     */
    fun recordTimeout(
        trialIndex: Int,
        isSignalTrial: Boolean,
        conditionTag: String = "STANDARD",
        eccentricityDegrees: Double = 0.0,
        setSize: Int = 4
    ): RawTrialObservation {
        return recordResponse(
            trialIndex = trialIndex,
            isSignalTrial = isSignalTrial,
            userRespondedSignal = false,
            isCorrect = !isSignalTrial,
            conditionTag = conditionTag,
            eccentricityDegrees = eccentricityDegrees,
            setSize = setSize,
            explicitResponseNanos = null
        )
    }

    fun snapshot(): List<RawTrialObservation> = sealedObservations.toList()

    fun size(): Int = sealedObservations.size
}

/**
 * Real-time VSYNC frame-pacing and jank telemetry analyzer recommending optimal RenderingTier
 * so 3D shaders never contaminate chronometric fidelity on thermally constrained hardware.
 */
data class FramePacingReport(
    val sampledFrames: Int,
    val meanFrameIntervalMs: Double,
    val jitterSdMs: Double,
    val jankFrameCount: Int,
    val jankRatio: Double,
    val estimatedRefreshHz: Int,
    val recommendedTier: RenderingTier
)

class FramePacingTelemetryMonitor(
    private val maxWindowSamples: Int = 180
) {
    private val intervalsMs = ArrayDeque<Double>(maxWindowSamples)
    private var lastFrameNanos: Long = 0L

    @Synchronized
    fun onVsyncFrame(frameTimeNanos: Long) {
        if (lastFrameNanos > 0L && frameTimeNanos > lastFrameNanos) {
            val deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000.0
            if (deltaMs in 2.0..250.0) {
                if (intervalsMs.size >= maxWindowSamples) {
                    intervalsMs.removeFirst()
                }
                intervalsMs.addLast(deltaMs)
            }
        }
        lastFrameNanos = frameTimeNanos
    }

    @Synchronized
    fun evaluate(): FramePacingReport {
        if (intervalsMs.isEmpty()) {
            return FramePacingReport(
                sampledFrames = 0,
                meanFrameIntervalMs = 16.67,
                jitterSdMs = 0.0,
                jankFrameCount = 0,
                jankRatio = 0.0,
                estimatedRefreshHz = 60,
                recommendedTier = RenderingTier.ULTRA
            )
        }
        val samples = intervalsMs.toList()
        val mean = samples.average()
        val sd = if (samples.size > 1) {
            sqrt(samples.sumOf { (it - mean) * (it - mean) } / (samples.size - 1).toDouble())
        } else {
            0.0
        }
        // Jank threshold: > 24.0 ms (~1.5 frames at 60Hz)
        val jankCount = samples.count { it > 24.0 }
        val jankRatio = jankCount.toDouble() / samples.size.toDouble()
        val estHz = when {
            abs(mean - 8.33) < 2.2 -> 120
            abs(mean - 11.11) < 2.0 -> 90
            else -> 60
        }
        val tier = when {
            jankRatio <= 0.02 && sd <= 2.5 -> RenderingTier.ULTRA
            jankRatio <= 0.08 && sd <= 5.5 -> RenderingTier.BALANCED
            else -> RenderingTier.CHRONOMETRIC_PURE
        }
        return FramePacingReport(
            sampledFrames = samples.size,
            meanFrameIntervalMs = mean,
            jitterSdMs = sd,
            jankFrameCount = jankCount,
            jankRatio = jankRatio,
            estimatedRefreshHz = estHz,
            recommendedTier = tier
        )
    }
}
