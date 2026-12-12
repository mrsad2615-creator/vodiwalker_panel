package com.hadaf.domain.psychometrics.goal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A receipt that disagrees with the award would be worse than no receipt: it would teach the person
 * to trust a number the app does not actually pay.
 */
class ReceiptTest {

    @Test
    fun theReceiptAddsUpToTheAwardInEveryCase() {
        listOf(
            Triple(true, true, 6),
            Triple(true, false, 7),
            Triple(false, true, 12),
            Triple(false, false, 36)
        ).forEach { (cleared, frontier, stage) ->
            val receipt = Momentum.receiptFor(true, frontier, cleared, if (cleared) stage else null)
            assertEquals(receipt.lines.sumOf { it.xp }, receipt.total, "stage $stage")
            assertEquals(
                Momentum.awardFor(true, frontier, cleared, if (cleared) stage else null),
                receipt.total
            )
        }
    }

    @Test
    fun aGateReceiptHasFourLinesAndAPlainClearHasThree() {
        assertEquals(3, Momentum.receiptFor(true, true, true, 7).lines.size)
        assertEquals(4, Momentum.receiptFor(true, true, true, 6).lines.size)
        assertEquals(2, Momentum.receiptFor(true, true, false, null).lines.size)
    }

    @Test
    fun practiceHasNoLinesAndNoTotal() {
        val receipt = Momentum.receiptFor(false, true, true, 6)
        assertFalse(receipt.scored)
        assertTrue(receipt.lines.isEmpty())
        assertEquals(0, receipt.total)
    }

    @Test
    fun theReceiptIsWrittenInBothLanguagesWithTheRightDigits() {
        val text = GoalCopy.receipt(Momentum.receiptFor(true, true, true, 6))
        assertTrue(text.fa.contains("۱۱۸"), text.fa)
        assertTrue(text.en.contains("118"), text.en)
    }
}
