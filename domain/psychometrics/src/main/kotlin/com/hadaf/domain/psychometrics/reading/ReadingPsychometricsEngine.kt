package com.hadaf.domain.psychometrics.reading

import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.typing.PersianOrthographyNormalizer
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Anti-gaming validity classification for reading trials (Rayner et al., 2016).
 */
enum class ReadingValidityStatus {
    VALID_MASTERY,
    VALID_MODERATE,
    SKIMMING_INVALID
}

/**
 * RSVP single-word token decomposed around its Optimal Recognition Point (ORP / OVP)
 * with explicit RTL/LTR script awareness.
 */
data class OrpWordToken(
    val rawWord: String,
    val prefixSegment: String,
    val focalGlyph: String,
    val suffixSegment: String,
    val focalLogicalIndex: Int,
    val isRtlScript: Boolean,
    val recommendedDurationMs: Long
)

/**
 * Complete Reading & Comprehension Telemetry with Effective Reading Rate (ERR) guardrail.
 */
data class ReadingTelemetrySummary(
    val wordCount: Int,
    val readingDurationMs: Double,
    val rawWpm: Double,
    val questionsTotal: Int,
    val questionsCorrect: Int,
    val comprehensionAccuracy: Double,
    val recallAccuracy: Double,
    val effectiveReadingRate: Double,
    val validityStatus: ReadingValidityStatus,
    val isPersonalRecordEligible: Boolean,
    val readabilityScore: Double,
    val diagnosticFeedback: BilingualText
)

/**
 * Oculomotor Pacing, RSVP Optimal Recognition Point (ORP), Readability, and Anti-Gaming Engine.
 */
object ReadingPsychometricsEngine {

    const val MIN_VALID_COMPREHENSION_RATIO = 0.60
    const val MASTERY_COMPREHENSION_RATIO = 0.80

    /**
     * Detects whether a token is predominantly Persian/Arabic RTL script.
     */
    fun isRtlToken(word: String): Boolean {
        for (ch in word) {
            if (ch in '\u0600'..'\u06FF' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF') {
                return true
            }
        }
        return false
    }

    /**
     * Computes the Optimal Recognition Point (ORP / OVP) index (~30-35% into word from reading entry edge).
     *
     * In LTR English, fixation slightly left of geometric center minimizes refixation probability.
     * In RTL Persian, reading enters from the right; logical index 0 is already the rightmost entry letter,
     * so anchoring ~30-35% into visible characters from index 0 places the focal reticle slightly right-of-center
     * in visual space (matching RTL oculomotor entry landing position), while skipping zero-width U+200C!
     */
    fun computeOrpToken(word: String, targetWpm: Int): OrpWordToken {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) {
            return OrpWordToken("", "", "", "", 0, false, 200L)
        }
        val rtl = isRtlToken(cleaned)
        val visibleCharIndices = cleaned.indices.filter { idx ->
            val c = cleaned[idx]
            c != PersianOrthographyNormalizer.ZWNJ &&
                Character.getType(c) != Character.NON_SPACING_MARK.toInt()
        }

        val visibleLen = visibleCharIndices.size
        val visibleTargetOffset = when {
            visibleLen <= 1 -> 0
            visibleLen in 2..5 -> 1
            visibleLen in 6..9 -> 2
            visibleLen in 10..13 -> 3
            else -> 4
        }

        val logicalFocalIdx = if (visibleCharIndices.isNotEmpty()) {
            visibleCharIndices[visibleTargetOffset.coerceAtMost(visibleCharIndices.lastIndex)]
        } else {
            0
        }

        // Include any trailing combining mark attached to the focal glyph
        var focalEndExclusive = logicalFocalIdx + 1
        while (focalEndExclusive < cleaned.length &&
            Character.getType(cleaned[focalEndExclusive]) == Character.NON_SPACING_MARK.toInt()
        ) {
            focalEndExclusive++
        }

        val prefix = cleaned.substring(0, logicalFocalIdx)
        val focal = cleaned.substring(logicalFocalIdx, focalEndExclusive)
        val suffix = cleaned.substring(focalEndExclusive)

        val safeWpm = targetWpm.coerceIn(80, 1200)
        val baseMsPerWord = 60_000.0 / safeWpm.toDouble()
        val lengthMultiplier = when {
            visibleLen >= 10 -> 1.35
            visibleLen >= 7 -> 1.15
            else -> 1.0
        }
        val punctuationMultiplier = when (cleaned.last()) {
            '.', '!', '?', '؟', '؛' -> 1.85
            ',', '،', ':', ';' -> 1.35
            else -> 1.0
        }
        val durationMs = (baseMsPerWord * lengthMultiplier * punctuationMultiplier)
            .roundToLong()
            .coerceAtLeast(45L)

        return OrpWordToken(
            rawWord = cleaned,
            prefixSegment = prefix,
            focalGlyph = focal,
            suffixSegment = suffix,
            focalLogicalIndex = logicalFocalIdx,
            isRtlScript = rtl,
            recommendedDurationMs = durationMs
        )
    }

    /**
     * Tokenizes a bilingual passage into an RSVP sequence of ORP-anchored word tokens.
     */
    fun tokenizeForRsvp(passage: String, targetWpm: Int): List<OrpWordToken> {
        return passage
            .trim()
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
            .map { computeOrpToken(it, targetWpm) }
    }

    /**
     * Counts lexical words accurately across Persian (preserving ZWNJ compounds as unified lexical tokens)
     * and English.
     */
    fun countWords(passage: String): Int {
        val trimmed = passage.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("""\s+""")).count { it.isNotBlank() }
    }

    /**
     * Computes Flesch-Kincaid Grade Level (EN) or calibrated Persian Readability Complexity (FA)
     * on a unified [1.0 .. 18.0] academic scale.
     */
    fun computeReadabilityGrade(passage: String, language: AppLanguage): Double {
        val words = passage.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return 1.0
        val sentences = passage.split(Regex("""[.!؟?;؛]+""")).count { it.isNotBlank() }.coerceAtLeast(1)
        val wordsPerSentence = words.size.toDouble() / sentences.toDouble()

        return when (language) {
            AppLanguage.EN -> {
                val syllables = words.sumOf { estimateEnglishSyllables(it) }
                val syllablesPerWord = syllables.toDouble() / words.size.toDouble()
                val fkGrade = 0.39 * wordsPerSentence + 11.8 * syllablesPerWord - 15.59
                fkGrade.coerceIn(1.0, 18.0)
            }
            AppLanguage.FA -> {
                val avgCharsPerWord = words.sumOf { w ->
                    w.count { it != PersianOrthographyNormalizer.ZWNJ && it.isLetter() }
                }.toDouble() / words.size.toDouble()
                val zwnjCompoundDensity = words.count { it.contains(PersianOrthographyNormalizer.ZWNJ) }
                    .toDouble() / words.size.toDouble()
                val persianGrade = 0.34 * wordsPerSentence + 1.65 * avgCharsPerWord + 6.5 * zwnjCompoundDensity - 2.2
                persianGrade.coerceIn(1.0, 18.0)
            }
        }
    }

    private fun estimateEnglishSyllables(rawWord: String): Int {
        val clean = rawWord.lowercase().filter { it in 'a'..'z' }
        if (clean.length <= 3) return 1
        val vowels = "aeiouy"
        var count = 0
        var prevVowel = false
        for (ch in clean) {
            val isV = ch in vowels
            if (isV && !prevVowel) count++
            prevVowel = isV
        }
        if (clean.endsWith("e") && !clean.endsWith("le") && count > 1) {
            count--
        }
        return count.coerceAtLeast(1)
    }

    /**
     * Computes Effective Reading Rate (ERR = WPM * ComprehensionAccuracy) and enforces the
     * mandatory Anti-Gaming Skimming Guardrail (<60% comprehension = SKIMMING_INVALID).
     */
    fun evaluateReadingSession(
        passage: String,
        language: AppLanguage,
        readingDurationMs: Double,
        questionsTotal: Int,
        questionsCorrect: Int,
        recallKeywordsExpected: List<String> = emptyList(),
        recallUserResponse: String = ""
    ): ReadingTelemetrySummary {
        val wordCount = countWords(passage)
        val safeMinutes = max(readingDurationMs / 60_000.0, 1.0 / 300.0)
        val rawWpm = wordCount.toDouble() / safeMinutes

        val compAcc = if (questionsTotal > 0) {
            (questionsCorrect.toDouble() / questionsTotal.toDouble()).coerceIn(0.0, 1.0)
        } else {
            0.0
        }

        val recallAcc = if (recallKeywordsExpected.isEmpty()) {
            compAcc
        } else {
            val normResponse = PersianOrthographyNormalizer.normalizeText(recallUserResponse.lowercase())
            val matched = recallKeywordsExpected.count { kw ->
                normResponse.contains(PersianOrthographyNormalizer.normalizeText(kw.lowercase()))
            }
            (matched.toDouble() / recallKeywordsExpected.size.toDouble()).coerceIn(0.0, 1.0)
        }

        val effectiveReadingRate = rawWpm * compAcc
        val readability = computeReadabilityGrade(passage, language)

        val validity = when {
            compAcc < MIN_VALID_COMPREHENSION_RATIO -> ReadingValidityStatus.SKIMMING_INVALID
            compAcc >= MASTERY_COMPREHENSION_RATIO -> ReadingValidityStatus.VALID_MASTERY
            else -> ReadingValidityStatus.VALID_MODERATE
        }

        val feedback = when (validity) {
            ReadingValidityStatus.SKIMMING_INVALID -> BilingualText(
                fa = "هشدار مرور سطحی (نامعتبر): درک مطلب زیر ۶۰٪ است. طبق پژوهش Rayner و همکاران (۲۰۱۶)، سرعت بالا بدون رمزگذاری معنایی رکورد معتبر محسوب نمی‌شود.",
                en = "Skimming / Invalid Trial: Comprehension fell below 60%. Per Rayner et al. (2016), high WPM without semantic encoding is flagged invalid and barred from personal records."
            )
            ReadingValidityStatus.VALID_MODERATE -> BilingualText(
                fa = "نرخ مطالعه موثر معتبر با درک قابل‌قبول. تثبیت مکث‌های استنباطی پیش از افزایش سرعت توصیه می‌شود.",
                en = "Valid Effective Reading Rate with moderate comprehension. Stabilize inferential accuracy before escalating WPM."
            )
            ReadingValidityStatus.VALID_MASTERY -> BilingualText(
                fa = "تسلط کامل واژگانی-معنایی: تعادل بهینه میان سرعت حرکت چشم و درک عمیق برقرار است.",
                en = "Full Lexical-Semantic Mastery: Optimal equilibrium achieved between oculomotor pace and deep comprehension."
            )
        }

        return ReadingTelemetrySummary(
            wordCount = wordCount,
            readingDurationMs = readingDurationMs,
            rawWpm = rawWpm,
            questionsTotal = questionsTotal,
            questionsCorrect = questionsCorrect,
            comprehensionAccuracy = compAcc,
            recallAccuracy = recallAcc,
            effectiveReadingRate = effectiveReadingRate,
            validityStatus = validity,
            isPersonalRecordEligible = validity != ReadingValidityStatus.SKIMMING_INVALID,
            readabilityScore = readability,
            diagnosticFeedback = feedback
        )
    }
}
