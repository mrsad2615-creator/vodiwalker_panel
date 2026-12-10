package com.hadaf.domain.psychometrics.typing

import com.hadaf.domain.psychometrics.math.SignalDetectionMath
import com.hadaf.domain.psychometrics.model.AppLanguage
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Finger ergonomic assignment across standard QWERTY (EN) and ISIRI 9147 Persian keyboard layouts.
 */
enum class ErgonomicFingerZone {
    LEFT_PINKY,
    LEFT_RING,
    LEFT_MIDDLE,
    LEFT_INDEX,
    THUMBS_SPACE_ZWNJ,
    RIGHT_INDEX,
    RIGHT_MIDDLE,
    RIGHT_RING,
    RIGHT_PINKY
}

/**
 * Single monotonic keystroke event captured via elapsedRealtimeNanos().
 */
data class KeystrokeEventRecord(
    val sequenceIndex: Int,
    val timestampNanos: Long,
    val inputChar: Char?,
    val isBackspace: Boolean,
    val expectedChar: Char?,
    val isCorrectAfterNormalization: Boolean
)

/**
 * Per-key and per-digraph motor latency telemetry.
 */
data class KeyHeatmapCell(
    val character: Char,
    val fingerZone: ErgonomicFingerZone,
    val attempts: Int,
    val errors: Int,
    val meanLatencyMs: Double
) {
    val errorRate: Double
        get() = if (attempts > 0) errors.toDouble() / attempts.toDouble() else 0.0
}

data class DigraphLatencyStat(
    val digraph: String,
    val occurrences: Int,
    val meanTransitionMs: Double,
    val errorCount: Int
)

/**
 * Complete Motor-Cognitive Keystroke Dynamics Telemetry for Lab 2 (TYPE).
 */
data class TypingTelemetrySummary(
    val durationMs: Double,
    val grossWpm: Double,
    val netWpm: Double,
    val cpm: Double,
    val accuracy: Double,
    val keystrokeEfficiency: Double,
    val medianIkiMs: Double,
    val meanIkiMs: Double,
    val sdIkiMs: Double,
    val ikiCoefficientOfVariation: Double,
    val totalErrors: Int,
    val correctedErrors: Int,
    val uncorrectedErrors: Int,
    val errorRecoveryRate: Double,
    val meanErrorRecoveryLatencyMs: Double,
    val zwnjRequiredCount: Int,
    val zwnjMatchedCount: Int,
    val zwnjFidelity: Double,
    val keyHeatmap: List<KeyHeatmapCell>,
    val slowestDigraphs: List<DigraphLatencyStat>,
    val fingerZoneErrorRates: Map<ErgonomicFingerZone, Double>
)

/**
 * Production-grade Persian & Bilingual Orthography Engine (ISIRI 6219 / ISIRI 9147 compliant).
 *
 * Handles:
 * - Zero-Width Non-Joiner (نیم‌فاصله U+200C) preservation, deduplication, and morphological validation
 * - Arabic Yeh ('\u064A', '\u0649') -> Standard Persian Yeh ('\u06CC' 'ی')
 * - Arabic Kaf ('\u0643') -> Standard Persian Kaf ('\u06A9' 'ک')
 * - Bidirectional punctuation & digit script canonicalization
 */
object PersianOrthographyNormalizer {

    const val ZWNJ: Char = '\u200C'
    const val PERSIAN_YEH: Char = '\u06CC'
    const val ARABIC_YEH: Char = '\u064A'
    const val ALEF_MAKSURA: Char = '\u0649'
    const val PERSIAN_KAF: Char = '\u06A9'
    const val ARABIC_KAF: Char = '\u0643'
    private const val TATWEEL: Char = '\u0640'

    private val OPTIONAL_HARAKAT = setOf(
        '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650', '\u0651', '\u0652'
    )

    /**
     * Normalizes a single character according to standard Persian orthography rules
     * without stripping ZWNJ (U+200C).
     */
    fun normalizeChar(ch: Char, unifyDigitsToAscii: Boolean = false): Char {
        return when (ch) {
            ARABIC_YEH, ALEF_MAKSURA -> PERSIAN_YEH
            ARABIC_KAF -> PERSIAN_KAF
            in '\u0660'..'\u0669' -> {
                if (unifyDigitsToAscii) ('0'.code + (ch.code - '\u0660'.code)).toChar()
                else ('\u06F0'.code + (ch.code - '\u0660'.code)).toChar()
            }
            in '\u06F0'..'\u06F9' -> {
                if (unifyDigitsToAscii) ('0'.code + (ch.code - '\u06F0'.code)).toChar()
                else ch
            }
            '\u200B', '\uFEFF' -> ZWNJ
            else -> ch
        }
    }

    /**
     * Normalizes full text for bilingual keystroke comparison:
     * - Unifies Arabic Yeh/Kaf to Persian Yeh/Kaf
     * - Removes decorative Tatweel (kashida) and optional harakat unless present in target
     * - Collapses consecutive U+200C sequences into a single canonical U+200C
     * - Collapses multiple ASCII spaces while preserving U+200C boundaries
     */
    fun normalizeText(
        raw: String,
        stripOptionalDiacritics: Boolean = true,
        unifyDigitsToAscii: Boolean = false
    ): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var lastWasZwnj = false
        for (c in raw) {
            if (c == TATWEEL) continue
            if (stripOptionalDiacritics && c in OPTIONAL_HARAKAT) continue
            val norm = normalizeChar(c, unifyDigitsToAscii = unifyDigitsToAscii)
            if (norm == ZWNJ) {
                // Do not emit ZWNJ adjacent to regular whitespace or duplicate ZWNJ
                if (!lastWasZwnj && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                    sb.append(ZWNJ)
                    lastWasZwnj = true
                }
            } else {
                if (norm.isWhitespace() && lastWasZwnj && sb.isNotEmpty() && sb.last() == ZWNJ) {
                    sb.deleteCharAt(sb.length - 1)
                }
                sb.append(norm)
                lastWasZwnj = false
            }
        }
        return sb.toString()
    }

    /**
     * Repairs common missing ZWNJ patterns in imported Persian custom corpora:
     * e.g., "می رود" -> "می‌رود", "نمی داند" -> "نمی‌داند", "کتاب ها" -> "کتاب‌ها", "بزرگ تر" -> "بزرگ‌تر".
     */
    fun applyStandardPersianZwnjRules(text: String): String {
        val base = normalizeText(text)
        return base
            .replace(Regex("""(?<=^|\s)(ن?می)\s+(?=[آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی])"""), "$1$ZWNJ")
            .replace(Regex("""(?<=[آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی])\s+(ها|های|هایی|هام|هایت|هایش|هایمان|هایتان|هایشان)(?=$|\s|[،؛.؟!])"""), "$ZWNJ$1")
            .replace(Regex("""(?<=[آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی])\s+(تر|ترین)(?=$|\s|[،؛.؟!])"""), "$ZWNJ$1")
    }

    /**
     * Evaluates ZWNJ (U+200C) placement fidelity between target and normalized typed text.
     */
    fun evaluateZwnjFidelity(targetText: String, typedText: String): Triple<Int, Int, Double> {
        val normTarget = normalizeText(targetText)
        val normTyped = normalizeText(typedText)
        val requiredIndices = normTarget.indices.filter { normTarget[it] == ZWNJ }
        if (requiredIndices.isEmpty()) {
            return Triple(0, 0, 1.0)
        }
        // Align non-ZWNJ anchors around each ZWNJ in target against typed text
        var matched = 0
        for (idx in requiredIndices) {
            val leftChar = normTarget.getOrNull(idx - 1)
            val rightChar = normTarget.getOrNull(idx + 1)
            if (leftChar != null && rightChar != null) {
                val pattern = "$leftChar$ZWNJ$rightChar"
                if (normTyped.contains(pattern)) {
                    matched++
                }
            }
        }
        val fidelity = matched.toDouble() / requiredIndices.size.toDouble()
        return Triple(requiredIndices.size, matched, fidelity)
    }
}

/**
 * Motor-Cognitive Keystroke Dynamics & Weak-Digraph Synthesis Engine.
 *
 * Grounded in Dhakal et al. (2018, CHI, DOI: 10.1145/3173574.3174220) and
 * hierarchical skilled typing theory.
 */
object TypingPsychometricsEngine {

    private val EN_FINGER_MAP: Map<Char, ErgonomicFingerZone> = buildMap {
        "qaz1`".forEach { put(it, ErgonomicFingerZone.LEFT_PINKY) }
        "wsx2".forEach { put(it, ErgonomicFingerZone.LEFT_RING) }
        "edc3".forEach { put(it, ErgonomicFingerZone.LEFT_MIDDLE) }
        "rfvtgb45".forEach { put(it, ErgonomicFingerZone.LEFT_INDEX) }
        " \u200C".forEach { put(it, ErgonomicFingerZone.THUMBS_SPACE_ZWNJ) }
        "yhnujm67".forEach { put(it, ErgonomicFingerZone.RIGHT_INDEX) }
        "ik,8".forEach { put(it, ErgonomicFingerZone.RIGHT_MIDDLE) }
        "ol.9".forEach { put(it, ErgonomicFingerZone.RIGHT_RING) }
        "p;/'[]-=0".forEach { put(it, ErgonomicFingerZone.RIGHT_PINKY) }
    }

    private val FA_FINGER_MAP: Map<Char, ErgonomicFingerZone> = buildMap {
        "ضشظ۱".forEach { put(it, ErgonomicFingerZone.LEFT_PINKY) }
        "صسط۲".forEach { put(it, ErgonomicFingerZone.LEFT_RING) }
        "ثیز۳".forEach { put(it, ErgonomicFingerZone.LEFT_MIDDLE) }
        "قبقفلارذد۴۵".forEach { put(it, ErgonomicFingerZone.LEFT_INDEX) }
        " \u200C".forEach { put(it, ErgonomicFingerZone.THUMBS_SPACE_ZWNJ) }
        "عهتنمئوپ۶۷".forEach { put(it, ErgonomicFingerZone.RIGHT_INDEX) }
        "خآو۸،".forEach { put(it, ErgonomicFingerZone.RIGHT_MIDDLE) }
        "حک.۹".forEach { put(it, ErgonomicFingerZone.RIGHT_RING) }
        "جچگ؛۰؟".forEach { put(it, ErgonomicFingerZone.RIGHT_PINKY) }
    }

    fun fingerZoneForChar(ch: Char): ErgonomicFingerZone {
        val lower = PersianOrthographyNormalizer.normalizeChar(ch.lowercaseChar())
        return EN_FINGER_MAP[lower]
            ?: FA_FINGER_MAP[lower]
            ?: if (lower.isWhitespace() || lower == PersianOrthographyNormalizer.ZWNJ) {
                ErgonomicFingerZone.THUMBS_SPACE_ZWNJ
            } else {
                ErgonomicFingerZone.RIGHT_INDEX
            }
    }

    /**
     * Computes comprehensive motor-cognitive typing telemetry from raw nanosecond keystroke stream.
     *
     * Mathematical definitions:
     * - Gross WPM = (totalNonBackspaceKeystrokes / 5.0) / durationMinutes
     * - Net WPM = max(0.0, Gross WPM - (uncorrectedErrors / durationMinutes))
     * - CPM = correctFinalChars / durationMinutes
     * - Keystroke Efficiency = finalTypedLength / totalKeystrokes
     * - IKI CV = SD(IKI) / Mean(IKI)
     */
    fun analyzeSession(
        targetText: String,
        finalTypedText: String,
        events: List<KeystrokeEventRecord>,
        explicitDurationMs: Double? = null
    ): TypingTelemetrySummary {
        val normTarget = PersianOrthographyNormalizer.normalizeText(targetText)
        val normTyped = PersianOrthographyNormalizer.normalizeText(finalTypedText)

        val inferredDurationMs = if (explicitDurationMs != null && explicitDurationMs > 0.0) {
            explicitDurationMs
        } else if (events.size >= 2) {
            ((events.last().timestampNanos - events.first().timestampNanos) / 1_000_000.0).coerceAtLeast(100.0)
        } else {
            1_000.0
        }
        val durationMinutes = (inferredDurationMs / 60_000.0).coerceAtLeast(1.0 / 600.0)

        val totalKeystrokes = events.size
        val characterKeystrokes = events.count { !it.isBackspace }
        val totalErrorsInStream = events.count { !it.isBackspace && !it.isCorrectAfterNormalization }

        // Character-level alignment for final uncorrected errors
        val maxCompareLen = max(normTarget.length, normTyped.length)
        var correctFinalChars = 0
        var uncorrectedErrors = 0
        for (i in 0 until normTyped.length) {
            val expected = normTarget.getOrNull(i)
            if (expected != null && expected == normTyped[i]) {
                correctFinalChars++
            } else {
                uncorrectedErrors++
            }
        }
        if (normTyped.length < normTarget.length && events.isNotEmpty() && normTyped.isEmpty()) {
            uncorrectedErrors = maxCompareLen
        }

        val totalErrors = max(totalErrorsInStream, uncorrectedErrors)
        val correctedErrors = (totalErrors - uncorrectedErrors).coerceAtLeast(0)
        val errorRecoveryRate = if (totalErrors > 0) {
            (correctedErrors.toDouble() / totalErrors.toDouble()).coerceIn(0.0, 1.0)
        } else {
            1.0
        }

        // Error recovery latency: time from erroneous non-backspace keystroke to next valid non-backspace keystroke after a backspace
        val recoveryLatenciesMs = mutableListOf<Double>()
        var pendingErrorTimestampNanos: Long? = null
        var sawBackspaceSinceError = false
        for (ev in events) {
            if (!ev.isBackspace && !ev.isCorrectAfterNormalization && pendingErrorTimestampNanos == null) {
                pendingErrorTimestampNanos = ev.timestampNanos
                sawBackspaceSinceError = false
            } else if (ev.isBackspace && pendingErrorTimestampNanos != null) {
                sawBackspaceSinceError = true
            } else if (!ev.isBackspace && ev.isCorrectAfterNormalization && pendingErrorTimestampNanos != null && sawBackspaceSinceError) {
                val deltaMs = (ev.timestampNanos - pendingErrorTimestampNanos) / 1_000_000.0
                if (deltaMs in 20.0..10_000.0) {
                    recoveryLatenciesMs.add(deltaMs)
                }
                pendingErrorTimestampNanos = null
                sawBackspaceSinceError = false
            }
        }
        val meanRecoveryLatencyMs = if (recoveryLatenciesMs.isNotEmpty()) {
            recoveryLatenciesMs.average()
        } else {
            0.0
        }

        // Inter-Keystroke Intervals (IKI) across consecutive non-backspace keystrokes
        val nonBackspaceEvents = events.filter { !it.isBackspace }
        val ikisMs = mutableListOf<Double>()
        val perCharLatencies = LinkedHashMap<Char, MutableList<Double>>()
        val perCharAttempts = LinkedHashMap<Char, Int>()
        val perCharErrors = LinkedHashMap<Char, Int>()
        val digraphLatencies = LinkedHashMap<String, MutableList<Double>>()
        val digraphErrors = LinkedHashMap<String, Int>()

        for (i in nonBackspaceEvents.indices) {
            val ev = nonBackspaceEvents[i]
            val targetChar = (ev.expectedChar ?: ev.inputChar)?.let {
                PersianOrthographyNormalizer.normalizeChar(it.lowercaseChar())
            }
            if (targetChar != null) {
                perCharAttempts[targetChar] = (perCharAttempts[targetChar] ?: 0) + 1
                if (!ev.isCorrectAfterNormalization) {
                    perCharErrors[targetChar] = (perCharErrors[targetChar] ?: 0) + 1
                }
            }

            if (i > 0) {
                val prev = nonBackspaceEvents[i - 1]
                val iki = (ev.timestampNanos - prev.timestampNanos) / 1_000_000.0
                if (iki in 15.0..4_000.0) {
                    ikisMs.add(iki)
                    if (targetChar != null) {
                        perCharLatencies.getOrPut(targetChar) { mutableListOf() }.add(iki)
                    }
                    val prevChar = (prev.expectedChar ?: prev.inputChar)?.let {
                        PersianOrthographyNormalizer.normalizeChar(it.lowercaseChar())
                    }
                    if (prevChar != null && targetChar != null && !prevChar.isWhitespace() && !targetChar.isWhitespace()) {
                        val digraph = "$prevChar$targetChar"
                        digraphLatencies.getOrPut(digraph) { mutableListOf() }.add(iki)
                        if (!ev.isCorrectAfterNormalization) {
                            digraphErrors[digraph] = (digraphErrors[digraph] ?: 0) + 1
                        }
                    }
                }
            }
        }

        val sortedIkis = ikisMs.sorted()
        val medianIki = SignalDetectionMath.percentile(sortedIkis, 0.50)
        val meanIki = if (sortedIkis.isNotEmpty()) sortedIkis.average() else 0.0
        val sdIki = if (sortedIkis.size > 1) {
            sqrt(sortedIkis.sumOf { (it - meanIki) * (it - meanIki) } / (sortedIkis.size - 1).toDouble())
        } else {
            0.0
        }
        val ikiCv = if (meanIki > 1e-6) sdIki / meanIki else 0.0

        val effectiveCharsForGross = if (characterKeystrokes > 0) characterKeystrokes else normTyped.length
        val grossWpm = (effectiveCharsForGross / 5.0) / durationMinutes
        val netWpm = max(0.0, grossWpm - (uncorrectedErrors.toDouble() / durationMinutes))
        val cpm = correctFinalChars.toDouble() / durationMinutes

        val accuracy = when {
            characterKeystrokes > 0 -> {
                val validKeys = (characterKeystrokes - totalErrorsInStream).coerceAtLeast(0)
                validKeys.toDouble() / characterKeystrokes.toDouble()
            }
            normTyped.isNotEmpty() -> correctFinalChars.toDouble() / normTyped.length.toDouble()
            else -> 0.0
        }

        val keystrokeEfficiency = if (totalKeystrokes > 0) {
            (normTyped.length.toDouble() / totalKeystrokes.toDouble()).coerceIn(0.0, 1.0)
        } else if (normTyped.isNotEmpty()) {
            1.0
        } else {
            0.0
        }

        val (zwnjReq, zwnjMatched, zwnjFidelity) = PersianOrthographyNormalizer.evaluateZwnjFidelity(
            targetText = normTarget,
            typedText = normTyped
        )

        val heatmap = perCharAttempts.keys.map { ch ->
            val zone = fingerZoneForChar(ch)
            KeyHeatmapCell(
                character = ch,
                fingerZone = zone,
                attempts = perCharAttempts[ch] ?: 0,
                errors = perCharErrors[ch] ?: 0,
                meanLatencyMs = perCharLatencies[ch]?.average() ?: meanIki
            )
        }.sortedByDescending { it.meanLatencyMs * (1.0 + it.errorRate) }

        val fingerZoneErrorRates = heatmap
            .groupBy { it.fingerZone }
            .mapValues { (_, cells) ->
                val att = cells.sumOf { it.attempts }
                val err = cells.sumOf { it.errors }
                if (att > 0) err.toDouble() / att.toDouble() else 0.0
            }

        val slowestDigraphs = digraphLatencies.entries.map { (dg, lats) ->
            DigraphLatencyStat(
                digraph = dg,
                occurrences = lats.size,
                meanTransitionMs = lats.average(),
                errorCount = digraphErrors[dg] ?: 0
            )
        }.sortedByDescending { it.meanTransitionMs + it.errorCount * 45.0 }.take(8)

        return TypingTelemetrySummary(
            durationMs = inferredDurationMs,
            grossWpm = grossWpm,
            netWpm = netWpm,
            cpm = cpm,
            accuracy = accuracy,
            keystrokeEfficiency = keystrokeEfficiency,
            medianIkiMs = medianIki,
            meanIkiMs = meanIki,
            sdIkiMs = sdIki,
            ikiCoefficientOfVariation = ikiCv,
            totalErrors = totalErrors,
            correctedErrors = correctedErrors,
            uncorrectedErrors = uncorrectedErrors,
            errorRecoveryRate = errorRecoveryRate,
            meanErrorRecoveryLatencyMs = meanRecoveryLatencyMs,
            zwnjRequiredCount = zwnjReq,
            zwnjMatchedCount = zwnjMatched,
            zwnjFidelity = zwnjFidelity,
            keyHeatmap = heatmap,
            slowestDigraphs = slowestDigraphs,
            fingerZoneErrorRates = fingerZoneErrorRates
        )
    }

    /**
     * Synthesizes an algorithmic practice passage targeting the user's highest-latency or highest-error
     * bigrams/trigrams in either Persian (FA) or English (EN).
     */
    fun generateWeakDigraphPracticeText(
        language: AppLanguage,
        weakDigraphs: List<String>,
        wordTargetCount: Int = 24
    ): String {
        val enLexicon = listOf(
            "precision", "threshold", "rhythm", "kinetic", "quantize", "structure",
            "cognitive", "synapse", "sequence", "transfer", "perception", "calibrate",
            "fixation", "velocity", "variance", "protocol", "spectrum", "temporal",
            "symmetry", "obsidian", "harmonic", "interval", "feedback", "adaptive"
        )
        val faLexicon = listOf(
            "می‌سنجد", "دقت‌سنجی", "شناخت‌پژوهی", "واکنش‌ها", "بزرگ‌ترین", "نیم‌فاصله",
            "هماهنگی", "پویایی", "ثبات‌بخشی", "نمی‌تواند", "پردازشگر", "ساختارمند",
            "زمان‌سنجی", "آزمایشگاه", "هدفمند", "اندازه‌گیری", "پیکربندی", "ریتمیک",
            "حافظه‌کاری", "بازخوردها", "تحلیل‌گر", "پیوستگی", "توازن‌بخش", "رهگیری"
        )
        val pool = if (language == AppLanguage.FA) faLexicon else enLexicon
        val cleanWeak = weakDigraphs.map { PersianOrthographyNormalizer.normalizeText(it.lowercase()) }
            .filter { it.length >= 2 }

        val scoredWords = pool.map { word ->
            val normWord = PersianOrthographyNormalizer.normalizeText(word.lowercase())
            val matchWeight = if (cleanWeak.isEmpty()) {
                1
            } else {
                1 + cleanWeak.count { dg -> normWord.contains(dg) } * 4
            }
            word to matchWeight
        }.sortedByDescending { it.second }

        val topCandidates = scoredWords.take(8).map { it.first }
        val result = ArrayList<String>(wordTargetCount)
        for (i in 0 until wordTargetCount) {
            result.add(topCandidates[i % topCandidates.size])
        }
        return result.joinToString(" ")
    }
}
