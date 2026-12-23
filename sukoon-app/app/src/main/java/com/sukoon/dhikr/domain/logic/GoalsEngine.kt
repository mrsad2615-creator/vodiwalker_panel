package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.CountEntry
import com.sukoon.dhikr.domain.model.Goal

/**
 * Goal progress evaluation. Pure functions over count entries.
 * A goal covers a rolling window of [Goal.periodDays] ending on the current
 * local day (inclusive): daily goals cover today, 7-day goals cover the last
 * seven local days including today.
 */
object GoalsEngine {

    data class GoalState(
        val goal: Goal,
        val currentCount: Int,
        val isCompleted: Boolean,
    ) {
        val progress: Float
            get() = if (goal.targetCount <= 0) 0f
            else (currentCount.toFloat() / goal.targetCount).coerceIn(0f, 1f)
    }

    fun evaluate(
        goals: List<Goal>,
        entries: List<CountEntry>,
        todayEpochDay: Long,
    ): List<GoalState> {
        return goals.map { goal ->
            val windowStart = todayEpochDay - (goal.periodDays - 1).coerceAtLeast(0)
            val count = entries
                .filter { it.epochDay in windowStart..todayEpochDay }
                .filter { goal.dhikrId == null || it.dhikrId == goal.dhikrId }
                .sumOf { it.count }
            GoalState(goal, count, count >= goal.targetCount)
        }
    }

    fun activeStates(
        goals: List<Goal>,
        entries: List<CountEntry>,
        todayEpochDay: Long,
    ): List<GoalState> = evaluate(goals.filter { it.isActive }, entries, todayEpochDay)

    /** True when [state] flipped to completed on [todayEpochDay] (for notifications). */
    fun justCompleted(before: GoalState, after: GoalState): Boolean =
        !before.isCompleted && after.isCompleted
}
