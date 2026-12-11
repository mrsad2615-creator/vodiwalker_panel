package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic simulation of the conditions the interface has to survive.
 *
 * Almost every bug this project has found in its state machine was found by writing a rule
 * down, and almost every one that remains is in a place where two rules interact: what
 * happens when a phone is rotating *while* a sheet is open *and* the battery saver kicks in
 * on the same frame. Nobody can hold those cases in their head, and QA cannot enumerate
 * them, so they are tested by generating them.
 *
 * This module provides three things:
 *
 *  * **A frame clock** that can be driven without a device — 60 Hz, 120 Hz, dropped frames,
 *    a clock that jumps. Deterministic and reproducible, which a wall clock is not.
 *  * **A scenario** that combines settings and events from a seeded generator, so a failure
 *    is reproducible from its seed alone rather than from a screenshot.
 *  * **An invariant checker** over a reduced model of the interface, so that properties like
 *    "a dismissed sheet is never drawn" are assertions about every frame of a scenario
 *    rather than about three of them that happened to be tested.
 *
 * The model is deliberately small. A simulation that mirrors the whole app becomes a second
 * copy of the app and stops being trustworthy; this mirrors the six pieces of state that can
 * actually disagree with each other.
 */
object Simulation {

    // ---- the clock ---------------------------------------------------------------------

    /**
     * A frame clock that can be driven deterministically.
     *
     * The refresh rate is not fixed at 60. A 120 Hz panel halves the frame budget and a
     * dropped frame doubles it, and both have to be survivable by every animation — which is
     * why the simulator can be told to produce both.
     */
    class Clock(
        val refreshHz: Int = 60,
        private var nowMs: Long = 0
    ) {
        init {
            require(refreshHz in 24..240) { "an impossible refresh rate: $refreshHz" }
        }

        /** The nominal frame interval. */
        val frameMs: Float get() = 1000f / refreshHz

        /** The current time. */
        fun now(): Long = nowMs

        /** Advances one nominal frame. */
        fun step(): Long {
            nowMs += (1000.0 / refreshHz).toLong().coerceAtLeast(1)
            return nowMs
        }

        /** Advances one frame of a different length, for a dropped frame. */
        fun stepBy(ms: Long): Long {
            nowMs += ms.coerceAtLeast(1)
            return nowMs
        }

        /** Rewinds, which a clock must not normally do but a test may. */
        fun rewindTo(ms: Long) {
            nowMs = ms
        }

        /** The number of frames in a duration at this rate. */
        fun framesIn(durationMs: Int): Int =
            (durationMs / frameMs).toInt().coerceAtLeast(1)
    }

    // ---- the model ---------------------------------------------------------------------

    /**
     * The reduced interface model: the six pieces of state that can disagree.
     *
     * Small on purpose. Everything here has been a real bug at least once: a sheet open
     * while the island is expanded, a modal beneath a banner, a dismissed bubble still
     * hit-testable, a timer that kept running while the screen was off.
     */
    data class State(
        /** Whether the island is expanded. */
        val islandExpanded: Boolean = false,
        /** The number of detached bubbles. */
        val bubbles: Int = 0,
        /** Whether a sheet is open. */
        val sheetOpen: Boolean = false,
        /** Whether a dialog is open. */
        val dialogOpen: Boolean = false,
        /** Whether the screen is on. */
        val screenOn: Boolean = true,
        /** Whether a countdown is running. */
        val timerRunning: Boolean = false,
        /** The battery percentage, for the rules that depend on it. */
        val batteryPercent: Int = 100,
        /** The current orientation, in degrees. */
        val rotationDegrees: Int = 0,
        /** The text scale. */
        val textScale: Float = 1f
    ) {
        /** The number of modal surfaces, which may not exceed one. */
        val modalCount: Int get() = (if (sheetOpen) 1 else 0) + (if (dialogOpen) 1 else 0)

        /** True when anything is covering the content beneath it. */
        val isObscured: Boolean get() = modalCount > 0
    }

    /**
     * An invariant the model must hold in every reachable state.
     *
     * Written as data so a failure names the rule rather than pointing at a line, and so a
     * scenario report can list every rule that broke rather than the first.
     */
    data class Invariant(val name: String, val holds: (State) -> Boolean)

    /** The invariants the interface is supposed to maintain. */
    val invariants: List<Invariant> = listOf(
        Invariant("at most one modal") { it.modalCount <= 1 },
        Invariant("no dialogue without a screen") { it.screenOn || !it.dialogOpen },
        Invariant("no sheet without a screen") { it.screenOn || !it.sheetOpen },
        Invariant("an expanded island has a screen") { it.screenOn || !it.islandExpanded },
        Invariant("bubbles come from an island") { it.bubbles == 0 || it.screenOn },
        Invariant("a timer may run with the screen off") { true },
        Invariant("no negative bubbles") { it.bubbles >= 0 },
        Invariant("a rotation is a multiple of 90") { it.rotationDegrees % 90 == 0 },
        Invariant("a rotation is in range") { it.rotationDegrees in 0..270 },
        Invariant("the text scale is in the platform range") {
            it.textScale in Accessibility.MIN_SCALE..Accessibility.MAX_SCALE
        },
        Invariant("the battery is a percentage") { it.batteryPercent in 0..100 }
    )

    /** The invariants a state violates. */
    fun violations(state: State): List<String> =
        invariants.filterNot { it.holds(state) }.map { it.name }

    // ---- events ------------------------------------------------------------------------

    /** Something that happens to the interface. */
    sealed class Event {
        /** The user tapped the island. */
        data object TapIsland : Event()

        /** A bubble was detached. */
        data object DetachBubble : Event()

        /** A bubble was dismissed. */
        data object DismissBubble : Event()

        /** A sheet was opened. */
        data object OpenSheet : Event()

        /** A sheet was closed. */
        data object CloseSheet : Event()

        /** A dialog was opened. */
        data object OpenDialog : Event()

        /** A dialog was dismissed. */
        data object CloseDialog : Event()

        /** The screen turned off. */
        data object ScreenOff : Event()

        /** The screen turned on. */
        data object ScreenOn : Event()

        /** The device rotated. */
        data class Rotate(val degrees: Int) : Event()

        /** The battery reached a level. */
        data class BatteryReached(val percent: Int) : Event()

        /** The text scale changed. */
        data class TextScaleChanged(val scale: Float) : Event()

        /** A timer was started or stopped. */
        data object StartTimer : Event()
        data object StopTimer : Event()
    }

    /**
     * Applies an event to a state.
     *
     * Every rule that the interface is supposed to obey is here rather than in a composable,
     * which is what makes it testable: turning the screen off closes modals, because a modal
     * that survives a lock-screen unlock is a real bug in a real app.
     */
    fun apply(state: State, event: Event): State = when (event) {
        Event.TapIsland -> state.copy(islandExpanded = !state.islandExpanded && state.screenOn)
        Event.DetachBubble -> if (state.screenOn && state.bubbles < MAX_BUBBLES) {
            state.copy(bubbles = state.bubbles + 1)
        } else state
        Event.DismissBubble -> state.copy(bubbles = max(0, state.bubbles - 1))
        Event.OpenSheet -> if (state.screenOn && !state.dialogOpen) state.copy(sheetOpen = true) else state
        Event.CloseSheet -> state.copy(sheetOpen = false)
        Event.OpenDialog -> if (state.screenOn) state.copy(dialogOpen = true, sheetOpen = false) else state
        Event.CloseDialog -> state.copy(dialogOpen = false)
        Event.ScreenOff -> state.copy(
            screenOn = false,
            sheetOpen = false,
            dialogOpen = false,
            islandExpanded = false,
            // Bubbles are windows. They were left behind by the first version of this rule,
            // and the fuzzer found the state within two hundred seeds — a device that locks
            // with a bubble floating over the lock screen.
            bubbles = 0
        )
        Event.ScreenOn -> state.copy(screenOn = true)
        is Event.Rotate -> if (state.rotationDegrees == normaliseRotation(event.degrees)) state
        else state.copy(rotationDegrees = normaliseRotation(event.degrees), bubbles = 0)
        is Event.BatteryReached -> state.copy(batteryPercent = event.percent.coerceIn(0, 100))
        is Event.TextScaleChanged -> state.copy(textScale = Accessibility.clampScale(event.scale))
        Event.StartTimer -> state.copy(timerRunning = true)
        Event.StopTimer -> state.copy(timerRunning = false)
    }

    /** Normalises a rotation into `0, 90, 180, 270`. */
    fun normaliseRotation(degrees: Int): Int {
        val r = ((degrees % 360) + 360) % 360
        return (r / 90) * 90
    }

    /**
     * The most bubbles the island may have detached at once.
     *
     * A hardware limit as much as a design one: each bubble is another window, and every
     * platform caps how many a single app may have.
     */
    const val MAX_BUBBLES = 4

    // ---- scenarios ---------------------------------------------------------------------

    /**
     * A reproducible sequence of events.
     *
     * Seeded rather than random, because a failure that cannot be replayed is a bug report
     * rather than a bug. The same seed produces the same sequence on every machine.
     */
    class Scenario(val seed: Long, val events: List<Event>) {
        /** The state after each event, starting from the initial state. */
        fun trace(initial: State = State()): List<State> {
            var state = initial
            val states = mutableListOf(state)
            for (event in events) {
                state = apply(state, event)
                states.add(state)
            }
            return states
        }

        /** Every invariant violation across the whole trace. */
        fun violations(initial: State = State()): List<Pair<Int, String>> {
            val out = mutableListOf<Pair<Int, String>>()
            trace(initial).forEachIndexed { index, state ->
                for (name in Simulation.violations(state)) out.add(index to name)
            }
            return out
        }

        /** A one-line description, for a failure message. */
        override fun toString(): String = "Scenario(seed=$seed, ${events.size} events)"
    }

    /**
     * A tiny deterministic generator.
     *
     * A linear congruential generator rather than a platform random, because the sequence has
     * to be identical across platforms and across versions: a scenario that fails on a phone
     * has to fail on a build machine from the seed alone.
     */
    class Generator(seed: Long) {
        private var value = if (seed == 0L) 0x2545F491L else seed

        /** The next value in `0..1`. */
        fun nextFloat(): Float {
            value = (value * 6364136223846793005L + 1442695040888963407L)
            val bits = (value ushr 33).toInt() and 0x7FFFFFFF
            return bits / 2147483647f
        }

        /** The next integer in `0 until bound`. */
        fun nextInt(bound: Int): Int = if (bound <= 0) 0 else (nextFloat() * bound).toInt().coerceIn(0, bound - 1)

        /** True with the given probability. */
        fun chance(probability: Float): Boolean = nextFloat() < probability
    }

    /** Everything a random scenario may draw from. */
    private val eventPool: List<Event> = listOf(
        Event.TapIsland, Event.DetachBubble, Event.DismissBubble,
        Event.OpenSheet, Event.CloseSheet, Event.OpenDialog, Event.CloseDialog,
        Event.ScreenOff, Event.ScreenOn, Event.Rotate(90), Event.Rotate(180),
        Event.StartTimer, Event.StopTimer
    )

    /**
     * Generates a scenario from a seed.
     *
     * The distribution is not uniform on purpose: screen-off and rotation are rarer than
     * taps, because a scenario that rotates every other event tests nothing an interface
     * ever sees. The weights are what make a failure findable rather than merely possible.
     */
    fun generate(seed: Long, length: Int = 200): Scenario {
        val gen = Generator(seed)
        val events = mutableListOf<Event>()
        repeat(length) {
            events.add(
                when {
                    gen.chance(0.03f) -> Event.Rotate(if (gen.chance(0.5f)) 90 else 270)
                    gen.chance(0.04f) -> Event.ScreenOff
                    gen.chance(0.06f) -> Event.ScreenOn
                    gen.chance(0.05f) -> Event.BatteryReached(gen.nextInt(101))
                    else -> eventPool[gen.nextInt(eventPool.size)]
                }
            )
        }
        return Scenario(seed, events)
    }

    // ---- frame budget ------------------------------------------------------------------

    /**
     * The frame budget, in milliseconds.
     *
     * The number every animation has to fit inside. At 120 Hz it is 8.3 ms, which is a
     * different design constraint from 16.7 — and a screen that budgets for the latter drops
     * frames on the former.
     */
    fun frameBudgetMs(refreshHz: Int): Float = 1000f / refreshHz.coerceIn(24, 240)

    /**
     * How many frames an animation of a duration occupies.
     *
     * Rounded up, because an animation that occupies 12.3 frames is drawn on 13.
     */
    fun framesFor(durationMs: Int, refreshHz: Int): Int =
        kotlin.math.ceil(durationMs / frameBudgetMs(refreshHz).toDouble()).toInt().coerceAtLeast(1)

    /**
     * Whether an animation will appear to stutter at a refresh rate.
     *
     * An animation whose duration is not a multiple of the frame interval lands on a
     * different phase each cycle; when the remainder is large the last frame is held and the
     * motion looks uneven even though no frame was dropped.
     */
    fun stutters(durationMs: Int, refreshHz: Int, toleranceMs: Float = 1.5f): Boolean {
        val budget = frameBudgetMs(refreshHz)
        val remainder = abs(durationMs % budget)
        return remainder > toleranceMs && remainder < budget - toleranceMs
    }

    /**
     * The duration nearest a duration that is an exact number of frames.
     *
     * Used to snap authored durations to the panel, which removes per-cycle phase drift
     * without changing the motion perceptibly.
     */
    fun snapToFrames(durationMs: Int, refreshHz: Int): Int {
        val budget = frameBudgetMs(refreshHz)
        val frames = kotlin.math.round(durationMs / budget).toInt().coerceAtLeast(1)
        return kotlin.math.round(frames * budget).toInt()
    }

    /**
     * Whether a frame took too long, given what it had to draw.
     *
     * A cheap model of a real budget: the backdrop blur dominates, motion is nearly free, and
     * everything together either fits in the frame or does not.
     */
    fun overBudget(
        backdropBlurDp: Float,
        areaDp2: Float,
        refreshHz: Int,
        movingSurfaces: Int = 1
    ): Boolean {
        val budget = frameBudgetMs(refreshHz)
        val cost = Surfaces.blurCost(backdropBlurDp, areaDp2) / 500_000f + movingSurfaces * 0.4f
        return cost > budget
    }

    /**
     * The refresh rate a scenario can be replayed at, given the panel it was captured on.
     */
    fun replayableAt(capturedHz: Int, replayHz: Int): Boolean = capturedHz == replayHz
}
