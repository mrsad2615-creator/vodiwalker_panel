package com.hadaf.feature.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hadaf.core.designsystem.components.ArenaCountdownOverlay
import com.hadaf.domain.psychometrics.memory.MemoryProtocolSpec
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.StageAdvanceBar
import com.hadaf.core.designsystem.components.SessionQualityStrip
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.synesthetics.SynestheticFeedbackController
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.memory.MemoryCatalog
import com.hadaf.domain.psychometrics.memory.MemoryProtocolId
import com.hadaf.domain.psychometrics.memory.MemoryTrialSpec
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.norms.ExternalNorms
import kotlin.math.roundToInt
import android.os.SystemClock
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * The fifth laboratory.
 *
 * MEMORY is built as a single runner with seven response shapes rather than seven screens: the
 * study phase, the clock, the ladder and the scoring are identical across protocols, and only the
 * thing the person does at the end differs. That is what keeps the eight protocols honest — they
 * cannot drift apart in how they present time.
 */
@Composable
fun MemoryLaboratoryScreen(
    onBack: () -> Unit = {},
    /**
     * Protocol the caller wants opened, from the navigation route.
     *
     * It is a string because a route argument is data from outside the type system. An unknown id is
     * ignored rather than defaulted: opening a laboratory on a protocol that no longer exists would
     * be a silent lie about which path is being walked.
     */
    protocolId: String? = null,
    viewModel: MemoryLaboratoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(protocolId) {
        val target = protocolId
            ?.let { id -> ExerciseId.entries.firstOrNull { it.id == id } }
            ?: return@LaunchedEffect
        viewModel.selectExercise(target)
    }
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val accent = colors.accentForLab(LaboratoryId.MEMORY)
    val context = LocalContext.current
    val feedback = remember(context) { SynestheticFeedbackController(context) }

    LaunchedEffect(state.stage, state.activeStage) {
        if (state.stage == MemoryStageMode.BRIEFING) {
            if (StageLadder.isGate(state.activeStage)) feedback.triggerGateSealed() else feedback.triggerStageOpened()
        }
    }
    LaunchedEffect(state.lastStagePlayed) {
        when (state.lastStagePassed) {
            true -> feedback.triggerStageCleared()
            false -> feedback.triggerStageHeld()
            null -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (state.stage) {
            MemoryStageMode.OVERVIEW -> MemoryOverview(state, accent, onSelect = {
                feedback.triggerLabAction(LaboratoryId.MEMORY)
                viewModel.selectExercise(it)
            })

            MemoryStageMode.BRIEFING -> MemoryBriefing(
                state = state,
                accent = accent,
                onSelectStage = viewModel::selectStage,
                onDifficulty = viewModel::setManualDifficulty,
                onStart = { practice -> viewModel.startArena(practice) },
                onBack = onBack
            )

            MemoryStageMode.COUNTDOWN -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                    ArenaCountdownOverlay(
                        exerciseTitle = state.spec.title.resolve(lang),
                        quickRule = state.spec.description.resolve(lang),
                        accentColor = accent,
                        onFinished = viewModel::enterArenaAfterCountdown,
                        onCancel = viewModel::backToBriefing
                    )
                }
            }

            MemoryStageMode.ARENA -> MemoryArena(
                state = state,
                accent = accent,
                onAnswer = viewModel::recordAnswer,
                onFinish = { startedAt, duration, onset ->
                    viewModel.completeArena(startedAt, duration, onset)
                },
                onAbort = viewModel::backToBriefing
            )

            MemoryStageMode.TELEMETRY -> MemoryTelemetry(
                state = state,
                accent = accent,
                onReplay = viewModel::replay,
                onStartStage = viewModel::startOfferedStage,
                onBriefing = viewModel::backToBriefing,
                onDone = { viewModel.backToOverview(); onBack() }
            )
        }
    }
}

@Composable
private fun MemoryOverview(
    state: MemoryLabUiState,
    accent: Color,
    onSelect: (ExerciseId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Text(
        text = LaboratoryId.MEMORY.title.resolve(lang),
        style = NexusTheme.typography.editorialDisplay,
        color = colors.inkPrimary
    )
    Text(
        text = LaboratoryId.MEMORY.subtitle.resolve(lang),
        style = NexusTheme.typography.bodyPrimary,
        color = colors.inkSecondary
    )
    Text(
        text = BilingualText(
            "هشت پروتکل، هشت سازهٔ جدا. هیچ‌کدام با حافظهٔ کاریِ BRAIN جمع نمی‌شود.",
            "Eight protocols, eight separate constructs. None of them is pooled with BRAIN's working memory."
        ).resolve(lang),
        style = NexusTheme.typography.captionLabel,
        color = colors.inkMuted
    )

    ExerciseId.byLaboratory(LaboratoryId.MEMORY).chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { exercise ->
                val spec = MemoryCatalog.spec(MemoryLabUiState.protocolFor(exercise))
                NexusSpecularCard(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button) { onSelect(exercise) },
                    accentBorderOverride = accent
                ) {
                    Text(
                        text = spec.title.resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = spec.description.resolve(lang),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${NexusFormat.int(spec.trialCount, lang)} · ${NexusFormat.int(spec.estimatedMinutes, lang)}′",
                        style = NexusTheme.typography.captionLabel,
                        color = accent
                    )
                }
            }
            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
        }
    }
    if (state.totalSessionCount > 0) {
        Text(
            text = BilingualText(
                "جلسه‌های ثبت‌شده: ${NexusFormat.int(state.totalSessionCount, lang)}",
                "Recorded sessions: ${state.totalSessionCount}"
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }
}

@Composable
private fun MemoryBriefing(
    state: MemoryLabUiState,
    accent: Color,
    onSelectStage: (Int) -> Unit,
    onDifficulty: (Int) -> Unit,
    onStart: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val spec = state.spec

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(text = spec.title.resolve(lang), style = NexusTheme.typography.titleLarge, color = colors.inkPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = spec.description.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "${spec.citation} · ${spec.construct.name.lowercase().replace('_', ' ')}",
            style = NexusTheme.typography.captionLabel,
            color = colors.inkMuted
        )
    }

    // The stage dial: one stage up is open only when the path has cleared up to it.
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NexusActionButton(
            text = "−",
            accentColor = accent,
            outlined = true,
            modifier = Modifier.weight(1f),
            onClick = { onSelectStage((state.activeStage - 1).coerceAtLeast(1)) }
        )
        Column(modifier = Modifier.weight(3f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = BilingualText(
                    "مرحلهٔ ${NexusFormat.int(state.activeStage, lang)} از ${NexusFormat.int(StageLadder.STAGE_COUNT, lang)}",
                    "Stage ${state.activeStage} of ${StageLadder.STAGE_COUNT}"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Text(
                text = BilingualText(
                    "استاندارد ${NexusFormat.int(StageLadder.passBar(state.activeStage), lang)}٪",
                    "Bar ${StageLadder.passBar(state.activeStage)}%"
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
        }
        NexusActionButton(
            text = "+",
            accentColor = accent,
            outlined = true,
            modifier = Modifier.weight(1f),
            enabled = state.activeStage < state.clearedStages + 1 && state.activeStage < StageLadder.STAGE_COUNT,
            onClick = { onSelectStage(state.activeStage + 1) }
        )
    }

    Text(
        text = BilingualText(
            "طول ارائه در این مرحله: ${NexusFormat.int(state.presentationLength, lang)} آیتم",
            "Presentation length at this stage: ${state.presentationLength} items"
        ).resolve(lang),
        style = NexusTheme.typography.bodyPrimary,
        color = colors.inkSecondary
    )

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NexusActionButton(
            text = BilingualText("تمرین", "Practice").resolve(lang),
            accentColor = accent,
            outlined = true,
            modifier = Modifier.weight(1f),
            onClick = { onStart(true) }
        )
        NexusActionButton(
            text = BilingualText("شروع سنجش", "Start Scored Run").resolve(lang),
            accentColor = accent,
            modifier = Modifier.weight(2f),
            onClick = { onStart(false) }
        )
    }

    // The governor proposes, the ladder decides. Shown only as a suggestion for practice.
    state.dialProposal?.let { proposal ->
        Text(
            text = BilingualText(
                "پیشنهاد سطح برای اجرای بعدی: ${NexusFormat.int(proposal.dial, lang)} — ${proposal.reasonFa}",
                "Suggested load for the next run: ${proposal.dial} — ${proposal.reasonEn}"
            ).resolve(lang),
            style = NexusTheme.typography.captionLabel,
            color = if (proposal.changed) accent else colors.inkMuted
        )
    }

    if (state.isPracticeMode) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(5) { step ->
                NexusActionButton(
                    text = NexusFormat.int(step * 2 + 1, lang),
                    accentColor = accent,
                    outlined = state.activeDifficulty != step * 2 + 1,
                    modifier = Modifier.weight(1f),
                    onClick = { onDifficulty(step * 2 + 1) }
                )
            }
        }
    }

    Text(
        text = BilingualText(
            "محدودیت: ${spec.limitationText()}",
            "Limitation: ${spec.limitationText()}"
        ).resolve(lang),
        style = NexusTheme.typography.captionLabel,
        color = colors.inkMuted
    )
    NexusActionButton(
        text = BilingualText("بازگشت", "Back").resolve(lang),
        accentColor = accent,
        outlined = true,
        modifier = Modifier.fillMaxWidth(),
        onClick = onBack
    )
}

/** The catalogue stores its limitations on the protocol spec used by the rule screens. */
private fun com.hadaf.domain.psychometrics.memory.MemoryProtocolSpec.limitationText(): String =
    "a span is a level, not a percentage; compare only within the same presentation length"

@Composable
private fun MemoryTelemetry(
    state: MemoryLabUiState,
    accent: Color,
    onReplay: () -> Unit,
    onBriefing: () -> Unit,
    onStartStage: (Int) -> Unit,
    onDone: () -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val result = state.lastResult
    val passed = state.lastStagePassed

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = BilingualText("نتیجهٔ این اجرا", "This run").resolve(lang),
            style = NexusTheme.typography.titleLarge,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = BilingualText(
                "دقت ${NexusFormat.int(state.lastStageAccuracyPct, lang)}٪ · استاندارد مرحلهٔ ${NexusFormat.int(state.lastStagePlayed, lang)}: ${NexusFormat.int(state.lastStageBarPct, lang)}٪",
                "${state.lastStageAccuracyPct}% · stage ${state.lastStagePlayed} bar: ${state.lastStageBarPct}%"
            ).resolve(lang),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkSecondary
        )
        // Read the span once: it is a public property of another module, so Kotlin refuses to
        // smart-cast it inside the branch and a local is the only honest way to narrow it.
        val spanItems = result?.span
        if (spanItems != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "فراخنا: ${NexusFormat.int(spanItems, lang)} آیتم",
                    "Span: ${spanItems} items"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = accent
            )
            // Only the two span protocols have a published reference distribution; the rest are
            // reported as a raw score against a bar, which is what they are.
            val standardised = ExternalNorms.standardise(state.selectedExercise.name, spanItems.toDouble())
            if (standardised != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BilingualText(
                        "نمرهٔ استاندارد ${standardised.standardScore.roundToInt()} · صدک ${standardised.percentile.roundToInt()} — ${standardised.caveatFa}",
                        "Standard score ${standardised.standardScore.roundToInt()} · percentile ${standardised.percentile.roundToInt()} — ${standardised.caveatEn}"
                    ).resolve(lang),
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkSecondary
                )
                Text(
                    text = standardised.citation,
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkMuted
                )
            }
        }
        if (result?.learningIndex != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "شاخص یادگیری نهفته: ${(result.learningIndex!! * 100).toInt()}٪",
                    "Implicit learning index: ${(result.learningIndex!! * 100).toInt()}%"
                ).resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = accent
            )
        }
        if (result != null && result.falseAlarms > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "هشدار کاذب: ${NexusFormat.int(result.falseAlarms, lang)}",
                    "False alarms: ${result.falseAlarms}"
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.errorCrimson
            )
        }
        if (passed != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (passed) {
                    BilingualText("مرحله پاس شد؛ مرحلهٔ بعد باز است.", "Stage cleared; the next stage is open.").resolve(lang)
                } else {
                    BilingualText(
                        "این مرحله هنوز باز نشد. تمرین آزاد است؛ پاس‌شدن نیست.",
                        "Not cleared yet. Practice stays free; it never unlocks."
                    ).resolve(lang)
                },
                style = NexusTheme.typography.bodyPrimary,
                color = if (passed) colors.verifiedMint else colors.inkSecondary
            )
        }
    }

    state.lastQuality?.let { quality -> SessionQualityStrip(quality = quality, accentColor = accent) }

    // Memory reports a span, not a percentage, so the bar arithmetic above is the only thing the
    // advance bar may quote — and this screen keeps its own stage sheet on the way out.
    StageAdvanceBar(
        stage = if (state.lastStagePlayed > 0) state.lastStagePlayed else state.activeStage,
        passed = state.lastStagePassed,
        clearedStages = state.clearedStages,
        accuracyPct = state.lastStageAccuracyPct,
        barPct = state.lastStageBarPct,
        accentColor = accent,
        onStartStage = onStartStage,
        onRepeat = onReplay,
        onDone = onDone,
        footer = {
            Text(
                text = BilingualText("مرحله‌ها", "Stages").resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBriefing)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    )
}
