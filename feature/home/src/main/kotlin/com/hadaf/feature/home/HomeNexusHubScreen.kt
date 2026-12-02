package com.hadaf.feature.home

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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@Immutable
data class DailyProtocolSlotUi(
    val itemId: String,
    val exerciseId: ExerciseId,
    val targetMinutes: Int,
    val completed: Boolean
)

@Immutable
data class HomeNexusUiState(
    val observerName: String = "Observer",
    val baselineCompleted: Boolean = false,
    val totalVerifiedSessions: Int = 0,
    val activeDayStreak: Int = 0,
    val overallMasteryNormalized: Float = 0.25f,
    val labSessionCounts: Map<LaboratoryId, Int> = emptyMap(),
    val dailyProtocolSlots: List<DailyProtocolSlotUi> = emptyList()
)

sealed interface HomeNexusIntent {
    data object ToggleLanguage : HomeNexusIntent
    data object ToggleTheme : HomeNexusIntent
    data class TogglePlanItem(val itemId: String, val completed: Boolean) : HomeNexusIntent
}

@HiltViewModel
class HomeNexusViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<HomeNexusUiState> = combine(
        repository.observePrimaryProfile(),
        repository.observeAllCompletedSessions(),
        repository.observeActiveTrainingPlan()
    ) { profile, sessions, planRelation ->
        val dayBuckets = sessions
            .map { it.session.completedAtEpochMs / 86_400_000L }
            .distinct()
            .sortedDescending()
        val streak = computeConsecutiveDays(dayBuckets)
        val labCounts = LaboratoryId.entries.associateWith { lab ->
            sessions.count { it.session.laboratoryId == lab }
        }
        val avgAcc = sessions.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.30
        val slots = planRelation?.items.orEmpty().take(4).mapNotNull { item ->
            val ex = ExerciseId.fromId(item.exerciseId) ?: return@mapNotNull null
            DailyProtocolSlotUi(
                itemId = item.itemId,
                exerciseId = ex,
                targetMinutes = item.targetMinutes,
                completed = item.completedThisCycle
            )
        }
        HomeNexusUiState(
            observerName = profile?.displayName ?: "Observer",
            baselineCompleted = profile?.baselineCompleted == true,
            totalVerifiedSessions = sessions.size,
            activeDayStreak = streak,
            overallMasteryNormalized = avgAcc.toFloat().coerceIn(0.18f, 1.0f),
            labSessionCounts = labCounts,
            dailyProtocolSlots = slots
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeNexusUiState()
    )

    fun dispatch(intent: HomeNexusIntent, currentLanguage: AppLanguage, currentDark: Boolean) {
        viewModelScope.launch {
            when (intent) {
                HomeNexusIntent.ToggleLanguage -> {
                    val next = if (currentLanguage == AppLanguage.FA) AppLanguage.EN else AppLanguage.FA
                    repository.updateLanguage(next)
                }
                HomeNexusIntent.ToggleTheme -> {
                    repository.updateDarkTheme(!currentDark)
                }
                is HomeNexusIntent.TogglePlanItem -> {
                    repository.toggleTrainingPlanItemCompleted(intent.itemId, intent.completed)
                }
            }
        }
    }

    private fun computeConsecutiveDays(sortedDescEpochDays: List<Long>): Int {
        if (sortedDescEpochDays.isEmpty()) return 0
        var streak = 1
        for (i in 1 until sortedDescEpochDays.size) {
            if (sortedDescEpochDays[i - 1] - sortedDescEpochDays[i] == 1L) {
                streak++
            } else {
                break
            }
        }
        return streak
    }
}

@Composable
fun HomeNexusHubScreen(
    onOpenLaboratory: (LaboratoryId) -> Unit,
    onOpenAssessment: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeNexusViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Instrument Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = BilingualText("هدف • NEXUS CORE", "HADAF • NEXUS CORE").resolve(lang),
                    style = NexusTheme.typography.editorialDisplay,
                    color = colors.inkPrimary
                )
                Text(
                    text = BilingualText(
                        "سامانه آفلاین روان‌سنجی و توان‌مندسازی شناختی • ${state.observerName}",
                        "100% Air-Gapped Psychometric Instrument • ${state.observerName}"
                    ).resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusActionButton(
                    text = if (lang == AppLanguage.FA) "EN" else "فا",
                    outlined = true,
                    accentColor = colors.prestigeGold,
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleLanguage, lang, colors.isDark) }
                )
                NexusActionButton(
                    text = if (colors.isDark) "☀" else "☾",
                    outlined = true,
                    accentColor = colors.luminousHighlight,
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleTheme, lang, colors.isDark) }
                )
            }
        }

        // Interactive 3D + AGSL NEXUS CORE Hero Card
        NexusSpecularCard(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                contentAlignment = Alignment.Center
            ) {
                NexusCore3DViewport(
                    modifier = Modifier.fillMaxSize(),
                    masteryNormalized = state.overallMasteryNormalized,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryPill(
                    label = BilingualText("جلسات معتبر", "Verified Sessions").resolve(lang),
                    value = String.format(Locale.US, "%d", state.totalVerifiedSessions)
                )
                TelemetryPill(
                    label = BilingualText("پیوستگی روزانه", "Active Streak").resolve(lang),
                    value = "${state.activeDayStreak}d"
                )
                TelemetryPill(
                    label = BilingualText("خط پایه", "Baseline").resolve(lang),
                    value = if (state.baselineCompleted) "CALIBRATED" else "OPTIONAL"
                )
            }
        }

        // Daily Adaptive Protocol
        NexusSpecularCard(
            modifier = Modifier.fillMaxWidth(),
            accentBorderOverride = colors.kineticAccent
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = BilingualText("پروتکل تطبیقی روزانه", "Daily Adaptive Protocol").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                NexusActionButton(
                    text = BilingualText("ارزیابی استاندارد", "Assessment").resolve(lang),
                    outlined = true,
                    accentColor = colors.prestigeGold,
                    onClick = onOpenAssessment
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            state.dailyProtocolSlots.forEach { slot ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${slot.exerciseId.laboratory.title.resolve(lang)} • ${slot.exerciseId.primaryMetricLabel.resolve(lang)}",
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "${slot.targetMinutes} min • ${slot.exerciseId.defaultEvidenceTier.badge}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.inkMuted
                        )
                    }
                    NexusActionButton(
                        text = if (slot.completed) {
                            BilingualText("تکمیل شد ✓", "Done ✓").resolve(lang)
                        } else {
                            BilingualText("آغاز", "Launch").resolve(lang)
                        },
                        accentColor = colors.accentForLab(slot.exerciseId.laboratory),
                        outlined = slot.completed,
                        onClick = {
                            viewModel.dispatch(
                                HomeNexusIntent.TogglePlanItem(slot.itemId, !slot.completed),
                                lang,
                                colors.isDark
                            )
                            onOpenLaboratory(slot.exerciseId.laboratory)
                        }
                    )
                }
            }
        }

        // The 4 Flagship Laboratories Grid
        Text(
            text = BilingualText("چهار آزمایشگاه تخصصی هدف", "The Four Flagship Laboratories").resolve(lang),
            style = NexusTheme.typography.titleLarge,
            color = colors.inkPrimary
        )

        LaboratoryId.entries.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { lab ->
                    val glyph = when (lab) {
                        LaboratoryId.VISION -> NexusGlyph.VISION
                        LaboratoryId.TYPE -> NexusGlyph.TYPE
                        LaboratoryId.READ -> NexusGlyph.READ
                        LaboratoryId.BRAIN -> NexusGlyph.BRAIN
                    }
                    val count = state.labSessionCounts[lab] ?: 0
                    NexusSpecularCard(
                        modifier = Modifier.weight(1f),
                        accentBorderOverride = colors.accentForLab(lab),
                        onClick = { onOpenLaboratory(lab) }
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NexusVectorIcon(
                                glyph = glyph,
                                tint = colors.accentForLab(lab),
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = lab.code,
                                style = NexusTheme.typography.metricTabularSmall,
                                color = colors.accentForLab(lab)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = lab.title.resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = lab.subtitle.resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${ExerciseId.byLaboratory(lab).size} protocols • $count sessions",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.inkMuted
                        )
                    }
                }
            }
        }

        // Quick Utility Row: Scientific Library & Vault Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NexusActionButton(
                text = BilingualText("کتابخانه علمی و برنامه", "Library & Planner").resolve(lang),
                outlined = true,
                accentColor = colors.luminousHighlight,
                modifier = Modifier.weight(1f),
                onClick = onOpenLibrary
            )
            NexusActionButton(
                text = BilingualText("پشتیبان رمزنگاری و تنظیمات", "Vault & Settings").resolve(lang),
                outlined = true,
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = onOpenSettings
            )
        }

        HonestTransferExpectationBanner()
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun TelemetryPill(label: String, value: String) {
    val colors = NexusTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = NexusTheme.typography.metricTabularLarge,
            color = colors.prestigeGold
        )
        Text(
            text = label,
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}
