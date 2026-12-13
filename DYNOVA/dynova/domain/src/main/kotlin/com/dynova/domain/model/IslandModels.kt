package com.dynova.domain.model

enum class IslandDisplayState {
    COMPACT,
    EXPANDED,
    INTERACTIVE,
    MULTI_ACTIVITY,
    MINIMAL,
    HIDDEN
}

enum class PlaybackStatus {
    IDLE,
    CONNECTING,
    BUFFERING,
    PLAYING,
    PAUSED,
    STOPPED,
    ERROR
}

data class MediaCapabilities(
    val canPlay: Boolean = false,
    val canPause: Boolean = false,
    val canTogglePlayPause: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val canSeek: Boolean = false,
    val canOpenApp: Boolean = false
) {
    val hasPlayOrPause: Boolean
        get() = canPlay || canPause || canTogglePlayPause
}

data class MediaSessionSummary(
    val sessionKey: String,
    val packageName: String,
    val appName: String,
    val title: String?,
    val artist: String?,
    val status: PlaybackStatus,
    val isPlaying: Boolean,
    val lastActiveElapsedMs: Long,
    val isSelected: Boolean = false
)

enum class CallStatus {
    INCOMING,
    ACTIVE,
    HOLDING
}

enum class TimerMode {
    COUNTDOWN,
    STOPWATCH
}

enum class PlugType {
    NONE,
    AC,
    USB,
    WIRELESS,
    DOCK
}

enum class ConnectivityEventKind {
    HEADPHONES_CONNECTED,
    HEADPHONES_DISCONNECTED,
    BLUETOOTH_CONNECTED,
    BLUETOOTH_DISCONNECTED,
    CHARGER_CONNECTED,
    CHARGER_DISCONNECTED,
    RINGER_SILENT,
    RINGER_VIBRATE,
    RINGER_NORMAL,
    FLASHLIGHT_ON,
    FLASHLIGHT_OFF,
    VOLUME_CHANGED,
    DND_ON,
    DND_OFF
}

data class AlbumColorTriad(
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val tertiaryArgb: Int
)

enum class MediaCustomActionKind {
    LIKE,
    SHUFFLE,
    REPEAT,
    SKIP_BACK,
    SKIP_FORWARD,
    GENERIC
}

data class MediaCustomActionItem(
    val actionId: String,
    val label: String,
    val kind: MediaCustomActionKind = MediaCustomActionKind.GENERIC,
    val isActive: Boolean = false
)

data class NotificationActionItem(
    val index: Int,
    val title: String
)

sealed interface IslandActivity {
    val activityKey: String
    val category: PriorityCategory
    val isTestSimulation: Boolean

    data class Music(
        val sessionKey: String,
        val trackSignature: String,
        val packageName: String,
        val appName: String,
        val title: String?,
        val artist: String?,
        val album: String?,
        val artworkCacheKey: String?,
        val accentColorArgb: Int? = null,
        val secondaryAccentArgb: Int? = null,
        val tertiaryAccentArgb: Int? = null,
        /**
         * Beats per minute, when the media session actually reports one.
         *
         * `MediaMetadata` carries this under `METADATA_KEY_BPM` on API 33+, but most apps never set
         * it. Null means "the player did not say", so the stage shows an em-dash instead of a number
         * we made up. There is no beat detection in this app — analysing audio is out of scope — so
         * nothing downstream may synthesise a value here.
         */
        val bpm: Int? = null,
        val customActions: List<MediaCustomActionItem> = emptyList(),
        val durationMs: Long?,
        val basePositionMs: Long,
        val positionUpdateElapsedMs: Long,
        val playbackSpeed: Float,
        val status: PlaybackStatus,
        val capabilities: MediaCapabilities,
        val availableSessions: List<MediaSessionSummary>,
        val headphonePulseToken: Long = 0L,
        val pausedSinceElapsedMs: Long? = null,
        val audioRouteName: String? = null,
        val isHeadphonesConnected: Boolean = false,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "music:$sessionKey"
        override val category: PriorityCategory = PriorityCategory.MUSIC
        val isPlaying: Boolean get() = status == PlaybackStatus.PLAYING
        val isDurationKnown: Boolean get() = durationMs != null && durationMs > 0L
    }

    data class Call(
        val callKey: String,
        val packageName: String,
        val appName: String,
        val callerLabel: String?,
        val avatarCacheKey: String? = null,
        val callStatus: CallStatus,
        val callStartElapsedMs: Long?,
        val isPrivateRedacted: Boolean,
        val canOpenCall: Boolean,
        val canAnswer: Boolean,
        val canEnd: Boolean,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "call:$callKey"
        override val category: PriorityCategory = PriorityCategory.CALL
    }

    data class Timer(
        val timerId: String,
        val mode: TimerMode,
        val label: String?,
        val totalDurationMs: Long,
        val targetElapsedMs: Long,
        val startElapsedMs: Long,
        val accumulatedMs: Long,
        val isRunning: Boolean,
        val isFinished: Boolean,
        val isFinishingSoon: Boolean,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "timer:$timerId"
        override val category: PriorityCategory =
            if (isFinished || isFinishingSoon) PriorityCategory.FINISHING_TIMER
            else PriorityCategory.RUNNING_TIMER
    }

    data class Battery(
        val percentage: Int,
        val isCharging: Boolean,
        val isFull: Boolean,
        val plugType: PlugType,
        val temperatureTenthsC: Int?,
        val voltageMv: Int?,
        val chargingWatts: Float? = null,
        val isLowBattery: Boolean,
        val alertUntilElapsedMs: Long,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "battery:system"
        override val category: PriorityCategory = PriorityCategory.BATTERY
    }

    data class Connectivity(
        val eventId: String,
        val kind: ConnectivityEventKind,
        val deviceName: String?,
        val batteryPercent: Int?,
        val alertUntilElapsedMs: Long,
        val isPersistentActive: Boolean = false,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "connectivity:$eventId"
        override val category: PriorityCategory = PriorityCategory.CONNECTIVITY
    }

    data class Notification(
        val notificationKey: String,
        val packageName: String,
        val appName: String,
        val title: String?,
        val body: String?,
        val conversationTitle: String? = null,
        val avatarCacheKey: String? = null,
        val otpCode: String? = null,
        val canInlineReply: Boolean = false,
        val replyLabel: String? = null,
        val systemSmartReplies: List<String> = emptyList(),
        val actions: List<NotificationActionItem> = emptyList(),
        val progressCurrent: Int = -1,
        val progressMax: Int = 0,
        val postTimeMs: Long,
        val alertUntilElapsedMs: Long,
        val alertDurationMs: Long = 6_000L,
        val isContentRedacted: Boolean,
        val forceCompactOnly: Boolean,
        val priorityBoost: Boolean,
        val canOpen: Boolean,
        override val isTestSimulation: Boolean = false
    ) : IslandActivity {
        override val activityKey: String = "notif:$notificationKey"
        override val category: PriorityCategory = PriorityCategory.NOTIFICATION
        val hasProgress: Boolean get() = progressMax > 0 && progressCurrent in 0..progressMax
    }
}

/**
 * What the platform actually told us about the connected audio accessory.
 *
 * Every field except [linkLabel] is nullable because the Android APIs behind them are optional in
 * practice: A2DP codec and latency are only reported by some stacks and some OEM builds, and battery
 * is only available over Bluetooth LE for accessories that expose it. A null means "the device did
 * not say", never "zero" — the panel renders an em-dash so the user is never shown a fabricated
 * codec name they might act on.
 */
data class AccessoryInfo(
    val deviceName: String? = null,
    val batteryPercent: Int? = null,
    val codec: String? = null,
    val latencyMs: Int? = null,
    val linkLabel: String? = null
)

data class IslandPresentation(
    val displayState: IslandDisplayState = IslandDisplayState.COMPACT,
    val primaryActivity: IslandActivity? = null,
    val secondaryActivity: IslandActivity? = null,
    val allActiveActivities: List<IslandActivity> = emptyList(),
    val showQuickActions: Boolean = false,
    val edgeGlowTriggerToken: Long = 0L,
    val arrivalToken: Long = 0L,
    val collapseToken: Long = 0L,
    val activeNotificationIndex: Int = 0,
    val totalNotificationCount: Int = 0,
    val lastOtpCode: String? = null,
    val lastOtpKey: String? = null,
    val nextExpiryElapsedMs: Long? = null,
    val isTestModeActive: Boolean = false,
    // True for the glanceable, non-interactive medium card; expanded remains the full panel.
    val isMediumCard: Boolean = false
)

data class NotificationHistoryItem(
    val id: String,
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val title: String?,
    val body: String?,
    val otpCode: String? = null,
    val timestampMs: Long,
    val wasRedacted: Boolean,
    val canOpen: Boolean = false
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isMediaCapable: Boolean = false,
    val isSystemApp: Boolean = false
)

data class PermissionSnapshot(
    val overlayGranted: Boolean = false,
    val accessibilityOverlayEnabled: Boolean = false,
    val accessibilityOverlayConnected: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val notificationListenerConnected: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val postNotificationsRequired: Boolean = false,
    val bluetoothConnectGranted: Boolean = false,
    val bluetoothConnectSupported: Boolean = false,
    val readPhoneStateGranted: Boolean = false,
    val answerPhoneCallsGranted: Boolean = false,
    val ignoringBatteryOptimizations: Boolean = false,
    val manufacturer: String = "",
    val model: String = "",
    val sdkInt: Int = 29,
    val isRestrictedOem: Boolean = false
) {
    val anyOverlayReady: Boolean
        get() = accessibilityOverlayEnabled || overlayGranted

    val coreReady: Boolean
        get() = anyOverlayReady && notificationListenerEnabled

    val fullProReady: Boolean
        get() = accessibilityOverlayEnabled && notificationListenerEnabled
}

enum class DiagnosticSeverity {
    INFO,
    WARNING,
    ERROR
}

data class DiagnosticEvent(
    val id: Long,
    val timestampMs: Long,
    val subsystem: String,
    val severity: DiagnosticSeverity,
    val messageEn: String,
    val messageFa: String
)

data class ServiceHealthSnapshot(
    val overlayServiceRunning: Boolean = false,
    val overlayWindowAttached: Boolean = false,
    val superOverlayConnected: Boolean = false,
    val activeOverlayEngine: String = "STANDBY",
    val statusBarHeightPx: Int = 0,
    val crossWindowBlurSupported: Boolean = false,
    val renderEffectSupported: Boolean = false,
    val agslShaderSupported: Boolean = false,
    val notificationListenerBound: Boolean = false,
    val mediaMonitorActive: Boolean = false,
    val activeMediaSessionCount: Int = 0,
    val notificationMediaTokenCount: Int = 0,
    val audioHardwareActive: Boolean = false,
    val batteryReceiverRegistered: Boolean = false,
    val screenInteractive: Boolean = true,
    val systemBatterySaverOn: Boolean = false,
    val isLowRamDevice: Boolean = false,
    val artworkCacheBytes: Int = 0,
    val artworkCacheCount: Int = 0,
    val cutoutDetected: Boolean = false,
    val cutoutCenterXPx: Int = 0,
    val cutoutTopHeightPx: Int = 0,
    val cutoutWidthPx: Int = 0
)

data class QuickActionState(
    val flashlightAvailable: Boolean = false,
    val flashlightOn: Boolean = false,
    val ringerMode: Int = 2, // 0=silent, 1=vibrate, 2=normal
    val ringerModeLabelEn: String = "Ring",
    val ringerModeLabelFa: String = "صدادار",
    val focusModeOn: Boolean = false,
    val timerActive: Boolean = false,
    val superActionsAvailable: Boolean = false
)
