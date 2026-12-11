package com.hadaf.domain.psychometrics.goal

import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The goal loop is arithmetic on purpose: a person who is told "you are behind" is owed the same
 * certainty as a person who is told "you cleared the stage".
 */
class GoalEngineTest {

    // 2026-12-01 is a Tuesday, epoch day 20_788.
    private val tuesday: Long = 20_788L

    private val goal = GoalEngine.Goal(
        focusLab = LaboratoryId.VISION,
        daysPerWeek = 5,
        restDays = setOf(5) // Friday
    )

    @Test
    fun theCalendarAgreesWithTheIsoWeek() {
        assertEquals(2, GoalEngine.isoDayOfWeek(tuesday))
        assertEquals(tuesday - 1, GoalEngine.weekStart(tuesday))
        assertEquals(1, GoalEngine.isoDayOfWeek(GoalEngine.weekStart(tuesday)))
        // Sunday is ISO 7 and still belongs to the same week; the next Monday starts a new one.
        assertEquals(7, GoalEngine.isoDayOfWeek(tuesday + 5))
        assertEquals(GoalEngine.weekStart(tuesday), GoalEngine.weekStart(tuesday + 5))
        assertEquals(tuesday + 6, GoalEngine.weekStart(tuesday + 6))
    }

    @Test
    fun aRestDayShrinksTheTargetInsteadOfStealingADay() {
        // Five days wanted and six still open: the target stays five.
        val possible = GoalEngine.possibleSessionsInWeek(GoalEngine.weekStart(tuesday), goal)
        assertEquals(5, possible)

        // Six days wanted with two rest days: the calendar only holds five, so five it is.
        val tight = GoalEngine.Goal(LaboratoryId.VISION, daysPerWeek = 6, restDays = setOf(5, 6))
        assertEquals(5, GoalEngine.possibleSessionsInWeek(GoalEngine.weekStart(tuesday), tight))
    }

    @Test
    fun theSeventhDayIsNeverATarget() {
        val greedy = GoalEngine.Goal(LaboratoryId.BRAIN, daysPerWeek = 7)
        assertEquals(6, greedy.effectiveDays)
        assertEquals(6, GoalEngine.possibleSessionsInWeek(GoalEngine.weekStart(tuesday), greedy))
    }

    @Test
    fun mondayWithNothingDoneIsNotAFailure() {
        val monday = GoalEngine.weekStart(tuesday)
        val progress = GoalEngine.progress(monday, doneSessionsThisWeek = 0, scoredSessionsThisWeek = 0, goal = goal)
        assertEquals(GoalEngine.Status.NOT_STARTED, progress.status)
        assertFalse(progress.paceClaimed)
    }

    @Test
    fun aWeekThatCanStillBeFinishedIsOnTrackOnlyWhenItIsMeasured() {
        val friday = GoalEngine.weekStart(tuesday) + 4
        val thin = GoalEngine.progress(friday, doneSessionsThisWeek = 2, scoredSessionsThisWeek = 2, goal = goal)
        assertEquals(GoalEngine.Status.UNMEASURABLE, thin.status)

        val measured = GoalEngine.progress(friday, doneSessionsThisWeek = 2, scoredSessionsThisWeek = 6, goal = goal)
        assertEquals(GoalEngine.Status.ON_TRACK, measured.status)
        assertTrue(measured.paceClaimed)
    }

    @Test
    fun aWeekThatCannotBeFinishedSaysSoEvenOnThursday() {
        // Sunday: target 5, done 2, one day left -> three sessions cannot fit in one day.
        val sunday = GoalEngine.weekStart(tuesday) + 6
        val progress = GoalEngine.progress(sunday, doneSessionsThisWeek = 2, scoredSessionsThisWeek = 2, goal = goal)
        assertEquals(GoalEngine.Status.BEHIND, progress.status)
    }

    @Test
    fun meetingTheTargetClosesTheWeek() {
        val progress = GoalEngine.progress(tuesday, doneSessionsThisWeek = 5, scoredSessionsThisWeek = 6, goal = goal)
        assertEquals(GoalEngine.Status.COMPLETE, progress.status)
        assertEquals(0, progress.remaining)
        assertEquals(1f, progress.ratio, 1e-4f)
    }

    // ── next best action ───────────────────────────────────────────────────────────────────

    private fun candidate(
        exercise: ExerciseId,
        lab: LaboratoryId,
        days: Int?,
        score: Double? = null,
        scored: Int = 0,
        minutes: Int = 4,
        onPlan: Boolean = false
    ) = GoalEngine.Candidate(
        exerciseId = exercise,
        laboratory = lab,
        openStage = 8,
        daysSinceLastRun = days,
        meanAccuracyPct = score,
        scoredSessions = scored,
        targetMinutes = minutes,
        onPlan = onPlan
    )

    @Test
    fun todaysPlanBeatsEverythingElse() {
        val action = GoalEngine.nextBestAction(
            candidates = listOf(
                candidate(ExerciseId.VISION_VISUAL_SEARCH, LaboratoryId.VISION, days = 1, score = 62.0, scored = 12),
                candidate(ExerciseId.MEM_FORWARD_SPAN, LaboratoryId.MEMORY, days = 30, onPlan = true)
            ),
            goalLab = LaboratoryId.VISION
        )
        assertNotNull(action)
        assertEquals(ExerciseId.MEM_FORWARD_SPAN, action.exerciseId)
        assertEquals(GoalEngine.Reason.PLAN, action.reason)
    }

    @Test
    fun withNoPlanTheGoalLaboratoryWins() {
        val action = GoalEngine.nextBestAction(
            candidates = listOf(
                candidate(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, LaboratoryId.TYPE, days = 0, minutes = 2),
                candidate(ExerciseId.READ_PACED_CONTROLLED, LaboratoryId.READ, days = 9)
            ),
            goalLab = LaboratoryId.READ
        )
        assertNotNull(action)
        assertEquals(ExerciseId.READ_PACED_CONTROLLED, action.exerciseId)
        assertEquals(GoalEngine.Reason.GOAL_LAB, action.reason)
    }

    @Test
    fun aStaleWeakProtocolIsChosenAndTheReasonSaysWhy() {
        val action = GoalEngine.nextBestAction(
            candidates = listOf(
                candidate(ExerciseId.BRAIN_RULE_SHIFTING, LaboratoryId.BRAIN, days = 1, score = 88.0, scored = 20),
                candidate(ExerciseId.BRAIN_INHIBITORY_CONTROL, LaboratoryId.BRAIN, days = 12, score = 61.0, scored = 20)
            ),
            goalLab = LaboratoryId.VISION
        )
        assertNotNull(action)
        assertEquals(ExerciseId.BRAIN_INHIBITORY_CONTROL, action.exerciseId)
        assertTrue(
            action.reason == GoalEngine.Reason.WEAKEST || action.reason == GoalEngine.Reason.STALE,
            "reason was ${action.reason}"
        )
    }

    @Test
    fun aThinSampleIsNeverCalledWeak() {
        // Three scored sessions is not evidence of weakness; the engine must not punish a new user.
        val action = GoalEngine.nextBestAction(
            candidates = listOf(
                candidate(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, LaboratoryId.TYPE, days = 2, score = 95.0, scored = 12),
                candidate(ExerciseId.TYPE_LEXICAL_FLUENCY, LaboratoryId.TYPE, days = 2, score = 40.0, scored = 2)
            ),
            goalLab = LaboratoryId.VISION
        )
        assertNotNull(action)
        assertEquals(ExerciseId.TYPE_CHRONOMETRIC_SPRINT, action.exerciseId)
    }

    @Test
    fun theSameInputsAlwaysProduceTheSameAction() {
        val candidates = listOf(
            candidate(ExerciseId.VISION_VISUAL_SEARCH, LaboratoryId.VISION, days = 5),
            candidate(ExerciseId.VISION_PERIPHERAL_UFOV, LaboratoryId.VISION, days = 5)
        )
        val first = GoalEngine.nextBestAction(candidates, goalLab = LaboratoryId.VISION)
        val second = GoalEngine.nextBestAction(candidates.reversed(), goalLab = LaboratoryId.VISION)
        assertEquals(first?.exerciseId, second?.exerciseId)
    }

    @Test
    fun theActionCannotNameAStageOutsideTheLadder() {
        val action = GoalEngine.nextBestAction(
            candidates = listOf(candidate(ExerciseId.VISION_VISUAL_SEARCH, LaboratoryId.VISION, days = 3).copy(openStage = 99)),
            goalLab = LaboratoryId.VISION
        )
        assertEquals(36, action?.stage)
    }

    @Test
    fun anEmptyPlanListOffersNothing() {
        assertNull(GoalEngine.nextBestAction(emptyList(), goalLab = LaboratoryId.VISION))
    }
}
