package com.hadaf.feature.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.entity.AdaptationDecision
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusLongitudinalTrendChart
import com.hadaf.core.designsystem.components.NexusQuadDomainRadarChart
import com.hadaf.core.designsystem.components.NexusRtHistogramChart
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.NexusSpeedAccuracyChart
import com.hadaf.core.designsystem.graphics.NexusConsistencyHeatmap
import com.hadaf.core.designsystem.graphics.NexusConstellationBackdrop
import com.hadaf.core.designsystem.graphics.NexusGaugeRing
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@Immutable
data class PerformanceCenterUiState(
    val selectedFilterLab: LaboratoryId = LaboratoryId.VISION,
    val allSessions: List<SessionWithTelemetryRelation> = emptyList(),
    val baselines: List<BaselineRecord> = emptyList(),
    val adaptationLog: List<AdaptationDecision> = emptyList(),
    val currentRadarScores: Map<LaboratoryId, Float> = emptyMap()
)

@HiltViewModel
class PerformanceCenterViewModel @Inject constructor(
    repository: HadafRepository
) : ViewModel() {

    private val filterLab = MutableStateFlow(LaboratoryId.VISION)

    val uiState: StateFlow<PerformanceCenterUiState> = combine(
        filterLab,
        repository.observeAllCompletedSessions(),
        repository.observeBaselines(),
        repository.observeAdaptationDecisions()
    ) { lab, sessions, baselines, decisions ->
        val currentMap = LaboratoryId.entries.associateWith { domain ->
            val domainSessions = sessions.filter { it.session.laboratoryId == domain }
            if (domainSessions.isEmpty()) {
                val baseRec = baselines.firstOrNull { it.laboratoryId == domain }
                ((baseRec?.baselinePrimaryScore ?: 35.0) / 100.0).toFloat().coerceIn(0.18f, 1.0f)
            } else {
                domainSessions.mapNotNull { it.metric?.accuracy?.toFloat() }.average().toFloat().coerceIn(0.18f, 1.0f)
            }
        }
        PerformanceCenterUiState(
            selectedFilterLab = lab,
            allSessions = sessions,
            baselines = baselines,
            adaptationLog = decisions,
            currentRadarScores = currentMap
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PerformanceCenterUiState()
    )

    fun setFilterLab(lab: LaboratoryId) {
        filterLab.update { lab }
    }
}

@Composable
fun PerformanceCenterScreen(
    onOpenAssessmentBattery: () -> Unit,
    viewModel: PerformanceCenterViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language

    val labSessions = state.allSessions
        .filter { it.session.laboratoryId == state.selectedFilterLab }
        .reversed()

    val longitudinalSeries = labSessions.mapNotNull { rel ->
        rel.metric?.primaryScore?.toFloat()
    }

    val satPoints = labSessions.mapNotNull { rel ->
        val m = rel.metric ?: return@mapNotNull null
        val speedVal = (m.netWpm ?: m.effectiveReadingRate ?: (1000.0 / (m.medianRtMs ?: 500.0).coerceAtLeast(100.0) * 60.0)).toFloat()
        speedVal to m.accuracy.toFloat()
    }

    val rtSamples = labSessions.mapNotNull { it.metric?.medianRtMs }

    // The consistency grid and the weekly gauge are derived here rather than in the
    // ViewModel because they are a pure function of the sessions already in state.
    val dayMillis = 86_400_000L
    val nowEpochMs = System.currentTimeMillis()
    val consistencyDays = run {
        val buckets = IntArray(35)
        state.allSessions.forEach { rel ->
            val age = nowEpochMs - rel.session.completedAtEpochMs
            val daysAgo = (age / dayMillis).toInt()
            if (daysAgo in 0..34) buckets[daysAgo] += 1
        }
        val peak = (buckets.maxOrNull() ?: 0).coerceAtLeast(1)
        (34 downTo 0).map { index -> buckets[index].toFloat() / peak.toFloat() }
    }
    val sessionsThisWeek = state.allSessions.count {
        nowEpochMs - it.session.completedAtEpochMs in 0..(7 * dayMillis)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = colors.luminousHighlight) {
            Text(
                text = BilingualText("آمار و نمودار پیشرفت شما", "Performance & Progress").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "روند دقت، سرعت واکنش و تعادل چهار مهارت خود را در طول زمان دنبال کنید.",
                    "Track your accuracy, reaction speed, and four-domain balance over time."
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            NexusActionButton(
                text = BilingualText("آزمون جامع تعیین سطح", "Run Baseline Assessment").resolve(lang),
                accentColor = colors.prestigeGold,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenAssessmentBattery
            )
        }

        // 4-Domain Radar Chart
        NexusSpecularCard {
            Text(
                text = BilingualText("توازن چهار مهارت اصلی", "Four-Domain Balance").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            NexusQuadDomainRadarChart(
                domainScoresNormalized = state.currentRadarScores,
                modifier = Modifier.fillMaxWidth().height(210.dp)
            )
        }

        // Consistency: the shape of practice, not a score for it.
        NexusSpecularCard {
            Text(
                text = BilingualText("پیوستگی تمرین", "Practice Consistency").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NexusGaugeRing(
                    progress = (sessionsThisWeek / 7f).coerceIn(0f, 1f),
                    label = NexusFormat.int(sessionsThisWeek, lang),
                    caption = BilingualText("۷ روز", "7 days").resolve(lang),
                    accentColor = colors.verifiedMint,
                    modifier = Modifier.size(112.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = BilingualText(
                            "هر خانه یک روز است؛ روشن‌تر یعنی تمرین بیشتر. شکاف‌ها هم بخشی از تصویرند.",
                            "One tile per day; brighter means more practice. The gaps are part of the picture too."
                        ).resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    NexusConsistencyHeatmap(
                        dailyValues = consistencyDays,
                        modifier = Modifier.fillMaxWidth().height(104.dp)
                    )
                }
            }
        }

        // Laboratory Filter Selector using human localized names!
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LaboratoryId.entries.forEach { lab ->
                val selected = lab == state.selectedFilterLab
                val shortLabel = when (lab) {
                    LaboratoryId.VISION -> BilingualText("بینایی", "Vision").resolve(lang)
                    LaboratoryId.TYPE -> BilingualText("تایپ", "Type").resolve(lang)
                    LaboratoryId.READ -> BilingualText("مطالعه", "Read").resolve(lang)
                    LaboratoryId.BRAIN -> BilingualText("تمرکز", "Brain").resolve(lang)
                }
                NexusActionButton(
                    text = shortLabel,
                    outlined = !selected,
                    accentColor = colors.accentForLab(lab),
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setFilterLab(lab) }
                )
            }
        }

        // Longitudinal Time-Series Chart
        NexusSpecularCard {
            Text(
                text = "${state.selectedFilterLab.title.resolve(lang)} • ${BilingualText("روند پیشرفت امتیاز", "Score Trend").resolve(lang)}",
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (longitudinalSeries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NexusConstellationBackdrop(
                        accentColor = colors.accentForLab(state.selectedFilterLab),
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = BilingualText("هنوز تمرینی در این بخش ثبت نشده است.", "No sessions recorded in this studio yet.").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                }
            } else {
                NexusLongitudinalTrendChart(
                    series = longitudinalSeries,
                    accentColor = colors.accentForLab(state.selectedFilterLab),
                    modifier = Modifier.fillMaxWidth().height(140.dp)
                )
            }
        }

        if (satPoints.isNotEmpty()) {
            NexusSpecularCard {
                Text(
                    text = BilingualText("تعادل سرعت و دقت", "Speed vs. Accuracy").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                NexusSpeedAccuracyChart(
                    pointsSpeedVsAccuracy = satPoints,
                    modifier = Modifier.fillMaxWidth().height(130.dp)
                )
            }
        }

        if (rtSamples.isNotEmpty()) {
            NexusSpecularCard {
                Text(
                    text = BilingualText("توزیع سرعت واکنش", "Reaction Time Distribution").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                NexusRtHistogramChart(
                    reactionTimesMs = rtSamples,
                    accentColor = NexusPalette.CryoIceBlue,
                    modifier = Modifier.fillMaxWidth().height(110.dp)
                )
            }
        }

        if (state.allSessions.isNotEmpty()) {
            Text(
                text = BilingualText("تاریخچه تمرین‌های اخیر", "Recent Sessions").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.allSessions.take(10).forEach { rel ->
                val accStr = NexusFormat.percent(rel.metric?.accuracy ?: 0.0, lang)
                val rtStr = rel.metric?.medianRtMs?.let { NexusFormat.ms(it, lang) }
                    ?: rel.metric?.netWpm?.let { NexusFormat.wpm(it, lang) }
                    ?: rel.metric?.effectiveReadingRate?.let { NexusFormat.wpm(it, lang) }
                    ?: "—"
                NexusSpecularCard(cornerRadius = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = NexusFormat.exerciseTitle(rel.session.exerciseId, lang),
                                style = NexusTheme.typography.bodyPrimary,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = rel.session.laboratoryId.title.resolve(lang),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.accentForLab(rel.session.laboratoryId)
                            )
                        }
                        Text(
                            text = "$accStr • $rtStr",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.prestigeGold
                        )
                    }
                }
            }
        }

        HonestTransferExpectationBanner()
        Spacer(modifier = Modifier.height(84.dp))
    }
}
