package ir.hadaf.data.backup

import kotlinx.serialization.Serializable

/**
 * The user data that a backup contains.
 *
 * Bundled content (exercise definitions, scientific references, reading texts) is **not** included:
 * it ships with the application, it is versioned with the application, and copying it into every
 * backup would triple the file size without adding anything.
 *
 * Every list is a plain DTO. The mapper in [BackupMapper] converts between these DTOs and the Room
 * entities, and that mapper is the only place where the two representations can drift.
 */
@Serializable
data class BackupPayload(
    val formatVersion: Int = FORMAT_VERSION,
    val schemaVersion: Int,
    val appVersion: String,
    val createdAt: Long,
    val profile: BackupProfile?,
    val preferences: List<BackupPreference>,
    val sessions: List<BackupSession>,
    val trials: List<BackupTrial>,
    val metrics: List<BackupMetric>,
    val baselines: List<BackupBaseline>,
    val decisions: List<BackupDecision>,
    val assessments: List<BackupAssessment>,
    val assessmentResults: List<BackupAssessmentResult>,
    val plans: List<BackupPlan>,
    val planItems: List<BackupPlanItem>,
    val achievements: List<BackupAchievement>,
) {
    /** The number of sessions in the file. Used by the restore preview. */
    val sessionCount: Int get() = sessions.size

    /** The number of raw trials in the file. */
    val trialCount: Int get() = trials.size

    companion object {
        /** The backup file format. A change means an older HADAF cannot read the new file. */
        const val FORMAT_VERSION: Int = 1
    }
}

@Serializable
data class BackupProfile(
    val displayName: String,
    val languageTag: String,
    val themeMode: String,
    val weeklyGoal: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class BackupPreference(val key: String, val value: String, val updatedAt: Long)

@Serializable
data class BackupSession(
    val sessionUid: String,
    val exerciseId: String,
    val laboratory: String,
    val kind: String,
    val difficulty: Int,
    val seed: Long,
    val plannedTrials: Int,
    val completion: String,
    val startedAt: Long,
    val finishedAt: Long,
    val durationMillis: Long,
    val appVersion: String,
    val deviceRefreshHz: Float,
    val alternateSet: Boolean,
)

@Serializable
data class BackupTrial(
    val sessionUid: String,
    val trialIndex: Int,
    val condition: String,
    val difficulty: Int,
    val stimulusMicros: Long,
    val responseMicros: Long,
    val outcome: String,
    val valid: Boolean,
    val exclusionReason: String?,
    val targetPresent: Boolean?,
    val selected: Boolean?,
    val setSize: Int?,
    val errorType: String?,
    val payload: String?,
)

@Serializable
data class BackupMetric(
    val sessionUid: String,
    val metricId: String,
    val value: Double,
    val unit: String,
    val sampleCount: Int,
)

@Serializable
data class BackupBaseline(
    val exerciseId: String,
    val sessionUid: String,
    val difficulty: Int,
    val metricId: String,
    val value: Double,
    val sampleCount: Int,
    val recordedAt: Long,
    val skipped: Boolean,
)

@Serializable
data class BackupDecision(
    val exerciseId: String,
    val fromLevel: Int,
    val toLevel: Int,
    val ruleId: String,
    val reason: String,
    val confidence: String,
    val explanationEn: String,
    val explanationFa: String,
    val restSuggested: Boolean,
    val createdAt: Long,
    val userResponse: String?,
    val respondedAt: Long?,
)

@Serializable
data class BackupAssessment(
    val localId: Long,
    val kind: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val completed: Boolean,
    val note: String?,
)

@Serializable
data class BackupAssessmentResult(
    val assessmentLocalId: Long,
    val exerciseId: String,
    val sessionUid: String,
    val metricId: String,
    val value: Double,
    val sampleCount: Int,
    val alternateSet: Boolean,
)

@Serializable
data class BackupPlan(
    val localId: Long,
    val createdAt: Long,
    val startsOn: Long,
    val endsOn: Long,
    val weeklyTarget: Int,
    val goalEn: String,
    val goalFa: String,
    val active: Boolean,
)

@Serializable
data class BackupPlanItem(
    val planLocalId: Long,
    val dayOfWeek: Int,
    val exerciseId: String,
    val targetLevel: Int,
    val orderInDay: Int,
    val reasonEn: String,
    val reasonFa: String,
    val done: Boolean,
)

@Serializable
data class BackupAchievement(
    val achievementKey: String,
    val unlockedAt: Long?,
    val progress: Int,
    val target: Int,
)
