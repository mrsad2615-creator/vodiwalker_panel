package com.hadaf.domain.psychometrics.adaptive

import com.hadaf.domain.psychometrics.measurement.AbilityEstimate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DifficultyGovernorTest {

    private fun run(accuracy: Double, usable: Boolean = true) = DifficultyGovernor.Attempt(5, accuracy, usable)

    @Test
    fun aStrongRunMovesExactlyOneStepAndNeverMore() {
        val decision = DifficultyGovernor.decide(5, listOf(run(0.95), run(0.96), run(0.97)))
        assertEquals(6, decision.dial)
        assertTrue(decision.changed)
        val atCeiling = DifficultyGovernor.decide(10, listOf(run(0.99)))
        assertEquals(10, atCeiling.dial)
    }

    @Test
    fun aWeakRunStepsDownAndTheFloorHolds() {
        assertEquals(4, DifficultyGovernor.decide(5, listOf(run(0.60))).dial)
        assertEquals(1, DifficultyGovernor.decide(1, listOf(run(0.20))).dial)
    }

    @Test
    fun stayingInTheChannelChangesNothing() {
        val decision = DifficultyGovernor.decide(7, listOf(run(0.82), run(0.78)))
        assertEquals(7, decision.dial)
        assertFalse(decision.changed)
        assertTrue(DifficultyGovernor.isInChannel(listOf(run(0.82), run(0.78))))
    }

    @Test
    fun aFlaggedRunIsNotEvidence() {
        val decision = DifficultyGovernor.decide(5, listOf(run(0.30, usable = false), run(0.30, usable = false)))
        assertEquals(5, decision.dial)
        assertFalse(decision.changed)
    }

    @Test
    fun anEstimateProposesADialButOnlyAsFarAsItsOwnPrecisionAllows() {
        val confident = AbilityEstimate(theta = 1.6, standardError = 0.25, posterior = DoubleArray(0))
        val unsure = AbilityEstimate(theta = 1.6, standardError = 1.20, posterior = DoubleArray(0))
        val tight = DifficultyGovernor.fromEstimate(confident)
        val wide = DifficultyGovernor.fromEstimate(unsure)
        assertTrue(tight > wide, "a confident estimate should be allowed further from the centre")
        assertTrue(wide in 1..10)
    }
}
