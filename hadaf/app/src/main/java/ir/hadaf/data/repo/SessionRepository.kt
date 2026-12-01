package ir.hadaf.data.repo

import ir.hadaf.core.time.MonotonicClock
import ir.hadaf.data.db.HadafDatabase
import ir.hadaf.data.db.entity.ExerciseDefinitionEntity
import ir.hadaf.data.db.entity.ExerciseSessionEntity
import ir.hadaf.data.db.entity.SessionMetricEntity
import ir.hadaf.data.db.entity.TrialEventEntity
import ir.hadaf.domain.metrics.ComputedMetric
import ir.hadaf.domain.metrics.SessionMetricsCalculator
import ir.hadaf.domain.model.SessionCompletion
import ir.hadaf.domain.model.SessionKind
import ir.hadaf.exercise.runtime.SessionRun
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.science.protocolHash
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** A saved session with its metrics, for the results screen. */
data class SavedSession(
    val sessionUid: String,
    val exerciseId: String,
    val laboratory: String,
    val difficulty: Int,
    val completion: SessionCompletion,
    val kind: SessionKind,
    val startedAtEpochMillis: Long,
    val durationMillis: Long,
    val metrics: List<ComputedMetric>,
    val trialCount: Int,
    val excludedCount: Int,
)

/**
 * Writes and reads sessions.
 *
 * The repository is the only place that knows how a [SessionRun] becomes database rows. The
 * ViewModel calls [save], and the save is one transaction: a crash cannot leave a session with
 * metrics that disagree with its trials.
 */
class SessionRepository(
    private val database: HadafDatabase,
    private val clock: MonotonicClock,
    private val appVersion: String,
    private val refreshHz: Float,
    private val nowEpochMillis: () -> Long,
) {
    private val sessionDao get() = database.sessionDao()

    /**
     * Saves a finished run.
     *
     * The metrics are recomputed here from the raw events. Recomputing instead of trusting the
     * engine means a defect in the engine cannot hide inside a stored number.
     */
    suspend fun save(
        run: SessionRun,
        kind: SessionKind = SessionKind.TRAINING,
        alternateSet: Boolean = false,
    ): SavedSession {
        val definitionRow = definitionRowFor(run)
        val metrics = SessionMetricsCalculator.calculate(run)
        val uid = UUID.randomUUID().toString()
        val startedAt = nowEpochMillis()

        val sessionEntity = ExerciseSessionEntity(
            sessionUid = uid,
            definitionRowId = definitionRow,
            exerciseId = run.exerciseId,
            laboratory = run.laboratory.id,
            kind = kind.name,
            difficulty = run.difficulty,
            seed = run.seed,
            plannedTrials = run.plannedTrials,
            completion = run.completion.name,
            startedAt = startedAt,
            finishedAt = startedAt + run.activeDurationMillis,
            durationMillis = run.activeDurationMillis,
            appVersion = appVersion,
            deviceRefreshHz = refreshHz,
            alternateSet = alternateSet,
        )

        val trials = run.events.map { event ->
            TrialEventEntity(
                sessionId = 0,
                trialIndex = event.trialIndex,
                condition = event.condition,
                difficulty = event.difficulty,
                stimulusMicros = event.stimulusMicros,
                responseMicros = event.responseMicros,
                outcome = event.outcome.name,
                valid = event.valid,
                exclusionReason = event.exclusionReason?.name,
                targetPresent = event.targetPresent,
                selected = event.selected,
                setSize = event.setSize,
                errorType = event.errorType,
                payload = event.payload,
            )
        }

        val metricEntities = metrics.map { metric ->
            SessionMetricEntity(
                sessionId = 0,
                metricId = metric.id.id,
                value = metric.value,
                unit = metric.unit.name,
                sampleCount = metric.sampleCount,
            )
        }

        sessionDao.recordSession(sessionEntity, trials, metricEntities)

        return SavedSession(
            sessionUid = uid,
            exerciseId = run.exerciseId,
            laboratory = run.laboratory.id,
            difficulty = run.difficulty,
            completion = run.completion,
            kind = kind,
            startedAtEpochMillis = startedAt,
            durationMillis = run.activeDurationMillis,
            metrics = metrics,
            trialCount = run.events.size,
            excludedCount = run.excludedEvents.size,
        )
    }

    private suspend fun definitionRowFor(run: SessionRun): Long {
        val existing = sessionDao.definitionRowFor(run.exerciseId)
        if (existing != null) return existing
        val info = ExerciseCatalog.byId(run.exerciseId)
        return database.profileDao().insertDefinition(
            ExerciseDefinitionEntity(
                exerciseId = run.exerciseId,
                laboratory = run.laboratory.id,
                nameEn = info?.nameEn ?: run.exerciseId,
                nameFa = info?.nameFa ?: run.exerciseId,
                version = 1,
                protocolHash = protocolHash(run.exerciseId),
                minLevel = 1,
                maxLevel = 10,
                createdAt = nowEpochMillis(),
            ),
        )
    }

    fun recentSessions(limit: Int = 50): Flow<List<ExerciseSessionEntity>> = sessionDao.recentSessions(limit)

    fun sessionCount(): Flow<Int> = sessionDao.sessionCount()

    suspend fun savedSession(uid: String): SavedSession? {
        val session = sessionDao.sessionByUid(uid) ?: return null
        val metrics = sessionDao.metricsForSession(session.sessionId).mapNotNull { entity ->
            val definition = ir.hadaf.domain.metrics.MetricId.fromId(entity.metricId) ?: return@mapNotNull null
            ComputedMetric(
                id = definition,
                value = entity.value,
                sampleCount = entity.sampleCount,
                unit = ir.hadaf.domain.metrics.MetricRegistry.definition(definition).unit,
            )
        }
        return SavedSession(
            sessionUid = session.sessionUid,
            exerciseId = session.exerciseId,
            laboratory = session.laboratory,
            difficulty = session.difficulty,
            completion = runCatching { SessionCompletion.valueOf(session.completion) }
                .getOrDefault(SessionCompletion.COMPLETED),
            kind = runCatching { SessionKind.valueOf(session.kind) }
                .getOrDefault(SessionKind.TRAINING),
            startedAtEpochMillis = session.startedAt,
            durationMillis = session.durationMillis,
            metrics = metrics,
            trialCount = sessionDao.trialsForSession(session.sessionId).size,
            excludedCount = sessionDao.trialsForSession(session.sessionId).count { !it.valid },
        )
    }

    /** A short, stable hash of an id, used to detect a protocol change between releases. */
    suspend fun latestMetricValue(exerciseId: String, metricId: String): Double? {
        val sessions = sessionDao.sessionsForExerciseOnce(exerciseId, 1)
        val session = sessions.firstOrNull() ?: return null
        return sessionDao.metricsForSession(session.sessionId)
            .firstOrNull { it.metricId == metricId }?.value
    }
}
