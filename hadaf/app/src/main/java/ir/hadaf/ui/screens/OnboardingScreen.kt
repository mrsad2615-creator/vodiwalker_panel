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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.hadaf.R
import ir.hadaf.ui.components.NexusCoreMark
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/**
 * Onboarding.
 *
 * Three pages: what HADAF is, what it measures and does not measure, and the optional baseline. The
 * language and theme choice is on the first page, because a user who cannot read the language cannot
 * finish the flow.
 *
  * The baseline can be skipped. When it is skipped, no value is invented: the assessment screens then
 * show "no baseline recorded" instead of a zero.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    onStartBaseline: () -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSkipBaseline: () -> Unit,
    languageTag: String,
    themeMode: ThemeMode,
) {
    val colors = HadafTheme.colors
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(Spacing.lg),
    ) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NexusCoreMark(size = 96.dp)
                Spacer(Modifier.height(Spacing.xl))
                when (page) {
                    0 -> {
                        Text(
                            text = stringResource(R.string.onboarding_welcome_title),
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(R.string.onboarding_welcome_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.xl))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            LanguageChip(
                                label = stringResource(R.string.language_persian),
                                selected = languageTag == "fa",
                                onClick = { onSetLanguage("fa") },
                            )
                            LanguageChip(
                                label = stringResource(R.string.language_english),
                                selected = languageTag == "en",
                                onClick = { onSetLanguage("en") },
                            )
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            LanguageChip(
                                label = stringResource(R.string.theme_dark),
                                selected = themeMode == ThemeMode.DARK,
                                onClick = { onSetTheme(ThemeMode.DARK) },
                            )
                            LanguageChip(
                                label = stringResource(R.string.theme_light),
                                selected = themeMode == ThemeMode.LIGHT,
                                onClick = { onSetTheme(ThemeMode.LIGHT) },
                            )
                        }
                    }

                    1 -> {
                        Text(
                            text = stringResource(R.string.onboarding_science_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(R.string.onboarding_science_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }

                    else -> {
                        Text(
                            text = stringResource(R.string.onboarding_baseline_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(R.string.onboarding_baseline_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.xl))
                        PrimaryButton(
                            text = stringResource(R.string.onboarding_start_baseline),
                            onClick = onStartBaseline,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        SecondaryButton(
                            text = stringResource(R.string.onboarding_skip_baseline),
                            onClick = {
                                onSkipBaseline()
                                onFinish()
                            },
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            repeat(3) { index ->
                val active = index == pager.currentPage
                Column(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(4.dp)
                        .fillMaxWidth(if (active) 0.12f else 0.06f)
                        .background(
                            if (active) colors.accent else colors.border,
                            RoundedCornerShape(2.dp),
                        ),
                ) {}
            }
        }
        Spacer(Modifier.height(Spacing.md))
        if (pager.currentPage < 2) {
            PrimaryButton(
                text = stringResource(R.string.onboarding_continue),
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            )
        }
    }
}

@Composable
private fun LanguageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = HadafTheme.colors
    Row(
        modifier = Modifier
            .height(48.dp)
            .background(
                if (selected) colors.accent.copy(alpha = 0.18f) else colors.surface,
                RoundedCornerShape(12.dp),
            )
            .clickable { onClick() }
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.accentSoft else colors.textSecondary,
        )
    }
}
