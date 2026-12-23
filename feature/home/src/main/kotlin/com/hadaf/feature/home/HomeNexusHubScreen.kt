package com.hadaf.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.hadaf.core.designsystem.components.NexusShadowedIconMedallion
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.graphics.NexusHoloOrb
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
            overallMasteryNormalized = if (sessions.isEmpty()) 0.42f else avgAcc.toFloat().coerceIn(0.24f, 1.0f),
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
    val isScrolled by remember { derivedStateOf { scroll.value > 24 } }

    var selectedDurationMin by rememberSaveable { mutableIntStateOf(10) }
    var selectedModeIdx by rememberSaveable { mutableIntStateOf(1) }
    var explorerFilterCode by rememberSaveable { mutableStateOf("ALL") }

    val nextSlotLab = state.dailyProtocolSlots.firstOrNull { !it.completed }?.exerciseId?.laboratory
        ?: LaboratoryId.VISION

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
    ) {
        // Scroll-reactive Sticky Header with Soft Multi-Layered Shadow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isScrolled) {
                        Modifier.shadow(
                            elevation = 6.dp,
                            ambientColor = Color(0xFF231E1A).copy(alpha = 0.14f),
                            spotColor = Color(0xFF231E1A).copy(alpha = 0.20f)
                        )
                    } else Modifier
                )
                .background(if (isScrolled) colors.surfaceElevated else colors.canvasPrimary)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NexusShadowedIconMedallion(
                    glyph = NexusGlyph.NEXUS_HUB,
                    accentColor = colors.kineticAccent,
                    boxSize = 44.dp,
                    iconSize = 22.dp,
                    cornerRadius = 14.dp
                )
                Column {
                    Text(
                        text = BilingualText("هدف", "HADAF").resolve(lang),
                        style = NexusTheme.typography.editorialDisplay,
                        color = colors.inkPrimary
                    )
                    val greetingName = state.observerName.takeIf {
                        it.isNotBlank() && !it.startsWith("Observer")
                    }
                    Text(
                        text = if (greetingName != null) {
                            BilingualText("خوش آمدی، $greetingName", "Welcome, $greetingName").resolve(lang)
                        } else {
                            BilingualText("آتلیه آرام تمرین ذهن، تندخوانی و تایپ", "Calm Studio for Vision, Reading & Focus").resolve(lang)
                        },
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactPillToggle(
                    text = if (colors.isDark) {
                        BilingualText("کتان روشن", "Linen").resolve(lang)
                    } else {
                        BilingualText("شب مخملی", "Velvet").resolve(lang)
                    },
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleTheme, lang, colors.isDark) }
                )
                CompactPillToggle(
                    text = if (lang == AppLanguage.FA) "EN" else "فارسی",
                    onClick = { viewModel.dispatch(HomeNexusIntent.ToggleLanguage, lang, colors.isDark) }
                )
            }
        }

        // Smooth Momentum-Scrollable Sanctuary Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Multi-Layered Daily Sanctuary Card (Zero Spinning Core — Calm 4-Ring Harmony Crest + Session Customizer)
            NexusSpecularCard(
                modifier = Modifier.fillMaxWidth(),
                accentBorderOverride = colors.kineticAccent
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.35f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = BilingualText("برنامه آرام و هدفمند امروز", "Today's Mindful Practice").resolve(lang),
                            style = NexusTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = BilingualText(
                                "زمان و ریتم دلخواهت را انتخاب کن؛ موتور تطبیقی سطح هر تمرین را متناسب با دقت تو تنظیم می‌کند.",
                                "Pick your preferred pace and duration; adaptive psychometrics tailors every step."
                            ).resolve(lang),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkSecondary
                        )
                    }

                    HarmonyRingsEmblem(
                        visionAccent = colors.accentForLab(LaboratoryId.VISION),
                        typeAccent = colors.accentForLab(LaboratoryId.TYPE),
                        readAccent = colors.accentForLab(LaboratoryId.READ),
                        brainAccent = colors.accentForLab(LaboratoryId.BRAIN),
                        progress = state.overallMasteryNormalized
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive Session Duration & Mode Customizer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceRecessed)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("مدت جلسه تمرین", "Session Duration").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 15).forEach { mins ->
                                val active = selectedDurationMin == mins
                                SelectableChip(
                                    label = if (lang == AppLanguage.FA) "${NexusFormat.int(mins, lang)} دقیقه" else "${mins}m",
                                    selected = active,
                                    accentColor = colors.kineticAccent,
                                    onClick = { selectedDurationMin = mins }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("ریتم پیشروی", "Training Pace").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        val modes = listOf(
                            BilingualText("ملایم", "Gentle"),
                            BilingualText("تطبیقی", "Adaptive"),
                            BilingualText("متمرکز", "Deep")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            modes.forEachIndexed { idx, label ->
                                SelectableChip(
                                    label = label.resolve(lang),
                                    selected = selectedModeIdx == idx,
                                    accentColor = colors.luminousHighlight,
                                    onClick = { selectedModeIdx = idx }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceRecessed)
                        .padding(vertical = 10.dp, horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TelemetryPill(
                        label = BilingualText("نوبت‌های کامل", "Sessions").resolve(lang),
                        value = NexusFormat.int(state.totalVerifiedSessions, lang)
                    )
                    TelemetryPill(
                        label = BilingualText("پیوستگی", "Streak").resolve(lang),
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
                        text = BilingualText("شروع جلسه امروز", "Begin Session").resolve(lang),
                        accentColor = colors.kineticAccent,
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

            // 2. Four Multi-Layered Studios Grid with Custom Shadowed Medallion Icons
            Text(
                text = BilingualText("بخش‌های چهارگانه مهارت", "Four Skill Studios").resolve(lang),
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
                        val progressFill by animateFloatAsState(
                            targetValue = ((doneCount % 10) / 10f).coerceAtLeast(0.22f),
                            animationSpec = NexusMotion.criticallyDampedSpring(),
                            label = "labProgress"
                        )

                        NexusSpecularCard(
                            modifier = Modifier.weight(1f),
                            accentBorderOverride = labAccent,
                            onClick = { onOpenLaboratory(lab) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                NexusShadowedIconMedallion(
                                    glyph = glyph,
                                    accentColor = labAccent,
                                    boxSize = 46.dp,
                                    iconSize = 23.dp,
                                    cornerRadius = 15.dp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(labAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (lang == AppLanguage.FA) {
                                            "${NexusFormat.int(totalInLab, lang)} تمرین"
                                        } else {
                                            "$totalInLab drills"
                                        },
                                        style = NexusTheme.typography.captionLabel,
                                        color = labAccent
                                    )
                                }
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
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceRecessed)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFill)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(labAccent)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Interactive 31-Exercise Filter & Quick Selector
            NexusSpecularCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = BilingualText("انتخاب مستقیم از ۳۱ تمرین تخصصی", "Explore All 31 Specialized Exercises").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filters = listOf(
                        "ALL" to BilingualText("همه (۳۱)", "All (31)"),
                        "VISION" to BilingualText("بینایی (۷)", "Vision (7)"),
                        "TYPE" to BilingualText("تایپ (۹)", "Typing (9)"),
                        "READ" to BilingualText("تندخوانی (۷)", "Reading (7)"),
                        "BRAIN" to BilingualText("تمرکز (۸)", "Brain (8)")
                    )
                    filters.forEach { (code, title) ->
                        SelectableChip(
                            label = title.resolve(lang),
                            selected = explorerFilterCode == code,
                            accentColor = colors.kineticAccent,
                            onClick = { explorerFilterCode = code }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                AnimatedContent(
                    targetState = explorerFilterCode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "catalogFilterAnim"
                ) { filterCode ->
                    val filteredProtocols = remember(filterCode) {
                        HadafScientificCatalog.exerciseProtocols.filter {
                            filterCode == "ALL" || it.exerciseId.laboratory.code == filterCode
                        }.take(6)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredProtocols.forEach { spec ->
                            val lab = spec.exerciseId.laboratory
                            val labAccent = colors.accentForLab(lab)
                            val glyph = when (lab) {
                                LaboratoryId.VISION -> NexusGlyph.VISION
                                LaboratoryId.TYPE -> NexusGlyph.TYPE
                                LaboratoryId.READ -> NexusGlyph.READ
                                LaboratoryId.BRAIN -> NexusGlyph.BRAIN
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surfaceRecessed)
                                    .clickable { onOpenLaboratory(lab) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                NexusShadowedIconMedallion(
                                    glyph = glyph,
                                    accentColor = labAccent,
                                    boxSize = 38.dp,
                                    iconSize = 19.dp,
                                    cornerRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = spec.name.resolve(lang),
                                        style = NexusTheme.typography.titleMedium,
                                        color = colors.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = spec.tagline.resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = colors.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(labAccent.copy(alpha = 0.16f))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = BilingualText("ورود", "Open").resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = labAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Daily Suggested Plan Checklist
            if (state.dailyProtocolSlots.isNotEmpty()) {
                NexusSpecularCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("گام‌های پیشنهادی امروز", "Today's Scheduled Steps").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = BilingualText("برنامه کامل ۷ روزه", "Full 7-Day Plan").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.kineticAccent,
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
                                .padding(vertical = 5.dp)
                                .clip(RoundedCornerShape(15.dp))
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
                                        BilingualText("تکمیل شد", "Completed").resolve(lang)
                                    } else {
                                        BilingualText("اجرا", "Start").resolve(lang)
                                    },
                                    style = NexusTheme.typography.captionLabel,
                                    color = if (slot.completed) colors.verifiedMint else Color(0xFFFFFCF7)
                                )
                            }
                        }
                    }
                }
            }

            HonestTransferExpectationBanner()
            Spacer(modifier = Modifier.height(88.dp))
        }
    }
}

/**
 * Calm, non-spinning 4-Ring Organic Harmony Medallion replacing the removed wireframe 3D core.
 */
@Composable
private fun HarmonyRingsEmblem(
    visionAccent: Color,
    typeAccent: Color,
    readAccent: Color,
    brainAccent: Color,
    progress: Float
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .size(112.dp)
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = visionAccent.copy(alpha = 0.22f),
                spotColor = visionAccent.copy(alpha = 0.30f)
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(colors.surfaceElevated, colors.canvasPrimary)
                )
            )
            .border(1.dp, visionAccent.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center
    ) {
        // The observatory: a projected wireframe sphere with depth-sorted satellites,
        // and the four studios as stations on the same orbit. It replaces four flat arcs
        // because the four arcs carried a number and nothing else.
        NexusHoloOrb(
            accentColor = colors.kineticAccent,
            modifier = Modifier.fillMaxSize().padding(4.dp),
            progress = progress,
            particleCount = 40,
            radiusFraction = 0.33f
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stations = listOf(visionAccent, typeAccent, readAccent, brainAccent)
            val center = Offset(size.width / 2f, size.height / 2f)
            val orbit = size.minDimension * 0.42f
            stations.forEachIndexed { index, accent ->
                val angle = (-PI / 2.0 + index * (PI / 2.0)).toFloat()
                val point = Offset(center.x + orbit * cos(angle), center.y + orbit * sin(angle))
                drawCircle(
                    color = accent.copy(alpha = 0.16f),
                    radius = 7.dp.toPx(),
                    center = point
                )
                drawCircle(color = accent, radius = 2.4.dp.toPx(), center = point)
            }
            // A hairline orbit ring ties the four stations to the sphere they belong to.
            drawCircle(
                color = colors.inkMuted.copy(alpha = 0.22f),
                radius = orbit,
                center = center,
                style = Stroke(width = 1f)
            )
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) accentColor else colors.surfaceElevated)
            .border(
                width = 1.dp,
                color = if (selected) accentColor else colors.inkMuted.copy(alpha = 0.28f),
                shape = CircleShape
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = NexusTheme.typography.captionLabel,
            color = if (selected) Color(0xFFFFFCF7) else colors.inkSecondary
        )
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
            .height(38.dp)
            .shadow(2.dp, CircleShape, ambientColor = Color(0xFF231E1A).copy(alpha = 0.12f))
            .clip(CircleShape)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.inkMuted.copy(alpha = 0.28f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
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
