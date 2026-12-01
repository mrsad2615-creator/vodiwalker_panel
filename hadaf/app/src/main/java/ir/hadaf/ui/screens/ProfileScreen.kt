package ir.hadaf.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.HadafDivider
import ir.hadaf.ui.components.NexusCoreMark
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.AppViewModel
import ir.hadaf.ui.vm.HomeViewModel

/**
 * The profile screen.
 *
 * HADAF has no account. This screen shows what the device knows: how many sessions exist, and which
 * exercises have a baseline. There is no name field, because a name would be data with no use and no
 * protection beyond the sandbox.
 */
@Composable
fun ProfileScreen(container: AppContainer, appViewModel: AppViewModel, onOpenSettings: () -> Unit) {
    val app by appViewModel.state.collectAsStateWithLifecycle()
    val home: HomeViewModel = viewModel(key = "profile-home", factory = HomeViewModel.Factory(container))
    val state by home.state.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NexusCoreMark(size = 56.dp)
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text(
                    text = stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = "${app.sessionCount} sessions · ${app.baselineExercises} baselines",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.profile_achievements))
        Spacer(Modifier.height(Spacing.sm))
        HadafCard {
            Text(
                text = "Achievements are derived from stored sessions only. HADAF does not award a " +
                    "badge for opening the application.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(Spacing.sm))
            HadafDivider()
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = if (state.sessionCount == 0) {
                    stringResource(R.string.profile_no_records)
                } else {
                    "First session recorded. The next achievement needs five completed sessions."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_title))
        Spacer(Modifier.height(Spacing.sm))
        HadafCard(onClick = onOpenSettings) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = "Language, theme, motion, graphics, sound, backup",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(Spacing.xxl))
    }
}
