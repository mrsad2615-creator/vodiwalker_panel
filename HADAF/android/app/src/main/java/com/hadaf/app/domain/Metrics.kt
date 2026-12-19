package com.hadaf.app.domain

import java.text.Normalizer

/** Pure calculations. Durations are elapsed monotonic milliseconds, not wall-clock time. */
object Metrics {
    fun accuracy(correct: Int, total: Int): Double? {
        if (total <= 0 || correct < 0 || correct > total) return null
        return 100.0 * correct / total
    }

    // Five Unicode code points, including spaces, per conventional word. Not language-neutral.
    fun typingWpm(text: String, elapsedMs: Long): Double? {
        if (elapsedMs <= 0 || text.isEmpty()) return null
        val count = text.codePointCount(0, text.length)
        return (count / 5.0) * 60_000.0 / elapsedMs
    }

    // Normalize canonical Unicode and Persian/Arabic variants, preserving ZWNJ and whitespace.
    fun normalizeText(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
        .replace('\u064A', '\u06CC').replace('\u0643', '\u06A9')

    // Standard edit distance, measured in Unicode code points rather than UTF-16 code units.
    fun editDistance(expected: String, actual: String): Int {
        val a = normalizeText(expected).codePoints().toArray()
        val b = normalizeText(actual).codePoints().toArray()
        var previous = IntArray(b.size + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.size + 1)
            current[0] = i + 1
            for (j in b.indices) {
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1)
            }
            previous = current
        }
        return previous[b.size]
    }
}
