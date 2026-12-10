package com.hadaf.domain.psychometrics.composite

import com.hadaf.domain.psychometrics.measurement.StandardScoreScale
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.sqrt

/**
 * One score for five laboratories, and an honest standard error on it.
 *
 * A person who trains VISION and BRAIN wants to know whether "cognitive speed" moved, not five
 * unrelated numbers. The temptation is to average the five scores; the trap is that an average of
 * standard scores is not a standard score, and an average of noisy numbers is noise with better
 * manners.
 *
 * What is done here: composites are defined per ability, membership is explicit and disjoint,
 * weights are equal, and the standard error is propagated from each component's own reliability
 * under an independence assumption that is stated out loud rather than assumed silently.
 *
 * Sources
 * - Weintraub, S., et al. (2013). Cognition assessment using the NIH Toolbox. *Neurology*,
 *   80(11 Suppl 3), S54–S64. The fluid/crystallized split and the M = 100, SD = 15 reporting.
 * - Casaletto, K. B., et al. (2015). Demographically corrected normative standards for the NIH
 *   Toolbox Cognition Battery. *Journal of the International Neuropsychological Society*, 21(5),
 *   378–391. Why a composite needs demographic correction before it means anything clinical —
 *   a correction this offline build does not claim to perform.
 */
object CompositeIndex {

    /** Which laboratories feed which composite. Disjoint on purpose: no ability counted twice. */
    enum class Ability(val label: String, val members: Set<LaboratoryId>) {
        /** Speed of processing and control: vision, executive control, memory, motor output. */
        FLUID("سیال", setOf(LaboratoryId.VISION, LaboratoryId.BRAIN, LaboratoryId.MEMORY, LaboratoryId.TYPE)),

        /** Language and comprehension: the only crystallized-trained surface the app has. */
        LANGUAGE("زبانی", setOf(LaboratoryId.READ))
    }

    /**
     * @param standardScore the component on the M = 100, SD = 15 scale.
     * @param reliability the component's own reliability; 0 removes it from the composite rather
     *   than diluting the average with a number the app cannot stand behind.
     */
    data class Component(
        val laboratory: LaboratoryId,
        val standardScore: Double,
        val reliability: Double
    )

    data class Result(
        val ability: Ability,
        val standardScore: Double?,
        val standardError: Double?,
        val contributors: List<LaboratoryId>,
        val note: String
    ) {
        val interval95: ClosedFloatingPointRange<Double>?
            get() = if (standardScore == null || standardError == null) {
                null
            } else {
                StandardScoreScale.interval95(standardScore, standardError)
            }
    }

    /**
     * @param minReliability a component below this is reported alone rather than pooled; pooling
     *   an unreliable score makes the composite look more precise than any of its parts.
     */
    fun compose(
        components: List<Component>,
        ability: Ability,
        minReliability: Double = 0.60
    ): Result {
        val usable = components.filter {
            it.laboratory in ability.members && it.reliability >= minReliability
        }.distinctBy { it.laboratory }

        if (usable.isEmpty()) {
            return Result(
                ability = ability,
                standardScore = null,
                standardError = null,
                contributors = emptyList(),
                note = "هیچ مؤلفه‌ای به آستانهٔ پایایی نرسیده است؛ ترکیب ساخته نمی‌شود."
            )
        }

        val mean = usable.map { it.standardScore }.average()
        // SEM of a component on the standard-score scale, then combine independent errors:
        // SEM_comp = sqrt(Σ w_i^2 · SEM_i^2) with w_i = 1/n.
        val combinedVariance = usable.sumOf { component ->
            val sem = StandardScoreScale.SD * sqrt((1.0 - component.reliability).coerceIn(0.0, 1.0))
            val weight = 1.0 / usable.size
            weight * weight * sem * sem
        }

        val droppedForReliability = components.any {
            it.laboratory in ability.members && it.reliability < minReliability
        }
        val note = when {
            droppedForReliability ->
                "برخی مؤلفه‌ها زیر آستانهٔ پایایی بودند و کنار گذاشته شدند."
            usable.size == 1 ->
                "ترکیب فقط یک مؤلفه دارد؛ این نمره با همان مؤلفه یکی است، نه بیشتر."
            usable.size < ability.members.size ->
                "همهٔ مؤلفه‌های موجود پایا بودند، اما همهٔ اعضای این توانایی اندازه‌گیری نشده‌اند."
            else -> "خطای استاندارد با فرض استقلال مؤلفه‌ها منتشر می‌شود؛ همبستگی سازه‌ای این فرض را نقض می‌کند."
        }

        return Result(
            ability = ability,
            standardScore = mean,
            standardError = sqrt(combinedVariance),
            contributors = usable.map { it.laboratory },
            note = note
        )
    }

    /** Every ability the app can report, in the order the report shows them. */
    fun composeAll(components: List<Component>, minReliability: Double = 0.60): List<Result> =
        Ability.entries.map { compose(components, it, minReliability) }
}
