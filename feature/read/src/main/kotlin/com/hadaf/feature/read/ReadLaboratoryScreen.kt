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
import androidx.compose.runtime.mutableIntStateOf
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
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.GlassBoxAdaptationCard
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.ReadingExerciseSessionSpec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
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
import java.util.Locale
import javax.inject.Inject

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
    val recentSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val selectedExercise: ExerciseId = ExerciseId.READ_PACED_CONTROLLED,
    val activeDifficulty: Int = 2,
    val isPracticeMode: Boolean = false,
    val activeSeed: Long = 0L,
    val activeSessionSpec: ReadingExerciseSessionSpec? = null,
    val lastOutcome: CommittedSessionOutcome? = null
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
            recentSessions = history.take(12)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReadLabUiState()
    )

    fun selectExercise(exerciseId: ExerciseId) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            internalState.update {
                it.copy(
                    stage = ReadStageMode.BRIEFING,
                    selectedExercise = exerciseId,
                    activeDifficulty = lvl
                )
            }
        }
    }

    fun startReadingArena(language: AppLanguage, isPractice: Boolean) {
        val current = internalState.value
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = uiState.value.recentSessions.size + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(
            current.selectedExercise,
            current.activeDifficulty,
            ordinal,
            domain
        )
        val sessionSpec = LaboratoryTrialGenerators.generateReadingSession(
            exerciseId = current.selectedExercise,
            language = language,
            difficultyLevel = current.activeDifficulty,
            seedDomain = domain,
            sessionOrdinal = ordinal
        )
        internalState.update {
            it.copy(
                stage = ReadStageMode.ACTIVE_READING_ARENA,
                isPracticeMode = isPractice,
                activeSeed = seed,
                activeSessionSpec = sessionSpec
            )
        }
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
            internalState.update {
                it.copy(
                    stage = ReadStageMode.POST_SESSION_TELEMETRY,
                    lastOutcome = outcome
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
    }
}

@Composable
fun ReadLaboratoryScreen(
    viewModel: ReadLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    when (state.stage) {
        ReadStageMode.OVERVIEW -> ReadOverviewContent(
            state = state,
            onSelect = {
                feedback.triggerLabAction(LaboratoryId.READ)
                viewModel.selectExercise(it)
            }
        )
        ReadStageMode.BRIEFING -> ReadBriefingContent(
            exerciseId = state.selectedExercise,
            difficulty = state.activeDifficulty,
            onBack = viewModel::returnToOverview,
            onStartPractice = { viewModel.startReadingArena(lang, isPractice = true) },
            onStartFull = { viewModel.startReadingArena(lang, isPractice = false) }
        )
        ReadStageMode.ACTIVE_READING_ARENA -> {
            val spec = state.activeSessionSpec
            if (spec != null) {
                ReadChronometricArena(
                    sessionSpec = spec,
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
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun ReadOverviewContent(
    state: ReadLabUiState,
    onSelect: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = colors.prestigeGold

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
                    focusedLab = LaboratoryId.READ,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(LaboratoryId.READ.title.resolve(lang), style = NexusTheme.typography.editorialDisplay, color = gold)
            Text(LaboratoryId.READ.subtitle.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
        }

        ExerciseId.byLaboratory(LaboratoryId.READ).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = state.exercises.firstOrNull { it.exerciseId == exId.id }?.currentDifficultyLevel ?: 2
            NexusSpecularCard(
                accentBorderOverride = gold.copy(alpha = 0.45f),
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
                text = BilingualText("گزارش جلسات اخیر مطالعه", "Recent READ Telemetry Log").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.recentSessions.take(5).forEach { rel ->
                val errStr = String.format(Locale.US, "ERR %.0f", rel.metric?.effectiveReadingRate ?: 0.0)
                val validBadge = if (rel.metric?.isValidForPersonalRecord == true) "VALID" else "SKIM/PRACTICE"
                NexusSpecularCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(rel.session.exerciseId, style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                        Text("$errStr • $validBadge", style = NexusTheme.typography.metricTabularSmall, color = gold)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun ReadBriefingContent(
    exerciseId: ExerciseId,
    difficulty: Int,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(exerciseId)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = colors.prestigeGold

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
            Text("Calibrated Level: $difficulty / 10 • Anti-Skimming Guardrail (<60% = Invalid)", style = NexusTheme.typography.metricTabularSmall, color = gold)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("تمرین آزمایشی", "Practice").resolve(lang),
                outlined = true,
                accentColor = gold,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("آغاز مطالعه و سنجش", "Start Reading").resolve(lang),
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
private fun ReadChronometricArena(
    sessionSpec: ReadingExerciseSessionSpec,
    feedback: SynestheticFeedbackController,
    onAbort: () -> Unit,
    onComplete: (startedEpochMs: Long, readingDurationNanos: Long, questionOutcomes: List<Boolean>, recallText: String) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = colors.prestigeGold
    val protocol = HadafScientificCatalog.protocolFor(sessionSpec.exerciseId)

    val startedWallMs = remember(sessionSpec) { System.currentTimeMillis() }
    val readingStartNanos = remember(sessionSpec) { SystemClock.elapsedRealtimeNanos() }
    var capturedReadingNanos by remember(sessionSpec) { mutableLongStateOf(0L) }

    // Phases: "READING" -> ("CONSOLIDATION_DELAY" -> "FREE_RECALL") -> "QUESTIONS"
    var phase by remember(sessionSpec) { mutableStateOf("READING") }
    var liveWpm by remember(sessionSpec) { mutableIntStateOf(sessionSpec.calibratedTargetWpm) }
    var rsvpIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    var spotlightWordIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    var distractorTick by remember(sessionSpec) { mutableIntStateOf(0) }
    var delayRemainingSec by remember(sessionSpec) { mutableIntStateOf(sessionSpec.recallDelaySeconds) }
    var recallInput by remember(sessionSpec) { mutableStateOf("") }
    var qIndex by remember(sessionSpec) { mutableIntStateOf(0) }
    val qOutcomes = remember(sessionSpec) { mutableStateListOf<Boolean>() }

    val words = remember(sessionSpec.passage.bodyText) {
        sessionSpec.passage.bodyText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    // RSVP ORP progression loop
    LaunchedEffect(phase, sessionSpec.exerciseId, liveWpm) {
        if (phase == "READING" && sessionSpec.exerciseId == ExerciseId.READ_RSVP_ORP) {
            val tokens = ReadingPsychometricsEngine.tokenizeForRsvp(sessionSpec.passage.bodyText, liveWpm)
            while (rsvpIndex < tokens.size) {
                delay(tokens[rsvpIndex].recommendedDurationMs)
                rsvpIndex++
            }
            capturedReadingNanos = (SystemClock.elapsedRealtimeNanos() - readingStartNanos).coerceAtLeast(1_000_000L)
            phase = "QUESTIONS"
        }
    }

    // Spotlight word-pacing loop for READ_PACED_CONTROLLED and READ_ADAPTIVE_PACE
    LaunchedEffect(phase, sessionSpec.spotlightLinePacingEnabled, liveWpm) {
        if (phase == "READING" && sessionSpec.spotlightLinePacingEnabled) {
            while (spotlightWordIndex < words.size) {
                val msPerWord = (60_000L / liveWpm.coerceAtLeast(100)).coerceAtLeast(70L)
                delay(msPerWord)
                spotlightWordIndex++
            }
        }
    }

    // Peripheral visual distractor stream for READ_DISTRACTOR_RESILIENT
    LaunchedEffect(phase, sessionSpec.peripheralDistractorsEnabled) {
        if (phase == "READING" && sessionSpec.peripheralDistractorsEnabled) {
            while (true) {
                delay(420L)
                distractorTick++
            }
        }
    }

    // Consolidation countdown for READ_IMMEDIATE_DELAYED_RECALL & READ_LONG_TERM_RETENTION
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ArenaPrecisionHeader(
            labTitle = "READ • EDITORIAL CHRONOMETRY",
            exerciseName = protocol.name.resolve(lang),
            progressLabel = "$liveWpm WPM",
            accentColor = gold,
            onAbort = onAbort
        )

        when (phase) {
            "READING" -> {
                if (sessionSpec.exerciseId == ExerciseId.READ_RSVP_ORP) {
                    val token = sessionSpec.rsvpTokens.getOrNull(rsvpIndex.coerceAtMost(sessionSpec.rsvpTokens.lastIndex))
                    NexusSpecularCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorderOverride = gold
                    ) {
                        Text(
                            text = BilingualText(
                                "نگاه را روی حرف طلایی (نقطه بازشناسی بهینه ORP) ثابت نگه دارید",
                                "Hold gaze steady on the Champagne Gold ORP focal glyph"
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkMuted
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceRecessed),
                            contentAlignment = Alignment.Center
                        ) {
                            if (token != null) {
                                val rsvpStyled = buildAnnotatedString {
                                    withStyle(SpanStyle(color = colors.inkPrimary)) { append(token.prefixSegment) }
                                    withStyle(SpanStyle(color = NexusPalette.ChampagneGold, fontWeight = FontWeight.Bold)) {
                                        append(token.focalGlyph)
                                    }
                                    withStyle(SpanStyle(color = colors.inkPrimary)) { append(token.suffixSegment) }
                                }
                                Text(
                                    text = rsvpStyled,
                                    style = NexusTheme.typography.editorialDisplay
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Word ${rsvpIndex + 1} / ${sessionSpec.rsvpTokens.size}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = gold
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (sessionSpec.peripheralDistractorsEnabled) {
                            val noiseTokens = listOf("◈ 73 Δ", "Ψ 19 Ω", "Λ 84 Θ", "Φ 42 ✦")
                            Text(
                                text = noiseTokens[distractorTick % noiseTokens.size],
                                style = NexusTheme.typography.metricTabularSmall,
                                color = colors.kineticAccent.copy(alpha = 0.42f)
                            )
                        }

                        NexusSpecularCard(accentBorderOverride = gold.copy(alpha = 0.55f)) {
                            Text(
                                text = sessionSpec.passage.title,
                                style = NexusTheme.typography.titleLarge,
                                color = gold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            val styledPassage = buildAnnotatedString {
                                words.forEachIndexed { idx, w ->
                                    val inSpotlight = !sessionSpec.spotlightLinePacingEnabled ||
                                        (idx in (spotlightWordIndex - 2)..(spotlightWordIndex + 3))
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

                        if (sessionSpec.exerciseId == ExerciseId.READ_ADAPTIVE_PACE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NexusActionButton(
                                    text = "-30 WPM",
                                    outlined = true,
                                    accentColor = gold,
                                    modifier = Modifier.weight(1f),
                                    onClick = { liveWpm = (liveWpm - 30).coerceAtLeast(120) }
                                )
                                NexusActionButton(
                                    text = "+30 WPM",
                                    outlined = true,
                                    accentColor = gold,
                                    modifier = Modifier.weight(1f),
                                    onClick = { liveWpm = (liveWpm + 30).coerceAtMost(650) }
                                )
                            }
                        }

                        NexusActionButton(
                            text = BilingualText("پایان مطالعه و ورود به راستی‌آزمایی درک", "Finish Reading → Verify Comprehension").resolve(lang),
                            accentColor = gold,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = ::transitionOutOfReading
                        )
                    }
                }
            }

            "CONSOLIDATION_DELAY" -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = BilingualText("وقفه تثبیت حافظه معنایی...", "Semantic Consolidation Buffer...").resolve(lang),
                        style = NexusTheme.typography.titleLarge,
                        color = gold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${delayRemainingSec}s",
                        style = NexusTheme.typography.metricTabularLarge,
                        color = colors.inkPrimary
                    )
                }
            }

            "FREE_RECALL" -> {
                NexusSpecularCard(accentBorderOverride = gold) {
                    Text(
                        text = BilingualText("کلیدواژه‌ها و مفاهیم اصلی متن را از حافظه بنویسید:", "Type key concepts and terms recalled from the passage:").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    BasicTextField(
                        value = recallInput,
                        onValueChange = { recallInput = it },
                        textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                        cursorBrush = SolidColor(gold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, gold.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    NexusActionButton(
                        text = BilingualText("ادامه به پرسش‌های تحلیلی", "Continue to Analytical Questions").resolve(lang),
                        accentColor = gold,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { phase = "QUESTIONS" }
                    )
                }
            }

            "QUESTIONS" -> {
                val questions = sessionSpec.passage.questions
                val currentQ = questions.getOrNull(qIndex)
                if (currentQ != null) {
                    NexusSpecularCard(accentBorderOverride = gold) {
                        Text(
                            text = "${currentQ.cognitiveType.name} • (${qIndex + 1}/${questions.size})",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = gold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = currentQ.prompt,
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            currentQ.options.forEachIndexed { optIdx, optText ->
                                NexusActionButton(
                                    text = optText,
                                    outlined = true,
                                    accentColor = gold,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        val ok = optIdx == currentQ.correctOptionIndex
                                        if (ok) feedback.triggerTargetLocked() else feedback.triggerCognitiveError()
                                        qOutcomes.add(ok)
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
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val gold = colors.prestigeGold
    val summary = state.lastOutcome?.readingSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (summary != null) {
            val isInvalidSkim = summary.validityStatus == ReadingValidityStatus.SKIMMING_INVALID
            NexusSpecularCard(
                accentBorderOverride = if (isInvalidSkim) colors.errorCrimson else gold
            ) {
                Text(
                    text = if (isInvalidSkim) {
                        BilingualText("مرور سطحی / جلسه نامعتبر (<60%)", "SKIMMING / INVALID SESSION (<60%)").resolve(lang)
                    } else {
                        BilingualText("گزارش نرخ مطالعه موثر (ERR)", "Verified Effective Reading Rate (ERR)").resolve(lang)
                    },
                    style = NexusTheme.typography.editorialDisplay,
                    color = if (isInvalidSkim) colors.errorCrimson else gold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "ERR ${String.format(Locale.US, "%.0f", summary.effectiveReadingRate)}",
                        style = NexusTheme.typography.metricTabularLarge,
                        color = if (isInvalidSkim) colors.errorCrimson else gold
                    )
                    Text(
                        text = "${(summary.comprehensionAccuracy * 100).toInt()}% Comp",
                        style = NexusTheme.typography.metricTabularLarge,
                        color = colors.inkPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Raw WPM: ${String.format(Locale.US, "%.0f", summary.rawWpm)} • Recall: ${(summary.recallAccuracy * 100).toInt()}% • Readability Band: ${String.format(Locale.US, "%.1f", summary.readabilityScore)}",
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = summary.diagnosticFeedback.resolve(lang),
                    style = NexusTheme.typography.bodyPrimary,
                    color = if (isInvalidSkim) colors.errorCrimson else colors.inkPrimary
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
            text = BilingualText("بازگشت به آزمایشگاه مطالعه", "Return to READ Lab").resolve(lang),
            accentColor = gold,
            modifier = Modifier.fillMaxWidth(),
            onClick = onDone
        )
        Spacer(modifier = Modifier.height(80.dp))
    }
}
