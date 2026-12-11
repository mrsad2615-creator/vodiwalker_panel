package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.motion.NexusMotionSpecs
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.reporting.SessionReport
import kotlinx.coroutines.delay

/**
 * The report page: a verdict, its evidence, and its limits — in that order.
 *
 * The document itself is assembled in `SessionReport`; this only lays it out. Keeping the split
 * strict means a row cannot be invented in the UI, and the UI cannot quietly drop the boundary line
 * because it is the last argument of the model rather than a composable someone forgot to call.
 *
 * The one piece of motion here is the entrance ladder: rows arrive 70 ms apart and the footnote 200 ms
 * after the last row. It is not decoration — the stagger makes the reader's eye travel *down* the
 * evidence in the order the report intends, which a page of simultaneously appearing numbers does
 * not. Under a measurement or with reduced motion the whole ladder collapses to zero, because a
 * report that animates while a trial is running is a report about the animation.
 *
 * Sources
 * - Kintsch (1998): a reader builds a situation model in order; layout is part of the argument.
 * - Jacobson & Truax (1991): each row prints the strength of the claim it can carry.
 */
@Composable
fun ProgressReportDeck(
    document: SessionReport.Document,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    measurementRunning: Boolean = false
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    // 420 ms is NexusMotion.large: the report is the one place a longer settle is earned.
    val stepDuration = (NexusMotion.large * budget.durationFactor).toInt()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ReportBlock(index = 0, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = BilingualText("گزارش پیشرفت", "Progress Report").resolve(lang),
                    style = NexusTheme.typography.captionLabel,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = document.headline.resolve(lang),
                    style = NexusTheme.typography.editorialDisplay,
                    color = colors.inkPrimary
                )
            }
        }

        ReportBlock(index = 1, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
            CoverageMeter(
                coverage = document.coverage,
                accentColor = accentColor,
                language = lang
            )
        }

        ReportBlock(index = 2, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
            // A glyph that means something needs a legend once, not a tooltip per row. The four marks
            // are the four strengths, weakest first, and the text says which claim each one allows.
            Text(
                text = if (lang == AppLanguage.FA) {
                    "○ خوانش  ◔ یک جلسه  ◑ پراکندگی  ● روند"
                } else {
                    "○ reading  ◔ one session  ◑ spread  ● trend"
                },
                style = NexusTheme.typography.technicalMetadata,
                color = colors.inkMuted
            )
        }

        ReportBlock(index = 3, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceRecessed)
                    .padding(vertical = 4.dp)
            ) {
                document.rows.forEachIndexed { index, row ->
                    ReportRow(
                        row = row,
                        isLast = index == document.rows.lastIndex,
                        accentColor = accentColor,
                        language = lang
                    )
                }
            }
        }

        if (document.watchedLabs.isNotEmpty()) {
            ReportBlock(index = 4, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    document.watchedLabs.forEach { line ->
                        Text(
                            text = line.resolve(lang),
                            style = NexusTheme.typography.technicalMetadata,
                            color = colors.inkSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceElevated)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        ReportBlock(index = 5, budgetFactor = budget.durationFactor, stepDuration = stepDuration) {
            // The boundary is drawn as a footnote on purpose: smaller, quieter, and impossible to
            // miss because it is boxed. It is the one sentence that must survive a screenshot.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceElevated)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "§",
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
                Text(
                    text = ProgressNarrativeText.boundary(document.boundary, lang),
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
            }
        }
    }
}

/** A tiny shim so the deck never has to know how to resolve a [BilingualText]. */
private object ProgressNarrativeText {
    fun boundary(text: BilingualText, language: AppLanguage): String = text.resolve(language)
}

@Composable
private fun ReportBlock(
    index: Int,
    budgetFactor: Float,
    stepDuration: Int,
    content: @Composable () -> Unit
) {
    if (stepDuration == 0) {
        content()
        return
    }
    val progress = remember { Animatable(0f) }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index * NexusMotionSpecs.Beat.CARD.offsetMs * budgetFactor).toLong())
        started = true
        progress.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = stepDuration,
                easing = FastOutSlowInEasing
            )
        )
    }
    // `started` is read so the effect above keeps its own frame of reference; the offset itself is
    // a function of the animation only, which keeps the ladder reversible and stateless.
    val offset = if (started) 12f * (1f - progress.value) else 12f
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = offset
        }
    ) {
        content()
    }
}

@Composable
private fun CoverageMeter(
    coverage: SessionReport.Coverage,
    accentColor: Color,
    language: AppLanguage
) {
    val colors = NexusTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (language == AppLanguage.FA) {
                    "پوشش شواهد: ${coverage.sessions} از ${coverage.minimumForTrend} جلسه"
                } else {
                    "Evidence coverage: ${coverage.sessions} of ${coverage.minimumForTrend} sessions"
                },
                style = NexusTheme.typography.technicalMetadata,
                color = colors.inkSecondary
            )
            Text(
                text = if (coverage.allowsTrend) {
                    if (language == AppLanguage.FA) "روند مجاز" else "trend allowed"
                } else {
                    if (language == AppLanguage.FA) "فقط خوانش" else "reading only"
                },
                style = NexusTheme.typography.technicalMetadata,
                color = if (coverage.allowsTrend) colors.verifiedMint else colors.inkMuted
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.surfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(coverage.share)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (coverage.allowsTrend) accentColor else colors.inkMuted)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = coverage.statement().resolve(language),
            style = NexusTheme.typography.captionLabel,
            color = colors.inkSecondary
        )
    }
}

@Composable
private fun ReportRow(
    row: SessionReport.Row,
    isLast: Boolean,
    accentColor: Color,
    language: AppLanguage
) {
    val colors = NexusTheme.colors
    val toneColor = when (row.tone) {
        SessionReport.Tone.GOOD -> colors.verifiedMint
        SessionReport.Tone.WATCH -> colors.luminousHighlight
        SessionReport.Tone.BAD -> colors.errorCrimson
        SessionReport.Tone.NEUTRAL -> colors.inkPrimary
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Strength is carried by a glyph *and* by the row's place in the table, never by colour
            // alone — the four glyphs are distinct at 10 sp and survive a monochrome screen.
            Text(
                text = SessionReport.strengthGlyph(row.strength),
                style = NexusTheme.typography.technicalMetadata,
                color = accentColor,
                textAlign = TextAlign.Center
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.label.resolve(language),
                    style = NexusTheme.typography.bodyPrimary,
                    color = colors.inkPrimary
                )
                row.detail?.let { detail ->
                    Text(
                        text = detail.resolve(language),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = row.value,
                    style = NexusTheme.typography.metricTabularSmall,
                    color = toneColor
                )
                row.unit?.let { unit ->
                    Text(
                        text = " ${unit.resolve(language)}",
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted
                    )
                }
            }
        }
        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(1.dp)
                    .background(colors.metallicBorder.copy(alpha = 0.4f))
            )
        }
    }
}
