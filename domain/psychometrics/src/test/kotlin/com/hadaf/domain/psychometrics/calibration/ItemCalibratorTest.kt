package com.hadaf.domain.psychometrics.calibration

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The calibrator is judged the way any estimator should be: on data whose answer it does not know.
 *
 * A synthetic matrix is generated from known difficulties, the calibrator is run on the answers
 * only, and the fit is compared with the truth. Nothing in the test tells the fit which items were
 * hard.
 */
class ItemCalibratorTest {

    private val trueDifficulties = listOf(-1.2, -0.4, 0.0, 0.7, 1.4)

    private fun syntheticMatrix(seed: Long = 7L): Triple<List<Pair<String, Boolean>>, List<Int>, List<String>> {
        val rng = Random(seed)
        val itemIds = trueDifficulties.indices.map { "item_$it" }
        val responses = mutableListOf<Pair<String, Boolean>>()
        val persons = mutableListOf<Int>()
        for (person in 0 until 200) {
            val theta = -2.0 + 0.02 * person
            for (j in trueDifficulties.indices) {
                val p = 1.0 / (1.0 + kotlin.math.exp(-(theta - trueDifficulties[j])))
                responses += itemIds[j] to (rng.nextDouble() < p)
                persons += person
            }
        }
        return Triple(responses, persons, itemIds)
    }

    @Test
    fun theFitRecoversTheOrderAndTheSpacingOfKnownDifficulties() {
        val (responses, persons, items) = syntheticMatrix()
        val calibration = ItemCalibrator.fitRasch(responses, persons, items)

        assertEquals(5, calibration.items.size)
        assertTrue(calibration.converged)
        assertTrue(calibration.iterations in 1..200)

        val fitted = calibration.items.map { it.difficulty }
        fitted.zipWithNext().forEach { (lower, higher) ->
            assertTrue(higher > lower, "difficulty order was not recovered: $fitted")
        }

        // Correlation with the truth, and a mean absolute error a stage dial can live with.
        val meanTruth = trueDifficulties.average()
        val meanFit = fitted.average()
        val covariance = trueDifficulties.indices.sumOf { (trueDifficulties[it] - meanTruth) * (fitted[it] - meanFit) }
        val truthVar = trueDifficulties.sumOf { (it - meanTruth) * (it - meanTruth) }
        val fitVar = fitted.sumOf { (it - meanFit) * (it - meanFit) }
        val correlation = covariance / kotlin.math.sqrt(truthVar * fitVar)
        assertTrue(correlation > 0.95, "recovered difficulties do not track the truth: r=$correlation")

        val mae = trueDifficulties.indices.map { abs(trueDifficulties[it] - fitted[it]) }.average()
        assertTrue(mae < 0.6, "mean absolute error too large: $mae")
    }

    @Test
    fun theScaleIsCentredSoAnItemIsNotArbitrarilyHard() {
        val (responses, persons, items) = syntheticMatrix(seed = 11L)
        val calibration = ItemCalibrator.fitRasch(responses, persons, items)
        assertEquals(0.0, calibration.items.map { it.difficulty }.average(), 1e-6)
    }

    @Test
    fun theObservedProportionAndTheFitStatisticsAgreeWithTheData() {
        val (responses, persons, items) = syntheticMatrix(seed = 3L)
        val calibration = ItemCalibrator.fitRasch(responses, persons, items)

        calibration.items.forEach { item ->
            assertEquals(200, item.observations)
            assertTrue(item.pValue in 0.0..1.0)
            assertTrue(item.standardError > 0.0 && item.standardError.isFinite())
            assertTrue(item.infitMnSq.isFinite() && item.outfitMnSq.isFinite())
            // Data generated exactly from the model must fit it.
            assertTrue(item.outfitMnSq in 0.4..2.0, "outfit out of range for ${item.itemId}: ${item.outfitMnSq}")
        }

        // The hardest item must also be the one answered least often.
        val byDifficulty = calibration.items.sortedByDescending { it.difficulty }
        val byAccuracy = calibration.items.sortedBy { it.pValue }
        assertEquals(byAccuracy.first().itemId, byDifficulty.first().itemId)
    }

    @Test
    fun anImpossibleMatrixIsHandledWithoutDividingByZero() {
        // Everyone right on everything: no information, but no crash and no NaN difficulties.
        val items = listOf("a", "b")
        val responses = List(6) { index -> items[index % 2] to true }
        val persons = List(6) { it / 2 }
        val calibration = ItemCalibrator.fitRasch(responses, persons, items)
        assertEquals(2, calibration.items.size)
        calibration.items.forEach { assertTrue(it.difficulty.isFinite()) }
    }
}
