package com.hadaf.feature.assessment

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.graphics.NexusRadarChartPro
import com.hadaf.core.designsystem.theme.NexusPalette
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
import java.util.Locale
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
            Text(
                text = BilingualText("باتری استاندارد پایه و بازآزمون مستقل", "Standardized Baseline & Independent Retest").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = colors.prestigeGold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "محرک‌های این باتری با بذر ایزوله (BASELINE_ASSESSMENT / INDEPENDENT_ASSESSMENT) تولید می‌شوند تا هرگز با تمرین‌های روزانه هم‌پوشانی نداشته باشند.",
                    "Stimuli are generated from strictly quarantined PRNG seed domains (BASELINE_ASSESSMENT / INDEPENDENT_ASSESSMENT) with zero training-item overlap."
                ).resolve(lang),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NexusActionButton(
                    text = BilingualText("کالیبراسیون خط پایه", "Calibrate Baseline").resolve(lang),
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.startBattery(isBaseline = state.baselines.isEmpty()) }
                )
                NexusActionButton(
                    text = BilingualText("بازآزمون مستقل", "Independent Retest").resolve(lang),
                    outlined = true,
                    accentColor = colors.kineticAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.startBattery(isBaseline = false) }
                )
            }
        }

        state.lastCompositeScore?.let { comp ->
            NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
                Text(
                    text = BilingualText("باتری استاندارد ثبت شد • شاخص ترکیبی: ${String.format(Locale.US, "%.1f", comp)}", "Standardized Battery Persisted • Composite Index: ${String.format(Locale.US, "%.1f", comp)}").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = NexusPalette.LaserMint
                )
            }
        }

        if (state.baselines.isNotEmpty()) {
            // The baseline as a shape before it is a list: four accuracies on one radar
            // say where the profile is lopsided, which no column of decimals does.
            NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
                Text(
                    text = BilingualText("اثر انگشت خط پایه", "Baseline Fingerprint").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                NexusRadarChartPro(
                    scores = state.baselines.associate { base ->
                        base.laboratoryId to base.baselineAccuracy.toFloat().coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                )
                Text(
                    text = BilingualText(
                        "شعاع هر محور دقت ثبت‌شده در آن آزمایشگاه است، نه یک نمرهٔ ساختگی.",
                        "Each axis is the recorded accuracy in that studio, not an invented score."
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
            Text(
                text = BilingualText("رکوردهای خط پایه ثبت‌شده", "Established Domain Baselines").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.baselines.forEach { base ->
                NexusSpecularCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(base.laboratoryId.code, style = NexusTheme.typography.titleMedium, color = colors.prestigeGold)
                        Text(
                            text = "Score ${String.format(Locale.US, "%.1f", base.baselinePrimaryScore)} • L${base.initialDifficulty}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.inkPrimary
                        )
                    }
                }
            }
        }

        if (state.pastAssessments.isNotEmpty()) {
            Text(
                text = BilingualText("تاریخچه سنجش‌های استاندارد", "Test-Retest Assessment History").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.pastAssessments.forEach { rel ->
                NexusSpecularCard {
                    Text(
                        text = "${rel.assessment.assessmentType} • Composite ${String.format(Locale.US, "%.1f", rel.assessment.compositeIndex)}",
                        style = NexusTheme.typography.metricTabularSmall,
                        color = colors.kineticAccent
                    )
                    rel.results.forEach { r ->
                        Text(
                            text = "${r.laboratoryId.code}: ${String.format(Locale.US, "%.1f", r.normalizedScore)} (${(r.accuracy * 100).toInt()}% • ${r.medianRtMs.toInt()} ms)",
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                    }
                }
            }
        }

        NexusActionButton(
            text = BilingualText("بازگشت", "Back").resolve(lang),
            outlined = true,
            accentColor = colors.inkMuted,
            modifier = Modifier.fillMaxWidth(),
            onClick = onBack
        )
        Spacer(modifier = Modifier.height(80.dp))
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

    var stageIdx by remember { mutableIntStateOf(0) } // 0=VISION, 1=TYPE, 2=READ, 3=BRAIN
    var visionAcc by remember { mutableDoubleStateOf(0.0) }
    var visionRtMs by remember { mutableDoubleStateOf(450.0) }
    var typeAcc by remember { mutableDoubleStateOf(0.0) }
    var typeIkiMs by remember { mutableDoubleStateOf(220.0) }
    var readAcc by remember { mutableDoubleStateOf(0.0) }
    var readMsPerWord by remember { mutableDoubleStateOf(280.0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "$batteryType • Stage ${stageIdx + 1} / 4 • Quarantined Seed",
            style = NexusTheme.typography.metricTabularSmall,
            color = colors.prestigeGold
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

                NexusSpecularCard(accentBorderOverride = NexusPalette.CryoIceBlue) {
                    Text("Stage 1/4: VISION Conjunction Search (${tIdx + 1}/${trials.size})", style = NexusTheme.typography.titleMedium, color = NexusPalette.CryoIceBlue)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = cur.items.joinToString("  ") { if (it.isTarget) "◈" else "○" },
                        style = NexusTheme.typography.titleLarge,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NexusActionButton(
                            text = BilingualText("هدف حضور دارد (◈)", "Target Present (◈)").resolve(language),
                            accentColor = NexusPalette.CryoIceBlue,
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
                        NexusActionButton(
                            text = BilingualText("هدف غایب است", "Absent").resolve(language),
                            outlined = true,
                            accentColor = NexusPalette.CryoIceBlue,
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

                NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
                    Text("Stage 2/4: TYPE Anchor", style = NexusTheme.typography.titleMedium, color = NexusPalette.LaserMint)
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
                        cursorBrush = SolidColor(NexusPalette.LaserMint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(90.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, NexusPalette.LaserMint, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    NexusActionButton(
                        text = BilingualText("ثبت مرحله تایپ", "Commit TYPE Anchor").resolve(language),
                        accentColor = NexusPalette.LaserMint,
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

                NexusSpecularCard(accentBorderOverride = NexusPalette.ChampagneGold) {
                    Text("Stage 3/4: READ Anchor", style = NexusTheme.typography.titleMedium, color = NexusPalette.ChampagneGold)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (!readingDone) {
                        Text(readSpec.passage.bodyText, style = NexusTheme.typography.bodyReading, color = colors.inkPrimary)
                        Spacer(modifier = Modifier.height(10.dp))
                        NexusActionButton(
                            text = BilingualText("پاسخ به پرسش درک مطلب", "Proceed to Verification").resolve(language),
                            accentColor = NexusPalette.ChampagneGold,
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
                            NexusActionButton(
                                text = opt,
                                outlined = true,
                                accentColor = NexusPalette.ChampagneGold,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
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

                NexusSpecularCard(accentBorderOverride = NexusPalette.SoftLavender) {
                    Text("Stage 4/4: BRAIN Task Switching (${bIdx + 1}/${brainTrials.size})", style = NexusTheme.typography.titleMedium, color = NexusPalette.SoftLavender)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(curB.activeRule.cueLabel.resolve(language), style = NexusTheme.typography.metricTabularSmall, color = colors.prestigeGold)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(curB.digitValue.toString(), style = NexusTheme.typography.editorialDisplay, color = colors.inkPrimary)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NexusActionButton(
                            text = curB.activeRule.leftButton.resolve(language),
                            accentColor = NexusPalette.SoftLavender,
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
                        NexusActionButton(
                            text = curB.activeRule.rightButton.resolve(language),
                            outlined = true,
                            accentColor = NexusPalette.SoftLavender,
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

        NexusActionButton(
            text = BilingualText("لغو باتری", "Abort Battery").resolve(language),
            outlined = true,
            accentColor = colors.errorCrimson,
            modifier = Modifier.fillMaxWidth(),
            onClick = onCancel
        )
    }
}
