package com.sukoon.dhikr.backup

import android.content.Context
import android.net.Uri
import com.sukoon.dhikr.data.DhikrRepository
import com.sukoon.dhikr.data.GoalRepository
import com.sukoon.dhikr.data.ReminderRepository
import com.sukoon.dhikr.data.SessionRepository
import com.sukoon.dhikr.data.SettingsStore
import com.sukoon.dhikr.domain.logic.BackupCodec
import com.sukoon.dhikr.domain.logic.SeedContent
import kotlinx.coroutines.flow.first

/**
 * Local backup/restore through the Storage Access Framework. The file is
 * written to a user-chosen location — the app itself never transmits anything.
 */
class BackupManager(
    private val context: Context,
    private val dhikrs: DhikrRepository,
    private val sessions: SessionRepository,
    private val goals: GoalRepository,
    private val reminders: ReminderRepository,
    private val settings: SettingsStore,
) {

    suspend fun exportTo(uri: Uri): Boolean = runCatching {
        val allDhikrs = dhikrs.allNow()
        val payload = BackupCodec.BackupPayload(
            exportedAtMs = System.currentTimeMillis(),
            userDhikrs = allDhikrs.filter { !it.isBuiltIn },
            builtInFavorites = allDhikrs.filter { it.isBuiltIn && it.isFavorite }.map { it.id },
            sessions = sessions.allNow(),
            goals = goals.allNow(),
            goalProgress = goals.allProgressNow(),
            reminders = reminders.allNow(),
            settings = mapOf("language" to settings.settings.first().language),
        )
        val json = BackupCodec.encode(payload)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("cannot open output stream")
        true
    }.getOrDefault(false)

    suspend fun importFrom(uri: Uri, mode: BackupCodec.ImportMode): Boolean = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: error("cannot open input stream")
        val payload = BackupCodec.decode(text)

        if (mode == BackupCodec.ImportMode.REPLACE) {
            sessions.clearAll()
            goals.clearAll()
            reminders.clearAll()
            dhikrs.allNow().filter { !it.isBuiltIn }.forEach { dhikrs.deleteCustom(it.id) }
        }

        // Custom dhikrs (upsert by id).
        payload.userDhikrs.forEach { dhikrs.upsert(it) }

        // Built-in favorites.
        val now = System.currentTimeMillis()
        payload.builtInFavorites.forEach { id -> dhikrs.setFavorite(id, true, now) }

        // Sessions.
        payload.sessions.forEach { sessions.save(it) }

        // Goals + progress.
        goals.importAll(payload.goals, payload.goalProgress)

        // Reminders.
        payload.reminders.forEach { reminders.upsert(it) }

        // Settings (language only — visual prefs stay device-local).
        payload.settings["language"]?.let { settings.setLanguage(it) }
        true
    }.getOrDefault(false)

    suspend fun clearAllData() {
        sessions.clearAll()
        goals.clearAll()
        reminders.clearAll()
        dhikrs.allNow().filter { !it.isBuiltIn }.forEach { dhikrs.deleteCustom(it.id) }
        dhikrs.allNow().filter { it.isBuiltIn && it.isFavorite }.forEach {
            dhikrs.setFavorite(it.id, false, System.currentTimeMillis())
        }
        settings.clearAll()
    }
}
