package com.hadaf.domain.psychometrics.calibration

import com.hadaf.domain.psychometrics.measurement.IrtItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalibrationPolicyTest {

    private val shipped = listOf(
        IrtItem("a", -1.0),
        IrtItem("b", 0.0),
        IrtItem("c", 1.0),
        IrtItem("d", 2.0)
    )

    private fun responses(perItem: Int, ids: List<String>, correctRate: Double = 0.6): List<Pair<String, Boolean>> =
        ids.flatMap { id -> List(perItem) { index -> id to (index.toDouble() / perItem < correctRate) } }

    @Test
    fun aThinLogIsRefusedWithReasonsRatherThanFitted() {
        val verdict = CalibrationPolicy.evaluate(responses(3, listOf("a", "b", "c", "d")), shipped)
        assertFalse(verdict.shouldCalibrate)
        assertTrue(verdict.reasonsEn.any { it.contains("below") })
        assertTrue(verdict.reasonsFa.isNotEmpty())
    }

    @Test
    fun aLogCoveringOneNarrowBandIsAlsoRefused() {
        val dense = responses(40, listOf("a", "b", "c", "d"))
        val shippedNarrow = listOf(IrtItem("a", 0.0), IrtItem("b", 0.2), IrtItem("c", 0.1), IrtItem("d", 0.3))
        val verdict = CalibrationPolicy.evaluate(dense, shippedNarrow)
        assertFalse(verdict.shouldCalibrate)
        assertTrue(verdict.reasonsEn.any { it.contains("spread") })
    }

    @Test
    fun aWideAndDeepLogIsAccepted() {
        val verdict = CalibrationPolicy.evaluate(responses(40, listOf("a", "b", "c", "d")), shipped)
        assertTrue(verdict.shouldCalibrate, verdict.reasonsEn.joinToString())
        assertEquals(160, verdict.responses)
        assertEquals(4, verdict.itemsCovered)
        assertTrue(verdict.spreadLogits >= 1.0)
    }

    @Test
    fun shrinkageMovesAnItemOnlyAsFarAsItsOwnPrecisionJustifies() {
        val item = IrtItem("a", 0.0)
        val loose = ItemCalibrator.CalibratedItem("a", 2.0, standardError = 1.5, infitMnSq = 1.0, outfitMnSq = 1.0, observedCorrect = 5, observations = 12)
        val tight = loose.copy(standardError = 0.25)
        val shrunkLoose = CalibrationPolicy.shrink(item, loose)
        val shrunkTight = CalibrationPolicy.shrink(item, tight)
        assertTrue(shrunkLoose.weightOnFit < shrunkTight.weightOnFit)
        assertTrue(shrunkLoose.posterior < 1.0, "a loose fit must stay near the shipped prior")
        assertTrue(shrunkLoose.posterior in 0.0..2.0)
        assertTrue(shrunkTight.posterior > shrunkLoose.posterior)
    }

    @Test
    fun anItemThatBarelyMovedIsNotRewritten() {
        val calibration = ItemCalibrator.Calibration(
            items = listOf(
                ItemCalibrator.CalibratedItem("a", 0.05, 0.2, 1.0, 1.0, 20, 40),
                ItemCalibrator.CalibratedItem("b", 1.9, 0.2, 1.0, 1.0, 10, 40)
            ),
            iterations = 20,
            converged = true,
            maxAbsChange = 1e-7,
            personReliability = 0.8
        )
        val merged = CalibrationPolicy.merge(shipped, calibration)
        assertTrue(merged.any { it.itemId == "b" })
        assertTrue(CalibrationPolicy.describe(merged).contains("items moved"))
    }

    @Test
    fun describeSaysNothingMovedWhenNothingDid() {
        assertEquals("no item moved enough to be rewritten", CalibrationPolicy.describe(emptyList()))
    }
}
