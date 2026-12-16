package com.dynova.domain.model

import com.dynova.domain.engine.MusicLoudness

enum class DynovaThemeMode {
    OBSIDIAN_CHROME,
    CRYSTAL_WHITE,
    PRISMATIC_MONO,
    NOIR_GLASS,

    // Expressive themes. The four above are all greyscale by design — that is the house
    // style, and it is also the only thing the product could ever be. These are the rest of
    // the range: a coal fire, cold daylight, pale rose, and deep saturated blue. Each is a
    // complete colour set rather than a tint, and each is audited for contrast rather than
    // eyeballed; see ExpressiveThemes and ContrastAudit.
    EMBER,
    GLACIER,
    SAKURA,
    COBALT
}

/**
 * Whether a theme is light or dark, which decides shadow direction and status-bar icons.
 *
 * Derived from the theme rather than stored beside it: a theme whose background is pale
 * cannot be dark, so keeping the two facts separate is how they end up contradicting.
 */
enum class ThemeFamily {
    LIGHT,
    DARK
}

enum class AppLanguage(val tag: String) {
    PERSIAN("fa"),
    ENGLISH("en"),
    SYSTEM("system")
}

/**
 * Multi-Engine Window Layer Orchestration:
 * - HYBRID_AUTO: Promotes to SUPER_STATUS_BAR (TYPE_ACCESSIBILITY_OVERLAY, AOSP Z-layer 31, above
 *   Clock/Wi-Fi/Battery & punch-hole) whenever enabled; falls back cleanly to FLOATING_SAFE docked
 *   4dp below the status bar so the capsule never slips under system icons.
 * - SUPER_STATUS_BAR: Dedicated above-status-bar hardware-fused engine (privacy-locked).
 * - FLOATING_SAFE: Standard SYSTEM_ALERT_WINDOW engine with automatic status-bar collision guard.
 */
enum class OverlayEngineMode {
    HYBRID_AUTO,
    SUPER_STATUS_BAR,
    FLOATING_SAFE
}

enum class StatusBarPlacement {
    COVER_STATUS_BAR,
    BELOW_STATUS_BAR
}

enum class PrivacyMode {
    OFF,
    LOCKSCREEN_ONLY,
    ALWAYS_HIDE_CONTENT
}

enum class NotificationFilterMode {
    ALL_EXCEPT_EXCLUDED,
    ALLOWED_ONLY
}

enum class MultiIslandStyle {
    SPLIT_CAPSULE,
    SMART_CYCLE
}

enum class GestureSensitivity(val swipeThresholdDp: Float, val longPressTimeoutMs: Long) {
    LOW(swipeThresholdDp = 46f, longPressTimeoutMs = 540L),
    NORMAL(swipeThresholdDp = 30f, longPressTimeoutMs = 400L),
    HIGH(swipeThresholdDp = 18f, longPressTimeoutMs = 300L)
}

enum class AnimationSpeedPreset(val multiplier: Float) {
    CINEMATIC(1.22f),
    BALANCED(1.0f),
    SNAPPY(0.76f)
}

/**
 * Studio-grade music visualizer & concert choreography styles (v5.0):
 * - HARMONIC_BARS: 7-band album-triad gradient spectrum with luminous floating peak-hold pearls.
 * - LIQUID_WAVE: Three phase-shifted Siri/Apple-Music cubic-Bézier neon ribbon waves.
 * - ORBITAL_RING: 24-ray circular frequency halo pulsing rhythmically with kick & snare energy.
 * - DOT_MATRIX: Precision quantized micro-LED spectrum columns with hot highlight peaks.
 * - VINYL_STUDIO: Rotating micro-grooved dark vinyl disc with anisotropic sheen & harmonic bars.
 */
enum class MusicVisualizerStyle {
    HARMONIC_BARS,
    LIQUID_WAVE,
    ORBITAL_RING,
    DOT_MATRIX,
    VINYL_STUDIO
}

/**
 * AGSL GPU + SweepGradient perimeter light-dance modes around the Dynamic Island rim (v5.0):
 * - AURORA_FLOW: Dual counter-rotating Siri/Aurora multi-color rim glow synced to album triad & beat.
 * - BEAT_PULSE: Symmetric left/right bass-reactive concert wing flares pulsing with track rhythm.
 * - PRISM_SWEEP: Luminous diamond comet ribbon gliding continuously around the capsule contour.
 * - OFF: Subtle classic optical rim only.
 */
enum class EdgeLightShowMode {
    AURORA_FLOW,
    BEAT_PULSE,
    PRISM_SWEEP,
    VELVET_GLOW,
    TWIN_COMETS,
    OFF
}

/**
 * Choreographed notification/alert arrival & suction-collapse styles (v5.0):
 * - LIQUID_BLOOM: Apple-grade droplet stretch + dual rim comet + top-center optical blur unfurl.
 * - ELASTIC_POP: Playful high-energy spring bounce + concentric avatar pulse ring + bell swing.
 * - SILK_GLIDE: Ultra-refined calm fade & micro-lift with subtle crown shimmer.
 */
enum class NotificationEntryStyle {
    LIQUID_BLOOM,
    ELASTIC_POP,
    SILK_GLIDE
}

enum class GestureAction {
    EXPAND_OR_COLLAPSE,
    OPEN_INTERACTIVE,
    OPEN_SOURCE_APP,
    MEDIA_PLAY_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    SWITCH_ACTIVITY,
    SHOW_QUICK_ACTIONS,
    EXPAND_NOTIFICATIONS,
    DISMISS_OR_COLLAPSE,
    HIDE_TEMPORARILY,
    NONE
}

enum class PriorityCategory {
    CALL,
    FINISHING_TIMER,
    MUSIC,
    RUNNING_TIMER,
    CONNECTIVITY,
    BATTERY,
    NOTIFICATION
}

enum class QuickActionType {
    FLASHLIGHT,
    TIMER_5_MIN,
    RINGER_STATUS,
    AUDIO_OUTPUT,
    LOCK_SCREEN,
    SCREENSHOT,
    FOCUS_MODE,
    OPEN_PLAYER,
    HIDE_ISLAND
}

enum class PerAppBehavior {
    STANDARD,
    COMPACT_ONLY,
    PRIORITY_BOOST,
    MUTED
}

data class PerAppRule(
    val packageName: String,
    val behavior: PerAppBehavior = PerAppBehavior.STANDARD,
    val hideContent: Boolean = false
)

enum class ActivityVisualCategory { MUSIC, CALL, NOTIFICATION, BATTERY, TIMER, CONNECTIVITY, VOLUME, DND, RINGER, FLASHLIGHT }
enum class ActivityAccent { AUTO, OCEAN, VIOLET, SUNSET, EMERALD }
enum class IslandVisualSize { SMALL, MEDIUM, LARGE }
enum class IslandMotionStyle { SOFT, FLUID, EXPRESSIVE }
data class ActivityVisualProfile(
    val lightEnabled: Boolean = true,
    val motionEnabled: Boolean = true,
    val lightMode: EdgeLightShowMode = EdgeLightShowMode.AURORA_FLOW,
    val intensity: Float = 0.72f,
    val accent: ActivityAccent = ActivityAccent.AUTO,
    val openMotion: IslandMotionStyle = IslandMotionStyle.FLUID,
    val closeMotion: IslandMotionStyle = IslandMotionStyle.SOFT
)

fun IslandActivity.visualCategory(): ActivityVisualCategory = when (this) {
    is IslandActivity.Music -> ActivityVisualCategory.MUSIC
    is IslandActivity.Call -> ActivityVisualCategory.CALL
    is IslandActivity.Notification -> ActivityVisualCategory.NOTIFICATION
    is IslandActivity.Battery -> ActivityVisualCategory.BATTERY
    is IslandActivity.Timer -> ActivityVisualCategory.TIMER
    is IslandActivity.Connectivity -> when (kind) {
        ConnectivityEventKind.VOLUME_CHANGED -> ActivityVisualCategory.VOLUME
        ConnectivityEventKind.DND_ON, ConnectivityEventKind.DND_OFF -> ActivityVisualCategory.DND
        ConnectivityEventKind.RINGER_SILENT, ConnectivityEventKind.RINGER_VIBRATE, ConnectivityEventKind.RINGER_NORMAL -> ActivityVisualCategory.RINGER
        ConnectivityEventKind.FLASHLIGHT_ON, ConnectivityEventKind.FLASHLIGHT_OFF -> ActivityVisualCategory.FLASHLIGHT
        ConnectivityEventKind.CHARGER_CONNECTED, ConnectivityEventKind.CHARGER_DISCONNECTED -> ActivityVisualCategory.BATTERY
        else -> ActivityVisualCategory.CONNECTIVITY
    }
}

/** Independent opt-in mode; absence from older preference files keeps the legacy island. */
data class TitaniumIslandSettings(
    val enabled: Boolean = false,
    val widthDp: Int = 228,
    val heightDp: Int = 36,
    val panelWidthFraction: Float = 0.90f,
    val offsetXDp: Int = 0,
    val offsetYDp: Int = 0,
    val edgeIntensity: Float = 0.38f,
    val themeMode: DynovaThemeMode = DynovaThemeMode.NOIR_GLASS,
    val glassOpacity: Float = 0.96f,
    val visualizerEnabled: Boolean = true,
    val colorfulEffects: Boolean = false,
    val musicAuroraBackdrop: Boolean = false,
    val edgeLightMode: EdgeLightShowMode = EdgeLightShowMode.AURORA_FLOW,
    val visualizerStyle: MusicVisualizerStyle = MusicVisualizerStyle.HARMONIC_BARS,
    val notificationMotion: NotificationEntryStyle = NotificationEntryStyle.SILK_GLIDE,
    val useActivityMotion: Boolean = true,
    val reducedMotion: Boolean = false,
    val hideInPortrait: Boolean = true, // retained for backward-compatible preference import; no longer applied
    val hideInLandscape: Boolean = true,
    val tapCyclesSizes: Boolean = false, // kept for migration; Titanium now opens the context panel directly
    val movieDurationMinutes: Int = 60,
    val movieUntilEpochMs: Long = 0L, // 0 = off, -1 = until manually ended, >0 = wall-clock deadline
    val lightingEnabled: Boolean = false,
    val smallLight: Boolean = true,
    val mediumLight: Boolean = true,
    val largeLight: Boolean = true,
    val smallMotion: Boolean = true,
    val mediumMotion: Boolean = true,
    val largeMotion: Boolean = true,
    val music: Boolean = true,
    val calls: Boolean = true,
    val notifications: Boolean = true,
    val timer: Boolean = true,
    val stopwatch: Boolean = true,
    val battery: Boolean = true,
    val connectivity: Boolean = true,
    val privacy: PrivacyMode = PrivacyMode.LOCKSCREEN_ONLY,
    val autoCollapseSeconds: Int = 8,
    val multiIslandEnabled: Boolean = true,
    val multiIslandStyle: MultiIslandStyle = MultiIslandStyle.SMART_CYCLE,
    val priorityOrder: List<PriorityCategory> = defaultTitaniumPriorityOrder(),
    val dndAlertsEnabled: Boolean = true,
    val ringerAlertsEnabled: Boolean = true,
    val flashlightActivityEnabled: Boolean = true,
    val longPress: GestureAction = GestureAction.OPEN_INTERACTIVE,
    val swipeLeft: GestureAction = GestureAction.SWITCH_ACTIVITY,
    val swipeRight: GestureAction = GestureAction.SWITCH_ACTIVITY,
    val swipeUp: GestureAction = GestureAction.DISMISS_OR_COLLAPSE
) {
    companion object {
        fun defaultTitaniumPriorityOrder() = listOf(PriorityCategory.CALL, PriorityCategory.FINISHING_TIMER,
            PriorityCategory.NOTIFICATION, PriorityCategory.MUSIC, PriorityCategory.RUNNING_TIMER,
            PriorityCategory.BATTERY, PriorityCategory.CONNECTIVITY)
    }
    fun sanitized() = copy(priorityOrder = priorityOrder.distinct().filter { it in defaultTitaniumPriorityOrder() }.let { order ->
        order + defaultTitaniumPriorityOrder().filterNot { it in order }
    }, widthDp = widthDp.coerceIn(132, 300), heightDp = heightDp.coerceIn(28, 56),
        panelWidthFraction = (if (panelWidthFraction.isFinite()) panelWidthFraction else 0.90f).coerceIn(0.80f, 0.98f),
        offsetXDp = offsetXDp.coerceIn(-140, 140), offsetYDp = offsetYDp.coerceIn(-32, 120),
        edgeIntensity = (if (edgeIntensity.isFinite()) edgeIntensity else 0.38f).coerceIn(0f, 1f),
        glassOpacity = (if (glassOpacity.isFinite()) glassOpacity else 0.96f).coerceIn(0.85f, 0.99f),
        autoCollapseSeconds = if (autoCollapseSeconds <= 0) 0 else autoCollapseSeconds.coerceIn(4, 20),
        movieDurationMinutes = movieDurationMinutes.coerceIn(0, 1439),
        movieUntilEpochMs = movieUntilEpochMs.coerceAtLeast(-1L))
}

/** Hides the Titanium overlay only. Does not stop calls, media or system notifications. */
fun TitaniumIslandSettings.movieModeActive(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
    enabled && (movieUntilEpochMs == -1L || movieUntilEpochMs > nowEpochMs)

/** Optional Titanium-inspired additions to the original island; old behavior stays default. */
data class LegacyIslandAdditions(
    val compactMusicPanel: Boolean = false,
    val directActivityPanel: Boolean = false,
    val movieButtonInPanel: Boolean = false,
    val metallicRim: Boolean = false,
    val rimIntensity: Float = 0.38f,
    val notificationAppIcon: Boolean = false,
    val fullNotificationBody: Boolean = false,
    val smallLight: Boolean = true,
    val mediumLight: Boolean = true,
    val largeLight: Boolean = true,
    val smallMotion: Boolean = true,
    val mediumMotion: Boolean = true,
    val largeMotion: Boolean = true,
    val countdownEnabled: Boolean = true,
    val stopwatchEnabled: Boolean = true,
    val movieDurationMinutes: Int = 60,
    val movieUntilEpochMs: Long = 0L
) {
    fun sanitized() = copy(rimIntensity = (if (rimIntensity.isFinite()) rimIntensity else 0.38f).coerceIn(0f, 1f),
        movieDurationMinutes = movieDurationMinutes.coerceIn(0, 1439),
        movieUntilEpochMs = movieUntilEpochMs.coerceAtLeast(-1L))
}

data class DynovaSettings(
    val lunaVisible: Boolean = true,
    val lunaMotion: Boolean = true,
    val lunaScene: Int = 0,
    val titanium: TitaniumIslandSettings = TitaniumIslandSettings(),
    val legacyAdditions: LegacyIslandAdditions = LegacyIslandAdditions(),
    // Master & Multi-Engine Overlay Architecture (v6.0 True Auto-Hide & Smart Auto-Collapse Standards)
    val islandEnabled: Boolean = true,
    val temporarilyHidden: Boolean = false,
    val overlayEngineMode: OverlayEngineMode = OverlayEngineMode.HYBRID_AUTO,
    val statusBarPlacement: StatusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR,
    val autoHideWhenIdle: Boolean = true,      // Standard Android behavior: auto-closes to 0% CPU/GPU when idle!
    val showClockWhenIdle: Boolean = false,
    val autoCollapseExpandedSeconds: Int = 8,  // Auto-tucks untouched expanded card (0=Off, 5..15s)
    val companionEnabled: Boolean = true,
    val companionStageFx: Boolean = true,
    val companionIntensity: Float = 1f,
    val companionHeadsetEnabled: Boolean = true,
    val companionBeatGlowEnabled: Boolean = true,
    // 0: companion, 1: visualizer, 2: artwork
    val musicWingMode: Int = 0,
    /**
     * Wing mode for the compact capsule while music is playing.
     *
     * Distinct from [musicWingMode], which controls the *expanded* music panel. The preview has both
     * controls (MusicWingModeSwitch in the panel, MusicWingModeChip on the capsule) and they are
     * independent, so sharing one field would make one silently overwrite the other.
     */
    val capsuleWingMode: Int = 0,
    /**
     * Duet partner on the companion stage — the preview's `shigureDuetEnabled` (default true).
     *
     * The preview's guest frames (`assets/shigure/shigure_sheet_*.webp`) are not in this repository,
     * so the partner is an original pixel sprite drawn at the preview's duet geometry and lit by the
     * same shared key light ([com.dynova.domain.engine.DuetLayout]).
     */
    val shigureDuetEnabled: Boolean = true,
    val musicEqEnabled: Boolean = true,
    val musicEqGains: List<Double> = List(6) { 0.0 },
    val musicSpatialEnabled: Boolean = true,
    val musicSpatialDistance: Float = 0f,
    val musicSpatialPan: Float = 0f,
    val musicLoudnessNormalize: Boolean = true,
    val musicLoudnessTarget: MusicLoudness.Target = MusicLoudness.Target.STREAMING,
    val pausedMusicTimeoutSeconds: Int = 45,   // Auto-hides paused music session after 45s (0=Never, 15..300s)
    // TrackScore: metadata-first grid flags. Android does not analyse other apps' PCM, so these
    // gate what the grid/haptics use; latency trim IS applied to the haptic clock.
    val trackScoreEnabled: Boolean = true,
    val trackScoreAutoCue: Boolean = false,
    val trackScoreAutoAnalyze: Boolean = false,
    val trackScoreAutoBeat: Boolean = false,
    // 0: off, 1: beat, 2: bar
    val trackScoreQuantizeMode: Int = 1,
    val trackScoreLatencyTrimMs: Int = 0,

    // Theme & Localization
    val themeMode: DynovaThemeMode = DynovaThemeMode.NOIR_GLASS,
    val language: AppLanguage = AppLanguage.PERSIAN,

    // Hardware OLED Fusion & AGSL Liquid Glass Optics (v4.0)
    val pureOledBlackCapsule: Boolean = true,  // True #000000 capsule core so camera cutout disappears seamlessly
    val agslLiquidShaderEnabled: Boolean = true, // Android 13+ AGSL Fresnel rim lens + smooth-min metaball split
    val glassOpacity: Float = 0.94f,           // 0.85f..0.99f
    val glassBlurRadiusDp: Float = 32f,        // 0f..48f (in-app RenderEffect blur only; never blurs phone screen)
    val specularIntensity: Float = 0.30f,      // 0.12f..0.46f
    val grainIntensity: Float = 0.018f,        // 0.00f..0.05f
    val refractionIntensity: Float = 0.72f,    // 0.0f..1.0f
    val adaptiveGlassAutoScale: Boolean = true,

    // Hardware-Calibrated Island Geometry (modeled on iPhone 16 Pro 122x36 resting / 204x36 active)
    val compactHeightDp: Int = 44,             // 28..64 dp — 44 matches the preview's 199x44 capsule
    val compactWidthDp: Int = 199,             // 132..360 dp — preview capsule width
    val idleWidthDp: Int = 122,                // 72..260 dp — sleek resting hardware capsule
    val cutoutSafeGapDp: Int = 30,             // 0..72 dp — center camera hole protection gap between wings
    val compactWidthScale: Float = 1.0f,       // 0.80f..1.50f
    val expandedWidthFraction: Float = 0.94f,  // 0.80f..0.98f of screen width
    val expandedMinHeightDp: Int = 188,        // 148..288 dp
    val offsetXDp: Int = 0,                    // -140..140 dp
    val offsetYDp: Int = 0,                    // -32..120 dp
    val autoDetectCutout: Boolean = true,
    val allowDragToMove: Boolean = false,      // Calibration unlock mode; off by default so swipes never knock pill
    val alwaysCompact: Boolean = false,
    val supportLandscape: Boolean = true,

    // Motion, Haptics & Visual Effects (v6.0 Zero-Jank 120Hz Tuned Defaults)
    val animationSpeed: AnimationSpeedPreset = AnimationSpeedPreset.BALANCED,
    val ambientLightSweep: Boolean = false,    // Disabled at rest for 0% idle GPU drain
    val edgeGlowEnabled: Boolean = true,
    // A static colour identity for activity panels, independent of animated light effects.
    val activityColorsEnabled: Boolean = true,
    val activityVisualProfiles: Map<ActivityVisualCategory, ActivityVisualProfile> = emptyMap(),
    // New per-activity setting; historical per-size maps remain untouched for migration/rollback.
    val unifiedActivityVisualProfiles: Map<ActivityVisualCategory, ActivityVisualProfile> = emptyMap(),
    val sizedActivityVisualProfiles: Map<ActivityVisualCategory, Map<IslandVisualSize, ActivityVisualProfile>> = emptyMap(),
    val hapticsEnabled: Boolean = true,
    // One click per real music transport action (previous / next / play-pause). Not beat-synced:
    // the app performs no audio analysis, so it never pretends to feel the music.
    val hapticMusicEnabled: Boolean = true,
    /** Haptic strength multiplier for the music pulse; 0.2..2.0, matches the preview's slider. */
    val hapticIntensity: Float = 1f,
    val batterySaverMode: Boolean = false,
    val autoRespectSystemBatterySaver: Boolean = true,

    // Gestures
    val gestureSensitivity: GestureSensitivity = GestureSensitivity.NORMAL,
    val shortTapAction: GestureAction = GestureAction.EXPAND_OR_COLLAPSE,
    val longPressAction: GestureAction = GestureAction.OPEN_INTERACTIVE,
    val swipeLeftAction: GestureAction = GestureAction.MEDIA_NEXT,
    val swipeRightAction: GestureAction = GestureAction.MEDIA_PREVIOUS,
    val swipeUpAction: GestureAction = GestureAction.DISMISS_OR_COLLAPSE,

    // Triple-Engine Music Coordinator + Concert Light-Show & Visualizer Studio (v5.0)
    val musicEnabled: Boolean = true,
    val musicPriorityBoost: Boolean = false,
    val notificationMediaFallbackEnabled: Boolean = true,
    val audioHardwareGuardEnabled: Boolean = true,
    val adaptiveAlbumAccent: Boolean = true,   // Extracts 3-color album triad for light show, waveform & aurora
    val musicVisualizerStyle: MusicVisualizerStyle = MusicVisualizerStyle.HARMONIC_BARS,
    val edgeLightShowMode: EdgeLightShowMode = EdgeLightShowMode.AURORA_FLOW,
    val lightShowIntensity: Float = 0.72f,     // 0.20f..1.00f — refined optical perimeter glow strength
    val musicAuroraBackdrop: Boolean = true,   // Fluid 3-color album aurora behind expanded music player
    val preferredPlayerPackage: String = "",
    val showAlbumArtwork: Boolean = true,
    val showAlbumName: Boolean = true,
    val showPlayerBadge: Boolean = true,
    val rotateArtworkSubtly: Boolean = false,
    val waveformEnabled: Boolean = true,
    val headphoneAnimationEnabled: Boolean = true,
    val sessionSwitchHysteresisMs: Long = 2500L,

    // Pro Notifications, Choreographed Arrival/Exit, Smart Replies, OTP Copy & Privacy (v5.0)
    val notificationsEnabled: Boolean = true,
    val inlineReplyEnabled: Boolean = true,
    val smartReplyChipsEnabled: Boolean = true,
    val otpQuickCopyEnabled: Boolean = true,
    val notificationEntryStyle: NotificationEntryStyle = NotificationEntryStyle.LIQUID_BLOOM,
    val notificationLightSweepEnabled: Boolean = true,
    val notificationCountdownArc: Boolean = true,
    val notificationDurationSeconds: Int = 6,  // 3..12 seconds alert popup duration
    val autoExpandIncomingCall: Boolean = true,
    val privacyMode: PrivacyMode = PrivacyMode.LOCKSCREEN_ONLY,
    val focusModeEnabled: Boolean = false,
    val scheduledFocusEnabled: Boolean = false,
    val scheduledFocusStartHour: Int = 22,
    val scheduledFocusStartMinute: Int = 0,
    val scheduledFocusEndHour: Int = 7,
    val scheduledFocusEndMinute: Int = 0,
    val scheduledFocusDaysMask: Int = 0x7f,
    val notificationHistoryEnabled: Boolean = true,
    val filterMode: NotificationFilterMode = NotificationFilterMode.ALL_EXCEPT_EXCLUDED,
    val excludedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
    val perAppRules: Map<String, PerAppRule> = emptyMap(),

    // Live System Activities & Priority (v5.0)
    val callsEnabled: Boolean = true,
    val batteryAlertsEnabled: Boolean = true,
    val timerEnabled: Boolean = true,
    val connectivityAlertsEnabled: Boolean = true,
    val ringerAlertsEnabled: Boolean = true,
    val volumeHudEnabled: Boolean = false,     // Opt-in so it never collides with system volume bar by default
    val dndAlertsEnabled: Boolean = true,
    val flashlightActivityEnabled: Boolean = true,
    val multiIslandEnabled: Boolean = true,
    val multiIslandStyle: MultiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE,
    val priorityOrder: List<PriorityCategory> = defaultPriorityOrder(),
    val quickActions: List<QuickActionType> = defaultQuickActions()
) {
    companion object {
        fun defaultPriorityOrder(): List<PriorityCategory> = listOf(
            PriorityCategory.CALL,
            PriorityCategory.FINISHING_TIMER,
            PriorityCategory.MUSIC,
            PriorityCategory.RUNNING_TIMER,
            PriorityCategory.CONNECTIVITY,
            PriorityCategory.BATTERY,
            PriorityCategory.NOTIFICATION
        )

        fun defaultQuickActions(): List<QuickActionType> = listOf(
            QuickActionType.FLASHLIGHT,
            QuickActionType.RINGER_STATUS,
            QuickActionType.AUDIO_OUTPUT,
            QuickActionType.TIMER_5_MIN,
            QuickActionType.LOCK_SCREEN,
            QuickActionType.SCREENSHOT
        )
    }
}

data class DailyStats(
    val epochDay: Long = 0L,
    val activitiesCount: Int = 0,
    val notificationsReceived: Int = 0,
    val tracksPlayed: Int = 0,
    val timersCompleted: Int = 0
)

/** Sized overrides inherit the 6.0.8 activity profile, preserving previous choices after upgrade. */
/** Movie deadlines are independent for the two modes and do not stop system calls or alerts. */
fun DynovaSettings.activeMovieDurationMinutes(): Int = if (titanium.enabled)
    titanium.sanitized().movieDurationMinutes else legacyAdditions.sanitized().movieDurationMinutes

fun DynovaSettings.isTimerModeEnabled(mode: TimerMode): Boolean = if (titanium.enabled) {
    when (mode) { TimerMode.COUNTDOWN -> titanium.timer; TimerMode.STOPWATCH -> titanium.stopwatch }
} else timerEnabled && when (mode) {
    TimerMode.COUNTDOWN -> legacyAdditions.countdownEnabled
    TimerMode.STOPWATCH -> legacyAdditions.stopwatchEnabled
}

fun DynovaSettings.movieModeActive(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
    val deadline = if (titanium.enabled) titanium.movieUntilEpochMs else legacyAdditions.movieUntilEpochMs
    return deadline == -1L || deadline > nowEpochMs
}

/** The stored shared choice, before either mode's global light/motion gates are applied. */
fun DynovaSettings.baseActivityProfileFor(category: ActivityVisualCategory, size: IslandVisualSize): ActivityVisualProfile =
    unifiedActivityVisualProfiles[category]
        ?: sizedActivityVisualProfiles[category]?.get(IslandVisualSize.LARGE)
        ?: sizedActivityVisualProfiles[category]?.get(IslandVisualSize.SMALL)
        ?: sizedActivityVisualProfiles[category]?.get(IslandVisualSize.MEDIUM)
        ?: activityVisualProfiles[category]
        ?: ActivityVisualProfile(
            lightMode = if (titanium.enabled) titanium.edgeLightMode else edgeLightShowMode,
            intensity = lightShowIntensity,
            openMotion = when (category) {
                ActivityVisualCategory.BATTERY, ActivityVisualCategory.FLASHLIGHT -> IslandMotionStyle.EXPRESSIVE
                ActivityVisualCategory.CALL, ActivityVisualCategory.NOTIFICATION, ActivityVisualCategory.DND, ActivityVisualCategory.RINGER -> IslandMotionStyle.SOFT
                else -> IslandMotionStyle.FLUID
            }
        )

fun DynovaSettings.profileFor(category: ActivityVisualCategory, size: IslandVisualSize): ActivityVisualProfile {
    val individual = baseActivityProfileFor(category, size)
    if (!titanium.enabled) {
        val light = when (size) {
            IslandVisualSize.SMALL -> legacyAdditions.smallLight
            IslandVisualSize.MEDIUM -> legacyAdditions.mediumLight
            IslandVisualSize.LARGE -> legacyAdditions.largeLight
        }
        val motion = when (size) {
            IslandVisualSize.SMALL -> legacyAdditions.smallMotion
            IslandVisualSize.MEDIUM -> legacyAdditions.mediumMotion
            IslandVisualSize.LARGE -> legacyAdditions.largeMotion
        }
        return individual.copy(lightEnabled = individual.lightEnabled && light, motionEnabled = individual.motionEnabled && motion)
    }
    val sizeLight = when (size) {
        IslandVisualSize.SMALL -> titanium.smallLight
        IslandVisualSize.MEDIUM -> titanium.mediumLight
        IslandVisualSize.LARGE -> titanium.largeLight
    }
    val sizeMotion = when (size) {
        IslandVisualSize.SMALL -> titanium.smallMotion
        IslandVisualSize.MEDIUM -> titanium.mediumMotion
        IslandVisualSize.LARGE -> titanium.largeMotion
    }
    return individual.copy(lightEnabled = individual.lightEnabled && titanium.lightingEnabled && sizeLight,
        lightMode = if (unifiedActivityVisualProfiles.containsKey(category) || sizedActivityVisualProfiles.containsKey(category) || activityVisualProfiles.containsKey(category)) individual.lightMode else titanium.edgeLightMode,
        motionEnabled = individual.motionEnabled && sizeMotion)
}

fun IslandPresentation.visualSize(): IslandVisualSize = when {
    displayState == IslandDisplayState.EXPANDED || displayState == IslandDisplayState.INTERACTIVE -> IslandVisualSize.LARGE
    isMediumCard -> IslandVisualSize.MEDIUM
    else -> IslandVisualSize.SMALL
}

/** Transient renderer/arbitrator view. Never persist this projection as legacy settings. */
fun DynovaSettings.forIslandRendering(): DynovaSettings {
    val t = titanium.sanitized()
    if (!t.enabled) return copy(alwaysCompact = false)
    return copy(
        themeMode = t.themeMode, pureOledBlackCapsule = t.themeMode == DynovaThemeMode.NOIR_GLASS,
        compactWidthDp = t.widthDp, compactHeightDp = t.heightDp, compactWidthScale = 1f,
        expandedWidthFraction = t.panelWidthFraction, offsetXDp = t.offsetXDp, offsetYDp = t.offsetYDp,
        glassOpacity = t.glassOpacity, specularIntensity = (0.12f + t.edgeIntensity * 0.20f),
        edgeGlowEnabled = t.lightingEnabled, ambientLightSweep = false, musicAuroraBackdrop = t.musicAuroraBackdrop,
        waveformEnabled = t.visualizerEnabled, adaptiveAlbumAccent = t.colorfulEffects,
        musicVisualizerStyle = t.visualizerStyle, edgeLightShowMode = t.edgeLightMode,
        notificationEntryStyle = t.notificationMotion,
        batterySaverMode = batterySaverMode || t.reducedMotion,
        musicEnabled = t.music, callsEnabled = t.calls, notificationsEnabled = t.notifications,
        timerEnabled = t.timer || t.stopwatch, batteryAlertsEnabled = t.battery,
        connectivityAlertsEnabled = t.connectivity, ringerAlertsEnabled = t.connectivity && t.ringerAlertsEnabled,
        volumeHudEnabled = t.connectivity && volumeHudEnabled, allowDragToMove = false,
        dndAlertsEnabled = t.connectivity && t.dndAlertsEnabled, flashlightActivityEnabled = t.connectivity && t.flashlightActivityEnabled,
        privacyMode = t.privacy, autoCollapseExpandedSeconds = t.autoCollapseSeconds,
        autoExpandIncomingCall = true,
        longPressAction = t.longPress, swipeLeftAction = t.swipeLeft, swipeRightAction = t.swipeRight, swipeUpAction = t.swipeUp,
        alwaysCompact = false, supportLandscape = true, multiIslandEnabled = t.multiIslandEnabled, multiIslandStyle = t.multiIslandStyle,
        priorityOrder = t.priorityOrder
    )
}

/** Day values use Calendar.SUNDAY..SATURDAY; overnight end belongs to the previous start day. */
fun DynovaSettings.scheduledFocusActiveAt(day: Int, minuteOfDay: Int): Boolean {
    if (!scheduledFocusEnabled || day !in 1..7 || minuteOfDay !in 0..1439) return false
    val start = scheduledFocusStartHour.coerceIn(0, 23) * 60 + scheduledFocusStartMinute.coerceIn(0, 59)
    val end = scheduledFocusEndHour.coerceIn(0, 23) * 60 + scheduledFocusEndMinute.coerceIn(0, 59)
    fun selected(d: Int) = scheduledFocusDaysMask and (1 shl (d - 1)) != 0
    val previousDay = if (day == 1) 7 else day - 1
    return when {
        start == end -> false
        start < end -> selected(day) && minuteOfDay >= start && minuteOfDay < end
        else -> (selected(day) && minuteOfDay >= start) || (selected(previousDay) && minuteOfDay < end)
    }
}

fun DynovaSettings.scheduledFocusActiveAtHour(hour: Int): Boolean =
    hour in 0..23 && scheduledFocusActiveAt(java.util.Calendar.SUNDAY, hour * 60)

fun DynovaSettings.focusActiveAt(epochMs: Long): Boolean {
    if (focusModeEnabled) return true
    val local = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
    return scheduledFocusActiveAt(local.get(java.util.Calendar.DAY_OF_WEEK),
        local.get(java.util.Calendar.HOUR_OF_DAY) * 60 + local.get(java.util.Calendar.MINUTE))
}
