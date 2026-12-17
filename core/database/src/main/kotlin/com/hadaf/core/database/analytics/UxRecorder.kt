package com.hadaf.core.database.analytics

import com.hadaf.core.database.HadafDatabase
import com.hadaf.core.database.entity.UxEvent
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only writer of `ux_events`.
 *
 * Centralised on purpose: if every screen built its own row, a section could quietly file an event
 * under another section's name, and the measurement would be worse than none. This recorder derives
 * the section from the event enum, refuses unknown names by construction, and honours the person's
 * switch in settings before writing anything.
 *
 * It also remembers — in memory only — when home was last shown, so the one number home is judged on
 * (*seconds from home visible to first trial*) can be computed without a background service, without
 * persistence, and without guessing: if the process restarted, the measurement is honestly skipped.
 */
@Singleton
class UxRecorder @Inject constructor(
    private val database: HadafDatabase
) {

    @Volatile
    private var homeShownAtMs: Long? = null

    @Volatile
    private var firstTrialRecorded: Boolean = false

    /** When the arena that is currently open began, or null when nothing is running. */
    @Volatile
    private var sessionStartedAtMs: Long? = null

    /**
     * Write one event.
     *
     * @param numericValue a count, a duration in ms or an accuracy ratio — whatever the event means;
     *   never a score, because a score already lives in the append-only ledger.
     */
    suspend fun record(
        event: UxInstrumentation.Event,
        numericValue: Double? = null,
        atEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (event == UxInstrumentation.Event.SESSION_FINISHED ||
            event == UxInstrumentation.Event.SESSION_AS_PRACTICE
        ) {
            clearOpenSession()
        }
        val preference = database.profileDao().getPreference(HadafDatabase.DEFAULT_PROFILE_ID)
        if (preference != null && !preference.uxEventsEnabled) return false
        database.assessmentAndPlannerDao().insertUxEvent(
            UxEvent(
                eventId = "ux_${UUID.randomUUID()}",
                profileId = HadafDatabase.DEFAULT_PROFILE_ID,
                eventName = event.wireName,
                section = event.section.wireName,
                epochDay = atEpochMs / 86_400_000L,
                numericValue = numericValue,
                createdAtEpochMs = atEpochMs
            )
        )
        return true
    }

    /**
     * Called when the home screen becomes visible.
     *
     * The in-memory mark is reset here rather than on process start: "time to first trial" is only
     * meaningful from the moment the person actually looked at the suggestion.
     */
    suspend fun onHomeShown(atEpochMs: Long = System.currentTimeMillis()) {
        homeShownAtMs = atEpochMs
        firstTrialRecorded = false
        record(UxInstrumentation.Event.HOME_SHOWN, null, atEpochMs)
    }

    /**
     * Called when the countdown ends and an arena opens: one start event plus the home-visit clock.
     *
     * A single entry point so the five laboratories cannot disagree about what "a session started"
     * means — and so a sixth laboratory added later gets both measurements by calling one method.
     */
    suspend fun beginSession(atEpochMs: Long = System.currentTimeMillis()) {
        sessionStartedAtMs = atEpochMs
        record(UxInstrumentation.Event.SESSION_STARTED, null, atEpochMs)
        onTrialBegan(atEpochMs)
    }

    /**
     * Called when a run ends without completing — the person pressed stop, or the screen went away.
     *
     * The elapsed time is the useful part: a stop after four seconds and a stop after four minutes are
     * different problems, and only one of them is about the protocol's length. Nothing is recorded
     * when no session was open, so a back press on the briefing screen is not counted as an abort.
     */
    suspend fun onSessionAborted(atEpochMs: Long = System.currentTimeMillis()) {
        val startedAt = sessionStartedAtMs ?: return
        sessionStartedAtMs = null
        record(
            UxInstrumentation.Event.SESSION_STOPPED_EARLY,
            (atEpochMs - startedAt).coerceAtLeast(0L).toDouble(),
            atEpochMs
        )
    }

    /** A completed run clears the open-session mark, so the later navigation is not an abort. */
    private fun clearOpenSession() {
        sessionStartedAtMs = null
    }

    /**
     * Called when the first trial of a session begins, from any laboratory.
     *
     * Records at most once per home visit, and only when the home screen was actually seen in this
     * process — a made-up zero would be the most flattering possible lie about the app's own speed.
     */
    suspend fun onTrialBegan(atEpochMs: Long = System.currentTimeMillis()) {
        if (firstTrialRecorded) return
        val shown = homeShownAtMs ?: return
        val elapsed = (atEpochMs - shown).coerceAtLeast(0L)
        if (record(UxInstrumentation.Event.TIME_TO_FIRST_TRIAL, elapsed.toDouble(), atEpochMs)) {
            firstTrialRecorded = true
        }
    }

    suspend fun countSince(event: UxInstrumentation.Event, fromEpochMs: Long): Int =
        database.assessmentAndPlannerDao().countUxEventsSince(HadafDatabase.DEFAULT_PROFILE_ID, event.wireName, fromEpochMs)

    suspend fun averageSince(event: UxInstrumentation.Event, fromEpochMs: Long): Double? =
        database.assessmentAndPlannerDao().averageUxValueSince(HadafDatabase.DEFAULT_PROFILE_ID, event.wireName, fromEpochMs)
}
