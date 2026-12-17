package com.hadaf.domain.psychometrics.generators

import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.catalog.ReadingCorpusPassageSpec
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.StimulusSeedDomain
import com.hadaf.domain.psychometrics.reading.OrpWordToken
import com.hadaf.domain.psychometrics.reading.ReadingPsychometricsEngine
import com.hadaf.domain.psychometrics.typing.PersianOrthographyNormalizer
import com.hadaf.domain.psychometrics.typing.TypingPsychometricsEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// LAB 1: VISION TRIAL MODELS & PHYSICS ENGINE (7 EXERCISES)
// ============================================================================

data class VisualSearchItem(
    val index: Int,
    val normalizedX: Float,
    val normalizedY: Float,
    val orientationDeg: Float,
    val colorVariant: Int,
    val isTarget: Boolean
)

data class MotBody(
    val id: Int,
    val isTarget: Boolean,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float = 0.055f
)

sealed interface VisionTrialSpec {
    val trialIndex: Int
    val presentationDurationMs: Long

    data class VisualSearchTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val isConjunctionMode: Boolean,
        val targetPresent: Boolean,
        val targetOrientationDeg: Float,
        val targetColorVariant: Int,
        val items: List<VisualSearchItem>
    ) : VisionTrialSpec

    data class MotTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val cueDurationMs: Long,
        val targetCount: Int,
        val initialBodies: List<MotBody>
    ) : VisionTrialSpec

    data class DiscriminationTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val referenceAngleDeg: Float,
        val probeAngleDeg: Float,
        val contrastLevel: Float,
        val spatialFrequencyCycles: Int,
        val isClockwiseTilt: Boolean
    ) : VisionTrialSpec

    data class PeripheralUfovTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val centralGlyphMatch: Boolean,
        val centralGlyphSymbol: String,
        val radialSector: Int, // 0..7 (8 compass sectors)
        val eccentricityDegrees: Double
    ) : VisionTrialSpec

    data class PatternMatrixTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val gridDimension: Int,
        val matrixCells: List<Int>, // -1 marks missing cell
        val candidateOptions: List<Int>,
        val correctOptionIndex: Int
    ) : VisionTrialSpec

    data class AttentionCueingTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val isEndogenousCentralCue: Boolean,
        val cuedSideLeft: Boolean,
        val targetSideLeft: Boolean,
        val cueTargetSoaMs: Long
    ) : VisionTrialSpec {
        val isValidCue: Boolean get() = cuedSideLeft == targetSideLeft
    }

    data class CorsiSequenceTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val nodeCount: Int,
        val targetSequence: List<Int>,
        val reverseOrderRequired: Boolean
    ) : VisionTrialSpec
}

/**
 * Deterministic elastic collision physics engine for Multiple Object Tracking (VISION_MOT).
 */
object MotPhysicsEngine {
    fun stepBodies(bodies: List<MotBody>, dtSeconds: Float): List<MotBody> {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val xs = FloatArray(bodies.size) { bodies[it].x + bodies[it].vx * dt }
        val ys = FloatArray(bodies.size) { bodies[it].y + bodies[it].vy * dt }
        val vxs = FloatArray(bodies.size) { bodies[it].vx }
        val vys = FloatArray(bodies.size) { bodies[it].vy }

        // Boundary reflection within normalized [0.08 .. 0.92] arena
        for (i in bodies.indices) {
            val r = bodies[i].radius
            val minBound = r + 0.03f
            val maxBound = 1.0f - r - 0.03f
            if (xs[i] < minBound) {
                xs[i] = minBound
                vxs[i] = kotlin.math.abs(vxs[i])
            } else if (xs[i] > maxBound) {
                xs[i] = maxBound
                vxs[i] = -kotlin.math.abs(vxs[i])
            }
            if (ys[i] < minBound) {
                ys[i] = minBound
                vys[i] = kotlin.math.abs(vys[i])
            } else if (ys[i] > maxBound) {
                ys[i] = maxBound
                vys[i] = -kotlin.math.abs(vys[i])
            }
        }

        // Pairwise equal-mass elastic disc collision resolution
        for (i in bodies.indices) {
            for (j in i + 1 until bodies.size) {
                val dx = xs[j] - xs[i]
                val dy = ys[j] - ys[i]
                val minDist = bodies[i].radius + bodies[j].radius
                val dist = hypot(dx, dy)
                if (dist > 1e-5f && dist < minDist) {
                    val nx = dx / dist
                    val ny = dy / dist
                    val overlap = 0.5f * (minDist - dist)
                    xs[i] -= nx * overlap
                    ys[i] -= ny * overlap
                    xs[j] += nx * overlap
                    ys[j] += ny * overlap

                    val dvx = vxs[i] - vxs[j]
                    val dvy = vys[i] - vys[j]
                    val relNormalVel = dvx * nx + dvy * ny
                    if (relNormalVel > 0f) {
                        vxs[i] -= relNormalVel * nx
                        vys[i] -= relNormalVel * ny
                        vxs[j] += relNormalVel * nx
                        vys[j] += relNormalVel * ny
                    }
                }
            }
        }

        return bodies.mapIndexed { idx, b ->
            b.copy(x = xs[idx], y = ys[idx], vx = vxs[idx], vy = vys[idx])
        }
    }
}

// ============================================================================
// LAB 2: TYPE DRILL MODELS (9 EXERCISES)
// ============================================================================

data class TypingDrillPromptSpec(
    val exerciseId: ExerciseId,
    val language: AppLanguage,
    val difficultyLevel: Int,
    val targetText: String,
    val durationLimitSeconds: Int,
    val zeroErrorResetEnabled: Boolean,
    val maskedBlindEcho: Boolean,
    val metronomeTargetIkiMs: Long?,
    val requiresZwnjPrecision: Boolean
)

// ============================================================================
// LAB 3: READ PROTOCOL SESSION MODELS (7 EXERCISES)
// ============================================================================

data class ReadingExerciseSessionSpec(
    val exerciseId: ExerciseId,
    val passage: ReadingCorpusPassageSpec,
    val calibratedTargetWpm: Int,
    val rsvpTokens: List<OrpWordToken>,
    val spotlightLinePacingEnabled: Boolean,
    val peripheralDistractorsEnabled: Boolean,
    val recallDelaySeconds: Int
)

// ============================================================================
// LAB 4: BRAIN TRIAL MODELS (8 EXERCISES)
// ============================================================================

sealed interface BrainTrialSpec {
    val trialIndex: Int
    val presentationDurationMs: Long

    data class DualNBackStep(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val nLevel: Int,
        val gridPosition: Int, // 0..8 in 3x3 grid
        val symbolGlyph: String,
        val isSpatialMatch: Boolean,
        val isSymbolMatch: Boolean
    ) : BrainTrialSpec

    data class InhibitoryFlankerTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val stimulusString: String,
        val isCongruent: Boolean,
        val isNoGoStopTrial: Boolean,
        val expectedDirectionLeft: Boolean? // null when No-Go trial requires withholding response
    ) : BrainTrialSpec

    data class StroopColorTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val wordLabel: BilingualText,
        val wordColorIndex: Int, // 0=Red, 1=Blue, 2=Emerald, 3=Amber
        val inkColorIndex: Int,  // User must select inkColorIndex!
        val isCongruent: Boolean
    ) : BrainTrialSpec

    data class TaskSwitchingTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val activeRule: SwitchingRule,
        val conditionTag: String, // "SINGLE", "REPEAT", or "SWITCH"
        val digitValue: Int, // {1,2,3,4,6,7,8,9}
        val expectedLeftChoice: Boolean // PARITY: Even=Left, Odd=Right; MAGNITUDE: <5=Left, >5=Right
    ) : BrainTrialSpec

    data class SequenceSpanTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val sequenceItems: List<String>,
        val reverseRequired: Boolean,
        val expectedRecall: List<String>
    ) : BrainTrialSpec

    data class DeductiveSyllogismTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val premises: BilingualText,
        val candidateConclusion: BilingualText,
        val isValidConclusion: Boolean,
        val rationale: BilingualText = BilingualText("", "")
    ) : BrainTrialSpec

    data class FluidPatternTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val sequencePrompt: String,
        val options: List<String>,
        val correctOptionIndex: Int,
        val ruleDescription: BilingualText
    ) : BrainTrialSpec

    data class MentalArithmeticTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val chainedExpression: String,
        val options: List<Int>,
        val correctOptionIndex: Int,
        val exactAnswer: Int
    ) : BrainTrialSpec

    data class DualVigilanceTrial(
        override val trialIndex: Int,
        override val presentationDurationMs: Long,
        val upperShapeCode: String,
        val lowerNumber: Int,
        val isCriticalTarget: Boolean // True iff upperShapeCode == "◈" && lowerNumber % 2 == 0
    ) : BrainTrialSpec
}

enum class SwitchingRule(val cueLabel: BilingualText, val leftButton: BilingualText, val rightButton: BilingualText) {
    PARITY(
        cueLabel = BilingualText("قاعده: زوج یا فرد", "RULE: PARITY"),
        leftButton = BilingualText("زوج", "EVEN"),
        rightButton = BilingualText("فرد", "ODD")
    ),
    MAGNITUDE(
        cueLabel = BilingualText("قاعده: کوچک‌تر یا بزرگ‌تر از ۵", "RULE: MAGNITUDE vs 5"),
        leftButton = BilingualText("کوچک‌تر از ۵", "< 5"),
        rightButton = BilingualText("بزرگ‌تر از ۵", "> 5")
    )
}

/**
 * Deterministic Seed-Isolated Stimulus Generator across all 31 exercises in HADAF.
 */
object LaboratoryTrialGenerators {

    fun deriveDeterministicSeed(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        sessionOrdinal: Int,
        seedDomain: StimulusSeedDomain
    ): Long {
        var h = seedDomain.domainSalt xor (exerciseId.ordinal.toLong() * 0x9E37_79B9_7F4A_7C15UL.toLong())
        h = (h xor (difficultyLevel.toLong() shl 16)) * 0xBF58_476D_1CE4_E5B9UL.toLong()
        h = (h xor sessionOrdinal.toLong()) * 0x94D0_49BB_1331_11EBUL.toLong()
        return h xor (h ushr 31)
    }

    // ------------------------------------------------------------------------
    // VISION GENERATORS (7 EXERCISES)
    // ------------------------------------------------------------------------
    fun generateVisionTrials(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        seedDomain: StimulusSeedDomain = StimulusSeedDomain.ADAPTIVE_TRAINING,
        sessionOrdinal: Int = 1,
        overrideTrialCount: Int? = null
    ): List<VisionTrialSpec> {
        val level = difficultyLevel.coerceIn(1, 10)
        val protocol = HadafScientificCatalog.protocolFor(exerciseId)
        val count = overrideTrialCount ?: protocol.defaultTrialCount
        val rng = Random(deriveDeterministicSeed(exerciseId, level, sessionOrdinal, seedDomain))

        return when (exerciseId) {
            ExerciseId.VISION_VISUAL_SEARCH -> List(count) { idx ->
                val setSize = (6 + level * 3).coerceAtMost(36)
                val conjunction = level >= 3
                val targetPresent = rng.nextBoolean()
                val targetAngle = 45f
                val targetColor = 0
                val items = List(setSize) { itemIdx ->
                    val isTarget = targetPresent && itemIdx == 0
                    val angle = when {
                        isTarget -> targetAngle
                        conjunction && itemIdx % 2 == 0 -> targetAngle
                        else -> 135f
                    }
                    val color = when {
                        isTarget -> targetColor
                        conjunction && itemIdx % 2 == 0 -> 1
                        conjunction -> targetColor
                        else -> 1
                    }
                    val gridCols = 6
                    val slot = (itemIdx * 5 + idx + rng.nextInt(1, 4)) % 36
                    val gx = (slot % gridCols + 0.5f) / gridCols.toFloat()
                    val gy = (slot / gridCols + 0.5f) / gridCols.toFloat()
                    VisualSearchItem(
                        index = itemIdx,
                        normalizedX = gx.coerceIn(0.1f, 0.9f),
                        normalizedY = gy.coerceIn(0.1f, 0.9f),
                        orientationDeg = angle,
                        colorVariant = color,
                        isTarget = isTarget
                    )
                }.shuffled(rng)
                val duration = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 165L)
                VisionTrialSpec.VisualSearchTrial(
                    trialIndex = idx,
                    presentationDurationMs = duration,
                    isConjunctionMode = conjunction,
                    targetPresent = targetPresent,
                    targetOrientationDeg = targetAngle,
                    targetColorVariant = targetColor,
                    items = items
                )
            }

            ExerciseId.VISION_MOT -> List(count) { idx ->
                val targetCount = (2 + level / 3).coerceIn(2, 5)
                val totalObjects = (targetCount * 2 + 2).coerceAtMost(12)
                val speed = 0.14f + level * 0.025f
                val bodies = List(totalObjects) { bIdx ->
                    val angle = (2.0 * PI * bIdx / totalObjects) + rng.nextDouble(-0.2, 0.2)
                    val dist = 0.25f + rng.nextFloat() * 0.12f
                    val velAngle = rng.nextDouble(0.0, 2.0 * PI)
                    MotBody(
                        id = bIdx,
                        isTarget = bIdx < targetCount,
                        x = (0.5f + dist * cos(angle).toFloat()).coerceIn(0.15f, 0.85f),
                        y = (0.5f + dist * sin(angle).toFloat()).coerceIn(0.15f, 0.85f),
                        vx = speed * cos(velAngle).toFloat(),
                        vy = speed * sin(velAngle).toFloat()
                    )
                }
                VisionTrialSpec.MotTrial(
                    trialIndex = idx,
                    presentationDurationMs = 3200L + level * 150L,
                    cueDurationMs = max(750L, 1500L - level * 60L),
                    targetCount = targetCount,
                    initialBodies = bodies
                )
            }

            ExerciseId.VISION_DISCRIMINATION -> List(count) { idx ->
                val refAngle = rng.nextInt(15, 165).toFloat()
                // Finer angular delta at higher difficulty (from 16 deg down to 2 deg)
                val deltaDeg = max(2.0f, 18.0f - level * 1.6f)
                val clockwise = rng.nextBoolean()
                val probeAngle = if (clockwise) refAngle + deltaDeg else refAngle - deltaDeg
                val contrast = max(0.18f, 1.0f - (level - 1) * 0.075f)
                val duration = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 130L)
                VisionTrialSpec.DiscriminationTrial(
                    trialIndex = idx,
                    presentationDurationMs = duration,
                    referenceAngleDeg = refAngle,
                    probeAngleDeg = probeAngle,
                    contrastLevel = contrast,
                    spatialFrequencyCycles = 3 + (level / 2),
                    isClockwiseTilt = clockwise
                )
            }

            ExerciseId.VISION_PERIPHERAL_UFOV -> List(count) { idx ->
                val glyphs = listOf("◈", "▲", "●", "■")
                val match = rng.nextBoolean()
                val sector = rng.nextInt(0, 8)
                val eccentricity = 6.0 + (level * 1.8) // 7.8 deg to 24.0 deg radial eccentricity
                val duration = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 80L)
                VisionTrialSpec.PeripheralUfovTrial(
                    trialIndex = idx,
                    presentationDurationMs = duration,
                    centralGlyphMatch = match,
                    centralGlyphSymbol = glyphs[rng.nextInt(glyphs.size)],
                    radialSector = sector,
                    eccentricityDegrees = eccentricity
                )
            }

            ExerciseId.VISION_PATTERN_RECOGNITION -> List(count) { idx ->
                val dim = if (level >= 5) 4 else 3
                val total = dim * dim
                val step = rng.nextInt(1, 4)
                val base = rng.nextInt(0, 6)
                val fullCells = List(total) { cIdx ->
                    val row = cIdx / dim
                    val col = cIdx % dim
                    (base + row * step + col * (step + 1)) % 8
                }
                val missingValue = fullCells.last()
                val displayed = fullCells.dropLast(1) + listOf(-1)
                val foils = ((0..7).filter { it != missingValue }.shuffled(rng)).take(3)
                val options = (foils + missingValue).shuffled(rng)
                val correctIdx = options.indexOf(missingValue)
                val duration = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 260L)
                VisionTrialSpec.PatternMatrixTrial(
                    trialIndex = idx,
                    presentationDurationMs = duration,
                    gridDimension = dim,
                    matrixCells = displayed,
                    candidateOptions = options,
                    correctOptionIndex = correctIdx
                )
            }

            ExerciseId.VISION_ATTENTION_SWITCHING -> List(count) { idx ->
                val cueLeft = rng.nextBoolean()
                // 75% valid cues, 25% invalid cues to accurately measure Posner disengagement cost
                val valid = (idx % 4 != 3)
                val targetLeft = if (valid) cueLeft else !cueLeft
                val soa = max(120L, 380L - level * 22L)
                val duration = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 110L)
                VisionTrialSpec.AttentionCueingTrial(
                    trialIndex = idx,
                    presentationDurationMs = duration,
                    isEndogenousCentralCue = idx % 2 == 0,
                    cuedSideLeft = cueLeft,
                    targetSideLeft = targetLeft,
                    cueTargetSoaMs = soa
                )
            }

            ExerciseId.VISION_SEQUENCE_RECALL -> List(count) { idx ->
                val spanLen = (3 + (level + 1) / 2).coerceIn(3, 9)
                val reverse = level >= 6 && (idx % 2 == 1)
                val seq = (0 until 9).shuffled(rng).take(spanLen)
                val stepDur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 55L)
                VisionTrialSpec.CorsiSequenceTrial(
                    trialIndex = idx,
                    presentationDurationMs = stepDur,
                    nodeCount = 9,
                    targetSequence = seq,
                    reverseOrderRequired = reverse
                )
            }

            ExerciseId.VISION_CONJUNCTION_SEARCH -> List(count) { idx ->
                // Every trial is a conjunction: the target is the only item with this colour AND
                // this orientation, so no single feature can pop out.
                val setSize = (8 + level * 4).coerceAtMost(48)
                val targetAngle = 45f
                val targetColor = 0
                val targetPresent = idx % 3 != 2
                val items = List(setSize) { itemIdx ->
                    val isTargetSlot = targetPresent && itemIdx == setSize / 2
                    VisualSearchItem(
                        index = itemIdx,
                        normalizedX = rng.nextFloat() * 0.9f + 0.05f,
                        normalizedY = rng.nextFloat() * 0.9f + 0.05f,
                        orientationDeg = if (isTargetSlot) targetAngle else (if (rng.nextBoolean()) 0f else 90f),
                        colorVariant = if (isTargetSlot) targetColor else rng.nextInt(1, 3),
                        isTarget = isTargetSlot
                    )
                }
                VisionTrialSpec.VisualSearchTrial(
                    trialIndex = idx,
                    presentationDurationMs = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 320L),
                    isConjunctionMode = true,
                    targetPresent = targetPresent,
                    targetOrientationDeg = targetAngle,
                    targetColorVariant = targetColor,
                    items = items
                )
            }

            ExerciseId.VISION_CONTRAST_THRESHOLD -> List(count) { idx ->
                // A descending contrast ladder with a 45-degree reference, so the answer is a
                // detection decision rather than an orientation judgement.
                val contrast = (0.32f - level * 0.022f).coerceAtLeast(0.02f)
                val reference = 45f
                // Jitter per trial so two seed domains never produce an identical ladder — the seed
                // isolation test exists precisely because that used to happen.
                val jitter = rng.nextDouble(-0.8, 0.8).toFloat()
                val step = (2.0f + level * 0.5f) * (if (idx % 2 == 0) 1f else -1f) + jitter
                VisionTrialSpec.DiscriminationTrial(
                    trialIndex = idx,
                    presentationDurationMs = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 45L),
                    referenceAngleDeg = reference,
                    probeAngleDeg = reference + step,
                    contrastLevel = contrast,
                    spatialFrequencyCycles = (2 + level / 3 + rng.nextInt(0, 2)).coerceAtMost(7),
                    isClockwiseTilt = step > 0
                )
            }

            ExerciseId.VISION_EXOGENOUS_CUE -> List(count) { idx ->
                // Short SOA, mostly valid but with enough invalid trials for a cost to exist.
                val valid = rng.nextFloat() < 0.75f
                val cuedLeft = rng.nextBoolean()
                val targetLeft = if (valid) cuedLeft else !cuedLeft
                VisionTrialSpec.AttentionCueingTrial(
                    trialIndex = idx,
                    presentationDurationMs = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 70L),
                    isEndogenousCentralCue = false,
                    cuedSideLeft = cuedLeft,
                    targetSideLeft = targetLeft,
                    cueTargetSoaMs = (80L + level * 10L).coerceAtMost(180L)
                )
            }

            else -> emptyList()
        }
    }

    // ------------------------------------------------------------------------
    // TYPE GENERATORS (9 EXERCISES)
    // ------------------------------------------------------------------------
    fun generateTypingDrill(
        exerciseId: ExerciseId,
        language: AppLanguage,
        difficultyLevel: Int,
        historicalWeakDigraphs: List<String> = emptyList(),
        customUserCorpus: String? = null,
        seedDomain: StimulusSeedDomain = StimulusSeedDomain.ADAPTIVE_TRAINING,
        sessionOrdinal: Int = 1
    ): TypingDrillPromptSpec {
        val level = difficultyLevel.coerceIn(1, 10)
        val rng = Random(deriveDeterministicSeed(exerciseId, level, sessionOrdinal, seedDomain))

        val enSentences = listOf(
            "Chronometric precision separates sensory sensitivity from impulsive response bias.",
            "Consistent inter-keystroke cadence stabilizes motor execution across demanding passages.",
            "Adaptive staircases converge rapidly onto threshold performance without guesswork.",
            "Bimanual alternation reduces finger travel latency during sustained lexical output.",
            "Empirical measurement requires monotonic nanosecond clocks decoupled from visual frames.",
            "Signal detection models distinguish perceptual clarity from conservative decision criteria.",
            "Deliberate retrieval after brief consolidation outperforms passive rereading over weeks.",
            "Foveal acuity resolves fine strokes while parafoveal vision previews upcoming word length.",
            "Cryptographic local vaults protect longitudinal telemetry without external network exposure.",
            "Minimizing backward regressions accelerates reading only when deep comprehension holds firm."
        )
        val faSentencesWithZwnj = listOf(
            "زمان‌سنجی دقیق در آزمایشگاه هدف، تسلط حرکتی و پایداری توجه دیداری را می‌سنجد.",
            "رعایت نیم‌فاصله در واژه‌هایی مانند پژوهش‌ها، دقیق‌تر و بزرگ‌ترین یکپارچگی متن را حفظ می‌کند.",
            "پویایی کلیدزنی نشان می‌دهد یکنواختی ریتم انگشت‌ها از شتاب‌زدگی مقطعی کارآمدتر است.",
            "موتور تطبیقی بیزی بدون بزرگ‌نمایی تبلیغاتی، دشواری مرحله‌ها را بر پایه شواهد تنظیم می‌نماید.",
            "نرمال‌سازی خودکار نویسه‌های فارسی از ثبت خطاهای کاذب در صفحه‌کلیدهای گوناگون جلوگیری می‌کند.",
            "بازیابی فعال مفاهیم پس از مطالعه متمرکز، ماندگاری حافظه بلندمدت را به شکل چشمگیری می‌افزاید.",
            "تفکیک حساسیت ادراکی از سوگیری پاسخ، بنیان ریاضی نظریه تشخیص سیگنال به شمار می‌رود.",
            "تمرین هدفمند روی دونگاره‌های پرمکث، روانی گذار میان انگشت‌های دو دست را تقویت می‌سازد.",
            "حاکمیت داده آفلاین تضمین می‌کند که رکوردهای شناختی کاربر هرگز از دستگاه خارج نمی‌شوند.",
            "تعادل میان سرعت پرش‌های چشمی و درک استنباطی، معیار اصیل مطالعه مؤثر است."
        )
        val enLexical = listOf(
            "focus signal motion vector matrix rhythm target memory neural precise",
            "anchor timing steady clarity pattern balance control active verify",
            "threshold cadence latency optimal perceptual recall coherent domain",
            "calibrate spatial sequence inhibition accuracy fluent metric archive",
            "stimulus response contrast acuity velocity retrieval baseline valid"
        )
        val faLexical = listOf(
            "تمرکز دقت حرکت سنجش الگو تعادل پایداری حافظه واکنش سرعت",
            "تحلیل ساختار هماهنگ پیوسته هدفمند معیار آزمون بازخورد شناختی",
            "پایش ریتم کلید زمان پردازش انتخاب مقایسه تثبیت یادگیری",
            "کالیبره آستانه حساسیت تمایز بازخوانی استنباط توالی چابکی",
            "پروتکل داده محلی امنیت پیوستگی مهارت دیداری حرکتی"
        )

        val targetText = when (exerciseId) {
            ExerciseId.TYPE_CUSTOM_CORPUS -> {
                val cleaned = customUserCorpus?.trim().orEmpty()
                if (cleaned.length >= 15) {
                    if (language == AppLanguage.FA) {
                        PersianOrthographyNormalizer.applyStandardPersianZwnjRules(cleaned)
                    } else {
                        PersianOrthographyNormalizer.normalizeText(cleaned)
                    }
                } else {
                    if (language == AppLanguage.FA) faSentencesWithZwnj[0] else enSentences[0]
                }
            }
            ExerciseId.TYPE_WEAK_DIGRAPH -> {
                TypingPsychometricsEngine.generateWeakDigraphPracticeText(
                    language = language,
                    weakDigraphs = historicalWeakDigraphs,
                    wordTargetCount = 14 + level * 2
                )
            }
            ExerciseId.TYPE_LEXICAL_FLUENCY -> {
                val pool = if (language == AppLanguage.FA) faLexical else enLexical
                pool[rng.nextInt(pool.size)]
            }
            ExerciseId.TYPE_SYNTACTIC_ORTHOGRAPHY -> {
                if (language == AppLanguage.FA) {
                    val s1 = faSentencesWithZwnj[rng.nextInt(faSentencesWithZwnj.size)]
                    val s2 = faSentencesWithZwnj[(rng.nextInt(faSentencesWithZwnj.size) + 1) % faSentencesWithZwnj.size]
                    if (level >= 5) "$s1 $s2" else s1
                } else {
                    "Rigorous psychophysics—unlike unverified speed claims—demands reproducible clocks, calibrated thresholds, and transparent reporting."
                }
            }
            else -> {
                val pool = if (language == AppLanguage.FA) faSentencesWithZwnj else enSentences
                val primary = pool[rng.nextInt(pool.size)]
                if (level >= 6) {
                    val secondary = pool[(rng.nextInt(pool.size) + 2) % pool.size]
                    "$primary $secondary"
                } else {
                    primary
                }
            }
        }

        val metronomeIki = if (exerciseId == ExerciseId.TYPE_METRONOMIC_RHYTHM) {
            max(115L, 290L - level * 16L)
        } else {
            null
        }

        return TypingDrillPromptSpec(
            exerciseId = exerciseId,
            language = language,
            difficultyLevel = level,
            targetText = targetText,
            durationLimitSeconds = if (exerciseId == ExerciseId.TYPE_CHRONOMETRIC_SPRINT) 60 else 45,
            zeroErrorResetEnabled = exerciseId == ExerciseId.TYPE_PRECISION_ACCURACY,
            maskedBlindEcho = exerciseId == ExerciseId.TYPE_BLIND_MASKED,
            metronomeTargetIkiMs = metronomeIki,
            requiresZwnjPrecision = exerciseId == ExerciseId.TYPE_SYNTACTIC_ORTHOGRAPHY && language == AppLanguage.FA
        )
    }

    // ------------------------------------------------------------------------
    // READ GENERATORS (7 EXERCISES)
    // ------------------------------------------------------------------------
    fun generateReadingSession(
        exerciseId: ExerciseId,
        language: AppLanguage,
        difficultyLevel: Int,
        seedDomain: StimulusSeedDomain = StimulusSeedDomain.ADAPTIVE_TRAINING,
        sessionOrdinal: Int = 1
    ): ReadingExerciseSessionSpec {
        val level = difficultyLevel.coerceIn(1, 10)
        val rng = Random(deriveDeterministicSeed(exerciseId, level, sessionOrdinal, seedDomain))
        val passages = HadafScientificCatalog.passagesForLanguage(language)
        val chosenRaw = passages[(sessionOrdinal - 1 + rng.nextInt(passages.size)).mod(passages.size)]
        val shuffledPassage = chosenRaw.copy(
            questions = chosenRaw.questions.map { q -> q.shuffled(rng) }
        )
        val targetWpm = (180 + (level - 1) * 38).coerceIn(160, 560)
        val rsvpTokens = ReadingPsychometricsEngine.tokenizeForRsvp(shuffledPassage.bodyText, targetWpm)

        return ReadingExerciseSessionSpec(
            exerciseId = exerciseId,
            passage = shuffledPassage,
            calibratedTargetWpm = targetWpm,
            rsvpTokens = rsvpTokens,
            spotlightLinePacingEnabled = exerciseId == ExerciseId.READ_PACED_CONTROLLED || exerciseId == ExerciseId.READ_ADAPTIVE_PACE,
            peripheralDistractorsEnabled = exerciseId == ExerciseId.READ_DISTRACTOR_RESILIENT,
            recallDelaySeconds = when (exerciseId) {
                ExerciseId.READ_IMMEDIATE_DELAYED_RECALL -> 5
                ExerciseId.READ_LONG_TERM_RETENTION -> 8
                else -> 0
            }
        )
    }

    // ------------------------------------------------------------------------
    // BRAIN GENERATORS (8 EXERCISES)
    // ------------------------------------------------------------------------
    fun generateBrainTrials(
        exerciseId: ExerciseId,
        difficultyLevel: Int,
        seedDomain: StimulusSeedDomain = StimulusSeedDomain.ADAPTIVE_TRAINING,
        sessionOrdinal: Int = 1,
        overrideTrialCount: Int? = null
    ): List<BrainTrialSpec> {
        val level = difficultyLevel.coerceIn(1, 10)
        val protocol = HadafScientificCatalog.protocolFor(exerciseId)
        val count = overrideTrialCount ?: protocol.defaultTrialCount
        val rng = Random(deriveDeterministicSeed(exerciseId, level, sessionOrdinal, seedDomain))

        return when (exerciseId) {
            ExerciseId.BRAIN_DUAL_N_BACK -> {
                val nBack = (1 + (level - 1) / 3).coerceIn(1, 4)
                val glyphs = listOf("Ω", "Δ", "Ψ", "Λ", "Φ", "Θ")
                val positions = IntArray(count)
                val symbols = Array(count) { "" }
                val stepDur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 135L)

                for (i in 0 until count) {
                    if (i >= nBack && rng.nextFloat() < 0.34f) {
                        positions[i] = positions[i - nBack]
                    } else {
                        var candidate = rng.nextInt(0, 9)
                        if (i >= nBack && candidate == positions[i - nBack]) {
                            candidate = (candidate + 1) % 9
                        }
                        positions[i] = candidate
                    }

                    if (i >= nBack && rng.nextFloat() < 0.34f) {
                        symbols[i] = symbols[i - nBack]
                    } else {
                        var sym = glyphs[rng.nextInt(glyphs.size)]
                        if (i >= nBack && sym == symbols[i - nBack]) {
                            sym = glyphs[(glyphs.indexOf(sym) + 1) % glyphs.size]
                        }
                        symbols[i] = sym
                    }
                }

                List(count) { idx ->
                    val spatialMatch = idx >= nBack && positions[idx] == positions[idx - nBack]
                    val symbolMatch = idx >= nBack && symbols[idx] == symbols[idx - nBack]
                    BrainTrialSpec.DualNBackStep(
                        trialIndex = idx,
                        presentationDurationMs = stepDur,
                        nLevel = nBack,
                        gridPosition = positions[idx],
                        symbolGlyph = symbols[idx],
                        isSpatialMatch = spatialMatch,
                        isSymbolMatch = symbolMatch
                    )
                }
            }

            ExerciseId.BRAIN_INHIBITORY_CONTROL -> {
                val colorNames = listOf(
                    BilingualText("قرمز", "RED"),
                    BilingualText("آبی", "BLUE"),
                    BilingualText("سبز", "GREEN"),
                    BilingualText("زرد", "YELLOW")
                )
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 115L)
                List(count) { idx ->
                    if (idx % 2 == 0) {
                        val wordIdx = rng.nextInt(4)
                        val congruent = rng.nextFloat() < 0.35f
                        val inkIdx = if (congruent) wordIdx else ((wordIdx + rng.nextInt(1, 4)) % 4)
                        BrainTrialSpec.StroopColorTrial(
                            trialIndex = idx,
                            presentationDurationMs = dur,
                            wordLabel = colorNames[wordIdx],
                            wordColorIndex = wordIdx,
                            inkColorIndex = inkIdx,
                            isCongruent = congruent
                        )
                    } else {
                        val isNoGo = (idx % 6 == 5)
                        val targetLeft = rng.nextBoolean()
                        val congruent = rng.nextBoolean()
                        val centerArrow = if (targetLeft) "←" else "→"
                        val flankerArrow = if (congruent) centerArrow else if (targetLeft) "→" else "←"
                        val stimulus = if (isNoGo) {
                            "✕ ✕ ■ ✕ ✕"
                        } else {
                            "$flankerArrow $flankerArrow $centerArrow $flankerArrow $flankerArrow"
                        }
                        BrainTrialSpec.InhibitoryFlankerTrial(
                            trialIndex = idx,
                            presentationDurationMs = dur,
                            stimulusString = stimulus,
                            isCongruent = congruent && !isNoGo,
                            isNoGoStopTrial = isNoGo,
                            expectedDirectionLeft = if (isNoGo) null else targetLeft
                        )
                    }
                }
            }

            ExerciseId.BRAIN_TASK_SWITCHING -> {
                val validDigits = listOf(1, 2, 3, 4, 6, 7, 8, 9)
                var prevRule = SwitchingRule.PARITY
                val singleBlockSize = when {
                    count <= 4 -> 1
                    count <= 7 -> 2
                    else -> 4
                }
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 145L)
                List(count) { idx ->
                    val rule: SwitchingRule
                    val tag: String
                    if (idx < singleBlockSize) {
                        rule = SwitchingRule.PARITY
                        tag = "SINGLE"
                    } else if (idx == singleBlockSize) {
                        // Force an initial rule switch exiting the single-task block so even short batteries measure true Switch Cost
                        rule = SwitchingRule.MAGNITUDE
                        tag = "SWITCH"
                    } else {
                        val shouldSwitch = if ((idx - singleBlockSize) % 3 == 1) true else rng.nextBoolean()
                        rule = if (shouldSwitch) {
                            if (prevRule == SwitchingRule.PARITY) SwitchingRule.MAGNITUDE else SwitchingRule.PARITY
                        } else {
                            prevRule
                        }
                        tag = if (rule != prevRule) "SWITCH" else "REPEAT"
                    }
                    prevRule = rule
                    val digit = validDigits[rng.nextInt(validDigits.size)]
                    val expectedLeft = when (rule) {
                        SwitchingRule.PARITY -> digit % 2 == 0
                        SwitchingRule.MAGNITUDE -> digit < 5
                    }
                    BrainTrialSpec.TaskSwitchingTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        activeRule = rule,
                        conditionTag = tag,
                        digitValue = digit,
                        expectedLeftChoice = expectedLeft
                    )
                }
            }

            ExerciseId.BRAIN_SEQUENCE_SPAN -> {
                val pool = listOf("2", "3", "4", "5", "6", "7", "8", "9", "Δ", "Ω", "Ψ")
                val span = (4 + level / 2).coerceIn(4, 9)
                val stepDur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 55L)
                List(count) { idx ->
                    val reverse = idx % 2 == 1 || level >= 5
                    val items = pool.shuffled(rng).take(span)
                    val expected = if (reverse) items.asReversed() else items
                    BrainTrialSpec.SequenceSpanTrial(
                        trialIndex = idx,
                        presentationDurationMs = stepDur,
                        sequenceItems = items,
                        reverseRequired = reverse,
                        expectedRecall = expected
                    )
                }
            }

            ExerciseId.BRAIN_DEDUCTIVE_RELATIONAL -> {
                data class SyllogismItem(
                    val premises: BilingualText,
                    val conclusion: BilingualText,
                    val valid: Boolean,
                    val rationale: BilingualText
                )
                val bank = listOf(
                    SyllogismItem(
                        BilingualText("آلفا سریع‌تر از بتا است؛ گاما سریع‌تر از آلفا است.", "Alpha is faster than Beta; Gamma is faster than Alpha."),
                        BilingualText("نتیجه پیشنهادی: گاما سریع‌تر از بتا است.", "Proposed conclusion: Gamma is faster than Beta."),
                        true,
                        BilingualText("رابطه اکید «سریع‌تر بودن» تعدی‌پذیر است (گاما > آلفا > بتا).", "Strict ordering is transitive: Gamma > Alpha > Beta.")
                    ),
                    SyllogismItem(
                        BilingualText("همه حسگرهای نوری کالیبره هستند؛ برخی ابزارهای آزمایشگاه حسگر نوری‌اند.", "All optical sensors are calibrated; some laboratory instruments are optical sensors."),
                        BilingualText("نتیجه پیشنهادی: برخی ابزارهای آزمایشگاه کالیبره هستند.", "Proposed conclusion: Some laboratory instruments are calibrated."),
                        true,
                        BilingualText("قیاس حملی معتبر (ضرب Darii): اشتراک زیرمجموعه جزئی با حکم کلی.", "Valid categorical syllogism (Darii): the optical subset inherits calibration.")
                    ),
                    SyllogismItem(
                        BilingualText("دلتا بزرگ‌تر از امگا است؛ تتا نیز بزرگ‌تر از امگا است.", "Delta is greater than Omega; Theta is also greater than Omega."),
                        BilingualText("نتیجه پیشنهادی: دلتا الزاماً بزرگ‌تر از تتا است.", "Proposed conclusion: Delta is necessarily greater than Theta."),
                        false,
                        BilingualText("رابطه میان دلتا و تتا نامتعین است؛ هر دو فقط از امگا بزرگ‌ترند.", "Indeterminate relation: both exceed Omega, so either could exceed the other.")
                    ),
                    SyllogismItem(
                        BilingualText("هیچ سیگنال پرنویزی معتبر نیست؛ برخی پالس‌ها سیگنال پرنویز هستند.", "No high-noise signal is valid; some pulses are high-noise signals."),
                        BilingualText("نتیجه پیشنهادی: همه پالس‌ها معتبر هستند.", "Proposed conclusion: All pulses are valid."),
                        false,
                        BilingualText("تناقض مستقیم: پالس‌های پرنویز قطعاً نامعتبرند.", "Contradiction: the subset of high-noise pulses cannot be valid.")
                    ),
                    SyllogismItem(
                        BilingualText("رویداد کای پیش از سای رخ می‌دهد؛ رویداد سای پیش از فی رخ می‌دهد.", "Event Chi precedes Psi; Event Psi precedes Phi."),
                        BilingualText("نتیجه پیشنهادی: رویداد کای پیش از فی رخ می‌دهد.", "Proposed conclusion: Event Chi precedes Phi."),
                        true,
                        BilingualText("تقدم زمانی رابطه‌ای تعدی‌پذیر است.", "Temporal precedence forms a valid transitive chain.")
                    ),
                    SyllogismItem(
                        BilingualText("اگر دقت بالای ۸۰٪ باشد، سطح ارتقا می‌یابد؛ در این جلسه سطح ارتقا یافته است.", "If accuracy exceeds 80%, the level advances; the level advanced in this session."),
                        BilingualText("نتیجه پیشنهادی: دقت این جلسه حتماً بالای ۸۰٪ بوده است.", "Proposed conclusion: Accuracy in this session necessarily exceeded 80%."),
                        false,
                        BilingualText("تصدیق تالی مجاز نیست؛ ارتقا ممکن است به علت دیگری (مانند تنظیم دستی) رخ داده باشد.", "Affirming the consequent is invalid: advancement could occur via manual override.")
                    ),
                    SyllogismItem(
                        BilingualText("اگر شبکه فعال باشد، قرنطینه آفلاین نقض می‌شود؛ قرنطینه آفلاین نقض نشده است.", "If networking is active, the offline air-gap breaks; the offline air-gap has not broken."),
                        BilingualText("نتیجه پیشنهادی: شبکه فعال نیست.", "Proposed conclusion: Networking is not active."),
                        true,
                        BilingualText("قیاس استثنایی رفع تالی (Modus Tollens) منطقاً معتبر است.", "Valid Modus Tollens: negating the consequent negates the antecedent.")
                    ),
                    SyllogismItem(
                        BilingualText("اگر کاربر خسته باشد، واریانس زمان واکنش بالا می‌رود؛ کاربر خسته نیست.", "If the observer is fatigued, reaction-time variance rises; the observer is not fatigued."),
                        BilingualText("نتیجه پیشنهادی: واریانس زمان واکنش بالا نرفته است.", "Proposed conclusion: Reaction-time variance did not rise."),
                        false,
                        BilingualText("نفی مقدم نتیجه قطعی نمی‌دهد؛ عوامل دیگری نیز می‌توانند واریانس را افزایش دهند.", "Denying the antecedent is invalid: other factors can elevate variance.")
                    ),
                    SyllogismItem(
                        BilingualText("همه آزمون‌های استاندارد دارای بذر مجزا هستند؛ هیچ تمرین آزادی بذر مجزا ندارد.", "All standardized batteries use isolated seeds; no free-practice run uses isolated seeds."),
                        BilingualText("نتیجه پیشنهادی: هیچ تمرین آزادی آزمون استاندارد نیست.", "Proposed conclusion: No free-practice run is a standardized battery."),
                        true,
                        BilingualText("قیاس معتبر Camestres: دو مجموعه فاقد اشتراک‌اند.", "Valid Camestres syllogism: the two sets are mutually disjoint.")
                    ),
                    SyllogismItem(
                        BilingualText("برخی متون علمی دشوارند؛ همه متون دشوار نیازمند تثبیت چشمی بلندتر هستند.", "Some scientific passages are dense; all dense passages require longer eye fixations."),
                        BilingualText("نتیجه پیشنهادی: برخی متون علمی نیازمند تثبیت چشمی بلندتر هستند.", "Proposed conclusion: Some scientific passages require longer eye fixations."),
                        true,
                        BilingualText("آن دسته از متون علمی که دشوارند مشمول حکم کلی دوم می‌شوند.", "The dense subset of scientific passages inherits the universal property.")
                    ),
                    SyllogismItem(
                        BilingualText("برخی پاسخ‌های سریع دقیق‌اند؛ برخی پاسخ‌های دقیق پاداش می‌گیرند.", "Some rapid responses are accurate; some accurate responses earn mastery points."),
                        BilingualText("نتیجه پیشنهادی: الزاماً برخی پاسخ‌های سریع پاداش می‌گیرند.", "Proposed conclusion: Some rapid responses necessarily earn mastery points."),
                        false,
                        BilingualText("از دو مقدمه جزئی هیچ نتیجه ضروری منطقی استنتاج نمی‌شود.", "Two particular premises cannot guarantee overlap of the middle term.")
                    ),
                    SyllogismItem(
                        BilingualText("پروتکل یا دیداری است یا شنیداری؛ پروتکل شنیداری نیست.", "The protocol is either visual or auditory; the protocol is not auditory."),
                        BilingualText("نتیجه پیشنهادی: پروتکل دیداری است.", "Proposed conclusion: The protocol is visual."),
                        true,
                        BilingualText("قیاس انفصالی معتبر: با رد یک شق، شق دیگر ثابت می‌شود.", "Valid disjunctive syllogism: eliminating one disjunct establishes the other.")
                    ),
                    SyllogismItem(
                        BilingualText("محور شمالی بلندتر از محور شرقی است؛ محور شرقی کوتاه‌تر از محور غربی است.", "North axis is longer than East axis; East axis is shorter than West axis."),
                        BilingualText("نتیجه پیشنهادی: محور شمالی الزاماً بلندتر از محور غربی است.", "Proposed conclusion: North axis is necessarily longer than West axis."),
                        false,
                        BilingualText("هم شمال و هم غرب از شرق بلندترند، اما رابطه میان خودشان نامشخص است.", "Both North and West exceed East, leaving North vs West undetermined.")
                    ),
                    SyllogismItem(
                        BilingualText("گره الف در سمت چپ گره ب قرار دارد؛ گره ج در سمت راست گره ب قرار دارد.", "Node A lies strictly left of Node B; Node C lies strictly right of Node B."),
                        BilingualText("نتیجه پیشنهادی: گره الف در سمت چپ گره ج قرار دارد.", "Proposed conclusion: Node A lies strictly left of Node C."),
                        true,
                        BilingualText("چیدمان خطی چپ به راست: الف ← ب ← ج.", "Linear spatial order: A < B < C guarantees A lies left of C.")
                    ),
                    SyllogismItem(
                        BilingualText("همه فایل‌های پشتیبان رمزنگاری شده‌اند؛ این فایل رمزنگاری شده است.", "All backup archives are encrypted; this file is encrypted."),
                        BilingualText("نتیجه پیشنهادی: این فایل حتماً یک فایل پشتیبان است.", "Proposed conclusion: This file is necessarily a backup archive."),
                        false,
                        BilingualText("حد وسط مستغرق نیست؛ فایل‌های دیگری نیز می‌توانند رمزنگاری شده باشند.", "Undistributed middle term: non-backup files may also be encrypted.")
                    ),
                    SyllogismItem(
                        BilingualText("هیچ خطای پیش‌دستانه‌ای در میانه زمان واکنش لحاظ نمی‌شود؛ این ضربه زیر ۸۰ میلی‌ثانیه و پیش‌دستانه بود.", "No anticipatory tap counts toward median RT; this tap occurred under 80 ms as an anticipatory tap."),
                        BilingualText("نتیجه پیشنهادی: این ضربه در میانه زمان واکنش لحاظ نمی‌شود.", "Proposed conclusion: This tap does not count toward median RT."),
                        true,
                        BilingualText("استنتاج مستقیم از قاعده کلی سلبی (Celarent).", "Valid universal negative deduction (Celarent).")
                    )
                )
                val shuffledBank = bank.shuffled(rng)
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 350L)
                List(count) { idx ->
                    val item = shuffledBank[idx % shuffledBank.size]
                    BrainTrialSpec.DeductiveSyllogismTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        premises = item.premises,
                        candidateConclusion = item.conclusion,
                        isValidConclusion = item.valid,
                        rationale = item.rationale
                    )
                }
            }

            ExerciseId.BRAIN_FLUID_PATTERN -> {
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 320L)
                List(count) { idx ->
                    val family = (idx + rng.nextInt(4)) % 4
                    val seq = MutableList(5) { 0 }
                    val answer: Int
                    val ruleDesc: BilingualText

                    when (family) {
                        0 -> {
                            val start = rng.nextInt(2, 11)
                            val delta1 = rng.nextInt(2, 6)
                            val accel = if (level >= 3) rng.nextInt(1, 4) else 1
                            seq[0] = start
                            for (k in 1 until 5) seq[k] = seq[k - 1] + delta1 + (k - 1) * accel
                            answer = seq[4] + delta1 + 4 * accel
                            ruleDesc = BilingualText(
                                "تفاضل مرتبه دوم (+$delta1 با گام افزایشی +$accel)",
                                "Second-order difference (+$delta1, step +$accel)"
                            )
                        }
                        1 -> {
                            // Alternating two-step delta (+a, +b, +a, +b, ...)
                            val start = rng.nextInt(3, 14)
                            val stepA = rng.nextInt(3, 7 + level / 2)
                            var stepB = rng.nextInt(1, 5)
                            if (stepB == stepA) stepB += 2
                            seq[0] = start
                            for (k in 1 until 5) {
                                seq[k] = seq[k - 1] + if (k % 2 == 1) stepA else stepB
                            }
                            answer = seq[4] + stepA
                            ruleDesc = BilingualText(
                                "گام متناوب دوگانه (+$stepA سپس +$stepB)",
                                "Alternating dual-step progression (+$stepA, then +$stepB)"
                            )
                        }
                        2 -> {
                            // Generalized additive Fibonacci-type recurrence: x_k = x_{k-1} + x_{k-2} + c
                            val a0 = rng.nextInt(1, 5)
                            val a1 = rng.nextInt(2, 6)
                            val offset = if (level >= 6) 1 else 0
                            seq[0] = a0
                            seq[1] = a1
                            for (k in 2 until 5) seq[k] = seq[k - 1] + seq[k - 2] + offset
                            answer = seq[4] + seq[3] + offset
                            ruleDesc = BilingualText(
                                "رابطه بازگشتی جمع دو جمله قبل" + if (offset > 0) " (+۱)" else "",
                                "Additive two-term recurrence" + if (offset > 0) " (+1)" else ""
                            )
                        }
                        else -> {
                            // Multiplicative-offset: x_k = 2 * x_{k-1} - c
                            val start = rng.nextInt(3, 7)
                            val sub = rng.nextInt(1, 4)
                            seq[0] = start
                            for (k in 1 until 5) seq[k] = seq[k - 1] * 2 - sub
                            answer = seq[4] * 2 - sub
                            ruleDesc = BilingualText(
                                "قاعده ترکیبی دو برابر منهای $sub",
                                "Compound recurrence (×2 − $sub)"
                            )
                        }
                    }

                    val prompt = seq.joinToString("  →  ") + "  →  ?"
                    val candidateFoils = listOf(
                        answer + 2,
                        answer - 2,
                        answer + 4,
                        answer - 3,
                        answer + 1,
                        answer - 5,
                        answer + 6
                    ).distinct().filter { it != answer && it > 0 }
                    val chosenFoils = candidateFoils.shuffled(rng).take(3)
                    val opts = (chosenFoils.map { it.toString() } + answer.toString()).shuffled(rng)

                    BrainTrialSpec.FluidPatternTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        sequencePrompt = prompt,
                        options = opts,
                        correctOptionIndex = opts.indexOf(answer.toString()),
                        ruleDescription = ruleDesc
                    )
                }
            }

            ExerciseId.BRAIN_MENTAL_ARITHMETIC -> {
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 280L)
                List(count) { idx ->
                    val template = (idx + rng.nextInt(4)) % 4
                    val exact: Int
                    val expr: String
                    val stepHint: Int

                    when (template) {
                        0 -> {
                            val a = rng.nextInt(6, 16 + level * 2)
                            val b = rng.nextInt(3, 11 + level)
                            val c = rng.nextInt(2, 6)
                            val d = rng.nextInt(4, 15)
                            exact = (a + b) * c - d
                            expr = "(($a + $b) × $c) − $d"
                            stepHint = c
                        }
                        1 -> {
                            val a = rng.nextInt(4, 10 + level)
                            val b = rng.nextInt(3, 8)
                            val c = rng.nextInt(3, 9)
                            val d = rng.nextInt(2, 6)
                            exact = (a * b) + (c * d)
                            expr = "($a × $b) + ($c × $d)"
                            stepHint = b
                        }
                        2 -> {
                            val a = rng.nextInt(12, 26 + level * 2)
                            val b = rng.nextInt(4, 11)
                            val c = rng.nextInt(3, 7)
                            val d = rng.nextInt(5, 16)
                            exact = ((a - b) * c) + d
                            expr = "(($a − $b) × $c) + $d"
                            stepHint = c
                        }
                        else -> {
                            val a = rng.nextInt(5, 14 + level)
                            val b = rng.nextInt(6, 15 + level)
                            val c = rng.nextInt(4, 12)
                            val d = rng.nextInt(2, 5)
                            exact = (a + b - c) * d
                            expr = "($a + $b − $c) × $d"
                            stepHint = d
                        }
                    }

                    val foils = listOf(
                        exact + stepHint,
                        exact - stepHint,
                        exact + 2,
                        exact - 3,
                        exact + 5,
                        exact - 4
                    ).distinct().filter { it != exact }
                    val opts = (foils.take(3) + exact).shuffled(rng)

                    BrainTrialSpec.MentalArithmeticTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        chainedExpression = expr,
                        options = opts,
                        correctOptionIndex = opts.indexOf(exact),
                        exactAnswer = exact
                    )
                }
            }

            ExerciseId.BRAIN_SUSTAINED_DIVIDED -> {
                val shapes = listOf("◈", "▲", "●", "■")
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 125L)
                List(count) { idx ->
                    val isTarget = (idx % 3 == 1) || rng.nextFloat() < 0.25f
                    val shape = if (isTarget) "◈" else shapes[rng.nextInt(1, shapes.size)]
                    val num = if (isTarget) {
                        rng.nextInt(1, 5) * 2
                    } else {
                        if (rng.nextBoolean()) rng.nextInt(1, 5) * 2 + 1 else rng.nextInt(1, 5) * 2
                    }
                    val actualTarget = (shape == "◈" && num % 2 == 0)
                    BrainTrialSpec.DualVigilanceTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        upperShapeCode = shape,
                        lowerNumber = num,
                        isCriticalTarget = actualTarget
                    )
                }
            }

            ExerciseId.BRAIN_NBACK_UPDATING -> {
                val glyphs = listOf("◈", "▲", "●", "■", "◆")
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 130L)
                val n = if (level >= 6) 3 else 2
                // Lures share either the symbol or the position with the n-back item, never both:
                // a similar-looking non-match is the whole point of the protocol.
                var previousSymbol = glyphs[0]
                var previousPosition = 4
                List(count) { idx ->
                    val position = rng.nextInt(0, 9)
                    val symbol = glyphs[rng.nextInt(glyphs.size)]
                    val isSpatialMatch = idx >= n && position == previousPosition
                    val isSymbolMatch = idx >= n && symbol == previousSymbol
                    val lure = idx >= n && (isSpatialMatch != isSymbolMatch) && rng.nextFloat() < 0.35f
                    val usePosition = if (lure && isSpatialMatch) {
                        rng.nextInt(0, 9).takeIf { it != previousPosition } ?: ((previousPosition + 1) % 9)
                    } else {
                        position
                    }
                    val useSymbol = if (lure && isSymbolMatch) {
                        glyphs.first { it != previousSymbol }
                    } else {
                        symbol
                    }
                    val spatial = (usePosition == previousPosition)
                    val symbolic = (useSymbol == previousSymbol)
                    previousSymbol = useSymbol
                    previousPosition = usePosition
                    BrainTrialSpec.DualNBackStep(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        nLevel = n,
                        gridPosition = usePosition,
                        symbolGlyph = useSymbol,
                        isSpatialMatch = idx >= n && spatial,
                        isSymbolMatch = idx >= n && symbolic
                    )
                }
            }

            ExerciseId.BRAIN_RULE_SHIFTING -> {
                val digits = listOf(1, 2, 3, 4, 6, 7, 8, 9)
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 120L)
                val shiftEvery = (5 - level / 3).coerceAtLeast(2)
                var previousRule = SwitchingRule.PARITY
                List(count) { idx ->
                    val shifted = idx > 0 && idx % shiftEvery == 0
                    val rule = if (shifted) {
                        if (previousRule == SwitchingRule.PARITY) SwitchingRule.MAGNITUDE else SwitchingRule.PARITY
                    } else {
                        previousRule
                    }
                    previousRule = rule
                    val digit = digits[rng.nextInt(digits.size)]
                    val expectedLeft = when (rule) {
                        SwitchingRule.PARITY -> digit % 2 == 0
                        SwitchingRule.MAGNITUDE -> digit < 5
                    }
                    BrainTrialSpec.TaskSwitchingTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        activeRule = rule,
                        conditionTag = if (shifted) "SWITCH" else "REPEAT",
                        digitValue = digit,
                        expectedLeftChoice = expectedLeft
                    )
                }
            }

            ExerciseId.BRAIN_VIGILANCE_SUSTAINED -> {
                val dur = max(protocol.minStimulusDurationMs, protocol.stimulusDurationMsAtLevel1 - (level - 1) * 110L)
                val targetShare = (0.22 - level * 0.012).coerceIn(0.08, 0.20)
                List(count) { idx ->
                    val isNoGo = rng.nextFloat() < targetShare
                    val arrow = if (rng.nextBoolean()) "«" else "»"
                    val flankerNoise = if (rng.nextFloat() < 0.5f) "‹‹‹" else "›››"
                    BrainTrialSpec.InhibitoryFlankerTrial(
                        trialIndex = idx,
                        presentationDurationMs = dur,
                        stimulusString = "$flankerNoise $arrow $flankerNoise",
                        isCongruent = !isNoGo,
                        isNoGoStopTrial = isNoGo,
                        expectedDirectionLeft = if (isNoGo) null else arrow == "«"
                    )
                }
            }

            else -> emptyList()
        }
    }
}
