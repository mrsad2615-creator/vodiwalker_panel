package ir.hadaf.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The local user profile.
 *
 * HADAF has no account and no server. There is exactly one row, with [id] = 1. The profile holds
 * preferences that shape training, not personal identity: HADAF does not ask for a name, an email
 * address, or a date of birth.
 */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "display_name") val displayName: String = "",
    @ColumnInfo(name = "language_tag") val languageTag: String = "fa",
    @ColumnInfo(name = "theme_mode") val themeMode: String = "dark",
    @ColumnInfo(name = "weekly_goal") val weeklyGoal: Int = 4,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * An exercise definition, versioned.
 *
 * The catalog ships with the application, but it is mirrored into the database so that a session
 * recorded years ago still names the exercise and the protocol version that produced it. When the
 * protocol changes, a new row is written with a higher [version]; old rows are never edited.
 */
@Entity(
    tableName = "exercise_definition",
    indices = [Index(value = ["exercise_id", "version"], unique = true)],
)
data class ExerciseDefinitionEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "laboratory") val laboratory: String,
    @ColumnInfo(name = "name_en") val nameEn: String,
    @ColumnInfo(name = "name_fa") val nameFa: String,
    @ColumnInfo(name = "version") val version: Int,
    @ColumnInfo(name = "protocol_hash") val protocolHash: String,
    @ColumnInfo(name = "min_level") val minLevel: Int,
    @ColumnInfo(name = "max_level") val maxLevel: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/**
 * A session header.
 *
 * [seed] makes the stimulus order reproducible. [completion] records how the session ended, so an
 * abandoned session is never counted as a failed attempt at a higher level.
 */
@Entity(
    tableName = "exercise_session",
    indices = [
        Index(value = ["exercise_id", "started_at"]),
        Index(value = ["session_uid"], unique = true),
    ],
    foreignKeys = [
        ForeignKey(
            entity = ExerciseDefinitionEntity::class,
            parentColumns = ["rowId"],
            childColumns = ["definition_row_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ExerciseSessionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "session_id") val sessionId: Long = 0,
    /** A stable identifier that survives a backup and restore cycle. */
    @ColumnInfo(name = "session_uid") val sessionUid: String,
    @ColumnInfo(name = "definition_row_id") val definitionRowId: Long,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "laboratory") val laboratory: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "difficulty") val difficulty: Int,
    @ColumnInfo(name = "seed") val seed: Long,
    @ColumnInfo(name = "planned_trials") val plannedTrials: Int,
    @ColumnInfo(name = "completion") val completion: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "finished_at") val finishedAt: Long,
    @ColumnInfo(name = "duration_millis") val durationMillis: Long,
    @ColumnInfo(name = "app_version") val appVersion: String,
    @ColumnInfo(name = "device_refresh_hz") val deviceRefreshHz: Float,
    @ColumnInfo(name = "alternate_set") val alternateSet: Boolean = false,
)

/**
 * One raw trial. Append-only.
 *
 * There is no update query for this table anywhere in the code base, and the DAO exposes no
 * `@Update`. Raw events are the ground truth: a metric that disagrees with them is a bug in the
 * metric, not a reason to edit the event.
 */
@Entity(
    tableName = "trial_event",
    indices = [
        Index(value = ["session_id", "trial_index"], unique = true),
        Index(value = ["session_id"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = ExerciseSessionEntity::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrialEventEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "event_id") val eventId: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "trial_index") val trialIndex: Int,
    @ColumnInfo(name = "condition") val condition: String,
    @ColumnInfo(name = "difficulty") val difficulty: Int,
    @ColumnInfo(name = "stimulus_micros") val stimulusMicros: Long,
    @ColumnInfo(name = "response_micros") val responseMicros: Long,
    @ColumnInfo(name = "outcome") val outcome: String,
    @ColumnInfo(name = "valid") val valid: Boolean,
    @ColumnInfo(name = "exclusion_reason") val exclusionReason: String?,
    @ColumnInfo(name = "target_present") val targetPresent: Boolean?,
    @ColumnInfo(name = "selected") val selected: Boolean?,
    @ColumnInfo(name = "set_size") val setSize: Int?,
    @ColumnInfo(name = "error_type") val errorType: String?,
    @ColumnInfo(name = "payload") val payload: String?,
)

/**
 * One computed metric of one session.
 *
 * Metrics are stored so that the history screens do not recompute thousands of trials. They are
 * always reproducible from [TrialEventEntity]: a screen offers "recalculate" and the value must not
 * change. [sampleCount] is stored with the value for the same reason it is computed with it.
 */
@Entity(
    tableName = "session_metric",
    indices = [Index(value = ["session_id", "metric_id"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = ExerciseSessionEntity::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SessionMetricEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "metric_row_id") val metricRowId: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "metric_id") val metricId: String,
    @ColumnInfo(name = "value") val value: Double,
    @ColumnInfo(name = "unit") val unit: String,
    @ColumnInfo(name = "sample_count") val sampleCount: Int,
)
