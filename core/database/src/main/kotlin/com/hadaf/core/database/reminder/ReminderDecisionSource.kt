package com.hadaf.core.database.reminder

import com.hadaf.core.database.HadafDatabase
import com.hadaf.core.database.analytics.UxRecorder
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.domain.psychometrics.goal.GoalEngine
import com.hadaf.domain.psychometrics.goal.ReminderPolicy
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * Turns [ReminderPolicy] into an actual alarm — the step v16.1 left undone.
 *
 * The chain is deliberately short and entire local:
 *
 * 1. [ReminderDecision] reads what the database already knows (the chosen window, the rest days, the
 *    week so far) and asks the domain policy which moment is allowed next.
 * 2. [ReminderScheduler] arms exactly one alarm for that moment, cancelling whatever was armed before
 *    — so a changed window or a finished week cannot leave a stale notification behind.
 * 3. [ReminderReceiver] fires, re-asks the policy *at fire time* (a person may have trained in
 *    between), posts at most one notification, records the delivery, and re-arms.
 *
 * Nothing here holds a network permission, and nothing leaves the device: `AlarmManager` is a local
 * clock, and the notification is built from strings in this APK.
 */
data class ReminderDecision(
    /** Epoch milliseconds of the next allowed reminder, or null when the app should stay quiet. */
    val triggerAtEpochMs: Long?,
    /** The day and hour the policy chose, kept for the copy and for the settings label. */
    val dayEpochDay: Long?,
    val hour: Int?,
    /** True when the alarm must be cancelled rather than re-armed. */
    val staysQuietBecause: QuietReason?
) {
    enum class QuietReason {
        DISABLED,
        WEEK_COMPLETE,
        NO_ALLOWED_DAY,
        MEASUREMENT_RUNNING
    }
}

@Singleton
class ReminderDecisionSource @Inject constructor(
    private val database: HadafDatabase,
    private val repository: HadafRepository,
    private val recorder: UxRecorder
) {

    /** What should happen right now, given the stored settings and the sessions on record. */
    suspend fun decide(
        nowEpochMs: Long = System.currentTimeMillis(),
        measurementRunning: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault()
    ): ReminderDecision {
        val preference = database.profileDao().getPreference(HadafDatabase.DEFAULT_PROFILE_ID)
            ?: return ReminderDecision(null, null, null, ReminderDecision.QuietReason.DISABLED)
        if (!preference.reminderEnabled) {
            return ReminderDecision(null, null, null, ReminderDecision.QuietReason.DISABLED)
        }

        val context = repository.reminderContext(
            nowEpochMs = nowEpochMs,
            window = ReminderPolicy.Window(preference.reminderFromHour, preference.reminderToHour),
            weekdaysMask = preference.reminderWeekdaysMask,
            measurementRunning = measurementRunning
        )

        val next = ReminderPolicy.next(context)
            ?: return ReminderDecision(
                triggerAtEpochMs = null,
                dayEpochDay = null,
                hour = null,
                staysQuietBecause = if (context.sessionsThisWeek >= context.targetThisWeek) {
                    ReminderDecision.QuietReason.WEEK_COMPLETE
                } else if (measurementRunning) {
                    ReminderDecision.QuietReason.MEASUREMENT_RUNNING
                } else {
                    ReminderDecision.QuietReason.NO_ALLOWED_DAY
                }
            )

        val triggerAt = triggerAtMillis(next.epochDay, next.hour, zone)
        // An alarm in the past would fire immediately and then look like a bug; the next scan is
        // already a day ahead in that case, so a past instant is treated as "nothing to arm".
        if (triggerAt <= nowEpochMs) {
            return ReminderDecision(null, null, null, ReminderDecision.QuietReason.NO_ALLOWED_DAY)
        }
        return ReminderDecision(triggerAt, next.epochDay, next.hour, null)
    }

    /** The stored language, so the reminder arrives in the language the person reads. */
    suspend fun language(): com.hadaf.domain.psychometrics.model.AppLanguage =
        database.profileDao().getPreference(HadafDatabase.DEFAULT_PROFILE_ID)?.language
            ?: com.hadaf.domain.psychometrics.model.AppLanguage.FA

    /** Record the delivery. Only the receiver calls this, and only when a notification was posted. */
    suspend fun noteFired(nowEpochMs: Long = System.currentTimeMillis()) {
        recorder.record(UxInstrumentation.Event.REMINDER_FIRED, null, nowEpochMs)
    }

    companion object {
        /**
         * The instant the policy means, in the device's own timezone.
         *
         * Epoch days are UTC-based, so the conversion has to happen through `LocalDate` in the local
         * zone; adding 24 h of milliseconds to a UTC midnight would fire an hour late for half the
         * world for half the year. Tested in `ReminderScheduleTest`.
         */
        fun triggerAtMillis(epochDay: Long, hour: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
            LocalDate.ofEpochDay(epochDay)
                .atTime(hour.coerceIn(0, 23), 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()

        /** The inverse, for the settings label: which day and hour an alarm is set for. */
        fun describedAs(triggerAtEpochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Int> {
            val local = Instant.ofEpochMilli(triggerAtEpochMs).atZone(zone).toLocalDateTime()
            return local.toLocalDate().toEpochDay() to local.hour
        }

        /** Convenience for callers that only want to know whether anything will fire. */
        suspend fun anyAllowed(decision: ReminderDecision): Boolean = decision.triggerAtEpochMs != null

        /** Exposed so a screen can print "next reminder: Tuesday 19:00" without duplicating the rule. */
        fun isoDayOfWeek(epochDay: Long): Int = GoalEngine.isoDayOfWeek(epochDay)
    }
}
