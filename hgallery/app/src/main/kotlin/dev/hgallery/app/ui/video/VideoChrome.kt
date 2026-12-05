package dev.hgallery.app.ui.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import dev.hgallery.app.ui.motion.HgMotion
import dev.hgallery.app.ui.motion.rememberReduceMotion
import dev.hgallery.app.ui.theme.hgColors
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hgallery.app.R
import dev.hgallery.app.ui.components.HgIconButton
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.icons.HgIcons
import dev.hgallery.app.ui.theme.HgMetrics
import dev.hgallery.app.ui.theme.PlayerIndicatorLabel
import dev.hgallery.app.ui.theme.TimecodeLabel
import dev.hgallery.core.PlayerPolicy
import dev.hgallery.core.PlayerState
import dev.hgallery.core.RepeatMode

/**
 * The scrims behind the chrome.
 *
 * A flat 40% black over a bright frame gave white text about 2.4:1, which is below the
 * floor for body text. A vertical gradient is darker where the text sits and clear
 * where the picture matters, so the title stays readable without dimming the film.
 */
private val TopScrim = Brush.verticalGradient(
    listOf(Color(0xCC000000), Color(0x80000000), Color(0x00000000)),
)

private val BottomScrim = Brush.verticalGradient(
    listOf(Color(0x00000000), Color(0x99000000), Color(0xD9000000)),
)

/**
 * The top row: close, title, orientation.
 *
 * Split out of `VideoPlayerScreen` so the screen is composition of named parts
 * rather than one long function; detekt's `LongMethod` was flagging a real
 * readability problem, not a style preference.
 */
@Composable
fun PlayerTopBar(
    title: String,
    visible: Boolean,
    repeatMode: RepeatMode,
    onCycleRepeat: () -> Unit,
    onClose: () -> Unit,
    onRotate: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        // The top bar drops in from above and leaves upward, so the direction matches
        // where it came from. A cross-fade alone reads as a flicker.
        enter = fadeIn(tween(140)) + slideInVertically(tween(180, easing = HgMotion.emphasizedDecelerate)) { -it },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(160, easing = HgMotion.emphasizedAccelerate)) { -it },
    ) {
        // Order matters: the scrim is drawn on the full-bleed surface and the *content* is
        // inset. `.background(...).statusBarsPadding()` draws the gradient on a box that has
        // already been shrunk by the inset, leaving the strip behind the status bar black.
        //
        // The side insets are not decoration. In landscape the system navigation bar is
        // vertical and on the right, and `enableEdgeToEdge()` means the composition extends
        // under it: without `safeDrawingPadding` on the horizontal axis the rotate and
        // full-screen controls sit underneath the navigation buttons, which is what the
        // landscape screenshot of the player showed.
        Column(
            Modifier
                .fillMaxWidth()
                .background(TopScrim)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ),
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
                RepeatControl(mode = repeatMode, onCycle = onCycleRepeat)

                HgIconButton(
                    icon = HgIcons.Orientation,
                    contentDescription = stringResource(R.string.video_rotate),
                    onClick = onRotate,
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
    /** True while the player's volume is zero. */
    val muted: Boolean,
    /** What happens at the end of this clip. Drawn as the state of the repeat control. */
    val repeatMode: RepeatMode,
    /**
     * Whether there is another clip after this one.
     *
     * The control is disabled rather than hidden. A button that appears and disappears
     * makes the row reflow under the user's finger; a disabled one says "this is the last
     * clip" without moving anything.
     */
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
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
    val onToggleMute: () -> Unit,
    /** Steps the repeat mode to its next value. */
    val onCycleRepeat: () -> Unit,
    /** Seeks by a signed number of milliseconds. The hint is drawn by the screen. */
    val onSkip: (Long) -> Unit = {},
    /** Moves to the next clip in the queue. The player's own end-of-clip rule does not apply. */
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
)

/**
 * The repeat control: one icon that states the current mode and one tap that steps it.
 *
 * ## Why it is in the top bar and not the transport bar
 *
 * The transport bar is already at its width limit. On a 320 dp screen its trailing
 * controls are the mute button (48), the speed chip (about 42 drawn plus its padding),
 * and the fill button (48), which with the leading play button and the timecode leaves
 * almost nothing for the title. A fourth 48 dp control overflowed the row. The top bar
 * has a title that ellipsises, so it can absorb a new control; the transport bar cannot.
 *
 * ## Why the mode is a letter and not a shape
 *
 * At 24 dp, a repeat glyph with a numeral inside is a smudge. The glyph says "repeat";
 * the small label beside it says which repeat. Off draws no label at all and uses the
 * secondary white, so the three states are distinguishable at a glance and the resting
 * state is visibly the quiet one.
 */
@Composable
private fun RepeatControl(mode: RepeatMode, onCycle: () -> Unit) {
    val label = when (mode) {
        RepeatMode.OFF -> ""
        RepeatMode.ALL -> stringResource(R.string.video_repeat_all)
        RepeatMode.ONE -> stringResource(R.string.video_repeat_one)
    }
    val description = when (mode) {
        RepeatMode.OFF -> stringResource(R.string.video_repeat_off_desc)
        RepeatMode.ALL -> stringResource(R.string.video_repeat_all_desc)
        RepeatMode.ONE -> stringResource(R.string.video_repeat_one_desc)
    }
    Row(
        modifier = Modifier
            .height(HgMetrics.MinTouchTarget)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onCycle)
            .semantics { contentDescription = description }
            .padding(start = 12.dp, end = 12.dp)
            .testTag(HgTestTags.VIDEO_REPEAT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = HgIcons.Repeat,
            contentDescription = null,
            tint = if (mode == RepeatMode.OFF) Color.White.copy(alpha = 0.72f) else hgColors.accentWarm,
            modifier = Modifier.size(20.dp),
        )
        if (label.isNotEmpty()) {
            Text(
                text = label,
                style = PlayerIndicatorLabel,
                color = hgColors.accentWarm,
                modifier = Modifier.padding(start = 3.dp),
            )
        }
    }
}

/**
 * The progress line.
 *
 * ## What changed
 *
 * It used to be two rectangles. A rectangle does not say "drag me": the thumb appeared
 * only after the finger was already down, so the only way to learn the control was to
 * try it. The track is now a rounded capsule with a thumb that is always present, small
 * at rest and larger while held, and the played portion grows under a spring so a tap
 * to seek shows movement instead of a jump.
 *
 * The track thickens from 3 dp to 5 dp while held, which is the reference's behaviour
 * and also enlarges the target exactly when the user has committed to using it.
 */
@Composable
fun PlayerProgress(
    fraction: Float,
    scrubbing: Boolean,
    onStart: () -> Unit,
    onMove: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val playedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        // While a finger is on the line the value must follow it exactly; a spring
        // there would lag behind the finger and feel broken.
        animationSpec = if (scrubbing) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            HgMotion.defaultEffects<Float>(reduceMotion)
        },
        label = "playedFraction",
    )
    val trackHeight by animateDpAsState(
        targetValue = if (scrubbing) 5.dp else 3.dp,
        animationSpec = HgMotion.fastSpatial(reduceMotion),
        label = "trackHeight",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (scrubbing) 16.dp else 9.dp,
        animationSpec = HgMotion.fastSpatial(reduceMotion),
        label = "thumbSize",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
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
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.26f)),
        )
        Box(
            Modifier
                .fillMaxWidth(playedFraction)
                .padding(start = 12.dp)
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White),
        )
        // The thumb rides the end of the played portion. It is offset from the same
        // 12 dp inset as the track, or it would sit outside the bar at 0%.
        Box(
            Modifier
                .fillMaxWidth(playedFraction)
                .padding(start = 12.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .shadow(elevation = 3.dp, shape = CircleShape),
            )
        }
    }
}

/**
 * The rate badge shown while a long press is playing the clip fast.
 *
 * It exists because a gesture with no visible result is indistinguishable from a fault:
 * the picture is moving faster and nothing on screen says why. Dismissing a hold by
 * lifting a finger is the natural end of it, so this has no close control.
 */
@Composable
fun PlayerHoldBadge(visible: Boolean) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(120)), exit = fadeOut(tween(180))) {
        Row(
            modifier = Modifier
                .padding(top = 72.dp)
                .clip(RoundedCornerShape(50))
                .background(hgColors.scrim)
                .padding(horizontal = 16.dp, vertical = 9.dp)
                .testTag(HgTestTags.VIDEO_HOLD_BADGE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = HgIcons.Forward10,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.video_hold_speed),
                style = TimecodeLabel,
                color = Color.White,
            )
        }
    }
}

/**
 * The bottom row: play/pause, timecode, speed, fill-screen.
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
        enter = fadeIn(tween(140)) + slideInVertically(tween(200, easing = HgMotion.emphasizedDecelerate)) { it },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(160, easing = HgMotion.emphasizedAccelerate)) { it },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(BottomScrim)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(bottom = 6.dp),
        ) {
            PlayerProgress(
                fraction = transport.fraction,
                scrubbing = transport.scrubbing,
                onStart = actions.onScrubStart,
                onMove = actions.onScrubMove,
                onEnd = actions.onScrubEnd,
            )

            // Two lines, because one does not fit and never did.
            //
            // Five transport controls at the 48 dp minimum touch target are 240 dp on their
            // own; a timecode, the speed pill and two more icons add about 220, against
            // 300 dp of usable width on this project's 320 dp target. A single row therefore
            // clipped the right-hand group off the edge -- `PlayerTransportTest` failed on
            // exactly that, reporting `VIDEO_MUTE` as "not displayed" on a composed player
            // screen. Shrinking the targets to fit would trade an invisible control for a
            // mis-tappable one, which is worse.
            //
            // The row now does what every transport with more controls than width does: the
            // values go on top, the controls underneath, and the transport buttons stay
            // together and keep their left-to-right order.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${PlayerPolicy.timecode(transport.positionMs)} / " +
                        PlayerPolicy.timecode(transport.durationMs),
                    style = TimecodeLabel,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.testTag(HgTestTags.VIDEO_TIMECODE),
                )

                Spacer(Modifier.weight(1f))

                SpeedControl(speed = transport.speed, onPick = actions.onSpeed)

                HgIconButton(
                    icon = if (transport.muted) HgIcons.SoundOff else HgIcons.SoundOn,
                    contentDescription = stringResource(
                        if (transport.muted) R.string.video_unmute else R.string.video_mute,
                    ),
                    onClick = actions.onToggleMute,
                    tint = if (transport.muted) hgColors.accentWarm else Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_MUTE),
                )

                HgIconButton(
                    icon = HgIcons.FillScreen,
                    contentDescription = stringResource(R.string.video_fill_screen),
                    onClick = actions.onFillScreen,
                    tint = if (transport.fillScreen) hgColors.accentWarm else Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_FILL),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HgIconButton(
                    icon = HgIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.video_previous),
                    onClick = actions.onPrevious,
                    enabled = transport.hasPrevious,
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_PREVIOUS),
                )

                HgIconButton(
                    icon = HgIcons.Rewind10,
                    contentDescription = stringResource(R.string.video_rewind),
                    onClick = { actions.onSkip(-PlayerPolicy.SKIP_SMALL_MS) },
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_REWIND),
                )

                HgIconButton(
                    icon = if (transport.isPlaying) HgIcons.Pause else HgIcons.Play,
                    contentDescription = stringResource(
                        if (transport.isPlaying) R.string.video_pause else R.string.video_play,
                    ),
                    onClick = actions.onTogglePlay,
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_PLAY_PAUSE),
                )

                HgIconButton(
                    icon = HgIcons.Forward10,
                    contentDescription = stringResource(R.string.video_forward),
                    onClick = { actions.onSkip(PlayerPolicy.SKIP_SMALL_MS) },
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_FORWARD),
                )

                HgIconButton(
                    icon = HgIcons.SkipNext,
                    contentDescription = stringResource(R.string.video_next),
                    onClick = actions.onNext,
                    enabled = transport.hasNext,
                    tint = Color.White,
                    modifier = Modifier.testTag(HgTestTags.VIDEO_NEXT),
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
                    .background(Color(0xF01C1C1E))
                    .padding(vertical = 6.dp)
                    .testTag(HgTestTags.VIDEO_SPEED_MENU),
            ) {
                PlayerPolicy.SPEEDS.forEach { option ->
                    val selected = option == speed
                    Text(
                        text = PlayerPolicy.speedLabel(option),
                        style = TimecodeLabel,
                        color = if (selected) hgColors.accentWarm else Color.White,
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
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .testTag(HgTestTags.VIDEO_SKIP_HINT),
        )
    }
}
