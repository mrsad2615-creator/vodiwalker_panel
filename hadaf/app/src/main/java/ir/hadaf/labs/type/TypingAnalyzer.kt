package ir.hadaf.labs.type

import ir.hadaf.core.metrics.DescriptiveStats
import ir.hadaf.core.text.TextNormalizer
import ir.hadaf.core.text.WordCount

/**
 * The complete typing result of one session.
 *
 * Every field is derived from [TypingSubmission] and the target text. Nothing here is estimated,
 * and every value has an entry in
 * [ir.hadaf.domain.metrics.MetricRegistry].
 */
data class TypingResult(
    val targetCharacters: Int,
    val typedCharacters: Int,
    val correctCharacters: Int,
    val incorrectCharacters: Int,
    val uncorrectedErrors: Int,
    val correctedErrors: Int,
    val grossWpm: Double,
    val netWpm: Double,
    val charactersPerMinute: Double,
    val accuracyPercent: Double,
    val activeMillis: Long,
    val rhythmConsistencyPercent: Double?,
    val completionRatio: Double,
) {
    /** True when the user typed every character of the target. */
    val isComplete: Boolean get() = completionRatio >= 0.99
}

/**
 * Turns a keystroke stream into the typing metrics.
 *
 * Formulas, exactly as implemented:
 *
 *   gross_wpm   = (typed_characters / 5) / (active_minutes)
 *   net_wpm     = (correct_characters / 5) / (active_minutes)
 *   cpm         = typed_characters / active_minutes
 *   accuracy    = correct_characters / target_characters * 100
 *   rhythm      = coefficient of variation of inter-keystroke intervals, in percent
 *
 * "Characters" always means normalized characters, so a Persian letter typed with the Arabic
 * codepoint is not counted as an error. See docs/MEASUREMENT_SPECIFICATION.md.
 *
 * The analyzer is a pure function. It has no Android dependency and is covered by
 * TypingAnalyzerTest with Persian and English fixtures.
 */
object TypingAnalyzer {

    /** The minimum number of keystrokes that makes a rhythm value meaningful. */
    const val MIN_KEYSTROKES_FOR_RHYTHM = 30

    fun analyze(
        target: String,
        submission: TypingSubmission,
    ): TypingResult {
        val normalizedTarget = TextNormalizer.normalize(target, TextNormalizer.Mode.TypingComparison)
        val normalizedTyped = TextNormalizer.normalize(
            submission.typedText, TextNormalizer.Mode.TypingComparison,
        )

        val summary = TextAlignment.summarize(target = normalizedTarget, typed = normalizedTyped)
        val activeMinutes = submission.effectiveMicros.toDouble() / 60_000_000.0
        val safeMinutes = if (activeMinutes < 1.0 / 60.0) 1.0 / 60.0 else activeMinutes

        val typedCount = normalizedTyped.length
        val gross = (typedCount / WordCount.CHARS_PER_WORD) / safeMinutes
        val net = (summary.correctCharacters / WordCount.CHARS_PER_WORD) / safeMinutes
        val cpm = typedCount / safeMinutes
        val accuracy = if (normalizedTarget.isEmpty()) {
            0.0
        } else {
            summary.correctCharacters.toDouble() / normalizedTarget.length * 100.0
        }

        val completion = if (normalizedTarget.isEmpty()) {
            0.0
        } else {
            (typedCount.toDouble() / normalizedTarget.length).coerceIn(0.0, 1.0)
        }

        return TypingResult(
            targetCharacters = normalizedTarget.length,
            typedCharacters = typedCount,
            correctCharacters = summary.correctCharacters,
            incorrectCharacters = summary.incorrectCharacters,
            uncorrectedErrors = summary.distance,
            correctedErrors = countCorrectedErrors(submission.keystrokes),
            grossWpm = DescriptiveStats.round(gross, 1),
            netWpm = DescriptiveStats.round(net, 1),
            charactersPerMinute = DescriptiveStats.round(cpm, 1),
            accuracyPercent = DescriptiveStats.round(accuracy, 1),
            activeMillis = submission.effectiveMicros / 1000L,
            rhythmConsistencyPercent = rhythmConsistency(submission.keystrokes),
            completionRatio = DescriptiveStats.round(completion, 3),
        )
    }

    /**
     * Counts a corrected error when a deletion follows an insertion within the same word.
     *
     * A deletion at a word boundary is usually a change of mind, not a corrected mistake, so it is
     * not counted. The rule is deliberately conservative: HADAF would rather under-count user
     * errors than report errors the user did not make.
     */
    fun countCorrectedErrors(keystrokes: List<Keystroke>): Int {
        var corrected = 0
        var insertedSinceBoundary = 0
        for (keystroke in keystrokes) {
            when {
                keystroke.isDeletion -> {
                    if (insertedSinceBoundary > 0) {
                        corrected += 1
                        insertedSinceBoundary -= 1
                    }
                }

                keystroke.char == ' ' -> insertedSinceBoundary = 0

                else -> insertedSinceBoundary += 1
            }
        }
        return corrected
    }

    /**
     * Returns the coefficient of variation of the inter-keystroke interval.
     *
     * The interval that contains a space is excluded, because a word boundary creates a natural
     * pause that is not a rhythm defect. A value of null means "not enough keystrokes", and the
     * results screen then hides the row instead of showing a zero.
     */
    fun rhythmConsistency(keystrokes: List<Keystroke>): Double? {
        val intervals = mutableListOf<Double>()
        var previousMicros: Long? = null
        var previousChar: Char? = null
        for (keystroke in keystrokes) {
            val previous = previousMicros
            if (previous != null && previousChar != ' ' && keystroke.char != ' ') {
                val delta = (keystroke.atMicros - previous) / 1000.0
                if (delta > 0.0) intervals += delta
            }
            previousMicros = keystroke.atMicros
            previousChar = keystroke.char
        }
        if (intervals.size < MIN_KEYSTROKES_FOR_RHYTHM) return null
        // Trim the extreme tail once: one long think-pause would otherwise dominate the value.
        // The trimming is reported in the methodology, because a trimmed value is not the raw cv.
        val trimmed = DescriptiveStats.excludingOutliers(intervals, threshold = 3.5)
        val cv = DescriptiveStats.coefficientOfVariationPercent(trimmed) ?: return null
        return DescriptiveStats.round(cv, 1)
    }
}
