package com.dynova.domain.engine

import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import kotlin.math.max

/**
 * When the island is allowed to close itself, and when it must be woken up.
 *
 * Two decisions that until now lived inside `IslandCoordinator` — a class that owns
 * coroutine scopes, repositories and Android haptics, so neither decision could be
 * exercised without all of that. Both are pure: they read numbers and flags and return a
 * number. Everything that actually delays or launches stays in the coordinator.
 */
object IslandTimingPolicy {

    /** Longest the expiry wake may sleep before re-checking, independent of the reading. */
    const val EXPIRY_SLACK_MS = 30L

    /** Floor for the expiry wake, so a stale reading can never spin the loop. */
    const val MIN_EXPIRY_WAIT_MS = 35L

    /**
     * Everything that can suppress an auto-collapse.
     *
     * These are the reasons an expanded island must stay open even though its timer ran
     * out. Each one has bitten a real product: collapsing under a half-typed reply, under a
     * finger that is still on a slider, under a ringing call, and mid-demo.
     */
    data class AutoCollapseGuard(
        val replyComposerOpen: Boolean = false,
        val userInteractingWithControl: Boolean = false,
        val cinemaRunning: Boolean = false,
        val isTestModeActive: Boolean = false,
        val incomingCall: Boolean = false
    )

    /**
     * How long the expanded card may sit untouched before it tucks itself away, in
     * milliseconds — or `null` when it must not close at all.
     *
     * `null` is the answer in three separate situations, and they are not the same thing:
     *
     * - the island is not open, so there is nothing to collapse;
     * - the user disabled it (`autoCollapseExpandedSeconds <= 0`);
     * - something is holding it open right now ([guard]).
     */
    fun autoCollapseDelayMs(
        presentation: IslandPresentation,
        autoCollapseExpandedSeconds: Int,
        guard: AutoCollapseGuard = AutoCollapseGuard()
    ): Long? {
        val isOpen = presentation.displayState == IslandDisplayState.EXPANDED ||
            presentation.displayState == IslandDisplayState.INTERACTIVE
        if (!isOpen) return null
        if (autoCollapseExpandedSeconds <= 0) return null

        if (guard.replyComposerOpen) return null
        if (guard.userInteractingWithControl) return null
        if (guard.cinemaRunning) return null
        if (guard.isTestModeActive || presentation.isTestModeActive) return null
        if (guard.incomingCall) return null

        // An incoming call is also readable from the presentation itself, so a caller that
        // forgets to set the guard cannot collapse a ringing phone away.
        val call = presentation.primaryActivity as? IslandActivity.Call
        if (call != null && call.callStatus == CallStatus.INCOMING) return null

        return autoCollapseExpandedSeconds * 1_000L
    }

    /**
     * How long to sleep before re-arbitrating, given the moment the island says something
     * expires.
     *
     * `null` means nothing is scheduled — no expiry, an expiry already in the past that the
     * caller is dealing with, or the `Long.MAX_VALUE` sentinel the engine uses for "never".
     *
     * The result never returns a value below [MIN_EXPIRY_WAIT_MS]: a reading that is
     * microseconds away would otherwise produce a zero-delay wake, which on a busy main
     * thread is a spin rather than a timer.
     */
    fun expiryWaitMs(nextExpiryElapsedMs: Long?, nowElapsedMs: Long): Long? {
        if (nextExpiryElapsedMs == null) return null
        if (nextExpiryElapsedMs <= 0L) return null
        if (nextExpiryElapsedMs == Long.MAX_VALUE) return null
        val wait = (nextExpiryElapsedMs - nowElapsedMs + EXPIRY_SLACK_MS)
        return max(wait, MIN_EXPIRY_WAIT_MS)
    }

    /**
     * Whether a collapse that was scheduled should still happen when the delay elapses.
     *
     * The guards are re-read at fire time, not only at schedule time: a reply box can open
     * during the wait. This is the "did anything happen while we were asleep" question.
     */
    fun shouldStillCollapse(guard: AutoCollapseGuard): Boolean =
        !guard.replyComposerOpen &&
            !guard.userInteractingWithControl &&
            !guard.cinemaRunning &&
            !guard.incomingCall
}
