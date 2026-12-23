package com.sukoon.dhikr.data

import android.content.Context
import com.sukoon.dhikr.backup.BackupManager
import com.sukoon.dhikr.data.db.SukoonDatabase
import com.sukoon.dhikr.notifications.ReminderScheduler

/**
 * Minimal manual dependency container — one place that wires the data layer.
 * No DI framework: fewer moving parts, fully offline, trivially inspectable.
 */
class AppContainer(private val context: Context) {
    val database: SukoonDatabase by lazy { SukoonDatabase.get(context) }
    val settingsStore: SettingsStore by lazy { SettingsStore(context) }

    val dhikrRepository: DhikrRepository by lazy { DhikrRepository(database.dhikrDao()) }
    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao()) }
    val goalRepository: GoalRepository by lazy { GoalRepository(database.goalDao()) }
    val reminderRepository: ReminderRepository by lazy { ReminderRepository(database.reminderDao()) }

    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(context, reminderRepository, settingsStore) }
    val backupManager: BackupManager by lazy {
        BackupManager(context, dhikrRepository, sessionRepository, goalRepository, reminderRepository, settingsStore)
    }
}
