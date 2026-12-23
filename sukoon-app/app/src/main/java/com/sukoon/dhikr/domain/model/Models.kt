package com.sukoon.dhikr.domain.model

/**
 * SUKOON domain model. Pure Kotlin — no Android dependencies.
 * Every layer (Room, UI, backup) maps onto these types.
 */

/** A single dhikr entry (built-in or user-created). */
data class Dhikr(
    val id: String,
    val arabic: String,
    val transliteration: String,
    val translationFa: String,
    val meaningEn: String,
    val categoryId: String,
    val recommendedCount: Int?,
    val sourceNoteFa: String,
    val sourceNoteEn: String,
    val isBuiltIn: Boolean,
    val isFavorite: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

data class DhikrCategory(
    val id: String,
    val titleFa: String,
    val titleEn: String,
    val sortOrder: Int,
)

/** One counting session, persisted for history/analytics. */
data class SessionRecord(
    val id: String,
    val dhikrId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val count: Int,
    val target: Int?,
    val roundsPlanned: Int,
    val roundsCompleted: Int,
)

/** Personal goal: count-based, per-dhikr or overall, recurring every [periodDays]. */
data class Goal(
    val id: String,
    val title: String,
    val dhikrId: String?,
    val targetCount: Int,
    val periodDays: Int,
    val isActive: Boolean,
    val createdAtMs: Long,
    val reminderHour: Int?,
    val reminderMinute: Int?,
)

/** Daily progress bucket for a goal. */
data class GoalProgressEntry(
    val goalId: String,
    val epochDay: Long,
    val count: Int,
)

data class Reminder(
    val id: String,
    val label: String,
    val hour: Int,
    val minute: Int,
    /** Bit i (1 shl i) set means weekday i is active. 0 = Sunday … 6 = Saturday. */
    val daysMask: Int,
    val isEnabled: Boolean,
)

/** One completed counting event used for goal and history aggregation. */
data class CountEntry(
    val dhikrId: String,
    val epochDay: Long,
    val count: Int,
)

data class DayTotal(
    val epochDay: Long,
    val count: Int,
    val seconds: Int,
    val sessions: Int,
)

data class DhikrStat(
    val dhikrId: String,
    val totalCount: Int,
    val sessionCount: Int,
    val lastAtMs: Long,
)

/** Counter configuration, settable at any time. */
data class CounterConfig(
    val target: Int? = null,
    val roundsPlanned: Int = 1,
) {
    init {
        require(target == null || target >= 1) { "target must be >= 1 or null" }
        require(roundsPlanned >= 1) { "roundsPlanned must be >= 1" }
    }
}
