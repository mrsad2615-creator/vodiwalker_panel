package com.sukoon.dhikr.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sukoon.dhikr.core.BeadStyle
import com.sukoon.dhikr.core.HapticLevel
import com.sukoon.dhikr.core.MotionLevel
import com.sukoon.dhikr.core.SoundStyle
import com.sukoon.dhikr.domain.logic.CounterState
import com.sukoon.dhikr.domain.model.CounterConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sukoon_settings")

/** All user-tunable behavior, persisted through DataStore. */
data class UiSettings(
    val language: String = "fa",
    val beadStyle: BeadStyle = BeadStyle.PEARL,
    val motionLevel: MotionLevel = MotionLevel.FULL,
    val hapticLevel: HapticLevel = HapticLevel.LIGHT,
    val soundStyle: SoundStyle = SoundStyle.SOFT,
    val countWithVolume: Boolean = true,
    val quietFromMinutes: Int = 22 * 60,
    val quietToMinutes: Int = 6 * 60,
    val showTransliteration: Boolean = true,
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val language = stringPreferencesKey("language")
        val beadStyle = stringPreferencesKey("bead_style")
        val motionLevel = stringPreferencesKey("motion_level")
        val hapticLevel = stringPreferencesKey("haptic_level")
        val soundStyle = stringPreferencesKey("sound_style")
        val countWithVolume = booleanPreferencesKey("count_with_volume")
        val quietFrom = intPreferencesKey("quiet_from")
        val quietTo = intPreferencesKey("quiet_to")
        val showTransliteration = booleanPreferencesKey("show_translit")

        // Active counter recovery
        val counterCount = intPreferencesKey("counter_count")
        val counterTarget = intPreferencesKey("counter_target")
        val counterRoundsPlanned = intPreferencesKey("counter_rounds_planned")
        val counterRoundsDone = intPreferencesKey("counter_rounds_done")
        val counterDhikrId = stringPreferencesKey("counter_dhikr_id")
        val counterStartedAt = intPreferencesKey("counter_started_at")
        val pendingCount = intPreferencesKey("counter_pending_count")
    }

    val settings: Flow<UiSettings> = context.dataStore.data.map { p ->
        UiSettings(
            language = p[Keys.language] ?: "fa",
            beadStyle = p[Keys.beadStyle]?.let { v -> BeadStyle.entries.firstOrNull { it.id == v } } ?: BeadStyle.PEARL,
            motionLevel = p[Keys.motionLevel]?.let { v -> runCatching { MotionLevel.valueOf(v) }.getOrNull() } ?: MotionLevel.FULL,
            hapticLevel = p[Keys.hapticLevel]?.let { v -> runCatching { HapticLevel.valueOf(v) }.getOrNull() } ?: HapticLevel.LIGHT,
            soundStyle = p[Keys.soundStyle]?.let { v -> runCatching { SoundStyle.valueOf(v) }.getOrNull() } ?: SoundStyle.SOFT,
            countWithVolume = p[Keys.countWithVolume] ?: true,
            quietFromMinutes = p[Keys.quietFrom] ?: 22 * 60,
            quietToMinutes = p[Keys.quietTo] ?: 6 * 60,
            showTransliteration = p[Keys.showTransliteration] ?: true,
        )
    }

    suspend fun setLanguage(v: String) = edit { it[Keys.language] = v }
    suspend fun setBeadStyle(v: BeadStyle) = edit { it[Keys.beadStyle] = v.id }
    suspend fun setMotionLevel(v: MotionLevel) = edit { it[Keys.motionLevel] = v.name }
    suspend fun setHapticLevel(v: HapticLevel) = edit { it[Keys.hapticLevel] = v.name }
    suspend fun setSoundStyle(v: SoundStyle) = edit { it[Keys.soundStyle] = v.name }
    suspend fun setCountWithVolume(v: Boolean) = edit { it[Keys.countWithVolume] = v }
    suspend fun setQuietHours(fromMinutes: Int, toMinutes: Int) = edit {
        it[Keys.quietFrom] = fromMinutes
        it[Keys.quietTo] = toMinutes
    }
    suspend fun setShowTransliteration(v: Boolean) = edit { it[Keys.showTransliteration] = v }

    // ————————————————— active counter recovery —————————————————

    data class ActiveCounter(
        val dhikrId: String?,
        val state: CounterState,
        val startedAtMs: Long,
        val pendingCount: Int,
    )

    val activeCounter: Flow<ActiveCounter> = context.dataStore.data.map { p ->
        ActiveCounter(
            dhikrId = p[Keys.counterDhikrId],
            state = CounterState(
                count = p[Keys.counterCount] ?: 0,
                target = p[Keys.counterTarget]?.takeIf { it > 0 },
                roundsPlanned = (p[Keys.counterRoundsPlanned] ?: 1).coerceAtLeast(1),
                roundsCompleted = (p[Keys.counterRoundsDone] ?: 0).coerceAtLeast(0),
            ),
            startedAtMs = (p[Keys.counterStartedAt]?.toLong() ?: 0L) * 1000L,
            pendingCount = p[Keys.pendingCount] ?: 0,
        )
    }

    suspend fun saveActiveCounter(dhikrId: String?, state: CounterState, startedAtMs: Long, pendingCount: Int) = edit {
        it[Keys.counterCount] = state.count
        it[Keys.counterTarget] = state.target ?: 0
        it[Keys.counterRoundsPlanned] = state.roundsPlanned
        it[Keys.counterRoundsDone] = state.roundsCompleted
        it[Keys.counterDhikrId] = dhikrId ?: ""
        it[Keys.counterStartedAt] = (startedAtMs / 1000L).toInt()
        it[Keys.pendingCount] = pendingCount
    }

    suspend fun clearActiveCounter() = edit {
        it[Keys.counterCount] = 0
        it[Keys.counterTarget] = 0
        it[Keys.counterRoundsPlanned] = 1
        it[Keys.counterRoundsDone] = 0
        it[Keys.counterDhikrId] = ""
        it[Keys.counterStartedAt] = 0
        it[Keys.pendingCount] = 0
    }

    suspend fun clearAll() = edit { it.clear() }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
