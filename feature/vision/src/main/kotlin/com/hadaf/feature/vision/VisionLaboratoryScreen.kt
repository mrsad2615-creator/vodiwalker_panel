package com.hadaf.feature.vision

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.LabTopAppBar
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusRtHistogramChart
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.QuickDifficultySelector
import com.hadaf.core.designsystem.components.SpatialLtrContainer
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.MotPhysicsEngine
import com.hadaf.domain.psychometrics.generators.VisionTrialSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RawTrialObservation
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
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.VISION_VISUAL_SEARCH,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val activeTrials: List<VisionTrialSpec> = emptyList(),
    val lastOutcome: CommittedSessionOutcome? = null,
    val lastRawRtsMs: List<Double> = emptyList()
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
            recentSessions = history.take(10)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VisionLabUiState()
    )

    fun selectExerciseForBriefing(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            internalState.update {
                it.copy(
                    stage = VisionStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeDifficulty = lvl
                )
            }
        }
    }

    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    fun quickStartExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            prepareTrialsAndCountdown(exerciseId, lvl, isPractice = false)
        }
    }

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        prepareTrialsAndCountdown(current.selectedExercise, current.activeDifficulty, isPractice)
    }

    private fun prepareTrialsAndCountdown(exerciseId: ExerciseId, difficulty: Int, isPractice: Boolean) {
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = uiState.value.recentSessions.size + 1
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
                startedAtEpochMs = startedEpochMs,
                durationNanos = durationNanos,
                rawObservations = observations
            )
            internalState.update {
                it.copy(
                    stage = VisionStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
                    lastRawRtsMs = observations.mapNotNull { o -> o.reactionTimeMs }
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
    }
}

private fun visionQuickRule(exerciseId: ExerciseId): BilingualText = when (exerciseId) {
    ExerciseId.VISION_VISUAL_SEARCH -> BilingualText(
        "خط آبی مورب (╱) را بین خطوط پیدا کن؛ اگر بود «دارد» و اگر نبود «ندارد» را بزن.",
        "Spot the 45° Cyan bar (╱) among distractors and tap Present or Absent."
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
        "فریب فلش راهنما را نخور؛ هر سمت که دایره آبی ظاهر شد همان سمت را سریع بزن.",
        "Tap the actual side where the Cyan circle appears as fast as possible."
    )
    else -> BilingualText(
        "ترتیب روشن شدن خانه‌ها را به خاطر بسپار و دقیقاً همان مسیر را تکرار کن.",
        "Watch the blocks light up in sequence, then tap them in the requested order."
    )
}

@Composable
fun VisionLaboratoryScreen(
    onBack: () -> Unit = {},
    viewModel: VisionLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }
    val spec = HadafScientificCatalog.protocolFor(state.selectedExercise)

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
            accentColor = NexusPalette.CryoIceBlue,
            onFinished = viewModel::enterActiveArenaAfterCountdown,
            onCancel = viewModel::returnToOverview
        )
        VisionStageMode.ACTIVE_ARENA -> VisionChronometricArena(
            exerciseId = state.selectedExercise,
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
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LabTopAppBar(
            title = LaboratoryId.VISION.title.resolve(lang),
            subtitle = LaboratoryId.VISION.subtitle.resolve(lang),
            accentColor = accent,
            onBack = onBack
        )

        ExerciseId.byLaboratory(LaboratoryId.VISION).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = state.exercises.firstOrNull { it.exerciseId == exId.id }?.currentDifficultyLevel ?: 2

            NexusSpecularCard(
                accentBorderOverride = accent,
                onClick = { onSelectExercise(exId) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spec.name.resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = visionQuickRule(exId).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent)
                            .clickable { onQuickStart(exId) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = BilingualText("شروع ◀", "Play ▶").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = NexusPalette.ObsidianBlack
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = NexusFormat.levelBadge(lvl, lang),
                        style = NexusTheme.typography.metricTabularSmall,
                        color = accent
                    )
                    EvidenceBadgeChip(tier = exId.defaultEvidenceTier)
                }
            }
        }

        if (state.recentSessions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = BilingualText("نتایج اخیر شما", "Recent Results").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            state.recentSessions.take(4).forEach { rel ->
                val accPct = NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang)
                val rtStr = NexusFormat.ms(rel.metric?.medianRtMs ?: 0.0, lang)
                NexusSpecularCard(cornerRadius = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = NexusFormat.exerciseTitle(rel.session.exerciseId, lang),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$accPct • $rtStr",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = accent
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun VisionBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    onDifficultyChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFullSession: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(exerciseId)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue
    var showScience by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LabTopAppBar(
            title = spec.name.resolve(lang),
            subtitle = BilingualText("آماده‌سازی و تنظیم سطح", "Setup & Level Selection").resolve(lang),
            accentColor = accent,
            onBack = onBack
        )

        NexusSpecularCard(accentBorderOverride = accent) {
            Text(
                text = BilingualText("روش انجام بازی", "How to Play").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = accent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = visionQuickRule(exerciseId).resolve(lang),
                style = NexusTheme.typography.bodyReading,
                color = colors.inkPrimary
            )
        }

        QuickDifficultySelector(
            level = difficulty,
            accentColor = accent,
            onLevelChange = onDifficultyChange
        )

        NexusSpecularCard(
            cornerRadius = 16.dp,
            onClick = { showScience = !showScience }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = BilingualText("توضیحات علمی و مبنای سنجش", "Scientific Background").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Text(if (showScience) "▴" else "▾", style = NexusTheme.typography.titleMedium, color = accent)
            }
            AnimatedVisibility(visible = showScience) {
                Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EvidenceBadgeChip(tier = exerciseId.defaultEvidenceTier)
                    Text(spec.cognitiveMechanism.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                    Text(spec.limitationSummary.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NexusActionButton(
                text = BilingualText("دست‌گرمی کوتاه", "Warm-up (4)").resolve(lang),
                outlined = true,
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("شروع تمرین اصلی ◀", "Start Session ▶").resolve(lang),
                accentColor = accent,
                modifier = Modifier.weight(1.3f),
                onClick = onStartFullSession
            )
        }
    }
}

@Composable
private fun VisionChronometricArena(
    exerciseId: ExerciseId,
    trials: List<VisionTrialSpec>,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, durationNanos: Long, List<RawTrialObservation>) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue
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
            labTitle = LaboratoryId.VISION.title.resolve(lang),
            exerciseName = spec.name.resolve(lang),
            progressLabel = "${currentIndex + 1} / ${trials.size}",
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
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Visual Preview Badge showing the exact angled cyan target bar!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceElevated)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(28.dp)) {
                val rad = (45.0 * PI / 180.0).toFloat()
                val r = size.minDimension * 0.38f
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawLine(
                    color = NexusPalette.CryoIceBlue,
                    start = Offset(cx - r * cos(rad), cy - r * sin(rad)),
                    end = Offset(cx + r * cos(rad), cy + r * sin(rad)),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
            }
            Text(
                text = BilingualText(
                    "آیا این خط آبی مورب در صفحه زیر وجود دارد؟",
                    "Is this angled Cyan bar present in the field?"
                ).resolve(lang),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkPrimary
            )
        }

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            ) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawLine(colors.inkMuted.copy(alpha = 0.4f), Offset(cx - 10f, cy), Offset(cx + 10f, cy), 2f)
                drawLine(colors.inkMuted.copy(alpha = 0.4f), Offset(cx, cy - 10f), Offset(cx, cy + 10f), 2f)

                trial.items.forEach { item ->
                    val px = item.normalizedX * size.width
                    val py = item.normalizedY * size.height
                    val rad = (item.orientationDeg * PI / 180.0).toFloat()
                    val halfLen = 20f
                    val dx = halfLen * cos(rad)
                    val dy = halfLen * sin(rad)
                    val c = if (item.colorVariant == 0) NexusPalette.CryoIceBlue else NexusPalette.ElectricViolet
                    drawLine(
                        color = c,
                        start = Offset(px - dx, py - dy),
                        end = Offset(px + dx, py + dy),
                        strokeWidth = 6.5f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NexusActionButton(
                text = BilingualText("✓ بله، دارد", "✓ Present").resolve(lang),
                accentColor = NexusPalette.LaserMint,
                modifier = Modifier.weight(1f),
                onClick = { onAnswer(true) }
            )
            NexusActionButton(
                text = BilingualText("✕ خیر، ندارد", "✕ Absent").resolve(lang),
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
    val scope = rememberCoroutineScope()
    var bodies by remember(trial) { mutableStateOf(trial.initialBodies) }
    var phase by remember(trial) { mutableStateOf("CUE") } // CUE -> TRACK -> SELECT -> REVEAL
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
            color = if (phase == "CUE") NexusPalette.AmberReadGold else colors.inkPrimary
        )

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(315.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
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
                        phase == "CUE" && b.isTarget -> NexusPalette.AmberReadGold
                        phase == "REVEAL" && b.isTarget && b.id in selected -> NexusPalette.LaserMint
                        phase == "REVEAL" && b.isTarget -> NexusPalette.AmberReadGold
                        phase == "REVEAL" && b.id in selected -> colors.errorCrimson
                        phase == "SELECT" && b.id in selected -> NexusPalette.LaserMint
                        else -> NexusPalette.CryoIceBlue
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
                        .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                ) {
                    fun drawGrating(center: Offset, angleDeg: Float, contrast: Float) {
                        val r = minOf(size.width, size.height) * 0.30f
                        drawCircle(colors.inkMuted.copy(alpha = 0.28f), r, center, style = Stroke(2f))
                        val rad = (angleDeg * PI / 180.0).toFloat()
                        val nx = -sin(rad)
                        val ny = cos(rad)
                        val lx = cos(rad)
                        val ly = sin(rad)
                        for (k in -3..3) {
                            val offsetDist = k * (r / 4.2f)
                            val ox = center.x + nx * offsetDist
                            val oy = center.y + ny * offsetDist
                            drawLine(
                                color = NexusPalette.CryoIceBlue.copy(alpha = contrast),
                                start = Offset(ox - lx * r * 0.72f, oy - ly * r * 0.72f),
                                end = Offset(ox + lx * r * 0.72f, oy + ly * r * 0.72f),
                                strokeWidth = 5.5f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    drawGrating(Offset(size.width * 0.28f, size.height * 0.5f), trial.referenceAngleDeg, 0.92f)
                    drawGrating(Offset(size.width * 0.72f, size.height * 0.5f), trial.probeAngleDeg, trial.contrastLevel)
                }

                // Strictly physical Left = Counter-Clockwise, physical Right = Clockwise
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NexusActionButton(
                        text = BilingualText("↺ چرخش به چپ", "↺ Tilt Left").resolve(lang),
                        outlined = true,
                        accentColor = NexusPalette.CryoIceBlue,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTiltClockwise(false) }
                    )
                    NexusActionButton(
                        text = BilingualText("چرخش به راست ↻", "Tilt Right ↻").resolve(lang),
                        accentColor = NexusPalette.CryoIceBlue,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTiltClockwise(true) }
                    )
                }
            }
        }
    }
}

/**
 * Direct-Touch Radial UFOV Arena — tap directly on the outer circle where the peripheral flash appeared!
 */
@Composable
private fun PeripheralUfovTrialView(
    trial: VisionTrialSpec.PeripheralUfovTrial,
    onSelectSector: (Int) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var flashVisible by remember(trial) { mutableStateOf(true) }

    LaunchedEffect(trial) {
        flashVisible = true
        delay(trial.presentationDurationMs.coerceAtLeast(140L))
        flashVisible = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (flashVisible) {
                BilingualText("به نقطه طلایی وسط نگاه کن...", "Keep eyes on the center gold dot...").resolve(lang)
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
                    .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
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

                drawCircle(colors.inkMuted.copy(alpha = 0.14f), r, Offset(cx, cy), style = Stroke(1.5f))
                drawCircle(NexusPalette.AmberReadGold, 11f, Offset(cx, cy))

                for (s in 0 until 8) {
                    val a = (s * PI / 4.0 - PI / 2.0).toFloat()
                    val px = cx + r * cos(a)
                    val py = cy + r * sin(a)
                    val isFlashing = flashVisible && s == trial.radialSector

                    if (isFlashing) {
                        drawCircle(NexusPalette.CryoIceBlue.copy(alpha = 0.32f), 36f, Offset(px, py))
                        drawCircle(NexusPalette.CryoIceBlue, 22f, Offset(px, py))
                    } else {
                        drawCircle(colors.surfaceElevated, 26f, Offset(px, py))
                        drawCircle(
                            color = if (!flashVisible) NexusPalette.CryoIceBlue.copy(alpha = 0.65f) else colors.inkMuted.copy(alpha = 0.30f),
                            radius = 26f,
                            center = Offset(px, py),
                            style = Stroke(2.5f)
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
    val glyphs = listOf("◈", "▲", "●", "■", "✦", "⬢", "⊕", "⊗")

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
                                    .background(if (cell < 0) NexusPalette.AmberReadGold.copy(alpha = 0.14f) else colors.surfaceElevated)
                                    .border(
                                        1.dp,
                                        if (cell < 0) NexusPalette.AmberReadGold else NexusPalette.CryoIceBlue.copy(alpha = 0.35f),
                                        RoundedCornerShape(12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (cell < 0) "؟" else glyphs[cell % glyphs.size],
                                    style = NexusTheme.typography.titleLarge,
                                    color = if (cell < 0) NexusPalette.AmberReadGold else NexusPalette.CryoIceBlue
                                )
                            }
                        }
                    }
                }
            }
        }

        SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                trial.candidateOptions.forEachIndexed { idx, optVal ->
                    NexusActionButton(
                        text = glyphs[optVal % glyphs.size],
                        accentColor = NexusPalette.CryoIceBlue,
                        outlined = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectOption(idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AttentionCueingTrialView(
    trial: VisionTrialSpec.AttentionCueingTrial,
    onRespondLeft: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var showTarget by remember(trial) { mutableStateOf(false) }

    LaunchedEffect(trial) {
        showTarget = false
        delay(trial.cueTargetSoaMs)
        showTarget = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = BilingualText(
                "هر سمت که دایره آبی ظاهر شد، همان سمت را سریع لمس کن!",
                "Tap the side where the Cyan circle appears!"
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
                        .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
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

                    drawCircle(colors.inkMuted.copy(alpha = 0.30f), 42f, Offset(lx, cy), style = Stroke(2.5f))
                    drawCircle(colors.inkMuted.copy(alpha = 0.30f), 42f, Offset(rx, cy), style = Stroke(2.5f))

                    if (!showTarget) {
                        if (trial.isEndogenousCentralCue) {
                            val tipX = if (trial.cuedSideLeft) cx - 32f else cx + 32f
                            val tailX = if (trial.cuedSideLeft) cx + 32f else cx - 32f
                            drawLine(NexusPalette.AmberReadGold, Offset(tailX, cy), Offset(tipX, cy), 6f, cap = StrokeCap.Round)
                            drawCircle(NexusPalette.AmberReadGold, 7f, Offset(tipX, cy))
                        } else {
                            val cueX = if (trial.cuedSideLeft) lx else rx
                            drawCircle(NexusPalette.AmberReadGold, 50f, Offset(cueX, cy), style = Stroke(5f))
                        }
                    } else {
                        val tx = if (trial.targetSideLeft) lx else rx
                        drawCircle(NexusPalette.CryoIceBlue.copy(alpha = 0.28f), 40f, Offset(tx, cy))
                        drawCircle(NexusPalette.CryoIceBlue, 28f, Offset(tx, cy))
                    }
                }

                // Strictly physical Left on Left, physical Right on Right!
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NexusActionButton(
                        text = BilingualText("← چپ", "← Left").resolve(lang),
                        accentColor = NexusPalette.CryoIceBlue,
                        enabled = showTarget,
                        modifier = Modifier.weight(1f),
                        onClick = { onRespondLeft(true) }
                    )
                    NexusActionButton(
                        text = BilingualText("راست →", "Right →").resolve(lang),
                        accentColor = NexusPalette.CryoIceBlue,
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
                color = if (trial.reverseOrderRequired && inputEnabled) NexusPalette.AmberReadGold else colors.inkPrimary,
                modifier = Modifier.weight(1f)
            )
            if (inputEnabled && userTaps.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .clickable { userTaps.removeAt(userTaps.lastIndex) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = BilingualText("⌫ اصلاح", "⌫ Undo").resolve(lang),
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
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(86.dp)
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        when {
                                            isLit -> NexusPalette.CryoIceBlue
                                            isTapped -> NexusPalette.LaserMint.copy(alpha = 0.28f)
                                            else -> colors.surfaceElevated
                                        }
                                    )
                                    .border(
                                        width = if (isLit || isTapped) 2.dp else 1.dp,
                                        color = when {
                                            isLit -> NexusPalette.CryoIceBlue
                                            isTapped -> NexusPalette.LaserMint
                                            else -> NexusPalette.CryoIceBlue.copy(alpha = 0.30f)
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable(enabled = inputEnabled) {
                                        userTaps.add(idx)
                                        if (userTaps.size >= trial.targetSequence.size) {
                                            onSequenceEntered(userTaps.toList())
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isTapped) {
                                    Text(
                                        text = NexusFormat.int(tapOrder + 1, lang),
                                        style = NexusTheme.typography.titleLarge,
                                        color = NexusPalette.LaserMint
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

@Composable
private fun VisionTelemetryReport(
    state: VisionLabUiState,
    onGovern: (AdaptationUserAction) -> Unit,
    onReplay: () -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue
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
                        tint = NexusPalette.LaserMint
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

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("تکرار تمرین", "Play Again").resolve(lang),
                outlined = true,
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onReplay
            )
            NexusActionButton(
                text = BilingualText("بازگشت به فهرست", "Done").resolve(lang),
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onDone
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun StatColumn(label: String, value: String, tint: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = NexusTheme.typography.titleLarge, color = tint)
        Text(text = label, style = NexusTheme.typography.captionLabel, color = NexusTheme.colors.inkSecondary)
    }
}
