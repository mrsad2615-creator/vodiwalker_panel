package com.hadaf.domain.psychometrics.measurement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultidimensionalIrtTest {

    private val items = listOf(
        MultidimensionalIrt.Item2D("f1", a1 = 1.6, a2 = 0.0, d = 0.0),
        MultidimensionalIrt.Item2D("f2", a1 = 1.2, a2 = 0.2, d = -0.4),
        MultidimensionalIrt.Item2D("l1", a1 = 0.0, a2 = 1.5, d = 0.2),
        MultidimensionalIrt.Item2D("l2", a1 = 0.1, a2 = 1.1, d = -0.6),
        MultidimensionalIrt.Item2D("x1", a1 = 0.9, a2 = 0.9, d = -0.2)
    )

    @Test
    fun probabilityAndInformationAgreeWithTheUnidimensionalCase() {
        val one = MultidimensionalIrt.Item2D("one", a1 = 1.0, a2 = 0.0, d = 0.0)
        assertEquals(0.5, MultidimensionalIrt.probability(one, 0.0, 99.0), 1e-9)
        val information = MultidimensionalIrt.informationMatrix(one, 0.0, 0.0)
        assertEquals(0.25, information[0][0], 1e-9)
        assertEquals(0.0, information[0][1], 1e-9)
    }

    @Test
    fun theDeterminantFallsWhenTheTwoDimensionsShareInformation() {
        val independent = MultidimensionalIrt.Item2D("i", 1.0, 1.0, 0.0)
        val determinant = MultidimensionalIrt.determinant(
            MultidimensionalIrt.testInformation(listOf(independent), 0.0, 0.0)
        )
        assertEquals(0.0, determinant, 1e-12)
        val distinct = MultidimensionalIrt.testInformation(listOf(items[0], items[2]), 0.0, 0.0)
        assertTrue(MultidimensionalIrt.determinant(distinct) > 0.0)
    }

    @Test
    fun aFluidOnlyResponderIsEstimatedHigherOnTheFluidDimension() {
        val responses = items.map { item ->
            val p = MultidimensionalIrt.probability(item, 1.5, 0.0)
            IrtResponse(item.id, p > 0.5)
        }
        val estimate = MultidimensionalIrt.estimate(responses, items, step = 0.5)
        assertTrue(estimate.theta1 > estimate.theta2, "θ1=${estimate.theta1} θ2=${estimate.theta2}")
    }

    @Test
    fun anEmptyLogReturnsThePriorRatherThanACorner() {
        val estimate = MultidimensionalIrt.estimate(emptyList(), items)
        assertEquals(0.0, estimate.theta1)
        assertEquals(0.0, estimate.theta2)
    }

    @Test
    fun aProfileSmallerThanItsOwnErrorIsNotAProfile() {
        assertFalse(MultidimensionalIrt.profileIsInterpretable(101.0, 104.0, se = 3.0))
        assertTrue(MultidimensionalIrt.profileIsInterpretable(100.0, 120.0, se = 3.0))
    }

    @Test
    fun itemsAreLabelledByWhereTheirSlopeVectorPoints() {
        assertTrue(MultidimensionalIrt.itemLabel(items[0]).second.contains("fluid"))
        assertTrue(MultidimensionalIrt.itemLabel(items[2]).second.contains("language"))
        assertTrue(MultidimensionalIrt.itemLabel(items[4]).second.contains("Cross-loading"))
        assertTrue(MultidimensionalIrt.itemLabel(MultidimensionalIrt.Item2D("z", 0.1, 0.1, 0.0)).second.contains("Low-discrimination"))
    }

    @Test
    fun theDiscriminationIsTheLengthOfTheSlopeVector() {
        assertEquals(2.0, MultidimensionalIrt.Item2D("t", 1.2, 1.6, 0.0).mdic, 1e-9)
    }
}
