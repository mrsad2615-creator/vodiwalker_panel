package com.hadaf.feature.library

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.hadaf.core.database.dao.TrainingPlanWithItemsRelation
import com.hadaf.core.database.entity.Achievement
import com.hadaf.core.database.entity.EvidenceRecord
import com.hadaf.core.database.entity.ScientificReference
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.EvidenceBadgeChip
import com.hadaf.core.designsystem.components.HonestTransferExpectationBanner
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.theme.NexusPalette
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class LibraryPlannerUiState(
    val references: List<ScientificReference> = emptyList(),
    val evidenceRecords: List<EvidenceRecord> = emptyList(),
    val activePlan: TrainingPlanWithItemsRelation? = null,
    val achievements: List<Achievement> = emptyList()
)

@HiltViewModel
class ScientificLibraryViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<LibraryPlannerUiState> = combine(
        repository.observeScientificReferences(),
        repository.observeEvidenceRecords(),
        repository.observeActiveTrainingPlan(),
        repository.observeAchievements()
    ) { refs, ev, plan, ach ->
        LibraryPlannerUiState(
            references = refs,
            evidenceRecords = ev,
            activePlan = plan,
            achievements = ach
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryPlannerUiState()
    )

    fun buildFocusedPlan(focusLab: LaboratoryId, daysPerWeek: Int) {
        viewModelScope.launch {
            repository.saveTrainingPlanWithRestEnforcement(
                goalFocusLab = focusLab,
                requestedDaysPerWeek = daysPerWeek,
                restDayLabel = "FRIDAY"
            )
        }
    }

    fun togglePlanItem(itemId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleTrainingPlanItemCompleted(itemId, completed)
        }
    }
}

@Composable
fun ScientificLibraryAndPlannerScreen(
    viewModel: ScientificLibraryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    var activeTab by remember { mutableIntStateOf(0) } // 0=Evidence, 1=Planner, 2=Milestones

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = BilingualText("کتابخانه علمی، برنامه‌ساز و نقاط عطف", "Scientific Library, Protocol Builder & Milestones").resolve(lang),
            style = NexusTheme.typography.editorialDisplay,
            color = colors.inkPrimary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NexusActionButton(
                text = BilingualText("شواهد علمی", "Evidence").resolve(lang),
                outlined = activeTab != 0,
                accentColor = colors.kineticAccent,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = 0 }
            )
            NexusActionButton(
                text = BilingualText("برنامه‌ساز", "Planner").resolve(lang),
                outlined = activeTab != 1,
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = 1 }
            )
            NexusActionButton(
                text = BilingualText("نقاط عطف", "Milestones").resolve(lang),
                outlined = activeTab != 2,
                accentColor = NexusPalette.LaserMint,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = 2 }
            )
        }

        when (activeTab) {
            0 -> {
                HonestTransferExpectationBanner()

                Text(
                    text = BilingualText("مراجع داوری‌شده علمی (${state.references.size} منبع)", "Peer-Reviewed Bibliography (${state.references.size} Citations)").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                state.references.forEach { ref ->
                    NexusSpecularCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${ref.authors} (${ref.publicationYear})",
                                style = NexusTheme.typography.titleMedium,
                                color = colors.prestigeGold,
                                modifier = Modifier.weight(1f)
                            )
                            EvidenceBadgeChip(tier = ref.evidenceTier)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(ref.title, style = NexusTheme.typography.bodyPrimary, color = colors.inkPrimary)
                        Text(
                            text = "${ref.journal} • DOI: ${ref.doi}" + (ref.pmid?.let { " • PMID: $it" } ?: ""),
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.kineticAccent
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (lang.isRtl) ref.keyFindingFa else ref.keyFindingEn,
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                    }
                }

                Text(
                    text = BilingualText("ثبت ادعاها و سطح شواهد (${state.evidenceRecords.size} رکورد)", "Evidence Claim Register (${state.evidenceRecords.size} Records)").resolve(lang),
                    style = NexusTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                state.evidenceRecords.take(20).forEach { ev ->
                    NexusSpecularCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${ev.exerciseId} • ${ev.transferScope.name}", style = NexusTheme.typography.metricTabularSmall, color = colors.inkMuted, modifier = Modifier.weight(1f))
                            EvidenceBadgeChip(tier = ev.evidenceTier)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (lang.isRtl) ev.outcomeNameFa else ev.outcomeNameEn,
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = if (lang.isRtl) ev.limitationNoteFa else ev.limitationNoteEn,
                            style = NexusTheme.typography.captionLabel,
                            color = colors.inkSecondary
                        )
                    }
                }
            }

            1 -> {
                NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
                    Text(
                        text = BilingualText("طراحی پروتکل با چرخه استراحت الزامی (حداکثر ۶ روز فعال)", "Training Plan Builder (Mandatory Recovery Day Enforced)").resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.prestigeGold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LaboratoryId.entries.forEach { lab ->
                            NexusActionButton(
                                text = lab.code,
                                outlined = true,
                                accentColor = colors.accentForLab(lab),
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.buildFocusedPlan(lab, daysPerWeek = 5) }
                            )
                        }
                    }
                }

                state.activePlan?.let { rel ->
                    NexusSpecularCard(accentBorderOverride = NexusPalette.LaserMint) {
                        Text(
                            text = if (lang.isRtl) rel.plan.titleFa else rel.plan.titleEn,
                            style = NexusTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "${rel.plan.targetDaysPerWeek} days/wk • Recovery Rest: ${rel.plan.restDaysMask.joinToString()}",
                            style = NexusTheme.typography.metricTabularSmall,
                            color = colors.prestigeGold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        rel.items.sortedWith(compareBy({ it.dayOfWeek }, { it.slotOrder })).forEach { item ->
                            val mark = if (item.completedThisCycle) "✓" else "○"
                            NexusSpecularCard(
                                modifier = Modifier.padding(vertical = 3.dp),
                                onClick = { viewModel.togglePlanItem(item.itemId, !item.completedThisCycle) }
                            ) {
                                Text(
                                    text = "$mark Day ${item.dayOfWeek} Slot ${item.slotOrder}: ${item.exerciseId} (${item.targetMinutes} min)",
                                    style = NexusTheme.typography.captionLabel,
                                    color = if (item.completedThisCycle) NexusPalette.LaserMint else colors.inkPrimary
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                state.achievements.forEach { ach ->
                    val unlocked = ach.unlockedAtEpochMs != null
                    NexusSpecularCard(
                        accentBorderOverride = if (unlocked) NexusPalette.ChampagneGold else null
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (lang.isRtl) ach.titleFa else ach.titleEn,
                                style = NexusTheme.typography.titleMedium,
                                color = if (unlocked) NexusPalette.ChampagneGold else colors.inkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (unlocked) "UNLOCKED" else "${(ach.progressRatio * 100).toInt()}%",
                                style = NexusTheme.typography.metricTabularSmall,
                                color = if (unlocked) NexusPalette.LaserMint else colors.inkMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (lang.isRtl) ach.criterionFa else ach.criterionEn,
                            style = NexusTheme.typography.bodyPrimary,
                            color = colors.inkSecondary
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}
