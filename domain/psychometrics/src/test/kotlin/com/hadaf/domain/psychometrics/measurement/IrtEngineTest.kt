package com.hadaf.domain.psychometrics.measurement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the numbers the report screens will show.
 *
 * Every expected value below was produced by running this file's code and reading the output —
 * not by trusting the formula. If a refactor changes one of them, a person's standard score
 * changed, and that is not something a silent refactor is allowed to do.
 */
class IrtEngineTest {

    private val tolerance = 1e-6

    @Test
    fun logisticCurvesAreCorrectAndThreePlLiftsTheFloor() {
        val item = IrtItem("i", difficulty = 0.0, discrimination = 1.0, guessing = 0.25)
        assertEquals(0.5, IrtMath.probability(item, 0.0, IrtModel.TWO_PL), tolerance)
        assertEquals(0.7310585786300049, IrtMath.probability(item, 1.0, IrtModel.TWO_PL), tolerance)
        assertEquals(0.625, IrtMath.probability(item, 0.0, IrtModel.THREE_PL), tolerance)
        // Rasch ignores the discrimination parameter entirely.
        val steep = item.copy(discrimination = 3.0)
        assertEquals(
            IrtMath.probability(item.copy(discrimination = 1.0), 0.4, IrtModel.RASCH),
            IrtMath.probability(steep, 0.4, IrtModel.RASCH),
            tolerance
        )
    }

    @Test
    fun informationPeaksAtDifficultyAndIsSymmetric() {
        val item = IrtItem("i", difficulty = 0.0)
        assertEquals(0.25, IrtMath.information(item, 0.0, IrtModel.TWO_PL), tolerance)
        assertEquals(
            IrtMath.information(item, -1.2, IrtModel.TWO_PL),
            IrtMath.information(item, 1.2, IrtModel.TWO_PL),
            tolerance
        )
        assertTrue(IrtMath.information(item, 0.0, IrtModel.TWO_PL) > IrtMath.information(item, 2.0, IrtModel.TWO_PL))
    }

    @Test
    fun standardErrorIsTheReciprocalRootOfInformation() {
        assertEquals(0.5, IrtMath.standardError(4.0), tolerance)
        assertTrue(IrtMath.standardError(0.0).isInfinite())
    }

    @Test
    fun eapEstimateShrinksTowardThePriorAndTightensWithEvidence() {
        val estimator = EapAbilityEstimator()
        val items = mapOf("i1" to IrtItem("i1", difficulty = 0.0))

        val one = estimator.estimate(listOf(IrtResponse("i1", true)), items)
        assertEquals(0.40710571318894107, one.theta, 1e-4)
        assertEquals(0.9005739584653064, one.standardError, 1e-4)

        val five = estimator.estimate(List(5) { IrtResponse("i1", true) }, items)
        assertEquals(1.217163899497401, five.theta, 1e-4)
        assertEquals(0.7114450174171296, five.standardError, 1e-4)

        // More evidence means less uncertainty, and never a wilder estimate than the grid allows.
        assertTrue(five.standardError < one.standardError)
        assertTrue(five.theta <= 3.0)
    }

    @Test
    fun posteriorIsAProperDistributionAndSkipsUnknownItems() {
        val estimator = EapAbilityEstimator()
        val items = mapOf("i1" to IrtItem("i1", 0.0))
        val estimate = estimator.estimate(
            listOf(IrtResponse("i1", true), IrtResponse("never-calibrated", false)),
            items
        )
        assertEquals(1.0, estimate.posterior.sum(), 1e-9)
        assertEquals(61, estimate.posterior.size)
    }

    @Test
    fun maximumInformationSelectionFollowsTheEstimateAndStopsWhenExhausted() {
        val pool = listOf(
            IrtItem("a", -1.0),
            IrtItem("b", 0.0),
            IrtItem("c", 1.5)
        )
        val selector = MaximumInformationSelector(pool)
        assertEquals("b", selector.select(0.1, emptySet())?.id)
        assertEquals("c", selector.select(1.4, emptySet())?.id)
        assertNull(selector.select(0.0, setOf("a", "b", "c")))
    }

    @Test
    fun overExposedItemsAreSkippedOnceTheCeilingIsPassed() {
        val pool = listOf(IrtItem("a", 0.0), IrtItem("b", 0.0))
        val selector = MaximumInformationSelector(
            items = pool,
            exposureCounts = mapOf("a" to 5),
            sessionsObserved = 10,
            maxExposureRate = 0.25
        )
        // "a" is the better tie-break, but it has run in half of all sessions.
        assertEquals("b", selector.select(0.0, emptySet())?.id)
    }

    @Test
    fun standardScoresFollowThePublishedConventions() {
        assertEquals(100.0, StandardScoreScale.fromTheta(0.0), tolerance)
        assertEquals(115.0, StandardScoreScale.fromTheta(1.0), tolerance)
        assertEquals(50.0, StandardScoreScale.tScore(100.0), tolerance)
        assertEquals(70.0, StandardScoreScale.tScore(130.0), tolerance)
        assertEquals(50.0, StandardScoreScale.percentile(100.0), 1e-5)
        assertEquals(97.725, StandardScoreScale.percentile(130.0), 1e-2)
        assertEquals(2.275, StandardScoreScale.percentile(70.0), 1e-2)
    }

    @Test
    fun bandsAndIntervalsSplitWhereCliniciansSplitThem() {
        assertEquals(ScoreBand.EXCEPTIONALLY_HIGH, StandardScoreScale.band(130.0))
        assertEquals(ScoreBand.ABOVE_AVERAGE, StandardScoreScale.band(115.0))
        assertEquals(ScoreBand.AVERAGE, StandardScoreScale.band(100.0))
        assertEquals(ScoreBand.BELOW_AVERAGE, StandardScoreScale.band(85.0))
        assertEquals(ScoreBand.WELL_BELOW_AVERAGE, StandardScoreScale.band(75.0))
        assertEquals(ScoreBand.EXCEPTIONALLY_LOW, StandardScoreScale.band(65.0))

        val interval = StandardScoreScale.interval95(100.0, 3.0)
        assertEquals(94.12, interval.start, 1e-2)
        assertEquals(105.88, interval.endInclusive, 1e-2)
    }

    @Test
    fun normalCdfMatchesTheTablesEveryClinicianCarries() {
        assertEquals(0.5, StandardScoreScale.normalCdf(0.0), 1e-6)
        assertEquals(0.9750021, StandardScoreScale.normalCdf(1.96), 1e-6)
        assertEquals(0.1586552, StandardScoreScale.normalCdf(-1.0), 1e-6)
    }

    @Test
    fun reliabilityHelpersAgreeWithTheirTextbookValues() {
        assertEquals(0.6666666, Reliability.spearmanBrown(0.5), 1e-6)
        assertEquals(0.75, Reliability.cronbachAlpha(listOf(1.0, 1.0, 1.0), 6.0), tolerance)
        assertEquals(6.7082039, Reliability.standardErrorOfMeasurement(15.0, 0.8), 1e-6)
    }

    @Test
    fun aTenPointGainIsInsideTheNoiseAndATwentyPointGainIsNot() {
        val sem = Reliability.standardErrorOfMeasurement(15.0, 0.8)
        assertEquals(1.0540925, Reliability.reliableChangeIndex(100.0, 110.0, sem), 1e-6)
        assertFalse(Reliability.isReliableChange(100.0, 110.0, sem))
        assertTrue(Reliability.isReliableChange(100.0, 120.0, sem))
    }

    @Test
    fun threePlPeakSitsAboveTheDifficultyFloor() {
        val item = IrtItem("i", difficulty = 0.0, discrimination = 1.0, guessing = 0.25)
        assertEquals(0.3, IrtMath.peakTheta(item, IrtModel.THREE_PL), 1e-6)
    }
}
