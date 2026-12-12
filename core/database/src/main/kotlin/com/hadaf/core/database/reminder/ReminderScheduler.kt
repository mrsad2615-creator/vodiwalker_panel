package com.hadaf.core.database.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arms exactly one local alarm, or clears the one that exists.
 *
 * **Why one alarm and not a scheduled worker.** The reminder is a clock event with a known instant;
 * `AlarmManager` is the only local mechanism that survives the app being killed without a background
 * service, and it needs no dependency, no network and no account. `setAndAllowWhileIdle` is used
 * because the person chose a window, not an exact second — Doze is allowed to move it inside the
 * hour, which is exactly the tolerance the policy was written with.
 *
 * **Why it always cancels first.** A stale alarm is the worst kind of bug: the person turns the
 * reminder off, an alarm armed an hour earlier still fires, and the product has lied about a setting
 * it promised to honour. Cancel-then-arm makes "off" mean off.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val decisionSource: ReminderDecisionSource
) {

    private fun alarmManager(): AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private fun pendingIntent(): PendingIntent? {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getBroadcast(
            context,
            ReminderReceiver.REQUEST_CODE,
            intent,
            flags
        )
    }

    /**
     * Recompute and re-arm. Safe to call from anywhere, any number of times: it is idempotent and it
     * never throws into the caller's face — a failed alarm must not break saving a setting.
     */
    suspend fun reschedule(measurementRunning: Boolean = false): ReminderDecision {
        val decision = runCatching { decisionSource.decide(measurementRunning = measurementRunning) }
            .getOrElse { ReminderDecision(null, null, null, ReminderDecision.QuietReason.NO_ALLOWED_DAY) }
        apply(decision)
        return decision
    }

    /** Clear the alarm without consulting the policy — used when the person switches reminders off. */
    fun cancel() {
        val manager = alarmManager() ?: return
        pendingIntent()?.let { manager.cancel(it); it.cancel() }
    }

    private fun apply(decision: ReminderDecision) {
        val manager = alarmManager() ?: return
        val pending = pendingIntent() ?: return
        manager.cancel(pending)
        val triggerAt = decision.triggerAtEpochMs ?: return
        runCatching {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }.onFailure {
            // A device that refuses exact alarms still deserves a reminder attempt; set() is the
            // non-exact fallback and is honest about being approximate.
            runCatching { manager.set(AlarmManager.RTC_WAKEUP, triggerAt, pending) }
        }
    }
}
