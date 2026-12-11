package com.hadaf.feature.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.entity.AdaptationDecision
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.ConsistencyMatrixChart
import com.hadaf.core.designsystem.components.ContextualControlPanel
import com.hadaf.core.designsystem.components.DifficultyHistoryChart
import com.hadaf.core.designsystem.components.EmptyStateIllustration
import com.hadaf.core.designsystem.components.FourDomainRadarChart
import com.hadaf.core.designsystem.components.InteractiveDataChart
import com.hadaf.core.designsystem.components.LaboratoryComparisonBars
import com.hadaf.core.designsystem.components.LaboratoryHeader
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.ProgressReportDeck
import com.hadaf.core.designsystem.components.ReactionTimeHistogram
import com.hadaf.core.designsystem.components.ScientificMetricDisplay
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.archive.ProfileSnapshot
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.reporting.ProgressNarrative
import com.hadaf.domain.psychometrics.reporting.SessionReport
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlin.math.roundToInt
import javax.inject.Inject

@Immutable
data class AnalyticsUiState(
    val allSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val adaptationLog: List<AdaptationDecision> = emptyList(),
    val domainScores: Map<LaboratoryId, Double> = emptyMap(),
    val domainSessionCounts: Map<LaboratoryId, Int> = emptyMap(),
    /** One assembled read of the whole archive: adherence, trend, standings, time shape, effort. */
    val profile: ProfileSnapshot.Snapshot? = null,
    /** The furthest-cleared protocol's path position — the only progress this app claims. */
    val stageIndex: Int = 1,
    val stageTotal: Int = 36,
    val stageTitleFa: String = "",
    val stageTitleEn: String = ""
)

private const val MILLIS_PER_DAY = 86_400_000L

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<AnalyticsUiState> = combine(
        repository.observeAllCompletedSessions(),
        repository.observeAdaptationDecisions(),
        repository.observeAllExercises()
    ) { sessions, decisions, exerciseRows ->
        val domainCounts = LaboratoryId.entries.associateWith { lab ->
            sessions.count { it.session.laboratoryId == lab }
        }
        val domainMap = LaboratoryId.entries.associateWith { lab ->
            val labScores = sessions
                .filter { it.session.laboratoryId == lab }
                .mapNotNull { it.metric?.primaryScore }
            if (labScores.isEmpty()) 0.0 else labScores.average().coerceIn(0.0, 100.0)
        }
        val records = sessions.mapNotNull { relation ->
            val exercise = ExerciseId.fromId(relation.session.exerciseId) ?: return@mapNotNull null
            if (relation.session.isPractice) return@mapNotNull null
            val accuracy = relation.metric?.accuracy ?: return@mapNotNull null
            ProfileSnapshot.SessionRecord(
                id = relation.session.sessionId,
                exerciseId = exercise,
                epochDay = relation.session.completedAtEpochMs / MILLIS_PER_DAY,
                accuracyPct = (accuracy * 100).roundToInt(),
                reactionTimesMs = relation.metric?.medianRtMs?.let { listOf(it) } ?: emptyList()
            )
        }
        // The ladder position reported here is the *furthest* protocol, because a report that
        // averages four paths reports nothing. It is named in the row so the reader knows which
        // path it belongs to.
        val furthest = exerciseRows.maxByOrNull { it.clearedStages }
        val cleared = (furthest?.clearedStages ?: 0).coerceIn(0, StageLadder.STAGE_COUNT)
        val openStage = StageLadder.frontier(cleared)
        val furthestExercise = furthest?.exerciseId?.let { ExerciseId.fromId(it) }

        AnalyticsUiState(
            allSessions = sessions,
            adaptationLog = decisions,
            domainScores = domainMap,
            domainSessionCounts = domainCounts,
            profile = ProfileSnapshot.build(records, today = System.currentTimeMillis() / MILLIS_PER_DAY),
            stageIndex = openStage,
            stageTotal = StageLadder.STAGE_COUNT,
            stageTitleFa = furthestExercise?.let { StageLadder.stageName(openStage, AppLanguage.FA, cleared) }.orEmpty(),
            stageTitleEn = furthestExercise?.let { StageLadder.stageName(openStage, AppLanguage.EN, cleared) }.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState()
    )
}

@Composable
fun PerformanceCenterScreen(
    onOpenAssessmentBattery: () -> Unit = {},
    viewModel: AnalyticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var selectedLab by remember { mutableStateOf<LaboratoryId?>(null) }

    val filtered = remember(state.allSessions, selectedLab) {
        if (selectedLab == null) {
            state.allSessions
        } else {
            state.allSessions.filter { it.session.laboratoryId == selectedLab }
        }
    }

    val filteredDecisions = remember(state.adaptationLog, selectedLab) {
        val chronological = state.adaptationLog.reversed()
        if (selectedLab == null) {
            chronological
        } else {
            chronological.filter { dec ->
                ExerciseId.fromId(dec.exerciseId)?.laboratory == selectedLab
            }
        }
    }

    // The report document. Every sentence and every row is produced by `SessionReport`; this screen
    // only chooses where it sits. `barPct = 80` is the pass bar the ladder itself uses, stated here
    // rather than assumed inside the engine.
    val meanAccuracyPct = remember(state.allSessions) {
        val accuracies = state.allSessions.mapNotNull { it.metric?.accuracy }.filter { it > 0.0 }
        if (accuracies.isEmpty()) 0 else (accuracies.average() * 100).roundToInt()
    }
    val report = remember(state.profile, state.stageIndex, state.stageTitleFa, meanAccuracyPct) {
        SessionReport.compose(
            snapshot = state.profile,
            stage = ProgressNarrative.Stage(
                name = BilingualText(
                    state.stageTitleFa.ifBlank { "مسیر آزمایشگاه‌ها" },
                    state.stageTitleEn.ifBlank { "Laboratory path" }
                ),
                index = state.stageIndex,
                total = state.stageTotal
            ),
            stageAdvanced = false,
            stageHeld = false,
            accuracyPct = meanAccuracyPct,
            barPct = 80
        )
    }

    // The archive read: adherence, trend, standing per laboratory, and the effort verdict of the
    // last session — each sentence is produced by the domain layer, not by the screen.
    val profile = state.profile
    if (profile != null && profile.sessions > 0) {
        Spacer(modifier = Modifier.height(18.dp))
        SpatialPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = BilingualText("خوانش آرشیو", "Archive read").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                val sentences = if (lang == AppLanguage.FA) profile.headlinesFa else profile.headlinesEn
                sentences.forEach { sentence ->
                    Text(
                        text = "• $sentence",
                        style = NexusTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                if (profile.untouched().isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = BilingualText(
                            "آزمایشگاه‌های آغازنشده: " + profile.untouched().joinToString("، ") { it.name },
                            "Not started: " + profile.untouched().joinToString(", ") { it.name }
                        ).resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkMuted
                    )
                }
            }
        }
    }

    val activeAccent = selectedLab?.let { colors.accentForLab(it) } ?: colors.luminousHighlight
    val chronologicalFiltered = remember(filtered) { filtered.reversed() }
    val primaryTrajectory = chronologicalFiltered.mapNotNull { it.metric?.primaryScore }
    val trajectoryLabels = chronologicalFiltered.map { NexusFormat.exerciseTitle(it.session.exerciseId, lang) }
    val accuracyTrajectory = chronologicalFiltered.mapNotNull { it.metric?.accuracy?.times(100.0) }
    val medianRts = filtered.mapNotNull { it.metric?.medianRtMs }.filter { it > 0.0 }
    val allTimestamps = state.allSessions.map { it.session.completedAtEpochMs }

    val meanAccuracy = filtered.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    val meanRt = medianRts.takeIf { it.isNotEmpty() }?.average() ?: 0.0
    val bestScore = primaryTrajectory.maxOrNull() ?: 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. THE REPORT PAGE — verdict, evidence, limits, in that order
        item(key = "progress_report") {
            SpatialPanel(accentRim = colors.prestigeGold, cornerRadius = 22.dp) {
                ProgressReportDeck(
                    document = report,
                    accentColor = colors.prestigeGold
                )
            }
        }

        // 1. HEADER
        item(key = "analytics_header") {
            LaboratoryHeader(
                laboratoryId = selectedLab,
                title = BilingualText("هوش تحلیلی و عملکرد", "Performance Intelligence").resolve(lang),
                subtitle = BilingualText(
                    "روند پیشرفت، توزیع زمان واکنش، ماتریس پیوستگی و تطبیق QUEST+",
                    "Real longitudinal trajectories, RT distributions, consistency & QUEST+ history"
                ).resolve(lang),
                accentColor = activeAccent,
                protocolSummaryBadge = "${NexusFormat.int(filtered.size, lang)} " +
                    BilingualText("جلسه", "sessions").resolve(lang)
            )
        }

        // 2. DOMAIN FILTER CONTROL PANEL
        item(key = "analytics_domain_filter") {
            val filterOptions: List<Pair<LaboratoryId?, String>> = listOf(
                null to BilingualText("همه", "All").resolve(lang),
                LaboratoryId.VISION to BilingualText("بینایی", "Vision").resolve(lang),
                LaboratoryId.TYPE to BilingualText("تایپ", "Type").resolve(lang),
                LaboratoryId.READ to BilingualText("تندخوانی", "Read").resolve(lang),
                LaboratoryId.BRAIN to BilingualText("ذهن", "Brain").resolve(lang),
                LaboratoryId.MEMORY to BilingualText("حافظه", "Memory").resolve(lang)
            )
            ContextualControlPanel(
                title = BilingualText("فیلتر قلمرو شناختی", "Filter Cognitive Domain").resolve(lang),
                options = filterOptions,
                selected = selectedLab,
                accentColor = activeAccent,
                onSelect = { selectedLab = it }
            )
        }

        // 3. SUMMARY METRIC CARDS OR HONEST EMPTY STATE
        if (filtered.isEmpty()) {
            item(key = "analytics_empty_state") {
                EmptyStateIllustration(
                    title = BilingualText(
                        "داده تحلیلی برای این بخش ثبت نشده است",
                        "No Verified Sessions in Selected Scope"
                    ).resolve(lang),
                    description = BilingualText(
                        "هدف هرگز از نمودارهای ساختگی استفاده نمی‌کند. یک جلسه تمرینی یا باتری استاندارد اجرا کنید تا تحلیل دقیق ثبت شود.",
                        "HADAF renders strictly real psychometric observations. Run a laboratory protocol or baseline battery to unlock analytics."
                    ).resolve(lang),
                    accentColor = activeAccent,
                    actionLabel = BilingualText("اجرای باتری استاندارد", "Launch Standardized Battery").resolve(lang),
                    onAction = onOpenAssessmentBattery
                )
            }
        } else {
            item(key = "analytics_kpi_strip") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScientificMetricDisplay(
                        label = BilingualText("رکورد برتر", "Peak Score").resolve(lang),
                        value = NexusFormat.decimal(bestScore, 1, lang),
                        accentColor = activeAccent,
                        modifier = Modifier.weight(1f)
                    )
                    ScientificMetricDisplay(
                        label = BilingualText("میانگین دقت", "Mean Acc").resolve(lang),
                        value = NexusFormat.percent(meanAccuracy, lang),
                        accentColor = colors.verifiedMint,
                        modifier = Modifier.weight(1f)
                    )
                    ScientificMetricDisplay(
                        label = BilingualText("میانه واکنش", "Median RT").resolve(lang),
                        value = if (meanRt > 0.0) NexusFormat.int(meanRt.toInt(), lang) else "—",
                        unit = if (meanRt > 0.0) BilingualText("م‌ث", "ms").resolve(lang) else null,
                        accentColor = colors.prestigeGold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 4. INTERACTIVE TOUCH-INSPECTABLE TRAJECTORY CHART
            item(key = "interactive_score_chart") {
                InteractiveDataChart(
                    title = BilingualText("مسیر تعاملی شاخص عملکرد", "Interactive Composite Score Trajectory").resolve(lang),
                    unitLabel = BilingualText("امتیاز", "pts").resolve(lang),
                    points = primaryTrajectory.takeLast(24),
                    pointLabels = trajectoryLabels.takeLast(24),
                    accentColor = activeAccent
                )
            }

            // 5. ACCURACY DISTRIBUTION TRAJECTORY
            item(key = "interactive_accuracy_chart") {
                InteractiveDataChart(
                    title = BilingualText("روند دقت پاسخ‌دهی در جلسات", "Session Accuracy Distribution (%)").resolve(lang),
                    unitLabel = if (lang.isRtl) "٪" else "%",
                    points = accuracyTrajectory.takeLast(24),
                    pointLabels = trajectoryLabels.takeLast(24),
                    accentColor = colors.verifiedMint
                )
            }

            // 6. REACTION TIME HISTOGRAM
            if (medianRts.isNotEmpty()) {
                item(key = "rt_histogram_panel") {
                    SpatialPanel(elevated = false) {
                        Text(
                            text = BilingualText("توزیع میانه زمان واکنش (میلی‌ثانیه)", "Median Reaction-Time Distribution (ms)").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        ReactionTimeHistogram(
                            reactionTimesMs = medianRts,
                            barColor = activeAccent,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 7. ADAPTIVE DIFFICULTY HISTORY (QUEST+)
            item(key = "quest_difficulty_history") {
                DifficultyHistoryChart(
                    levels = filteredDecisions.map { it.recommendedDifficulty }.takeLast(20),
                    accentColor = colors.prestigeGold
                )
            }
        }

        // 8. 28-DAY CONSISTENCY MATRIX & CROSS-LAB RADAR + BARS
        item(key = "consistency_matrix") {
            ConsistencyMatrixChart(
                sessionTimestampsEpochMs = allTimestamps,
                accentColor = colors.prestigeGold
            )
        }

        item(key = "cross_lab_comparison") {
            LaboratoryComparisonBars(
                domainScores = state.domainScores,
                domainSessionCounts = state.domainSessionCounts
            )
        }

        if (state.allSessions.isNotEmpty()) {
            item(key = "radar_and_battery_cta") {
                SpatialPanel(elevated = false, accentRim = colors.prestigeGold) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = BilingualText(
                                    "توازن ${NexusFormat.int(LaboratoryId.entries.size, lang)} قلمرو شناختی",
                                    "${LaboratoryId.entries.size}-Domain Psychometric Balance"
                                ).resolve(lang),
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                            Text(
                                // Named, not implied: the reader can see which axes are empty.
                                text = state.domainScores.keys.let { measured ->
                                    val missing = LaboratoryId.entries.filter { it !in measured }
                                    if (missing.isEmpty()) {
                                        BilingualText(
                                            "هر ${NexusFormat.int(LaboratoryId.entries.size, lang)} قلمرو داده دارد",
                                            "All ${LaboratoryId.entries.size} domains have data"
                                        ).resolve(lang)
                                    } else {
                                        BilingualText(
                                            "بدون داده: " + missing.joinToString("، ") { it.title.fa },
                                            "No data yet: " + missing.joinToString(", ") { it.title.en }
                                        ).resolve(lang)
                                    }
                                },
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary
                            )
                        }
                        PrecisionButton(
                            text = BilingualText("باتری معیار", "Benchmark").resolve(lang),
                            accentColor = colors.prestigeGold,
                            outlined = true,
                            onClick = onOpenAssessmentBattery
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    FourDomainRadarChart(
                        scoresZeroToHundred = state.domainScores,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 9. RECENT VERIFIED LEDGER
        if (filtered.isNotEmpty()) {
            item(key = "ledger_header") {
                Text(
                    text = BilingualText("دفتر کل جلسات تأییدشده", "Verified Session Telemetry Ledger").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
            }
            items(filtered.take(15), key = { it.session.sessionId }) { rel ->
                val labAccent = colors.accentForLab(rel.session.laboratoryId)
                SpatialPanel(elevated = false, cornerRadius = 16.dp, accentRim = labAccent.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = NexusFormat.exerciseTitle(rel.session.exerciseId, lang),
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = "${rel.session.laboratoryId.title.resolve(lang)} • ${NexusFormat.levelBadge(rel.session.difficultyLevel, lang)}",
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = labAccent
                            )
                            Text(
                                text = NexusFormat.ms(rel.metric?.medianRtMs ?: 0.0, lang),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkMuted
                            )
                        }
                    }
                }
            }
        }

        item(key = "analytics_bottom_spacer") {
            Spacer(modifier = Modifier.height(84.dp))
        }
    }
}
