package com.dynova.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dynova.domain.engine.MusicEqualizer
import com.dynova.domain.engine.MusicLoudness
import com.dynova.domain.model.AnimationSpeedPreset
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.ActivityVisualProfile
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.IslandMotionStyle
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DailyStats
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.TitaniumIslandSettings
import com.dynova.domain.model.LegacyIslandAdditions
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.GestureSensitivity
import com.dynova.domain.model.MultiIslandStyle
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.NotificationFilterMode
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.PerAppBehavior
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PriorityCategory
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.SettingsRepository
import com.dynova.domain.repository.SavedIslandProfile
import com.dynova.domain.repository.ProfileStorageStatus
import com.dynova.domain.repository.SettingsStorageStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

private val Context.dynovaPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "dynova_settings_v2"
)

/**
 * Settings repository using serialized atomic DataStore edits. Changes are published
 * after the corresponding transaction is persisted; read/write failures surface in status.
 */
class DynovaSettingsDataStore(
    context: Context,
    private val scope: CoroutineScope,
    private val clock: ClockProvider,
    dataStoreOverride: DataStore<Preferences>? = null
) : SettingsRepository {

    private val dataStore = dataStoreOverride ?: context.applicationContext.dynovaPreferencesDataStore

    private object Keys {
        val LUNA_VISIBLE = booleanPreferencesKey("luna_visible_v1")
        val LUNA_MOTION = booleanPreferencesKey("luna_motion_v1")
        val LUNA_SCENE = intPreferencesKey("luna_scene_v1")
        val SCHEDULED_FOCUS = booleanPreferencesKey("scheduled_focus_enabled_v1")
        val SCHEDULED_FOCUS_START = intPreferencesKey("scheduled_focus_start_hour_v1")
        val SCHEDULED_FOCUS_START_MINUTE = intPreferencesKey("scheduled_focus_start_minute_v1")
        val SCHEDULED_FOCUS_END_MINUTE = intPreferencesKey("scheduled_focus_end_minute_v1")
        val SCHEDULED_FOCUS_DAYS = intPreferencesKey("scheduled_focus_days_v1")
        val SCHEDULED_FOCUS_END = intPreferencesKey("scheduled_focus_end_hour_v1")
        val SAVED_ISLAND_PROFILES = stringPreferencesKey("saved_island_profiles_v1")
        val TITANIUM = stringPreferencesKey("titanium_island_v1")
        val LEGACY_ADDITIONS = stringPreferencesKey("legacy_additions_v1")
        val ISLAND_ENABLED = booleanPreferencesKey("island_enabled")
        val TEMPORARILY_HIDDEN = booleanPreferencesKey("temporarily_hidden")
        val OVERLAY_ENGINE_MODE = stringPreferencesKey("overlay_engine_mode_v3")
        val STATUS_BAR_PLACEMENT = stringPreferencesKey("status_bar_placement_v3")
        val AUTO_HIDE_IDLE = booleanPreferencesKey("auto_hide_idle_v6")
        val SHOW_CLOCK_IDLE = booleanPreferencesKey("show_clock_idle_v3")
        val AUTO_COLLAPSE_EXP_SEC = intPreferencesKey("auto_collapse_exp_sec_v6")
        val PAUSED_MUSIC_TIMEOUT_SEC = intPreferencesKey("paused_music_timeout_sec_v6")
        val COMPANION_STAGE_FX = booleanPreferencesKey("companion_stage_fx_v1")
        val COMPANION_INTENSITY = floatPreferencesKey("companion_intensity_v1")
        val COMPANION_ENABLED = booleanPreferencesKey("companion_enabled_v1")
        val COMPANION_HEADSET = booleanPreferencesKey("companion_headset_v1")
        val COMPANION_BEAT_GLOW = booleanPreferencesKey("companion_beat_glow_v1")
        val MUSIC_WING_MODE = intPreferencesKey("music_wing_mode_v1")
        val CAPSULE_WING_MODE = intPreferencesKey("capsule_wing_mode_v1")
        val SHIGURE_DUET = booleanPreferencesKey("shigure_duet_v1")
        val TRACK_SCORE_ENABLED = booleanPreferencesKey("track_score_enabled_v1")
        val TRACK_SCORE_AUTO_CUE = booleanPreferencesKey("track_score_auto_cue_v1")
        val TRACK_SCORE_AUTO_ANALYZE = booleanPreferencesKey("track_score_auto_analyze_v1")
        val TRACK_SCORE_AUTO_BEAT = booleanPreferencesKey("track_score_auto_beat_v1")
        val TRACK_SCORE_QUANTIZE = intPreferencesKey("track_score_quantize_v1")
        val TRACK_SCORE_LATENCY = intPreferencesKey("track_score_latency_v1")
        val MUSIC_EQ_ENABLED = booleanPreferencesKey("music_eq_enabled_v1")
        val MUSIC_EQ_GAINS = stringPreferencesKey("music_eq_gains_v1")
        val MUSIC_SPATIAL_ENABLED = booleanPreferencesKey("music_spatial_enabled_v1")
        val MUSIC_SPATIAL_DISTANCE = floatPreferencesKey("music_spatial_distance_v1")
        val MUSIC_SPATIAL_PAN = floatPreferencesKey("music_spatial_pan_v1")
        val MUSIC_LOUDNESS_NORMALIZE = booleanPreferencesKey("music_loudness_normalize_v1")
        val MUSIC_LOUDNESS_TARGET = stringPreferencesKey("music_loudness_target_v1")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")

        val PURE_OLED_BLACK = booleanPreferencesKey("pure_oled_black_v4")
        val AGSL_LIQUID_SHADER = booleanPreferencesKey("agsl_liquid_shader_v4")
        val GLASS_OPACITY = floatPreferencesKey("glass_opacity_v21")
        val GLASS_BLUR_RADIUS = floatPreferencesKey("glass_blur_radius")
        val SPECULAR_INTENSITY = floatPreferencesKey("specular_intensity_v4")
        val GRAIN_INTENSITY = floatPreferencesKey("grain_intensity_v4")
        val REFRACTION_INTENSITY = floatPreferencesKey("refraction_intensity_v4")
        val ADAPTIVE_GLASS_AUTO = booleanPreferencesKey("adaptive_glass_auto")

        val COMPACT_HEIGHT_DP = intPreferencesKey("compact_height_dp_v4")
        val COMPACT_WIDTH_DP = intPreferencesKey("compact_width_dp_v4")
        val IDLE_WIDTH_DP = intPreferencesKey("idle_width_dp_v4")
        val CUTOUT_SAFE_GAP_DP = intPreferencesKey("cutout_safe_gap_dp_v4")
        val COMPACT_WIDTH_SCALE = floatPreferencesKey("compact_width_scale_v4")
        val EXPANDED_WIDTH_FRACTION = floatPreferencesKey("expanded_width_fraction_v3")
        val EXPANDED_MIN_HEIGHT_DP = intPreferencesKey("expanded_min_height_dp_v4")
        val OFFSET_X_DP = intPreferencesKey("offset_x_dp_v3")
        val OFFSET_Y_DP = intPreferencesKey("offset_y_dp_v3")
        val AUTO_DETECT_CUTOUT = booleanPreferencesKey("auto_detect_cutout")
        val ALLOW_DRAG = booleanPreferencesKey("allow_drag")
        val ALWAYS_COMPACT = booleanPreferencesKey("always_compact")
        val SUPPORT_LANDSCAPE = booleanPreferencesKey("support_landscape")

        val ANIMATION_SPEED = stringPreferencesKey("animation_speed")
        val AMBIENT_LIGHT_SWEEP = booleanPreferencesKey("ambient_light_sweep_v6")
        val EDGE_GLOW_ENABLED = booleanPreferencesKey("edge_glow_enabled")
        val ACTIVITY_COLORS_ENABLED = booleanPreferencesKey("activity_colors_enabled_v645")
        val ACTIVITY_STYLES = stringPreferencesKey("activity_styles_v608")
        val SIZED_ACTIVITY_STYLES = stringPreferencesKey("activity_size_styles_v609")
        val UNIFIED_ACTIVITY_STYLES = stringPreferencesKey("activity_unified_styles_v641")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val HAPTIC_MUSIC_ENABLED = booleanPreferencesKey("haptic_music_enabled")
        val HAPTIC_INTENSITY = floatPreferencesKey("haptic_intensity")
        val BATTERY_SAVER_MODE = booleanPreferencesKey("battery_saver_mode")
        val AUTO_SYSTEM_BATTERY_SAVER = booleanPreferencesKey("auto_system_battery_saver")

        val GESTURE_SENSITIVITY = stringPreferencesKey("gesture_sensitivity")
        val SHORT_TAP_ACTION = stringPreferencesKey("short_tap_action")
        val LONG_PRESS_ACTION = stringPreferencesKey("long_press_action")
        val SWIPE_LEFT_ACTION = stringPreferencesKey("swipe_left_action")
        val SWIPE_RIGHT_ACTION = stringPreferencesKey("swipe_right_action")
        val SWIPE_UP_ACTION = stringPreferencesKey("swipe_up_action")

        val MUSIC_ENABLED = booleanPreferencesKey("music_enabled")
        val MUSIC_PRIORITY_BOOST = booleanPreferencesKey("music_priority_boost")
        val NOTIF_MEDIA_FALLBACK = booleanPreferencesKey("notif_media_fallback")
        val AUDIO_HW_GUARD = booleanPreferencesKey("audio_hw_guard")
        val ADAPTIVE_ALBUM_ACCENT = booleanPreferencesKey("adaptive_album_accent_v4")
        val MUSIC_VISUALIZER_STYLE = stringPreferencesKey("music_visualizer_style_v5")
        val EDGE_LIGHT_SHOW_MODE = stringPreferencesKey("edge_light_show_mode_v5")
        val LIGHT_SHOW_INTENSITY = floatPreferencesKey("light_show_intensity_v5")
        val MUSIC_AURORA_BACKDROP = booleanPreferencesKey("music_aurora_backdrop_v5")
        val PREFERRED_PLAYER_PKG = stringPreferencesKey("preferred_player_pkg")
        val SHOW_ALBUM_ARTWORK = booleanPreferencesKey("show_album_artwork")
        val SHOW_ALBUM_NAME = booleanPreferencesKey("show_album_name")
        val SHOW_PLAYER_BADGE = booleanPreferencesKey("show_player_badge")
        val ROTATE_ARTWORK = booleanPreferencesKey("rotate_artwork")
        val WAVEFORM_ENABLED = booleanPreferencesKey("waveform_enabled")
        val HEADPHONE_ANIM_ENABLED = booleanPreferencesKey("headphone_anim_enabled")
        val HYSTERESIS_MS = longPreferencesKey("hysteresis_ms")

        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val INLINE_REPLY_ENABLED = booleanPreferencesKey("inline_reply_enabled_v4")
        val SMART_REPLY_CHIPS = booleanPreferencesKey("smart_reply_chips_v5")
        val OTP_QUICK_COPY_ENABLED = booleanPreferencesKey("otp_quick_copy_enabled_v4")
        val NOTIF_ENTRY_STYLE = stringPreferencesKey("notif_entry_style_v5")
        val NOTIF_LIGHT_SWEEP = booleanPreferencesKey("notif_light_sweep_v5")
        val NOTIF_COUNTDOWN_ARC = booleanPreferencesKey("notif_countdown_arc_v5")
        val NOTIF_DURATION_SEC = intPreferencesKey("notif_duration_sec_v5")
        val AUTO_EXPAND_CALL = booleanPreferencesKey("auto_expand_call_v4")
        val PRIVACY_MODE = stringPreferencesKey("privacy_mode")
        val FOCUS_MODE = booleanPreferencesKey("focus_mode")
        val NOTIF_HISTORY_ENABLED = booleanPreferencesKey("notif_history_enabled")
        val FILTER_MODE = stringPreferencesKey("filter_mode")
        val EXCLUDED_PACKAGES = stringSetPreferencesKey("excluded_packages")
        val ALLOWED_PACKAGES = stringSetPreferencesKey("allowed_packages")
        val PER_APP_RULES = stringSetPreferencesKey("per_app_rules")

        val CALLS_ENABLED = booleanPreferencesKey("calls_enabled")
        val BATTERY_ALERTS_ENABLED = booleanPreferencesKey("battery_alerts_enabled")
        val TIMER_ENABLED = booleanPreferencesKey("timer_enabled")
        val CONNECTIVITY_ALERTS_ENABLED = booleanPreferencesKey("connectivity_alerts_enabled")
        val RINGER_ALERTS_ENABLED = booleanPreferencesKey("ringer_alerts_enabled_v4")
        val VOLUME_HUD_ENABLED = booleanPreferencesKey("volume_hud_enabled_v6")
        val DND_ALERTS_ENABLED = booleanPreferencesKey("dnd_alerts_enabled_v5")
        val FLASHLIGHT_ACTIVITY_ENABLED = booleanPreferencesKey("flashlight_activity_enabled_v4")
        val MULTI_ISLAND_ENABLED = booleanPreferencesKey("multi_island_enabled")
        val MULTI_ISLAND_STYLE = stringPreferencesKey("multi_island_style")
        val PRIORITY_ORDER = stringPreferencesKey("priority_order")
        val QUICK_ACTIONS = stringPreferencesKey("quick_actions_v4")

        val STATS_EPOCH_DAY = longPreferencesKey("stats_epoch_day")
        val STATS_ACTIVITIES = intPreferencesKey("stats_activities")
        val STATS_NOTIFICATIONS = intPreferencesKey("stats_notifications")
        val STATS_TRACKS = intPreferencesKey("stats_tracks")
        val STATS_TIMERS = intPreferencesKey("stats_timers")
    }

    private val safePrefs = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    private val _settings = MutableStateFlow(DynovaSettings())
    override val settings: StateFlow<DynovaSettings> = _settings.asStateFlow()
    private val _storageStatus = MutableStateFlow(SettingsStorageStatus.LOADING)
    override val settingsStorageStatus: StateFlow<SettingsStorageStatus> = _storageStatus.asStateFlow()
    private val readFailed = AtomicBoolean(false)
    private val updateMutex = Mutex()

    private val _savedProfiles = MutableStateFlow<List<SavedIslandProfile>>(emptyList())
    override val savedProfiles: StateFlow<List<SavedIslandProfile>> = _savedProfiles.asStateFlow()

    private val _profileStatus = MutableStateFlow(ProfileStorageStatus.LOADING)
    override val profileStorageStatus: StateFlow<ProfileStorageStatus> = _profileStatus.asStateFlow()

    val initialLoadComplete = CompletableDeferred<DynovaSettings>()
    private val hasPendingLocalMutation = AtomicBoolean(false)

    init {
        scope.launch {
            dataStore.data.retryWhen { error, _ ->
                if (error !is IOException) throw error
                readFailed.set(true)
                _storageStatus.value = SettingsStorageStatus.ERROR
                _profileStatus.value = ProfileStorageStatus.ERROR
                // Allow the app to show a storage error; edits still go through DataStore and
                // cannot overwrite an unreadable file with defaults.
                if (!initialLoadComplete.isCompleted) initialLoadComplete.complete(_settings.value)
                delay(3_000L)
                true
            }.collect { prefs ->
                // Do not treat unreadable profile data as an empty list; mutations parse strictly
                // inside DataStore.edit and therefore will not overwrite the original value.
                runCatching { decodeSavedProfiles(prefs[Keys.SAVED_ISLAND_PROFILES]) }
                    .onSuccess { _savedProfiles.value = it; _profileStatus.value = ProfileStorageStatus.READY }
                    .onFailure { _profileStatus.value = ProfileStorageStatus.ERROR }
                if (_storageStatus.value == SettingsStorageStatus.LOADING || readFailed.getAndSet(false))
                    _storageStatus.value = SettingsStorageStatus.READY
                val diskSettings = prefs.toDomainSettings()
                if (!initialLoadComplete.isCompleted) {
                    if (!hasPendingLocalMutation.get()) {
                        _settings.value = diskSettings
                    }
                    initialLoadComplete.complete(_settings.value)
                } else if (!hasPendingLocalMutation.get()) {
                    _settings.value = diskSettings
                }
            }
        }
    }

    override val dailyStats: StateFlow<DailyStats> = safePrefs
        .map { prefs ->
            val today = clock.currentEpochDay()
            val storedDay = prefs[Keys.STATS_EPOCH_DAY] ?: today
            if (storedDay != today) {
                DailyStats(epochDay = today)
            } else {
                DailyStats(
                    epochDay = storedDay,
                    activitiesCount = prefs[Keys.STATS_ACTIVITIES] ?: 0,
                    notificationsReceived = prefs[Keys.STATS_NOTIFICATIONS] ?: 0,
                    tracksPlayed = prefs[Keys.STATS_TRACKS] ?: 0,
                    timersCompleted = prefs[Keys.STATS_TIMERS] ?: 0
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, DailyStats(epochDay = clock.currentEpochDay()))

    /** Serialize read/modify/write on DataStore. A completed edit is persisted atomically. */
    override suspend fun update(transform: (DynovaSettings) -> DynovaSettings) {
        initialLoadComplete.await()
        updateMutex.withLock {
            hasPendingLocalMutation.set(true)
            try {
                var committed: DynovaSettings? = null
                dataStore.edit { prefs ->
                    val next = transform(prefs.toDomainSettings()).sanitized()
                    prefs.writeDomainSettings(next)
                    committed = next
                }
                committed?.let { _settings.value = it }
                _storageStatus.value = SettingsStorageStatus.READY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                // Keep the previously committed state visible; caller may retry the change.
                _storageStatus.value = SettingsStorageStatus.ERROR
            } finally {
                hasPendingLocalMutation.set(false)
            }
        }
    }

    override suspend fun updatePerAppRule(rule: PerAppRule) {
        update { current ->
            val next = current.perAppRules.toMutableMap()
            if (rule.behavior == PerAppBehavior.STANDARD && !rule.hideContent) {
                next.remove(rule.packageName)
            } else {
                next[rule.packageName] = rule
            }
            current.copy(perAppRules = next)
        }
    }

    override suspend fun resetGeometry() {
        val defaults = DynovaSettings()
        update {
            it.copy(
                overlayEngineMode = defaults.overlayEngineMode,
                statusBarPlacement = defaults.statusBarPlacement,
                compactHeightDp = defaults.compactHeightDp,
                compactWidthDp = defaults.compactWidthDp,
                idleWidthDp = defaults.idleWidthDp,
                cutoutSafeGapDp = defaults.cutoutSafeGapDp,
                compactWidthScale = defaults.compactWidthScale,
                expandedWidthFraction = defaults.expandedWidthFraction,
                expandedMinHeightDp = defaults.expandedMinHeightDp,
                offsetXDp = defaults.offsetXDp,
                offsetYDp = defaults.offsetYDp,
                autoDetectCutout = defaults.autoDetectCutout
            )
        }
    }

    override suspend fun resetPriorityOrder() {
        update { it.copy(priorityOrder = DynovaSettings.defaultPriorityOrder()) }
    }

    override suspend fun incrementActivityCount() = bumpStat(Keys.STATS_ACTIVITIES)
    override suspend fun incrementNotificationCount() = bumpStat(Keys.STATS_NOTIFICATIONS)
    override suspend fun incrementTrackCount() = bumpStat(Keys.STATS_TRACKS)
    override suspend fun incrementTimerCompletedCount() = bumpStat(Keys.STATS_TIMERS)

    private suspend fun bumpStat(key: Preferences.Key<Int>) {
        val today = clock.currentEpochDay()
        runCatching {
            dataStore.edit { prefs ->
                val storedDay = prefs[Keys.STATS_EPOCH_DAY] ?: -1L
                if (storedDay != today) {
                    prefs[Keys.STATS_EPOCH_DAY] = today
                    prefs[Keys.STATS_ACTIVITIES] = 0
                    prefs[Keys.STATS_NOTIFICATIONS] = 0
                    prefs[Keys.STATS_TRACKS] = 0
                    prefs[Keys.STATS_TIMERS] = 0
                }
                prefs[key] = (prefs[key] ?: 0) + 1
            }
        }
    }

    private fun DynovaSettings.sanitized(): DynovaSettings = copy(
        lunaScene = lunaScene.coerceIn(0, 2),
        titanium = titanium.sanitized(), legacyAdditions = legacyAdditions.sanitized(),
        scheduledFocusStartHour = scheduledFocusStartHour.coerceIn(0, 23),
        scheduledFocusEndHour = scheduledFocusEndHour.coerceIn(0, 23),
        scheduledFocusStartMinute = scheduledFocusStartMinute.coerceIn(0, 59),
        scheduledFocusEndMinute = scheduledFocusEndMinute.coerceIn(0, 59),
        scheduledFocusDaysMask = scheduledFocusDaysMask and 0x7f,
        glassOpacity = (if (glassOpacity.isFinite()) glassOpacity else 0.94f).coerceIn(0.85f, 0.99f),
        glassBlurRadiusDp = (if (glassBlurRadiusDp.isFinite()) glassBlurRadiusDp else 32f).coerceIn(0f, 48f),
        specularIntensity = (if (specularIntensity.isFinite()) specularIntensity else 0.30f).coerceIn(0.12f, 0.46f),
        grainIntensity = (if (grainIntensity.isFinite()) grainIntensity else 0.018f).coerceIn(0f, 0.05f),
        refractionIntensity = (if (refractionIntensity.isFinite()) refractionIntensity else 0.72f).coerceIn(0f, 1f),
        compactHeightDp = compactHeightDp.coerceIn(28, 64),
        compactWidthDp = compactWidthDp.coerceIn(132, 360),
        idleWidthDp = idleWidthDp.coerceIn(72, 260),
        cutoutSafeGapDp = cutoutSafeGapDp.coerceIn(0, 72),
        compactWidthScale = (if (compactWidthScale.isFinite()) compactWidthScale else 1f).coerceIn(0.80f, 1.50f),
        expandedWidthFraction = (if (expandedWidthFraction.isFinite()) expandedWidthFraction else 0.94f).coerceIn(0.80f, 0.98f),
        expandedMinHeightDp = expandedMinHeightDp.coerceIn(148, 288),
        offsetXDp = offsetXDp.coerceIn(-140, 140),
        offsetYDp = offsetYDp.coerceIn(-32, 120),
        autoCollapseExpandedSeconds = if (autoCollapseExpandedSeconds <= 0) 0 else autoCollapseExpandedSeconds.coerceIn(4, 20),
        pausedMusicTimeoutSeconds = if (pausedMusicTimeoutSeconds <= 0) 0 else pausedMusicTimeoutSeconds.coerceIn(10, 600),
        companionIntensity = (if (companionIntensity.isFinite()) companionIntensity else 1f).coerceIn(.4f, 1.4f),
        musicWingMode = musicWingMode.coerceIn(0, 2),
        capsuleWingMode = capsuleWingMode.coerceIn(0, 2),
        trackScoreQuantizeMode = trackScoreQuantizeMode.coerceIn(0, 2),
        trackScoreLatencyTrimMs = trackScoreLatencyTrimMs.coerceIn(-120, 120),
        musicEqGains = MusicEqualizer.normalizeGains(musicEqGains),
        musicSpatialDistance = (if (musicSpatialDistance.isFinite()) musicSpatialDistance else 0f).coerceIn(0f, 1f),
        musicSpatialPan = (if (musicSpatialPan.isFinite()) musicSpatialPan else 0f).coerceIn(-1f, 1f),
        lightShowIntensity = (if (lightShowIntensity.isFinite()) lightShowIntensity else 0.72f).coerceIn(0.20f, 1.0f),
        notificationDurationSeconds = notificationDurationSeconds.coerceIn(3, 12),
        sessionSwitchHysteresisMs = sessionSwitchHysteresisMs.coerceIn(500L, 6000L)
    )

    private fun Preferences.toDomainSettings(): DynovaSettings {
        val defaults = DynovaSettings()
        return DynovaSettings(
            lunaVisible = this[Keys.LUNA_VISIBLE] ?: defaults.lunaVisible,
            lunaMotion = this[Keys.LUNA_MOTION] ?: defaults.lunaMotion,
            lunaScene = this[Keys.LUNA_SCENE] ?: defaults.lunaScene,
            islandEnabled = this[Keys.ISLAND_ENABLED] ?: defaults.islandEnabled,
            temporarilyHidden = this[Keys.TEMPORARILY_HIDDEN] ?: defaults.temporarilyHidden,
            overlayEngineMode = enumOrDefault(this[Keys.OVERLAY_ENGINE_MODE], defaults.overlayEngineMode),
            statusBarPlacement = enumOrDefault(this[Keys.STATUS_BAR_PLACEMENT], defaults.statusBarPlacement),
            autoHideWhenIdle = this[Keys.AUTO_HIDE_IDLE] ?: defaults.autoHideWhenIdle,
            showClockWhenIdle = this[Keys.SHOW_CLOCK_IDLE] ?: defaults.showClockWhenIdle,
            autoCollapseExpandedSeconds = this[Keys.AUTO_COLLAPSE_EXP_SEC] ?: defaults.autoCollapseExpandedSeconds,
            pausedMusicTimeoutSeconds = this[Keys.PAUSED_MUSIC_TIMEOUT_SEC] ?: defaults.pausedMusicTimeoutSeconds,
            companionStageFx = this[Keys.COMPANION_STAGE_FX] ?: defaults.companionStageFx,
            companionIntensity = (this[Keys.COMPANION_INTENSITY] ?: defaults.companionIntensity).let { if (it.isFinite()) it.coerceIn(.4f, 1.4f) else 1f },
            companionEnabled = this[Keys.COMPANION_ENABLED] ?: defaults.companionEnabled,
            companionHeadsetEnabled = this[Keys.COMPANION_HEADSET] ?: defaults.companionHeadsetEnabled,
            companionBeatGlowEnabled = this[Keys.COMPANION_BEAT_GLOW] ?: defaults.companionBeatGlowEnabled,
            musicWingMode = (this[Keys.MUSIC_WING_MODE] ?: defaults.musicWingMode).coerceIn(0, 2),
            capsuleWingMode = (this[Keys.CAPSULE_WING_MODE] ?: defaults.capsuleWingMode).coerceIn(0, 2),
            shigureDuetEnabled = this[Keys.SHIGURE_DUET] ?: defaults.shigureDuetEnabled,
            trackScoreEnabled = this[Keys.TRACK_SCORE_ENABLED] ?: defaults.trackScoreEnabled,
            trackScoreAutoCue = this[Keys.TRACK_SCORE_AUTO_CUE] ?: defaults.trackScoreAutoCue,
            trackScoreAutoAnalyze = this[Keys.TRACK_SCORE_AUTO_ANALYZE] ?: defaults.trackScoreAutoAnalyze,
            trackScoreAutoBeat = this[Keys.TRACK_SCORE_AUTO_BEAT] ?: defaults.trackScoreAutoBeat,
            trackScoreQuantizeMode = (this[Keys.TRACK_SCORE_QUANTIZE] ?: defaults.trackScoreQuantizeMode).coerceIn(0, 2),
            trackScoreLatencyTrimMs = (this[Keys.TRACK_SCORE_LATENCY] ?: defaults.trackScoreLatencyTrimMs).coerceIn(-120, 120),
            musicEqEnabled = this[Keys.MUSIC_EQ_ENABLED] ?: defaults.musicEqEnabled,
            musicSpatialEnabled = this[Keys.MUSIC_SPATIAL_ENABLED] ?: defaults.musicSpatialEnabled,
            musicSpatialDistance = this[Keys.MUSIC_SPATIAL_DISTANCE] ?: defaults.musicSpatialDistance,
            musicSpatialPan = this[Keys.MUSIC_SPATIAL_PAN] ?: defaults.musicSpatialPan,
            musicLoudnessNormalize = this[Keys.MUSIC_LOUDNESS_NORMALIZE] ?: defaults.musicLoudnessNormalize,
            musicLoudnessTarget = enumOrDefault(this[Keys.MUSIC_LOUDNESS_TARGET], defaults.musicLoudnessTarget),
            musicEqGains = MusicEqualizer.normalizeGains(this[Keys.MUSIC_EQ_GAINS]?.split(',')?.map { it.toDoubleOrNull() ?: 0.0 } ?: defaults.musicEqGains),
            titanium = decodeTitanium(this[Keys.TITANIUM]),
            legacyAdditions = decodeLegacyAdditions(this[Keys.LEGACY_ADDITIONS]),
            themeMode = enumOrDefault(this[Keys.THEME_MODE], defaults.themeMode),
            language = enumOrDefault(this[Keys.LANGUAGE], defaults.language),
            pureOledBlackCapsule = this[Keys.PURE_OLED_BLACK] ?: defaults.pureOledBlackCapsule,
            agslLiquidShaderEnabled = this[Keys.AGSL_LIQUID_SHADER] ?: defaults.agslLiquidShaderEnabled,
            glassOpacity = this[Keys.GLASS_OPACITY] ?: defaults.glassOpacity,
            glassBlurRadiusDp = this[Keys.GLASS_BLUR_RADIUS] ?: defaults.glassBlurRadiusDp,
            specularIntensity = this[Keys.SPECULAR_INTENSITY] ?: defaults.specularIntensity,
            grainIntensity = this[Keys.GRAIN_INTENSITY] ?: defaults.grainIntensity,
            refractionIntensity = this[Keys.REFRACTION_INTENSITY] ?: defaults.refractionIntensity,
            adaptiveGlassAutoScale = this[Keys.ADAPTIVE_GLASS_AUTO] ?: defaults.adaptiveGlassAutoScale,
            compactHeightDp = this[Keys.COMPACT_HEIGHT_DP] ?: defaults.compactHeightDp,
            compactWidthDp = this[Keys.COMPACT_WIDTH_DP] ?: defaults.compactWidthDp,
            idleWidthDp = this[Keys.IDLE_WIDTH_DP] ?: defaults.idleWidthDp,
            cutoutSafeGapDp = this[Keys.CUTOUT_SAFE_GAP_DP] ?: defaults.cutoutSafeGapDp,
            compactWidthScale = this[Keys.COMPACT_WIDTH_SCALE] ?: defaults.compactWidthScale,
            expandedWidthFraction = this[Keys.EXPANDED_WIDTH_FRACTION] ?: defaults.expandedWidthFraction,
            expandedMinHeightDp = this[Keys.EXPANDED_MIN_HEIGHT_DP] ?: defaults.expandedMinHeightDp,
            offsetXDp = this[Keys.OFFSET_X_DP] ?: defaults.offsetXDp,
            offsetYDp = this[Keys.OFFSET_Y_DP] ?: defaults.offsetYDp,
            autoDetectCutout = this[Keys.AUTO_DETECT_CUTOUT] ?: defaults.autoDetectCutout,
            allowDragToMove = this[Keys.ALLOW_DRAG] ?: defaults.allowDragToMove,
            alwaysCompact = this[Keys.ALWAYS_COMPACT] ?: defaults.alwaysCompact,
            supportLandscape = this[Keys.SUPPORT_LANDSCAPE] ?: defaults.supportLandscape,
            animationSpeed = enumOrDefault(this[Keys.ANIMATION_SPEED], defaults.animationSpeed),
            ambientLightSweep = this[Keys.AMBIENT_LIGHT_SWEEP] ?: defaults.ambientLightSweep,
            edgeGlowEnabled = this[Keys.EDGE_GLOW_ENABLED] ?: defaults.edgeGlowEnabled,
            activityColorsEnabled = this[Keys.ACTIVITY_COLORS_ENABLED] ?: defaults.activityColorsEnabled,
            activityVisualProfiles = decodeActivityProfiles(this[Keys.ACTIVITY_STYLES]),
            unifiedActivityVisualProfiles = decodeActivityProfiles(this[Keys.UNIFIED_ACTIVITY_STYLES]),
            sizedActivityVisualProfiles = decodeSizedProfiles(this[Keys.SIZED_ACTIVITY_STYLES]),
            hapticsEnabled = this[Keys.HAPTICS_ENABLED] ?: defaults.hapticsEnabled,
            hapticMusicEnabled = this[Keys.HAPTIC_MUSIC_ENABLED] ?: defaults.hapticMusicEnabled,
            hapticIntensity = (this[Keys.HAPTIC_INTENSITY] ?: defaults.hapticIntensity).coerceIn(0.2f, 2f),
            batterySaverMode = this[Keys.BATTERY_SAVER_MODE] ?: defaults.batterySaverMode,
            autoRespectSystemBatterySaver = this[Keys.AUTO_SYSTEM_BATTERY_SAVER] ?: defaults.autoRespectSystemBatterySaver,
            gestureSensitivity = enumOrDefault(this[Keys.GESTURE_SENSITIVITY], defaults.gestureSensitivity),
            shortTapAction = enumOrDefault(this[Keys.SHORT_TAP_ACTION], defaults.shortTapAction),
            longPressAction = enumOrDefault(this[Keys.LONG_PRESS_ACTION], defaults.longPressAction),
            swipeLeftAction = enumOrDefault(this[Keys.SWIPE_LEFT_ACTION], defaults.swipeLeftAction),
            swipeRightAction = enumOrDefault(this[Keys.SWIPE_RIGHT_ACTION], defaults.swipeRightAction),
            swipeUpAction = enumOrDefault(this[Keys.SWIPE_UP_ACTION], defaults.swipeUpAction),
            musicEnabled = this[Keys.MUSIC_ENABLED] ?: defaults.musicEnabled,
            musicPriorityBoost = this[Keys.MUSIC_PRIORITY_BOOST] ?: defaults.musicPriorityBoost,
            notificationMediaFallbackEnabled = this[Keys.NOTIF_MEDIA_FALLBACK] ?: defaults.notificationMediaFallbackEnabled,
            audioHardwareGuardEnabled = this[Keys.AUDIO_HW_GUARD] ?: defaults.audioHardwareGuardEnabled,
            adaptiveAlbumAccent = this[Keys.ADAPTIVE_ALBUM_ACCENT] ?: defaults.adaptiveAlbumAccent,
            musicVisualizerStyle = enumOrDefault(this[Keys.MUSIC_VISUALIZER_STYLE], defaults.musicVisualizerStyle),
            edgeLightShowMode = enumOrDefault(this[Keys.EDGE_LIGHT_SHOW_MODE], defaults.edgeLightShowMode),
            lightShowIntensity = this[Keys.LIGHT_SHOW_INTENSITY] ?: defaults.lightShowIntensity,
            musicAuroraBackdrop = this[Keys.MUSIC_AURORA_BACKDROP] ?: defaults.musicAuroraBackdrop,
            preferredPlayerPackage = this[Keys.PREFERRED_PLAYER_PKG] ?: defaults.preferredPlayerPackage,
            showAlbumArtwork = this[Keys.SHOW_ALBUM_ARTWORK] ?: defaults.showAlbumArtwork,
            showAlbumName = this[Keys.SHOW_ALBUM_NAME] ?: defaults.showAlbumName,
            showPlayerBadge = this[Keys.SHOW_PLAYER_BADGE] ?: defaults.showPlayerBadge,
            rotateArtworkSubtly = this[Keys.ROTATE_ARTWORK] ?: defaults.rotateArtworkSubtly,
            waveformEnabled = this[Keys.WAVEFORM_ENABLED] ?: defaults.waveformEnabled,
            headphoneAnimationEnabled = this[Keys.HEADPHONE_ANIM_ENABLED] ?: defaults.headphoneAnimationEnabled,
            sessionSwitchHysteresisMs = this[Keys.HYSTERESIS_MS] ?: defaults.sessionSwitchHysteresisMs,
            notificationsEnabled = this[Keys.NOTIFICATIONS_ENABLED] ?: defaults.notificationsEnabled,
            inlineReplyEnabled = this[Keys.INLINE_REPLY_ENABLED] ?: defaults.inlineReplyEnabled,
            smartReplyChipsEnabled = this[Keys.SMART_REPLY_CHIPS] ?: defaults.smartReplyChipsEnabled,
            otpQuickCopyEnabled = this[Keys.OTP_QUICK_COPY_ENABLED] ?: defaults.otpQuickCopyEnabled,
            notificationEntryStyle = enumOrDefault(this[Keys.NOTIF_ENTRY_STYLE], defaults.notificationEntryStyle),
            notificationLightSweepEnabled = this[Keys.NOTIF_LIGHT_SWEEP] ?: defaults.notificationLightSweepEnabled,
            notificationCountdownArc = this[Keys.NOTIF_COUNTDOWN_ARC] ?: defaults.notificationCountdownArc,
            notificationDurationSeconds = this[Keys.NOTIF_DURATION_SEC] ?: defaults.notificationDurationSeconds,
            autoExpandIncomingCall = this[Keys.AUTO_EXPAND_CALL] ?: defaults.autoExpandIncomingCall,
            privacyMode = enumOrDefault(this[Keys.PRIVACY_MODE], defaults.privacyMode),
            focusModeEnabled = this[Keys.FOCUS_MODE] ?: defaults.focusModeEnabled,
            scheduledFocusEnabled = this[Keys.SCHEDULED_FOCUS] ?: defaults.scheduledFocusEnabled,
            scheduledFocusStartHour = this[Keys.SCHEDULED_FOCUS_START] ?: defaults.scheduledFocusStartHour,
            scheduledFocusEndHour = this[Keys.SCHEDULED_FOCUS_END] ?: defaults.scheduledFocusEndHour,
            scheduledFocusStartMinute = this[Keys.SCHEDULED_FOCUS_START_MINUTE] ?: defaults.scheduledFocusStartMinute,
            scheduledFocusEndMinute = this[Keys.SCHEDULED_FOCUS_END_MINUTE] ?: defaults.scheduledFocusEndMinute,
            scheduledFocusDaysMask = this[Keys.SCHEDULED_FOCUS_DAYS] ?: defaults.scheduledFocusDaysMask,
            notificationHistoryEnabled = this[Keys.NOTIF_HISTORY_ENABLED] ?: defaults.notificationHistoryEnabled,
            filterMode = enumOrDefault(this[Keys.FILTER_MODE], defaults.filterMode),
            excludedPackages = this[Keys.EXCLUDED_PACKAGES] ?: defaults.excludedPackages,
            allowedPackages = this[Keys.ALLOWED_PACKAGES] ?: defaults.allowedPackages,
            perAppRules = decodePerAppRules(this[Keys.PER_APP_RULES]),
            callsEnabled = this[Keys.CALLS_ENABLED] ?: defaults.callsEnabled,
            batteryAlertsEnabled = this[Keys.BATTERY_ALERTS_ENABLED] ?: defaults.batteryAlertsEnabled,
            timerEnabled = this[Keys.TIMER_ENABLED] ?: defaults.timerEnabled,
            connectivityAlertsEnabled = this[Keys.CONNECTIVITY_ALERTS_ENABLED] ?: defaults.connectivityAlertsEnabled,
            ringerAlertsEnabled = this[Keys.RINGER_ALERTS_ENABLED] ?: defaults.ringerAlertsEnabled,
            volumeHudEnabled = this[Keys.VOLUME_HUD_ENABLED] ?: defaults.volumeHudEnabled,
            dndAlertsEnabled = this[Keys.DND_ALERTS_ENABLED] ?: defaults.dndAlertsEnabled,
            flashlightActivityEnabled = this[Keys.FLASHLIGHT_ACTIVITY_ENABLED] ?: defaults.flashlightActivityEnabled,
            multiIslandEnabled = this[Keys.MULTI_ISLAND_ENABLED] ?: defaults.multiIslandEnabled,
            multiIslandStyle = enumOrDefault(this[Keys.MULTI_ISLAND_STYLE], defaults.multiIslandStyle),
            priorityOrder = decodePriorityOrder(this[Keys.PRIORITY_ORDER]),
            quickActions = decodeQuickActions(this[Keys.QUICK_ACTIONS])
        ).sanitized()
    }

    private fun MutablePreferences.writeDomainSettings(s: DynovaSettings) {
        this[Keys.LUNA_VISIBLE] = s.lunaVisible
        this[Keys.LUNA_MOTION] = s.lunaMotion
        this[Keys.LUNA_SCENE] = s.lunaScene
        this[Keys.TITANIUM] = encodeTitanium(s.titanium)
        this[Keys.LEGACY_ADDITIONS] = encodeLegacyAdditions(s.legacyAdditions)
        this[Keys.ISLAND_ENABLED] = s.islandEnabled
        this[Keys.TEMPORARILY_HIDDEN] = s.temporarilyHidden
        this[Keys.OVERLAY_ENGINE_MODE] = s.overlayEngineMode.name
        this[Keys.STATUS_BAR_PLACEMENT] = s.statusBarPlacement.name
        this[Keys.AUTO_HIDE_IDLE] = s.autoHideWhenIdle
        this[Keys.SHOW_CLOCK_IDLE] = s.showClockWhenIdle
        this[Keys.AUTO_COLLAPSE_EXP_SEC] = s.autoCollapseExpandedSeconds
        this[Keys.PAUSED_MUSIC_TIMEOUT_SEC] = s.pausedMusicTimeoutSeconds
        this[Keys.COMPANION_STAGE_FX] = s.companionStageFx
        this[Keys.COMPANION_INTENSITY] = s.companionIntensity
        this[Keys.COMPANION_ENABLED] = s.companionEnabled
        this[Keys.COMPANION_HEADSET] = s.companionHeadsetEnabled
        this[Keys.COMPANION_BEAT_GLOW] = s.companionBeatGlowEnabled
        this[Keys.MUSIC_WING_MODE] = s.musicWingMode.coerceIn(0, 2)
        this[Keys.CAPSULE_WING_MODE] = s.capsuleWingMode.coerceIn(0, 2)
        this[Keys.SHIGURE_DUET] = s.shigureDuetEnabled
        this[Keys.TRACK_SCORE_ENABLED] = s.trackScoreEnabled
        this[Keys.TRACK_SCORE_AUTO_CUE] = s.trackScoreAutoCue
        this[Keys.TRACK_SCORE_AUTO_ANALYZE] = s.trackScoreAutoAnalyze
        this[Keys.TRACK_SCORE_AUTO_BEAT] = s.trackScoreAutoBeat
        this[Keys.TRACK_SCORE_QUANTIZE] = s.trackScoreQuantizeMode.coerceIn(0, 2)
        this[Keys.TRACK_SCORE_LATENCY] = s.trackScoreLatencyTrimMs.coerceIn(-120, 120)
        this[Keys.MUSIC_EQ_ENABLED] = s.musicEqEnabled
        this[Keys.MUSIC_SPATIAL_ENABLED] = s.musicSpatialEnabled
        this[Keys.MUSIC_SPATIAL_DISTANCE] = s.musicSpatialDistance
        this[Keys.MUSIC_SPATIAL_PAN] = s.musicSpatialPan
        this[Keys.MUSIC_LOUDNESS_NORMALIZE] = s.musicLoudnessNormalize
        this[Keys.MUSIC_LOUDNESS_TARGET] = s.musicLoudnessTarget.name
        this[Keys.MUSIC_EQ_GAINS] = MusicEqualizer.normalizeGains(s.musicEqGains).joinToString(",")
        this[Keys.THEME_MODE] = s.themeMode.name
        this[Keys.LANGUAGE] = s.language.name
        this[Keys.PURE_OLED_BLACK] = s.pureOledBlackCapsule
        this[Keys.AGSL_LIQUID_SHADER] = s.agslLiquidShaderEnabled
        this[Keys.GLASS_OPACITY] = s.glassOpacity
        this[Keys.GLASS_BLUR_RADIUS] = s.glassBlurRadiusDp
        this[Keys.SPECULAR_INTENSITY] = s.specularIntensity
        this[Keys.GRAIN_INTENSITY] = s.grainIntensity
        this[Keys.REFRACTION_INTENSITY] = s.refractionIntensity
        this[Keys.ADAPTIVE_GLASS_AUTO] = s.adaptiveGlassAutoScale
        this[Keys.COMPACT_HEIGHT_DP] = s.compactHeightDp
        this[Keys.COMPACT_WIDTH_DP] = s.compactWidthDp
        this[Keys.IDLE_WIDTH_DP] = s.idleWidthDp
        this[Keys.CUTOUT_SAFE_GAP_DP] = s.cutoutSafeGapDp
        this[Keys.COMPACT_WIDTH_SCALE] = s.compactWidthScale
        this[Keys.EXPANDED_WIDTH_FRACTION] = s.expandedWidthFraction
        this[Keys.EXPANDED_MIN_HEIGHT_DP] = s.expandedMinHeightDp
        this[Keys.OFFSET_X_DP] = s.offsetXDp
        this[Keys.OFFSET_Y_DP] = s.offsetYDp
        this[Keys.AUTO_DETECT_CUTOUT] = s.autoDetectCutout
        this[Keys.ALLOW_DRAG] = s.allowDragToMove
        this[Keys.ALWAYS_COMPACT] = s.alwaysCompact
        this[Keys.SUPPORT_LANDSCAPE] = s.supportLandscape
        this[Keys.ANIMATION_SPEED] = s.animationSpeed.name
        this[Keys.AMBIENT_LIGHT_SWEEP] = s.ambientLightSweep
        this[Keys.EDGE_GLOW_ENABLED] = s.edgeGlowEnabled
        this[Keys.ACTIVITY_COLORS_ENABLED] = s.activityColorsEnabled
        this[Keys.ACTIVITY_STYLES] = encodeActivityProfiles(s.activityVisualProfiles)
        this[Keys.UNIFIED_ACTIVITY_STYLES] = encodeActivityProfiles(s.unifiedActivityVisualProfiles)
        this[Keys.SIZED_ACTIVITY_STYLES] = encodeSizedProfiles(s.sizedActivityVisualProfiles)
        this[Keys.HAPTICS_ENABLED] = s.hapticsEnabled
        this[Keys.HAPTIC_MUSIC_ENABLED] = s.hapticMusicEnabled
        this[Keys.HAPTIC_INTENSITY] = s.hapticIntensity.coerceIn(0.2f, 2f)
        this[Keys.BATTERY_SAVER_MODE] = s.batterySaverMode
        this[Keys.AUTO_SYSTEM_BATTERY_SAVER] = s.autoRespectSystemBatterySaver
        this[Keys.GESTURE_SENSITIVITY] = s.gestureSensitivity.name
        this[Keys.SHORT_TAP_ACTION] = s.shortTapAction.name
        this[Keys.LONG_PRESS_ACTION] = s.longPressAction.name
        this[Keys.SWIPE_LEFT_ACTION] = s.swipeLeftAction.name
        this[Keys.SWIPE_RIGHT_ACTION] = s.swipeRightAction.name
        this[Keys.SWIPE_UP_ACTION] = s.swipeUpAction.name
        this[Keys.MUSIC_ENABLED] = s.musicEnabled
        this[Keys.MUSIC_PRIORITY_BOOST] = s.musicPriorityBoost
        this[Keys.NOTIF_MEDIA_FALLBACK] = s.notificationMediaFallbackEnabled
        this[Keys.AUDIO_HW_GUARD] = s.audioHardwareGuardEnabled
        this[Keys.ADAPTIVE_ALBUM_ACCENT] = s.adaptiveAlbumAccent
        this[Keys.MUSIC_VISUALIZER_STYLE] = s.musicVisualizerStyle.name
        this[Keys.EDGE_LIGHT_SHOW_MODE] = s.edgeLightShowMode.name
        this[Keys.LIGHT_SHOW_INTENSITY] = s.lightShowIntensity
        this[Keys.MUSIC_AURORA_BACKDROP] = s.musicAuroraBackdrop
        this[Keys.PREFERRED_PLAYER_PKG] = s.preferredPlayerPackage
        this[Keys.SHOW_ALBUM_ARTWORK] = s.showAlbumArtwork
        this[Keys.SHOW_ALBUM_NAME] = s.showAlbumName
        this[Keys.SHOW_PLAYER_BADGE] = s.showPlayerBadge
        this[Keys.ROTATE_ARTWORK] = s.rotateArtworkSubtly
        this[Keys.WAVEFORM_ENABLED] = s.waveformEnabled
        this[Keys.HEADPHONE_ANIM_ENABLED] = s.headphoneAnimationEnabled
        this[Keys.HYSTERESIS_MS] = s.sessionSwitchHysteresisMs
        this[Keys.NOTIFICATIONS_ENABLED] = s.notificationsEnabled
        this[Keys.INLINE_REPLY_ENABLED] = s.inlineReplyEnabled
        this[Keys.SMART_REPLY_CHIPS] = s.smartReplyChipsEnabled
        this[Keys.OTP_QUICK_COPY_ENABLED] = s.otpQuickCopyEnabled
        this[Keys.NOTIF_ENTRY_STYLE] = s.notificationEntryStyle.name
        this[Keys.NOTIF_LIGHT_SWEEP] = s.notificationLightSweepEnabled
        this[Keys.NOTIF_COUNTDOWN_ARC] = s.notificationCountdownArc
        this[Keys.NOTIF_DURATION_SEC] = s.notificationDurationSeconds
        this[Keys.AUTO_EXPAND_CALL] = s.autoExpandIncomingCall
        this[Keys.PRIVACY_MODE] = s.privacyMode.name
        this[Keys.FOCUS_MODE] = s.focusModeEnabled
        this[Keys.SCHEDULED_FOCUS] = s.scheduledFocusEnabled
        this[Keys.SCHEDULED_FOCUS_START] = s.scheduledFocusStartHour
        this[Keys.SCHEDULED_FOCUS_END] = s.scheduledFocusEndHour
        this[Keys.SCHEDULED_FOCUS_START_MINUTE] = s.scheduledFocusStartMinute
        this[Keys.SCHEDULED_FOCUS_END_MINUTE] = s.scheduledFocusEndMinute
        this[Keys.SCHEDULED_FOCUS_DAYS] = s.scheduledFocusDaysMask
        this[Keys.NOTIF_HISTORY_ENABLED] = s.notificationHistoryEnabled
        this[Keys.FILTER_MODE] = s.filterMode.name
        this[Keys.EXCLUDED_PACKAGES] = s.excludedPackages
        this[Keys.ALLOWED_PACKAGES] = s.allowedPackages
        this[Keys.PER_APP_RULES] = encodePerAppRules(s.perAppRules)
        this[Keys.CALLS_ENABLED] = s.callsEnabled
        this[Keys.BATTERY_ALERTS_ENABLED] = s.batteryAlertsEnabled
        this[Keys.TIMER_ENABLED] = s.timerEnabled
        this[Keys.CONNECTIVITY_ALERTS_ENABLED] = s.connectivityAlertsEnabled
        this[Keys.RINGER_ALERTS_ENABLED] = s.ringerAlertsEnabled
        this[Keys.VOLUME_HUD_ENABLED] = s.volumeHudEnabled
        this[Keys.DND_ALERTS_ENABLED] = s.dndAlertsEnabled
        this[Keys.FLASHLIGHT_ACTIVITY_ENABLED] = s.flashlightActivityEnabled
        this[Keys.MULTI_ISLAND_ENABLED] = s.multiIslandEnabled
        this[Keys.MULTI_ISLAND_STYLE] = s.multiIslandStyle.name
        this[Keys.PRIORITY_ORDER] = s.priorityOrder.joinToString(",") { it.name }
        this[Keys.QUICK_ACTIONS] = s.quickActions.joinToString(",") { it.name }
    }

    private fun encodeTitanium(t: TitaniumIslandSettings): String = org.json.JSONObject().apply {
        put("enabled", t.enabled); put("width", t.widthDp); put("height", t.heightDp)
        put("panel", t.panelWidthFraction.toDouble()); put("x", t.offsetXDp); put("y", t.offsetYDp)
        put("edge", t.edgeIntensity.toDouble()); put("themeMode", t.themeMode.name); put("glassOpacity", t.glassOpacity.toDouble()); put("visualizer", t.visualizerEnabled)
        put("colorfulEffects", t.colorfulEffects); put("musicAuroraBackdrop", t.musicAuroraBackdrop)
        put("edgeLightMode", t.edgeLightMode.name); put("visualizerStyle", t.visualizerStyle.name)
        put("notificationMotion", t.notificationMotion.name); put("useActivityMotion", t.useActivityMotion)
        put("reducedMotion", t.reducedMotion); put("hideInPortrait", t.hideInPortrait); put("hideInLandscape", t.hideInLandscape)
        put("tapCyclesSizes", t.tapCyclesSizes); put("lightingEnabled", t.lightingEnabled)
        put("movieDurationMinutes", t.movieDurationMinutes); put("movieUntilEpochMs", t.movieUntilEpochMs)
        put("smallLight", t.smallLight); put("mediumLight", t.mediumLight); put("largeLight", t.largeLight)
        put("smallMotion", t.smallMotion); put("mediumMotion", t.mediumMotion); put("largeMotion", t.largeMotion)
        put("music", t.music); put("calls", t.calls)
        put("notifications", t.notifications); put("timer", t.timer); put("stopwatch", t.stopwatch)
        put("battery", t.battery); put("connectivity", t.connectivity); put("privacy", t.privacy.name)
        put("autoCollapse", t.autoCollapseSeconds); put("longPress", t.longPress.name)
        put("multiIslandEnabled", t.multiIslandEnabled); put("multiIslandStyle", t.multiIslandStyle.name)
        put("priorityOrder", t.priorityOrder.joinToString(",") { it.name })
        put("dndAlertsEnabled", t.dndAlertsEnabled); put("ringerAlertsEnabled", t.ringerAlertsEnabled)
        put("flashlightActivityEnabled", t.flashlightActivityEnabled)
        put("swipeLeft", t.swipeLeft.name); put("swipeRight", t.swipeRight.name); put("swipeUp", t.swipeUp.name)
    }.toString()

    private fun encodeLegacyAdditions(v: LegacyIslandAdditions): String = org.json.JSONObject().apply {
        put("compactMusicPanel", v.compactMusicPanel); put("directActivityPanel", v.directActivityPanel)
        put("movieButtonInPanel", v.movieButtonInPanel); put("metallicRim", v.metallicRim)
        put("rimIntensity", v.rimIntensity.toDouble()); put("notificationAppIcon", v.notificationAppIcon)
        put("fullNotificationBody", v.fullNotificationBody)
        put("smallLight", v.smallLight); put("mediumLight", v.mediumLight); put("largeLight", v.largeLight)
        put("smallMotion", v.smallMotion); put("mediumMotion", v.mediumMotion); put("largeMotion", v.largeMotion)
        put("countdownEnabled", v.countdownEnabled)
        put("stopwatchEnabled", v.stopwatchEnabled); put("movieDurationMinutes", v.movieDurationMinutes)
        put("movieUntilEpochMs", v.movieUntilEpochMs)
    }.toString()

    private fun decodeLegacyAdditions(raw: String?): LegacyIslandAdditions {
        val d = LegacyIslandAdditions()
        val o = runCatching { org.json.JSONObject(raw ?: return d) }.getOrNull() ?: return d
        return d.copy(compactMusicPanel = o.optBoolean("compactMusicPanel", d.compactMusicPanel),
            directActivityPanel = o.optBoolean("directActivityPanel", d.directActivityPanel),
            movieButtonInPanel = o.optBoolean("movieButtonInPanel", d.movieButtonInPanel),
            metallicRim = o.optBoolean("metallicRim", d.metallicRim),
            rimIntensity = o.optDouble("rimIntensity", d.rimIntensity.toDouble()).toFloat(),
            notificationAppIcon = o.optBoolean("notificationAppIcon", d.notificationAppIcon),
            fullNotificationBody = o.optBoolean("fullNotificationBody", d.fullNotificationBody),
            smallLight = o.optBoolean("smallLight", d.smallLight), mediumLight = o.optBoolean("mediumLight", d.mediumLight),
            largeLight = o.optBoolean("largeLight", d.largeLight), smallMotion = o.optBoolean("smallMotion", d.smallMotion),
            mediumMotion = o.optBoolean("mediumMotion", d.mediumMotion), largeMotion = o.optBoolean("largeMotion", d.largeMotion),
            countdownEnabled = o.optBoolean("countdownEnabled", d.countdownEnabled),
            stopwatchEnabled = o.optBoolean("stopwatchEnabled", d.stopwatchEnabled),
            movieDurationMinutes = o.optInt("movieDurationMinutes", d.movieDurationMinutes),
            movieUntilEpochMs = o.optLong("movieUntilEpochMs", d.movieUntilEpochMs)).sanitized()
    }

    private fun decodeTitanium(raw: String?): TitaniumIslandSettings {
        val d = TitaniumIslandSettings()
        val o = runCatching { org.json.JSONObject(raw ?: return d) }.getOrNull() ?: return d
        return d.copy(enabled = o.optBoolean("enabled", d.enabled), widthDp = o.optInt("width", d.widthDp),
            heightDp = o.optInt("height", d.heightDp), panelWidthFraction = o.optDouble("panel", d.panelWidthFraction.toDouble()).toFloat(),
            offsetXDp = o.optInt("x", d.offsetXDp), offsetYDp = o.optInt("y", d.offsetYDp),
            edgeIntensity = o.optDouble("edge", d.edgeIntensity.toDouble()).toFloat(),
            themeMode = enumOrDefault(o.optString("themeMode"), d.themeMode),
            glassOpacity = o.optDouble("glassOpacity", d.glassOpacity.toDouble()).toFloat(),
            visualizerEnabled = o.optBoolean("visualizer", d.visualizerEnabled),
            colorfulEffects = o.optBoolean("colorfulEffects", d.colorfulEffects), musicAuroraBackdrop = o.optBoolean("musicAuroraBackdrop", d.musicAuroraBackdrop),
            edgeLightMode = enumOrDefault(o.optString("edgeLightMode"), d.edgeLightMode),
            visualizerStyle = enumOrDefault(o.optString("visualizerStyle"), d.visualizerStyle),
            notificationMotion = enumOrDefault(o.optString("notificationMotion"), d.notificationMotion),
            useActivityMotion = o.optBoolean("useActivityMotion", d.useActivityMotion), reducedMotion = o.optBoolean("reducedMotion", d.reducedMotion),
            hideInPortrait = o.optBoolean("hideInPortrait", d.hideInPortrait),
            hideInLandscape = o.optBoolean("hideInLandscape", d.hideInLandscape), tapCyclesSizes = o.optBoolean("tapCyclesSizes", d.tapCyclesSizes),
            lightingEnabled = o.optBoolean("lightingEnabled", d.lightingEnabled),
            movieDurationMinutes = o.optInt("movieDurationMinutes", d.movieDurationMinutes),
            movieUntilEpochMs = o.optLong("movieUntilEpochMs", d.movieUntilEpochMs),
            smallLight = o.optBoolean("smallLight", d.smallLight), mediumLight = o.optBoolean("mediumLight", d.mediumLight),
            largeLight = o.optBoolean("largeLight", d.largeLight), smallMotion = o.optBoolean("smallMotion", d.smallMotion),
            mediumMotion = o.optBoolean("mediumMotion", d.mediumMotion), largeMotion = o.optBoolean("largeMotion", d.largeMotion),
            music = o.optBoolean("music", d.music), calls = o.optBoolean("calls", d.calls),
            notifications = o.optBoolean("notifications", d.notifications), timer = o.optBoolean("timer", d.timer),
            stopwatch = o.optBoolean("stopwatch", d.stopwatch), battery = o.optBoolean("battery", d.battery),
            connectivity = o.optBoolean("connectivity", d.connectivity), privacy = enumOrDefault(o.optString("privacy"), d.privacy),
            autoCollapseSeconds = o.optInt("autoCollapse", d.autoCollapseSeconds),
            multiIslandEnabled = o.optBoolean("multiIslandEnabled", d.multiIslandEnabled),
            multiIslandStyle = enumOrDefault(o.optString("multiIslandStyle"), d.multiIslandStyle),
            priorityOrder = if (o.has("priorityOrder")) decodePriorityOrder(o.optString("priorityOrder")) else d.priorityOrder,
            dndAlertsEnabled = o.optBoolean("dndAlertsEnabled", d.dndAlertsEnabled),
            ringerAlertsEnabled = o.optBoolean("ringerAlertsEnabled", d.ringerAlertsEnabled),
            flashlightActivityEnabled = o.optBoolean("flashlightActivityEnabled", d.flashlightActivityEnabled),
            longPress = enumOrDefault(o.optString("longPress"), d.longPress),
            swipeLeft = enumOrDefault(o.optString("swipeLeft"), d.swipeLeft),
            swipeRight = enumOrDefault(o.optString("swipeRight"), d.swipeRight),
            swipeUp = enumOrDefault(o.optString("swipeUp"), d.swipeUp)).sanitized()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private fun encodePerAppRules(rules: Map<String, PerAppRule>): Set<String> =
        rules.values.map { "${it.packageName}|${it.behavior.name}|${if (it.hideContent) 1 else 0}" }.toSet()

    private fun decodePerAppRules(raw: Set<String>?): Map<String, PerAppRule> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.mapNotNull { entry ->
            val parts = entry.split('|')
            if (parts.size < 3 || parts[0].isBlank()) return@mapNotNull null
            val behavior = enumOrDefault(parts[1], PerAppBehavior.STANDARD)
            val hide = parts[2] == "1"
            parts[0] to PerAppRule(packageName = parts[0], behavior = behavior, hideContent = hide)
        }.toMap()
    }

    private fun decodePriorityOrder(raw: String?): List<PriorityCategory> {
        val default = DynovaSettings.defaultPriorityOrder()
        if (raw.isNullOrBlank()) return default
        val parsed = raw.split(',')
            .mapNotNull { name -> runCatching { PriorityCategory.valueOf(name.trim()) }.getOrNull() }
            .distinct()
        if (parsed.isEmpty()) return default
        val missing = default.filterNot { it in parsed }
        return parsed + missing
    }

    override fun exportPresetJson(): String = runCatching {
        val s = _settings.value
        org.json.JSONObject().apply {
            put("dynovaPresetVersion", 6)
            put("titanium", org.json.JSONObject(encodeTitanium(s.titanium.copy(movieUntilEpochMs = 0L))))
            put("legacyAdditions", org.json.JSONObject(encodeLegacyAdditions(s.legacyAdditions.copy(movieUntilEpochMs = 0L))))
            // Additional customization-only fields; no notification content, permissions,
            // app filters, active movie deadlines or user automation are exported.
            put("glassBlurRadiusDp", s.glassBlurRadiusDp.toDouble())
            put("grainIntensity", s.grainIntensity.toDouble())
            put("adaptiveGlassAutoScale", s.adaptiveGlassAutoScale)
            put("compactWidthScale", s.compactWidthScale.toDouble())
            put("expandedMinHeightDp", s.expandedMinHeightDp)
            put("autoDetectCutout", s.autoDetectCutout)
            put("allowDragToMove", s.allowDragToMove)
            put("alwaysCompact", s.alwaysCompact)
            put("supportLandscape", s.supportLandscape)
            put("ambientLightSweep", s.ambientLightSweep)
            put("edgeGlowEnabled", s.edgeGlowEnabled)
            put("activityColorsEnabled", s.activityColorsEnabled)
            put("batterySaverMode", s.batterySaverMode)
            put("autoRespectSystemBatterySaver", s.autoRespectSystemBatterySaver)
            put("gestureSensitivity", s.gestureSensitivity.name)
            put("musicEnabled", s.musicEnabled)
            put("musicPriorityBoost", s.musicPriorityBoost)
            put("notificationMediaFallbackEnabled", s.notificationMediaFallbackEnabled)
            put("audioHardwareGuardEnabled", s.audioHardwareGuardEnabled)
            put("preferredPlayerPackage", s.preferredPlayerPackage)
            put("showAlbumArtwork", s.showAlbumArtwork); put("showAlbumName", s.showAlbumName)
            put("showPlayerBadge", s.showPlayerBadge); put("rotateArtworkSubtly", s.rotateArtworkSubtly)
            put("waveformEnabled", s.waveformEnabled); put("headphoneAnimationEnabled", s.headphoneAnimationEnabled)
            put("sessionSwitchHysteresisMs", s.sessionSwitchHysteresisMs)
            put("notificationsEnabled", s.notificationsEnabled); put("callsEnabled", s.callsEnabled)
            put("batteryAlertsEnabled", s.batteryAlertsEnabled); put("timerEnabled", s.timerEnabled)
            put("connectivityAlertsEnabled", s.connectivityAlertsEnabled)
            put("priorityOrder", s.priorityOrder.joinToString(",") { it.name })
            put("quickActions", s.quickActions.joinToString(",") { it.name })
            put("themeMode", s.themeMode.name)
            put("overlayEngineMode", s.overlayEngineMode.name)
            put("statusBarPlacement", s.statusBarPlacement.name)
            put("pureOledBlackCapsule", s.pureOledBlackCapsule)
            put("agslLiquidShaderEnabled", s.agslLiquidShaderEnabled)
            put("glassOpacity", s.glassOpacity.toDouble())
            put("specularIntensity", s.specularIntensity.toDouble())
            put("refractionIntensity", s.refractionIntensity.toDouble())
            put("compactHeightDp", s.compactHeightDp)
            put("compactWidthDp", s.compactWidthDp)
            put("idleWidthDp", s.idleWidthDp)
            put("cutoutSafeGapDp", s.cutoutSafeGapDp)
            put("expandedWidthFraction", s.expandedWidthFraction.toDouble())
            put("offsetXDp", s.offsetXDp)
            put("offsetYDp", s.offsetYDp)
            put("autoHideWhenIdle", s.autoHideWhenIdle)
            put("showClockWhenIdle", s.showClockWhenIdle)
            put("autoCollapseExpandedSeconds", s.autoCollapseExpandedSeconds)
            put("pausedMusicTimeoutSeconds", s.pausedMusicTimeoutSeconds)
            put("companionStageFx", s.companionStageFx)
            put("companionIntensity", s.companionIntensity.toDouble())
            put("companionEnabled", s.companionEnabled)
            put("companionHeadsetEnabled", s.companionHeadsetEnabled)
            put("companionBeatGlowEnabled", s.companionBeatGlowEnabled)
            put("musicWingMode", s.musicWingMode)
            put("capsuleWingMode", s.capsuleWingMode)
            put("shigureDuetEnabled", s.shigureDuetEnabled)
            put("trackScoreEnabled", s.trackScoreEnabled)
            put("trackScoreAutoCue", s.trackScoreAutoCue)
            put("trackScoreAutoAnalyze", s.trackScoreAutoAnalyze)
            put("trackScoreAutoBeat", s.trackScoreAutoBeat)
            put("trackScoreQuantizeMode", s.trackScoreQuantizeMode)
            put("trackScoreLatencyTrimMs", s.trackScoreLatencyTrimMs)
            put("musicEqEnabled", s.musicEqEnabled)
            put("musicSpatialEnabled", s.musicSpatialEnabled)
            put("musicSpatialDistance", s.musicSpatialDistance.toDouble())
            put("musicSpatialPan", s.musicSpatialPan.toDouble())
            put("musicLoudnessNormalize", s.musicLoudnessNormalize)
            put("musicLoudnessTarget", s.musicLoudnessTarget.name)
            put("musicEqGains", MusicEqualizer.normalizeGains(s.musicEqGains).joinToString(","))
            put("animationSpeed", s.animationSpeed.name)
            put("hapticsEnabled", s.hapticsEnabled)
            put("hapticMusicEnabled", s.hapticMusicEnabled)
            put("hapticIntensity", s.hapticIntensity.coerceIn(0.2f, 2f).toDouble())
            put("musicVisualizerStyle", s.musicVisualizerStyle.name)
            put("edgeLightShowMode", s.edgeLightShowMode.name)
            put("activityVisualProfiles", org.json.JSONObject(encodeActivityProfiles(s.activityVisualProfiles)))
            put("unifiedActivityVisualProfiles", org.json.JSONObject(encodeActivityProfiles(s.unifiedActivityVisualProfiles)))
            put("sizedActivityVisualProfiles", org.json.JSONObject(encodeSizedProfiles(s.sizedActivityVisualProfiles)))
            put("lightShowIntensity", s.lightShowIntensity.toDouble())
            put("musicAuroraBackdrop", s.musicAuroraBackdrop)
            put("adaptiveAlbumAccent", s.adaptiveAlbumAccent)
            put("notificationEntryStyle", s.notificationEntryStyle.name)
            put("notificationLightSweepEnabled", s.notificationLightSweepEnabled)
            put("notificationCountdownArc", s.notificationCountdownArc)
            put("notificationDurationSeconds", s.notificationDurationSeconds)
            put("inlineReplyEnabled", s.inlineReplyEnabled)
            put("smartReplyChipsEnabled", s.smartReplyChipsEnabled)
            put("otpQuickCopyEnabled", s.otpQuickCopyEnabled)
            put("autoExpandIncomingCall", s.autoExpandIncomingCall)
            put("volumeHudEnabled", s.volumeHudEnabled)
            put("dndAlertsEnabled", s.dndAlertsEnabled)
            put("ringerAlertsEnabled", s.ringerAlertsEnabled)
            put("flashlightActivityEnabled", s.flashlightActivityEnabled)
            put("multiIslandEnabled", s.multiIslandEnabled)
            put("multiIslandStyle", s.multiIslandStyle.name)
            put("shortTapAction", s.shortTapAction.name)
            put("longPressAction", s.longPressAction.name)
            put("swipeLeftAction", s.swipeLeftAction.name)
            put("swipeRightAction", s.swipeRightAction.name)
            put("swipeUpAction", s.swipeUpAction.name)
        }.toString(2)
    }.getOrDefault("")

    override suspend fun importPresetJson(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return false
        val json = runCatching { org.json.JSONObject(trimmed) }.getOrNull() ?: return false
        if (!json.has("dynovaPresetVersion")) return false
        update { cur ->
            cur.copy(
                titanium = json.optJSONObject("titanium")?.let { decodeTitanium(it.toString()).copy(movieUntilEpochMs = cur.titanium.movieUntilEpochMs) } ?: cur.titanium,
                legacyAdditions = json.optJSONObject("legacyAdditions")?.let { decodeLegacyAdditions(it.toString()).copy(movieUntilEpochMs = cur.legacyAdditions.movieUntilEpochMs) } ?: cur.legacyAdditions,
                glassBlurRadiusDp = json.optDouble("glassBlurRadiusDp", cur.glassBlurRadiusDp.toDouble()).toFloat(),
                grainIntensity = json.optDouble("grainIntensity", cur.grainIntensity.toDouble()).toFloat(),
                adaptiveGlassAutoScale = json.optBoolean("adaptiveGlassAutoScale", cur.adaptiveGlassAutoScale),
                compactWidthScale = json.optDouble("compactWidthScale", cur.compactWidthScale.toDouble()).toFloat(),
                expandedMinHeightDp = json.optInt("expandedMinHeightDp", cur.expandedMinHeightDp),
                autoDetectCutout = json.optBoolean("autoDetectCutout", cur.autoDetectCutout),
                allowDragToMove = json.optBoolean("allowDragToMove", cur.allowDragToMove),
                alwaysCompact = json.optBoolean("alwaysCompact", cur.alwaysCompact),
                supportLandscape = json.optBoolean("supportLandscape", cur.supportLandscape),
                ambientLightSweep = json.optBoolean("ambientLightSweep", cur.ambientLightSweep),
                edgeGlowEnabled = json.optBoolean("edgeGlowEnabled", cur.edgeGlowEnabled),
                activityColorsEnabled = json.optBoolean("activityColorsEnabled", cur.activityColorsEnabled),
                batterySaverMode = json.optBoolean("batterySaverMode", cur.batterySaverMode),
                autoRespectSystemBatterySaver = json.optBoolean("autoRespectSystemBatterySaver", cur.autoRespectSystemBatterySaver),
                gestureSensitivity = enumOrDefault(json.optString("gestureSensitivity"), cur.gestureSensitivity),
                musicEnabled = json.optBoolean("musicEnabled", cur.musicEnabled),
                musicPriorityBoost = json.optBoolean("musicPriorityBoost", cur.musicPriorityBoost),
                notificationMediaFallbackEnabled = json.optBoolean("notificationMediaFallbackEnabled", cur.notificationMediaFallbackEnabled),
                audioHardwareGuardEnabled = json.optBoolean("audioHardwareGuardEnabled", cur.audioHardwareGuardEnabled),
                preferredPlayerPackage = json.optString("preferredPlayerPackage", cur.preferredPlayerPackage).take(255),
                showAlbumArtwork = json.optBoolean("showAlbumArtwork", cur.showAlbumArtwork),
                showAlbumName = json.optBoolean("showAlbumName", cur.showAlbumName),
                showPlayerBadge = json.optBoolean("showPlayerBadge", cur.showPlayerBadge),
                rotateArtworkSubtly = json.optBoolean("rotateArtworkSubtly", cur.rotateArtworkSubtly),
                waveformEnabled = json.optBoolean("waveformEnabled", cur.waveformEnabled),
                headphoneAnimationEnabled = json.optBoolean("headphoneAnimationEnabled", cur.headphoneAnimationEnabled),
                sessionSwitchHysteresisMs = json.optLong("sessionSwitchHysteresisMs", cur.sessionSwitchHysteresisMs),
                notificationsEnabled = json.optBoolean("notificationsEnabled", cur.notificationsEnabled),
                callsEnabled = json.optBoolean("callsEnabled", cur.callsEnabled),
                batteryAlertsEnabled = json.optBoolean("batteryAlertsEnabled", cur.batteryAlertsEnabled),
                timerEnabled = json.optBoolean("timerEnabled", cur.timerEnabled),
                connectivityAlertsEnabled = json.optBoolean("connectivityAlertsEnabled", cur.connectivityAlertsEnabled),
                priorityOrder = if (json.has("priorityOrder")) decodePriorityOrder(json.optString("priorityOrder")) else cur.priorityOrder,
                quickActions = if (json.has("quickActions")) decodeQuickActions(json.optString("quickActions")) else cur.quickActions,
                themeMode = enumOrDefault(json.optString("themeMode"), cur.themeMode),
                overlayEngineMode = enumOrDefault(json.optString("overlayEngineMode"), cur.overlayEngineMode),
                statusBarPlacement = enumOrDefault(json.optString("statusBarPlacement"), cur.statusBarPlacement),
                pureOledBlackCapsule = json.optBoolean("pureOledBlackCapsule", cur.pureOledBlackCapsule),
                agslLiquidShaderEnabled = json.optBoolean("agslLiquidShaderEnabled", cur.agslLiquidShaderEnabled),
                glassOpacity = json.optDouble("glassOpacity", cur.glassOpacity.toDouble()).toFloat(),
                specularIntensity = json.optDouble("specularIntensity", cur.specularIntensity.toDouble()).toFloat(),
                refractionIntensity = json.optDouble("refractionIntensity", cur.refractionIntensity.toDouble()).toFloat(),
                compactHeightDp = json.optInt("compactHeightDp", cur.compactHeightDp),
                compactWidthDp = json.optInt("compactWidthDp", cur.compactWidthDp),
                idleWidthDp = json.optInt("idleWidthDp", cur.idleWidthDp),
                cutoutSafeGapDp = json.optInt("cutoutSafeGapDp", cur.cutoutSafeGapDp),
                expandedWidthFraction = json.optDouble("expandedWidthFraction", cur.expandedWidthFraction.toDouble()).toFloat(),
                offsetXDp = json.optInt("offsetXDp", cur.offsetXDp),
                offsetYDp = json.optInt("offsetYDp", cur.offsetYDp),
                autoHideWhenIdle = json.optBoolean("autoHideWhenIdle", cur.autoHideWhenIdle),
                showClockWhenIdle = json.optBoolean("showClockWhenIdle", cur.showClockWhenIdle),
                autoCollapseExpandedSeconds = json.optInt("autoCollapseExpandedSeconds", cur.autoCollapseExpandedSeconds),
                pausedMusicTimeoutSeconds = json.optInt("pausedMusicTimeoutSeconds", cur.pausedMusicTimeoutSeconds),
                companionStageFx = json.optBoolean("companionStageFx", cur.companionStageFx),
                companionIntensity = json.optDouble("companionIntensity", cur.companionIntensity.toDouble()).toFloat(),
                companionEnabled = json.optBoolean("companionEnabled", cur.companionEnabled),
                companionHeadsetEnabled = json.optBoolean("companionHeadsetEnabled", cur.companionHeadsetEnabled),
                companionBeatGlowEnabled = json.optBoolean("companionBeatGlowEnabled", cur.companionBeatGlowEnabled),
                musicWingMode = json.optInt("musicWingMode", cur.musicWingMode).coerceIn(0, 2),
                capsuleWingMode = json.optInt("capsuleWingMode", cur.capsuleWingMode).coerceIn(0, 2),
                shigureDuetEnabled = json.optBoolean("shigureDuetEnabled", cur.shigureDuetEnabled),
                trackScoreEnabled = json.optBoolean("trackScoreEnabled", cur.trackScoreEnabled),
                trackScoreAutoCue = json.optBoolean("trackScoreAutoCue", cur.trackScoreAutoCue),
                trackScoreAutoAnalyze = json.optBoolean("trackScoreAutoAnalyze", cur.trackScoreAutoAnalyze),
                trackScoreAutoBeat = json.optBoolean("trackScoreAutoBeat", cur.trackScoreAutoBeat),
                trackScoreQuantizeMode = json.optInt("trackScoreQuantizeMode", cur.trackScoreQuantizeMode).coerceIn(0, 2),
                trackScoreLatencyTrimMs = json.optInt("trackScoreLatencyTrimMs", cur.trackScoreLatencyTrimMs).coerceIn(-120, 120),
                musicEqEnabled = json.optBoolean("musicEqEnabled", cur.musicEqEnabled),
                musicSpatialEnabled = json.optBoolean("musicSpatialEnabled", cur.musicSpatialEnabled),
                musicSpatialDistance = json.optDouble("musicSpatialDistance", cur.musicSpatialDistance.toDouble()).toFloat(),
                musicSpatialPan = json.optDouble("musicSpatialPan", cur.musicSpatialPan.toDouble()).toFloat().coerceIn(-1f, 1f),
                musicLoudnessNormalize = json.optBoolean("musicLoudnessNormalize", cur.musicLoudnessNormalize),
                musicLoudnessTarget = enumOrDefault(json.optString("musicLoudnessTarget"), cur.musicLoudnessTarget),
                musicEqGains = if (json.has("musicEqGains")) MusicEqualizer.normalizeGains(json.optString("musicEqGains").split(',').map { it.toDoubleOrNull() ?: 0.0 }) else cur.musicEqGains,
                animationSpeed = enumOrDefault(json.optString("animationSpeed"), cur.animationSpeed),
                hapticsEnabled = json.optBoolean("hapticsEnabled", cur.hapticsEnabled),
                hapticMusicEnabled = json.optBoolean("hapticMusicEnabled", cur.hapticMusicEnabled),
                hapticIntensity = json.optDouble("hapticIntensity", cur.hapticIntensity.toDouble())
                    .toFloat().coerceIn(0.2f, 2f),
                musicVisualizerStyle = enumOrDefault(json.optString("musicVisualizerStyle"), cur.musicVisualizerStyle),
                edgeLightShowMode = enumOrDefault(json.optString("edgeLightShowMode"), cur.edgeLightShowMode),
                activityVisualProfiles = json.optJSONObject("activityVisualProfiles")?.let { decodeActivityProfiles(it.toString()) } ?: cur.activityVisualProfiles,
                unifiedActivityVisualProfiles = json.optJSONObject("unifiedActivityVisualProfiles")?.let { decodeActivityProfiles(it.toString()) } ?: cur.unifiedActivityVisualProfiles,
                sizedActivityVisualProfiles = json.optJSONObject("sizedActivityVisualProfiles")?.let { decodeSizedProfiles(it.toString()) } ?: cur.sizedActivityVisualProfiles,
                lightShowIntensity = json.optDouble("lightShowIntensity", cur.lightShowIntensity.toDouble()).toFloat(),
                musicAuroraBackdrop = json.optBoolean("musicAuroraBackdrop", cur.musicAuroraBackdrop),
                adaptiveAlbumAccent = json.optBoolean("adaptiveAlbumAccent", cur.adaptiveAlbumAccent),
                notificationEntryStyle = enumOrDefault(json.optString("notificationEntryStyle"), cur.notificationEntryStyle),
                notificationLightSweepEnabled = json.optBoolean("notificationLightSweepEnabled", cur.notificationLightSweepEnabled),
                notificationCountdownArc = json.optBoolean("notificationCountdownArc", cur.notificationCountdownArc),
                notificationDurationSeconds = json.optInt("notificationDurationSeconds", cur.notificationDurationSeconds),
                inlineReplyEnabled = json.optBoolean("inlineReplyEnabled", cur.inlineReplyEnabled),
                smartReplyChipsEnabled = json.optBoolean("smartReplyChipsEnabled", cur.smartReplyChipsEnabled),
                otpQuickCopyEnabled = json.optBoolean("otpQuickCopyEnabled", cur.otpQuickCopyEnabled),
                autoExpandIncomingCall = json.optBoolean("autoExpandIncomingCall", cur.autoExpandIncomingCall),
                volumeHudEnabled = json.optBoolean("volumeHudEnabled", cur.volumeHudEnabled),
                dndAlertsEnabled = json.optBoolean("dndAlertsEnabled", cur.dndAlertsEnabled),
                ringerAlertsEnabled = json.optBoolean("ringerAlertsEnabled", cur.ringerAlertsEnabled),
                flashlightActivityEnabled = json.optBoolean("flashlightActivityEnabled", cur.flashlightActivityEnabled),
                multiIslandEnabled = json.optBoolean("multiIslandEnabled", cur.multiIslandEnabled),
                multiIslandStyle = enumOrDefault(json.optString("multiIslandStyle"), cur.multiIslandStyle),
                shortTapAction = enumOrDefault(json.optString("shortTapAction"), cur.shortTapAction),
                longPressAction = enumOrDefault(json.optString("longPressAction"), cur.longPressAction),
                swipeLeftAction = enumOrDefault(json.optString("swipeLeftAction"), cur.swipeLeftAction),
                swipeRightAction = enumOrDefault(json.optString("swipeRightAction"), cur.swipeRightAction),
                swipeUpAction = enumOrDefault(json.optString("swipeUpAction"), cur.swipeUpAction)
            ).sanitized()
        }
        return _storageStatus.value == SettingsStorageStatus.READY
    }

    // Independent DataStore key; changes are transactional and never overwrite the settings snapshot.
    private fun decodeSavedProfiles(raw: String?): List<SavedIslandProfile> {
        if (raw == null) return emptyList()
        val array = org.json.JSONArray(raw)
        require(array.length() <= 12) { "Too many profiles" }
        return (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            val id = obj.getString("id")
            val name = obj.getString("name")
            val preset = obj.getString("preset")
            require(id.isNotBlank() && id.length <= 64 && name.isNotBlank() && name.length <= 60 && preset.length <= 100_000)
            require(org.json.JSONObject(preset).has("dynovaPresetVersion"))
            SavedIslandProfile(id, name, preset)
        }.also { require(it.map { p -> p.id }.distinct().size == it.size) }
    }

    private fun encodeSavedProfiles(profiles: List<SavedIslandProfile>): String = org.json.JSONArray().apply {
        profiles.forEach { p -> put(org.json.JSONObject().apply { put("id", p.id); put("name", p.name); put("preset", p.presetJson) }) }
    }.toString()

    override suspend fun saveCurrentProfile(name: String): Boolean {
        initialLoadComplete.await()
        val safeName = name.trim()
        if (safeName.isEmpty() || safeName.length > 60) return false
        val preset = exportPresetJson()
        if (preset.isEmpty() || preset.length > 100_000) return false
        var added = false
        dataStore.edit { prefs ->
            val profiles = decodeSavedProfiles(prefs[Keys.SAVED_ISLAND_PROFILES])
            if (profiles.size < 12) {
                val next = profiles + SavedIslandProfile(java.util.UUID.randomUUID().toString(), safeName, preset)
                prefs[Keys.SAVED_ISLAND_PROFILES] = encodeSavedProfiles(next)
                added = true
            }
        }
        return added
    }

    override suspend fun applySavedProfile(id: String): Boolean {
        initialLoadComplete.await()
        val prefs = dataStore.data.first()
        val profile = decodeSavedProfiles(prefs[Keys.SAVED_ISLAND_PROFILES]).firstOrNull { it.id == id } ?: return false
        return importPresetJson(profile.presetJson)
    }

    override suspend fun deleteSavedProfile(id: String): Boolean {
        initialLoadComplete.await()
        var deleted = false
        dataStore.edit { prefs ->
            val profiles = decodeSavedProfiles(prefs[Keys.SAVED_ISLAND_PROFILES])
            val next = profiles.filterNot { it.id == id }
            deleted = next.size != profiles.size
            if (deleted) prefs[Keys.SAVED_ISLAND_PROFILES] = encodeSavedProfiles(next)
        }
        return deleted
    }

    private fun profileJson(p: ActivityVisualProfile) = org.json.JSONObject().apply {
        put("light", p.lightEnabled); put("motion", p.motionEnabled)
        put("mode", p.lightMode.name); put("intensity", p.intensity.coerceIn(0.2f, 1f).toDouble())
        put("accent", p.accent.name); put("open", p.openMotion.name); put("close", p.closeMotion.name)
    }
    private fun readProfile(obj: org.json.JSONObject) = ActivityVisualProfile(
        lightEnabled = obj.optBoolean("light", true), motionEnabled = obj.optBoolean("motion", true),
        lightMode = enumOrDefault(obj.optString("mode"), EdgeLightShowMode.AURORA_FLOW),
        intensity = obj.optDouble("intensity", 0.72).toFloat().let { if (it.isFinite()) it.coerceIn(0.2f, 1f) else 0.72f },
        accent = enumOrDefault(obj.optString("accent"), ActivityAccent.AUTO),
        openMotion = enumOrDefault(obj.optString("open"), IslandMotionStyle.FLUID),
        closeMotion = enumOrDefault(obj.optString("close"), IslandMotionStyle.SOFT)
    )
    private fun encodeActivityProfiles(profiles: Map<ActivityVisualCategory, ActivityVisualProfile>): String =
        org.json.JSONObject().apply { profiles.forEach { (key, p) -> put(key.name, profileJson(p)) } }.toString()

    private fun decodeActivityProfiles(raw: String?): Map<ActivityVisualCategory, ActivityVisualProfile> {
        val json = runCatching { org.json.JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        return ActivityVisualCategory.values().mapNotNull { category ->
            json.optJSONObject(category.name)?.let { category to readProfile(it) }
        }.toMap()
    }
    private fun encodeSizedProfiles(profiles: Map<ActivityVisualCategory, Map<IslandVisualSize, ActivityVisualProfile>>): String =
        org.json.JSONObject().apply { profiles.forEach { (category, sizes) ->
            put(category.name, org.json.JSONObject().apply { sizes.forEach { (size, p) -> put(size.name, profileJson(p)) } })
        } }.toString()
    private fun decodeSizedProfiles(raw: String?): Map<ActivityVisualCategory, Map<IslandVisualSize, ActivityVisualProfile>> {
        val json = runCatching { org.json.JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        return ActivityVisualCategory.values().mapNotNull { category ->
            val group = json.optJSONObject(category.name) ?: return@mapNotNull null
            val sizes = IslandVisualSize.values().mapNotNull { size ->
                group.optJSONObject(size.name)?.let { size to readProfile(it) }
            }.toMap()
            if (sizes.isEmpty()) null else category to sizes
        }.toMap()
    }

    private fun decodeQuickActions(raw: String?): List<QuickActionType> {
        val default = DynovaSettings.defaultQuickActions()
        if (raw == null) return default
        if (raw.isBlank()) return emptyList()
        val parsed = raw.split(',')
            .mapNotNull { name -> runCatching { QuickActionType.valueOf(name.trim()) }.getOrNull() }
            .distinct()
        return parsed.ifEmpty { default }
    }
}
