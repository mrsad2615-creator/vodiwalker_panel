package ir.hadaf.labs.read

import ir.hadaf.core.metrics.DescriptiveStats
import ir.hadaf.core.text.TextNormalizer
import ir.hadaf.core.text.WordCount

/**
 * The complete reading result of one session.
 *
 * [alignedReadingIndex] exists so that no screen can show speed as progress while comprehension
 * falls. It is a derived index and it is labelled as such; it is not a validated psychometric
 * score.
 */
data class ReadingResult(
    val readingMillis: Long,
    val words: Int,
    val speedWpm: Double,
    val comprehensionCorrect: Int,
    val comprehensionTotal: Int,
    val comprehensionPercent: Double,
    val recallMatched: Int?,
    val recallTotal: Int?,
    val recallPercent: Double?,
    val alignedReadingIndex: Double,
    val skimmed: Boolean,
) {
    /** True when the user read fast enough to look like reading but scored at chance. */
    val speedWithoutComprehension: Boolean
        get() = comprehensionTotal > 0 && comprehensionPercent < 50.0
}

/**
 * Reading measurement.
 *
 * Rules that the implementation enforces:
 *  1. Reading speed uses the time from the first visible frame to the moment the text is hidden.
 *     Time spent on questions is not reading time.
 *  2. Comprehension is scored from the recorded answers, never from a single "did you understand"
 *     self-report.
 *  3. A session where comprehension falls below 50 percent is marked [ReadingResult.skimmed], and
 *     the results screen shows the aligned index, not the speed, as the headline number.
 *  4. Words are counted as whitespace-delimited tokens after content normalization, which is the
 *     same rule as the typing laboratory. Persian has fewer tokens per character than English, so
 *     the two languages are never compared.
 */
object ReadingSession {

    fun analyze(
        content: ReadingContent,
        language: String,
        readingMillis: Long,
        answers: List<Int>,
        recallText: String?,
    ): ReadingResult {
        val body = content.body(language)
        val words = WordCount.tokens(body)
        val minutes = (readingMillis.toDouble() / 60_000.0).coerceAtLeast(1.0 / 6000.0)
        val speed = words / minutes

        val correct = answers.indices.count { index ->
            val question = content.questions.getOrNull(index) ?: return@count false
            answers[index] == question.correctIndex
        }
        val total = content.questions.size
        val comprehension = if (total == 0) 0.0 else correct.toDouble() / total * 100.0

        val recall = if (recallText.isNullOrBlank()) null else scoreRecall(content, recallText)
        val recallPercent = recall?.let {
            if (content.keyPoints.isEmpty()) null
            else it.toDouble() / content.keyPoints.size * 100.0
        }

        val aligned = speed * (comprehension / 100.0)

        return ReadingResult(
            readingMillis = readingMillis,
            words = words,
            speedWpm = DescriptiveStats.round(speed, 1),
            comprehensionCorrect = correct,
            comprehensionTotal = total,
            comprehensionPercent = DescriptiveStats.round(comprehension, 1),
            recallMatched = recall,
            recallTotal = if (recall == null) null else content.keyPoints.size,
            recallPercent = recallPercent?.let { DescriptiveStats.round(it, 1) },
            alignedReadingIndex = DescriptiveStats.round(aligned, 1),
            skimmed = comprehension < 50.0,
        )
    }

    /**
     * Counts the key ideas that appear in [recallText].
     *
     * A key point counts when at least one of its accepted keywords is present after content
     * normalization. This measures whether the idea was mentioned. It does not measure how well it
     * was expressed, and HADAF says so on the results screen.
     */
    fun scoreRecall(content: ReadingContent, recallText: String): Int {
        val normalized = TextNormalizer.normalize(recallText, TextNormalizer.Mode.ContentIndex)
        if (normalized.isEmpty()) return 0
        return content.keyPoints.count { point ->
            point.acceptedKeywords.any { keyword ->
                val needle = TextNormalizer.normalize(keyword, TextNormalizer.Mode.ContentIndex)
                needle.isNotEmpty() && normalized.contains(needle)
            }
        }
    }
}

/**
 * The visible-word schedule of a rapid serial visual presentation.
 *
 * The controller is pure: it returns the index of the word group that must be visible at a given
 * elapsed time. The user interface only renders it. That split keeps the presentation timing
 * independent of animation, and makes the schedule testable without a device.
 */
class RsvpController(
    private val groups: List<List<String>>,
    private val wordsPerMinute: Int,
) {
    init {
        require(groups.isNotEmpty()) { "an RSVP text needs at least one group" }
        require(wordsPerMinute in 100..1200) { "wordsPerMinute should be in 100..1200" }
    }

    private val millisPerGroup: Long =
        (60_000.0 / wordsPerMinute.toDouble() * maxOf(1, groups.first().size)).toLong()

    val totalGroups: Int get() = groups.size

    /** The total presentation time in milliseconds. */
    val totalMillis: Long get() = millisPerGroup * groups.size

    fun groupAt(elapsedMillis: Long): Int {
        if (elapsedMillis < 0L) return 0
        val index = (elapsedMillis / millisPerGroup).toInt()
        return index.coerceIn(0, groups.lastIndex)
    }

    fun isFinished(elapsedMillis: Long): Boolean = elapsedMillis >= totalMillis

    /** The reading speed that the schedule represents, for the results screen. */
    fun effectiveWordsPerMinute(): Double {
        val totalWords = groups.sumOf { it.size }
        val minutes = totalMillis / 60_000.0
        return if (minutes <= 0.0) 0.0 else totalWords / minutes
    }

    companion object {
        /**
         * Splits a text into display groups.
         *
         * A group is a fixed number of words. One word per group is the classic RSVP and is the
         * hardest to read; three words per group is closer to a normal eye-movement span of
         * reading. HADAF uses the smaller of three words and the requested size.
         */
        fun groups(text: String, wordsPerGroup: Int = 3): List<List<String>> {
            require(wordsPerGroup in 1..6) { "wordsPerGroup must be in 1..6" }
            val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.isEmpty()) return emptyList()
            return words.chunked(wordsPerGroup)
        }
    }
}
