package dev.hgallery.app.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.hgallery.app.data.PlayerController
import dev.hgallery.app.data.PlayerSettingsStore
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.core.AspectRatioMode
import dev.hgallery.core.MediaItem
import dev.hgallery.core.PlayerPolicy
import dev.hgallery.core.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Full-screen video player.
 *
 * ## Why a custom surface and not Media3's own controller
 *
 * `PlayerView` ships a controller whose layout, icon weights and timings are
 * Google's, not Huawei's. The reference's player is a full-bleed black surface
 * with a slim translucent top row, a centre transport disc and a single progress
 * line whose thumb grows while held. Media3's controller cannot be configured
 * into that shape, so `useController` is off and every control is drawn from this
 * project's design system by [PlayerTopBar] and [PlayerBottomBar].
 *
 * ## Division of responsibility
 *
 *  - `core/PlayerPolicy` holds every rule and is unit-tested (`PlayerPolicyTest`).
 *  - `data/PlayerController` owns the `ExoPlayer` and the observable state.
 *  - this file is composition only: it wires gestures to the controller and the
 *    controller to the chrome.
 *
 * That split exists because the first version of this screen was a 371-line
 * function with cyclomatic complexity 37, and detekt was right to reject it.
 *
 * ## Gestures
 *
 *  - tap once: toggle the chrome (never pauses, never closes);
 *  - double tap left / right third: seek back or forward 10 s, with a hint;
 *  - double tap the middle: play/pause;
 *  - horizontal drag anywhere on the surface: seek, committed on release;
 *  - vertical drag on the right edge: volume; vertical drag on the left edge:
 *    brightness;
 *  - long press anywhere: toggle gesture lock;
 *  - the progress line: a real scrub, with the timecode following the finger.
 */
@UnstableApi
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    onClose: () -> Unit,
    playlist: List<MediaItem> = emptyList(),
    currentIndex: Int = 0,
    onItemChanged: ((MediaItem, Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // One controller per URI; a different video always gets a fresh player.
    val controller = rememberPlayerController(item.uri)

    // Playlist navigation state.
    val playlistSize by remember { mutableStateOf(playlist.size) }
    val currentPlaylistIndex by remember { mutableStateOf(currentIndex) }

    // Restore persisted settings (speed, aspect, repeat, gesture lock, position).
    LaunchedEffect(controller) {
        controller.restoreSettings()
    }

    // Connect media session for system controls (lock screen, headset, etc.).
    LaunchedEffect(controller, context) {
        controller.connectMediaSession(context)
    }

    // Persist settings whenever they change.
    LaunchedEffect(
        controller.speed,
        controller.aspectRatioMode,
        controller.repeatMode,
        controller.gestureLock,
    ) {
        kotlinx.coroutines.launch(Dispatchers.Default) {
            controller.persistAll()
        }
    }

    // Only keep the screen awake while video is actually playing.
    DisposableEffect(activity, controller.state.isPlaying) {
        if (controller.state.isPlaying) {
            activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Auto-pause when the activity stops.
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                controller.player.pause()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var chromePinned by remember { mutableStateOf(false) }
    var fillScreen by remember { mutableStateOf(false) }
    var videoInfoVisible by remember { mutableStateOf(false) }

    val chrome = PlayerPolicy.chromeFor(
        state = controller.state,
        positionMs = controller.positionMs,
        durationMs = controller.durationMs,
        scrub = controller.scrub,
        visible = chromeVisible,
        reachedEnd = controller.reachedEnd,
    )

    // Reveal the chrome whenever playback stops on its own, so the user is never
    // looking at a frozen frame with no way to act on it.
    LaunchedEffect(controller.state, controller.reachedEnd) {
        if (controller.state.hasError || controller.reachedEnd) chromeVisible = true
    }

    // Auto-hide, keyed on everything the policy looks at.
    LaunchedEffect(chromeVisible, controller.state, controller.scrub, chromePinned) {
        if (PlayerPolicy.shouldAutoHide(
                controller.state,
                controller.scrub != null,
                chromePinned,
                menuOpen = false,
                gestureLocked = controller.gestureLock,
            )
        ) {
            kotlinx.coroutines.delay(PlayerPolicy.CHROME_TIMEOUT_MS)
            if (PlayerPolicy.shouldAutoHide(
                    controller.state,
                    controller.scrub != null,
                    chromePinned,
                    menuOpen = false,
                    gestureLocked = controller.gestureLock,
                )
            ) {
                chromeVisible = false
            }
        }
    }

    // The skip hint is transient.
    LaunchedEffect(controller.hintAt) {
        if (controller.hintAt != 0L) {
            kotlinx.coroutines.delay(700)
            controller.clearHint()
        }
    }

    Box(
        modifier = Modifier
            .testTag(HgTestTags.VIDEO_PLAYER)
            .fillMaxSize()
            .background(Color.Black),
    ) {
        PlayerSurface(
            controller = controller,
            aspectRatioMode = controller.aspectRatioMode,
            onTap = {
                chromeVisible = !chromeVisible
                chromePinned = chromeVisible
            },
            onDoubleTap = { fraction ->
                when {
                    fraction < 1f / 3f -> controller.skip(-PlayerPolicy.SKIP_SMALL_MS)
                    fraction > 2f / 3f -> controller.skip(PlayerPolicy.SKIP_SMALL_MS)
                    else -> controller.togglePlay()
                }
            },
            onVerticalDrag = { side, deltaDp ->
                if (controller.gestureLock) return@onVerticalDrag
                when (side) {
                    DragSide.RIGHT -> {
                        // Volume gesture.
                        val currentVolume = controller.player.volume
                        val newVolume = PlayerPolicy.adjustVertical(currentVolume, deltaDp)
                        controller.player.setVolume(newVolume)
                    }
                    DragSide.LEFT -> {
                        // Brightness gesture via screen brightness override.
                        activity?.window?.attributes?.let { attrs ->
                            attrs.screenBrightness = PlayerPolicy.adjustVertical(attrs.screenBrightness, deltaDp)
                            activity?.window?.attributes = attrs
                        }
                    }
                }
            },
            onGestureLockToggle = {
                controller.toggleGestureLock()
            },
        )

        Box(Modifier.align(Alignment.Center)) {
            PlayerStatusOverlay(controller.state, chrome.showSpinner)
        }

        Box(Modifier.align(Alignment.Center)) {
            PlayerSkipHint(controller.hintMs)
        }

        Box(Modifier.align(Alignment.Center)) {
            PlayerCentreButton(
                visible = chrome.visible &&
                    (chrome.showReplay || (!controller.state.isPlaying && !controller.state.hasError)),
                showReplay = chrome.showReplay,
                onClick = {
                    if (chrome.showReplay) controller.replay() else controller.togglePlay()
                    chromeVisible = true
                },
            )
        }

        Box(Modifier.align(Alignment.TopCenter)) {
            PlayerTopBar(
                title = item.displayName,
                visible = chrome.visible,
                onClose = onClose,
                onRotate = {
                    activity?.requestedOrientation = nextOrientation(activity.requestedOrientation)
                },
                onMenu = {
                    chromePinned = true
                    chromeVisible = true
                },
            )
        }

        Box(Modifier.align(Alignment.BottomCenter)) {
            PlayerBottomBar(
                visible = chrome.visible,
                transport = PlayerTransport(
                    isPlaying = controller.state.isPlaying,
                    positionMs = chrome.displayPositionMs,
                    durationMs = controller.durationMs,
                    fraction = chrome.displayFraction,
                    scrubbing = chrome.scrubbing,
                    speed = controller.speed,
                    fillScreen = fillScreen,
                    aspectRatioMode = controller.aspectRatioMode,
                    repeatMode = controller.repeatMode,
                    gestureLock = controller.gestureLock,
                    abRepeatActive = controller.isAbRepeatActive,
                    sleepTimerRemainingSeconds = { controller.sleepTimerRemainingSeconds() },
                ),
                actions = PlayerActions(
                    onTogglePlay = {
                        controller.togglePlay()
                        chromeVisible = true
                    },
                    onScrubStart = { controller.beginScrub() },
                    onScrubMove = { fraction ->
                        controller.moveScrub(fraction)
                    },
                    onScrubEnd = { controller.endScrub() },
                    onSpeed = { controller.changeSpeed(it) },
                    onFillScreen = { fillScreen = !fillScreen },
                    onAspectRatio = { mode ->
                        controller.changeAspectRatio(mode)
                    },
                    onRepeat = { mode ->
                        controller.changeRepeatMode(mode)
                    },
                    onGestureLock = {
                        controller.toggleGestureLock()
                    },
                    onAudioTrack = { trackIndex ->
                        controller.selectAudioTrack(
                            androidx.media3.common.C.TRACK_TYPE_AUDIO,
                            trackIndex,
                        )
                    },
                    onSubtitleTrack = { trackIndex ->
                        controller.selectSubtitleTrack(trackIndex)
                    },
                    onAbRepeat = {
                        if (controller.isAbRepeatActive) {
                            controller.clearAbRepeat()
                        } else {
                            val start = controller.positionMs
                            controller.setAbStart(start)
                            controller.setAbEnd((start + 10_000).coerceIn(0L, controller.durationMs))
                        }
                    },
                    onSleepTimer = { minutes ->
                        if (minutes == 0) {
                            controller.clearSleepTimer()
                        } else {
                            controller.setSleepTimer(minutes)
                        }
                    },
                    onInfo = {
                        videoInfoVisible = true
                    },
                    onFrameCapture = {
                        kotlinx.coroutines.launch(Dispatchers.Default) {
                            controller.captureFrame()
                        }
                    },
                    onPictureInPicture = {
                        activity?.let { controller.enterPictureInPicture(it) }
                    },
                    onRetry = {
                        controller.lastError = null
                        controller.state = controller.state.copy(hasError = false, hasMedia = true)
                        controller.player.prepare()
                        controller.player.play()
                    },
                    onPrevious = {
                        if (playlistSize > 1 && currentPlaylistIndex > 0) {
                            val nextIndex = currentPlaylistIndex - 1
                            currentPlaylistIndex = nextIndex
                            val nextItem = playlist[nextIndex]
                            // Recreate controller for new URI.
                            // note: rememberPlayerController keys on uri, so this will create a new controller.
                            onItemChanged?.invoke(nextItem, nextIndex)
                        }
                    },
                    onNext = {
                        if (playlistSize > 1 && currentPlaylistIndex < playlistSize - 1) {
                            val nextIndex = currentPlaylistIndex + 1
                            currentPlaylistIndex = nextIndex
                            val nextItem = playlist[nextIndex]
                            onItemChanged?.invoke(nextItem, nextIndex)
                        }
                    },
                ),
            )
        }

        // Video info overlay panel.
        if (videoInfoVisible) {
            VideoInfoPanel(
                visible = true,
                controller = controller,
                onDismiss = { videoInfoVisible = false },
            )
        }
    }
}

/** Which edge a vertical drag came from. */
enum class DragSide { LEFT, RIGHT }

/** Landscape ↔ portrait, which is what the orientation control offers. */
private fun nextOrientation(current: Int): Int =
    if (current == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    } else {
        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

/**
 * The video surface plus the gesture layers on top of it.
 *
 * Kept apart from the screen so the screen reads as composition. The surface is
 * an `AndroidView` because `PlayerView` is a `ViewGroup`; everything drawn on top
 * of it is Compose.
 */
@UnstableApi
@Composable
private fun PlayerSurface(
    controller: PlayerController,
    aspectRatioMode: AspectRatioMode,
    onTap: () -> Unit,
    onDoubleTap: (fraction: Float) -> Unit,
    onVerticalDrag: (side: DragSide, deltaDp: Float) -> Unit,
    onGestureLockToggle: () -> Unit,
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                resizeMode = when (aspectRatioMode) {
                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.ORIGINAL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                }
                player = controller.player
            }
        },
        update = { view ->
            view.resizeMode = when (aspectRatioMode) {
                AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                AspectRatioMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                AspectRatioMode.ORIGINAL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { offset -> onDoubleTap(offset.x / size.width) },
                )
            }
            // Horizontal drag on the surface: seek, committed on release.
            .pointerInput(Unit) {
                var accumulatedDp = 0f
                var startMs = 0L
                var wasPlaying = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumulatedDp = 0f
                        startMs = controller.player.currentPosition
                        wasPlaying = controller.player.isPlaying
                    },
                    onDragEnd = {
                        val target = PlayerPolicy.seekByDrag(
                            startMs,
                            accumulatedDp,
                            controller.durationMs,
                        )
                        if (target != null) {
                            controller.seekTo(target)
                            if (wasPlaying) controller.player.play()
                        }
                        accumulatedDp = 0f
                    },
                    onDragCancel = { accumulatedDp = 0f },
                ) { change, dragAmount ->
                    change.consume()
                    accumulatedDp += dragAmount / density
                }
            }
            // Vertical drag on edges: volume (right), brightness (left).
            .pointerInput(Unit) {
                var accumulatedDp = 0f
                var dragSide: DragSide? = null
                detectVerticalDragGestures(
                    onDragStart = {
                        dragSide = null
                        accumulatedDp = 0f
                    },
                    onDragEnd = {
                        dragSide = null
                        accumulatedDp = 0f
                    },
                    onDragCancel = {
                        dragSide = null
                        accumulatedDp = 0f
                    },
                ) { change, dragAmount ->
                    change.consume()
                    accumulatedDp += dragAmount / density
                    if (dragSide == null) {
                        dragSide = if (change.position.x < size.width / 2f) DragSide.LEFT else DragSide.RIGHT
                    }
                    dragSide?.let { side ->
                        onVerticalDrag(side, accumulatedDp)
                        accumulatedDp = 0f
                    }
                }
            }
            // Long press: toggle gesture lock.
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onGestureLockToggle() })
            }
    )
}
