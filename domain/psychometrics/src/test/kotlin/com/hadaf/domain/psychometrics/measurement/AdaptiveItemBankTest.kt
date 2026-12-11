package com.hadaf.domain.psychometrics.measurement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AdaptiveItemBankTest {

    private fun bank(): AdaptiveItemBank = AdaptiveItemBank(
        items = listOf(
            AdaptiveItemBank.BankItem(IrtItem("e1", -1.5), "easy"),
            AdaptiveItemBank.BankItem(IrtItem("e2", -0.8), "easy"),
            AdaptiveItemBank.BankItem(IrtItem("m1", -0.2), "mid"),
            AdaptiveItemBank.BankItem(IrtItem("m2", 0.4), "mid"),
            AdaptiveItemBank.BankItem(IrtItem("h1", 1.0), "hard"),
            AdaptiveItemBank.BankItem(IrtItem("h2", 1.8), "hard")
        )
    )

    @Test
    fun theFirstItemIsTheMostInformativeOneAtThePrior() {
        val bank = bank()
        val first = bank.selectNext(emptySet(), null, emptyMap())
        assertNotNull(first)
        // At theta = 0 the most informative item is the one closest to zero difficulty.
        assertEquals("m1", first.item.id)
    }

    @Test
    fun aCorrectAnswerAtTheTopOfTheBankPushesSelectionUpward() {
        val bank = bank()
        val first = bank.selectNext(emptySet(), null, emptyMap())!!
        val second = bank.selectNext(setOf(first.item.id), AbilityEstimate(2.0, 0.5, DoubleArray(0)), emptyMap())
        assertNotNull(second)
        assertTrue(second.item.difficulty > first.item.difficulty, "selection did not adapt: ${second.item.id}")
    }

    @Test
    fun aWeakPersonGetsAnEasierItemAndNotTheHardOne() {
        val bank = bank()
        val chosen = bank.selectNext(setOf("m1"), AbilityEstimate(-2.0, 0.6, DoubleArray(0)), mapOf("easy" to 1))
        assertNotNull(chosen)
        assertTrue(chosen.family != "hard", "chosen ${chosen.item.id} for a weak estimate")
    }

    @Test
    fun theSessionStopsOnPrecisionOrOnTheCapAndSaysWhich() {
        val precise = bank().run(respond = { true }, settings = AdaptiveItemBank.Settings(maxItems = 3, targetSe = 0.05, minItems = 1))
        assertEquals(AdaptiveItemBank.StopReason.ITEM_CAP, precise.stopReason)
        assertEquals(3, precise.administered.size)
        assertTrue(precise.administered.toSet().size == 3, "an item was administered twice")

        val impatient = bank().run(respond = { true }, settings = AdaptiveItemBank.Settings(maxItems = 20, targetSe = 4.0, minItems = 2))
        assertEquals(AdaptiveItemBank.StopReason.TARGET_REACHED, impatient.stopReason)
        assertTrue(impatient.administered.size <= 2)
    }

    @Test
    fun anEmptyBankEndsTheSessionInsteadOfLooping() {
        val empty = AdaptiveItemBank(emptyList())
        val session = empty.run(respond = { true })
        assertEquals(AdaptiveItemBank.StopReason.BANK_EXHAUSTED, session.stopReason)
        assertEquals(0, session.administered.size)
        assertEquals(null, session.estimate)
        assertEquals(0.0, empty.spread())
    }

    @Test
    fun exposureIsMeasuredAgainstSessionsAndRelaxesWhenTheBankRunsDry() {
        val spent = AdaptiveItemBank.BankItem(IrtItem("y", 0.0), "mid", administrations = 99)
        val fresh = AdaptiveItemBank(
            items = listOf(
                AdaptiveItemBank.BankItem(IrtItem("a", -1.0), "easy"),
                AdaptiveItemBank.BankItem(IrtItem("b", -0.5), "easy"),
                AdaptiveItemBank.BankItem(IrtItem("c", 0.0), "mid"),
                AdaptiveItemBank.BankItem(IrtItem("d", 0.5), "mid"),
                AdaptiveItemBank.BankItem(IrtItem("e", 1.0), "hard"),
                AdaptiveItemBank.BankItem(IrtItem("f", 1.5), "hard")
            )
        )
        assertTrue(fresh.shouldExpose(spent), "before any session every item is offered")
        fresh.run({ true }, AdaptiveItemBank.Settings(maxItems = 1, minItems = 0))
        assertTrue(!fresh.shouldExpose(spent), "a heavily used item must sit out while the bank is fresh")

        val dry = AdaptiveItemBank(
            items = listOf(
                spent,
                AdaptiveItemBank.BankItem(IrtItem("d", -0.5), "easy"),
                AdaptiveItemBank.BankItem(IrtItem("e", 0.5), "hard")
            )
        )
        dry.run({ true }, AdaptiveItemBank.Settings(maxItems = 1, minItems = 0))
        dry.run({ true }, AdaptiveItemBank.Settings(maxItems = 1, minItems = 0))
        dry.run({ true }, AdaptiveItemBank.Settings(maxItems = 1, minItems = 0))
        assertTrue(dry.shouldExpose(spent), "the cap must relax rather than leave the bank unusable")
    }

    @Test
    fun contentBalanceAndCoverageReportTheirOwnLimits() {
        val bank = bank()
        assertTrue(bank.isBalanced(mapOf("easy" to 2, "mid" to 2, "hard" to 1)))
        assertTrue(!bank.isBalanced(mapOf("easy" to 8, "mid" to 1)))
        assertEquals(3.3, bank.spread(), 1e-9)
        assertTrue(bank.coverage(1.0) > bank.coverage(9.0))
    }

    @Test
    fun projectedErrorFallsWithMoreItemsAndIsNeverZero() {
        val bank = bank()
        val estimate = AbilityEstimate(0.0, 0.9, DoubleArray(0))
        val now = bank.projectedStandardError(listOf(IrtResponse("m1", true)), estimate, 0)
        val later = bank.projectedStandardError(listOf(IrtResponse("m1", true)), estimate, 3)
        assertTrue(later < now)
        assertTrue(later > 0.0)
    }
}
