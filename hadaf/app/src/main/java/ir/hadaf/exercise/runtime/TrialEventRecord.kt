package ir.hadaf.exercise.runtime

/**
 * One immutable raw event of a session.
 *
 * The fields are the union of everything the analytics layer can ever need. Metrics are always
 * derived from this record; HADAF never stores a metric that cannot be recomputed from raw data.
 *
 * All times are microseconds since the session origin, which is monotonic. See
 * docs/MEASUREMENT_SPECIFICATION.md.
 */
data class TrialEventRecord(
    val trialIndex: Int,
    val condition: String,
    val difficulty: Int,
    val stimulusMicros: Long,
    val responseMicros: Long,
    val outcome: TrialOutcome,
    val valid: Boolean,
    val exclusionReason: ExclusionReason?,
    val targetPresent: Boolean?,
    val selected: Boolean?,
    val setSize: Int?,
    val errorType: String?,
    val payload: String?,
) {
    init {
        require(trialIndex >= 0) { "trialIndex must not be negative" }
        require(stimulusMicros >= 0L) { "stimulusMicros must not be negative" }
        if (valid) {
            require(exclusionReason == null) { "a valid trial must not carry an exclusion reason" }
            require(outcome != TrialOutcome.NO_RESPONSE) { "a no-response trial cannot be valid" }
        } else {
            require(exclusionReason != null) { "an invalid trial must carry an exclusion reason" }
        }
    }

    /** The response latency in microseconds. It is zero for an excluded no-response trial. */
    val latencyMicros: Long
        get() = if (responseMicros > stimulusMicros) responseMicros - stimulusMicros else 0L

    val latencyMillis: Long get() = latencyMicros / 1000L

    companion object {
        /**
         * Builds a record and applies the data checks in one place.
         *
         * Every check that can invalidate a trial lives here, so that no runtime can create a
         * scored trial that the measurement layer would disagree with.
         */
        fun create(
            trialIndex: Int,
            condition: String,
            difficulty: Int,
            stimulusMicros: Long,
            responseMicros: Long,
            outcome: TrialOutcome,
            targetPresent: Boolean? = null,
            selected: Boolean? = null,
            setSize: Int? = null,
            errorType: String? = null,
            payload: String? = null,
            backgrounded: Boolean = false,
            geometryChanged: Boolean = false,
            floorMicros: Long = PHYSICAL_FLOOR_MICROS,
        ): TrialEventRecord {
            val (valid, reason) = when {
                backgrounded -> false to ExclusionReason.APP_BACKGROUNDED
                geometryChanged -> false to ExclusionReason.GEOMETRY_CHANGED
                outcome == TrialOutcome.NO_RESPONSE -> false to ExclusionReason.RESPONSE_DEADLINE
                responseMicros < stimulusMicros ->
                    false to ExclusionReason.RESPONSE_BEFORE_STIMULUS

                responseMicros - stimulusMicros < floorMicros ->
                    false to ExclusionReason.BELOW_PHYSICAL_FLOOR

                else -> true to null
            }
            return TrialEventRecord(
                trialIndex = trialIndex,
                condition = condition,
                difficulty = difficulty,
                stimulusMicros = stimulusMicros,
                responseMicros = responseMicros.coerceAtLeast(stimulusMicros),
                outcome = outcome,
                valid = valid,
                exclusionReason = reason,
                targetPresent = targetPresent,
                selected = selected,
                setSize = setSize,
                errorType = errorType,
                payload = payload,
            )
        }
    }
}
