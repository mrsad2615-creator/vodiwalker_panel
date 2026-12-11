package com.dynova.domain.engine

import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.PlaybackStatus

/**
 * Deterministic multi-player arbitration engine with hysteresis.
 *
 * Rules:
 * 1. Invalid / ERROR / STOPPED sessions never override an active or paused valid session.
 * 2. Explicit user manual selection wins as long as that session still exists, unless another
 *    session actively transitions into PLAYING after the user pinned a paused session.
 * 3. Among actively PLAYING sessions:
 *    - Retain the currently selected session if it is STILL playing (prevents jitter),
 *      unless a different session started playing noticeably more recently and the user has
 *      that new player as preferred, or current is only buffering.
 *    - Otherwise prefer preferredPlayerPackage, then most recently active.
 * 4. Hysteresis: when the primary session stops PLAYING (e.g., track boundary buffering or brief pause),
 *    hold onto it for [hysteresisMs] before falling back to another paused session — while STILL
 *    immediately promoting any other session that is genuinely PLAYING right now.
 * 5. If the current session disappears (app closed / MediaSession destroyed), immediately evaluate remaining sessions.
 */
class MultiSessionSelector {

    data class SelectionInput(
        val sessions: List<MediaSessionSummary>,
        val currentSessionKey: String?,
        val currentStoppedPlayingElapsedMs: Long?,
        val manualPinnedSessionKey: String?,
        val manualPinnedAtElapsedMs: Long,
        val preferredPackage: String,
        val hysteresisMs: Long,
        val nowElapsedMs: Long
    )

    data class SelectionOutput(
        val selectedSessionKey: String?,
        val clearManualPin: Boolean = false
    )

    fun select(input: SelectionInput): SelectionOutput {
        val viable = input.sessions.filter { session ->
            session.status != PlaybackStatus.ERROR
        }
        if (viable.isEmpty()) {
            return SelectionOutput(selectedSessionKey = null, clearManualPin = true)
        }

        val byKey = viable.associateBy { it.sessionKey }
        val playing = viable.filter { it.status == PlaybackStatus.PLAYING }
        val bufferingOrConnecting = viable.filter {
            it.status == PlaybackStatus.BUFFERING || it.status == PlaybackStatus.CONNECTING
        }

        // 1. Honor explicit user pin unless another session started playing AFTER the pin.
        // A pin whose session is gone or broken must be released, or the user is stuck
        // with a selection that no longer exists and no visible way to clear it.
        val pinned = input.manualPinnedSessionKey?.let { byKey[it] }
        if (input.manualPinnedSessionKey != null && pinned == null) {
            val rivalNow = playing.firstOrNull()
            return SelectionOutput(
                selectedSessionKey = rivalNow?.sessionKey,
                clearManualPin = true
            )
        }
        if (pinned != null) {
            if (pinned.isPlaying) {
                return SelectionOutput(selectedSessionKey = pinned.sessionKey)
            }
            val newerPlayingRival = playing.firstOrNull { rival ->
                rival.sessionKey != pinned.sessionKey &&
                    rival.lastActiveElapsedMs > input.manualPinnedAtElapsedMs
            }
            if (newerPlayingRival != null) {
                return SelectionOutput(
                    selectedSessionKey = newerPlayingRival.sessionKey,
                    clearManualPin = true
                )
            }
            return SelectionOutput(selectedSessionKey = pinned.sessionKey)
        }

        val current = input.currentSessionKey?.let { byKey[it] }

        // 2. Active PLAYING sessions always have priority
        if (playing.isNotEmpty()) {
            // If current is playing, stick with it unless another player is preferred AND playing,
            // or there is only one playing session.
            if (current != null && current.status == PlaybackStatus.PLAYING) {
                val preferredPlaying = if (input.preferredPackage.isNotBlank()) {
                    playing.firstOrNull { it.packageName == input.preferredPackage }
                } else null
                // Only take over when the preferred player is the more recently active of
                // the two. Requiring `>=` here meant a preferred player that had been
                // playing quietly in the background since before the current one started
                // could never win, which is the opposite of what "preferred player" means.
                if (preferredPlaying != null && preferredPlaying.sessionKey != current.sessionKey &&
                    preferredPlaying.lastActiveElapsedMs > current.lastActiveElapsedMs
                ) {
                    return SelectionOutput(selectedSessionKey = preferredPlaying.sessionKey)
                }
                return SelectionOutput(selectedSessionKey = current.sessionKey)
            }

            // Pick best playing session: preferred player first, then most recently active
            val winner = playing.sortedWith(
                compareByDescending<MediaSessionSummary> {
                    input.preferredPackage.isNotBlank() && it.packageName == input.preferredPackage
                }.thenByDescending { it.lastActiveElapsedMs }
            ).first()
            return SelectionOutput(selectedSessionKey = winner.sessionKey)
        }

        // 3. Hysteresis guard: keep current session during transient track changes / pauses
        if (current != null && current.status != PlaybackStatus.STOPPED) {
            val window = input.hysteresisMs.coerceAtLeast(0L)
            // A future stop timestamp is nonsense, and `now - stoppedAt` would be negative,
            // which `in 0L..window` excludes — correctly, but only by accident.
            val withinHysteresis = input.currentStoppedPlayingElapsedMs?.let { stoppedAt ->
                stoppedAt <= input.nowElapsedMs && (input.nowElapsedMs - stoppedAt) <= window
            } ?: false
            if (withinHysteresis || current.status == PlaybackStatus.BUFFERING) {
                return SelectionOutput(selectedSessionKey = current.sessionKey)
            }
        }

        // 4. Buffering/connecting sessions next
        if (bufferingOrConnecting.isNotEmpty()) {
            val winner = bufferingOrConnecting.sortedWith(
                compareByDescending<MediaSessionSummary> {
                    input.preferredPackage.isNotBlank() && it.packageName == input.preferredPackage
                }.thenByDescending { it.lastActiveElapsedMs }
            ).first()
            return SelectionOutput(selectedSessionKey = winner.sessionKey)
        }

        // 5. Remaining paused sessions (keep current if paused to avoid pointless switching unless preferred exists)
        val paused = viable.filter { it.status == PlaybackStatus.PAUSED }
        if (paused.isNotEmpty()) {
            if (input.preferredPackage.isNotBlank()) {
                paused.firstOrNull { it.packageName == input.preferredPackage }?.let {
                    return SelectionOutput(selectedSessionKey = it.sessionKey)
                }
            }
            if (current != null && current.status == PlaybackStatus.PAUSED) {
                return SelectionOutput(selectedSessionKey = current.sessionKey)
            }
            return SelectionOutput(
                selectedSessionKey = paused.maxByOrNull { it.lastActiveElapsedMs }?.sessionKey
            )
        }

        return SelectionOutput(selectedSessionKey = null)
    }
}
