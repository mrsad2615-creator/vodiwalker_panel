package com.hadaf.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.roundToInt

@Composable
fun FourDomainRadarChart(
    scoresZeroToHundred: Map<LaboratoryId, Double>,
    modifier: Modifier = Modifier
) {
    // A domain with no sessions is passed through as *absent*, not as a small number: the old
    // `?: 0.0` plus a 0.12 floor painted a 12% polygon for every laboratory a new user had never
    // opened. Five axes, because there are five laboratories.
    val normalized = remember(scoresZeroToHundred) {
        LaboratoryId.entries.associateWith { lab ->
            scoresZeroToHundred[lab]?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
        }
    }
    NexusQuadDomainRadarChart(
        domainScoresNormalized = normalized,
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
    )
}

@Composable
fun ReactionTimeHistogram(
    reactionTimesMs: List<Double>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    NexusRtHistogramChart(
        reactionTimesMs = reactionTimesMs,
        accentColor = barColor,
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp)
    )
}

data class RecentLabRunUi(
    val sessionId: String,
    val protocolTitle: String,
    val trailingMetricSummary: String
)

@Composable
fun LaboratoryProtocolDeck(
    laboratoryId: LaboratoryId,
    difficultyByExerciseId: Map<String, Int>,
    totalLabSessions: Int,
    meanAccuracyRatio: Double,
    primaryAggregateValue: String,
    primaryAggregateLabel: String,
    quickRuleProvider: (ExerciseId) -> BilingualText,
    recentRuns: List<RecentLabRunUi>,
    onBack: () -> Unit,
    onSelectProtocol: (ExerciseId) -> Unit,
    onQuickStartProtocol: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(laboratoryId)
    val protocols = remember(laboratoryId) { ExerciseId.byLaboratory(laboratoryId) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "lab_header_${laboratoryId.name}") {
            LaboratoryHeader(
                laboratoryId = laboratoryId,
                title = laboratoryId.title.resolve(lang),
                subtitle = laboratoryId.subtitle.resolve(lang),
                accentColor = accent,
                protocolSummaryBadge = BilingualText(
                    "${NexusFormat.int(protocols.size, lang)} پروتکل",
                    "${protocols.size} protocols"
                ).resolve(lang),
                onBack = onBack
            )
        }

        // Studio Live Telemetry Summary Strip (100% Real Room Data)
        item(key = "lab_kpi_strip_${laboratoryId.name}") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScientificMetricDisplay(
                    label = BilingualText("جلسات ثبت‌شده", "Sessions").resolve(lang),
                    value = NexusFormat.int(totalLabSessions, lang),
                    accentColor = accent,
                    modifier = Modifier.weight(1f)
                )
                ScientificMetricDisplay(
                    label = BilingualText("میانگین دقت", "Mean Acc").resolve(lang),
                    value = if (totalLabSessions > 0) NexusFormat.percent(meanAccuracyRatio, lang) else "—",
                    accentColor = colors.verifiedMint,
                    modifier = Modifier.weight(1f)
                )
                ScientificMetricDisplay(
                    label = primaryAggregateLabel,
                    value = if (totalLabSessions > 0) primaryAggregateValue else "—",
                    accentColor = colors.prestigeGold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Protocol Modules
        itemsIndexed(protocols, key = { _, ex -> ex.id }) { idx, exId ->
            val spec = HadafScientificCatalog.protocolFor(exId)
            val lvl = difficultyByExerciseId[exId.id] ?: 2

            SpatialPanel(
                elevated = true,
                cornerRadius = 20.dp,
                accentRim = accent.copy(alpha = 0.55f),
                onClick = { onSelectProtocol(exId) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.14f))
                                .border(1.dp, accent.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = NexusFormat.int(idx + 1, lang),
                                style = NexusTheme.typography.metricTabularSmall,
                                color = accent
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spec.name.resolve(lang),
                                style = NexusTheme.typography.titleMedium,
                                color = colors.inkPrimary
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = quickRuleProvider(exId).resolve(lang),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    PrecisionButton(
                        text = BilingualText("شروع", "Run").resolve(lang),
                        leadingGlyph = NexusGlyph.PLAY,
                        accentColor = accent,
                        onClick = { onQuickStartProtocol(exId) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                MotionProgressIndicator(
                    progress = (lvl.coerceIn(1, 10) / 10f),
                    accentColor = accent,
                    height = 5.dp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = NexusFormat.levelBadge(lvl, lang),
                        style = NexusTheme.typography.metricTabularSmall,
                        color = accent
                    )
                    EvidenceBadgeChip(tier = exId.defaultEvidenceTier)
                }
            }
        }

        // Recent Studio Telemetry or Honest Empty State
        if (recentRuns.isEmpty()) {
            item(key = "lab_empty_runs_${laboratoryId.name}") {
                EmptyStateIllustration(
                    title = BilingualText(
                        "هنوز جلسه‌ای در این آزمایشگاه ثبت نشده است",
                        "No Sessions Recorded in This Laboratory Yet"
                    ).resolve(lang),
                    description = BilingualText(
                        "یکی از پروتکل‌های بالا را انتخاب کنید؛ دشواری تمرین پس از هر جلسه به‌صورت خودکار با موتور بیزی QUEST+ تنظیم می‌شود.",
                        "Launch any protocol above. Difficulty adapts automatically after each session via the Bayesian QUEST+ engine."
                    ).resolve(lang),
                    accentColor = accent
                )
            }
        } else {
            item(key = "lab_recent_header_${laboratoryId.name}") {
                Text(
                    text = BilingualText("آخرین نتایج ثبت‌شده در این آزمایشگاه", "Recent Laboratory Telemetry").resolve(lang),
                    style = NexusTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
            }
            itemsIndexed(recentRuns.take(5), key = { _, r -> r.sessionId }) { _, run ->
                SpatialPanel(elevated = false, cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = run.protocolTitle,
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = run.trailingMetricSummary,
                            style = NexusTheme.typography.metricTabularSmall,
                            color = accent
                        )
                    }
                }
            }
        }

        item(key = "lab_bottom_spacer_${laboratoryId.name}") {
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun LaboratoryBriefingDeck(
    exerciseId: ExerciseId,
    difficulty: Int,
    quickRule: BilingualText,
    onDifficultyChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onStartFullSession: () -> Unit,
    extraConfigurationContent: (@Composable ColumnScope.() -> Unit)? = null,
    /**
     * The stage of this protocol's 36-stage path that is open right now.
     *
     * `0` means the caller has not adopted the ladder yet and the deck keeps its legacy
     * free-sliding difficulty calibration. Any value in `1 … 36` switches the deck to the path:
     * the stage plate becomes the briefing and the free slider disappears, because a stage is
     * earned, not dialled.
     */
    ladderStage: Int = 0,
    ladderCleared: Int = 0,
    onSelectStage: (Int) -> Unit = {}
) {
    val spec = HadafScientificCatalog.protocolFor(exerciseId)
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(exerciseId.laboratory)
    var showScience by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LaboratoryHeader(
            laboratoryId = exerciseId.laboratory,
            title = spec.name.resolve(lang),
            subtitle = BilingualText(
                "کالیبراسیون دشواری و دستورالعمل اجرایی",
                "Protocol Briefing & QUEST+ Difficulty Calibration"
            ).resolve(lang),
            accentColor = accent,
            protocolSummaryBadge = if (ladderStage > 0) {
                StageLadder.stageFraction(ladderStage, lang)
            } else {
                NexusFormat.levelBadge(difficulty, lang)
            },
            onBack = onBack
        )

        SpatialPanel(elevated = true, accentRim = accent) {
            Text(
                text = BilingualText("دستورالعمل دقیق اجرا", "Execution Protocol").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = accent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = quickRule.resolve(lang),
                style = NexusTheme.typography.bodyReading,
                color = colors.inkPrimary
            )
        }

        if (ladderStage > 0) {
            // The stage the user has earned is the briefing. There is nothing to dial.
            StagePlate(
                stage = ladderStage,
                clearedStages = ladderCleared,
                accentColor = accent,
                exerciseTitle = spec.name.resolve(lang),
                onStart = onStartFullSession
            )
            SpatialPanel(elevated = false) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = BilingualText(
                                "مسیر ۳۶ مرحله‌ای پروتکل",
                                "The Protocol's 36-Stage Path"
                            ).resolve(lang),
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = BilingualText(
                                "مرحله‌ها یکی‌یکی باز می‌شوند؛ دروازه در پایان هر فاز.",
                                "Stages open one at a time; a gate seals each phase."
                            ).resolve(lang),
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkMuted
                        )
                    }
                    Text(
                        text = StageLadder.stageFraction(ladderStage, lang),
                        style = NexusTheme.typography.metricTabularSmall,
                        color = accent
                    )
                }
                StagePathRail(
                    clearedStages = ladderCleared,
                    accentColor = accent,
                    language = lang,
                    onStageSelected = onSelectStage,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp)
                )
            }
        } else {
            SpatialPanel(elevated = false) {
                CustomSlider(
                    label = BilingualText("سطح دشواری آغازین", "Target Difficulty Level").resolve(lang),
                    value = difficulty.toFloat(),
                    valueRange = 1f..10f,
                    steps = 8,
                    formattedValue = NexusFormat.levelBadge(difficulty, lang),
                    accentColor = accent,
                    onValueChange = { onDifficultyChange(it.roundToInt().coerceIn(1, 10)) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                QuickDifficultySelector(
                    level = difficulty,
                    accentColor = accent,
                    onLevelChange = onDifficultyChange
                )
            }
        }

        if (extraConfigurationContent != null) {
            extraConfigurationContent()
        }

        SpatialPanel(
            elevated = false,
            cornerRadius = 18.dp,
            onClick = { showScience = !showScience }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryRef = remember(spec.referenceIds) {
                    HadafScientificCatalog.scientificReferences.firstOrNull { it.refId in spec.referenceIds }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = BilingualText("مبنای علمی، مرجع پژوهشی و حدود انتقال", "Peer-Reviewed Construct & Transfer Boundaries").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    if (primaryRef != null) {
                        Text(
                            text = "${primaryRef.authors} (${primaryRef.year}) • DOI: ${primaryRef.doi}",
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.prestigeGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                NexusVectorIcon(
                    glyph = if (showScience) NexusGlyph.CLOSE else NexusGlyph.CHEVRON_FORWARD,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = showScience) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EvidenceBadgeChip(tier = exerciseId.defaultEvidenceTier)
                    Text(
                        text = spec.cognitiveMechanism.resolve(lang),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkSecondary
                    )
                    Text(
                        text = spec.limitationSummary.resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkMuted
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrecisionButton(
                text = BilingualText("دست‌گرمی کوتاه", "Warm-up").resolve(lang),
                outlined = true,
                accentColor = accent,
                modifier = Modifier.weight(1f),
                onClick = onStartPractice
            )
            if (ladderStage <= 0) {
                PrecisionButton(
                    text = BilingualText("شروع جلسه کالیبره", "Start Calibrated Run").resolve(lang),
                    leadingGlyph = NexusGlyph.PLAY,
                    accentColor = accent,
                    modifier = Modifier.weight(1.35f),
                    onClick = onStartFullSession
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}
