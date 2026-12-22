package com.dynova.domain.repository

import com.dynova.domain.model.DailyStats
import com.dynova.domain.model.DiagnosticEvent
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.InstalledAppInfo
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.NotificationHistoryItem
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PermissionSnapshot
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.ServiceHealthSnapshot
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

interface ClockProvider {
    fun elapsedRealtime(): Long
    fun currentTimeMillis(): Long
    fun currentEpochDay(): Long
}

enum class SettingsStorageStatus { LOADING, READY, ERROR }
private val defaultSettingsStorageStatus: StateFlow<SettingsStorageStatus> = MutableStateFlow(SettingsStorageStatus.READY)

enum class ProfileStorageStatus { LOADING, READY, ERROR }
private val defaultProfileStorageStatus: StateFlow<ProfileStorageStatus> = MutableStateFlow(ProfileStorageStatus.READY)

data class SavedIslandProfile(val id: String, val name: String, val presetJson: String)
private val emptySavedProfiles: StateFlow<List<SavedIslandProfile>> = MutableStateFlow(emptyList())

interface SettingsRepository {
    val settings: StateFlow<DynovaSettings>
    val settingsStorageStatus: StateFlow<SettingsStorageStatus> get() = defaultSettingsStorageStatus
    val dailyStats: StateFlow<DailyStats>
    val savedProfiles: StateFlow<List<SavedIslandProfile>> get() = emptySavedProfiles
    val profileStorageStatus: StateFlow<ProfileStorageStatus> get() = defaultProfileStorageStatus
    suspend fun saveCurrentProfile(name: String): Boolean = false
    suspend fun applySavedProfile(id: String): Boolean = false
    suspend fun deleteSavedProfile(id: String): Boolean = false

    suspend fun update(transform: (DynovaSettings) -> DynovaSettings)
    suspend fun updatePerAppRule(rule: PerAppRule)
    suspend fun resetGeometry()
    suspend fun resetPriorityOrder()
    suspend fun incrementActivityCount()
    suspend fun incrementNotificationCount()
    suspend fun incrementTrackCount()
    suspend fun incrementTimerCompletedCount()
    fun exportPresetJson(): String = ""
    suspend fun importPresetJson(raw: String): Boolean = false
}

interface MediaEngineContract {
    val activeMusic: StateFlow<IslandActivity.Music?>
    val allSessions: StateFlow<List<MediaSessionSummary>>
    val isMonitoring: StateFlow<Boolean>
    val trackChangeToken: StateFlow<Long>

    fun togglePlayPause()
    fun play()
    fun pause()
    fun skipNext()
    fun skipPrevious()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long) {}
    fun triggerCustomAction(actionId: String): Boolean = false
    fun openAudioOutputSwitcher(): Boolean = false
    fun getMediaVolumePercent(): Int = 70
    fun setMediaVolumePercent(percent: Int) {}
    fun isHeadphoneOutputActive(): Boolean = false

    /**
     * Absolute ringer mode set, so the island's three-position selector can reach SILENT.
     *
     * The QuickAction RINGER_STATUS path only cycles vibrate<->normal, which meant the preview's
     * silent position was unreachable from the panel. Default implementation returns false so every
     * fake/stub engine keeps compiling and the caller can tell the write did not happen.
     */
    fun setRingerModeAbsolute(mode: Int): Boolean = false

    /** AudioManager RINGER_MODE_* as last observed, or -1 when unknown. */
    fun getRingerMode(): Int = -1

    /**
     * What the platform reports about the currently connected audio accessory.
     *
     * Returns null when nothing is connected. Fields inside are individually nullable; see
     * [AccessoryInfo]. Default null keeps every test fake compiling and tells the panel to show no
     * accessory rather than an empty one.
     */
    fun getAccessoryInfo(): com.dynova.domain.model.AccessoryInfo? = null
    fun getActiveAudioRouteLabel(): String? = null
    fun selectSession(sessionKey: String)
    fun openActivePlayerApp(): Boolean
    fun openPlayerPackage(packageName: String): Boolean
    fun notifyHeadphoneEvent()
    fun refreshSessions()
}

enum class HistoryStorageStatus { LOADING, READY, ERROR }
private val defaultHistoryStorageStatus: StateFlow<HistoryStorageStatus> = MutableStateFlow(HistoryStorageStatus.READY)

interface NotificationEngineContract {
    val activeNotifications: StateFlow<List<IslandActivity.Notification>>
    val activeCall: StateFlow<IslandActivity.Call?>
    val listenerConnected: StateFlow<Boolean>
    val history: StateFlow<List<NotificationHistoryItem>>
    val historyStorageStatus: StateFlow<HistoryStorageStatus> get() = defaultHistoryStorageStatus
    suspend fun retryHistoryLoad() {}

    fun openNotification(notificationKey: String): Boolean
    fun dismissNotification(notificationKey: String)
    fun sendInlineReply(notificationKey: String, replyText: String): Boolean = false
    fun triggerNotificationAction(notificationKey: String, actionIndex: Int): Boolean = false
    fun copyOtpCode(notificationKey: String, otpCode: String): Boolean = false
    fun openActiveCall(): Boolean
    fun answerActiveCall(): Boolean
    fun endActiveCall(): Boolean
    suspend fun deleteHistoryItem(id: String)
    suspend fun clearHistory()
    fun requestListenerRebind()
    fun refreshSystemCallAccess() {} // optional permission-aware cellular monitoring
}

interface TimerEngineContract {
    var repeatMode: com.dynova.domain.engine.TimerRepeat
    val activeTimer: StateFlow<IslandActivity.Timer?>
    val timerCompletedToken: StateFlow<Long>

    fun startCountdown(durationMs: Long, label: String? = null)
    fun startStopwatch(label: String? = null)
    fun pauseOrResume()
    fun addOneMinute()
    fun reset()
    fun stopAndClear()
}

interface BatteryConnectivityContract {
    val batteryState: StateFlow<IslandActivity.Battery?>
    val connectivityEvent: StateFlow<IslandActivity.Connectivity?>
    val isScreenInteractive: StateFlow<Boolean>
    val isSystemBatterySaver: StateFlow<Boolean>
    val isRegistered: StateFlow<Boolean>
    val isDeviceLocked: StateFlow<Boolean>

    fun dismissConnectivityAlert()
    fun dismissBatteryPulse()

    /** Special-access DND control. Defaults keep non-Android test fakes source-compatible. */
    fun hasDndPolicyAccess(): Boolean = false
    fun setDndEnabled(enabled: Boolean): Boolean = false
    fun openDndPolicySettings(): Boolean = false
}

interface PermissionRepository {
    val permissions: StateFlow<PermissionSnapshot>
    fun refresh()
}

interface InstalledAppsRepository {
    val installedApps: StateFlow<List<InstalledAppInfo>>
    suspend fun loadIfNeeded(forceRefresh: Boolean = false)
}

interface QuickActionController {
    val state: StateFlow<QuickActionState>
    suspend fun execute(action: QuickActionType)
    fun refresh()
}

interface DiagnosticsLogger {
    val events: StateFlow<List<DiagnosticEvent>>
    val health: StateFlow<ServiceHealthSnapshot>

    fun log(
        subsystem: String,
        severity: DiagnosticSeverity,
        messageEn: String,
        messageFa: String
    )

    fun updateHealth(transform: (ServiceHealthSnapshot) -> ServiceHealthSnapshot)
    fun clearEvents()
}
