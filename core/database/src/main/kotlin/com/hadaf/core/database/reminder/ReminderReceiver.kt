package com.hadaf.core.database.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The moment the alarm finally fires.
 *
 * Three rules govern what happens here, and each of them exists because the alternative would be
 * dishonest or rude:
 *
 * 1. **Re-ask the policy at fire time.** The alarm was armed hours or days ago; the person may have
 *    trained since, finished the week, or turned reminders off. Firing anyway would make the
 *    reminder the one part of the app that ignores its own data.
 * 2. **Post at most one notification, with no guilt in it.** The copy offers a session and says where
 *    to turn it off; it never counts days missed, never says "don't break your streak", and never
 *    invents urgency.
 * 3. **Record the delivery, then re-arm.** Without the record, "does reminding help?" can never be
 *    answered; without the re-arm, the reminder works exactly once.
 */
class ReminderReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReminderEntryPoint {
        fun decisionSource(): ReminderDecisionSource
        fun scheduler(): ReminderScheduler
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entry = EntryPointAccessors.fromApplication(appContext, ReminderEntryPoint::class.java)
                val decision = entry.decisionSource().decide()
                // The policy is the authority, not the alarm that was set earlier.
                if (decision.staysQuietBecause != null) {
                    entry.scheduler().reschedule()
                    return@launch
                }
                val language = entry.decisionSource().language()
                if (ReminderNotifications.post(appContext, language)) {
                    entry.decisionSource().noteFired()
                }
                entry.scheduler().reschedule()
            } catch (t: Throwable) {
                // A receiver that crashes is uninstalled by the platform in spirit if not in fact:
                // swallow, and leave the next alarm to the app's own launch path.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE: String = "com.hadaf.core.database.reminder.FIRE"
        const val REQUEST_CODE: Int = 4_601
        const val REQUEST_ID_LAUNCH: Int = 4_603
    }
}

/**
 * Building and posting the single notification, plus its channel.
 *
 * The copy is bilingual and chosen from the stored language, because a Persian reader who gets an
 * English reminder has been reminded by a stranger.
 */
object ReminderNotifications {

    const val CHANNEL_ID: String = "hadaf_local_reminder"
    const val NOTIFICATION_ID: Int = 4_602

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            BilingualText("یادآور تمرین", "Practice reminder").en,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = BilingualText(
                "یادآور محلی در پنجره‌ای که خودت انتخاب کرده‌ای. بدون اینترنت، بدون حساب.",
                "A local reminder inside the window you chose. No internet, no account."
            ).en
            setShowBadge(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Post the reminder. Returns false when it could not be posted (permission refused, channel
     * disabled), so the caller does not record a delivery that never happened.
     */
    fun post(context: Context, language: AppLanguage): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return false
        val contentIntent = PendingIntent.getActivity(
            context,
            ReminderReceiver.REQUEST_ID_LAUNCH,
            launch.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = BilingualText("یک جلسهٔ کوتاه، الان جا می‌شود", "A short session fits right now").resolve(language)
        val body = BilingualText(
            "کارت امروز یک پروتکل و دلیلش را آماده دارد. اگر الان وقت نداری، پنجره را در تنظیمات عوض کن.",
            "Today's card has one protocol and its reason ready. Not the moment? Change the window in settings."
        ).resolve(language)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }
}
