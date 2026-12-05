package dev.hgallery.app.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.hgallery.app.data.rememberPlayerController
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.HGalleryApplication
import dev.hgallery.core.MediaItem
import dev.hgallery.core.EndOfClip
import dev.hgallery.core.PlaybackQueue
import dev.hgallery.core.PlayerPolicy
import dev.hgallery.core.RepeatMode
import dev.hgallery.core.RepeatPolicy
import kotlinx.coroutines.delay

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
 *  - the progress line: a real scrub, with the timecode following the finger.
 */
/**
 * Every way a player leaves the clip it is showing.
 *
 * `VideoPlayerScreen` took seven parameters before this existed, which detekt's
 * `LongParameterList` flagged at the threshold: the call site had become a list of
 * lambdas with nothing on screen to say which was which. Grouping the three callbacks
 * also puts the two that move to another clip next to each other, which is where the
 * distinction between them matters -- `onSelectItem` is the strip and `onAdvance` is the
 * repeat mode, and they were once the same lambda doing both jobs.
 */
@androidx.compose.runtime.Immutable
data class VideoNavigation(
    /** The user picked a clip from the strip. Starts muted. */
    val onSelectItem: (Long) -> Unit,
    /** The repeat mode moved to another clip at the end of this one. Keeps the volume. */
    val onAdvance: (Long) -> Unit,
    val onClose: () -> Unit,
)

@UnstableApi
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    queue: PlaybackQueue,
    filmstripEnabled: Boolean,
    /**
     * What happens at the end of a clip. Replaces the old `autoplayNext` boolean, which
     * could not express "repeat this clip".
     */
    repeatMode: RepeatMode,
    /** Persists a mode the user selected in the player. */
    onRepeatModeChange: (RepeatMode) -> Unit,
    /**
     * How the user arrived at this clip.
     *
     * The screen does not decide the audio policy; it reports the path so
     * `PlayerPolicy` can. A tapped clip plays with sound and a swiped one does not.
     */
    entry: PlayerPolicy.Entry = PlayerPolicy.Entry.DIRECT,
    navigation: VideoNavigation,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    // A clip reached by swiping starts muted; a clip the user tapped keeps its sound, and
    // both start playing. The decision is in PlayerPolicy, so this line states it rather
    // than deciding it.
    val startMuted = PlayerPolicy.onArrival(entry).muted
    val controller = rememberPlayerController(item.uri, startMuted = startMuted)
    // The strip draws frames with the same bounded cache as every other screen.
    val app = LocalContext.current.applicationContext as HGalleryApplication
    val thumbnailStore = app.container.thumbnails

    // The strip's own mode. Compact is the default because the picture is the point.
    var filmstripExpanded by remember { mutableStateOf(false) }
    val showFilmstrip = filmstripEnabled && queue.size > 1

    var chromeVisible by remember { mutableStateOf(true) }
    var chromePinned by remember { mutableStateOf(false) }
    var fillScreen by remember { mutableStateOf(false) }

    // Whether there is anywhere to go. The strip and the transport both read this, so the
    // two cannot disagree about whether the current clip is the last one.
    val hasNext = queue.canGoNext(item.id)
    val hasPrevious = queue.canGoPrevious(item.id)

    // A new clip from the strip starts playing without a second tap: the user already said
    // "play this one" by choosing it. Only the first clip waits for a press, because
    // opening a video is a request to see it, not always a request for sound.
    var startedFromStrip by remember { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        if (startedFromStrip) controller.player.playWhenReady = true
        startedFromStrip = true
    }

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
    LaunchedEffect(chromeVisible, controller.state, controller.scrub, chromePinned, controller.isHolding) {
        val holding = controller.isHolding
        if (PlayerPolicy.shouldAutoHide(
                controller.state,
                controller.scrub != null,
                chromePinned,
                menuOpen = false,
                holding = holding,
            )
        ) {
            delay(PlayerPolicy.CHROME_TIMEOUT_MS)
            if (PlayerPolicy.shouldAutoHide(
                    controller.state,
                    controller.scrub != null,
                    chromePinned,
                    menuOpen = false,
                    holding = holding,
                )
            ) {
                chromeVisible = false
            }
        }
    }

    // What happens at the end of a clip. `reachedEnd` is the latch the controller already
    // sets, so this does not depend on polling the position and cannot fire twice for one
    // clip. The decision itself is in `RepeatPolicy`, which is where a test can reach it:
    // three modes and a wrap rule are exactly the kind of arithmetic that looks right in
    // a composable and is wrong at the boundaries, and the boundaries here are the last
    // clip of the queue and a one-clip queue.
    LaunchedEffect(controller.reachedEnd, item.id, repeatMode) {
        if (!controller.reachedEnd) return@LaunchedEffect
        val wrapped = RepeatPolicy.nextWithWrap(queue.items, item.id)
        when (val outcome = RepeatPolicy.onEnd(repeatMode, wrapped?.id)) {
            is EndOfClip.PlayNext -> navigation.onAdvance(outcome.id)
            EndOfClip.ReplayThis -> controller.replay()
            // The chrome is already revealed by the effect below, which shows replay.
            EndOfClip.DoNothing -> Unit
        }
    }

    // The display stays on while a clip is playing, and only then.
    //
    // This replaces a `FLAG_KEEP_SCREEN_ON` set once in `MainActivity.onCreate`, which kept
    // the phone awake for as long as the gallery was open. A player that lets the screen
    // sleep during playback is broken; a gallery that never sleeps is a battery complaint
    // nobody can diagnose. The flag belongs to the screen that needs it.
    KeepScreenOn(active = !controller.state.isPaused && !controller.released, controller = controller)

    // Playback stops when the app leaves the foreground, and starts again only if this is
    // what stopped it.
    //
    // Without this, pressing Home with a clip playing left the audio running with no
    // surface attached to the decoder -- the reported "sound but no picture". `ON_STOP`
    // rather than `ON_PAUSE`, because a paused-but-visible activity can still be on screen
    // behind a translucent panel and stopping the picture there would be a visible fault.
    // The pair is deliberately asymmetric: `resumeFromBackground` cannot start a clip the
    // user paused themselves.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controller.pauseForBackground()
                Lifecycle.Event.ON_START -> controller.resumeFromBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The skip hint is transient.
    LaunchedEffect(controller.hintAt) {
        if (controller.hintAt != 0L) {
            delay(700)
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
            fillScreen = fillScreen,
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
            onLongPressStart = { controller.setHold(true) },
            onLongPressEnd = { controller.setHold(false) },
        )

        // A long press plays fast, and the badge is the only thing that says so. Without
        // it the gesture is indistinguishable from the clip having been speeded up for some
        // other reason. It sits at the top of the player rather than in the centre, so it is
        // not mistaken for the status spinner or the skip hint, the two other overlays.
        Box(Modifier.align(Alignment.TopCenter)) {
            PlayerHoldBadge(visible = controller.isHolding)
        }

        Box(Modifier.align(Alignment.Center)) {
            PlayerStatusOverlay(controller.state, chrome.showSpinner)
        }

        Box(Modifier.align(Alignment.Center)) {
            PlayerSkipHint(controller.hintMs)
        }

        // The align() is not decoration. Without it this child is laid out at the
        // parent Box's top-start, so the 68 dp replay disc was drawn on top of the
        // close button in the top bar — visible in evidence/13-video-player.png,
        // where a restore glyph and an X occupy the same square.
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
                repeatMode = repeatMode,
                onCycleRepeat = {
                    onRepeatModeChange(repeatMode.next)
                    chromeVisible = true
                },
                onClose = navigation.onClose,
                onRotate = {
                    activity?.requestedOrientation = nextOrientation(activity.requestedOrientation)
                },
            )
        }

        // The strip and the transport bar share the bottom edge, in one column: the
        // strip sits above the bar and both appear and disappear with the chrome. A strip
        // that outlived the chrome would be the one element the user cannot dismiss.
        Box(Modifier.align(Alignment.BottomCenter)) {
            Column {
                if (showFilmstrip && chrome.visible) {
                    VideoFilmstrip(
                        queue = queue,
                        selectedId = item.id,
                        store = thumbnailStore,
                        expanded = filmstripExpanded,
                        onToggleExpanded = { filmstripExpanded = !filmstripExpanded },
                        onSelect = navigation.onSelectItem,
                    )
                }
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
                        muted = controller.muted,
                        repeatMode = repeatMode,
                        hasNext = hasNext,
                        hasPrevious = hasPrevious,
                    ),
                    actions = PlayerActions(
                        onTogglePlay = {
                            controller.togglePlay()
                            chromeVisible = true
                        },
                        onSkip = { delta ->
                            controller.skip(delta)
                            chromeVisible = true
                        },
                        // Moving to another clip from a button is a deliberate choice, so
                        // the clip that arrives keeps its sound: the same rule a tapped
                        // tile follows, and the reason `onSelectItem` exists. The strip is
                        // not involved, so nothing here mutes a clip the user asked for.
                        onNext = { queue.next(item.id)?.let { navigation.onSelectItem(it.id) } },
                        onPrevious = { queue.previous(item.id)?.let { navigation.onSelectItem(it.id) } },
                        onScrubStart = { controller.beginScrub() },
                        onScrubMove = { controller.moveScrub(it) },
                        onScrubEnd = { controller.endScrub() },
                        onSpeed = { controller.changeSpeed(it) },
                        onFillScreen = { fillScreen = !fillScreen },
                        onToggleMute = { controller.toggleMuted() },
                        // The cycle is the only place the order of modes is written, so
                        // the button and the setting cannot disagree about it.
                        onCycleRepeat = {
                            onRepeatModeChange(repeatMode.next)
                            chromeVisible = true
                        },
                    ),
                )
            }
        }
    }
}

/** Landscape ↔ portrait, which is what the orientation control offers. */
private fun nextOrientation(current: Int): Int =
    if (current == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    } else {
        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

/**
 * The video surface plus the two gesture layers on top of it.
 *
 * Kept apart from the screen so the screen reads as composition. The surface is
 * an `AndroidView` because `PlayerView` is a `ViewGroup`; everything drawn on top
 * of it is Compose.
 */
@UnstableApi
@Composable
private fun PlayerSurface(
    controller: dev.hgallery.app.data.PlayerController,
    fillScreen: Boolean,
    onTap: () -> Unit,
    onDoubleTap: (fraction: Float) -> Unit,
    onLongPressStart: () -> Unit,
    onLongPressEnd: () -> Unit,
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                player = controller.player
            }
        },
        update = { view ->
            // Re-assert the binding rather than assume it. The player is session-stable
            // now, so this is normally a no-op — and that is exactly why it is safe: it
            // costs one reference comparison and removes the whole class of defect where
            // the view and the controller end up pointing at different players. Sound
            // from one and a black rectangle from the other was that defect.
            if (!controller.released && view.player !== controller.player) {
                view.player = controller.player
            }
            view.resizeMode = if (fillScreen) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { offset -> onDoubleTap(offset.x / size.width) },
                    onLongPress = { onLongPressStart() },
                    // `detectTapGestures` has no long-press *release* callback. It does have
                    // `onPress`, which is a suspending scope that ends when the finger goes
                    // up, and that is the moment a hold stops being a hold. Suspending is
                    // why this is not a plain callback: `tryAwaitRelease` suspends until the
                    // release or the cancellation, so the speed is restored on both.
                    onPress = {
                        tryAwaitRelease()
                        onLongPressEnd()
                    },
                )
            }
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
                            controller.player.seekTo(target)
                            if (wasPlaying) controller.player.play()
                        }
                        accumulatedDp = 0f
                    },
                    onDragCancel = { accumulatedDp = 0f },
                ) { change, dragAmount ->
                    change.consume()
                    // px → dp so SEEK_MS_PER_DP is density-independent.
                    accumulatedDp += dragAmount / density
                }
            },
    )
}

/**
 * Keeps the display awake while [active], and releases the flag when it changes.
 *
 * ## Why the flag moved out of `MainActivity`
 *
 * It was set once in `onCreate` and never cleared, so the gallery kept the phone awake in the
 * grid, in Settings and on the permission screen. The flag is a property of what is on
 * screen, so it is added and removed with the thing that needs it.
 *
 * ## Why the window comes from the controller
 *
 * `LocalContext` inside a composition is usually a `ContextThemeWrapper`, not the activity,
 * so a cast here would silently do nothing and the screen would sleep mid-clip -- the same
 * class of fault as the one being fixed. `PlayerController` resolves the real window from the
 * context it was constructed with, which is the activity.
 *
 * `DisposableEffect` is what makes the removal reliable: leaving the player by any route --
 * the close button, Back, the composition being torn down -- runs `onDispose`. The effect
 * that owns a window flag should be the one defined by its teardown.
 */
// `controller.hostWindow` is reached through `PlayerController`, which is itself annotated
// `@UnstableApi` because it owns a media3 `ExoPlayer`. Touching any of its members therefore
// needs the same opt-in; the annotation is on the declaration rather than the call so the
// lint requirement is satisfied where the reference is written.
@UnstableApi
@Composable
private fun KeepScreenOn(active: Boolean, controller: dev.hgallery.app.data.PlayerController) {
    val window = controller.hostWindow ?: return
    DisposableEffect(window, active) {
        if (active) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            // Unconditional on the way out: this screen owns the flag for its whole
            // lifetime, so nothing else can be holding it when the player closes.
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
