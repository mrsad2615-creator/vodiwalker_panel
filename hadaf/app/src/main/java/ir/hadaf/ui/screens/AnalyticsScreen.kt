package ir.hadaf.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.metrics.MetricId
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.ChartPoint
import ir.hadaf.ui.components.EmptyState
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.components.StatTile
import ir.hadaf.ui.components.TrendChart
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.AnalyticsViewModel

/** The minimum number of sessions before a line is drawn. Two points are not a trend. */
private const val MIN_POINTS_FOR_TREND = 3

/**
 * The performance center.
 *
 * The screen refuses to draw a trend from fewer than three sessions, and it says how many more are
 * needed. A line through two points would look like evidence and would be arithmetic, not data.
 */
@Composable
fun AnalyticsScreen(container: AppContainer, onOpenExercise: (String) -> Unit) {
    val vm: AnalyticsViewModel = viewModel(key = "analytics", factory = AnalyticsViewModel.Factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors
    var metricSeries by remember { mutableStateOf<List<Pair<Long, Double>>>(emptyList()) }
    val seriesFlow = remember { vm.loadSeries(ExerciseCatalog.TYPE_TIMED, MetricId.NET_WPM) }
    val series by seriesFlow.collectAsStateWithLifecycle()

    LaunchedEffect(series) { metricSeries = series }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.analytics_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.lg))

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StatTile(
                label = stringResource(R.string.analytics_sessions),
                value = state.sessions.size.toString(),
                unit = "",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = stringResource(R.string.analytics_total_minutes),
                value = state.totalMinutes.toString(),
                unit = "min",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = stringResource(R.string.analytics_streak),
                value = state.trainingDays.toString(),
                unit = "d",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(Spacing.xl))
        if (state.sessions.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.analytics_insufficient_title),
                body = stringResource(R.string.home_empty_body),
                actionLabel = null,
                onAction = null,
            )
            return@Column
        }

        SectionHeader(title = "Typing speed over time")
        Spacer(Modifier.height(Spacing.sm))
        if (metricSeries.size < MIN_POINTS_FOR_TREND) {
            HadafCard {
                Text(
                    text = stringResource(R.string.analytics_insufficient_body, MIN_POINTS_FOR_TREND),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = "${metricSeries.size} of $MIN_POINTS_FOR_TREND sessions recorded.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                )
            }
        } else {
            TrendChart(
                points = metricSeries.map { ChartPoint(it.first, it.second) },
                contentDescription = "Typing speed in words per minute across " +
                    "${metricSeries.size} sessions",
            )
        }

        Spacer(Modifier.height(Spacing.xl))
        SectionHeader(title = "History")
        Spacer(Modifier.height(Spacing.sm))
        state.sessions.take(30).forEach { row ->
            HadafCard(
                modifier = Modifier.padding(bottom = Spacing.sm),
                onClick = { onOpenExercise(row.exerciseId) },
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(
                            text = ExerciseCatalog.byId(row.exerciseId)?.nameEn ?: row.exerciseId,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "${row.completion.lowercase()} · level ${row.difficulty}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                    Text(
                        text = "${row.durationMillis / 1000}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.xxl))
    }
}
