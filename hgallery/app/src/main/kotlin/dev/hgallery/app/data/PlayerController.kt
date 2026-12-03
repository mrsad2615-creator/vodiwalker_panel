package dev.hgallery.app.data

import android.app.PictureInPictureParams
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.editTransform
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferences.createDataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.PlayerCommand
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.MappingTrackSelector
import androidx.media3.exoplayer.trackselection.TrackOverride
import dev.hgallery.core.AspectRatioMode
import dev.hgallery.core.PlayerPolicy
import dev.hgallery.core.PlayerState
import dev.hgallery.core.RepeatMode
import dev.hgallery.core.Scrub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val PREF_SPEED_KEY = "player_speed"
private const val PREF_ASPECT_KEY = "player_aspect_ratio"
private const val PREF_REPEAT_KEY = "player_repeat_mode"
private const val PREF_GESTURE_LOCK_KEY = "player_gesture_lock"
private const val DATASTORE_NAME = "hgallery_player_prefs"

/**
 * Persisted player settings, read and written through DataStore.
 */
class PlayerSettingsStore(private val context: Context) {
    private val datastore by lazy {
        context.createDataStore(name = DATASTORE_NAME)
    }

    suspend fun readSpeed(): Float =
        datastore.data.map { prefs ->
            prefs[floatPreferencesKey(PREF_SPEED_KEY)] ?: 1.0f
        }.first()

    suspend fun readAspectRatio(): AspectRatioMode =
        datastore.data.map { prefs ->
            val ordinal = prefs[intPreferencesKey(PREF_ASPECT_KEY)] ?: 0
            AspectRatioMode.values()[ordinal.coerceIn(0, AspectRatioMode.values().size - 1)]
        }.first()

    suspend fun readRepeatMode(): RepeatMode =
        datastore.data.map { prefs ->
            val ordinal = prefs[intPreferencesKey(PREF_REPEAT_KEY)] ?: 0
            RepeatMode.values()[ordinal.coerceIn(0, RepeatMode.values().size - 1)]
        }.first()

    suspend fun readGestureLock(): Boolean =
        datastore.data.map { prefs ->
            prefs[booleanPreferencesKey(PREF_GESTURE_LOCK_KEY)] ?: false
        }.first()

    suspend fun readPosition(uri: String): Long =
        datastore.data.map { prefs ->
            prefs[stringPreferencesKey("player_position_$uri")]?.toLong() ?: 0L
        }.first()

    suspend fun editSpeed(value: Float) =
        datastore.editTransform { settings ->
            settings + floatPreferencesKey(PREF_SPEED_KEY) to value
        }

    suspend fun editAspectRatio(mode: AspectRatioMode) =
        datastore.editTransform { settings ->
            settings + intPreferencesKey(PREF_ASPECT_KEY) to mode.ordinal
        }

    suspend fun editRepeatMode(mode: RepeatMode) =
        datastore.editTransform { settings ->
            settings + intPreferencesKey(PREF_REPEAT_KEY) to mode.ordinal
        }

    suspend fun editGestureLock(locked: Boolean) =
        datastore.editTransform { settings ->
            settings + booleanPreferencesKey(PREF_GESTURE_LOCK_KEY) to locked
        }

    suspend fun editPosition(uri: String, positionMs: Long) =
        datastore.editTransform { settings ->
            settings + stringPreferencesKey("player_position_$uri") to positionMs.toString()
        }
}

/**
 * Owns one `ExoPlayer` and the observable state the chrome renders.
 *
 * This exists because keeping the player, its listener, the position poll, the
 * auto-hide timer and the scrub in one composable made a 371-line function with
 * cyclomatic complexity 37 — detekt was right to reject it, and the decomposition
 * is genuinely better code rather than a threshold dodge:
 *
 *  - the player's lifecycle is in one place, so a listener can never outlive its
 *    player;
 *  - the composable becomes pure composition, which is what a composable should
 *    be;
 *  - every rule still lives in `core/PlayerPolicy`, so the tests that matter are
 *    unchanged.
 */
@UnstableApi
@Stable
class PlayerController(
    context: Context,
    private val uri: String,
    private val settings: PlayerSettingsStore,
) {

    private val appContext = context.applicationContext

    /** Track overrides, keyed by renderer type. */
    private val trackOverrides = ConcurrentHashMap<Int, TrackOverride>()

    /** Media session for system playback controls (lock screen, headset, notifications). */
    private var mediaSession: MediaSession? = null

    /** Whether the media session has been connected. */
    val isMediaSessionConnected: Boolean
        get() = mediaSession != null

    val player: ExoPlayer = ExoPlayer.Builder(appContext).build().apply {
        // Without a declared usage the platform files this stream under "unknown":
        // the volume keys then adjust the ringtone, and unplugging headphones does
        // not pause playback. Movies with sound need the media usage declared.
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        setHandleAudioBecomingNoisy(true)

        val trackSelector = DefaultTrackSelector(appContext) { _, _ -> true }
        setTrackSelector(trackSelector)

        setMediaItem(Media3Item.fromUri(uri))
        prepare()
        // Do not start playing until the UI explicitly requests it.
        playWhenReady = false
    }

    /** Stable across recompositions; recreated only when the URI changes. */
    val playerKey: Any = uri

    var state by mutableStateOf(PlayerState(hasMedia = true))
        private set

    var positionMs by mutableLongStateOf(0L)
        private set

    var durationMs by mutableLongStateOf(0L)
        private set

    var reachedEnd by mutableStateOf(false)
        private set

    var speed by mutableStateOf(1f)
        private set

    var aspectRatioMode by mutableStateOf(AspectRatioMode.FIT)
        private set

    var repeatMode by mutableStateOf(RepeatMode.OFF)
        private set

    var gestureLock by mutableStateOf(false)
        private set

    /** Non-null exactly while a finger is on the progress bar. */
    var scrub by mutableStateOf<Scrub?>(null)
        private set

    /** The "+10 s" hint: value in ms, and when it was raised. */
    var hintMs by mutableLongStateOf(0L)
        private set

    var hintAt by mutableLongStateOf(0L)
        private set

    /** The last error, for diagnostics and retry. */
    var lastError: PlaybackException? = null
        private set

    /** A job for the position poll, so it can be cancelled explicitly. */
    private var pollJob: Job? = null

    /** Whether picture-in-picture is supported on this device. */
    val isPipSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            appContext.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE
            )

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            state = state.copy(isPlaying = isPlaying)
            if (isPlaying) reachedEnd = false
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            state = state.copy(isBuffering = playbackState == Player.STATE_BUFFERING)
            if (playbackState == Player.STATE_ENDED) {
                reachedEnd = true
                handleRepeat()
            }
            if (playbackState == Player.STATE_READY) {
                durationMs = player.duration.coerceAtLeast(0L)
                state = state.copy(hasMedia = true)
            }
        }

        override fun onPositionDiscontinuity(reason: Int) {
            // Position jumped (seek, repeat, etc.): refresh duration and state.
            durationMs = player.duration.coerceAtLeast(0L)
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                reachedEnd = false
            }
            // After a seek, sync positionMs from the player to stay accurate.
            positionMs = player.currentPosition.coerceAtLeast(0L)
        }

        override fun onPlayerError(error: PlaybackException) {
            lastError = error
            state = state.copy(hasError = true, isBuffering = false, hasMedia = false)
        }

        override fun onTracksChanged(trackGroups: androidx.media3.common.TrackGroups) {
            // Re-apply any saved track overrides after the track list changes.
            for ((rendererType, override) in trackOverrides) {
                player.setTrackOverride(rendererType, override)
            }
        }
    }

    init {
        player.addListener(listener)
    }

    /** Connects the media session so system controls (lock screen, headset, etc.) work. */
    fun connectMediaSession(context: Context) {
        if (mediaSession != null) return
        mediaSession = MediaSession.Builder(context, player).build()
    }

    /** Releases the media session. */
    fun releaseMediaSession() {
        mediaSession?.release()
        mediaSession = null
    }

    /** Restores persisted settings (speed, aspect, repeat, gesture lock, position). */
    suspend fun restoreSettings() {
        speed = settings.readSpeed()
        player.setPlaybackSpeed(speed)

        aspectRatioMode = settings.readAspectRatio()
        repeatMode = settings.readRepeatMode()
        gestureLock = settings.readGestureLock()

        val savedPosition = settings.readPosition(uri)
        if (savedPosition > 0L && durationMs > 0L) {
            positionMs = savedPosition.coerceIn(0L, durationMs)
            player.seekTo(positionMs)
        } else {
            positionMs = 0L
        }
    }

    /** Persists all settings to DataStore. */
    suspend fun persistAll() {
        settings.editSpeed(speed)
        settings.editAspectRatio(aspectRatioMode)
        settings.editRepeatMode(repeatMode)
        settings.editGestureLock(gestureLock)
        settings.editPosition(uri, positionMs)
    }

    /** Called from a `DisposableEffect`, never from the composable body. */
    fun release() {
        pollJob?.cancel()
        releaseMediaSession()
        player.removeListener(listener)
        player.release()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun skip(deltaMs: Long) {
        val current = player.currentPosition
        val clamped = (current + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
        player.seekTo(clamped)
        // Do not optimistically update positionMs — wait for onPositionDiscontinuity
        // or the poll to report the real position.
        hintMs = deltaMs
        hintAt = System.currentTimeMillis()
    }

    fun replay() {
        player.seekTo(0)
        reachedEnd = false
        player.play()
    }

    /** Called by the screen once the skip hint has been visible long enough. */
    fun clearHint() {
        hintMs = 0L
    }

    /**
     * Applies a playback speed.
     *
     * Named `changeSpeed` rather than `setSpeed` on purpose: `var speed` already
     * generates a `setSpeed(F)V` accessor on the JVM, and two declarations with
     * that signature is a platform clash the compiler rejects.
     */
    fun changeSpeed(value: Float) {
        speed = value
        player.setPlaybackSpeed(value)
    }

    fun changeAspectRatio(mode: AspectRatioMode) {
        aspectRatioMode = mode
    }

    fun changeRepeatMode(mode: RepeatMode) {
        repeatMode = mode
    }

    fun setGestureLock(locked: Boolean) {
        gestureLock = locked
    }

    fun toggleGestureLock() {
        gestureLock = !gestureLock
    }

    fun beginScrub() {
        scrub = Scrub(
            positionMs = player.currentPosition,
            durationMs = durationMs,
            wasPlayingBefore = player.isPlaying,
        )
        if (player.isPlaying) player.pause()
    }

    fun moveScrub(fraction: Float) {
        val existing = scrub ?: return
        scrub = existing.copy(positionMs = (fraction * durationMs).toLong())
        // Seek the player during drag for smooth preview.
        player.seekTo(scrub!!.positionMs)
    }

    fun endScrub() {
        val finished = scrub ?: return
        scrub = null
        player.seekTo(finished.positionMs)
        positionMs = finished.positionMs
        if (PlayerPolicy.resumeAfterScrub(finished)) player.play()
    }

    /**
     * Seeks to a position, used by the progress bar tap and previous/next.
     */
    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        player.seekTo(clamped)
        this.positionMs = clamped
    }

    /** Starts the position poll coroutine. */
    fun startPolling(scope: CoroutineScope) {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                if (scrub == null) {
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    if (durationMs <= 0L) durationMs = player.duration.coerceAtLeast(0L)
                    checkAbRepeat()
                    checkSleepTimer()
                }
                kotlinx.coroutines.delay(POSITION_POLL_MS)
            }
        }
    }

    /** Stops the position poll. */
    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun handleRepeat() {
        if (PlayerPolicy.shouldRepeat(repeatMode, reachedEnd, true)) {
            replay()
        }
    }

    /** Captures the current video frame as a bitmap. */
    suspend fun captureFrame(): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            player.videoSnapshotBitmap(C.DELAY_MS_UNSET)
        } else {
            null
        }
    }

    /** Enters picture-in-picture mode if supported. */
    fun enterPictureInPicture(activity: android.app.Activity): Boolean {
        if (!isPipSupported) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(player.videoWidth, player.videoHeight))
                .build()
            return activity.enterPictureInPicture(params)
        }
        return false
    }

    /** Selects an audio track by index within its group. */
    fun selectAudioTrack(rendererType: Int, trackIndex: Int) {
        val trackSelector = player.trackSelector
        if (trackSelector !is MappingTrackSelector) return
        val groups = trackSelector.currentMappings
        val group = groups.firstOrNull { it.rendererType == rendererType }
            ?: return
        val tracks = group.trackGroups
        if (trackIndex < 0 || trackIndex >= tracks.size) return
        val trackGroup = tracks[trackIndex]
        trackOverrides[rendererType] = TrackOverride(trackGroup, trackIndex)
        player.setTrackOverride(rendererType, trackOverrides[rendererType])
    }

    /** Clears the audio track override (lets the system choose). */
    fun clearAudioTrackOverride(rendererType: Int) {
        trackOverrides.remove(rendererType)
        player.setTrackOverride(rendererType, null)
    }

    /** Returns the available audio track groups. */
    fun getAudioTrackGroups(): List<TrackGroup> {
        val trackSelector = player.trackSelector
        if (trackSelector !is MappingTrackSelector) return emptyList()
        return trackSelector.currentMappings
            .firstOrNull { it.rendererType == C.TRACK_TYPE_AUDIO }
            ?.trackGroups
            ?: emptyList()
    }

    /** Returns the currently selected audio track index, or null. */
    fun getSelectedAudioTrackIndex(): Int? {
        val override = trackOverrides[C.TRACK_TYPE_AUDIO]
        return override?.trackGroupIndex
    }

    /**
     * Adds an external subtitle track from a URI.
     * The subtitle is added as a sidecar track to the current media item.
     */
    fun addExternalSubtitle(subtitleUri: String, language: String?, mimeType: String) {
        val subtitleConfig = androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(
            Uri.parse(subtitleUri)
        )
            .setLanguage(language)
            .setMimeType(mimeType)
            .build()

        val currentMediaItem = player.currentMediaItem
        val newMediaItem = currentMediaItem?.buildUpon()
            ?.addSubtitleConfiguration(subtitleConfig)
            ?.build()

        if (newMediaItem != null) {
            player.addMediaItem(newMediaItem)
            player.moveMediaItemToCurrentIndex(player.mediaItemCount - 1)
            player.seekTo(0)
            player.prepare()
        }
    }

    /** Returns the available subtitle track groups. */
    fun getSubtitleTrackGroups(): List<TrackGroup> {
        val trackSelector = player.trackSelector
        if (trackSelector !is MappingTrackSelector) return emptyList()
        return trackSelector.currentMappings
            .firstOrNull { it.rendererType == C.TRACK_TYPE_TEXT }
            ?.trackGroups
            ?: emptyList()
    }

    /** Returns the currently selected subtitle track index, or null. */
    fun getSelectedSubtitleTrackIndex(): Int? {
        val override = trackOverrides[C.TRACK_TYPE_TEXT]
        return override?.trackGroupIndex
    }

    /** Selects a subtitle track by index within its group. */
    fun selectSubtitleTrack(trackIndex: Int) {
        selectAudioTrack(C.TRACK_TYPE_TEXT, trackIndex)
    }

    /** Clears the subtitle track override (lets the system choose). */
    fun clearSubtitleTrackOverride() {
        clearAudioTrackOverride(C.TRACK_TYPE_TEXT)
    }

    // ------------------------------------------------------------ media info

    /** Returns the video width, or 0 if unavailable. */
    val videoWidth: Int
        get() = player.videoWidth

    /** Returns the video height, or 0 if unavailable. */
    val videoHeight: Int
        get() = player.videoHeight

    /** Returns the duration in milliseconds, or 0 if unknown. */
    val mediaDurationMs: Long
        get() = player.duration.coerceAtLeast(0L)

    /** Returns the current position in milliseconds. */
    val mediaPositionMs: Long
        get() = player.currentPosition.coerceAtLeast(0L)

    /** Returns the buffered percentage (0-100), or 0 if unknown. */
    val bufferedPercentage: Int
        get() {
            val buffered = player.bufferedPercentage
            return if (buffered == Player.PERCENTAGE_POSITION_UNSET) 0 else buffered
        }

    /** Returns the track format info for a given renderer type and track index. */
    fun getTrackFormat(rendererType: Int, trackIndex: Int): androidx.media3.common.Format? {
        val trackSelector = player.trackSelector
        if (trackSelector !is MappingTrackSelector) return null
        val groups = trackSelector.currentMappings
        val group = groups.firstOrNull { it.rendererType == rendererType } ?: return null
        val tracks = group.trackGroups
        if (trackIndex < 0 || trackIndex >= tracks.size) return null
        return tracks[trackIndex].getFormat(trackIndex)
    }

    /** Returns whether the media is currently playing. */
    val isMediaPlaying: Boolean
        get() = player.isPlaying

    // ------------------------------------------------------------ A-B repeat

    /** The A-B repeat start position, or null if not set. */
    var abStartMs by mutableStateOf<Long?>(null)
        private set

    /** The A-B repeat end position, or null if not set. */
    var abEndMs by mutableStateOf<Long?>(null)
        private set

    /** Sets or clears the A-B repeat start point. */
    fun setAbStart(positionMs: Long) {
        abStartMs = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    /** Sets or clears the A-B repeat end point. */
    fun setAbEnd(positionMs: Long) {
        abEndMs = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    /** Clears both A-B repeat points. */
    fun clearAbRepeat() {
        abStartMs = null
        abEndMs = null
    }

    /** Returns true if A-B repeat is active. */
    val isAbRepeatActive: Boolean
        get() = abStartMs != null && abEndMs != null && abStartMs < abEndMs

    /** Checks A-B repeat boundaries after each position update. */
    fun checkAbRepeat() {
        if (!isAbRepeatActive) return
        val current = player.currentPosition
        if (current >= abEndMs!!) {
            player.seekTo(abStartMs!!)
        }
    }

    // ------------------------------------------------------------ sleep timer

    /** Sleep timer deadline in milliseconds since epoch, or null if not set. */
    var sleepTimerDeadline by mutableStateOf<Long?>(null)
        private set

    /** Sets the sleep timer to fire after the given delay in minutes. */
    fun setSleepTimer(minutes: Int) {
        val deadline = System.currentTimeMillis() + (minutes.toLong() * 60_000L)
        sleepTimerDeadline = deadline
    }

    /** Clears the sleep timer. */
    fun clearSleepTimer() {
        sleepTimerDeadline = null
    }

    /** Returns true if the sleep timer is active. */
    val isSleepTimerActive: Boolean
        get() = sleepTimerDeadline != null

    /** Returns remaining sleep timer seconds, or null if not active. */
    fun sleepTimerRemainingSeconds(): Long? {
        val deadline = sleepTimerDeadline ?: return null
        val remaining = (deadline - System.currentTimeMillis()) / 1000L
        return if (remaining > 0) remaining else 0
    }

    /** Checks whether the sleep timer has expired. If so, pauses playback. */
    fun checkSleepTimer() {
        val remaining = sleepTimerRemainingSeconds()
        if (remaining == 0L) {
            sleepTimerDeadline = null
            player.pause()
        }
    }

    private companion object {
        /** 5 Hz, which is what Media3's own controller polls at. */
        const val POSITION_POLL_MS = 200L
    }
}

/**
 * Binds a [PlayerController] to the composition: creates it, releases it, and
 * runs the position poll. Nothing else is done here on purpose.
 */
@UnstableApi
@Composable
fun rememberPlayerController(uri: String): PlayerController {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = PlayerSettingsStore(context)
    // Key the controller by URI so a different video always gets a fresh player.
    val controller = remember(uri) { PlayerController(context, uri, settings) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controller.player.pause()
                Lifecycle.Event.ON_DESTROY -> controller.release()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.release()
        }
    }

    LaunchedEffect(controller) {
        // The poll runs in the composable's coroutine scope, so it is cancelled
        // when the composition leaves the composition.
        controller.startPolling(this@LaunchedEffect.coroutineContext)
    }

    return controller
}
