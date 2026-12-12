package com.hadaf.domain.psychometrics.goal

import com.hadaf.domain.psychometrics.ladder.StageLadder

/**
 * Momentum: the motivational layer the owner asked for (XP, badges, a league) — with one hard rule
 * that keeps it from poisoning the instrument.
 *
 * **Momentum is earned by events, never by magnitudes.** A session is worth the same XP whether the
 * accuracy was 71 % or 99 %; a cleared stage is worth the same whether the margin was one point or
 * thirty. The moment XP pays for a *better number* rather than for a *completed act*, the person is
 * being paid to inflate the very measurements this product exists to keep honest — and an accuracy
 * that is worth money is not an accuracy.
 *
 * What that buys, in exchange for giving up the "score-chasing" loop:
 * - the ladder stays the only map of ability, so a person can always answer *why* they advanced;
 * - practice keeps paying nothing ([XP_PRACTICE] is zero **by definition**, not by tuning), which is
 *   what makes the scored run meaningful;
 * - the league is *personal*: this week against your own median week. There is no server, no other
 *   player, and no comparison to a stranger — so the only honest league this app can run is the one
 *   against your past self, and it says so in words on the card.
 *
 * Sources
 * - Hamari (2017): badges move behaviour only when they mark genuine milestones; participation
 *   thresholds decay into noise within weeks.
 * - Yang & Koenigstorfer (2021); Ryan & Deci (2000): reward framed as evidence of growing competence
 *   supports intrinsic motivation, reward framed as compliance erodes it.
 * - Ludaxis (2026), Duolingo case study: leagues work through social comparison — the one mechanism an
 *   air-gapped measuring instrument cannot use, hence the personal league.
 */
object Momentum {

    /** A scored session at the open stage. */
    const val XP_SCORED_SESSION: Int = 20

    /** Bonus for running the stage that is actually open rather than a replay of an old one. */
    const val XP_FRONTIER_BONUS: Int = 8

    /** A stage cleared. */
    const val XP_STAGE_CLEAR: Int = 30

    /** A gate cleared — the end of a phase, the app's rarest honest event. */
    const val XP_GATE_CLEAR: Int = 60

    /** Practice is free. Zero by definition: if practice paid, practice would become the goal. */
    const val XP_PRACTICE: Int = 0

    /** Below this many weeks of history a personal league has no median worth showing. */
    const val MIN_WEEKS_FOR_LEAGUE: Int = 3

    /**
     * XP for one finished session.
     *
     * @param scored false for a practice run — always zero.
     * @param atFrontier true when the stage played was the open one.
     * @param clearedStage true when the run cleared that stage.
     * @param clearedStageNumber the cleared stage, so a gate can pay its own bonus.
     */
    fun awardFor(
        scored: Boolean,
        atFrontier: Boolean,
        clearedStage: Boolean,
        clearedStageNumber: Int?
    ): Int {
        if (!scored) return XP_PRACTICE
        val gate = clearedStage && clearedStageNumber != null && StageLadder.isGate(clearedStageNumber)
        return XP_SCORED_SESSION +
            (if (atFrontier) XP_FRONTIER_BONUS else 0) +
            (if (clearedStage) XP_STAGE_CLEAR else 0) +
            (if (gate) XP_GATE_CLEAR else 0)
    }

    /**
     * The receipt for one finished session: which events paid, and how much each one paid.
     *
     * Printed rather than merely added, because an unexplained total invites the reader to invent an
     * explanation — and the invented one is always "higher accuracy would have paid more", which is
     * exactly the belief this design exists to prevent.
     */
    data class Receipt(
        val scored: Boolean,
        val lines: List<Line>,
        val total: Int
    ) {
        data class Line(val event: Event, val xp: Int)

        enum class Event { SCORED_SESSION, FRONTIER, STAGE_CLEARED, GATE_CLEARED }
    }

    fun receiptFor(
        scored: Boolean,
        atFrontier: Boolean,
        clearedStage: Boolean,
        clearedStageNumber: Int?
    ): Receipt {
        if (!scored) return Receipt(scored = false, lines = emptyList(), total = XP_PRACTICE)
        val lines = mutableListOf(Receipt.Line(Receipt.Event.SCORED_SESSION, XP_SCORED_SESSION))
        if (atFrontier) lines += Receipt.Line(Receipt.Event.FRONTIER, XP_FRONTIER_BONUS)
        if (clearedStage) {
            lines += Receipt.Line(Receipt.Event.STAGE_CLEARED, XP_STAGE_CLEAR)
            if (clearedStageNumber != null && StageLadder.isGate(clearedStageNumber)) {
                lines += Receipt.Line(Receipt.Event.GATE_CLEARED, XP_GATE_CLEAR)
            }
        }
        // The receipt and the award are the same arithmetic; the test asserts they cannot disagree.
        return Receipt(scored = true, lines = lines, total = awardFor(scored, atFrontier, clearedStage, clearedStageNumber))
    }

    /**
     * Group an award ledger into weeks, keyed by the ISO week's Monday.
     *
     * The ledger is the only place XP has a date, so this is where "this week" and "your median week"
     * come from. It is a pure function of `(epochDay, xp)` pairs precisely so it can be tested without
     * a database, and so the same grouping serves the league, the strip and any future report.
     */
    fun weeklyTotals(awards: List<Pair<Long, Int>>): Map<Long, Int> =
        awards.groupBy { (epochDay, _) -> GoalEngine.weekStart(epochDay) }
            .mapValues { (_, rows) -> rows.sumOf { (_, xp) -> xp.coerceAtLeast(0) } }

    /** This week's total and the totals of the weeks before it, newest first. */
    fun thisWeekAndHistory(awards: List<Pair<Long, Int>>, todayEpochDay: Long): Pair<Int, List<Int>> {
        val weeks = weeklyTotals(awards)
        val thisWeek = GoalEngine.weekStart(todayEpochDay)
        val past = weeks.filterKeys { it < thisWeek }.toSortedMap(compareByDescending { it }).values.toList()
        return (weeks[thisWeek] ?: 0) to past
    }

    // ── levels ─────────────────────────────────────────────────────────────────────────────

    /** XP per level. Fixed, so two people never have different-sized levels for the same work. */
    const val XP_PER_LEVEL: Int = 300

    /** A level and how far into it the person is. */
    data class Level(
        val index: Int,
        val intoLevelXp: Int,
        val levelSpanXp: Int
    ) {
        val remainingXp: Int get() = (levelSpanXp - intoLevelXp).coerceAtLeast(0)
    }

    /**
     * Level for a lifetime XP total.
     *
     * Linear and published ([XP_PER_LEVEL]) because a level that needs an unexplained curve is a
     * level nobody can plan around — and planning around it is the entire point of the goal loop.
     */
    fun levelFor(totalXp: Int): Level {
        val safe = totalXp.coerceAtLeast(0)
        return Level(
            index = safe / XP_PER_LEVEL + 1,
            intoLevelXp = safe % XP_PER_LEVEL,
            levelSpanXp = XP_PER_LEVEL
        )
    }

    // ── badges ─────────────────────────────────────────────────────────────────────────────

    enum class Badge {
        FIRST_SCORED_SESSION,
        FIRST_CLEAR,
        FIRST_GATE,
        TEN_SCORED_SESSIONS,
        TWENTY_FIVE_SCORED_SESSIONS,
        ONE_PHASE_COMPLETE,
        HALF_THE_PATH,
        FULL_PATH,
        A_WEEK_ON_PLAN
    }

    /**
     * Every badge that the counts already justify.
     *
     * Derived, not stored: a badge list that is written once and then never recomputed drifts away
     * from the ledger the moment a session is restored from a backup. Everything here is a pure
     * function of what the database says *now*.
     */
    fun badges(
        scoredSessions: Int,
        clearedStagesMax: Int,
        gatesCleared: Int,
        weeksOnPlan: Int
    ): List<Badge> {
        val cleared = clearedStagesMax.coerceIn(0, StageLadder.STAGE_COUNT)
        val earned = mutableListOf<Badge>()
        if (scoredSessions >= 1) earned += Badge.FIRST_SCORED_SESSION
        if (scoredSessions >= 10) earned += Badge.TEN_SCORED_SESSIONS
        if (scoredSessions >= 25) earned += Badge.TWENTY_FIVE_SCORED_SESSIONS
        if (cleared >= 1) earned += Badge.FIRST_CLEAR
        if (gatesCleared >= 1) earned += Badge.FIRST_GATE
        if (cleared >= StageLadder.STEPS_PER_PHASE) earned += Badge.ONE_PHASE_COMPLETE
        if (cleared >= StageLadder.STAGE_COUNT / 2) earned += Badge.HALF_THE_PATH
        if (cleared >= StageLadder.STAGE_COUNT) earned += Badge.FULL_PATH
        if (weeksOnPlan >= 1) earned += Badge.A_WEEK_ON_PLAN
        return earned
    }

    // ── the league that is allowed ─────────────────────────────────────────────────────────

    enum class LeagueBand {
        /** Not enough history to say anything. */
        BASELINE,

        /** Well under your own usual week. */
        QUIET,

        /** Around your usual week. */
        USUAL,

        /** Above your usual week. */
        STRONG,

        /** The best week you have recorded. */
        RECORD
    }

    data class PersonalLeague(
        val thisWeekXp: Int,
        val medianXp: Int,
        val weeksOfHistory: Int,
        val band: LeagueBand
    ) {
        /** True when the card may make a comparative claim at all. */
        val isComparable: Boolean get() = band != LeagueBand.BASELINE
    }

    /**
     * This week against the median of your own previous weeks.
     *
     * Median rather than mean on purpose: one heroic week should not make every normal week look like
     * failure, and medians are what a person means by "a usual week" anyway.
     */
    fun personalLeague(thisWeekXp: Int, previousWeeksXp: List<Int>): PersonalLeague {
        val history = previousWeeksXp.filter { it >= 0 }
        if (history.size < MIN_WEEKS_FOR_LEAGUE) {
            return PersonalLeague(
                thisWeekXp = thisWeekXp.coerceAtLeast(0),
                medianXp = 0,
                weeksOfHistory = history.size,
                band = LeagueBand.BASELINE
            )
        }
        val sorted = history.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2 else sorted[mid]
        val best = sorted.last()
        val band = when {
            median <= 0 && thisWeekXp > 0 -> LeagueBand.STRONG
            median <= 0 -> LeagueBand.USUAL
            thisWeekXp > best -> LeagueBand.RECORD
            thisWeekXp >= median * 1.15 -> LeagueBand.STRONG
            thisWeekXp >= median * 0.75 -> LeagueBand.USUAL
            else -> LeagueBand.QUIET
        }
        return PersonalLeague(
            thisWeekXp = thisWeekXp.coerceAtLeast(0),
            medianXp = median,
            weeksOfHistory = history.size,
            band = band
        )
    }
}
