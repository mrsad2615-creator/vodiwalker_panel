package com.sukoon.dhikr.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sukoon.dhikr.backup.BackupManager
import com.sukoon.dhikr.core.BeadStyle
import com.sukoon.dhikr.core.HapticLevel
import com.sukoon.dhikr.core.MotionLevel
import com.sukoon.dhikr.core.SoundStyle
import com.sukoon.dhikr.data.AppContainer
import com.sukoon.dhikr.data.UiSettings
import com.sukoon.dhikr.domain.logic.BackupCodec
import com.sukoon.dhikr.domain.logic.GoalsEngine
import com.sukoon.dhikr.domain.logic.StatsAggregator
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.Goal
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.domain.model.SessionRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/** Everything the non-tasbih screens need, orchestrated over the data layer. */
class AppViewModel(private val container: AppContainer) : ViewModel() {

    // ————— settings —————
    val settings: StateFlow<UiSettings> = container.settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiSettings())

    fun setLanguage(v: String) = viewModelScope.launch { container.settingsStore.setLanguage(v) }
    fun setBeadStyle(v: BeadStyle) = viewModelScope.launch { container.settingsStore.setBeadStyle(v) }
    fun setMotionLevel(v: MotionLevel) = viewModelScope.launch { container.settingsStore.setMotionLevel(v) }
    fun setHapticLevel(v: HapticLevel) = viewModelScope.launch { container.settingsStore.setHapticLevel(v) }
    fun setSoundStyle(v: SoundStyle) = viewModelScope.launch { container.settingsStore.setSoundStyle(v) }
    fun setCountWithVolume(v: Boolean) = viewModelScope.launch { container.settingsStore.setCountWithVolume(v) }
    fun setShowTransliteration(v: Boolean) = viewModelScope.launch { container.settingsStore.setShowTransliteration(v) }
    fun setQuietHours(fromMinutes: Int, toMinutes: Int) =
        viewModelScope.launch { container.settingsStore.setQuietHours(fromMinutes, toMinutes) }

    // ————— dhikr library —————
    val dhikrs: StateFlow<List<Dhikr>> = container.dhikrRepository.all
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val searchQuery = MutableStateFlow("")
    val query: StateFlow<String> = searchQuery

    fun setQuery(q: String) {
        searchQuery.value = q
    }

    fun toggleFavorite(dhikr: Dhikr) = viewModelScope.launch {
        container.dhikrRepository.setFavorite(dhikr.id, !dhikr.isFavorite, System.currentTimeMillis())
    }

    fun deleteCustom(id: String) = viewModelScope.launch { container.dhikrRepository.deleteCustom(id) }

    fun saveCustom(
        id: String?,
        title: String,
        arabic: String,
        transliteration: String,
        translationFa: String,
        meaningEn: String,
        categoryId: String,
        recommendedCount: Int?,
    ) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val existing = id?.let { container.dhikrRepository.byId(it) }
        container.dhikrRepository.upsert(
            Dhikr(
                id = existing?.id ?: "custom.${UUID.randomUUID()}",
                arabic = arabic.trim(),
                transliteration = transliteration.trim(),
                translationFa = translationFa.trim(),
                meaningEn = meaningEn.trim(),
                categoryId = categoryId,
                recommendedCount = recommendedCount,
                sourceNoteFa = existing?.sourceNoteFa ?: "",
                sourceNoteEn = existing?.sourceNoteEn ?: "",
                isBuiltIn = false,
                isFavorite = existing?.isFavorite ?: false,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now,
            )
        )
    }

    // ————— sessions & stats —————
    val sessions: StateFlow<List<SessionRecord>> = container.sessionRepository.all
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun clearHistory() = viewModelScope.launch { container.sessionRepository.clearAll() }

    fun todayStats(): Triple<Int, Int, Int> {
        val now = System.currentTimeMillis()
        val offset = java.util.TimeZone.getDefault().getOffset(now) / 60_000
        val list = sessions.value
        val today = com.sukoon.dhikr.domain.logic.DateMath.epochDay(now, offset)
        val todaySessions = list.filter { com.sukoon.dhikr.domain.logic.DateMath.epochDay(it.startedAtMs, offset) == today }
        val count = todaySessions.sumOf { it.count }
        val seconds = todaySessions.sumOf { ((it.endedAtMs - it.startedAtMs).coerceIn(0, 24 * 3600_000L)) / 1000 }.toInt()
        val streak = StatsAggregator.currentStreak(list, offset, now)
        return Triple(count, seconds, streak)
    }

    fun periodTotals(): Pair<Int, Int> {
        val now = System.currentTimeMillis()
        val offset = java.util.TimeZone.getDefault().getOffset(now) / 60_000
        val list = sessions.value
        return StatsAggregator.weekTotal(list, offset, now) to StatsAggregator.monthTotal(list, offset, now)
    }

    // ————— goals —————
    val goals: StateFlow<List<Goal>> = container.goalRepository.all
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun goalStates(todayEpochDay: Long): List<GoalsEngine.GoalState> =
        GoalsEngine.activeStates(goals.value, countEntries(), todayEpochDay)

    private fun countEntries(): List<com.sukoon.dhikr.domain.model.CountEntry> {
        val offset = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        return sessions.value.map {
            com.sukoon.dhikr.domain.model.CountEntry(
                it.dhikrId,
                com.sukoon.dhikr.domain.logic.DateMath.epochDay(it.startedAtMs, offset),
                it.count,
            )
        }
    }

    fun saveGoal(id: String?, title: String, targetCount: Int, periodDays: Int, dhikrId: String?) =
        viewModelScope.launch {
            val existing = id?.let { g -> goals.value.firstOrNull { it.id == g } }
            container.goalRepository.upsert(
                Goal(
                    id = existing?.id ?: "goal.${UUID.randomUUID()}",
                    title = title,
                    dhikrId = dhikrId,
                    targetCount = targetCount,
                    periodDays = periodDays,
                    isActive = true,
                    createdAtMs = existing?.createdAtMs ?: System.currentTimeMillis(),
                    reminderHour = existing?.reminderHour,
                    reminderMinute = existing?.reminderMinute,
                )
            )
        }

    fun deleteGoal(id: String) = viewModelScope.launch { container.goalRepository.delete(id) }

    // ————— reminders —————
    val reminders: StateFlow<List<Reminder>> = container.reminderRepository.all
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveReminder(id: String?, label: String, hour: Int, minute: Int, daysMask: Int) =
        viewModelScope.launch {
            val reminder = Reminder(
                id = id ?: "rem.${UUID.randomUUID()}",
                label = label,
                hour = hour,
                minute = minute,
                daysMask = daysMask,
                isEnabled = true,
            )
            container.reminderRepository.upsert(reminder)
            container.reminderScheduler.schedule(reminder)
        }

    fun toggleReminder(reminder: Reminder) = viewModelScope.launch {
        val updated = reminder.copy(isEnabled = !reminder.isEnabled)
        container.reminderRepository.upsert(updated)
        container.reminderScheduler.schedule(updated)
    }

    fun deleteReminder(id: String) = viewModelScope.launch {
        container.reminderRepository.delete(id)
        container.reminderScheduler.cancel(id)
    }

    fun rescheduleReminders() = container.reminderScheduler.rescheduleAll()

    // ————— backup —————
    private val _lastBackupResult = MutableStateFlow<String?>(null)
    val lastBackupResult: StateFlow<String?> = _lastBackupResult

    fun exportData(uri: Uri) = viewModelScope.launch {
        val ok = container.backupManager.exportTo(uri)
        _lastBackupResult.value = if (ok) "export_ok" else "export_fail"
    }

    fun importData(uri: Uri, mode: BackupCodec.ImportMode) = viewModelScope.launch {
        val ok = container.backupManager.importFrom(uri, mode)
        _lastBackupResult.value = if (ok) "import_ok" else "import_fail"
    }

    fun clearAllData(onDone: () -> Unit) = viewModelScope.launch {
        container.backupManager.clearAllData()
        _lastBackupResult.value = "clear_ok"
        onDone()
    }

    fun consumeBackupResult() {
        _lastBackupResult.value = null
    }

    // ————— diagnostics —————
    suspend fun diagnostics(): Map<String, String> {
        val s = container.sessionRepository
        return mapOf(
            "sessions" to s.count().toString(),
            "totalDhikr" to s.totalCount().toString(),
            "dhikrs" to container.dhikrRepository.allNow().size.toString(),
            "goals" to container.goalRepository.allNow().size.toString(),
            "reminders" to container.reminderRepository.allNow().size.toString(),
        )
    }

    companion object {
        fun factory(container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppViewModel(container) as T
        }
    }
}
