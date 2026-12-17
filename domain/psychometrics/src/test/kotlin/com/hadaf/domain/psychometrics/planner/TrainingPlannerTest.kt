package com.hadaf.domain.psychometrics.planner

import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrainingPlannerTest {

    private fun state(
        exercise: ExerciseId,
        stage: Int = 1,
        lastPlayed: Long? = null,
        accuracy: Int? = null,
        failed: Int = 0
    ) = TrainingPlanner.ProtocolState(exercise, stage, lastPlayed, accuracy, failed)

    @Test
    fun theIntervalGrowsInsideAPhaseAndResetsAtItsGate() {
        assertEquals(1, TrainingPlanner.intervalDays(1))
        assertEquals(6, TrainingPlanner.intervalDays(6))
        assertEquals(1, TrainingPlanner.intervalDays(7))
        assertEquals(6, TrainingPlanner.intervalDays(36))
        assertTrue(TrainingPlanner.intervalDays(0) >= 1)
    }

    @Test
    fun aForgottenProtocolOutranksAFreshOne() {
        val today = 100L
        val fresh = state(ExerciseId.VISION_VISUAL_SEARCH, lastPlayed = today - 1)
        val stale = state(ExerciseId.BRAIN_DUAL_N_BACK, lastPlayed = today - 6)
        val never = state(ExerciseId.READ_DEEP_COMPREHENSION)
        assertTrue(TrainingPlanner.priority(never, today) > TrainingPlanner.priority(fresh, today))
        assertTrue(TrainingPlanner.priority(stale, today) > TrainingPlanner.priority(fresh, today))
    }

    @Test
    fun aHeldStageIsPrioritisedHarderThanAFreshOne() {
        val today = 40L
        val held = state(ExerciseId.TYPE_PRECISION_ACCURACY, lastPlayed = today - 2, failed = 2)
        val fresh = state(ExerciseId.TYPE_PRECISION_ACCURACY, lastPlayed = today - 2, failed = 0)
        assertTrue(TrainingPlanner.priority(held, today) > TrainingPlanner.priority(fresh, today))
    }

    @Test
    fun thePlanNeverRepeatsAProtocolOnTheSameDay() {
        val states = ExerciseId.byLaboratory(LaboratoryId.MEMORY).map { state(it, lastPlayed = 1L) }
        val plan = TrainingPlanner.build(states, startEpochDay = 10L, days = 5, sessionsPerDay = 3)
        plan.entries.groupBy { it.epochDay }.forEach { (_, entries) ->
            assertEquals(entries.size, entries.map { it.exerciseId }.toSet().size)
        }
    }

    @Test
    fun restDaysAppearOnceTheRunGetsLong() {
        val states = listOf(state(ExerciseId.VISION_MOT, lastPlayed = 1L), state(ExerciseId.BRAIN_INHIBITORY_CONTROL, lastPlayed = 1L))
        val plan = TrainingPlanner.build(states, startEpochDay = 0L, days = 7, sessionsPerDay = 1, restEveryDays = 3)
        assertTrue(plan.restDays.isNotEmpty(), "a seven-day plan with no rest day is a schedule, not a plan")
        assertTrue(plan.entries.none { it.epochDay in plan.restDays })
    }

    @Test
    fun thePlanPrefersADifferentLaboratoryWhenItCan() {
        val states = listOf(
            state(ExerciseId.VISION_VISUAL_SEARCH, lastPlayed = 1L),
            state(ExerciseId.VISION_MOT, lastPlayed = 1L),
            state(ExerciseId.BRAIN_DUAL_N_BACK, lastPlayed = 1L)
        )
        val plan = TrainingPlanner.build(states, startEpochDay = 5L, days = 3, sessionsPerDay = 2, restEveryDays = 9)
        val firstDay = plan.onDay(5L)
        assertEquals(2, firstDay.size)
        assertEquals(2, firstDay.map { it.laboratory }.toSet().size)
    }

    @Test
    fun everyEntryCarriesAReasonAndTheBalanceAddsUp() {
        val states = listOf(
            state(ExerciseId.VISION_MOT, lastPlayed = 1L),
            state(ExerciseId.MEM_FORWARD_SPAN, lastPlayed = null),
            state(ExerciseId.BRAIN_INHIBITORY_CONTROL, lastPlayed = 2L, failed = 1)
        )
        val plan = TrainingPlanner.build(states, startEpochDay = 3L, days = 4, sessionsPerDay = 2)
        assertTrue(plan.entries.all { it.reason.fa.isNotBlank() && it.reason.en.isNotBlank() })
        assertEquals(plan.entries.size, TrainingPlanner.balance(plan).values.sum())
        assertTrue(TrainingPlanner.summarise(plan).contains("sessions"))
    }
}
