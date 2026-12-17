package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.model.BilingualText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProgressNarrativeTest {

    private val stage = ProgressNarrative.Stage(BilingualText("جستجوی دیداری", "Visual search"), 3, 36)

    private fun inputs(
        advanced: Boolean = true,
        held: Boolean = false,
        effort: Boolean = true,
        quality: Boolean = true,
        days: Long? = 1L
    ) = ProgressNarrative.Inputs(
        stage = stage,
        stageAdvanced = advanced,
        stageHeld = held,
        trendReal = true,
        trendSlopePerSession = 2.5,
        sessionsInWindow = 6,
        noise = 4.0,
        effortSufficient = effort,
        qualityUsable = quality,
        daysSinceLast = days,
        cadencePerWeek = 3.5,
        accuracyPct = 88,
        barPct = 80
    )

    @Test
    fun badNewsComesFirst() {
        val narrative = ProgressNarrative.compose(inputs(effort = false, advanced = false))
        assertTrue(narrative.sentences.first().en.contains("sufficient effort"))
        assertTrue(ProgressNarrative.headline(inputs(effort = false)).en.contains("not a measurement"))
    }

    @Test
    fun theBoundaryIsAlwaysLastAndCarriesTheTransferLimit() {
        val narrative = ProgressNarrative.compose(inputs())
        val last = narrative.sentences.last()
        assertTrue(last.en.contains("says nothing about intelligence"))
        assertTrue(last.fa.contains("تشخیص بالینی"))
    }

    @Test
    fun aFlaggedQualitySessionIsReportedAndTheStageLineStillAppears() {
        val narrative = ProgressNarrative.compose(inputs(quality = false, advanced = true))
        assertTrue(narrative.en().contains("not trustworthy"))
        assertTrue(narrative.en().contains("cleared"))
        assertTrue(narrative.sentences.size >= 4)
    }

    @Test
    fun aThinWindowSaysSoInsteadOfInventingATrend() {
        val thin = inputs().copy(sessionsInWindow = 2)
        val narrative = ProgressNarrative.compose(thin)
        assertTrue(narrative.en().contains("at least three sessions"))
    }

    @Test
    fun aTrendIsReportedWithItsNoiseAttached() {
        val narrative = ProgressNarrative.compose(inputs())
        assertTrue(narrative.en().contains("instrument's own error"))
        val unreal = ProgressNarrative.compose(inputs().copy(trendReal = false))
        assertTrue(unreal.en().contains("no trend is read yet"))
    }

    @Test
    fun aLongGapProducesAReturnInstructionRatherThanABlamelessSilence() {
        val narrative = ProgressNarrative.compose(inputs(days = 12L))
        assertTrue(narrative.en().contains("12 days"))
        assertTrue(narrative.en().contains("short session"))
    }

    @Test
    fun substanceRequiresMoreThanTheStageLineAndTheCaveat() {
        val held = ProgressNarrative.compose(inputs(advanced = false))
        assertTrue(ProgressNarrative.hasSubstance(held))
        assertFalse(ProgressNarrative.hasSubstance(ProgressNarrative.Narrative(listOf(ProgressNarrative.boundary()))))
        assertTrue(ProgressNarrative.compose(inputs()).en().contains("cleared"))
        assertEquals(1, listOf(ProgressNarrative.boundary()).size)
    }
}
