package com.hadaf.domain.psychometrics

import com.hadaf.domain.psychometrics.adaptive.AdaptiveInputVector
import com.hadaf.domain.psychometrics.adaptive.BayesianAdaptiveEngine
import com.hadaf.domain.psychometrics.adaptive.StaircaseRule
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.generators.LaboratoryTrialGenerators
import com.hadaf.domain.psychometrics.generators.MotPhysicsEngine
import com.hadaf.domain.psychometrics.generators.VisionTrialSpec
import com.hadaf.domain.psychometrics.math.SignalDetectionMath
import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.CircadianWindow
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RawTrialObservation
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.reading.ReadingPsychometricsEngine
import com.hadaf.domain.psychometrics.reading.ReadingValidityStatus
import com.hadaf.domain.psychometrics.typing.KeystrokeEventRecord
import com.hadaf.domain.psychometrics.typing.PersianOrthographyNormalizer
import com.hadaf.domain.psychometrics.typing.TypingPsychometricsEngine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PsychometricsSuiteTest {

    @Test
    fun verifyComplete31ExercisesAndScientificRegistry() {
        assertEquals(31, ExerciseId.entries.size)
        assertEquals(7, ExerciseId.byLaboratory(LaboratoryId.VISION).size)
        assertEquals(9, ExerciseId.byLaboratory(LaboratoryId.TYPE).size)
        assertEquals(7, ExerciseId.byLaboratory(LaboratoryId.READ).size)
        assertEquals(8, ExerciseId.byLaboratory(LaboratoryId.BRAIN).size)
        assertEquals(31, HadafScientificCatalog.exerciseProtocols.size)
        assertTrue(HadafScientificCatalog.scientificReferences.size >= 20)
        HadafScientificCatalog.scientificReferences.forEach { ref ->
            assertTrue(ref.doi.startsWith("10."), "Invalid DOI on ${ref.refId}: ${ref.doi}")
            assertTrue(ref.keyFinding.fa.isNotBlank() && ref.keyFinding.en.isNotBlank())
        }
    }

    @Test
    fun verifySignalDetectionTheoryHautusAndOutliers() {
        // Extreme 100% hits, 0% false alarms must remain finite under Hautus (1995)
        val (dExtreme, betaExtreme, _) = SignalDetectionMath.computeSdtMetrics(
            hits = 20,
            signalTrials = 20,
            falseAlarms = 0,
            noiseTrials = 20
        )
        assertTrue(dExtreme.isFinite() && dExtreme > 3.5)
        assertTrue(betaExtreme.isFinite() && betaExtreme > 0.0)

        // Construct trials with anticipatory (<100ms), lapse (>3 SD), switch/repeat, and congruent/incongruent
        val baseNanos = 1_000_000_000L
        val trials = mutableListOf(
            // Anticipatory response: 45ms
            RawTrialObservation(0, baseNanos, baseNanos + 45_000_000L, true, true, true, "REPEAT"),
            // Normal valid trials ~380-430ms
            RawTrialObservation(1, baseNanos, baseNanos + 380_000_000L, true, true, true, "REPEAT"),
            RawTrialObservation(2, baseNanos, baseNanos + 400_000_000L, false, false, true, "REPEAT"),
            RawTrialObservation(3, baseNanos, baseNanos + 390_000_000L, true, true, true, "CONGRUENT"),
            RawTrialObservation(4, baseNanos, baseNanos + 410_000_000L, false, false, true, "CONGRUENT"),
            RawTrialObservation(5, baseNanos, baseNanos + 490_000_000L, true, true, true, "SWITCH"),
            RawTrialObservation(6, baseNanos, baseNanos + 510_000_000L, false, false, true, "SWITCH"),
            RawTrialObservation(7, baseNanos, baseNanos + 520_000_000L, true, true, true, "INCONGRUENT"),
            RawTrialObservation(8, baseNanos, baseNanos + 530_000_000L, false, false, true, "INCONGRUENT"),
            // Extreme lapse: 3200ms
            RawTrialObservation(9, baseNanos, baseNanos + 3_200_000_000L, true, true, true, "REPEAT")
        )

        val summary = SignalDetectionMath.analyzeTrials(trials)
        assertEquals(1, summary.anticipatoryCount)
        assertEquals(1, summary.lapseCount)
        assertEquals(OutlierFlag.ANTICIPATORY_SUB_100MS, summary.trialFlags[0])
        assertEquals(OutlierFlag.LAPSE_OVER_3SD, summary.trialFlags[9])
        val switchCost = assertNotNull(summary.switchCostMs)
        assertTrue(switchCost > 80.0)
        val congruenceCost = assertNotNull(summary.congruenceEffectMs)
        assertTrue(congruenceCost > 80.0)
    }

    @Test
    fun verifyPersianOrthographyZwnjAndTypingEngine() {
        // Arabic Yeh (\u064A) & Arabic Kaf (\u0643) -> Standard Persian Yeh (\u06CC) & Kaf (\u06A9)
        val rawArabic = "كتابها و مي\u200Cرود"
        val normalized = PersianOrthographyNormalizer.normalizeText(rawArabic)
        assertEquals("کتابها و می\u200Cرود", normalized)

        val repaired = PersianOrthographyNormalizer.applyStandardPersianZwnjRules("او می رود و کتاب ها بزرگ تر هستند")
        assertTrue(repaired.contains("می\u200Cرود"))
        assertTrue(repaired.contains("کتاب\u200Cها"))
        assertTrue(repaired.contains("بزرگ\u200Cتر"))

        val target = "می\u200Cرود"
        val events = listOf(
            KeystrokeEventRecord(0, 1_000_000_000L, 'م', false, 'م', true),
            KeystrokeEventRecord(1, 1_150_000_000L, 'ي', false, 'ی', true),
            KeystrokeEventRecord(2, 1_300_000_000L, '\u200C', false, '\u200C', true),
            KeystrokeEventRecord(3, 1_450_000_000L, 'ز', false, 'ر', false), // Error
            KeystrokeEventRecord(4, 1_620_000_000L, null, true, null, true), // Backspace
            KeystrokeEventRecord(5, 1_780_000_000L, 'ر', false, 'ر', true), // Recovered!
            KeystrokeEventRecord(6, 1_920_000_000L, 'و', false, 'و', true),
            KeystrokeEventRecord(7, 2_060_000_000L, 'د', false, 'د', true)
        )
        val telemetry = TypingPsychometricsEngine.analyzeSession(
            targetText = target,
            finalTypedText = "مي\u200Cرود",
            events = events,
            explicitDurationMs = 1200.0
        )
        assertEquals(1, telemetry.zwnjRequiredCount)
        assertEquals(1, telemetry.zwnjMatchedCount)
        assertEquals(1.0, telemetry.zwnjFidelity, 1e-6)
        assertEquals(0, telemetry.uncorrectedErrors)
        assertEquals(1, telemetry.correctedErrors)
        assertTrue(telemetry.meanErrorRecoveryLatencyMs > 250.0)
        assertTrue(telemetry.netWpm > 0.0)
    }

    @Test
    fun verifyReadingOrpAndAntiSkimmingGuardrail() {
        val enOrp = ReadingPsychometricsEngine.computeOrpToken("psychophysics", 300)
        assertFalse(enOrp.isRtlScript)
        assertEquals("psychophysics", enOrp.prefixSegment + enOrp.focalGlyph + enOrp.suffixSegment)

        val faOrp = ReadingPsychometricsEngine.computeOrpToken("آزمایشگاه\u200Cها", 300)
        assertTrue(faOrp.isRtlScript)
        assertEquals("آزمایشگاه\u200Cها", faOrp.prefixSegment + faOrp.focalGlyph + faOrp.suffixSegment)

        val passage = HadafScientificCatalog.passagesForLanguage(AppLanguage.EN).first().bodyText
        // High WPM (10 seconds for ~130 words -> ~780 WPM) with 1/3 (33.3%) comprehension MUST be flagged SKIMMING_INVALID!
        val invalidSkim = ReadingPsychometricsEngine.evaluateReadingSession(
            passage = passage,
            language = AppLanguage.EN,
            readingDurationMs = 10_000.0,
            questionsTotal = 3,
            questionsCorrect = 1
        )
        assertEquals(ReadingValidityStatus.SKIMMING_INVALID, invalidSkim.validityStatus)
        assertFalse(invalidSkim.isPersonalRecordEligible)

        // Valid comprehension (3/3 = 100%)
        val validRead = ReadingPsychometricsEngine.evaluateReadingSession(
            passage = passage,
            language = AppLanguage.EN,
            readingDurationMs = 30_000.0,
            questionsTotal = 3,
            questionsCorrect = 3
        )
        assertEquals(ReadingValidityStatus.VALID_MASTERY, validRead.validityStatus)
        assertTrue(validRead.isPersonalRecordEligible)
        assertTrue(abs(validRead.effectiveReadingRate - validRead.rawWpm) < 1e-6)
    }

    @Test
    fun verifyBayesianAdaptiveEngineAndUserOverride() {
        val highPerfDecision = BayesianAdaptiveEngine.computeAdaptation(
            AdaptiveInputVector(
                exerciseId = ExerciseId.BRAIN_DUAL_N_BACK,
                currentDifficultyLevel = 4,
                trialOutcomes = List(18) { true },
                trialReactionTimesMs = List(18) { 420.0 + (it % 3) * 10.0 },
                sessionAccuracy = 1.0,
                rtCoefficientOfVariation = 0.08,
                circadianWindow = CircadianWindow.MORNING,
                staircaseRule = StaircaseRule.THREE_DOWN_ONE_UP
            )
        )
        assertTrue(highPerfDecision.recommendedDifficulty > 4)
        assertTrue(highPerfDecision.rationale.fa.isNotBlank() && highPerfDecision.rationale.en.isNotBlank())

        // Verify 1-tap user OVERRIDE governance
        val overridden = highPerfDecision.applyUserGovernance(
            action = AdaptationUserAction.OVERRIDDEN,
            manualOverrideDifficulty = 3
        )
        assertEquals(AdaptationUserAction.OVERRIDDEN, overridden.userAction)
        assertEquals(3, overridden.effectiveDifficulty)

        // Verify fatigue detection on late-session error burst + RT slowing
        val fatigueDecision = BayesianAdaptiveEngine.computeAdaptation(
            AdaptiveInputVector(
                exerciseId = ExerciseId.VISION_VISUAL_SEARCH,
                currentDifficultyLevel = 6,
                trialOutcomes = listOf(true, true, true, true, true, true, false, false, false, false, false, false),
                trialReactionTimesMs = listOf(350.0, 360.0, 355.0, 370.0, 365.0, 380.0, 560.0, 590.0, 620.0, 650.0, 680.0, 710.0),
                sessionAccuracy = 0.50,
                rtCoefficientOfVariation = 0.35,
                circadianWindow = CircadianWindow.LATE_NIGHT
            )
        )
        assertTrue(fatigueDecision.fatigueDetected)
        assertTrue(fatigueDecision.recommendedDifficulty < 6)
    }

    @Test
    fun verifyAll31GeneratorsAndSeedIsolation() {
        ExerciseId.byLaboratory(LaboratoryId.VISION).forEach { ex ->
            val train = LaboratoryTrialGenerators.generateVisionTrials(ex, 4, StimulusSeedDomain.ADAPTIVE_TRAINING, 1)
            val assess = LaboratoryTrialGenerators.generateVisionTrials(ex, 4, StimulusSeedDomain.INDEPENDENT_ASSESSMENT, 1)
            assertTrue(train.isNotEmpty(), "Empty vision trials for $ex")
            assertNotEquals(train, assess, "Seed collision between training and standardized assessment on $ex")
            if (ex == ExerciseId.VISION_MOT) {
                val mot = train.first() as VisionTrialSpec.MotTrial
                val stepped = MotPhysicsEngine.stepBodies(mot.initialBodies, 0.016f)
                assertEquals(mot.initialBodies.size, stepped.size)
            }
        }
        ExerciseId.byLaboratory(LaboratoryId.TYPE).forEach { ex ->
            val faDrill = LaboratoryTrialGenerators.generateTypingDrill(ex, AppLanguage.FA, 3)
            val enDrill = LaboratoryTrialGenerators.generateTypingDrill(ex, AppLanguage.EN, 3)
            assertTrue(faDrill.targetText.isNotBlank() && enDrill.targetText.isNotBlank())
        }
        ExerciseId.byLaboratory(LaboratoryId.READ).forEach { ex ->
            val faRead = LaboratoryTrialGenerators.generateReadingSession(ex, AppLanguage.FA, 3)
            val enRead = LaboratoryTrialGenerators.generateReadingSession(ex, AppLanguage.EN, 3)
            assertTrue(faRead.rsvpTokens.isNotEmpty() && enRead.rsvpTokens.isNotEmpty())
        }
        ExerciseId.byLaboratory(LaboratoryId.BRAIN).forEach { ex ->
            val train = LaboratoryTrialGenerators.generateBrainTrials(ex, 4, StimulusSeedDomain.ADAPTIVE_TRAINING, 1)
            val assess = LaboratoryTrialGenerators.generateBrainTrials(ex, 4, StimulusSeedDomain.INDEPENDENT_ASSESSMENT, 1)
            assertTrue(train.isNotEmpty(), "Empty brain trials for $ex")
            assertNotEquals(train, assess, "Seed collision between training and standardized assessment on $ex")
        }
    }
}
