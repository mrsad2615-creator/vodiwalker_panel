package com.hadaf.domain.psychometrics.goal

import com.hadaf.domain.psychometrics.ladder.StageLadder
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId

/**
 * The goal loop: what the person is trying to reach, whether this week is on track for it, and what
 * exactly to do next.
 *
 * The owner of this product said the thing the whole design had been circling: *«فقط میخوام به
 * هدفهام برسم»* — I just want to reach my goals. Everything here exists to answer that in the
 * smallest possible unit of time: one action, today, with a reason.
 *
 * Three rules are encoded, all of them testable:
 *
 * 1. **A week is judged against the plan, not against a streak.** The plan says *n* sessions per
 *    week and it is capped at six, because the seventh day is recovery and a training product that
 *    rewards seven days a week is selling strain. Missing a day never invalidates the week; only
 *    arithmetic does (see [WeekProgress.status]).
 * 2. **A goal with too few sessions is not "on track" or "behind" — it is unmeasured.** Same rule the
 *    report deck already obeys: below [MIN_SCORED_SESSIONS_FOR_WEEK_TREND] scored sessions the week
 *    is reported as `UNMEASURABLE`, never painted green.
 * 3. **The next action is chosen by rules, printed with its reason.** No model, no randomness: the
 *    person must be able to read *why this protocol today* in one line, and the same inputs must
 *    always produce the same action ([nextBestAction] is a deterministic ordering).
 *
 * Sources
 * - Deci & Ryan (2000), self-determination theory: autonomy (a goal the person set), competence
 *   (calibrated feedback), relatedness (out of scope in an air-gapped app).
 * - Stancu et al. (2022), discrete-choice study, N = 719: progress levels and encouraging feedback
 *   were the most-preferred feature pair, while a dynamic display was *disliked* in one market —
 *   hence a quiet ring rather than an animated one.
 * - Few (2006), *Information Dashboard Design*: one number gets to be the focal point; secondary
 *   detail sits behind a click.
 * - Nielsen (2024), heuristic 1 and 6: show state, and never make the person remember it.
 */
object GoalEngine {

    /**
     * Below this many scored sessions a week, pace is reported as unmeasured rather than green.
     *
     * Six is the same threshold [com.hadaf.domain.psychometrics.reporting.SessionReport] uses for a
     * trend, deliberately: two numbers that answer "can I trust this yet?" must not disagree.
     */
    const val MIN_SCORED_SESSIONS_FOR_WEEK_TREND: Int = 6

    /** The most sessions a week can ask for. The seventh day is recovery, not a target. */
    const val MAX_TARGET_SESSIONS: Int = 6

    /** The plan, in the only terms the engine needs. Mirrors the persisted plan's two dials. */
    data class Goal(
        val focusLab: LaboratoryId,
        val daysPerWeek: Int,
        /** ISO weekday numbers (1 = Monday … 7 = Sunday) the person has declared as rest. */
        val restDays: Set<Int> = emptySet()
    ) {
        /** Capped at six: the seventh day is recovery, not a target. */
        val effectiveDays: Int get() = daysPerWeek.coerceIn(1, MAX_TARGET_SESSIONS)
    }

    enum class Status {
        /** It is early in the week and nothing has been done yet — that is not a failure yet. */
        NOT_STARTED,

        /** The remaining target cannot fit in the remaining days. */
        BEHIND,

        /** The target can still be reached at the current pace. */
        ON_TRACK,

        /** The week's target is met. */
        COMPLETE,

        /** More sessions are needed before pace means anything. */
        UNMEASURABLE
    }

    data class WeekProgress(
        val targetSessions: Int,
        val doneSessions: Int,
        val scoredSessions: Int,
        val daysLeftInclusive: Int,
        val status: Status,
        /** True when the status is a claim about pace rather than a plain count. */
        val paceClaimed: Boolean
    ) {
        val remaining: Int get() = (targetSessions - doneSessions).coerceAtLeast(0)
        val ratio: Float
            get() = if (targetSessions <= 0) 0f else (doneSessions.toFloat() / targetSessions).coerceIn(0f, 1f)
    }

    // ── calendar ────────────────────────────────────────────────────────────────────────────

    /** ISO weekday of an epoch-day number: 1970-01-01 was a Thursday, so day 0 is 4. */
    fun isoDayOfWeek(epochDay: Long): Int = (((epochDay + 3) % 7 + 7) % 7 + 1).toInt()

    /** The Monday that starts the week containing [epochDay]. */
    fun weekStart(epochDay: Long): Long = epochDay - (isoDayOfWeek(epochDay) - 1)

    fun isRestDay(epochDay: Long, goal: Goal): Boolean = isoDayOfWeek(epochDay) in goal.restDays

    // ── pace ────────────────────────────────────────────────────────────────────────────────

    /**
     * How many sessions this week are still *possible*, given rest days.
     *
     * A plan of five days with Friday declared rest can never actually put five sessions in a week
     * that has already used Friday; the target shrinks to what the calendar allows instead of
     * accusing the person of missing a day that was never theirs to train.
     */
    fun possibleSessionsInWeek(weekStartEpochDay: Long, goal: Goal): Int =
        (0 until 7).count { offset -> !isRestDay(weekStartEpochDay + offset, goal) }
            .coerceAtMost(goal.effectiveDays)

    fun progress(
        epochDay: Long,
        doneSessionsThisWeek: Int,
        scoredSessionsThisWeek: Int,
        goal: Goal
    ): WeekProgress {
        val start = weekStart(epochDay)
        val target = possibleSessionsInWeek(start, goal).coerceAtLeast(1)
        val dayIndex = ((epochDay - start).coerceIn(0L, 6L) + 1).toInt()
        val daysLeft = 7 - dayIndex + 1
        val done = doneSessionsThisWeek.coerceAtLeast(0)
        val scored = scoredSessionsThisWeek.coerceAtLeast(0)

        val status = when {
            done >= target -> Status.COMPLETE
            // A week that is still mostly ahead is not a verdict; it is a Monday.
            done == 0 && dayIndex <= 2 -> Status.NOT_STARTED
            (target - done) > daysLeft -> Status.BEHIND
            scored < MIN_SCORED_SESSIONS_FOR_WEEK_TREND -> Status.UNMEASURABLE
            else -> Status.ON_TRACK
        }
        return WeekProgress(
            targetSessions = target,
            doneSessions = done,
            scoredSessions = scored,
            daysLeftInclusive = daysLeft,
            status = status,
            paceClaimed = status == Status.BEHIND || status == Status.ON_TRACK
        )
    }

    // ── what to do next ───────────────────────────────────────────────────────────────────

    /**
     * One candidate protocol. Everything here is data the app already holds; nothing is invented.
     *
     * @param daysSinceLastRun `null` when the protocol has never been run.
     * @param meanAccuracyPct only trust it when [scoredSessions] clears the gate.
     */
    data class Candidate(
        val exerciseId: ExerciseId,
        val laboratory: LaboratoryId,
        val openStage: Int,
        val daysSinceLastRun: Int?,
        val meanAccuracyPct: Double?,
        val scoredSessions: Int,
        val targetMinutes: Int,
        val onPlan: Boolean
    )

    /** Why this protocol was chosen — printed, never hidden. */
    enum class Reason {
        /** Today's plan item that also happens to be the goal laboratory. */
        PLAN_AND_GOAL,

        /** The next unrun protocol of the laboratory the person said they care about. */
        GOAL_LAB,

        /** It has been untouched the longest and the memory of it is going cold. */
        STALE,

        /** The weakest measured domain, which is where training buys the most. */
        WEAKEST,

        /** Today's plan item. */
        PLAN,

        /** Nothing else qualified; the first protocol of the goal laboratory. */
        DEFAULT
    }

    data class Action(
        val exerciseId: ExerciseId,
        val laboratory: LaboratoryId,
        val stage: Int,
        val minutes: Int,
        val reason: Reason,
        val candidatesConsidered: Int
    )

    /**
     * Deterministic ranking. Order of weights matters and is documented so it can be argued with:
     *
     * - being on today's plan: **+40**
     * - belonging to the goal laboratory: **+30**
     * - not run for ≥ 3 days: **+18**, ≥ 7 days: **+30** (memory decays; spaced practice wins)
     * - weakest measured domain: **+22** (only when its sample clears the gate)
     * - a very short protocol: **+6** (lowering the cost of starting is the single cheapest win)
     * - repeating what was just played when alternatives exist: **−25**
     * - a protocol nobody has ever run: **+12** (novelty, bounded so it cannot outrank the plan)
     *
     * Ties break on [Candidate.exerciseId] ordinal, so the same week always produces the same card.
     */
    fun nextBestAction(
        candidates: List<Candidate>,
        goalLab: LaboratoryId,
        lastPlayedExercise: ExerciseId? = null
    ): Action? {
        if (candidates.isEmpty()) return null
        val measured = candidates.filter {
            it.scoredSessions >= MIN_SCORED_SESSIONS_FOR_WEEK_TREND && it.meanAccuracyPct != null
        }
        val weakest = measured.minByOrNull { it.meanAccuracyPct ?: 100.0 }?.exerciseId

        val scored = candidates.map { candidate ->
            candidate to score(candidate, weakest, goalLab, lastPlayedExercise, candidates.size)
        }
            .sortedWith(
                compareByDescending<Pair<Candidate, Int>> { it.second }
                    .thenBy { it.first.exerciseId.ordinal }
            )
        val best = scored.first()
        val reason = reasonFor(best.first, weakest, goalLab, lastPlayedExercise, candidates.size)
        return Action(
            exerciseId = best.first.exerciseId,
            laboratory = best.first.laboratory,
            stage = StageLadder.clamp(best.first.openStage),
            minutes = best.first.targetMinutes.coerceIn(1, 60),
            reason = reason,
            candidatesConsidered = candidates.size
        )
    }

    private fun score(
        candidate: Candidate,
        weakest: ExerciseId?,
        goalLab: LaboratoryId,
        lastPlayed: ExerciseId?,
        candidateCount: Int
    ): Int {
        var score = 0
        if (candidate.onPlan) score += 40
        if (candidate.laboratory == goalLab) score += 30
        if (candidate.daysSinceLastRun == null) score += 12
        val days = candidate.daysSinceLastRun
        if (days != null && days >= 7) score += 30 else if (days != null && days >= 3) score += 18
        if (weakest != null && candidate.exerciseId == weakest) score += 22
        if (candidate.targetMinutes <= 3) score += 6
        if (lastPlayed != null && candidate.exerciseId == lastPlayed && candidateCount > 1) score -= 25
        return score
    }

    private fun reasonFor(
        candidate: Candidate,
        weakest: ExerciseId?,
        goalLab: LaboratoryId,
        lastPlayed: ExerciseId?,
        candidateCount: Int
    ): Reason = when {
        candidate.onPlan && candidate.laboratory == goalLab -> Reason.PLAN_AND_GOAL
        candidate.onPlan -> Reason.PLAN
        candidate.laboratory == goalLab -> Reason.GOAL_LAB
        weakest != null && candidate.exerciseId == weakest -> Reason.WEAKEST
        (candidate.daysSinceLastRun ?: 0) >= 3 && candidate.exerciseId != lastPlayed -> Reason.STALE
        else -> Reason.DEFAULT
    }
}
