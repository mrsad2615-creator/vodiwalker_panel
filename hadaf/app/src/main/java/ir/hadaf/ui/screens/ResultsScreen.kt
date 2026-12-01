package ir.hadaf.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.domain.metrics.MetricRegistry
import ir.hadaf.domain.metrics.MetricUnit
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.EvidenceBadge
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.HadafDivider
import ir.hadaf.ui.components.LoadingState
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.StatTile
import ir.hadaf.ui.components.StatusPill
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.ResultsViewModel

/**
 * The results screen.
 *
 * Every number is printed with its unit and its sample count, and every metric links to its
 * definition. The screen shows the scientific note at the bottom of every session, not only when the
 * result is poor, because a positive result is exactly the moment when a false interpretation is
 * most likely.
 */
@Composable
fun ResultsScreen(
    container: AppContainer,
    sessionUid: String,
    onOpenLibrary: (String) -> Unit,
    onDone: () -> Unit,
) {
    val vm: ResultsViewModel = viewModel(
        key = "results-$sessionUid",
        factory = ResultsViewModel.Factory(container, sessionUid),
    )
    val session by vm.state.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors
    val info = session?.let { ExerciseCatalog.byId(it.exerciseId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.results_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Text(
            text = info?.nameEn ?: session?.exerciseId.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )

        if (session == null) {
            LoadingState(message = stringResource(R.string.state_loading))
            return@Column
        }

        val current = session ?: return@Column
        Spacer(Modifier.height(Spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StatusPill(
                text = current.completion.name.lowercase().replaceFirstChar { it.uppercase() },
                tint = if (current.completion.name == "COMPLETED") colors.success else colors.warning,
            )
            StatusPill(text = "level ${current.difficulty}", tint = colors.accentSoft)
            if (current.excludedCount > 0) {
                StatusPill(
                    text = "${current.excludedCount} excluded",
                    tint = colors.warning,
                )
            }
        }

        Spacer(Modifier.height(Spacing.lg))
        current.metrics.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                pair.forEach { metric ->
                    val definition = MetricRegistry.definition(metric.id)
                    StatTile(
                        label = metricTitle(metric.id.id),
                        value = format(metric.value),
                        unit = unitLabel(definition.unit),
                        caption = "${metric.sampleCount} samples",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Spacing.sm))
        }

        Spacer(Modifier.height(Spacing.md))
        info?.let { exercise ->
            HadafCard {
                Text(
                    text = stringResource(R.string.results_interpretation),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(Spacing.sm))
                exercise.claims.forEach { claim ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                        EvidenceBadge(claim.level)
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            text = claim.statementEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    Spacer(Modifier.height(Spacing.xs))
                }
                HadafDivider(modifier = Modifier.padding(vertical = Spacing.sm))
                Text(
                    text = stringResource(R.string.results_scientific_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(
                text = stringResource(R.string.science_title),
                onClick = { onOpenLibrary(exercise.id) },
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        PrimaryButton(text = stringResource(R.string.action_done), onClick = onDone)
        Spacer(Modifier.height(Spacing.xxl))
    }
}

private fun unitLabel(unit: MetricUnit): String = unit.symbol

private fun format(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else String.format("%.1f", value)

@Composable
private fun metricTitle(metricId: String): String = when (metricId) {
    "accuracy" -> stringResource(R.string.results_accuracy)
    "median_rt" -> stringResource(R.string.results_median_rt)
    "valid_trials" -> stringResource(R.string.results_valid_trials)
    "excluded_trials" -> stringResource(R.string.results_dropped_trials)
    "session_duration" -> stringResource(R.string.results_duration)
    "difficulty_level" -> stringResource(R.string.results_difficulty)
    "net_wpm" -> stringResource(R.string.type_wpm)
    "gross_wpm" -> stringResource(R.string.type_raw_wpm)
    "char_accuracy" -> stringResource(R.string.type_accuracy)
    "reading_wpm" -> stringResource(R.string.read_speed)
    "comprehension_accuracy" -> stringResource(R.string.read_comprehension)
    "d_prime" -> "d-prime"
    "criterion" -> "criterion"
    else -> metricId.replace('_', ' ')
}
