package com.hadaf.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * The 36-stage path, drawn as what it is: a road with six landmarks, not a settings slider.
 *
 * Three surfaces live here and every laboratory screen reuses all three, so the path can never
 * look like a different product in a different studio:
 *
 * * [StagePathRail] — the whole road: six phases, six nodes each, gates sealed, one node lit.
 * * [StagePlate]    — the sheet of the stage that is open: its three dials and its one sentence.
 * * [StageGateSeal] — the smaller badge a gate wears wherever a gate is mentioned.
 *
 * The rule of the deck is that exactly one node is *current* and no node beyond it is tappable.
 * Locking is not drawn as a disabled control; it is drawn as road that has not been reached yet.
 */
@Composable
fun StagePathRail(
    clearedStages: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    onStageSelected: (Int) -> Unit = {}
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val cleared = clearedStages.coerceIn(0, StageLadder.STAGE_COUNT)
    val current = StageLadder.frontier(cleared)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = if (isFa) {
                    "مسیر ${NexusFormat.int(StageLadder.STAGE_COUNT, language)} مرحله‌ای؛ " +
                        "${NexusFormat.int(cleared, language)} مرحله پاک شده"
                } else {
                    "${StageLadder.STAGE_COUNT}-stage path; $cleared cleared"
                }
            },
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        for (phase in StageLadder.Phase.entries) {
            val stages = StageLadder.stagesOfPhase(phase)
            val clearedInPhase = stages.count { it <= cleared }
            val isActivePhase = current in stages || (cleared >= StageLadder.STAGE_COUNT && phase == StageLadder.Phase.VERIFICATION)

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhaseSigil(
                        phase = phase,
                        active = isActivePhase,
                        complete = clearedInPhase == StageLadder.STEPS_PER_PHASE,
                        accentColor = accentColor,
                        language = language
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = phase.title.resolve(language),
                        style = NexusTheme.typography.titleMedium,
                        color = if (isActivePhase) colors.inkPrimary else colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (isFa) {
                            "${NexusFormat.int(clearedInPhase, language)} از ${NexusFormat.int(StageLadder.STEPS_PER_PHASE, language)}"
                        } else {
                            "$clearedInPhase / ${StageLadder.STEPS_PER_PHASE}"
                        },
                        style = NexusTheme.typography.technicalMetadata,
                        color = if (isActivePhase) accentColor else colors.inkMuted
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (stage in stages) {
                        StageNode(
                            stage = stage,
                            cleared = cleared,
                            current = current,
                            accentColor = accentColor,
                            language = language,
                            onStageSelected = onStageSelected,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (phase != StageLadder.Phase.VERIFICATION) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.metallicBorder.copy(alpha = 0.35f))
                    )
                }
            }
        }
    }
}

/** One node of the road: cleared, current, gate, or road not yet walked. */
@Composable
private fun StageNode(
    stage: Int,
    cleared: Int,
    current: Int,
    accentColor: Color,
    language: AppLanguage,
    onStageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val isCleared = StageLadder.isCleared(cleared, stage)
    val isCurrent = stage == current && !StageLadder.isMaintenance(cleared)
    val isUnlocked = StageLadder.isUnlocked(cleared, stage)
    val isGate = StageLadder.isGate(stage)

    val fill = when {
        isCurrent -> accentColor.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
        isCleared -> accentColor.copy(alpha = if (colors.isDark) 0.13f else 0.10f)
        else -> colors.surfaceRecessed.copy(alpha = if (colors.isDark) 0.85f else 0.55f)
    }
    val edge = when {
        isCurrent -> accentColor
        isCleared -> accentColor.copy(alpha = 0.55f)
        isGate -> colors.inkMuted.copy(alpha = 0.42f)
        else -> colors.metallicBorder.copy(alpha = 0.55f)
    }
    val ink = when {
        isCurrent -> colors.inkPrimary
        isCleared -> colors.inkSecondary
        isUnlocked -> colors.inkSecondary
        else -> colors.inkMuted.copy(alpha = 0.72f)
    }
    val shape = if (isGate) RoundedCornerShape(6.dp) else CircleShape
    val label = StageLadder.stageName(stage, language, cleared)
    val stateText = when {
        isCurrent -> if (isFa) "مرحلهٔ باز" else "Open stage"
        isCleared -> if (isFa) "پاک شده" else "Cleared"
        isUnlocked -> if (isFa) "باز" else "Available"
        else -> if (isFa) "قفل" else "Locked"
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(fill)
            .border(
                width = if (isCurrent) 1.6.dp else if (isGate) 1.2.dp else 0.8.dp,
                color = edge,
                shape = shape
            )
            .clickable(
                enabled = isUnlocked,
                role = Role.Button,
                onClick = { onStageSelected(stage) }
            )
            .semantics {
                contentDescription = "$label · ${StageLadder.stageFraction(stage, language)}"
                stateDescription = stateText
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (isGate) {
                Box(
                    modifier = Modifier
                        .size(if (isCurrent) 5.dp else 4.dp)
                        .clip(CircleShape)
                        .background(if (isCleared || isCurrent) accentColor else colors.inkMuted.copy(alpha = 0.5f))
                )
                Spacer(Modifier.height(3.dp))
            }
            Text(
                text = NexusFormat.int(stage, language),
                style = NexusTheme.typography.metricTabularSmall,
                color = ink,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/** The phase mark: a small square that fills as the phase is walked. */
@Composable
private fun PhaseSigil(
    phase: StageLadder.Phase,
    active: Boolean,
    complete: Boolean,
    accentColor: Color,
    language: AppLanguage
) {
    val colors = NexusTheme.colors
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(shape)
            .background(
                when {
                    complete -> accentColor
                    active -> accentColor.copy(alpha = 0.18f)
                    else -> colors.surfaceRecessed
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    active || complete -> accentColor
                    else -> colors.metallicBorder
                },
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = NexusFormat.int(phase.index, language),
            style = NexusTheme.typography.technicalMetadata,
            color = if (complete) colors.onAccent(accentColor) else if (active) accentColor else colors.inkMuted
        )
    }
}

/**
 * The sheet of the stage that is open.
 *
 * It shows the three dials and the one sentence that says what changed since the previous stage.
 * Nothing on this card is a setting: the user reads it, then starts the next run.
 */
@Composable
fun StagePlate(
    stage: Int,
    clearedStages: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    exerciseTitle: String? = null,
    onStart: () -> Unit = {}
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val cleared = clearedStages.coerceIn(0, StageLadder.STAGE_COUNT)
    val safeStage = StageLadder.clamp(stage)
    val dials = StageLadder.dials(safeStage)
    val phase = StageLadder.phaseOf(safeStage)
    val isMaintenance = StageLadder.isMaintenance(cleared)
    val title = if (isMaintenance) {
        if (isFa) "نگهداشت" else "Maintenance"
    } else {
        StageLadder.stageName(safeStage, language, cleared)
    }

    SpatialPanel(
        modifier = modifier.fillMaxWidth(),
        accentRim = accentColor
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PhaseSigil(
                    phase = phase,
                    active = true,
                    complete = isMaintenance,
                    accentColor = accentColor,
                    language = language
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = exerciseTitle ?: phase.title.resolve(language),
                        style = NexusTheme.typography.captionLabel,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = title,
                        style = NexusTheme.typography.titleLarge,
                        color = colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (dials.isGate && !isMaintenance) {
                    StageGateSeal(accentColor = accentColor, language = language)
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = if (isMaintenance) {
                    if (isFa) {
                        "مسیر کامل شد — این مرحله برای نگهداشت تکرار می‌شود."
                    } else {
                        "Path complete — this stage now runs as maintenance."
                    }
                } else {
                    StageLadder.delta(safeStage, language)
                },
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkSecondary
            )

            Spacer(Modifier.height(16.dp))
            StageDial(
                label = if (isFa) "بار موتور" else "Engine load",
                valueText = if (isFa) {
                    "${NexusFormat.int(dials.load, language)} از ${NexusFormat.int(10, language)}"
                } else {
                    "${dials.load} / 10"
                },
                progress = dials.load / 10f,
                accentColor = accentColor
            )
            Spacer(Modifier.height(10.dp))
            StageDial(
                label = if (isFa) "محور پروتکل" else "Protocol axis",
                valueText = NexusFormat.percentInt(dials.axisPercent, language),
                progress = dials.axisPercent / 100f,
                accentColor = accentColor
            )
            Spacer(Modifier.height(10.dp))
            StageDial(
                label = if (isFa) "آستانهٔ عبور" else "Pass bar",
                valueText = NexusFormat.percentInt(dials.passBar, language),
                progress = dials.passBar / 100f,
                accentColor = accentColor
            )

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = StageLadder.stageFraction(safeStage, language),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
                Spacer(Modifier.weight(1f))
                PrecisionButton(
                    text = when {
                        isMaintenance -> if (isFa) "تکرار نگهداشت" else "Replay maintenance"
                        dials.isGate -> if (isFa) "آزمون دروازه" else "Enter gate"
                        else -> if (isFa) "شروع مرحله" else "Start stage"
                    },
                    onClick = onStart,
                    accentColor = accentColor
                )
            }
        }
    }
}

/** One dial: a label, its reading, and the bar that carries both. */
@Composable
private fun StageDial(
    label: String,
    valueText: String,
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = valueText,
                style = NexusTheme.typography.metricTabularSmall,
                color = colors.inkSecondary,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        MotionProgressIndicator(
            progress = progress,
            accentColor = accentColor,
            height = 6.dp,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The seal a gate wears: a struck badge, not a button. */
@Composable
fun StageGateSeal(
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    compact: Boolean = false
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val shape = RoundedCornerShape(if (compact) 5.dp else 7.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(accentColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
            .border(1.dp, accentColor.copy(alpha = 0.65f), shape)
            .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = if (compact) 2.dp else 4.dp)
            .semantics { contentDescription = if (isFa) "دروازه" else "Gate" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 4.dp else 5.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
        Text(
            text = if (isFa) "دروازه" else "Gate",
            style = if (compact) NexusTheme.typography.technicalMetadata else NexusTheme.typography.captionLabel,
            color = if (colors.isDark) colors.inkPrimary else colors.inkPrimary,
            maxLines = 1
        )
    }
}

/**
 * The whole path as one thin line — used where a screen has to say *how far* without saying
 * *where*: the home card, the session header, the results footer.
 */
@Composable
fun StagePathBar(
    clearedStages: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    stageHeight: Dp = 10.dp
) {
    val colors = NexusTheme.colors
    val cleared = clearedStages.coerceIn(0, StageLadder.STAGE_COUNT)
    val shape = RoundedCornerShape(stageHeight / 2)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight)
            .clip(shape)
            .background(colors.surfaceRecessed)
            .semantics {
                contentDescription = if (language == AppLanguage.FA) {
                    "مسیر: ${NexusFormat.int(cleared, language)} از ${NexusFormat.int(StageLadder.STAGE_COUNT, language)}"
                } else {
                    "Path: $cleared of ${StageLadder.STAGE_COUNT}"
                }
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (phase in StageLadder.Phase.entries) {
            val stages = StageLadder.stagesOfPhase(phase)
            val clearedInPhase = stages.count { it <= cleared }.toFloat() / StageLadder.STEPS_PER_PHASE
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(stageHeight / 3))
                    .background(
                        if (clearedInPhase > 0f) {
                            accentColor.copy(alpha = 0.35f + 0.65f * clearedInPhase)
                        } else {
                            colors.metallicBorder.copy(alpha = 0.45f)
                        }
                    )
            )
        }
    }
}

/**
 * What the run did to the path — the only sentence a result screen must not bury.
 *
 * `passed == null` means the run was a warm-up: it is recorded, but it neither opened nor closed
 * a stage, and the card says so instead of showing a fake verdict.
 */
@Composable
fun StageOutcomeCard(
    stage: Int,
    passed: Boolean?,
    accuracyPct: Int,
    barPct: Int,
    advancedToStage: Int?,
    clearedStages: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language
) {
    val colors = NexusTheme.colors
    val isFa = language == AppLanguage.FA
    val safeStage = StageLadder.clamp(stage)
    val verdictColor = when (passed) {
        true -> colors.verifiedMint
        false -> accentColor
        null -> colors.inkMuted
    }
    val title = when (passed) {
        true -> if (isFa) "مرحله پاک شد" else "Stage cleared"
        false -> if (isFa) "آستانه رد نشد" else "Bar not reached"
        null -> if (isFa) "دست‌گرمی" else "Warm-up"
    }
    val margin = accuracyPct - barPct

    SpatialPanel(modifier = modifier.fillMaxWidth(), accentRim = verdictColor) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = NexusTheme.typography.titleMedium,
                    color = verdictColor
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = StageLadder.stageName(safeStage, language, clearedStages),
                    style = NexusTheme.typography.captionLabel,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            when (passed) {
                true -> Text(
                    text = if (isFa) {
                        "دقت ${NexusFormat.percentInt(accuracyPct, language)} در برابر آستانهٔ " +
                            "${NexusFormat.percentInt(barPct, language)} — " +
                            (advancedToStage?.let { "مرحلهٔ ${StageLadder.stageName(it, language, clearedStages)} باز شد." }
                                ?: "مسیر کامل شده؛ این مرحله در نگهداشت تکرار می‌شود.")
                    } else {
                        "Accuracy ${NexusFormat.percentInt(accuracyPct, language)} against a " +
                            "${NexusFormat.percentInt(barPct, language)} bar — " +
                            (advancedToStage?.let { "${StageLadder.stageName(it, language, clearedStages)} is open." }
                                ?: "the path is complete; this stage now runs as maintenance.")
                    },
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkPrimary
                )
                false -> Text(
                    text = if (isFa) {
                        "دقت ${NexusFormat.percentInt(accuracyPct, language)}، آستانهٔ این مرحله " +
                            "${NexusFormat.percentInt(barPct, language)} — ${NexusFormat.percentInt(-margin, language)} کم بود. " +
                            "همان مرحله دوباره باز می‌شود."
                    } else {
                        "Accuracy ${NexusFormat.percentInt(accuracyPct, language)} against a " +
                            "${NexusFormat.percentInt(barPct, language)} bar — ${NexusFormat.percentInt(-margin, language)} short. " +
                            "The same stage stays open."
                    },
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkPrimary
                )
                null -> Text(
                    text = if (isFa) {
                        "جلسهٔ دست‌گرمی ثبت شد، اما مرحله‌ای باز یا بسته نکرد."
                    } else {
                        "The warm-up is recorded, but it neither opened nor closed a stage."
                    },
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

/**
 * The one-line path a list row can afford: «تثبیت ۲ · ۸ از ۳۶» with the bar underneath.
 *
 * Lists must not repeat the full rail — a row says *how far*, the briefing says *what next*.
 */
@Composable
fun StageInlinePath(
    clearedStages: Int,
    stageTitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language
) {
    val colors = NexusTheme.colors
    val cleared = clearedStages.coerceIn(0, StageLadder.STAGE_COUNT)
    val openStage = StageLadder.frontier(cleared)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "${stageTitle} · ${StageLadder.stageFraction(openStage, language)}",
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        StagePathBar(
            clearedStages = cleared,
            accentColor = accentColor,
            language = language,
            stageHeight = 5.dp
        )
    }
}
