package com.hadaf.feature.vision

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.chronometry.ChoreographerFrameSyncDispatcher
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.repository.CommittedSessionOutcome
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.ArenaCountdownOverlay
import com.hadaf.core.designsystem.components.ArenaFeedbackBanner
import com.hadaf.core.designsystem.components.ArenaPrecisionHeader
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.VisuospatialMark
import com.hadaf.core.designsystem.components.dashedAperture
import com.hadaf.core.designsystem.components.fieldChrome
import com.hadaf.core.designsystem.components.gaborPatch
import com.hadaf.core.designsystem.components.SearchFieldItem
import com.hadaf.core.designsystem.components.SearchFieldCaption
import com.hadaf.core.designsystem.components.SearchFieldStage
import com.hadaf.core.designsystem.components.VisionSearchFieldDeck
import com.hadaf.core.designsystem.components.StageAdvanceBar
import com.hadaf.core.designsystem.components.StageOutcomeCard
import com.hadaf.core.designsystem.components.LaboratoryBriefingDeck
import com.hadaf.core.designsystem.components.LaboratoryProtocolDeck
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusRtHistogramChart
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.components.RecentLabRunUi
import com.hadaf.core.designsystem.components.SpatialLtrContainer
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.MotPhysicsEngine
import com.hadaf.domain.psychometrics.generators.VisionTrialSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.math.SearchFieldGeometry
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RawTrialObservation
import com.hadaf.domain.psychometrics.quality.SessionQuality
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class VisionStageMode {
    OVERVIEW,
    BRIEFING,
    COUNTDOWN,
    ACTIVE_ARENA,
    POST_SESSION_TELEMETRY
}

@Immutable
data class VisionLabUiState(
    val stage: VisionStageMode = VisionStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val totalSessionCount: Int = 0,
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.VISION_VISUAL_SEARCH,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val activeTrials: List<VisionTrialSpec> = emptyList(),
    val lastOutcome: CommittedSessionOutcome? = null,
    val lastRawRtsMs: List<Double> = emptyList(),
    /** The stage of this protocol's 36-stage path that is open. */
    val activeStage: Int = 1,
    /** How many stages of this protocol are cleared — the only thing that unlocks the next one. */
    val clearedStages: Int = 0,
    /** `null` until the first run of this visit finishes; then whether the stage was cleared. */
    val lastStagePassed: Boolean? = null,
    val lastStageAccuracyPct: Int = 0,
    val lastStageBarPct: Int = 70,
    /** The stage that was actually run — kept apart from [activeStage], which may have moved on. */
    val lastStagePlayed: Int = 0,
    /** The stage that opened because of the last clear, if any. */
    val lastAdvancedToStage: Int? = null
)

@HiltViewModel
class VisionLaboratoryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val internalState = MutableStateFlow(VisionLabUiState())

    val uiState: StateFlow<VisionLabUiState> = combine(
        internalState,
        repository.observeExercisesByLab(LaboratoryId.VISION),
        repository.observeLabSessions(LaboratoryId.VISION)
    ) { local, dbExercises, history ->
        local.copy(
            exercises = dbExercises,
            totalSessionCount = history.size,
            recentSessions = history.take(10)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VisionLabUiState()
    )

    fun selectExerciseForBriefing(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    stage = VisionStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeStage = position.stage,
                    clearedStages = position.clearedStages,
                    activeDifficulty = position.dials.load,
                    lastStagePassed = null,
                    lastAdvancedToStage = null
                )
            }
        }
    }

    /**
     * Kept for the practice run's own controls; it can no longer move the scored run off its
     * stage, because the stage decides the engine load.
     */
    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    /**
     * Opens the stage the user tapped on the path, if the path allows it.
     *
     * A locked stage is not an error worth a message: the rail already draws it as road that has
     * not been reached, so a tap on it simply does nothing.
     */
    fun selectStage(stage: Int) {
        val current = internalState.value
        if (!StageLadder.isUnlocked(current.clearedStages, stage)) return
        val target = stage.coerceIn(1, StageLadder.STAGE_COUNT)
        internalState.update {
            it.copy(
                activeStage = target,
                activeDifficulty = StageLadder.load(target),
                lastStagePassed = null,
                lastAdvancedToStage = null
            )
        }
    }

    /**
     * Starts the stage the finish screen offered.
     *
     * The offer comes from [StageLadder.advanceOffer]; this is the only place that acts on it, so a
     * locked stage cannot be started by a stale button: the unlock is re-checked against the state
     * that the database just returned, not against the copy the screen was drawn with.
     */
    fun startOfferedStage(stage: Int) {
        val current = internalState.value
        val target = stage.coerceIn(1, StageLadder.STAGE_COUNT)
        if (!StageLadder.isUnlocked(current.clearedStages, target)) return
        internalState.update {
            it.copy(
                activeStage = target,
                activeDifficulty = StageLadder.load(target),
                lastStagePassed = null,
                lastAdvancedToStage = null
            )
        }
        prepareTrialsAndCountdown(current.selectedExercise, StageLadder.load(target), isPractice = false)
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
            prepareTrialsAndCountdown(exerciseId, position.dials.load, isPractice = false)
        }
    }

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        val load = if (isPractice) {
            (StageLadder.load(current.activeStage) - 1).coerceIn(1, 10)
        } else {
            StageLadder.load(current.activeStage)
        }
        prepareTrialsAndCountdown(current.selectedExercise, load, isPractice)
    }

    private fun prepareTrialsAndCountdown(exerciseId: ExerciseId, difficulty: Int, isPractice: Boolean) {
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = uiState.value.totalSessionCount + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(exerciseId, difficulty, ordinal, domain)
        val trials = LaboratoryTrialGenerators.generateVisionTrials(
            exerciseId = exerciseId,
            difficultyLevel = difficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal,
            overrideTrialCount = if (isPractice) 4 else null
        )
        internalState.update {
            it.copy(
                stage = VisionStageMode.COUNTDOWN,
                selectedExercise = exerciseId,
                activeDifficulty = difficulty,
                isPracticeMode = isPractice,
                activeSeed = seed,
                activeTrials = trials
            )
        }
    }

    fun enterActiveArenaAfterCountdown() {
        internalState.update { it.copy(stage = VisionStageMode.ACTIVE_ARENA) }
    }
        // v16.1: the first trial of the visit is the moment home is judged on. Recorded here because
        // this is the only place that knows the countdown truly finished and the arena is on screen.
        viewModelScope.launch { repository.ux().beginSession() }

    fun completeSession(
        startedEpochMs: Long,
        durationNanos: Long,
        observations: List<RawTrialObservation>
    ) {
        val current = internalState.value
        viewModelScope.launch {
            val outcome = repository.recordVisionOrBrainSession(
                exerciseId = current.selectedExercise,
                difficultyLevel = current.activeDifficulty,
                seedDomain = if (current.isPracticeMode) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING,
                deterministicSeed = current.activeSeed,
                isPractice = current.isPracticeMode,
                startedAtEpochMs = startedAtEpochMs,
                durationNanos = durationNanos,
                rawObservations = observations
            )
            // The ladder is judged on the measured accuracy of the run against the stage's own
            // bar; practice runs are recorded but never unlock anything.
            val barPct = StageLadder.passBar(current.activeStage)
            val accuracyPct = (outcome.metric.accuracy * 100.0).roundToInt().coerceIn(0, 100)
            // A run where most responses were premature, or where the person got faster while
            // getting worse, is saved and shown — but it is not a measurement of ability and does
            // not move the path.
            val quality = SessionQuality.gate(observations)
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
                    stage = VisionStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
                    lastRawRtsMs = observations.mapNotNull { o -> o.reactionTimeMs },
                    lastStagePassed = if (current.isPracticeMode) null else passed,
                    lastStageAccuracyPct = accuracyPct,
                    lastStageBarPct = barPct,
                    lastStagePlayed = current.activeStage,
                    activeStage = position?.stage ?: it.activeStage,
                    clearedStages = position?.clearedStages ?: it.clearedStages,
                    lastAdvancedToStage = if (passed) position?.stage else null
                )
            }
        }
    }

    fun governAdaptation(action: AdaptationUserAction) {
        val current = internalState.value
        val decId = current.lastOutcome?.decisionId ?: return
        viewModelScope.launch {
            repository.applyAdaptationUserGovernance(
                decisionId = decId,
                exerciseId = current.selectedExercise,
                action = action,
                overrideDifficulty = current.activeDifficulty
            )
            val updatedSpec = current.lastOutcome.adaptationSpec?.applyUserGovernance(
                action = action,
                manualOverrideDifficulty = current.activeDifficulty
            )
            internalState.update {
                it.copy(lastOutcome = current.lastOutcome.copy(adaptationSpec = updatedSpec))
            }
        }
    }

    fun returnToOverview() {
        internalState.update { it.copy(stage = VisionStageMode.OVERVIEW) }
        // Leaving mid-run is a measurement too: how long a person stayed before stopping.
        viewModelScope.launch { repository.ux().onSessionAborted() }
    }
}

private fun visionQuickRule(exerciseId: ExerciseId): BilingualText = when (exerciseId) {
    ExerciseId.VISION_VISUAL_SEARCH -> BilingualText(
        "خط مورب هدف (╱) را بین خطوط پیدا کن؛ اگر بود «دارد» و اگر نبود «ندارد» را بزن.",
        "Spot the 45° target bar (╱) among distractors and tap Present or Absent."
    )
    ExerciseId.VISION_MOT -> BilingualText(
        "گوی‌های طلایی را به خاطر بسپار، در حین حرکت با چشم دنبال کن و در پایان انتخابشان کن.",
        "Memorize the Gold spheres, track them as they move, and tap them when motion stops."
    )
    ExerciseId.VISION_DISCRIMINATION -> BilingualText(
        "ببین دایره سمت راست نسبت به دایره مرجع سمت چپ به کدام جهت چرخیده است.",
        "Compare the right grating against the left reference and choose its tilt direction."
    )
    ExerciseId.VISION_PERIPHERAL_UFOV -> BilingualText(
        "به نقطه وسط نگاه کن و هر جهتی که در حاشیه روشن شد، مستقیم روی همان دایره بزن!",
        "Keep eyes on the center dot and tap directly on the outer circle where the flash appeared."
    )
    ExerciseId.VISION_PATTERN_RECOGNITION -> BilingualText(
        "الگوی شکل‌ها را در جدول تشخیص بده و گزینه درست برای خانه «؟» را انتخاب کن.",
        "Find the pattern rule across rows and columns and choose the missing '?' symbol."
    )
    ExerciseId.VISION_ATTENTION_SWITCHING -> BilingualText(
        "فریب فلش راهنما را نخور؛ هر سمت که دایره هدف ظاهر شد همان سمت را سریع بزن.",
        "Tap the actual side where the target circle appears as fast as possible."
    )
    ExerciseId.VISION_CONJUNCTION_SEARCH -> BilingualText(
        "هدف فقط پیوند رنگ و زاویه است؛ هیچ ویژگی‌ای به‌تنهایی آن را نشان نمی‌دهد. با رشد مجموعه، صبر بیشتری لازم است.",
        "The target is only a colour–angle conjunction; no single feature marks it. As the set grows, patience matters more."
    )
    ExerciseId.VISION_CONTRAST_THRESHOLD -> BilingualText(
        "الگوی محو را ببین یا نبین؛ حدس نزن. آستانه به روشنایی صفحه حساس است، پس فقط روند خودت مقایسه‌شدنی است.",
        "Say seen or not seen, never guess. The threshold depends on screen brightness, so only your own trend is comparable."
    )
    ExerciseId.VISION_EXOGENOUS_CUE -> BilingualText(
        "نشانه فقط یک لحظه می‌آید و همیشه درست نیست؛ هدف را هر جا بود بزن و بعد سود نشانه محاسبه می‌شود.",
        "The cue flashes briefly and is sometimes wrong; mark the target wherever it is and the cue benefit is computed afterwards."
    )
    else -> BilingualText(
        "ترتیب روشن شدن خانه‌ها را به خاطر بسپار و دقیقاً همان مسیر را تکرار کن.",
        "Watch the blocks light up in sequence, then tap them in the requested order."
    )
}

@Composable
fun VisionLaboratoryScreen(
    onBack: () -> Unit = {},
    /**
     * Protocol the caller wants opened, from the navigation route.
     *
     * It is a string because a route argument is data from outside the type system. An unknown id is
     * ignored rather than defaulted: opening a laboratory on a protocol that no longer exists would
     * be a silent lie about which path is being walked.
     */
    protocolId: String? = null,
    viewModel: VisionLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(protocolId) {
        val target = protocolId
            ?.let { id -> ExerciseId.entries.firstOrNull { it.id == id } }
            ?: return@LaunchedEffect
        viewModel.selectExerciseForBriefing(target)
    }
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }
    val spec = HadafScientificCatalog.protocolFor(state.selectedExercise)

    // The path speaks on two occasions only: when a stage is met, and when it is judged.
    // Meeting a gate is a heavier sound than meeting a step, so the phase boundary is audible
    // before the run starts — not only after it fails.
    LaunchedEffect(state.stage, state.activeStage) {
        if (state.stage == VisionStageMode.BRIEFING) {
            if (StageLadder.isGate(state.activeStage)) {
                feedback.triggerGateSealed()
            } else {
                feedback.triggerStageOpened()
            }
        }
    }

    LaunchedEffect(state.lastStagePlayed) {
        when (state.lastStagePassed) {
            true -> feedback.triggerStageCleared()
            false -> feedback.triggerStageHeld()
            null -> Unit
        }
    }

    when (state.stage) {
        VisionStageMode.OVERVIEW -> VisionOverviewContent(
            state = state,
            onBack = onBack,
            onSelectExercise = {
                feedback.triggerLabAction(LaboratoryId.VISION)
                viewModel.selectExerciseForBriefing(it)
            },
            onQuickStart = {
                feedback.triggerLabAction(LaboratoryId.VISION)
                viewModel.quickStartExercise(it)
            }
        )
        VisionStageMode.BRIEFING -> VisionBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
            stage = state.activeStage,
            clearedStages = state.clearedStages,
            onSelectStage = viewModel::selectStage,
            onDifficultyChange = viewModel::setManualDifficulty,
            onBack = viewModel::returnToOverview,
            onStartPractice = {
                feedback.triggerLabAction(LaboratoryId.VISION)
                viewModel.startArena(isPractice = true)
            },
            onStartFullSession = {
                feedback.triggerLabAction(LaboratoryId.VISION)
                viewModel.startArena(isPractice = false)
            }
        )
        VisionStageMode.COUNTDOWN -> ArenaCountdownOverlay(
            exerciseTitle = spec.name.resolve(lang),
            quickRule = visionQuickRule(state.selectedExercise).resolve(lang),
            accentColor = colors.accentForLab(LaboratoryId.VISION),
            onFinished = viewModel::enterActiveArenaAfterCountdown,
            onCancel = viewModel::returnToOverview
        )
        VisionStageMode.ACTIVE_ARENA -> VisionChronometricArena(
            exerciseId = state.selectedExercise,
            isScored = !state.isPracticeMode,
            trials = state.activeTrials,
            feedback = feedback,
            onAbort = viewModel::returnToOverview,
            onComplete = { startMs, durNs, obs ->
                feedback.triggerMastery()
                viewModel.completeSession(startMs, durNs, obs)
            }
        )
        VisionStageMode.POST_SESSION_TELEMETRY -> VisionTelemetryReport(
            state = state,
            onGovern = viewModel::governAdaptation,
            onStartStage = viewModel::startOfferedStage,
            onReplay = { viewModel.startArena(isPractice = false) },
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun VisionOverviewContent(
    state: VisionLabUiState,
    onBack: () -> Unit,
    onSelectExercise: (ExerciseId) -> Unit,
    onQuickStart: (ExerciseId) -> Unit
) {
    val lang = NexusTheme.language
    val diffMap = remember(state.exercises) {
        state.exercises.associate { it.exerciseId to it.currentDifficultyLevel }
    }
    val meanAcc = state.recentSessions.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    val meanRt = state.recentSessions.mapNotNull { it.metric?.medianRtMs }.filter { it > 0.0 }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    val recentRuns = state.recentSessions.map { rel ->
        RecentLabRunUi(
            sessionId = rel.session.sessionId,
            protocolTitle = NexusFormat.exerciseTitle(rel.session.exerciseId, lang),
            trailingMetricSummary = "${NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang)} • ${NexusFormat.ms(rel.metric?.medianRtMs ?: 0.0, lang)}"
        )
    }

    LaboratoryProtocolDeck(
        laboratoryId = LaboratoryId.VISION,
        difficultyByExerciseId = diffMap,
        totalLabSessions = state.totalSessionCount,
        meanAccuracyRatio = meanAcc,
        primaryAggregateValue = if (meanRt > 0.0) NexusFormat.ms(meanRt, lang) else "—",
        primaryAggregateLabel = BilingualText("میانه واکنش", "Median RT").resolve(lang),
        quickRuleProvider = ::visionQuickRule,
        recentRuns = recentRuns,
        onBack = onBack,
        onSelectProtocol = onSelectExercise,
        onQuickStartProtocol = onQuickStart
    )
}

@Composable
private fun VisionBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    stage: Int,
    clearedStages: Int,
    onSelectStage: (Int) -> Unit,
    onDifficultyChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFullSession: () -> Unit
) {
    LaboratoryBriefingDeck(
        exerciseId = exerciseId,
        difficulty = difficulty,
        ladderStage = stage,
        ladderCleared = clearedStages,
        onSelectStage = onSelectStage,
        quickRule = visionQuickRule(exerciseId),
        onDifficultyChange = onDifficultyChange,
        onBack = onBack,
        onStartPractice = onStartPractice,
        onStartFullSession = onStartFullSession,
        extraConfigurationContent = {
            // Only the two search protocols get the field sample, and both get the *same* sample:
            // a briefing that shows a different layout from the one the trial generates teaches
            // the wrong search. The sample is solved on purpose — it is an instruction, not a trial.
            if (exerciseId == ExerciseId.VISION_VISUAL_SEARCH || exerciseId == ExerciseId.VISION_CONJUNCTION_SEARCH) {
                VisionSearchSampleCard(
                    conjunction = exerciseId == ExerciseId.VISION_CONJUNCTION_SEARCH
                )
            }
        }
    )
}

/**
 * A solved sample of the search field, shown inside the briefing.
 *
 * Why a sample at all: "find the diamond among rings" is a sentence a person can read and still get
 * wrong. One solved field is worth four lines of instruction, and it is honest — the sample is
 * labelled as a sample, the target is revealed, and the layout comes from the same seeded generator
 * the trial uses, so nothing here is hand-drawn decoration.
 *
 * The rung distinction is real: the feature level is a plain diamond among plain rings (findable by
 * shape alone), the conjunction level is a plain diamond among *notched* rings and notched diamonds,
 * where neither "diamond" nor "plain" is enough on its own. That is the manipulation the search-slope
 * literature is about, and the briefing should not blur it.
 */
@Composable
private fun VisionSearchSampleCard(conjunction: Boolean) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)

    val placed = remember(conjunction) {
        val distractors = SearchFieldGeometry.scatter(
            count = if (conjunction) 13 else 14,
            seed = if (conjunction) 90210L else 4242L,
            notchedShare = if (conjunction) 0.55f else 0f
        )
        val target = SearchFieldGeometry.placeTargetAmong(
            distractors = distractors,
            seed = if (conjunction) 17L else 23L,
            minScreenSeparation = 0.16f
        )
        SearchFieldGeometry.place(distractors + listOfNotNull(target))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.metallicBorder, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText("نمونهٔ چیدمان (با پاسخ)", "Sample Layout (Answer Shown)").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = if (conjunction) {
                    BilingualText("پیوندی", "Conjunction").resolve(lang)
                } else {
                    BilingualText("ویژگی‌محور", "Feature").resolve(lang)
                },
                style = NexusTheme.typography.metricTabularSmall,
                color = accent
            )
        }

        VisionSearchFieldDeck(
            placed = placed,
            accentColor = accent,
            revealAnswer = true,
            showGrid = true,
            modifier = Modifier.padding(top = 8.dp)
        )

        Text(
            text = if (conjunction) {
                BilingualText(
                    "هدف: لوزیِ بدون شکاف. مزاحم‌ها هم لوزیِ شکاف‌دار هستند و هم حلقهٔ شکاف‌دار؛ هیچ‌کدام به‌تنهایی کافی نیست.",
                    "Target: the plain diamond. Distractors are notched diamonds and notched rings — neither cue alone is enough."
                ).resolve(lang)
            } else {
                BilingualText(
                    "هدف: لوزی. مزاحم‌ها همه حلقه‌اند؛ شکل به‌تنهایی پاسخ را می‌دهد.",
                    "Target: the diamond. Every distractor is a ring, so shape alone answers it."
                ).resolve(lang)
            },
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary,
            modifier = Modifier.padding(top = 8.dp)
        )

        SearchFieldCaption(
            summary = SearchFieldGeometry.summarise(placed),
            accentColor = accent,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun VisionChronometricArena(
    exerciseId: ExerciseId,
    trials: List<VisionTrialSpec>,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, durationNanos: Long, List<RawTrialObservation>) -> Unit
    /** Whether this run will be recorded as a measurement. */
    /** Whether this run will be recorded as a measurement. */
    isScored: Boolean = true
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    val spec = HadafScientificCatalog.protocolFor(exerciseId)

    val startedWallMs = remember { System.currentTimeMillis() }
    val arenaStartNanos = remember { SystemClock.elapsedRealtimeNanos() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var lastFeedback by remember { mutableStateOf<Boolean?>(null) }
    var onsetVsyncNanos by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    val observations = remember { mutableStateListOf<RawTrialObservation>() }

    if (trials.isEmpty()) {
        LaunchedEffect(Unit) { onAbort() }
        return
    }

    val currentTrial = trials[currentIndex.coerceAtMost(trials.lastIndex)]

    LaunchedEffect(currentIndex) {
        ChoreographerFrameSyncDispatcher.postOnNextVsync { vsyncNs ->
            onsetVsyncNanos = vsyncNs
        }
    }

    fun commitTrialAndAdvance(
        isSignal: Boolean,
        respondedSignal: Boolean,
        correct: Boolean,
        conditionTag: String = "STANDARD",
        eccentricity: Double = 0.0,
        setSize: Int = 4
    ) {
        val responseNs = SystemClock.elapsedRealtimeNanos()
        if (correct) {
            streak++
            lastFeedback = true
            feedback.triggerTargetLocked()
        } else {
            streak = 0
            lastFeedback = false
            feedback.triggerCognitiveError()
        }
        observations.add(
            RawTrialObservation(
                trialIndex = currentIndex,
                stimulusOnsetNanos = onsetVsyncNanos,
                responseTimestampNanos = responseNs,
                isSignalTrial = isSignal,
                userRespondedSignal = respondedSignal,
                isCorrect = correct,
                conditionTag = conditionTag,
                eccentricityDegrees = eccentricity,
                setSize = setSize
            )
        )
        if (currentIndex + 1 >= trials.size) {
            val totalNs = (SystemClock.elapsedRealtimeNanos() - arenaStartNanos).coerceAtLeast(1_000_000L)
            onComplete(startedWallMs, totalNs, observations.toList())
        } else {
            currentIndex++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ArenaPrecisionHeader(
            labTitle = LaboratoryId.VISION.title.resolve(lang,
            isScored = isScored
        )
            exerciseName = spec.name.resolve(lang),
            progressLabel = "${NexusFormat.int(currentIndex + 1, lang)} / ${NexusFormat.int(trials.size, lang)}",
            accentColor = accent,
            onAbort = onAbort,
            progressFraction = (currentIndex + 1).toFloat() / trials.size.toFloat()
        )

        ArenaFeedbackBanner(
            lastWasCorrect = lastFeedback,
            streakCount = streak
        )

        when (currentTrial) {
            is VisionTrialSpec.VisualSearchTrial -> VisualSearchTrialView(
                trial = currentTrial,
                onAnswer = { userSaidPresent ->
                    val ok = userSaidPresent == currentTrial.targetPresent
                    commitTrialAndAdvance(
                        isSignal = currentTrial.targetPresent,
                        respondedSignal = userSaidPresent,
                        correct = ok,
                        conditionTag = if (currentTrial.isConjunctionMode) "CONJUNCTION" else "FEATURE",
                        setSize = currentTrial.items.size
                    )
                }
            )
            is VisionTrialSpec.MotTrial -> MotTrialView(
                trial = currentTrial,
                onSelectionFinished = { selectedIds ->
                    val targetIds = currentTrial.initialBodies.filter { it.isTarget }.map { it.id }.toSet()
                    val hits = selectedIds.count { it in targetIds }
                    val ok = hits == targetIds.size && selectedIds.size == targetIds.size
                    commitTrialAndAdvance(
                        isSignal = true,
                        respondedSignal = ok,
                        correct = ok,
                        setSize = currentTrial.targetCount
                    )
                }
            )
            is VisionTrialSpec.DiscriminationTrial -> DiscriminationTrialView(
                trial = currentTrial,
                onSelectTiltClockwise = { choseClockwise ->
                    val ok = choseClockwise == currentTrial.isClockwiseTilt
                    commitTrialAndAdvance(
                        isSignal = currentTrial.isClockwiseTilt,
                        respondedSignal = choseClockwise,
                        correct = ok
                    )
                }
            )
            is VisionTrialSpec.PeripheralUfovTrial -> PeripheralUfovTrialView(
                trial = currentTrial,
                onSelectSector = { sector ->
                    val ok = sector == currentTrial.radialSector
                    commitTrialAndAdvance(
                        isSignal = true,
                        respondedSignal = ok,
                        correct = ok,
                        eccentricity = currentTrial.eccentricityDegrees,
                        setSize = 8
                    )
                }
            )
            is VisionTrialSpec.PatternMatrixTrial -> PatternMatrixTrialView(
                trial = currentTrial,
                onSelectOption = { optIndex ->
                    val ok = optIndex == currentTrial.correctOptionIndex
                    commitTrialAndAdvance(
                        isSignal = true,
                        respondedSignal = ok,
                        correct = ok,
                        setSize = currentTrial.gridDimension * currentTrial.gridDimension
                    )
                }
            )
            is VisionTrialSpec.AttentionCueingTrial -> AttentionCueingTrialView(
                trial = currentTrial,
                onRespondLeft = { choseLeft ->
                    val ok = choseLeft == currentTrial.targetSideLeft
                    commitTrialAndAdvance(
                        isSignal = currentTrial.targetSideLeft,
                        respondedSignal = choseLeft,
                        correct = ok,
                        conditionTag = if (currentTrial.isValidCue) "CONGRUENT" else "INCONGRUENT"
                    )
                }
            )
            is VisionTrialSpec.CorsiSequenceTrial -> CorsiSequenceTrialView(
                trial = currentTrial,
                onSequenceEntered = { entered ->
                    val expected = if (currentTrial.reverseOrderRequired) {
                        currentTrial.targetSequence.asReversed()
                    } else {
                        currentTrial.targetSequence
                    }
                    val ok = entered == expected
                    commitTrialAndAdvance(
                        isSignal = true,
                        respondedSignal = ok,
                        correct = ok,
                        setSize = currentTrial.targetSequence.size
                    )
                }
            )
        }
    }
}

@Composable
private fun VisualSearchTrialView(
    trial: VisionTrialSpec.VisualSearchTrial,
    onAnswer: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    val secondaryStimulus = colors.accentForLab(LaboratoryId.BRAIN)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceElevated)
                .border(1.dp, colors.metallicBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(28.dp).clearAndSetSemantics {}) {
                val rad = (45.0 * PI / 180.0).toFloat()
                val r = size.minDimension * 0.38f
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawLine(
                    color = accent,
                    start = Offset(cx - r * cos(rad), cy - r * sin(rad)),
                    end = Offset(cx + r * cos(rad), cy + r * sin(rad)),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
            }
            Text(
                text = BilingualText(
                    "آیا این خط مورب در صفحه زیر وجود دارد؟",
                    "Is this angled target bar present in the field?"
                ).resolve(lang),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkPrimary
            )
        }

        SearchFieldStage(
            items = trial.items.map { item ->
                SearchFieldItem(
                    normalizedX = item.normalizedX,
                    normalizedY = item.normalizedY,
                    orientationDeg = item.orientationDeg,
                    colorVariant = item.colorVariant
                )
            },
            accentColor = accent,
            secondaryColor = secondaryStimulus,
            language = lang,
            height = 300.dp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NexusActionButton(
                text = BilingualText("بله، دارد", "Present").resolve(lang),
                leadingGlyph = NexusGlyph.CHECK,
                accentColor = colors.verifiedMint,
                modifier = Modifier.weight(1f),
                onClick = { onAnswer(true) }
            )
            NexusActionButton(
                text = BilingualText("خیر، ندارد", "Absent").resolve(lang),
                leadingGlyph = NexusGlyph.CLOSE,
                outlined = true,
                accentColor = colors.errorCrimson,
                modifier = Modifier.weight(1f),
                onClick = { onAnswer(false) }
            )
        }
    }
}

@Composable
private fun MotTrialView(
    trial: VisionTrialSpec.MotTrial,
    onSelectionFinished: (Set<Int>) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    val cueGold = colors.prestigeGold
    val scope = rememberCoroutineScope()
    var bodies by remember(trial) { mutableStateOf(trial.initialBodies) }
    var phase by remember(trial) { mutableStateOf("CUE") }
    val selected = remember(trial) { mutableStateListOf<Int>() }

    LaunchedEffect(trial) {
        phase = "CUE"
        delay(trial.cueDurationMs)
        phase = "TRACK"
        val startNs = SystemClock.elapsedRealtimeNanos()
        var lastNs = startNs
        val trackNs = trial.presentationDurationMs * 1_000_000L
        while (SystemClock.elapsedRealtimeNanos() - startNs < trackNs) {
            withFrameNanos { frameNs ->
                val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.033f)
                lastNs = frameNs
                bodies = MotPhysicsEngine.stepBodies(bodies, dt)
            }
        }
        phase = "SELECT"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when (phase) {
                "CUE" -> BilingualText(
                    "۱. گوی‌های طلایی را به خاطر بسپار (${NexusFormat.int(trial.targetCount, lang)} گوی)",
                    "1. Memorize the ${trial.targetCount} Gold spheres"
                ).resolve(lang)
                "TRACK" -> BilingualText(
                    "۲. با چشم دنبالشان کن...",
                    "2. Follow them with your eyes..."
                ).resolve(lang)
                "REVEAL" -> BilingualText(
                    "بررسی پاسخ...",
                    "Checking targets..."
                ).resolve(lang)
                else -> BilingualText(
                    "۳. گوی‌های هدف را لمس کن (${NexusFormat.int(selected.size, lang)} از ${NexusFormat.int(trial.targetCount, lang)})",
                    "3. Tap the tracked spheres (${selected.size}/${trial.targetCount})"
                ).resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = if (phase == "CUE") cueGold else colors.inkPrimary
        )

        val motDesc = BilingualText("میدان تعقیب چندهدف", "Multiple object tracking arena").resolve(lang)
        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(315.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                    .fieldChrome(accent = accent, lattice = true, fixation = true)
                    .semantics { contentDescription = motDesc }
                    .pointerInput(phase, bodies) {
                        if (phase == "SELECT") {
                            detectTapGestures { tapOffset ->
                                val nx = tapOffset.x / size.width.toFloat()
                                val ny = tapOffset.y / size.height.toFloat()
                                val hit = bodies.minByOrNull { hypot(it.x - nx, it.y - ny) }
                                if (hit != null && hypot(hit.x - nx, hit.y - ny) <= 0.14f) {
                                    if (hit.id in selected) selected.remove(hit.id) else selected.add(hit.id)
                                    if (selected.size == trial.targetCount) {
                                        val finalSet = selected.toSet()
                                        phase = "REVEAL"
                                        scope.launch {
                                            delay(520L)
                                            onSelectionFinished(finalSet)
                                        }
                                    }
                                }
                            }
                        }
                    }
            ) {
                bodies.forEach { b ->
                    val rPx = b.radius * minOf(size.width, size.height)
                    val center = Offset(b.x * size.width, b.y * size.height)
                    val fillColor = when {
                        phase == "CUE" && b.isTarget -> cueGold
                        phase == "REVEAL" && b.isTarget && b.id in selected -> colors.verifiedMint
                        phase == "REVEAL" && b.isTarget -> cueGold
                        phase == "REVEAL" && b.id in selected -> colors.errorCrimson
                        phase == "SELECT" && b.id in selected -> colors.verifiedMint
                        else -> accent
                    }
                    drawCircle(color = fillColor.copy(alpha = 0.24f), radius = rPx * 1.32f, center = center)
                    drawCircle(color = fillColor, radius = rPx, center = center)
                }
            }
        }
    }
}

@Composable
private fun DiscriminationTrialView(
    trial: VisionTrialSpec.DiscriminationTrial,
    onSelectTiltClockwise: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    val gaborDesc = BilingualText("مقایسه زاویه گابور", "Gabor orientation comparison").resolve(lang)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = BilingualText(
                "خطوط دایره سمت راست نسبت به دایره سمت چپ به کدام طرف کج شده‌اند؟",
                "Which way is the right circle tilted compared to the left reference?"
            ).resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )
        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(235.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceRecessed)
                        .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                        .fieldChrome(accent = accent, lattice = false, fixation = false)
                    .semantics { contentDescription = gaborDesc }
                ) {
                    fun drawGrating(center: Offset, angleDeg: Float, contrast: Float) {
                        val r = minOf(size.width, size.height) * 0.30f
                        gaborPatch(
                            center = center,
                            radiusPx = r,
                            angleDeg = angleDeg,
                            contrast = contrast,
                            color = accent,
                            background = colors.surfaceRecessed
                        )
                    }
                    drawGrating(Offset(size.width * 0.28f, size.height * 0.5f), trial.referenceAngleDeg, 0.92f)
                    drawGrating(Offset(size.width * 0.72f, size.height * 0.5f), trial.probeAngleDeg, trial.contrastLevel)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NexusActionButton(
                        text = BilingualText("↺ چرخش به چپ", "↺ Tilt Left").resolve(lang),
                        outlined = true,
                        accentColor = accent,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTiltClockwise(false) }
                    )
                    NexusActionButton(
                        text = BilingualText("چرخش به راست ↻", "Tilt Right ↻").resolve(lang),
                        accentColor = accent,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTiltClockwise(true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PeripheralUfovTrialView(
    trial: VisionTrialSpec.PeripheralUfovTrial,
    onSelectSector: (Int) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    var flashVisible by remember(trial) { mutableStateOf(true) }
    val ufovDesc = BilingualText("حلقه دید پیرامونی ۸ جهته", "8-sector peripheral UFOV ring").resolve(lang)

    LaunchedEffect(trial) {
        flashVisible = true
        delay(trial.presentationDurationMs.coerceAtLeast(140L))
        flashVisible = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (flashVisible) {
                BilingualText("به نقطه کانونی وسط نگاه کن...", "Keep eyes on the center focal dot...").resolve(lang)
            } else {
                BilingualText("روی دایره‌ای که چشمک زد مستقیم ضربه بزن!", "Tap directly on the circle that flashed!").resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .fieldChrome(accent = accent, lattice = true, fixation = true)
                    .semantics { contentDescription = ufovDesc }
                    .pointerInput(trial, flashVisible) {
                        if (!flashVisible) {
                            detectTapGestures { tap ->
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                val r = minOf(size.width, size.height) * 0.37f
                                var bestSector = -1
                                var bestDist = Float.MAX_VALUE
                                for (s in 0 until 8) {
                                    val a = (s * PI / 4.0 - PI / 2.0).toFloat()
                                    val px = cx + r * cos(a)
                                    val py = cy + r * sin(a)
                                    val d = hypot(tap.x - px, tap.y - py)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestSector = s
                                    }
                                }
                                if (bestSector >= 0 && bestDist <= minOf(size.width, size.height) * 0.22f) {
                                    onSelectSector(bestSector)
                                }
                            }
                        }
                    }
            ) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val r = minOf(size.width, size.height) * 0.37f
                val disc = minOf(size.width, size.height) * 0.056f

                // Eight spokes turn the ring into a graduated instrument: the sector boundary
                // is visible before the flash lands on it, which is what makes the response
                // spatial rather than a guess between eight anonymous dots.
                for (s in 0 until 8) {
                    val a = (s * PI / 4.0 - PI / 2.0).toFloat()
                    drawLine(
                        color = colors.metallicBorder.copy(alpha = 0.50f),
                        start = Offset(cx + r * 0.30f * cos(a), cy + r * 0.30f * sin(a)),
                        end = Offset(cx + r * 0.84f * cos(a), cy + r * 0.84f * sin(a)),
                        strokeWidth = 1f
                    )
                }
                drawCircle(colors.inkMuted.copy(alpha = 0.16f), r, Offset(cx, cy), style = Stroke(1.dp.toPx()))
                drawCircle(colors.inkMuted.copy(alpha = 0.10f), r * 0.30f, Offset(cx, cy), style = Stroke(0.75.dp.toPx()))
                drawCircle(colors.prestigeGold, disc * 0.46f, Offset(cx, cy))

                for (s in 0 until 8) {
                    val a = (s * PI / 4.0 - PI / 2.0).toFloat()
                    val px = cx + r * cos(a)
                    val py = cy + r * sin(a)
                    val isFlashing = flashVisible && s == trial.radialSector

                    if (isFlashing) {
                        drawCircle(accent.copy(alpha = 0.30f), disc * 1.65f, Offset(px, py))
                        drawCircle(accent, disc, Offset(px, py))
                    } else {
                        drawCircle(colors.surfaceElevated, disc, Offset(px, py))
                        drawCircle(
                            color = if (!flashVisible) accent.copy(alpha = 0.60f) else colors.inkMuted.copy(alpha = 0.30f),
                            radius = disc,
                            center = Offset(px, py),
                            style = Stroke(disc * 0.10f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternMatrixTrialView(
    trial: VisionTrialSpec.PatternMatrixTrial,
    onSelectOption: (Int) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = BilingualText("کدام شکل جای «؟» را در جدول کامل می‌کند؟", "Which symbol completes the '?' cell?").resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceRecessed)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                trial.matrixCells.chunked(trial.gridDimension).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { cell ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (cell < 0) colors.prestigeGold.copy(alpha = 0.10f) else colors.surfaceElevated)
                                    .border(
                                        1.dp,
                                        if (cell < 0) Color.Transparent else accent.copy(alpha = 0.35f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .then(if (cell < 0) Modifier.dashedAperture(colors.prestigeGold) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                if (cell < 0) {
                                    Text(
                                        text = "؟",
                                        style = NexusTheme.typography.titleLarge,
                                        color = colors.prestigeGold
                                    )
                                } else {
                                    VisuospatialMark(code = cell, tint = accent, size = 30.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                trial.candidateOptions.forEachIndexed { idx, optVal ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceElevated)
                            .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) { onSelectOption(idx) }
                            .semantics {
                                contentDescription = BilingualText(
                                    "گزینه ${NexusFormat.int(idx + 1, lang)}",
                                    "Option ${idx + 1}"
                                ).resolve(lang)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        VisuospatialMark(code = optVal, tint = accent, size = 26.dp)
                    }
                }
            }
        }

        Text(
            text = BilingualText(
                "ردیف‌ها را با هم بخوان؛ خانه‌به‌خانه نه.",
                "Read the rows together, not the cells."
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}

@Composable
private fun AttentionCueingTrialView(
    trial: VisionTrialSpec.AttentionCueingTrial,
    onRespondLeft: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    var showTarget by remember(trial) { mutableStateOf(false) }
    val cueDesc = BilingualText("میدان توجه فضایی چپ و راست", "Spatial attention cueing field").resolve(lang)

    LaunchedEffect(trial) {
        showTarget = false
        delay(trial.cueTargetSoaMs)
        showTarget = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = BilingualText(
                "هر سمت که دایره هدف ظاهر شد، همان سمت را سریع لمس کن!",
                "Tap the side where the target circle appears!"
            ).resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceRecessed)
                        .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                        .fieldChrome(accent = accent, lattice = true, fixation = true)
                    .semantics { contentDescription = cueDesc }
                        .pointerInput(trial, showTarget) {
                            if (showTarget) {
                                detectTapGestures { tap ->
                                    onRespondLeft(tap.x < size.width * 0.5f)
                                }
                            }
                        }
                ) {
                    val cy = size.height * 0.5f
                    val lx = size.width * 0.24f
                    val rx = size.width * 0.76f
                    val cx = size.width * 0.5f
                    // Every radius here is derived from the canvas, not from pixels: the field
                    // is drawn on a 230 dp plate, so a raw 42 px would be a different stimulus
                    // on a 2.0 density phone than on a 3.5 density tablet.
                    val unit = minOf(size.width, size.height)
                    val boxRadius = unit * 0.088f
                    val hair = (unit * 0.007f).coerceAtLeast(2f)

                    drawCircle(colors.inkMuted.copy(alpha = 0.30f), boxRadius, Offset(lx, cy), style = Stroke(hair))
                    drawCircle(colors.inkMuted.copy(alpha = 0.30f), boxRadius, Offset(rx, cy), style = Stroke(hair))

                    if (!showTarget) {
                        if (trial.isEndogenousCentralCue) {
                            val arm = unit * 0.070f
                            val tipX = if (trial.cuedSideLeft) cx - arm else cx + arm
                            val tailX = if (trial.cuedSideLeft) cx + arm else cx - arm
                            drawLine(
                                color = colors.prestigeGold,
                                start = Offset(tailX, cy),
                                end = Offset(tipX, cy),
                                strokeWidth = unit * 0.013f,
                                cap = StrokeCap.Round
                            )
                            drawCircle(colors.prestigeGold, unit * 0.015f, Offset(tipX, cy))
                        } else {
                            val cueX = if (trial.cuedSideLeft) lx else rx
                            drawCircle(colors.prestigeGold, boxRadius * 1.18f, Offset(cueX, cy), style = Stroke(unit * 0.011f))
                        }
                    } else {
                        // The target is a filled disc with a halo, at the same radius as the
                        // placeholder ring it replaces: the hand does not have to re-aim.
                        val tx = if (trial.targetSideLeft) lx else rx
                        drawCircle(accent.copy(alpha = 0.28f), boxRadius, Offset(tx, cy))
                        drawCircle(accent, boxRadius * 0.62f, Offset(tx, cy))
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NexusActionButton(
                        text = BilingualText("← چپ", "← Left").resolve(lang),
                        accentColor = accent,
                        enabled = showTarget,
                        modifier = Modifier.weight(1f),
                        onClick = { onRespondLeft(true) }
                    )
                    NexusActionButton(
                        text = BilingualText("راست →", "Right →").resolve(lang),
                        accentColor = accent,
                        enabled = showTarget,
                        modifier = Modifier.weight(1f),
                        onClick = { onRespondLeft(false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CorsiSequenceTrialView(
    trial: VisionTrialSpec.CorsiSequenceTrial,
    onSequenceEntered: (List<Int>) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    var activeLitBlock by remember(trial) { mutableIntStateOf(-1) }
    var inputEnabled by remember(trial) { mutableStateOf(false) }
    val userTaps = remember(trial) { mutableStateListOf<Int>() }

    LaunchedEffect(trial) {
        inputEnabled = false
        userTaps.clear()
        delay(220L)
        for (blockIdx in trial.targetSequence) {
            activeLitBlock = blockIdx
            delay(trial.presentationDurationMs.coerceAtLeast(360L))
            activeLitBlock = -1
            delay(150L)
        }
        inputEnabled = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (!inputEnabled) {
                    BilingualText("به ترتیب روشن شدن خانه‌ها دقت کن...", "Watch the sequence...").resolve(lang)
                } else if (trial.reverseOrderRequired) {
                    BilingualText(
                        "به ترتیب «برعکس» بزن (${NexusFormat.int(userTaps.size, lang)}/${NexusFormat.int(trial.targetSequence.size, lang)})",
                        "Tap in REVERSE order (${userTaps.size}/${trial.targetSequence.size})"
                    ).resolve(lang)
                } else {
                    BilingualText(
                        "به همان ترتیب بزن (${NexusFormat.int(userTaps.size, lang)}/${NexusFormat.int(trial.targetSequence.size, lang)})",
                        "Tap in SAME order (${userTaps.size}/${trial.targetSequence.size})"
                    ).resolve(lang)
                },
                style = NexusTheme.typography.titleMedium,
                color = if (trial.reverseOrderRequired && inputEnabled) colors.prestigeGold else colors.inkPrimary,
                modifier = Modifier.weight(1f)
            )
            if (inputEnabled && userTaps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.prestigeGold.copy(alpha = 0.45f), CircleShape)
                        .clickable(role = Role.Button) { userTaps.removeAt(userTaps.lastIndex) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NexusVectorIcon(NexusGlyph.UNDO, tint = colors.prestigeGold, modifier = Modifier.size(15.dp))
                    Text(
                        text = BilingualText("اصلاح", "Undo").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.prestigeGold
                    )
                }
            }
        }

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in 0 until 3) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (col in 0 until 3) {
                            val idx = row * 3 + col
                            val isLit = activeLitBlock == idx
                            val tapOrder = userTaps.indexOf(idx)
                            val isTapped = tapOrder >= 0
                            val cellLabel = BilingualText(
                                "بلوک ${NexusFormat.int(idx + 1, lang)}",
                                "Block ${idx + 1}"
                            ).resolve(lang)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(86.dp)
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        when {
                                            isLit -> accent
                                            isTapped -> colors.verifiedMint.copy(alpha = 0.24f)
                                            else -> colors.surfaceElevated
                                        }
                                    )
                                    .border(
                                        width = if (isLit || isTapped) 2.dp else 1.dp,
                                        color = when {
                                            isLit -> accent
                                            isTapped -> colors.verifiedMint
                                            else -> accent.copy(alpha = 0.30f)
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable(enabled = inputEnabled, role = Role.Button) {
                                        userTaps.add(idx)
                                        if (userTaps.size >= trial.targetSequence.size) {
                                            onSequenceEntered(userTaps.toList())
                                        }
                                    }
                                    .semantics { contentDescription = cellLabel },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isTapped) {
                                    Text(
                                        text = NexusFormat.int(tapOrder + 1, lang),
                                        style = NexusTheme.typography.titleLarge,
                                        color = colors.verifiedMint
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(trial.targetSequence.size) { step ->
                val filled = step < userTaps.size
                Box(
                    modifier = Modifier
                        .size(if (filled) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (filled) colors.verifiedMint else colors.metallicBorder)
                )
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            Text(
                text = if (trial.reverseOrderRequired) {
                    BilingualText("برعکس بزن", "TAP IN REVERSE").resolve(lang)
                } else {
                    BilingualText("همان ترتیب", "SAME ORDER").resolve(lang)
                },
                style = NexusTheme.typography.captionLabel,
                color = if (trial.reverseOrderRequired) colors.prestigeGold else colors.inkMuted
            )
        }
    }
}

@Composable
private fun VisionTelemetryReport(
    state: VisionLabUiState,
    onGovern: (AdaptationUserAction) -> Unit,
    onStartStage: (Int) -> Unit,
    onReplay: () -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.VISION)
    val summary = state.lastOutcome?.psychometricSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            Text(
                text = BilingualText("نتیجه تمرین بینایی", "Vision Session Complete").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = accent
            )
            Spacer(modifier = Modifier.height(14.dp))
            if (summary != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRecessed)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatColumn(
                        label = BilingualText("دقت پاسخ", "Accuracy").resolve(lang),
                        value = NexusFormat.percent(summary.accuracy, lang),
                        tint = colors.verifiedMint
                    )
                    StatColumn(
                        label = BilingualText("سرعت واکنش", "Median Speed").resolve(lang),
                        value = NexusFormat.ms(summary.medianRtMs, lang),
                        tint = accent
                    )
                    StatColumn(
                        label = BilingualText("شاخص تشخیص", "Sensitivity d'").resolve(lang),
                        value = NexusFormat.decimal(summary.dPrime, 2, lang),
                        tint = colors.prestigeGold
                    )
                }
            }
            if (state.lastStagePassed != null || state.lastStageAccuracyPct > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                StageOutcomeCard(
                    stage = if (state.lastStagePlayed > 0) state.lastStagePlayed else state.activeStage,
                    passed = state.lastStagePassed,
                    accuracyPct = state.lastStageAccuracyPct,
                    barPct = state.lastStageBarPct,
                    advancedToStage = state.lastAdvancedToStage,
                    clearedStages = state.clearedStages,
                    accentColor = accent
                )
            }
            if (state.lastRawRtsMs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = BilingualText("توزیع سرعت واکنش‌های این نوبت", "Reaction Time Distribution").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                NexusRtHistogramChart(
                    reactionTimesMs = state.lastRawRtsMs,
                    accentColor = accent,
                    modifier = Modifier.fillMaxWidth().height(92.dp)
                )
            }
        }

        state.lastOutcome?.adaptationSpec?.let { spec ->
            GlassBoxAdaptationCard(
                decision = spec,
                onInspect = { onGovern(AdaptationUserAction.INSPECTED) },
                onAccept = { onGovern(AdaptationUserAction.ACCEPTED) },
                onOverrideRevert = { onGovern(AdaptationUserAction.OVERRIDDEN) }
            )
        }

        StageAdvanceBar(
            stage = if (state.lastStagePlayed > 0) state.lastStagePlayed else state.activeStage,
            passed = state.lastStagePassed,
            clearedStages = state.clearedStages,
            accuracyPct = state.lastStageAccuracyPct,
            barPct = state.lastStageBarPct,
            accentColor = accent,
            onStartStage = onStartStage,
            onRepeat = onReplay,
            onDone = onDone
        )
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun StatColumn(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = NexusTheme.typography.titleLarge, color = tint)
        Text(text = label, style = NexusTheme.typography.captionLabel, color = NexusTheme.colors.inkSecondary)
    }
}
