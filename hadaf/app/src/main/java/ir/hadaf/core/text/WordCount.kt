package ir.hadaf.core.text

/**
 * Word counting for the typing and reading laboratories.
 *
 * The definition matters because every words-per-minute value depends on it. HADAF uses the
 * "standard word" convention: one word is five characters, and the total is divided by five.
 * A Persian token that contains a zero-width non-joiner counts as one word.
 */
object WordCount {

    /** The number of characters that HADAF treats as one word. */
    const val CHARS_PER_WORD: Double = 5.0

    /**
     * Counts tokens separated by white space after content normalization.
     * A token of one letter is still a word: Persian has single-letter words such as «و».
     */
    fun tokens(text: String): Int {
        // TypingComparison keeps the zero-width non-joiner, so «می‌روم» counts as one word and not
        // as two. Splitting on the half space would inflate every word count in Persian.
        val normalized = TextNormalizer.normalize(text, TextNormalizer.Mode.TypingComparison)
        if (normalized.isEmpty()) return 0
        return normalized.split(' ').count { it.isNotEmpty() }
    }

    /**
     * Returns the standard-word count of [text]. This is not a linguistic word count.
     * It is the unit that [ir.hadaf.domain.metrics.TypingMetrics] uses for gross speed.
     */
    fun standardWords(text: String): Double =
        TextNormalizer.normalize(text, TextNormalizer.Mode.TypingComparison).length / CHARS_PER_WORD
}
