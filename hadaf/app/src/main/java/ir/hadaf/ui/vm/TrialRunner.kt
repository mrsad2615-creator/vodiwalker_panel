package ir.hadaf.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.model.SessionKind
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.SessionEngine
import ir.hadaf.exercise.runtime.SessionPhase
import ir.hadaf.exercise.runtime.SessionRun
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The phase that the exercise screen renders. */
enum class RunnerPhase {
    /** The session is being prepared. The screen shows the instructions skeleton. */
    PREPARING,

    /** The instructions are on screen and the user has not started. */
    READY,

    /** A stimulus is on screen. */
    STIMULUS,

    /** The session is paused. The screen is dimmed and the timer is stopped. */
    PAUSED,

    /** The last trial is scored and the session is being saved. */
    SAVING,

    /** The session is saved and the results screen can open. */
    FINISHED,

    /** The session could not be saved. The raw event list is still in memory. */
    FAILED,
}

/**
 * The complete UI state of a trial-based session.
 *
 * [stimulus] is intentionally `Any?`: the runner is shared by every trial-based exercise, and each
 * screen casts it to the type that its own runtime produces. The cast is checked in [submit], so a
 * screen that submits the wrong response type fails loudly in debug instead of corrupting a session.
 */
data class RunnerState(
    val exerciseId: String = "",
    val phase: RunnerPhase = RunnerPhase.PREPARING,
    val stimulus: Any? = null,
    val trialIndex: Int = 0,
    val trialCount: Int = 0,
    val difficulty: Int = 1,
    val responseDeadlineMillis: Int = 0,
    val selected: Set<Int> = emptySet(),
    val typedCells: List<Int> = emptyList(),
    val finishedSessionUid: String? = null,
    val errorMessage: String? = null,
    val lastOutcomeCorrect: Boolean? = null,
    val interrupted: Boolean = false,
)

/**
 * Runs one trial-based exercise session.
 *
 * This class is the single place where a session meets Android. It owns:
 *
 *  - the [SessionEngine], which is the only time authority;
 *  - the response deadline, as a coroutine that asks the engine to record a no-response;
 *  - the foreground and rotation signals, which mark the affected trial as excluded;
 *  - the save call, which happens once and only once.
 *
 * A screen never touches the engine. That separation is what makes the measurement identical on the
 * VISION and BRAIN screens without duplicating the timing code.
 *
 * The generic parameters of [ExerciseRuntime] are erased here on purpose. The invariant is:
 * a runner is constructed with exactly one runtime, and only the screen that owns that runtime calls
 * [submit] with its response type.
 */
class TrialRunner(
    private val container: AppContainer,
    private val runtime: ExerciseRuntime<Any, Any>,
    private val difficulty: Int,
    private val kind: SessionKind = SessionKind.TRAINING,
) : ViewModel() {

    private var engine: SessionEngine<Any, Any>? = null

    private val state = MutableStateFlow(
        RunnerState(exerciseId = runtime.exerciseId, difficulty = difficulty),
    )
    val uiState: StateFlow<RunnerState> = state.asStateFlow()

    private var deadlineJob: Job? = null
    private var saveJob: Job? = null
    private var stopped = false

    fun prepare() {
        if (engine != null) return
        val seed = Random.nextLong()
        val created = SessionEngine(runtime, container.clock, seed, difficulty)
        engine = created
        state.value = state.value.copy(
            phase = RunnerPhase.READY,
            trialCount = created.trialCount,
            responseDeadlineMillis = created.responseDeadlineMillis,
        )
    }

    /** Starts the session and shows the first stimulus. */
    fun start() {
        val engine = engine ?: return
        if (engine.phase != SessionPhase.NOT_STARTED) return
        val stimulus = engine.start()
        state.value = state.value.copy(
            phase = RunnerPhase.STIMULUS,
            stimulus = stimulus,
            trialIndex = engine.currentTrialIndex + 1,
        )
        scheduleDeadline(engine.currentTrialIndex)
    }

    /**
     * Submits a response for the current trial.
     *
     * A response that arrives after the deadline, or a second response for the same stimulus, is
     * ignored by the engine. The runner does not throw for that case: a fast double tap must not
     * crash a session.
     */
    fun submit(response: Any?) {
        val engine = engine ?: return
        if (state.value.phase != RunnerPhase.STIMULUS) return
        deadlineJob?.cancel()

        val next = engine.submit(response)
        if (next == null) {
            save()
            return
        }
        state.value = state.value.copy(
            stimulus = next,
            trialIndex = engine.currentTrialIndex + 1,
            selected = emptySet(),
            typedCells = emptyList(),
        )
        scheduleDeadline(engine.currentTrialIndex)
    }

    fun toggleSelection(index: Int) {
        val current = state.value.selected
        state.value = state.value.copy(
            selected = if (index in current) current - index else current + index,
        )
    }

    fun appendCell(cell: Int) {
        state.value = state.value.copy(typedCells = state.value.typedCells + cell)
    }

    fun clearCells() {
        state.value = state.value.copy(typedCells = emptyList())
    }

    private fun scheduleDeadline(trialIndex: Int) {
        deadlineJob?.cancel()
        val deadline = engine?.responseDeadlineMillis ?: 0
        if (deadline <= 0) return
        deadlineJob = viewModelScope.launch {
            delay(deadline.toLong())
            val engine = engine ?: return@launch
            if (engine.phase != SessionPhase.RUNNING) return@launch
            if (engine.currentTrialIndex != trialIndex) return@launch
            val next = engine.onResponseDeadline()
            if (next == null) {
                save()
            } else {
                state.value = state.value.copy(
                    stimulus = next,
                    trialIndex = engine.currentTrialIndex + 1,
                    selected = emptySet(),
                    typedCells = emptyList(),
                )
                scheduleDeadline(engine.currentTrialIndex)
            }
        }
    }

    fun pause() {
        engine?.pause()
        deadlineJob?.cancel()
        state.value = state.value.copy(phase = RunnerPhase.PAUSED)
    }

    fun resume() {
        val engine = engine ?: return
        engine.resume()
        state.value = state.value.copy(phase = RunnerPhase.STIMULUS)
        scheduleDeadline(engine.currentTrialIndex)
    }

    /**
     * Records that the application left the foreground.
     *
     * The affected trial is excluded and the session is marked interrupted. The session keeps
     * running when the user comes back only if the trial was still in progress; otherwise the engine
     * has already advanced.
     */
    fun onBackgrounded() {
        engine?.onBackgrounded()
        deadlineJob?.cancel()
        if (state.value.phase == RunnerPhase.STIMULUS) {
            state.value = state.value.copy(phase = RunnerPhase.PAUSED, interrupted = true)
        }
    }

    fun onGeometryChanged() {
        engine?.onGeometryChanged()
    }

    /** Ends the session early. Every valid trial that was already recorded is kept. */
    fun stopEarly() {
        if (stopped) return
        stopped = true
        deadlineJob?.cancel()
        save(abandon = true)
    }

    private fun save(abandon: Boolean = false) {
        val engine = engine ?: return
        if (stopped && !abandon) return
        stopped = true
        deadlineJob?.cancel()
        if (engine.phase == SessionPhase.FINISHED) {
            // The engine already froze its snapshot; keep the value it produced at advance().
        }
        state.value = state.value.copy(phase = RunnerPhase.SAVING)
        val run: SessionRun = engine.stop()
        saveJob = viewModelScope.launch {
            runCatching { container.sessionRepository.save(run, kind = kind) }
                .onSuccess { saved ->
                    state.value = state.value.copy(
                        phase = RunnerPhase.FINISHED,
                        finishedSessionUid = saved.sessionUid,
                        stimulus = null,
                    )
                }
                .onFailure { error ->
                    state.value = state.value.copy(
                        phase = RunnerPhase.FAILED,
                        errorMessage = error.message ?: "The session could not be saved.",
                    )
                }
        }
    }

    class Factory(
        private val container: AppContainer,
        private val runtime: ExerciseRuntime<Any, Any>,
        private val difficulty: Int,
        private val kind: SessionKind = SessionKind.TRAINING,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TrialRunner(container, runtime, difficulty, kind) as T
    }
}
