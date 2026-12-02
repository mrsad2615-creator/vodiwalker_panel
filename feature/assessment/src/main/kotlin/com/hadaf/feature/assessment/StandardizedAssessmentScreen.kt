package com.hadaf.feature.assessment

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.AssessmentWithResultsRelation
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.EmptyStateIllustration
import com.hadaf.core.designsystem.components.ExerciseTimer
import com.hadaf.core.designsystem.components.LaboratoryHeader
import com.hadaf.core.designsystem.components.PrecisionButton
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
                        "این باتری شامل ۴ ایستگاه کالیبره (بینایی، تایپ، تندخوانی و ذهن) است و شاخص ترکیبی استاندارد شما را محاسبه می‌کند.",
                        "Executes 4 calibrated anchor tasks (Vision, Type, Read, Brain) to establish or verify your standardized composite index."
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
                        text = BilingualText("کالیبراسیون خط پایه", "Calibrate Baseline").resolve(lang),
                        accentColor = colors.prestigeGold,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.startBattery(isBaseline = state.baselines.isEmpty()) }
                    )
                    PrecisionButton(
                        text = BilingualText("بازآزمون مستقل", "Independent Retest").resolve(lang),
                        outlined = true,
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
                val trials = remember {
                    LaboratoryTrialGenerators.generateVisionTrials(
                        ExerciseId.VISION_VISUAL_SEARCH, 3, domain, ordinal, overrideTrialCount = 4
                    )
                }
                var tIdx by remember { mutableIntStateOf(0) }
                var correctCount by remember { mutableIntStateOf(0) }
                val blockStartNs = remember { SystemClock.elapsedRealtimeNanos() }
                val cur = trials[tIdx] as VisionTrialSpec.VisualSearchTrial

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText(
                            "ایستگاه ۱ از ۴: جستجوی دیداری (${NexusFormat.int(tIdx + 1, language)}/${NexusFormat.int(trials.size, language)})",
                            "Stage 1/4: Visual Conjunction Search (${tIdx + 1}/${trials.size})"
                        ).resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = cur.items.joinToString("  ") { if (it.isTarget) "◈" else "○" },
                        style = NexusTheme.typography.editorialDisplay,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrecisionButton(
                            text = BilingualText("هدف حضور دارد (◈)", "Target Present (◈)").resolve(language),
                            accentColor = stageAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (cur.targetPresent) correctCount++
                                if (tIdx + 1 >= trials.size) {
                                    visionAcc = correctCount.toDouble() / trials.size
                                    visionRtMs = ((SystemClock.elapsedRealtimeNanos() - blockStartNs) / 1_000_000.0) / trials.size
                                    stageIdx = 1
                                } else tIdx++
                            }
                        )
                        PrecisionButton(
                            text = BilingualText("هدف غایب است", "Absent").resolve(language),
                            outlined = true,
                            accentColor = stageAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (!cur.targetPresent) correctCount++
                                if (tIdx + 1 >= trials.size) {
                                    visionAcc = correctCount.toDouble() / trials.size
                                    visionRtMs = ((SystemClock.elapsedRealtimeNanos() - blockStartNs) / 1_000_000.0) / trials.size
                                    stageIdx = 1
                                } else tIdx++
                            }
                        )
                    }
                }
            }

            1 -> {
                val drill = remember {
                    LaboratoryTrialGenerators.generateTypingDrill(
                        ExerciseId.TYPE_CHRONOMETRIC_SPRINT, language, 3, emptyList(), null, domain, ordinal
                    )
                }
                val promptSnippet = remember(drill) { drill.targetText.take(65) }
                var typed by remember { mutableStateOf("") }
                var startNs by remember { mutableLongStateOf(0L) }

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText("ایستگاه ۲ از ۴: کالیبراسیون تایپ", "Stage 2/4: Typing Cadence Anchor").resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(promptSnippet, style = NexusTheme.typography.bodyReading, color = colors.inkPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    BasicTextField(
                        value = typed,
                        onValueChange = {
                            if (startNs == 0L && it.isNotEmpty()) startNs = SystemClock.elapsedRealtimeNanos()
                            typed = PersianOrthographyNormalizer.normalizeText(it)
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
                    PrecisionButton(
                        text = BilingualText("ثبت ایستگاه تایپ", "Commit Typing Stage").resolve(language),
                        accentColor = stageAccent,
                        enabled = typed.length >= 10,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val totalMs = ((SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(500_000_000L)) / 1_000_000.0
                            val normTarget = PersianOrthographyNormalizer.normalizeText(promptSnippet)
                            val matches = typed.zip(normTarget).count { (a, b) -> a == b }
                            typeAcc = (matches.toDouble() / typed.length.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                            typeIkiMs = totalMs / typed.length.coerceAtLeast(1)
                            stageIdx = 2
                        }
                    )
                }
            }

            2 -> {
                val readSpec = remember {
                    LaboratoryTrialGenerators.generateReadingSession(
                        ExerciseId.READ_DEEP_COMPREHENSION, language, 3, domain, ordinal
                    )
                }
                val readStartNs = remember { SystemClock.elapsedRealtimeNanos() }
                var readingDone by remember { mutableStateOf(false) }
                val firstQ = readSpec.passage.questions.first()

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText("ایستگاه ۳ از ۴: سرعت و درک مطالعه", "Stage 3/4: Reading & Comprehension Anchor").resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (!readingDone) {
                        Text(readSpec.passage.bodyText, style = NexusTheme.typography.bodyReading, color = colors.inkPrimary)
                        Spacer(modifier = Modifier.height(12.dp))
                        PrecisionButton(
                            text = BilingualText("ادامه به پرسش راستی‌آزمایی", "Proceed to Verification").resolve(language),
                            accentColor = stageAccent,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val totalMs = ((SystemClock.elapsedRealtimeNanos() - readStartNs).coerceAtLeast(1_000_000_000L)) / 1_000_000.0
                                val wc = readSpec.passage.bodyText.split(Regex("\\s+")).size.coerceAtLeast(1)
                                readMsPerWord = totalMs / wc
                                readingDone = true
                            }
                        )
                    } else {
                        Text(firstQ.prompt, style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                        firstQ.options.forEachIndexed { idx, opt ->
                            PrecisionButton(
                                text = opt,
                                outlined = true,
                                accentColor = stageAccent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                onClick = {
                                    readAcc = if (idx == firstQ.correctOptionIndex) 1.0 else 0.5
                                    stageIdx = 3
                                }
                            )
                        }
                    }
                }
            }

            3 -> {
                val brainTrials = remember {
                    LaboratoryTrialGenerators.generateBrainTrials(
                        ExerciseId.BRAIN_TASK_SWITCHING, 3, domain, ordinal, overrideTrialCount = 4
                    )
                }
                var bIdx by remember { mutableIntStateOf(0) }
                var bCorrect by remember { mutableIntStateOf(0) }
                val bStartNs = remember { SystemClock.elapsedRealtimeNanos() }
                val curB = brainTrials[bIdx] as BrainTrialSpec.TaskSwitchingTrial

                SpatialPanel(elevated = true, accentRim = stageAccent) {
                    Text(
                        text = BilingualText(
                            "ایستگاه ۴ از ۴: انعطاف شناختی (${NexusFormat.int(bIdx + 1, language)}/${NexusFormat.int(brainTrials.size, language)})",
                            "Stage 4/4: Executive Rule Switching (${bIdx + 1}/${brainTrials.size})"
                        ).resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = stageAccent
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(curB.activeRule.cueLabel.resolve(language), style = NexusTheme.typography.metricTabularSmall, color = colors.prestigeGold)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = NexusFormat.int(curB.digitValue, language),
                        style = NexusTheme.typography.displayHero,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SpatialLtrContainer(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrecisionButton(
                                text = curB.activeRule.leftButton.resolve(language),
                                accentColor = stageAccent,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (curB.expectedLeftChoice) bCorrect++
                                    if (bIdx + 1 >= brainTrials.size) {
                                        val brainAcc = bCorrect.toDouble() / brainTrials.size
                                        val brainRtMs = ((SystemClock.elapsedRealtimeNanos() - bStartNs) / 1_000_000.0) / brainTrials.size
                                        onComplete(
                                            startedAtMs,
                                            mapOf(
                                                LaboratoryId.VISION to Triple(ExerciseId.VISION_VISUAL_SEARCH, visionAcc, visionRtMs),
                                                LaboratoryId.TYPE to Triple(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, typeAcc, typeIkiMs),
                                                LaboratoryId.READ to Triple(ExerciseId.READ_DEEP_COMPREHENSION, readAcc, readMsPerWord),
                                                LaboratoryId.BRAIN to Triple(ExerciseId.BRAIN_TASK_SWITCHING, brainAcc, brainRtMs)
                                            )
                                        )
                                    } else bIdx++
                                }
                            )
                            PrecisionButton(
                                text = curB.activeRule.rightButton.resolve(language),
                                outlined = true,
                                accentColor = stageAccent,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (!curB.expectedLeftChoice) bCorrect++
                                    if (bIdx + 1 >= brainTrials.size) {
                                        val brainAcc = bCorrect.toDouble() / brainTrials.size
                                        val brainRtMs = ((SystemClock.elapsedRealtimeNanos() - bStartNs) / 1_000_000.0) / brainTrials.size
                                        onComplete(
                                            startedAtMs,
                                            mapOf(
                                                LaboratoryId.VISION to Triple(ExerciseId.VISION_VISUAL_SEARCH, visionAcc, visionRtMs),
                                                LaboratoryId.TYPE to Triple(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, typeAcc, typeIkiMs),
                                                LaboratoryId.READ to Triple(ExerciseId.READ_DEEP_COMPREHENSION, readAcc, readMsPerWord),
                                                LaboratoryId.BRAIN to Triple(ExerciseId.BRAIN_TASK_SWITCHING, brainAcc, brainRtMs)
                                            )
                                        )
                                    } else bIdx++
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
