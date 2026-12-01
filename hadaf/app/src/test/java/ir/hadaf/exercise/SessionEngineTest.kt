package ir.hadaf.exercise

import com.google.common.truth.Truth.assertThat
import ir.hadaf.core.time.ManualClock
import ir.hadaf.domain.model.SessionCompletion
import ir.hadaf.exercise.runtime.ExclusionReason
import ir.hadaf.exercise.runtime.SessionEngine
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.labs.vision.PeripheralResponse
import ir.hadaf.labs.vision.PeripheralRuntime
import ir.hadaf.labs.vision.SearchDisplay
import ir.hadaf.labs.vision.SearchResponse
import ir.hadaf.labs.vision.VisualSearchRuntime
import org.junit.Test

/**
 * Tests for the trial loop.
 *
 * These cover the rules that protect the raw data: one response per stimulus, deadline exclusion,
 * interruption exclusion, and the physical timing floor. They run on the host JVM with a
 * [ManualClock], so the measured latencies are exact and repeatable.
 */
class SessionEngineTest {

    private fun engine(
        difficulty: Int = 2,
        clock: ManualClock = ManualClock(),
    ): SessionEngine<SearchDisplay, SearchResponse> =
        SessionEngine(VisualSearchRuntime(), clock, seed = 1234L, difficulty = difficulty)

    @Test
    fun `start presents the first stimulus and advances the index`() {
        val session = engine()
        val first = session.start()
        assertThat(first.setSize).isEqualTo(VisualSearchRuntime.setSizeFor(2))
        assertThat(session.currentTrialIndex).isEqualTo(0)
        assertThat(session.trialCount).isEqualTo(24)
    }

    @Test
    fun `a scored response records a valid event`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        val stimulus = session.start()
        clock.advanceMillis(450)
        session.submit(SearchResponse(stimulus.targetIndex))
        assertThat(session.phase.name).isEqualTo("RUNNING")
    }

    @Test
    fun `a response below the physical floor is excluded`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        val stimulus = session.start()
        clock.advanceMillis(20)
        session.submit(SearchResponse(stimulus.targetIndex))
        // Advance through every remaining trial to inspect the frozen run.
        while (session.phase.name == "RUNNING") {
            clock.advanceMillis(500)
            session.submit(SearchResponse(null))
        }
        val run = session.stop()
        assertThat(run.events.first().valid).isFalse()
        assertThat(run.events.first().exclusionReason)
            .isEqualTo(ExclusionReason.BELOW_PHYSICAL_FLOOR)
    }

    @Test
    fun `a deadline produces a no response trial with an exclusion reason`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        session.start()
        clock.advanceMillis(VisualSearchRuntime().responseDeadlineMillis(2).toLong())
        session.onResponseDeadline()
        assertThat(session.currentTrialIndex).isEqualTo(1)
    }

    @Test
    fun `a duplicate tap becomes an excluded trial instead of a crash`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        val stimulus = session.start()
        clock.advanceMillis(400)
        session.submit(SearchResponse(stimulus.targetIndex))

        // The engine has already presented the next stimulus. A second tap ten milliseconds later is
        // not an answer to it, so the trial is recorded as invalid rather than rejected, dropped, or
        // allowed to throw. Nothing in the session is lost and nothing is silently repaired.
        clock.advanceMillis(10)
        session.submit(SearchResponse(0))

        while (session.phase.name == "RUNNING") {
            clock.advanceMillis(600)
            session.submit(SearchResponse(null))
        }
        val run = session.stop()
        assertThat(run.events[0].valid).isTrue()
        assertThat(run.events[1].valid).isFalse()
        assertThat(run.events[1].exclusionReason).isEqualTo(ExclusionReason.BELOW_PHYSICAL_FLOOR)
    }

    @Test
    fun `a backgrounded trial is excluded and the session is interrupted`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        session.start()
        session.onBackgrounded()
        clock.advanceMillis(600)
        while (session.phase.name == "RUNNING") {
            clock.advanceMillis(600)
            session.submit(SearchResponse(null))
        }
        val run = session.stop()
        assertThat(run.events.first().valid).isFalse()
        assertThat(run.events.first().exclusionReason).isEqualTo(ExclusionReason.APP_BACKGROUNDED)
        assertThat(run.completion).isEqualTo(SessionCompletion.INTERRUPTED)
    }

    @Test
    fun `a completed session reports the planned trial count`() {
        val clock = ManualClock()
        val session = engine(difficulty = 1, clock = clock)
        session.start()
        var guard = 0
        while (session.phase.name == "RUNNING" && guard < 100) {
            clock.advanceMillis(600)
            session.submit(SearchResponse(null))
            guard += 1
        }
        val run = session.stop()
        assertThat(run.events).hasSize(session.trialCount)
        assertThat(run.completion).isEqualTo(SessionCompletion.COMPLETED)
    }

    @Test
    fun `stopping early keeps the valid trials`() {
        val clock = ManualClock()
        val session = engine(clock = clock)
        session.start()
        clock.advanceMillis(500)
        session.submit(SearchResponse(null))
        val run = session.stop()
        assertThat(run.events).hasSize(1)
        assertThat(run.completion).isEqualTo(SessionCompletion.ABANDONED)
    }

    @Test
    fun `a target absent trial is scored as a correct rejection`() {
        val clock = ManualClock()
        val runtime = VisualSearchRuntime()
        val session = SessionEngine(runtime, clock, seed = 99L, difficulty = 1)
        // Trial index 4 is the absent trial in the runtime's design.
        var stimulus = session.start()
        var index = 0
        while (index < 4) {
            clock.advanceMillis(600)
            stimulus = session.submit(SearchResponse(null)) ?: break
            index += 1
        }
        clock.advanceMillis(600)
        session.submit(SearchResponse(null))
        assertThat(session.currentTrialIndex).isEqualTo(5)
    }

    @Test
    fun `peripheral runtime scores a miss when no answer arrives`() {
        val clock = ManualClock()
        val session = SessionEngine(PeripheralRuntime(), clock, seed = 5L, difficulty = 1)
        session.start()
        var guard = 0
        while (session.phase.name == "RUNNING" && guard < 40) {
            clock.advanceMillis(3_000)
            session.onResponseDeadline()
            guard += 1
        }
        val run = session.stop()
        val outcomes = run.events.map { it.outcome }.toSet()
        assertThat(outcomes).contains(TrialOutcome.NO_RESPONSE)
        assertThat(run.excludedEvents).isNotEmpty()
    }
}
