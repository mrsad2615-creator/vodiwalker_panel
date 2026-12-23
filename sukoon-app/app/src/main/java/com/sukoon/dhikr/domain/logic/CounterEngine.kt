package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.CounterConfig

/**
 * Immutable-ish counting state. Pure Kotlin.
 */
data class CounterState(
    val count: Int = 0,
    val target: Int? = null,
    val roundsPlanned: Int = 1,
    val roundsCompleted: Int = 0,
) {
    val isFinalRound: Boolean get() = roundsCompleted == roundsPlanned
    val isComplete: Boolean get() = target != null && count >= target && isFinalRound
    val roundProgress: Float
        get() = if (target == null || target == 0) 0f else (count.toFloat() / target).coerceIn(0f, 1f)
    val overallProgress: Float
        get() {
            val t = target ?: return 0f
            val total = t * roundsPlanned
            val done = roundsCompleted * t + count.coerceAtMost(t)
            return if (total == 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
        }
}

sealed class CounterEvent {
    /** Nothing notable happened. */
    object None : CounterEvent()
    /** The active round hit its target but further rounds remain. */
    object RoundCompleted : CounterEvent()
    /** The whole session hit its target (final round). */
    object TargetReached : CounterEvent()
    /** An action was reversed. */
    object Undone : CounterEvent()
    /** The counter was cleared. */
    object Reset : CounterEvent()
}

data class CounterResult(val state: CounterState, val event: CounterEvent)

/**
 * The counting engine behind the SUKOON tasbih.
 *
 * Semantics:
 *  - `increment()` raises the count by one. When the count reaches `target`:
 *      - if further rounds remain → `RoundCompleted`, the next tap starts the next round at 1;
 *      - on the final round → `TargetReached`; the next tap begins a fresh cycle at 1.
 *  - `decrement()` lowers the count by one, floored at 0.
 *  - `undo()` restores the previous full state (including round transitions).
 *  - `reset()` clears count and rounds but keeps the configuration.
 *
 * The undo history is a capped stack of previous states, so undo across a
 * round boundary is exact.
 */
class CounterEngine(config: CounterConfig = CounterConfig()) {

    var state: CounterState = CounterState(
        count = 0,
        target = config.target,
        roundsPlanned = config.roundsPlanned,
        roundsCompleted = 0,
    )
        private set

    private val undoStack = ArrayDeque<CounterState>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    fun configure(config: CounterConfig) {
        pushUndo()
        state = state.copy(
            target = config.target,
            roundsPlanned = config.roundsPlanned,
            roundsCompleted = state.roundsCompleted.coerceAtMost(config.roundsPlanned - 1),
        )
    }

    /**
     * Raises the count by one. Includes round-boundary and cycle-restart
     * semantics: a tap that lands after a completed round (or a fully completed
     * session) begins the next round / a fresh cycle at count 1.
     */
    fun increment(): CounterResult {
        val target = state.target
        // Fully completed session → fresh cycle at 1.
        if (state.isComplete) {
            pushUndo()
            state = state.copy(count = 1, roundsCompleted = 0)
            return CounterResult(state, CounterEvent.None)
        }
        // Round completed (count == target, rounds remain) → next round at 1.
        if (target != null && state.count >= target) {
            pushUndo()
            state = state.copy(count = 1)
            return CounterResult(state, CounterEvent.None)
        }
        pushUndo()
        val newCount = state.count + 1
        return if (target != null && newCount >= target) {
            if (state.roundsCompleted + 1 >= state.roundsPlanned) {
                state = state.copy(count = target, roundsCompleted = state.roundsPlanned)
                CounterResult(state, CounterEvent.TargetReached)
            } else {
                state = state.copy(count = target, roundsCompleted = state.roundsCompleted + 1)
                CounterResult(state, CounterEvent.RoundCompleted)
            }
        } else {
            state = state.copy(count = newCount)
            CounterResult(state, CounterEvent.None)
        }
    }

    fun decrement(): CounterResult {
        if (state.count <= 0) return CounterResult(state, CounterEvent.None)
        pushUndo()
        state = state.copy(count = state.count - 1)
        return CounterResult(state, CounterEvent.None)
    }

    fun undo(): CounterResult {
        val prev = undoStack.removeLastOrNull() ?: return CounterResult(state, CounterEvent.None)
        state = prev
        return CounterResult(state, CounterEvent.Undone)
    }

    fun reset(): CounterResult {
        pushUndo()
        state = state.copy(count = 0, roundsCompleted = 0)
        return CounterResult(state, CounterEvent.Reset)
    }

    /**
     * After TargetReached, a tap begins a new cycle. Kept as an alias for API
     * clarity in the UI layer.
     */
    fun incrementWithCycleRestart(): CounterResult = increment()

    /** Serializes state for crash/restart recovery. */
    fun snapshot(): CounterState = state

    fun restore(snapshot: CounterState, undoHistory: List<CounterState> = emptyList()) {
        state = snapshot
        undoStack.clear()
        undoStack.addAll(undoHistory.takeLast(UNDO_LIMIT))
    }

    fun undoHistory(): List<CounterState> = undoStack.toList()

    private fun pushUndo() {
        undoStack.addLast(state)
        while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
    }

    companion object {
        const val UNDO_LIMIT = 60
    }
}
