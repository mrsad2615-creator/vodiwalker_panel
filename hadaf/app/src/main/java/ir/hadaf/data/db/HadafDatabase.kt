package ir.hadaf.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import ir.hadaf.data.db.dao.ProfileDao
import ir.hadaf.data.db.dao.ScienceDao
import ir.hadaf.data.db.dao.SessionDao
import ir.hadaf.data.db.entity.AchievementEntity
import ir.hadaf.data.db.entity.AdaptationDecisionEntity
import ir.hadaf.data.db.entity.AssessmentEntity
import ir.hadaf.data.db.entity.AssessmentResultEntity
import ir.hadaf.data.db.entity.BackupMetadataEntity
import ir.hadaf.data.db.entity.BaselineRecordEntity
import ir.hadaf.data.db.entity.EvidenceRecordEntity
import ir.hadaf.data.db.entity.ExerciseDefinitionEntity
import ir.hadaf.data.db.entity.ExerciseSessionEntity
import ir.hadaf.data.db.entity.ReadingContentEntity
import ir.hadaf.data.db.entity.ReadingQuestionEntity
import ir.hadaf.data.db.entity.ScientificReferenceEntity
import ir.hadaf.data.db.entity.SessionMetricEntity
import ir.hadaf.data.db.entity.TrainingPlanEntity
import ir.hadaf.data.db.entity.TrainingPlanItemEntity
import ir.hadaf.data.db.entity.TrialEventEntity
import ir.hadaf.data.db.entity.UserPreferenceEntity
import ir.hadaf.data.db.entity.UserProfileEntity

/**
 * The HADAF database.
 *
 * Migration policy, which the release gate enforces:
 *
 *  1. [SCHEMA_VERSION] increases by one for every schema change.
 *  2. Every increase adds a [Migration] to [Migrations.ALL] and an exported schema JSON to
 *     `app/schemas/`. Room's export is checked in, so a review can diff the schema.
 *  3. Destructive migration is never allowed. `fallbackToDestructiveMigration` must not appear in
 *     the builder: deleting a user's history to fix a schema mistake is not an acceptable release
 *     decision.
 *  4. A migration test with realistic rows runs in `androidTest` for every version pair.
 *
 * The current release ships version 1, so [Migrations.ALL] is empty on purpose. Adding an entry
 * before a schema change would be dishonest: there is nothing to migrate from.
 */
@Database(
    entities = [
        UserProfileEntity::class,
        ExerciseDefinitionEntity::class,
        ExerciseSessionEntity::class,
        TrialEventEntity::class,
        SessionMetricEntity::class,
        BaselineRecordEntity::class,
        AssessmentEntity::class,
        AssessmentResultEntity::class,
        AdaptationDecisionEntity::class,
        TrainingPlanEntity::class,
        TrainingPlanItemEntity::class,
        AchievementEntity::class,
        UserPreferenceEntity::class,
        BackupMetadataEntity::class,
        ScientificReferenceEntity::class,
        EvidenceRecordEntity::class,
        ReadingContentEntity::class,
        ReadingQuestionEntity::class,
    ],
    version = HadafDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
abstract class HadafDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao

    abstract fun profileDao(): ProfileDao

    abstract fun scienceDao(): ScienceDao

    companion object {
        /** Change this value only together with a migration and an exported schema. */
        const val SCHEMA_VERSION: Int = 1

        const val NAME: String = "hadaf.db"
    }
}

/** The ordered list of migrations. Empty for schema version 1. */
object Migrations {
    val ALL: Array<Migration> = emptyArray()
}
