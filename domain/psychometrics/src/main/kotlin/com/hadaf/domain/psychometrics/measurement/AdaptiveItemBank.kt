package com.hadaf.domain.psychometrics.measurement

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The runtime side of adaptive testing: which item next, when to stop, and why.
 *
 * The engine already knows how to score a session; this decides what the session is made of. Three
 * constraints have to hold at once, and each one exists because of a failure mode:
 *
 * 1. **Information.** Pick the unused item with the highest Fisher information at the current
 *    estimate — the item the person has roughly even odds on.
 * 2. **Exposure.** An item cannot be the answer every time, or its content becomes known and its
 *    difficulty stops being a property of the item. Items are capped at a share of the sessions.
 * 3. **Content.** A bank can drift into measuring one narrow skill if information is the only rule.
 *    A per-family quota keeps the session balanced.
 *
 * Stopping is a standard error, not a timer: the session ends when the estimate is precise enough
 * (SE ≤ [targetSe]) or when the item cap is reached, whichever comes first.
 *
 * Sources
 * - Chen, Ankenmann & Spray (2003), *Applied Psychological Measurement*, 27(4), 256–272: exposure
 *   control and its effect on ability estimation.
 * - Sympson & Hetter (1985) for the conditional exposure rule this implements in a simplified,
 *   deterministic form.
 * - Kingsbury & Zara (1989), *Applied Psychological Measurement*, 13(1), 79–92: content balancing
 *   in adaptive tests.
 */
class AdaptiveItemBank(
    items: List<BankItem>,
    private val model: IrtModel = IrtModel.TWO_PL,
    private val exposureCap: Double = 0.25,
    private val familyShareFloor: Int = 1
) {
    /** An item plus the bookkeeping an adaptive session needs. */
    data class BankItem(
        val item: IrtItem,
        val family: String,
        var administrations: Int = 0
    )

    data class Session(
        val administered: List<String>,
        val estimate: AbilityEstimate?,
        val stopReason: StopReason,
        val contentBalance: Map<String, Int>
    )

    enum class StopReason { TARGET_REACHED, ITEM_CAP, BANK_EXHAUSTED }

    data class Settings(
        val maxItems: Int = 20,
        val targetSe: Double = 0.30,
        val minItems: Int = 5
    )

    private val families: List<String> = items.map { it.family }.distinct()
    private var sessions = 0

    /** Items in a stable order, with exposure computed against the number of sessions so far. */
    private val pool: List<BankItem> = items

    fun exposure(item: BankItem): Double =
        if (sessions == 0) 0.0 else item.administrations.toDouble() / sessions

    /**
     * Runs a whole adaptive session using [respond], which returns `true` for a correct answer.
     * The estimator is the same EAP pass the fixed-form session uses, so the two are comparable.
     */
    fun run(respond: (IrtItem) -> Boolean, settings: Settings = Settings()): Session {
        val administered = mutableListOf<IrtResponse>()
        val familyCount = mutableMapOf<String, Int>()
        var estimate: AbilityEstimate? = null
        sessions++

        while (true) {
            if (administered.size >= settings.maxItems) {
                return Session(administered.map { it.itemId }, estimate, StopReason.ITEM_CAP, familyCount)
            }
            if (administered.size >= settings.minItems && estimate != null && estimate.standardError <= settings.targetSe) {
                return Session(administered.map { it.itemId }, estimate, StopReason.TARGET_REACHED, familyCount)
            }
            val next = selectNext(administered.map { it.itemId }.toSet(), estimate, familyCount)
                ?: return Session(administered.map { it.itemId }, estimate, StopReason.BANK_EXHAUSTED, familyCount)
            next.administrations++
            familyCount[next.family] = (familyCount[next.family] ?: 0) + 1
            val correct = respond(next.item)
            administered += IrtResponse(next.item.id, correct)
            estimate = EapAbilityEstimator().estimate(administered, pool.associate { it.item.id to it.item }, model)
        }
    }

    /**
     * The next item: highest information among unused items that are under the exposure cap, with a
     * family that has not yet met its quota pushed ahead of its information rank.
     */
    fun selectNext(
        used: Set<String>,
        estimate: AbilityEstimate?,
        familyCount: Map<String, Int>
    ): BankItem? {
        val theta = estimate?.theta ?: 0.0
        val candidates = pool.filter { it.item.id !in used }
        if (candidates.isEmpty()) return null
        val underCap = candidates.filter { shouldExpose(it) }
        val usable = if (underCap.isEmpty()) candidates else underCap

        val ranked = usable.sortedWith(
            compareByDescending<BankItem> { familyPriority(it, familyCount) }
                .thenByDescending { IrtMath.information(it.item, theta, model) }
                .thenBy { it.item.id }
        )
        return ranked.firstOrNull()
    }

    /** Whether an item may be shown; the cap relaxes when the bank would otherwise run dry. */
    fun shouldExpose(item: BankItem): Boolean {
        if (sessions == 0) return true
        val neverShown = pool.count { it.administrations == 0 }
        // A nearly exhausted bank cannot afford exposure control: repetition beats a session that
        // cannot finish. The trade is stated rather than hidden.
        if (neverShown <= 2) return true
        return exposure(item) < exposureCap
    }

    private fun familyPriority(item: BankItem, familyCount: Map<String, Int>): Int {
        val seen = familyCount[item.family] ?: 0
        return if (seen < familyShareFloor) 1 else 0
    }

    /** Information the bank would gain by showing this item at the current estimate. */
    fun marginalInformation(item: BankItem, estimate: AbilityEstimate): Double =
        IrtMath.information(item.item, estimate.theta, model)

    /**
     * The standard error the session would end at if it stopped now — the stopping rule, exposed so
     * the interface can show "two more items and the estimate is precise enough".
     */
    fun projectedStandardError(administered: List<IrtResponse>, estimate: AbilityEstimate, extraItems: Int): Double {
        val items = administered.mapNotNull { response -> pool.firstOrNull { it.item.id == response.itemId } }
        val usedIds = administered.map { it.itemId }.toSet()
        val addition = pool.filter { it.item.id !in usedIds }
            .sortedByDescending { IrtMath.information(it.item, estimate.theta, model) }
            .take(extraItems.toInt().coerceAtLeast(0))
        val info = IrtMath.testInformation(items.map { it.item }, estimate.theta, model) +
            addition.sumOf { IrtMath.information(it.item, estimate.theta, model) }
        return if (info <= 0.0) 4.0 else 1.0 / sqrt(info)
    }

    /** Content balance check: no family may exceed half the administered items (Kingsbury & Zara). */
    fun isBalanced(familyCount: Map<String, Int>): Boolean {
        val total = familyCount.values.sum()
        if (total == 0) return true
        return familyCount.values.all { it.toDouble() / total <= 0.5 || families.size == 1 }
    }

    /** How far the pool's difficulties spread — a bank that is too narrow adapts poorly. */
    fun spread(): Double {
        if (pool.isEmpty()) return 0.0
        val difficulties = pool.map { it.item.difficulty }
        return difficulties.max() - difficulties.min()
    }

    /** Ceiling check: an adaptive bank cannot measure above its hardest item by much. */
    fun coverage(theta: Double): Double {
        if (pool.isEmpty()) return 0.0
        val nearest = pool.minOf { abs(it.item.difficulty - theta) }
        return (1.0 - nearest / 3.0).coerceIn(0.0, 1.0)
    }
}
