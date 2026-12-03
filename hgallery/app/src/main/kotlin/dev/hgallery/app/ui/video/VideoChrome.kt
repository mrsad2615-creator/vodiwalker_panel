package dev.hgallery.app.ui.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hgallery.app.R
import dev.hgallery.app.ui.components.HgIconButton
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.icons.HgIcons
import dev.hgallery.app.ui.theme.PlayerIndicatorLabel
import dev.hgallery.app.ui.theme.TimecodeLabel
import androidx.media3.common.TrackGroup
import dev.hgallery.core.AspectRatioMode
import dev.hgallery.core.PlayerPolicy
import dev.hgallery.core.PlayerState
import dev.hgallery.core.RepeatMode

/** The translucent scrim the player's chrome sits on, at the reference's weight. */
private val ChromeScrim = Color(0x66000000)

/** The darker scrim used by the settings menu sheet. */
private val MenuScrim = Color(0xF01C1C1E)

/** The top row: close, title, orientation, menu. */
@Composable
fun PlayerTopBar(
    title: String,
    visible: Boolean,
    onClose: () -> Unit,
    onRotate: () -> Unit,
    onMenu: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(180)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(ChromeScrim)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HgIconButton(HgIcons.Close, stringResource(R.string.close), onClose, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                HgIconButton(
                    icon = HgIcons.Orientation,
                    contentDescription = stringResource(R.string.video_rotate),
                    onClick = onRotate,
                    tint = Color.White,
                )
                HgIconButton(
                    icon = HgIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = onMenu,
                    tint = Color.White,
                )
            }
        }
    }
}

/**
 * Everything the bottom bar needs to draw, as one value.
 *
 * `PlayerBottomBar` took fourteen parameters before this existed — detekt's
 * `LongParameterList` was correct that call sites had become unreadable, and a
 * value object also makes the bar trivially previewable.
 */
@androidx.compose.runtime.Immutable
data class PlayerTransport(
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val fraction: Float,
    val scrubbing: Boolean,
    val speed: Float,
    val fillScreen: Boolean,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val gestureLock: Boolean = false,
    val abRepeatActive: Boolean = false,
    val sleepTimerRemainingSeconds: (() -> Long?)? = null,
)

/** The callbacks the bottom bar fires. Grouped for the same reason as the state. */
@androidx.compose.runtime.Immutable
data class PlayerActions(
    val onTogglePlay: () -> Unit,
    val onScrubStart: () -> Unit,
    val onScrubMove: (Float) -> Unit,
    val onScrubEnd: () -> Unit,
    val onSpeed: (Float) -> Unit,
    val onFillScreen: () -> Unit,
    val onAspectRatio: (dev.hgallery.core.AspectRatioMode) -> Unit,
    val onRepeat: (dev.hgallery.core.RepeatMode) -> Unit,
    val onGestureLock: () -> Unit,
    val onAudioTrack: (Int) -> Unit,
    val onSubtitleTrack: (Int) -> Unit,
    val onAbRepeat: () -> Unit,
    val onSleepTimer: (Int) -> Unit,
    val onInfo: () -> Unit,
    val onFrameCapture: () -> Unit,
    val onPictureInPicture: () -> Unit,
    val onRetry: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
)

/** The thin progress line: thickens while held, grows a thumb only while held. */
@Composable
fun PlayerProgress(
    fraction: Float,
    scrubbing: Boolean,
    onStart: () -> Unit,
    onMove: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    val trackHeight = if (scrubbing) 4.dp else 2.5.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .testTag(HgTestTags.VIDEO_PROGRESS)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { onStart() },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() },
                ) { change, _ ->
                    change.consume()
                    onMove((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onStart()
                    onMove((offset.x / size.width).coerceIn(0f, 1f))
                    onEnd()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(trackHeight).background(Color.White.copy(alpha = 0.22f)))
        Box(Modifier.fillMaxWidth(fraction).height(trackHeight).background(Color.White))
        if (scrubbing) {
            Box(
                Modifier.fillMaxWidth(fraction).height(trackHeight),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(Modifier.size(13.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

/**
 * The bottom row: play/pause, timecode, speed, fill-screen, aspect ratio,
 * repeat, gesture lock, and the overflow menu.
 *
 * Takes plain values rather than the controller so it can be rendered in a
 * preview and driven from a test without constructing an `ExoPlayer`.
 */
@Composable
fun PlayerBottomBar(
    visible: Boolean,
    transport: PlayerTransport,
    actions: PlayerActions,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(180)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(ChromeScrim)
                .navigationBarsPadding()
                .padding(bottom = 6.dp),
        ) {
            PlayerProgress(
                fraction = transport.fraction,
                scrubbing = transport.scrubbing,
                onStart = actions.onScrubStart,
                onMove = actions.onScrubMove,
                onEnd = actions.onScrubEnd,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HgIconButton(
                    icon = if (transport.isPlaying) HgIcons.Pause else HgIcons.Play,
                    contentDescription = stringResource(
                        if (transport.isPlaying) R.string.video_pause else R.string.video_play,
                    ),
                    onClick = actions.onTogglePlay,
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_PLAY_PAUSE),
                )

                Text(
                    text = "${PlayerPolicy.timecode(transport.positionMs)} / " +
                        PlayerPolicy.timecode(transport.durationMs),
                    style = TimecodeLabel,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .testTag(HgTestTags.VIDEO_TIMECODE),
                )

                Spacer(Modifier.weight(1f))

                SpeedControl(speed = transport.speed, onPick = actions.onSpeed)

                AspectRatioControl(
                    modeLabel = PlayerPolicy.aspectRatioLabel(transport.aspectRatioMode),
                    onPick = actions.onAspectRatio,
                )

                RepeatControl(
                    modeLabel = PlayerPolicy.repeatLabel(transport.repeatMode),
                    onPick = actions.onRepeat,
                )

                AbRepeatControl(
                    active = transport.abRepeatActive,
                    onToggle = actions.onAbRepeat,
                )

                SleepTimerControl(
                    remainingSeconds = transport.sleepTimerRemainingSeconds,
                    onPick = actions.onSleepTimer,
                )

                GestureLockControl(
                    locked = transport.gestureLock,
                    onToggle = actions.onGestureLock,
                )

                HgIconButton(
                    icon = HgIcons.FillScreen,
                    contentDescription = stringResource(R.string.video_fill_screen),
                    onClick = actions.onFillScreen,
                    tint = if (transport.fillScreen) Color(0xFF0A84FF) else Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_FILL),
                )

                OverflowMenu(
                    onAudioTrack = actions.onAudioTrack,
                    onSubtitleTrack = actions.onSubtitleTrack,
                    onAbRepeat = actions.onAbRepeat,
                    onInfo = actions.onInfo,
                    onFrameCapture = actions.onFrameCapture,
                    onPictureInPicture = actions.onPictureInPicture,
                    onRetry = actions.onRetry,
                    onPrevious = actions.onPrevious,
                    onNext = actions.onNext,
                )
            }
        }
    }
}

/** The speed trigger and its anchored sheet. */
@Composable
private fun SpeedControl(speed: Float, onPick: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            text = PlayerPolicy.speedLabel(speed),
            style = TimecodeLabel,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { open = !open })
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag(HgTestTags.VIDEO_SPEED),
        )

        if (open) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MenuScrim)
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_SPEED_MENU),
            ) {
                PlayerPolicy.SPEEDS.forEach { option ->
                    val selected = option == speed
                    Text(
                        text = PlayerPolicy.speedLabel(option),
                        style = TimecodeLabel,
                        color = if (selected) Color(0xFF0A84FF) else Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(option) {
                                detectTapGestures {
                                    open = false
                                    onPick(option)
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

/** Aspect ratio trigger and its anchored sheet. */
@Composable
private fun AspectRatioControl(
    modeLabel: String,
    onPick: (dev.hgallery.core.AspectRatioMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            text = modeLabel,
            style = TimecodeLabel,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { open = !open })
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag(HgTestTags.VIDEO_ASPECT_RATIO),
        )

        if (open) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MenuScrim)
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_ASPECT_MENU),
            ) {
                dev.hgallery.core.AspectRatioMode.values().forEach { option ->
                    Text(
                        text = PlayerPolicy.aspectRatioLabel(option),
                        style = TimecodeLabel,
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(option) {
                                detectTapGestures {
                                    open = false
                                    onPick(option)
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

/** Repeat trigger and its anchored sheet. */
@Composable
private fun RepeatControl(
    modeLabel: String,
    onPick: (dev.hgallery.core.RepeatMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            text = modeLabel,
            style = TimecodeLabel,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { open = !open })
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag(HgTestTags.VIDEO_REPEAT),
        )

        if (open) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MenuScrim)
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_REPEAT_MENU),
            ) {
                dev.hgallery.core.RepeatMode.values().forEach { option ->
                    Text(
                        text = PlayerPolicy.repeatLabel(option),
                        style = TimecodeLabel,
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(option) {
                                detectTapGestures {
                                    open = false
                                    onPick(option)
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

/** Gesture lock toggle. */
@Composable
private fun GestureLockControl(locked: Boolean, onToggle: () -> Unit) {
    HgIconButton(
        icon = HgIcons.Lock,
        contentDescription = stringResource(
            if (locked) R.string.video_gesture_unlocked else R.string.video_gesture_lock,
        ),
        onClick = onToggle,
        tint = if (locked) Color(0xFF0A84FF) else Color.White,
        modifier = Modifier.testTag(HgTestTags.VIDEO_GESTURE_LOCK),
    )
}

/** A-B repeat toggle button. */
@Composable
private fun AbRepeatControl(active: Boolean, onToggle: () -> Unit) {
    HgIconButton(
        icon = HgIcons.AbRepeat,
        contentDescription = stringResource(
            if (active) R.string.video_ab_repeat_off else R.string.video_ab_repeat_on,
        ),
        onClick = onToggle,
        tint = if (active) Color(0xFF0A84FF) else Color.White,
        modifier = Modifier.testTag(HgTestTags.VIDEO_AB_REPEAT),
    )
}

/** Sleep timer control button. */
@Composable
private fun SleepTimerControl(
    remainingSeconds: (() -> Long?)?,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val remaining = remainingSeconds?.invoke()
    Box {
        HgIconButton(
            icon = HgIcons.SleepTimer,
            contentDescription = stringResource(
                if (remaining != null && remaining > 0) {
                    R.string.video_sleep_timer_active
                } else {
                    R.string.video_sleep_timer
                },
            ),
            onClick = { open = !open },
            tint = if (remaining != null && remaining > 0) Color(0xFF0A84FF) else Color.White,
            modifier = Modifier.testTag(HgTestTags.VIDEO_SLEEP_TIMER),
        )

        if (open) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MenuScrim)
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_SLEEP_TIMER_MENU),
            ) {
                listOf(1, 5, 10, 15, 30).forEach { minutes ->
                    Text(
                        text = "$minutes ${stringResource(R.string.video_sleep_timer_minutes)}",
                        style = TimecodeLabel,
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(minutes) {
                                detectTapGestures {
                                    open = false
                                    onPick(minutes)
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 11.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.video_sleep_timer_off),
                    style = TimecodeLabel,
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(0) {
                            detectTapGestures {
                                open = false
                                onPick(0)
                            }
                        }
                        .padding(horizontal = 22.dp, vertical = 11.dp),
                )
            }
        }
    }
}

/** Overflow menu with secondary actions. */
@Composable
private fun OverflowMenu(
    onAudioTrack: (Int) -> Unit,
    onSubtitleTrack: (Int) -> Unit,
    onAbRepeat: () -> Unit,
    onInfo: () -> Unit,
    onFrameCapture: () -> Unit,
    onPictureInPicture: () -> Unit,
    onRetry: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        HgIconButton(
            icon = HgIcons.More,
            contentDescription = stringResource(R.string.more_options),
            onClick = { open = !open },
            tint = Color.White,
            modifier = Modifier.testTag(HgTestTags.VIDEO_OVERFLOW),
        )

        if (open) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 44.dp, end = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MenuScrim)
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_OVERFLOW_MENU),
            ) {
                MenuItem(
                    icon = HgIcons.AudioTrack,
                    label = stringResource(R.string.video_audio_track),
                    onClick = { open = false; onAudioTrack(0) },
                )
                MenuItem(
                    icon = HgIcons.SubtitleTrack,
                    label = stringResource(R.string.video_subtitle_track),
                    onClick = { open = false; onSubtitleTrack(0) },
                )
                MenuItem(
                    icon = HgIcons.AbRepeat,
                    label = stringResource(R.string.video_ab_repeat_on),
                    onClick = { open = false; onAbRepeat() },
                )
                MenuItem(
                    icon = HgIcons.Info,
                    label = stringResource(R.string.video_info),
                    onClick = { open = false; onInfo() },
                )
                MenuItem(
                    icon = HgIcons.FrameCapture,
                    label = stringResource(R.string.video_frame_capture),
                    onClick = { open = false; onFrameCapture() },
                )
                MenuItem(
                    icon = HgIcons.PictureInPicture,
                    label = stringResource(R.string.video_picture_in_picture),
                    onClick = { open = false; onPictureInPicture() },
                )
                MenuItem(
                    icon = HgIcons.Retry,
                    label = stringResource(R.string.video_retry),
                    onClick = { open = false; onRetry() },
                )
                MenuItem(
                    icon = HgIcons.Previous,
                    label = stringResource(R.string.video_previous),
                    onClick = { open = false; onPrevious() },
                )
                MenuItem(
                    icon = HgIcons.Next,
                    label = stringResource(R.string.video_next),
                    onClick = { open = false; onNext() },
                )
            }
        }
    }
}

/** Audio track picker dialog. Shows available audio tracks. */
@Composable
fun AudioTrackPicker(
    visible: Boolean,
    trackGroups: List<TrackGroup>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
    ) {
        Text(
            text = stringResource(R.string.video_audio_track),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier.padding(16.dp),
        )
        trackGroups.forEachIndexed { index, group ->
            val tracks = group.trackGroups
            tracks.forEachIndexed { trackIndex, track ->
                Text(
                    text = track.format ?: stringResource(R.string.video_track_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selectedIndex == trackIndex) Color(0xFF0A84FF) else Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(trackIndex) {
                            detectTapGestures {
                                onSelect(trackIndex)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        HgIconButton(
            icon = HgIcons.Close,
            contentDescription = stringResource(R.string.close),
            onClick = onDismiss,
            tint = Color.White,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** Subtitle track picker dialog. Shows available subtitle tracks. */
@Composable
fun SubtitleTrackPicker(
    visible: Boolean,
    trackGroups: List<TrackGroup>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
    ) {
        Text(
            text = stringResource(R.string.video_subtitle_track),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier.padding(16.dp),
        )
        trackGroups.forEachIndexed { index, group ->
            val tracks = group.trackGroups
            tracks.forEachIndexed { trackIndex, track ->
                Text(
                    text = track.language ?: stringResource(R.string.video_track_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selectedIndex == trackIndex) Color(0xFF0A84FF) else Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(trackIndex) {
                            detectTapGestures {
                                onSelect(trackIndex)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        HgIconButton(
            icon = HgIcons.Close,
            contentDescription = stringResource(R.string.close),
            onClick = onDismiss,
            tint = Color.White,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** A single row inside the overflow menu. */
@Composable
private fun MenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}

/** The buffering spinner and the error copy. */
@Composable
fun PlayerStatusOverlay(state: PlayerState, showSpinner: Boolean) {
    if (showSpinner) {
        CircularProgressIndicator(
            color = Color.White,
            strokeWidth = 2.dp,
            modifier = Modifier.size(38.dp),
        )
    }
    if (state.hasError) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.video_cannot_play),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.video_cannot_play_body),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(16.dp))
            HgIconButton(
                icon = HgIcons.Retry,
                contentDescription = stringResource(R.string.video_retry),
                onClick = { },
                tint = Color.White,
            )
        }
    }
}

/** The centre play / replay disc shown only when playback is not running. */
@Composable
fun PlayerCentreButton(
    visible: Boolean,
    showReplay: Boolean,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(140)),
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.42f))
                .pointerInput(showReplay) {
                    detectTapGestures { onClick() }
                }
                .testTag(HgTestTags.VIDEO_CENTRE_BUTTON),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (showReplay) HgIcons.Restore else HgIcons.Play,
                contentDescription = stringResource(
                    if (showReplay) R.string.video_replay else R.string.video_play,
                ),
                tint = Color.White,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** The "+0:10" / "-0:10" hint that flashes after a double tap. */
@Composable
fun PlayerSkipHint(hintMs: Long) {
    AnimatedVisibility(
        visible = hintMs != 0L,
        enter = fadeIn(tween(90)),
        exit = fadeOut(tween(180)),
    ) {
        Text(
            text = if (hintMs >= 0) {
                "+${PlayerPolicy.timecode(hintMs)}"
            } else {
                "-${PlayerPolicy.timecode(-hintMs)}"
            },
            style = PlayerIndicatorLabel,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

/** Video information panel. Shows technical metadata about the current media. */
@Composable
fun VideoInfoPanel(
    visible: Boolean,
    controller: dev.hgallery.app.data.PlayerController,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f)),
    ) {
        Text(
            text = stringResource(R.string.video_info),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier.padding(16.dp),
        )
        Spacer(Modifier.height(8.dp))

        InfoRow(
            label = stringResource(R.string.video_info_duration),
            value = PlayerPolicy.timecode(controller.mediaDurationMs),
        )
        InfoRow(
            label = stringResource(R.string.video_info_position),
            value = PlayerPolicy.timecode(controller.mediaPositionMs),
        )
        InfoRow(
            label = stringResource(R.string.video_info_resolution),
            value = "${controller.videoWidth}x${controller.videoHeight}",
        )
        InfoRow(
            label = stringResource(R.string.video_info_buffered),
            value = "${controller.bufferedPercentage}%",
        )
        InfoRow(
            label = stringResource(R.string.video_info_playing),
            value = if (controller.isMediaPlaying) stringResource(R.string.video_yes) else stringResource(R.string.video_no),
        )

        Spacer(Modifier.height(16.dp))
        HgIconButton(
            icon = HgIcons.Close,
            contentDescription = stringResource(R.string.close),
            onClick = onDismiss,
            tint = Color.White,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** A single row in the video info panel. */
@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
