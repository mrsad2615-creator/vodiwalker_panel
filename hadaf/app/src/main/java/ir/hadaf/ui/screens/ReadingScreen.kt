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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.OutlinedTextFieldCompat
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.components.StatTile
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.ReadingPhase
import ir.hadaf.ui.vm.ReadingViewModel

/**
 * The READ laboratory screen.
 *
 * The reading surface is deliberately plain: a single column, a generous line height, no cards, no
 * background image. Anything that competes with the text would change the measured rate.
 */
@Composable
fun ReadingScreen(
    container: AppContainer,
    contentId: String,
    languageTag: String,
    onFinished: (String) -> Unit,
    onExit: () -> Unit,
) {
    val vm: ReadingViewModel = viewModel(
        key = "reading-$contentId-$languageTag",
        factory = ReadingViewModel.Factory(container, contentId, languageTag),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors
    var recall by remember { mutableStateOf("") }

    LaunchedEffect(state.savedSessionUid) {
        state.savedSessionUid?.let(onFinished)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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

        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (state.phase) {
                ReadingPhase.LOADING -> Text(
                    text = stringResource(R.string.state_loading),
                    color = colors.textSecondary,
                )

                ReadingPhase.INTRO -> {
                    HadafCard {
                        Text(
                            text = stringResource(R.string.read_speed_comprehension_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            text = "Level ${state.difficulty} · ${state.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    PrimaryButton(
                        text = stringResource(R.string.action_start),
                        onClick = { vm.beginReading() },
                    )
                }

                ReadingPhase.READING -> {
                    Text(
                        text = state.body,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 32.sp),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                    PrimaryButton(
                        text = stringResource(R.string.action_done),
                        onClick = { vm.openQuestions() },
                    )
                }

                ReadingPhase.QUESTIONS -> {
                    state.questions.forEach { question ->
                        Text(
                            text = question.prompt,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        question.options.forEachIndexed { optionIndex, option ->
                            val chosen = state.answers[question.index] == optionIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .background(
                                        if (chosen) colors.accent.copy(alpha = 0.16f) else colors.surface,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { vm.answer(question.index, optionIndex) }
                                    .padding(Spacing.md),
                            ) {
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.lg))
                    }
                    OutlinedTextFieldCompat(
                        value = recall,
                        onValueChange = {
                            recall = it
                            vm.setRecall(it)
                        },
                        label = stringResource(R.string.read_recall),
                    )
                    Spacer(Modifier.height(Spacing.lg))
                    PrimaryButton(
                        text = stringResource(R.string.action_done),
                        onClick = { vm.submitAnswers() },
                        enabled = state.answers.size == state.questions.size,
                    )
                }

                ReadingPhase.RESULT -> {
                    val result = state.result
                    if (result != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            StatTile(
                                label = stringResource(R.string.read_speed),
                                value = result.speedWpm.toString(),
                                unit = "wpm",
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = stringResource(R.string.read_comprehension),
                                value = result.comprehensionPercent.toString(),
                                unit = "%",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        StatTile(
                            label = stringResource(R.string.read_speed) + " × " +
                                stringResource(R.string.read_comprehension),
                            value = result.alignedReadingIndex.toString(),
                            unit = "",
                            modifier = Modifier.fillMaxWidth(),
                            caption = stringResource(R.string.results_scientific_note),
                        )
                        Spacer(Modifier.height(Spacing.md))
                        SecondaryButton(
                            text = stringResource(R.string.action_done),
                            onClick = onExit,
                        )
                    }
                }

                ReadingPhase.ERROR -> Text(
                    text = state.errorMessage ?: stringResource(R.string.state_error_body),
                    color = colors.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
