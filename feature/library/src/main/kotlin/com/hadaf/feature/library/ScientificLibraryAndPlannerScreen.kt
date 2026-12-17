package com.hadaf.feature.library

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.designsystem.components.StageRingDeck
import com.hadaf.core.designsystem.components.GateSweepDeck
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.core.database.dao.TrainingPlanWithItemsRelation
import com.hadaf.core.database.entity.Achievement
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.core.designsystem.components.AdaptiveBottomSheet
import com.hadaf.core.designsystem.components.AnimatedAchievement
import com.hadaf.core.designsystem.components.ContextualControlPanel
import com.hadaf.core.designsystem.components.CustomSlider
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.InteractiveTimeline
import com.hadaf.core.designsystem.components.LaboratoryHeader
import com.hadaf.core.designsystem.components.MotionProgressIndicator
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.components.TimelineSlotModel
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.ExerciseProtocolSpec
import com.hadaf.domain.psychometrics.model.LaboratoryId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

private enum class QuestHubTab {
    QUEST_MISSIONS,
    PATH_MAP,
    WEEKLY_PLANNER,
    SCIENTIFIC_CORPUS
}

@Immutable
data class LibraryPlannerUiState(
    val activePlan: TrainingPlanWithItemsRelation? = null,
    val milestones: List<Achievement> = emptyList(),
    val labSessionCounts: Map<LaboratoryId, Int> = emptyMap(),
    val totalSessions: Int = 0,
    /** Cleared stages per protocol, straight from the exercise table — never inferred. */
    val clearedByExercise: Map<String, Int> = emptyMap()
)

@HiltViewModel
class LibraryPlannerViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<LibraryPlannerUiState> = combine(
        repository.observeActiveTrainingPlan(),
        repository.observeAchievements(),
        repository.observeAllCompletedSessions(),
        repository.observeAllExercises()
    ) { plan, milestones, sessions, exercises ->
        val counts = LaboratoryId.entries.associateWith { lab ->
            sessions.count { it.session.laboratoryId == lab }
        }
        LibraryPlannerUiState(
            activePlan = plan,
            milestones = milestones,
            labSessionCounts = counts,
            totalSessions = sessions.size,
            clearedByExercise = exercises.associate { it.exerciseId to it.clearedStages }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryPlannerUiState()
    )

    /**
     * The library's own measurement: was a protocol opened after a search, or after browsing?
     *
     * That single ratio is the only honest way to tell a library from a poster — and it is recorded
     * at the moment of the open, so it cannot be inflated by a search that found nothing.
     */
    fun noteProtocolOpened(afterSearch: Boolean, queryLength: Int) {
        viewModelScope.launch {
            repository.ux().record(UxInstrumentation.Event.LIBRARY_SEARCHED, queryLength.toDouble())
            repository.ux().record(
                UxInstrumentation.Event.LIBRARY_PROTOCOL_OPENED,
                numericValue = if (afterSearch) 1.0 else 0.0
            )
        }
    }

    /** The path map is a different surface from the library list, so it gets its own count. */
    fun noteJourneyOpened() {
        viewModelScope.launch { repository.ux().record(UxInstrumentation.Event.JOURNEY_OPENED) }
    }

    fun rebuildWeeklyPlan(focusLab: LaboratoryId, daysPerWeek: Int) {
        viewModelScope.launch {
            repository.saveTrainingPlanWithRestEnforcement(
                goalFocusLab = focusLab,
                requestedDaysPerWeek = daysPerWeek,
                restDayLabel = "FRIDAY"
            )
        }
    }
}

@Composable
fun ScientificLibraryAndPlannerScreen(
    onLaunchProtocolLab: (LaboratoryId) -> Unit = {},
    /**
     * Opens a laboratory **on a named protocol**.
     *
     * The path map knows which protocol it is drawing; making the person re-pick it inside the
     * laboratory was the last place where the map's knowledge was thrown away. The laboratory still
     * decides the stage — it reads the ladder itself — so this carries an intent, not a claim.
     */
    onLaunchProtocol: (ExerciseId) -> Unit = {},
    viewModel: LibraryPlannerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.BRAIN)

    var activeTab by remember { mutableStateOf(QuestHubTab.QUEST_MISSIONS) }
    var selectedFocus by remember(state.activePlan) {
        mutableStateOf(state.activePlan?.plan?.goalFocusLab ?: LaboratoryId.VISION)
    }
    var selectedDays by remember(state.activePlan) {
        mutableIntStateOf(state.activePlan?.plan?.targetDaysPerWeek ?: 5)
    }
    var searchQuery by remember { mutableStateOf("") }
    var corpusDomainFilter by remember { mutableStateOf<LaboratoryId?>(null) }
    var inspectedProtocol by remember { mutableStateOf<ExerciseProtocolSpec?>(null) }
    var mapExercise by remember { mutableStateOf<ExerciseId?>(null) }

    val unlockedCount = state.milestones.count { it.unlockedAtEpochMs != null }
    val totalMilestones = state.milestones.size.coerceAtLeast(1)

    val filteredProtocols = remember(searchQuery, corpusDomainFilter, lang) {
        HadafScientificCatalog.exerciseProtocols.filter { spec ->
            val matchesLab = corpusDomainFilter == null || spec.exerciseId.laboratory == corpusDomainFilter
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                spec.name.fa.contains(q, ignoreCase = true) ||
                spec.name.en.contains(q, ignoreCase = true) ||
                spec.tagline.resolve(lang).contains(q, ignoreCase = true) ||
                spec.cognitiveMechanism.resolve(lang).contains(q, ignoreCase = true)
            matchesLab && matchesQuery
        }
    }

    // LazyListScope is not a composable scope, so the journey note cannot live inside the
    // PATH_MAP branch with the item builders: it belongs here, keyed on the tab itself.
    LaunchedEffect(activeTab) {
        if (activeTab == QuestHubTab.PATH_MAP) viewModel.noteJourneyOpened()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "quest_header") {
            LaboratoryHeader(
                laboratoryId = null,
                title = BilingualText("مأموریت، برنامه و کتابخانه علمی", "Quest, Regimen & Monograph Library").resolve(lang),
                subtitle = BilingualText(
                    "مسیرهای تسلط شناختی، تقویم تمرینی هوشمند و مستندات ۳۱ پروتکل",
                    "Mastery progression quests, adaptive weekly calendar & 31 peer-reviewed monographs"
                ).resolve(lang),
                accentColor = colors.prestigeGold,
                protocolSummaryBadge = "${NexusFormat.int(unlockedCount, lang)}/${NexusFormat.int(state.milestones.size, lang)} ✦"
            )
        }

        item(key = "quest_tab_selector") {
            ContextualControlPanel(
                options = listOf(
                    QuestHubTab.QUEST_MISSIONS to BilingualText("مأموریت‌ها", "Quests").resolve(lang),
                    QuestHubTab.PATH_MAP to BilingualText("نقشهٔ مسیر", "Path Map").resolve(lang),
                    QuestHubTab.WEEKLY_PLANNER to BilingualText("برنامه هفتگی", "Planner").resolve(lang),
                    QuestHubTab.SCIENTIFIC_CORPUS to BilingualText("کتابخانه (۳۱)", "Library (31)").resolve(lang)
                ),
                selected = activeTab,
                accentColor = colors.prestigeGold,
                onSelect = { activeTab = it }
            )
        }

        when (activeTab) {
            QuestHubTab.QUEST_MISSIONS -> {
                item(key = "quest_campaign_banner") {
                    SpatialPanel(elevated = true, accentRim = colors.prestigeGold) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = BilingualText("پیشرفت کمپین تسلط شناختی", "Cognitive Mastery Campaign").resolve(lang),
                                    style = NexusTheme.typography.titleMedium,
                                    color = colors.inkPrimary
                                )
                                Text(
                                    text = BilingualText(
                                        "${NexusFormat.int(state.totalSessions, lang)} جلسه تأییدشده • ${NexusFormat.int(unlockedCount, lang)} نشان بازشده",
                                        "${state.totalSessions} verified sessions • $unlockedCount milestones unlocked"
                                    ).resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = colors.inkSecondary
                                )
                            }
                            Text(
                                text = NexusFormat.percent(unlockedCount.toDouble() / totalMilestones.toDouble(), lang),
                                style = NexusTheme.typography.metricTabularLarge,
                                color = colors.prestigeGold
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        MotionProgressIndicator(
                            progress = unlockedCount.toFloat() / totalMilestones.toFloat(),
                            accentColor = colors.prestigeGold,
                            height = 8.dp
                        )
                    }
                }

                item(key = "domain_expeditions_title") {
                    Text(
                        text = BilingualText("مأموریت‌های چهار آزمایشگاه", "Active Laboratory Expeditions").resolve(lang),
                        style = NexusTheme.typography.titleLarge,
                        color = colors.inkPrimary
                    )
                }

                items(LaboratoryId.entries, key = { "expedition_${it.name}" }) { lab ->
                    val labCount = state.labSessionCounts[lab] ?: 0
                    val targetCount = 5
                    val labAccent = colors.accentForLab(lab)
                    SpatialPanel(
                        elevated = false,
                        accentRim = labAccent.copy(alpha = 0.5f),
                        onClick = { onLaunchProtocolLab(lab) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = lab.title.resolve(lang),
                                    style = NexusTheme.typography.titleMedium,
                                    color = labAccent
                                )
                                Text(
                                    text = BilingualText(
                                        "هدف مرحله: تکمیل ${NexusFormat.int(targetCount, lang)} جلسه کالیبره در این آزمایشگاه",
                                        "Expedition Goal: Complete $targetCount calibrated sessions in this laboratory"
                                    ).resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = colors.inkSecondary
                                )
                            }
                            PrecisionButton(
                                text = BilingualText("ورود", "Enter").resolve(lang),
                                accentColor = labAccent,
                                outlined = labCount >= targetCount,
                                onClick = { onLaunchProtocolLab(lab) }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        MotionProgressIndicator(
                            progress = (labCount.toFloat() / targetCount.toFloat()).coerceIn(0f, 1f),
                            accentColor = labAccent,
                            height = 6.dp
                        )
                    }
                }

                if (state.milestones.isNotEmpty()) {
                    item(key = "milestones_header") {
                        Text(
                            text = BilingualText("نشان‌های علمی ثبت‌شده", "Verified Psychometric Milestones").resolve(lang),
                            style = NexusTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                    }
                    items(state.milestones, key = { it.achievementId }) { ms ->
                        AnimatedAchievement(
                            title = if (lang.isRtl) ms.titleFa else ms.titleEn,
                            description = if (lang.isRtl) ms.criterionFa else ms.criterionEn,
                            currentValue = (ms.progressRatio * 100.0).coerceIn(0.0, 100.0),
                            targetThreshold = 100.0,
                            unlocked = ms.unlockedAtEpochMs != null,
                            accentColor = colors.prestigeGold
                        )
                    }
                }
            }

            QuestHubTab.PATH_MAP -> {
                // Which protocol's path is on the map. Default: the focus laboratory's furthest-
                // cleared protocol, because that is the path a person is actually walking; if
                // nothing is cleared, the laboratory's first protocol, so the map is never blank.
                val labProtocols = ExerciseId.byLaboratory(selectedFocus)
                val defaultExercise = labProtocols.maxByOrNull { state.clearedByExercise[it.id] ?: 0 }
                    ?: labProtocols.firstOrNull()
                val shownExercise = mapExercise?.takeIf { it.laboratory == selectedFocus } ?: defaultExercise

                if (shownExercise == null) {
                    item(key = "path_map_empty") {
                        SpatialPanel {
                            Text(
                                text = BilingualText(
                                    "برای این آزمایشگاه پروتکلی ثبت نشده است.",
                                    "No protocol is registered for this laboratory."
                                ).resolve(lang),
                                style = NexusTheme.typography.bodyPrimary,
                                color = colors.inkSecondary
                            )
                        }
                    }
                } else {
                    val cleared = (state.clearedByExercise[shownExercise.id] ?: 0)
                        .coerceIn(0, StageLadder.STAGE_COUNT)
                    val openStage = StageLadder.frontier(cleared)
                    val phase = StageLadder.phaseOf(openStage)
                    val accentPath = colors.accentForLab(selectedFocus)
                    val gate = StageLadder.phaseIndex(openStage)
                    val gateJustCleared = cleared > 0 && cleared % StageLadder.STEPS_PER_PHASE == 0

                    item(key = "path_map_selector") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ContextualControlPanel(
                                options = LaboratoryId.entries.map { lab ->
                                    lab to lab.title.resolve(lang)
                                },
                                selected = selectedFocus,
                                accentColor = colors.prestigeGold,
                                onSelect = { lab ->
                                    selectedFocus = lab
                                    mapExercise = null
                                }
                            )
                            ContextualControlPanel(
                                options = labProtocols.map { exercise ->
                                    exercise to HadafScientificCatalog.protocolFor(exercise).name.resolve(lang)
                                },
                                selected = shownExercise,
                                accentColor = accentPath,
                                onSelect = { exercise -> mapExercise = exercise }
                            )
                        }
                    }

                    item(key = "path_map_start") {
                        // The map's one action: start the stage that is actually open. It sits above
                        // the ring because it is the only thing on this tab that changes state.
                        SpatialPanel(elevated = true, accentRim = accentPath, cornerRadius = 20.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (cleared >= StageLadder.STAGE_COUNT) {
                                            BilingualText("مسیر کامل شد", "Path complete").resolve(lang)
                                        } else {
                                            BilingualText("مرحلهٔ باز", "Open stage").resolve(lang)
                                        },
                                        style = NexusTheme.typography.captionLabel,
                                        color = accentPath
                                    )
                                    Text(
                                        text = StageLadder.stageName(openStage, lang, cleared),
                                        style = NexusTheme.typography.titleLarge,
                                        color = colors.inkPrimary
                                    )
                                    Text(
                                        text = BilingualText(
                                            "${HadafScientificCatalog.protocolFor(shownExercise).name.resolve(lang)} • عبور از ${StageLadder.passBar(openStage)}٪",
                                            "${HadafScientificCatalog.protocolFor(shownExercise).name.resolve(lang)} • pass bar ${StageLadder.passBar(openStage)}%"
                                        ).resolve(lang),
                                        style = NexusTheme.typography.technicalMetadata,
                                        color = colors.inkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                PrecisionButton(
                                    text = if (cleared >= StageLadder.STAGE_COUNT) {
                                        BilingualText("نگهداشت", "Maintain").resolve(lang)
                                    } else {
                                        BilingualText("شروع", "Start").resolve(lang)
                                    },
                                    accentColor = accentPath,
                                    onClick = {
                                        viewModel.noteJourneyOpened()
                                        onLaunchProtocol(shownExercise)
                                    }
                                )
                            }
                        }
                    }

                    item(key = "path_map_orbit") {
                        SpatialPanel(elevated = true, accentRim = accentPath, cornerRadius = 24.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = phase.title.resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = accentPath
                                    )
                                    Text(
                                        text = StageLadder.stageName(openStage, lang, cleared),
                                        style = NexusTheme.typography.titleLarge,
                                        color = colors.inkPrimary
                                    )
                                    Text(
                                        text = BilingualText(
                                            "دروازهٔ $gate از ${StageLadder.PHASE_COUNT} • عبور از ${StageLadder.passBar(openStage)}٪",
                                            "Gate $gate of ${StageLadder.PHASE_COUNT} • pass bar ${StageLadder.passBar(openStage)}%"
                                        ).resolve(lang),
                                        style = NexusTheme.typography.technicalMetadata,
                                        color = colors.inkSecondary
                                    )
                                }
                                StageRingDeck(
                                    stage = openStage,
                                    totalStages = StageLadder.STAGE_COUNT,
                                    gateEvery = StageLadder.STEPS_PER_PHASE,
                                    phaseLabel = BilingualText(
                                        "فاز ${StageLadder.phaseIndex(openStage)} از ${StageLadder.PHASE_COUNT}",
                                        "Phase ${StageLadder.phaseIndex(openStage)} of ${StageLadder.PHASE_COUNT}"
                                    ),
                                    accentColor = accentPath,
                                    diameter = 168.dp
                                )
                            }

                            if (gateJustCleared) {
                                // A gate sweep only when a gate has actually closed: `cleared` landing
                                // exactly on a multiple of six is the one moment the ring has news.
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    GateSweepDeck(
                                        progress = 1f,
                                        accentColor = colors.prestigeGold,
                                        diameter = 120.dp
                                    )
                                }
                                Text(
                                    text = BilingualText(
                                        "دروازهٔ ${gate - 1} بسته شد؛ فاز تازه باز است.",
                                        "Gate ${gate - 1} closed. A new phase is open."
                                    ).resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = colors.prestigeGold
                                )
                            }
                        }
                    }

                    item(key = "path_map_ladder_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = BilingualText("۳۶ مرحله", "36 stages").resolve(lang),
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = BilingualText(
                                    "$cleared پاک‌شده • $openStage باز",
                                    "$cleared cleared • $openStage open"
                                ).resolve(lang),
                                style = NexusTheme.typography.technicalMetadata,
                                color = colors.inkMuted
                            )
                        }
                    }

                    items(
                        items = (1..StageLadder.STAGE_COUNT).toList(),
                        key = { stage -> "path_stage_$stage" }
                    ) { stage ->
                        val isCleared = stage <= cleared
                        val isOpen = stage == openStage && cleared < StageLadder.STAGE_COUNT
                        val isGate = StageLadder.isGate(stage)
                        val stageAccent = when {
                            isOpen -> accentPath
                            isCleared -> colors.verifiedMint
                            else -> colors.inkMuted
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        isOpen -> accentPath.copy(alpha = 0.10f)
                                        isCleared -> colors.surfaceRecessed
                                        else -> colors.surfaceRecessed.copy(alpha = 0.55f)
                                    }
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // State is carried by a mark and by opacity, not by colour alone.
                            Text(
                                text = when {
                                    isOpen -> "◎"
                                    isCleared -> "✓"
                                    else -> "·"
                                },
                                style = NexusTheme.typography.metricTabularSmall,
                                color = stageAccent
                            )
                            Text(
                                text = NexusFormat.int(stage, lang),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = stageAccent
                            )
                            Text(
                                text = StageLadder.stageName(stage, lang, cleared),
                                style = NexusTheme.typography.bodyPrimary,
                                color = if (isOpen || isCleared) colors.inkPrimary else colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isGate) {
                                Text(
                                    text = BilingualText("دروازه", "gate").resolve(lang),
                                    style = NexusTheme.typography.technicalMetadata,
                                    color = colors.prestigeGold
                                )
                            }
                        }
                    }
                }
            }

            QuestHubTab.WEEKLY_PLANNER -> {
                item(key = "planner_generator_panel") {
                    SpatialPanel(elevated = true, accentRim = accent) {
                        Text(
                            text = BilingualText("طراح هوشمند برنامه هفتگی", "Adaptive Weekly Regimen Generator").resolve(lang),
                            style = NexusTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText(
                                "آزمایشگاه کانونی و تعداد روزهای تمرین (حداکثر ۶ روز با یک روز بازیابی الزامی) را تنظیم کنید.",
                                "Select your primary focus laboratory and active days (2–6 days/week with mandatory recovery rest day)."
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        ContextualControlPanel(
                            title = BilingualText("آزمایشگاه کانونی", "Primary Focus Laboratory").resolve(lang),
                            options = LaboratoryId.entries.map { lab ->
                                lab to when (lab) {
                                    LaboratoryId.VISION -> BilingualText("بینایی", "Vision").resolve(lang)
                                    LaboratoryId.TYPE -> BilingualText("تایپ", "Type").resolve(lang)
                                    LaboratoryId.READ -> BilingualText("تندخوانی", "Read").resolve(lang)
                                    LaboratoryId.BRAIN -> BilingualText("ذهن", "Brain").resolve(lang)
                                    LaboratoryId.MEMORY -> BilingualText("حافظه", "Memory").resolve(lang)
                                }
                            },
                            selected = selectedFocus,
                            accentColor = colors.accentForLab(selectedFocus),
                            onSelect = { selectedFocus = it }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        CustomSlider(
                            label = BilingualText("تعداد روزهای تمرین در هفته", "Active Training Days per Week").resolve(lang),
                            value = selectedDays.toFloat(),
                            valueRange = 2f..6f,
                            steps = 3,
                            formattedValue = BilingualText(
                                "${NexusFormat.int(selectedDays, lang)} روز فعال + استراحت",
                                "$selectedDays days / week + rest"
                            ).resolve(lang),
                            accentColor = colors.prestigeGold,
                            onValueChange = { selectedDays = it.roundToInt().coerceIn(2, 6) }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        PrecisionButton(
                            text = BilingualText("ساخت و ثبت برنامه هفتگی", "Synthesize Weekly Regimen").resolve(lang),
                            accentColor = colors.prestigeGold,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.rebuildWeeklyPlan(selectedFocus, selectedDays) }
                        )
                    }
                }

                item(key = "interactive_regimen_timeline") {
                    val itemsList = state.activePlan?.items.orEmpty()
                    val timelineSlots = itemsList.mapNotNull { item ->
                        val ex = ExerciseId.fromId(item.exerciseId) ?: return@mapNotNull null
                        TimelineSlotModel(
                            dayTitle = NexusFormat.dayOfWeekTitle(item.dayOfWeek, lang),
                            slotNumber = item.slotOrder,
                            protocolTitle = NexusFormat.exerciseTitle(item.exerciseId, lang),
                            laboratoryId = ex.laboratory,
                            targetMinutes = item.targetMinutes,
                            completed = item.completedThisCycle
                        )
                    }
                    if (timelineSlots.isNotEmpty()) {
                        Text(
                            text = BilingualText("جدول زمانی پروتکل‌های هفته", "Scheduled Weekly Protocol Timeline").resolve(lang),
                            style = NexusTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        InteractiveTimeline(
                            slots = timelineSlots,
                            onSelectSlot = { slot -> onLaunchProtocolLab(slot.laboratoryId) }
                        )
                    }
                }
            }

            QuestHubTab.SCIENTIFIC_CORPUS -> {
                item(key = "scientific_honesty_banner") {
                    HonestTransferExpectationBanner()
                }

                item(key = "corpus_search_and_filter") {
                    SpatialPanel(elevated = false) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceRecessed)
                                .border(1.dp, colors.metallicBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = BilingualText(
                                        "جستجو در نام پروتکل یا مکانیسم شناختی...",
                                        "Search protocol title or cognitive mechanism..."
                                    ).resolve(lang),
                                    style = NexusTheme.typography.bodyPrimary,
                                    color = colors.inkMuted
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                                cursorBrush = SolidColor(colors.prestigeGold),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val filterOpts: List<Pair<LaboratoryId?, String>> = listOf(
                            null to BilingualText("همه (۳۱)", "All (31)").resolve(lang),
                            LaboratoryId.VISION to BilingualText("بینایی (۷)", "Vision (7)").resolve(lang),
                            LaboratoryId.TYPE to BilingualText("تایپ (۹)", "Type (9)").resolve(lang),
                            LaboratoryId.READ to BilingualText("تندخوانی (۷)", "Read (7)").resolve(lang),
                            LaboratoryId.BRAIN to BilingualText("ذهن (۸)", "Brain (8)").resolve(lang)
                        )
                        ContextualControlPanel(
                            options = filterOpts,
                            selected = corpusDomainFilter,
                            accentColor = corpusDomainFilter?.let { colors.accentForLab(it) } ?: colors.prestigeGold,
                            onSelect = { corpusDomainFilter = it }
                        )
                    }
                }

                items(filteredProtocols, key = { it.exerciseId.id }) { spec ->
                    val labAccent = colors.accentForLab(spec.exerciseId.laboratory)
                    val primaryRef = remember(spec.referenceIds) {
                        HadafScientificCatalog.scientificReferences.firstOrNull { it.refId in spec.referenceIds }
                    }
                    SpatialPanel(
                        elevated = false,
                        accentRim = labAccent.copy(alpha = 0.42f),
                        onClick = {
                            inspectedProtocol = spec
                            viewModel.noteProtocolOpened(
                                afterSearch = searchQuery.isNotBlank(),
                                queryLength = searchQuery.trim().length
                            )
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.exerciseId.laboratory.title.resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = labAccent
                                )
                                Text(
                                    text = spec.name.resolve(lang),
                                    style = NexusTheme.typography.titleMedium,
                                    color = colors.inkPrimary
                                )
                            }
                            EvidenceBadgeChip(tier = spec.exerciseId.defaultEvidenceTier)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = spec.tagline.resolve(lang),
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (primaryRef != null) "DOI: ${primaryRef.doi}" else spec.exerciseId.versionTag,
                                style = NexusTheme.typography.technicalMetadata,
                                color = colors.prestigeGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = BilingualText("مشاهده تک‌نگاری", "Inspect Monograph").resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = labAccent
                                )
                                NexusVectorIcon(
                                    glyph = NexusGlyph.CHEVRON_FORWARD,
                                    tint = labAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "quest_bottom_spacer") {
            Spacer(modifier = Modifier.height(84.dp))
        }
    }

    AdaptiveBottomSheet(
        visible = inspectedProtocol != null,
        onDismiss = { inspectedProtocol = null },
        accentColor = inspectedProtocol?.let { colors.accentForLab(it.exerciseId.laboratory) } ?: colors.prestigeGold
    ) {
        inspectedProtocol?.let { spec ->
            val labAccent = colors.accentForLab(spec.exerciseId.laboratory)
            val refs = remember(spec.referenceIds) {
                HadafScientificCatalog.scientificReferences.filter { it.refId in spec.referenceIds }
            }
            Text(text = spec.name.resolve(lang), style = NexusTheme.typography.titleLarge, color = labAccent)
            EvidenceBadgeChip(tier = spec.exerciseId.defaultEvidenceTier)
            Text(
                text = spec.cognitiveMechanism.resolve(lang),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkPrimary
            )
            Text(
                text = spec.limitationSummary.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
            refs.forEach { r ->
                Text(
                    text = "• ${r.authors} (${r.year}) — ${r.journal} • DOI: ${r.doi}",
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.prestigeGold
                )
            }
            PrecisionButton(
                text = BilingualText("ورود به آزمایشگاه این پروتکل", "Launch Protocol Laboratory").resolve(lang),
                accentColor = labAccent,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val targetLab = spec.exerciseId.laboratory
                    inspectedProtocol = null
                    onLaunchProtocolLab(targetLab)
                }
            )
        }
    }
}
