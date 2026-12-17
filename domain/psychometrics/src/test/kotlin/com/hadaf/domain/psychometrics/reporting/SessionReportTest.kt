package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.model.BilingualText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionReportTest {

    private val stage = ProgressNarrative.Stage(
        name = BilingualText("دروازهٔ توجه", "Attentional gate"),
        index = 14,
        total = 36
    )

    @Test
    fun anEmptyArchiveSaysSoInsteadOfShowingZeroes() {
        val document = SessionReport.compose(
            snapshot = null,
            stage = stage,
            stageAdvanced = false,
            stageHeld = false,
            accuracyPct = 0,
            barPct = 0
        )
        assertTrue(document.isEmpty)
        assertEquals(1, document.rows.size)
        assertEquals(SessionReport.Strength.ABSENT, document.rows.single().strength)
        assertTrue(document.paragraphs.single().fa.contains("داده"))
    }

    @Test
    fun theBoundaryIsAlwaysTheLastSentenceOfTheDocument() {
        val document = SessionReport.compose(null, stage, false, false, 0, 0)
        assertEquals(ProgressNarrative.boundary(), document.boundary)
        assertTrue(ProgressNarrative.boundary().fa.isNotBlank())
    }

    @Test
    fun trendClaimsAreBlockedBelowTheMinimumSessionCount() {
        val coverage = SessionReport.Coverage(sessions = 4, minimumForTrend = 6, usableSessions = 4)
        assertFalse(coverage.allowsTrend)
        assertTrue(coverage.statement().fa.contains("روند"))
        assertEquals(0.6667f, coverage.share, 0.001f)
    }

    @Test
    fun trendClaimsAreBlockedWhenTooFewSessionsWereUsable() {
        val coverage = SessionReport.Coverage(sessions = 9, minimumForTrend = 6, usableSessions = 1)
        assertFalse(coverage.allowsTrend)
        val earned = SessionReport.Coverage(sessions = 9, minimumForTrend = 6, usableSessions = 2)
        assertTrue(earned.allowsTrend)
    }

    @Test
    fun theCoverageShareNeverExceedsOne() {
        val deep = SessionReport.Coverage(sessions = 40, minimumForTrend = 6, usableSessions = 40)
        assertEquals(1.0f, deep.share, 0.0001f)
    }

    @Test
    fun aZeroMinimumCannotDivideByZero() {
        val coverage = SessionReport.Coverage(sessions = 3, minimumForTrend = 0, usableSessions = 3)
        assertEquals(0.0f, coverage.share, 0.0001f)
        assertTrue(coverage.allowsTrend)
    }

    @Test
    fun signedNumbersCarryTheirSignAndARealMinus() {
        assertEquals("+1.40", SessionReport.formatSigned(1.4, decimals = 2))
        assertEquals("−2.35", SessionReport.formatSigned(-2.35, decimals = 2))
        assertEquals("0.0", SessionReport.formatSigned(0.0, decimals = 1))
        assertEquals("—", SessionReport.formatSigned(Double.NaN))
    }

    @Test
    fun roundingDoesNotProduceADanglingDot() {
        assertEquals("+3.0", SessionReport.formatSigned(2.96, decimals = 1))
        assertEquals("+0.05", SessionReport.formatSigned(0.049, decimals = 2))
    }

    @Test
    fun everyStrengthHasItsOwnGlyph() {
        val glyphs = SessionReport.Strength.entries.map { SessionReport.strengthGlyph(it) }
        assertEquals(glyphs.size, glyphs.toSet().size)
    }
}
