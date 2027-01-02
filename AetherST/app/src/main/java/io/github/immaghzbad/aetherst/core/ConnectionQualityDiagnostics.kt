package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate

/**
 * Local, privacy-bounded diagnostics for connection decisions.
 *
 * These summaries deliberately identify only a route family (protocol/transport/path): never an edge address,
 * proxy URL, destination, credential, or request content. They are written to the existing on-device log only;
 * this class performs no networking or telemetry upload.
 */
internal object ConnectionQualityDiagnostics {
    private const val TAG = "AetherQuality"
    private val eventPattern = Regex("^[a-z][a-z0-9_]{0,39}$")
    private val fieldPattern = Regex("^[a-z][a-z0-9_]{0,39}$")
    private val valuePattern = Regex("^[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+){0,2}$")

    private val allowedFields = setOf(
        "attempt_id", "protocol", "strategy", "path", "chain_selected", "prewarm_available", "prewarm_adopted",
        "retained_core", "elapsed_ms",
        "route_family", "data_plane_validated", "status", "failure_class", "mode", "reason", "outcome",
        "candidate_limit", "candidate_count", "family_count", "probe_slots", "metered", "tested", "succeeded",
        "failed", "rtt_sample_count", "throughput_sample_count", "rtt_p50_ms", "rtt_p90_ms", "throughput_p50_kbps", "winner_family",
        "probe_download_budget_bytes", "budget_ms", "tail_ms", "budget_exhausted",
        "winner_rtt_ms", "winner_kbps", "winner_rtt_samples", "winner_throughput_samples",
        "current_family", "current_rtt_ms", "current_kbps", "current_rtt_samples", "current_rtt_sample_count",
        "current_throughput_samples", "current_rtt_p50_ms", "current_rtt_p90_ms", "candidate_family",
        "candidate_rtt_ms", "candidate_kbps", "candidate_rtt_samples", "candidate_throughput_samples",
        "single_sample_recovery", "candidate_min_throughput_samples", "required_throughput_samples",
        "reliability_pct", "decision", "reason_code",
        "chain_up", "fallback_eligible", "fallback_started",
        "signal", "width", "parallel_requested", "parallel", "power_save", "thermal_limited", "handoff", "old_family", "new_family",
    )

    data class Summary(
        val tested: Int,
        val succeeded: Int,
        val failed: Int,
        val rttSampleCount: Int,
        val throughputSampleCount: Int,
        val rttP50Ms: Int?,
        val rttP90Ms: Int?,
        val throughputP50Kbps: Int?,
    )

    data class RttSummary(val sampleCount: Int, val p50Ms: Int?, val p90Ms: Int?)

    /** A stable, non-identifying route-family label; endpoint and route key are intentionally excluded. */
    fun routeFamily(candidate: ScoutCandidate?): String {
        if (candidate == null) return "unknown"
        val protocol = ScoutRoutePlanner.parseProtocol(candidate.protocol)?.name?.lowercase() ?: "other"
        val transport = candidate.transport.trim().lowercase().takeIf { it in setOf("udp", "h2", "h3") } ?: "other"
        val path = when {
            candidate.path.equals(ScoutRoutePlanner.DIRECT_PATH, ignoreCase = true) -> "direct"
            candidate.path.equals(ScoutRoutePlanner.UPSTREAM_PATH, ignoreCase = true) -> "upstream"
            else -> "other"
        }
        return "$protocol/$transport/$path"
    }

    /** Aggregates actual measured outcomes; unknown and failed values do not masquerade as zero. */
    fun summarize(candidates: List<ScoutCandidate>): Summary {
        val succeeded = candidates.filter { it.ok }
        val rtt = summarizeRtts(succeeded.map { it.latencyMs })
        val throughputs = succeeded.mapNotNull { it.kbps.takeIf { value -> value > 0 } }.sorted()
        return Summary(
            tested = candidates.size,
            succeeded = succeeded.size,
            failed = candidates.size - succeeded.size,
            rttSampleCount = succeeded.sumOf { it.samples.coerceIn(0, 3) },
            throughputSampleCount = succeeded.sumOf { it.throughputSamples.coerceIn(0, 3) },
            rttP50Ms = rtt.p50Ms,
            rttP90Ms = rtt.p90Ms,
            throughputP50Kbps = median(throughputs),
        )
    }

    /** Percentiles of fresh live RTT samples; non-positive sentinels are not valid measurements. */
    fun summarizeRtts(samples: List<Int>): RttSummary {
        val valid = samples.filter { it > 0 }.sorted()
        return RttSummary(
            sampleCount = valid.size,
            p50Ms = median(valid),
            p90Ms = percentileNearestRank(valid, 90),
        )
    }

    /** Emit one compact aggregate event to the existing local log. */
    fun logSearch(
        event: String,
        mode: String,
        reason: String,
        outcome: String,
        elapsedMs: Long,
        candidateLimit: Int,
        candidates: List<ScoutCandidate>,
        winner: ScoutCandidate? = null,
        extraFields: List<Pair<String, Any?>> = emptyList(),
    ) {
        val summary = summarize(candidates)
        val fields = listOf(
            "mode" to mode,
            "reason" to reason,
            "outcome" to outcome,
            "elapsed_ms" to elapsedMs.coerceAtLeast(0L),
            "candidate_limit" to candidateLimit.coerceAtLeast(0),
            "tested" to summary.tested,
            "succeeded" to summary.succeeded,
            "failed" to summary.failed,
            "rtt_sample_count" to summary.rttSampleCount,
            "throughput_sample_count" to summary.throughputSampleCount,
            "rtt_p50_ms" to (summary.rttP50Ms ?: -1),
            "rtt_p90_ms" to (summary.rttP90Ms ?: -1),
            "throughput_p50_kbps" to (summary.throughputP50Kbps ?: -1),
            "winner_family" to routeFamily(winner),
            "winner_rtt_ms" to (winner?.latencyMs ?: -1),
            "winner_kbps" to (winner?.kbps ?: -1),
            "winner_rtt_samples" to (winner?.samples ?: 0),
            "winner_throughput_samples" to (winner?.throughputSamples ?: 0),
        ) + extraFields
        log(event, *fields.toTypedArray())
    }

    /** Map the current policy's human explanations to a stable code without logging arbitrary text. */
    fun decisionReasonCode(reason: String): String = when {
        reason == "candidate has no usable data-plane measurement" -> "incomplete_measurement"
        reason == "candidate throughput lacks independent confirmation" -> "throughput_unconfirmed"
        reason == "no live link to keep; one usable recovery sample" -> "no_live_link_one_sample"
        reason.startsWith("current path confirmed unsuitable;") -> "unsuitable_path_one_sample"
        reason.startsWith("current measurement inconclusive;") -> "current_probe_inconclusive"
        reason == "clearly stronger" -> "clear_gain"
        reason == "not enough gain" -> "gain_below_margin"
        reason.startsWith("throughput ") -> "throughput_guard"
        reason == "no live link to keep" -> "no_live_link"
        else -> "other"
    }

    /** Pure formatter used by tests to enforce the event schema and reject accidental free-form data. */
    fun format(event: String, fields: List<Pair<String, Any?>>): String = buildString {
        append("[Quality] event=")
        append(event.takeIf(eventPattern::matches) ?: "unknown")
        fields.forEach { (key, value) ->
            if (key !in allowedFields || !fieldPattern.matches(key)) return@forEach
            val safeValue = formatValue(value) ?: return@forEach
            append(' ')
            append(key)
            append('=')
            append(safeValue)
        }
    }

    fun connectBegin(
        attemptId: Long,
        config: AetherConfig,
        strongMode: Boolean,
        turboMode: Boolean,
        prewarmAvailable: Boolean,
    ) {
        log(
            "connect_begin",
            "attempt_id" to attemptId,
            "protocol" to config.protocol.name.lowercase(),
            "strategy" to when {
                strongMode -> "strong"
                turboMode -> "turbo"
                else -> "normal"
            },
            "path" to ScoutRoutePlanner.pathFor(config),
            "chain_selected" to config.isPsiphonChainSelected(),
            "prewarm_available" to prewarmAvailable,
        )
    }

    fun connectCancelled(attemptId: Long, startedAt: Long, status: ConnectionStatus) {
        log(
            "connect_cancelled",
            "attempt_id" to attemptId,
            "elapsed_ms" to (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
            "status" to status.name.lowercase(),
        )
    }

    fun connectFailed(attemptId: Long, startedAt: Long, error: Throwable, status: ConnectionStatus) {
        log(
            "connect_failed",
            "attempt_id" to attemptId,
            "elapsed_ms" to (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
            "failure_class" to (error::class.simpleName ?: "unknown"),
            "status" to status.name.lowercase(),
        )
    }

    fun log(event: String, vararg fields: Pair<String, Any?>) {
        LogRepository.i(format(event, fields.asList()), TAG)
    }

    private fun formatValue(value: Any?): String? = when (value) {
        null -> "na"
        is String -> value.takeIf(valuePattern::matches) ?: "redacted"
        is Boolean -> value.toString()
        is Byte, is Short, is Int, is Long -> value.toString()
        is Float -> if (value.isFinite()) value.toString() else "na"
        is Double -> if (value.isFinite()) value.toString() else "na"
        else -> null
    }

    private fun median(sorted: List<Int>): Int? {
        if (sorted.isEmpty()) return null
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else ((sorted[middle - 1].toLong() + sorted[middle].toLong()) / 2L).toInt()
    }

    private fun percentileNearestRank(sorted: List<Int>, percentile: Int): Int? {
        if (sorted.isEmpty()) return null
        val rank = ((sorted.size * percentile + 99) / 100).coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }
}
