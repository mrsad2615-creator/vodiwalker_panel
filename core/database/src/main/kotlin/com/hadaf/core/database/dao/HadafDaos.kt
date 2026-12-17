package com.hadaf.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.hadaf.core.database.entity.Achievement
import com.hadaf.core.database.entity.AdaptationDecision
import com.hadaf.core.database.entity.Assessment
import com.hadaf.core.database.entity.AssessmentResult
import com.hadaf.core.database.entity.BackupMetadata
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.entity.EvidenceRecord
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.entity.ExerciseSession
import com.hadaf.core.database.entity.ExerciseVersion
import com.hadaf.core.database.entity.ReadingContent
import com.hadaf.core.database.entity.ReadingQuestion
import com.hadaf.core.database.entity.ScientificReference
import com.hadaf.core.database.entity.SessionMetric
import com.hadaf.core.database.entity.TrainingPlan
import com.hadaf.core.database.entity.TrainingPlanItem
import com.hadaf.core.database.entity.TrialEvent
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.UserProfile
import com.hadaf.core.database.entity.UxEvent
import com.hadaf.core.database.entity.XpAward
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlinx.coroutines.flow.Flow

/**
 * Joined relation pairing an ExerciseSession with its derived SessionMetric and AdaptationDecision.
 */
data class SessionWithTelemetryRelation(
    @Embedded val session: ExerciseSession,
    @Relation(
        parentColumn = "session_id",
        entityColumn = "session_id"
    )
    val metric: SessionMetric?,
    @Relation(
        parentColumn = "session_id",
        entityColumn = "session_id"
    )
    val adaptation: AdaptationDecision?
)

/**
 * Joined relation pairing a ReadingContent passage with its comprehension questions.
 */
data class ReadingPassageWithQuestionsRelation(
    @Embedded val content: ReadingContent,
    @Relation(
        parentColumn = "passage_id",
        entityColumn = "passage_id"
    )
    val questions: List<ReadingQuestion>
)

/**
 * Joined relation pairing a TrainingPlan with its scheduled weekly items.
 */
data class TrainingPlanWithItemsRelation(
    @Embedded val plan: TrainingPlan,
    @Relation(
        parentColumn = "plan_id",
        entityColumn = "plan_id"
    )
    val items: List<TrainingPlanItem>
)

/**
 * Joined relation pairing an Assessment with its laboratory sub-results.
 */
data class AssessmentWithResultsRelation(
    @Embedded val assessment: Assessment,
    @Relation(
        parentColumn = "assessment_id",
        entityColumn = "assessment_id"
    )
    val results: List<AssessmentResult>
)

@Dao
interface ProfileAndPreferenceDao {
    @Query("SELECT * FROM user_profiles ORDER BY created_at_epoch_ms ASC LIMIT 1")
    fun observePrimaryProfile(): Flow<UserProfile?>

    @Query("SELECT * FROM user_profiles ORDER BY created_at_epoch_ms ASC LIMIT 1")
    suspend fun getPrimaryProfile(): UserProfile?

    @Query("SELECT * FROM user_profiles")
    suspend fun getAllProfiles(): List<UserProfile>

    @Upsert
    suspend fun upsertProfile(profile: UserProfile)

    @Query("SELECT * FROM user_preferences WHERE profile_id = :profileId LIMIT 1")
    fun observePreference(profileId: String): Flow<UserPreference?>

    @Query("SELECT * FROM user_preferences WHERE profile_id = :profileId LIMIT 1")
    suspend fun getPreference(profileId: String): UserPreference?

    @Query("SELECT * FROM user_preferences")
    suspend fun getAllPreferences(): List<UserPreference>

    @Upsert
    suspend fun upsertPreference(preference: UserPreference)

    @Query("SELECT * FROM achievements WHERE profile_id = :profileId ORDER BY unlocked_at_epoch_ms DESC, achievement_id ASC")
    fun observeAchievements(profileId: String): Flow<List<Achievement>>

    @Query("SELECT * FROM achievements")
    suspend fun getAllAchievements(): List<Achievement>

    @Upsert
    suspend fun upsertAchievements(items: List<Achievement>)
}

@Dao
interface CatalogAndLibraryDao {
    @Query("SELECT COUNT(*) FROM exercise_definitions")
    suspend fun countExercises(): Int

    @Query("SELECT * FROM exercise_definitions ORDER BY laboratory_id ASC, order_in_lab ASC")
    fun observeAllExercises(): Flow<List<ExerciseDefinition>>

    @Query("SELECT * FROM exercise_definitions WHERE laboratory_id = :lab ORDER BY order_in_lab ASC")
    fun observeExercisesByLab(lab: LaboratoryId): Flow<List<ExerciseDefinition>>

    @Query("SELECT * FROM exercise_definitions WHERE exercise_id = :exerciseId LIMIT 1")
    suspend fun getExerciseById(exerciseId: String): ExerciseDefinition?

    @Query("SELECT * FROM exercise_definitions")
    suspend fun getAllExercises(): List<ExerciseDefinition>


    @Query("UPDATE exercise_definitions SET current_difficulty_level = :newLevel WHERE exercise_id = :exerciseId")
    suspend fun updateExerciseDifficulty(exerciseId: String, newLevel: Int)

    /**
     * Writes the 36-stage ladder position of one protocol.
     *
     * The load and the stage always move together: the stage decides the load through
     * `StageLadder.load()`, so the two columns can never disagree.
     */
    @Query(
        """
        UPDATE exercise_definitions
        SET current_difficulty_level = :engineLoad,
            cleared_stages = :clearedStages,
            current_stage = :currentStage
        WHERE exercise_id = :exerciseId
        """
    )
    suspend fun updateStageProgress(
        exerciseId: String,
        clearedStages: Int,
        currentStage: Int,
        engineLoad: Int
    )

    @Upsert
    suspend fun upsertExercises(definitions: List<ExerciseDefinition>)

    @Upsert
    suspend fun upsertVersions(versions: List<ExerciseVersion>)

    @Query("SELECT * FROM exercise_versions WHERE exercise_id = :exerciseId ORDER BY released_at_epoch_ms DESC LIMIT 1")
    suspend fun getLatestVersionForExercise(exerciseId: String): ExerciseVersion?

    @Query("SELECT * FROM exercise_versions")
    suspend fun getAllVersions(): List<ExerciseVersion>

    @Upsert
    suspend fun upsertReferences(references: List<ScientificReference>)

    @Query("SELECT * FROM scientific_references ORDER BY evidence_tier ASC, publication_year DESC")
    fun observeReferences(): Flow<List<ScientificReference>>

    @Query("SELECT * FROM scientific_references")
    suspend fun getAllReferences(): List<ScientificReference>

    @Upsert
    suspend fun upsertEvidenceRecords(records: List<EvidenceRecord>)

    @Query("SELECT * FROM evidence_records ORDER BY evidence_tier ASC")
    fun observeEvidenceRecords(): Flow<List<EvidenceRecord>>

    @Query("SELECT * FROM evidence_records WHERE exercise_id = :exerciseId")
    fun observeEvidenceForExercise(exerciseId: String): Flow<List<EvidenceRecord>>

    @Query("SELECT * FROM evidence_records")
    suspend fun getAllEvidenceRecords(): List<EvidenceRecord>

    @Upsert
    suspend fun upsertReadingContents(contents: List<ReadingContent>)

    @Upsert
    suspend fun upsertReadingQuestions(questions: List<ReadingQuestion>)

    @Transaction
    @Query("SELECT * FROM reading_contents WHERE language = :language ORDER BY difficulty_band ASC")
    fun observeReadingPassages(language: AppLanguage): Flow<List<ReadingPassageWithQuestionsRelation>>

    @Transaction
    @Query("SELECT * FROM reading_contents WHERE passage_id = :passageId LIMIT 1")
    suspend fun getPassageWithQuestions(passageId: String): ReadingPassageWithQuestionsRelation?
}

@Dao
interface SessionAndLedgerDao {
    /**
     * Strictly append-only insertion of ExerciseSession, raw TrialEvents, derived SessionMetric,
     * and Glass-Box AdaptationDecision inside a single atomic ACID database transaction!
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: ExerciseSession)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrialEventsAppendOnly(events: List<TrialEvent>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessionMetric(metric: SessionMetric)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdaptationDecision(decision: AdaptationDecision)

    @Transaction
    suspend fun commitCompletedSessionTransaction(
        session: ExerciseSession,
        rawTrialEvents: List<TrialEvent>,
        derivedMetric: SessionMetric,
        adaptationDecision: AdaptationDecision?
    ) {
        insertSession(session)
        if (rawTrialEvents.isNotEmpty()) {
            insertTrialEventsAppendOnly(rawTrialEvents)
        }
        insertSessionMetric(derivedMetric)
        if (adaptationDecision != null) {
            insertAdaptationDecision(adaptationDecision)
        }
    }

    @Transaction
    @Query("SELECT * FROM exercise_sessions WHERE is_practice = 0 ORDER BY completed_at_epoch_ms DESC")
    fun observeAllCompletedSessions(): Flow<List<SessionWithTelemetryRelation>>

    @Transaction
    @Query("SELECT * FROM exercise_sessions WHERE laboratory_id = :lab AND is_practice = 0 ORDER BY completed_at_epoch_ms DESC")
    fun observeLabSessions(lab: LaboratoryId): Flow<List<SessionWithTelemetryRelation>>

    @Transaction
    @Query("SELECT * FROM exercise_sessions WHERE exercise_id = :exerciseId AND is_practice = 0 ORDER BY completed_at_epoch_ms DESC")
    fun observeExerciseSessions(exerciseId: String): Flow<List<SessionWithTelemetryRelation>>

    @Query("SELECT * FROM trial_events WHERE session_id = :sessionId ORDER BY trial_index ASC")
    suspend fun getTrialsForSession(sessionId: String): List<TrialEvent>

    @Query("SELECT * FROM trial_events ORDER BY session_id ASC, trial_index ASC")
    suspend fun getAllTrialEvents(): List<TrialEvent>

    @Query("SELECT * FROM exercise_sessions ORDER BY started_at_epoch_ms ASC")
    suspend fun getAllSessionsRaw(): List<ExerciseSession>

    @Query("SELECT * FROM session_metrics")
    suspend fun getAllMetricsRaw(): List<SessionMetric>

    @Query("SELECT * FROM adaptation_decisions ORDER BY created_at_epoch_ms DESC")
    fun observeAdaptationDecisions(): Flow<List<AdaptationDecision>>

    @Query("SELECT * FROM adaptation_decisions WHERE exercise_id = :exerciseId ORDER BY created_at_epoch_ms DESC LIMIT 1")
    suspend fun getLatestAdaptationForExercise(exerciseId: String): AdaptationDecision?

    @Query("SELECT * FROM adaptation_decisions")
    suspend fun getAllAdaptationsRaw(): List<AdaptationDecision>

    @Query(
        "UPDATE adaptation_decisions SET user_action = :action, effective_difficulty = :effectiveDifficulty WHERE decision_id = :decisionId"
    )
    suspend fun updateAdaptationUserGovernance(
        decisionId: String,
        action: AdaptationUserAction,
        effectiveDifficulty: Int
    )
}

@Dao
interface AssessmentAndPlannerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssessment(assessment: Assessment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssessmentResults(results: List<AssessmentResult>)

    @Transaction
    suspend fun commitAssessmentTransaction(
        assessment: Assessment,
        results: List<AssessmentResult>,
        baselines: List<BaselineRecord>
    ) {
        insertAssessment(assessment)
        insertAssessmentResults(results)
        if (baselines.isNotEmpty()) {
            upsertBaselineRecords(baselines)
        }
    }

    @Transaction
    @Query("SELECT * FROM assessments ORDER BY completed_at_epoch_ms DESC")
    fun observeAssessments(): Flow<List<AssessmentWithResultsRelation>>

    @Query("SELECT * FROM assessments")
    suspend fun getAllAssessmentsRaw(): List<Assessment>

    @Query("SELECT * FROM assessment_results")
    suspend fun getAllAssessmentResultsRaw(): List<AssessmentResult>

    @Upsert
    suspend fun upsertBaselineRecords(records: List<BaselineRecord>)

    @Query("SELECT * FROM baseline_records ORDER BY laboratory_id ASC")
    fun observeBaselines(): Flow<List<BaselineRecord>>

    @Query("SELECT * FROM baseline_records")
    suspend fun getAllBaselinesRaw(): List<BaselineRecord>

    @Upsert
    suspend fun upsertTrainingPlan(plan: TrainingPlan)

    @Upsert
    suspend fun upsertTrainingPlanItems(items: List<TrainingPlanItem>)

    @Query("DELETE FROM training_plan_items WHERE plan_id = :planId")
    suspend fun clearPlanItems(planId: String)

    @Transaction
    suspend fun replaceTrainingPlanSchedule(plan: TrainingPlan, items: List<TrainingPlanItem>) {
        upsertTrainingPlan(plan)
        clearPlanItems(plan.planId)
        upsertTrainingPlanItems(items)
    }

    @Transaction
    @Query("SELECT * FROM training_plans WHERE is_active = 1 LIMIT 1")
    fun observeActiveTrainingPlan(): Flow<TrainingPlanWithItemsRelation?>

    @Query("SELECT * FROM training_plans")
    suspend fun getAllPlansRaw(): List<TrainingPlan>

    @Query("SELECT * FROM training_plans WHERE is_active = 1 LIMIT 1")
    suspend fun getActiveTrainingPlanRaw(): TrainingPlan?

    @Query("SELECT * FROM training_plan_items")
    suspend fun getAllPlanItemsRaw(): List<TrainingPlanItem>

    @Query("UPDATE training_plan_items SET completed_this_cycle = :completed WHERE item_id = :itemId")
    suspend fun setPlanItemCompleted(itemId: String, completed: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackupMetadata(metadata: BackupMetadata)

    @Query("SELECT * FROM backup_metadata ORDER BY created_at_epoch_ms DESC")
    fun observeBackupHistory(): Flow<List<BackupMetadata>>

    @Query("SELECT * FROM backup_metadata")
    suspend fun getAllBackupMetadataRaw(): List<BackupMetadata>

    @Query("DELETE FROM user_profiles")
    suspend fun wipeAllUserProfilesCascade()

    // ── local measurement log ───────────────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUxEvent(event: UxEvent)

    @Query("SELECT COUNT(*) FROM ux_events WHERE profile_id = :profileId AND event_name = :eventName AND epoch_day = :epochDay")
    suspend fun countUxEventsOnDay(profileId: String, eventName: String, epochDay: Long): Int

    @Query(
        "SELECT COUNT(*) FROM ux_events WHERE profile_id = :profileId AND event_name = :eventName " +
            "AND created_at_epoch_ms >= :fromEpochMs"
    )
    suspend fun countUxEventsSince(profileId: String, eventName: String, fromEpochMs: Long): Int

    @Query(
        "SELECT AVG(numeric_value) FROM ux_events WHERE profile_id = :profileId AND event_name = :eventName " +
            "AND numeric_value IS NOT NULL AND created_at_epoch_ms >= :fromEpochMs"
    )
    suspend fun averageUxValueSince(profileId: String, eventName: String, fromEpochMs: Long): Double?

    @Query("SELECT * FROM ux_events WHERE profile_id = :profileId ORDER BY created_at_epoch_ms DESC LIMIT :limit")
    suspend fun recentUxEvents(profileId: String, limit: Int): List<UxEvent>

    @Query("SELECT * FROM ux_events")
    suspend fun getAllUxEventsRaw(): List<UxEvent>

    @Query("DELETE FROM ux_events WHERE created_at_epoch_ms < :cutoffEpochMs")
    suspend fun pruneUxEventsBefore(cutoffEpochMs: Long): Int

    // ── momentum ledger ────────────────────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertXpAwards(awards: List<XpAward>)

    @Query("SELECT COALESCE(SUM(xp), 0) FROM xp_awards WHERE profile_id = :profileId")
    suspend fun totalXp(profileId: String): Int

    @Query("SELECT * FROM xp_awards WHERE profile_id = :profileId AND epoch_day >= :fromEpochDay ORDER BY epoch_day ASC")
    suspend fun xpAwardsSince(profileId: String, fromEpochDay: Long): List<XpAward>

    @Query("SELECT * FROM xp_awards")
    suspend fun getAllXpAwardsRaw(): List<XpAward>
}
