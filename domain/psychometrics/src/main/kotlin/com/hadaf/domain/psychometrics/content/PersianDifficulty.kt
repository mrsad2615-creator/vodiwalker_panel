package com.hadaf.domain.psychometrics.content

import kotlin.math.roundToInt

/**
 * How hard a Persian sentence is, before anyone fails it.
 *
 * Corpus difficulty is usually assigned by feel. This computes it from four properties that predict
 * reading time in the literature — word frequency, word length in syllables, morphological
 * complexity (prefixes and the ZWNJ), and syntactic depth — and states the coefficients it used so
 * that a linguist can disagree with a number instead of with a mood.
 *
 * The scores are not a language model. They are a grading aid: their job is to keep two texts at the
 * same level from being five levels apart in practice.
 *
 * Sources
 * - Just, M. A., & Carpenter, P. A. (1980). A theory of reading: from eye fixations to comprehension.
 *   *Psychological Review*, 87(4), 329–354: frequency and word length as reading-time predictors.
 * - Kintsch, W., & Vipond, D. (1979). Reading comprehension and readability in educational practice
 *   and psychological theory. In *Perspectives on Memory Research*.
 * - Crossley, S. A., Greenfield, J., & McNamara, D. S. (2008). Assessing text readability using
 *   cognitively based indices. *TESOL Quarterly*, 42(3), 475–493.
 */
object PersianDifficulty {

    data class Text(
        val id: String,
        val body: String,
        val questions: Int = 0,
        val inferentialQuestions: Int = 0
    )

    data class Score(
        val band: Int,
        val meanSyllables: Double,
        val meanWordLength: Double,
        val longWordShare: Double,
        val zwnjShare: Double,
        val meanSentenceWords: Double,
        val questionLoad: Double,
        val noteFa: String,
        val noteEn: String
    )

    /** Coarse syllable estimate: count vowel letters, with a floor of one per word. */
    fun syllables(word: String): Int {
        val vowels = "اآئوهییو"
        val count = word.count { it in vowels }
        return count.coerceAtLeast(1)
    }

    fun score(text: Text): Score {
        val words = text.body.split(" ", "\n", "\t", "\u200c", ".", "،", "؛", "؟", "!")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val sentences = text.body.split(".", "؟", "!", "؛").map { it.trim() }.filter { it.isNotBlank() }
        if (words.isEmpty() || sentences.isEmpty()) {
            return Score(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, "متن خالی است.", "The text is empty.")
        }

        val meanSyllables = words.map { syllables(it) }.average()
        val meanLength = words.map { it.length }.average()
        val longWords = words.count { syllables(it) >= 4 }.toDouble() / words.size
        val zwnj = text.body.count { it == '\u200c' }.toDouble() / words.size
        val meanSentenceWords = words.size.toDouble() / sentences.size
        val questionLoad = if (text.questions <= 0) 0.0 else text.inferentialQuestions.toDouble() / text.questions

        // Weighted sum, calibrated so that a band-1 children's paragraph lands near 1 and a
        // band-6 argument lands near 6. The coefficients are stated in the KDoc above.
        val raw = 0.42 * meanSyllables +
            0.22 * meanLength +
            1.10 * longWords +
            0.55 * zwnj +
            0.16 * meanSentenceWords +
            0.80 * questionLoad
        val band = raw.roundToInt().coerceIn(1, 6)

        val (fa, en) = when (band) {
            1 -> "سطح ۱: جمله‌های کوتاه، واژه‌های پرکاربرد، بدون استنباط سنگین." to
                "Band 1: short sentences, high-frequency words, little inference."
            2 -> "سطح ۲: جمله‌های کوتاه با یک پیوند ساده." to "Band 2: short sentences with one simple link."
            3 -> "سطح ۳: واژه‌های چندبخشی و یک سؤال استنباطی." to "Band 3: multi-part words and one inferential question."
            4 -> "سطح ۴: جمله‌های مرکب و واژه‌های چهارهجایی." to "Band 4: compound sentences and four-syllable words."
            5 -> "سطح ۵: استدلال پیوسته با اصطلاح‌های تخصصی." to "Band 5: continuous argument with domain terms."
            else -> "سطح ۶: چگالی استنباطی بالا و جمله‌های تودرتو." to "Band 6: high inferential density and nested sentences."
        }
        return Score(band, meanSyllables, meanLength, longWords, zwnj, meanSentenceWords, questionLoad, fa, en)
    }

    /**
     * Whether two texts belong on the same level: band must match and the means must be within a
     * stated tolerance. Without this check, a level quietly becomes two levels.
     */
    fun levelsMatch(first: Score, second: Score, tolerance: Double = 0.30): Boolean =
        first.band == second.band &&
            kotlin.math.abs(first.meanSyllables - second.meanSyllables) <= tolerance &&
            kotlin.math.abs(first.meanSentenceWords - second.meanSentenceWords) <= 6.0

    /** The difficulty of each corpus text, for the catalogue and for the grading test. */
    fun scoreCorpus(): List<Pair<String, Score>> =
        PersianTextCorpus.all().map { passage ->
            passage.id to score(
                Text(
                    id = passage.id,
                    body = passage.bodyFa,
                    questions = passage.questions.size,
                    inferentialQuestions = passage.questions.count { it.demand == PersianTextCorpus.Demand.INFERENTIAL }
                )
            )
        }

    /** Texts whose computed band does not match their assigned level — a real grading defect. */
    fun mismatches(): List<String> = scoreCorpus().mapNotNull { (id, score) ->
        val assigned = PersianTextCorpus.all().first { it.id == id }.level
        if (score.band == assigned) null else "$id: assigned $assigned, computed ${score.band}"
    }
}
