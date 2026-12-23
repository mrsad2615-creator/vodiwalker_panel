package com.sukoon.dhikr.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.logic.DateMath
import com.sukoon.dhikr.domain.logic.StatsAggregator
import com.sukoon.dhikr.render.Atmosphere
import com.sukoon.dhikr.ui.AppViewModel
import com.sukoon.dhikr.ui.components.Chip
import com.sukoon.dhikr.ui.components.ConfirmDialog
import com.sukoon.dhikr.ui.components.EmptyState
import com.sukoon.dhikr.ui.components.GhostButton
import com.sukoon.dhikr.ui.components.SectionHeader
import com.sukoon.dhikr.ui.components.StatBlock
import com.sukoon.dhikr.ui.components.SukoonCard
import com.sukoon.dhikr.ui.components.formatDuration

/**
 * History & analytics — every figure is aggregated from real sessions.
 */
@Composable
fun HistoryScreen(appViewModel: AppViewModel) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val sessions by appViewModel.sessions.collectAsState()
    val dhikrs by appViewModel.dhikrs.collectAsState()
    val goals by appViewModel.goals.collectAsState()

    var rangeDays by remember { mutableStateOf(7) }
    var showClearDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val offset = remember { java.util.TimeZone.getDefault().getOffset(now) / 60_000 }
    val series = remember(sessions, rangeDays, now) {
        StatsAggregator.series(sessions, offset, now, rangeDays)
    }
    val maxCount = (series.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    val perDhikr = remember(sessions) { StatsAggregator.perDhikr(sessions) }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            with(Atmosphere) {
                drawSky()
                drawStars(count = 36)
                drawVignette()
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
        ) {
            Spacer(Modifier.height(Spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    strings.historyTitle,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Display,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 28.sp,
                    modifier = Modifier.weight(1f),
                )
                GhostButton(
                    strings.clearHistory,
                    tint = surfaces.danger,
                    onClick = { showClearDialog = true },
                )
            }

            Spacer(Modifier.height(Spacing.lg))

            // Range selector + summary
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Chip(strings.last7, selected = rangeDays == 7) { rangeDays = 7 }
                Chip(strings.last30, selected = rangeDays == 30) { rangeDays = 30 }
            }
            Spacer(Modifier.height(Spacing.md))

            SukoonCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatBlock(series.sumOf { it.count }.toString(), strings.totalLabel)
                    StatBlock(series.sumOf { it.sessions }.toString(), strings.sessions)
                    StatBlock(
                        formatDuration(series.sumOf { it.seconds }),
                        strings.duration,
                    )
                }
            }

            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.dailyTotals)

            // Bar chart
            SukoonCard(Modifier.fillMaxWidth().height(180.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val n = series.size
                    val gap = size.width * 0.012f
                    val barW = (size.width - gap * (n - 1)) / n
                    series.forEachIndexed { i, day ->
                        val h = (day.count.toFloat() / maxCount) * (size.height * 0.86f)
                        val x = i * (barW + gap)
                        drawRoundRect(
                            color = surfaces.divider,
                            topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                            size = Size(barW, size.height),
                            cornerRadius = CornerRadius(barW * 0.28f),
                        )
                        drawRoundRect(
                            color = if (day.count > 0) surfaces.accent else surfaces.divider,
                            topLeft = androidx.compose.ui.geometry.Offset(x, size.height - h),
                            size = Size(barW, h.coerceAtLeast(3.dp.toPx())),
                            cornerRadius = CornerRadius(barW * 0.28f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.perDhikr)

            if (perDhikr.isEmpty()) {
                EmptyState(strings.emptyHistory)
            } else {
                perDhikr.take(8).forEach { stat ->
                    val d = dhikrs.firstOrNull { it.id == stat.dhikrId }
                    SukoonCard(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    d?.arabic ?: stat.dhikrId,
                                    color = surfaces.accentBright,
                                    fontFamily = SukoonType.Arabic,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    d?.translationFa ?: "",
                                    color = surfaces.textFaint,
                                    fontFamily = SukoonType.Body,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(Spacing.md))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    stat.totalCount.toString(),
                                    color = surfaces.accentBright,
                                    fontFamily = SukoonType.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 21.sp,
                                )
                                Text(
                                    "${stat.sessionCount} ${strings.sessions}",
                                    color = surfaces.textFaint,
                                    fontFamily = SukoonType.Body,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xl))
            SectionHeader(strings.goalHistory)

            val epochDay = DateMath.epochDay(now, offset)
            val states = appViewModel.goalStates(epochDay)
            if (states.isEmpty()) {
                EmptyState(strings.noGoalsYet)
            } else {
                states.forEach { gs ->
                    SukoonCard(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                gs.goal.title,
                                color = if (gs.isCompleted) surfaces.success else surfaces.textMuted,
                                fontFamily = SukoonType.Body,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                strings.goalProgressOf
                                    .replace("{done}", gs.currentCount.toString())
                                    .replace("{total}", gs.goal.targetCount.toString()),
                                color = surfaces.textFaint,
                                fontFamily = SukoonType.Body,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xxl))
        }
    }

    if (showClearDialog) {
        ConfirmDialog(
            title = strings.clearHistoryTitle,
            body = strings.clearHistoryBody,
            confirmText = strings.clearHistory,
            cancelText = strings.cancel,
            onConfirm = { appViewModel.clearHistory() },
            onDismiss = { showClearDialog = false },
        )
    }
}
