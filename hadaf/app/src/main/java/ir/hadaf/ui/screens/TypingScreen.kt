package ir.hadaf.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.labs.type.TypingLanguage
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.components.StatTile
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.TypingViewModel
import androidx.compose.ui.res.stringResource

/**
 * The TYPE laboratory screen.
 *
 * Layout rules:
 *  - The target text is above the field and never moves while typing, so the eye can return to the
 *    same place. A text that re-flows under the cursor would change the task.
 *  - The field uses the same font family as the target. A different font turns the exercise into a
 *    font-comparison task.
 *  - Persian input keeps its own direction. The field is not forced to left-to-right.
 */
@Composable
fun TypingScreen(
    container: AppContainer,
    exerciseId: String,
    languageTag: String,
    onFinished: (String) -> Unit,
    onExit: () -> Unit,
) {
    val initialLanguage = if (languageTag == "fa") TypingLanguage.PERSIAN else TypingLanguage.ENGLISH
    val vm: TypingViewModel = viewModel(
        key = "typing-$exerciseId-$languageTag",
        factory = TypingViewModel.Factory(container, initialLanguage),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors
    var draft by remember(state.textId) { mutableStateOf("") }

    LaunchedEffect(state.savedSessionUid) {
        state.savedSessionUid?.let(onFinished)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onExit) {
                Text(text = stringResource(R.string.action_close), color = colors.textSecondary)
            }
        }

        Spacer(Modifier.height(Spacing.md))
        HadafCard {
            Text(
                text = stringResource(R.string.type_keyboard_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = state.target,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                color = colors.textPrimary,
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        OutlinedTextField(
            value = draft,
            onValueChange = { newValue ->
                draft = newValue
                vm.onTextChanged(newValue)
            },
            modifier = Modifier.fillMaxWidth().height(160.dp),
            enabled = !state.finished,
            textStyle = TextStyle(
                fontFamily = if (state.language == TypingLanguage.PERSIAN) {
                    ir.hadaf.ui.theme.Vazirmatn
                } else {
                    FontFamily.Monospace
                },
                fontSize = 18.sp,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { vm.finish() }),
            label = { Text(text = stringResource(R.string.action_start)) },
        )

        Spacer(Modifier.height(Spacing.lg))
        if (!state.finished) {
            PrimaryButton(
                text = stringResource(R.string.action_done),
                onClick = { vm.finish() },
                enabled = state.started,
            )
        } else {
            val result = state.result
            if (result != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    StatTile(
                        label = stringResource(R.string.type_wpm),
                        value = result.netWpm.toString(),
                        unit = "wpm",
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = stringResource(R.string.type_accuracy),
                        value = result.accuracyPercent.toString(),
                        unit = "%",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    StatTile(
                        label = stringResource(R.string.type_uncorrected_errors),
                        value = result.uncorrectedErrors.toString(),
                        unit = "",
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = stringResource(R.string.type_corrected_errors),
                        value = result.correctedErrors.toString(),
                        unit = "",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Text(
                    text = stringResource(R.string.results_scientific_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                )
                Spacer(Modifier.height(Spacing.md))
                SecondaryButton(
                    text = stringResource(R.string.action_restart),
                    onClick = {
                        draft = ""
                        vm.restart()
                    },
                )
            }
        }
    }
}
