package com.dynova.domain.engine

import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.PlaybackStatus
import kotlin.math.roundToLong

data class PlaybackProgressSnapshot(
    val currentPositionMs: Long,
    val durationMs: Long?,
    val remainingMs: Long?,
    val fraction: Float,
    val isDurationKnown: Boolean,
    val isPlaying: Boolean
)

/**
 * Precision, allocation-light playback position calculator driven by SystemClock.elapsedRealtime().
 *
 * Guarantees:
 * - Never returns negative elapsed or remaining time.
 * - Never exceeds track duration when duration is known (> 0).
 * - Freezes cleanly on pause, buffer, stop, or error.
 * - Scales delta accurately with playbackSpeed.
 * - Handles unknown/live-stream durations cleanly without fabricating numbers.
 * - Reconciles optimistic user seek requests against asynchronous MediaController callbacks.
 */
object PlaybackPositionCalculator {

    private const val SEEK_RECONCILE_WINDOW_MS = 1_500L
    private const val MAX_REASONABLE_SPEED = 8.0f

    fun compute(
        music: IslandActivity.Music,
        nowElapsedMs: Long,
        pendingSeekTargetMs: Long? = null,
        pendingSeekIssuedElapsedMs: Long = 0L
    ): PlaybackProgressSnapshot {
        val knownDuration = music.durationMs?.takeIf { it > 0L }
        val isPlaying = music.status == PlaybackStatus.PLAYING

        // Check if an optimistic seek was very recently issued and callback hasn't arrived yet
        val usePendingSeek = pendingSeekTargetMs != null &&
            nowElapsedMs >= pendingSeekIssuedElapsedMs &&
            (nowElapsedMs - pendingSeekIssuedElapsedMs) <= SEEK_RECONCILE_WINDOW_MS &&
            music.positionUpdateElapsedMs < pendingSeekIssuedElapsedMs

        val anchorPosition = (
            if (usePendingSeek) pendingSeekTargetMs ?: music.basePositionMs else music.basePositionMs
            ).coerceAtLeast(0L)
        val anchorElapsed = if (usePendingSeek) pendingSeekIssuedElapsedMs else music.positionUpdateElapsedMs

        val effectiveSpeed = when {
            !isPlaying -> 0f
            music.playbackSpeed.isNaN() || music.playbackSpeed.isInfinite() -> 1.0f
            music.playbackSpeed <= 0f -> 1.0f
            else -> music.playbackSpeed.coerceAtMost(MAX_REASONABLE_SPEED)
        }

        val elapsedDeltaMs = if (isPlaying && anchorElapsed > 0L && nowElapsedMs > anchorElapsed) {
            (nowElapsedMs - anchorElapsed)
        } else {
            0L
        }

        val advancedMs = (elapsedDeltaMs.toDouble() * effectiveSpeed.toDouble()).roundToLong()
            .coerceAtLeast(0L)

        val unclampedPosition = (anchorPosition + advancedMs).coerceAtLeast(0L)
        val clampedPosition = if (knownDuration != null) {
            unclampedPosition.coerceIn(0L, knownDuration)
        } else {
            unclampedPosition
        }

        val remaining = knownDuration?.let { (it - clampedPosition).coerceAtLeast(0L) }
        val fraction = if (knownDuration != null && knownDuration > 0L) {
            (clampedPosition.toDouble() / knownDuration.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        return PlaybackProgressSnapshot(
            currentPositionMs = clampedPosition,
            durationMs = knownDuration,
            remainingMs = remaining,
            fraction = fraction,
            isDurationKnown = knownDuration != null,
            isPlaying = isPlaying
        )
    }

    /**
     * Normalizes an incoming raw timestamp reported by PlaybackState.lastPositionUpdateTime.
     * Some third-party players report 0 or epoch wall-clock instead of elapsedRealtime;
     * in those cases we anchor safely to nowElapsedMs to avoid runaway offsets.
     */
    fun sanitizeUpdateElapsedTime(reportedElapsedMs: Long, nowElapsedMs: Long): Long {
        if (reportedElapsedMs <= 0L) return nowElapsedMs
        // Reject future timestamps (> 500ms clock skew) or obviously wall-clock timestamps
        if (reportedElapsedMs > nowElapsedMs + 500L) return nowElapsedMs
        return reportedElapsedMs
    }

    fun clampSeekTarget(targetMs: Long, durationMs: Long?): Long {
        val nonNegative = targetMs.coerceAtLeast(0L)
        val validDuration = durationMs?.takeIf { it > 0L } ?: return nonNegative
        return nonNegative.coerceAtMost(validDuration)
    }
}
