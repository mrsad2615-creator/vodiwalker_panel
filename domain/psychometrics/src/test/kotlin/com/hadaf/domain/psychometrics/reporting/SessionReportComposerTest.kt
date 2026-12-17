package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.quality.SessionQuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SessionReportComposerTest {

    private fun lab(id: LaboratoryId, score: Double?, reliability: Double = 0.85) =
        SessionReportComposer.LaboratoryResult(id, score, reliability, sessions = 4)

    private val cleanQuality = SessionQuality.Report(
        medianRtMs = 420.0,
        robustSlopeMsPerTrial = 0.0,
        lapseRate = 0.0,
        anticipationRate = 0.0,
        accuracyFirstHalf = 0.9,
        accuracySecondHalf = 0.9,
        flags = emptySet()
    )

    @Test
    fun aReportAlwaysEndsWithTheTransferBoundary() {
        val report = SessionReportComposer.compose(
            laboratories = listOf(lab(LaboratoryId.VISION, 108.0), lab(LaboratoryId.BRAIN, 112.0)),
            quality = cleanQuality,
            ladderStage = 7,
            ladderCleared = true
        )
        assertTrue(report.boundary.en.contains("not general intelligence"))
        assertTrue(report.boundary.fa.contains("نه افزایش هوش عمومی"))
        assertEquals(2, report.composites.size)
    }

    @Test
    fun aFlaggedRunIsCalledOutBeforeAnyScoreLine() {
        val flagged = cleanQuality.copy(flags = setOf(SessionQuality.Flag.LAPSE_HEAVY))
        val report = SessionReportComposer.compose(
            laboratories = listOf(lab(LaboratoryId.MEMORY, 100.0)),
            quality = flagged,
            ladderStage = 3,
            ladderCleared = false
        )
        assertEquals(SessionReportComposer.Tone.CAUTION, report.notes.first().tone)
        assertTrue(report.notes.first().text.en.contains("LAPSE_HEAVY"))
    }

    @Test
    fun aClearedStageAndAHeldStageSayDifferentThings() {
        val cleared = SessionReportComposer.compose(
            listOf(lab(LaboratoryId.VISION, 120.0)), cleanQuality, 9, true
        )
        val held = SessionReportComposer.compose(
            listOf(lab(LaboratoryId.VISION, 90.0)), cleanQuality, 9, false
        )
        assertTrue(cleared.notes.any { it.tone == SessionReportComposer.Tone.POSITIVE })
        assertTrue(held.notes.any { it.tone == SessionReportComposer.Tone.CAUTION })
        assertTrue(held.notes.none { it.tone == SessionReportComposer.Tone.POSITIVE })
    }

    @Test
    fun withNoDataTheHeadlineSaysSoRatherThanInventingAScore() {
        val report = SessionReportComposer.compose(
            laboratories = listOf(lab(LaboratoryId.READ, null, 0.0)),
            quality = null,
            ladderStage = 1,
            ladderCleared = null
        )
        assertTrue(report.headline.en.contains("Not enough data"))
        assertTrue(report.composites.all { it.standardScore == null })
    }

    @Test
    fun anAboveAverageCompositeIsNamedAsSuchWithBandAndPercentile() {
        val report = SessionReportComposer.compose(
            laboratories = listOf(lab(LaboratoryId.VISION, 118.0), lab(LaboratoryId.BRAIN, 116.0)),
            quality = cleanQuality,
            ladderStage = 12,
            ladderCleared = true
        )
        val fluid = report.composites.first { it.ability.toString() == "FLUID" }
        assertTrue(fluid.standardScore!! > 110.0)
        assertTrue(fluid.percentile!! > 80.0)
        assertTrue(fluid.band!!.en.contains("average", ignoreCase = true))
    }
}
