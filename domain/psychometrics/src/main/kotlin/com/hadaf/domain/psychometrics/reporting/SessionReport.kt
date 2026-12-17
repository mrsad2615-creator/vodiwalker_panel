package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.archive.ProfileSnapshot
import com.hadaf.domain.psychometrics.model.BilingualText

/**
 * The page a person opens after a week of training.
 *
 * [ProgressNarrative] writes sentences from a set of facts; this turns the archive into those facts,
 * decides how much weight each one can carry, and lays the result out as a document with an order:
 * verdict, evidence, limits. The separation matters because the two jobs fail differently — a
 * sentence can be well written and still be unsupported, and a number can be correct and still be
 * unreadable.
 *
 * The rule that governs everything here: **a claim is only made when the archive can back it.** Each
 * row carries a [Row.strength], and the document carries a [Coverage] that says how many sessions are
 * behind the whole thing and how many are needed before the strongest claim is allowed. A screen
 * that prints "your trend is improving" after four sessions is not encouraging, it is lying.
 *
 * Sources
 * - Jacobson, N. S., & Truax, P. (1991). *Journal of Consulting and Clinical Psychology*, 59(1),
 *   12–19 — the language of reliable change, and why "changed" needs an error band.
 * - Cronbach, L. J. (1951). *Psychometrika*, 16(3), 297–334 — internal consistency as the ceiling on
 *   how finely a single session may be read.
 * - Kintsch, W. (1998). *Comprehension*. A reader builds a situation model; a report that contradicts
 *   its own numbers is worse than a shorter report.
 */
object SessionReport {

    /** How strongly the archive supports a row. Ordered from weakest to strongest. */
    enum class Strength {
        /** Nothing measured yet; the row exists to say so. */
        ABSENT,

        /** One or two sessions: a reading, not a trend. */
        ANECDOTE,

        /** Enough sessions for a spread, not for a slope. */
        SPREAD,

        /** Enough sessions with usable quality for a slope with an error band. */
        TREND
    }

    enum class Tone { NEUTRAL, GOOD, WATCH, BAD }

    data class Row(
        val label: BilingualText,
        val value: String,
        val unit: BilingualText? = null,
        val detail: BilingualText? = null,
        val tone: Tone = Tone.NEUTRAL,
        val strength: Strength = Strength.ABSENT
    )

    /**
     * How much of the document is earned.
     *
     * @param minimumForTrend the session count this report treats as the floor for a trend claim. It
     *   is a product decision, stated rather than hidden: with fewer, the report says "spread".
     */
    data class Coverage(
        val sessions: Int,
        val minimumForTrend: Int,
        val usableSessions: Int
    ) {
        val share: Float
            get() = if (minimumForTrend <= 0) 0f else (sessions.toFloat() / minimumForTrend).coerceIn(0f, 1f)

        val allowsTrend: Boolean get() = sessions >= minimumForTrend && usableSessions >= 2

        /** Plain-language statement of what the reader is looking at. */
        fun statement(): BilingualText = when {
            sessions == 0 -> BilingualText(
                "هنوز هیچ جلسه‌ای ثبت نشده؛ این صفحه خالی است چون داده‌ای نیست، نه چون چیزی پنهان شده.",
                "No session recorded yet. This page is empty because there is no data, not because something is hidden."
            )

            allowsTrend -> BilingualText(
                "$sessions جلسه در آرشیو؛ روند فقط با باند خطا گزارش می‌شود.",
                "$sessions sessions on file; the trend is reported only with its error band."
            )

            else -> BilingualText(
                "فقط $sessions جلسه ثبت شده؛ این یک خوانش است، نه روند. برای روند حداقل $minimumForTrend جلسه لازم است.",
                "Only $sessions sessions recorded: this is a reading, not a trend. A trend needs at least $minimumForTrend."
            )
        }
    }

    data class Document(
        val headline: BilingualText,
        val paragraphs: List<BilingualText>,
        val rows: List<Row>,
        val coverage: Coverage,
        val boundary: BilingualText,
        val watchedLabs: List<BilingualText>
    ) {
        val isEmpty: Boolean get() = coverage.sessions == 0
    }

    /**
     * Assemble the document.
     *
     * @param stage the path position to report against — the ladder is the only progress the app
     *   claims, so it is always row one.
     * @param minimumForTrend sessions needed before a slope is printed. Six is chosen because the
     *   trend engine needs three points and a report that says "improving" should survive one bad
     *   week; it is a judgement, and it is stated here rather than buried.
     */
    fun compose(
        snapshot: ProfileSnapshot.Snapshot?,
        stage: ProgressNarrative.Stage,
        stageAdvanced: Boolean,
        stageHeld: Boolean,
        accuracyPct: Int,
        barPct: Int,
        minimumForTrend: Int = 6
    ): Document {
        val sessions = snapshot?.sessions ?: 0
        val usable = snapshot?.effort?.let { if (it.sufficientEffort) sessions else 0 } ?: 0
        val coverage = Coverage(
            sessions = sessions,
            minimumForTrend = minimumForTrend,
            usableSessions = usable
        )

        if (snapshot == null || sessions == 0) {
            return Document(
                headline = BilingualText("هنوز چیزی برای گزارش نیست", "Nothing to report yet"),
                paragraphs = listOf(coverage.statement()),
                rows = listOf(
                    Row(
                        label = BilingualText("مسیر", "Path"),
                        value = "${stage.index}",
                        unit = BilingualText("از ${stage.total}", "of ${stage.total}"),
                        detail = stage.name,
                        strength = Strength.ABSENT
                    )
                ),
                coverage = coverage,
                boundary = ProgressNarrative.boundary(),
                watchedLabs = emptyList()
            )
        }

        val trend = snapshot.overallTrend
        val effort = snapshot.effort
        val narrative = ProgressNarrative.compose(
            ProgressNarrative.Inputs(
                stage = stage,
                stageAdvanced = stageAdvanced,
                stageHeld = stageHeld,
                trendReal = trend?.trendIsReal == true && coverage.allowsTrend,
                trendSlopePerSession = trend?.slopePerSession ?: 0.0,
                sessionsInWindow = trend?.sessions ?: sessions,
                noise = trend?.noise ?: 0.0,
                effortSufficient = effort?.sufficientEffort ?: false,
                qualityUsable = effort?.sufficientEffort != false,
                daysSinceLast = snapshot.adherence.daysSinceLast,
                cadencePerWeek = snapshot.adherence.cadencePerWeek,
                accuracyPct = accuracyPct,
                barPct = barPct
            )
        )

        val accuracyStrength = when {
            sessions >= minimumForTrend && coverage.allowsTrend -> Strength.TREND
            sessions >= 3 -> Strength.SPREAD
            else -> Strength.ANECDOTE
        }

        val rows = buildList {
            add(
                Row(
                    label = BilingualText("مسیر", "Path"),
                    value = "${stage.index}",
                    unit = BilingualText("از ${stage.total}", "of ${stage.total}"),
                    detail = stage.name,
                    tone = if (stageAdvanced) Tone.GOOD else Tone.NEUTRAL,
                    strength = Strength.SPREAD
                )
            )
            add(
                Row(
                    label = BilingualText("دقت میانگین", "Mean accuracy"),
                    value = "$accuracyPct",
                    unit = BilingualText("درصد", "%"),
                    detail = BilingualText(
                        "$sessions جلسهٔ ثبت‌شده",
                        "$sessions sessions on file"
                    ),
                    tone = when {
                        accuracyPct >= 80 -> Tone.GOOD
                        accuracyPct >= 65 -> Tone.NEUTRAL
                        else -> Tone.WATCH
                    },
                    strength = accuracyStrength
                )
            )
            if (trend != null && coverage.allowsTrend) {
                val slope = trend.slopePerSession
                // The slope is only coloured when it clears its own error band. A number smaller than
                // its noise is printed (it is a real number) but never painted as progress.
                val insideBand = kotlin.math.abs(slope) <= trend.noise
                add(
                    Row(
                        label = BilingualText("شیب روند", "Trend slope"),
                        value = formatSigned(slope, decimals = 2),
                        unit = BilingualText("درصد در جلسه", "pp / session"),
                        detail = if (insideBand) {
                            BilingualText(
                                "در باند خطا (±${formatSigned(trend.noise, decimals = 1)}): هنوز تغییر نیست",
                                "Inside the error band (±${formatSigned(trend.noise, decimals = 1)}): not a change yet"
                            )
                        } else {
                            BilingualText(
                                "فراتر از باند خطا (±${formatSigned(trend.noise, decimals = 1)})",
                                "Beyond the error band (±${formatSigned(trend.noise, decimals = 1)})"
                            )
                        },
                        tone = when {
                            insideBand -> Tone.NEUTRAL
                            slope > 0 -> Tone.GOOD
                            else -> Tone.WATCH
                        },
                        strength = Strength.TREND
                    )
                )
            }
            if (effort != null) {
                add(
                    Row(
                        label = BilingualText("کوشش", "Effort"),
                        value = if (effort.sufficientEffort) "✓" else "!",
                        unit = if (effort.sufficientEffort) {
                            BilingualText("کوشش کافی", "sufficient")
                        } else {
                            BilingualText("کوشش ناکافی", "insufficient")
                        },
                        detail = BilingualText(
                            effort.summaryFa(),
                            effort.summaryEn()
                        ).let {
                            BilingualText(
                                "نخ‌رشته‌های بلند: ${(effort.longStringShare * 100).toInt()}٪ • حدس سریع: ${(effort.fastGuessShare * 100).toInt()}٪",
                                "Long strings: ${(effort.longStringShare * 100).toInt()}% • fast guesses: ${(effort.fastGuessShare * 100).toInt()}%"
                            )
                        },
                        tone = if (effort.sufficientEffort) Tone.GOOD else Tone.BAD,
                        strength = Strength.SPREAD
                    )
                )
            }
            add(
                Row(
                    label = BilingualText("پیوستگی", "Adherence"),
                    value = formatSigned(snapshot.adherence.cadencePerWeek, decimals = 1),
                    unit = BilingualText("جلسه در هفته", "sessions / week"),
                    detail = snapshot.adherence.daysSinceLast?.let { days ->
                        BilingualText(
                            "$days روز از آخرین جلسه",
                            "$days days since the last session"
                        )
                    },
                    tone = when {
                        snapshot.adherence.cadencePerWeek >= 3 -> Tone.GOOD
                        snapshot.adherence.cadencePerWeek >= 1 -> Tone.NEUTRAL
                        else -> Tone.WATCH
                    },
                    strength = Strength.SPREAD
                )
            )
        }

        val watched = snapshot.standings
            .filter { it.sessions > 0 && it.percentile != null }
            .mapNotNull { standing ->
                val percentile = standing.percentile ?: return@mapNotNull null
                if (percentile.percentile.isNaN()) null else BilingualText(
                    "${standing.laboratory.title.fa}: صدک ${percentile.percentile.toInt()}",
                    "${standing.laboratory.title.en}: percentile ${percentile.percentile.toInt()}"
                )
            }
            .take(4)

        return Document(
            headline = ProgressNarrative.headline(
                ProgressNarrative.Inputs(
                    stage = stage,
                    stageAdvanced = stageAdvanced,
                    stageHeld = stageHeld,
                    trendReal = trend?.trendIsReal == true && coverage.allowsTrend,
                    trendSlopePerSession = trend?.slopePerSession ?: 0.0,
                    sessionsInWindow = trend?.sessions ?: sessions,
                    noise = trend?.noise ?: 0.0,
                    effortSufficient = effort?.sufficientEffort ?: false,
                    qualityUsable = effort?.sufficientEffort != false,
                    daysSinceLast = snapshot.adherence.daysSinceLast,
                    cadencePerWeek = snapshot.adherence.cadencePerWeek,
                    accuracyPct = accuracyPct,
                    barPct = barPct
                )
            ),
            paragraphs = narrative.sentences + coverage.statement(),
            rows = rows,
            coverage = coverage,
            boundary = ProgressNarrative.boundary(),
            watchedLabs = watched
        )
    }

    /** One decimal place, a real sign, and a Persian minus that reads as a minus. */
    fun formatSigned(value: Double, decimals: Int = 1): String {
        if (!value.isFinite()) return "—"
        val scaled = Math.round(kotlin.math.abs(value) * pow10(decimals)).toDouble() / pow10(decimals)
        val body = if (decimals <= 0) {
            scaled.toInt().toString()
        } else {
            val whole = scaled.toInt()
            val fraction = Math.round((scaled - whole) * pow10(decimals)).toInt()
            "$whole.${fraction.toString().padStart(decimals, '0')}"
        }
        return when {
            value < 0 -> "−$body"
            value > 0 -> "+$body"
            else -> body
        }
    }

    private fun pow10(exponent: Int): Double {
        var result = 1.0
        repeat(exponent) { result *= 10.0 }
        return result
    }

    /** The colour-independent glyph that pairs with each strength, for the UI. */
    fun strengthGlyph(strength: Strength): String = when (strength) {
        Strength.ABSENT -> "○"
        Strength.ANECDOTE -> "◔"
        Strength.SPREAD -> "◑"
        Strength.TREND -> "●"
    }
}
