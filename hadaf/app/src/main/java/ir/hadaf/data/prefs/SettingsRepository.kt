package ir.hadaf.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.hadaf.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The graphics quality modes from the design system. */
enum class GraphicsQuality(val id: String) {
    HIGH("high"),
    BALANCED("balanced"),
    PERFORMANCE("performance"),
    ;

    companion object {
        fun fromId(id: String): GraphicsQuality = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/** The complete user-visible settings, as one immutable snapshot. */
data class SettingsSnapshot(
    val languageTag: String = "fa",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val reduceMotion: Boolean = false,
    val followSystemMotion: Boolean = true,
    val quality: GraphicsQuality = GraphicsQuality.BALANCED,
    val musicVolume: Int = 30,
    val effectsVolume: Int = 60,
    val onboarded: Boolean = false,
    val baselineSkipped: Boolean = false,
    val weeklyGoal: Int = 4,
)

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "hadaf_settings")

/**
 * Settings storage.
 *
 * DataStore is used instead of SharedPreferences because it is transactional and exposes a Flow, so
 * the theme changes everywhere at once when the user picks a different mode.
 *
 * Values that affect measurement — the graphics quality and the reduced-motion flag — are read
 * before a session starts and never during it. A quality change in the middle of a trial would
 * change the frame rate and therefore the measured response time.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val language = stringPreferencesKey("language")
        val theme = stringPreferencesKey("theme")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val followSystemMotion = booleanPreferencesKey("follow_system_motion")
        val quality = stringPreferencesKey("quality")
        val music = intPreferencesKey("music_volume")
        val effects = intPreferencesKey("effects_volume")
        val onboarded = booleanPreferencesKey("onboarded")
        val baselineSkipped = booleanPreferencesKey("baseline_skipped")
        val weeklyGoal = intPreferencesKey("weekly_goal")
    }

    val settings: Flow<SettingsSnapshot> = context.settingsStore.data.map { preferences ->
        SettingsSnapshot(
            languageTag = preferences[Keys.language] ?: "fa",
            themeMode = ThemeMode.fromId(preferences[Keys.theme] ?: ThemeMode.DARK.id),
            reduceMotion = preferences[Keys.reduceMotion] ?: false,
            followSystemMotion = preferences[Keys.followSystemMotion] ?: true,
            quality = GraphicsQuality.fromId(preferences[Keys.quality] ?: GraphicsQuality.BALANCED.id),
            musicVolume = preferences[Keys.music] ?: 30,
            effectsVolume = preferences[Keys.effects] ?: 60,
            onboarded = preferences[Keys.onboarded] ?: false,
            baselineSkipped = preferences[Keys.baselineSkipped] ?: false,
            weeklyGoal = preferences[Keys.weeklyGoal] ?: 4,
        )
    }

    suspend fun setLanguage(tag: String) = context.settingsStore.edit { it[Keys.language] = tag }

    suspend fun setTheme(mode: ThemeMode) = context.settingsStore.edit { it[Keys.theme] = mode.id }

    suspend fun setReduceMotion(reduce: Boolean) = context.settingsStore.edit { it[Keys.reduceMotion] = reduce }

    suspend fun setFollowSystemMotion(follow: Boolean) =
        context.settingsStore.edit { it[Keys.followSystemMotion] = follow }

    suspend fun setQuality(quality: GraphicsQuality) =
        context.settingsStore.edit { it[Keys.quality] = quality.id }

    suspend fun setMusicVolume(volume: Int) =
        context.settingsStore.edit { it[Keys.music] = volume.coerceIn(0, 100) }

    suspend fun setEffectsVolume(volume: Int) =
        context.settingsStore.edit { it[Keys.effects] = volume.coerceIn(0, 100) }

    suspend fun setOnboarded(done: Boolean) = context.settingsStore.edit { it[Keys.onboarded] = done }

    suspend fun setBaselineSkipped(skipped: Boolean) =
        context.settingsStore.edit { it[Keys.baselineSkipped] = skipped }

    suspend fun setWeeklyGoal(goal: Int) =
        context.settingsStore.edit { it[Keys.weeklyGoal] = goal.coerceIn(1, 21) }
}
