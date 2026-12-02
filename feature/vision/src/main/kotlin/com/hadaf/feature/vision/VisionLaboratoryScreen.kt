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
import androidx.compose.foundation.rememberScrollState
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
import com.hadaf.core.designsystem.components.ArenaPrecisionHeader
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusRtHistogramChart
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.MotBody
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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class VisionStageMode {
    OVERVIEW,
    BRIEFING,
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
            recentSessions = history.take(12)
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

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = uiState.value.recentSessions.size + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(
            current.selectedExercise,
            current.activeDifficulty,
            ordinal,
            domain
        )
        val trials = LaboratoryTrialGenerators.generateVisionTrials(
            exerciseId = current.selectedExercise,
            difficultyLevel = current.activeDifficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal,
            overrideTrialCount = if (isPractice) 3 else null
        )
        internalState.update {
            it.copy(
                stage = VisionStageMode.ACTIVE_ARENA,
                isPracticeMode = isPractice,
                activeSeed = seed,
                activeTrials = trials
            )
        }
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

@Composable
fun VisionLaboratoryScreen(
    viewModel: VisionLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    when (state.stage) {
        VisionStageMode.OVERVIEW -> VisionOverviewContent(
            state = state,
            onSelectExercise = {
                feedback.triggerLabAction(LaboratoryId.VISION)
                viewModel.selectExerciseForBriefing(it)
            }
        )
        VisionStageMode.BRIEFING -> VisionBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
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
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun VisionOverviewContent(
    state: VisionLabUiState,
    onSelectExercise: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            Box(modifier = Modifier.fillMaxWidth().height(145.dp)) {
                NexusCore3DViewport(
                    modifier = Modifier.fillMaxSize(),
                    focusedLab = LaboratoryId.VISION,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = LaboratoryId.VISION.title.resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = accent
            )
            Text(
                text = LaboratoryId.VISION.subtitle.resolve(lang),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkSecondary
            )
        }

        ExerciseId.byLaboratory(LaboratoryId.VISION).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val dbRow = state.exercises.firstOrNull { it.exerciseId == exId.id }
            val lvl = dbRow?.currentDifficultyLevel ?: 2
            NexusSpecularCard(
                accentBorderOverride = accent.copy(alpha = 0.45f),
                onClick = { onSelectExercise(exId) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = spec.name.resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    EvidenceBadgeChip(tier = exId.defaultEvidenceTier)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = spec.tagline.resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Level $lvl/10 • ${exId.primaryMetricLabel.resolve(lang)}",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = accent
                )
            }
        }

        if (state.recentSessions.isNotEmpty()) {
            Text(
                text = BilingualText("گزارش جلسات اخیر بینایی", "Recent VISION Telemetry Log").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.recentSessions.take(5).forEach { rel ->
                val dPrimeStr = String.format(Locale.US, "%.2f", rel.metric?.dPrime ?: 0.0)
                val rtStr = String.format(Locale.US, "%.0f ms", rel.metric?.medianRtMs ?: 0.0)
                NexusSpecularCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(rel.session.exerciseId, style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                        Text("d' = $dPrimeStr • $rtStr", style = NexusTheme.typography.metricTabularSmall, color = accent)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun VisionBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFullSession: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(exerciseId)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.CryoIceBlue

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            EvidenceBadgeChip(tier = exerciseId.defaultEvidenceTier)
            Spacer(modifier = Modifier.height(8.dp))
            Text(spec.name.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(spec.cognitiveMechanism.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
            Spacer(modifier = Modifier.height(10.dp))
            spec.instructions.forEachIndexed { i, step ->
                Text(
                    text = "${i + 1}. ${step.resolve(lang)}",
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = spec.limitationSummary.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.prestigeGold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Calibrated Level: $difficulty / 10 • VSYNC Monotonic Nanosecond Clock",
                style = NexusTheme.typography.metricTabularSmall,
                color = accent
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NexusActionButton(
                text = BilingualText("تمرین آزمایشی (۳ دور)", "Practice (3)").resolve(lang),
                outlined = true,
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("آغاز آزمون زمان‌سنجی", "Start Arena").resolve(lang),
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onStartFullSession
            )
        }
        NexusActionButton(
            text = BilingualText("بازگشت", "Back").resolve(lang),
            outlined = true,
            accentColor = colors.inkMuted,
            modifier = Modifier.fillMaxWidth(),
            onClick = onBack
        )
    }
}

/**
 * 2D Orthographic Precision Arena executing all 7 VISION paradigms with VSYNC onset capture.
 */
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
    var onsetVsyncNanos by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    val observations = remember { mutableStateListOf<RawTrialObservation>() }

    if (trials.isEmpty()) {
        LaunchedEffect(Unit) { onAbort() }
        return
    }

    val currentTrial = trials[currentIndex.coerceAtMost(trials.lastIndex)]

    // Anchor onset timestamp to hardware Choreographer VSYNC on every trial change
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
        if (correct) feedback.triggerTargetLocked() else feedback.triggerCognitiveError()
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ArenaPrecisionHeader(
            labTitle = "VISION • 2D ORTHOGRAPHIC LOCK",
            exerciseName = spec.name.resolve(lang),
            progressLabel = "${currentIndex + 1} / ${trials.size}",
            accentColor = accent,
            onAbort = onAbort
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = BilingualText(
                "هدف: خط مایل ۴۵ درجه به رنگ آبی یخی. حضور یا عدم حضور هدف را اعلام کنید.",
                "Target: 45° Cryo-Blue bar. Report Present or Absent immediately."
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
        ) {
            // Central fixation cross
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            drawLine(colors.inkMuted, Offset(cx - 10f, cy), Offset(cx + 10f, cy), 2f)
            drawLine(colors.inkMuted, Offset(cx, cy - 10f), Offset(cx, cy + 10f), 2f)

            trial.items.forEach { item ->
                val px = item.normalizedX * size.width
                val py = item.normalizedY * size.height
                val rad = (item.orientationDeg * PI / 180.0).toFloat()
                val halfLen = 18f
                val dx = halfLen * cos(rad)
                val dy = halfLen * sin(rad)
                val c = if (item.colorVariant == 0) NexusPalette.CryoIceBlue else NexusPalette.ElectricViolet
                drawLine(
                    color = c,
                    start = Offset(px - dx, py - dy),
                    end = Offset(px + dx, py + dy),
                    strokeWidth = 5.5f,
                    cap = StrokeCap.Round
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NexusActionButton(
                text = BilingualText("هدف حاضر است", "Target Present").resolve(lang),
                accentColor = NexusPalette.CryoIceBlue,
                modifier = Modifier.weight(1f),
                onClick = { onAnswer(true) }
            )
            NexusActionButton(
                text = BilingualText("هدف غایب است", "Absent").resolve(lang),
                outlined = true,
                accentColor = NexusPalette.ElectricViolet,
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
    var bodies by remember(trial) { mutableStateOf(trial.initialBodies) }
    var phase by remember(trial) { mutableStateOf("CUE") } // CUE -> TRACK -> SELECT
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
                "CUE" -> BilingualText("اهداف طلایی را به خاطر بسپارید (${trial.targetCount} شیء)", "Memorize highlighted Gold targets (${trial.targetCount})").resolve(lang)
                "TRACK" -> BilingualText("اهداف را در حین حرکت و برخورد دنبال کنید...", "Track targets across elastic collisions...").resolve(lang)
                else -> BilingualText("اکنون ${trial.targetCount} مهره هدف را لمس کنید.", "Tap the ${trial.targetCount} tracked target discs.").resolve(lang)
            },
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .pointerInput(phase, bodies) {
                    if (phase == "SELECT") {
                        detectTapGestures { tapOffset ->
                            val nx = tapOffset.x / size.width.toFloat()
                            val ny = tapOffset.y / size.height.toFloat()
                            val hit = bodies.minByOrNull { hypot(it.x - nx, it.y - ny) }
                            if (hit != null && hypot(hit.x - nx, hit.y - ny) <= 0.12f) {
                                if (hit.id in selected) selected.remove(hit.id) else selected.add(hit.id)
                                if (selected.size == trial.targetCount) {
                                    onSelectionFinished(selected.toSet())
                                }
                            }
                        }
                    }
                }
        ) {
            bodies.forEach { b ->
                val c = when {
                    phase == "CUE" && b.isTarget -> NexusPalette.ChampagneGold
                    phase == "SELECT" && b.id in selected -> NexusPalette.LaserMint
                    else -> NexusPalette.CryoIceBlue
                }
                drawCircle(
                    color = c,
                    radius = b.radius * minOf(size.width, size.height),
                    center = Offset(b.x * size.width, b.y * size.height)
                )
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
                "گرتینگ سمت راست نسبت به مرجع سمت چپ در چه جهتی چرخیده است؟",
                "Relative to the left reference grating, how is the right probe tilted?"
            ).resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
        ) {
            fun drawGrating(center: Offset, angleDeg: Float, contrast: Float) {
                val r = minOf(size.width, size.height) * 0.28f
                drawCircle(colors.inkMuted.copy(alpha = 0.25f), r, center, style = Stroke(2f))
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
                        strokeWidth = 5f,
                        cap = StrokeCap.Round
                    )
                }
            }
            drawGrating(Offset(size.width * 0.28f, size.height * 0.5f), trial.referenceAngleDeg, 0.9f)
            drawGrating(Offset(size.width * 0.72f, size.height * 0.5f), trial.probeAngleDeg, trial.contrastLevel)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NexusActionButton(
                text = BilingualText("پادساعت‌گرد (↺)", "Counter-Clockwise ↺").resolve(lang),
                outlined = true,
                accentColor = NexusPalette.ElectricViolet,
                modifier = Modifier.weight(1f),
                onClick = { onSelectTiltClockwise(false) }
            )
            NexusActionButton(
                text = BilingualText("ساعت‌گرد (↻)", "Clockwise ↻").resolve(lang),
                accentColor = NexusPalette.CryoIceBlue,
                modifier = Modifier.weight(1f),
                onClick = { onSelectTiltClockwise(true) }
            )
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
    var flashVisible by remember(trial) { mutableStateOf(true) }

    LaunchedEffect(trial) {
        flashVisible = true
        delay(trial.presentationDurationMs)
        flashVisible = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = BilingualText(
                "نگاه را روی نماد مرکزی (${trial.centralGlyphSymbol}) نگه دارید و جهت درخشش پیرامونی را انتخاب کنید.",
                "Fixate on central glyph (${trial.centralGlyphSymbol}) and select the radial sector of the peripheral flash."
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = minOf(size.width, size.height) * 0.39f
            drawCircle(colors.prestigeGold, 8f, Offset(cx, cy))
            for (s in 0 until 8) {
                val a = (s * PI / 4.0 - PI / 2.0).toFloat()
                val px = cx + r * cos(a)
                val py = cy + r * sin(a)
                drawCircle(colors.inkMuted.copy(alpha = 0.25f), 10f, Offset(px, py), style = Stroke(2f))
                if (flashVisible && s == trial.radialSector) {
                    drawCircle(NexusPalette.CryoIceBlue, 14f, Offset(px, py))
                }
            }
        }
        val sectorLabels = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        sectorLabels.chunked(4).forEachIndexed { rowIdx, chunk ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEachIndexed { colIdx, label ->
                    val sIdx = rowIdx * 4 + colIdx
                    NexusActionButton(
                        text = label,
                        outlined = true,
                        accentColor = NexusPalette.CryoIceBlue,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectSector(sIdx) }
                    )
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = BilingualText("خانه پایانی ماتریس فضایی را تکمیل کنید:", "Complete the missing cell of the spatial matrix:").resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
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
                                .height(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceElevated)
                                .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (cell < 0) "?" else glyphs[cell % glyphs.size],
                                style = NexusTheme.typography.titleLarge,
                                color = if (cell < 0) colors.prestigeGold else NexusPalette.CryoIceBlue
                            )
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = BilingualText(
                "به محض ظهور دایره هدف در چپ یا راست، سمت واقعی هدف را بزنید.",
                "Tap the true side of the target disc immediately upon onset."
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
        ) {
            val cy = size.height * 0.5f
            val lx = size.width * 0.22f
            val rx = size.width * 0.78f
            val cx = size.width * 0.5f

            drawCircle(colors.inkMuted.copy(alpha = 0.35f), 34f, Offset(lx, cy), style = Stroke(2f))
            drawCircle(colors.inkMuted.copy(alpha = 0.35f), 34f, Offset(rx, cy), style = Stroke(2f))

            // Spatial cue (arrow at center if endogenous, ring flash if exogenous)
            if (!showTarget) {
                if (trial.isEndogenousCentralCue) {
                    val dir = if (trial.cuedSideLeft) -26f else 26f
                    drawLine(colors.prestigeGold, Offset(cx - dir, cy), Offset(cx + dir, cy), 5f)
                } else {
                    val cueX = if (trial.cuedSideLeft) lx else rx
                    drawCircle(colors.prestigeGold, 40f, Offset(cueX, cy), style = Stroke(4f))
                }
            } else {
                val tx = if (trial.targetSideLeft) lx else rx
                drawCircle(NexusPalette.CryoIceBlue, 24f, Offset(tx, cy))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NexusActionButton(
                text = BilingualText("سمت چپ (←)", "LEFT ←").resolve(lang),
                accentColor = NexusPalette.CryoIceBlue,
                enabled = showTarget,
                modifier = Modifier.weight(1f),
                onClick = { onRespondLeft(true) }
            )
            NexusActionButton(
                text = BilingualText("سمت راست (→)", "RIGHT →").resolve(lang),
                accentColor = NexusPalette.CryoIceBlue,
                enabled = showTarget,
                modifier = Modifier.weight(1f),
                onClick = { onRespondLeft(false) }
            )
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
        for (blockIdx in trial.targetSequence) {
            activeLitBlock = blockIdx
            delay(trial.presentationDurationMs)
            activeLitBlock = -1
            delay(140L)
        }
        inputEnabled = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (trial.reverseOrderRequired) {
                BilingualText("مسیر را به ترتیب «معکوس» بازسازی کنید (${userTaps.size}/${trial.targetSequence.size})", "Reconstruct path in REVERSE order (${userTaps.size}/${trial.targetSequence.size})").resolve(lang)
            } else {
                BilingualText("مسیر روشن شدن بلوک‌ها را به همان ترتیب تکرار کنید (${userTaps.size}/${trial.targetSequence.size})", "Reconstruct path in FORWARD order (${userTaps.size}/${trial.targetSequence.size})").resolve(lang)
            },
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkPrimary
        )

        for (row in 0 until 3) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (col in 0 until 3) {
                    val idx = row * 3 + col
                    val isLit = activeLitBlock == idx
                    val isTapped = idx in userTaps
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(82.dp)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                when {
                                    isLit -> NexusPalette.CryoIceBlue
                                    isTapped -> NexusPalette.ElectricViolet.copy(alpha = 0.45f)
                                    else -> colors.surfaceRecessed
                                }
                            )
                            .border(1.dp, NexusPalette.CryoIceBlue.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable(enabled = inputEnabled) {
                                userTaps.add(idx)
                                if (userTaps.size >= trial.targetSequence.size) {
                                    onSequenceEntered(userTaps.toList())
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = if (isLit) NexusPalette.ObsidianBlack else colors.inkMuted
                        )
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
                text = BilingualText("گزارش روان‌سنجی جلسه بینایی", "VISION Session Psychometric Telemetry").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = accent
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (summary != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("d' = ${String.format(Locale.US, "%.2f", summary.dPrime)}", style = NexusTheme.typography.metricTabularLarge, color = colors.prestigeGold)
                    Text("β = ${String.format(Locale.US, "%.2f", summary.responseBiasBeta)}", style = NexusTheme.typography.metricTabularLarge, color = accent)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Accuracy: ${(summary.accuracy * 100).toInt()}% • Median RT: ${String.format(Locale.US, "%.0f", summary.medianRtMs)} ms • IQR: ${String.format(Locale.US, "%.0f", summary.iqrRtMs)} ms",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = "Hits: ${(summary.hitRate * 100).toInt()}% • False Alarms: ${(summary.falseAlarmRate * 100).toInt()}% • Anticipatory (<100ms): ${summary.anticipatoryCount}",
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            NexusRtHistogramChart(
                reactionTimesMs = state.lastRawRtsMs,
                accentColor = accent,
                modifier = Modifier.fillMaxWidth().height(90.dp)
            )
        }

        state.lastOutcome?.adaptationSpec?.let { spec ->
            GlassBoxAdaptationCard(
                decision = spec,
                onInspect = { onGovern(AdaptationUserAction.INSPECTED) },
                onAccept = { onGovern(AdaptationUserAction.ACCEPTED) },
                onOverrideRevert = { onGovern(AdaptationUserAction.OVERRIDDEN) }
            )
        }

        NexusActionButton(
            text = BilingualText("تایید و بازگشت به آزمایشگاه", "Confirm & Return to Lab").resolve(lang),
            accentColor = accent,
            modifier = Modifier.fillMaxWidth(),
            onClick = onDone
        )
        Spacer(modifier = Modifier.height(80.dp))
    }
}
