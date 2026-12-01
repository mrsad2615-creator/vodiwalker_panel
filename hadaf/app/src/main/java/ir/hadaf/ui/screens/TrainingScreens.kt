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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.hadaf.R
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.EvidenceBadge
import ir.hadaf.ui.components.HadafCard
import ir.hadaf.ui.components.HadafDivider
import ir.hadaf.ui.components.LaboratoryCard
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SectionHeader
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.theme.laboratoryAccent

/** The training tab: the four laboratories, one card each. */
@Composable
fun TrainingScreen(onOpenLab: (String) -> Unit) {
    val colors = HadafTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.nav_training),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.lg))
        Laboratory.entries.forEach { laboratory ->
            LaboratoryCard(
                laboratory = laboratory,
                title = laboratory.displayNameEn,
                tagline = laboratory.taglineEn,
                sessionCount = 0,
                onClick = { onOpenLab(laboratory.id) },
                modifier = Modifier.padding(bottom = Spacing.md),
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = "Every exercise states what it measures and how strong the evidence is. " +
                "HADAF never promises a general gain.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
    }
}

/** One laboratory: its exercises, each with its evidence level. */
@Composable
fun LabScreen(laboratoryId: String, onOpenExercise: (String) -> Unit, onBack: () -> Unit) {
    val laboratory = Laboratory.fromId(laboratoryId) ?: Laboratory.VISION
    val exercises = ExerciseCatalog.forLaboratory(laboratory)
    val colors = HadafTheme.colors
    val accent = laboratoryAccent(laboratory)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        Text(
            text = laboratory.displayNameEn,
            style = MaterialTheme.typography.headlineLarge,
            color = accent.primary,
        )
        Text(
            text = laboratory.taglineEn,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(Spacing.xl))

        exercises.forEach { info ->
            HadafCard(
                modifier = Modifier.padding(bottom = Spacing.md),
                onClick = { onOpenExercise(info.id) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = info.nameEn,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = info.targetAbilityEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    val strongest = info.claims.minByOrNull { it.level.ordinal }?.level
                    if (strongest != null) EvidenceBadge(strongest)
                }
                Spacer(Modifier.height(Spacing.sm))
                HadafDivider()
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = info.durationMinutesEn,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                )
            }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

/**
 * The instructions screen that precedes every exercise.
 *
 * It shows the target ability, the measured outcomes, and the evidence claims before the user
 * starts. A user is entitled to know what a session will and will not measure before spending time.
 */
@Composable
fun ExerciseIntroScreen(
    exerciseId: String,
    onStart: () -> Unit,
    onBack: () -> Unit,
) {
    val info = ExerciseCatalog.byId(exerciseId)
    val colors = HadafTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
    ) {
        if (info == null) {
            Text(text = "Unknown exercise: $exerciseId", color = colors.error)
            return@Column
        }
        val accent = laboratoryAccent(info.laboratory)
        Text(
            text = info.nameEn,
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Text(
            text = info.targetAbilityEn,
            style = MaterialTheme.typography.bodyMedium,
            color = accent.primary,
        )

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.session_instructions))
        Spacer(Modifier.height(Spacing.sm))
        info.instructionsEn.forEach { line ->
            Row(modifier = Modifier.padding(vertical = 2.dp)) {
                Text(text = "•", color = accent.primary)
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = "What this measures")
        Spacer(Modifier.height(Spacing.sm))
        info.measuredOutcomesEn.forEach { outcome ->
            Text(
                text = "· $outcome",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(title = stringResource(R.string.science_evidence_level))
        Spacer(Modifier.height(Spacing.sm))
        info.claims.forEach { claim ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.xs),
                verticalAlignment = Alignment.Top,
            ) {
                EvidenceBadge(claim.level)
                Spacer(Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = claim.statementEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = claim.claimType.labelEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.xl))
        PrimaryButton(text = stringResource(R.string.action_start), onClick = onStart)
    }
}
