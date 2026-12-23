package com.sukoon.dhikr.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.Goal
import com.sukoon.dhikr.domain.model.GoalProgressEntry
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.domain.model.SessionRecord

@Entity(tableName = "dhikrs", indices = [Index("categoryId"), Index("isFavorite")])
data class DhikrEntity(
    @PrimaryKey val id: String,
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

@Entity(tableName = "sessions", indices = [Index("startedAtMs"), Index("dhikrId")])
data class SessionEntity(
    @PrimaryKey val id: String,
    val dhikrId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val count: Int,
    val target: Int?,
    val roundsPlanned: Int,
    val roundsCompleted: Int,
)

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val dhikrId: String?,
    val targetCount: Int,
    val periodDays: Int,
    val isActive: Boolean,
    val createdAtMs: Long,
    val reminderHour: Int?,
    val reminderMinute: Int?,
)

@Entity(tableName = "goal_progress", primaryKeys = ["goalId", "epochDay"])
data class GoalProgressEntity(
    val goalId: String,
    val epochDay: Long,
    val count: Int,
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val label: String,
    val hour: Int,
    val minute: Int,
    val daysMask: Int,
    val isEnabled: Boolean,
)

// ————————————————————— mapping —————————————————————

fun DhikrEntity.toDomain() = Dhikr(
    id, arabic, transliteration, translationFa, meaningEn, categoryId,
    recommendedCount, sourceNoteFa, sourceNoteEn, isBuiltIn, isFavorite,
    createdAtMs, updatedAtMs,
)

fun Dhikr.toEntity() = DhikrEntity(
    id, arabic, transliteration, translationFa, meaningEn, categoryId,
    recommendedCount, sourceNoteFa, sourceNoteEn, isBuiltIn, isFavorite,
    createdAtMs, updatedAtMs,
)

fun SessionEntity.toDomain() = SessionRecord(
    id, dhikrId, startedAtMs, endedAtMs, count, target, roundsPlanned, roundsCompleted,
)

fun SessionRecord.toEntity() = SessionEntity(
    id, dhikrId, startedAtMs, endedAtMs, count, target, roundsPlanned, roundsCompleted,
)

fun GoalEntity.toDomain() = Goal(
    id, title, dhikrId, targetCount, periodDays, isActive, createdAtMs, reminderHour, reminderMinute,
)

fun Goal.toEntity() = GoalEntity(
    id, title, dhikrId, targetCount, periodDays, isActive, createdAtMs, reminderHour, reminderMinute,
)

fun GoalProgressEntity.toDomain() = GoalProgressEntry(goalId, epochDay, count)
fun GoalProgressEntry.toEntity() = GoalProgressEntity(goalId, epochDay, count)

fun ReminderEntity.toDomain() = Reminder(id, label, hour, minute, daysMask, isEnabled)
fun Reminder.toEntity() = ReminderEntity(id, label, hour, minute, daysMask, isEnabled)
