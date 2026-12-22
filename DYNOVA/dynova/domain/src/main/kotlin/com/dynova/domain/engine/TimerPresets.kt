package com.dynova.domain.engine

import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.TimerMode

/**
 * Somewhere to put the timers people actually use.
 *
 * Before this, the only way to start a timer was to open the studio and type a number of
 * minutes into a slider. Nobody times pasta by opening a settings sheet, and the timers
 * that people run repeatedly are almost always the same four or five: tea, coffee, the
 * washing machine, a nap, a stretch. Each of those is a name and a duration, and the
 * second time you run the same one you should be able to tap it rather than rebuild it.
 *
 * A preset is deliberately immutable and value-equal, so it can be stored, compared,
 * de-duplicated and put in a list without anything clever. What matters is the ordering
 * rule — a preset list is a *most used first* list, not an alphabetical one, because the
 * whole point of the feature is that the third tap starts the tea.
 */
data class TimerPreset(
    val id: String,
    val label: String,
    val durationMs: Long,
    val isFasting: Boolean = false
) {
    /** What the tile shows under the label: `5 min`, `1:30:00`, `45 s`. */
    val durationText: String
        get() {
            val totalSeconds = durationMs / 1_000L
            val hours = totalSeconds / 3_600L
            val minutes = (totalSeconds % 3_600L) / 60L
            val seconds = totalSeconds % 60L
            return when {
                hours > 0L && minutes == 0L && seconds == 0L -> "$hours h"
                hours > 0L -> "$hours:${pad(minutes)}:${pad(seconds)}"
                minutes > 0L && seconds == 0L -> "$minutes min"
                minutes > 0L -> "$minutes:${pad(seconds)}"
                else -> "$seconds s"
            }
        }

    private fun pad(value: Long) = if (value < 10L) "0$value" else "$value"
}

/**
 * The rules for choosing which presets to show and what happens when a timer built from a
 * preset finishes.
 *
 * The "what happens next" half is the part that has no precedent in the app. Every timer
 * until now ended once and stopped. A kettle must be re-set every time, but a pomodoro
 * cycle or a series of stretches is *meant* to restart, and making the user press resume
 * from across a room while stretching is how timers get abandoned.
 *
 * The repeat rule is derived from the timer rather than stored beside it, so a timer
 * restored from a checkpoint after a reboot repeats exactly like it did before, with no
 * extra file to corrupt.
 */
object TimerPresets {

    /** The cap on a user-defined preset. Twelve past a day would be a calendar, not a timer. */
    const val MAX_PRESETS = 24

    /** The number of presets that fit on one row of the island without scrolling. */
    const val VISIBLE_PRESETS = 4

    /** The longest single countdown the studio will start, one day minus a minute. */
    const val MAX_PRESET_DURATION_MS = 86_340_000L

    /**
     * A preset shorter than this is a mis-tap rather than an intent. Tea is five minutes;
     * nothing anyone times on purpose is under five seconds.
     */
    const val MIN_PRESET_DURATION_MS = 5_000L

    /**
     * The four every install starts with, in the order that makes sense to a first-time
     * user: the shortest thing first, because the first timer anyone sets in a new app is
     * usually the one they are testing it with.
     */
    fun defaults(): List<TimerPreset> = listOf(
        TimerPreset("preset_5", "Tea", 5 * 60_000L),
        TimerPreset("preset_10", "Coffee", 10 * 60_000L),
        TimerPreset("preset_20", "Stretch", 20 * 60_000L),
        TimerPreset("preset_25", "Focus", 25 * 60_000L)
    )

    /**
     * Builds a preset from raw user input, or null when the input cannot be one.
     *
     * The duration is clamped rather than rejected so a slider cannot produce a broken
     * preset, but a blank label rejects, because an unnamed preset is a countdown and the
     * user already has one of those.
     */
    fun fromInput(label: String?, durationMs: Long, id: String? = null): TimerPreset? {
        val name = label?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val safeDuration = durationMs.coerceIn(MIN_PRESET_DURATION_MS, MAX_PRESET_DURATION_MS)
        return TimerPreset(
            id = id ?: "preset_${safeDuration}_${name.lowercase().hashCode().toUInt()}",
            label = name.take(24),
            durationMs = safeDuration
        )
    }

    /**
     * Inserts or replaces a preset, keeping the list usable.
     *
     * Replacing is by id, so re-saving tea updates it rather than producing a second tea
     * tile. The result is capped at [MAX_PRESETS] by dropping the tail, which is the least
     * used end, and is never sorted — moving the tapped item to the front is the caller's
     * job, done by [promote].
     */
    fun insert(existing: List<TimerPreset>, preset: TimerPreset): List<TimerPreset> {
        val withoutSameId = existing.filterNot { it.id == preset.id }
        val withoutSameName = withoutSameId.filterNot { it.label.equals(preset.label, true) }
        return (listOf(preset) + withoutSameName).take(MAX_PRESETS)
    }

    /**
     * Moves a preset to the front. Called every time one is used, which is what makes the
     * list converge on the timers this particular person actually runs.
     */
    fun promote(existing: List<TimerPreset>, id: String): List<TimerPreset> {
        val target = existing.firstOrNull { it.id == id } ?: return existing
        return listOf(target) + existing.filterNot { it.id == id }
    }

    fun remove(existing: List<TimerPreset>, id: String): List<TimerPreset> =
        existing.filterNot { it.id == id }

    /**
     * Rejects duplicates by label, case-insensitively.
     *
     * Two tiles both called "Tea" with different durations is a config the user cannot
     * explain a week later; [insert] replaces instead.
     */
    fun isDuplicateLabel(existing: List<TimerPreset>, label: String, exceptId: String? = null): Boolean =
        existing.any { it.id != exceptId && it.label.equals(label.trim(), ignoreCase = true) }

    /**
     * The presets to draw on one row, exactly [VISIBLE_PRESETS] of them.
     *
     * Padding comes from the defaults rather than being empty, so the row never has a
     * ragged edge — a half-drawn tile reads as a rendering bug, not as "you have no more
     * presets". A user who deleted all four defaults still gets them back as padding,
     * which is the same thing a fresh install shows.
     */
    fun forDisplay(existing: List<TimerPreset>, count: Int = VISIBLE_PRESETS): List<TimerPreset> {
        val wanted = count.coerceAtLeast(1)
        val real = existing.take(wanted)
        if (real.size >= wanted) return real
        // Only four defaults exist, so a wider row has to synthesise the rest. Scaling the
        // last default's duration keeps the padding plausible instead of repeating a label.
        val padding = buildList {
            addAll(defaults().filterNot { fallback -> real.any { it.label.equals(fallback.label, true) } })
            var minutes = 30L
            while (real.size + size < wanted) {
                add(TimerPreset("pad_${minutes}m", "${minutes} min", minutes * 60_000L))
                minutes += 15L
            }
        }
        return (real + padding).take(wanted)
    }

    /** A countdown started from a preset, carrying the preset's name. */
    fun start(preset: TimerPreset, nowElapsedMs: Long): IslandActivity.Timer =
        TimerStateMachine.startCountdown(nowElapsedMs, preset.durationMs, preset.label)
}

/**
 * What should happen when a countdown ends.
 *
 * `NONE` is the default and the behaviour every timer in the app had before: it finishes,
 * it vibrates, it stays on screen until dismissed.
 */
enum class TimerRepeat {
    /** Finish and stay finished. The kettle. */
    NONE,

    /** Start the same duration again, immediately. A pomodoro cycle. */
    AUTO_RESTART
}

/**
 * How a finished timer turns into the next one.
 *
 * Extracted as a rule rather than inlined at the completion site because the completion
 * site has three callers — the engine's wake loop, the checkpoint restore path, and the
 * "+1 min" revival — and the repeat behaviour has to agree between all three.
 */
object TimerRepeatPolicy {

    /**
     * The largest number of automatic restarts a single session may run.
     *
     * A timer that restarts forever drains the battery and cannot be explained to the user
     * who set it by accident. Twelve hours of five-minute cycles is a working day.
     */
    const val MAX_AUTO_RESTARTS = 144

    /**
     * The next timer after [finished] ends, or null when the session is over.
     *
     * A `NONE` repeat returns null and the caller leaves the timer finished. An
     * `AUTO_RESTART` returns a fresh running countdown of the same duration and label,
     * built from [nowElapsedMs] so it does not inherit the previous run's drift.
     *
     * The restart budget is spent through the timer id: a restarted timer's id carries a
     * `#n` suffix, so a checkpoint restored after a reboot continues counting from where it
     * was rather than starting a fresh budget.
     */
    fun nextAfter(
        finished: IslandActivity.Timer,
        repeat: TimerRepeat,
        nowElapsedMs: Long
    ): IslandActivity.Timer? {
        if (repeat != TimerRepeat.AUTO_RESTART) return null
        if (finished.mode != TimerMode.COUNTDOWN) return null
        if (!finished.isFinished) return null
        if (finished.totalDurationMs <= 0L) return null

        val generation = generationOf(finished)
        if (generation >= MAX_AUTO_RESTARTS) return null

        val restarted = TimerStateMachine.startCountdown(
            nowElapsedMs = nowElapsedMs,
            durationMs = finished.totalDurationMs,
            label = finished.label
        )
        return restarted.copy(timerId = "${restarted.timerId}#${generation + 1}")
    }

    /**
     * How many times this timer has already restarted, read out of its id.
     *
     * The suffix is appended by [nextAfter] and survives `copy`, a checkpoint round trip
     * and a process restart, which is why it lives in the id rather than in a field: the
     * timer data class is the model the overlay draws and adding a generation field to it
     * would push a bookkeeping concern into the UI.
     */
    fun generationOf(timer: IslandActivity.Timer): Int =
        timer.timerId.substringAfterLast('#', "").toIntOrNull() ?: 0

    /** True when this timer cannot be restarted again because its budget is spent. */
    fun isBudgetSpent(timer: IslandActivity.Timer): Boolean =
        generationOf(timer) >= MAX_AUTO_RESTARTS

    /**
     * A human-readable description of the repeat state, shown under the timer in the
     * studio so a user can see that a timer will restart before it does.
     */
    fun describe(repeat: TimerRepeat, generation: Int): String = when (repeat) {
        TimerRepeat.NONE -> "One time"
        TimerRepeat.AUTO_RESTART ->
            if (generation <= 0) "Repeats automatically"
            else "Repeating · ${generation + 1} of $MAX_AUTO_RESTARTS"
    }
}
