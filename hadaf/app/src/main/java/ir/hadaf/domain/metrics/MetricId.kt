package ir.hadaf.domain.metrics

/**
 * The closed list of metrics that HADAF can produce.
 *
 * Adding a constant here is a database-compatible change only if the new metric is also written
 * to `SessionMetric` as a string id. Removing or renaming a constant breaks stored history, so
 * the id strings are part of the on-disk contract.
 */
enum class MetricId(val id: String) {
    // Shared
    ACCURACY("accuracy"),
    MEDIAN_RESPONSE_TIME("median_rt"),
    RESPONSE_TIME_CONSISTENCY("rt_consistency"),
    VALID_TRIALS("valid_trials"),
    EXCLUDED_TRIALS("excluded_trials"),
    SESSION_DURATION("session_duration"),
    DIFFICULTY_LEVEL("difficulty_level"),

    // VISION
    D_PRIME("d_prime"),
    CRITERION("criterion"),
    MISSED_TARGETS("missed_targets"),
    FALSE_ALARMS("false_alarms"),
    SEARCH_SLOPE("search_slope"),

    // TYPE
    GROSS_WPM("gross_wpm"),
    NET_WPM("net_wpm"),
    CHARACTERS_PER_MINUTE("cpm"),
    CHARACTER_ACCURACY("char_accuracy"),
    CORRECT_CHARACTERS("correct_chars"),
    INCORRECT_CHARACTERS("incorrect_chars"),
    CORRECTED_ERRORS("corrected_errors"),
    UNCORRECTED_ERRORS("uncorrected_errors"),
    RHYTHM_CONSISTENCY("rhythm_consistency"),

    // READ
    READING_SPEED_WPM("reading_wpm"),
    COMPREHENSION_ACCURACY("comprehension_accuracy"),
    RECALL_ACCURACY("recall_accuracy"),
    ALIGNED_READING_INDEX("aligned_reading_index"),

    // BRAIN
    SWITCH_COST("switch_cost"),
    FLANKER_COST("flanker_cost"),
    WORKING_MEMORY_SPAN("wm_span"),
    CALCULATION_ACCURACY("calculation_accuracy"),
    SEQUENCE_LENGTH("sequence_length"),
    ;

    companion object {
        fun fromId(id: String): MetricId? = entries.firstOrNull { it.id == id }
    }
}
