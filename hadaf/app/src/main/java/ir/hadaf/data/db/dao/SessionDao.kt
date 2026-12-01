package ir.hadaf.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import ir.hadaf.data.db.entity.ExerciseSessionEntity
import ir.hadaf.data.db.entity.SessionMetricEntity
import ir.hadaf.data.db.entity.TrialEventEntity
import kotlinx.coroutines.flow.Flow

/**
 * Access to sessions, raw trials, and metrics.
 *
 * There is deliberately no update or delete query for [TrialEventEntity]. Raw trials are
 * append-only. The only delete path is the cascade from a session that the user explicitly removes,
 * and even that is offered as "delete this session" with a confirmation.
 */
@Dao
interface SessionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: ExerciseSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrials(trials: List<TrialEventEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMetrics(metrics: List<SessionMetricEntity>)

    /**
     * Writes a whole session in one transaction.
     *
     * A crash in the middle of a write must not leave a session with half of its trials: the
     * metrics would then disagree with the raw data. Room rolls the whole write back on any
     * exception.
     */
    @Transaction
    suspend fun recordSession(
        session: ExerciseSessionEntity,
        trials: List<TrialEventEntity>,
        metrics: List<SessionMetricEntity>,
    ): Long {
        val sessionId = insertSession(session)
        insertTrials(trials.map { it.copy(sessionId = sessionId) })
        insertMetrics(metrics.map { it.copy(sessionId = sessionId) })
        return sessionId
    }

    @Query("SELECT * FROM exercise_session ORDER BY started_at DESC LIMIT :limit")
    fun recentSessions(limit: Int): Flow<List<ExerciseSessionEntity>>

    @Query(
        "SELECT * FROM exercise_session WHERE exercise_id = :exerciseId " +
            "ORDER BY started_at DESC LIMIT :limit",
    )
    fun sessionsForExercise(exerciseId: String, limit: Int): Flow<List<ExerciseSessionEntity>>

    @Query(
        "SELECT * FROM exercise_session WHERE exercise_id = :exerciseId " +
            "ORDER BY started_at DESC LIMIT :limit",
    )
    suspend fun sessionsForExerciseOnce(exerciseId: String, limit: Int): List<ExerciseSessionEntity>

    @Query("SELECT * FROM exercise_session WHERE session_uid = :uid LIMIT 1")
    suspend fun sessionByUid(uid: String): ExerciseSessionEntity?

    @Query("SELECT * FROM trial_event WHERE session_id = :sessionId ORDER BY trial_index ASC")
    suspend fun trialsForSession(sessionId: Long): List<TrialEventEntity>

    @Query("SELECT * FROM session_metric WHERE session_id = :sessionId")
    suspend fun metricsForSession(sessionId: Long): List<SessionMetricEntity>

    @Query(
        "SELECT * FROM session_metric WHERE metric_id = :metricId " +
            "ORDER BY session_id DESC LIMIT 1",
    )
    suspend fun latestMetric(metricId: String): SessionMetricEntity?

    @Query("SELECT COUNT(*) FROM exercise_session")
    fun sessionCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM exercise_session WHERE started_at >= :sinceEpochMillis")
    suspend fun sessionCountSince(sinceEpochMillis: Long): Int

    @Query("SELECT COUNT(*) FROM exercise_session WHERE started_at >= :since")
    fun sessionCountSinceFlow(since: Long): Flow<Int>

    @Query("SELECT SUM(duration_millis) FROM exercise_session WHERE started_at >= :since")
    suspend fun totalDurationSince(since: Long): Long?

    @Query("SELECT MAX(started_at) FROM exercise_session")
    fun lastSessionAt(): Flow<Long?>

    @Query("DELETE FROM exercise_session WHERE session_id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM exercise_session")
    suspend fun deleteAllSessions()

    @Query("SELECT COUNT(*) FROM trial_event")
    suspend fun trialCount(): Int

    // ---------------------------------------------------------------- backup export

    @Query("SELECT * FROM exercise_session ORDER BY started_at ASC")
    suspend fun allSessionsOnce(): List<ExerciseSessionEntity>

    @Query("SELECT * FROM trial_event ORDER BY session_id ASC, trial_index ASC")
    suspend fun allTrialsOnce(): List<TrialEventEntity>

    @Query("SELECT * FROM session_metric ORDER BY session_id ASC")
    suspend fun allMetricsOnce(): List<SessionMetricEntity>

    @Query("SELECT session_uid FROM exercise_session")
    suspend fun allSessionUidsOnce(): List<String>

    @Query("SELECT rowId FROM exercise_definition WHERE exercise_id = :exerciseId LIMIT 1")
    suspend fun definitionRowFor(exerciseId: String): Long?
}
