package com.hadaf.domain.psychometrics.memory

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * The MEMORY laboratory's rules, pinned before a single screen exists.
 *
 * A protocol is a scoring rule plus a stimulus; the screen is the last thing built, not the
 * first. These tests are what makes that order possible.
 */
class MemorySuiteTest {

    @Test
    fun theCatalogueHasEightDistinctProtocolsEachWithASource() {
        assertEquals(8, MemoryCatalog.protocols.size)
        assertEquals("Miller (1956); Wechsler (2008)", MemoryCatalog.spec(MemoryProtocolId.VERBAL_FORWARD_SPAN).citation)
        val titles = MemoryCatalog.protocols.map { it.title.resolve(com.hadaf.domain.psychometrics.model.AppLanguage.FA) }
        assertEquals(titles.size, titles.toSet().size, "two protocols share a Persian title")
        val constructs = MemoryCatalog.protocols.map { it.construct }
        assertEquals(constructs.size, constructs.toSet().size, "two protocols measure the same construct")
        assertTrue(MemoryCatalog.protocols.all { it.minLength in 2..20 && it.maxLength > it.minLength })
    }

    @Test
    fun stageLengthRampsAcrossTheSameThirtySixStagesAndClamps() {
        val id = MemoryProtocolId.VERBAL_FORWARD_SPAN
        val spec = MemoryCatalog.spec(id)
        assertEquals(spec.minLength, MemoryCatalog.lengthForStage(id, 1))
        assertEquals(spec.maxLength, MemoryCatalog.lengthForStage(id, 36))
        assertEquals(spec.minLength, MemoryCatalog.lengthForStage(id, -5))
        assertEquals(spec.maxLength, MemoryCatalog.lengthForStage(id, 99))
        val mid = MemoryCatalog.lengthForStage(id, 18)
        assertTrue(mid in spec.minLength..spec.maxLength)
    }

    @Test
    fun spanGenerationIsDeterministicAndNeverRepeatsALetterImmediately() {
        val a = MemoryTrialGenerator.generate(MemoryProtocolId.VERBAL_FORWARD_SPAN, 12, seed = 42L, length = 6)
        val b = MemoryTrialGenerator.generate(MemoryProtocolId.VERBAL_FORWARD_SPAN, 12, seed = 42L, length = 6)
        assertEquals(a, b)
        val spans = a.filterIsInstance<MemoryTrialSpec.Span>()
        assertEquals(12, spans.size)
        spans.forEach { span ->
            assertEquals(6, span.tokens.size)
            span.tokens.zipWithNext().forEach { (left, right) ->
                assertTrue(left != right, "a doubled letter is a rhythm cue, not a memory load")
            }
        }
    }

    @Test
    fun backwardSpanIsMarkedBackwardAndForwardIsNot() {
        val forward = MemoryTrialGenerator.generate(MemoryProtocolId.VERBAL_FORWARD_SPAN, 2, 7L, 4)
            .filterIsInstance<MemoryTrialSpec.Span>()
        val backward = MemoryTrialGenerator.generate(MemoryProtocolId.VERBAL_BACKWARD_SPAN, 2, 7L, 4)
            .filterIsInstance<MemoryTrialSpec.Span>()
        assertTrue(forward.none { it.backward })
        assertTrue(backward.all { it.backward })
    }

    @Test
    fun theStaircaseStopsAtTwoFailuresAndKeepsTheLastPassedLevel() {
        val outcome = SpanScorer.score(
            listOf(
                SpanAttempt(2, true), SpanAttempt(2, false),
                SpanAttempt(3, true), SpanAttempt(3, true),
                SpanAttempt(4, false), SpanAttempt(4, false)
            )
        )
        assertEquals(3, outcome.span)
        assertEquals(6, outcome.trialsAdministered)
        assertEquals(3, outcome.hits)
        assertTrue(outcome.discontinued)
        assertEquals(1.0, outcome.standardError)
    }

    @Test
    fun theNextLevelDependsOnHowManyTrialsTheLevelHasHad() {
        assertNull(SpanScorer.nextLevel(listOf(SpanAttempt(3, false), SpanAttempt(3, false))))
        assertEquals(2, SpanScorer.nextLevel(emptyList()))
        assertEquals(3, SpanScorer.nextLevel(listOf(SpanAttempt(2, true), SpanAttempt(2, false))))
        assertEquals(2, SpanScorer.nextLevel(listOf(SpanAttempt(2, true))))
        assertEquals(0, SpanScorer.score(emptyList()).span)
    }

    @Test
    fun serialPositionSeparatesPrimacyFromRecency() {
        val words = listOf("a", "b", "c", "d", "e", "f", "g", "h", "i")
        val recalled = listOf("a", "b", "c", "g", "h", "i")
        val curve = SerialPositionScorer.curve(words, recalled)
        assertEquals(1.0, curve.primacy, 1e-9)
        assertEquals(0.0, curve.middle, 1e-9)
        assertEquals(1.0, curve.recency, 1e-9)
        assertFalse(curve.isFlat)

        val flat = SerialPositionScorer.curve(words, words)
        assertTrue(flat.isFlat)
    }

    @Test
    fun freeRecallSubtractsIntrusionsRatherThanAddingThem() {
        assertEquals(0.6, RecallScorer.score(studied = 10, recalled = 6), 1e-9)
        assertEquals(0.5, RecallScorer.score(studied = 10, recalled = 6, falseAlarms = 1), 1e-9)
        assertEquals(0.0, RecallScorer.score(studied = 10, recalled = 1, falseAlarms = 3), 1e-9)
        assertEquals(0.0, RecallScorer.score(studied = 0, recalled = 4), 1e-9)
    }

    @Test
    fun aProspectiveHitIsWorthNothingIfThePersonPressesEverywhere() {
        val clean = ProspectiveScorer.score(triggerPresented = true, respondedInWindow = true, falseAlarms = 0, fillerTrials = 20)
        assertTrue(clean.calibrated)
        val triggerHappy = ProspectiveScorer.score(true, true, falseAlarms = 4, fillerTrials = 20)
        assertFalse(triggerHappy.calibrated)
        assertEquals(16, triggerHappy.correctRejections)
        val missed = ProspectiveScorer.score(true, false, falseAlarms = 0, fillerTrials = 20)
        assertFalse(missed.hit)
    }

    @Test
    fun implicitLearningIsPositiveOnlyWhenTheStructuredBlockIsFaster() {
        val index = SequenceLearningScorer.learningIndex(listOf(400.0, 410.0), listOf(600.0, 620.0))
        assertEquals(0.33606557377049173, index, 1e-9)
        assertTrue(index > 0)
        val reversed = SequenceLearningScorer.learningIndex(listOf(600.0, 620.0), listOf(400.0, 410.0))
        assertTrue(reversed < 0)
        assertEquals(0.0, SequenceLearningScorer.learningIndex(emptyList(), listOf(1.0)))
        assertTrue(SequenceLearningScorer.standardError(listOf(400.0), listOf(600.0)).isInfinite())
    }

    @Test
    fun updatingProbesAlwaysAgreeWithTheWindowTheyAskAbout() {
        val trials = MemoryTrialGenerator.generate(MemoryProtocolId.RUNNING_UPDATING, 10, seed = 11L, length = 3)
            .filterIsInstance<MemoryTrialSpec.Updating>()
        assertEquals(10, trials.size)
        trials.forEach { trial ->
            val window = trial.stream.takeLast(trial.windowSize)
            assertEquals(trial.probe in window, trial.probeWasInWindow)
        }
    }

    @Test
    fun patternTrialsStayInsideTheirGridAndStudyTimeGrowsWithTheLoad() {
        val trials = MemoryTrialGenerator.generate(MemoryProtocolId.PATTERN_MEMORY, 6, seed = 5L, length = 8)
            .filterIsInstance<MemoryTrialSpec.Pattern>()
        assertEquals(6, trials.size)
        trials.forEach { trial ->
            assertTrue(trial.litCells.all { it in 0 until trial.gridSize * trial.gridSize })
            assertTrue(trial.studyMs > 0)
        }
        val light = trials.minByOrNull { it.litCells.size }!!
        val heavy = trials.maxByOrNull { it.litCells.size }!!
        assertTrue(heavy.studyMs >= light.studyMs)
    }

    @Test
    fun theProspectiveTriggerSitsInsideTheStreamAndFiresOnTheDigitNine() {
        val trials = MemoryTrialGenerator.generate(MemoryProtocolId.PROSPECTIVE_MEMORY, 1, seed = 3L, length = 4)
            .filterIsInstance<MemoryTrialSpec.Prospective>()
        val trial = trials.single()
        assertTrue(trial.triggerIndex in trial.fillerStream.indices)
        assertEquals(9, trial.fillerStream[trial.triggerIndex])
        assertTrue(trial.windowMs > 0)
    }

    @Test
    fun updatingAccuracyIsAPlainProportion() {
        assertEquals(0.5, UpdatingScorer.accuracy(listOf(true, false)), 1e-9)
        assertEquals(0.0, UpdatingScorer.accuracy(emptyList()), 1e-9)
    }
}
