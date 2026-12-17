package com.hadaf.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.quality.SessionQuality

/**
 * The small decks that carry measurement facts into the interface.
 *
 * They exist so that a quality flag, a composite interval and a suggested load look the same
 * everywhere in the app instead of being re-improvised in each laboratory.
 */

/** The quality strip: what a run was, before anyone reads its score. */
@Composable
fun SessionQualityStrip(
    quality: SessionQuality.Report,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val usable = quality.isUsableForLadder
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceRecessed)
            .border(
                1.dp,
                if (usable) accentColor.copy(alpha = 0.35f) else colors.errorCrimson.copy(alpha = 0.45f),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (usable) colors.verifiedMint else colors.errorCrimson)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (usable) {
                    BilingualText("این اجرا اندازه‌گیری است", "This run is a measurement").resolve(lang)
                } else {
                    BilingualText("این اجرا نردبان را حرکت نمی‌دهد", "This run cannot move the path").resolve(lang)
                },
                style = NexusTheme.typography.captionLabel,
                color = if (usable) colors.inkPrimary else colors.errorCrimson
            )
            val detail = buildString {
                append("RT ")
                append(NexusFormat.int(quality.medianRtMs.toInt(), lang))
                append(" ms")
                if (quality.flags.isNotEmpty()) {
                    append(" · ")
                    append(quality.flags.joinToString(", ") { it.name.lowercase().replace('_', ' ') })
                }
                append(" · ")
                append(BilingualText("لغزش ", "lapses ").resolve(lang))
                append((quality.lapseRate * 100).toInt())
                append("%")
            }
            Text(text = detail, style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
        }
    }
}

/** One composite as a row: score, interval, who contributed, and the caveat. */
@Composable
fun CompositeScoreRow(
    label: BilingualText,
    standardScore: Double?,
    standardError: Double?,
    contributorsLabel: String,
    note: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceElevated)
            .border(1.dp, accentColor.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label.resolve(lang), style = NexusTheme.typography.titleMedium, color = colors.inkPrimary)
            Text(
                text = if (standardScore == null) "—" else NexusFormat.int(standardScore.toInt(), lang).toString(),
                style = NexusTheme.typography.titleLarge,
                color = accentColor
            )
        }
        if (standardScore != null && standardError != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = BilingualText(
                    "بازهٔ ۹۵٪: ${(standardScore - 1.96 * standardError).toInt()} تا ${(standardScore + 1.96 * standardError).toInt()}",
                    "95% interval: ${(standardScore - 1.96 * standardError).toInt()} to ${(standardScore + 1.96 * standardError).toInt()}"
                ).resolve(lang),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = contributorsLabel, style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
        Text(text = note, style = NexusTheme.typography.captionLabel, color = colors.inkMuted)
    }
}
