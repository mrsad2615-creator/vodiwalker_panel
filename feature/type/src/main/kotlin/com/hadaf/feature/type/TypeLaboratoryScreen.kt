package com.hadaf.feature.type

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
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
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.KeystrokeHeatmapPanel
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.TypingDrillPromptSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.typing.KeystrokeEventRecord
import com.hadaf.domain.psychometrics.typing.PersianOrthographyNormalizer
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

enum class TypeStageMode {
    OVERVIEW,
    BRIEFING,
    ACTIVE_ARENA,
    POST_SESSION_TELEMETRY
}

@Immutable
data class TypeLabUiState(
    val stage: TypeStageMode = TypeStageMode.OVERVIEW,
    val exercises: List<ExerciseDefinition> = emptyList(),
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.TYPE_CHRONOMETRIC_SPRINT,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val customCorpusText: String = "",
    val historicalWeakDigraphs: List<String> = emptyList(),
    val activeDrillSpec: TypingDrillPromptSpec? = null,
    val lastOutcome: CommittedSessionOutcome? = null
)

@HiltViewModel
class TypeLaboratoryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val internalState = MutableStateFlow(TypeLabUiState())

    val uiState: StateFlow<TypeLabUiState> = combine(
        internalState,
        repository.observeExercisesByLab(LaboratoryId.TYPE),
        repository.observeLabSessions(LaboratoryId.TYPE),
        repository.observePrimaryPreferences()
    ) { local, dbExercises, history, pref ->
        local.copy(
            exercises = dbExercises,
            recentSessions = history.take(12),
            customCorpusText = pref?.customTypingCorpus.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TypeLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            internalState.update {
                it.copy(
                    stage = TypeStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeDifficulty = lvl
                )
            }
        }
    }

    fun saveCustomCorpus(text: String) {
        viewModelScope.launch {
            repository.updateCustomTypingCorpus(text)
        }
    }

    fun startDrill(language: AppLanguage, isPractice: Boolean) {
        val current = uiState.value
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = current.recentSessions.size + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(
            current.selectedExercise,
            current.activeDifficulty,
            ordinal,
            domain
        )
        val drill = LaboratoryTrialGenerators.generateTypingDrill(
            exerciseId = current.selectedExercise,
            language = language,
            difficultyLevel = current.activeDifficulty,
            historicalWeakDigraphs = current.historicalWeakDigraphs,
            customUserCorpus = current.customCorpusText,
            seedDomain = domain,
            sessionOrdinal = ordinal
        )
        internalState.update {
            it.copy(
                stage = TypeStageMode.ACTIVE_ARENA,
                isPracticeMode = isPractice,
                activeSeed = seed,
                activeDrillSpec = drill
            )
        }
    }

    fun finishDrill(
        startedEpochMs: Long,
        durationNanos: Long,
        targetText: String,
        typedText: String,
        keystrokes: List<KeystrokeEventRecord>
    ) {
        val current = internalState.value
        viewModelScope.launch {
            val outcome = repository.recordTypingSession(
                exerciseId = current.selectedExercise,
                difficultyLevel = current.activeDifficulty,
                seedDomain = if (current.isPracticeMode) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING,
                deterministicSeed = current.activeSeed,
                isPractice = current.isPracticeMode,
                startedAtEpochMs = startedEpochMs,
                durationNanos = durationNanos,
                targetText = targetText,
                finalTypedText = typedText,
                keystrokes = keystrokes
            )
            val weakDg = outcome.typingSummary?.slowestDigraphs?.map { it.digraph }.orEmpty()
            internalState.update {
                it.copy(
                    stage = TypeStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome,
                    historicalWeakDigraphs = weakDg.ifEmpty { it.historicalWeakDigraphs }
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
        internalState.update { it.copy(stage = TypeStageMode.OVERVIEW) }
    }
}

@Composable
fun TypeLaboratoryScreen(
    viewModel: TypeLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    when (state.stage) {
        TypeStageMode.OVERVIEW -> TypeOverviewContent(
            state = state,
            onSelect = {
                feedback.triggerKeystroke()
                viewModel.selectExercise(it)
            }
        )
        TypeStageMode.BRIEFING -> TypeBriefingContent(
            state = state,
            onSaveCustomCorpus = viewModel::saveCustomCorpus,
            onBack = viewModel::returnToOverview,
            onStartPractice = { viewModel.startDrill(lang, isPractice = true) },
            onStartFull = { viewModel.startDrill(lang, isPractice = false) }
        )
        TypeStageMode.ACTIVE_ARENA -> {
            val drill = state.activeDrillSpec
            if (drill != null) {
                TypeChronometricArena(
                    drill = drill,
                    feedback = feedback,
                    onAbort = viewModel::returnToOverview,
                    onComplete = { startMs, durNs, typed, events ->
                        feedback.triggerMastery()
                        viewModel.finishDrill(startMs, durNs, drill.targetText, typed, events)
                    }
                )
            }
        }
        TypeStageMode.POST_SESSION_TELEMETRY -> TypeTelemetryReport(
            state = state,
            onGovern = viewModel::governAdaptation,
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun TypeOverviewContent(
    state: TypeLabUiState,
    onSelect: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.ElectricViolet
    val mint = NexusPalette.LaserMint

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            Box(modifier = Modifier.fillMaxWidth().height(145.dp)) {
                NexusCore3DViewport(
                    modifier = Modifier.fillMaxSize(),
                    focusedLab = LaboratoryId.TYPE,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(LaboratoryId.TYPE.title.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = mint)
            Text(LaboratoryId.TYPE.subtitle.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
        }

        ExerciseId.byLaboratory(LaboratoryId.TYPE).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = state.exercises.firstOrNull { it.exerciseId == exId.id }?.currentDifficultyLevel ?: 2
            NexusSpecularCard(
                accentBorderOverride = accent.copy(alpha = 0.5f),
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
                Text(
                    text = "Level $lvl/10 • ${exId.primaryMetricLabel.resolve(lang)}",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = mint
                )
            }
        }

        if (state.recentSessions.isNotEmpty()) {
            Text(
                text = BilingualText("گزارش جلسات اخیر تایپ", "Recent TYPE Telemetry Log").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.recentSessions.take(5).forEach { rel ->
                val netWpm = String.format(Locale.US, "%.1f WPM", rel.metric?.netWpm ?: 0.0)
                val accPct = ((rel.metric?.accuracy ?: 0.0) * 100).toInt()
                NexusSpecularCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(rel.session.exerciseId, style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                        Text("$netWpm • $accPct%", style = NexusTheme.typography.metricTabularSmall, color = mint)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun TypeBriefingContent(
    state: TypeLabUiState,
    onSaveCustomCorpus: (String) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(state.selectedExercise)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.ElectricViolet
    var customDraft by remember(state.customCorpusText) { mutableStateOf(state.customCorpusText) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            EvidenceBadgeChip(tier = state.selectedExercise.defaultEvidenceTier)
            Spacer(modifier = Modifier.height(8.dp))
            Text(spec.name.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = colors.inkPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(spec.cognitiveMechanism.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            spec.instructions.forEachIndexed { idx, s ->
                Text("${idx + 1}. ${s.resolve(lang)}", style = NexusTheme.typography.bodyPrimary, color = colors.inkPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(spec.limitationSummary.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.prestigeGold)
        }

        if (state.selectedExercise == ExerciseId.TYPE_CUSTOM_CORPUS) {
            NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
                Text(
                    text = BilingualText("ورود متن دلخواه آفلاین (با نرمال‌سازی خودکار نیم‌فاصله)", "Custom Offline Corpus Input (Auto-ZWNJ Normalization)").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = NexusPalette.LaserMint
                )
                Spacer(modifier = Modifier.height(8.dp))
                BasicTextField(
                    value = customDraft,
                    onValueChange = {
                        customDraft = it
                        onSaveCustomCorpus(it)
                    },
                    textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                    cursorBrush = SolidColor(NexusPalette.LaserMint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceRecessed)
                        .border(1.dp, NexusPalette.LaserMint.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("تمرین آزمایشی", "Practice").resolve(lang),
                outlined = true,
                accentColor = NexusPalette.LaserMint,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("آغاز آزمون زمان‌سنجی", "Start Sprint").resolve(lang),
                accentColor = accent,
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
private fun TypeChronometricArena(
    drill: TypingDrillPromptSpec,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, durationNanos: Long, typedText: String, List<KeystrokeEventRecord>) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val spec = HadafScientificCatalog.protocolFor(drill.exerciseId)
    val normTarget = remember(drill.targetText) {
        PersianOrthographyNormalizer.normalizeText(drill.targetText)
    }

    var typedValue by remember(drill) { mutableStateOf("") }
    var firstKeyNanos by remember(drill) { mutableLongStateOf(0L) }
    var elapsedSec by remember(drill) { mutableLongStateOf(0L) }
    var metronomeBeatOn by remember(drill) { mutableStateOf(false) }
    val startedWallMs = remember(drill) { System.currentTimeMillis() }
    val keystrokes = remember(drill) { mutableStateListOf<KeystrokeEventRecord>() }

    // Monotonic sprint timer starts strictly on first keystroke
    LaunchedEffect(firstKeyNanos) {
        if (firstKeyNanos > 0L) {
            while (true) {
                delay(200L)
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val sec = (nowNs - firstKeyNanos) / 1_000_000_000L
                elapsedSec = sec
                if (sec >= drill.durationLimitSeconds) {
                    onComplete(startedWallMs, nowNs - firstKeyNanos, typedValue, keystrokes.toList())
                    break
                }
            }
        }
    }

    // Metronome rhythmic cadence pulse for TYPE_METRONOMIC_RHYTHM
    LaunchedEffect(drill.metronomeTargetIkiMs) {
        val beatMs = drill.metronomeTargetIkiMs ?: return@LaunchedEffect
        while (true) {
            metronomeBeatOn = !metronomeBeatOn
            delay(beatMs)
        }
    }

    fun handleInputMutation(newRawText: String) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        if (firstKeyNanos == 0L && newRawText.isNotEmpty()) {
            firstKeyNanos = nowNs
        }
        val normNew = PersianOrthographyNormalizer.normalizeText(newRawText)
        val normOld = PersianOrthographyNormalizer.normalizeText(typedValue)

        if (normNew.length < normOld.length) {
            feedback.triggerKeystroke()
            keystrokes.add(
                KeystrokeEventRecord(
                    sequenceIndex = keystrokes.size,
                    timestampNanos = nowNs,
                    inputChar = null,
                    isBackspace = true,
                    expectedChar = null,
                    isCorrectAfterNormalization = true
                )
            )
            typedValue = normNew
        } else if (normNew.length > normOld.length) {
            val addedChar = normNew.last()
            val pos = normNew.lastIndex
            val expected = normTarget.getOrNull(pos)
            val isOk = expected == addedChar
            if (isOk) feedback.triggerKeystroke() else feedback.triggerCognitiveError()

            keystrokes.add(
                KeystrokeEventRecord(
                    sequenceIndex = keystrokes.size,
                    timestampNanos = nowNs,
                    inputChar = addedChar,
                    isBackspace = false,
                    expectedChar = expected,
                    isCorrectAfterNormalization = isOk
                )
            )

            // Zero-error reset enforcement on TYPE_PRECISION_ACCURACY
            if (drill.zeroErrorResetEnabled && !isOk) {
                typedValue = ""
                return
            }

            typedValue = normNew
            if (normNew.length >= normTarget.length) {
                val durNs = if (firstKeyNanos > 0L) (nowNs - firstKeyNanos).coerceAtLeast(100_000_000L) else 500_000_000L
                onComplete(startedWallMs, durNs, normNew, keystrokes.toList())
            }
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
            labTitle = "TYPE • KEYSTROKE CHRONOMETRY",
            exerciseName = spec.name.resolve(lang),
            progressLabel = "${drill.durationLimitSeconds - elapsedSec}s",
            accentColor = NexusPalette.LaserMint,
            onAbort = onAbort
        )

        if (drill.metronomeTargetIkiMs != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Target Cadence IKI: ${drill.metronomeTargetIkiMs} ms",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = NexusPalette.LaserMint
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (metronomeBeatOn) NexusPalette.LaserMint else colors.surfaceRecessed)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("PULSE", style = NexusTheme.typography.metricTabularSmall, color = NexusPalette.ObsidianBlack)
                }
            }
        }

        // Character-by-character highlighted reference prompt (ZWNJ visibly indicated with subtle gold marker)
        val highlightedTarget = buildAnnotatedString {
            for (i in normTarget.indices) {
                val ch = normTarget[i]
                val displayGlyph = if (ch == PersianOrthographyNormalizer.ZWNJ) "‌" else ch.toString()
                val charColor = when {
                    i >= typedValue.length -> colors.inkSecondary
                    drill.maskedBlindEcho -> NexusPalette.SoftLavender
                    typedValue[i] == ch -> NexusPalette.LaserMint
                    else -> colors.errorCrimson
                }
                withStyle(SpanStyle(color = charColor)) {
                    append(displayGlyph)
                }
            }
        }

        NexusSpecularCard(accentBorderOverride = NexusPalette.ElectricViolet) {
            Text(
                text = highlightedTarget,
                style = NexusTheme.typography.bodyReading
            )
        }

        // Input Arena Field (masked in Blind mode)
        NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
            BasicTextField(
                value = if (drill.maskedBlindEcho) "•".repeat(typedValue.length) else typedValue,
                onValueChange = { incoming ->
                    if (drill.maskedBlindEcho) {
                        // Reconstruct underlying delta when masked
                        if (incoming.length < typedValue.length) {
                            handleInputMutation(typedValue.dropLast(1))
                        } else if (incoming.length > typedValue.length) {
                            val tail = incoming.last()
                            if (tail != '•') {
                                handleInputMutation(typedValue + tail)
                            }
                        }
                    } else {
                        handleInputMutation(incoming)
                    }
                },
                textStyle = NexusTheme.typography.bodyReading.copy(color = colors.inkPrimary),
                cursorBrush = SolidColor(NexusPalette.LaserMint),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .padding(4.dp)
            )
        }

        // Dedicated Persian ZWNJ (نیم‌فاصله U+200C) Instant Trigger Bar + Manual Finish
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NexusActionButton(
                text = BilingualText("درج نیم‌فاصله (ZWNJ)", "Insert ZWNJ (U+200C)").resolve(lang),
                outlined = true,
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = { handleInputMutation(typedValue + PersianOrthographyNormalizer.ZWNJ) }
            )
            NexusActionButton(
                text = BilingualText("ثبت و پایان", "Finish").resolve(lang),
                accentColor = NexusPalette.ElectricViolet,
                enabled = typedValue.isNotEmpty(),
                modifier = Modifier.weight(1f),
                onClick = {
                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    val durNs = if (firstKeyNanos > 0L) (nowNs - firstKeyNanos).coerceAtLeast(100_000_000L) else 500_000_000L
                    onComplete(startedWallMs, durNs, typedValue, keystrokes.toList())
                }
            )
        }
    }
}

@Composable
private fun TypeTelemetryReport(
    state: TypeLabUiState,
    onGovern: (AdaptationUserAction) -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val summary = state.lastOutcome?.typingSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
            Text(
                text = BilingualText("گزارش پویایی کلیدزنی و ریتم حرکتی", "Keystroke Dynamics & Ergonomic Telemetry").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = NexusPalette.LaserMint
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (summary != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Net ${String.format(Locale.US, "%.1f", summary.netWpm)} WPM", style = NexusTheme.typography.metricTabularLarge, color = colors.prestigeGold)
                    Text("${(summary.accuracy * 100).toInt()}% Acc", style = NexusTheme.typography.metricTabularLarge, color = NexusPalette.LaserMint)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Gross WPM: ${String.format(Locale.US, "%.1f", summary.grossWpm)} • CPM: ${String.format(Locale.US, "%.0f", summary.cpm)} • Efficiency: ${(summary.keystrokeEfficiency * 100).toInt()}%",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = "Median IKI: ${String.format(Locale.US, "%.0f", summary.medianIkiMs)} ms • IKI CV (Rhythm): ${String.format(Locale.US, "%.2f", summary.ikiCoefficientOfVariation)} • ZWNJ Fidelity: ${(summary.zwnjFidelity * 100).toInt()}%",
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
                Text(
                    text = "Error Recovery Rate: ${(summary.errorRecoveryRate * 100).toInt()}% • Recovery Latency: ${String.format(Locale.US, "%.0f", summary.meanErrorRecoveryLatencyMs)} ms",
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )

                if (summary.keyHeatmap.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    KeystrokeHeatmapPanel(cells = summary.keyHeatmap)
                }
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
            text = BilingualText("بازگشت به آزمایشگاه تایپ", "Return to TYPE Lab").resolve(lang),
            accentColor = NexusPalette.ElectricViolet,
            modifier = Modifier.fillMaxWidth(),
            onClick = onDone
        )
        Spacer(modifier = Modifier.height(80.dp))
    }
}
