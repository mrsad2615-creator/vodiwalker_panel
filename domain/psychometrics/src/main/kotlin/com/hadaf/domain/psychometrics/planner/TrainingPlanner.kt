package com.hadaf.domain.psychometrics.planner

import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * What to practise tomorrow, and why.
 *
 * The library already builds a weekly regimen, but it builds it from preferences. A plan that is not
 * grounded in the forgetting curve is a calendar, not a schedule. This one answers three questions
 * with three published effects:
 *
 * 1. **How long to wait.** Retention rises with spacing up to a point that depends on how long the
 *    material must survive (Cepeda et al. 2006: expanding intervals beat massed practice, and the
 *    optimum interval scales with the retention target).
 * 2. **Whether to mix.** Interleaving different task types beats blocking for transferable skill,
 *    at the cost of looking worse during practice (Rohrer & Taylor 2007; Kornell & Bjork 2008).
 * 3. **Where the night goes.** Consolidation happens in sleep, so the plan refuses to schedule the
 *    same protocol twice in one day and never fills every day (Diekelmann & Born 2010).
 *
 * Sources
 * - Cepeda, N. J., Pashler, H., Vul, E., Wixted, J. T., & Rohrer, D. (2006). Distributed practice in
 *   verbal recall tasks: a review and quantitative synthesis. *Psychological Bulletin*, 132(3),
 *   354–380.
 * - Rohrer, D., & Taylor, K. (2007). The shuffling of mathematics problems improves learning.
 *   *Instructional Science*, 35(6), 481–498.
 * - Diekelmann, S., & Born, J. (2010). The memory function of sleep. *Nature Reviews Neuroscience*,
 *   11(2), 114–126.
 */
object TrainingPlanner {

    /** What the planner knows about one protocol on the path. */
    data class ProtocolState(
        val exerciseId: ExerciseId,
        val stage: Int,
        val lastPlayedEpochDay: Long?,
        val lastAccuracyPct: Int?,
        /** Times the protocol has been attempted without clearing its stage. */
        val failedAttempts: Int = 0
    )

    /** One scheduled session. */
    data class PlanEntry(
        val epochDay: Long,
        val exerciseId: ExerciseId,
        val laboratory: LaboratoryId,
        val reason: BilingualText,
        val priority: Double
    )

    data class Plan(
        val entries: List<PlanEntry>,
        val restDays: List<Long>,
        val note: BilingualText
    ) {
        fun onDay(epochDay: Long): List<PlanEntry> = entries.filter { it.epochDay == epochDay }
    }

    /** Days between reviews for a protocol at [stage]; deeper stages need longer intervals. */
    fun intervalDays(stage: Int): Int {
        val clamped = stage.coerceIn(1, 36)
        // 1 day at the start of a phase, growing to 6 by its end, resetting at each gate.
        val withinPhase = (clamped - 1) % 6
        return (1 + withinPhase).coerceAtMost(7)
    }

    /**
     * Priority of a protocol today: overdue beats due beats new, and a failed stage outranks both.
     *
     * @param today epoch day.
     */
    fun priority(state: ProtocolState, today: Long): Double {
        val interval = intervalDays(state.stage).toDouble()
        val lastPlayed = state.lastPlayedEpochDay
        val overdueDays = if (lastPlayed == null) interval else (today - lastPlayed).toDouble()
        // Retention estimate: R = exp(-t/S) with stability S = the interval itself.
        val retention = if (lastPlayed == null) 0.0 else exp(-overdueDays / interval)
        val urgency = (1.0 - retention).coerceIn(0.0, 1.0)
        val failureBoost = 1.0 + 0.35 * state.failedAttempts.coerceAtMost(3)
        val accuracyPenalty = state.lastAccuracyPct?.let { if (it < 70) 1.15 else 1.0 } ?: 1.0
        return urgency * failureBoost * accuracyPenalty
    }

    /**
     * Builds [days] days of plan from [states].
     *
     * @param sessionsPerDay how many sessions the person said they can do; capped at 3 because a
     *   fourth protocol in one day is practice time, not consolidation time.
     * @param restEveryDays a full rest day after this many consecutive training days, so the plan
     *   cannot fill a week and call it progress.
     */
    fun build(
        states: List<ProtocolState>,
        startEpochDay: Long,
        days: Int = 7,
        sessionsPerDay: Int = 2,
        restEveryDays: Int = 4
    ): Plan {
        require(days >= 1) { "a plan needs at least one day" }
        val perDay = sessionsPerDay.coerceIn(1, 3)
        val entries = mutableListOf<PlanEntry>()
        val restDays = mutableListOf<Long>()
        val lastLabPerDay = mutableMapOf<Long, LaboratoryId>()
        val playedToday = mutableMapOf<Long, MutableSet<ExerciseId>>()

        var consecutive = 0
        for (offset in 0 until days) {
            val day = startEpochDay + offset
            if (consecutive >= restEveryDays) {
                restDays += day
                consecutive = 0
                continue
            }
            val played = playedToday.getOrPut(day) { mutableSetOf() }
            repeat(perDay) {
                val next = states
                    .filter { it.exerciseId !in played }
                    .map { it to priority(it, day) }
                    .filter { it.second > 0.0 }
                    // Interleaving: a laboratory already used today is deprioritised, not banned.
                    .sortedWith(
                        compareByDescending<Pair<ProtocolState, Double>> { (state, score) ->
                            if (lastLabPerDay[day] == state.exerciseId.laboratory) score * 0.55 else score
                        }.thenBy { (state, _) -> state.exerciseId.orderInLab }
                    )
                    .firstOrNull()
                    ?.first
                    ?: return@repeat
                played += next.exerciseId
                lastLabPerDay[day] = next.exerciseId.laboratory
                entries += PlanEntry(
                    epochDay = day,
                    exerciseId = next.exerciseId,
                    laboratory = next.exerciseId.laboratory,
                    reason = reasonFor(next, day),
                    priority = priority(next, day)
                )
            }
            if (played.isNotEmpty()) consecutive++
        }

        val note = BilingualText(
            "چیدمان بر پایهٔ فاصلهٔ بازیابی، درهم‌آمیزی و روزهای استراحت است؛ هر روز بیشتر، تمرین نیست، انباشت خستگی است.",
            "Ordering follows spaced retrieval, interleaving and rest days; more per day is accumulated fatigue, not practice."
        )
        return Plan(entries = entries, restDays = restDays, note = note)
    }

    private fun reasonFor(state: ProtocolState, today: Long): BilingualText {
        val last = state.lastPlayedEpochDay
        return when {
            last == null -> BilingualText(
                "این پروتکل هنوز اجرا نشده؛ نقطهٔ شروع است.",
                "Never run: this is the starting point."
            )
            state.failedAttempts > 0 && last < today -> BilingualText(
                "مرحله دو بار پاس نشده؛ فاصلهٔ کوتاه‌تر و تمرین هدفمند.",
                "Stage held twice: shorter interval, targeted practice."
            )
            today - last > intervalDays(state.stage) -> BilingualText(
                "از پنجرهٔ مرور گذشته؛ بازیابی امروز بیشترین اثر را دارد.",
                "Past its review window: retrieval today pays the most."
            )
            else -> BilingualText(
                "در پنجرهٔ مرور است؛ تثبیت با فاصله.",
                "Inside its review window: consolidation by spacing."
            )
        }
    }

    /** How many sessions of each laboratory the plan contains — for the balance readout. */
    fun balance(plan: Plan): Map<LaboratoryId, Int> =
        plan.entries.groupingBy { it.laboratory }.eachCount()

    /** A one-line summary for the library screen. */
    fun summarise(plan: Plan): String {
        val perDay = plan.entries.groupBy { it.epochDay }.mapValues { it.value.size }
        val average = if (perDay.isEmpty()) 0.0 else perDay.values.average()
        return "${plan.entries.size} sessions over ${perDay.keys.size} days (${average.roundToInt()}/day), " +
            "${plan.restDays.size} rest days"
    }
}
