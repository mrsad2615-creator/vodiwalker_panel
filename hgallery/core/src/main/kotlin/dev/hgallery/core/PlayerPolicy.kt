package dev.hgallery.core

/**
 * The rules of the video player's transport, written as a pure state machine.
 *
 * Everything here is the part that is easy to get subtly wrong and impossible to
 * unit-test once it lives inside a composable:
 *
 *  - a scrub must *not* be fought by the position updates still arriving from the
 *    player, or the thumb jumps back under the user's finger;
 *  - releasing a scrub must resume playback only if it was playing beforehand,
 *    otherwise pausing to seek silently starts the video;
 *  - "ended" must be distinguishable from "paused at the end", because one shows
 *    a replay button and the other shows play;
 *  - the chrome must not auto-hide while scrubbing, while paused, or while the
 *    speed menu is open.
 *
 * The Android layer only reports facts into this machine and reacts to its state.
 */
data class PlayerState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** True when the prepared media has an audio track; volume controls hide when not. */
    val hasAudio: Boolean = true,
    /** True when the source reports an error; the UI shows a retry affordance. */
    val hasError: Boolean = false,
    /** True when the player has no valid media item loaded. */
    val hasMedia: Boolean = true,
) {
    val isPaused: Boolean get() = !isPlaying && !hasError
}

/**
 * A drag along the progress bar.
 *
 * [wasPlayingBefore] is captured at the moment the finger went down, because that
 * is the only instant at which the intent is still knowable.
 */
data class Scrub(
    val positionMs: Long,
    val durationMs: Long,
    val wasPlayingBefore: Boolean,
) {
    /** 0f..1f, guarded against a zero or unknown duration. */
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** What the player chrome should draw right now. */
data class PlayerChrome(
    /** The full bar set, or just the "show controls" state. */
    val visible: Boolean,
    /** Position to draw: the scrub position while dragging, the player's otherwise. */
    val displayPositionMs: Long,
    val displayFraction: Float,
    /** True while the user's finger is down on the bar. */
    val scrubbing: Boolean,
    val showReplay: Boolean,
    val showSpinner: Boolean,
)

/** How the video fills the surface. */
enum class AspectRatioMode {
    /** Letterbox/pillarbox to fit within the surface (preserves aspect). */
    FIT,
    /** Crop to fill the surface (may clip edges). */
    FILL,
    /** Stretch to exactly fill the surface (distorts aspect). */
    STRETCH,
    /** Native resolution, no scaling. */
    ORIGINAL,
}

/** Repeat behaviour when playback reaches the end. */
enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

/** The gesture lock state. While locked, all surface gestures are ignored. */
data class GestureLock(val locked: Boolean = false)

/**
 * Auto-hide policy.
 *
 * A player that hides its controls while the user is reading the timecode is
 * annoying; a player whose controls never hide is unusable for watching. The rule
 * is therefore: hide only during uninterrupted playback, and only after
 * [CHROME_TIMEOUT_MS].
 */
object PlayerPolicy {

    const val CHROME_TIMEOUT_MS = 3_000L

    /** Speeds offered by the menu, in the order they are listed. */
    val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    /** Double-tap step, and the step of the +/-10 s buttons. */
    const val SKIP_SMALL_MS = 10_000L

    /** Horizontal drag on the video surface: how many ms per dp of travel. */
    const val SEEK_MS_PER_DP = 250f

    /** The shortest a seek can be and still be worth applying. */
    const val MIN_SEEK_DELTA_MS = 500L

    /** Vertical drag on the right edge: percent change per dp of travel. */
    const val VOLUME_BRIGHTNESS_PER_DP = 0.005f

    /** Minimum interval between double-tap seeks. */
    const val DOUBLE_TAP_INTERVAL_MS = 300L

    private const val MS_PER_SECOND = 1000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3600L

    /**
     * Speeds are rounded to this many steps per unit before being labelled, so
     * binary float noise (0.1f + 0.2f) cannot leak into "0.3x".
     */
    private const val SPEED_ROUNDING = 100f

    fun shouldAutoHide(
        state: PlayerState,
        scrubbing: Boolean,
        chromePinned: Boolean,
        menuOpen: Boolean,
        gestureLocked: Boolean = false,
    ): Boolean = state.isPlaying &&
        !state.isBuffering &&
        !state.hasError &&
        !scrubbing &&
        !chromePinned &&
        !menuOpen &&
        !gestureLocked

    /**
     * The chrome for a given instant.
     *
     * [positionMs] is the player's own position; it is *ignored* while [scrub] is
     * non-null, which is the whole point — otherwise the position updates that
     * arrive during a drag pull the thumb backwards.
     */
    fun chromeFor(
        state: PlayerState,
        positionMs: Long,
        durationMs: Long,
        scrub: Scrub?,
        visible: Boolean,
        reachedEnd: Boolean,
    ): PlayerChrome {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val effective = scrub?.positionMs ?: positionMs.coerceIn(0L, safeDuration.coerceAtLeast(0L))
        val fraction = if (safeDuration > 0L) {
            (effective.toFloat() / safeDuration).coerceIn(0f, 1f)
        } else {
            0f
        }
        return PlayerChrome(
            // While scrubbing the bar must stay on screen even if the auto-hide
            // timer fired a moment ago.
            visible = visible || scrub != null,
            displayPositionMs = effective,
            displayFraction = fraction,
            scrubbing = scrub != null,
            showReplay = reachedEnd && !state.isPlaying,
            showSpinner = state.isBuffering && !state.hasError,
        )
    }

    /** A scrub was released: what should the player do? */
    fun resumeAfterScrub(scrub: Scrub): Boolean = scrub.wasPlayingBefore

    /**
     * Applies a horizontal drag on the video surface.
     *
     * The result is clamped to the media, and a drag shorter than
     * [MIN_SEEK_DELTA_MS] is treated as a tap rather than a tiny seek.
     */
    fun seekByDrag(startMs: Long, deltaDp: Float, durationMs: Long): Long? {
        if (durationMs <= 0L) return null
        val deltaMs = (deltaDp * SEEK_MS_PER_DP).toLong()
        if (kotlin.math.abs(deltaMs) < MIN_SEEK_DELTA_MS) return null
        return (startMs + deltaMs).coerceIn(0L, durationMs)
    }

    /**
     * Applies a vertical drag on the right edge (volume or brightness).
     *
     * Returns the new clamped value in the 0f..1f range.
     */
    fun adjustVertical(current: Float, deltaDp: Float): Float =
        (current + deltaDp * VOLUME_BRIGHTNESS_PER_DP).coerceIn(0f, 1f)

    /** Formats a position for the timecode: `m:ss`, or `h:mm:ss` past an hour. */
    fun timecode(ms: Long): String {
        val safe = if (ms < 0L) 0L else ms
        val totalSeconds = safe / MS_PER_SECOND
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        val minutes = (totalSeconds / SECONDS_PER_MINUTE) % SECONDS_PER_MINUTE
        val hours = totalSeconds / SECONDS_PER_HOUR
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    /** The label for a speed: `1x`, `1.5x`, never `1.0x`. */
    fun speedLabel(speed: Float): String {
        val rounded = kotlin.math.round(speed * SPEED_ROUNDING) / SPEED_ROUNDING
        return if (rounded == rounded.toInt().toFloat()) {
            "${rounded.toInt()}x"
        } else {
            "${rounded.toString().trimEnd('0').trimEnd('.')}x"
        }
    }

    /** The label for an aspect-ratio mode. */
    fun aspectRatioLabel(mode: AspectRatioMode): String = when (mode) {
        AspectRatioMode.FIT -> "Fit"
        AspectRatioMode.FILL -> "Fill"
        AspectRatioMode.STRETCH -> "Stretch"
        AspectRatioMode.ORIGINAL -> "Original"
    }

    /** The label for a repeat mode. */
    fun repeatLabel(mode: RepeatMode): String = when (mode) {
        RepeatMode.OFF -> "Off"
        RepeatMode.ONE -> "One"
        RepeatMode.ALL -> "All"
    }

    /** The next repeat mode in the cycle. */
    fun nextRepeatMode(current: RepeatMode): RepeatMode = when (current) {
        RepeatMode.OFF -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.ALL
        RepeatMode.ALL -> RepeatMode.OFF
    }

    /**
     * Whether the player should repeat the current item after completion.
     */
    fun shouldRepeat(mode: RepeatMode, reachedEnd: Boolean, isSingleItem: Boolean): Boolean =
        when (mode) {
            RepeatMode.OFF -> false
            RepeatMode.ONE -> reachedEnd
            RepeatMode.ALL -> reachedEnd
        }
}
