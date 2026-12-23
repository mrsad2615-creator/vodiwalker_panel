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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.render.Atmosphere
import com.sukoon.dhikr.ui.AppViewModel
import com.sukoon.dhikr.ui.components.Chip
import com.sukoon.dhikr.ui.components.EmptyState
import com.sukoon.dhikr.ui.components.SectionHeader
import com.sukoon.dhikr.ui.components.StatBlock
import com.sukoon.dhikr.ui.components.SukoonCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home: an immediate picture of today's dhikr life and the fastest path into
 * the tasbih. Every number is computed from real local sessions.
 */
@Composable
fun HomeScreen(
    appViewModel: AppViewModel,
    onOpenTasbih: (Dhikr) -> Unit,
    onSeeHistory: () -> Unit,
    onManageGoals: () -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val dhikrs by appViewModel.dhikrs.collectAsState()
    val sessions by appViewModel.sessions.collectAsState()
    val goals by appViewModel.goals.collectAsState()

    val (todayCount, todaySeconds, streak) = appViewModel.todayStats()
    val (weekCount, monthCount) = appViewModel.periodTotals()
    val favorites = dhikrs.filter { it.isFavorite }
    val recent = sessions.take(4)

    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 4..10 -> strings.greetingMorning
        in 11..15 -> strings.greetingAfternoon
        in 16..20 -> strings.greetingEvening
        else -> strings.greetingNight
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            with(Atmosphere) {
                drawSky()
                drawPetrolPool(size.height * 0.2f)
                drawStars(count = 46)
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
            Text(
                greeting,
                color = surfaces.textMuted,
                fontFamily = SukoonType.Body,
                fontSize = 14.sp,
            )
            Text(
                strings.appName,
                color = surfaces.accentBright,
                fontFamily = SukoonType.Wordmark,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                letterSpacing = 3.sp,
            )

            Spacer(Modifier.height(Spacing.lg))

            // Today panel
            SukoonCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    StatBlock(todayCount.toString(), strings.todayCount)
                    StatBlock(
                        if (todaySeconds >= 60) "${todaySeconds / 60} ${strings.min}" else "$todaySeconds ${strings.sec}",
                        strings.todayTime,
                    )
                    StatBlock("$streak", strings.currentStreak + " · " + strings.streakDays)
                }
                Spacer(Modifier.height(Spacing.lg))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatBlock(weekCount.toString(), strings.weekTotal, accent = surfaces.textMuted)
                    StatBlock(monthCount.toString(), strings.monthTotal, accent = surfaces.textMuted)
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            // Quick start
            SectionHeader(strings.quickStart) {
                Text(
                    strings.quickStartHint,
                    color = surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 11.sp,
                )
            }
            if (favorites.isEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    items(dhikrs.take(8)) { d ->
                        QuickStartCard(d) { onOpenTasbih(d) }
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    items(favorites) { d ->
                        QuickStartCard(d) { onOpenTasbih(d) }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            // Goals
            SectionHeader(strings.activeGoals) {
                Chip(strings.createGoal, selected = false, onClick = onManageGoals)
            }
            if (goals.isEmpty()) {
                SukoonCard(Modifier.fillMaxWidth().clickable(onClick = onManageGoals)) {
                    Text(
                        strings.noGoalsYet,
                        color = surfaces.textFaint,
                        fontFamily = SukoonType.Body,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                val today = java.util.Calendar.getInstance().let {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US)
                }
                val epochDay = com.sukoon.dhikr.domain.logic.DateMath.epochDay(
                    System.currentTimeMillis(),
                    java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000,
                )
                val states = appViewModel.goalStates(epochDay)
                states.forEach { gs ->
                    GoalRow(
                        title = gs.goal.title,
                        done = gs.currentCount,
                        total = gs.goal.targetCount,
                        progress = gs.progress,
                        completed = gs.isCompleted,
                        onClick = onManageGoals,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            // Recent activity
            SectionHeader(strings.sessions) {
                Chip(strings.historyTitle, selected = false, onClick = onSeeHistory)
            }
            if (recent.isEmpty()) {
                EmptyState(strings.emptyHistory)
            } else {
                recent.forEach { s ->
                    val d = dhikrs.firstOrNull { it.id == s.dhikrId }
                    SukoonCard(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    d?.arabic ?: s.dhikrId,
                                    color = surfaces.accentBright,
                                    fontFamily = SukoonType.Arabic,
                                    fontSize = 18.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    formatDate(s.startedAtMs),
                                    color = surfaces.textFaint,
                                    fontFamily = SukoonType.Body,
                                    fontSize = 11.sp,
                                )
                            }
                            Text(
                                "${s.count} ${strings.countUnit}",
                                color = surfaces.textMuted,
                                fontFamily = SukoonType.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xxl))
        }
    }
}

@Composable
private fun QuickStartCard(d: Dhikr, onClick: () -> Unit) {
    val surfaces = LocalSukoonSurfaces.current
    val strings = LocalSukoonStrings.current
    SukoonCard(
        Modifier
            .width(190.dp)
            .height(128.dp)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                d.arabic,
                color = surfaces.accentBright,
                fontFamily = SukoonType.Arabic,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 32.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(
                d.translationFa,
                color = surfaces.textMuted,
                fontFamily = SukoonType.Body,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                d.recommendedCount?.let { "$it ${strings.countUnit}" } ?: strings.freeCounting,
                color = surfaces.textFaint,
                fontFamily = SukoonType.Body,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun GoalRow(
    title: String,
    done: Int,
    total: Int,
    progress: Float,
    completed: Boolean,
    onClick: () -> Unit,
) {
    val surfaces = LocalSukoonSurfaces.current
    val strings = LocalSukoonStrings.current
    SukoonCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = if (completed) surfaces.success else surfaces.accentBright,
                    fontFamily = SukoonType.Body,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                if (completed) {
                    Text(
                        strings.goalDone,
                        color = surfaces.success,
                        fontFamily = SukoonType.Body,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        strings.goalProgressOf
                            .replace("{done}", done.toString())
                            .replace("{total}", total.toString()),
                        color = surfaces.textMuted,
                        fontFamily = SukoonType.Body,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val w = size.width
                drawRoundRect(surfaces.divider, size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                drawRoundRect(
                    if (completed) surfaces.success else surfaces.accent,
                    size = androidx.compose.ui.geometry.Size(w * progress, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                )
            }
        }
    }
}

internal fun formatDate(ms: Long): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd · HH:mm", Locale.US)
    return fmt.format(Date(ms))
}
