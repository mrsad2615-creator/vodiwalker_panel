package com.hadaf.feature.assessment

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.AssessmentWithResultsRelation
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.core.designsystem.components.EmptyStateIllustration
import com.hadaf.core.designsystem.components.ExerciseTimer
import com.hadaf.core.designsystem.components.LaboratoryHeader
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.PsychometricQuestionOptionCard
import com.hadaf.core.designsystem.components.SpatialLtrContainer
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.generators.BrainTrialSpec
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.VisionTrialSpec
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.typing.PersianOrthographyNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlin.math.sin

@Immutable
data class AssessmentUiState(
    val pastAssessments: List<AssessmentWithResultsRelation> = emptyList(),
    val baselines: List<BaselineRecord> = emptyList(),
    val activeBatteryType: String? = null,
    val lastCompositeScore: Double? = null
)

@HiltViewModel
class StandardizedAssessmentViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    private val localState = MutableStateFlow(AssessmentUiState())

    val uiState: StateFlow<AssessmentUiState> = combine(
        localState,
        repository.observeAssessments(),
        repository.observeBaselines()
    ) { local, past, base ->
        local.copy(
            pastAssessments = past,
            baselines = base
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AssessmentUiState()
    )

    init {
        viewModelScope.launch { repository.ux().record(UxInstrumentation.Event.ASSESSMENT_OPENED) }
    }

    fun startBattery(isBaseline: Boolean) {
        localState.update {
            it.copy(
                activeBatteryType = if (isBaseline) "BASELINE" else "STANDARDIZED_INDEPENDENT",
                lastCompositeScore = null
            )
        }
    }

    fun commitBattery(
        batteryType: String,
        startedAtEpochMs: Long,
        labScores: Map<LaboratoryId, Triple<ExerciseId, Double, Double>>
    ) {
        viewModelScope.launch {
            val saved = repository.recordStandardizedAssessment(
                assessmentType = batteryType,
                seedDomain = if (batteryType == "BASELINE") {
                    StimulusSeedDomain.BASELINE_ASSESSMENT
                } else {
                    StimulusSeedDomain.INDEPENDENT_ASSESSMENT
                },
                startedAtEpochMs = startedAtEpochMs,
                labScores = labScores
            )
            repository.ux().record(
                UxInstrumentation.Event.ASSESSMENT_FINISHED,
                numericValue = if (batteryType == "BASELINE") 1.0 else 0.0
            )
            localState.update {
                it.copy(
                    activeBatteryType = null,
                    lastCompositeScore = saved.compositeIndex
                )
            }
        }
    }

    fun cancelBattery() {
        localState.update { it.copy(activeBatteryType = null) }
    }
}

@Composable
fun StandardizedAssessmentScreen(
    onBack: () -> Unit,
    viewModel: StandardizedAssessmentViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language

    val batteryType = state.activeBatteryType
    if (batteryType != null) {
        ActiveAssessmentBatteryRunner(
            batteryType = batteryType,
            language = lang,
            ordinal = state.pastAssessments.size + 1,
            onCancel = viewModel::cancelBattery,
            onComplete = { startedMs, map -> viewModel.commitBattery(batteryType, startedMs, map) }
        )
        return
    }

    val hasBaseline = state.baselines.isNotEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "assessment_header") {
            LaboratoryHeader(
                laboratoryId = null,
                title = BilingualText("باتری استاندارد و بازآزمون مستقل", "Standardized Benchmark Battery").resolve(lang),
                subtitle = BilingualText(
                    "بذر تصادفی قرنطینه‌شده بدون هم‌پوشانی با تمرین‌های روزانه",
                    "Quarantined deterministic seed domain with zero training-item overlap"
                ).resolve(lang),
                accentColor = colors.prestigeGold,
                onBack = onBack
            )
        }

        item(key = "assessment_launch_panel") {
            SpatialPanel(elevated = true, accentRim = colors.prestigeGold) {
                Text(
                    text = BilingualText(
                        "این باتری شامل ۴ ایستگاه کالیبره واقعی (جستجوی فضایی بینایی، تایپ زمان‌سنجی، درک مطلب ۳ پرسشی و سوئیچ قاعده اجرایی) است.",
                        "Executes 4 calibrated anchor tasks (2D Visual Search, Timed Typing, 3-Item Comprehension & Executive Rule Switching) to compute your standardized composite index."
                    ).resolve(lang),
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PrecisionButton(
                        text = if (hasBaseline) {
                            BilingualText("بازکالیبراسیون پایه", "Recalibrate Baseline").resolve(lang)
                        } else {
                            BilingualText("کالیبراسیون خط پایه", "Calibrate Baseline").resolve(lang)
                        },
                        leadingGlyph = NexusGlyph.PLAY,
                        accentColor = colors.prestigeGold,
                        outlined = hasBaseline,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.startBattery(isBaseline = true) }
                    )
                    PrecisionButton(
                        text = BilingualText("بازآزمون مستقل", "Independent Retest").resolve(lang),
                        leadingGlyph = NexusGlyph.PLAY,
                        outlined = !hasBaseline,
                        accentColor = colors.luminousHighlight,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.startBattery(isBaseline = false) }
                    )
                }
            }
        }

        state.lastCompositeScore?.let { comp ->
            item(key = "last_composite_banner") {
                SpatialPanel(elevated = true, accentRim = colors.verifiedMint) {
                    Text(
                        text = BilingualText(
                            "باتری استاندارد ثبت شد • شاخص ترکیبی: ${NexusFormat.decimal(comp, 1, lang)}",
                            "Standardized Battery Persisted • Composite Index: ${NexusFormat.decimal(comp, 1, lang)}"
                        ).resolve(lang),
                        style = NexusTheme.typography.titleLarge,
                        color = colors.verifiedMint
                    )
                }
            }
        }

        if (state.baselines.isEmpty() && state.pastAssessments.isEmpty()) {
            item(key = "assessment_empty") {
                EmptyStateIllustration(
                    title = BilingualText("هنوز خط پایه ثبت نشده است", "No Baseline Established Yet").resolve(lang),
                    description = BilingualText(
                        "با اجرای اولین کالیبراسیون ۴ مرحله‌ای، سطح دشواری اولیه تمام ۳۱ پروتکل متناسب با توان واقعی شما تنظیم می‌شود.",
                        "Complete the 4-stage baseline battery to calibrate initial QUEST+ difficulty across all 31 protocols."
                    ).resolve(lang),
                    accentColor = colors.prestigeGold,
                    actionLabel = BilingualText("شروع کالیبراسیون", "Begin Calibration").resolve(lang),
                    onAction = { viewModel.startBattery(isBaseline = true) }
                )
            }
        }

        if (state.baselines.isNotEmpty()) {
            item(key = "baselines_title") {
                Text(
                    text = BilingualText("رکوردهای خط پایه چهار قلمرو", "Established Domain Baselines").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
            }
            items(state.baselines, key = { it.baselineId }) { base ->
                val accent = colors.accentForLab(base.laboratoryId)
                SpatialPanel(elevated = false, accentRim = accent.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = base.laboratoryId.title.resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = accent
                        )
                        Text(
                            text = "${NexusFormat.decimal(base.baselinePrimaryScore, 1, lang)} • ${NexusFormat.levelBadge(base.initialDifficulty, lang)}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.inkPrimary
                        )
                    }
                }
            }
        }

        if (state.pastAssessments.isNotEmpty()) {
            item(key = "history_title") {
                Text(
                    text = BilingualText("تاریخچه سنجش‌های استاندارد", "Test-Retest Assessment Ledger").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
            }
            items(state.pastAssessments, key = { it.assessment.assessmentId }) { rel ->
                val typeLabel = if (rel.assessment.assessmentType == "BASELINE") {
                    BilingualText("سنجش خط پایه", "Baseline Calibration").resolve(lang)
                } else {
                    BilingualText("بازآزمون مستقل", "Independent Retest").resolve(lang)
                }
                SpatialPanel(elevated = false) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = typeLabel, style = NexusTheme.typography.titleMedium, color = colors.prestigeGold)
                        Text(
                            text = NexusFormat.decimal(rel.assessment.compositeIndex, 1, lang),
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.prestigeGold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    rel.results.forEach { r ->
                        Text(
                            text = "${r.laboratoryId.title.resolve(lang)}: ${NexusFormat.decimal(r.normalizedScore, 1, lang)} " +
                                "(${NexusFormat.percent(r.accuracy, lang)} • ${NexusFormat.ms(r.medianRtMs, lang)})",
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                    }
                }
            }
        }

        item(key = "assessment_bottom_pad") {
            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

@Composable
private fun ActiveAssessmentBatteryRunner(
    batteryType: String,
    language: AppLanguage,
    ordinal: Int,
    onCancel: () -> Unit,
    onComplete: (startedEpochMs: Long, Map<LaboratoryId, Triple<ExerciseId, Double, Double>>) -> Unit
) {
    val colors = NexusTheme.colors
    val domain = if (batteryType == "BASELINE") {
        StimulusSeedDomain.BASELINE_ASSESSMENT
    } else {
        StimulusSeedDomain.INDEPENDENT_ASSESSMENT
    }
    val startedAtMs = remember { System.currentTimeMillis() }

    var stageIdx by remember { mutableIntStateOf(0) }
    var visionAcc by remember { mutableDoubleStateOf(0.0) }
    var visionRtMs by remember { mutableDoubleStateOf(450.0) }
    var typeAcc by remember { mutableDoubleStateOf(0.0) }
    var typeIkiMs by remember { mutableDoubleStateOf(220.0) }
    var readAcc by remember { mutableDoubleStateOf(0.0) }
    var readMsPerWord by remember { mutableDoubleStateOf(280.0) }

    val stageLab = when (stageIdx) {
        0 -> LaboratoryId.VISION
        1 -> LaboratoryId.TYPE
        2 -> LaboratoryId.READ
        else -> LaboratoryId.BRAIN
    }
    val stageAccent = colors.accentForLab(stageLab)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ExerciseTimer(
            trialIndexOneBased = stageIdx + 1,
            totalTrials = 4,
            elapsedLabel = stageLab.title.resolve(language),
            accentColor = stageAccent,
            onAbort = onCancel
        )

        when (stageIdx) {
            0 -> {
                val trials = remember(domain, ordinal) {
                    LaboratoryTrialGenerators.generateVisionTrials(
                        ExerciseId.VISION_VISUAL_SEARCH, 3, domain, ordinal, overrideTrialCount = 6
                    )
                }
                var tIdx by remember { mutableIntStateOf(0) }
                var correctCount by remember { mutableIntStateOf(0) }
                var trialStartNs by remember(tIdx) { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
                val trialRts = remember { mutableStateListOf<Double>() }
                val cur = trials[tIdx] as VisionTrialSpec.VisualSearchTrial
                val distractorColor = colors.accentForLab(LaboratoryId.BRAIN)
                val fieldDesc = BilingualText("میدان جستجوی دیداری دو‌بعدی", "2D visual search field").resolve(language)

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText(
                            "ایستگاه ۱ از ۴: جستجوی دیداری فضایی (${NexusFormat.int(tIdx + 1, language)}/${NexusFormat.int(trials.size, language)})",
                            "Stage 1/4: 2D Spatial Visual Search (${tIdx + 1}/${trials.size})"
                        ).resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Canvas(modifier = Modifier.size(26.dp).clearAndSetSemantics {}) {
                            val rad = (45.0 * PI / 180.0).toFloat()
                            val r = size.minDimension * 0.38f
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            drawLine(
                                color = stageAccent,
                                start = Offset(cx - r * cos(rad), cy - r * sin(rad)),
                                end = Offset(cx + r * cos(rad), cy + r * sin(rad)),
                                strokeWidth = 6f,
                                cap = StrokeCap.Round
                            )
                        }
                        Text(
                            text = BilingualText(
                                "آیا این خط مورب هدف در میدان زیر حضور دارد؟",
                                "Is this 45° target bar present in the spatial field?"
                            ).resolve(language),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surfaceRecessed)
                                .border(1.dp, stageAccent.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
                                .semantics { contentDescription = fieldDesc }
                        ) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            drawLine(colors.inkMuted.copy(alpha = 0.35f), Offset(cx - 9f, cy), Offset(cx + 9f, cy), 2f)
                            drawLine(colors.inkMuted.copy(alpha = 0.35f), Offset(cx, cy - 9f), Offset(cx, cy + 9f), 2f)
                            cur.items.forEach { item ->
                                val px = item.normalizedX * size.width
                                val py = item.normalizedY * size.height
                                val rad = (item.orientationDeg * PI / 180.0).toFloat()
                                val halfLen = 19f
                                val dx = halfLen * cos(rad)
                                val dy = halfLen * sin(rad)
                                drawLine(
                                    color = if (item.colorVariant == 0) stageAccent else distractorColor,
                                    start = Offset(px - dx, py - dy),
                                    end = Offset(px + dx, py + dy),
                                    strokeWidth = 6f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    fun answerVision(saidPresent: Boolean) {
                        val rt = ((SystemClock.elapsedRealtimeNanos() - trialStartNs).coerceAtLeast(80_000_000L)) / 1_000_000.0
                        trialRts.add(rt)
                        if (saidPresent == cur.targetPresent) correctCount++
                        if (tIdx + 1 >= trials.size) {
                            visionAcc = correctCount.toDouble() / trials.size
                            val sorted = trialRts.sorted()
                            visionRtMs = sorted[sorted.size / 2]
                            stageIdx = 1
                        } else {
                            tIdx++
                            trialStartNs = SystemClock.elapsedRealtimeNanos()
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrecisionButton(
                            text = BilingualText("حضور دارد", "Present").resolve(language),
                            leadingGlyph = NexusGlyph.CHECK,
                            accentColor = colors.verifiedMint,
                            modifier = Modifier.weight(1f),
                            onClick = { answerVision(true) }
                        )
                        PrecisionButton(
                            text = BilingualText("غایب است", "Absent").resolve(language),
                            leadingGlyph = NexusGlyph.CLOSE,
                            outlined = true,
                            accentColor = colors.errorCrimson,
                            modifier = Modifier.weight(1f),
                            onClick = { answerVision(false) }
                        )
                    }
                }
            }

            1 -> {
                val drill = remember(domain, ordinal, language) {
                    LaboratoryTrialGenerators.generateTypingDrill(
                        ExerciseId.TYPE_CHRONOMETRIC_SPRINT, language, 3, emptyList(), null, domain, ordinal
                    )
                }
                val promptSnippet = remember(drill) {
                    PersianOrthographyNormalizer.normalizeText(drill.targetText.take(90).trim())
                }
                var typed by remember { mutableStateOf("") }
                var startNs by remember { mutableLongStateOf(0L) }

                val liveDurationMin = if (startNs > 0L) {
                    ((SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(500_000_000L) / 60_000_000_000.0)
                } else 0.0
                val matchesCount = typed.indices.count { i -> promptSnippet.getOrNull(i) == typed[i] }
                val liveWpm = if (liveDurationMin > 0.01) (matchesCount / 5.0) / liveDurationMin else 0.0
                val liveAcc = if (typed.isEmpty()) 1.0 else matchesCount.toDouble() / typed.length

                val highlightedPrompt = buildAnnotatedString {
                    append(promptSnippet)
                    for (i in promptSnippet.indices) {
                        val c = when {
                            i > typed.length -> colors.inkSecondary
                            i == typed.length -> colors.prestigeGold
                            typed[i] == promptSnippet[i] -> stageAccent
                            else -> colors.errorCrimson
                        }
                        val deco = if (i == typed.length) TextDecoration.Underline else TextDecoration.None
                        addStyle(SpanStyle(color = c, textDecoration = deco), start = i, end = i + 1)
                    }
                }

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("ایستگاه ۲ از ۴: کالیبراسیون تایپ", "Stage 2/4: Typing Cadence Anchor").resolve(language),
                            style = NexusTheme.typography.titleMedium,
                            color = stageAccent
                        )
                        Text(
                            text = "${NexusFormat.wpm(liveWpm, language)} • ${NexusFormat.percent(liveAcc, language)}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = stageAccent
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(highlightedPrompt, style = NexusTheme.typography.bodyReading)
                    Spacer(modifier = Modifier.height(10.dp))
                    BasicTextField(
                        value = typed,
                        onValueChange = { incoming ->
                            if (startNs == 0L && incoming.isNotEmpty()) startNs = SystemClock.elapsedRealtimeNanos()
                            var norm = PersianOrthographyNormalizer.normalizeText(incoming)
                            if (norm.length > typed.length &&
                                promptSnippet.getOrNull(norm.lastIndex) == PersianOrthographyNormalizer.ZWNJ &&
                                norm.last() == ' '
                            ) {
                                norm = norm.dropLast(1) + PersianOrthographyNormalizer.ZWNJ
                            }
                            typed = norm
                        },
                        textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                        cursorBrush = SolidColor(stageAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, stageAccent, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (language == AppLanguage.FA) {
                            PrecisionButton(
                                text = "نیم‌فاصله",
                                outlined = true,
                                accentColor = colors.prestigeGold,
                                modifier = Modifier.weight(0.8f),
                                onClick = {
                                    if (startNs == 0L) startNs = SystemClock.elapsedRealtimeNanos()
                                    typed += PersianOrthographyNormalizer.ZWNJ
                                }
                            )
                        }
                        PrecisionButton(
                            text = BilingualText("ثبت ایستگاه تایپ", "Commit Typing Stage").resolve(language),
                            leadingGlyph = NexusGlyph.CHECK,
                            accentColor = stageAccent,
                            enabled = typed.length >= 20,
                            modifier = Modifier.weight(1.2f),
                            onClick = {
                                val totalMs = ((SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(500_000_000L)) / 1_000_000.0
                                val matches = typed.zip(promptSnippet).count { (a, b) -> a == b }
                                typeAcc = (matches.toDouble() / typed.length.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                                typeIkiMs = totalMs / typed.length.coerceAtLeast(1)
                                stageIdx = 2
                            }
                        )
                    }
                }
            }

            2 -> {
                val readSpec = remember(domain, ordinal, language) {
                    LaboratoryTrialGenerators.generateReadingSession(
                        ExerciseId.READ_DEEP_COMPREHENSION, language, 3, domain, ordinal
                    )
                }
                val readStartNs = remember { SystemClock.elapsedRealtimeNanos() }
                var readingDone by remember { mutableStateOf(false) }
                var qIdx by remember { mutableIntStateOf(0) }
                var correctQCount by remember { mutableIntStateOf(0) }
                val questions = readSpec.passage.questions

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText("ایستگاه ۳ از ۴: سرعت و درک مطالعه", "Stage 3/4: Reading & Comprehension Anchor").resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (!readingDone) {
                        Text(readSpec.passage.title, style = NexusTheme.typography.titleMedium, color = stageAccent)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(readSpec.passage.bodyText, style = NexusTheme.typography.bodyReading, color = colors.inkPrimary)
                        Spacer(modifier = Modifier.height(14.dp))
                        PrecisionButton(
                            text = BilingualText("ادامه به ۳ پرسش درک مطلب", "Proceed to 3 Comprehension Questions").resolve(language),
                            leadingGlyph = NexusGlyph.PLAY,
                            accentColor = stageAccent,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val totalMs = ((SystemClock.elapsedRealtimeNanos() - readStartNs).coerceAtLeast(1_000_000_000L)) / 1_000_000.0
                                val wc = readSpec.passage.bodyText.trim().split(Regex("\\s+")).size.coerceAtLeast(1)
                                readMsPerWord = totalMs / wc
                                readingDone = true
                            }
                        )
                    } else {
                        val curQ = questions[qIdx.coerceIn(0, questions.lastIndex)]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = BilingualText(
                                    "پرسش ${NexusFormat.int(qIdx + 1, language)} از ${NexusFormat.int(questions.size, language)}",
                                    "Question ${qIdx + 1} of ${questions.size}"
                                ).resolve(language),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = stageAccent
                            )
                            Text(
                                text = curQ.cognitiveType.label.resolve(language),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(curQ.prompt, style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            curQ.options.forEachIndexed { idx, opt ->
                                PsychometricQuestionOptionCard(
                                    optionIndex = idx,
                                    optionText = opt,
                                    accentColor = stageAccent,
                                    onClick = {
                                        if (idx == curQ.correctOptionIndex) correctQCount++
                                        if (qIdx + 1 >= questions.size) {
                                            readAcc = correctQCount.toDouble() / questions.size.coerceAtLeast(1)
                                            stageIdx = 3
                                        } else {
                                            qIdx++
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                val brainTrials = remember(domain, ordinal) {
                    LaboratoryTrialGenerators.generateBrainTrials(
                        ExerciseId.BRAIN_TASK_SWITCHING, 3, domain, ordinal, overrideTrialCount = 8
                    )
                }
                var bIdx by remember { mutableIntStateOf(0) }
                var bCorrect by remember { mutableIntStateOf(0) }
                var trialStartNs by remember(bIdx) { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
                val bRts = remember { mutableStateListOf<Double>() }
                val curB = brainTrials[bIdx] as BrainTrialSpec.TaskSwitchingTrial
                val ruleAccent = if (curB.activeRule.name == "PARITY") {
                    colors.accentForLab(LaboratoryId.VISION)
                } else {
                    colors.accentForLab(LaboratoryId.READ)
                }

                fun submitBrainChoice(choseLeft: Boolean) {
                    val rt = ((SystemClock.elapsedRealtimeNanos() - trialStartNs).coerceAtLeast(80_000_000L)) / 1_000_000.0
                    bRts.add(rt)
                    if (choseLeft == curB.expectedLeftChoice) bCorrect++
                    if (bIdx + 1 >= brainTrials.size) {
                        val brainAcc = bCorrect.toDouble() / brainTrials.size
                        val sorted = bRts.sorted()
                        val brainRtMs = sorted[sorted.size / 2]
                        onComplete(
                            startedAtMs,
                            mapOf(
                                LaboratoryId.VISION to Triple(ExerciseId.VISION_VISUAL_SEARCH, visionAcc, visionRtMs),
                                LaboratoryId.TYPE to Triple(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, typeAcc, typeIkiMs),
                                LaboratoryId.READ to Triple(ExerciseId.READ_DEEP_COMPREHENSION, readAcc, readMsPerWord),
                                LaboratoryId.BRAIN to Triple(ExerciseId.BRAIN_TASK_SWITCHING, brainAcc, brainRtMs)
                            )
                        )
                    } else {
                        bIdx++
                        trialStartNs = SystemClock.elapsedRealtimeNanos()
                    }
                }

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText(
                            "ایستگاه ۴ از ۴: انعطاف شناختی و سوئیچ قاعده (${NexusFormat.int(bIdx + 1, language)}/${NexusFormat.int(brainTrials.size, language)})",
                            "Stage 4/4: Executive Rule Switching (${bIdx + 1}/${brainTrials.size})"
                        ).resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ruleAccent.copy(alpha = 0.16f))
                            .border(1.dp, ruleAccent.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = curB.activeRule.cueLabel.resolve(language),
                            style = NexusTheme.typography.titleMedium,
                            color = ruleAccent
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceRecessed),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = NexusFormat.int(curB.digitValue, language),
                            style = NexusTheme.typography.displayHero,
                            color = colors.inkPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrecisionButton(
                                text = curB.activeRule.leftButton.resolve(language),
                                accentColor = ruleAccent,
                                modifier = Modifier.weight(1f),
                                onClick = { submitBrainChoice(true) }
                            )
                            PrecisionButton(
                                text = curB.activeRule.rightButton.resolve(language),
                                outlined = true,
                                accentColor = ruleAccent,
                                modifier = Modifier.weight(1f),
                                onClick = { submitBrainChoice(false) }
                            )
                        }
                    }
                }
            }
        }
    }
}
