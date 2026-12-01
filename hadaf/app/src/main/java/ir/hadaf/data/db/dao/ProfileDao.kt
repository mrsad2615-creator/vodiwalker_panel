package ir.hadaf.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import ir.hadaf.data.db.entity.AchievementEntity
import ir.hadaf.data.db.entity.AdaptationDecisionEntity
import ir.hadaf.data.db.entity.AssessmentEntity
import ir.hadaf.data.db.entity.AssessmentResultEntity
import ir.hadaf.data.db.entity.BackupMetadataEntity
import ir.hadaf.data.db.entity.BaselineRecordEntity
import ir.hadaf.data.db.entity.TrainingPlanEntity
import ir.hadaf.data.db.entity.TrainingPlanItemEntity
import ir.hadaf.data.db.entity.UserPreferenceEntity
import ir.hadaf.data.db.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

/** Profile, preferences, plans, achievements, baselines, assessments, and decisions. */
@Dao
interface ProfileDao {

    @Upsert
    suspend fun upsertProfile(profile: UserProfileEntity)

    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun profile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun profileOnce(): UserProfileEntity?

    @Upsert
    suspend fun upsertPreference(preference: UserPreferenceEntity)

    @Query("SELECT value FROM user_preference WHERE key = :key")
    suspend fun preference(key: String): String?

    @Query("SELECT * FROM user_preference")
    fun preferences(): Flow<List<UserPreferenceEntity>>

    // ---------------------------------------------------------------- baseline

    @Upsert
    suspend fun upsertBaseline(baseline: BaselineRecordEntity)

    @Query("SELECT * FROM baseline_record")
    fun baselines(): Flow<List<BaselineRecordEntity>>

    @Query("SELECT * FROM baseline_record WHERE exercise_id = :exerciseId LIMIT 1")
    suspend fun baselineFor(exerciseId: String): BaselineRecordEntity?

    @Query("SELECT * FROM baseline_record")
    suspend fun baselinesOnce(): List<BaselineRecordEntity>

    // ---------------------------------------------------------------- assessment

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAssessment(assessment: AssessmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAssessmentResults(results: List<AssessmentResultEntity>)

    @Query("SELECT * FROM assessment ORDER BY started_at DESC")
    fun assessments(): Flow<List<AssessmentEntity>>

    @Query("SELECT * FROM assessment_result WHERE assessment_id = :assessmentId")
    suspend fun resultsFor(assessmentId: Long): List<AssessmentResultEntity>

    // ---------------------------------------------------------------- adaptation

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDecision(decision: AdaptationDecisionEntity): Long

    @Query("SELECT * FROM adaptation_decision ORDER BY created_at DESC LIMIT :limit")
    fun recentDecisions(limit: Int): Flow<List<AdaptationDecisionEntity>>

    @Query("SELECT * FROM adaptation_decision WHERE decision_id = :decisionId")
    suspend fun decision(decisionId: Long): AdaptationDecisionEntity?

    @Query(
        "UPDATE adaptation_decision SET user_response = :response, responded_at = :at " +
            "WHERE decision_id = :decisionId",
    )
    suspend fun respondToDecision(decisionId: Long, response: String, at: Long)

    @Query(
        "SELECT * FROM adaptation_decision WHERE exercise_id = :exerciseId " +
            "ORDER BY created_at DESC LIMIT 1",
    )
    suspend fun latestDecisionFor(exerciseId: String): AdaptationDecisionEntity?

    // ---------------------------------------------------------------- plans

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlan(plan: TrainingPlanEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlanItems(items: List<TrainingPlanItemEntity>)

    @Query("UPDATE training_plan SET active = 0")
    suspend fun deactivateAllPlans()

    @Query("SELECT * FROM training_plan WHERE active = 1 LIMIT 1")
    fun activePlan(): Flow<TrainingPlanEntity?>

    @Query("SELECT * FROM training_plan_item WHERE plan_id = :planId ORDER BY day_of_week, order_in_day")
    fun planItems(planId: Long): Flow<List<TrainingPlanItemEntity>>

    @Query("UPDATE training_plan_item SET done = 1 WHERE item_id = :itemId")
    suspend fun markPlanItemDone(itemId: Long)

    // ---------------------------------------------------------------- achievements

    @Upsert
    suspend fun upsertAchievement(achievement: AchievementEntity)

    @Query("SELECT * FROM achievement ORDER BY achievement_key")
    fun achievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievement")
    suspend fun achievementsOnce(): List<AchievementEntity>

    // ---------------------------------------------------------------- backup metadata

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBackupMetadata(metadata: BackupMetadataEntity): Long

    @Query("SELECT * FROM backup_metadata ORDER BY created_at DESC LIMIT 1")
    suspend fun lastBackup(): BackupMetadataEntity?

    // ---------------------------------------------------------------- reset

    @Query("DELETE FROM adaptation_decision")
    suspend fun deleteAllDecisions()

    @Query("DELETE FROM assessment")
    suspend fun deleteAllAssessments()

    @Query("DELETE FROM baseline_record")
    suspend fun deleteAllBaselines()

    @Query("DELETE FROM achievement")
    suspend fun deleteAllAchievements()

    @Query("DELETE FROM training_plan")
    suspend fun deleteAllPlans()

    // ---------------------------------------------------------------- backup export

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDefinition(definition: ir.hadaf.data.db.entity.ExerciseDefinitionEntity): Long

    @Query("SELECT * FROM user_preference")
    suspend fun preferencesOnce(): List<UserPreferenceEntity>

    @Query("SELECT * FROM adaptation_decision ORDER BY created_at ASC")
    suspend fun allDecisionsOnce(): List<AdaptationDecisionEntity>

    @Query("SELECT * FROM assessment ORDER BY started_at ASC")
    suspend fun allAssessmentsOnceRaw(): List<AssessmentEntity>

    /** Returns the active plan and its items, or a null plan and an empty list. */
    @Transaction
    suspend fun activePlanOnce(): Pair<TrainingPlanEntity?, List<TrainingPlanItemEntity>> {
        val plan = activePlanEntity()
        return if (plan == null) null to emptyList() else plan to planItemsOnce(plan.planId)
    }

    @Query("SELECT * FROM training_plan WHERE active = 1 LIMIT 1")
    suspend fun activePlanEntity(): TrainingPlanEntity?

    @Query("SELECT * FROM training_plan_item WHERE plan_id = :planId ORDER BY day_of_week, order_in_day")
    suspend fun planItemsOnce(planId: Long): List<TrainingPlanItemEntity>

    /** Returns every assessment with its results, for the backup export. */
    @Transaction
    suspend fun allAssessmentsOnce(): Pair<List<AssessmentEntity>, List<AssessmentResultEntity>> {
        val assessments = allAssessmentsOnceRaw()
        if (assessments.isEmpty()) return assessments to emptyList()
        return assessments to allAssessmentResultsOnce()
    }

    @Query("SELECT * FROM assessment_result")
    suspend fun allAssessmentResultsOnce(): List<AssessmentResultEntity>
}
