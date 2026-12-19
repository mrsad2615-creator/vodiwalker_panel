package com.dynova.domain.engine

import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.TimerMode

/**
 * The countdown and stopwatch state machine, with no clocks and no coroutines.
 *
 * `TimerEngineImpl` used to own all of this inline, interleaved with disk checkpoints, a
 * completion coroutine and haptic callbacks. That made every rule here untestable without
 * running a real scheduler, and it meant the transitions were re-derived by hand in three
 * places (the engine, the notification renderer and the Compose preview).
 *
 * Every function takes the current timer and the current instant and returns the next one.
 * Nothing here reads a clock, allocates a job or touches storage, so the whole timer
 * behaves identically in a unit test, in a preview and on a phone.
 *
 * The three states a countdown can be in are not flags to be toggled — they are
 * `running`, `paused` and `finished`, and the transitions between them are:
 *
 *     start ──▶ running ──pause──▶ paused ──resume──▶ running ──elapse──▶ finished
 *                  ▲                │                                      │
 *                  └────resume──────┘                        +1 min ───────┘
 *
 * `reset` returns either mode to a paused start from the current instant. `finished` is
 * terminal for the countdown: only `reset` and `addOneMinute` leave it.
 */
object TimerStateMachine {

    /** A countdown inside this window of its end is drawn in the "finishing" face. */
    const val FINISHING_SOON_THRESHOLD_MS = 15_000L

    /**
     * The shortest countdown that can be started.
     *
     * A 10 ms timer is unusable: it completes before the island has finished animating in,
     * so the user sees a flash and a vibration with nothing in between.
     */
    const val MIN_COUNTDOWN_MS = 1_000L

    /** The extension applied by the "+1 min" action. */
    const val EXTRA_MINUTE_MS = 60_000L

    /**
     * The wake interval once a countdown is inside the finishing window.
     *
     * The displayed number only changes once a second, but the countdown must stop *at*
     * zero rather than up to a second after it, so the loop runs four times a second.
     */
    const val FAST_TICK_MS = 250L

    /** The longest the completion loop may sleep while a countdown is still far away. */
    const val MAX_LONG_SLEEP_MS = 5_000L

    /** No wake is ever scheduled closer than this, or the loop becomes a busy spin. */
    const val MIN_SLEEP_MS = 50L

    // ---------------------------------------------------------------- construction

    /**
     * A fresh running countdown, ending [durationMs] from [now].
     *
     * The duration is raised to [MIN_COUNTDOWN_MS] rather than rejected, so a caller that
     * passes a computed sub-second value still gets a timer the user can see and cancel.
     * A blank label is normalised to null so the UI has one "no label" case to handle.
     */
    fun startCountdown(nowElapsedMs: Long, durationMs: Long, label: String?): IslandActivity.Timer {
        val safeDuration = durationMs.coerceAtLeast(MIN_COUNTDOWN_MS)
        return IslandActivity.Timer(
            timerId = "cd_$nowElapsedMs",
            mode = TimerMode.COUNTDOWN,
            label = label?.trim()?.takeIf { it.isNotBlank() },
            totalDurationMs = safeDuration,
            targetElapsedMs = nowElapsedMs + safeDuration,
            startElapsedMs = nowElapsedMs,
            accumulatedMs = safeDuration,
            isRunning = true,
            isFinished = false,
            isFinishingSoon = safeDuration <= FINISHING_SOON_THRESHOLD_MS
        )
    }

    /**
     * A fresh running stopwatch, counting up from zero.
     *
     * A stopwatch has no target: `totalDurationMs` and `targetElapsedMs` stay at zero and
     * the elapsed time is `accumulatedMs` plus the current run.
     */
    fun startStopwatch(nowElapsedMs: Long, label: String?): IslandActivity.Timer =
        IslandActivity.Timer(
            timerId = "sw_$nowElapsedMs",
            mode = TimerMode.STOPWATCH,
            label = label?.trim()?.takeIf { it.isNotBlank() },
            totalDurationMs = 0L,
            targetElapsedMs = 0L,
            startElapsedMs = nowElapsedMs,
            accumulatedMs = 0L,
            isRunning = true,
            isFinished = false,
            isFinishingSoon = false
        )

    // ---------------------------------------------------------------- transitions

    /**
     * The single pause/resume control, which doubles as the dismiss control once a
     * countdown has finished.
     *
     * Returns null when the timer should be cleared — that is the finished case, where the
     * obvious next action for the user is "go away", not "resume a zero-length timer".
     *
     * Pausing a countdown stores the remaining time in `accumulatedMs` and moves the target
     * to the same distance from the current instant. That way a paused timer's target is
     * always "now + remaining", and resuming only has to recompute it.
     */
    fun toggle(current: IslandActivity.Timer, nowElapsedMs: Long): IslandActivity.Timer? {
        if (current.isFinished) return null
        return when (current.mode) {
            TimerMode.COUNTDOWN -> if (current.isRunning) {
                val remaining = (current.targetElapsedMs - nowElapsedMs).coerceAtLeast(0L)
                current.copy(
                    isRunning = false,
                    accumulatedMs = remaining,
                    targetElapsedMs = nowElapsedMs + remaining,
                    isFinishingSoon = remaining in 1L..FINISHING_SOON_THRESHOLD_MS
                )
            } else {
                // The floor keeps a countdown that was already at zero from resuming into an
                // instant completion, which reads to the user as "the button did nothing".
                // The accumulator must be written back too: a timer paused at exactly zero
                // used to resume with a one-second target but a zero accumulator, and every
                // renderer reads the accumulator while paused — so the UI still showed 0:00
                // and the timer completed one tick later anyway.
                val remaining = current.accumulatedMs.coerceAtLeast(MIN_COUNTDOWN_MS)
                current.copy(
                    isRunning = true,
                    startElapsedMs = nowElapsedMs,
                    accumulatedMs = remaining,
                    targetElapsedMs = nowElapsedMs + remaining,
                    isFinishingSoon = remaining <= FINISHING_SOON_THRESHOLD_MS
                )
            }

            TimerMode.STOPWATCH -> if (current.isRunning) {
                val total = current.accumulatedMs + (nowElapsedMs - current.startElapsedMs).coerceAtLeast(0L)
                current.copy(isRunning = false, accumulatedMs = total)
            } else {
                current.copy(isRunning = true, startElapsedMs = nowElapsedMs)
            }
        }
    }

    /**
     * Extends a countdown by one minute.
     *
     * A stopwatch ignores this: it has no end to move. A finished countdown is revived
     * rather than extended, because its remaining time is zero and adding to zero would
     * leave it finished; the user asking for "one more minute" after the oven beeps means
     * they want a running minute.
     */
    fun addOneMinute(current: IslandActivity.Timer, nowElapsedMs: Long): IslandActivity.Timer {
        if (current.mode != TimerMode.COUNTDOWN) return current
        return when {
            current.isFinished -> current.copy(
                totalDurationMs = current.totalDurationMs + EXTRA_MINUTE_MS,
                targetElapsedMs = nowElapsedMs + EXTRA_MINUTE_MS,
                startElapsedMs = nowElapsedMs,
                accumulatedMs = EXTRA_MINUTE_MS,
                isRunning = true,
                isFinished = false,
                isFinishingSoon = false
            )

            current.isRunning -> {
                val newTarget = current.targetElapsedMs + EXTRA_MINUTE_MS
                val remaining = (newTarget - nowElapsedMs).coerceAtLeast(0L)
                current.copy(
                    totalDurationMs = current.totalDurationMs + EXTRA_MINUTE_MS,
                    targetElapsedMs = newTarget,
                    accumulatedMs = remaining,
                    isFinishingSoon = remaining <= FINISHING_SOON_THRESHOLD_MS
                )
            }

            else -> {
                val newRemaining = current.accumulatedMs + EXTRA_MINUTE_MS
                current.copy(
                    totalDurationMs = current.totalDurationMs + EXTRA_MINUTE_MS,
                    accumulatedMs = newRemaining,
                    targetElapsedMs = nowElapsedMs + newRemaining,
                    isFinishingSoon = newRemaining <= FINISHING_SOON_THRESHOLD_MS
                )
            }
        }
    }

    /**
     * Returns the timer to its starting state without starting it.
     *
     * A reset countdown is paused at its full duration, not running: resetting is a
     * correction, and a timer that immediately starts counting again is a surprise. The
     * target is still placed a full duration ahead so that a resume needs no special case.
     */
    fun reset(current: IslandActivity.Timer, nowElapsedMs: Long): IslandActivity.Timer =
        when (current.mode) {
            TimerMode.COUNTDOWN -> current.copy(
                targetElapsedMs = nowElapsedMs + current.totalDurationMs,
                startElapsedMs = nowElapsedMs,
                accumulatedMs = current.totalDurationMs,
                isRunning = false,
                isFinished = false,
                isFinishingSoon = false
            )

            TimerMode.STOPWATCH -> current.copy(
                startElapsedMs = nowElapsedMs,
                accumulatedMs = 0L,
                isRunning = false,
                isFinished = false,
                isFinishingSoon = false
            )
        }

    /**
     * The state a countdown lands in when its target time arrives.
     *
     * It stays on screen finished rather than disappearing, so the user who walks back into
     * the kitchen can still see which timer went off and for how long.
     */
    fun complete(current: IslandActivity.Timer, nowElapsedMs: Long): IslandActivity.Timer =
        current.copy(
            isRunning = false,
            isFinished = true,
            isFinishingSoon = true,
            accumulatedMs = 0L
        )

    // ---------------------------------------------------------------- derived values

    /**
     * What the countdown face should read right now, in milliseconds.
     *
     * A countdown is clamped to `0..totalDurationMs` so a clock that jumps — a sleep, a
     * time-set, a device that was suspended — can never render a negative number or a
     * timer longer than the one the user started.
     */
    fun displayMillis(timer: IslandActivity.Timer, nowElapsedMs: Long): Long =
        when (timer.mode) {
            TimerMode.COUNTDOWN -> when {
                timer.isFinished -> 0L
                timer.isRunning -> (timer.targetElapsedMs - nowElapsedMs)
                    .coerceIn(0L, timer.totalDurationMs)
                else -> timer.accumulatedMs.coerceIn(0L, timer.totalDurationMs)
            }

            TimerMode.STOPWATCH -> if (timer.isRunning) {
                (timer.accumulatedMs + (nowElapsedMs - timer.startElapsedMs).coerceAtLeast(0L))
                    .coerceAtLeast(0L)
            } else {
                timer.accumulatedMs.coerceAtLeast(0L)
            }
        }

    /** True when a running countdown has reached its target. */
    fun hasElapsed(timer: IslandActivity.Timer, nowElapsedMs: Long): Boolean =
        timer.mode == TimerMode.COUNTDOWN &&
            timer.isRunning &&
            !timer.isFinished &&
            timer.targetElapsedMs - nowElapsedMs <= 0L

    /** True when a running countdown has entered its final [FINISHING_SOON_THRESHOLD_MS]. */
    fun isFinishingSoon(timer: IslandActivity.Timer, nowElapsedMs: Long): Boolean {
        if (timer.mode != TimerMode.COUNTDOWN || !timer.isRunning || timer.isFinished) return false
        val remaining = timer.targetElapsedMs - nowElapsedMs
        return remaining in 1L..FINISHING_SOON_THRESHOLD_MS
    }

    /**
     * How long the completion loop should sleep before looking again.
     *
     * Returns null when there is nothing to wait for — a stopped stopwatch, a finished
     * countdown, or one that was cleared. Far from the end the loop sleeps at most
     * [MAX_LONG_SLEEP_MS], which keeps a wakeup from the OS cheap without risking a missed
     * completion. Inside the finishing window it sleeps a quarter second so the completion
     * lands on time.
     */
    fun nextWakeDelayMs(timer: IslandActivity.Timer, nowElapsedMs: Long): Long? {
        if (timer.mode != TimerMode.COUNTDOWN) return null
        if (!timer.isRunning || timer.isFinished) return null
        val remaining = timer.targetElapsedMs - nowElapsedMs
        if (remaining <= 0L) return 0L
        // Far from the end, sleep until the finishing window opens, capped so the loop also
        // notices a checkpoint restore or a settings change promptly. Subtracting the
        // threshold here *and* capping was double-counting: 40 s remaining woke after 5 s
        // instead of after 25 s, which is six pointless wakeups per timer.
        val sleep = if (remaining > FINISHING_SOON_THRESHOLD_MS) {
            val untilWindowOpens = remaining - FINISHING_SOON_THRESHOLD_MS
            if (untilWindowOpens > MAX_LONG_SLEEP_MS) MAX_LONG_SLEEP_MS else untilWindowOpens
        } else {
            remaining.coerceAtMost(FAST_TICK_MS)
        }
        return sleep.coerceAtLeast(MIN_SLEEP_MS)
    }

    /**
     * The countdown face as whole seconds, which is what every renderer actually draws.
     *
     * Countdowns round *up* so that a timer started at 60 s reads "1:00" for its whole first
     * second rather than flashing "0:59" immediately; stopwatches round down so that "0:01"
     * means at least one real second has passed.
     */
    fun displaySeconds(timer: IslandActivity.Timer, nowElapsedMs: Long): Long {
        val millis = displayMillis(timer, nowElapsedMs)
        return when (timer.mode) {
            TimerMode.COUNTDOWN -> (millis + 999L) / 1_000L
            TimerMode.STOPWATCH -> millis / 1_000L
        }
    }

    /**
     * `mm:ss`, or `h:mm:ss` once past an hour — the shape both the island and the
     * notification use, so the two never disagree about the same timer.
     */
    fun formatClock(timer: IslandActivity.Timer, nowElapsedMs: Long): String {
        val total = displaySeconds(timer, nowElapsedMs).coerceAtLeast(0L)
        val hours = total / 3_600L
        val minutes = (total % 3_600L) / 60L
        val seconds = total % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    /** How far through a countdown it is, `0f` at the start and `1f` at the end. */
    fun progress(timer: IslandActivity.Timer, nowElapsedMs: Long): Float {
        if (timer.mode != TimerMode.COUNTDOWN || timer.totalDurationMs <= 0L) return 0f
        val remaining = displayMillis(timer, nowElapsedMs)
        val elapsedFraction = 1f - (remaining.toFloat() / timer.totalDurationMs.toFloat())
        return elapsedFraction.coerceIn(0f, 1f)
    }
}
