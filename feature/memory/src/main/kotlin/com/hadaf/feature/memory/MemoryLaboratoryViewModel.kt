package com.hadaf.feature.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.repository.CommittedSessionOutcome
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.domain.psychometrics.adaptive.DifficultyGovernor
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.memory.MemoryCatalog
import com.hadaf.domain.psychometrics.memory.MemoryProtocolId
import com.hadaf.domain.psychometrics.memory.MemorySessionScorer
import com.hadaf.domain.psychometrics.memory.MemoryTrialGenerator
import com.hadaf.domain.psychometrics.memory.MemoryTrialSpec
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.quality.SessionQuality
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/** Where the MEMORY laboratory is in its own flow. */
enum class MemoryStageMode { OVERVIEW, BRIEFING, COUNTDOWN, ARENA, TELEMETRY }

data class MemoryLabUiState(
    val stage: MemoryStageMode = MemoryStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val totalSessionCount: Int = 0,
    val selectedExercise: ExerciseId = ExerciseId.MEM_FORWARD_SPAN,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val trials: List<MemoryTrialSpec> = emptyList(),
    val answers: List<MemorySessionScorer.Answer> = emptyList(),
    val lastResult: MemorySessionScorer.Result? = null,
    val lastOutcome: CommittedSessionOutcome? = null,
    val activeStage: Int = 1,
    val clearedStages: Int = 0,
    val lastStagePassed: Boolean? = null,
    val lastStageAccuracyPct: Int = 0,
    val lastStageBarPct: Int = 70,
    val lastStagePlayed: Int = 0,
    val presentationLength: Int = 4,
    val lastQuality: SessionQuality.Report? = null,
    /** What the governor proposes for the next practice run, and why. */
    val dialProposal: DifficultyGovernor.Decision? = null,
    /** Recent scored runs of the selected protocol, most recent first. */
    val recentAccuracies: List<Double> = emptyList()
) {
    val protocol: MemoryProtocolId
        get() = MemoryLabUiState.protocolFor(selectedExercise)

    val spec get() = MemoryCatalog.spec(protocol)

    companion object {
        /** The one place the app maps an exercise to a memory protocol. */
        fun protocolFor(exercise: ExerciseId): MemoryProtocolId = when (exercise) {
            ExerciseId.MEM_FORWARD_SPAN -> MemoryProtocolId.VERBAL_FORWARD_SPAN
            ExerciseId.MEM_BACKWARD_SPAN -> MemoryProtocolId.VERBAL_BACKWARD_SPAN
            ExerciseId.MEM_PAIRED_ASSOCIATES -> MemoryProtocolId.PAIRED_ASSOCIATES
            ExerciseId.MEM_DELAYED_RECALL -> MemoryProtocolId.DELAYED_FREE_RECALL
            ExerciseId.MEM_PROSPECTIVE -> MemoryProtocolId.PROSPECTIVE_MEMORY
            ExerciseId.MEM_SEQUENCE_LEARNING -> MemoryProtocolId.SEQUENCE_LEARNING
            ExerciseId.MEM_PATTERN_MEMORY -> MemoryProtocolId.PATTERN_MEMORY
            ExerciseId.MEM_RUNNING_UPDATING -> MemoryProtocolId.RUNNING_UPDATING
            else -> MemoryProtocolId.VERBAL_FORWARD_SPAN
        }
    }
}

@HiltViewModel
class MemoryLaboratoryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val internalState = MutableStateFlow(MemoryLabUiState())

    val uiState: StateFlow<MemoryLabUiState> = combine(
        internalState,
        repository.observeExercisesByLab(LaboratoryId.MEMORY),
        repository.observeLabSessions(LaboratoryId.MEMORY)
    ) { local, dbExercises, history ->
        local.copy(
            exercises = dbExercises,
            totalSessionCount = history.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MemoryLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    stage = MemoryStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeStage = position.stage,
                    clearedStages = position.clearedStages,
                    activeDifficulty = position.dials.load,
                    presentationLength = MemoryCatalog.lengthForStage(
                        MemoryLabUiState.protocolFor(exerciseId),
                        position.stage
                    ),
                    lastStagePassed = null
                )
            }
        }
    }

    /** Practice-only nudge; the scored run takes its load from the open stage. */
    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    fun selectStage(stage: Int) {
        val current = internalState.value
        if (!StageLadder.isUnlocked(current.clearedStages, stage)) return
        val target = stage.coerceIn(1, StageLadder.STAGE_COUNT)
        internalState.update {
            it.copy(
                activeStage = target,
                activeDifficulty = StageLadder.load(target),
                presentationLength = MemoryCatalog.lengthForStage(it.protocol, target),
                lastStagePassed = null
            )
        }
    }

    fun quickStartExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    selectedExercise = exerciseId,
                    activeStage = position.stage,
                    clearedStages = position.clearedStages
                )
            }
            prepare(position.dials.load, isPractice = false)
        }
    }

    /** Starts the stage the finish screen offered, re-checking the unlock against fresh state. */
    fun startOfferedStage(stage: Int) {
        val current = internalState.value
        val target = stage.coerceIn(1, StageLadder.STAGE_COUNT)
        if (!StageLadder.isUnlocked(current.clearedStages, target)) return
        internalState.update {
            it.copy(
                activeStage = target,
                activeDifficulty = StageLadder.load(target),
                lastStagePassed = null
            )
        }
        prepare(StageLadder.load(target), isPractice = false)
    }

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        val load = if (isPractice) {
            (StageLadder.load(current.activeStage) - 1).coerceIn(1, 10)
        } else {
            StageLadder.load(current.activeStage)
        }
        prepare(load, isPractice)
    }

    private fun prepare(load: Int, isPractice: Boolean) {
        val current = internalState.value
        val protocol = current.protocol
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = current.totalSessionCount + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(
            current.selectedExercise,
            load,
            ordinal,
            domain
        )
        val length = MemoryCatalog.lengthForStage(protocol, current.activeStage)
        val trialCount = if (isPractice) {
            (current.spec.trialCount / 2).coerceAtLeast(3)
        } else {
            current.spec.trialCount
        }
        internalState.update {
            it.copy(
                stage = MemoryStageMode.COUNTDOWN,
                activeDifficulty = load,
                isPracticeMode = isPractice,
                activeSeed = seed,
                presentationLength = length,
                trials = MemoryTrialGenerator.generate(protocol, trialCount, seed, length),
                answers = emptyList(),
                lastResult = null
            )
        }
    }

    fun enterArenaAfterCountdown() {
        internalState.update { it.copy(stage = MemoryStageMode.ARENA) }
    }
        // v16.1: the first trial of the visit is the moment home is judged on. Recorded here because
        // this is the only place that knows the countdown truly finished and the arena is on screen.
        viewModelScope.launch { repository.ux().beginSession() }

    /** Records one scored trial. The arena never decides what counts; the scorer does. */
    fun recordAnswer(
        trialIndex: Int,
        correct: Boolean,
        responseNanos: Long?,
        conditionTag: String = "STANDARD"
    ) {
        internalState.update {
            it.copy(
                answers = it.answers + MemorySessionScorer.Answer(
                    trialIndex = trialIndex,
                    correct = correct,
                    responseNanos = responseNanos,
                    conditionTag = conditionTag
                )
            )
        }
    }

    /** Ends the run: scores it, persists it, and moves the ladder if the bar was met. */
    fun completeArena(
        startedEpochMs: Long,
        durationNanos: Long,
        sessionOnsetNanos: Long
    ) {
        val current = internalState.value
        viewModelScope.launch {
            val result = MemorySessionScorer.score(
                protocol = current.protocol,
                answers = current.answers,
                trials = current.trials,
                sessionOnsetNanos = sessionOnsetNanos
            )
            val outcome = repository.recordVisionOrBrainSession(
                exerciseId = current.selectedExercise,
                difficultyLevel = current.activeDifficulty,
                seedDomain = if (current.isPracticeMode) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING,
                deterministicSeed = current.activeSeed,
                isPractice = current.isPracticeMode,
                startedAtEpochMs = startedEpochMs,
                durationNanos = durationNanos,
                rawObservations = result.observations
            )
            val barPct = StageLadder.passBar(current.activeStage)
            val accuracyPct = (result.accuracy * 100.0).roundToInt().coerceIn(0, 100)
            // A run in which most responses were premature, or in which the person answered faster
            // while getting worse, is not a measurement of ability — it is still saved and still
            // shown, but it does not move the path.
            val quality = SessionQuality.gate(result.observations)
            val passed = !current.isPracticeMode && accuracyPct >= barPct && quality.isUsableForLadder
            val position = if (current.isPracticeMode) {
                null
            } else {
                repository.recordStageOutcome(
                    exerciseId = current.selectedExercise,
                    stage = current.activeStage,
                    passed = passed,
                    sessionId = outcome.sessionId
                )
            }
            internalState.update {
                it.copy(
                    stage = MemoryStageMode.TELEMETRY,
                    lastResult = result,
                    lastOutcome = outcome,
                    lastStagePassed = if (current.isPracticeMode) null else passed,
                    lastStageAccuracyPct = accuracyPct,
                    lastStageBarPct = barPct,
                    lastStagePlayed = current.activeStage,
                    lastQuality = quality,
                    recentAccuracies = (listOf(result.accuracy) + it.recentAccuracies).take(6),
                    dialProposal = DifficultyGovernor.decide(
                        current.activeDifficulty,
                        (listOf(result.accuracy) + it.recentAccuracies).take(6).mapIndexed { index, accuracy ->
                            DifficultyGovernor.Attempt(current.activeDifficulty, accuracy, quality.isUsableForLadder)
                        }
                    ),
                    activeStage = position?.stage ?: it.activeStage,
                    clearedStages = position?.clearedStages ?: it.clearedStages
                )
            }
        }
    }

    fun replay() {
        val current = internalState.value
        prepare(StageLadder.load(current.activeStage), isPractice = current.isPracticeMode)
    }

    fun backToBriefing() {
        internalState.update { it.copy(stage = MemoryStageMode.BRIEFING, answers = emptyList(), lastResult = null) }
        // Leaving mid-run is a measurement too: how long a person stayed before stopping.
        viewModelScope.launch { repository.ux().onSessionAborted() }
    }

    fun backToOverview() {
        internalState.update { it.copy(stage = MemoryStageMode.OVERVIEW, answers = emptyList(), lastResult = null) }
    }
}
