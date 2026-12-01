package ir.hadaf.exercise.runtime

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.core.time.MonotonicClock
import ir.hadaf.core.time.Timeline
import ir.hadaf.domain.model.SessionCompletion

/** The phase of a session. The engine moves forward only; a phase cannot be re-entered. */
enum class SessionPhase {
    NOT_STARTED,
    RUNNING,
    PAUSED,
    FINISHED,
}

/** Thrown when a caller breaks the session contract, for example by answering a paused session. */
class SessionContractViolation(message: String) : IllegalStateException(message)

/**
 * Drives one exercise session.
 *
 * Responsibilities, in order of importance:
 *
 *  1. Own time. The runtime never reads a clock, so a visual effect cannot influence a measurement.
 *  2. Enforce the trial contract: one stimulus per trial, one response per stimulus, no response
 *     after the deadline, no scoring of a trial that was interrupted.
 *  3. Record every trial, including the excluded ones.
 *  4. Produce a [SessionRun] that the repository can persist in a single transaction.
 *
 * The engine is deliberately not thread-safe. One session is driven from one coroutine on the
 * main thread, and the repository call happens after [finish] has frozen the record list.
 */
class SessionEngine<S : Any, R : Any>(
    private val runtime: ExerciseRuntime<S, R>,
    private val clock: MonotonicClock,
    seed: Long,
    difficulty: Int,
) {
    init {
        require(difficulty in runtime.difficultyRange) {
            "difficulty $difficulty outside ${runtime.difficultyRange} for ${runtime.exerciseId}"
        }
    }

    val exerciseId: String get() = runtime.exerciseId
    val trialCount: Int = runtime.trialCount(difficulty)
    /** The seed is stored with the session so the stimulus order can be reproduced exactly. */
    val seed: Long = seed

    /** The difficulty is fixed for the whole session, so every trial is comparable. */
    val difficulty: Int = difficulty

    private val timeline = Timeline(clock)
    private val random = DeterministicRandom(seed)
    private val records = mutableListOf<TrialEventRecord>()
    private val stimuli = mutableMapOf<Int, S>()

    private var currentIndex: Int = 0
    private var presentationMicros: Long = -1L
    private var backgroundedDuringTrial: Boolean = false
    private var geometryChangedDuringTrial: Boolean = false
    private var answeredCurrentTrial: Boolean = false
    private var completion: SessionCompletion = SessionCompletion.COMPLETED

    var phase: SessionPhase = SessionPhase.NOT_STARTED
        private set

    /** The stimulus of the current trial, or null when no trial is being presented. */
    var currentStimulus: S? = null
        private set

    val currentTrialIndex: Int get() = currentIndex
    val responseDeadlineMillis: Int get() = runtime.responseDeadlineMillis(difficulty)
    val supportsSignalDetection: Boolean get() = runtime.supportsSignalDetection

    /** Starts the session and presents the first trial. */
    fun start(): S {
        if (phase != SessionPhase.NOT_STARTED) {
            throw SessionContractViolation("start() called in phase $phase")
        }
        require(trialCount > 0) { "an exercise must plan at least one trial" }
        timeline.reset()
        phase = SessionPhase.RUNNING
        return presentCurrentTrial()
    }

    /** Returns the stimulus that the user interface must draw now. */
    private fun presentCurrentTrial(): S {
        val stimulus = stimuli.getOrPut(currentIndex) {
            runtime.generate(currentIndex, difficulty, random)
        }
        currentStimulus = stimulus
        presentationMicros = timeline.markMicros()
        backgroundedDuringTrial = false
        geometryChangedDuringTrial = false
        answeredCurrentTrial = false
        return stimulus
    }

    /**
     * Records a response for the current trial and presents the next one.
     *
     * @return the next stimulus, or null when the session has ended
     */
    fun submit(response: R?): S? {
        if (phase != SessionPhase.RUNNING) {
            throw SessionContractViolation("submit() called in phase $phase")
        }
        if (answeredCurrentTrial) {
            // A second response for the same stimulus is a duplicate. It is not recorded, because a
            // duplicate would double-count one decision.
            return currentStimulus
        }
        val stimulus = currentStimulus
            ?: throw SessionContractViolation("submit() called without a presented stimulus")
        val responseMicros = timeline.markMicros()
        answeredCurrentTrial = true

        val score = if (response == null) {
            TrialScore(outcome = TrialOutcome.NO_RESPONSE, condition = "default")
        } else {
            runtime.score(stimulus, response, responseMicros - presentationMicros)
        }

        records += TrialEventRecord.create(
            trialIndex = currentIndex,
            condition = score.condition,
            difficulty = difficulty,
            stimulusMicros = presentationMicros,
            responseMicros = responseMicros,
            outcome = score.outcome,
            targetPresent = score.targetPresent,
            selected = score.selected,
            setSize = score.setSize,
            errorType = score.errorType,
            payload = score.payload ?: runtime.describe(stimulus),
            backgrounded = backgroundedDuringTrial,
            geometryChanged = geometryChangedDuringTrial,
        )

        if (runtime.shouldStopEarly(records)) {
            finishInternal(completion)
            return null
        }
        return advance()
    }

    /**
     * Applies the response deadline. The caller calls this from a coroutine when the deadline
     * expires. If the user has already answered, the call does nothing.
     */
    fun onResponseDeadline(): S? {
        if (phase != SessionPhase.RUNNING || answeredCurrentTrial) return currentStimulus
        return submit(null)
    }

    /** Records that the application left the foreground during the current trial. */
    fun onBackgrounded() {
        if (phase == SessionPhase.RUNNING) {
            backgroundedDuringTrial = true
            completion = SessionCompletion.INTERRUPTED
        } else if (phase == SessionPhase.PAUSED) {
            completion = SessionCompletion.INTERRUPTED
        }
    }

    /** Records that the display geometry changed, for example on rotation during a trial. */
    fun onGeometryChanged() {
        if (phase == SessionPhase.RUNNING) geometryChangedDuringTrial = true
    }

    /** Pauses the session. The timeline keeps running: HADAF subtracts the pause afterwards. */
    fun pause() {
        if (phase != SessionPhase.RUNNING) return
        phase = SessionPhase.PAUSED
        pauseStartedMicros = timeline.markMicros()
    }

    private var pauseStartedMicros: Long = 0L
    private var accumulatedPauseMicros: Long = 0L

    fun resume(): S? {
        if (phase != SessionPhase.PAUSED) return currentStimulus
        accumulatedPauseMicros += (timeline.markMicros() - pauseStartedMicros).coerceAtLeast(0L)
        phase = SessionPhase.RUNNING
        // The paused time must not enter the response latency of the trial in progress.
        presentationMicros += accumulatedPauseMicros
        return currentStimulus
    }

    private fun advance(): S? {
        currentIndex += 1
        if (currentIndex >= trialCount) {
            // A session that survived a background event stays INTERRUPTED even when every trial
            // produced a valid response. The user must be able to see that the session was disturbed.
            val reason = if (completion == SessionCompletion.INTERRUPTED) {
                SessionCompletion.INTERRUPTED
            } else {
                SessionCompletion.COMPLETED
            }
            finishInternal(reason)
            return null
        }
        return presentCurrentTrial()
    }

    /** Ends the session early. Valid trials that are already recorded are kept. */
    fun stop(): SessionRun {
        if (phase == SessionPhase.FINISHED) return snapshot()
        if (completion == SessionCompletion.COMPLETED) completion = SessionCompletion.ABANDONED
        return finishInternal(completion)
    }

    private fun finishInternal(reason: SessionCompletion): SessionRun {
        completion = reason
        phase = SessionPhase.FINISHED
        currentStimulus = null
        return snapshot()
    }

    private fun snapshot(): SessionRun = SessionRun(
        exerciseId = runtime.exerciseId,
        laboratory = runtime.laboratory,
        difficulty = difficulty,
        seed = seed,
        plannedTrials = trialCount,
        completion = completion,
        events = records.toList(),
        durationMicros = timeline.markMicros(),
        exercisedPauseMicros = accumulatedPauseMicros,
        supportsSignalDetection = runtime.supportsSignalDetection,
    )
}

/**
 * The frozen outcome of one session. Immutable, so the database layer cannot be surprised by a
 * late write from the runtime.
 */
data class SessionRun(
    val exerciseId: String,
    val laboratory: ir.hadaf.domain.model.Laboratory,
    val difficulty: Int,
    val seed: Long,
    val plannedTrials: Int,
    val completion: SessionCompletion,
    val events: List<TrialEventRecord>,
    val durationMicros: Long,
    val exercisedPauseMicros: Long,
    val supportsSignalDetection: Boolean,
) {
    val validEvents: List<TrialEventRecord> get() = events.filter { it.valid }
    val excludedEvents: List<TrialEventRecord> get() = events.filterNot { it.valid }

    /** The active duration, with paused time removed. Never negative. */
    val activeDurationMillis: Long
        get() = ((durationMicros - exercisedPauseMicros) / 1000L).coerceAtLeast(0L)

    /** True when more than twenty percent of the trials were excluded. */
    val exclusionRateHigh: Boolean
        get() = events.size >= 5 && excludedEvents.size.toDouble() / events.size > 0.20
}
