package com.hadaf.domain.psychometrics.content

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PersianSentenceBankTest {

    @Test
    fun everyBankIsNonEmptyAndBilingual() {
        listOf(
            PersianSentenceBank.filler(),
            PersianSentenceBank.cues(),
            PersianSentenceBank.completions()
        ).forEach { bank ->
            assertTrue(bank.isNotEmpty())
            assertTrue(bank.all { it.fa.isNotBlank() && it.en.isNotBlank() && it.clauses >= 1 })
        }
        assertTrue(PersianSentenceBank.inhibitionPairs().all { it.target.fa != it.lure.fa })
        assertTrue(PersianSentenceBank.completions().all { it.completionFa != null && it.fa.contains("___") })
    }

    @Test
    fun aStreamHasTheCuesItWasAskedForAndNeverAtTheEdges() {
        val stream = PersianSentenceBank.prospectiveStream(length = 40, cueCount = 5, random = Random(4))
        assertEquals(40, stream.size)
        assertEquals(5, stream.count { it.second })
        assertTrue(!stream[0].second && !stream[1].second && !stream[38].second && !stream[39].second)
        val cuePositions = stream.indices.filter { stream[it].second }
        assertTrue(cuePositions.zipWithNext().all { (a, b) -> b - a > 1 }, "cues must not be adjacent")
    }

    @Test
    fun anImpossibleCueRequestIsClampedRatherThanCrashing() {
        val stream = PersianSentenceBank.prospectiveStream(length = 4, cueCount = 9, random = Random(1))
        assertEquals(4, stream.size)
        assertTrue(stream.count { it.second } <= 0)
    }

    @Test
    fun theProspectiveIndexPunishesPressingAtEverything() {
        val cueFlags = listOf(true, false, false, false, true, false)
        val perfect = PersianSentenceBank.prospectiveIndex(listOf(true, false, false, false, true, false), cueFlags)
        val promiscuous = PersianSentenceBank.prospectiveIndex(List(6) { true }, cueFlags)
        val silent = PersianSentenceBank.prospectiveIndex(List(6) { false }, cueFlags)
        assertEquals(1.0, perfect)
        assertEquals(0.0, promiscuous)
        assertEquals(0.0, silent)
    }

    @Test
    fun theIndexIsZeroWhenThereIsNoContrastToScore() {
        assertEquals(0.0, PersianSentenceBank.prospectiveIndex(listOf(true), listOf(true)))
        assertEquals(0.0, PersianSentenceBank.prospectiveIndex(emptyList(), emptyList()))
        assertEquals(0.0, PersianSentenceBank.prospectiveIndex(listOf(true, false), listOf(true)))
    }

    @Test
    fun meanClausesReflectsTheStreamAndNotTheBank() {
        val stream = PersianSentenceBank.prospectiveStream(20, 2, Random(8))
        val mean = PersianSentenceBank.meanClauses(stream)
        assertTrue(mean >= 1.0 && mean <= 2.5)
        assertEquals(0.0, PersianSentenceBank.meanClauses(emptyList()))
    }
}
