package com.hadaf.feature.read

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.repository.CommittedSessionOutcome
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.ArenaPrecisionHeader
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.LaboratoryBriefingDeck
import com.hadaf.core.designsystem.components.StageAdvanceBar
import com.hadaf.core.designsystem.components.StageOutcomeCard
import com.hadaf.core.designsystem.components.LaboratoryProtocolDeck
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.PsychometricQuestionOptionCard
import com.hadaf.core.designsystem.components.QuestionOptionVisualState
import com.hadaf.core.designsystem.components.RecentLabRunUi
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.ReadingExerciseSessionSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.quality.SessionQuality
import com.hadaf.domain.psychometrics.reading.ReadingPsychometricsEngine
import com.hadaf.domain.psychometrics.reading.ReadingValidityStatus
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

enum class ReadStageMode {
    OVERVIEW,
    BRIEFING,
    ACTIVE_READING_ARENA,
    POST_SESSION_TELEMETRY
}

@Immutable
data class ReadLabUiState(
    val stage: ReadStageMode = ReadStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val totalSessionCount: Int = 0,
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.READ_PACED_CONTROLLED,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val activeSessionSpec: ReadingExerciseSessionSpec? = null,
    val lastOutcome: CommittedSessionOutcome? = null,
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
class ReadLaboratoryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val internalState = MutableStateFlow(ReadLabUiState())

    val uiState: StateFlow<ReadLabUiState> = combine(
        internalState,
        repository.observeExercisesByLab(LaboratoryId.READ),
        repository.observeLabSessions(LaboratoryId.READ)
    ) { local, dbEx, history ->
        local.copy(
            exercises = dbEx,
            totalSessionCount = history.size,
            recentSessions = history.take(10)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReadLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    stage = ReadStageMode.BRIEFING,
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

    /** Practice-only nudge; the scored passage takes its load from the open stage. */
    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    /** Opens a stage the path already allows; locked stages are road not yet reached. */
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

    fun quickStartExercise(exerciseId: ExerciseId, language: AppLanguage) {
        viewModelScope.launch {
            val position = repository.ladderPosition(exerciseId)
            internalState.update {
                it.copy(
                    selectedExercise = exerciseId,
                    activeStage = position.stage,
                    clearedStages = position.clearedStages
                )
            }
            launchReadingSession(exerciseId, position.dials.load, language, isPractice = false)
        }
    }

    /** Starts the stage the finish screen offered, re-checking the unlock against fresh state. */
    fun startOfferedStage(stage: Int, language: AppLanguage) {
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
        launchReadingSession(current.selectedExercise, StageLadder.load(target), language, isPractice = false)
    }

    fun startReadingArena(language: AppLanguage, isPractice: Boolean) {
        val current = internalState.value
        val load = if (isPractice) {
            (StageLadder.load(current.activeStage) - 1).coerceIn(1, 10)
        } else {
            StageLadder.load(current.activeStage)
        }
        launchReadingSession(current.selectedExercise, load, language, isPractice)
    }

    private fun launchReadingSession(
        exerciseId: ExerciseId,
        difficulty: Int,
        language: AppLanguage,
        isPractice: Boolean
    ) {
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = uiState.value.totalSessionCount + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(exerciseId, difficulty, ordinal, domain)
        val sessionSpec = LaboratoryTrialGenerators.generateReadingSession(
            exerciseId = exerciseId,
            language = language,
            difficultyLevel = difficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal
        )
        internalState.update {
            it.copy(
                stage = ReadStageMode.ACTIVE_READING_ARENA,
                selectedExercise = exerciseId,
                activeDifficulty = difficulty,
                isPracticeMode = isPractice,
                activeSeed = seed,
                activeSessionSpec = sessionSpec
            )
        }
        // The first trial of the visit is the moment home is judged on.
        viewModelScope.launch { repository.ux().beginSession() }
    }

    fun finishReadingSession(
        language: AppLanguage,
        startedEpochMs: Long,
        readingDurationNanos: Long,
        questionOutcomes: List<Boolean>,
        recallResponse: String
    ) {
        val current = internalState.value
        val sessionSpec = current.activeSessionSpec ?: return
        viewModelScope.launch {
            val outcome = repository.recordReadingSession(
                exerciseId = current.selectedExercise,
                difficultyLevel = current.activeDifficulty,
                language = language,
                seedDomain = if (current.isPracticeMode) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING,
                deterministicSeed = current.activeSeed,
                isPractice = current.isPracticeMode,
                startedAtEpochMs = startedEpochMs,
                readingDurationNanos = readingDurationNanos,
                passageText = sessionSpec.passage.bodyText,
                questionOutcomes = questionOutcomes,
                recallKeywordsExpected = sessionSpec.passage.recallKeywords,
                recallUserResponse = recallResponse
            )
            val barPct = StageLadder.passBar(current.activeStage)
            val accuracyPct = (outcome.metric.accuracy * 100.0).roundToInt().coerceIn(0, 100)
            // A run where most responses were premature, or where the person got faster while
            // getting worse, is saved and shown — but it is not a measurement of ability and does
            // not move the path.
            // Reading comprehension times the passage, not each question, so there is no
            // per-trial clock to judge. SessionQuality.gate returns its documented neutral report
            // when the evidence is untimed, and a protocol without a trial clock is not punished
            // for not having one.
            val quality = SessionQuality.gate(emptyList())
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
                    stage = ReadStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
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
        internalState.update { it.copy(stage = ReadStageMode.OVERVIEW) }
        // Leaving mid-run is a measurement too: how long a person stayed before stopping.
        viewModelScope.launch { repository.ux().onSessionAborted() }
    }
}

private fun readQuickRule(exerciseId: ExerciseId): BilingualText = when (exerciseId) {
    ExerciseId.READ_PACED_CONTROLLED -> BilingualText(
        "چشمت را همراه با هایلایت روشن حرکت بده و پس از پایان متن به پرسش‌ها پاسخ بده.",
        "Follow the moving word spotlight smoothly without re-reading, then answer comprehension questions."
    )
    ExerciseId.READ_DEEP_COMPREHENSION -> BilingualText(
        "متن را با تمرکز عمیق بخوان و به پرسش‌های استنباطی و تحلیلی پاسخ بده.",
        "Read carefully for deep inference and analytical comprehension."
    )
    ExerciseId.READ_IMMEDIATE_DELAYED_RECALL -> BilingualText(
        "متن را بخوان، چند ثانیه صبر کن، سپس کلیدواژه‌های اصلی را به خاطر بیاور.",
        "Read the passage, hold it across a brief pause, then recall key terms."
    )
    ExerciseId.READ_DISTRACTOR_RESILIENT -> BilingualText(
        "بی‌توجه به نویزهای حاشیه‌ای، تمرکزت را روی متن اصلی حفظ کن.",
        "Maintain reading focus while ignoring peripheral visual distractors."
    )
    ExerciseId.READ_RSVP_ORP -> BilingualText(
        "تندخوانی تک‌واژه‌ای: نگاهت را روی نشانه وسط ثابت نگه دار؛ واژه‌ها یکی‌یکی نمایش داده می‌شوند!",
        "Single-word rapid stream: fixate on the focal letter as words stream automatically."
    )
    ExerciseId.READ_ADAPTIVE_PACE -> BilingualText(
        "سرعت حرکت متن را در حین مطالعه با دکمه‌های + و − مطابق توانت تنظیم کن.",
        "Adjust live pacing speed with + and − while keeping full comprehension."
    )
    ExerciseId.READ_PREDICTION_CLOZE -> BilingualText(
        "واژهٔ حذف‌شده را از بافت جمله حدس بزن؛ سرعت مهم است، اما حدس سریع بی‌دقت امتیاز ندارد.",
        "Infer the missing word from the sentence's context; speed matters, but a fast careless guess earns nothing."
    )
    ExerciseId.READ_ARGUMENT_MAPPING -> BilingualText(
        "ادعا را از شاهد جدا کن و رابطه را بگو: پشتیبان، رقیب، یا بی‌ربط. تکرارِ ادعا پشتیبانی نیست.",
        "Separate the claim from its evidence and name the relation: supporting, competing, or unrelated. Restatement is not support."
    )
    ExerciseId.READ_SPEED_COMPREHENSION -> BilingualText(
        "متن با سقف زمانی نمایش داده می‌شود؛ نرخ مؤثر از سرعت × درک می‌آید، نه از پریدن روی سؤال‌ها.",
        "The passage runs under a time cap; the effective rate comes from speed × comprehension, not from skipping to the questions."
    )
    else -> BilingualText(
        "سنجش ماندگاری مطالب در حافظه پس از مطالعه متمرکز.",
        "Test lasting retention of key ideas and relationships."
    )
}

@Composable
fun ReadLaboratoryScreen(
    onBack: () -> Unit = {},
    /**
     * Protocol the caller wants opened, from the navigation route.
     *
     * It is a string because a route argument is data from outside the type system. An unknown id is
     * ignored rather than defaulted: opening a laboratory on a protocol that no longer exists would
     * be a silent lie about which path is being walked.
     */
    protocolId: String? = null,
    viewModel: ReadLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(protocolId) {
        val target = protocolId
            ?.let { id -> ExerciseId.entries.firstOrNull { it.id == id } }
            ?: return@LaunchedEffect
        viewModel.selectExercise(target)
    }
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    // The path speaks when a stage is met and when it is judged; a gate is heavier than a step.
    LaunchedEffect(state.stage, state.activeStage) {
        if (state.stage == ReadStageMode.BRIEFING) {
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
        ReadStageMode.OVERVIEW -> ReadOverviewContent(
            state = state,
            onBack = onBack,
            onSelect = {
                feedback.triggerLabAction(LaboratoryId.READ)
                viewModel.selectExercise(it)
            },
            onQuickStart = {
                feedback.triggerLabAction(LaboratoryId.READ)
                viewModel.quickStartExercise(it, lang)
            }
        )
        ReadStageMode.BRIEFING -> ReadBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
            ladderStage = state.activeStage,
            ladderCleared = state.clearedStages,
            onSelectStage = viewModel::selectStage,
            onDifficultyChange = viewModel::setManualDifficulty,
            onBack = viewModel::returnToOverview,
            onStartPractice = { viewModel.startReadingArena(lang, isPractice = true) },
            onStartFull = { viewModel.startReadingArena(lang, isPractice = false) }
        )
        ReadStageMode.ACTIVE_READING_ARENA -> {
            val spec = state.activeSessionSpec
            if (spec != null) {
                ReadChronometricArena(
                    sessionSpec = spec,
                    isScored = !state.isPracticeMode,
                    feedback = feedback,
                    onAbort = viewModel::returnToOverview,
                    onComplete = { startMs, readNs, qOutcomes, recallText ->
                        feedback.triggerMastery()
                        viewModel.finishReadingSession(lang, startMs, readNs, qOutcomes, recallText)
                    }
                )
            }
        }
        ReadStageMode.POST_SESSION_TELEMETRY -> ReadTelemetryReport(
            state = state,
            onGovern = viewModel::governAdaptation,
            onStartStage = { stage -> viewModel.startOfferedStage(stage, lang) },
            onReplay = { viewModel.startReadingArena(lang, isPractice = false) },
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun ReadOverviewContent(
    state: ReadLabUiState,
    onBack: () -> Unit,
    onSelect: (ExerciseId) -> Unit,
    onQuickStart: (ExerciseId) -> Unit
) {
    val lang = NexusTheme.language
    val diffMap = remember(state.exercises) {
        state.exercises.associate { it.exerciseId to it.currentDifficultyLevel }
    }
    val meanAcc = state.recentSessions.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    val peakErr = state.recentSessions.mapNotNull { it.metric?.effectiveReadingRate }.maxOrNull() ?: 0.0
    val recentRuns = state.recentSessions.map { rel ->
        RecentLabRunUi(
            sessionId = rel.session.sessionId,
            protocolTitle = NexusFormat.exerciseTitle(rel.session.exerciseId, lang),
            trailingMetricSummary = "${NexusFormat.wpm(rel.metric?.effectiveReadingRate ?: 0.0, lang)} • ${NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang)}"
        )
    }

    LaboratoryProtocolDeck(
        laboratoryId = LaboratoryId.READ,
        difficultyByExerciseId = diffMap,
        totalLabSessions = state.totalSessionCount,
        meanAccuracyRatio = meanAcc,
        primaryAggregateValue = if (peakErr > 0.0) NexusFormat.int(peakErr.toInt(), lang) else "—",
        primaryAggregateLabel = BilingualText("اوج تندخوانی مؤثر", "Peak ERR").resolve(lang),
        quickRuleProvider = ::readQuickRule,
        recentRuns = recentRuns,
        onBack = onBack,
        onSelectProtocol = onSelect,
        onQuickStartProtocol = onQuickStart
    )
}

@Composable
private fun ReadBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    ladderStage: Int,
    ladderCleared: Int,
    onSelectStage: (Int) -> Unit,
    onDifficultyChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    LaboratoryBriefingDeck(
        exerciseId = exerciseId,
        difficulty = difficulty,
        ladderStage = ladderStage,
        ladderCleared = ladderCleared,
        onSelectStage = onSelectStage,
        quickRule = readQuickRule(exerciseId),
        onDifficultyChange = onDifficultyChange,
        onBack = onBack,
        onStartPractice = onStartPractice,
        onStartFullSession = onStartFull
    )
}

@Composable
private fun ReadChronometricArena(
    sessionSpec: ReadingExerciseSessionSpec,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, readingDurationNanos: Long, questionOutcomes: List<Boolean>, recallText: String) -> Unit,
    /** Whether this run will be recorded as a measurement. */
    isScored: Boolean = true
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.READ)
    val protocol = HadafScientificCatalog.protocolFor(sessionSpec.exerciseId)

    val startedWallMs = remember(sessionSpec) { System.currentTimeMillis() }
    val readingStartNanos = remember(sessionSpec) { SystemClock.elapsedRealtimeNanos() }
    var capturedReadingNanos by remember(sessionSpec) { mutableLongStateOf(0L) }

    var phase by remember(sessionSpec) { mutableStateOf("READING") }
    var isPaused by remember(sessionSpec) { mutableStateOf(false) }
    var liveWpm by remember(sessionSpec) { mutableIntStateOf(sessionSpec.calibratedTargetWpm) }
    var rsvpIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    var spotlightWordIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    var distractorTick by remember(sessionSpec) { mutableIntStateOf(0) }
    var delayRemainingSec by remember(sessionSpec) { mutableIntStateOf(sessionSpec.recallDelaySeconds) }
    var recallInput by remember(sessionSpec) { mutableStateOf("") }
    var qIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    var selectedOptionForCurrentQ by remember(sessionSpec, qIndex) { mutableStateOf<Int?>(null) }
    val qOutcomes = remember(sessionSpec) { mutableStateListOf<Boolean>() }

    val words = remember(sessionSpec.passage.bodyText) {
        sessionSpec.passage.bodyText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    val liveRsvpTokens = remember(sessionSpec.passage.bodyText, liveWpm) {
        ReadingPsychometricsEngine.tokenizeForRsvp(sessionSpec.passage.bodyText, liveWpm)
    }

    LaunchedEffect(phase, sessionSpec.exerciseId, liveWpm, isPaused) {
        if (phase == "READING" && sessionSpec.exerciseId == ExerciseId.READ_RSVP_ORP && !isPaused) {
            while (rsvpIndex < liveRsvpTokens.size) {
                delay(liveRsvpTokens[rsvpIndex].recommendedDurationMs)
                rsvpIndex++
            }
            capturedReadingNanos = (SystemClock.elapsedRealtimeNanos() - readingStartNanos).coerceAtLeast(1_000_000L)
            phase = "QUESTIONS"
        }
    }

    LaunchedEffect(phase, sessionSpec.spotlightLinePacingEnabled, liveWpm, isPaused) {
        if (phase == "READING" && sessionSpec.spotlightLinePacingEnabled && !isPaused) {
            while (spotlightWordIndex < words.size) {
                val msPerWord = (60_000L / liveWpm.coerceAtLeast(100)).coerceAtLeast(70L)
                delay(msPerWord)
                spotlightWordIndex++
            }
        }
    }

    LaunchedEffect(phase, sessionSpec.peripheralDistractorsEnabled) {
        if (phase == "READING" && sessionSpec.peripheralDistractorsEnabled) {
            while (true) {
                delay(420L)
                distractorTick++
            }
        }
    }

    LaunchedEffect(phase) {
        if (phase == "CONSOLIDATION_DELAY") {
            while (delayRemainingSec > 0) {
                delay(1_000L)
                delayRemainingSec--
            }
            phase = "FREE_RECALL"
        }
    }

    fun transitionOutOfReading() {
        capturedReadingNanos = (SystemClock.elapsedRealtimeNanos() - readingStartNanos).coerceAtLeast(1_000_000L)
        feedback.triggerLabAction(LaboratoryId.READ)
        phase = if (sessionSpec.recallDelaySeconds > 0) "CONSOLIDATION_DELAY" else "QUESTIONS"
    }

    val progressFrac = when (phase) {
        "READING" -> if (sessionSpec.exerciseId == ExerciseId.READ_RSVP_ORP) {
            (rsvpIndex + 1).toFloat() / liveRsvpTokens.size.coerceAtLeast(1).toFloat()
        } else if (sessionSpec.spotlightLinePacingEnabled) {
            (spotlightWordIndex + 1).toFloat() / words.size.coerceAtLeast(1).toFloat()
        } else 0.5f
        "QUESTIONS" -> (qIndex + 1).toFloat() / sessionSpec.passage.questions.size.coerceAtLeast(1).toFloat()
        else -> 0.75f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ArenaPrecisionHeader(
            labTitle = LaboratoryId.READ.title.resolve(lang),
            exerciseName = protocol.name.resolve(lang),
            progressLabel = NexusFormat.wpm(liveWpm.toDouble(), lang),
            accentColor = accent,
            onAbort = onAbort,
            progressFraction = progressFrac
        )

        when (phase) {
            "READING" -> {
                if (sessionSpec.exerciseId == ExerciseId.READ_RSVP_ORP) {
                    val token = liveRsvpTokens.getOrNull(rsvpIndex.coerceAtMost((liveRsvpTokens.size - 1).coerceAtLeast(0)))
                    NexusSpecularCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorderOverride = accent
                    ) {
                        Text(
                            text = BilingualText(
                                "نگاهت را روی حرف کانونی در مرکز کادر ثابت نگه دار",
                                "Keep your eyes fixed on the highlighted focal letter"
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(colors.surfaceRecessed)
                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(modifier = Modifier.width(2.dp).height(12.dp).background(accent.copy(alpha = 0.65f)))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(86.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (token != null && token.rawWord.isNotEmpty()) {
                                    val safeIdx = token.focalLogicalIndex.coerceIn(0, token.rawWord.length - 1)
                                    val rsvpStyled = buildAnnotatedString {
                                        append(token.rawWord)
                                        addStyle(
                                            SpanStyle(color = accent, fontWeight = FontWeight.Bold),
                                            start = safeIdx,
                                            end = safeIdx + 1
                                        )
                                    }
                                    Text(
                                        text = rsvpStyled,
                                        style = NexusTheme.typography.editorialDisplay,
                                        color = colors.inkPrimary
                                    )
                                }
                            }
                            Box(modifier = Modifier.width(2.dp).height(12.dp).background(accent.copy(alpha = 0.65f)))
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (lang == AppLanguage.FA) {
                                "واژه ${NexusFormat.int(rsvpIndex + 1, lang)} از ${NexusFormat.int(liveRsvpTokens.size, lang)}"
                            } else {
                                "Word ${rsvpIndex + 1} of ${liveRsvpTokens.size}"
                            },
                            style = NexusTheme.typography.metricTabularSmall,
                            color = accent
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NexusActionButton(
                            text = if (lang == AppLanguage.FA) "− سرعت" else "− Slower",
                            outlined = true,
                            accentColor = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { liveWpm = (liveWpm - 30).coerceAtLeast(120) }
                        )
                        NexusActionButton(
                            text = if (isPaused) {
                                BilingualText("ادامه", "Resume").resolve(lang)
                            } else {
                                BilingualText("مکث", "Pause").resolve(lang)
                            },
                            leadingGlyph = if (isPaused) NexusGlyph.PLAY else NexusGlyph.PAUSE,
                            accentColor = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { isPaused = !isPaused }
                        )
                        NexusActionButton(
                            text = if (lang == AppLanguage.FA) "+ سرعت" else "+ Faster",
                            outlined = true,
                            accentColor = accent,
                            modifier = Modifier.weight(1f),
                            onClick = { liveWpm = (liveWpm + 30).coerceAtMost(650) }
                        )
                    }

                    NexusActionButton(
                        text = BilingualText("رفتن به پرسش‌های درک مطلب", "Skip to Questions").resolve(lang),
                        outlined = true,
                        accentColor = colors.inkSecondary,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = ::transitionOutOfReading
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (sessionSpec.peripheralDistractorsEnabled) {
                            val noiseTokens = listOf("◈ ۷۳ Δ", "Ψ ۱۹ Ω", "Λ ۸۴ Θ", "Φ ۴۲ ⊕")
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceElevated)
                                    .padding(vertical = 4.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = noiseTokens[distractorTick % noiseTokens.size],
                                    style = NexusTheme.typography.captionLabel,
                                    color = colors.inkMuted
                                )
                            }
                        }

                        NexusSpecularCard(accentBorderOverride = accent.copy(alpha = 0.55f)) {
                            Text(
                                text = sessionSpec.passage.title,
                                style = NexusTheme.typography.titleLarge,
                                color = accent
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            val styledPassage = buildAnnotatedString {
                                words.forEachIndexed { idx, w ->
                                    val inSpotlight = !sessionSpec.spotlightLinePacingEnabled ||
                                        (idx in (spotlightWordIndex - 3)..(spotlightWordIndex + 4))
                                    val c = if (inSpotlight) colors.inkPrimary else colors.inkMuted.copy(alpha = 0.35f)
                                    withStyle(SpanStyle(color = c)) {
                                        append(w)
                                        if (idx < words.lastIndex) append(" ")
                                    }
                                }
                            }
                            Text(
                                text = styledPassage,
                                style = NexusTheme.typography.bodyReading
                            )
                        }

                        if (sessionSpec.spotlightLinePacingEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NexusActionButton(
                                    text = if (lang == AppLanguage.FA) "− کندتر" else "− Slower",
                                    outlined = true,
                                    accentColor = accent,
                                    modifier = Modifier.weight(1f),
                                    onClick = { liveWpm = (liveWpm - 30).coerceAtLeast(120) }
                                )
                                NexusActionButton(
                                    text = if (isPaused) BilingualText("ادامه", "Resume").resolve(lang) else BilingualText("مکث", "Pause").resolve(lang),
                                    leadingGlyph = if (isPaused) NexusGlyph.PLAY else NexusGlyph.PAUSE,
                                    outlined = true,
                                    accentColor = accent,
                                    modifier = Modifier.weight(1f),
                                    onClick = { isPaused = !isPaused }
                                )
                                NexusActionButton(
                                    text = if (lang == AppLanguage.FA) "+ تندتر" else "+ Faster",
                                    outlined = true,
                                    accentColor = accent,
                                    modifier = Modifier.weight(1f),
                                    onClick = { liveWpm = (liveWpm + 30).coerceAtMost(650) }
                                )
                            }
                        }

                        NexusActionButton(
                            text = BilingualText("پایان مطالعه و پاسخ به پرسش‌ها", "Finish Reading & Answer Questions").resolve(lang),
                            leadingGlyph = NexusGlyph.PLAY,
                            accentColor = accent,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = ::transitionOutOfReading
                        )
                    }
                }
            }

            "CONSOLIDATION_DELAY" -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText("چند ثانیه مکث برای تثبیت در حافظه...", "Brief pause for memory consolidation...").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = accent
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (lang == AppLanguage.FA) {
                            "${NexusFormat.int(delayRemainingSec, lang)} ثانیه"
                        } else {
                            "${delayRemainingSec}s"
                        },
                        style = NexusTheme.typography.editorialDisplay,
                        color = colors.inkPrimary
                    )
                }
            }

            "FREE_RECALL" -> {
                NexusSpecularCard(accentBorderOverride = accent) {
                    Text(
                        text = BilingualText(
                            "واژه‌ها و نکات کلیدی که از متن در ذهنت مانده را بنویس:",
                            "Write the key words or concepts you remember from the passage:"
                        ).resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    BasicTextField(
                        value = recallInput,
                        onValueChange = { recallInput = it },
                        textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    NexusActionButton(
                        text = BilingualText("ادامه به پرسش‌های چهارگزینه‌ای", "Continue to 4-Option Quiz").resolve(lang),
                        leadingGlyph = NexusGlyph.PLAY,
                        accentColor = accent,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { phase = "QUESTIONS" }
                    )
                }
            }

            "QUESTIONS" -> {
                val questions = sessionSpec.passage.questions
                val currentQ = questions.getOrNull(qIndex)
                if (currentQ != null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NexusSpecularCard(accentBorderOverride = accent) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (lang == AppLanguage.FA) {
                                        "پرسش ${NexusFormat.int(qIndex + 1, lang)} از ${NexusFormat.int(questions.size, lang)}"
                                    } else {
                                        "Question ${qIndex + 1} of ${questions.size}"
                                    },
                                    style = NexusTheme.typography.metricTabularSmall,
                                    color = accent
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.14f))
                                        .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = currentQ.cognitiveType.label.resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = accent
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = currentQ.prompt,
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                currentQ.options.forEachIndexed { optIdx, optText ->
                                    val picked = selectedOptionForCurrentQ
                                    val visState = when {
                                        picked == null -> QuestionOptionVisualState.IDLE
                                        optIdx == picked && optIdx == currentQ.correctOptionIndex ->
                                            QuestionOptionVisualState.SELECTED_CORRECT
                                        optIdx == picked && optIdx != currentQ.correctOptionIndex ->
                                            QuestionOptionVisualState.SELECTED_WRONG
                                        optIdx == currentQ.correctOptionIndex ->
                                            QuestionOptionVisualState.REVEALED_CORRECT
                                        else -> QuestionOptionVisualState.DIMMED
                                    }
                                    PsychometricQuestionOptionCard(
                                        optionIndex = optIdx,
                                        optionText = optText,
                                        accentColor = accent,
                                        visualState = visState,
                                        enabled = picked == null,
                                        onClick = {
                                            if (selectedOptionForCurrentQ == null) {
                                                val ok = optIdx == currentQ.correctOptionIndex
                                                if (ok) feedback.triggerTargetLocked() else feedback.triggerCognitiveError()
                                                selectedOptionForCurrentQ = optIdx
                                                qOutcomes.add(ok)
                                            }
                                        }
                                    )
                                }
                            }

                            if (selectedOptionForCurrentQ != null) {
                                val wasRight = selectedOptionForCurrentQ == currentQ.correctOptionIndex
                                val statusCol = if (wasRight) colors.verifiedMint else colors.errorCrimson
                                Spacer(modifier = Modifier.height(12.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(statusCol.copy(alpha = 0.10f))
                                        .border(1.dp, statusCol.copy(alpha = 0.48f), RoundedCornerShape(14.dp))
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (wasRight) {
                                            BilingualText("پاسخ دقیق و منطبق با متن", "Verified Comprehension").resolve(lang)
                                        } else {
                                            BilingualText("نکته تحلیلی متن", "Analytical Explanation").resolve(lang)
                                        },
                                        style = NexusTheme.typography.captionLabel.copy(fontWeight = FontWeight.Bold),
                                        color = statusCol
                                    )
                                    Text(
                                        text = currentQ.explanation,
                                        style = NexusTheme.typography.bodyPrimary,
                                        color = colors.inkPrimary
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                NexusActionButton(
                                    text = if (qIndex + 1 >= questions.size) {
                                        BilingualText("مشاهده کارنامه تندخوانی", "View Session Telemetry").resolve(lang)
                                    } else {
                                        BilingualText("پرسش بعدی", "Next Question").resolve(lang)
                                    },
                                    leadingGlyph = if (qIndex + 1 >= questions.size) NexusGlyph.CHECK else NexusGlyph.PLAY,
                                    accentColor = accent,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        if (qIndex + 1 >= questions.size) {
                                            onComplete(startedWallMs, capturedReadingNanos, qOutcomes.toList(), recallInput)
                                        } else {
                                            qIndex++
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadTelemetryReport(
    state: ReadLabUiState,
    onGovern: (AdaptationUserAction) -> Unit,
    onStartStage: (Int) -> Unit,
    onReplay: () -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.READ)
    val summary = state.lastOutcome?.readingSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.lastStagePassed != null || state.lastStageAccuracyPct > 0) {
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

        if (summary != null) {
            val isInvalidSkim = summary.validityStatus == ReadingValidityStatus.SKIMMING_INVALID
            val cardColor = if (isInvalidSkim) colors.errorCrimson else accent
            NexusSpecularCard(accentBorderOverride = cardColor) {
                Text(
                    text = if (isInvalidSkim) {
                        BilingualText("مطالعه شتاب‌زده (درک مطلب زیر ۶۰٪)", "Comprehension Below 60%").resolve(lang)
                    } else {
                        BilingualText("نتیجه تمرین تندخوانی و درک", "Reading Session Complete").resolve(lang)
                    },
                    style = NexusTheme.typography.editorialDisplay,
                    color = cardColor
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRecessed)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ReadStatColumn(
                        label = BilingualText("سرعت مؤثر", "Effective Speed").resolve(lang),
                        value = NexusFormat.wpm(summary.effectiveReadingRate, lang),
                        tint = cardColor
                    )
                    ReadStatColumn(
                        label = BilingualText("درک مطلب", "Comprehension").resolve(lang),
                        value = NexusFormat.percent(summary.comprehensionAccuracy, lang),
                        tint = colors.verifiedMint
                    )
                    ReadStatColumn(
                        label = BilingualText("سرعت خام", "Raw Speed").resolve(lang),
                        value = NexusFormat.wpm(summary.rawWpm, lang),
                        tint = colors.inkPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = summary.diagnosticFeedback.resolve(lang),
                    style = NexusTheme.typography.bodyPrimary,
                    color = if (isInvalidSkim) colors.errorCrimson else colors.inkSecondary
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
private fun ReadStatColumn(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = NexusTheme.typography.titleMedium, color = tint)
        Text(text = label, style = NexusTheme.typography.captionLabel, color = NexusTheme.colors.inkSecondary)
    }
}
