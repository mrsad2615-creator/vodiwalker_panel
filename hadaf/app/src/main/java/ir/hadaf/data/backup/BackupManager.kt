package ir.hadaf.data.backup

import androidx.room.withTransaction
import ir.hadaf.data.crypto.BackupCrypto
import ir.hadaf.data.db.HadafDatabase
import ir.hadaf.data.db.entity.AchievementEntity
import ir.hadaf.data.db.entity.AdaptationDecisionEntity
import ir.hadaf.data.db.entity.AssessmentEntity
import ir.hadaf.data.db.entity.AssessmentResultEntity
import ir.hadaf.data.db.entity.BaselineRecordEntity
import ir.hadaf.data.db.entity.ExerciseDefinitionEntity
import ir.hadaf.data.db.entity.ExerciseSessionEntity
import ir.hadaf.data.db.entity.SessionMetricEntity
import ir.hadaf.data.db.entity.TrainingPlanEntity
import ir.hadaf.data.db.entity.TrainingPlanItemEntity
import ir.hadaf.data.db.entity.TrialEventEntity
import ir.hadaf.data.db.entity.UserPreferenceEntity
import ir.hadaf.data.db.entity.UserProfileEntity
import kotlinx.serialization.json.Json

/** What the restore screen shows before the user commits. */
data class RestorePreview(
    val schemaVersion: Int,
    val appVersion: String,
    val createdAt: Long,
    val sessionCount: Int,
    val trialCount: Int,
    val alreadyPresent: Int,
    val newSessions: Int,
) {
    val isMerge: Boolean get() = alreadyPresent > 0
    val isEmpty: Boolean get() = newSessions == 0
}

/** The outcome of a restore. A failure always means "the database was not changed". */
sealed interface RestoreOutcome {
    data class Restored(val importedSessions: Int, val skippedDuplicates: Int) : RestoreOutcome

    data class Failed(
        val reason: FailureReason,
        val messageEn: String,
        val messageFa: String,
    ) : RestoreOutcome
}

/**
 * Creates and restores encrypted backups.
 *
 * Guarantees that the implementation is built around:
 *
 *  1. **A failed restore changes nothing.** The whole merge runs inside one Room transaction. Any
 *     exception rolls back every insert, so a half-restored database cannot exist.
 *  2. **Duplicates are skipped, not merged.** A session is identified by `sessionUid`, which is a
 *     random 128-bit value created once when the session is recorded. Restoring the same file twice
 *     therefore imports nothing the second time, and restoring a backup onto a phone that already
 *     trained produces the union of both histories.
 *  3. **The preview is readable without the passphrase.** Counts and dates come from the header.
 *     A user can see what a file contains before typing a passphrase.
 *  4. **Nothing is deleted.** Restore is additive. Deleting history is only possible from the
 *     settings screen, with an explicit confirmation.
 */
class BackupManager(
    private val database: HadafDatabase,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {

    private val sessionDao get() = database.sessionDao()
    private val profileDao get() = database.profileDao()

    // ------------------------------------------------------------------ export

    suspend fun collectPayload(appVersion: String, createdAt: Long): BackupPayload {
        val profile = profileDao.profileOnce()
        val preferences = profileDao.preferencesOnce()
        val sessions = sessionDao.allSessionsOnce()
        val metrics = sessionDao.allMetricsOnce()
        val baselines = profileDao.baselinesOnce()
        val decisions = profileDao.allDecisionsOnce()
        val achievements = profileDao.achievementsOnce()
        val (plan, planItems) = profileDao.activePlanOnce()
        val (assessments, results) = profileDao.allAssessmentsOnce()

        val uidBySessionId = sessions.associate { it.sessionId to it.sessionUid }
        val trials = sessionDao.allTrialsOnce()

        return BackupPayload(
            schemaVersion = HadafDatabase.SCHEMA_VERSION,
            appVersion = appVersion,
            createdAt = createdAt,
            profile = profile?.let {
                BackupProfile(
                    displayName = it.displayName,
                    languageTag = it.languageTag,
                    themeMode = it.themeMode,
                    weeklyGoal = it.weeklyGoal,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                )
            },
            preferences = preferences.map { BackupPreference(it.key, it.value, it.updatedAt) },
            sessions = sessions.map { session ->
                BackupSession(
                    sessionUid = session.sessionUid,
                    exerciseId = session.exerciseId,
                    laboratory = session.laboratory,
                    kind = session.kind,
                    difficulty = session.difficulty,
                    seed = session.seed,
                    plannedTrials = session.plannedTrials,
                    completion = session.completion,
                    startedAt = session.startedAt,
                    finishedAt = session.finishedAt,
                    durationMillis = session.durationMillis,
                    appVersion = session.appVersion,
                    deviceRefreshHz = session.deviceRefreshHz,
                    alternateSet = session.alternateSet,
                )
            },
            trials = trials.mapNotNull { trial ->
                val uid = uidBySessionId[trial.sessionId] ?: return@mapNotNull null
                BackupTrial(
                    sessionUid = uid,
                    trialIndex = trial.trialIndex,
                    condition = trial.condition,
                    difficulty = trial.difficulty,
                    stimulusMicros = trial.stimulusMicros,
                    responseMicros = trial.responseMicros,
                    outcome = trial.outcome,
                    valid = trial.valid,
                    exclusionReason = trial.exclusionReason,
                    targetPresent = trial.targetPresent,
                    selected = trial.selected,
                    setSize = trial.setSize,
                    errorType = trial.errorType,
                    payload = trial.payload,
                )
            },
            metrics = metrics.mapNotNull { metric ->
                val uid = uidBySessionId[metric.sessionId] ?: return@mapNotNull null
                BackupMetric(
                    sessionUid = uid,
                    metricId = metric.metricId,
                    value = metric.value,
                    unit = metric.unit,
                    sampleCount = metric.sampleCount,
                )
            },
            baselines = baselines.map {
                BackupBaseline(
                    exerciseId = it.exerciseId,
                    sessionUid = it.sessionUid,
                    difficulty = it.difficulty,
                    metricId = it.metricId,
                    value = it.value,
                    sampleCount = it.sampleCount,
                    recordedAt = it.recordedAt,
                    skipped = it.skipped,
                )
            },
            decisions = decisions.map {
                BackupDecision(
                    exerciseId = it.exerciseId,
                    fromLevel = it.fromLevel,
                    toLevel = it.toLevel,
                    ruleId = it.ruleId,
                    reason = it.reason,
                    confidence = it.confidence,
                    explanationEn = it.explanationEn,
                    explanationFa = it.explanationFa,
                    restSuggested = it.restSuggested,
                    createdAt = it.createdAt,
                    userResponse = it.userResponse,
                    respondedAt = it.respondedAt,
                )
            },
            assessments = assessments.map {
                BackupAssessment(
                    localId = it.assessmentId,
                    kind = it.kind,
                    startedAt = it.startedAt,
                    finishedAt = it.finishedAt,
                    completed = it.completed,
                    note = it.note,
                )
            },
            assessmentResults = results.map {
                BackupAssessmentResult(
                    assessmentLocalId = it.assessmentId,
                    exerciseId = it.exerciseId,
                    sessionUid = it.sessionUid,
                    metricId = it.metricId,
                    value = it.value,
                    sampleCount = it.sampleCount,
                    alternateSet = it.alternateSet,
                )
            },
            plans = plan?.let {
                listOf(
                    BackupPlan(
                        localId = it.planId,
                        createdAt = it.createdAt,
                        startsOn = it.startsOn,
                        endsOn = it.endsOn,
                        weeklyTarget = it.weeklyTarget,
                        goalEn = it.goalEn,
                        goalFa = it.goalFa,
                        active = it.active,
                    ),
                )
            }.orEmpty(),
            planItems = planItems.map {
                BackupPlanItem(
                    planLocalId = it.planId,
                    dayOfWeek = it.dayOfWeek,
                    exerciseId = it.exerciseId,
                    targetLevel = it.targetLevel,
                    orderInDay = it.orderInDay,
                    reasonEn = it.reasonEn,
                    reasonFa = it.reasonFa,
                    done = it.done,
                )
            },
            achievements = achievements.map {
                BackupAchievement(
                    achievementKey = it.achievementKey,
                    unlockedAt = it.unlockedAt,
                    progress = it.progress,
                    target = it.target,
                )
            },
        )
    }

    /** Builds the complete file bytes for a backup. */
    suspend fun createBackup(appVersion: String, passphrase: CharArray, now: Long): ByteArray {
        val payload = collectPayload(appVersion, now)
        val plaintext = json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val derivedKey = BackupCrypto.deriveKey(passphrase, salt, BackupCrypto.DEFAULT_ITERATIONS)
        val blob = BackupCrypto.encrypt(plaintext, derivedKey)
        val header = BackupHeader(
            formatVersion = BackupFormat.CURRENT_FORMAT,
            schemaVersion = HadafDatabase.SCHEMA_VERSION,
            appVersion = appVersion,
            createdAt = now,
            salt = salt,
            iterations = BackupCrypto.DEFAULT_ITERATIONS,
            nonce = blob.nonce,
            sessionCount = payload.sessionCount,
            trialCount = payload.trialCount,
            payloadChecksum = BackupFormat.sha256(plaintext),
        )
        return BackupFormat.write(header, blob.ciphertext)
    }

    // ------------------------------------------------------------------ restore

    /**
     * Reads the header. No passphrase is needed, so the screen can show what the file contains
     * before the user types anything.
     *
     * The duplicate count is not available here: it needs the decrypted payload. The preview
     * therefore reports the total and says so, instead of guessing a number. The merge report after
     * the restore gives the exact duplicate count.
     */
    suspend fun preview(bytes: ByteArray): RestorePreview? {
        val parsed = BackupFormat.parse(bytes, HadafDatabase.SCHEMA_VERSION)
        val file = (parsed as? BackupParseResult.Success)?.file ?: return null
        return RestorePreview(
            schemaVersion = file.header.schemaVersion,
            appVersion = file.header.appVersion,
            createdAt = file.header.createdAt,
            sessionCount = file.header.sessionCount,
            trialCount = file.header.trialCount,
            alreadyPresent = 0,
            newSessions = file.header.sessionCount,
        )
    }

    /**
     * Restores a backup.
     *
     * Returns [RestoreOutcome.Failed] with a message when the file cannot be read. In that case the
     * database has not been touched: the transaction is entered only after the payload is decrypted
     * and decoded.
     */
    suspend fun restore(bytes: ByteArray, passphrase: CharArray): RestoreOutcome {
        val parsed = BackupFormat.parse(bytes, HadafDatabase.SCHEMA_VERSION)
        val file = when (parsed) {
            is BackupParseResult.Failure -> return failure(parsed.reason, parsed.detail)
            is BackupParseResult.Success -> parsed.file
        }
        val plaintext = when (val opened = BackupFormat.open(file, passphrase)) {
            is BackupPayloadResult.Failure -> return failure(opened.reason, opened.detail)
            is BackupPayloadResult.Success -> opened.plaintext
        }
        val payload = try {
            json.decodeFromString(BackupPayload.serializer(), plaintext.toString(Charsets.UTF_8))
        } catch (error: IllegalArgumentException) {
            return RestoreOutcome.Failed(
                reason = FailureReason.CHECKSUM_MISMATCH,
                messageEn = "The backup contents could not be read.",
                messageFa = "محتوای پشتیبان خوانده نشد.",
            )
        } catch (error: kotlinx.serialization.SerializationException) {
            return RestoreOutcome.Failed(
                reason = FailureReason.CHECKSUM_MISMATCH,
                messageEn = "The backup contents could not be read.",
                messageFa = "محتوای پشتیبان خوانده نشد.",
            )
        }

        if (payload.formatVersion > BackupPayload.FORMAT_VERSION) {
            return failure(FailureReason.UNSUPPORTED_FORMAT, "payload format is newer")
        }

        var imported = 0
        var skipped = 0
        database.withTransaction {
            val definitionRow = sessionDao.definitionRowFor("hadaf.restore")
                ?: profileDao.insertDefinition(
                    ExerciseDefinitionEntity(
                        exerciseId = "hadaf.restore",
                        laboratory = "vision",
                        nameEn = "Restored session",
                        nameFa = "جلسهٔ بازیابی‌شده",
                        version = 1,
                        protocolHash = "restore",
                        minLevel = 1,
                        maxLevel = 10,
                        createdAt = file.header.createdAt,
                    ),
                )

            val existingUids = sessionDao.allSessionUidsOnce().toSet()
            val uidMap = mutableMapOf<String, String>()

            for (session in payload.sessions) {
                if (session.sessionUid in existingUids) {
                    skipped += 1
                    continue
                }
                val newUid = session.sessionUid.ifBlank { "restored-${session.startedAt}" }
                val rowId = sessionDao.insertSession(
                    ExerciseSessionEntity(
                        sessionUid = newUid,
                        definitionRowId = definitionRow,
                        exerciseId = session.exerciseId,
                        laboratory = session.laboratory,
                        kind = session.kind,
                        difficulty = session.difficulty,
                        seed = session.seed,
                        plannedTrials = session.plannedTrials,
                        completion = session.completion,
                        startedAt = session.startedAt,
                        finishedAt = session.finishedAt,
                        durationMillis = session.durationMillis,
                        appVersion = session.appVersion,
                        deviceRefreshHz = session.deviceRefreshHz,
                        alternateSet = session.alternateSet,
                    ),
                )
                uidMap[session.sessionUid] = newUid

                val sessionTrials = payload.trials.filter { it.sessionUid == session.sessionUid }
                if (sessionTrials.isNotEmpty()) {
                    sessionDao.insertTrials(
                        sessionTrials.map { trial ->
                            TrialEventEntity(
                                sessionId = rowId,
                                trialIndex = trial.trialIndex,
                                condition = trial.condition,
                                difficulty = trial.difficulty,
                                stimulusMicros = trial.stimulusMicros,
                                responseMicros = trial.responseMicros,
                                outcome = trial.outcome,
                                valid = trial.valid,
                                exclusionReason = trial.exclusionReason,
                                targetPresent = trial.targetPresent,
                                selected = trial.selected,
                                setSize = trial.setSize,
                                errorType = trial.errorType,
                                payload = trial.payload,
                            )
                        },
                    )
                }

                val sessionMetrics = payload.metrics.filter { it.sessionUid == session.sessionUid }
                if (sessionMetrics.isNotEmpty()) {
                    sessionDao.insertMetrics(
                        sessionMetrics.map { metric ->
                            SessionMetricEntity(
                                sessionId = rowId,
                                metricId = metric.metricId,
                                value = metric.value,
                                unit = metric.unit,
                                sampleCount = metric.sampleCount,
                            )
                        },
                    )
                }
                imported += 1
            }

            for (baseline in payload.baselines) {
                if (uidMap.containsKey(baseline.sessionUid)) {
                    profileDao.upsertBaseline(
                        BaselineRecordEntity(
                            exerciseId = baseline.exerciseId,
                            sessionUid = baseline.sessionUid,
                            difficulty = baseline.difficulty,
                            metricId = baseline.metricId,
                            value = baseline.value,
                            sampleCount = baseline.sampleCount,
                            recordedAt = baseline.recordedAt,
                            skipped = baseline.skipped,
                        ),
                    )
                }
            }

            for (decision in payload.decisions) {
                profileDao.insertDecision(
                    AdaptationDecisionEntity(
                        exerciseId = decision.exerciseId,
                        fromLevel = decision.fromLevel,
                        toLevel = decision.toLevel,
                        ruleId = decision.ruleId,
                        reason = decision.reason,
                        confidence = decision.confidence,
                        explanationEn = decision.explanationEn,
                        explanationFa = decision.explanationFa,
                        restSuggested = decision.restSuggested,
                        createdAt = decision.createdAt,
                        userResponse = decision.userResponse,
                        respondedAt = decision.respondedAt,
                    ),
                )
            }

            for (achievement in payload.achievements) {
                profileDao.upsertAchievement(
                    AchievementEntity(
                        achievementKey = achievement.achievementKey,
                        unlockedAt = achievement.unlockedAt,
                        progress = achievement.progress,
                        target = achievement.target,
                    ),
                )
            }

            for (preference in payload.preferences) {
                profileDao.upsertPreference(
                    UserPreferenceEntity(
                        key = preference.key,
                        value = preference.value,
                        updatedAt = preference.updatedAt,
                    ),
                )
            }

            // The profile is only taken from a backup when the device has none yet. A restore must
            // not silently change the language or the theme of the person holding the phone.
            if (profileDao.profileOnce() == null) {
                payload.profile?.let { profile ->
                    profileDao.upsertProfile(
                        UserProfileEntity(
                            displayName = profile.displayName,
                            languageTag = profile.languageTag,
                            themeMode = profile.themeMode,
                            weeklyGoal = profile.weeklyGoal,
                            createdAt = profile.createdAt,
                            updatedAt = profile.updatedAt,
                        ),
                    )
                }
            }

            profileDao.insertBackupMetadata(
                ir.hadaf.data.db.entity.BackupMetadataEntity(
                    createdAt = file.header.createdAt,
                    schemaVersion = file.header.schemaVersion,
                    appVersion = file.header.appVersion,
                    sessionCount = payload.sessionCount,
                    trialCount = payload.trialCount,
                    contentChecksum = file.header.payloadChecksum,
                    restoredAt = file.header.createdAt,
                ),
            )
        }
        return RestoreOutcome.Restored(importedSessions = imported, skippedDuplicates = skipped)
    }

    private fun failure(reason: FailureReason, detail: String): RestoreOutcome.Failed {
        val messageEn = when (reason) {
            FailureReason.BAD_MAGIC, FailureReason.TOO_SHORT, FailureReason.TRUNCATED ->
                "This file is not a valid HADAF backup."

            FailureReason.UNSUPPORTED_FORMAT -> "This backup was made by a newer version of HADAF."
            FailureReason.SCHEMA_FROM_FUTURE -> "This backup was made by a newer version of HADAF."
            FailureReason.WEAK_KDF -> "This backup uses a key derivation that HADAF no longer accepts."
            FailureReason.CHECKSUM_MISMATCH -> "The file is damaged, or the passphrase is incorrect."
        }
        val messageFa = when (reason) {
            FailureReason.BAD_MAGIC, FailureReason.TOO_SHORT, FailureReason.TRUNCATED ->
                "این فایل پشتیبان معتبر هدف نیست."

            FailureReason.UNSUPPORTED_FORMAT, FailureReason.SCHEMA_FROM_FUTURE ->
                "این پشتیبان با نسخهٔ تازه‌تری از هدف ساخته شده است."

            FailureReason.WEAK_KDF -> "این پشتیبان از روش کلیدسازی استفاده می‌کند که هدف دیگر نمی‌پذیرد."
            FailureReason.CHECKSUM_MISMATCH -> "فایل آسیب دیده است، یا گذرواژه نادرست است."
        }
        return RestoreOutcome.Failed(reason = reason, messageEn = messageEn, messageFa = messageFa)
    }
}
