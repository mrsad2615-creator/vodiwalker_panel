package com.hadaf.feature.analytics

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import java.util.Locale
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
                ((baseRec?.baselinePrimaryScore ?: 35.0) / 100.0).toFloat().coerceIn(0.15f, 1.0f)
            } else {
                domainSessions.mapNotNull { it.metric?.accuracy?.toFloat() }.average().toFloat().coerceIn(0.15f, 1.0f)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = colors.kineticAccent) {
            Text(
                text = BilingualText("مرکز تحلیل روان‌سنجی و روند پیشرفت", "Psychometric Performance & Telemetry Center").resolve(lang),
                style = NexusTheme.typography.editorialDisplay,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            NexusActionButton(
                text = BilingualText("اجرای باتری استاندارد پایه / بازآزمون", "Launch Standardized Baseline / Retest Battery").resolve(lang),
                accentColor = colors.prestigeGold,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenAssessmentBattery
            )
        }

        HonestTransferExpectationBanner()

        // 4-Domain Radar Chart
        NexusSpecularCard {
            Text(
                text = BilingualText("پروفایل چهاردامنه‌ای (VISION • TYPE • READ • BRAIN)", "Quad-Domain Psychometric Profile").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            NexusQuadDomainRadarChart(
                domainScoresNormalized = state.currentRadarScores,
                modifier = Modifier.fillMaxWidth().height(220.dp)
            )
        }

        // Laboratory Filter Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LaboratoryId.entries.forEach { lab ->
                val selected = lab == state.selectedFilterLab
                NexusActionButton(
                    text = lab.code,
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
                text = "${state.selectedFilterLab.code} • ${BilingualText("روند طولی امتیاز اصلی", "Longitudinal Primary Score").resolve(lang)}",
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            NexusLongitudinalTrendChart(
                series = longitudinalSeries,
                accentColor = colors.accentForLab(state.selectedFilterLab),
                modifier = Modifier.fillMaxWidth().height(140.dp)
            )
        }

        // Speed-Accuracy Tradeoff Curve
        NexusSpecularCard {
            Text(
                text = BilingualText("منحنی موازنه سرعت و دقت (SAT)", "Speed-Accuracy Tradeoff (SAT) Frontier").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            NexusSpeedAccuracyChart(
                pointsSpeedVsAccuracy = satPoints,
                modifier = Modifier.fillMaxWidth().height(140.dp)
            )
        }

        // RT Distribution Histogram
        if (rtSamples.isNotEmpty()) {
            NexusSpecularCard {
                Text(
                    text = BilingualText("توزیع زمان واکنش (ms)", "Reaction-Time Distribution (ms)").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                NexusRtHistogramChart(
                    reactionTimesMs = rtSamples,
                    accentColor = NexusPalette.CryoIceBlue,
                    modifier = Modifier.fillMaxWidth().height(120.dp)
                )
            }
        }

        // Glass-Box Adaptation Audit Trail
        if (state.adaptationLog.isNotEmpty()) {
            Text(
                text = BilingualText("دفتر ثبت تصمیم‌های تطبیقی (Glass-Box)", "Glass-Box Adaptation Audit Trail").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            state.adaptationLog.take(6).forEach { dec ->
                NexusSpecularCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(dec.exerciseId, style = NexusTheme.typography.metricTabularSmall, color = colors.kineticAccent)
                        Text(
                            text = "L${dec.previousDifficulty} → L${dec.effectiveDifficulty} (${dec.userAction.name})",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.prestigeGold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (lang.isRtl) dec.rationaleFa else dec.rationaleEn,
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                }
            }
        }

        // Recent Chronometric Session History
        Text(
            text = BilingualText("تاریخچه جلسات آزمایشگاهی", "Chronometric Session Ledger").resolve(lang),
            style = NexusTheme.typography.titleLarge,
            color = colors.inkPrimary
        )
        state.allSessions.take(10).forEach { rel ->
            val acc = ((rel.metric?.accuracy ?: 0.0) * 100).toInt()
            val rt = rel.metric?.medianRtMs?.let { String.format(Locale.US, "%.0f ms", it) } ?: "—"
            NexusSpecularCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${rel.session.laboratoryId.code} • ${rel.session.exerciseId}", style = NexusTheme.typography.captionLabel, color = colors.inkPrimary)
                    Text("$acc% • $rt", style = NexusTheme.typography.metricTabularSmall, color = colors.prestigeGold)
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}
