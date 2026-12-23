package com.sukoon.dhikr.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sukoon.dhikr.MainActivity
import com.sukoon.dhikr.R
import com.sukoon.dhikr.core.FaStrings
import com.sukoon.dhikr.core.stringsFor
import com.sukoon.dhikr.data.SettingsStore
import com.sukoon.dhikr.data.ReminderRepository
import com.sukoon.dhikr.domain.logic.ReminderPlanner
import com.sukoon.dhikr.domain.model.Reminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Local-only reminder scheduling. Uses AlarmManager with an exact alarm when
 * permitted and degrades gracefully to an inexact window otherwise. Nothing
 * leaves the device.
 */
class ReminderScheduler(
    private val context: Context,
    private val repository: ReminderRepository,
    private val settingsStore: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun rescheduleAll() {
        scope.launch {
            val settings = settingsStore.settings.first()
            val now = System.currentTimeMillis()
            val offsetMinutes = java.util.TimeZone.getDefault().getOffset(now) / 60_000
            val reminders = repository.allNow()
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            for (r in reminders) {
                cancelAlarm(alarmManager, r.id)
                if (!r.isEnabled) continue
                val next = ReminderPlanner.nextTriggerMs(
                    nowMs = now,
                    reminder = r,
                    offsetMinutes = offsetMinutes,
                    quietFromHour = settings.quietFromMinutes / 60,
                    quietFromMinute = settings.quietFromMinutes % 60,
                    quietToHour = settings.quietToMinutes / 60,
                    quietToMinute = settings.quietToMinutes % 60,
                ) ?: continue
                scheduleAlarm(alarmManager, r, next)
            }
        }
    }

    fun schedule(reminder: Reminder) = rescheduleAll()
    fun cancel(reminderId: String) {
        scope.launch {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            cancelAlarm(alarmManager, reminderId)
        }
    }

    private fun scheduleAlarm(alarmManager: AlarmManager, reminder: Reminder, triggerAtMs: Long) {
        val pi = pendingIntent(context, reminder.id, reminder.label, create = true) ?: return
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else true
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        } else {
            alarmManager.setWindow(AlarmManager.RTC_WAKEUP, triggerAtMs, 10 * 60_000L, pi)
        }
    }

    private fun cancelAlarm(alarmManager: AlarmManager, reminderId: String) {
        val pi = pendingIntent(context, reminderId, "", create = false) ?: return
        alarmManager.cancel(pi)
        pi.cancel()
    }

    companion object {
        const val CHANNEL_REMINDERS = "sukoon_reminders"
        const val EXTRA_LABEL = "extra_label"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(CHANNEL_REMINDERS) == null) {
                    val strings = stringsFor("fa")
                    val channel = NotificationChannel(
                        CHANNEL_REMINDERS,
                        strings.reminders,
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = strings.remindersHint
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun pendingIntent(context: Context, reminderId: String, label: String, create: Boolean): PendingIntent? {
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra(EXTRA_LABEL, label)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            return if (create) {
                PendingIntent.getBroadcast(context, reminderId.hashCode(), intent, flags)
            } else {
                PendingIntent.getBroadcast(context, reminderId.hashCode(), intent, flags or PendingIntent.FLAG_NO_CREATE)
            }
        }
    }
}

/** Fires the local notification when an alarm triggers. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureChannel(context)
        val label = intent.getStringExtra(ReminderScheduler.EXTRA_LABEL)
            .orEmpty().ifBlank { stringsFor("fa").appName }

        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0),
        )

        val strings = stringsFor("fa")
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(strings.appName)
            .setContentText(label)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        val id = (intent.getStringExtra(ReminderScheduler.EXTRA_LABEL) ?: "r").hashCode()
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                NotificationManagerCompat.from(context).notify(id, notification)
            }
        } catch (_: SecurityException) {
            // Permission revoked mid-flight — skip silently, never crash.
        }

        // Reschedule the next occurrence of every reminder (rolling chain).
        val pending = goAsync()
        Thread {
            try {
                val container = (context.applicationContext as? com.sukoon.dhikr.SukoonApp)?.container
                container?.reminderScheduler?.rescheduleAll()
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Re-arms reminders after reboot or clock changes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) return
        val pending = goAsync()
        Thread {
            try {
                val container = (context.applicationContext as? com.sukoon.dhikr.SukoonApp)?.container
                container?.reminderScheduler?.rescheduleAll()
            } finally {
                pending.finish()
            }
        }.start()
    }
}
