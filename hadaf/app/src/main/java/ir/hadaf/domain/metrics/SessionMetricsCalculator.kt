package ir.hadaf.domain.metrics

import ir.hadaf.core.metrics.DescriptiveStats
import ir.hadaf.core.metrics.Regression
import ir.hadaf.core.metrics.SignalDetection
import ir.hadaf.core.text.WordCount
import ir.hadaf.exercise.runtime.SessionRun
import ir.hadaf.exercise.runtime.TrialEventRecord
import ir.hadaf.exercise.runtime.TrialOutcome

/**
 * One computed metric with the sample count that produced it.
 *
 * The sample count travels with the value, because a median of three trials and a median of thirty
 * trials are not the same number. The results screen hides a metric when the count is below the
 * minimum in [MetricRegistry].
 */
data class ComputedMetric(
    val id: MetricId,
    val value: Double,
    val sampleCount: Int,
    val unit: MetricUnit,
) {
    val isReportable: Boolean
        get() = sampleCount >= MetricRegistry.definition(id).minimumValidSamples
}

/**
 * Turns raw trial events into the metric list of one session.
 *
 * This is the only place where a session becomes numbers. Every formula here is documented in
 * docs/MEASUREMENT_SPECIFICATION.md and every value is reproducible from the stored raw events.
 *
 * The calculator never divides by zero and never returns NaN: a metric that cannot be computed is
 * absent from the list, and the screen then shows "not enough data" instead of a fake zero.
 */
object SessionMetricsCalculator {

    fun calculate(run: SessionRun): List<ComputedMetric> {
        val valid = run.validEvents
        val metrics = mutableListOf<ComputedMetric>()

        metrics += sharedMetrics(run, valid)

        when (run.laboratory) {
            ir.hadaf.domain.model.Laboratory.VISION -> metrics += visionMetrics(valid, run)
            ir.hadaf.domain.model.Laboratory.TYPE -> metrics += typingMetrics(run)
            ir.hadaf.domain.model.Laboratory.READ -> metrics += readingMetrics(run)
            ir.hadaf.domain.model.Laboratory.BRAIN -> metrics += brainMetrics(valid)
        }

        // Every metric must carry a definition. A missing definition is a programming defect, and
        // the check makes it fail in tests instead of on a user's screen.
        metrics.forEach { MetricRegistry.definition(it.id) }
        return metrics
    }

    private fun sharedMetrics(run: SessionRun, valid: List<TrialEventRecord>): List<ComputedMetric> {
        val out = mutableListOf<ComputedMetric>()
        val scored = valid.filter { it.outcome.isScored }

        if (scored.isNotEmpty()) {
            val correct = scored.count { it.outcome.isCorrect }
            val accuracy = correct.toDouble() / scored.size * 100.0
            out += ComputedMetric(
                MetricId.ACCURACY, DescriptiveStats.round(accuracy, 1), scored.size, MetricUnit.PERCENT,
            )
        }

        val latencies = scored.filter { it.outcome.isCorrect }.map { it.latencyMillis.toDouble() }
        val median = DescriptiveStats.median(latencies)
        if (median != null) {
            out += ComputedMetric(
                MetricId.MEDIAN_RESPONSE_TIME, DescriptiveStats.round(median, 0), latencies.size,
                MetricUnit.MILLISECOND,
            )
        }

        DescriptiveStats.coefficientOfVariationPercent(latencies)?.let { cv ->
            out += ComputedMetric(
                MetricId.RESPONSE_TIME_CONSISTENCY, DescriptiveStats.round(cv, 1), latencies.size,
                MetricUnit.PERCENT,
            )
        }

        out += ComputedMetric(
            MetricId.VALID_TRIALS, valid.size.toDouble(), valid.size, MetricUnit.COUNT,
        )
        out += ComputedMetric(
            MetricId.EXCLUDED_TRIALS, run.excludedEvents.size.toDouble(), run.events.size,
            MetricUnit.COUNT,
        )
        out += ComputedMetric(
            MetricId.SESSION_DURATION, DescriptiveStats.round(run.activeDurationMillis / 1000.0, 1),
            run.events.size, MetricUnit.SECOND,
        )
        out += ComputedMetric(
            MetricId.DIFFICULTY_LEVEL, run.difficulty.toDouble(), run.events.size,
            MetricUnit.STANDARD_UNIT,
        )
        return out
    }

    private fun visionMetrics(
        valid: List<TrialEventRecord>,
        run: SessionRun,
    ): List<ComputedMetric> {
        val out = mutableListOf<ComputedMetric>()
        if (run.supportsSignalDetection) {
            val hits = valid.count { it.outcome == TrialOutcome.HIT }
            val misses = valid.count { it.outcome == TrialOutcome.MISS }
            val falseAlarms = valid.count { it.outcome == TrialOutcome.FALSE_ALARM }
            val correctRejections = valid.count { it.outcome == TrialOutcome.CORRECT_REJECTION }
            val sensitivity = SignalDetection.compute(hits, misses, falseAlarms, correctRejections)
            if (sensitivity != null) {
                val samples = hits + misses + falseAlarms + correctRejections
                out += ComputedMetric(
                    MetricId.D_PRIME, DescriptiveStats.round(sensitivity.dPrime, 2), samples,
                    MetricUnit.STANDARD_UNIT,
                )
                out += ComputedMetric(
                    MetricId.CRITERION, DescriptiveStats.round(sensitivity.criterion, 2), samples,
                    MetricUnit.STANDARD_UNIT,
                )
            }
            out += ComputedMetric(
                MetricId.MISSED_TARGETS, misses.toDouble(), hits + misses, MetricUnit.COUNT,
            )
            out += ComputedMetric(
                MetricId.FALSE_ALARMS, falseAlarms.toDouble(), falseAlarms + correctRejections,
                MetricUnit.COUNT,
            )
        }

        // Search slope: response time against set size, correct trials only.
        val withSetSize = valid.filter { it.setSize != null && it.outcome.isCorrect }
        if (withSetSize.size >= 24) {
            val xs = withSetSize.map { it.setSize!!.toDouble() }
            val ys = withSetSize.map { it.latencyMillis.toDouble() }
            val fit = Regression.fit(xs, ys)
            if (fit != null && fit.isUsable) {
                out += ComputedMetric(
                    MetricId.SEARCH_SLOPE, DescriptiveStats.round(fit.slope, 1), withSetSize.size,
                    MetricUnit.MILLISECOND,
                )
            }
        }
        return out
    }

    /**
     * The typing laboratory computes its metrics from the keystroke stream, not from trial events.
     * [run] therefore carries a synthetic single event whose payload holds the serialized typing
     * result, written by TypingSessionRepository. If the payload is absent, no typing metric is
     * produced: the screen shows "not enough data" rather than a wrong number.
     */
    private fun typingMetrics(run: SessionRun): List<ComputedMetric> {
        val payload = run.events.firstOrNull()?.payload ?: return emptyList()
        val values = TypingPayloadParser.parse(payload) ?: return emptyList()
        val samples = values.typedCharacters
        return listOf(
            ComputedMetric(MetricId.GROSS_WPM, values.grossWpm, samples, MetricUnit.WORDS_PER_MINUTE),
            ComputedMetric(MetricId.NET_WPM, values.netWpm, samples, MetricUnit.WORDS_PER_MINUTE),
            ComputedMetric(
                MetricId.CHARACTERS_PER_MINUTE, values.charactersPerMinute, samples,
                MetricUnit.CHARACTERS_PER_MINUTE,
            ),
            ComputedMetric(
                MetricId.CHARACTER_ACCURACY, values.accuracyPercent, samples, MetricUnit.PERCENT,
            ),
            ComputedMetric(
                MetricId.CORRECT_CHARACTERS, values.correctCharacters.toDouble(), samples,
                MetricUnit.COUNT,
            ),
            ComputedMetric(
                MetricId.INCORRECT_CHARACTERS, values.incorrectCharacters.toDouble(), samples,
                MetricUnit.COUNT,
            ),
            ComputedMetric(
                MetricId.CORRECTED_ERRORS, values.correctedErrors.toDouble(), samples, MetricUnit.COUNT,
            ),
            ComputedMetric(
                MetricId.UNCORRECTED_ERRORS, values.uncorrectedErrors.toDouble(), samples,
                MetricUnit.COUNT,
            ),
        ).let { list ->
            val rhythm = values.rhythmConsistencyPercent
            if (rhythm == null) list else list + ComputedMetric(
                MetricId.RHYTHM_CONSISTENCY, rhythm, samples, MetricUnit.PERCENT,
            )
        }
    }

    private fun readingMetrics(run: SessionRun): List<ComputedMetric> {
        val payload = run.events.firstOrNull()?.payload ?: return emptyList()
        val values = ReadingPayloadParser.parse(payload) ?: return emptyList()
        val out = mutableListOf(
            ComputedMetric(
                MetricId.READING_SPEED_WPM, values.speedWpm, values.words, MetricUnit.WORDS_PER_MINUTE,
            ),
            ComputedMetric(
                MetricId.COMPREHENSION_ACCURACY, values.comprehensionPercent,
                values.comprehensionTotal, MetricUnit.PERCENT,
            ),
            ComputedMetric(
                MetricId.ALIGNED_READING_INDEX, values.alignedReadingIndex, values.words,
                MetricUnit.STANDARD_UNIT,
            ),
        )
        values.recallPercent?.let { percent ->
            out += ComputedMetric(
                MetricId.RECALL_ACCURACY, percent, values.recallTotal ?: 0, MetricUnit.PERCENT,
            )
        }
        return out
    }

    private fun brainMetrics(valid: List<TrialEventRecord>): List<ComputedMetric> {
        val out = mutableListOf<ComputedMetric>()
        val scored = valid.filter { it.outcome.isScored }

        // Switch cost and flanker cost are both "extra time in the harder condition", measured the
        // same way but reported separately so that two different abilities are not merged.
        val switchCondition = scored.filter { it.condition == "switch" || it.condition == "repeat" }
        if (switchCondition.size >= 20) {
            val switchTimes = switchCondition
                .filter { it.condition == "switch" && it.outcome.isCorrect }
                .map { it.latencyMillis.toDouble() }
            val repeatTimes = switchCondition
                .filter { it.condition == "repeat" && it.outcome.isCorrect }
                .map { it.latencyMillis.toDouble() }
            val switchMedian = DescriptiveStats.median(switchTimes)
            val repeatMedian = DescriptiveStats.median(repeatTimes)
            if (switchMedian != null && repeatMedian != null) {
                out += ComputedMetric(
                    MetricId.SWITCH_COST, DescriptiveStats.round(switchMedian - repeatMedian, 0),
                    switchTimes.size + repeatTimes.size, MetricUnit.MILLISECOND,
                )
            }
        }

        val flankerCondition = scored.filter {
            it.condition == "congruent" || it.condition == "incongruent"
        }
        if (flankerCondition.size >= 16) {
            val incongruent = flankerCondition
                .filter { it.condition == "incongruent" && it.outcome.isCorrect }
                .map { it.latencyMillis.toDouble() }
            val congruent = flankerCondition
                .filter { it.condition == "congruent" && it.outcome.isCorrect }
                .map { it.latencyMillis.toDouble() }
            val incongruentMedian = DescriptiveStats.median(incongruent)
            val congruentMedian = DescriptiveStats.median(congruent)
            if (incongruentMedian != null && congruentMedian != null) {
                out += ComputedMetric(
                    MetricId.FLANKER_COST,
                    DescriptiveStats.round(incongruentMedian - congruentMedian, 0),
                    incongruent.size + congruent.size, MetricUnit.MILLISECOND,
                )
            }
        }

        // Working-memory span: the longest correctly reproduced sequence of the session.
        val spanLengths = scored
            .filter { it.condition.startsWith("span_") && it.outcome.isCorrect }
            .mapNotNull { it.condition.removePrefix("span_").toIntOrNull() }
        if (spanLengths.isNotEmpty()) {
            out += ComputedMetric(
                MetricId.WORKING_MEMORY_SPAN, spanLengths.max().toDouble(), spanLengths.size,
                MetricUnit.COUNT,
            )
            out += ComputedMetric(
                MetricId.SEQUENCE_LENGTH, spanLengths.max().toDouble(), spanLengths.size,
                MetricUnit.COUNT,
            )
        }

        val arithmetic = scored.filter {
            it.condition == "add_subtract" || it.condition == "multiply"
        }
        if (arithmetic.isNotEmpty()) {
            val correct = arithmetic.count { it.outcome.isCorrect }
            out += ComputedMetric(
                MetricId.CALCULATION_ACCURACY,
                DescriptiveStats.round(correct.toDouble() / arithmetic.size * 100.0, 1),
                arithmetic.size, MetricUnit.PERCENT,
            )
        }
        return out
    }
}

/**
 * The typing payload is written as a compact key=value string so that the raw event stays readable
 * in a database dump. It is not JSON, because the raw event table is written on the main thread and
 * a JSON encoder costs more than a string join.
 */
internal object TypingPayloadParser {

    data class Values(
        val typedCharacters: Int,
        val correctCharacters: Int,
        val incorrectCharacters: Int,
        val uncorrectedErrors: Int,
        val correctedErrors: Int,
        val grossWpm: Double,
        val netWpm: Double,
        val charactersPerMinute: Double,
        val accuracyPercent: Double,
        val rhythmConsistencyPercent: Double?,
    )

    fun encode(
        typedCharacters: Int,
        correctCharacters: Int,
        incorrectCharacters: Int,
        uncorrectedErrors: Int,
        correctedErrors: Int,
        grossWpm: Double,
        netWpm: Double,
        charactersPerMinute: Double,
        accuracyPercent: Double,
        rhythmConsistencyPercent: Double?,
    ): String = buildString {
        append("typed=").append(typedCharacters).append(';')
        append("correct=").append(correctCharacters).append(';')
        append("incorrect=").append(incorrectCharacters).append(';')
        append("uncorrected=").append(uncorrectedErrors).append(';')
        append("corrected=").append(correctedErrors).append(';')
        append("gross=").append(grossWpm).append(';')
        append("net=").append(netWpm).append(';')
        append("cpm=").append(charactersPerMinute).append(';')
        append("accuracy=").append(accuracyPercent).append(';')
        append("rhythm=").append(rhythmConsistencyPercent ?: "none")
    }

    fun parse(payload: String): Values? {
        val map = payload.split(';').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index) to part.substring(index + 1)
        }.toMap()
        fun int(key: String): Int? = map[key]?.toIntOrNull()
        fun double(key: String): Double? = map[key]?.toDoubleOrNull()

        val typed = int("typed") ?: return null
        val gross = double("gross") ?: return null
        val rhythm = map["rhythm"]?.takeIf { it != "none" }?.toDoubleOrNull()
        return Values(
            typedCharacters = typed,
            correctCharacters = int("correct") ?: 0,
            incorrectCharacters = int("incorrect") ?: 0,
            uncorrectedErrors = int("uncorrected") ?: 0,
            correctedErrors = int("corrected") ?: 0,
            grossWpm = gross,
            netWpm = double("net") ?: 0.0,
            charactersPerMinute = double("cpm") ?: 0.0,
            accuracyPercent = double("accuracy") ?: 0.0,
            rhythmConsistencyPercent = rhythm,
        )
    }
}

/** Same compact format for the reading laboratory. */
internal object ReadingPayloadParser {

    data class Values(
        val words: Int,
        val speedWpm: Double,
        val comprehensionPercent: Double,
        val comprehensionTotal: Int,
        val alignedReadingIndex: Double,
        val recallPercent: Double?,
        val recallTotal: Int?,
    )

    fun encode(
        words: Int,
        speedWpm: Double,
        comprehensionPercent: Double,
        comprehensionTotal: Int,
        alignedReadingIndex: Double,
        recallPercent: Double?,
        recallTotal: Int?,
    ): String = "words=$words;speed=$speedWpm;comprehension=$comprehensionPercent;" +
        "questions=$comprehensionTotal;aligned=$alignedReadingIndex;" +
        "recall=${recallPercent ?: "none"};recallTotal=${recallTotal ?: 0}"

    fun parse(payload: String): Values? {
        val map = payload.split(';').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index) to part.substring(index + 1)
        }.toMap()
        val words = map["words"]?.toIntOrNull() ?: return null
        val speed = map["speed"]?.toDoubleOrNull() ?: return null
        return Values(
            words = words,
            speedWpm = speed,
            comprehensionPercent = map["comprehension"]?.toDoubleOrNull() ?: 0.0,
            comprehensionTotal = map["questions"]?.toIntOrNull() ?: 0,
            alignedReadingIndex = map["aligned"]?.toDoubleOrNull() ?: 0.0,
            recallPercent = map["recall"]?.takeIf { it != "none" }?.toDoubleOrNull(),
            recallTotal = map["recallTotal"]?.toIntOrNull(),
        )
    }
}

/** Reads the number of words of a text with the shared word convention. */
internal fun estimateWords(text: String): Int = WordCount.tokens(text)
