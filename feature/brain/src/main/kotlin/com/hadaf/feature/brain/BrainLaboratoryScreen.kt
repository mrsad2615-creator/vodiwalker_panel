package com.hadaf.feature.brain

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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
import com.hadaf.domain.psychometrics.generators.BrainTrialSpec
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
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

enum class BrainStageMode {
    OVERVIEW,
    BRIEFING,
    ACTIVE_ARENA,
    POST_SESSION_TELEMETRY
}

@Immutable
data class BrainLabUiState(
    val stage: BrainStageMode = BrainStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.BRAIN_DUAL_N_BACK,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val trials: List<BrainTrialSpec> = emptyList(),
    val lastOutcome: CommittedSessionOutcome? = null,
    val lastCleanRtsMs: List<Double> = emptyList()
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
            recentSessions = history.take(12)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrainLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            internalState.update {
                it.copy(
                    stage = BrainStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeDifficulty = lvl
                )
            }
        }
    }

    fun startArena(isPractice: Boolean) {
        val current = internalState.value
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val countOverride = if (isPractice) 5 else null
        val ordinal = uiState.value.recentSessions.size + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(
            current.selectedExercise,
            current.activeDifficulty,
            ordinal,
            domain
        )
        val generated = LaboratoryTrialGenerators.generateBrainTrials(
            exerciseId = current.selectedExercise,
            difficultyLevel = current.activeDifficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal,
            overrideTrialCount = countOverride
        )
        internalState.update {
            it.copy(
                stage = BrainStageMode.ACTIVE_ARENA,
                isPracticeMode = isPractice,
                activeSeed = seed,
                trials = generated
            )
        }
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
            internalState.update {
                it.copy(
                    stage = BrainStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
                    lastCleanRtsMs = rts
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
    }
}

@Composable
fun BrainLaboratoryScreen(
    viewModel: BrainLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    when (state.stage) {
        BrainStageMode.OVERVIEW -> BrainOverviewContent(
            state = state,
            onSelect = {
                feedback.triggerLabAction(LaboratoryId.BRAIN)
                viewModel.selectExercise(it)
            }
        )
        BrainStageMode.BRIEFING -> BrainBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
            onBack = viewModel::returnToOverview,
            onStartPractice = { viewModel.startArena(isPractice = true) },
            onStartFull = { viewModel.startArena(isPractice = false) }
        )
        BrainStageMode.ACTIVE_ARENA -> BrainExecutiveArena(
            exerciseId = state.selectedExercise,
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
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun BrainOverviewContent(
    state: BrainLabUiState,
    onSelect: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = NexusPalette.ChampagneGold
    val lav = NexusPalette.SoftLavender

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = gold) {
            Box(modifier = Modifier.fillMaxWidth().height(145.dp)) {
                NexusCore3DViewport(
                    modifier = Modifier.fillMaxSize(),
                    focusedLab = LaboratoryId.BRAIN,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(LaboratoryId.BRAIN.title.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = gold)
            Text(LaboratoryId.BRAIN.subtitle.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
        }

        ExerciseId.byLaboratory(LaboratoryId.BRAIN).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = state.exercises.firstOrNull { it.exerciseId == exId.id }?.currentDifficultyLevel ?: 2
            NexusSpecularCard(
                accentBorderOverride = lav.copy(alpha = 0.45f),
                onClick = { onSelect(exId) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(spec.name.resolve(lang), style = NexusTheme.typography.titleMedium, color = colors.inkPrimary, modifier = Modifier.weight(1f))
                    EvidenceBadgeChip(tier = exId.defaultEvidenceTier)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(spec.tagline.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Text("Level $lvl/10 • ${exId.primaryMetricLabel.resolve(lang)}", style = NexusTheme.typography.metricTabularSmall, color = gold)
            }
        }

        if (state.recentSessions.isNotEmpty()) {
            Text(
                text = BilingualText("گزارش جلسات اخیر اجرایی", "Recent BRAIN Telemetry Log").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.recentSessions.take(5).forEach { rel ->
                val ies = String.format(Locale.US, "IES %.0f ms", rel.metric?.inverseEfficiencyMs ?: 0.0)
                val acc = ((rel.metric?.accuracy ?: 0.0) * 100).toInt()
                NexusSpecularCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(rel.session.exerciseId, style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                        Text("$ies • $acc%", style = NexusTheme.typography.metricTabularSmall, color = gold)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun BrainBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(exerciseId)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = NexusPalette.ChampagneGold

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = gold) {
            EvidenceBadgeChip(tier = exerciseId.defaultEvidenceTier)
            Spacer(modifier = Modifier.height(8.dp))
            Text(spec.name.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(spec.cognitiveMechanism.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            spec.instructions.forEachIndexed { idx, step ->
                Text("${idx + 1}. ${step.resolve(lang)}", style = NexusTheme.typography.bodyPrimary, color = colors.inkPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(spec.limitationSummary.resolve(lang), style = NexusTheme.typography.captionLabel, color = gold)
            Spacer(modifier = Modifier.height(6.dp))
            Text("Calibrated Level: $difficulty / 10", style = NexusTheme.typography.metricTabularSmall, color = NexusPalette.SoftLavender)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("تمرین آزمایشی (۵ گام)", "Practice (5 Trials)").resolve(lang),
                outlined = true,
                accentColor = gold,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("آغاز جلسه اجرایی", "Start Executive Block").resolve(lang),
                accentColor = gold,
                modifier = Modifier.weight(1f),
                onClick = onStartFull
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

@Composable
private fun BrainExecutiveArena(
    exerciseId: ExerciseId,
    trials: List<BrainTrialSpec>,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, durationNanos: Long, observations: List<RawTrialObservation>) -> Unit
) {
    if (trials.isEmpty()) return
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = NexusPalette.ChampagneGold
    val spec = HadafScientificCatalog.protocolFor(exerciseId)

    val startedWallMs = remember(trials) { System.currentTimeMillis() }
    val startedMonoNs = remember(trials) { SystemClock.elapsedRealtimeNanos() }
    val observations = remember(trials) { mutableStateListOf<RawTrialObservation>() }

    var index by remember(trials) { mutableIntStateOf(0) }
    var onsetNs by remember(trials) { mutableLongStateOf(0L) }
    var spanRevealFinished by remember(trials) { mutableStateOf(false) }
    var spanCurrentToken by remember(trials) { mutableStateOf("") }
    val spanUserBuffer = remember(trials) { mutableStateListOf<String>() }

    val currentTrial = trials[index.coerceAtMost(trials.lastIndex)]

    fun commitObservationAndAdvance(
        responseNs: Long?,
        isSignal: Boolean,
        respondedSignal: Boolean,
        isCorrect: Boolean,
        conditionTag: String,
        setSize: Int = 4
    ) {
        if (onsetNs == 0L) return
        val capturedOnset = onsetNs
        onsetNs = 0L
        if (isCorrect) feedback.triggerLabAction(LaboratoryId.BRAIN) else feedback.triggerCognitiveError()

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
        onsetNs = 0L

        if (currentTrial is BrainTrialSpec.SequenceSpanTrial) {
            for (token in currentTrial.sequenceItems) {
                spanCurrentToken = token
                delay(currentTrial.presentationDurationMs.coerceIn(320L, 750L))
            }
            spanCurrentToken = ""
            spanRevealFinished = true
        }

        withFrameNanos { frameNs ->
            onsetNs = frameNs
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
            .background(NexusPalette.ObsidianBlack)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        ArenaPrecisionHeader(
            labTitle = "BRAIN • EXECUTIVE ARENA",
            exerciseName = spec.name.resolve(lang),
            progressLabel = "${index + 1}/${trials.size}",
            accentColor = gold,
            onAbort = onAbort
        )

        when (val t = currentTrial) {
            is BrainTrialSpec.DualNBackStep -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text("Dual ${t.nLevel}-Back • Glyph: ${t.symbolGlyph}", style = NexusTheme.typography.titleLarge, color = gold)
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val side = size.minDimension * 0.85f
                            val ox = (size.width - side) * 0.5f
                            val oy = (size.height - side) * 0.5f
                            val cell = side / 3f
                            for (i in 0 until 9) {
                                val r = i / 3
                                val c = i % 3
                                val active = i == t.gridPosition
                                drawRoundRect(
                                    color = if (active) NexusPalette.ChampagneGold else NexusPalette.DeepViolet,
                                    topLeft = Offset(ox + c * cell + 4f, oy + r * cell + 4f),
                                    size = Size(cell - 8f, cell - 8f),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                                drawRoundRect(
                                    color = NexusPalette.SoftLavender.copy(alpha = 0.4f),
                                    topLeft = Offset(ox + c * cell + 4f, oy + r * cell + 4f),
                                    size = Size(cell - 8f, cell - 8f),
                                    cornerRadius = CornerRadius(12f, 12f),
                                    style = Stroke(width = 2f)
                                )
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusActionButton(
                            text = BilingualText("انطباق مکان", "Spatial Match").resolve(lang),
                            outlined = true,
                            accentColor = gold,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val ok = t.isSpatialMatch && !t.isSymbolMatch
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isSpatialMatch || t.isSymbolMatch, true, ok, "NBACK_${t.nLevel}", setSize = t.nLevel + 2)
                            }
                        )
                        NexusActionButton(
                            text = BilingualText("انطباق نماد", "Symbol Match").resolve(lang),
                            outlined = true,
                            accentColor = gold,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val ok = t.isSymbolMatch && !t.isSpatialMatch
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isSpatialMatch || t.isSymbolMatch, true, ok, "NBACK_${t.nLevel}", setSize = t.nLevel + 2)
                            }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusActionButton(
                            text = BilingualText("انطباق دوگانه", "Dual Match").resolve(lang),
                            accentColor = gold,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val ok = t.isSpatialMatch && t.isSymbolMatch
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isSpatialMatch || t.isSymbolMatch, true, ok, "NBACK_${t.nLevel}", setSize = t.nLevel + 2)
                            }
                        )
                        NexusActionButton(
                            text = BilingualText("عدم انطباق", "No Match").resolve(lang),
                            outlined = true,
                            accentColor = NexusPalette.SoftLavender,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val ok = !t.isSpatialMatch && !t.isSymbolMatch
                                commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isSpatialMatch || t.isSymbolMatch, false, ok, "NBACK_${t.nLevel}", setSize = t.nLevel + 2)
                            }
                        )
                    }
                }
            }

            is BrainTrialSpec.InhibitoryFlankerTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = BilingualText(
                            "جهت پیکان میانی را بزنید؛ در صورت مشاهده ■ پاسخ را مهار کنید!",
                            "Select center arrow direction; WITHHOLD tap on ■ No-Go stop signal!"
                        ).resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(28.dp))
                    Text(
                        text = t.stimulusString,
                        style = NexusTheme.typography.editorialDisplay,
                        color = if (t.isNoGoStopTrial) colors.errorCrimson else gold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = "← LEFT",
                        accentColor = gold,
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
                        text = "RIGHT →",
                        accentColor = gold,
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

            is BrainTrialSpec.TaskSwitchingTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = "${t.activeRule.cueLabel.resolve(lang)} • [${t.conditionTag}]",
                        style = NexusTheme.typography.metricTabularSmall,
                        color = NexusPalette.SoftLavender
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = t.digitValue.toString(),
                        style = NexusTheme.typography.editorialDisplay,
                        color = gold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = t.activeRule.leftButton.resolve(lang),
                        accentColor = gold,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, true, t.expectedLeftChoice, t.conditionTag)
                        }
                    )
                    NexusActionButton(
                        text = t.activeRule.rightButton.resolve(lang),
                        accentColor = gold,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), true, true, !t.expectedLeftChoice, t.conditionTag)
                        }
                    )
                }
            }

            is BrainTrialSpec.SequenceSpanTrial -> {
                val keypad = remember(t) { (t.sequenceItems + listOf("2", "5", "8", "Δ")).distinct().take(8) }
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = if (t.reverseRequired) {
                            BilingualText("فراخوانی معکوس (Backward Span)", "BACKWARD SPAN RECALL").resolve(lang)
                        } else {
                            BilingualText("فراخوانی مستقیم (Forward Span)", "FORWARD SPAN RECALL").resolve(lang)
                        },
                        style = NexusTheme.typography.metricTabularSmall,
                        color = NexusPalette.SoftLavender
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = if (!spanRevealFinished) spanCurrentToken else spanUserBuffer.joinToString(" "),
                        style = NexusTheme.typography.editorialDisplay,
                        color = gold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    keypad.chunked(4).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { tok ->
                                NexusActionButton(
                                    text = tok,
                                    outlined = true,
                                    enabled = spanRevealFinished,
                                    accentColor = gold,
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

            is BrainTrialSpec.DeductiveSyllogismTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(t.premises.resolve(lang), style = NexusTheme.typography.bodyReading, color = colors.inkPrimary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(t.candidateConclusion.resolve(lang), style = NexusTheme.typography.titleMedium, color = gold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = BilingualText("استنتاج معتبر", "Valid").resolve(lang),
                        accentColor = gold,
                        modifier = Modifier.weight(1f),
                        onClick = { commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isValidConclusion, true, t.isValidConclusion, "SYLLOGISM") }
                    )
                    NexusActionButton(
                        text = BilingualText("نامعتبر / مغالطه", "Invalid").resolve(lang),
                        outlined = true,
                        accentColor = NexusPalette.SoftLavender,
                        modifier = Modifier.weight(1f),
                        onClick = { commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isValidConclusion, false, !t.isValidConclusion, "SYLLOGISM") }
                    )
                }
            }

            is BrainTrialSpec.FluidPatternTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(t.sequencePrompt, style = NexusTheme.typography.titleLarge, color = gold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.options.chunked(2).forEachIndexed { rIdx, pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { cIdx, opt ->
                                val idxChoice = rIdx * 2 + cIdx
                                NexusActionButton(
                                    text = opt,
                                    outlined = true,
                                    accentColor = gold,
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

            is BrainTrialSpec.MentalArithmeticTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = t.chainedExpression,
                        style = NexusTheme.typography.editorialDisplay,
                        color = gold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.options.chunked(2).forEachIndexed { rIdx, pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { cIdx, opt ->
                                val idxChoice = rIdx * 2 + cIdx
                                NexusActionButton(
                                    text = opt.toString(),
                                    outlined = true,
                                    accentColor = gold,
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

            is BrainTrialSpec.DualVigilanceTrial -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = BilingualText("هدف بحرانی: نماد ◈ همراه با عدد زوج", "Critical Target: Shape ◈ AND Even Number").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "${t.upperShapeCode}   •   ${t.lowerNumber}",
                        style = NexusTheme.typography.editorialDisplay,
                        color = gold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexusActionButton(
                        text = BilingualText("هدف بحرانی!", "Critical Target").resolve(lang),
                        accentColor = gold,
                        modifier = Modifier.weight(1f),
                        onClick = { commitObservationAndAdvance(SystemClock.elapsedRealtimeNanos(), t.isCriticalTarget, true, t.isCriticalTarget, "VIGILANCE") }
                    )
                    NexusActionButton(
                        text = BilingualText("غیره / عبور", "Non-Target").resolve(lang),
                        outlined = true,
                        accentColor = NexusPalette.SoftLavender,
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
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = NexusPalette.ChampagneGold
    val summary = state.lastOutcome?.psychometricSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = gold) {
            Text(
                text = BilingualText("گزارش کنترل اجرایی و کارایی شناختی", "Executive Control & Chronometric Telemetry").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = gold
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (summary != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "IES ${String.format(Locale.US, "%.0f", summary.inverseEfficiencyScoreMs)} ms",
                        style = NexusTheme.typography.metricTabularLarge,
                        color = gold
                    )
                    Text(
                        text = "${(summary.accuracy * 100).toInt()}% Acc",
                        style = NexusTheme.typography.metricTabularLarge,
                        color = NexusPalette.SoftLavender
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Median RT: ${String.format(Locale.US, "%.0f", summary.medianRtMs)} ms (IQR ${String.format(Locale.US, "%.0f", summary.iqrRtMs)} ms) • d' = ${String.format(Locale.US, "%.2f", summary.dPrime)} • K = ${String.format(Locale.US, "%.2f", summary.cowanCapacityK)}",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.inkPrimary
                )
                summary.switchCostMs?.let { sc ->
                    Text("Monsell Switch Cost: ${String.format(Locale.US, "%.1f", sc)} ms", style = NexusTheme.typography.metricTabularSmall, color = NexusPalette.SoftLavender)
                }
                summary.congruenceEffectMs?.let { cc ->
                    Text("Interference / Congruence Cost: ${String.format(Locale.US, "%.1f", cc)} ms", style = NexusTheme.typography.metricTabularSmall, color = NexusPalette.SoftLavender)
                }
                Text(
                    text = "Commission Errors: ${summary.commissionErrors} • Omission Errors: ${summary.omissionErrors} • Lapses (>3 MAD): ${summary.lapseCount}",
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
        }

        if (state.lastCleanRtsMs.isNotEmpty()) {
            NexusSpecularCard {
                NexusRtHistogramChart(
                    reactionTimesMs = state.lastCleanRtsMs,
                    accentColor = gold,
                    modifier = Modifier.fillMaxWidth().height(120.dp)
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

        NexusActionButton(
            text = BilingualText("بازگشت به آزمایشگاه ذهن", "Return to BRAIN Lab").resolve(lang),
            accentColor = gold,
            modifier = Modifier.fillMaxWidth(),
            onClick = onDone
        )
        Spacer(modifier = Modifier.height(80.dp))
    }
}
