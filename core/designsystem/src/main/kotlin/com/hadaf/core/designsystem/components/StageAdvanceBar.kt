package com.hadaf.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.goal.GoalCopy
import com.hadaf.domain.psychometrics.goal.Momentum
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * What comes after a session — the one control a person looks for the instant a trial ends.
 *
 * Five screens (vision, type, read, brain, memory) each used to end with «تکرار» and «پایان», which
 * silently answered *what now?* with "the same thing, or nothing". The stage they had just opened was
 * named in the card above and then made unreachable without a trip back to the path.
 *
 * This bar answers the question in the same order a person asks it:
 *
 * 1. **What did I unlock?** The next stage by name, its pass bar, and the one sentence from
 *    [StageLadder.delta] that says why it is harder. The name is read from the ladder, so the button
 *    and the path can never disagree.
 * 2. **Can I take it?** One primary button. If the bar was missed, that button is the same stage
 *    again — the next stage is shown, but shown *locked*, with the number of accuracy points that
 *    stand in the way. A finish screen that hides the locked stage teaches nothing; one that offers it
 *    anyway lies about the ladder.
 * 3. **How do I leave?** A quiet «پایان».
 *
 * Colour never carries the verdict on its own: the locked state is stated in words, and the primary
 * button is disabled rather than merely dimmed.
 */
@Composable
fun StageAdvanceBar(
    stage: Int,
    passed: Boolean?,
    clearedStages: Int,
    accuracyPct: Int,
    barPct: Int,
    accentColor: Color,
    onStartStage: (Int) -> Unit,
    onRepeat: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    /** Extra route out (memory's stage sheet, for instance) — drawn under the done link. */
    footer: (@Composable () -> Unit)? = null
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val offer = StageLadder.advanceOffer(stage = stage, passed = passed, cleared = clearedStages)
    // A practice run reports passed = null by contract (it can never clear a stage), which is exactly
    // the signal the receipt needs: nothing scored, nothing paid.
    val receipt = Momentum.receiptFor(
        scored = passed != null,
        atFrontier = true,
        clearedStage = passed == true,
        clearedStageNumber = if (passed == true) stage else null
    )
    val targetName = StageLadder.stageName(offer.nextStage, language, clearedStages)
    val targetBar = StageLadder.passBar(offer.nextStage)
    val deficit = (barPct - accuracyPct).coerceAtLeast(1)

    val primaryLabel = when (offer.action) {
        StageLadder.AdvanceAction.ADVANCE ->
            if (isFa) "مرحلهٔ بعد · $targetName" else "Next stage · $targetName"
        StageLadder.AdvanceAction.START_OPEN ->
            if (isFa) "شروع $targetName" else "Start $targetName"
        StageLadder.AdvanceAction.MAINTENANCE ->
            // The target name *is* «نگهداشت» here, so the button must not say it twice.
            if (isFa) "اجرای نگهداشت" else "Run maintenance"
        StageLadder.AdvanceAction.REPEAT ->
            if (isFa) "همان مرحله دوباره" else "Retry this stage"
    }
    val canAdvance = !offer.isLocked

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ── the stage ahead, named and priced ────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (offer.action) {
                            StageLadder.AdvanceAction.REPEAT ->
                                if (isFa) "مرحلهٔ بعد باز نشد" else "The next stage stays closed"
                            StageLadder.AdvanceAction.MAINTENANCE ->
                                if (isFa) "مسیر کامل است" else "Path complete"
                            else -> if (isFa) "مرحلهٔ باز" else "Open stage"
                        },
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = StageLadder.stageFraction(offer.nextStage, language),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted
                    )
                }
                Text(
                    text = targetName,
                    style = NexusTheme.typography.titleMedium,
                    color = if (canAdvance) colors.inkPrimary else colors.inkSecondary
                )
                // v16.1: the XP receipt. Every number the app pays is printed with the event that
                // paid it, so the only explanation available to the reader is the true one.
                Text(
                    text = GoalCopy.receipt(receipt).resolve(language),
                    style = NexusTheme.typography.technicalMetadata,
                    color = if (receipt.scored) accentColor else colors.inkMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background((if (receipt.scored) accentColor else colors.inkMuted).copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
                // Progress along the path: cleared stages out of 36, as a bar and as a fraction.
                StagePathBar(
                    stage = offer.nextStage,
                    clearedStages = clearedStages,
                    accentColor = accentColor,
                    locked = !canAdvance
                )
                Text(
                    text = StageLadder.delta(offer.nextStage, language),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
                Text(
                    text = if (isFa) {
                        "آستانهٔ این مرحله ${NexusFormat.percentInt(targetBar, language)} دقت است."
                    } else {
                        "This stage asks for ${NexusFormat.percentInt(targetBar, language)} accuracy."
                    },
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkSecondary
                )
                if (offer.isLocked) {
                    // The lock is explained, not implied. «${deficit} points short» is the whole
                    // reason the next stage cannot be started, and it is the same arithmetic the
                    // outcome card above already printed.
                    Text(
                        text = if (isFa) {
                            "${NexusFormat.percentInt(deficit, language)} دقت کم بود؛ همان مرحله دوباره باز می‌شود."
                        } else {
                            "${NexusFormat.percentInt(deficit, language)} short — the same stage opens again."
                        },
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.errorCrimson
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = primaryLabel,
                leadingGlyph = if (canAdvance) NexusGlyph.CHEVRON_FORWARD else NexusGlyph.UNDO,
                accentColor = accentColor,
                enabled = canAdvance,
                modifier = Modifier.weight(1f),
                onClick = { if (canAdvance) onStartStage(offer.runnableStage) }
            )
            if (offer.action != StageLadder.AdvanceAction.REPEAT) {
                NexusActionButton(
                    text = if (isFa) "تکرار همین مرحله" else "Repeat",
                    outlined = true,
                    accentColor = accentColor,
                    modifier = Modifier.weight(0.62f),
                    onClick = onRepeat
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFa) "پایان" else "Done",
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDone)
                    .padding(vertical = 8.dp)
            )
            footer?.invoke()
        }
    }
}

/**
 * The 36-stage path as a single bar, with the open stage marked.
 *
 * Ticks every six stages mark a gate. The marks are positional, not decorative: a person who can see
 * where the gates sit stops being surprised by one.
 */
@Composable
private fun StagePathBar(
    stage: Int,
    clearedStages: Int,
    accentColor: Color,
    locked: Boolean
) {
    val colors = NexusTheme.colors
    val total = StageLadder.STAGE_COUNT
    val clearedFraction = clearedStages.coerceIn(0, total).toFloat() / total
    val openFraction = stage.coerceIn(1, total).toFloat() / total
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.surfaceMatte)
        ) {
            // Cleared: the path already walked.
            Box(
                modifier = Modifier
                    .fillMaxWidth(clearedFraction)
                    .height(6.dp)
                    .background(accentColor.copy(alpha = 0.85f))
            )
            // The open stage: where the frontier stands, a shade lighter than the walk behind it.
            Box(
                modifier = Modifier
                    .fillMaxWidth(openFraction)
                    .height(6.dp)
                    .background(if (locked) colors.inkMuted.copy(alpha = 0.22f) else accentColor.copy(alpha = 0.22f))
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(StageLadder.PHASE_COUNT) { index ->
                Text(
                    text = if (index == 0) "‹" else if (index == StageLadder.PHASE_COUNT - 1) "›" else "·",
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
            }
        }
    }
}
