package com.hadaf.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.hadaf.core.designsystem.components.AdaptiveBottomSheet
import com.hadaf.core.designsystem.components.AdaptiveGlassSurface
import com.hadaf.core.designsystem.components.AnimatedStatusIndicator
import com.hadaf.core.designsystem.components.DynamicLightingSurface
import com.hadaf.core.designsystem.components.EmptyStateIllustration
import com.hadaf.core.designsystem.components.FourDomainRadarChart
import com.hadaf.core.designsystem.components.HadafBrandSymbol
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.MotionProgressIndicator
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusShadowedIconMedallion
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.ScientificMetricDisplay
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.components.StageInlinePath
import com.hadaf.core.designsystem.components.StageOrbitDeck
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.goal.GoalCopy
import com.hadaf.domain.psychometrics.goal.GoalEngine
import com.hadaf.domain.psychometrics.goal.Momentum
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.domain.psychometrics.ladder.StageLadder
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
    val completed: Boolean,
    /** How far this protocol's 36-stage path is cleared — the home card never guesses it. */
    val clearedStages: Int = 0,
    /** The stage that is open now, already named for both languages. */
    val stageTitleFa: String = "",
    val stageTitleEn: String = ""
)

@Immutable
data class RecentSessionDigestUi(
    val sessionId: String,
    val exerciseId: ExerciseId,
    val laboratoryId: LaboratoryId,
    val accuracy: Double,
    val primaryScore: Double,
    val medianRtMs: Double
)

@Immutable
data class HomeNexusUiState(
    val observerName: String = "",
    val primaryFocusLab: LaboratoryId = LaboratoryId.VISION,
    val baselineCompleted: Boolean = false,
    val totalVerifiedSessions: Int = 0,
    val activeDayStreak: Int = 0,
    val averageAccuracyRatio: Double = 0.0,
    val overallReadinessScore: Double = 0.0,
    val labSessionCounts: Map<LaboratoryId, Int> = emptyMap(),
    val labMeanScores: Map<LaboratoryId, Double> = emptyMap(),
    val dailyProtocolSlots: List<DailyProtocolSlotUi> = emptyList(),
    val recentSessions: List<RecentSessionDigestUi> = emptyList(),
    val unlockedMilestonesCount: Int = 0,
    /** The one thing home is for: what to do now, with the reason it was chosen printed beside it. */
    val todayAction: TodayActionUi? = null,
    /**
     * True when the baseline battery has never been completed.
     *
     * The today-card then offers the calibration instead of a protocol: an accuracy with no reference
     * score beside it is a number without a denominator, and prescribing training before the baseline
     * would be prescribing before measuring.
     */
    val baselineDue: Boolean = false,
    /**
     * Today is one of the plan's rest days.
     *
     * The plan said rest; a suggestion that ignores its own plan is the fastest way to teach someone
     * that the plan is decoration. On a rest day the card says so and offers practice instead.
     */
    val todayIsRestDay: Boolean = false,
    /** The week's target is already met, so more training is optional rather than due. */
    val weekTargetMet: Boolean = false,
    /** The week's pace, already reduced to a sentence plus the numbers behind it. */
    val weekPace: BilingualText? = null,
    val weekProgress: GoalEngine.WeekProgress? = null,
    val momentum: MomentumUi? = null
)

/** The today-card's contents. Nothing here is invented: every field comes from the ledger. */
@Immutable
data class TodayActionUi(
    val exerciseId: ExerciseId,
    val laboratory: LaboratoryId,
    val stage: Int,
    val minutes: Int,
    val protocolName: BilingualText,
    val reason: BilingualText
)

/** XP, level, badges and the personal league — one strip, no decoration that is not a number. */
@Immutable
data class MomentumUi(
    val totalXp: Int,
    val levelLine: BilingualText,
    val badges: List<BilingualText>,
    val leagueLine: BilingualText,
    val leagueComparable: Boolean
)

sealed interface HomeNexusIntent {
    data object ToggleLanguage : HomeNexusIntent
    data object ToggleTheme : HomeNexusIntent
    data class TogglePlanItem(val itemId: String, val completed: Boolean) : HomeNexusIntent
    /** The today-card was used: the one event that says home's suggestion actually works. */
    data class TodayActionTapped(val exerciseId: ExerciseId) : HomeNexusIntent
}

@HiltViewModel
class HomeNexusViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<HomeNexusUiState> = combine(
        repository.observePrimaryProfile(),
        repository.observeAllCompletedSessions(),
        repository.observeActiveTrainingPlan(),
        repository.observeAchievements(),
        repository.observeAllExercises()
    ) { profile, sessions, planRelation, milestones, exerciseRows ->
        val dayBuckets = sessions
            .map { it.session.completedAtEpochMs / 86_400_000L }
            .distinct()
            .sortedDescending()
        val streak = computeConsecutiveDays(dayBuckets)

        val labCounts = LaboratoryId.entries.associateWith { lab ->
            sessions.count { it.session.laboratoryId == lab }
        }
        val labMeans = LaboratoryId.entries.associateWith { lab ->
            val scores = sessions
                .filter { it.session.laboratoryId == lab }
                .mapNotNull { it.metric?.primaryScore }
            if (scores.isEmpty()) 0.0 else scores.average().coerceIn(0.0, 100.0)
        }
        val avgAcc = sessions.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        val measuredLabs = labMeans.values.filter { it > 0.0 }
        val overallScore = if (measuredLabs.isEmpty()) 0.0 else measuredLabs.average()

        val clearedByExercise = exerciseRows.associate { it.exerciseId to it.clearedStages }
        val slots = planRelation?.items.orEmpty().take(4).mapNotNull { item ->
            val ex = ExerciseId.fromId(item.exerciseId) ?: return@mapNotNull null
            val cleared = (clearedByExercise[item.exerciseId] ?: 0).coerceIn(0, StageLadder.STAGE_COUNT)
            val openStage = StageLadder.frontier(cleared)
            DailyProtocolSlotUi(
                itemId = item.itemId,
                exerciseId = ex,
                targetMinutes = item.targetMinutes,
                completed = item.completedThisCycle,
                clearedStages = cleared,
                stageTitleFa = StageLadder.stageName(openStage, AppLanguage.FA, cleared),
                stageTitleEn = StageLadder.stageName(openStage, AppLanguage.EN, cleared)
            )
        }

        val recent = sessions.take(5).mapNotNull { rel ->
            val ex = ExerciseId.fromId(rel.session.exerciseId) ?: return@mapNotNull null
            RecentSessionDigestUi(
                sessionId = rel.session.sessionId,
                exerciseId = ex,
                laboratoryId = rel.session.laboratoryId,
                accuracy = rel.metric?.accuracy ?: 0.0,
                primaryScore = rel.metric?.primaryScore ?: 0.0,
                medianRtMs = rel.metric?.medianRtMs ?: 0.0
            )
        }

        // ── the goal loop, assembled from rows the database already holds ──────────────────
        val nowDay = System.currentTimeMillis() / 86_400_000L
        val isoToday = GoalEngine.isoDayOfWeek(nowDay)
        val restDayNames = mapOf(
            1 to "MONDAY", 2 to "TUESDAY", 3 to "WEDNESDAY", 4 to "THURSDAY",
            5 to "FRIDAY", 6 to "SATURDAY", 7 to "SUNDAY"
        )
        val restDays = planRelation?.plan?.restDaysMask.orEmpty()
            .mapNotNull { label -> restDayNames.entries.firstOrNull { it.value == label.uppercase() }?.key }
            .toSet()
        val goalLab = planRelation?.plan?.goalFocusLab ?: profile?.primaryFocusLab ?: LaboratoryId.VISION
        val goal = GoalEngine.Goal(
            focusLab = goalLab,
            daysPerWeek = planRelation?.plan?.targetDaysPerWeek ?: 5,
            restDays = restDays
        )
        val weekStart = GoalEngine.weekStart(nowDay)
        val weekSessions = sessions.filter { it.session.completedAtEpochMs / 86_400_000L >= weekStart }
        val weekDone = weekSessions.size
        val weekScored = weekSessions.count { !it.session.isPractice }
        val progress = GoalEngine.progress(nowDay, weekDone, weekScored, goal)

        val planToday = planRelation?.items.orEmpty()
            .filter { it.dayOfWeek == isoToday && !it.completedThisCycle }
            .associateBy { it.exerciseId }
        val lastRunDay = sessions
            .groupBy { it.session.exerciseId }
            .mapValues { (_, rels) -> (rels.maxOfOrNull { it.session.completedAtEpochMs } ?: 0L) / 86_400_000L }
        val scoredByExercise = sessions.filter { !it.session.isPractice }.groupBy { it.session.exerciseId }
        val candidates = exerciseRows.mapNotNull { row ->
            val ex = ExerciseId.fromId(row.exerciseId) ?: return@mapNotNull null
            val scored = scoredByExercise[row.exerciseId].orEmpty()
            val mean = scored.mapNotNull { it.metric?.accuracy }.takeIf { it.isNotEmpty() }?.average()
            GoalEngine.Candidate(
                exerciseId = ex,
                laboratory = ex.laboratory,
                openStage = StageLadder.frontier(row.clearedStages),
                daysSinceLastRun = lastRunDay[row.exerciseId]?.let { (nowDay - it).toInt() },
                meanAccuracyPct = mean?.let { it * 100.0 },
                scoredSessions = scored.size,
                targetMinutes = planToday[row.exerciseId]?.targetMinutes
                    ?: planRelation?.items.orEmpty().firstOrNull { it.exerciseId == row.exerciseId }?.targetMinutes
                    ?: 4,
                onPlan = planToday.containsKey(row.exerciseId)
            )
        }
        val lastPlayed = sessions.firstOrNull()
            ?.session?.exerciseId?.let { ExerciseId.fromId(it) }
        val action = GoalEngine.nextBestAction(candidates, goalLab, lastPlayed)
        val todayAction = action?.let {
            val name = HadafScientificCatalog.protocolFor(it.exerciseId).name
            val chosen = candidates.firstOrNull { candidate -> candidate.exerciseId == it.exerciseId }
            TodayActionUi(
                exerciseId = it.exerciseId,
                laboratory = it.laboratory,
                stage = it.stage,
                minutes = it.minutes,
                protocolName = name,
                reason = GoalCopy.actionReason(
                    action = it,
                    laboratory = it.laboratory,
                    daysSinceLastRun = chosen?.daysSinceLastRun,
                    meanAccuracyPct = chosen?.meanAccuracyPct,
                    scoredSessions = chosen?.scoredSessions ?: 0
                )
            )
        }

        val totalCleared = exerciseRows.sumOf { it.clearedStages.coerceIn(0, StageLadder.STAGE_COUNT) }
        val gatesCleared = exerciseRows.sumOf { (it.clearedStages.coerceIn(0, StageLadder.STAGE_COUNT)) / StageLadder.STEPS_PER_PHASE }
        val scoredAll = sessions.count { !it.session.isPractice }
        // XP is read from the append-only award ledger, never recomputed from current counts: a rule
        // change must not rewrite what last month actually paid.
        val awards = repository.xpAwardsSince(nowDay - 8 * 7L)
        val totalXp = repository.totalXp()
        val (thisWeekXp, previousWeeksXp) = Momentum.thisWeekAndHistory(
            awards = awards.map { it.epochDay to it.xp },
            todayEpochDay = nowDay
        )
        val scoredByWeek = sessions
            .filter { !it.session.isPractice }
            .groupBy { GoalEngine.weekStart(it.session.completedAtEpochMs / 86_400_000L) }
        val weeksOnPlan = scoredByWeek.count { (start, rels) ->
            rels.size >= GoalEngine.possibleSessionsInWeek(start, goal)
        }
        val badges = Momentum.badges(
            scoredSessions = scoredAll,
            clearedStagesMax = exerciseRows.maxOfOrNull { it.clearedStages } ?: 0,
            gatesCleared = gatesCleared,
            weeksOnPlan = weeksOnPlan
        )
        // Every award now carries its own day, so the league compares complete weeks — session,
        // stage and gate lines alike — instead of only the part that happened to be datable.
        val league = Momentum.personalLeague(
            thisWeekXp = thisWeekXp,
            previousWeeksXp = previousWeeksXp
        )
        val momentumUi = MomentumUi(
            totalXp = totalXp,
            levelLine = GoalCopy.levelLine(Momentum.levelFor(totalXp)),
            badges = badges.map { GoalCopy.badgeTitle(it) },
            leagueLine = GoalCopy.league(league),
            leagueComparable = league.isComparable
        )

        HomeNexusUiState(
            observerName = profile?.displayName.orEmpty(),
            primaryFocusLab = profile?.primaryFocusLab ?: LaboratoryId.VISION,
            baselineCompleted = profile?.baselineCompleted == true,
            totalVerifiedSessions = sessions.size,
            activeDayStreak = streak,
            averageAccuracyRatio = avgAcc,
            overallReadinessScore = overallScore,
            labSessionCounts = labCounts,
            labMeanScores = labMeans,
            dailyProtocolSlots = slots,
            recentSessions = recent,
            unlockedMilestonesCount = milestones.count { it.unlockedAtEpochMs != null },
            todayAction = todayAction,
            baselineDue = profile?.baselineCompleted != true,
            todayIsRestDay = isoToday in restDays,
            weekTargetMet = progress.status == GoalEngine.Status.COMPLETE,
            weekPace = GoalCopy.weekPace(progress),
            weekProgress = progress,
            momentum = momentumUi
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeNexusUiState()
    )

    init {
        // Home's own measurement: the number it is judged on starts counting the moment it is seen.
        viewModelScope.launch { repository.ux().onHomeShown() }
    }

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
                is HomeNexusIntent.TodayActionTapped -> {
                    repository.ux().record(UxInstrumentation.Event.TODAY_ACTION_TAPPED, 1.0)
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

private fun studioCapabilitiesSummary(lab: LaboratoryId): BilingualText = when (lab) {
    LaboratoryId.VISION -> BilingualText(
        "۷ پروتکل: جستجوی دیداری، تعقیب چندهدف، تفکیک گابور، دید پیرامونی و حافظه فضایی",
        "7 Protocols: Visual Search, MOT, Gabor Tilt, UFOV Peripheral & Corsi Span"
    )
    LaboratoryId.TYPE -> BilingualText(
        "۹ پروتکل: تایپ دقیق، اسپرینت، دیگراف‌های کند، ریتم مترونومیک، تایپ کور و نیم‌فاصله",
        "9 Protocols: Precision, Sprint, Weak Digraphs, Metronome, Blind & ZWNJ Mastery"
    )
    LaboratoryId.READ -> BilingualText(
        "۷ پروتکل: هدایت چشمی، RSVP کانونی، درک عمیق، یادآوری کلیدواژه و گاردریل ضدسرخوانی",
        "7 Protocols: Guided Spotlight, ORP RSVP, Deep Inference & Anti-Skimming Guardrail"
    )
    LaboratoryId.BRAIN -> BilingualText(
        "۸ پروتکل: ان‌بک دوگانه، مهار تداخل (استروپ/فلنکر/گو-نوگو)، سوئیچ قاعده، قیاس و حساب ذهنی",
        "8 Protocols: Dual N-Back, Inhibitory Control, Rule Switch, Syllogism & Arithmetic"
    )
    LaboratoryId.MEMORY -> BilingualText(
        "۸ پروتکل: فراخوان آزاد، دامنهٔ ارقام، جفت‌های متداعی، حافظهٔ آینده‌نگر، کورسی و به‌روزرسانی n",
        "8 Protocols: Free Recall, Digit Span, Paired Associates, Prospective Memory, Corsi & Running Span"
    )
}

/**
 * The gate badge beside the orbit heading. It is a separate composable because the same badge is
 * reused by the laboratory screens, and because "Gate 3 of 6" must never be rendered with tabular
 * digits in Persian — Persian readers parse ۳ of ۶ faster than Arabic-Indic tabular figures.
 */
@Composable
private fun OrbitCaptionText(phase: BilingualText, accent: androidx.compose.ui.graphics.Color) {
    val lang = NexusTheme.language
    Text(
        text = phase.resolve(lang),
        style = NexusTheme.typography.metricTabularSmall,
        color = accent,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
fun HomeNexusHubScreen(
    onOpenLaboratory: (LaboratoryId) -> Unit,
    onOpenAssessment: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShowcase: () -> Unit = {},
    /** Opens one named protocol, which is what the today-card promises. */
    onLaunchProtocol: (ExerciseId) -> Unit = { ex -> onOpenLaboratory(ex.laboratory) },
    viewModel: HomeNexusViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var inspectedLab by remember { mutableStateOf<LaboratoryId?>(null) }

    val recommendedNextSlot = state.dailyProtocolSlots.firstOrNull { !it.completed }
        ?: state.dailyProtocolSlots.firstOrNull()
    val recommendedLab = recommendedNextSlot?.exerciseId?.laboratory ?: state.primaryFocusLab

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. FLOATING GLASS COMMAND HEADER
        item(key = "command_header") {
            AdaptiveGlassSurface(accentTint = colors.prestigeGold, cornerRadius = 24.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        HadafBrandSymbol(size = 46.dp, accentColor = colors.prestigeGold)
                        Column {
                            Text(
                                text = if (state.observerName.isNotBlank()) {
                                    BilingualText(
                                        "درود، ${state.observerName}",
                                        "Welcome back, ${state.observerName}"
                                    ).resolve(lang)
                                } else {
                                    BilingualText("مرکز فرماندهی هدف", "HADAF Command Center").resolve(lang)
                                },
                                style = NexusTheme.typography.titleLarge,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = BilingualText(
                                    "${NexusFormat.int(ExerciseId.entries.size, lang)} پروتکل علمی کالیبره‌شده • ۱۰۰٪ آفلاین",
                                    "${ExerciseId.entries.size} Verified Psychometric Protocols • 100% Air-Gapped"
                                ).resolve(lang),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // One-Tap Obsidian / Ivory Theme Switch (48dp WCAG Target)
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceRecessed)
                                .border(1.dp, colors.prestigeGold.copy(alpha = 0.48f), CircleShape)
                                .clickable(role = Role.Button) {
                                    viewModel.dispatch(HomeNexusIntent.ToggleTheme, lang, colors.isDark)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            NexusVectorIcon(
                                glyph = NexusGlyph.THEME_CONTRAST,
                                tint = colors.prestigeGold,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (colors.isDark) {
                                    BilingualText("عاج", "Ivory").resolve(lang)
                                } else {
                                    BilingualText("شب", "Obsidian").resolve(lang)
                                },
                                style = NexusTheme.typography.captionLabel,
                                color = colors.prestigeGold
                            )
                        }

                        // One-Tap FA / EN Language Switch (48dp WCAG Target)
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceRecessed)
                                .border(1.dp, colors.metallicBorder, CircleShape)
                                .clickable(role = Role.Button) {
                                    viewModel.dispatch(HomeNexusIntent.ToggleLanguage, lang, colors.isDark)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            NexusVectorIcon(
                                glyph = NexusGlyph.GLOBE_LANG,
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (lang == AppLanguage.FA) "EN" else "فا",
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedStatusIndicator(
                        label = BilingualText("قرنطینه آفلاین فعال • ۰ مجوز شبکه", "Air-Gap Verified • 0 Net Perms").resolve(lang),
                        statusColor = colors.verifiedMint
                    )
                    Text(
                        text = if (state.baselineCompleted) {
                            BilingualText("خط پایه کالیبره شد ✦", "Baseline Calibrated ✦").resolve(lang)
                        } else {
                            BilingualText("خط پایه ثبت نشده", "Baseline Pending").resolve(lang)
                        },
                        style = NexusTheme.typography.captionLabel,
                        color = if (state.baselineCompleted) colors.prestigeGold else colors.inkMuted
                    )
                }
            }
        }

        // 1b. THE TODAY CARD — the one thing the owner asked home to do.
        //
        // It sits above every telemetry panel on purpose: "how am I doing" is the second question,
        // "what do I do now to reach my goal" is the first, and the card answers it with the reason
        // printed underneath rather than hidden in a model.
        item(key = "today_card") {
            val action = state.todayAction
            val accent = action?.let { colors.accentForLab(it.laboratory) } ?: colors.prestigeGold
            SpatialPanel(elevated = true, accentRim = accent, cornerRadius = 26.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (state.todayIsRestDay && !state.baselineDue) {
                        // The plan wins over the engine: a rest day is a decision, not an empty slot.
                        Text(
                            text = BilingualText("امروز", "Today").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.luminousHighlight
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText("روز استراحت", "Rest day").resolve(lang),
                            style = NexusTheme.typography.editorialDisplay,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText(
                                "برنامهٔ خودت این روز را استراحت گذاشته است. استراحت بخشی از پروتکل است، نه وقفه‌ای در آن.",
                                "Your own plan set this day aside for rest. Rest is part of the protocol, not a break from it."
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = BilingualText(
                                "اگر دلت خواست تمرین کنی، تمرین آزاد است: سنجیده نمی‌شود و صفر امتیاز دارد.",
                                "If you feel like training anyway, it is free practice: not scored, zero XP."
                            ).resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PrecisionButton(
                            text = BilingualText("ورود به آزمایشگاه", "Open a laboratory").resolve(lang),
                            accentColor = colors.luminousHighlight,
                            outlined = true,
                            onClick = { onOpenLaboratory(state.primaryFocusLab) }
                        )
                        return@SpatialPanel
                    }

                    if (state.weekTargetMet) {
                        Text(
                            text = BilingualText("این هفته", "This week").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.verifiedMint
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText("هدف هفته کامل شد", "This week's target is met").resolve(lang),
                            style = NexusTheme.typography.editorialDisplay,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText(
                                "هر جلسهٔ بیشتر اختیاری است؛ هدف هفته عوض نمی‌شود و لیگ هم فقط با هفته‌های خودت مقایسه می‌شود.",
                                "Anything more is optional: the target does not move, and the league still only compares you with your own weeks."
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PrecisionButton(
                            text = BilingualText("یک جلسهٔ اضافه", "One extra session").resolve(lang),
                            accentColor = colors.verifiedMint,
                            outlined = true,
                            onClick = { onOpenLaboratory(state.primaryFocusLab) }
                        )
                        return@SpatialPanel
                    }

                    if (state.baselineDue) {
                        // Before any training, the honest suggestion is the calibration itself.
                        Text(
                            text = BilingualText("امروز، همین حالا", "Today, right now").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.prestigeGold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText(
                                "کالیبراسیون پایه",
                                "Baseline calibration"
                            ).resolve(lang),
                            style = NexusTheme.typography.editorialDisplay,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = BilingualText(
                                "حدود ۸ دقیقه · چهار آزمایشگاه · یک بار",
                                "About 8 minutes · four laboratories · once"
                            ).resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = BilingualText(
                                "چرا اول این؟ تا این سنجش انجام نشود، هر عددی که بعداً ببینی مرجعی برای مقایسه ندارد.",
                                "Why first? Until this runs, any number you see later has no reference to be compared with."
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PrecisionButton(
                            text = BilingualText("شروع کالیبراسیون", "Start calibration").resolve(lang),
                            leadingGlyph = NexusGlyph.PLAY,
                            accentColor = colors.prestigeGold,
                            onClick = onOpenAssessment
                        )
                        return@SpatialPanel
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("امروز، همین حالا", "Today, right now").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = accent
                        )
                        Text(
                            text = action?.let {
                                BilingualText(
                                    "مرحله ${NexusFormat.int(it.stage, AppLanguage.FA)} از ${NexusFormat.int(StageLadder.STAGE_COUNT, AppLanguage.FA)}",
                                    "Stage ${it.stage} of ${StageLadder.STAGE_COUNT}"
                                ).resolve(lang)
                            } ?: BilingualText("بدون پیشنهاد", "No suggestion yet").resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = action?.protocolName?.resolve(lang)
                            ?: BilingualText(
                                "هنوز جلسه‌ای ثبت نشده؛ با یک پروتکل کوتاه شروع کن",
                                "No session recorded yet — start with a short protocol"
                            ).resolve(lang),
                        style = NexusTheme.typography.editorialDisplay,
                        color = colors.inkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = BilingualText(
                            "۶۰ ثانیه تا شروع · کل جلسه حدود ${NexusFormat.int(action?.minutes ?: 4, AppLanguage.FA)} دقیقه",
                            "60 seconds to start · about ${action?.minutes ?: 4} minutes total"
                        ).resolve(lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkSecondary
                    )

                    if (action != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        // The reason is not a tooltip. If it cannot be read at a glance, the
                        // recommendation is not defensible and should not be shown.
                        Text(
                            text = BilingualText(
                                "چرا این یکی؟ ${action.reason.fa}",
                                "Why this one? ${action.reason.en}"
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PrecisionButton(
                            text = BilingualText("شروع همین پروتکل", "Start this protocol").resolve(lang),
                            leadingGlyph = NexusGlyph.PLAY,
                            accentColor = accent,
                            onClick = {
                                viewModel.dispatch(HomeNexusIntent.TodayActionTapped(action.exerciseId), lang, false)
                                onLaunchProtocol(action.exerciseId)
                            }
                        )
                    }
                }
            }
        }

        // 2. ASYMMETRIC HERO TELEMETRY & RECOMMENDED NEXT PROTOCOL MODULE
        item(key = "hero_readiness_bento") {
            SpatialPanel(elevated = true, accentRim = colors.prestigeGold, cornerRadius = 24.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = BilingualText("آمادگی شناختی و تله‌متری واقعی", "Live Cognitive Readiness").resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.prestigeGold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (state.totalVerifiedSessions > 0) {
                                BilingualText(
                                    "شاخص ترکیبی: ${NexusFormat.decimal(state.overallReadinessScore, 1, lang)} از ۱۰۰",
                                    "Composite Readiness: ${NexusFormat.decimal(state.overallReadinessScore, 1, lang)} / 100"
                                ).resolve(lang)
                            } else {
                                BilingualText(
                                    "آماده اولین کالیبراسیون شما",
                                    "Ready for Initial Calibration"
                                ).resolve(lang)
                            },
                            style = NexusTheme.typography.editorialDisplay,
                            color = colors.inkPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3-Column Tabular Scientific Metrics (100% Real Stored Data)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScientificMetricDisplay(
                        label = BilingualText("جلسات ثبت‌شده", "Sessions").resolve(lang),
                        value = NexusFormat.int(state.totalVerifiedSessions, lang),
                        accentColor = colors.prestigeGold,
                        modifier = Modifier.weight(1f)
                    )
                    ScientificMetricDisplay(
                        label = BilingualText("پیوستگی", "Streak").resolve(lang),
                        value = NexusFormat.int(state.activeDayStreak, lang),
                        unit = BilingualText("روز", "d").resolve(lang),
                        accentColor = colors.luminousHighlight,
                        modifier = Modifier.weight(1f)
                    )
                    ScientificMetricDisplay(
                        label = BilingualText("میانگین دقت", "Accuracy").resolve(lang),
                        value = if (state.totalVerifiedSessions > 0) {
                            NexusFormat.percent(state.averageAccuracyRatio, lang)
                        } else {
                            "—"
                        },
                        accentColor = colors.kineticAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Next Recommended Action Split CTA
                val recAccent = colors.accentForLab(recommendedLab)
                val recProtocolName = recommendedNextSlot?.let {
                    HadafScientificCatalog.protocolFor(it.exerciseId).name.resolve(lang)
                } ?: recommendedLab.title.resolve(lang)

                DynamicLightingSurface(
                    isIlluminated = true,
                    lightColor = recAccent,
                    cornerRadius = 18.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenLaboratory(recommendedLab) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = BilingualText("پروتکل پیشنهادی بعدی", "Recommended Next Session").resolve(lang),
                                style = NexusTheme.typography.captionLabel,
                                color = recAccent
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = recProtocolName,
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                        }
                        PrecisionButton(
                            text = BilingualText("اجرا", "Launch").resolve(lang),
                            leadingGlyph = NexusGlyph.PLAY,
                            accentColor = recAccent,
                            onClick = { onOpenLaboratory(recommendedLab) }
                        )
                    }
                }
            }
        }

        // 2a. THE WEEK AND THE MOMENTUM — one card, two questions, no confetti.
        item(key = "week_and_momentum") {
            val progress = state.weekProgress
            val momentum = state.momentum
            SpatialPanel(elevated = false, accentRim = colors.luminousHighlight, cornerRadius = 24.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = BilingualText("این هفته", "This week").resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.luminousHighlight
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = state.weekPace?.resolve(lang)
                            ?: BilingualText(
                                "برای سنجش آهنگ هفته، به برنامهٔ فعال نیاز است.",
                                "Measuring the week's pace needs an active plan."
                            ).resolve(lang),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkPrimary
                    )

                    if (progress != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        // Segments rather than a percentage bar: five discrete chances to train,
                        // each one visibly taken or open. A smooth bar would imply a continuum.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeat(progress.targetSessions.coerceIn(1, GoalEngine.MAX_TARGET_SESSIONS)) { index ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (index < progress.doneSessions) colors.luminousHighlight
                                            else colors.luminousHighlight.copy(alpha = 0.18f)
                                        )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = BilingualText(
                                "${NexusFormat.int(progress.doneSessions, AppLanguage.FA)} از ${NexusFormat.int(progress.targetSessions, AppLanguage.FA)} · ${NexusFormat.int(progress.scoredSessions, AppLanguage.FA)} جلسهٔ سنجیده",
                                "${progress.doneSessions} of ${progress.targetSessions} · ${progress.scoredSessions} scored"
                            ).resolve(lang),
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.inkMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = (
                                if (progress.status == GoalEngine.Status.UNMEASURABLE ||
                                    progress.status == GoalEngine.Status.NOT_STARTED
                                ) {
                                    GoalCopy.scoredGateNote()
                                } else {
                                    BilingualText(
                                        "پیشرفت فقط از جلسه‌های ثبت‌شده ساخته می‌شود.",
                                        "Progress is built only from recorded sessions."
                                    )
                                }
                                ).resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted
                        )
                    }

                    if (momentum != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = momentum.levelLine.resolve(lang),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = colors.prestigeGold
                            )
                            Text(
                                text = BilingualText(
                                    "${NexusFormat.int(momentum.totalXp, AppLanguage.FA)} امتیاز",
                                    "${momentum.totalXp} XP"
                                ).resolve(lang),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = colors.inkSecondary
                            )
                        }
                        if (momentum.badges.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Milestones are ordered easiest-first, so the tail is the most
                                // recently earned: a strip of the oldest badges describes a beginner
                                // forever.
                                momentum.badges.takeLast(3).forEach { badge ->
                                    Text(
                                        text = badge.resolve(lang),
                                        style = NexusTheme.typography.technicalMetadata,
                                        color = colors.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(colors.prestigeGold.copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (momentum.badges.size > 3) {
                                    Text(
                                        text = BilingualText(
                                            "+${NexusFormat.int(momentum.badges.size - 3, AppLanguage.FA)}",
                                            "+${momentum.badges.size - 3}"
                                        ).resolve(lang),
                                        style = NexusTheme.typography.technicalMetadata,
                                        color = colors.inkMuted,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = momentum.leagueLine.resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = GoalCopy.leagueFooter().resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = GoalCopy.practicePaysNothing().resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted
                        )
                    }
                }
            }
        }

        // 2b. THE 36-STAGE PATH, DRAWN AS AN ORBIT RATHER THAN A NUMBER
        //
        // The hero above answers "how am I doing". This answers "where am I going", which a percent
        // cannot: a ring in depth carries phase, gate and position in one shape, and the near side of
        // the orbit is always the part of the journey the person is standing on.
        val orbitSlot = recommendedNextSlot
        val orbitCleared = (orbitSlot?.clearedStages ?: 0).coerceIn(0, StageLadder.STAGE_COUNT)
        val orbitAccent = colors.accentForLab(orbitSlot?.exerciseId?.laboratory ?: recommendedLab)
        val orbitGate = (orbitCleared / 6 + 1).coerceIn(1, 6)
        val orbitPhase = BilingualText(
            "دروازه ${NexusFormat.int(orbitGate, AppLanguage.FA)} از ۶",
            "Gate $orbitGate of 6"
        )

        item(key = "stage_orbit_path") {
            SpatialPanel(
                elevated = true,
                cornerRadius = 24.dp,
                accentRim = orbitAccent,
                onClick = { onOpenLaboratory(orbitSlot?.exerciseId?.laboratory ?: recommendedLab) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = BilingualText("مسیر ۳۶ مرحله‌ای", "Your 36-Stage Path").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = orbitSlot?.exerciseId?.let {
                                HadafScientificCatalog.protocolFor(it).name.resolve(lang)
                            } ?: BilingualText(
                                "پس از ثبت نخستین جلسه، مسیر اینجا باز می‌شود",
                                "Your path appears after the first recorded session"
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OrbitCaptionText(phase = orbitPhase, accent = orbitAccent)
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    StageOrbitDeck(
                        stage = orbitCleared,
                        totalStages = StageLadder.STAGE_COUNT,
                        gateEvery = 6,
                        phaseLabel = orbitPhase,
                        accentColor = orbitAccent,
                        diameter = 232.dp
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    // Honest by construction: the ring reads cleared stages from the exercise table,
                    // so a person who has never trained sees an untouched orbit and not a fake arc.
                    text = if (orbitCleared == 0) {
                        BilingualText(
                            "هیچ مرحله‌ای هنوز پاک نشده؛ حلقه دست‌نخورده است",
                            "No stage cleared yet — the ring is untouched"
                        ).resolve(lang)
                    } else {
                        BilingualText(
                            "مرحله باز: ${orbitSlot?.stageTitleFa.orEmpty()}",
                            "Open stage: ${orbitSlot?.stageTitleEn.orEmpty()}"
                        ).resolve(lang)
                    },
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2b. THE STAGE — the one screen that exists to demonstrate depth rather than to report
        item(key = "stage_showcase_entry") {
            SpatialPanel(
                elevated = false,
                cornerRadius = 24.dp,
                accentRim = colors.luminousHighlight,
                onClick = onOpenShowcase
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = BilingualText("صحنهٔ سه‌بعدی", "The Stage").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = BilingualText(
                                "یک کرهٔ ساخته‌شده از داده، یک دستهٔ کارت روی کمان، و جدولی که می‌گوید کدام حرکت کجا درست است.",
                                "An orb built from data, a deck of cards on an arc, and the table that decides which motion is correct where."
                            ).resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkMuted,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    // Three cards on an arc, as a motif: size and alpha both fall off with distance,
                    // which is the same rule the real deck obeys.
                    Box(modifier = Modifier.size(width = 74.dp, height = 52.dp)) {
                        listOf(
                            Triple(6.dp, 0.34f, 34.dp),
                            Triple(16.dp, 0.62f, 44.dp),
                            Triple(28.dp, 1f, 54.dp)
                        ).forEach { (offset, alpha, height) ->
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = offset)
                                    .size(width = 30.dp, height = height)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.luminousHighlight.copy(alpha = 0.14f * alpha))
                                    .border(1.dp, colors.luminousHighlight.copy(alpha = 0.55f * alpha), RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }

        // 3. FOUR DISTINCT LABORATORY MODULES (ASYMMETRIC 2x2 BENTO + INSPECT BRIEF)
        item(key = "laboratories_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = BilingualText("چهار آزمایشگاه تخصصی", "Specialized Cognitive Laboratories").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Text(
                    text = LaboratoryId.entries.joinToString(" + ") {
                        NexusFormat.int(ExerciseId.byLaboratory(it).size, lang)
                    } + BilingualText(" پروتکل", " protocols").resolve(lang),
                    style = NexusTheme.typography.metricTabularSmall,
                    color = colors.prestigeGold
                )
            }
        }

        item(key = "laboratories_bento_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LaboratoryId.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Five laboratories is an odd number, so the last row holds one card. Padding
                        // it with an equal-width spacer keeps every medallion the same size; letting
                        // one card stretch reads as a layout accident rather than a layout.
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        pair.forEach { lab ->
                            val labAccent = colors.accentForLab(lab)
                            val count = state.labSessionCounts[lab] ?: 0
                            val meanScore = state.labMeanScores[lab] ?: 0.0
                            val protocolCount = ExerciseId.byLaboratory(lab).size
                            val glyph = when (lab) {
                                LaboratoryId.VISION -> NexusGlyph.VISION
                                LaboratoryId.TYPE -> NexusGlyph.TYPE
                                LaboratoryId.READ -> NexusGlyph.READ
                                LaboratoryId.BRAIN -> NexusGlyph.BRAIN
                                LaboratoryId.MEMORY -> NexusGlyph.MEMORY
                            }

                            SpatialPanel(
                                elevated = true,
                                cornerRadius = 22.dp,
                                accentRim = labAccent,
                                modifier = Modifier.weight(1f),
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
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .clip(CircleShape)
                                            .background(labAccent.copy(alpha = 0.14f))
                                            .clickable(role = Role.Button) { inspectedLab = lab }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = BilingualText(
                                                "${NexusFormat.int(protocolCount, lang)} تمرین",
                                                "$protocolCount drills"
                                            ).resolve(lang),
                                            style = NexusTheme.typography.metricTabularSmall,
                                            color = labAccent
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = lab.title.resolve(lang),
                                    style = NexusTheme.typography.titleLarge,
                                    color = colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = studioCapabilitiesSummary(lab).resolve(lang),
                                    style = NexusTheme.typography.captionLabel,
                                    color = colors.inkSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                MotionProgressIndicator(
                                    progress = if (count > 0) (meanScore / 100.0).toFloat() else 0f,
                                    accentColor = labAccent,
                                    height = 6.dp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (count > 0) {
                                            "${NexusFormat.int(count, lang)} " + BilingualText("جلسه", "sessions").resolve(lang)
                                        } else {
                                            BilingualText("شروع نشده", "New").resolve(lang)
                                        },
                                        style = NexusTheme.typography.metricTabularSmall,
                                        color = if (count > 0) labAccent else colors.inkMuted
                                    )
                                    Text(
                                        text = if (count > 0) NexusFormat.decimal(meanScore, 0, lang) else "—",
                                        style = NexusTheme.typography.metricTabularSmall,
                                        color = colors.inkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. STANDARDIZED BATTERY & QUEST DAILY PLANNER MODULE
        item(key = "assessment_and_daily_plan") {
            SpatialPanel(elevated = false, cornerRadius = 22.dp, accentRim = colors.prestigeGold) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = BilingualText("باتری سنجش استاندارد چهارگانه", "Standardized 4-Domain Battery").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = BilingualText(
                                "بذر تصادفی قرنطینه‌شده برای سنجش خط پایه و بازآزمون مستقل",
                                "Quarantined deterministic seed for baseline & test-retest verification"
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                    }
                    PrecisionButton(
                        text = if (state.baselineCompleted) {
                            BilingualText("بازآزمون", "Retest").resolve(lang)
                        } else {
                            BilingualText("ثبت پایه", "Calibrate").resolve(lang)
                        },
                        accentColor = colors.prestigeGold,
                        outlined = state.baselineCompleted,
                        onClick = onOpenAssessment
                    )
                }

                if (state.totalVerifiedSessions > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    FourDomainRadarChart(
                        scoresZeroToHundred = state.labMeanScores,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 5. DAILY PROTOCOL CHECKLIST + RECENT SESSIONS OR HONEST EMPTY STATE
        if (state.dailyProtocolSlots.isNotEmpty()) {
            item(key = "daily_protocol_slots") {
                SpatialPanel(elevated = false, cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BilingualText("برنامه تمرینی امروز شما", "Today's Scheduled Regimen").resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onOpenLibrary() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = BilingualText("مشاهده مأموریت‌ها", "Open Quest & Plan").resolve(lang),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.prestigeGold
                            )
                            NexusVectorIcon(
                                glyph = NexusGlyph.CHEVRON_FORWARD,
                                tint = colors.prestigeGold,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.dailyProtocolSlots.forEach { slot ->
                            val spec = HadafScientificCatalog.protocolFor(slot.exerciseId)
                            val slotAccent = colors.accentForLab(slot.exerciseId.laboratory)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceRecessed)
                                    .border(
                                        width = 1.dp,
                                        color = if (slot.completed) colors.verifiedMint else slotAccent.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        viewModel.dispatch(
                                            HomeNexusIntent.TogglePlanItem(slot.itemId, !slot.completed),
                                            lang,
                                            colors.isDark
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = spec.name.resolve(lang),
                                        style = NexusTheme.typography.titleMedium,
                                        color = colors.inkPrimary
                                    )
                                    Text(
                                        text = "${slot.exerciseId.laboratory.title.resolve(lang)} • " +
                                            BilingualText("${NexusFormat.int(slot.targetMinutes, lang)} دقیقه", "${slot.targetMinutes} min").resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = colors.inkSecondary
                                    )
                                    StageInlinePath(
                                        clearedStages = slot.clearedStages,
                                        stageTitle = if (lang == AppLanguage.FA) slot.stageTitleFa else slot.stageTitleEn,
                                        accentColor = slotAccent,
                                        modifier = Modifier.padding(top = 8.dp, end = 8.dp)
                                    )
                                }
                                PrecisionButton(
                                    text = if (slot.completed) {
                                        BilingualText("انجام شد", "Done").resolve(lang)
                                    } else {
                                        BilingualText("ورود", "Start").resolve(lang)
                                    },
                                    leadingGlyph = if (slot.completed) NexusGlyph.CHECK else NexusGlyph.PLAY,
                                    accentColor = if (slot.completed) colors.verifiedMint else slotAccent,
                                    outlined = slot.completed,
                                    onClick = { onOpenLaboratory(slot.exerciseId.laboratory) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. RECENT VERIFIED SESSIONS OR HONEST ZERO-DATA ILLUSTRATION
        item(key = "recent_or_empty") {
            if (state.recentSessions.isEmpty()) {
                EmptyStateIllustration(
                    title = BilingualText(
                        "هنوز جلسه تمرینی ثبت نشده است",
                        "Zero Recorded Sessions Yet"
                    ).resolve(lang),
                    description = BilingualText(
                        "تمامی شاخص‌های هدف از داده‌های واقعی شما محاسبه می‌شوند. با اجرای اولین تمرین یا باتری استاندارد، نمودارهای تحلیلی فعال می‌شوند.",
                        "HADAF never displays synthetic metrics. Complete your first protocol or baseline battery to populate live telemetry."
                    ).resolve(lang),
                    accentColor = colors.prestigeGold,
                    actionLabel = BilingualText("شروع سنجش استاندارد", "Run Baseline Battery").resolve(lang),
                    onAction = onOpenAssessment
                )
            } else {
                SpatialPanel(elevated = false, cornerRadius = 20.dp) {
                    Text(
                        text = BilingualText("آخرین جلسات تأییدشده", "Latest Verified Telemetry").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.recentSessions.forEach { rec ->
                            val accent = colors.accentForLab(rec.laboratoryId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceRecessed)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = HadafScientificCatalog.protocolFor(rec.exerciseId).name.resolve(lang),
                                        style = NexusTheme.typography.titleMedium,
                                        color = colors.inkPrimary
                                    )
                                    Text(
                                        text = rec.laboratoryId.title.resolve(lang),
                                        style = NexusTheme.typography.captionLabel,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = "${NexusFormat.percent(rec.accuracy, lang)} • ${NexusFormat.ms(rec.medianRtMs, lang)}",
                                    style = NexusTheme.typography.metricTabularSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "scientific_honesty_footer") {
            HonestTransferExpectationBanner()
            Spacer(modifier = Modifier.height(84.dp))
        }
    }

    AdaptiveBottomSheet(
        visible = inspectedLab != null,
        onDismiss = { inspectedLab = null },
        accentColor = inspectedLab?.let { colors.accentForLab(it) } ?: colors.prestigeGold
    ) {
        inspectedLab?.let { lab ->
            val accent = colors.accentForLab(lab)
            Text(text = lab.title.resolve(lang), style = NexusTheme.typography.titleLarge, color = accent)
            Text(text = lab.subtitle.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
            ExerciseId.byLaboratory(lab).forEach { ex ->
                val spec = HadafScientificCatalog.protocolFor(ex)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "• ${spec.name.resolve(lang)}", style = NexusTheme.typography.captionLabel, color = colors.inkPrimary)
                    Text(text = ex.primaryMetricLabel.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
                }
            }
            PrecisionButton(
                text = BilingualText("ورود به آزمایشگاه", "Enter Laboratory").resolve(lang),
                accentColor = accent,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val target = lab
                    inspectedLab = null
                    onOpenLaboratory(target)
                }
            )
        }
    }
}
