package com.hadaf.domain.psychometrics.archive

import kotlin.math.roundToInt

/**
 * Getting the data out.
 *
 * Every serious measurement tool lets a person take their own data away, and the absence of an export
 * is a quiet claim that the data belongs to the app. This writes two formats with no dependency and no
 * schema drift:
 *
 * - **CSV** — one row per session, RFC 4180 quoting, a header that names each column, and a preamble
 *   comment that states the tool's boundary. Opens in any spreadsheet.
 * - **JSON** — a snapshot summary for a clinician or a researcher, with the same boundary field, and
 *   with `null` used honestly wherever a value could not be computed.
 *
 * The format is deliberately boring: a file that a person can open in five years without this app is
 * better than a binary blob that needs a version of it.
 */
object ProfileExport {

    private const val BOUNDARY_FA =
        "این ابزار مهارت‌های تمرین‌شده را می‌سنجد و دربارهٔ هوش، استعداد یا تشخیص بالینی چیزی نمی‌گوید."
    private const val BOUNDARY_EN =
        "This tool measures trained skills and says nothing about intelligence, aptitude or a clinical diagnosis."

    private val header = listOf(
        "session_id",
        "epoch_day",
        "exercise_id",
        "laboratory",
        "accuracy_pct",
        "quality_usable"
    )

    /** RFC 4180 field: quote when the value contains a comma, a quote or a newline. */
    fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    fun sessionsCsv(records: List<ProfileSnapshot.SessionRecord>): String {
        val builder = StringBuilder()
        builder.append("# HADAF session export\n")
        builder.append("# ").append(BOUNDARY_EN).append('\n')
        builder.append(header.joinToString(",")).append('\n')
        records.sortedBy { it.epochDay }.forEach { record ->
            builder.append(
                listOf(
                    csvField(record.id),
                    record.epochDay.toString(),
                    csvField(record.exerciseId.id),
                    record.exerciseId.laboratory.name,
                    record.accuracyPct.toString(),
                    if (record.qualityUsable) "true" else "false"
                ).joinToString(",")
            ).append('\n')
        }
        return builder.toString()
    }

    /** A snapshot as JSON. Numbers that do not exist are `null`, never zero. */
    fun snapshotJson(snapshot: ProfileSnapshot.Snapshot): String {
        val builder = StringBuilder()
        builder.append("{\n")
        builder.append("  \"sessions\": ").append(snapshot.sessions).append(",\n")
        builder.append("  \"effective_days\": ").append(snapshot.effectiveDays).append(",\n")
        builder.append("  \"adherence\": {\n")
        builder.append("    \"cadence_per_week\": ").append(round1(snapshot.adherence.cadencePerWeek)).append(",\n")
        builder.append("    \"current_streak\": ").append(snapshot.adherence.currentStreak).append(",\n")
        builder.append("    \"longest_streak\": ").append(snapshot.adherence.longestStreak).append(",\n")
        builder.append("    \"days_since_last\": ").append(snapshot.adherence.daysSinceLast ?: "null").append(",\n")
        builder.append("    \"risk\": \"").append(snapshot.adherence.riskLevel.name.lowercase()).append("\"\n")
        builder.append("  },\n")

        val trend = snapshot.overallTrend
        builder.append("  \"trend\": ")
        if (trend == null) {
            builder.append("null,\n")
        } else {
            builder.append("{\n")
            builder.append("    \"sessions\": ").append(trend.sessions).append(",\n")
            builder.append("    \"slope_per_session\": ").append(round1(trend.slopePerSession)).append(",\n")
            builder.append("    \"noise\": ").append(round1(trend.noise)).append(",\n")
            builder.append("    \"is_real\": ").append(trend.trendIsReal).append(",\n")
            builder.append("    \"plateau\": ").append(trend.plateau).append(",\n")
            builder.append("    \"sessions_to_confidence\": ").append(trend.sessionsToConfidence).append('\n')
            builder.append("  },\n")
        }

        val shape = snapshot.timeShape
        builder.append("  \"time_shape\": ")
        if (shape == null) {
            builder.append("null,\n")
        } else {
            builder.append("{\n")
            builder.append("    \"trials\": ").append(shape.trials).append(",\n")
            builder.append("    \"mu_ms\": ").append(round1(shape.fit.mu)).append(",\n")
            builder.append("    \"sigma_ms\": ").append(round1(shape.fit.sigma)).append(",\n")
            builder.append("    \"tau_ms\": ").append(round1(shape.fit.tau)).append(",\n")
            builder.append("    \"tail_share\": ").append(round2(shape.fit.tailShare)).append('\n')
            builder.append("  },\n")
        }

        builder.append("  \"laboratories\": [\n")
        snapshot.standings.forEachIndexed { index, standing ->
            builder.append("    {\"laboratory\": \"").append(standing.laboratory.name).append("\", ")
            builder.append("\"sessions\": ").append(standing.sessions).append(", ")
            builder.append("\"recent_accuracy_pct\": ").append(standing.recentAccuracyPct ?: "null").append(", ")
            builder.append("\"percentile\": ")
            val percentile = standing.percentile?.percentile
            builder.append(if (percentile == null || percentile.isNaN()) "null" else round1(percentile))
            builder.append("}")
            if (index != snapshot.standings.lastIndex) builder.append(',')
            builder.append('\n')
        }
        builder.append("  ],\n")
        builder.append("  \"boundary_fa\": ").append(jsonString(BOUNDARY_FA)).append(",\n")
        builder.append("  \"boundary_en\": ").append(jsonString(BOUNDARY_EN)).append('\n')
        builder.append("}\n")
        return builder.toString()
    }

    /** Escapes a string for JSON: quotes, backslashes and control characters. */
    fun jsonString(value: String): String {
        val builder = StringBuilder("\"")
        value.forEach { character ->
            when (character) {
                '"' -> builder.append("\\\"")
                '\\' -> builder.append("\\\\")
                '\n' -> builder.append("\\n")
                '\r' -> builder.append("\\r")
                '\t' -> builder.append("\\t")
                else -> if (character.code < 0x20) {
                    builder.append("\\u").append(character.code.toString(16).padStart(4, '0'))
                } else {
                    builder.append(character)
                }
            }
        }
        return builder.append('"').toString()
    }

    /** A suggested file name: stable, sortable, and free of characters a file system dislikes. */
    fun fileName(prefix: String, today: Long, extension: String): String {
        val safePrefix = prefix.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "hadaf" }
        return "$safePrefix-$today.$extension"
    }

    /** Size in bytes of an export, so the UI can warn before writing something large. */
    fun sizeBytes(content: String): Int = content.toByteArray(Charsets.UTF_8).size

    /** Whether an export is large enough that the interface should ask before sharing. */
    fun isLarge(content: String, thresholdBytes: Int = 512 * 1024): Boolean = sizeBytes(content) > thresholdBytes

    /** A short manifest line for the settings screen: what was exported and how big it is. */
    fun manifest(records: Int, content: String): Pair<String, String> {
        val kb = (sizeBytes(content) / 1024.0 * 10).roundToInt() / 10.0
        return "$records جلسه، $kb کیلوبایت" to "$records sessions, $kb KB"
    }

    private fun round1(value: Double): String {
        if (!value.isFinite()) return "0.0"
        return ((value * 10).roundToInt() / 10.0).toString()
    }

    private fun round2(value: Double): String {
        if (!value.isFinite()) return "0.00"
        return ((value * 100).roundToInt() / 100.0).toString()
    }
}
