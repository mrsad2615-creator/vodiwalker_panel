package ir.hadaf.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A baseline measurement. One row per exercise, replaceable only by an explicit user action. */
@Entity(
    tableName = "baseline_record",
    indices = [Index(value = ["exercise_id"], unique = true)],
)
data class BaselineRecordEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "baseline_id") val baselineId: Long = 0,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "session_uid") val sessionUid: String,
    @ColumnInfo(name = "difficulty") val difficulty: Int,
    @ColumnInfo(name = "metric_id") val metricId: String,
    @ColumnInfo(name = "value") val value: Double,
    @ColumnInfo(name = "sample_count") val sampleCount: Int,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
    @ColumnInfo(name = "skipped") val skipped: Boolean = false,
)

/** An assessment run: baseline, independent, or retention. */
@Entity(tableName = "assessment")
data class AssessmentEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "assessment_id") val assessmentId: Long = 0,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
    @ColumnInfo(name = "completed") val completed: Boolean,
    @ColumnInfo(name = "note") val note: String?,
)

/** One exercise measurement inside an assessment. */
@Entity(
    tableName = "assessment_result",
    indices = [Index(value = ["assessment_id"])],
    foreignKeys = [
        ForeignKey(
            entity = AssessmentEntity::class,
            parentColumns = ["assessment_id"],
            childColumns = ["assessment_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AssessmentResultEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "result_id") val resultId: Long = 0,
    @ColumnInfo(name = "assessment_id") val assessmentId: Long,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "session_uid") val sessionUid: String,
    @ColumnInfo(name = "metric_id") val metricId: String,
    @ColumnInfo(name = "value") val value: Double,
    @ColumnInfo(name = "sample_count") val sampleCount: Int,
    @ColumnInfo(name = "alternate_set") val alternateSet: Boolean,
)

/** A stored adaptive decision, including the rule that fired. */
@Entity(tableName = "adaptation_decision")
data class AdaptationDecisionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "decision_id") val decisionId: Long = 0,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "from_level") val fromLevel: Int,
    @ColumnInfo(name = "to_level") val toLevel: Int,
    @ColumnInfo(name = "rule_id") val ruleId: String,
    @ColumnInfo(name = "reason") val reason: String,
    @ColumnInfo(name = "confidence") val confidence: String,
    @ColumnInfo(name = "explanation_en") val explanationEn: String,
    @ColumnInfo(name = "explanation_fa") val explanationFa: String,
    @ColumnInfo(name = "rest_suggested") val restSuggested: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** Null while the user has not answered. Never assumed to be accepted. */
    @ColumnInfo(name = "user_response") val userResponse: String?,
    @ColumnInfo(name = "responded_at") val respondedAt: Long?,
)

/** A training plan over a fixed period. */
@Entity(tableName = "training_plan")
data class TrainingPlanEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "plan_id") val planId: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "starts_on") val startsOn: Long,
    @ColumnInfo(name = "ends_on") val endsOn: Long,
    @ColumnInfo(name = "weekly_target") val weeklyTarget: Int,
    @ColumnInfo(name = "goal_en") val goalEn: String,
    @ColumnInfo(name = "goal_fa") val goalFa: String,
    @ColumnInfo(name = "active") val active: Boolean,
)

/** One item of a training plan. */
@Entity(
    tableName = "training_plan_item",
    indices = [Index(value = ["plan_id"])],
    foreignKeys = [
        ForeignKey(
            entity = TrainingPlanEntity::class,
            parentColumns = ["plan_id"],
            childColumns = ["plan_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrainingPlanItemEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "item_id") val itemId: Long = 0,
    @ColumnInfo(name = "plan_id") val planId: Long,
    @ColumnInfo(name = "day_of_week") val dayOfWeek: Int,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "target_level") val targetLevel: Int,
    @ColumnInfo(name = "order_in_day") val orderInDay: Int,
    @ColumnInfo(name = "reason_en") val reasonEn: String,
    @ColumnInfo(name = "reason_fa") val reasonFa: String,
    @ColumnInfo(name = "done") val done: Boolean,
)

/**
 * An achievement.
 *
 * Every achievement is derived from stored activity. There is no "check-in" achievement that fires
 * without a session behind it, because a badge that costs nothing tells the user nothing.
 */
@Entity(
    tableName = "achievement",
    indices = [Index(value = ["achievement_key"], unique = true)],
)
data class AchievementEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "achievement_id") val achievementId: Long = 0,
    @ColumnInfo(name = "achievement_key") val achievementKey: String,
    @ColumnInfo(name = "unlocked_at") val unlockedAt: Long?,
    @ColumnInfo(name = "progress") val progress: Int,
    @ColumnInfo(name = "target") val target: Int,
)

/** A single preference row, keyed by name. Used for settings that the profile does not hold. */
@Entity(tableName = "user_preference")
data class UserPreferenceEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** Metadata about the last backup, so that a restore preview can warn about a stale file. */
@Entity(tableName = "backup_metadata")
data class BackupMetadataEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "backup_id") val backupId: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int,
    @ColumnInfo(name = "app_version") val appVersion: String,
    @ColumnInfo(name = "session_count") val sessionCount: Int,
    @ColumnInfo(name = "trial_count") val trialCount: Int,
    @ColumnInfo(name = "content_checksum") val contentChecksum: String,
    @ColumnInfo(name = "restored_at") val restoredAt: Long?,
)
