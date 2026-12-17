package com.hadaf.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.EvidenceTier
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.model.TransferScope

/**
 * Room TypeConverters for strongly typed domain enumerations and delimited lists.
 */
class HadafTypeConverters {
    @TypeConverter
    fun fromAppLanguage(value: AppLanguage): String = value.name

    @TypeConverter
    fun toAppLanguage(value: String): AppLanguage =
        runCatching { AppLanguage.valueOf(value) }.getOrDefault(AppLanguage.EN)

    @TypeConverter
    fun fromLaboratoryId(value: LaboratoryId): String = value.name

    @TypeConverter
    fun toLaboratoryId(value: String): LaboratoryId = LaboratoryId.valueOf(value)

    @TypeConverter
    fun fromEvidenceTier(value: EvidenceTier): String = value.name

    @TypeConverter
    fun toEvidenceTier(value: String): EvidenceTier = EvidenceTier.valueOf(value)

    @TypeConverter
    fun fromTransferScope(value: TransferScope): String = value.name

    @TypeConverter
    fun toTransferScope(value: String): TransferScope = TransferScope.valueOf(value)

    @TypeConverter
    fun fromOutlierFlag(value: OutlierFlag): String = value.name

    @TypeConverter
    fun toOutlierFlag(value: String): OutlierFlag =
        runCatching { OutlierFlag.valueOf(value) }.getOrDefault(OutlierFlag.VALID)

    @TypeConverter
    fun fromRenderingTier(value: RenderingTier): String = value.name

    @TypeConverter
    fun toRenderingTier(value: String): RenderingTier =
        runCatching { RenderingTier.valueOf(value) }.getOrDefault(RenderingTier.ULTRA)

    @TypeConverter
    fun fromAdaptationAction(value: AdaptationUserAction): String = value.name

    @TypeConverter
    fun toAdaptationAction(value: String): AdaptationUserAction =
        runCatching { AdaptationUserAction.valueOf(value) }.getOrDefault(AdaptationUserAction.PENDING)

    @TypeConverter
    fun fromSeedDomain(value: StimulusSeedDomain): String = value.name

    @TypeConverter
    fun toSeedDomain(value: String): StimulusSeedDomain =
        runCatching { StimulusSeedDomain.valueOf(value) }.getOrDefault(StimulusSeedDomain.ADAPTIVE_TRAINING)

    @TypeConverter
    fun fromStringList(values: List<String>): String = values.joinToString(separator = "\u001F")

    @TypeConverter
    fun toStringList(serialized: String): List<String> =
        if (serialized.isEmpty()) emptyList() else serialized.split("\u001F")
}

// 1. UserProfile
@Entity(
    tableName = "user_profiles",
    indices = [Index(value = ["created_at_epoch_ms"])]
)
data class UserProfile(
    @PrimaryKey
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "onboarding_completed")
    val onboardingCompleted: Boolean,
    @ColumnInfo(name = "baseline_completed")
    val baselineCompleted: Boolean,
    @ColumnInfo(name = "primary_focus_lab")
    val primaryFocusLab: LaboratoryId,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "last_active_epoch_ms")
    val lastActiveEpochMs: Long
)

// 2. ExerciseDefinition
@Entity(
    tableName = "exercise_definitions",
    indices = [
        Index(value = ["laboratory_id", "order_in_lab"]),
        Index(value = ["evidence_tier"])
    ]
)
data class ExerciseDefinition(
    @PrimaryKey
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "laboratory_id")
    val laboratoryId: LaboratoryId,
    @ColumnInfo(name = "order_in_lab")
    val orderInLab: Int,
    @ColumnInfo(name = "name_fa")
    val nameFa: String,
    @ColumnInfo(name = "name_en")
    val nameEn: String,
    @ColumnInfo(name = "tagline_fa")
    val taglineFa: String,
    @ColumnInfo(name = "tagline_en")
    val taglineEn: String,
    @ColumnInfo(name = "mechanism_fa")
    val mechanismFa: String,
    @ColumnInfo(name = "mechanism_en")
    val mechanismEn: String,
    @ColumnInfo(name = "limitation_fa")
    val limitationFa: String,
    @ColumnInfo(name = "limitation_en")
    val limitationEn: String,
    @ColumnInfo(name = "evidence_tier")
    val evidenceTier: EvidenceTier,
    @ColumnInfo(name = "target_accuracy")
    val targetAccuracy: Double,
    @ColumnInfo(name = "current_difficulty_level")
    val currentDifficultyLevel: Int,
    /**
     * How many stages of this protocol's 36-stage ladder are cleared.
     *
     * The ladder itself lives in `StageLadder` (domain, pure); this column only records how far
     * the user has walked it. [currentDifficultyLevel] is kept as the engine load of the stage
     * that is open right now, so nothing downstream has to learn a new unit.
     */
    @ColumnInfo(name = "cleared_stages", defaultValue = "0")
    val clearedStages: Int = 0,
    /** The stage the user is standing on (1 … 36); always `clearedStages + 1`, capped at 36. */
    @ColumnInfo(name = "current_stage", defaultValue = "1")
    val currentStage: Int = 1
)

// 3. ExerciseVersion
@Entity(
    tableName = "exercise_versions",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["exercise_id", "version_tag"], unique = true)
    ]
)
data class ExerciseVersion(
    @PrimaryKey
    @ColumnInfo(name = "version_id")
    val versionId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "version_tag")
    val versionTag: String,
    @ColumnInfo(name = "stimulus_algorithm_hash")
    val stimulusAlgorithmHash: String,
    @ColumnInfo(name = "default_trial_count")
    val defaultTrialCount: Int,
    @ColumnInfo(name = "released_at_epoch_ms")
    val releasedAtEpochMs: Long
)

// 4. ExerciseSession
@Entity(
    tableName = "exercise_sessions",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = ExerciseVersion::class,
            parentColumns = ["version_id"],
            childColumns = ["version_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["profile_id", "started_at_epoch_ms"]),
        Index(value = ["exercise_id", "started_at_epoch_ms"]),
        Index(value = ["version_id"])
    ]
)
data class ExerciseSession(
    @PrimaryKey
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "version_id")
    val versionId: String,
    @ColumnInfo(name = "laboratory_id")
    val laboratoryId: LaboratoryId,
    @ColumnInfo(name = "difficulty_level")
    val difficultyLevel: Int,
    @ColumnInfo(name = "seed_domain")
    val seedDomain: StimulusSeedDomain,
    @ColumnInfo(name = "deterministic_seed")
    val deterministicSeed: Long,
    @ColumnInfo(name = "is_practice")
    val isPractice: Boolean,
    @ColumnInfo(name = "started_at_epoch_ms")
    val startedAtEpochMs: Long,
    @ColumnInfo(name = "completed_at_epoch_ms")
    val completedAtEpochMs: Long,
    @ColumnInfo(name = "duration_nanos")
    val durationNanos: Long
)

// 5. TrialEvent (Immutable Append-Only Raw Ledger!)
@Entity(
    tableName = "trial_events",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseSession::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["session_id", "trial_index"], unique = true),
        Index(value = ["outlier_flag"])
    ]
)
data class TrialEvent(
    @PrimaryKey
    @ColumnInfo(name = "event_id")
    val eventId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "trial_index")
    val trialIndex: Int,
    @ColumnInfo(name = "stimulus_onset_nanos")
    val stimulusOnsetNanos: Long,
    @ColumnInfo(name = "response_timestamp_nanos")
    val responseTimestampNanos: Long?,
    @ColumnInfo(name = "reaction_time_nanos")
    val reactionTimeNanos: Long?,
    @ColumnInfo(name = "is_signal_trial")
    val isSignalTrial: Boolean,
    @ColumnInfo(name = "user_responded_signal")
    val userRespondedSignal: Boolean,
    @ColumnInfo(name = "is_correct")
    val isCorrect: Boolean,
    @ColumnInfo(name = "condition_tag")
    val conditionTag: String,
    @ColumnInfo(name = "eccentricity_deg")
    val eccentricityDeg: Double,
    @ColumnInfo(name = "outlier_flag")
    val outlierFlag: OutlierFlag,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String
)

// 6. SessionMetric (Derived Telemetry Summary, strictly decoupled from raw TrialEvent)
@Entity(
    tableName = "session_metrics",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseSession::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["session_id"], unique = true),
        Index(value = ["primary_score"])
    ]
)
data class SessionMetric(
    @PrimaryKey
    @ColumnInfo(name = "metric_id")
    val metricId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "accuracy")
    val accuracy: Double,
    @ColumnInfo(name = "primary_score")
    val primaryScore: Double,
    @ColumnInfo(name = "d_prime")
    val dPrime: Double?,
    @ColumnInfo(name = "response_bias_beta")
    val responseBiasBeta: Double?,
    @ColumnInfo(name = "median_rt_ms")
    val medianRtMs: Double?,
    @ColumnInfo(name = "iqr_rt_ms")
    val iqrRtMs: Double?,
    @ColumnInfo(name = "inverse_efficiency_ms")
    val inverseEfficiencyMs: Double?,
    @ColumnInfo(name = "cowan_k")
    val cowanK: Double?,
    @ColumnInfo(name = "switch_cost_ms")
    val switchCostMs: Double?,
    @ColumnInfo(name = "congruence_effect_ms")
    val congruenceEffectMs: Double?,
    @ColumnInfo(name = "net_wpm")
    val netWpm: Double?,
    @ColumnInfo(name = "gross_wpm")
    val grossWpm: Double?,
    @ColumnInfo(name = "iki_cv")
    val ikiCv: Double?,
    @ColumnInfo(name = "effective_reading_rate")
    val effectiveReadingRate: Double?,
    @ColumnInfo(name = "is_valid_for_personal_record")
    val isValidForPersonalRecord: Boolean,
    @ColumnInfo(name = "extended_metrics_json")
    val extendedMetricsJson: String
)

// 7. Assessment
@Entity(
    tableName = "assessments",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["profile_id", "completed_at_epoch_ms"]),
        Index(value = ["assessment_type"])
    ]
)
data class Assessment(
    @PrimaryKey
    @ColumnInfo(name = "assessment_id")
    val assessmentId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "assessment_type")
    val assessmentType: String, // "BASELINE", "STANDARDIZED_INDEPENDENT", "DELAYED_RETENTION"
    @ColumnInfo(name = "seed_domain")
    val seedDomain: StimulusSeedDomain,
    @ColumnInfo(name = "started_at_epoch_ms")
    val startedAtEpochMs: Long,
    @ColumnInfo(name = "completed_at_epoch_ms")
    val completedAtEpochMs: Long,
    @ColumnInfo(name = "composite_index")
    val compositeIndex: Double
)

// 8. AssessmentResult
@Entity(
    tableName = "assessment_results",
    foreignKeys = [
        ForeignKey(
            entity = Assessment::class,
            parentColumns = ["assessment_id"],
            childColumns = ["assessment_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["assessment_id", "laboratory_id"]),
        Index(value = ["exercise_id"])
    ]
)
data class AssessmentResult(
    @PrimaryKey
    @ColumnInfo(name = "result_id")
    val resultId: String,
    @ColumnInfo(name = "assessment_id")
    val assessmentId: String,
    @ColumnInfo(name = "laboratory_id")
    val laboratoryId: LaboratoryId,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "normalized_score")
    val normalizedScore: Double,
    @ColumnInfo(name = "accuracy")
    val accuracy: Double,
    @ColumnInfo(name = "median_rt_ms")
    val medianRtMs: Double,
    @ColumnInfo(name = "diagnostic_note_fa")
    val diagnosticNoteFa: String,
    @ColumnInfo(name = "diagnostic_note_en")
    val diagnosticNoteEn: String
)

// 9. BaselineRecord
@Entity(
    tableName = "baseline_records",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["profile_id", "exercise_id"], unique = true)
    ]
)
data class BaselineRecord(
    @PrimaryKey
    @ColumnInfo(name = "baseline_id")
    val baselineId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "laboratory_id")
    val laboratoryId: LaboratoryId,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "initial_difficulty")
    val initialDifficulty: Int,
    @ColumnInfo(name = "baseline_primary_score")
    val baselinePrimaryScore: Double,
    @ColumnInfo(name = "baseline_accuracy")
    val baselineAccuracy: Double,
    @ColumnInfo(name = "recorded_at_epoch_ms")
    val recordedAtEpochMs: Long
)

// 10. AdaptationDecision (Glass-Box Explainable Bayesian/Staircase Ledger)
@Entity(
    tableName = "adaptation_decisions",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseSession::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["session_id"], unique = true),
        Index(value = ["exercise_id", "created_at_epoch_ms"])
    ]
)
data class AdaptationDecision(
    @PrimaryKey
    @ColumnInfo(name = "decision_id")
    val decisionId: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "previous_difficulty")
    val previousDifficulty: Int,
    @ColumnInfo(name = "recommended_difficulty")
    val recommendedDifficulty: Int,
    @ColumnInfo(name = "effective_difficulty")
    val effectiveDifficulty: Int,
    @ColumnInfo(name = "staircase_estimate")
    val staircaseEstimate: Double,
    @ColumnInfo(name = "quest_posterior_mean")
    val questPosteriorMean: Double,
    @ColumnInfo(name = "quest_posterior_sd")
    val questPosteriorSd: Double,
    @ColumnInfo(name = "fatigue_detected")
    val fatigueDetected: Boolean,
    @ColumnInfo(name = "confidence_score")
    val confidenceScore: Double,
    @ColumnInfo(name = "user_action")
    val userAction: AdaptationUserAction,
    @ColumnInfo(name = "rationale_fa")
    val rationaleFa: String,
    @ColumnInfo(name = "rationale_en")
    val rationaleEn: String,
    @ColumnInfo(name = "factors_fa")
    val factorsFa: List<String>,
    @ColumnInfo(name = "factors_en")
    val factorsEn: List<String>,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long
)

// 11. TrainingPlan
@Entity(
    tableName = "training_plans",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["profile_id", "is_active"])
    ]
)
data class TrainingPlan(
    @PrimaryKey
    @ColumnInfo(name = "plan_id")
    val planId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "title_fa")
    val titleFa: String,
    @ColumnInfo(name = "title_en")
    val titleEn: String,
    @ColumnInfo(name = "goal_focus_lab")
    val goalFocusLab: LaboratoryId,
    @ColumnInfo(name = "target_days_per_week")
    val targetDaysPerWeek: Int, // Capped <= 6 to enforce mandatory recovery rest day!
    @ColumnInfo(name = "rest_days_mask")
    val restDaysMask: List<String>, // e.g. ["FRIDAY"]
    @ColumnInfo(name = "is_active")
    val isActive: Boolean,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long
)

// 12. TrainingPlanItem
@Entity(
    tableName = "training_plan_items",
    foreignKeys = [
        ForeignKey(
            entity = TrainingPlan::class,
            parentColumns = ["plan_id"],
            childColumns = ["plan_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["plan_id", "day_of_week", "slot_order"]),
        Index(value = ["exercise_id"])
    ]
)
data class TrainingPlanItem(
    @PrimaryKey
    @ColumnInfo(name = "item_id")
    val itemId: String,
    @ColumnInfo(name = "plan_id")
    val planId: String,
    @ColumnInfo(name = "day_of_week")
    val dayOfWeek: Int, // 1 (Monday) .. 7 (Sunday)
    @ColumnInfo(name = "slot_order")
    val slotOrder: Int,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "target_minutes")
    val targetMinutes: Int,
    @ColumnInfo(name = "completed_this_cycle")
    val completedThisCycle: Boolean
)

// 13. Achievement (Strictly Data-Driven Empirical Milestones; Zero Fake Gamification)
@Entity(
    tableName = "achievements",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["profile_id", "unlocked_at_epoch_ms"])
    ]
)
data class Achievement(
    @PrimaryKey
    @ColumnInfo(name = "achievement_id")
    val achievementId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "title_fa")
    val titleFa: String,
    @ColumnInfo(name = "title_en")
    val titleEn: String,
    @ColumnInfo(name = "criterion_fa")
    val criterionFa: String,
    @ColumnInfo(name = "criterion_en")
    val criterionEn: String,
    @ColumnInfo(name = "progress_ratio")
    val progressRatio: Double,
    @ColumnInfo(name = "unlocked_at_epoch_ms")
    val unlockedAtEpochMs: Long?
)

// 14. ScientificReference
@Entity(
    tableName = "scientific_references",
    indices = [
        Index(value = ["doi"], unique = true),
        Index(value = ["evidence_tier"])
    ]
)
data class ScientificReference(
    @PrimaryKey
    @ColumnInfo(name = "ref_id")
    val refId: String,
    @ColumnInfo(name = "authors")
    val authors: String,
    @ColumnInfo(name = "publication_year")
    val publicationYear: Int,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "journal")
    val journal: String,
    @ColumnInfo(name = "doi")
    val doi: String,
    @ColumnInfo(name = "pmid")
    val pmid: String?,
    @ColumnInfo(name = "evidence_tier")
    val evidenceTier: EvidenceTier,
    @ColumnInfo(name = "key_finding_fa")
    val keyFindingFa: String,
    @ColumnInfo(name = "key_finding_en")
    val keyFindingEn: String
)

// 15. EvidenceRecord
@Entity(
    tableName = "evidence_records",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseDefinition::class,
            parentColumns = ["exercise_id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["exercise_id", "transfer_scope"]),
        Index(value = ["evidence_tier"])
    ]
)
data class EvidenceRecord(
    @PrimaryKey
    @ColumnInfo(name = "record_id")
    val recordId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "outcome_name_fa")
    val outcomeNameFa: String,
    @ColumnInfo(name = "outcome_name_en")
    val outcomeNameEn: String,
    @ColumnInfo(name = "evidence_tier")
    val evidenceTier: EvidenceTier,
    @ColumnInfo(name = "transfer_scope")
    val transferScope: TransferScope,
    @ColumnInfo(name = "reference_ids")
    val referenceIds: List<String>,
    @ColumnInfo(name = "limitation_note_fa")
    val limitationNoteFa: String,
    @ColumnInfo(name = "limitation_note_en")
    val limitationNoteEn: String
)

// 16. ReadingContent
@Entity(
    tableName = "reading_contents",
    indices = [
        Index(value = ["language", "difficulty_band"])
    ]
)
data class ReadingContent(
    @PrimaryKey
    @ColumnInfo(name = "passage_id")
    val passageId: String,
    @ColumnInfo(name = "language")
    val language: AppLanguage,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "category_fa")
    val categoryFa: String,
    @ColumnInfo(name = "category_en")
    val categoryEn: String,
    @ColumnInfo(name = "difficulty_band")
    val difficultyBand: Int,
    @ColumnInfo(name = "word_count")
    val wordCount: Int,
    @ColumnInfo(name = "readability_score")
    val readabilityScore: Double,
    @ColumnInfo(name = "body_text")
    val bodyText: String,
    @ColumnInfo(name = "recall_keywords")
    val recallKeywords: List<String>
)

// 17. ReadingQuestion
@Entity(
    tableName = "reading_questions",
    foreignKeys = [
        ForeignKey(
            entity = ReadingContent::class,
            parentColumns = ["passage_id"],
            childColumns = ["passage_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["passage_id"])
    ]
)
data class ReadingQuestion(
    @PrimaryKey
    @ColumnInfo(name = "question_id")
    val questionId: String,
    @ColumnInfo(name = "passage_id")
    val passageId: String,
    @ColumnInfo(name = "cognitive_type")
    val cognitiveType: String,
    @ColumnInfo(name = "prompt")
    val prompt: String,
    @ColumnInfo(name = "options")
    val options: List<String>,
    @ColumnInfo(name = "correct_option_index")
    val correctOptionIndex: Int,
    @ColumnInfo(name = "explanation")
    val explanation: String
)

// 18. UserPreference
@Entity(
    tableName = "user_preferences",
    foreignKeys = [
        ForeignKey(
            entity = UserProfile::class,
            parentColumns = ["profile_id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["profile_id"], unique = true)
    ]
)
data class UserPreference(
    @PrimaryKey
    @ColumnInfo(name = "preference_id")
    val preferenceId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "language")
    val language: AppLanguage,
    @ColumnInfo(name = "dark_theme_enabled")
    val darkThemeEnabled: Boolean,
    @ColumnInfo(name = "rendering_tier")
    val renderingTier: RenderingTier,
    @ColumnInfo(name = "font_scale_multiplier")
    val fontScaleMultiplier: Float,
    @ColumnInfo(name = "tactile_sfx_volume")
    val tactileSfxVolume: Float,
    @ColumnInfo(name = "ambient_drone_volume")
    val ambientDroneVolume: Float,
    @ColumnInfo(name = "haptics_enabled")
    val hapticsEnabled: Boolean,
    @ColumnInfo(name = "custom_typing_corpus")
    val customTypingCorpus: String,
    /** Local reminder, off until the person turns it on themselves. */
    @ColumnInfo(name = "reminder_enabled")
    val reminderEnabled: Boolean = false,
    @ColumnInfo(name = "reminder_from_hour")
    val reminderFromHour: Int = 19,
    @ColumnInfo(name = "reminder_to_hour")
    val reminderToHour: Int = 21,
    /** Bits 0..6 = ISO weekdays 1..7; Monday–Friday by default. */
    @ColumnInfo(name = "reminder_weekdays_mask")
    val reminderWeekdaysMask: Int = 0b0011111,
    /** Opt-in flag for the local instrumentation log — never uploaded, never required. */
    @ColumnInfo(name = "ux_events_enabled")
    val uxEventsEnabled: Boolean = true,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)

// 20. UxEvent — local-only measurement of each surface, so a section can be judged instead of guessed.
@Entity(
    tableName = "ux_events",
    indices = [
        Index(value = ["section", "epoch_day"]),
        Index(value = ["event_name", "created_at_epoch_ms"]),
        Index(value = ["created_at_epoch_ms"])
    ]
)
data class UxEvent(
    @PrimaryKey
    @ColumnInfo(name = "event_id")
    val eventId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    /** One of [com.hadaf.domain.psychometrics.goal.UxEventName]. */
    @ColumnInfo(name = "event_name")
    val eventName: String,
    /** Home, Arena, Analytics, Library, Settings, Journey, Onboarding. */
    @ColumnInfo(name = "section")
    val section: String,
    @ColumnInfo(name = "epoch_day")
    val epochDay: Long,
    /** A count, a duration or an accuracy — whatever the event measures, never a guess. */
    @ColumnInfo(name = "numeric_value")
    val numericValue: Double? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long
)

// 19. BackupMetadata
@Entity(
    tableName = "backup_metadata",
    indices = [
        Index(value = ["created_at_epoch_ms"])
    ]
)
data class BackupMetadata(
    @PrimaryKey
    @ColumnInfo(name = "backup_id")
    val backupId: String,
    @ColumnInfo(name = "operation_type")
    val operationType: String, // "EXPORT" or "RESTORE"
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "sha256_checksum")
    val sha256Checksum: String,
    @ColumnInfo(name = "session_record_count")
    val sessionRecordCount: Int,
    @ColumnInfo(name = "trial_event_count")
    val trialEventCount: Int,
    @ColumnInfo(name = "byte_size")
    val byteSize: Int,
    @ColumnInfo(name = "integrity_verified")
    val integrityVerified: Boolean,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long
)

// 21. XpAward — momentum as an append-only ledger, never as a recomputed total.
//
// A total that is recomputed from rules will change the day a rule changes, and every past week then
// silently rewrites itself. One row per paid event keeps the history fixed: the league reads the same
// rows it wrote, and a receipt can always be reconstructed from what was actually paid.
@Entity(
    tableName = "xp_awards",
    indices = [
        Index(value = ["profile_id", "epoch_day"]),
        Index(value = ["kind"]),
        Index(value = ["created_at_epoch_ms"])
    ]
)
data class XpAward(
    @PrimaryKey
    @ColumnInfo(name = "award_id")
    val awardId: String,
    @ColumnInfo(name = "profile_id")
    val profileId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    /** The stage the run was on; 0 for the session line itself and for backfilled rows. */
    @ColumnInfo(name = "stage")
    val stage: Int,
    /** One of [com.hadaf.domain.psychometrics.goal.Momentum.Receipt.Event]. */
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "xp")
    val xp: Int,
    @ColumnInfo(name = "epoch_day")
    val epochDay: Long,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long
)
