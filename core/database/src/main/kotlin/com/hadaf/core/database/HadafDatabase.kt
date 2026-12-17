package com.hadaf.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hadaf.core.database.dao.AssessmentAndPlannerDao
import com.hadaf.core.database.dao.CatalogAndLibraryDao
import com.hadaf.core.database.dao.ProfileAndPreferenceDao
import com.hadaf.core.database.dao.SessionAndLedgerDao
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
import com.hadaf.core.database.entity.HadafTypeConverters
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
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.reading.ReadingPsychometricsEngine

/**
 * Enterprise-grade offline Room database implementing all 19 mandatory entities.
 */
@Database(
    entities = [
        UserProfile::class,
        ExerciseDefinition::class,
        ExerciseVersion::class,
        ExerciseSession::class,
        TrialEvent::class,
        SessionMetric::class,
        Assessment::class,
        AssessmentResult::class,
        BaselineRecord::class,
        AdaptationDecision::class,
        TrainingPlan::class,
        TrainingPlanItem::class,
        Achievement::class,
        ScientificReference::class,
        EvidenceRecord::class,
        ReadingContent::class,
        ReadingQuestion::class,
        UserPreference::class,
        BackupMetadata::class,
        UxEvent::class,
        XpAward::class
    ],
    version = HadafDatabase.SCHEMA_VERSION,
    exportSchema = true
)
@TypeConverters(HadafTypeConverters::class)
abstract class HadafDatabase : RoomDatabase() {

    abstract fun profileDao(): ProfileAndPreferenceDao
    abstract fun catalogDao(): CatalogAndLibraryDao
    abstract fun sessionDao(): SessionAndLedgerDao
    abstract fun assessmentAndPlannerDao(): AssessmentAndPlannerDao

    companion object {
        const val SCHEMA_VERSION = 5
        const val DATABASE_NAME = "hadaf_nexus_vault.db"
        const val DEFAULT_PROFILE_ID = "profile_local_primary"
        const val DEFAULT_PREF_ID = "pref_local_primary"
        const val DEFAULT_PLAN_ID = "plan_adaptive_primary"

        /**
         * Installs SQLite-level immutability triggers preventing silent mutation of raw TrialEvents.
         */
        fun installAppendOnlyLedgerTriggers(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS trg_trial_events_no_update
                BEFORE UPDATE ON trial_events
                BEGIN
                    SELECT RAISE(ABORT, 'HADAF Ledger Violation: trial_events is strictly append-only and immutable.');
                END;
                """.trimIndent()
            )
        }
    }
}

/**
 * Deterministic Room schema migrations.
 */
object HadafMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `backup_metadata` (
                    `backup_id` TEXT NOT NULL,
                    `operation_type` TEXT NOT NULL,
                    `schema_version` INTEGER NOT NULL,
                    `sha256_checksum` TEXT NOT NULL,
                    `session_record_count` INTEGER NOT NULL,
                    `trial_event_count` INTEGER NOT NULL,
                    `byte_size` INTEGER NOT NULL,
                    `integrity_verified` INTEGER NOT NULL,
                    `created_at_epoch_ms` INTEGER NOT NULL,
                    PRIMARY KEY(`backup_id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_backup_metadata_created_at_epoch_ms` ON `backup_metadata` (`created_at_epoch_ms`)"
            )
            HadafDatabase.installAppendOnlyLedgerTriggers(db)
        }
    }

    /**
     * v2 → v3: every protocol gains its place on the 36-stage ladder.
     *
     * Both columns are additive with defaults, so an existing install keeps its sessions and its
     * level; `cleared_stages` starts at 0 and the first open stage is 1. Progress that was
     * recorded on the retired 25-stage scale is lifted by `StageLadder.migrateFromLegacyStages`
     * when the repository first reads the row, never here — SQL stays declarative.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `exercise_definitions` ADD COLUMN `cleared_stages` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `exercise_definitions` ADD COLUMN `current_stage` INTEGER NOT NULL DEFAULT 1"
            )
        }
    }

    /**
     * v3 → v4: the goal loop's two additions — a reminder the person chose, and a local log that
     * lets each section be judged.
     *
     * Every new column is additive with a default that means "off" or "the social-hours default";
     * no existing row is rewritten, so a v3 install upgrades without losing a single session. The
     * log starts empty on purpose: retro-fitting events would be inventing measurements.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `reminder_enabled` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `reminder_from_hour` INTEGER NOT NULL DEFAULT 19")
            db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `reminder_to_hour` INTEGER NOT NULL DEFAULT 21")
            db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `reminder_weekdays_mask` INTEGER NOT NULL DEFAULT 31")
            db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `ux_events_enabled` INTEGER NOT NULL DEFAULT 1")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ux_events` (
                    `event_id` TEXT NOT NULL,
                    `profile_id` TEXT NOT NULL,
                    `event_name` TEXT NOT NULL,
                    `section` TEXT NOT NULL,
                    `epoch_day` INTEGER NOT NULL,
                    `numeric_value` REAL,
                    `created_at_epoch_ms` INTEGER NOT NULL,
                    PRIMARY KEY(`event_id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_ux_events_section_epoch_day` ON `ux_events` (`section`, `epoch_day`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_ux_events_event_name_created_at_epoch_ms` ON `ux_events` (`event_name`, `created_at_epoch_ms`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_ux_events_created_at_epoch_ms` ON `ux_events` (`created_at_epoch_ms`)"
            )
        }
    }

    /**
     * v4 → v5: momentum becomes a ledger instead of a formula.
     *
     * The backfill is deliberate and conservative: one row per scored session at the base rate, one
     * row per cleared stage, one row per closed gate. Frontier bonuses cannot be reconstructed — the
     * database never recorded which stage was open at the time — so they are not invented; an upgrade
     * starts the ledger slightly lower than a lifetime total computed from rules would have been, and
     * that is the honest direction to be wrong in.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `xp_awards` (
                    `award_id` TEXT NOT NULL,
                    `profile_id` TEXT NOT NULL,
                    `exercise_id` TEXT NOT NULL,
                    `stage` INTEGER NOT NULL,
                    `kind` TEXT NOT NULL,
                    `xp` INTEGER NOT NULL,
                    `epoch_day` INTEGER NOT NULL,
                    `created_at_epoch_ms` INTEGER NOT NULL,
                    PRIMARY KEY(`award_id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_xp_awards_profile_id_epoch_day` ON `xp_awards` (`profile_id`, `epoch_day`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_xp_awards_kind` ON `xp_awards` (`kind`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_xp_awards_created_at_epoch_ms` ON `xp_awards` (`created_at_epoch_ms`)")

            // Backfill: scored sessions at the published base rate.
            db.execSQL(
                """
                INSERT OR IGNORE INTO `xp_awards`
                    (`award_id`, `profile_id`, `exercise_id`, `stage`, `kind`, `xp`, `epoch_day`, `created_at_epoch_ms`)
                SELECT 'xp_backfill_' || `session_id`, `profile_id`, `exercise_id`, 0,
                       'SCORED_SESSION', 20, `completed_at_epoch_ms` / 86400000, `completed_at_epoch_ms`
                FROM `exercise_sessions`
                WHERE `is_practice` = 0
                """.trimIndent()
            )
            // Backfill: cleared stages and closed gates, dated at the upgrade moment because the
            // clearing moment was never stored.
            db.execSQL(
                """
                INSERT OR IGNORE INTO `xp_awards`
                    (`award_id`, `profile_id`, `exercise_id`, `stage`, `kind`, `xp`, `epoch_day`, `created_at_epoch_ms`)
                SELECT 'xp_backfill_stage_' || `exercise_id`, 'profile_local_primary', `exercise_id`,
                       `cleared_stages`, 'STAGE_BACKFILL', `cleared_stages` * 30,
                       CAST(strftime('%s','now') / 86400 AS INTEGER), CAST(strftime('%s','now') AS INTEGER) * 1000
                FROM `exercise_definitions`
                WHERE `cleared_stages` > 0
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO `xp_awards`
                    (`award_id`, `profile_id`, `exercise_id`, `stage`, `kind`, `xp`, `epoch_day`, `created_at_epoch_ms`)
                SELECT 'xp_backfill_gate_' || `exercise_id`, 'profile_local_primary', `exercise_id`,
                       `cleared_stages`, 'GATE_BACKFILL', (`cleared_stages` / 6) * 60,
                       CAST(strftime('%s','now') / 86400 AS INTEGER), CAST(strftime('%s','now') AS INTEGER) * 1000
                FROM `exercise_definitions`
                WHERE `cleared_stages` >= 6
                """.trimIndent()
            )
        }
    }

    /** Every migration the database knows, in order. */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}

/**
 * First-launch & post-wipe idempotent database seeder populating the full Scientific Registry,
 * all 31 Exercise Definitions & Versions, Outcome Evidence Register, Bilingual Reading Corpus,
 * Default User Profile & Preferences, Rest-Day-Enforced Training Plan, and Empirical Milestones.
 */
object HadafDatabaseSeeder {

    suspend fun ensureSeeded(database: HadafDatabase, nowEpochMs: Long = System.currentTimeMillis()) {
        val catalogDao = database.catalogDao()
        val profileDao = database.profileDao()
        val plannerDao = database.assessmentAndPlannerDao()

        if (catalogDao.countExercises() < ExerciseId.entries.size) {
            val definitions = HadafScientificCatalog.exerciseProtocols.map { spec ->
                ExerciseDefinition(
                    exerciseId = spec.exerciseId.id,
                    laboratoryId = spec.exerciseId.laboratory,
                    orderInLab = spec.exerciseId.orderInLab,
                    nameFa = spec.name.fa,
                    nameEn = spec.name.en,
                    taglineFa = spec.tagline.fa,
                    taglineEn = spec.tagline.en,
                    mechanismFa = spec.cognitiveMechanism.fa,
                    mechanismEn = spec.cognitiveMechanism.en,
                    limitationFa = spec.limitationSummary.fa,
                    limitationEn = spec.limitationSummary.en,
                    evidenceTier = spec.exerciseId.defaultEvidenceTier,
                    targetAccuracy = spec.targetAccuracyThreshold,
                    currentDifficultyLevel = 2
                )
            }
            catalogDao.upsertExercises(definitions)

            val versions = HadafScientificCatalog.exerciseProtocols.map { spec ->
                ExerciseVersion(
                    versionId = "ver_${spec.exerciseId.id}_1_0_0",
                    exerciseId = spec.exerciseId.id,
                    versionTag = spec.exerciseId.versionTag,
                    stimulusAlgorithmHash = "SHA256-DET-${spec.exerciseId.ordinal}-V1",
                    defaultTrialCount = spec.defaultTrialCount,
                    releasedAtEpochMs = 1_767_225_600_000L
                )
            }
            catalogDao.upsertVersions(versions)

            val references = HadafScientificCatalog.scientificReferences.map { ref ->
                ScientificReference(
                    refId = ref.refId,
                    authors = ref.authors,
                    publicationYear = ref.year,
                    title = ref.title,
                    journal = ref.journal,
                    doi = ref.doi,
                    pmid = ref.pmid,
                    evidenceTier = ref.evidenceTier,
                    keyFindingFa = ref.keyFinding.fa,
                    keyFindingEn = ref.keyFinding.en
                )
            }
            catalogDao.upsertReferences(references)

            val evidenceRecords = HadafScientificCatalog.outcomeEvidenceRecords.map { ev ->
                EvidenceRecord(
                    recordId = ev.recordId,
                    exerciseId = ev.exerciseId.id,
                    outcomeNameFa = ev.outcomeMetricName.fa,
                    outcomeNameEn = ev.outcomeMetricName.en,
                    evidenceTier = ev.evidenceTier,
                    transferScope = ev.transferScope,
                    referenceIds = ev.referenceIds,
                    limitationNoteFa = ev.honestLimitationNote.fa,
                    limitationNoteEn = ev.honestLimitationNote.en
                )
            }
            catalogDao.upsertEvidenceRecords(evidenceRecords)

            val readingContents = HadafScientificCatalog.readingCorpus.map { p ->
                ReadingContent(
                    passageId = p.passageId,
                    language = p.language,
                    title = p.title,
                    categoryFa = p.category.fa,
                    categoryEn = p.category.en,
                    difficultyBand = p.difficultyBand,
                    wordCount = ReadingPsychometricsEngine.countWords(p.bodyText),
                    readabilityScore = ReadingPsychometricsEngine.computeReadabilityGrade(p.bodyText, p.language),
                    bodyText = p.bodyText,
                    recallKeywords = p.recallKeywords
                )
            }
            catalogDao.upsertReadingContents(readingContents)

            val readingQuestions = HadafScientificCatalog.readingCorpus.flatMap { p ->
                p.questions.map { q ->
                    ReadingQuestion(
                        questionId = q.questionId,
                        passageId = q.passageId,
                        cognitiveType = q.cognitiveType.name,
                        prompt = q.prompt,
                        options = q.options,
                        correctOptionIndex = q.correctOptionIndex,
                        explanation = q.explanation
                    )
                }
            }
            catalogDao.upsertReadingQuestions(readingQuestions)
        }

        val existingProfile = profileDao.getPrimaryProfile()
        if (existingProfile == null) {
            val defaultProfile = UserProfile(
                profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                displayName = "Observer • پژوهشگر",
                onboardingCompleted = false,
                baselineCompleted = false,
                primaryFocusLab = LaboratoryId.VISION,
                createdAtEpochMs = nowEpochMs,
                lastActiveEpochMs = nowEpochMs
            )
            profileDao.upsertProfile(defaultProfile)

            profileDao.upsertPreference(
                UserPreference(
                    preferenceId = HadafDatabase.DEFAULT_PREF_ID,
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    language = AppLanguage.FA,
                    darkThemeEnabled = false,
                    renderingTier = RenderingTier.ULTRA,
                    fontScaleMultiplier = 1.0f,
                    tactileSfxVolume = 0.75f,
                    ambientDroneVolume = 0.35f,
                    hapticsEnabled = true,
                    customTypingCorpus = "",
                    updatedAtEpochMs = nowEpochMs
                )
            )

            // Default Weekly Training Plan with mandatory Friday Rest Day enforcement (5 active days, 2 recovery days)
            val plan = TrainingPlan(
                planId = HadafDatabase.DEFAULT_PLAN_ID,
                profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                titleFa = "پروتکل جامع چهار آزمایشگاه (با روز بازیابی الزامی)",
                titleEn = "Balanced Quad-Lab Protocol (Mandatory Rest Enforced)",
                goalFocusLab = LaboratoryId.BRAIN,
                targetDaysPerWeek = 5,
                restDaysMask = listOf("THURSDAY", "FRIDAY"),
                isActive = true,
                createdAtEpochMs = nowEpochMs
            )
            val defaultItems = listOf(
                TrainingPlanItem("plan_item_1", plan.planId, 1, 1, ExerciseId.VISION_VISUAL_SEARCH.id, 6, false),
                TrainingPlanItem("plan_item_2", plan.planId, 1, 2, ExerciseId.BRAIN_DUAL_N_BACK.id, 8, false),
                TrainingPlanItem("plan_item_3", plan.planId, 2, 1, ExerciseId.TYPE_CHRONOMETRIC_SPRINT.id, 6, false),
                TrainingPlanItem("plan_item_4", plan.planId, 2, 2, ExerciseId.READ_PACED_CONTROLLED.id, 8, false),
                TrainingPlanItem("plan_item_5", plan.planId, 3, 1, ExerciseId.VISION_MOT.id, 7, false),
                TrainingPlanItem("plan_item_6", plan.planId, 3, 2, ExerciseId.BRAIN_TASK_SWITCHING.id, 7, false),
                // Days 4 & 5: Rest / Neural Consolidation Days
                TrainingPlanItem("plan_item_7", plan.planId, 6, 1, ExerciseId.TYPE_SYNTACTIC_ORTHOGRAPHY.id, 6, false),
                TrainingPlanItem("plan_item_8", plan.planId, 6, 2, ExerciseId.READ_DEEP_COMPREHENSION.id, 9, false),
                TrainingPlanItem("plan_item_9", plan.planId, 7, 1, ExerciseId.VISION_PERIPHERAL_UFOV.id, 6, false),
                TrainingPlanItem("plan_item_10", plan.planId, 7, 2, ExerciseId.BRAIN_INHIBITORY_CONTROL.id, 7, false)
            )
            plannerDao.replaceTrainingPlanSchedule(plan, defaultItems)

            // Real empirical data-driven milestones (zero fake XP/lootboxes)
            val milestones = listOf(
                Achievement(
                    achievementId = "ach_baseline_calibrated",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    titleFa = "کالیبراسیون خط پایه روان‌سنجی",
                    titleEn = "Psychometric Baseline Calibrated",
                    criterionFa = "تکمیل ارزیابی استاندارد خط پایه در هر چهار آزمایشگاه.",
                    criterionEn = "Complete the standardized baseline battery across all four laboratories.",
                    progressRatio = 0.0,
                    unlockedAtEpochMs = null
                ),
                Achievement(
                    achievementId = "ach_vision_dprime_2_5",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    titleFa = "حساسیت سیگنال دیداری d' ≥ 2.50",
                    titleEn = "Visual Signal Sensitivity d' ≥ 2.50",
                    criterionFa = "دستیابی به شاخص تفکیک‌پذیری d' حداقل ۲.۵۰ در آزمایشگاه بینایی بدون پاسخ پیش‌دستانه.",
                    criterionEn = "Achieve Signal Detection d' ≥ 2.50 in VISION Lab with zero anticipatory outliers.",
                    progressRatio = 0.0,
                    unlockedAtEpochMs = null
                ),
                Achievement(
                    achievementId = "ach_type_rhythm_mastery",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    titleFa = "تثبیت ریتم حرکتی (IKI CV ≤ 0.18)",
                    titleEn = "Motor Cadence Stability (IKI CV ≤ 0.18)",
                    criterionFa = "ثبت دقت بالای ۹۵٪ هم‌زمان با ضریب تغییرات فاصله بین‌کلیدی زیر ۰.۱۸.",
                    criterionEn = "Record ≥95% typing accuracy with Inter-Keystroke Interval CV ≤ 0.18.",
                    progressRatio = 0.0,
                    unlockedAtEpochMs = null
                ),
                Achievement(
                    achievementId = "ach_read_verified_err_250",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    titleFa = "نرخ مطالعه موثر تاییدشده ERR ≥ 250",
                    titleEn = "Verified Effective Reading Rate ERR ≥ 250",
                    criterionFa = "دستیابی به ERR حداقل ۲۵۰ با درک مطلب تاییدشده بالای ۸۰٪.",
                    criterionEn = "Achieve Effective Reading Rate ≥ 250 WPM with ≥80% verified comprehension.",
                    progressRatio = 0.0,
                    unlockedAtEpochMs = null
                ),
                Achievement(
                    achievementId = "ach_brain_quad_domain_10",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    titleFa = "ده جلسه تحلیل اجرایی معتبر",
                    titleEn = "10 Verified Executive Sessions",
                    criterionFa = "تکمیل ۱۰ جلسه زمان‌سنجی معتبر در آزمایشگاه کارکردهای اجرایی.",
                    criterionEn = "Complete 10 chronometrically valid sessions in BRAIN Lab.",
                    progressRatio = 0.0,
                    unlockedAtEpochMs = null
                )
            )
            profileDao.upsertAchievements(milestones)
        }
    }
}
