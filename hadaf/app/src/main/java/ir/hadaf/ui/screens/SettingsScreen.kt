package ir.hadaf.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.hadaf.BuildInfo
import ir.hadaf.R
import ir.hadaf.data.prefs.GraphicsQuality
import ir.hadaf.ui.components.ConfirmDialog
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.HadafDivider
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.theme.ThemeMode
import ir.hadaf.ui.vm.AppViewModel

/**
 * Settings.
 *
 * The graphics and motion settings are here, but their effect on measurement is stated on screen:
 * the quality mode never changes the stimulus geometry, and the reduced-motion setting never changes
 * a response deadline. Both are read before a session starts.
 */
@Composable
fun SettingsScreen(
    appViewModel: AppViewModel,
    onOpenBackup: () -> Unit,
    onResetData: () -> Unit,
) {
    val app by appViewModel.state.collectAsStateWithLifecycle()
    val settings = app.settings
    val colors = HadafTheme.colors
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_language))
        ChoiceRow(
            options = listOf("fa" to stringResource(R.string.language_persian), "en" to stringResource(R.string.language_english)),
            selected = settings.languageTag,
            onSelect = { appViewModel.setLanguage(it) },
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_appearance))
        ChoiceRow(
            options = listOf(
                ThemeMode.DARK.id to stringResource(R.string.theme_dark),
                ThemeMode.LIGHT.id to stringResource(R.string.theme_light),
                ThemeMode.SYSTEM.id to stringResource(R.string.theme_system),
            ),
            selected = settings.themeMode.id,
            onSelect = { appViewModel.setTheme(ThemeMode.fromId(it)) },
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_quality))
        ChoiceRow(
            options = listOf(
                GraphicsQuality.HIGH.id to stringResource(R.string.settings_quality_high),
                GraphicsQuality.BALANCED.id to stringResource(R.string.settings_quality_balanced),
                GraphicsQuality.PERFORMANCE.id to stringResource(R.string.settings_quality_performance),
            ),
            selected = settings.quality.id,
            onSelect = { appViewModel.setQuality(GraphicsQuality.fromId(it)) },
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = "Graphics quality changes the density of decorative layers only. The stimulus area " +
                "keeps the same geometry in every mode.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_motion))
        HadafCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_motion_reduce),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Transitions become instant. Response deadlines do not change.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                    )
                }
                Switch(
                    checked = settings.reduceMotion,
                    onCheckedChange = { appViewModel.setReduceMotion(it) },
                )
            }
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_sound))
        HadafCard {
            VolumeRow(
                label = stringResource(R.string.settings_sound_music),
                value = settings.musicVolume,
                onChange = { appViewModel.setMusicVolume(it) },
            )
            HadafDivider(modifier = Modifier.padding(vertical = Spacing.sm))
            VolumeRow(
                label = stringResource(R.string.settings_sound_effects),
                value = settings.effectsVolume,
                onChange = { appViewModel.setEffectsVolume(it) },
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_data))
        HadafCard(onClick = onOpenBackup) {
            Text(
                text = stringResource(R.string.settings_backup),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.restore_warning),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        SecondaryButton(
            text = stringResource(R.string.settings_reset),
            onClick = { confirmReset = true },
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.settings_about))
        Text(
            text = stringResource(R.string.settings_version, BuildInfo.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Text(
            text = "Fully offline. No account. No network permission. No tracking.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
        Spacer(Modifier.height(Spacing.xxl))
    }

    if (confirmReset) {
        ConfirmDialog(
            title = stringResource(R.string.settings_reset_title),
            body = stringResource(R.string.settings_reset_body),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                confirmReset = false
                onResetData()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun ChoiceRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val colors = HadafTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
        options.forEach { (id, label) ->
            val isSelected = id == selected
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(
                        if (isSelected) colors.accent.copy(alpha = 0.16f) else colors.surface,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(role = Role.RadioButton) { onSelect(id) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) colors.accentSoft else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun VolumeRow(label: String, value: Int, onChange: (Int) -> Unit) {
    val colors = HadafTheme.colors
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text(text = "$value", style = ir.hadaf.ui.theme.LatinInlineStyle, color = colors.textTertiary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 0f..100f,
            steps = 19,
        )
    }
}
