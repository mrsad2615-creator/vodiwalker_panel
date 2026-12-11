package com.hadaf.feature.memory

import android.os.SystemClock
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.core.designsystem.components.MemoryFieldDeck
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusVectorIcon
import com.hadaf.core.designsystem.components.MemoryNode
import com.hadaf.core.designsystem.components.MemoryNodeState
import com.hadaf.core.designsystem.components.SequenceRibbonDeck
import com.hadaf.core.designsystem.components.RecallRailDeck
import com.hadaf.core.designsystem.components.FieldCaption
import com.hadaf.core.designsystem.components.ArenaFeedbackBanner
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.memory.MemoryProtocolId
import com.hadaf.domain.psychometrics.memory.MemoryTrialGenerator
import com.hadaf.domain.psychometrics.memory.MemoryTrialSpec
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * The arena: one runner, seven response shapes.
 *
 * The clock, the progress line and the advance rule are shared; only the study phase and the thing
 * the hand does differ. A protocol that needed its own runner would also need its own idea of when
 * a trial starts, and the eight protocols would stop being comparable.
 */
@Composable
fun MemoryArena(
    state: MemoryLabUiState,
    accent: Color,
    onAnswer: (Int, Boolean, Long?, String) -> Unit,
    onFinish: (Long, Long, Long) -> Unit,
    /**
     * Leaving mid-trial has to be possible and visible.
     *
     * The other four laboratories put a 48 dp stop in their HUD; memory used to rely on the system
     * back gesture, which is not a stop control — it is an accident waiting to be discovered.
     */
    onAbort: () -> Unit = {}
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var index by remember(state.activeSeed) { mutableIntStateOf(0) }
    val startedAtEpochMs = remember(state.activeSeed) { System.currentTimeMillis() }
    val sessionOnsetNanos = remember(state.activeSeed) { SystemClock.elapsedRealtimeNanos() }
    var lastCorrect by remember(state.activeSeed) { mutableStateOf<Boolean?>(null) }
    var streak by remember(state.activeSeed) { mutableIntStateOf(0) }

    val trial = state.trials.getOrNull(index)
    if (trial == null) {
        LaunchedEffect(state.activeSeed) {
            val duration = (System.currentTimeMillis() - startedAtEpochMs) * 1_000_000L
            onFinish(startedAtEpochMs, duration, sessionOnsetNanos)
        }
        return
    }

    fun advance(correct: Boolean) {
        lastCorrect = correct
        streak = if (correct) streak + 1 else 0
        index += 1
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BilingualText(
                    "${NexusFormat.int(index + 1, lang)} / ${NexusFormat.int(state.trials.size, lang)}",
                    "${index + 1} / ${state.trials.size}"
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkMuted
            )
            Text(
                text = state.spec.title.resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = accent
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.errorCrimson.copy(alpha = 0.45f), CircleShape)
                    .clickable(role = Role.Button, onClick = onAbort)
                    .semantics {
                        contentDescription = BilingualText(
                            "توقف و خروج از تمرین",
                            "Stop and leave the exercise"
                        ).resolve(lang)
                    },
                contentAlignment = Alignment.Center
            ) {
                NexusVectorIcon(glyph = NexusGlyph.CLOSE, tint = colors.errorCrimson, modifier = Modifier.size(18.dp))
            }
        }

        // Whether this run is a measurement, printed where the run happens rather than afterwards.
        Text(
            text = if (state.isPracticeMode) {
                BilingualText(
                    "تمرین آزاد — سنجیده نمی‌شود و صفر امتیاز دارد",
                    "Practice — not scored, and pays zero XP"
                ).resolve(lang)
            } else {
                BilingualText(
                    "جلسهٔ سنجیده — در سوابق، آهنگ هفته و امتیاز شمرده می‌شود",
                    "Scored run — counts in your record, the week's pace and XP"
                ).resolve(lang)
            },
            style = NexusTheme.typography.technicalMetadata,
            color = if (state.isPracticeMode) colors.prestigeGold else colors.verifiedMint,
            maxLines = 2,
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(
                    (if (state.isPracticeMode) colors.prestigeGold else colors.verifiedMint).copy(alpha = 0.18f)
                )
                .padding(horizontal = 9.dp, vertical = 4.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(colors.surfaceRecessed)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((index + 1f) / state.trials.size.coerceAtLeast(1))
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }

        ArenaFeedbackBanner(lastWasCorrect = lastCorrect, streakCount = streak)

        when (trial) {
            is MemoryTrialSpec.Span -> SpanTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { correct -> onAnswer(index, correct, SystemClock.elapsedRealtimeNanos(), "SPAN"); advance(correct) }
            )

            is MemoryTrialSpec.Pair -> PairTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                seed = state.activeSeed + index,
                onDone = { correct -> onAnswer(index, correct, SystemClock.elapsedRealtimeNanos(), "PAIR"); advance(correct) }
            )

            is MemoryTrialSpec.FreeRecall -> FreeRecallTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { recalled ->
                    // One answer per studied word: the proportion is the measure, and emitting it
                    // word by word keeps the scorer's denominator honest.
                    val stamp = SystemClock.elapsedRealtimeNanos()
                    trial.words.forEach { word -> onAnswer(index, word in recalled, stamp, "RECALL") }
                    advance(recalled.isNotEmpty())
                }
            )

            is MemoryTrialSpec.Prospective -> ProspectiveTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { hit, falseAlarms ->
                    val stamp = SystemClock.elapsedRealtimeNanos()
                    onAnswer(index, hit, stamp, "TRIGGER")
                    repeat(falseAlarms) { onAnswer(index, false, stamp, "FALSE_ALARM") }
                    advance(hit)
                }
            )

            is MemoryTrialSpec.Sequence -> SequenceTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { reactionNanos ->
                    onAnswer(
                        index,
                        true,
                        reactionNanos,
                        if (trial.isStructured) "STRUCTURED" else "RANDOM"
                    )
                    advance(true)
                }
            )

            is MemoryTrialSpec.Pattern -> PatternTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { tapped ->
                    val stamp = SystemClock.elapsedRealtimeNanos()
                    val hits = trial.litCells.count { it in tapped }
                    val misses = trial.litCells.count { it !in tapped }
                    val intrusions = tapped.count { it !in trial.litCells }
                    repeat(hits) { onAnswer(index, true, stamp, "PATTERN_HIT") }
                    repeat(misses + intrusions) { onAnswer(index, false, stamp, "PATTERN_MISS") }
                    advance(hits >= trial.litCells.size / 2.0)
                }
            )

            is MemoryTrialSpec.Updating -> UpdatingTrial(
                trial = trial,
                accent = accent,
                lang = lang,
                onDone = { correct -> onAnswer(index, correct, SystemClock.elapsedRealtimeNanos(), "UPDATING"); advance(correct) }
            )
        }
    }
}

@Composable
private fun SpanTrial(
    trial: MemoryTrialSpec.Span,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    var shown by remember(trial) { mutableIntStateOf(-1) }
    var responding by remember(trial) { mutableStateOf(false) }
    val entered = remember(trial) { mutableStateListOf<String>() }

    LaunchedEffect(trial) {
        responding = false
        entered.clear()
        delay(220L)
        for (i in trial.tokens.indices) {
            shown = i
            delay(trial.presentationMsPerToken)
            shown = -1
            delay(140L)
        }
        responding = true
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = if (responding) {
                if (trial.backward) {
                    BilingualText("از آخر به اول بزن", "Tap it backwards").resolve(lang)
                } else {
                    BilingualText("همان ترتیب را بزن", "Tap it in the same order").resolve(lang)
                }
            } else {
                BilingualText("دقت کن…", "Watch…").resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(10.dp))
        // The span is ordered, so it is drawn as time: a ribbon of marks with one head. A row of dots
        // would say "how many"; a ribbon says "how many, and where you are in it".
        SequenceRibbonDeck(
            marks = List(trial.tokens.size) { index ->
                when {
                    responding -> MemoryNodeState.CORRECT
                    shown > index -> MemoryNodeState.PROBED
                    shown == index -> MemoryNodeState.CUED
                    else -> MemoryNodeState.IDLE
                }
            },
            headIndex = if (responding) trial.tokens.lastIndex else shown.coerceAtLeast(-1),
            accentColor = accent,
            height = 56.dp
        )
        FieldCaption(
            text = BilingualText(
                "ریبانس ترتیب • ${trial.tokens.size} نشانه",
                "Sequence ribbon • ${trial.tokens.size} tokens"
            ).resolve(lang)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .semantics { contentDescription = "span stage" },
            contentAlignment = Alignment.Center
        ) {
            val active = trial.tokens.getOrNull(shown)
            if (active != null) {
                Text(text = active, style = NexusTheme.typography.editorialDisplay, color = accent)
            } else if (responding) {
                Text(
                    text = entered.joinToString(" "),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
            }
        }

        if (responding) {
            val pad = remember(trial) {
                (trial.tokens + listOf("ن", "گ", "چ", "د")).distinct().shuffled(Random(trial.trialIndex.toLong()))
            }
            Spacer(modifier = Modifier.height(10.dp))
            pad.chunked(4).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { token ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceElevated)
                                .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    if (entered.size < trial.tokens.size) {
                                        entered.add(token)
                                        if (entered.size == trial.tokens.size) {
                                            val expected = if (trial.backward) trial.tokens.reversed() else trial.tokens
                                            onDone(entered.toList() == expected)
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = token, style = NexusTheme.typography.titleLarge, color = colors.inkPrimary)
                        }
                    }
                    while (row.size < 4) { Spacer(modifier = Modifier.weight(1f)); break }
                }
            }
        }
    }
}

@Composable
private fun PairTrial(
    trial: MemoryTrialSpec.Pair,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    seed: Long,
    onDone: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    var studying by remember(trial) { mutableStateOf(true) }

    LaunchedEffect(trial) {
        studying = true
        delay(trial.studyMs)
        studying = false
    }

    val options = remember(trial, seed) {
        val rng = Random(seed)
        val distractors = MemoryTrialGenerator.PERSIAN_WORDS
            .filter { it != trial.target }
            .shuffled(rng)
            .take(3)
        (listOf(trial.target) + distractors).shuffled(rng)
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = if (studying) {
                BilingualText("این جفت را به هم ببند", "Bind these two").resolve(lang)
            } else {
                BilingualText("جفتش کدام بود؟", "Which word was its partner?").resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed)
                .semantics { contentDescription = "pair stage" },
            contentAlignment = Alignment.Center
        ) {
            if (studying) {
                Text(
                    text = "${trial.cue} — ${trial.target}",
                    style = NexusTheme.typography.editorialDisplay,
                    color = accent
                )
            } else {
                Text(text = trial.cue, style = NexusTheme.typography.editorialDisplay, color = colors.inkPrimary)
            }
        }

        if (!studying) {
            Spacer(modifier = Modifier.height(12.dp))
            options.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { option ->
                        NexusActionButton(
                            text = option,
                            accentColor = accent,
                            outlined = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onDone(option == trial.target) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeRecallTrial(
    trial: MemoryTrialSpec.FreeRecall,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (List<String>) -> Unit
) {
    val colors = NexusTheme.colors
    var studying by remember(trial) { mutableStateOf(true) }
    var typed by remember(trial) { mutableStateOf("") }

    LaunchedEffect(trial) {
        studying = true
        delay(trial.studyMs)
        studying = false
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = if (studying) {
                BilingualText("فهرست را بخوان", "Read the list").resolve(lang)
            } else {
                BilingualText("هر واژه‌ای که یادت مانده بنویس، با فاصله", "Write every word you can still reach, space-separated").resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (studying) {
            Text(
                text = trial.words.joinToString("  ·  "),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceRecessed)
                    .padding(12.dp)
            ) {
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            // The rail counts only what has been typed, never what is correct — the app does not know
            // yet, and a progress bar that guesses would be the least honest element on the screen.
            RecallRailDeck(
                total = trial.words.size,
                recovered = typed.split(' ', ',', '،', '\n').count { it.isNotBlank() },
                accentColor = accent
            )
            FieldCaption(
                text = BilingualText(
                    "ریل بازیابی • ${typed.split(' ', ',', '،', '\n').count { it.isNotBlank() }} از ${trial.words.size}",
                    "Recall rail • ${typed.split(' ', ',', '،', '\n').count { it.isNotBlank() }} of ${trial.words.size}"
                ).resolve(lang)
            )
            Spacer(modifier = Modifier.height(10.dp))
            NexusActionButton(
                text = BilingualText("ثبت", "Submit").resolve(lang),
                accentColor = accent,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val recalled = typed
                        .split(' ', ',', '،', '\n')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    onDone(recalled)
                }
            )
        }
    }
}

@Composable
private fun ProspectiveTrial(
    trial: MemoryTrialSpec.Prospective,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (Boolean, Int) -> Unit
) {
    val colors = NexusTheme.colors
    var cursor by remember(trial) { mutableIntStateOf(-1) }
    var falseAlarms by remember(trial) { mutableIntStateOf(0) }
    var hit by remember(trial) { mutableStateOf(false) }
    var finished by remember(trial) { mutableStateOf(false) }

    LaunchedEffect(trial) {
        for (i in trial.fillerStream.indices) {
            cursor = i
            delay(750L)
        }
        finished = true
        onDone(hit, falseAlarms)
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(text = trial.intention.resolve(lang), style = NexusTheme.typography.bodyPrimary, color = colors.inkSecondary)
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceRecessed),
            contentAlignment = Alignment.Center
        ) {
            val digit = trial.fillerStream.getOrNull(cursor)
            Text(
                text = digit?.toString() ?: "·",
                style = NexusTheme.typography.editorialDisplay,
                color = if (digit == 9) accent else colors.inkPrimary
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        NexusActionButton(
            text = BilingualText("نشانه", "Marker").resolve(lang),
            accentColor = accent,
            enabled = !finished,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                // The window is the trial's, not the app's: a press before the trigger is a slip.
                if (cursor == trial.triggerIndex || cursor == trial.triggerIndex + 1) {
                    hit = true
                } else {
                    falseAlarms += 1
                }
            }
        )
    }
}

@Composable
private fun SequenceTrial(
    trial: MemoryTrialSpec.Sequence,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (Long) -> Unit
) {
    val colors = NexusTheme.colors
    val cells = trial.positions.distinct().sorted()
    val litCell = trial.positions.firstOrNull() ?: 0
    var onsetNanos by remember(trial) { mutableStateOf(SystemClock.elapsedRealtimeNanos()) }

    LaunchedEffect(trial) {
        delay(280L)
        onsetNanos = SystemClock.elapsedRealtimeNanos()
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = BilingualText("روی خانهٔ روشن بزن", "Tap the lit cell").resolve(lang),
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        // The whole 5×5 field, not only the cells this trial happens to use: a target is only a
        // search target if there is something around it to search through. The used cells are drawn
        // as slots, the lit one carries the halo, and a tap anywhere resolves to the nearest node.
        MemoryFieldDeck(
            nodes = List(25) { index ->
                val column = index % 5
                val row = index / 5
                MemoryNode(
                    x = (column + 0.5f) / 5f,
                    y = (row + 0.5f) / 5f,
                    // The target is PROBED, not CUED: a cue is a hairline that says "look here
                    // next"; this cell is the thing to hit, so it gets the field's single glow.
                    state = if (index == litCell) MemoryNodeState.PROBED else MemoryNodeState.IDLE
                )
            },
            accentColor = accent,
            height = 240.dp,
            onNodeTap = { onDone(SystemClock.elapsedRealtimeNanos() - onsetNanos) }
        )
        FieldCaption(
            text = BilingualText(
                "میدان حافظهٔ فضایی • خانهٔ روشن را بزن",
                "Spatial memory field • tap the cued cell"
            ).resolve(lang)
        )
    }
}

@Composable
private fun PatternTrial(
    trial: MemoryTrialSpec.Pattern,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (Set<Int>) -> Unit
) {
    val colors = NexusTheme.colors
    var studying by remember(trial) { mutableStateOf(true) }
    val picked = remember(trial) { mutableStateListOf<Int>() }

    LaunchedEffect(trial) {
        studying = true
        delay(trial.studyMs)
        studying = false
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        Text(
            text = if (studying) {
                BilingualText("الگو را به خاطر بسپار", "Memorise the pattern").resolve(lang)
            } else {
                BilingualText("همان خانه‌ها را بزن", "Tap the same cells").resolve(lang)
            },
            style = NexusTheme.typography.titleMedium,
            color = colors.inkPrimary
        )
        Spacer(modifier = Modifier.height(12.dp))
        val grid = trial.gridSize
        for (row in 0 until grid) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (col in 0 until grid) {
                    val cell = row * grid + col
                    val lit = studying && cell in trial.litCells
                    val chosen = cell in picked
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    lit -> accent
                                    chosen -> accent.copy(alpha = 0.28f)
                                    else -> colors.surfaceElevated
                                }
                            )
                            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                            .clickable(enabled = !studying, role = Role.Button) {
                                if (chosen) picked.remove(cell) else picked.add(cell)
                            },
                        contentAlignment = Alignment.Center
                    ) { }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (!studying) {
            NexusActionButton(
                text = BilingualText("تأیید", "Confirm").resolve(lang),
                accentColor = accent,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onDone(picked.toSet()) }
            )
        }
    }
}

@Composable
private fun UpdatingTrial(
    trial: MemoryTrialSpec.Updating,
    accent: Color,
    lang: com.hadaf.domain.psychometrics.model.AppLanguage,
    onDone: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    var cursor by remember(trial) { mutableIntStateOf(-1) }
    var asking by remember(trial) { mutableStateOf(false) }

    LaunchedEffect(trial) {
        for (i in trial.stream.indices) {
            cursor = i
            delay(620L)
        }
        cursor = -1
        asking = true
    }

    NexusSpecularCard(accentBorderOverride = accent) {
        if (!asking) {
            Text(
                text = BilingualText("فقط آخرین ${trial.windowSize} واژه را نگه دار", "Keep only the last ${trial.windowSize}").resolve(lang),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceRecessed),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = trial.stream.getOrNull(cursor) ?: "·",
                    style = NexusTheme.typography.editorialDisplay,
                    color = accent
                )
            }
        } else {
            Text(
                text = BilingualText("«${trial.probe}» در پنجره بود؟", "Was “${trial.probe}” in the window?").resolve(lang),
                style = NexusTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NexusActionButton(
                    text = BilingualText("بله", "Yes").resolve(lang),
                    accentColor = accent,
                    modifier = Modifier.weight(1f),
                    onClick = { onDone(trial.probeWasInWindow) }
                )
                NexusActionButton(
                    text = BilingualText("نه", "No").resolve(lang),
                    accentColor = accent,
                    outlined = true,
                    modifier = Modifier.weight(1f),
                    onClick = { onDone(!trial.probeWasInWindow) }
                )
            }
        }
    }
}
