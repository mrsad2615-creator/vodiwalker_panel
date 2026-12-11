package com.hadaf.domain.psychometrics.brain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwitchingCostModelTest {

    private fun block(repeatRt: Double, switchRt: Double, singleRt: Double, n: Int = 10): List<SwitchingCostModel.Trial> =
        buildList {
            repeat(n) { add(SwitchingCostModel.Trial("REPEAT", repeatRt + (it % 3) * 5.0, true)) }
            repeat(n) { add(SwitchingCostModel.Trial("SWITCH", switchRt + (it % 3) * 5.0, true)) }
            repeat(n) { add(SwitchingCostModel.Trial("SINGLE", singleRt + (it % 3) * 5.0, true)) }
        }

    @Test
    fun mixingAndShiftCostsAreKeptApart() {
        val cost = SwitchingCostModel.analyse(block(repeatRt = 700.0, switchRt = 850.0, singleRt = 550.0))
        assertTrue(cost.shiftCostMs in 130.0..170.0, "shift ${cost.shiftCostMs}")
        assertTrue(cost.mixingCostMs in 130.0..170.0, "mixing ${cost.mixingCostMs}")
        assertTrue(cost.shiftIsReliable)
        assertTrue(cost.noteEn.contains("Shift cost"))
    }

    @Test
    fun aDifferenceSmallerThanItsOwnErrorIsNotACost() {
        // A noisy block: the 6 ms gap is far inside the spread of these trials.
        val noisy = mutableListOf<SwitchingCostModel.Trial>()
        repeat(10) { index ->
            noisy += SwitchingCostModel.Trial("REPEAT", 560.0 + index * 30.0, true)
            noisy += SwitchingCostModel.Trial("SWITCH", 566.0 + index * 30.0, true)
            noisy += SwitchingCostModel.Trial("SINGLE", 550.0 + index * 30.0, true)
        }
        val cost = SwitchingCostModel.analyse(noisy)
        assertFalse(cost.shiftIsReliable)
        assertTrue(cost.noteEn.contains("smaller than its own error"))
        assertEquals(1.0, SwitchingCostModel.efficiency(cost))
    }

    @Test
    fun aNegativeShiftCostIsCalledAContaminatedBlock() {
        val cost = SwitchingCostModel.analyse(block(repeatRt = 900.0, switchRt = 700.0, singleRt = 800.0))
        assertTrue(cost.shiftCostMs < 0.0)
        assertTrue(cost.noteEn.contains("order"))
    }

    @Test
    fun anticipationsAndLapsesAreExcludedBeforeTheMedians() {
        val messy = block(700.0, 850.0, 550.0) + listOf(
            SwitchingCostModel.Trial("SWITCH", 120.0, true),
            SwitchingCostModel.Trial("SWITCH", 6000.0, true),
            SwitchingCostModel.Trial("REPEAT", 500.0, false)
        )
        val cost = SwitchingCostModel.analyse(messy)
        assertTrue(cost.switchMedianMs < 1000.0)
        assertTrue(cost.shiftCostMs > 100.0)
    }

    @Test
    fun aBlockMissingAConditionReportsNoCostRatherThanZero() {
        val onlyRepeat = List(10) { SwitchingCostModel.Trial("REPEAT", 700.0, true) }
        val cost = SwitchingCostModel.analyse(onlyRepeat)
        assertEquals(0.0, cost.shiftCostMs)
        assertFalse(cost.shiftIsReliable)
        assertTrue(cost.noteEn.contains("both repeat and switch"))
    }

    @Test
    fun theDesignCheckCatchesDriftAndSingleConditionBlocks() {
        // Interleaved conditions with a stable median: the design a switching analysis assumes.
        val steady = (0 until 36).map { index ->
            when (index % 3) {
                0 -> SwitchingCostModel.Trial("REPEAT", 700.0 + (index % 2) * 10.0, true)
                1 -> SwitchingCostModel.Trial("SWITCH", 850.0 + (index % 2) * 10.0, true)
                else -> SwitchingCostModel.Trial("SINGLE", 550.0 + (index % 2) * 10.0, true)
            }
        }
        assertTrue(SwitchingCostModel.designIsSound(steady))
        val drifting = steady.mapIndexed { index, trial ->
            trial.copy(reactionTimeMs = trial.reactionTimeMs + index * 12.0)
        }
        assertFalse(SwitchingCostModel.designIsSound(drifting))
        assertFalse(SwitchingCostModel.designIsSound(List(30) { SwitchingCostModel.Trial("REPEAT", 700.0, true) }))
        assertFalse(SwitchingCostModel.designIsSound(List(5) { SwitchingCostModel.Trial("SWITCH", 700.0, true) }))
    }

    @Test
    fun errorsAreCountedPerConditionBecauseACostBoughtWithErrorsIsNotASaving() {
        var switchSeen = 0
        val trials = block(700.0, 850.0, 550.0).map { trial ->
            if (trial.condition == "SWITCH" && switchSeen++ < 2) trial.copy(correct = false) else trial
        }
        assertTrue(SwitchingCostModel.errorRate(trials, "SWITCH") > 0.0)
        assertEquals(0.0, SwitchingCostModel.errorRate(trials, "REPEAT"))
        assertEquals(0.0, SwitchingCostModel.errorRate(trials, "UNKNOWN"))
    }
}
