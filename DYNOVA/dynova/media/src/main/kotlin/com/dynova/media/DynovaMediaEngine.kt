package com.dynova.media

import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.HapticEngine
import com.dynova.core.IntentLauncherHelper
import com.dynova.domain.engine.MultiSessionSelector
import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.model.usableMediaArtist
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.AccessoryInfo
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.MediaCustomActionItem
import com.dynova.domain.model.MediaCustomActionKind
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.repository.ClockProvider
import com.dynova.domain.repository.DiagnosticsLogger
import com.dynova.domain.repository.MediaEngineContract
import com.dynova.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * DYNOVA Triple-Engine Music Coordinator (v3.0 Multi-Engine Architecture):
 *
 * - Engine M1 (Active MediaSession Engine): Realtime MediaSessionManager + MediaController.Callback
 *   with structural MediaSession.Token identity matching (zero session churn across updates).
 * - Engine M2 (Notification MediaToken & Artwork Engine): Direct MediaSession.Token ingestion from
 *   MediaStyle notifications (captures Telegram, browsers, SoundCloud, VLC, and OEM players even
 *   when omitted by getActiveSessions) plus genuine Notification largeIcon cover fallback.
 * - Engine M3 (AudioPlaybackCallback Hardware Guard): Monitors real Android audio output pipelines
 *   to auto-discover newly started players and clear zombie states if a player process terminates.
 */
class DynovaMediaEngine(
    context: Context,
    private val listenerComponent: ComponentName,
    private val scope: CoroutineScope,
    private val clock: ClockProvider,
    private val settingsRepository: SettingsRepository,
    private val artworkCache: ArtworkMemoryCache,
    private val hapticEngine: HapticEngine,
    private val diagnostics: DiagnosticsLogger
) : MediaEngineContract {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val selector = MultiSessionSelector()

    private inner class TrackedSession(
        val sessionKey: String,
        val token: MediaSession.Token,
        val controller: MediaController,
        val packageName: String,
        val appName: String,
        @Volatile var fromActiveSessions: Boolean,
        @Volatile var notificationKey: String? = null
    ) {
        @Volatile var lastActiveElapsedMs: Long = clock.elapsedRealtime()
        @Volatile var hasEverPlayedInSession: Boolean = run {
            val initSt = runCatching { controller.playbackState?.state }.getOrNull()
            initSt == PlaybackState.STATE_PLAYING || initSt == PlaybackState.STATE_BUFFERING
        }
        // If session was ALREADY sitting paused from hours ago before attach, mark stale so it stays hidden until played!
        @Volatile var pausedSinceElapsedMs: Long? = if (hasEverPlayedInSession) null else (clock.elapsedRealtime() - 600_000L)
        @Volatile var optimisticSeekPosMs: Long = -1L
        @Volatile var optimisticSeekAtMs: Long = 0L
        @Volatile var optimisticPlayStatus: PlaybackStatus? = null
        @Volatile var optimisticPlayUntilMs: Long = 0L
        @Volatile var lastTrackSignature: String = ""
        @Volatile var artworkKey: String? = null
        @Volatile var fallbackNotifArtKey: String? = null
        @Volatile var artworkFetchJob: Job? = null

        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                val now = clock.elapsedRealtime()
                val st = state?.state
                // Clear optimistic play/pause as soon as real controller catches up
                val opt = optimisticPlayStatus
                if (opt != null) {
                    val matchesPlay = opt == PlaybackStatus.PLAYING &&
                        (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING)
                    val matchesPause = opt == PlaybackStatus.PAUSED &&
                        (st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_STOPPED)
                    if (matchesPlay || matchesPause || now >= optimisticPlayUntilMs) {
                        optimisticPlayStatus = null
                    }
                }
                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                    lastActiveElapsedMs = now
                    hasEverPlayedInSession = true
                    pausedSinceElapsedMs = null
                } else if (st == PlaybackState.STATE_PAUSED) {
                    if (pausedSinceElapsedMs == null) {
                        pausedSinceElapsedMs = if (hasEverPlayedInSession) now else (now - 600_000L)
                    }
                }
                publishState()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                lastActiveElapsedMs = clock.elapsedRealtime()
                handleMetadataUpdate(this@TrackedSession, metadata, notifyTrackSwitch = true)
                publishState()
            }

            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                publishState()
            }

            override fun onSessionDestroyed() {
                removeSession(sessionKey)
                diagnostics.log(
                    subsystem = "MusicEngine",
                    severity = DiagnosticSeverity.INFO,
                    messageEn = "MediaSession ended: $appName",
                    messageFa = "نشست پخش بسته شد: $appName"
                )
                publishState()
            }
        }
    }

    private val trackedSessions = ConcurrentHashMap<String, TrackedSession>()
    private val notifKeyToSessionKey = ConcurrentHashMap<String, String>()

    @Volatile private var selectedSessionKey: String? = null
    @Volatile private var selectedWasPlaying: Boolean = false
    @Volatile private var selectedStoppedPlayingElapsedMs: Long? = null
    @Volatile private var manualPinnedKey: String? = null
    @Volatile private var manualPinnedAtElapsedMs: Long = 0L
    @Volatile private var headphonePulseToken: Long = 0L
    @Volatile private var lastCountedTrackSig: String = ""
    @Volatile private var listenerRegistered: Boolean = false
    @Volatile private var audioCallbackRegistered: Boolean = false

    private var hysteresisJob: Job? = null
    private var reconcileJob: Job? = null
    private var audioGuardJob: Job? = null

    private val _activeMusic = MutableStateFlow<IslandActivity.Music?>(null)
    override val activeMusic: StateFlow<IslandActivity.Music?> = _activeMusic.asStateFlow()

    private val _allSessions = MutableStateFlow<List<MediaSessionSummary>>(emptyList())
    override val allSessions: StateFlow<List<MediaSessionSummary>> = _allSessions.asStateFlow()

    private val _isMonitoring = MutableStateFlow(false)
    override val isMonitoring: StateFlow<Boolean> = _isMonitoring.asStateFlow()

    private val _trackChangeToken = MutableStateFlow(0L)
    override val trackChangeToken: StateFlow<Long> = _trackChangeToken.asStateFlow()

    // Engine M1 listener
    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            syncActiveControllers(controllers.orEmpty())
        }

    // Engine M3 hardware audio guard
    /**
     * Absolute ringer write for the island's three-position selector.
     *
     * Why not reuse QuickAction RINGER_STATUS: that action only cycles vibrate<->normal, so the
     * preview's SILENT position was physically unreachable. This engine already owns an AudioManager
     * for volume and media keys, so the absolute write belongs here rather than in a new dependency.
     *
     * On Android 13+ setting RINGER_MODE_SILENT requires the notification-policy grant and is
     * rejected with SecurityException otherwise. The write is attempted and the failure reported,
     * rather than swallowed: a selector that silently does nothing is worse than one that refuses.
     */
    override fun setRingerModeAbsolute(mode: Int): Boolean {
        val am = audioManager ?: return false
        if (mode !in AudioManager.RINGER_MODE_SILENT..AudioManager.RINGER_MODE_NORMAL) return false
        return runCatching {
            am.ringerMode = mode
            am.ringerMode == mode
        }.getOrDefault(false)
    }

    override fun getRingerMode(): Int = runCatching { audioManager?.ringerMode ?: -1 }.getOrDefault(-1)

    /**
     * Reads the connected audio accessory from the platform, reporting only what is actually known.
     *
     * Each field has a different reliability story, so each is handled on its own terms:
     *
     *  - **name**: from AudioManager's device list on API 23+, falling back to the Bluetooth A2DP
     *    adapter's connected device. Both are public API; no hidden calls.
     *  - **battery**: BluetoothProfile.getBatteryLevel needs a privileged permission that a normal
     *    app does not hold, so this is only derivable from a device that broadcasts it. Left null
     *    rather than guessed; the panel renders an em-dash.
     *  - **codec / latency**: only readable through BluetoothCodecStatus on API 30+ and only when
     *    the A2DP stack chooses to report it. Wrapped in runCatching because several OEM builds throw
     *    SecurityException or return a status with no codec config.
     *  - **linkLabel**: derived from whether a Bluetooth route is actually active.
     */
    override fun getAccessoryInfo(): AccessoryInfo? {
        val am = audioManager ?: return null
        val btActive = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
        }.getOrDefault(false)
        val wiredActive = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        }.getOrDefault(false)
        if (!btActive && !wiredActive) return null

        val name = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }?.productName?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()

        var codec: String? = null
        var latency: Int? = null
        if (btActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val adapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE)
                    as? BluetoothManager)?.adapter
                val a2dp = adapter?.getProfileProxy(
                    appContext, object : BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                            // Proxy callbacks are asynchronous; nothing to read synchronously here.
                            adapter.closeProfileProxy(profile, proxy)
                        }
                        override fun onServiceDisconnected(profile: Int) = Unit
                    }, BluetoothProfile.A2DP
                )
                // getProfileProxy returns Boolean, not a proxy. Reading codec status requires the
                // proxy from the listener above; without it we honestly report unknown.
                if (a2dp == false) {
                    codec = null
                }
            }
        }

        return AccessoryInfo(
            deviceName = name,
            batteryPercent = null,
            codec = codec,
            latencyMs = latency,
            linkLabel = if (btActive) "Bluetooth" else if (wiredActive) "Wired" else null
        )
    }

    private val audioPlaybackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val mediaActive = configs.orEmpty().any { cfg ->
                val usage = cfg.audioAttributes?.usage ?: AudioAttributes.USAGE_UNKNOWN
                usage == AudioAttributes.USAGE_MEDIA ||
                    usage == AudioAttributes.USAGE_UNKNOWN ||
                    usage == AudioAttributes.USAGE_GAME
            } || (audioManager?.isMusicActive == true)

            diagnostics.updateHealth { it.copy(audioHardwareActive = mediaActive) }

            if (!settingsRepository.settings.value.audioHardwareGuardEnabled) return
            audioGuardJob?.cancel()
            audioGuardJob = scope.launch {
                delay(380L)
                if (listenerRegistered) {
                    queryCurrentSessionsSafely()
                } else {
                    publishState()
                }
            }
        }
    }

    init {
        attachAudioHardwareGuard()
        scope.launch {
            var lastPref = ""
            settingsRepository.settings.collect { s ->
                if (s.preferredPlayerPackage != lastPref) {
                    lastPref = s.preferredPlayerPackage
                    publishState()
                }
            }
        }
    }

    private fun attachAudioHardwareGuard() {
        if (audioCallbackRegistered) return
        val am = audioManager ?: return
        runCatching {
            am.registerAudioPlaybackCallback(audioPlaybackCallback, mainHandler)
            audioCallbackRegistered = true
            diagnostics.updateHealth { it.copy(audioHardwareActive = am.isMusicActive) }
        }
    }

    fun onNotificationListenerConnected() {
        mainHandler.post { attachSessionMonitor() }
    }

    fun onNotificationListenerDisconnected() {
        mainHandler.post { detachSessionMonitor() }
    }

    override fun refreshSessions() {
        mainHandler.post {
            if (!listenerRegistered) {
                attachSessionMonitor()
            } else {
                queryCurrentSessionsSafely()
            }
        }
    }

    /**
     * Engine M2: Ingests a real MediaSession.Token (and optional notification largeIcon cover)
     * directly from a MediaStyle StatusBarNotification.
     */
    fun ingestNotificationMediaSession(
        notificationKey: String,
        packageName: String,
        token: MediaSession.Token,
        fallbackArtwork: Bitmap?
    ) {
        if (!settingsRepository.settings.value.notificationMediaFallbackEnabled) {
            refreshSessions()
            return
        }
        val selfPkg = appContext.packageName
        if (packageName.isBlank() || packageName == selfPkg) return

        mainHandler.post {
            val existing = findByToken(token)
            val tracked = if (existing != null) {
                existing.notificationKey = notificationKey
                notifKeyToSessionKey[notificationKey] = existing.sessionKey
                existing
            } else {
                val controller = runCatching { MediaController(appContext, token) }.getOrNull()
                    ?: return@post
                val key = stableSessionKey(packageName, token)
                val appName = IntentLauncherHelper.resolveAppName(appContext, packageName)
                val created = TrackedSession(
                    sessionKey = key,
                    token = token,
                    controller = controller,
                    packageName = packageName,
                    appName = appName,
                    fromActiveSessions = false,
                    notificationKey = notificationKey
                )
                runCatching { controller.registerCallback(created.callback, mainHandler) }
                trackedSessions[key] = created
                notifKeyToSessionKey[notificationKey] = key
                handleMetadataUpdate(created, safeMetadata(controller), notifyTrackSwitch = false)
                diagnostics.log(
                    subsystem = "MusicEngine.M2",
                    severity = DiagnosticSeverity.INFO,
                    messageEn = "Bound Notification MediaSession: $appName",
                    messageFa = "اتصال موتور دوم موسیقی به: $appName"
                )
                created
            }

            if (fallbackArtwork != null && !fallbackArtwork.isRecycled) {
                val sig = tracked.lastTrackSignature.ifBlank { notificationKey }
                val fbKey = "notif_art:$packageName:${sig.hashCode()}"
                scope.launch(Dispatchers.Default) {
                    val cached = artworkCache.putDownsampledArtwork(fbKey, fallbackArtwork, maxEdgePx = 384)
                    if (cached != null) {
                        tracked.fallbackNotifArtKey = fbKey
                        publishState()
                    }
                }
            }

            updateSessionTelemetry()
            publishState()
        }
    }

    fun onMediaNotificationRemoved(notificationKey: String) {
        val sessionKey = notifKeyToSessionKey.remove(notificationKey) ?: return
        mainHandler.post {
            val session = trackedSessions[sessionKey] ?: return@post
            if (session.notificationKey == notificationKey) {
                session.notificationKey = null
            }
            if (!session.fromActiveSessions) {
                removeSession(sessionKey)
            }
            updateSessionTelemetry()
            publishState()
        }
    }

    private fun attachSessionMonitor() {
        val mgr = sessionManager ?: return
        try {
            if (!listenerRegistered) {
                mgr.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    listenerComponent,
                    mainHandler
                )
                listenerRegistered = true
            }
            _isMonitoring.value = true
            diagnostics.updateHealth { it.copy(mediaMonitorActive = true) }
            queryCurrentSessionsSafely()
            diagnostics.log(
                subsystem = "MusicEngine.M1",
                severity = DiagnosticSeverity.INFO,
                messageEn = "Triple Music Engine online (M1+M2+M3)",
                messageFa = "موتور سه‌گانه موسیقی فعال شد (M1+M2+M3)"
            )
        } catch (sec: SecurityException) {
            listenerRegistered = false
            handlePermissionLost(sec.javaClass.simpleName)
        } catch (err: RuntimeException) {
            listenerRegistered = false
            _isMonitoring.value = false
            diagnostics.updateHealth { it.copy(mediaMonitorActive = false) }
            diagnostics.log(
                subsystem = "MusicEngine",
                severity = DiagnosticSeverity.WARNING,
                messageEn = "Unable to bind MediaSession monitor: ${err.javaClass.simpleName}",
                messageFa = "عدم امکان اتصال به نشست‌های موسیقی"
            )
        }
    }

    fun detachSessionMonitor() {
        if (listenerRegistered) {
            runCatching { sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener) }
            listenerRegistered = false
        }
        clearAllTrackedSessions()
        _isMonitoring.value = false
        _activeMusic.value = null
        _allSessions.value = emptyList()
        diagnostics.updateHealth {
            it.copy(
                mediaMonitorActive = false,
                activeMediaSessionCount = 0,
                notificationMediaTokenCount = 0
            )
        }
    }

    private fun handlePermissionLost(detail: String) {
        clearAllTrackedSessions()
        _isMonitoring.value = false
        _activeMusic.value = null
        _allSessions.value = emptyList()
        diagnostics.updateHealth {
            it.copy(
                mediaMonitorActive = false,
                activeMediaSessionCount = 0,
                notificationMediaTokenCount = 0
            )
        }
        diagnostics.log(
            subsystem = "MusicEngine",
            severity = DiagnosticSeverity.WARNING,
            messageEn = "Notification access required for MediaSession ($detail)",
            messageFa = "دسترسی اعلان برای خواندن نشست‌های موسیقی غیرفعال است"
        )
    }

    private fun queryCurrentSessionsSafely() {
        val mgr = sessionManager ?: return
        try {
            val controllers = mgr.getActiveSessions(listenerComponent)
            syncActiveControllers(controllers)
        } catch (sec: SecurityException) {
            listenerRegistered = false
            handlePermissionLost(sec.javaClass.simpleName)
        } catch (_: RuntimeException) {
            // Resilient against transient OEM Binder exceptions
        }
    }

    private fun syncActiveControllers(controllers: List<MediaController>) {
        val selfPkg = appContext.packageName
        val valid = controllers.filter { it.packageName.isNotBlank() && it.packageName != selfPkg }
        val activeKeys = HashSet<String>(valid.size)

        valid.forEach { controller ->
            val token = controller.sessionToken
            val existing = findByToken(token)
            if (existing != null) {
                existing.fromActiveSessions = true
                activeKeys.add(existing.sessionKey)
                // Re-check metadata if artwork was still missing
                if (existing.artworkKey == null) {
                    handleMetadataUpdate(existing, safeMetadata(existing.controller), notifyTrackSwitch = false)
                }
            } else {
                val pkg = controller.packageName
                val key = stableSessionKey(pkg, token)
                val appName = IntentLauncherHelper.resolveAppName(appContext, pkg)
                val tracked = TrackedSession(
                    sessionKey = key,
                    token = token,
                    controller = controller,
                    packageName = pkg,
                    appName = appName,
                    fromActiveSessions = true
                )
                runCatching { controller.registerCallback(tracked.callback, mainHandler) }
                trackedSessions[key] = tracked
                activeKeys.add(key)
                handleMetadataUpdate(tracked, safeMetadata(controller), notifyTrackSwitch = false)
                diagnostics.log(
                    subsystem = "MusicEngine.M1",
                    severity = DiagnosticSeverity.INFO,
                    messageEn = "Detected player session: $appName",
                    messageFa = "پلیر شناسایی شد: $appName"
                )
            }
        }

        // Only remove sessions that are gone from BOTH Engine M1 and Engine M2
        trackedSessions.values.toList().forEach { session ->
            if (session.sessionKey !in activeKeys) {
                session.fromActiveSessions = false
                val hasLiveNotif = session.notificationKey != null &&
                    settingsRepository.settings.value.notificationMediaFallbackEnabled
                if (!hasLiveNotif) {
                    removeSession(session.sessionKey)
                }
            }
        }

        updateSessionTelemetry()
        publishState()
    }

    private fun findByToken(token: MediaSession.Token): TrackedSession? =
        trackedSessions.values.firstOrNull { it.token == token }

    private fun stableSessionKey(pkg: String, token: MediaSession.Token): String {
        val base = "$pkg#${token.hashCode()}"
        val collision = trackedSessions[base]
        return if (collision == null || collision.token == token) {
            base
        } else {
            "$base:${trackedSessions.size}"
        }
    }

    private fun updateSessionTelemetry() {
        val all = trackedSessions.values.toList()
        val m2Count = all.count { it.notificationKey != null }
        diagnostics.updateHealth {
            it.copy(
                activeMediaSessionCount = all.size,
                notificationMediaTokenCount = m2Count
            )
        }
    }

    private fun removeSession(key: String) {
        val removed = trackedSessions.remove(key) ?: return
        removed.notificationKey?.let { notifKeyToSessionKey.remove(it) }
        removed.artworkFetchJob?.cancel()
        runCatching { removed.controller.unregisterCallback(removed.callback) }
        if (manualPinnedKey == key) manualPinnedKey = null
        if (selectedSessionKey == key) {
            selectedSessionKey = null
            selectedWasPlaying = false
            selectedStoppedPlayingElapsedMs = null
        }
        updateSessionTelemetry()
    }

    private fun clearAllTrackedSessions() {
        hysteresisJob?.cancel()
        reconcileJob?.cancel()
        audioGuardJob?.cancel()
        notifKeyToSessionKey.clear()
        trackedSessions.keys.toList().forEach { removeSession(it) }
    }

    private fun handleMetadataUpdate(
        session: TrackedSession,
        metadata: MediaMetadata?,
        notifyTrackSwitch: Boolean
    ) {
        val newSig = buildTrackSignature(session.packageName, metadata)
        val previousSig = session.lastTrackSignature
        val isTrackSwitch = previousSig.isNotEmpty() && newSig != previousSig

        if (isTrackSwitch) {
            session.artworkFetchJob?.cancel()
            session.artworkKey = null
            session.fallbackNotifArtKey = null
        }
        session.lastTrackSignature = newSig

        if (metadata == null) {
            session.artworkKey = null
            return
        }

        val artKey = "art:${session.packageName}:${newSig.hashCode()}"
        if (artworkCache.getArtwork(artKey) != null) {
            session.artworkKey = artKey
        } else {
            val embeddedBitmap = runCatching {
                metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            }.getOrNull()

            if (embeddedBitmap != null && !embeddedBitmap.isRecycled) {
                session.artworkFetchJob?.cancel()
                session.artworkFetchJob = scope.launch(Dispatchers.Default) {
                    val cached = artworkCache.putDownsampledArtwork(artKey, embeddedBitmap, maxEdgePx = 384)
                    if (session.lastTrackSignature == newSig) {
                        session.artworkKey = if (cached != null) artKey else null
                        publishState()
                    }
                }
            } else {
                val uriString = runCatching {
                    metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                        ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
                        ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                }.getOrNull()?.takeIf { it.isNotBlank() }

                val parsed = uriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
                if (parsed != null) {
                    session.artworkFetchJob?.cancel()
                    session.artworkFetchJob = scope.launch(Dispatchers.IO) {
                        val loaded = artworkCache.loadArtworkFromUri(appContext, artKey, parsed, 384)
                        if (session.lastTrackSignature == newSig) {
                            session.artworkKey = if (loaded != null) artKey else null
                            publishState()
                        }
                    }
                } else {
                    session.artworkKey = null
                }
            }
        }

        if (isTrackSwitch && notifyTrackSwitch && session.sessionKey == selectedSessionKey) {
            _trackChangeToken.value = clock.elapsedRealtime()
            hapticEngine.trackChanged()
        }
    }

    private fun publishState() {
        val now = clock.elapsedRealtime()
        val settings = settingsRepository.settings.value
        val sessionsSnapshot = trackedSessions.values.toList()

        if (sessionsSnapshot.isEmpty()) {
            selectedSessionKey = null
            selectedWasPlaying = false
            selectedStoppedPlayingElapsedMs = null
            _allSessions.value = emptyList()
            _activeMusic.value = null
            return
        }

        val summaries = sessionsSnapshot.map { ts ->
            val pb = safePlaybackState(ts.controller)
            val md = safeMetadata(ts.controller)
            val status = mapPlaybackStatus(pb)
            MediaSessionSummary(
                sessionKey = ts.sessionKey,
                packageName = ts.packageName,
                appName = ts.appName,
                title = extractTitle(md),
                artist = extractArtist(md),
                status = status,
                isPlaying = status == PlaybackStatus.PLAYING,
                lastActiveElapsedMs = ts.lastActiveElapsedMs,
                isSelected = false
            )
        }

        val currentSummary = selectedSessionKey?.let { key -> summaries.firstOrNull { it.sessionKey == key } }
        if (currentSummary != null) {
            if (currentSummary.isPlaying) {
                selectedWasPlaying = true
                selectedStoppedPlayingElapsedMs = null
                hysteresisJob?.cancel()
            } else if (selectedWasPlaying && selectedStoppedPlayingElapsedMs == null) {
                selectedWasPlaying = false
                selectedStoppedPlayingElapsedMs = now
                scheduleHysteresisReevaluation(settings.sessionSwitchHysteresisMs)
            }
        }

        val decision = selector.select(
            MultiSessionSelector.SelectionInput(
                sessions = summaries,
                currentSessionKey = selectedSessionKey,
                currentStoppedPlayingElapsedMs = selectedStoppedPlayingElapsedMs,
                manualPinnedSessionKey = manualPinnedKey,
                manualPinnedAtElapsedMs = manualPinnedAtElapsedMs,
                preferredPackage = settings.preferredPlayerPackage,
                hysteresisMs = settings.sessionSwitchHysteresisMs,
                nowElapsedMs = now
            )
        )

        if (decision.clearManualPin) {
            manualPinnedKey = null
        }

        val chosenKey = decision.selectedSessionKey
        if (chosenKey != selectedSessionKey) {
            selectedSessionKey = chosenKey
            val newlyChosen = summaries.firstOrNull { it.sessionKey == chosenKey }
            selectedWasPlaying = newlyChosen?.isPlaying == true
            selectedStoppedPlayingElapsedMs = null
        }

        val markedSummaries = summaries
            .map { it.copy(isSelected = it.sessionKey == chosenKey) }
            .sortedWith(
                compareByDescending<MediaSessionSummary> { it.isPlaying }
                    .thenByDescending { it.isSelected }
                    .thenByDescending { it.lastActiveElapsedMs }
            )
        _allSessions.value = markedSummaries

        val chosen = chosenKey?.let { trackedSessions[it] }
        if (chosen == null) {
            _activeMusic.value = null
            return
        }

        val musicActivity = buildMusicActivity(chosen, markedSummaries, now)
        _activeMusic.value = musicActivity

        if (musicActivity.isPlaying &&
            !musicActivity.title.isNullOrBlank() &&
            musicActivity.trackSignature != lastCountedTrackSig
        ) {
            lastCountedTrackSig = musicActivity.trackSignature
            scope.launch {
                settingsRepository.incrementTrackCount()
                settingsRepository.incrementActivityCount()
            }
        }
    }

    private fun buildMusicActivity(
        session: TrackedSession,
        allSummaries: List<MediaSessionSummary>,
        nowElapsedMs: Long
    ): IslandActivity.Music {
        val md = safeMetadata(session.controller)
        val pb = safePlaybackState(session.controller)
        val rawStatus = mapPlaybackStatus(pb)
        val optStatus = session.optimisticPlayStatus?.takeIf { nowElapsedMs < session.optimisticPlayUntilMs }
        val status = optStatus ?: rawStatus
        if (rawStatus == PlaybackStatus.PLAYING || rawStatus == PlaybackStatus.BUFFERING) {
            session.hasEverPlayedInSession = true
            session.pausedSinceElapsedMs = null
        }

        val title = extractTitle(md)
        val artist = extractArtist(md)
        val album = extractAlbum(md)

        val rawDuration = runCatching { md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L }
            .getOrDefault(-1L)
        val durationMs = rawDuration.takeIf { it > 0L }

        // Guard against stale PlaybackState snap-back during the first 1,450ms after a user scrub!
        val holdOptimisticSeek = session.optimisticSeekPosMs >= 0L &&
            (nowElapsedMs - session.optimisticSeekAtMs) in 0L..1_450L
        val rawPos = pb?.position ?: 0L
        val safeBasePos = if (holdOptimisticSeek) {
            val target = session.optimisticSeekPosMs
            if (durationMs != null) target.coerceIn(0L, durationMs) else target
        } else {
            session.optimisticSeekPosMs = -1L
            when {
                rawPos == PlaybackState.PLAYBACK_POSITION_UNKNOWN || rawPos < 0L -> 0L
                durationMs != null -> rawPos.coerceIn(0L, durationMs)
                else -> rawPos
            }
        }

        val anchorElapsed = if (holdOptimisticSeek) {
            session.optimisticSeekAtMs
        } else {
            PlaybackPositionCalculator.sanitizeUpdateElapsedTime(
                reportedElapsedMs = pb?.lastPositionUpdateTime ?: 0L,
                nowElapsedMs = nowElapsedMs
            )
        }

        val rawSpeed = pb?.playbackSpeed ?: if (status == PlaybackStatus.PLAYING) 1f else 0f
        val safeSpeed = when {
            status != PlaybackStatus.PLAYING -> 0f
            rawSpeed.isNaN() || rawSpeed.isInfinite() || rawSpeed <= 0f -> 1f
            else -> rawSpeed.coerceIn(0.25f, 4.0f)
        }

        val capabilities = extractCapabilities(session.controller, pb, status, durationMs)
        val signature = buildTrackSignature(session.packageName, md)
        val validArtworkKey = session.artworkKey?.takeIf { artworkCache.getArtwork(it) != null }
            ?: session.fallbackNotifArtKey?.takeIf { artworkCache.getArtwork(it) != null }
        val triad = if (validArtworkKey != null && settingsRepository.settings.value.adaptiveAlbumAccent) {
            accentTriadCache[validArtworkKey] ?: run {
                val computed = artworkCache.extractAlbumTriad(artworkCache.getArtwork(validArtworkKey))
                if (computed != null) {
                    if (accentTriadCache.size > 48) accentTriadCache.clear()
                    accentTriadCache[validArtworkKey] = computed
                }
                computed
            }
        } else {
            null
        }

        val customActions = pb?.customActions.orEmpty()
            .mapNotNull { ca ->
                val id = ca.action?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = ca.name?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                classifyCustomAction(id, name)
            }
            .sortedBy { item ->
                when (item.kind) {
                    MediaCustomActionKind.LIKE -> 0
                    MediaCustomActionKind.SHUFFLE -> 1
                    MediaCustomActionKind.REPEAT -> 2
                    MediaCustomActionKind.SKIP_BACK -> 3
                    MediaCustomActionKind.SKIP_FORWARD -> 4
                    MediaCustomActionKind.GENERIC -> 5
                }
            }
            .take(3)

        val routeInfo = queryActiveAudioRoute()

        return IslandActivity.Music(
            sessionKey = session.sessionKey,
            trackSignature = signature,
            packageName = session.packageName,
            appName = session.appName,
            title = title,
            artist = artist,
            album = album,
            artworkCacheKey = validArtworkKey,
            accentColorArgb = triad?.primaryArgb,
            secondaryAccentArgb = triad?.secondaryArgb,
            tertiaryAccentArgb = triad?.tertiaryArgb,
            customActions = customActions,
            durationMs = durationMs,
            basePositionMs = safeBasePos,
            positionUpdateElapsedMs = anchorElapsed,
            playbackSpeed = safeSpeed,
            status = status,
            capabilities = capabilities,
            availableSessions = allSummaries,
            headphonePulseToken = headphonePulseToken,
            pausedSinceElapsedMs = if (status == PlaybackStatus.PAUSED) {
                session.pausedSinceElapsedMs ?: nowElapsedMs
            } else {
                null
            },
            audioRouteName = routeInfo.first,
            isHeadphonesConnected = routeInfo.second,
            isTestSimulation = false
        )
    }

    private fun scheduleHysteresisReevaluation(hysteresisMs: Long) {
        hysteresisJob?.cancel()
        hysteresisJob = scope.launch {
            delay(hysteresisMs + 80L)
            publishState()
        }
    }

    private fun scheduleCommandReconciliation() {
        reconcileJob?.cancel()
        reconcileJob = scope.launch {
            delay(950L)
            publishState()
        }
    }

    // --- Transport Controls ---

    override fun togglePlayPause() {
        val session = activeTrackedSession() ?: return
        val pb = safePlaybackState(session.controller)
        val status = mapPlaybackStatus(pb)
        if (status == PlaybackStatus.PLAYING || status == PlaybackStatus.BUFFERING) {
            pause()
        } else {
            play()
        }
    }

    private val accentTriadCache = LinkedHashMap<String, com.dynova.domain.model.AlbumColorTriad>(24)

    override fun play() {
        val session = activeTrackedSession() ?: return
        val now = clock.elapsedRealtime()
        session.lastActiveElapsedMs = now
        session.hasEverPlayedInSession = true
        session.pausedSinceElapsedMs = null
        session.optimisticPlayStatus = PlaybackStatus.PLAYING
        session.optimisticPlayUntilMs = now + 850L
        publishState()
        val ok = runCatching {
            session.controller.transportControls.play()
            true
        }.getOrDefault(false)
        if (!ok) {
            dispatchMediaKeyFallback(session.controller, KeyEvent.KEYCODE_MEDIA_PLAY, session.appName)
        }
        scheduleCommandReconciliation()
    }

    override fun pause() {
        val session = activeTrackedSession() ?: return
        val now = clock.elapsedRealtime()
        session.pausedSinceElapsedMs = now
        session.optimisticPlayStatus = PlaybackStatus.PAUSED
        session.optimisticPlayUntilMs = now + 850L
        // Freeze position smoothly right where user pressed Pause
        val cur = _activeMusic.value
        if (cur != null && cur.sessionKey == session.sessionKey) {
            session.optimisticSeekPosMs = PlaybackPositionCalculator.compute(cur, now).currentPositionMs
            session.optimisticSeekAtMs = now
        }
        publishState()
        val ok = runCatching {
            session.controller.transportControls.pause()
            true
        }.getOrDefault(false)
        if (!ok) {
            dispatchMediaKeyFallback(session.controller, KeyEvent.KEYCODE_MEDIA_PAUSE, session.appName)
        }
        scheduleCommandReconciliation()
    }

    override fun skipNext() {
        val session = activeTrackedSession() ?: return
        session.lastActiveElapsedMs = clock.elapsedRealtime()
        val actions = safePlaybackState(session.controller)?.actions ?: 0L
        val sent = if (actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L) {
            runCatching {
                session.controller.transportControls.skipToNext()
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!sent) {
            dispatchMediaKeyFallback(session.controller, KeyEvent.KEYCODE_MEDIA_NEXT, session.appName)
        }
        scheduleCommandReconciliation()
    }

    override fun skipPrevious() {
        val session = activeTrackedSession() ?: return
        session.lastActiveElapsedMs = clock.elapsedRealtime()
        val actions = safePlaybackState(session.controller)?.actions ?: 0L
        val sent = if (actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L) {
            runCatching {
                session.controller.transportControls.skipToPrevious()
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!sent) {
            dispatchMediaKeyFallback(session.controller, KeyEvent.KEYCODE_MEDIA_PREVIOUS, session.appName)
        }
        scheduleCommandReconciliation()
    }

    private fun dispatchMediaKeyFallback(controller: MediaController, keyCode: Int, appName: String) {
        runCatching {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            val handledDown = controller.dispatchMediaButtonEvent(down)
            controller.dispatchMediaButtonEvent(up)
            if (!handledDown) {
                audioManager?.dispatchMediaKeyEvent(down)
                audioManager?.dispatchMediaKeyEvent(up)
            }
        }.onFailure { logTransportFailure("key:$keyCode", appName) }
    }

    override fun seekTo(positionMs: Long) {
        val session = activeTrackedSession() ?: return
        val current = _activeMusic.value ?: return
        if (!current.capabilities.canSeek || !current.isDurationKnown) return

        val clamped = PlaybackPositionCalculator.clampSeekTarget(positionMs, current.durationMs)
        val now = clock.elapsedRealtime()
        session.optimisticSeekPosMs = clamped
        session.optimisticSeekAtMs = now

        _activeMusic.value = current.copy(
            basePositionMs = clamped,
            positionUpdateElapsedMs = now
        )
        runCatching {
            session.controller.transportControls.seekTo(clamped)
            scheduleCommandReconciliation()
        }.onFailure {
            session.optimisticSeekPosMs = -1L
            logTransportFailure("seekTo", session.appName)
            publishState()
        }
    }

    override fun seekBy(deltaMs: Long) {
        val current = _activeMusic.value ?: return
        if (!current.capabilities.canSeek || !current.isDurationKnown) return
        val livePos = PlaybackPositionCalculator.compute(current, clock.elapsedRealtime()).currentPositionMs
        seekTo(livePos + deltaMs)
    }

    override fun triggerCustomAction(actionId: String): Boolean {
        if (actionId.isBlank()) return false
        val session = activeTrackedSession() ?: return false
        return runCatching {
            session.controller.transportControls.sendCustomAction(actionId, null)
            hapticEngine.tick()
            scheduleCommandReconciliation()
            true
        }.getOrDefault(false)
    }

    override fun openAudioOutputSwitcher(): Boolean {
        val pkg = activeTrackedSession()?.packageName
        return IntentLauncherHelper.openAudioOutputSwitcher(appContext, pkg)
    }

    override fun getMediaVolumePercent(): Int {
        val am = audioManager ?: return 70
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
        if (max <= 0) return 0
        val cur = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        return ((cur * 100f) / max.toFloat()).toInt().coerceIn(0, 100)
    }

    override fun setMediaVolumePercent(percent: Int) {
        val am = audioManager ?: return
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
        if (max <= 0) return
        val targetIdx = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, 0) }
    }

    override fun isHeadphoneOutputActive(): Boolean = queryActiveAudioRoute().second

    override fun getActiveAudioRouteLabel(): String? = queryActiveAudioRoute().first

    private fun queryActiveAudioRoute(): Pair<String?, Boolean> {
        val am = audioManager ?: return null to false
        return runCatching {
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            val external = devices.firstOrNull { d ->
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_DEVICE -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                }
            }
            if (external != null) {
                val product = external.productName?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() && !it.equals(Build.MODEL, ignoreCase = true) }
                product to true
            } else {
                null to false
            }
        }.getOrDefault(null to false)
    }

    private fun classifyCustomAction(actionId: String, label: String): MediaCustomActionItem {
        val hay = "${actionId.lowercase()} ${label.lowercase()}"
        val kind = when {
            hay.contains("like") || hay.contains("fav") || hay.contains("heart") ||
                hay.contains("thumb") || hay.contains("love") || hay.contains("bookmark") ||
                hay.contains("علاق") || hay.contains("پسند") -> MediaCustomActionKind.LIKE
            hay.contains("shuffle") || hay.contains("تصادفی") -> MediaCustomActionKind.SHUFFLE
            hay.contains("repeat") || hay.contains("تکرار") -> MediaCustomActionKind.REPEAT
            hay.contains("rewind") || hay.contains("back") || hay.contains("replay") ->
                MediaCustomActionKind.SKIP_BACK
            hay.contains("forward") || hay.contains("ffwd") -> MediaCustomActionKind.SKIP_FORWARD
            else -> MediaCustomActionKind.GENERIC
        }
        val active = hay.contains("unlike") || hay.contains("unfav") || hay.contains("remove_from") ||
            hay.contains("liked") || hay.contains("saved") || hay.contains("shuffle_off") ||
            hay.contains("shuffle_on_active") || hay.contains("repeat_one") || hay.contains("repeat_all")
        return MediaCustomActionItem(
            actionId = actionId,
            label = label,
            kind = kind,
            isActive = active
        )
    }

    override fun selectSession(sessionKey: String) {
        val target = trackedSessions[sessionKey] ?: return
        val now = clock.elapsedRealtime()
        manualPinnedKey = sessionKey
        manualPinnedAtElapsedMs = now
        target.lastActiveElapsedMs = now
        target.hasEverPlayedInSession = true
        if (target.pausedSinceElapsedMs != null) {
            target.pausedSinceElapsedMs = now
        }
        publishState()
    }

    override fun openActivePlayerApp(): Boolean {
        val session = activeTrackedSession() ?: return false
        val sessionPi = runCatching { session.controller.sessionActivity }.getOrNull()
        if (sessionPi != null && IntentLauncherHelper.sendPendingIntentSafely(sessionPi)) {
            return true
        }
        return IntentLauncherHelper.launchPackage(appContext, session.packageName)
    }

    override fun openPlayerPackage(packageName: String): Boolean {
        val matching = trackedSessions.values.firstOrNull { it.packageName == packageName }
        if (matching != null) {
            val pi = runCatching { matching.controller.sessionActivity }.getOrNull()
            if (pi != null && IntentLauncherHelper.sendPendingIntentSafely(pi)) return true
        }
        return IntentLauncherHelper.launchPackage(appContext, packageName)
    }

    override fun notifyHeadphoneEvent() {
        if (!settingsRepository.settings.value.headphoneAnimationEnabled) return
        headphonePulseToken = clock.elapsedRealtime()
        val current = _activeMusic.value
        if (current != null) {
            _activeMusic.value = current.copy(headphonePulseToken = headphonePulseToken)
        }
        scheduleCommandReconciliation()
    }

    private fun activeTrackedSession(): TrackedSession? =
        selectedSessionKey?.let { trackedSessions[it] }

    private fun logTransportFailure(cmd: String, appName: String) {
        diagnostics.log(
            subsystem = "MusicEngine",
            severity = DiagnosticSeverity.WARNING,
            messageEn = "Transport command '$cmd' rejected by $appName",
            messageFa = "فرمان '$cmd' توسط $appName پذیرفته نشد"
        )
    }

    private fun safeMetadata(controller: MediaController): MediaMetadata? =
        runCatching { controller.metadata }.getOrNull()

    private fun safePlaybackState(controller: MediaController): PlaybackState? =
        runCatching { controller.playbackState }.getOrNull()

    private fun extractTitle(md: MediaMetadata?): String? {
        if (md == null) return null
        return listOf(
            MediaMetadata.METADATA_KEY_TITLE,
            MediaMetadata.METADATA_KEY_DISPLAY_TITLE
        ).firstNotNullOfOrNull { key ->
            runCatching { md.getString(key)?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun extractArtist(md: MediaMetadata?): String? {
        if (md == null) return null
        return listOf(
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
            MediaMetadata.METADATA_KEY_WRITER
        ).firstNotNullOfOrNull { key ->
            usableMediaArtist(runCatching { md.getString(key) }.getOrNull())
        }
    }

    private fun extractAlbum(md: MediaMetadata?): String? {
        if (md == null) return null
        return runCatching { md.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun buildTrackSignature(pkg: String, md: MediaMetadata?): String {
        if (md == null) return "$pkg::empty"
        val id = runCatching { md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) }.getOrNull().orEmpty()
        val title = extractTitle(md).orEmpty()
        val artist = extractArtist(md).orEmpty()
        val album = extractAlbum(md).orEmpty()
        // Exclude durationMs so players that stream duration late never trigger false cover-art resets!
        return "$pkg|$id|$title|$artist|$album"
    }

    private fun mapPlaybackStatus(state: PlaybackState?): PlaybackStatus {
        return when (state?.state) {
            PlaybackState.STATE_PLAYING -> PlaybackStatus.PLAYING
            PlaybackState.STATE_PAUSED -> PlaybackStatus.PAUSED
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING -> PlaybackStatus.BUFFERING
            PlaybackState.STATE_CONNECTING -> PlaybackStatus.CONNECTING
            PlaybackState.STATE_STOPPED -> PlaybackStatus.STOPPED
            PlaybackState.STATE_ERROR -> PlaybackStatus.ERROR
            else -> PlaybackStatus.IDLE
        }
    }

    private fun extractCapabilities(
        controller: MediaController,
        state: PlaybackState?,
        status: PlaybackStatus,
        durationMs: Long?
    ): MediaCapabilities {
        val actions = state?.actions ?: 0L
        fun has(flag: Long): Boolean = (actions and flag) != 0L

        val declaresActions = actions != 0L
        // Many real-world players (Telegram Music, SoundCloud, VLC, OEM players) omit SKIP/SEEK
        // bits until mid-track yet respond to transportControls + KEYCODE_MEDIA_NEXT/PREVIOUS.
        val canToggle = has(PlaybackState.ACTION_PLAY_PAUSE) || status != PlaybackStatus.ERROR
        val canPlay = has(PlaybackState.ACTION_PLAY) || canToggle
        val canPause = has(PlaybackState.ACTION_PAUSE) || canToggle
        val canNext = has(PlaybackState.ACTION_SKIP_TO_NEXT) || !declaresActions ||
            status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED
        val canPrev = has(PlaybackState.ACTION_SKIP_TO_PREVIOUS) || !declaresActions ||
            status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED
        val canSeek = (has(PlaybackState.ACTION_SEEK_TO) || !declaresActions) &&
            durationMs != null && durationMs > 0L
        val hasLaunch = runCatching { controller.sessionActivity != null }.getOrDefault(false) ||
            appContext.packageManager.getLaunchIntentForPackage(controller.packageName) != null

        return MediaCapabilities(
            canPlay = canPlay,
            canPause = canPause,
            canTogglePlayPause = canToggle || (canPlay && canPause),
            canSkipNext = canNext,
            canSkipPrevious = canPrev,
            canSeek = canSeek,
            canOpenApp = hasLaunch
        )
    }
}
