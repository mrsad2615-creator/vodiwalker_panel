package com.hadaf.domain.psychometrics.goal

/**
 * When to bring the app back to someone's attention — and when not to.
 *
 * The owner approved local reminders. That approval is not a licence to nag, so the policy is
 * written as arithmetic rather than as a timer:
 *
 * - **One reminder a day at most, inside a window the person chose.** A window (say 19:00–21:00) is
 *   what people actually have; an exact minute is what notification systems have.
 * - **Never on a rest day**, and never once the week's target is already met. Reminding someone who
 *   has finished teaches them to ignore reminders.
 * - **Never during a measured trial.** A banner over a chronometric task is a distractor with a
 *   measurable cost, which is the same rule `MotionBudget` already enforces for animation.
 * - **At most six a week**, the same cap the plan itself carries.
 *
 * Sources
 * - Apple, *HIG — Notifications*: ask in context, keep it rare, never use it for engagement's sake.
 * - Behavioral-economics reviews of behaviour-change apps (BE Hub 2022): reminders support autonomy
 *   only when *the person* picked the moment; app-chosen times read as pressure.
 */
object ReminderPolicy {

    /** Never more than this many reminders in one week — the plan's own ceiling. */
    const val MAX_PER_WEEK: Int = 6

    data class Window(val startHour: Int, val endHour: Int) {
        init {
            require(startHour in 0..23) { "startHour must be 0..23" }
            require(endHour in 0..23) { "endHour must be 0..23" }
        }

        /** The hour to fire at: the start of the window, because earlier is politer than later. */
        val fireHour: Int get() = startHour

        /** True for a window that wraps midnight (22:00–02:00). */
        val wrapsMidnight: Boolean get() = endHour < startHour
    }

    data class NextReminder(val epochDay: Long, val hour: Int)

    /** Everything the decision needs; all of it is already in the app. */
    data class Context(
        val todayEpochDay: Long,
        val currentHour: Int,
        val window: Window,
        val restDays: Set<Int>,
        /** ISO weekdays the person chose for reminders; empty means "any day the plan allows". */
        val reminderWeekdays: Set<Int> = emptySet(),
        val trainedToday: Boolean,
        val sessionsThisWeek: Int,
        val targetThisWeek: Int,
        val remindersSentThisWeek: Int,
        /** A timed trial is on screen right now. */
        val measurementRunning: Boolean
    )

    /**
     * The next moment a reminder may fire, or `null` when nothing should fire this week.
     *
     * Scans forward day by day, so a rest day, an unchosen weekday or a finished week is skipped rather
     * than suppressed silently — the caller can show the returned date, which is far more useful than
     * a boolean. The weekly cap is checked up front: one reminder per eligible day can never exceed
     * six, so the cap only has to stop a week that has already used its allowance.
     */
    fun next(context: Context): NextReminder? {
        if (context.measurementRunning) return null
        if (context.sessionsThisWeek >= context.targetThisWeek) return null
        if (context.remindersSentThisWeek >= MAX_PER_WEEK) return null

        for (offset in 0 until 7) {
            val day = context.todayEpochDay + offset
            val iso = GoalEngine.isoDayOfWeek(day)
            if (iso in context.restDays) continue
            if (context.reminderWeekdays.isNotEmpty() && iso !in context.reminderWeekdays) continue
            // Only today can already be past its own window.
            if (offset == 0 && context.currentHour >= context.window.endHour) continue
            if (offset == 0 && context.trainedToday) continue
            return NextReminder(epochDay = day, hour = context.window.fireHour)
        }
        return null
    }

    /** The days in the coming week on which a reminder is even possible, for the settings caption. */
    fun eligibleWeekdays(context: Context): List<Int> =
        (0 until 7).map { GoalEngine.isoDayOfWeek(context.todayEpochDay + it) }
            .filter { it !in context.restDays }
            .filter { context.reminderWeekdays.isEmpty() || it in context.reminderWeekdays }

    /** True when the app should say nothing at all, for screens that want a one-line answer. */
    fun shouldStayQuiet(context: Context): Boolean = next(context) == null
}
