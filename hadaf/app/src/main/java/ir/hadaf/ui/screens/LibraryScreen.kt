package ir.hadaf.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.data.db.entity.ScientificReferenceEntity
import ir.hadaf.di.AppContainer
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.EvidenceBadge
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.HadafDivider
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.Fraunces
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.LibraryViewModel

/**
 * The scientific library.
 *
 * Everything on this screen comes from the bundled registry, so it works in airplane mode. A
 * reference shows its verification state honestly: HADAF does not present a bibliographic record as
 * if a maintainer had re-read every source in this build.
 */
@Composable
fun LibraryScreen(container: AppContainer, onOpenExercise: (String) -> Unit) {
    val vm: LibraryViewModel = viewModel(key = "library", factory = LibraryViewModel.Factory(container))
    val references by vm.references.collectAsStateWithLifecycle()
    val colors = HadafTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.science_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.science_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = "Exercises")
        Spacer(Modifier.height(Spacing.sm))
        ExerciseCatalog.all().forEach { info ->
            HadafCard(
                modifier = Modifier.padding(bottom = Spacing.sm),
                onClick = { onOpenExercise(info.id) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = info.nameEn,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = info.laboratory.displayNameEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                    info.claims.minByOrNull { it.level.ordinal }?.let { EvidenceBadge(it.level) }
                }
            }
        }

        Spacer(Modifier.height(Spacing.xl))
        SectionHeader(title = stringResource(R.string.science_reference_count, references.size))
        Spacer(Modifier.height(Spacing.sm))
        references.forEach { reference -> ReferenceCard(reference) }
        Spacer(Modifier.height(Spacing.xxl))
    }
}

@Composable
fun ReferenceCard(reference: ScientificReferenceEntity) {
    val colors = HadafTheme.colors
    HadafCard(modifier = Modifier.padding(bottom = Spacing.sm)) {
        // The serif accent is reserved for a citation: it is the one place where HADAF quotes
        // someone else's words.
        Text(
            text = reference.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Fraunces),
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = "${reference.authors} (${reference.year})",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
        Text(
            text = reference.source,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
        )
        if (!reference.doi.isNullOrBlank()) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "doi:${reference.doi}",
                style = ir.hadaf.ui.theme.LatinInlineStyle,
                color = colors.accentSoft,
            )
        }
        if (!reference.accessNote.isNullOrBlank()) {
            Spacer(Modifier.height(Spacing.xs))
            HadafDivider()
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = reference.accessNote,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
    }
}

/** One exercise, with every claim and every reference behind it. */
@Composable
fun ScienceDetailScreen(exerciseId: String) {
    val info = ExerciseCatalog.byId(exerciseId) ?: return
    val colors = HadafTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = info.nameEn,
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Text(
            text = info.targetAbilityEn,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(Spacing.lg))
        info.claims.forEach { claim ->
            HadafCard(modifier = Modifier.padding(bottom = Spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EvidenceBadge(claim.level)
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        text = claim.claimType.labelEn,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = claim.statementEn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = claim.referenceIds.joinToString(", "),
                    style = ir.hadaf.ui.theme.LatinInlineStyle,
                    color = colors.textTertiary,
                )
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(R.string.science_limitations),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = "Read docs/SCIENTIFIC_LIMITATIONS.md in the project for the full statement. " +
                "In short: HADAF measures task performance. Improvement on a task is not evidence of " +
                "general improvement, and nothing here is a diagnosis.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(Spacing.xxl))
    }
}
