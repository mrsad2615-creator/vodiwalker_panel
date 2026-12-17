package com.hadaf.domain.psychometrics.archive

import com.hadaf.domain.psychometrics.analytics.AdherenceModel
import com.hadaf.domain.psychometrics.analytics.LongitudinalTrend
import com.hadaf.domain.psychometrics.math.ExGaussianFit
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.norms.LocalPercentiles
import com.hadaf.domain.psychometrics.quality.EffortDetection
import com.hadaf.domain.psychometrics.quality.SessionQuality

/**
 * One object that answers "how am I doing" without inventing a single number.
 *
 * Every module in this package answers one question well. A screen cannot ask fifteen questions, so
 * this assembles them once, on a background thread, into an immutable snapshot: adherence, trend,
 * per-laboratory standing, reaction-time shape, effort, and the exact sentences a person should read.
 *
 * Two rules make it different from a dashboard:
 *
 * 1. **Nothing is computed that the data cannot support.** A section is `null` rather than zero when
 *    its evidence is missing, so the interface can say "not yet" instead of "0".
 * 2. **Every number carries its basis.** Percentiles say whether they lean on local history or a
 *    published reference; trends say how many sessions they read; the reaction-time shape says how
 *    many trials it trimmed away.
 *
 * Sources: the individual modules cited in their own KDoc — Cepeda (2006) for spacing, Ratcliff (1978)
 * for the ex-Gaussian shape, Jacobson & Truax (1991) for reliable change, Crawford & Howell (1998)
 * for small-sample norms.
 */
object ProfileSnapshot {

    /** One completed session as the archive stored it. */
    data class SessionRecord(
        val id: String,
        val exerciseId: ExerciseId,
        val epochDay: Long,
        val accuracyPct: Int,
        val stdScore: Double? = null,
        val reactionTimesMs: List<Double> = emptyList(),
        val correctFlags: List<Boolean> = emptyList(),
        val chosenIndices: List<Int> = emptyList(),
        val qualityUsable: Boolean = true
    )

    /** A laboratory as it stands, with the numbers it is allowed to claim. */
    data class LabStanding(
        val laboratory: LaboratoryId,
        val sessions: Int,
        val lastPlayedEpochDay: Long?,
        val recentAccuracyPct: Int?,
        val trend: LongitudinalTrend.Summary?,
        val percentile: LocalPercentiles.Result?
    )

    /** The reaction-time shape of the most recent session that carried a clock. */
    data class TimeShape(
        val fit: ExGaussianFit.Fit,
        val trials: Int,
        val trimmedMeanMs: Double
    )

    data class Snapshot(
        val sessions: Int,
        val effectiveDays: Int,
        val adherence: AdherenceModel.Report,
        val overallTrend: LongitudinalTrend.Summary?,
        val standings: List<LabStanding>,
        val timeShape: TimeShape?,
        val effort: EffortDetection.Verdict?,
        val headlinesFa: List<String>,
        val headlinesEn: List<String>
    ) {
        /** Laboratories with no session yet — the honest "not started" list. */
        fun untouched(): List<LaboratoryId> =
            LaboratoryId.entries.filter { lab -> standings.none { it.laboratory == lab && it.sessions > 0 } }

        /** Whether there is enough data for a percentile to mean anything at all. */
        fun percentileIsReadable(): Boolean =
            standings.any { standing -> standing.percentile?.percentile?.isNaN() == false }
    }

    /**
     * @param noisePct standard error of a single session, in percentage points. For a 40-trial
     *   accuracy measure that is about 7; passing 1.0 makes every wobble a "trend".
     */
    fun build(records: List<SessionRecord>, today: Long, noisePct: Double = 6.0): Snapshot {
        val completed = records.sortedBy { it.epochDay }
        val adherence = AdherenceModel.analyse(
            completed.map { AdherenceModel.Session(it.epochDay, true) },
            today = today
        )

        val overallPoints = completed.map { LongitudinalTrend.Point(it.epochDay.toDouble(), it.accuracyPct.toDouble(), it.qualityUsable) }
        val overallTrend = if (completed.size >= 3) LongitudinalTrend.summarise(overallPoints, noisePct) else null

        val standings = LaboratoryId.entries.map { lab ->
            val labSessions = completed.filter { it.exerciseId.laboratory == lab }
            val points = labSessions.map { LongitudinalTrend.Point(it.epochDay.toDouble(), it.accuracyPct.toDouble(), it.qualityUsable) }
            val recent = labSessions.filter { it.qualityUsable }.takeLast(5)
            val scores = labSessions.map { it.accuracyPct.toDouble() }
            LabStanding(
                laboratory = lab,
                sessions = labSessions.size,
                lastPlayedEpochDay = labSessions.lastOrNull()?.epochDay,
                recentAccuracyPct = recent.map { it.accuracyPct }.takeIf { it.isNotEmpty() }?.average()?.toInt(),
                trend = if (labSessions.size >= 3) LongitudinalTrend.summarise(points, noisePct) else null,
                percentile = if (scores.size >= 3) {
                    LocalPercentiles.of(scores.last(), scores.dropLast(1))
                } else {
                    null
                }
            )
        }

        val lastTimed = completed.lastOrNull { it.reactionTimesMs.size >= ExGaussianFit.MIN_TRIALS }
        val timeShape = lastTimed?.let { record ->
            val fit = ExGaussianFit.fit(record.reactionTimesMs)
            if (!fit.usable) null else TimeShape(fit, record.reactionTimesMs.size, fit.mean)
        }

        val effort = completed.lastOrNull()?.takeIf { it.chosenIndices.isNotEmpty() && it.correctFlags.isNotEmpty() }?.let { record ->
            EffortDetection.evaluate(
                trials = record.correctFlags.mapIndexed { index, correct ->
                    EffortDetection.Trial(
                        correct = correct,
                        reactionTimeMs = record.reactionTimesMs.getOrNull(index),
                        chosenIndex = record.chosenIndices.getOrNull(index)
                    )
                }
            )
        }

        val (fa, en) = headlines(completed, adherence, overallTrend, timeShape, effort)

        return Snapshot(
            sessions = completed.size,
            effectiveDays = completed.map { it.epochDay }.distinct().size,
            adherence = adherence,
            overallTrend = overallTrend,
            standings = standings,
            timeShape = timeShape,
            effort = effort,
            headlinesFa = fa,
            headlinesEn = en
        )
    }

    private fun headlines(
        records: List<SessionRecord>,
        adherence: AdherenceModel.Report,
        trend: LongitudinalTrend.Summary?,
        shape: TimeShape?,
        effort: EffortDetection.Verdict?
    ): Pair<List<String>, List<String>> {
        val fa = mutableListOf<String>()
        val en = mutableListOf<String>()

        if (records.isEmpty()) {
            fa += "هنوز جلسه‌ای ثبت نشده؛ پیوستار با یک جلسهٔ کوتاه شروع می‌شود."
            en += "No session recorded yet; the record starts with one short session."
            return fa to en
        }

        if (effort != null && !effort.sufficientEffort) {
            fa += "آخرین جلسه با کوشش کافی انجام نشد؛ نمره‌اش نردبان را حرکت نمی‌دهد."
            en += "The last session did not show sufficient effort; its score does not move the path."
        }
        fa += "ریتم: ${"%.1f".format(adherence.cadencePerWeek)} جلسه در هفته، رشتهٔ فعلی ${adherence.currentStreak} روز."
        en += "Cadence ${"%.1f".format(adherence.cadencePerWeek)} sessions per week, current streak ${adherence.currentStreak} days."

        if (trend == null) {
            fa += "برای خواندن روند، دست‌کم سه جلسه لازم است."
            en += "A trend needs at least three sessions."
        } else {
            fa += trend.noteFa
            en += trend.noteEn
            if (trend.sessionsToConfidence > 0) {
                fa += "برای اطمینان به این تغییر، حدود ${trend.sessionsToConfidence} جلسهٔ دیگر لازم است."
                en += "About ${trend.sessionsToConfidence} more sessions would make this change readable."
            }
        }

        shape?.let {
            val (shapeFa, shapeEn) = ExGaussianFit.describe(it.fit)
            fa += shapeFa
            en += shapeEn
        }

        fa += "این گزارش مهارت‌های تمرین‌شده را می‌سنجد و دربارهٔ هوش یا تشخیص بالینی چیزی نمی‌گوید."
        en += "This report measures the trained skills and says nothing about intelligence or a clinical diagnosis."
        return fa to en
    }

    /** A compact profile for the analytics header: one string per laboratory. */
    fun standingsReadout(snapshot: Snapshot): List<Pair<String, String>> = snapshot.standings.map { standing ->
        val accuracy = standing.recentAccuracyPct?.let { "$it%" } ?: "—"
        val trendWord = when {
            standing.trend == null -> "n/a"
            standing.trend.plateau -> "plateau"
            standing.trend.trendIsReal -> if (standing.trend.slopePerSession >= 0) "rising" else "falling"
            else -> "flat"
        }
        standing.laboratory.name to "${standing.sessions} sessions · $accuracy · $trendWord"
    }
}
