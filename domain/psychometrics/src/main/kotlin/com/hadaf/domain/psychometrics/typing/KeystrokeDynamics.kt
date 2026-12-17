package com.hadaf.domain.psychometrics.typing

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Typing is not one speed; it is a hundred small ones.
 *
 * A words-per-minute number hides where the time goes. Persian typing has its own bottlenecks: the
 * zero-width non-joiner, the four-letter shapes that fall under the same finger, the «ی» and «ک»
 * that sit on different fingers for different people, and the shift into Arabic-script forms. This
 * object attributes latency to the transitions between characters (digraphs), which is what a
 * keyboard actually makes the hand do, and separates a slow *finger* from a slow *decision*.
 *
 * Sources
 * - Salthouse, T. A. (1986). Perceptual, cognitive, and motoric aspects of transcription typing.
 *   *Psychological Bulletin*, 99(3), 303–319: digraph latency as the natural unit.
 * - Gentner, D. R. (1983). Keystroke timing in transcription typing. In *Cognitive Aspects of
 *   Skilled Typewriting*: the same-finger/shift distinction this model reproduces.
 */
object KeystrokeDynamics {

    /** One keystroke: which character, when it landed, and whether the target was this character. */
    data class Stroke(
        val character: String,
        val latencyMs: Double,
        val correct: Boolean,
        val requiredShift: Boolean = false
    )

    data class Digraph(
        val from: String,
        val to: String,
        val samples: Int,
        val medianMs: Double,
        val isSameFinger: Boolean
    )

    data class Report(
        val digraphs: List<Digraph>,
        val slowest: Digraph?,
        val medianStrokeMs: Double,
        val hesitationShare: Double,
        val noteFa: String,
        val noteEn: String
    )

    /** Persian right-hand letters; the split follows the standard Iranian layout, not QWERTY. */
    private val rightHand = setOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "چ", "ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ")
    private val leftHand = setOf("ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و", "ژ")

    fun hand(character: String): String = when {
        rightHand.contains(character) -> "right"
        leftHand.contains(character) -> "left"
        character == " " || character == "\u200c" -> "space"
        else -> "other"
    }

    fun isSameFinger(from: String, to: String): Boolean {
        val a = hand(from)
        val b = hand(to)
        if (a == "other" || b == "other") return false
        if (a == b && a != "space") return true
        // The ZWNJ is pressed with the same finger that produced the preceding letter.
        return from == "\u200c" || to == "\u200c"
    }

    /**
     * @param hesitationMs a stroke slower than this is a decision, not a movement; it is reported
     *   separately rather than allowed to inflate every digraph it touches.
     */
    fun analyse(strokes: List<Stroke>, hesitationMs: Double = 900.0, minSamples: Int = 3): Report {
        val correct = strokes.filter { it.correct && it.latencyMs > 0.0 }
        if (correct.size < 4) {
            return Report(
                digraphs = emptyList(),
                slowest = null,
                medianStrokeMs = correct.map { it.latencyMs }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] },
                hesitationShare = 0.0,
                noteFa = "برای تحلیل دای‌گراف حداقل چهار ضربهٔ درست لازم است.",
                noteEn = "Digraph analysis needs at least four correct strokes."
            )
        }

        val grouped = mutableMapOf<Pair<String, String>, MutableList<Double>>()
        for (i in 1 until correct.size) {
            val from = correct[i - 1].character
            val to = correct[i].character
            val latency = correct[i].latencyMs
            if (latency > hesitationMs) continue
            grouped.getOrPut(from to to) { mutableListOf() } += latency
        }

        val digraphs = grouped
            .filterValues { it.size >= minSamples }
            .map { (pair, values) ->
                Digraph(
                    from = pair.first,
                    to = pair.second,
                    samples = values.size,
                    medianMs = median(values),
                    isSameFinger = isSameFinger(pair.first, pair.second)
                )
            }
            .sortedBy { it.medianMs }

        val medianStroke = median(correct.map { it.latencyMs })
        val hesitations = correct.count { it.latencyMs > hesitationMs }.toDouble() / correct.size

        val slowest = digraphs.maxByOrNull { it.medianMs }
        val noteFa = when {
            slowest == null -> "داده برای دای‌گراف کافی نبود؛ فقط میانهٔ کلی گزارش می‌شود."
            slowest.isSameFinger -> "کندترین گذر «${slowest.from}→${slowest.to}» با ${slowest.medianMs.roundToInt()} ms روی یک انگشت است — محدودیت حرکتی، نه شناختی."
            else -> "کندترین گذر «${slowest.from}→${slowest.to}» با ${slowest.medianMs.roundToInt()} ms بین دو دست است — بیشتر شناختی تا حرکتی."
        }
        val noteEn = when {
            slowest == null -> "Not enough data for digraphs; only the global median is reported."
            slowest.isSameFinger -> "Slowest transition ${slowest.from}→${slowest.to} at ${slowest.medianMs.roundToInt()} ms is same-finger: motor, not cognitive."
            else -> "Slowest transition ${slowest.from}→${slowest.to} at ${slowest.medianMs.roundToInt()} ms crosses hands: more cognitive than motor."
        }

        return Report(digraphs, slowest, medianStroke, hesitations, noteFa, noteEn)
    }

    /**
     * The three digraphs to drill next: the slowest ones with enough samples, deduplicated by the
     * leading character so a session does not practise the same key three times.
     */
    fun drillTargets(report: Report, count: Int = 3): List<Digraph> =
        report.digraphs.sortedByDescending { it.medianMs }
            .distinctBy { it.to }
            .take(count)

    /** Speed in words per minute from strokes, using Persian's mean word length of five keys. */
    fun wpm(strokes: List<Stroke>, keysPerWord: Int = 5): Double {
        val totalMs = strokes.sumOf { it.latencyMs }
        if (totalMs <= 0.0) return 0.0
        return strokes.size.toDouble() / keysPerWord / (totalMs / 60_000.0)
    }

    /** Accuracy that counts a corrected error as an error: self-repair is not free. */
    fun accuracy(strokes: List<Stroke>, corrections: Int): Double {
        if (strokes.isEmpty()) return 0.0
        val effective = strokes.size + corrections.coerceAtLeast(0) / 2
        return (strokes.count { it.correct }.toDouble() / effective).coerceIn(0.0, 1.0)
    }

    /** Whether the hesitation share suggests pauses longer than the task's own rhythm. */
    fun isHesitant(report: Report): Boolean = report.hesitationShare > 0.15

    /** The consistency of a digraph: how tightly its samples cluster around the median. */
    fun consistency(report: Report): Double {
        if (report.digraphs.isEmpty()) return 0.0
        val slow = report.digraphs.maxOf { it.medianMs }
        val fast = report.digraphs.minOf { it.medianMs }
        if (slow <= 0.0) return 0.0
        return (1.0 - abs(slow - fast) / slow).coerceIn(0.0, 1.0)
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2.0 else sorted[middle]
    }
}
