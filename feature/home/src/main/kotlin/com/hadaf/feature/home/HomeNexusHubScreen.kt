package com.hadaf.feature.home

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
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
    val observerName: String = "",
    val baselineCompleted: Boolean = false,
    val totalVerifiedSessions: Int = 0,
    val activeDayStreak: Int = 0,
    val averageAccuracyRatio: Double = 0.0,
    val overallMasteryNormalized: Float = 0.35f,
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
        val avgAcc = sessions.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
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
            observerName = profile?.displayName.orEmpty(),
            baselineCompleted = profile?.baselineCompleted == true,
            totalVerifiedSessions = sessions.size,
            activeDayStreak = streak,
            averageAccuracyRatio = avgAcc,
            overallMasteryNormalized = if (sessions.isEmpty()) 0.38f else avgAcc.toFloat().coerceIn(0.22f, 1.0f),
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

    val nextSlotLab = state.dailyProtocolSlots.firstOrNull { !it.completed }?.exerciseId?.laboratory
        ?: LaboratoryId.VISION

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = BilingualText("هدف", "HADAF").resolve(lang),
                    style = NexusTheme.typography.editorialDisplay,
                    color = colors.inkPrimary
                )
                val greetingName = state.observerName.takeIf { it.isNotBlank() && it != "Observer" }
                Text(
                    text = if (greetingName != null) {
                        BilingualText("خوش آمدی، $greetingName", "Welcome back, $greetingName").resolve(lang)
                    } else {
                        BilingualText("باشگاه تمرین ذهن، تندخوانی و تایپ", "Cognitive, Reading & Typing Studio").resolve(lang)
                    },
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactPillToggle(
                    text = if (lang == AppLanguage.FA) "EN" else "فارسی",
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleLanguage, lang, colors.isDark) }
                )
                CompactPillToggle(
                    text = if (colors.isDark) "☀" else "☾",
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleTheme, lang, colors.isDark) }
                )
            }
        }

        // Hero Card with 3D Interactive Core + Instant Daily Start CTA
        NexusSpecularCard(
            modifier = Modifier.fillMaxWidth(),
            accentBorderOverride = colors.luminousHighlight
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1.2f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = BilingualText("آمادگی ذهنی امروز", "Daily Focus Hub").resolve(lang),
                        style = NexusTheme.typography.titleLarge,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = BilingualText(
                            "با روزی ۱۰ دقیقه تمرین هدفمند، سرعت دید، تایپ و تمرکز خودت را گام‌به‌گام ارتقا بده.",
                            "Build sharper visual speed, bilingual typing flow, and executive focus in 10 minutes a day."
                        ).resolve(lang),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    NexusCore3DViewport(
                        modifier = Modifier.fillMaxSize(),
                        masteryNormalized = state.overallMasteryNormalized,
                        isPrecision2DLocked = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceRecessed)
                    .padding(vertical = 10.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TelemetryPill(
                    label = BilingualText("تمرین‌های انجام‌شده", "Sessions").resolve(lang),
                    value = NexusFormat.int(state.totalVerifiedSessions, lang)
                )
                TelemetryPill(
                    label = BilingualText("روزهای پیاپی", "Day Streak").resolve(lang),
                    value = if (lang == AppLanguage.FA) {
                        "${NexusFormat.int(state.activeDayStreak, lang)} روز"
                    } else {
                        "${state.activeDayStreak}d"
                    }
                )
                TelemetryPill(
                    label = BilingualText("میانگین دقت", "Accuracy").resolve(lang),
                    value = if (state.totalVerifiedSessions == 0) "—" else NexusFormat.percent(state.averageAccuracyRatio, lang)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NexusActionButton(
                    text = BilingualText("شروع تمرین امروز ◀", "Start Today's Workout ▶").resolve(lang),
                    accentColor = colors.luminousHighlight,
                    modifier = Modifier.weight(1.35f),
                    onClick = { onOpenLaboratory(nextSlotLab) }
                )
                NexusActionButton(
                    text = BilingualText("تعیین سطح", "Baseline").resolve(lang),
                    outlined = true,
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(0.85f),
                    onClick = onOpenAssessment
                )
            }
        }

        // The 4 Flagship Laboratories Grid (2x2 Distinct Color Signatures)
        Text(
            text = BilingualText("بخش‌های چهارگانه تمرین", "Training Studios").resolve(lang),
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
                    val labAccent = colors.accentForLab(lab)
                    val totalInLab = ExerciseId.byLaboratory(lab).size
                    val doneCount = state.labSessionCounts[lab] ?: 0

                    NexusSpecularCard(
                        modifier = Modifier.weight(1f),
                        accentBorderOverride = labAccent,
                        onClick = { onOpenLaboratory(lab) }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(labAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            NexusVectorIcon(
                                glyph = glyph,
                                tint = labAccent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = lab.title.resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = lab.subtitle.resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (lang == AppLanguage.FA) {
                                "${NexusFormat.int(totalInLab, lang)} بازی • ${NexusFormat.int(doneCount, lang)} نوبت"
                            } else {
                                "$totalInLab exercises • $doneCount runs"
                            },
                            style = NexusTheme.typography.captionLabel,
                            color = labAccent
                        )
                    }
                }
            }
        }

        // Daily Recommended Exercises List
        if (state.dailyProtocolSlots.isNotEmpty()) {
            NexusSpecularCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = BilingualText("برنامه پیشنهادی روزانه", "Today's Suggested Plan").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = BilingualText("مشاهده همه", "View Plan").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.luminousHighlight,
                        modifier = Modifier.clickable { onOpenLibrary() }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                state.dailyProtocolSlots.forEach { slot ->
                    val protocol = HadafScientificCatalog.protocolFor(slot.exerciseId)
                    val labAccent = colors.accentForLab(slot.exerciseId.laboratory)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceRecessed)
                            .clickable { onOpenLaboratory(slot.exerciseId.laboratory) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = protocol.name.resolve(lang),
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (lang == AppLanguage.FA) {
                                    "${slot.exerciseId.laboratory.title.resolve(lang)} • ${NexusFormat.int(slot.targetMinutes, lang)} دقیقه"
                                } else {
                                    "${slot.exerciseId.laboratory.title.resolve(lang)} • ${slot.targetMinutes} min"
                                },
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (slot.completed) colors.verifiedMint.copy(alpha = 0.18f) else labAccent)
                                .clickable {
                                    viewModel.dispatch(
                                        HomeNexusIntent.TogglePlanItem(slot.itemId, !slot.completed),
                                        lang,
                                        colors.isDark
                                    )
                                    if (!slot.completed) {
                                        onOpenLaboratory(slot.exerciseId.laboratory)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (slot.completed) {
                                    BilingualText("✓ انجام شد", "✓ Done").resolve(lang)
                                } else {
                                    BilingualText("شروع", "Play").resolve(lang)
                                },
                                style = NexusTheme.typography.captionLabel,
                                color = if (slot.completed) colors.verifiedMint else colors.canvasPrimary
                            )
                        }
                    }
                }
            }
        }

        HonestTransferExpectationBanner()
        Spacer(modifier = Modifier.height(84.dp))
    }
}

@Composable
private fun CompactPillToggle(
    text: String,
    onClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.inkMuted.copy(alpha = 0.35f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = NexusTheme.typography.captionLabel,
            color = colors.inkPrimary
        )
    }
}

@Composable
private fun TelemetryPill(label: String, value: String) {
    val colors = NexusTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = NexusTheme.typography.titleLarge,
            color = colors.inkPrimary
        )
        Text(
            text = label,
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}
