package com.hadaf.core.database.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * A reboot deletes every armed alarm, so the chain is rebuilt here rather than trusted to survive.
 *
 * Android is explicit about this: `AlarmManager` alarms do not persist across a restart, and a
 * reminder that silently stops working after the first reboot is the worst kind of bug — the person
 * concludes the feature is unreliable rather than that it needs re-arming.
 *
 * Nothing here is scheduling anything new: `ReminderScheduler.reschedule()` re-asks the same policy,
 * so a rest day or a completed week still arms nothing.
 */
class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val relevant = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!relevant) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entry = EntryPointAccessors.fromApplication(
                    appContext,
                    ReminderEntryPoint::class.java
                )
                entry.scheduler().reschedule()
            } catch (t: Throwable) {
                // A boot receiver that crashes is worse than one that does nothing: swallow, and let
                // the next app launch re-arm the chain.
            } finally {
                pending.finish()
            }
        }
    }
}
