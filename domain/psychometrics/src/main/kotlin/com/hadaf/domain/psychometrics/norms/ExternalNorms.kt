package com.hadaf.domain.psychometrics.norms

import com.hadaf.domain.psychometrics.measurement.StandardScoreScale

/**
 * External reference values, for the few protocols that have published ones.
 *
 * The app ships no local norms, and this file does not change that. What it does is let a span be
 * reported on the same M = 100, SD = 15 scale as everything else *by comparison with the published
 * reference sample* — and say so, in the same sentence, every time.
 *
 * Only protocols with a defensible published mean and SD are listed. A pattern-memory score has no
 * such table in the literature this build can cite, so it stays a raw score with a bar; inventing a
 * mean for it would be the exact dishonesty the rest of the measurement layer avoids.
 *
 * Sources
 * - Wechsler, D. (2008). *WAIS-IV Administration and Scoring Manual*. Pearson. Digit span forward
 *   and backward scaled scores, whose reference sample means and SDs are used here.
 * - Baddeley, A. D. (2012). Working memory: theories, models, and controversies. *Annual Review of
 *   Psychology*, 63, 1–29. Forward and backward span are separate reference distributions.
 */
object ExternalNorms {

    /** A published reference distribution for a raw score. */
    data class Reference(
        val protocolCode: String,
        val meanRaw: Double,
        val sdRaw: Double,
        val citation: String,
        val caveatFa: String,
        val caveatEn: String
    )

    /**
     * The two span references.
     *
     * The means are the adult digit-span means reported by Wechsler (2008) and reproduced across the
     * wider literature; the SDs are deliberately the wider of the published values, because a
     * narrower reference makes every user look extreme.
     */
    val references: List<Reference> = listOf(
        Reference(
            protocolCode = "MEM_FORWARD_SPAN",
            meanRaw = 6.5,
            sdRaw = 1.3,
            citation = "Wechsler (2008), WAIS-IV digit span",
            caveatFa = "مرجعِ نمونهٔ خارجی است، نه نرمِ محلیِ این دستگاه.",
            caveatEn = "An external reference sample, not a local norm for this device."
        ),
        Reference(
            protocolCode = "MEM_BACKWARD_SPAN",
            meanRaw = 4.7,
            sdRaw = 1.2,
            citation = "Wechsler (2008), WAIS-IV digit span backward",
            caveatFa = "فراخنای معکوس توزیع جداگانه دارد؛ با رو-به-جلو جمع نمی‌شود.",
            caveatEn = "Backward span has its own distribution and is never pooled with forward."
        )
    )

    data class Standardised(
        val standardScore: Double,
        val percentile: Double,
        val citation: String,
        val caveatFa: String,
        val caveatEn: String
    )

    /**
     * @return null when the protocol has no published reference — which is the honest answer for
     *   most of the catalogue.
     */
    fun standardise(protocolCode: String, rawScore: Double): Standardised? {
        val reference = references.firstOrNull { it.protocolCode == protocolCode } ?: return null
        val z = (rawScore - reference.meanRaw) / reference.sdRaw
        val standardScore = (StandardScoreScale.MEAN + StandardScoreScale.SD * z).coerceIn(40.0, 160.0)
        return Standardised(
            standardScore = standardScore,
            percentile = StandardScoreScale.percentile(standardScore),
            citation = reference.citation,
            caveatFa = reference.caveatFa,
            caveatEn = reference.caveatEn
        )
    }

    /** Protocols that can be shown on the standard scale at all. */
    fun hasReference(protocolCode: String): Boolean = references.any { it.protocolCode == protocolCode }
}
