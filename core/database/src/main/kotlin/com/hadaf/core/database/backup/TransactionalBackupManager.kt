package com.hadaf.core.database.backup

import androidx.room.withTransaction
import com.hadaf.core.database.HadafDatabase
import com.hadaf.core.database.HadafDatabaseSeeder
import com.hadaf.core.database.entity.Achievement
import com.hadaf.core.database.entity.AdaptationDecision
import com.hadaf.core.database.entity.Assessment
import com.hadaf.core.database.entity.AssessmentResult
import com.hadaf.core.database.entity.BackupMetadata
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.entity.ExerciseSession
import com.hadaf.core.database.entity.SessionMetric
import com.hadaf.core.database.entity.TrainingPlan
import com.hadaf.core.database.entity.TrainingPlanItem
import com.hadaf.core.database.entity.TrialEvent
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.XpAward
import com.hadaf.core.database.entity.UserProfile
import com.hadaf.core.security.BackupDecryptionOutcome
import com.hadaf.core.security.HadafEncryptedBackupCodec
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Isolated in-memory Restore Preview model displayed to the user BEFORE committing any database write.
 */
data class RestorePreviewSummary(
    val schemaVersion: Int,
    val exportTimestampEpochMs: Long,
    val sha256ChecksumHex: String,
    val archiveByteSize: Int,
    val profileCount: Int,
    val sessionCount: Int,
    val trialEventCount: Int,
    val assessmentCount: Int,
    val adaptationCount: Int,
    val earliestSessionEpochMs: Long?,
    val latestSessionEpochMs: Long?,
    val integrityVerified: Boolean
)

sealed interface RestorePreviewOutcome {
    class ReadyForRestore internal constructor(
        val summary: RestorePreviewSummary,
        internal val parsedSnapshot: ParsedVaultSnapshot
    ) : RestorePreviewOutcome

    data class InvalidBackup(
        val errorCode: String,
        val message: String
    ) : RestorePreviewOutcome
}

internal data class ParsedVaultSnapshot(
    val profiles: List<UserProfile>,
    val preferences: List<UserPreference>,
    val difficultyOverrides: Map<String, Int>,
    val sessions: List<ExerciseSession>,
    val trialEvents: List<TrialEvent>,
    val metrics: List<SessionMetric>,
    val adaptations: List<AdaptationDecision>,
    val assessments: List<Assessment>,
    val assessmentResults: List<AssessmentResult>,
    val baselines: List<BaselineRecord>,
    val plans: List<TrainingPlan>,
    val planItems: List<TrainingPlanItem>,
    val achievements: List<Achievement>,
    val stageProgress: List<Triple<String, Int, Int>> = emptyList(),
    val xpAwards: List<XpAward> = emptyList()
)

/**
 * Cryptographic Backup & Transactional Restore Engine (Stage 8 / OWASP MASVS).
 */
class TransactionalBackupManager(
    private val database: HadafDatabase
) {
    /**
     * Exports the entire local cognitive ledger into an AES-256-GCM encrypted archive (`*.hdfbak`)
     * and logs a verified BackupMetadata entry.
     */
    suspend fun exportEncryptedBackup(
        passphrase: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<ByteArray, BackupMetadata> = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database, nowEpochMs)

        val profiles = database.profileDao().getAllProfiles()
        val preferences = database.profileDao().getAllPreferences()
        val exercises = database.catalogDao().getAllExercises()
        val sessions = database.sessionDao().getAllSessionsRaw()
        val trials = database.sessionDao().getAllTrialEvents()
        val metrics = database.sessionDao().getAllMetricsRaw()
        val adaptations = database.sessionDao().getAllAdaptationsRaw()
        val assessments = database.assessmentAndPlannerDao().getAllAssessmentsRaw()
        val assessmentResults = database.assessmentAndPlannerDao().getAllAssessmentResultsRaw()
        val baselines = database.assessmentAndPlannerDao().getAllBaselinesRaw()
        val plans = database.assessmentAndPlannerDao().getAllPlansRaw()
        val planItems = database.assessmentAndPlannerDao().getAllPlanItemsRaw()
        val achievements = database.profileDao().getAllAchievements()

        val root = JSONObject().apply {
            put("schemaVersion", HadafDatabase.SCHEMA_VERSION)
            put("exportedAtEpochMs", nowEpochMs)

            put("profiles", JSONArray().apply {
                profiles.forEach { p ->
                    put(JSONObject().apply {
                        put("profileId", p.profileId)
                        put("displayName", p.displayName)
                        put("onboardingCompleted", p.onboardingCompleted)
                        put("baselineCompleted", p.baselineCompleted)
                        put("primaryFocusLab", p.primaryFocusLab.name)
                        put("createdAtEpochMs", p.createdAtEpochMs)
                        put("lastActiveEpochMs", p.lastActiveEpochMs)
                    })
                }
            })

            put("preferences", JSONArray().apply {
                preferences.forEach { pref ->
                    put(JSONObject().apply {
                        put("preferenceId", pref.preferenceId)
                        put("profileId", pref.profileId)
                        put("language", pref.language.name)
                        put("darkThemeEnabled", pref.darkThemeEnabled)
                        put("renderingTier", pref.renderingTier.name)
                        put("fontScaleMultiplier", pref.fontScaleMultiplier.toDouble())
                        put("tactileSfxVolume", pref.tactileSfxVolume.toDouble())
                        put("ambientDroneVolume", pref.ambientDroneVolume.toDouble())
                        put("hapticsEnabled", pref.hapticsEnabled)
                        put("customTypingCorpus", pref.customTypingCorpus)
                        // v4 settings travel with the backup; the measurement log deliberately does not.
                        put("reminderEnabled", pref.reminderEnabled)
                        put("reminderFromHour", pref.reminderFromHour)
                        put("reminderToHour", pref.reminderToHour)
                        put("reminderWeekdaysMask", pref.reminderWeekdaysMask)
                        put("uxEventsEnabled", pref.uxEventsEnabled)
                        put("updatedAtEpochMs", pref.updatedAtEpochMs)
                    })
                }
            })

            put("exerciseLevels", JSONObject().apply {
                exercises.forEach { ex -> put(ex.exerciseId, ex.currentDifficultyLevel) }
            })

            put("sessions", JSONArray().apply {
                sessions.forEach { s ->
                    put(JSONObject().apply {
                        put("sessionId", s.sessionId)
                        put("profileId", s.profileId)
                        put("exerciseId", s.exerciseId)
                        put("versionId", s.versionId)
                        put("laboratoryId", s.laboratoryId.name)
                        put("difficultyLevel", s.difficultyLevel)
                        put("seedDomain", s.seedDomain.name)
                        put("deterministicSeed", s.deterministicSeed)
                        put("isPractice", s.isPractice)
                        put("startedAtEpochMs", s.startedAtEpochMs)
                        put("completedAtEpochMs", s.completedAtEpochMs)
                        put("durationNanos", s.durationNanos)
                    })
                }
            })

            put("trialEvents", JSONArray().apply {
                trials.forEach { t ->
                    put(JSONObject().apply {
                        put("eventId", t.eventId)
                        put("sessionId", t.sessionId)
                        put("trialIndex", t.trialIndex)
                        put("stimulusOnsetNanos", t.stimulusOnsetNanos)
                        if (t.responseTimestampNanos != null) put("responseTimestampNanos", t.responseTimestampNanos)
                        if (t.reactionTimeNanos != null) put("reactionTimeNanos", t.reactionTimeNanos)
                        put("isSignalTrial", t.isSignalTrial)
                        put("userRespondedSignal", t.userRespondedSignal)
                        put("isCorrect", t.isCorrect)
                        put("conditionTag", t.conditionTag)
                        put("eccentricityDeg", t.eccentricityDeg)
                        put("outlierFlag", t.outlierFlag.name)
                        put("payloadJson", t.payloadJson)
                    })
                }
            })

            put("metrics", JSONArray().apply {
                metrics.forEach { m ->
                    put(JSONObject().apply {
                        put("metricId", m.metricId)
                        put("sessionId", m.sessionId)
                        put("accuracy", m.accuracy)
                        put("primaryScore", m.primaryScore)
                        m.dPrime?.let { put("dPrime", it) }
                        m.responseBiasBeta?.let { put("responseBiasBeta", it) }
                        m.medianRtMs?.let { put("medianRtMs", it) }
                        m.iqrRtMs?.let { put("iqrRtMs", it) }
                        m.inverseEfficiencyMs?.let { put("inverseEfficiencyMs", it) }
                        m.cowanK?.let { put("cowanK", it) }
                        m.switchCostMs?.let { put("switchCostMs", it) }
                        m.congruenceEffectMs?.let { put("congruenceEffectMs", it) }
                        m.netWpm?.let { put("netWpm", it) }
                        m.grossWpm?.let { put("grossWpm", it) }
                        m.ikiCv?.let { put("ikiCv", it) }
                        m.effectiveReadingRate?.let { put("effectiveReadingRate", it) }
                        put("isValidForPersonalRecord", m.isValidForPersonalRecord)
                        put("extendedMetricsJson", m.extendedMetricsJson)
                    })
                }
            })

            put("adaptations", JSONArray().apply {
                adaptations.forEach { a ->
                    put(JSONObject().apply {
                        put("decisionId", a.decisionId)
                        put("sessionId", a.sessionId)
                        put("exerciseId", a.exerciseId)
                        put("previousDifficulty", a.previousDifficulty)
                        put("recommendedDifficulty", a.recommendedDifficulty)
                        put("effectiveDifficulty", a.effectiveDifficulty)
                        put("staircaseEstimate", a.staircaseEstimate)
                        put("questPosteriorMean", a.questPosteriorMean)
                        put("questPosteriorSd", a.questPosteriorSd)
                        put("fatigueDetected", a.fatigueDetected)
                        put("confidenceScore", a.confidenceScore)
                        put("userAction", a.userAction.name)
                        put("rationaleFa", a.rationaleFa)
                        put("rationaleEn", a.rationaleEn)
                        put("factorsFa", JSONArray(a.factorsFa))
                        put("factorsEn", JSONArray(a.factorsEn))
                        put("createdAtEpochMs", a.createdAtEpochMs)
                    })
                }
            })

            put("assessments", JSONArray().apply {
                assessments.forEach { asmt ->
                    put(JSONObject().apply {
                        put("assessmentId", asmt.assessmentId)
                        put("profileId", asmt.profileId)
                        put("assessmentType", asmt.assessmentType)
                        put("seedDomain", asmt.seedDomain.name)
                        put("startedAtEpochMs", asmt.startedAtEpochMs)
                        put("completedAtEpochMs", asmt.completedAtEpochMs)
                        put("compositeIndex", asmt.compositeIndex)
                    })
                }
            })

            put("assessmentResults", JSONArray().apply {
                assessmentResults.forEach { r ->
                    put(JSONObject().apply {
                        put("resultId", r.resultId)
                        put("assessmentId", r.assessmentId)
                        put("laboratoryId", r.laboratoryId.name)
                        put("exerciseId", r.exerciseId)
                        put("normalizedScore", r.normalizedScore)
                        put("accuracy", r.accuracy)
                        put("medianRtMs", r.medianRtMs)
                        put("diagnosticNoteFa", r.diagnosticNoteFa)
                        put("diagnosticNoteEn", r.diagnosticNoteEn)
                    })
                }
            })

            put("baselines", JSONArray().apply {
                baselines.forEach { b ->
                    put(JSONObject().apply {
                        put("baselineId", b.baselineId)
                        put("profileId", b.profileId)
                        put("laboratoryId", b.laboratoryId.name)
                        put("exerciseId", b.exerciseId)
                        put("initialDifficulty", b.initialDifficulty)
                        put("baselinePrimaryScore", b.baselinePrimaryScore)
                        put("baselineAccuracy", b.baselineAccuracy)
                        put("recordedAtEpochMs", b.recordedAtEpochMs)
                    })
                }
            })

            put("plans", JSONArray().apply {
                plans.forEach { pl ->
                    put(JSONObject().apply {
                        put("planId", pl.planId)
                        put("profileId", pl.profileId)
                        put("titleFa", pl.titleFa)
                        put("titleEn", pl.titleEn)
                        put("goalFocusLab", pl.goalFocusLab.name)
                        put("targetDaysPerWeek", pl.targetDaysPerWeek)
                        put("restDaysMask", JSONArray(pl.restDaysMask))
                        put("isActive", pl.isActive)
                        put("createdAtEpochMs", pl.createdAtEpochMs)
                    })
                }
            })

            put("planItems", JSONArray().apply {
                planItems.forEach { it ->
                    put(JSONObject().apply {
                        put("itemId", it.itemId)
                        put("planId", it.planId)
                        put("dayOfWeek", it.dayOfWeek)
                        put("slotOrder", it.slotOrder)
                        put("exerciseId", it.exerciseId)
                        put("targetMinutes", it.targetMinutes)
                        put("completedThisCycle", it.completedThisCycle)
                    })
                }
            })

            // The ladder position and the momentum ledger are user data, not derived state.
            // A backup that restored sessions but reset 36 stages of progress, or reset XP to zero,
            // would be a silent data loss dressed up as a successful restore.
            put("stageProgress", JSONArray().apply {
                exercises.forEach { ex ->
                    put(JSONObject().apply {
                        put("exerciseId", ex.exerciseId)
                        put("clearedStages", ex.clearedStages)
                        put("currentStage", ex.currentStage)
                    })
                }
            })

            put("xpAwards", JSONArray().apply {
                database.assessmentAndPlannerDao().getAllXpAwardsRaw().forEach { award ->
                    put(JSONObject().apply {
                        put("awardId", award.awardId)
                        put("profileId", award.profileId)
                        put("exerciseId", award.exerciseId)
                        put("stage", award.stage)
                        put("kind", award.kind)
                        put("xp", award.xp)
                        put("epochDay", award.epochDay)
                        put("createdAtEpochMs", award.createdAtEpochMs)
                    })
                }
            })

            put("achievements", JSONArray().apply {
                achievements.forEach { ach ->
                    put(JSONObject().apply {
                        put("achievementId", ach.achievementId)
                        put("profileId", ach.profileId)
                        put("titleFa", ach.titleFa)
                        put("titleEn", ach.titleEn)
                        put("criterionFa", ach.criterionFa)
                        put("criterionEn", ach.criterionEn)
                        put("progressRatio", ach.progressRatio)
                        ach.unlockedAtEpochMs?.let { ts -> put("unlockedAtEpochMs", ts) }
                    })
                }
            })
        }

        val (archiveBytes, envelopeHeader) = HadafEncryptedBackupCodec.encryptBackupPayload(
            payloadUtf8 = root.toString(),
            passphrase = passphrase,
            databaseSchemaVersion = HadafDatabase.SCHEMA_VERSION,
            createdAtEpochMillis = nowEpochMs
        )

        val metadata = BackupMetadata(
            backupId = "bak_${UUID.randomUUID()}",
            operationType = "EXPORT",
            schemaVersion = HadafDatabase.SCHEMA_VERSION,
            sha256Checksum = envelopeHeader.plaintextSha256Hex,
            sessionRecordCount = sessions.size,
            trialEventCount = trials.size,
            byteSize = archiveBytes.size,
            integrityVerified = true,
            createdAtEpochMs = nowEpochMs
        )
        database.assessmentAndPlannerDao().insertBackupMetadata(metadata)

        archiveBytes to metadata
    }

    /**
     * Stage 8 Step 1: Decrypts, authenticates, and parses a backup archive strictly inside an
     * isolated memory buffer to generate the Restore Preview Screen telemetry without mutating SQLite.
     */
    suspend fun previewEncryptedBackupInMemory(
        archiveBytes: ByteArray,
        passphrase: String
    ): RestorePreviewOutcome = withContext(Dispatchers.Default) {
        when (val decrypted = HadafEncryptedBackupCodec.decryptAndVerifyBackup(archiveBytes, passphrase)) {
            is BackupDecryptionOutcome.IntegrityFailure -> {
                RestorePreviewOutcome.InvalidBackup(
                    errorCode = decrypted.reasonCode,
                    message = decrypted.diagnosticMessage
                )
            }
            is BackupDecryptionOutcome.VerifiedPlaintext -> {
                if (decrypted.header.databaseSchemaVersion > HadafDatabase.SCHEMA_VERSION) {
                    return@withContext RestorePreviewOutcome.InvalidBackup(
                        errorCode = "FUTURE_SCHEMA_UNSUPPORTED",
                        message = "Backup schema (${decrypted.header.databaseSchemaVersion}) is newer than app schema (${HadafDatabase.SCHEMA_VERSION})."
                    )
                }
                runCatching {
                    val snapshot = parseJsonSnapshot(JSONObject(decrypted.payloadUtf8))
                    val earliest = snapshot.sessions.minOfOrNull { it.startedAtEpochMs }
                    val latest = snapshot.sessions.maxOfOrNull { it.completedAtEpochMs }
                    val previewSummary = RestorePreviewSummary(
                        schemaVersion = decrypted.header.databaseSchemaVersion,
                        exportTimestampEpochMs = decrypted.header.createdAtEpochMillis,
                        sha256ChecksumHex = decrypted.header.plaintextSha256Hex,
                        archiveByteSize = archiveBytes.size,
                        profileCount = snapshot.profiles.size,
                        sessionCount = snapshot.sessions.size,
                        trialEventCount = snapshot.trialEvents.size,
                        assessmentCount = snapshot.assessments.size,
                        adaptationCount = snapshot.adaptations.size,
                        earliestSessionEpochMs = earliest,
                        latestSessionEpochMs = latest,
                        integrityVerified = true
                    )
                    RestorePreviewOutcome.ReadyForRestore(
                        summary = previewSummary,
                        parsedSnapshot = snapshot
                    )
                }.getOrElse { parseErr ->
                    RestorePreviewOutcome.InvalidBackup(
                        errorCode = "CORRUPT_JSON_SCHEMA",
                        message = "Decrypted payload failed structural validation: ${parseErr.message}"
                    )
                }
            }
        }
    }

    /**
     * Stage 8 Step 2: Commits a verified RestorePreviewOutcome inside a single atomic Room database
     * transaction (`withTransaction`). Any exception aborts and rolls back all changes cleanly!
     */
    suspend fun commitTransactionalRestore(
        readyPreview: RestorePreviewOutcome.ReadyForRestore,
        nowEpochMs: Long = System.currentTimeMillis()
    ): BackupMetadata = withContext(Dispatchers.IO) {
        val snap = readyPreview.parsedSnapshot
        val meta = BackupMetadata(
            backupId = "restore_${UUID.randomUUID()}",
            operationType = "RESTORE",
            schemaVersion = readyPreview.summary.schemaVersion,
            sha256Checksum = readyPreview.summary.sha256ChecksumHex,
            sessionRecordCount = snap.sessions.size,
            trialEventCount = snap.trialEvents.size,
            byteSize = readyPreview.summary.archiveByteSize,
            integrityVerified = true,
            createdAtEpochMs = nowEpochMs
        )

        database.withTransaction {
            // Ensure reference & exercise catalogs exist before restoring FK-bound rows
            HadafDatabaseSeeder.ensureSeeded(database, nowEpochMs)

            // Wipe existing user profile tree cleanly via FK cascade inside the transaction
            database.assessmentAndPlannerDao().wipeAllUserProfilesCascade()

            snap.profiles.forEach { database.profileDao().upsertProfile(it) }
            snap.preferences.forEach { database.profileDao().upsertPreference(it) }
            snap.difficultyOverrides.forEach { (exId, lvl) ->
                database.catalogDao().updateExerciseDifficulty(exId, lvl.coerceIn(1, 10))
            }

            // The ladder is restored before the sessions so a later read of the ledger and the
            // sessions sees the same cleared count the backup was taken with.
            snap.stageProgress.forEach { (exId, cleared, open) ->
                database.catalogDao().updateStageProgress(
                    exerciseId = exId,
                    clearedStages = cleared,
                    currentStage = open,
                    engineLoad = StageLadder.load(open)
                )
            }
            if (snap.xpAwards.isNotEmpty()) {
                database.assessmentAndPlannerDao().insertXpAwards(snap.xpAwards)
            }

            snap.sessions.forEach { database.sessionDao().insertSession(it) }
            if (snap.trialEvents.isNotEmpty()) {
                database.sessionDao().insertTrialEventsAppendOnly(snap.trialEvents)
            }
            snap.metrics.forEach { database.sessionDao().insertSessionMetric(it) }
            snap.adaptations.forEach { database.sessionDao().insertAdaptationDecision(it) }

            snap.assessments.forEach { database.assessmentAndPlannerDao().insertAssessment(it) }
            if (snap.assessmentResults.isNotEmpty()) {
                database.assessmentAndPlannerDao().insertAssessmentResults(snap.assessmentResults)
            }
            if (snap.baselines.isNotEmpty()) {
                database.assessmentAndPlannerDao().upsertBaselineRecords(snap.baselines)
            }
            snap.plans.forEach { database.assessmentAndPlannerDao().upsertTrainingPlan(it) }
            if (snap.planItems.isNotEmpty()) {
                database.assessmentAndPlannerDao().upsertTrainingPlanItems(snap.planItems)
            }
            if (snap.achievements.isNotEmpty()) {
                database.profileDao().upsertAchievements(snap.achievements)
            }
            database.assessmentAndPlannerDao().insertBackupMetadata(meta)
        }

        meta
    }

    private fun parseJsonSnapshot(root: JSONObject): ParsedVaultSnapshot {
        val profilesArr = root.getJSONArray("profiles")
        val profiles = List(profilesArr.length()) { i ->
            val o = profilesArr.getJSONObject(i)
            UserProfile(
                profileId = o.getString("profileId"),
                displayName = o.getString("displayName"),
                onboardingCompleted = o.getBoolean("onboardingCompleted"),
                baselineCompleted = o.getBoolean("baselineCompleted"),
                primaryFocusLab = LaboratoryId.valueOf(o.getString("primaryFocusLab")),
                createdAtEpochMs = o.getLong("createdAtEpochMs"),
                lastActiveEpochMs = o.getLong("lastActiveEpochMs")
            )
        }

        val prefsArr = root.getJSONArray("preferences")
        val prefs = List(prefsArr.length()) { i ->
            val o = prefsArr.getJSONObject(i)
            UserPreference(
                preferenceId = o.getString("preferenceId"),
                profileId = o.getString("profileId"),
                language = AppLanguage.valueOf(o.getString("language")),
                darkThemeEnabled = o.getBoolean("darkThemeEnabled"),
                renderingTier = RenderingTier.valueOf(o.getString("renderingTier")),
                fontScaleMultiplier = o.getDouble("fontScaleMultiplier").toFloat(),
                tactileSfxVolume = o.getDouble("tactileSfxVolume").toFloat(),
                ambientDroneVolume = o.getDouble("ambientDroneVolume").toFloat(),
                hapticsEnabled = o.getBoolean("hapticsEnabled"),
                customTypingCorpus = o.optString("customTypingCorpus", ""),
                reminderEnabled = o.optBoolean("reminderEnabled", false),
                reminderFromHour = o.optInt("reminderFromHour", 19),
                reminderToHour = o.optInt("reminderToHour", 21),
                reminderWeekdaysMask = o.optInt("reminderWeekdaysMask", 0b0011111),
                uxEventsEnabled = o.optBoolean("uxEventsEnabled", true),
                updatedAtEpochMs = o.getLong("updatedAtEpochMs")
            )
        }

        val levelsObj = root.optJSONObject("exerciseLevels") ?: JSONObject()
        val levelOverrides = buildMap {
            val keys = levelsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, levelsObj.getInt(k))
            }
        }

        val sessionsArr = root.getJSONArray("sessions")
        val sessions = List(sessionsArr.length()) { i ->
            val o = sessionsArr.getJSONObject(i)
            ExerciseSession(
                sessionId = o.getString("sessionId"),
                profileId = o.getString("profileId"),
                exerciseId = o.getString("exerciseId"),
                versionId = o.getString("versionId"),
                laboratoryId = LaboratoryId.valueOf(o.getString("laboratoryId")),
                difficultyLevel = o.getInt("difficultyLevel"),
                seedDomain = StimulusSeedDomain.valueOf(o.getString("seedDomain")),
                deterministicSeed = o.getLong("deterministicSeed"),
                isPractice = o.getBoolean("isPractice"),
                startedAtEpochMs = o.getLong("startedAtEpochMs"),
                completedAtEpochMs = o.getLong("completedAtEpochMs"),
                durationNanos = o.getLong("durationNanos")
            )
        }

        val trialsArr = root.getJSONArray("trialEvents")
        val trials = List(trialsArr.length()) { i ->
            val o = trialsArr.getJSONObject(i)
            TrialEvent(
                eventId = o.getString("eventId"),
                sessionId = o.getString("sessionId"),
                trialIndex = o.getInt("trialIndex"),
                stimulusOnsetNanos = o.getLong("stimulusOnsetNanos"),
                responseTimestampNanos = if (o.has("responseTimestampNanos")) o.getLong("responseTimestampNanos") else null,
                reactionTimeNanos = if (o.has("reactionTimeNanos")) o.getLong("reactionTimeNanos") else null,
                isSignalTrial = o.getBoolean("isSignalTrial"),
                userRespondedSignal = o.getBoolean("userRespondedSignal"),
                isCorrect = o.getBoolean("isCorrect"),
                conditionTag = o.getString("conditionTag"),
                eccentricityDeg = o.getDouble("eccentricityDeg"),
                outlierFlag = OutlierFlag.valueOf(o.getString("outlierFlag")),
                payloadJson = o.optString("payloadJson", "{}")
            )
        }

        val metricsArr = root.getJSONArray("metrics")
        val metrics = List(metricsArr.length()) { i ->
            val o = metricsArr.getJSONObject(i)
            SessionMetric(
                metricId = o.getString("metricId"),
                sessionId = o.getString("sessionId"),
                accuracy = o.getDouble("accuracy"),
                primaryScore = o.getDouble("primaryScore"),
                dPrime = if (o.has("dPrime")) o.getDouble("dPrime") else null,
                responseBiasBeta = if (o.has("responseBiasBeta")) o.getDouble("responseBiasBeta") else null,
                medianRtMs = if (o.has("medianRtMs")) o.getDouble("medianRtMs") else null,
                iqrRtMs = if (o.has("iqrRtMs")) o.getDouble("iqrRtMs") else null,
                inverseEfficiencyMs = if (o.has("inverseEfficiencyMs")) o.getDouble("inverseEfficiencyMs") else null,
                cowanK = if (o.has("cowanK")) o.getDouble("cowanK") else null,
                switchCostMs = if (o.has("switchCostMs")) o.getDouble("switchCostMs") else null,
                congruenceEffectMs = if (o.has("congruenceEffectMs")) o.getDouble("congruenceEffectMs") else null,
                netWpm = if (o.has("netWpm")) o.getDouble("netWpm") else null,
                grossWpm = if (o.has("grossWpm")) o.getDouble("grossWpm") else null,
                ikiCv = if (o.has("ikiCv")) o.getDouble("ikiCv") else null,
                effectiveReadingRate = if (o.has("effectiveReadingRate")) o.getDouble("effectiveReadingRate") else null,
                isValidForPersonalRecord = o.getBoolean("isValidForPersonalRecord"),
                extendedMetricsJson = o.optString("extendedMetricsJson", "{}")
            )
        }

        val adaptArr = root.getJSONArray("adaptations")
        val adaptations = List(adaptArr.length()) { i ->
            val o = adaptArr.getJSONObject(i)
            val fFa = o.getJSONArray("factorsFa").let { arr -> List(arr.length()) { j -> arr.getString(j) } }
            val fEn = o.getJSONArray("factorsEn").let { arr -> List(arr.length()) { j -> arr.getString(j) } }
            AdaptationDecision(
                decisionId = o.getString("decisionId"),
                sessionId = o.getString("sessionId"),
                exerciseId = o.getString("exerciseId"),
                previousDifficulty = o.getInt("previousDifficulty"),
                recommendedDifficulty = o.getInt("recommendedDifficulty"),
                effectiveDifficulty = o.getInt("effectiveDifficulty"),
                staircaseEstimate = o.getDouble("staircaseEstimate"),
                questPosteriorMean = o.getDouble("questPosteriorMean"),
                questPosteriorSd = o.getDouble("questPosteriorSd"),
                fatigueDetected = o.getBoolean("fatigueDetected"),
                confidenceScore = o.getDouble("confidenceScore"),
                userAction = AdaptationUserAction.valueOf(o.getString("userAction")),
                rationaleFa = o.getString("rationaleFa"),
                rationaleEn = o.getString("rationaleEn"),
                factorsFa = fFa,
                factorsEn = fEn,
                createdAtEpochMs = o.getLong("createdAtEpochMs")
            )
        }

        val asmtArr = root.optJSONArray("assessments") ?: JSONArray()
        val assessments = List(asmtArr.length()) { i ->
            val o = asmtArr.getJSONObject(i)
            Assessment(
                assessmentId = o.getString("assessmentId"),
                profileId = o.getString("profileId"),
                assessmentType = o.getString("assessmentType"),
                seedDomain = StimulusSeedDomain.valueOf(o.getString("seedDomain")),
                startedAtEpochMs = o.getLong("startedAtEpochMs"),
                completedAtEpochMs = o.getLong("completedAtEpochMs"),
                compositeIndex = o.getDouble("compositeIndex")
            )
        }

        val asmtResArr = root.optJSONArray("assessmentResults") ?: JSONArray()
        val assessmentResults = List(asmtResArr.length()) { i ->
            val o = asmtResArr.getJSONObject(i)
            AssessmentResult(
                resultId = o.getString("resultId"),
                assessmentId = o.getString("assessmentId"),
                laboratoryId = LaboratoryId.valueOf(o.getString("laboratoryId")),
                exerciseId = o.getString("exerciseId"),
                normalizedScore = o.getDouble("normalizedScore"),
                accuracy = o.getDouble("accuracy"),
                medianRtMs = o.getDouble("medianRtMs"),
                diagnosticNoteFa = o.getString("diagnosticNoteFa"),
                diagnosticNoteEn = o.getString("diagnosticNoteEn")
            )
        }

        val baseArr = root.optJSONArray("baselines") ?: JSONArray()
        val baselines = List(baseArr.length()) { i ->
            val o = baseArr.getJSONObject(i)
            BaselineRecord(
                baselineId = o.getString("baselineId"),
                profileId = o.getString("profileId"),
                laboratoryId = LaboratoryId.valueOf(o.getString("laboratoryId")),
                exerciseId = o.getString("exerciseId"),
                initialDifficulty = o.getInt("initialDifficulty"),
                baselinePrimaryScore = o.getDouble("baselinePrimaryScore"),
                baselineAccuracy = o.getDouble("baselineAccuracy"),
                recordedAtEpochMs = o.getLong("recordedAtEpochMs")
            )
        }

        val plansArr = root.optJSONArray("plans") ?: JSONArray()
        val plans = List(plansArr.length()) { i ->
            val o = plansArr.getJSONObject(i)
            val mask = o.getJSONArray("restDaysMask").let { arr -> List(arr.length()) { j -> arr.getString(j) } }
            TrainingPlan(
                planId = o.getString("planId"),
                profileId = o.getString("profileId"),
                titleFa = o.getString("titleFa"),
                titleEn = o.getString("titleEn"),
                goalFocusLab = LaboratoryId.valueOf(o.getString("goalFocusLab")),
                targetDaysPerWeek = o.getInt("targetDaysPerWeek"),
                restDaysMask = mask,
                isActive = o.getBoolean("isActive"),
                createdAtEpochMs = o.getLong("createdAtEpochMs")
            )
        }

        val itemsArr = root.optJSONArray("planItems") ?: JSONArray()
        val planItems = List(itemsArr.length()) { i ->
            val o = itemsArr.getJSONObject(i)
            TrainingPlanItem(
                itemId = o.getString("itemId"),
                planId = o.getString("planId"),
                dayOfWeek = o.getInt("dayOfWeek"),
                slotOrder = o.getInt("slotOrder"),
                exerciseId = o.getString("exerciseId"),
                targetMinutes = o.getInt("targetMinutes"),
                completedThisCycle = o.getBoolean("completedThisCycle")
            )
        }

        val stageArr = root.optJSONArray("stageProgress") ?: JSONArray()
        val stageProgress = List(stageArr.length()) { i ->
            val o = stageArr.getJSONObject(i)
            Triple(
                o.getString("exerciseId"),
                o.getInt("clearedStages").coerceIn(0, 36),
                o.getInt("currentStage").coerceIn(1, 36)
            )
        }

        val xpArr = root.optJSONArray("xpAwards") ?: JSONArray()
        val xpAwards = List(xpArr.length()) { i ->
            val o = xpArr.getJSONObject(i)
            XpAward(
                awardId = o.getString("awardId"),
                profileId = o.getString("profileId"),
                exerciseId = o.getString("exerciseId"),
                stage = o.optInt("stage", 0),
                kind = o.getString("kind"),
                xp = o.getInt("xp"),
                epochDay = o.getLong("epochDay"),
                createdAtEpochMs = o.getLong("createdAtEpochMs")
            )
        }

        val achArr = root.optJSONArray("achievements") ?: JSONArray()
        val achievements = List(achArr.length()) { i ->
            val o = achArr.getJSONObject(i)
            Achievement(
                achievementId = o.getString("achievementId"),
                profileId = o.getString("profileId"),
                titleFa = o.getString("titleFa"),
                titleEn = o.getString("titleEn"),
                criterionFa = o.getString("criterionFa"),
                criterionEn = o.getString("criterionEn"),
                progressRatio = o.getDouble("progressRatio"),
                unlockedAtEpochMs = if (o.has("unlockedAtEpochMs")) o.getLong("unlockedAtEpochMs") else null
            )
        }

        return ParsedVaultSnapshot(
            profiles = profiles,
            preferences = prefs,
            difficultyOverrides = levelOverrides,
            sessions = sessions,
            trialEvents = trials,
            metrics = metrics,
            adaptations = adaptations,
            assessments = assessments,
            assessmentResults = assessmentResults,
            baselines = baselines,
            plans = plans,
            planItems = planItems,
            achievements = achievements,
            stageProgress = stageProgress,
            xpAwards = xpAwards
        )
    }
}
