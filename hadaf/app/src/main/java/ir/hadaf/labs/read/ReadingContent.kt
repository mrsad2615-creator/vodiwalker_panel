package ir.hadaf.labs.read

/**
 * A comprehension question attached to a reading text.
 *
 * Exactly one option is correct. The [explanationEn] field is shown after the answer, because a
 * question that the user gets wrong teaches nothing without feedback.
 */
data class ReadingQuestion(
    val promptEn: String,
    val promptFa: String,
    val optionsEn: List<String>,
    val optionsFa: List<String>,
    /** Index of the correct option. */
    val correctIndex: Int,
    val explanationEn: String,
    val explanationFa: String,
) {
    init {
        require(correctIndex in optionsEn.indices) { "correctIndex must point at an option" }
        require(optionsEn.size == optionsFa.size) { "both languages need the same option count" }
        require(optionsEn.size >= 2) { "a question needs at least two options" }
    }
}

/**
 * A reading text with its questions and the key ideas used for recall scoring.
 *
 * Licensing: every text in the bundled library is either an original text written for HADAF or a
 * public-domain work. The [source] field records which, and the Scientific Library shows it. Do not
 * add a text whose licence forbids redistribution.
 */
data class ReadingContent(
    val id: String,
    val language: String,
    val titleEn: String,
    val titleFa: String,
    val bodyEn: String,
    val bodyFa: String,
    val questions: List<ReadingQuestion>,
    /** Key ideas for recall scoring. Each entry is a set of accepted keywords. */
    val keyPoints: List<KeyPoint>,
    /** 1 (easy) to 5 (difficult). Set by the author, not by the user. */
    val difficulty: Int,
    val wordCountEn: Int,
    val wordCountFa: Int,
    val sourceEn: String,
    val sourceFa: String,
) {
    init {
        require(difficulty in 1..5) { "difficulty must be in 1..5" }
        require(questions.isNotEmpty()) { "a reading text needs at least one question" }
        require(language == "en" || language == "fa") { "language must be en or fa" }
    }

    fun body(language: String): String = if (language == "fa") bodyFa else bodyEn

    fun title(language: String): String = if (language == "fa") titleFa else titleEn
}

/**
 * One key idea of a text, with accepted keywords.
 *
 * Recall is scored by keyword presence after content normalization. The rule is stated to the user:
 * "HADAF checks whether you mentioned the idea, not how you wrote it."
 */
data class KeyPoint(
    val id: String,
    val ideaEn: String,
    val ideaFa: String,
    val acceptedKeywords: Set<String>,
)
