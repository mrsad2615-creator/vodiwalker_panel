package com.hadaf.domain.psychometrics.analytics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdherenceModelTest {

    private fun sessions(days: List<Long>, completed: (Long) -> Boolean = { true }) =
        days.map { AdherenceModel.Session(it, completed(it)) }

    @Test
    fun aRegularTrainerHasNoRiskAndAnHonestCadence() {
        val history = sessions((0L..20L).filter { it % 2 == 0L })
        val report = AdherenceModel.analyse(history, today = 20L)
        assertEquals(AdherenceModel.Risk.NONE, report.riskLevel)
        assertTrue(report.cadencePerWeek > 2.5 && report.cadencePerWeek < 4.0)
        assertTrue(report.currentStreak >= 1)
        assertTrue(report.noteEn.contains("Cadence"))
        assertTrue(AdherenceModel.freshness(report) > 0.7)
    }

    @Test
    fun aLongGapIsCalledWhatItIs() {
        val history = sessions(listOf(0L, 2L, 4L, 6L))
        val report = AdherenceModel.analyse(history, today = 40L)
        assertEquals(AdherenceModel.Risk.LAPSED, report.riskLevel)
        assertTrue(report.noteEn.contains("return plan"))
        assertTrue(AdherenceModel.freshness(report) < 0.5)
    }

    @Test
    fun noSessionsAtAllIsAStartNotAFailure() {
        val report = AdherenceModel.analyse(emptyList(), today = 5L)
        assertEquals(0, report.currentStreak)
        assertEquals(null, report.daysSinceLast)
        assertTrue(report.noteEn.contains("one short session"))
        assertEquals(0, AdherenceModel.projectedSessions(report, 7))
    }

    @Test
    fun abandonedSessionsDoNotCountTowardTheStreak() {
        val history = sessions(listOf(10L, 11L, 12L)) { it != 12L }
        val report = AdherenceModel.analyse(history, today = 12L)
        assertEquals(2, report.longestStreak)
        assertEquals(1L, report.daysSinceLast)
    }

    @Test
    fun stabilityNeedsEnoughGapsAndLowSpread() {
        assertFalse(AdherenceModel.isStable(sessions(listOf(1L, 2L))))
        val steady = sessions((0L..14L).step(2).toList())
        assertTrue(AdherenceModel.isStable(steady))
        val erratic = sessions(listOf(0L, 1L, 9L, 10L, 19L, 20L, 27L))
        assertFalse(AdherenceModel.isStable(erratic))
    }

    @Test
    fun aCadenceChangeIsOnlyReportedWhenItIsReal() {
        val before = AdherenceModel.analyse(sessions(listOf(0L, 3L, 6L, 9L, 12L)), today = 12L)
        val after = AdherenceModel.analyse(sessions((0L..12L).toList()), today = 12L)
        assertTrue(AdherenceModel.cadenceChanged(before, after))
        assertFalse(AdherenceModel.cadenceChanged(before, before))
        assertTrue(AdherenceModel.readout(after).contains("cadence"))
    }
}
