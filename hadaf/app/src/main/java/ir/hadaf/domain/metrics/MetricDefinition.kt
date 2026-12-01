package ir.hadaf.domain.metrics

import ir.hadaf.domain.model.EvidenceLevel

/** The unit of a metric. Every metric states its unit, so a number is never shown bare. */
enum class MetricUnit(val symbol: String, val symbolFa: String) {
    MILLISECOND("ms", "میلی‌ثانیه"),
    SECOND("s", "ثانیه"),
    PERCENT("%", "٪"),
    COUNT("n", "تعداد"),
    WORDS_PER_MINUTE("wpm", "واژه/دقیقه"),
    CHARACTERS_PER_MINUTE("cpm", "نویسه/دقیقه"),
    STANDARD_UNIT("", ""),
    RATIO("", ""),
    MILLISECOND_STD("ms", "میلی‌ثانیه"),
}

/** How a metric reacts to a larger value. Used for chart direction and record detection. */
enum class MetricDirection {
    /** Larger is better, for example accuracy. */
    HIGHER_IS_BETTER,

    /** Smaller is better, for example median response time. */
    LOWER_IS_BETTER,

    /** Neither direction is "better". HADAF never ranks these values as progress. */
    NEUTRAL,
}

/**
 * The complete public definition of one metric.
 *
 * The product rule is strict: if a metric has no definition here, no screen may display it.
 * Each field maps to a requirement in docs/MEASUREMENT_SPECIFICATION.md:
 * definition, unit, calculation, data source, minimum valid sample, and limitations.
 */
data class MetricDefinition(
    val id: MetricId,
    val definitionEn: String,
    val definitionFa: String,
    val unit: MetricUnit,
    val direction: MetricDirection,
    val calculation: String,
    val dataSource: String,
    val minimumValidSamples: Int,
    val limitationsEn: String,
    val evidenceLevel: EvidenceLevel,
)
