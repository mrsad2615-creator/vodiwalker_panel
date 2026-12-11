package com.hadaf.domain.psychometrics.measurement

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Whether the person answered like the model says they should have.
 *
 * Every score in this app assumes a shape: an easier item is likelier to be answered correctly, and
 * that ordering is the person's own estimate. Sometimes a session breaks that shape — a lucky guess
 * string on the hardest items, a careless run on the easiest, a misread instruction. The score is
 * then an average of a pattern the model did not produce, and reporting it without a word about that
 * is the quiet dishonesty this module exists to prevent.
 *
 * Two indices, both standard in Rasch work:
 *
 * - **Outfit** — the mean of standardised squared residuals, sensitive to outliers.
 * - **Infit** — the same, information-weighted, sensitive to the ordinary middle of the session.
 *
 * Both have an expected value of 1. A [Verdict]-level flag fires outside 0.5–1.5, which is the
 * conventional band; the flag is *reported*, never used to delete a score, because a misfit can mean
 * the item bank is wrong, not the person.
 *
 * Sources
 * - Wright, B. D., & Masters, G. N. (1982). *Rating Scale Analysis*. MESA Press: infit/outfit.
 * - Linacre, J. M. (2002). What do infit and outfit, mean-square and standardized mean?
 *   *Rasch Measurement Transactions*, 16(2), 878.
 * - Meijer, R. R., & Sijtsma, K. (2001). Methodology review: evaluating person fit.
 *   *Applied Psychological Measurement*, 25(2), 107–135: the caution that a misfit flag is evidence
 *   about a response pattern, not about a person.
 */
object PersonFit {

    data class Index(
        val infit: Double,
        val outfit: Double,
        val usableResponses: Int,
        val flagged: Boolean,
        val flagsFa: List<String>,
        val flagsEn: List<String>
    ) {
        /** A one-line verdict in the language of the report. */
        fun summaryFa(): String = when {
            !flagged -> "الگوی پاسخ با مدل سازگار است."
            infit < 0.5 -> "پاسخ‌ها بیش از حد منظم‌اند؛ احتمال پاسخ‌دهی از پیش‌دانسته یا آیتم‌های آسان زیاد."
            outfit > 1.5 -> "چند پاسخ پرت الگو را شکسته‌اند؛ نمره با احتیاط خوانده شود."
            else -> "الگو با مدل سازگار نیست؛ نمره گزارش می‌شود اما با پرچم."
        }

        fun summaryEn(): String = when {
            !flagged -> "The response pattern fits the model."
            infit < 0.5 -> "The pattern is too regular: pre-known answers or very easy items are likely."
            outfit > 1.5 -> "A few outlying answers broke the pattern; read the score with care."
            else -> "The pattern does not fit the model; the score is reported, with a flag."
        }
    }

    /**
     * Computes infit and outfit for one person's session.
     *
     * @param responses what they answered.
     * @param items the calibrated items, keyed by id.
     * @param theta the estimate those responses produced.
     */
    fun evaluate(
        responses: List<IrtResponse>,
        items: Map<String, IrtItem>,
        theta: Double,
        model: IrtModel = IrtModel.TWO_PL
    ): Index {
        var outfitNumerator = 0.0
        var outfitDenominator = 0
        var infitNumerator = 0.0
        var infitDenominator = 0.0
        var used = 0

        for (response in responses) {
            val item = items[response.itemId] ?: continue
            val p = IrtMath.probability(item, theta, model).coerceIn(1e-6, 1.0 - 1e-6)
            val variance = p * (1.0 - p)
            if (variance <= 1e-9) continue
            val residual = (if (response.correct) 1.0 else 0.0) - p
            val standardisedSquared = residual * residual / variance
            outfitNumerator += standardisedSquared
            infitNumerator += standardisedSquared * variance
            infitDenominator += variance
            outfitDenominator++
            used++
        }

        if (used == 0) {
            return Index(
                infit = 1.0,
                outfit = 1.0,
                usableResponses = 0,
                flagged = false,
                flagsFa = listOf("پاسخ قابل‌استفاده‌ای برای بررسی الگو نبود."),
                flagsEn = listOf("No usable response to examine the pattern.")
            )
        }

        val outfit = outfitNumerator / outfitDenominator
        val infit = if (infitDenominator <= 1e-9) 1.0 else infitNumerator / infitDenominator

        val flagsFa = mutableListOf<String>()
        val flagsEn = mutableListOf<String>()
        if (infit < 0.5) {
            flagsFa += "infit = ${"%.2f".format(infit)}: نظم بیش از حد."
            flagsEn += "infit = ${"%.2f".format(infit)}: too regular."
        }
        if (infit > 1.5) {
            flagsFa += "infit = ${"%.2f".format(infit)}: پاسخ‌دهی بی‌نظم یا آیتم‌های نامناسب."
            flagsEn += "infit = ${"%.2f".format(infit)}: erratic responding or unsuitable items."
        }
        if (outfit > 1.5) {
            flagsFa += "outfit = ${"%.2f".format(outfit)}: پاسخ‌های پرت."
            flagsEn += "outfit = ${"%.2f".format(outfit)}: outlying answers."
        }

        return Index(
            infit = infit,
            outfit = outfit,
            usableResponses = used,
            flagged = flagsFa.isNotEmpty(),
            flagsFa = flagsFa,
            flagsEn = flagsEn
        )
    }

    /**
     * Guttman errors: pairs where a harder item was answered correctly but an easier one was not.
     * A short session can produce many by chance, which is why this is reported as a count next to
     * the number of comparable pairs rather than as a proportion alone.
     */
    fun guttmanErrors(responses: List<IrtResponse>, items: Map<String, IrtItem>): Pair<Int, Int> {
        val scored = responses.mapNotNull { response ->
            items[response.itemId]?.let { it to response.correct }
        }
        var errors = 0
        var pairs = 0
        for (i in scored.indices) {
            for (j in i + 1 until scored.size) {
                val (firstItem, firstCorrect) = scored[i]
                val (secondItem, secondCorrect) = scored[j]
                if (firstItem.difficulty == secondItem.difficulty) continue
                pairs++
                val (easyCorrect, hardCorrect) = if (firstItem.difficulty < secondItem.difficulty) {
                    firstCorrect to secondCorrect
                } else {
                    secondCorrect to firstCorrect
                }
                if (!easyCorrect && hardCorrect) errors++
            }
        }
        return errors to pairs
    }

    /**
     * A caution index in 0..1: how much of the session is not explained by the difficulty ordering.
     * Above 0.30 the report adds a sentence; it never subtracts points.
     */
    fun cautionIndex(responses: List<IrtResponse>, items: Map<String, IrtItem>): Double {
        val (errors, pairs) = guttmanErrors(responses, items)
        if (pairs == 0) return 0.0
        return (errors.toDouble() / pairs).coerceIn(0.0, 1.0)
    }

    /** Standardised outfit z, for the telemetry panel; capped so one absurd trial cannot dominate. */
    fun outfitZ(index: Index, usable: Int): Double {
        if (usable <= 1) return 0.0
        val numerator = index.outfit - 1.0
        val spread = sqrt(2.0 / usable)
        return (numerator / spread).coerceIn(-10.0, 10.0)
    }

    /** Whether a session's log-likelihood is implausibly high for the estimate — a guessing check. */
    fun logLikelihood(responses: List<IrtResponse>, items: Map<String, IrtItem>, theta: Double): Double {
        var total = 0.0
        for (response in responses) {
            val item = items[response.itemId] ?: continue
            val p = IrtMath.probability(item, theta, IrtModel.TWO_PL).coerceIn(1e-6, 1.0 - 1e-6)
            total += ln(if (response.correct) p else 1.0 - p)
        }
        return total
    }

    /** Convenience for the UI: is the pattern worth a sentence? */
    fun needsCaution(index: Index, caution: Double): Boolean = index.flagged || caution > 0.30 || abs(index.infit - 1.0) > 0.5
}
