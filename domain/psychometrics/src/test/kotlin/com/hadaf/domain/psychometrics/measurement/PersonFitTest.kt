package com.hadaf.domain.psychometrics.measurement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PersonFitTest {

    private val items = mapOf(
        "-1" to IrtItem("-1", -1.0),
        "-0.5" to IrtItem("-0.5", -0.5),
        "0" to IrtItem("0", 0.0),
        "0.5" to IrtItem("0.5", 0.5),
        "1" to IrtItem("1", 1.0)
    )

    private fun log(correctIds: List<String>) = items.keys.map { IrtResponse(it, it in correctIds) }

    @Test
    fun anOrderedSessionFitsAndIsNotFlagged() {
        val responses = log(listOf("-1", "-0.5", "0"))
        val index = PersonFit.evaluate(responses, items, theta = -0.2)
        assertFalse(index.flagged, "infit=${index.infit} outfit=${index.outfit}")
        assertTrue(index.infit in 0.5..1.5)
        assertTrue(index.summaryEn().contains("fits"))
    }

    @Test
    fun answeringOnlyTheHardestItemsIsFlaggedAsTooSporadic() {
        val responses = log(listOf("1", "0.5"))
        val index = PersonFit.evaluate(responses, items, theta = 0.0)
        assertTrue(index.flagged)
        assertTrue(index.flagsEn.isNotEmpty() && index.flagsFa.isNotEmpty())
    }

    @Test
    fun anEmptyOrUnknownLogIsHonestRatherThanPerfect() {
        val index = PersonFit.evaluate(emptyList(), items, 0.0)
        assertEquals(0, index.usableResponses)
        assertFalse(index.flagged)
        assertTrue(index.flagsEn.first().contains("No usable response"))
        val unknown = PersonFit.evaluate(listOf(IrtResponse("ghost", true)), items, 0.0)
        assertEquals(0, unknown.usableResponses)
    }

    @Test
    fun guttmanErrorsCountOnlyTheImpossibleOrderings() {
        val (errors, pairs) = PersonFit.guttmanErrors(log(listOf("-1", "-0.5", "0")), items)
        assertEquals(0, errors)
        assertEquals(10, pairs)

        val (broken, brokenPairs) = PersonFit.guttmanErrors(log(listOf("1")), items)
        assertEquals(4, broken, "answering only the hardest item breaks every comparison with an easier one")
        assertEquals(10, brokenPairs)
    }

    @Test
    fun theCautionIndexIsZeroForAnOrderedLogAndPositiveForAScatteredOne() {
        assertEquals(0.0, PersonFit.cautionIndex(log(listOf("-1", "-0.5", "0")), items))
        assertTrue(PersonFit.cautionIndex(log(listOf("1")), items) > 0.0)
        assertEquals(0.0, PersonFit.cautionIndex(emptyList(), items))
    }

    @Test
    fun theZScoreIsCappedAndTheCautionPredicateAgreesWithTheFlags() {
        val index = PersonFit.Index(infit = 3.0, outfit = 9.0, usableResponses = 5, flagged = true, flagsFa = listOf("x"), flagsEn = listOf("x"))
        assertEquals(10.0, PersonFit.outfitZ(index, usable = 5), 1e-9)
        assertEquals(0.0, PersonFit.outfitZ(index, usable = 1))
        assertTrue(PersonFit.needsCaution(index, caution = 0.0))
        assertTrue(!PersonFit.needsCaution(PersonFit.Index(1.0, 1.0, 5, false, emptyList(), emptyList()), 0.1))
    }

    @Test
    fun theLogLikelihoodIsLowerForAnUnlikelyLog() {
        val plausible = PersonFit.logLikelihood(log(listOf("-1", "-0.5", "0")), items, 0.0)
        val unlikely = PersonFit.logLikelihood(log(listOf("1")), items, 0.0)
        assertTrue(unlikely < plausible)
    }
}
