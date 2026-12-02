package com.hadaf.feature.type

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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
import com.hadaf.core.designsystem.components.LabTopAppBar
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.QuickDifficultySelector
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusFormat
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
            recentSessions = history.take(10),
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

    fun setManualDifficulty(level: Int) {
        internalState.update { it.copy(activeDifficulty = level.coerceIn(1, 10)) }
    }

    fun saveCustomCorpus(text: String) {
        viewModelScope.launch {
            repository.updateCustomTypingCorpus(text)
        }
    }

    fun quickStartExercise(exerciseId: ExerciseId, language: AppLanguage) {
        viewModelScope.launch {
            val lvl = repository.getExerciseDifficulty(exerciseId)
            launchDrill(exerciseId, lvl, language, isPractice = false)
        }
    }

    fun startDrill(language: AppLanguage, isPractice: Boolean) {
        val current = internalState.value
        launchDrill(current.selectedExercise, current.activeDifficulty, language, isPractice)
    }

    private fun launchDrill(exerciseId: ExerciseId, difficulty: Int, language: AppLanguage, isPractice: Boolean) {
        val current = uiState.value
        val domain = if (isPractice) StimulusSeedDomain.PRACTICE else StimulusSeedDomain.ADAPTIVE_TRAINING
        val ordinal = current.recentSessions.size + 1
        val seed = LaboratoryTrialGenerators.deriveDeterministicSeed(exerciseId, difficulty, ordinal, domain)
        val drill = LaboratoryTrialGenerators.generateTypingDrill(
            exerciseId = exerciseId,
            language = language,
            difficultyLevel = difficulty,
            historicalWeakDigraphs = current.historicalWeakDigraphs,
            customUserCorpus = current.customCorpusText,
            seedDomain = domain,
            sessionOrdinal = ordinal
        )
        internalState.update {
            it.copy(
                stage = TypeStageMode.ACTIVE_ARENA,
                selectedExercise = exerciseId,
                activeDifficulty = difficulty,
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

private fun typeQuickRule(exerciseId: ExerciseId): BilingualText = when (exerciseId) {
    ExerciseId.TYPE_PRECISION_ACCURACY -> BilingualText(
        "بدون حتی یک اشتباه تایپ کن؛ با اولین خطا جمله از اول شروع می‌شود!",
        "Zero-error precision mode: any typo resets the line immediately!"
    )
    ExerciseId.TYPE_CHRONOMETRIC_SPRINT -> BilingualText(
        "جمله را با بیشترین سرعت و دقت تایپ کن؛ زمان با اولین کلید شروع می‌شود.",
        "Type the passage as fast and cleanly as possible; timer starts on first key."
    )
    ExerciseId.TYPE_WEAK_DIGRAPH -> BilingualText(
        "تمرین هدفمند روی ترکیب حروفی که در جلسات قبل کندتر تایپ کرده‌ای.",
        "Targeted drill focusing on your slowest two-letter transitions."
    )
    ExerciseId.TYPE_METRONOMIC_RHYTHM -> BilingualText(
        "هماهنگ با نبض سبز بالای صفحه، با ریتم یکنواخت و بدون شتاب‌زدگی تایپ کن.",
        "Keep a steady typing cadence aligned with the rhythmic pulse indicator."
    )
    ExerciseId.TYPE_BLIND_MASKED -> BilingualText(
        "حروف تایپ‌شده پنهان می‌شوند؛ به حافظه حرکتی دست‌هایت تکیه کن!",
        "Typed characters are masked—rely on pure touch-typing muscle memory!"
    )
    ExerciseId.TYPE_LEXICAL_FLUENCY -> BilingualText(
        "واژه‌های پرکاربرد پشت سر هم را روان و پیوسته تایپ کن.",
        "Type high-frequency core words in smooth bursts."
    )
    ExerciseId.TYPE_SYNTACTIC_ORTHOGRAPHY -> BilingualText(
        "تمرین تایپ استاندارد فارسی با رعایت دقیق «نیم‌فاصله» (دکمه نیم‌فاصله بالای کیبورد است).",
        "Master proper Persian half-space (ZWNJ) and punctuation placement."
    )
    ExerciseId.TYPE_ERROR_RECOVERY -> BilingualText(
        "اگر حرفی قرمز شد بلافاصله با Backspace اصلاحش کن و ادامه بده.",
        "Spot and correct any mistyped character cleanly without losing flow."
    )
    else -> BilingualText(
        "متن دلخواه خودت را وارد کن و سرعت تایپت را روی آن بسنج.",
        "Paste or write your own custom offline text to practice."
    )
}

@Composable
fun TypeLaboratoryScreen(
    onBack: () -> Unit = {},
    viewModel: TypeLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = NexusTheme.language
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    when (state.stage) {
        TypeStageMode.OVERVIEW -> TypeOverviewContent(
            state = state,
            onBack = onBack,
            onSelect = {
                feedback.triggerKeystroke()
                viewModel.selectExercise(it)
            },
            onQuickStart = {
                feedback.triggerKeystroke()
                viewModel.quickStartExercise(it, lang)
            }
        )
        TypeStageMode.BRIEFING -> TypeBriefingContent(
            state = state,
            onDifficultyChange = viewModel::setManualDifficulty,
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
                    onComplete = { startMs, durNs, typed, ks ->
                        feedback.triggerMastery()
                        viewModel.finishDrill(startMs, durNs, drill.targetText, typed, ks)
                    }
                )
            }
        }
        TypeStageMode.POST_SESSION_TELEMETRY -> TypeTelemetryReport(
            state = state,
            onGovern = viewModel::governAdaptation,
            onReplay = { viewModel.startDrill(lang, isPractice = false) },
            onDone = viewModel::returnToOverview
        )
    }
}

@Composable
private fun TypeOverviewContent(
    state: TypeLabUiState,
    onBack: () -> Unit,
    onSelect: (ExerciseId) -> Unit,
    onQuickStart: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.LaserMint

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LabTopAppBar(
            title = LaboratoryId.TYPE.title.resolve(lang),
            subtitle = LaboratoryId.TYPE.subtitle.resolve(lang),
            accentColor = accent,
            onBack = onBack
        )

        ExerciseId.byLaboratory(LaboratoryId.TYPE).forEach { exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = state.exercises.firstOrNull { it.exerciseId == exId.id }?.currentDifficultyLevel ?: 2
            NexusSpecularCard(
                accentBorderOverride = accent,
                onClick = { onSelect(exId) }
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
                            text = typeQuickRule(exId).resolve(lang),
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
                text = BilingualText("نتایج اخیر تایپ", "Recent Typing Runs").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            state.recentSessions.take(4).forEach { rel ->
                val wpmStr = NexusFormat.wpm(rel.metric?.netWpm ?: 0.0, lang)
                val accPct = NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang)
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
                        Text("$wpmStr • $accPct", style = NexusTheme.typography.metricTabularSmall, color = accent)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun TypeBriefingContent(
    state: TypeLabUiState,
    onDifficultyChange: (Int) -> Unit,
    onSaveCustomCorpus: (String) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFull: () -> Unit
) {
    val spec = HadafScientificCatalog.protocolFor(state.selectedExercise)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.LaserMint
    var customDraft by remember(state.customCorpusText) { mutableStateOf(state.customCorpusText) }
    var showScience by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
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
                text = BilingualText("روش انجام تمرین", "How to Play").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = accent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = typeQuickRule(state.selectedExercise).resolve(lang),
                style = NexusTheme.typography.bodyReading,
                color = colors.inkPrimary
            )
        }

        QuickDifficultySelector(
            level = state.activeDifficulty,
            accentColor = accent,
            onLevelChange = onDifficultyChange
        )

        if (state.selectedExercise == ExerciseId.TYPE_CUSTOM_CORPUS) {
            NexusSpecularCard(accentBorderOverride = accent) {
                Text(
                    text = BilingualText("متن دلخواه خود را وارد کنید:", "Enter Custom Practice Text:").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = accent
                )
                Spacer(modifier = Modifier.height(8.dp))
                BasicTextField(
                    value = customDraft,
                    onValueChange = {
                        customDraft = it
                        onSaveCustomCorpus(it)
                    },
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
            }
        }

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
                    EvidenceBadgeChip(tier = state.selectedExercise.defaultEvidenceTier)
                    Text(spec.cognitiveMechanism.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkSecondary)
                    Text(spec.limitationSummary.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("دست‌گرمی", "Warm-up").resolve(lang),
                outlined = true,
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            NexusActionButton(
                text = BilingualText("شروع تایپ ◀", "Start Sprint ▶").resolve(lang),
                accentColor = accent,
                modifier = Modifier.weight(1.3f),
                onClick = onStartFull
            )
        }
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
    val accent = NexusPalette.LaserMint
    val spec = HadafScientificCatalog.protocolFor(drill.exerciseId)
    val normTarget = remember(drill.targetText) {
        PersianOrthographyNormalizer.normalizeText(drill.targetText)
    }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var typedValue by remember(drill) { mutableStateOf("") }
    var firstKeyNanos by remember(drill) { mutableLongStateOf(0L) }
    var elapsedSec by remember(drill) { mutableLongStateOf(0L) }
    var metronomeBeatOn by remember(drill) { mutableStateOf(false) }
    val startedWallMs = remember(drill) { System.currentTimeMillis() }
    val keystrokes = remember(drill) { mutableStateListOf<KeystrokeEventRecord>() }

    // Auto-open the Android keyboard immediately upon entering the arena!
    LaunchedEffect(drill) {
        delay(150L)
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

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
        var normNew = PersianOrthographyNormalizer.normalizeText(newRawText)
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
            var addedChar = normNew.last()
            val pos = normNew.lastIndex
            val expected = normTarget.getOrNull(pos)

            // Smart mobile Persian keyboard assist: when not in strict ZWNJ drill, allow regular Space to satisfy ZWNJ
            if (!drill.requiresZwnjPrecision && expected == PersianOrthographyNormalizer.ZWNJ && addedChar == ' ') {
                addedChar = PersianOrthographyNormalizer.ZWNJ
                normNew = normNew.dropLast(1) + PersianOrthographyNormalizer.ZWNJ
            }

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

    // Live WPM & Accuracy calculation
    val liveDurationMin = if (firstKeyNanos > 0L) {
        ((SystemClock.elapsedRealtimeNanos() - firstKeyNanos).coerceAtLeast(500_000_000L) / 60_000_000_000.0)
    } else {
        0.0
    }
    val correctCount = typedValue.indices.count { i -> normTarget.getOrNull(i) == typedValue[i] }
    val liveWpm = if (liveDurationMin > 0.01) (correctCount / 5.0) / liveDurationMin else 0.0
    val liveAcc = if (typedValue.isEmpty()) 1.0 else correctCount.toDouble() / typedValue.length.toDouble()
    val nextExpectedIsZwnj = normTarget.getOrNull(typedValue.length) == PersianOrthographyNormalizer.ZWNJ

    // CRITICAL FIX: Build AnnotatedString on the SINGLE UNBROKEN normTarget string so Persian cursive letters NEVER split!
    val highlightedTarget = buildAnnotatedString {
        append(normTarget)
        for (i in normTarget.indices) {
            val charColor = when {
                i > typedValue.length -> colors.inkSecondary
                i == typedValue.length -> colors.prestigeGold
                drill.maskedBlindEcho -> NexusPalette.SoftLavender
                typedValue[i] == normTarget[i] -> accent
                else -> colors.errorCrimson
            }
            val deco = if (i == typedValue.length) TextDecoration.Underline else TextDecoration.None
            addStyle(
                SpanStyle(color = charColor, textDecoration = deco),
                start = i,
                end = i + 1
            )
        }
    }

    val remSec = (drill.durationLimitSeconds - elapsedSec).coerceAtLeast(0L).toInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ArenaPrecisionHeader(
            labTitle = LaboratoryId.TYPE.title.resolve(lang),
            exerciseName = spec.name.resolve(lang),
            progressLabel = if (lang == AppLanguage.FA) "${NexusFormat.int(remSec, lang)} ثانیه" else "${remSec}s",
            accentColor = accent,
            onAbort = onAbort,
            progressFraction = typedValue.length.toFloat() / normTarget.length.coerceAtLeast(1).toFloat()
        )

        // Compact Live Speed & Accuracy Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceElevated)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${BilingualText("سرعت:", "Speed:").resolve(lang)} ${NexusFormat.wpm(liveWpm, lang)}",
                style = NexusTheme.typography.metricTabularSmall,
                color = accent
            )
            Text(
                text = "${BilingualText("دقت:", "Accuracy:").resolve(lang)} ${NexusFormat.percent(liveAcc, lang)}",
                style = NexusTheme.typography.metricTabularSmall,
                color = if (liveAcc >= 0.90) accent else colors.prestigeGold
            )
            if (drill.metronomeTargetIkiMs != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (metronomeBeatOn) accent else colors.surfaceRecessed)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = BilingualText("ریتم", "Beat").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = if (metronomeBeatOn) NexusPalette.ObsidianBlack else colors.inkMuted
                    )
                }
            }
        }

        // Reference Prompt Card with 100% Intact Persian Cursive Shaping!
        NexusSpecularCard(
            accentBorderOverride = accent,
            onClick = {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        ) {
            if (nextExpectedIsZwnj && drill.requiresZwnjPrecision) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .clip(CircleShape)
                        .background(colors.prestigeGold.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = BilingualText("اکنون کلید «نیم‌فاصله» را بزنید", "Insert ZWNJ now").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.prestigeGold
                    )
                }
            }
            Text(
                text = highlightedTarget,
                style = NexusTheme.typography.bodyReading
            )
        }

        // Active Input Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceElevated)
                .border(1.5.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .clickable {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
                .padding(14.dp)
        ) {
            if (typedValue.isEmpty()) {
                Text(
                    text = BilingualText("اینجا تایپ کنید (زمان با اولین کلید آغاز می‌شود)...", "Start typing here...").resolve(lang),
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkMuted
                )
            }
            BasicTextField(
                value = if (drill.maskedBlindEcho) "•".repeat(typedValue.length) else typedValue,
                onValueChange = { incoming ->
                    if (drill.maskedBlindEcho) {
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
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .focusRequester(focusRequester)
            )
        }

        // Thumb-Accessible Action Bar right above the soft keyboard
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (lang == AppLanguage.FA) {
                NexusActionButton(
                    text = "نیم‌فاصله",
                    outlined = !nextExpectedIsZwnj,
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f),
                    onClick = { handleInputMutation(typedValue + PersianOrthographyNormalizer.ZWNJ) }
                )
            }
            NexusActionButton(
                text = BilingualText("ثبت و پایان ✓", "Finish ✓").resolve(lang),
                accentColor = accent,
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
    onReplay: () -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = NexusPalette.LaserMint
    val summary = state.lastOutcome?.typingSummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = accent) {
            Text(
                text = BilingualText("نتیجه تمرین تایپ", "Typing Run Complete").resolve(lang),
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
                    TypeStatColumn(
                        label = BilingualText("سرعت خالص", "Net Speed").resolve(lang),
                        value = NexusFormat.wpm(summary.netWpm, lang),
                        tint = accent
                    )
                    TypeStatColumn(
                        label = BilingualText("دقت کلیدزنی", "Accuracy").resolve(lang),
                        value = NexusFormat.percent(summary.characterAccuracy, lang),
                        tint = colors.prestigeGold
                    )
                    TypeStatColumn(
                        label = BilingualText("فاصله کلیدها", "Mean Key Delay").resolve(lang),
                        value = NexusFormat.ms(summary.meanIkiMs, lang),
                        tint = NexusPalette.CryoIceBlue
                    )
                }

                if (summary.perKeyHeatmap.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    KeystrokeHeatmapPanel(cells = summary.perKeyHeatmap)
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
private fun TypeStatColumn(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = NexusTheme.typography.titleMedium, color = tint)
        Text(text = label, style = NexusTheme.typography.captionLabel, color = NexusTheme.colors.inkSecondary)
    }
}
