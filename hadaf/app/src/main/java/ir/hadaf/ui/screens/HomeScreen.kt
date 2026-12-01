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
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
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
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.EmptyState
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.LaboratoryCard
import ir.hadaf.ui.components.NexusCoreMark
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.HomeViewModel

/**
 * The home screen.
 *
 * Three things, in this order: the brand mark and greeting, the suggestion for today, and the four
 * laboratories. A new user sees an honest empty state instead of a chart of zeroes.
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenLab: (String) -> Unit,
    onOpenExercise: (String) -> Unit,
    onOpenTraining: () -> Unit,
) {
    val vm: HomeViewModel = viewModel(key = "home", factory = HomeViewModel.Factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            NexusCoreMark(size = 44.dp)
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(Spacing.xl))

        HadafCard {
            Text(
                text = stringResource(R.string.home_suggestion_title),
                style = MaterialTheme.typography.labelMedium,
                color = colors.gold,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = state.suggestionReasonEn,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(Spacing.md))
            PrimaryButton(
                text = stringResource(R.string.home_start),
                onClick = { state.suggestionExerciseId?.let(onOpenExercise) },
                enabled = state.suggestionExerciseId != null,
            )
        }

        Spacer(Modifier.height(Spacing.xl))
        SectionHeader(title = stringResource(R.string.home_labs_title))
        Spacer(Modifier.height(Spacing.sm))

        Laboratory.entries.forEach { laboratory ->
            LaboratoryCard(
                laboratory = laboratory,
                title = laboratory.displayNameEn,
                tagline = laboratory.taglineEn,
                sessionCount = state.recent.count { it.laboratory == laboratory.id },
                onClick = { onOpenLab(laboratory.id) },
                modifier = Modifier.padding(bottom = Spacing.sm),
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        if (state.recent.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.home_empty_title),
                body = stringResource(R.string.home_empty_body),
                actionLabel = stringResource(R.string.home_empty_action),
                onAction = onOpenTraining,
            )
        } else {
            SectionHeader(title = "Recent")
            Spacer(Modifier.height(Spacing.sm))
            state.recent.forEach { row ->
                val info = ExerciseCatalog.byId(row.exerciseId)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = info?.nameEn ?: row.exerciseId,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "level ${row.difficulty}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.xxl))
    }
}
