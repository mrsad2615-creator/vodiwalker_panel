package com.hadaf.feature.brain

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.repository.CommittedSessionOutcome
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.ArenaCountdownOverlay
import com.hadaf.core.designsystem.components.ArenaFeedbackBanner
import com.hadaf.core.designsystem.components.ArenaPrecisionHeader
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.RuleSwitchBoard
import com.hadaf.core.designsystem.components.SwitchRuleUi
import com.hadaf.core.designsystem.components.VigilanceDigitStage
import com.hadaf.core.designsystem.components.VisuospatialMark
import com.hadaf.core.designsystem.components.flankerArrow
import com.hadaf.core.designsystem.components.stopSignalSquare
import com.hadaf.core.designsystem.components.visuospatialCodeFor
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
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.BrainTrialSpec
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.SwitchingRule
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.ladder.StageLadder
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
import kotlin.math.roundToInt

enum class BrainStageMode {
    OVERVIEW,
    BRIEFING,
    COUNTDOWN,
    ACTIVE_ARENA,
    POST_SESSION_TELEMETRY
}

@Immutable
data class BrainLabUiState(
    val stage: BrainStageMode = BrainStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val totalSessionCount: Int = 0,
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.BRAIN_DUAL_N_BACK,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val trials: List<BrainTrialSpec> = emptyList(),
    val lastOutcome: CommittedSessionOutcome? = null,
    val lastCleanRtsMs: List<Double> = emptyList(),
    /** The stage of this protocol's 36-stage path that is open. */
    val activeStage: Int = 1,
    val clearedStages: Int = 0,
    val lastStagePassed: Boolean? = null,
    val lastStageAccuracyPct: Int = 0,
    val lastStageBarPct: Int = 70,
    val lastStagePlayed: Int = 0,
    val lastAdvancedToStage: Int? = null
)

@HiltViewModel
class BrainLaboratoryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val internalState = MutableStateFlow(BrainLabUiState())

    val uiState: StateFlow<BrainLabUiState> = combine(
        internalState,
        repository.observeExercisesByLab(LaboratoryId.BRAIN),
        repository.observeLabSessions(LaboratoryId.BRAIN)
    ) { local, dbEx, history ->
        local.copy(
            exercises = dbEx,
            totalSessionCount = history.size,
            recentSessions = history.take(10)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrainLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    stage = BrainStageMode.BRIEFING,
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

    /** Practice-only nudge; the scored run takes its load from the open stage. */
    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    /** Opens a stage the path already allows; a locked stage is simply road not yet reached. */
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
            prepareAndCountdown(exerciseId, position.dials.load, isPractice = false)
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
                lastStagePassed = null,
                lastAdvancedToStage = null
            )
        }
        prepareAndCountdown(current.selectedExercise, StageLadder.load(target), isPractice = false)
    }

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        val load = if (isPractice) {
            (StageLadder.load(current.activeStage) - 1).coerceIn(1, 10)
        } else {
            StageLadder.load(current.activeStage)
        }
        prepareAndCountdown(current.selectedExercise, load, isPractice)
    }

    private fun prepareAndCountdown(exerciseId: ExerciseId, difficulty: Int, isPractice: Boolean) {
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val countOverride = if (isPractice) 6 else null
        val ordinal = uiState.value.totalSessionCount + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(exerciseId, difficulty, ordinal, domain)
        val generated = LaboratoryTrialGenerators.generateBrainTrials(
            exerciseId = exerciseId,
            difficultyLevel = difficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal,
            overrideTrialCount = countOverride
        )
        internalState.update {
            it.copy(
                stage = BrainStageMode.COUNTDOWN,
                selectedExercise = exerciseId,
                activeDifficulty = difficulty,
                isPracticeMode = isPractice,
                activeSeed = seed,
                trials = generated
            )
        }
    }

    fun enterActiveArenaAfterCountdown() {
        internalState.update { it.copy(stage = BrainStageMode.ACTIVE_ARENA) }
        // v16.1: the first trial of the visit is the moment home is judged on. Recorded here because
        // this is the only place that knows the countdown truly finished and the arena is on screen.
        viewModelScope.launch { repository.ux().beginSession() }
    }

    fun completeArena(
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
                startedAtEpochMs = startedEpochMs,
                durationNanos = durationNanos,
                rawObservations = observations
            )
            val rts = observations.filter { it.isCorrect }.mapNotNull { it.reactionTimeMs }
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
                    stage = BrainStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
                    lastCleanRtsMs = rts,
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
            val updated = current.lastOutcome.adaptationSpec?.applyUserGovernance(
                action = action,
                manualOverrideDifficulty = current.activeDifficulty
            )
            internalState.update {
                it.copy(lastOutcome = current.lastOutcome.copy(adaptationSpec = updated))
            }
        }
    }

    fun returnToOverview() {
        internalState.update { it.copy(stage = BrainStageMode.OVERVIEW) }
        // Leaving mid-run is a measurement too: how long a person stayed before stopping.
        viewModelScope.launch { repository.ux().onSessionAborted() }
    }
}

private fun brainQuickRule(exerciseId: ExerciseId): BilingualText = when (exerciseId) {
    ExerciseId.BRAIN_DUAL_N_BACK -> BilingualText(
        "مکان خانه روشن و نماد داخلش را با N گام قبل مقایسه کن؛ هر وقت یکسان بود دکمه مربوطه را بزن.",
        "Watch the streaming grid and tap Spatial Match or Symbol Match whenever it matches N steps back."
    )
    ExerciseId.BRAIN_INHIBITORY_CONTROL -> BilingualText(
        "رنگ واقعی جوهر کلمه (نه متن آن!) یا جهت فلش میانی را انتخاب کن؛ روی مربع قرمز ■ دست نزن!",
        "Tap the actual INK color (ignore word text!) or center arrow direction; withhold tap on ■!"
    )
    ExerciseId.BRAIN_TASK_SWITCHING -> BilingualText(
        "به قانون بالای کارت دقت کن (زوج/فرد یا مقایسه با ۵) و سریع پاسخ درست را بزن.",
        "Check the active rule badge on top (Even/Odd vs <5 / >5) and classify the number."
    )
    ExerciseId.BRAIN_SEQUENCE_SPAN -> BilingualText(
        "دنباله نمایش‌داده‌شده را به خاطر بسپار و به ترتیب خواسته‌شده وارد کن.",
        "Memorize the flashed sequence and enter it in Forward or Reverse order."
    )
    ExerciseId.BRAIN_DEDUCTIVE_RELATIONAL -> BilingualText(
        "مقدمات را دقیق بخوان و تشخیص بده آیا نتیجه پیشنهادی الزاماً از مقدمات برمی‌آید یا خیر.",
        "Read the premises carefully and judge whether the candidate conclusion necessarily follows."
    )
    ExerciseId.BRAIN_FLUID_PATTERN -> BilingualText(
        "قاعده ریاضی دنباله را کشف کن و عدد بعدی را از میان چهار گزینه انتخاب کن.",
        "Discover the progression rule and choose the next number in the sequence."
    )
    ExerciseId.BRAIN_MENTAL_ARITHMETIC -> BilingualText(
        "عبارت ریاضی چندمرحله‌ای را ذهنی حساب کن و پاسخ دقیق را انتخاب کن.",
        "Compute the multi-step expression mentally and tap the exact result."
    )
    ExerciseId.BRAIN_NBACK_UPDATING -> BilingualText(
        "هر کارت را با کارت n قدم قبل بسنج؛ شباهت ظاهری تطابق نیست، جایگاه و نماد باید یکی باشند.",
        "Compare each card with the one n steps back; similar is not a match — position and symbol must both agree."
    )
    ExerciseId.BRAIN_RULE_SHIFTING -> BilingualText(
        "قاعده ممکن است وسط کار عوض شود؛ همیشه به برچسب قاعده بالای کارت نگاه کن.",
        "The rule can change mid-run; always read the rule badge above the card."
    )
    ExerciseId.BRAIN_VIGILANCE_SUSTAINED -> BilingualText(
        "بیشتر کارت‌ها پاسخ دارند؛ فقط وقتی هدف نادر آمد دست نگه دار. خستگی نیمهٔ دوم خودش داده است.",
        "Most cards need a response; withhold only on the rare target. Second-half fatigue is itself a result."
    )
    else -> BilingualText(
        "فقط وقتی نماد «◈» همراه با یک عدد «زوج» ظاهر شد دکمه هدف را بزن!",
        "Tap Target ONLY when shape '◈' appears together with an EVEN number."
    )
}

@Composable
fun BrainLaboratoryScreen(
    onBack: () -> Unit = {},
    /**
     * Protocol the caller wants opened, from the navigation route.
     *
     * It is a string because a route argument is data from outside the type system. An unknown id is
     * ignored rather than defaulted: opening a laboratory on a protocol that no longer exists would
     * be a silent lie about which path is being walked.
     */
    protocolId: String? = null,
    viewModel: BrainLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(protocolId) {
        val target = protocolId
            ?.let { id -> ExerciseId.entries.firstOrNull { it.id == id } }
            ?: return@LaunchedEffect
        viewModel.selectExercise(target)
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
        if (state.stage == BrainStageMode.BRIEFING) {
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
        BrainStageMode.OVERVIEW -> BrainOverviewContent(
            state = state,
            onBack = onBack,
            onSelect = {
                feedback.triggerLabAction(LaboratoryId.BRAIN)
                viewModel.selectExercise(it)
            },
            onQuickStart = {
                feedback.triggerLabAction(LaboratoryId.BRAIN)
                viewModel.quickStartExercise(it)
            }
        )
        BrainStageMode.BRIEFING -> BrainBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
            stage = state.activeStage,
            clearedStages = state.clearedStages,
            onSelectStage = viewModel::selectStage,
            onDifficultyChange = viewModel::setManualDifficulty,
            onBack = viewModel::returnToOverview,
            onStartPractice = { viewModel.startArena(isPractice = true) },
            onStartFull = { viewModel.startArena(isPractice = false) }
        )
        BrainStageMode.COUNTDOWN -> ArenaCountdownOverlay(
            exerciseTitle = spec.name.resolve(lang),
            quickRule = brainQuickRule(state.selectedExercise).resolve(lang),
            accentColor = colors.accentForLab(LaboratoryId.BRAIN),
            onFinished = viewModel::enterActiveArenaAfterCountdown,
            onCancel = viewModel::returnToOverview
        )
        BrainStageMode.ACTIVE_ARENA -> BrainExecutiveArena(
            exerciseId = state.selectedExercise,
            isScored = !state.isPracticeMode,
            trials = state.trials,
            feedback = feedback,
            onAbort = viewModel::returnToOverview,
            onComplete = { sMs, dNs, obs ->
                feedback.triggerMastery()
                viewModel.completeArena(sMs, dNs, obs)
            }
        )
        BrainStageMode.POST_SESSION_TELEMETRY -> BrainTelemetryReport(
            state = state,
            onGovern = viewModel::governAdaptation,
            onStartStage = viewModel::startOfferedStage,
            onReplay = { viewModel.startArena(isPractice = false) },
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun BrainOverviewContent(
    state: BrainLabUiState,
    onBack: () -> Unit,
    onSelect: (ExerciseId) -> Unit,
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
        laboratoryId = LaboratoryId.BRAIN,
        difficultyByExerciseId = diffMap,
        totalLabSessions = state.totalSessionCount,
        meanAccuracyRatio = meanAcc,
        primaryAggregateValue = if (meanRt > 0.0) NexusFormat.ms(meanRt, lang) else "—",
        primaryAggregateLabel = BilingualText("میانه واکنش", "Median RT").resolve(lang),
        quickRuleProvider = ::brainQuickRule,
        recentRuns = recentRuns,
        onBack = onBack,
        onSelectProtocol = onSelect,
        onQuickStartProtocol = onQuickStart
    )
}

@Composable
private fun BrainBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    stage: Int,
    clearedStages: Int,
    onSelectStage: (Int) -> Unit,
    onDifficultyChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    LaboratoryBriefingDeck(
        exerciseId = exerciseId,
        difficulty = difficulty,
        ladderStage = stage,
        ladderCleared = clearedStages,
        onSelectStage = onSelectStage,
        quickRule = brainQuickRule(exerciseId),
        onDifficultyChange = onDifficultyChange,
        onBack = onBack,
        onStartPractice = onStartPractice,
        onStartFullSession = onStartFull
    )
}

@Composable
private fun BrainExecutiveArena(
    exerciseId: ExerciseId,
    trials: List<BrainTrialSpec>,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, durationNanos: Long, observations: List<RawTrialObservation>) -> Unit,
    /** Whether this run will be recorded as a measurement. */
    isScored: Boolean = true
) {
    if (trials.isEmpty()) return
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.BRAIN)
    val spec = HadafScientificCatalog.protocolFor(exerciseId)

    val startedWallMs = remember(trials) { System.currentTimeMillis() }
    val startedMonoNs = remember(trials) { SystemClock.elapsedRealtimeNanos() }
    val observations = remember(trials) { mutableStateListOf<RawTrialObservation>() }

    var index by remember(trials) { mutableIntStateOf(0) }
    var streak by remember(trials) { mutableIntStateOf(0) }
    var lastFeedback by remember(trials) { mutableStateOf<Boolean?>(null) }
    var lastRationaleNote by remember(trials) { mutableStateOf<String?>(null) }
    var onsetNs by remember(trials) { mutableLongStateOf(0L) }

    var spanRevealFinished by remember(trials) { mutableStateOf(false) }
    var spanCurrentToken by remember(trials) { mutableStateOf("") }
    var spanRevealIdx by remember(trials) { mutableIntStateOf(0) }
    val spanUserBuffer = remember(trials) { mutableStateListOf<String>() }

    var nBackPickedSpatial by remember(trials) { mutableStateOf(false) }
    var nBackPickedSymbol by remember(trials) { mutableStateOf(false) }
    var nBackTimerFraction by remember(trials) { mutableFloatStateOf(1f) }
    var nBackFirstTapNs by remember(trials) { mutableStateOf<Long?>(null) }

    val currentTrial = trials[index.coerceAtMost(trials.lastIndex)]

    fun commitObservationAndAdvance(
        responseNs: Long?,
        isSignal: Boolean,
        respondedSignal: Boolean,
        isCorrect: Boolean,
        conditionTag: String,
        setSize: Int = 4,
        recordFeedback: Boolean = true,
        rationaleText: String? = null
    ) {
        if (onsetNs == 0L) return
        val capturedOnset = onsetNs
        onsetNs = 0L
        if (recordFeedback) {
            lastRationaleNote = rationaleText
            if (isCorrect) {
                streak++
                lastFeedback = true
                feedback.triggerLabAction(LaboratoryId.BRAIN)
            } else {
                streak = 0
                lastFeedback = false
                feedback.triggerCognitiveError()
            }
        }

        observations.add(
            RawTrialObservation(
                trialIndex = index,
                stimulusOnsetNanos = capturedOnset,
                responseTimestampNanos = responseNs,
                isSignalTrial = isSignal,
                userRespondedSignal = respondedSignal,
                isCorrect = isCorrect,
                conditionTag = conditionTag,
                setSize = setSize
            )
        )

        if (index + 1 >= trials.size) {
            onComplete(
                startedWallMs,
                SystemClock.elapsedRealtimeNanos() - startedMonoNs,
                observations.toList()
            )
        } else {
            index++
        }
    }

    LaunchedEffect(index) {
        spanUserBuffer.clear()
        spanRevealFinished = false
        spanRevealIdx = 0
        nBackPickedSpatial = false
        nBackPickedSymbol = false
        nBackTimerFraction = 1f
        nBackFirstTapNs = null
        onsetNs = 0L

        if (currentTrial is BrainTrialSpec.SequenceSpanTrial) {
            for ((i, token) in currentTrial.sequenceItems.withIndex()) {
                spanRevealIdx = i + 1
                spanCurrentToken = token
                delay(currentTrial.presentationDurationMs.coerceIn(450L, 850L))
                spanCurrentToken = ""
                delay(120L)
            }
            spanRevealFinished = true
        }

        withFrameNanos { frameNs ->
            onsetNs = frameNs
        }

        if (currentTrial is BrainTrialSpec.DualNBackStep) {
            val isEncodingOnly = index < currentTrial.nLevel
            val stepMs = if (isEncodingOnly) 1_750L else currentTrial.presentationDurationMs.coerceIn(2_200L, 3_200L)
            val startStepMs = SystemClock.elapsedRealtime()
            while (true) {
                val elapsed = SystemClock.elapsedRealtime() - startStepMs
                nBackTimerFraction = (1f - elapsed.toFloat() / stepMs.toFloat()).coerceIn(0f, 1f)
                if (elapsed >= stepMs) break
                delay(32L)
            }
            if (onsetNs > 0L) {
                if (isEncodingOnly) {
                    commitObservationAndAdvance(
                        responseNs = null,
                        isSignal = false,
                        respondedSignal = false,
                        isCorrect = true,
                        conditionTag = "NBACK_ENCODE",
                        setSize = currentTrial.nLevel + 2,
                        recordFeedback = false
                    )
                } else {
                    val ok = (nBackPickedSpatial == currentTrial.isSpatialMatch) &&
                        (nBackPickedSymbol == currentTrial.isSymbolMatch)
                    val anySignal = currentTrial.isSpatialMatch || currentTrial.isSymbolMatch
                    val anyResp = nBackPickedSpatial || nBackPickedSymbol
                    commitObservationAndAdvance(
                        responseNs = nBackFirstTapNs,
                        isSignal = anySignal,
                        respondedSignal = anyResp,
                        isCorrect = ok,
                        conditionTag = "NBACK_${currentTrial.nLevel}",
                        setSize = currentTrial.nLevel + 2
                    )
                }
            }
        }

        if (currentTrial is BrainTrialSpec.InhibitoryFlankerTrial && currentTrial.isNoGoStopTrial) {
            delay(1_450L)
            if (onsetNs > 0L) {
                commitObservationAndAdvance(
                    responseNs = null,
                    isSignal = false,
                    respondedSignal = false,
                    isCorrect = true,
                    conditionTag = "NO_GO_WITHHELD"
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ArenaPrecisionHeader(
                labTitle = LaboratoryId.BRAIN.title.resolve(lang),
                exerciseName = spec.name.resolve(lang),
                progressLabel = "${NexusFormat.int(index + 1, lang)} / ${NexusFormat.int(trials.size, lang)}",
                accentColor = accent,
                onAbort = onAbort,
                progressFraction = (index + 1).toFloat() / trials.size.toFloat(),
                isScored = isScored
            )
            ArenaFeedbackBanner(
                lastWasCorrect = lastFeedback,
                streakCount = streak
            )
            if (!lastRationaleNote.isNullOrBlank() && lastFeedback == false) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.errorCrimson.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = lastRationaleNote.orEmpty(),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                }
            }
        }

        when (val t = currentTrial) {
            is BrainTrialSpec.DualNBackStep -> {
                val isEncoding = index < t.nLevel
                val spatialAccent = colors.accentForLab(LaboratoryId.VISION)
                val symbolAccent = colors.accentForLab(LaboratoryId.READ)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    NexusSpecularCard(accentBorderOverride = accent) {
                        Text(
                            text = if (isEncoding) {
                                BilingualText(
                                    "به خاطر بسپار (مقایسه با ${NexusFormat.int(t.nLevel, lang)} گام قبل)",
                                    "Memorize (${t.nLevel}-Back)"
                                ).resolve(lang)
                            } else {
                                BilingualText(
                                    "آیا با ${NexusFormat.int(t.nLevel, lang)} گام قبل یکی است؟",
                                    "Matches ${t.nLevel} steps ago?"
                                ).resolve(lang)
                            },
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceRecessed)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(nBackTimerFraction)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))

                        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (r in 0 until 3) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        for (c in 0 until 3) {
                                            val cellIdx = r * 3 + c
                                            val active = cellIdx == t.gridPosition
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(74.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        if (active) accent.copy(alpha = 0.24f) else colors.surfaceRecessed
                                                    )
                                                    .border(
                                                        width = if (active) 2.2.dp else 1.dp,
                                                        color = if (active) accent else colors.metallicBorder,
                                                        shape = RoundedCornerShape(14.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (active) {
                                                    val markCode = visuospatialCodeFor(t.symbolGlyph)
                                                    if (markCode >= 0) {
                                                        VisuospatialMark(
                                                            code = markCode,
                                                            tint = colors.inkPrimary,
                                                            size = 34.dp
                                                        )
                                                    } else {
                                                        Text(
                                                            text = t.symbolGlyph,
                                                            style = NexusTheme.typography.editorialDisplay,
                                                            color = colors.inkPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isEncoding) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NexusActionButton(
                                text = BilingualText("مکان یکسان", "Position Match").resolve(lang),
                                leadingGlyph = if (nBackPickedSpatial) NexusGlyph.CHECK else NexusGlyph.TARGET_CROSSHAIR,
                                outlined = !nBackPickedSpatial,
                                accentColor = spatialAccent,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (nBackFirstTapNs == null) nBackFirstTapNs = SystemClock.elapsedRealtimeNanos()
                                    nBackPickedSpatial = !nBackPickedSpatial
                                }
                            )
                            NexusActionButton(
                                text = BilingualText("نماد یکسان", "Symbol Match").resolve(lang),
                                leadingGlyph = if (nBackPickedSymbol) NexusGlyph.CHECK else NexusGlyph.SYMBOL_SPARK,
                                outlined = !nBackPickedSymbol,
                                accentColor = symbolAccent,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (nBackFirstTapNs == null) nBackFirstTapNs = SystemClock.elapsedRealtimeNanos()
                                    nBackPickedSymbol = !nBackPickedSymbol
                                }
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(48.dp))
                    }
                }
            }

            is BrainTrialSpec.StroopColorTrial -> {
                val paletteColors = if (colors.isDark) {
                    listOf(
                        NexusPalette.StroopRed,
                        NexusPalette.StroopBlue,
                        NexusPalette.StroopGreen,
                        NexusPalette.StroopYellow
                    )
                } else {
                    listOf(
                        Color(0xFFC22B3B),
                        Color(0xFF1E5CB8),
                        Color(0xFF1A7A4C),
                        Color(0xFFB57B00)
                    )
                }
                val colorNames = listOf(
                    BilingualText("قرمز", "Red"),
                    BilingualText("آبی", "Blue"),
                    BilingualText("سبز", "Green"),
                    BilingualText("زرد", "Yellow")
                )

                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText(
                            "«رنگ واقعی نوشته» را انتخاب کن، نه معنی کلمه را!",
                            "Tap the INK COLOR, ignore what the word says!"
                        ).resolve(lang),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(28.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(116.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, colors.metallicBorder, RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        // A neutral ring, never the ink colour: nothing but the word may cue the answer.
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = colors.metallicBorder,
                                radius = size.minDimension * 0.44f,
                                center = center,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        }
                        Text(
                            text = t.wordLabel.resolve(lang),
                            style = NexusTheme.typography.editorialDisplay,
                            color = paletteColors[t.inkColorIndex % paletteColors.size]
                        )
                    }
                }

                // The keys name the colours in neutral ink and carry the colour only as a
                // swatch: a coloured label would add a second Stroop conflict of its own.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0 to 1, 2 to 3).forEach { (i1, i2) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(i1, i2).forEach { cIdx ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceElevated)
                                        .border(1.dp, paletteColors[cIdx].copy(alpha = 0.50f), RoundedCornerShape(14.dp))
                                        .clickable(role = Role.Button) {
                                            val ok = cIdx == t.inkColorIndex
                                            commitObservationAndAdvance(
                                                responseNs = SystemClock.elapsedRealtimeNanos(),
                                                isSignal = true,
                                                respondedSignal = ok,
                                                isCorrect = ok,
                                                conditionTag = if (t.isCongruent) "CONGRUENT" else "INCONGRUENT"
                                            )
                                        }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(paletteColors[cIdx])
                                    )
                                    Text(
                                        text = colorNames[cIdx].resolve(lang),
                                        style = NexusTheme.typography.titleMedium,
                                        color = colors.inkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is BrainTrialSpec.InhibitoryFlankerTrial -> {
                NexusSpecularCard(accentBorderOverride = if (t.isNoGoStopTrial) colors.errorCrimson else accent) {
                    Text(
                        text = if (t.isNoGoStopTrial) {
                            BilingualText("ایست! روی هیچ دکمه‌ای نزن! (■)", "STOP! Do NOT tap on ■!").resolve(lang)
                        } else {
                            BilingualText("جهت فلش «وسطی» را بزن:", "Tap the direction of the CENTER arrow:").resolve(lang)
                        },
                        style = NexusTheme.typography.bodyPrimary,
                        color = if (t.isNoGoStopTrial) colors.errorCrimson else colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(26.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(96.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surfaceRecessed),
                            contentAlignment = Alignment.Center
                        ) {
                            val arrows = t.stimulusString.mapNotNull { ch ->
                                when (ch) {
                                    '←' -> false
                                    '→' -> true
                                    else -> null
                                }
                            }
                            if (t.isNoGoStopTrial || arrows.size < 3) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    stopSignalSquare(
                                        centre = center,
                                        sidePx = size.minDimension * 0.46f,
                                        tint = colors.errorCrimson,
                                        ringTint = colors.errorCrimson.copy(alpha = 0.34f)
                                    )
                                }
                            } else {
                                // All arrows carry identical weight: the centre one is the target
                                // by instruction, never by salience.
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val arm = (size.width * 0.58f) / arrows.size
                                    val gap = arm * 0.22f
                                    val span = arm * arrows.size + gap * (arrows.size - 1)
                                    var cx = (size.width - span) * 0.5f + arm * 0.5f
                                    arrows.forEach { pointsLeft ->
                                        flankerArrow(
                                            centre = Offset(cx, size.height * 0.54f),
                                            armLengthPx = arm * 0.86f,
                                            pointsLeft = pointsLeft,
                                            tint = colors.inkPrimary,
                                            strokeWidth = size.height * 0.058f
                                        )
                                        cx += arm + gap
                                    }
                                }
                            }
                        }
                    }
                }

                SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NexusActionButton(
                            text = BilingualText("← چپ", "← Left").resolve(lang),
                            accentColor = accent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val tag = if (t.isNoGoStopTrial) "NO_GO_COMMISSION" else if (t.isCongruent) "CONGRUENT" else "INCONGRUENT"
                                commitObservationAndAdvance(
                                    SystemClock.elapsedRealtimeNanos(),
                                    !t.isNoGoStopTrial,
                                    true,
                                    !t.isNoGoStopTrial && t.expectedDirectionLeft == true,
                                    tag
                                )
                            }
                        )
                        NexusActionButton(
                            text = BilingualText("راست →", "Right →").resolve(lang),
                            accentColor = accent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val tag = if (t.isNoGoStopTrial) "NO_GO_COMMISSION" else if (t.isCongruent) "CONGRUENT" else "INCONGRUENT"
                                commitObservationAndAdvance(
                                    SystemClock.elapsedRealtimeNanos(),
                                    !t.isNoGoStopTrial,
                                    true,
                                    !t.isNoGoStopTrial && t.expectedDirectionLeft == false,
                                    tag
                                )
                            }
                        )
                    }
                }
            }

            is BrainTrialSpec.TaskSwitchingTrial -> {
                val ruleAccent = if (t.activeRule == SwitchingRule.PARITY) {
                    colors.accentForLab(LaboratoryId.VISION)
                } else {
                    colors.accentForLab(LaboratoryId.READ)
                }
                RuleSwitchBoard(
                    rules = SwitchingRule.entries.map { rule ->
                        SwitchRuleUi(
                            id = rule.name,
                            label = rule.cueLabel.resolve(lang),
                            leftChoice = rule.leftButton.resolve(lang),
                            rightChoice = rule.rightButton.resolve(lang),
                            accentColor = if (rule == SwitchingRule.PARITY) {
                                colors.accentForLab(LaboratoryId.VISION)
                            } else {
                                colors.accentForLab(LaboratoryId.READ)
                            }
                        )
                    },
                    activeRuleId = t.activeRule.name,
                    stimulus = NexusFormat.int(t.digitValue, lang),
                    language = lang
                )

                SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NexusActionButton(
                            text = t.activeRule.leftButton.resolve(lang),
                            accentColor = ruleAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, true, t.expectedLeftChoice, t.conditionTag)
                            }
                        )
                        NexusActionButton(
                            text = t.activeRule.rightButton.resolve(lang),
                            outlined = true,
                            accentColor = ruleAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, true, !t.expectedLeftChoice, t.conditionTag)
                            }
                        )
                    }
                }
            }

            is BrainTrialSpec.SequenceSpanTrial -> {
                val keypad = remember(t) { (t.sequenceItems + listOf("2", "5", "8", "Δ", "Ω")).distinct().take(8) }
                NexusSpecularCard(accentBorderOverride = accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (!spanRevealFinished) {
                                BilingualText(
                                    "به خاطر بسپار (${NexusFormat.int(spanRevealIdx, lang)}/${NexusFormat.int(t.sequenceItems.size, lang)})",
                                    "Memorize ($spanRevealIdx/${t.sequenceItems.size})"
                                ).resolve(lang)
                            } else if (t.reverseRequired) {
                                BilingualText("به ترتیب «برعکس» وارد کن", "Enter in REVERSE order").resolve(lang)
                            } else {
                                BilingualText("به همان ترتیب وارد کن", "Enter in SAME order").resolve(lang)
                            },
                            style = NexusTheme.typography.titleMedium,
                            color = if (t.reverseRequired && spanRevealFinished) colors.prestigeGold else colors.inkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (spanRevealFinished && spanUserBuffer.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceRecessed)
                                    .border(1.dp, colors.prestigeGold.copy(alpha = 0.45f), CircleShape)
                                    .clickable(role = Role.Button) { spanUserBuffer.removeAt(spanUserBuffer.lastIndex) }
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

                    Spacer(modifier = Modifier.height(20.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(94.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceRecessed),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!spanRevealFinished) {
                            Text(
                                text = NexusFormat.digits(spanCurrentToken, lang),
                                style = NexusTheme.typography.editorialDisplay,
                                color = accent
                            )
                        } else {
                            SpatialLtrContainer {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (slot in 0 until t.expectedRecall.size) {
                                        val entered = spanUserBuffer.getOrNull(slot)
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 36.dp, minHeight = 44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (entered != null) accent.copy(alpha = 0.22f) else colors.surfaceElevated)
                                                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (entered != null) NexusFormat.digits(entered, lang) else "•",
                                                style = NexusTheme.typography.titleMedium,
                                                color = colors.inkPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        keypad.chunked(4).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { tok ->
                                    NexusActionButton(
                                        text = NexusFormat.digits(tok, lang),
                                        outlined = true,
                                        enabled = spanRevealFinished,
                                        accentColor = accent,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            spanUserBuffer.add(tok)
                                            if (spanUserBuffer.size >= t.expectedRecall.size) {
                                                val ok = spanUserBuffer.toList() == t.expectedRecall
                                                commitObservationAndAdvance(
                                                    SystemClock.elapsedRealtimeNanos(),
                                                    true,
                                                    ok,
                                                    ok,
                                                    "SPAN_${t.expectedRecall.size}",
                                                    setSize = t.expectedRecall.size
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is BrainTrialSpec.DeductiveSyllogismTrial -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText("مقدمات منطقی:", "Premises:").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = t.premises.resolve(lang),
                        style = NexusTheme.typography.bodyReading,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, colors.prestigeGold.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = t.candidateConclusion.resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.prestigeGold
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = BilingualText("استنتاج معتبر", "Valid Deduction").resolve(lang),
                        leadingGlyph = NexusGlyph.CHECK,
                        accentColor = colors.verifiedMint,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            commitObservationAndAdvance(
                                responseNs = SystemClock.elapsedRealtimeNanos(),
                                isSignal = t.isValidConclusion,
                                respondedSignal = true,
                                isCorrect = t.isValidConclusion,
                                conditionTag = "SYLLOGISM",
                                rationaleText = t.rationale.resolve(lang)
                            )
                        }
                    )
                    NexusActionButton(
                        text = BilingualText("نامعتبر", "Invalid").resolve(lang),
                        leadingGlyph = NexusGlyph.CLOSE,
                        outlined = true,
                        accentColor = colors.errorCrimson,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            commitObservationAndAdvance(
                                responseNs = SystemClock.elapsedRealtimeNanos(),
                                isSignal = t.isValidConclusion,
                                respondedSignal = false,
                                isCorrect = !t.isValidConclusion,
                                conditionTag = "SYLLOGISM",
                                rationaleText = t.rationale.resolve(lang)
                            )
                        }
                    )
                }
            }

            is BrainTrialSpec.FluidPatternTrial -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText("عدد بعدی دنباله چیست؟", "Find the next number:").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceRecessed)
                                .padding(vertical = 20.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = NexusFormat.digits(t.sequencePrompt, lang),
                                style = NexusTheme.typography.titleLarge,
                                color = colors.inkPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        t.options.chunked(2).forEachIndexed { rIdx, pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEachIndexed { cIdx, opt ->
                                    val idxChoice = rIdx * 2 + cIdx
                                    NexusActionButton(
                                        text = NexusFormat.digits(opt, lang),
                                        outlined = true,
                                        accentColor = accent,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val ok = idxChoice == t.correctOptionIndex
                                            commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, ok, ok, "PATTERN")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is BrainTrialSpec.MentalArithmeticTrial -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText("حاصل عبارت زیر را ذهنی حساب کن:", "Solve mentally:").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceRecessed)
                                .padding(vertical = 22.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = NexusFormat.digits(t.chainedExpression, lang),
                                style = NexusTheme.typography.editorialDisplay,
                                color = colors.inkPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        t.options.chunked(2).forEachIndexed { rIdx, pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEachIndexed { cIdx, opt ->
                                    val idxChoice = rIdx * 2 + cIdx
                                    NexusActionButton(
                                        text = NexusFormat.int(opt, lang),
                                        outlined = true,
                                        accentColor = accent,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val ok = idxChoice == t.correctOptionIndex
                                            commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, ok, ok, "ARITHMETIC")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is BrainTrialSpec.DualVigilanceTrial -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText(
                            "فقط وقتی نماد «◈» با عدد «زوج» هم‌زمان آمد دکمه سبز را بزن!",
                            "Tap Target ONLY when '◈' appears with an EVEN number!"
                        ).resolve(lang),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    // The trial clock is the trial: the digit owns the first ~22 % of the interval
                    // (the SART's 250 ms of 1150 ms), then the encircled-X mask takes over.
                    val clock = remember(t) { Animatable(0f) }
                    LaunchedEffect(t) {
                        clock.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = t.presentationDurationMs.toInt().coerceIn(600, 2400),
                                easing = LinearEasing
                            )
                        )
                    }
                    VigilanceDigitStage(
                        shapeCode = t.upperShapeCode,
                        digitValue = t.lowerNumber,
                        progress = clock.value,
                        masked = clock.value > 0.22f,
                        // Never tint the stage by target status: a green frame on target trials
                        // would answer the trial before the participant does.
                        accentColor = accent,
                        language = lang
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = BilingualText("هدف است", "Target").resolve(lang),
                        leadingGlyph = NexusGlyph.CHECK,
                        accentColor = colors.verifiedMint,
                        modifier = Modifier.weight(1f),
                        onClick = { commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isCriticalTarget, true, t.isCriticalTarget, "VIGILANCE") }
                    )
                    NexusActionButton(
                        text = BilingualText("رد شدن", "Non-Target").resolve(lang),
                        outlined = true,
                        accentColor = colors.inkSecondary,
                        modifier = Modifier.weight(1f),
                        onClick = { commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isCriticalTarget, false, !t.isCriticalTarget, "VIGILANCE") }
                    )
                }
            }
        }
    }
}

@Composable
private fun BrainTelemetryReport(
    state: BrainLabUiState,
    onGovern: (AdaptationUserAction) -> Unit,
    onStartStage: (Int) -> Unit,
    onReplay: () -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.BRAIN)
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
                text = BilingualText("نتیجه تمرین تمرکز و حافظه", "Brain Session Complete").resolve(lang),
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
                    BrainStatColumn(
                        label = BilingualText("دقت کل", "Accuracy").resolve(lang),
                        value = NexusFormat.percent(summary.accuracy, lang),
                        tint = colors.verifiedMint
                    )
                    BrainStatColumn(
                        label = BilingualText("سرعت واکنش", "Median Speed").resolve(lang),
                        value = NexusFormat.ms(summary.medianRtMs, lang),
                        tint = accent
                    )
                    BrainStatColumn(
                        label = BilingualText("شاخص کارایی", "Efficiency").resolve(lang),
                        value = NexusFormat.ms(summary.inverseEfficiencyScoreMs, lang),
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
            if (state.lastCleanRtsMs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = BilingualText("توزیع سرعت پاسخ‌ها", "Response Speed Distribution").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                NexusRtHistogramChart(
                    reactionTimesMs = state.lastCleanRtsMs,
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
private fun BrainStatColumn(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = NexusTheme.typography.titleLarge, color = tint)
        Text(text = label, style = NexusTheme.typography.captionLabel, color = NexusTheme.colors.inkSecondary)
    }
}
