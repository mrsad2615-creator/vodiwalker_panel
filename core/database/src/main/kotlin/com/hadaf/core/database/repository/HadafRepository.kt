package com.hadaf.core.database.repository

import androidx.room.withTransaction
import com.hadaf.core.database.HadafDatabase
import com.hadaf.core.database.HadafDatabaseSeeder
import com.hadaf.core.database.backup.RestorePreviewOutcome
import com.hadaf.core.database.backup.TransactionalBackupManager
import com.hadaf.core.database.dao.AssessmentWithResultsRelation
import com.hadaf.core.database.dao.ReadingPassageWithQuestionsRelation
import com.hadaf.core.database.dao.SessionWithTelemetryRelation
import com.hadaf.core.database.dao.TrainingPlanWithItemsRelation
import com.hadaf.core.database.entity.Achievement
import com.hadaf.core.database.entity.AdaptationDecision
import com.hadaf.core.database.entity.Assessment
import com.hadaf.core.database.entity.AssessmentResult
import com.hadaf.core.database.entity.BackupMetadata
import com.hadaf.core.database.entity.BaselineRecord
import com.hadaf.core.database.entity.EvidenceRecord
import com.hadaf.core.database.entity.ExerciseDefinition
import com.hadaf.core.database.entity.ExerciseSession
import com.hadaf.core.database.entity.ScientificReference
import com.hadaf.core.database.entity.SessionMetric
import com.hadaf.core.database.entity.TrainingPlan
import com.hadaf.core.database.entity.TrainingPlanItem
import com.hadaf.core.database.entity.TrialEvent
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.UserProfile
import com.hadaf.domain.psychometrics.adaptive.AdaptationDecisionSpec
import com.hadaf.domain.psychometrics.adaptive.AdaptiveInputVector
import com.hadaf.domain.psychometrics.adaptive.BayesianAdaptiveEngine
import com.hadaf.domain.psychometrics.adaptive.StaircaseRule
import com.hadaf.domain.psychometrics.math.PsychometricSessionSummary
import com.hadaf.domain.psychometrics.math.SignalDetectionMath
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.CircadianWindow
import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.core.database.analytics.UxRecorder
import com.hadaf.domain.psychometrics.goal.GoalEngine
import com.hadaf.core.database.entity.XpAward
import com.hadaf.domain.psychometrics.goal.Momentum
import com.hadaf.domain.psychometrics.goal.ReminderPolicy
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RawTrialObservation
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.reading.ReadingPsychometricsEngine
import com.hadaf.domain.psychometrics.reading.ReadingTelemetrySummary
import com.hadaf.domain.psychometrics.typing.KeystrokeEventRecord
import com.hadaf.domain.psychometrics.typing.TypingPsychometricsEngine
import com.hadaf.domain.psychometrics.typing.TypingTelemetrySummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

data class CommittedSessionOutcome(
    val sessionId: String,
    val decisionId: String?,
    val metric: SessionMetric,
    val adaptationSpec: AdaptationDecisionSpec?,
    val psychometricSummary: PsychometricSessionSummary? = null,
    val typingSummary: TypingTelemetrySummary? = null,
    val readingSummary: ReadingTelemetrySummary? = null
)

@Singleton
class HadafRepository @Inject constructor(
    private val database: HadafDatabase,
    private val backupManager: TransactionalBackupManager,
    private val uxRecorder: UxRecorder
) {
    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
    }

    fun observePrimaryProfile(): Flow<UserProfile?> =
        database.profileDao().observePrimaryProfile()

    fun observePrimaryPreferences(): Flow<UserPreference?> =
        database.profileDao().observePreference(HadafDatabase.DEFAULT_PROFILE_ID)

    fun observeAllExercises(): Flow<List<ExerciseDefinition>> =
        database.catalogDao().observeAllExercises()

    fun observeExercisesByLab(lab: LaboratoryId): Flow<List<ExerciseDefinition>> =
        database.catalogDao().observeExercisesByLab(lab)

    fun observeAllCompletedSessions(): Flow<List<SessionWithTelemetryRelation>> =
        database.sessionDao().observeAllCompletedSessions()

    fun observeLabSessions(lab: LaboratoryId): Flow<List<SessionWithTelemetryRelation>> =
        database.sessionDao().observeLabSessions(lab)

    fun observeExerciseSessions(exerciseId: ExerciseId): Flow<List<SessionWithTelemetryRelation>> =
        database.sessionDao().observeExerciseSessions(exerciseId.id)

    fun observeScientificReferences(): Flow<List<ScientificReference>> =
        database.catalogDao().observeReferences()

    fun observeEvidenceRecords(): Flow<List<EvidenceRecord>> =
        database.catalogDao().observeEvidenceRecords()

    fun observeReadingPassages(language: AppLanguage): Flow<List<ReadingPassageWithQuestionsRelation>> =
        database.catalogDao().observeReadingPassages(language)

    fun observeAssessments(): Flow<List<AssessmentWithResultsRelation>> =
        database.assessmentAndPlannerDao().observeAssessments()

    fun observeBaselines(): Flow<List<BaselineRecord>> =
        database.assessmentAndPlannerDao().observeBaselines()

    fun observeActiveTrainingPlan(): Flow<TrainingPlanWithItemsRelation?> =
        database.assessmentAndPlannerDao().observeActiveTrainingPlan()

    fun observeAchievements(): Flow<List<Achievement>> =
        database.profileDao().observeAchievements(HadafDatabase.DEFAULT_PROFILE_ID)

    fun observeBackupHistory(): Flow<List<BackupMetadata>> =
        database.assessmentAndPlannerDao().observeBackupHistory()

    fun observeAdaptationDecisions(): Flow<List<AdaptationDecision>> =
        database.sessionDao().observeAdaptationDecisions()

    suspend fun getExerciseDifficulty(exerciseId: ExerciseId): Int = withContext(Dispatchers.IO) {
        database.catalogDao().getExerciseById(exerciseId.id)?.currentDifficultyLevel ?: 2
    }

    // ── the 36-stage ladder ──────────────────────────────────────────────────────────────

    /**
     * Where one protocol stands on the ladder, collapsed into the one value the UI renders.
     *
     * `stage` is always the first stage that is not cleared yet, except in maintenance, where it
     * stays on the last stage so the path map keeps a node to highlight.
     */
    data class LadderPosition(
        val exerciseId: ExerciseId,
        val clearedStages: Int,
        val stage: Int,
        val dials: StageLadder.Dials,
        val isMaintenance: Boolean
    ) {
        /** True when the user may start [stage] right now — always, by construction. */
        val isOpen: Boolean get() = !isMaintenance

        /** True when this stage is the last of its phase and runs unaided. */
        val isGate: Boolean get() = dials.isGate

        /** The stage the user will start if they press «شروع» on this protocol. */
        val entryStage: Int get() = if (isMaintenance) StageLadder.STAGE_COUNT else stage
    }

    suspend fun ladderPosition(exerciseId: ExerciseId): LadderPosition = withContext(Dispatchers.IO) {
        database.catalogDao().getExerciseById(exerciseId.id)?.toLadderPosition(exerciseId)
            ?: LadderPosition(
                exerciseId = exerciseId,
                clearedStages = 0,
                stage = 1,
                dials = StageLadder.dials(1),
                isMaintenance = false
            )
    }

    /**
     * Records the outcome of one stage run and returns the position afterwards.
     *
     * Unlocking is strictly sequential: a clear of the open stage advances the frontier by
     * exactly one stage; a clear of an older stage changes nothing; a miss changes nothing. The
     * engine load written alongside is the load of the newly open stage, so the adaptive engine
     * and the ladder can never disagree about how hard the next run is.
     */
    suspend fun recordStageOutcome(
        exerciseId: ExerciseId,
        stage: Int,
        passed: Boolean,
        /** The committed session, so a retried call cannot pay twice. */
        sessionId: String? = null
    ): LadderPosition = withContext(Dispatchers.IO) {
        val definition = database.catalogDao().getExerciseById(exerciseId.id)
            ?: return@withContext LadderPosition(
                exerciseId = exerciseId,
                clearedStages = 0,
                stage = 1,
                dials = StageLadder.dials(1),
                isMaintenance = false
            )
        val before = definition.toLadderPosition(exerciseId)
        val cleared = StageLadder.clearedAfterSession(before.clearedStages, stage, passed)
        val nextStage = StageLadder.frontier(cleared)
        database.catalogDao().updateStageProgress(
            exerciseId = exerciseId.id,
            clearedStages = cleared,
            currentStage = nextStage,
            engineLoad = StageLadder.load(nextStage)
        )
        // Momentum is paid here, once, from the same function that prints the receipt: the run was on
        // the open stage (atFrontier), and a passed stage is a cleared stage. Practice never reaches
        // this method, which is why practice cannot pay anything — a structural fact, not a check.
        payMomentum(
            sessionId = sessionId,
            exerciseId = exerciseId,
            stage = stage,
            passed = passed,
            atEpochMs = System.currentTimeMillis()
        )

        LadderPosition(
            exerciseId = exerciseId,
            clearedStages = cleared,
            stage = nextStage,
            dials = StageLadder.dials(nextStage),
            isMaintenance = StageLadder.isMaintenance(cleared)
        )
    }

    /**
     * Write one row per event the receipt names.
     *
     * Rows, not a total: a total recomputed from rules rewrites the past every time a rule changes,
     * and the league would then compare this week against a history that never happened.
     */
    private suspend fun payMomentum(
        sessionId: String?,
        exerciseId: ExerciseId,
        stage: Int,
        passed: Boolean,
        atEpochMs: Long
    ) {
        val receipt = Momentum.receiptFor(
            scored = true,
            atFrontier = true,
            clearedStage = passed,
            clearedStageNumber = if (passed) stage else null
        )
        if (receipt.total <= 0) return
        val day = atEpochMs / 86_400_000L
        val token = sessionId ?: "np_${atEpochMs}_${exerciseId.id}_$stage"
        val rows = receipt.lines.map { line ->
            XpAward(
                awardId = "xp_${token}_${line.event.name}",
                profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                exerciseId = exerciseId.id,
                stage = if (line.event == Momentum.Receipt.Event.SCORED_SESSION) 0 else stage,
                kind = line.event.name,
                xp = line.xp,
                epochDay = day,
                createdAtEpochMs = atEpochMs
            )
        }
        database.assessmentAndPlannerDao().insertXpAwards(rows)
    }

    /** Lifetime XP, read from the ledger rather than recomputed. */
    suspend fun totalXp(): Int = database.assessmentAndPlannerDao().totalXp(HadafDatabase.DEFAULT_PROFILE_ID)

    /** The ledger since a day, newest last, for the league and the strip. */
    suspend fun xpAwardsSince(epochDay: Long): List<XpAward> =
        database.assessmentAndPlannerDao().xpAwardsSince(HadafDatabase.DEFAULT_PROFILE_ID, epochDay)

    /**
     * Lifts a row written before the ladder existed onto stage 1 … 36 without losing the user's
     * place: a stored 1–10 rung keeps its relative position, and a stored 25-stage clear count is
     * rescaled by `StageLadder.migrateFromLegacyStages`.
     */
    private fun ExerciseDefinition.toLadderPosition(exerciseId: ExerciseId): LadderPosition {
        val cleared = StageLadder.clearedFromPersisted(
            clearedStages = clearedStages,
            currentStage = currentStage,
            legacyDifficultyLevel = currentDifficultyLevel
        )
        val stage = StageLadder.frontier(cleared)
        return LadderPosition(
            exerciseId = exerciseId,
            clearedStages = cleared,
            stage = stage,
            dials = StageLadder.dials(stage),
            isMaintenance = StageLadder.isMaintenance(cleared)
        )
    }

    suspend fun completeOnboarding(
        displayName: String,
        language: AppLanguage,
        darkTheme: Boolean,
        focusLab: LaboratoryId
    ) = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val currentProfile = database.profileDao().getPrimaryProfile()
        if (currentProfile != null) {
            database.profileDao().upsertProfile(
                currentProfile.copy(
                    displayName = displayName.ifBlank { currentProfile.displayName },
                    onboardingCompleted = true,
                    primaryFocusLab = focusLab,
                    lastActiveEpochMs = now
                )
            )
        }
        val currentPref = database.profileDao().getPreference(HadafDatabase.DEFAULT_PROFILE_ID)
        if (currentPref != null) {
            database.profileDao().upsertPreference(
                currentPref.copy(
                    language = language,
                    darkThemeEnabled = darkTheme,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun updateLanguage(language: AppLanguage) = mutatePreference { it.copy(language = language) }

    suspend fun updateProfileIdentity(displayName: String, primaryFocusLab: LaboratoryId) =
        withContext(Dispatchers.IO) {
            HadafDatabaseSeeder.ensureSeeded(database)
            val current = database.profileDao().getPrimaryProfile() ?: return@withContext
            val cleanName = displayName.trim().ifBlank { current.displayName }
            database.profileDao().upsertProfile(
                current.copy(
                    displayName = cleanName,
                    primaryFocusLab = primaryFocusLab,
                    lastActiveEpochMs = System.currentTimeMillis()
                )
            )
        }

    suspend fun updateDarkTheme(enabled: Boolean) = mutatePreference { it.copy(darkThemeEnabled = enabled) }

    suspend fun updateRenderingTier(tier: RenderingTier) = mutatePreference { it.copy(renderingTier = tier) }

    suspend fun updateFontScale(scale: Float) = mutatePreference {
        it.copy(fontScaleMultiplier = scale.coerceIn(0.85f, 1.35f))
    }

    suspend fun updateAudioAndHaptics(
        tactileSfxVolume: Float,
        ambientDroneVolume: Float,
        hapticsEnabled: Boolean
    ) = mutatePreference {
        it.copy(
            tactileSfxVolume = tactileSfxVolume.coerceIn(0f, 1f),
            ambientDroneVolume = ambientDroneVolume.coerceIn(0f, 1f),
            hapticsEnabled = hapticsEnabled
        )
    }

    suspend fun updateCustomTypingCorpus(corpusText: String) = mutatePreference {
        it.copy(customTypingCorpus = corpusText)
    }

    /**
     * The reminder the person chose: on or off, which hours, which weekdays.
     *
     * The window is kept inside one day (0..23) because the notification is scheduled locally from
     * a plain hour, and a window that wrapped midnight would need a second alarm for no benefit.
     * Turning it on is never implied: [enabled] is only ever what the switch said.
     */
    suspend fun updateReminderSettings(
        enabled: Boolean,
        fromHour: Int,
        toHour: Int,
        weekdaysMask: Int
    ) = mutatePreference {
        it.copy(
            reminderEnabled = enabled,
            reminderFromHour = fromHour.coerceIn(0, 23),
            reminderToHour = toHour.coerceIn(0, 23),
            reminderWeekdaysMask = weekdaysMask and 0b1111111
        )
    }

    suspend fun updateUxEventsEnabled(enabled: Boolean) = mutatePreference { it.copy(uxEventsEnabled = enabled) }

    // ── the reminder, as data rather than as an alarm ─────────────────────────────────────

    /**
     * Everything [ReminderPolicy] needs, read from rows that already exist.
     *
     * The reminder is deliberately decided here and nowhere else: a second implementation of "should
     * we remind?" on the scheduling side would drift from this one within a release, and the copy in
     * the settings screen would then describe a rule the alarm does not obey.
     */
    suspend fun reminderContext(
        nowEpochMs: Long,
        window: ReminderPolicy.Window,
        weekdaysMask: Int,
        measurementRunning: Boolean
    ): ReminderPolicy.Context {
        val nowDay = nowEpochMs / 86_400_000L
        val weekStart = GoalEngine.weekStart(nowDay)
        val plan = database.assessmentAndPlannerDao().getActiveTrainingPlanRaw()
        val restNames = mapOf(
            "MONDAY" to 1, "TUESDAY" to 2, "WEDNESDAY" to 3, "THURSDAY" to 4,
            "FRIDAY" to 5, "SATURDAY" to 6, "SUNDAY" to 7
        )
        val restDays = plan?.restDaysMask.orEmpty().mapNotNull { restNames[it.uppercase()] }.toSet()
        // Practice sessions count as training here on purpose: a person who practised today does
        // not need to be reminded to practise, whatever the ledger says about measurement.
        val weekSessions = database.sessionDao().getAllSessionsRaw()
            .filter { it.completedAtEpochMs / 86_400_000L >= weekStart }
        val trainedToday = weekSessions.any { it.completedAtEpochMs / 86_400_000L == nowDay }
        val target = plan?.targetDaysPerWeek?.coerceIn(1, GoalEngine.MAX_TARGET_SESSIONS) ?: 5

        val chosenWeekdays = (1..7).filter { iso -> weekdaysMask and (1 shl (iso - 1)) != 0 }.toSet()
        val remindersSent = database.assessmentAndPlannerDao().countUxEventsSince(
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            eventName = UxInstrumentation.Event.REMINDER_FIRED.wireName,
            fromEpochMs = weekStart * 86_400_000L
        )

        return ReminderPolicy.Context(
            todayEpochDay = nowDay,
            currentHour = java.time.Instant.ofEpochMilli(nowEpochMs)
                .atZone(java.time.ZoneId.systemDefault()).hour,
            window = window,
            restDays = restDays,
            reminderWeekdays = chosenWeekdays,
            trainedToday = trainedToday,
            sessionsThisWeek = weekSessions.size,
            targetThisWeek = target,
            remindersSentThisWeek = remindersSent,
            measurementRunning = measurementRunning
        )
    }

    /**
     * One line of the local measurement log.
     *
     * Sessions are recorded here rather than in five view models: the commit path is the only place
     * that knows a session actually reached the database, and an event written before the row exists
     * would describe an intention rather than a fact.
     */
    private suspend fun recordSessionEvent(
        event: UxInstrumentation.Event,
        isPractice: Boolean,
        atEpochMs: Long
    ) {
        uxRecorder.record(event, if (isPractice) 1.0 else 0.0, atEpochMs)
    }

    /** Exposed for the screens that own an event no repository path can see (home, settings, library). */
    fun ux(): UxRecorder = uxRecorder

    private suspend fun mutatePreference(transform: (UserPreference) -> UserPreference) =
        withContext(Dispatchers.IO) {
            HadafDatabaseSeeder.ensureSeeded(database)
            val current = database.profileDao().getPreference(HadafDatabase.DEFAULT_PROFILE_ID) ?: return@withContext
            database.profileDao().upsertPreference(
                transform(current).copy(updatedAtEpochMs = System.currentTimeMillis())
            )
        }

    /**
     * Records a completed VISION or BRAIN chronometric session, appends immutable TrialEvents,
     * derives SDT/IES/K metrics, executes the Bayesian Adaptive Engine, and updates milestones.
     */
    suspend fun recordVisionOrBrainSession(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        seedDomain: StimulusSeedDomain,
        deterministicSeed: Long,
        isPractice: Boolean,
        startedAtEpochMs: Long,
        durationNanos: Long,
        rawObservations: List<RawTrialObservation>
    ): CommittedSessionOutcome = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val summary = SignalDetectionMath.analyzeTrials(rawObservations)
        val sessionId = "sess_${UUID.randomUUID()}"
        val versionId = database.catalogDao().getLatestVersionForExercise(exerciseId.id)?.versionId
            ?: "ver_${exerciseId.id}_1_0_0"

        val primaryScore = when (exerciseId.laboratory) {
            LaboratoryId.VISION -> summary.dPrime * 25.0 + summary.accuracy * 50.0
            LaboratoryId.BRAIN -> (summary.accuracy * 70.0 + summary.cowanCapacityK * 7.5).coerceAtMost(100.0)
            // Memory has no d-prime and no Cowan k to lean on: recall accuracy is the whole signal,
            // so the composite is accuracy alone rather than accuracy plus a borrowed constant.
            LaboratoryId.MEMORY -> summary.accuracy * 100.0
            else -> summary.accuracy * 100.0
        }

        val sessionEntity = ExerciseSession(
            sessionId = sessionId,
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            exerciseId = exerciseId.id,
            versionId = versionId,
            laboratoryId = exerciseId.laboratory,
            difficultyLevel = difficultyLevel,
            seedDomain = seedDomain,
            deterministicSeed = deterministicSeed,
            isPractice = isPractice,
            startedAtEpochMs = startedAtEpochMs,
            completedAtEpochMs = now,
            durationNanos = durationNanos
        )

        val trialEntities = rawObservations.map { obs ->
            TrialEvent(
                eventId = "evt_${sessionId}_${obs.trialIndex}",
                sessionId = sessionId,
                trialIndex = obs.trialIndex,
                stimulusOnsetNanos = obs.stimulusOnsetNanos,
                responseTimestampNanos = obs.responseTimestampNanos,
                reactionTimeNanos = obs.reactionTimeNanos,
                isSignalTrial = obs.isSignalTrial,
                userRespondedSignal = obs.userRespondedSignal,
                isCorrect = obs.isCorrect,
                conditionTag = obs.conditionTag,
                eccentricityDeg = obs.eccentricityDegrees,
                outlierFlag = summary.trialFlags[obs.trialIndex] ?: OutlierFlag.VALID,
                payloadJson = """{"setSize":${obs.setSize}}"""
            )
        }

        val metricEntity = SessionMetric(
            metricId = "met_$sessionId",
            sessionId = sessionId,
            accuracy = summary.accuracy,
            primaryScore = primaryScore,
            dPrime = summary.dPrime,
            responseBiasBeta = summary.responseBiasBeta,
            medianRtMs = summary.medianRtMs,
            iqrRtMs = summary.iqrRtMs,
            inverseEfficiencyMs = summary.inverseEfficiencyScoreMs,
            cowanK = summary.cowanCapacityK,
            switchCostMs = summary.switchCostMs,
            congruenceEffectMs = summary.congruenceEffectMs,
            netWpm = null,
            grossWpm = null,
            ikiCv = null,
            effectiveReadingRate = null,
            isValidForPersonalRecord = !isPractice && summary.anticipatoryCount <= summary.totalTrials / 3,
            extendedMetricsJson = """{"commission":${summary.commissionErrors},"omission":${summary.omissionErrors},"lapses":${summary.lapseCount}}"""
        )

        val (adaptationSpec, decisionEntity) = if (!isPractice) {
            buildAdaptationForSession(
                sessionId = sessionId,
                exerciseId = exerciseId,
                currentDifficulty = difficultyLevel,
                outcomes = rawObservations.map { it.isCorrect },
                rtsMs = rawObservations.mapNotNull { it.reactionTimeMs },
                accuracy = summary.accuracy,
                rtCv = summary.rtCoefficientOfVariation,
                nowEpochMs = now
            )
        } else {
            null to null
        }

        database.withTransaction {
            database.sessionDao().commitCompletedSessionTransaction(
                session = sessionEntity,
                rawTrialEvents = trialEntities,
                derivedMetric = metricEntity,
                adaptationDecision = decisionEntity
            )
            if (adaptationSpec != null) {
                database.catalogDao().updateExerciseDifficulty(
                    exerciseId = exerciseId.id,
                    newLevel = adaptationSpec.effectiveDifficulty
                )
            }
            refreshEmpiricalAchievementsLocked(now)
        }

        recordSessionEvent(
            event = if (isPractice) UxInstrumentation.Event.SESSION_AS_PRACTICE
            else UxInstrumentation.Event.SESSION_FINISHED,
            isPractice = isPractice,
            atEpochMs = now
        )

        CommittedSessionOutcome(
            sessionId = sessionId,
            decisionId = decisionEntity?.decisionId,
            metric = metricEntity,
            adaptationSpec = adaptationSpec,
            psychometricSummary = summary
        )
    }

    /**
     * Records a completed TYPE keystroke-dynamics session with full Persian ZWNJ & IKI telemetry.
     */
    suspend fun recordTypingSession(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        seedDomain: StimulusSeedDomain,
        deterministicSeed: Long,
        isPractice: Boolean,
        startedAtEpochMs: Long,
        durationNanos: Long,
        targetText: String,
        finalTypedText: String,
        keystrokes: List<KeystrokeEventRecord>
    ): CommittedSessionOutcome = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val durationMs = (durationNanos / 1_000_000.0).coerceAtLeast(500.0)
        val typingSummary = TypingPsychometricsEngine.analyzeSession(
            targetText = targetText,
            finalTypedText = finalTypedText,
            events = keystrokes,
            explicitDurationMs = durationMs
        )
        val sessionId = "sess_${UUID.randomUUID()}"
        val versionId = database.catalogDao().getLatestVersionForExercise(exerciseId.id)?.versionId
            ?: "ver_${exerciseId.id}_1_0_0"

        val sessionEntity = ExerciseSession(
            sessionId = sessionId,
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            exerciseId = exerciseId.id,
            versionId = versionId,
            laboratoryId = LaboratoryId.TYPE,
            difficultyLevel = difficultyLevel,
            seedDomain = seedDomain,
            deterministicSeed = deterministicSeed,
            isPractice = isPractice,
            startedAtEpochMs = startedAtEpochMs,
            completedAtEpochMs = now,
            durationNanos = durationNanos
        )

        val trialEvents = keystrokes.take(500).mapIndexed { idx, ks ->
            val prevNanos = if (idx > 0) keystrokes[idx - 1].timestampNanos else ks.timestampNanos
            val ikiNanos = (ks.timestampNanos - prevNanos).coerceAtLeast(0L)
            TrialEvent(
                eventId = "evt_${sessionId}_$idx",
                sessionId = sessionId,
                trialIndex = idx,
                stimulusOnsetNanos = prevNanos,
                responseTimestampNanos = ks.timestampNanos,
                reactionTimeNanos = ikiNanos,
                isSignalTrial = !ks.isBackspace,
                userRespondedSignal = !ks.isBackspace,
                isCorrect = ks.isCorrectAfterNormalization,
                conditionTag = if (ks.isBackspace) "BACKSPACE" else "KEYSTROKE",
                eccentricityDeg = 0.0,
                outlierFlag = OutlierFlag.VALID,
                payloadJson = """{"expected":"${ks.expectedChar ?: ""}"}"""
            )
        }

        val metricEntity = SessionMetric(
            metricId = "met_$sessionId",
            sessionId = sessionId,
            accuracy = typingSummary.accuracy,
            primaryScore = typingSummary.netWpm,
            dPrime = null,
            responseBiasBeta = null,
            medianRtMs = typingSummary.medianIkiMs,
            iqrRtMs = typingSummary.sdIkiMs,
            inverseEfficiencyMs = typingSummary.meanErrorRecoveryLatencyMs,
            cowanK = null,
            switchCostMs = null,
            congruenceEffectMs = null,
            netWpm = typingSummary.netWpm,
            grossWpm = typingSummary.grossWpm,
            ikiCv = typingSummary.ikiCoefficientOfVariation,
            effectiveReadingRate = null,
            isValidForPersonalRecord = !isPractice && typingSummary.accuracy >= 0.80,
            extendedMetricsJson = """{"cpm":${typingSummary.cpm},"efficiency":${typingSummary.keystrokeEfficiency},"zwnjFidelity":${typingSummary.zwnjFidelity},"recoveryRate":${typingSummary.errorRecoveryRate}}"""
        )

        val outcomes = keystrokes.filter { !it.isBackspace }.map { it.isCorrectAfterNormalization }
        val rts = trialEvents.mapNotNull { it.reactionTimeNanos?.let { ns -> ns / 1_000_000.0 } }.filter { it > 15.0 }
        val (adaptationSpec, decisionEntity) = if (!isPractice) {
            buildAdaptationForSession(
                sessionId = sessionId,
                exerciseId = exerciseId,
                currentDifficulty = difficultyLevel,
                outcomes = outcomes,
                rtsMs = rts,
                accuracy = typingSummary.accuracy,
                rtCv = typingSummary.ikiCoefficientOfVariation,
                nowEpochMs = now
            )
        } else {
            null to null
        }

        database.withTransaction {
            database.sessionDao().commitCompletedSessionTransaction(
                session = sessionEntity,
                rawTrialEvents = trialEvents,
                derivedMetric = metricEntity,
                adaptationDecision = decisionEntity
            )
            if (adaptationSpec != null) {
                database.catalogDao().updateExerciseDifficulty(
                    exerciseId = exerciseId.id,
                    newLevel = adaptationSpec.effectiveDifficulty
                )
            }
            refreshEmpiricalAchievementsLocked(now)
        }

        recordSessionEvent(
            event = if (isPractice) UxInstrumentation.Event.SESSION_AS_PRACTICE
            else UxInstrumentation.Event.SESSION_FINISHED,
            isPractice = isPractice,
            atEpochMs = now
        )

        CommittedSessionOutcome(
            sessionId = sessionId,
            decisionId = decisionEntity?.decisionId,
            metric = metricEntity,
            adaptationSpec = adaptationSpec,
            typingSummary = typingSummary
        )
    }

    /**
     * Records a completed READ session enforcing the <60% comprehension Anti-Gaming Skimming Guardrail.
     */
    suspend fun recordReadingSession(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        language: AppLanguage,
        seedDomain: StimulusSeedDomain,
        deterministicSeed: Long,
        isPractice: Boolean,
        startedAtEpochMs: Long,
        readingDurationNanos: Long,
        passageText: String,
        questionOutcomes: List<Boolean>,
        recallKeywordsExpected: List<String>,
        recallUserResponse: String
    ): CommittedSessionOutcome = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val readingDurationMs = (readingDurationNanos / 1_000_000.0).coerceAtLeast(1_000.0)
        val readingSummary = ReadingPsychometricsEngine.evaluateReadingSession(
            passage = passageText,
            language = language,
            readingDurationMs = readingDurationMs,
            questionsTotal = questionOutcomes.size,
            questionsCorrect = questionOutcomes.count { it },
            recallKeywordsExpected = recallKeywordsExpected,
            recallUserResponse = recallUserResponse
        )

        val sessionId = "sess_${UUID.randomUUID()}"
        val versionId = database.catalogDao().getLatestVersionForExercise(exerciseId.id)?.versionId
            ?: "ver_${exerciseId.id}_1_0_0"

        val sessionEntity = ExerciseSession(
            sessionId = sessionId,
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            exerciseId = exerciseId.id,
            versionId = versionId,
            laboratoryId = LaboratoryId.READ,
            difficultyLevel = difficultyLevel,
            seedDomain = seedDomain,
            deterministicSeed = deterministicSeed,
            isPractice = isPractice,
            startedAtEpochMs = startedAtEpochMs,
            completedAtEpochMs = now,
            durationNanos = readingDurationNanos
        )

        val trialEvents = questionOutcomes.mapIndexed { idx, ok ->
            TrialEvent(
                eventId = "evt_${sessionId}_$idx",
                sessionId = sessionId,
                trialIndex = idx,
                stimulusOnsetNanos = 0L,
                responseTimestampNanos = readingDurationNanos,
                reactionTimeNanos = readingDurationNanos / questionOutcomes.size.coerceAtLeast(1),
                isSignalTrial = true,
                userRespondedSignal = ok,
                isCorrect = ok,
                conditionTag = "COMPREHENSION_VERIFY",
                eccentricityDeg = 0.0,
                outlierFlag = OutlierFlag.VALID,
                payloadJson = """{"validity":"${readingSummary.validityStatus.name}"}"""
            )
        }

        val metricEntity = SessionMetric(
            metricId = "met_$sessionId",
            sessionId = sessionId,
            accuracy = readingSummary.comprehensionAccuracy,
            primaryScore = readingSummary.effectiveReadingRate,
            dPrime = null,
            responseBiasBeta = null,
            medianRtMs = null,
            iqrRtMs = null,
            inverseEfficiencyMs = null,
            cowanK = null,
            switchCostMs = null,
            congruenceEffectMs = null,
            netWpm = readingSummary.rawWpm,
            grossWpm = readingSummary.rawWpm,
            ikiCv = null,
            effectiveReadingRate = readingSummary.effectiveReadingRate,
            isValidForPersonalRecord = !isPractice && readingSummary.isPersonalRecordEligible,
            extendedMetricsJson = """{"validity":"${readingSummary.validityStatus.name}","recallAcc":${readingSummary.recallAccuracy},"readability":${readingSummary.readabilityScore}}"""
        )

        val (adaptationSpec, decisionEntity) = if (!isPractice) {
            buildAdaptationForSession(
                sessionId = sessionId,
                exerciseId = exerciseId,
                currentDifficulty = difficultyLevel,
                outcomes = questionOutcomes,
                rtsMs = emptyList(),
                accuracy = readingSummary.comprehensionAccuracy,
                rtCv = 0.15,
                nowEpochMs = now
            )
        } else {
            null to null
        }

        database.withTransaction {
            database.sessionDao().commitCompletedSessionTransaction(
                session = sessionEntity,
                rawTrialEvents = trialEvents,
                derivedMetric = metricEntity,
                adaptationDecision = decisionEntity
            )
            if (adaptationSpec != null) {
                database.catalogDao().updateExerciseDifficulty(
                    exerciseId = exerciseId.id,
                    newLevel = adaptationSpec.effectiveDifficulty
                )
            }
            refreshEmpiricalAchievementsLocked(now)
        }

        recordSessionEvent(
            event = if (isPractice) UxInstrumentation.Event.SESSION_AS_PRACTICE
            else UxInstrumentation.Event.SESSION_FINISHED,
            isPractice = isPractice,
            atEpochMs = now
        )

        CommittedSessionOutcome(
            sessionId = sessionId,
            decisionId = decisionEntity?.decisionId,
            metric = metricEntity,
            adaptationSpec = adaptationSpec,
            readingSummary = readingSummary
        )
    }

    /**
     * 1-Tap Glass-Box User Governance over any Bayesian Adaptation Decision:
     * INSPECTED, ACCEPTED, or OVERRIDDEN (reverting or manually setting target difficulty).
     */
    suspend fun applyAdaptationUserGovernance(
        decisionId: String,
        exerciseId: ExerciseId,
        action: AdaptationUserAction,
        overrideDifficulty: Int? = null
    ) = withContext(Dispatchers.IO) {
        val all = database.sessionDao().getAllAdaptationsRaw()
        val target = all.firstOrNull { it.decisionId == decisionId } ?: return@withContext
        val effective = when (action) {
            AdaptationUserAction.OVERRIDDEN ->
                (overrideDifficulty ?: target.previousDifficulty).coerceIn(1, 10)
            else -> target.recommendedDifficulty
        }
        database.withTransaction {
            database.sessionDao().updateAdaptationUserGovernance(
                decisionId = decisionId,
                action = action,
                effectiveDifficulty = effective
            )
            database.catalogDao().updateExerciseDifficulty(exerciseId.id, effective)
        }
    }

    /**
     * Commits a standardized psychometric assessment (Baseline, Independent Standardized, or Delayed Retention).
     */
    suspend fun recordStandardizedAssessment(
        assessmentType: String,
        seedDomain: StimulusSeedDomain,
        startedAtEpochMs: Long,
        labScores: Map<LaboratoryId, Triple<ExerciseId, Double, Double>> // (exercise, accuracy, medianRtMs)
    ): Assessment = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val assessmentId = "asmt_${UUID.randomUUID()}"
        val results = labScores.entries.map { (lab, triple) ->
            val (exId, acc, rtMs) = triple
            val speedFactor = (1.0 - (rtMs / 2500.0).coerceIn(0.0, 0.7))
            val normScore = ((acc * 75.0) + (speedFactor * 25.0)).coerceIn(0.0, 100.0)
            AssessmentResult(
                resultId = "ares_${assessmentId}_${lab.name}",
                assessmentId = assessmentId,
                laboratoryId = lab,
                exerciseId = exId.id,
                normalizedScore = normScore,
                accuracy = acc,
                medianRtMs = rtMs,
                diagnosticNoteFa = "دقت ${(acc * 100).toInt()}٪ • میانه زمان واکنش ${rtMs.toInt()} میلی‌ثانیه (بذر ایزوله ${seedDomain.name})",
                diagnosticNoteEn = "Accuracy ${(acc * 100).toInt()}% • Median RT ${rtMs.toInt()} ms (Isolated Seed ${seedDomain.name})"
            )
        }
        val composite = if (results.isNotEmpty()) results.map { it.normalizedScore }.average() else 0.0
        val assessment = Assessment(
            assessmentId = assessmentId,
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            assessmentType = assessmentType,
            seedDomain = seedDomain,
            startedAtEpochMs = startedAtEpochMs,
            completedAtEpochMs = now,
            compositeIndex = composite
        )
        val baselines = if (assessmentType == "BASELINE") {
            results.map { r ->
                BaselineRecord(
                    baselineId = "base_${r.laboratoryId.name}",
                    profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                    laboratoryId = r.laboratoryId,
                    exerciseId = r.exerciseId,
                    initialDifficulty = ((r.normalizedScore / 15.0).toInt()).coerceIn(1, 6),
                    baselinePrimaryScore = r.normalizedScore,
                    baselineAccuracy = r.accuracy,
                    recordedAtEpochMs = now
                )
            }
        } else {
            emptyList()
        }

        database.withTransaction {
            database.assessmentAndPlannerDao().commitAssessmentTransaction(
                assessment = assessment,
                results = results,
                baselines = baselines
            )
            if (assessmentType == "BASELINE") {
                val prof = database.profileDao().getPrimaryProfile()
                if (prof != null) {
                    database.profileDao().upsertProfile(prof.copy(baselineCompleted = true, lastActiveEpochMs = now))
                }
                baselines.forEach { b ->
                    database.catalogDao().updateExerciseDifficulty(b.exerciseId, b.initialDifficulty)
                }
            }
            refreshEmpiricalAchievementsLocked(now)
        }
        assessment
    }

    /**
     * Updates the weekly Training Plan while strictly enforcing at least 1 mandatory recovery rest day
     * (`targetDaysPerWeek <= 6`).
     */
    suspend fun saveTrainingPlanWithRestEnforcement(
        goalFocusLab: LaboratoryId,
        requestedDaysPerWeek: Int,
        restDayLabel: String
    ) = withContext(Dispatchers.IO) {
        HadafDatabaseSeeder.ensureSeeded(database)
        val now = System.currentTimeMillis()
        val enforcedActiveDays = requestedDaysPerWeek.coerceIn(2, 6) // Minimum 1 rest day guaranteed!
        val restDayIndex = when (restDayLabel.uppercase()) {
            "MONDAY" -> 1
            "TUESDAY" -> 2
            "WEDNESDAY" -> 3
            "THURSDAY" -> 4
            "FRIDAY" -> 5
            "SATURDAY" -> 6
            else -> 7
        }
        val activeDayNumbers = (1..7).filter { it != restDayIndex }.take(enforcedActiveDays)
        val focusExercises = ExerciseId.byLaboratory(goalFocusLab)
        val allExercises = ExerciseId.entries

        val plan = TrainingPlan(
            planId = HadafDatabase.DEFAULT_PLAN_ID,
            profileId = HadafDatabase.DEFAULT_PROFILE_ID,
            titleFa = "برنامه هدفمند ${goalFocusLab.title.fa} (${enforcedActiveDays} روز تمرین + بازیابی الزامی)",
            titleEn = "Targeted ${goalFocusLab.title.en} Plan ($enforcedActiveDays Active Days + Mandatory Recovery)",
            goalFocusLab = goalFocusLab,
            targetDaysPerWeek = enforcedActiveDays,
            restDaysMask = listOf(restDayLabel.uppercase()),
            isActive = true,
            createdAtEpochMs = now
        )

        val items = activeDayNumbers.flatMapIndexed { idx, dayNum ->
            val primaryEx = focusExercises[idx % focusExercises.size]
            val crossEx = allExercises[(idx * 7 + 3) % allExercises.size]
            listOf(
                TrainingPlanItem(
                    itemId = "plan_item_${dayNum}_1",
                    planId = plan.planId,
                    dayOfWeek = dayNum,
                    slotOrder = 1,
                    exerciseId = primaryEx.id,
                    targetMinutes = 7,
                    completedThisCycle = false
                ),
                TrainingPlanItem(
                    itemId = "plan_item_${dayNum}_2",
                    planId = plan.planId,
                    dayOfWeek = dayNum,
                    slotOrder = 2,
                    exerciseId = crossEx.id,
                    targetMinutes = 6,
                    completedThisCycle = false
                )
            )
        }
        database.assessmentAndPlannerDao().replaceTrainingPlanSchedule(plan, items)
    }

    suspend fun toggleTrainingPlanItemCompleted(itemId: String, completed: Boolean) =
        withContext(Dispatchers.IO) {
            database.assessmentAndPlannerDao().setPlanItemCompleted(itemId, completed)
        }

    suspend fun exportBackup(passphrase: String): Pair<ByteArray, BackupMetadata> =
        backupManager.exportEncryptedBackup(passphrase)

    suspend fun previewRestore(archiveBytes: ByteArray, passphrase: String): RestorePreviewOutcome =
        backupManager.previewEncryptedBackupInMemory(archiveBytes, passphrase)

    suspend fun commitRestore(ready: RestorePreviewOutcome.ReadyForRestore): BackupMetadata =
        backupManager.commitTransactionalRestore(ready)

    suspend fun wipeAllLocalDataAndReseed() = withContext(Dispatchers.IO) {
        database.withTransaction {
            database.assessmentAndPlannerDao().wipeAllUserProfilesCascade()
        }
        HadafDatabaseSeeder.ensureSeeded(database)
    }

    private suspend fun buildAdaptationForSession(
        sessionId: String,
        exerciseId: ExerciseId,
        currentDifficulty: Int,
        outcomes: List<Boolean>,
        rtsMs: List<Double>,
        accuracy: Double,
        rtCv: Double,
        nowEpochMs: Long
    ): Pair<AdaptationDecisionSpec, AdaptationDecision> {
        val priorDecision = database.sessionDao().getLatestAdaptationForExercise(exerciseId.id)
        val daysSinceLast = if (priorDecision != null) {
            max(0.0, (nowEpochMs - priorDecision.createdAtEpochMs) / 86_400_000.0)
        } else {
            0.0
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val circadian = CircadianWindow.fromHourOfDay(hour)

        val spec = BayesianAdaptiveEngine.computeAdaptation(
            AdaptiveInputVector(
                exerciseId = exerciseId,
                currentDifficultyLevel = currentDifficulty,
                trialOutcomes = outcomes,
                trialReactionTimesMs = rtsMs,
                sessionAccuracy = accuracy,
                rtCoefficientOfVariation = rtCv,
                circadianWindow = circadian,
                daysSinceLastSession = daysSinceLast,
                priorPosteriorMean = priorDecision?.questPosteriorMean,
                priorPosteriorSd = priorDecision?.questPosteriorSd,
                staircaseRule = StaircaseRule.THREE_DOWN_ONE_UP
            )
        )

        val entity = AdaptationDecision(
            decisionId = "dec_$sessionId",
            sessionId = sessionId,
            exerciseId = exerciseId.id,
            previousDifficulty = spec.previousDifficulty,
            recommendedDifficulty = spec.recommendedDifficulty,
            effectiveDifficulty = spec.effectiveDifficulty,
            staircaseEstimate = spec.staircaseEstimate,
            questPosteriorMean = spec.questPosteriorMean,
            questPosteriorSd = spec.questPosteriorSd,
            fatigueDetected = spec.fatigueDetected,
            confidenceScore = spec.confidenceScore,
            userAction = spec.userAction,
            rationaleFa = spec.rationale.fa,
            rationaleEn = spec.rationale.en,
            factorsFa = spec.factorBreakdown.map { it.fa },
            factorsEn = spec.factorBreakdown.map { it.en },
            createdAtEpochMs = nowEpochMs
        )
        return spec to entity
    }

    private suspend fun refreshEmpiricalAchievementsLocked(nowEpochMs: Long) {
        val currentAchievements = database.profileDao().getAllAchievements()
        if (currentAchievements.isEmpty()) return

        val profile = database.profileDao().getPrimaryProfile()
        val sessions = database.sessionDao().getAllSessionsRaw().filter { !it.isPractice }
        val metricsBySession = database.sessionDao().getAllMetricsRaw().associateBy { it.sessionId }

        val maxVisionDPrime = sessions
            .filter { it.laboratoryId == LaboratoryId.VISION }
            .mapNotNull { metricsBySession[it.sessionId]?.takeIf { m -> m.isValidForPersonalRecord }?.dPrime }
            .maxOrNull() ?: 0.0

        val hasStableTyping = sessions
            .filter { it.laboratoryId == LaboratoryId.TYPE }
            .any { s ->
                val m = metricsBySession[s.sessionId]
                m != null && m.accuracy >= 0.95 && (m.ikiCv ?: 1.0) <= 0.18
            }

        val maxReadErr = sessions
            .filter { it.laboratoryId == LaboratoryId.READ }
            .mapNotNull { s ->
                val m = metricsBySession[s.sessionId]
                if (m != null && m.isValidForPersonalRecord && m.accuracy >= 0.80) m.effectiveReadingRate else null
            }
            .maxOrNull() ?: 0.0

        val brainSessionCount = sessions.count { it.laboratoryId == LaboratoryId.BRAIN }

        val updated = currentAchievements.map { ach ->
            when (ach.achievementId) {
                "ach_baseline_calibrated" -> {
                    val done = profile?.baselineCompleted == true
                    ach.copy(
                        progressRatio = if (done) 1.0 else 0.0,
                        unlockedAtEpochMs = ach.unlockedAtEpochMs ?: if (done) nowEpochMs else null
                    )
                }
                "ach_vision_dprime_2_5" -> {
                    val prog = min(1.0, maxVisionDPrime / 2.50)
                    ach.copy(
                        progressRatio = prog,
                        unlockedAtEpochMs = ach.unlockedAtEpochMs ?: if (prog >= 1.0) nowEpochMs else null
                    )
                }
                "ach_type_rhythm_mastery" -> {
                    ach.copy(
                        progressRatio = if (hasStableTyping) 1.0 else min(0.8, sessions.count { it.laboratoryId == LaboratoryId.TYPE } * 0.2),
                        unlockedAtEpochMs = ach.unlockedAtEpochMs ?: if (hasStableTyping) nowEpochMs else null
                    )
                }
                "ach_read_verified_err_250" -> {
                    val prog = min(1.0, maxReadErr / 250.0)
                    ach.copy(
                        progressRatio = prog,
                        unlockedAtEpochMs = ach.unlockedAtEpochMs ?: if (prog >= 1.0) nowEpochMs else null
                    )
                }
                "ach_brain_quad_domain_10" -> {
                    val prog = min(1.0, brainSessionCount / 10.0)
                    ach.copy(
                        progressRatio = prog,
                        unlockedAtEpochMs = ach.unlockedAtEpochMs ?: if (prog >= 1.0) nowEpochMs else null
                    )
                }
                else -> ach
            }
        }
        database.profileDao().upsertAchievements(updated)
    }
}
