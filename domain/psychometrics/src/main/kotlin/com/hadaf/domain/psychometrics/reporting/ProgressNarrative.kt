package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.model.BilingualText

/**
 * The paragraph a person actually reads.
 *
 * Numbers on a screen are evidence; a paragraph is what turns evidence into a decision. This
 * assembles one from facts that have already been computed elsewhere — a trend, an effort verdict, a
 * quality verdict, an adherence report, a stage change — and it obeys three rules:
 *
 * 1. **Bad news first.** A flagged session leads. A reader who stops after one sentence must not
 *    have read only the good part.
 * 2. **No number without its unit of comparison.** "Improved" is never printed alone; improved
 *    relative to what, over how many sessions, against what noise.
 * 3. **The boundary last, always.** Every narrative ends with what the app cannot claim.
 *
 * Sources
 * - Jacobson & Truax (1991) for the reliable-change language.
 * - Kintsch (1998): a reader builds a situation model, so a narrative that contradicts the numbers
 *   is worse than no narrative.
 */
object ProgressNarrative {

    data class Stage(val name: BilingualText, val index: Int, val total: Int)

    data class Inputs(
        val stage: Stage,
        val stageAdvanced: Boolean,
        val stageHeld: Boolean,
        val trendReal: Boolean,
        val trendSlopePerSession: Double,
        val sessionsInWindow: Int,
        val noise: Double,
        val effortSufficient: Boolean,
        val qualityUsable: Boolean,
        val daysSinceLast: Long?,
        val cadencePerWeek: Double,
        val accuracyPct: Int,
        val barPct: Int
    )

    data class Narrative(val sentences: List<BilingualText>) {
        fun fa(): String = sentences.joinToString(" ") { it.fa }
        fun en(): String = sentences.joinToString(" ") { it.en }
    }

    private val boundary = BilingualText(
        "این ابزار مهارت‌های تمرین‌شده را می‌سنجد؛ دربارهٔ هوش، استعداد یا تشخیص بالینی چیزی نمی‌گوید.",
        "This tool measures the trained skills; it says nothing about intelligence, aptitude or a clinical diagnosis."
    )

    fun compose(inputs: Inputs): Narrative {
        val sentences = mutableListOf<BilingualText>()

        // 1. Bad news first, in the order that changes what the person should do next.
        if (!inputs.effortSufficient) {
            sentences += BilingualText(
                "این جلسه با کوشش کافی انجام نشد؛ نمره‌اش نمایش داده می‌شود ولی مرحله را جابه‌جا نمی‌کند.",
                "This session was not completed with sufficient effort; the score is shown but it does not move the stage."
            )
        }
        if (!inputs.qualityUsable) {
            sentences += BilingualText(
                "الگوی زمان واکنش این جلسه قابل اتکا نبود (پیش‌دستی یا لغزش)؛ اندازه‌گیری تکرار شود.",
                "The reaction-time pattern of this session was not trustworthy (anticipation or lapses); the measurement should be repeated."
            )
        }

        // 2. The stage, with the exact bar it had to clear.
        when {
            inputs.stageAdvanced -> sentences += BilingualText(
                "مرحلهٔ ${inputs.stage.name.fa} با دقت ${inputs.accuracyPct}٪ در برابر استاندارد ${inputs.barPct}٪ پاس شد؛ مرحلهٔ ${inputs.stage.index + 1} از ${inputs.stage.total} باز شد.",
                "Stage ${inputs.stage.name.en} cleared with ${inputs.accuracyPct}% against a ${inputs.barPct}% bar; stage ${inputs.stage.index + 1} of ${inputs.stage.total} is open."
            )
            inputs.stageHeld -> sentences += BilingualText(
                "دقت ${inputs.accuracyPct}٪ به استاندارد ${inputs.barPct}٪ نرسید؛ مرحله باز می‌ماند و دشواری یک پله کوتاه‌تر پیشنهاد می‌شود.",
                "Accuracy ${inputs.accuracyPct}% did not reach the ${inputs.barPct}% bar; the stage stays open and one step easier is suggested."
            )
            else -> sentences += BilingualText(
                "این جلسه تمرینی بود و روی نردبان اثری ندارد.",
                "This was a practice session and has no effect on the path."
            )
        }

        // 3. The trend, with its own noise attached.
        if (inputs.sessionsInWindow >= 3) {
            val direction = if (inputs.trendSlopePerSession >= 0) "بهبود" else "افت"
            val directionEn = if (inputs.trendSlopePerSession >= 0) "improvement" else "decline"
            sentences += if (inputs.trendReal) {
                BilingualText(
                    "در ${inputs.sessionsInWindow} جلسهٔ اخیر، $direction به اندازهٔ خطای ابزار (${inputs.noise.toInt()} واحد) از خطا بزرگ‌تر است.",
                    "Across the last ${inputs.sessionsInWindow} sessions the $directionEn exceeds the instrument's own error (${inputs.noise.toInt()} units)."
                )
            } else {
                BilingualText(
                    "در ${inputs.sessionsInWindow} جلسهٔ اخیر، تغییر داخل خطای ابزار (${inputs.noise.toInt()} واحد) است؛ فعلاً روندی خوانده نمی‌شود.",
                    "Across the last ${inputs.sessionsInWindow} sessions the change sits inside the instrument's error (${inputs.noise.toInt()} units); no trend is read yet."
                )
            }
        } else {
            sentences += BilingualText(
                "برای خواندن روند دست‌کم سه جلسه لازم است؛ فعلاً فقط همین جلسه توصیف می‌شود.",
                "A trend needs at least three sessions; for now only this session is described."
            )
        }

        // 4. Adherence, said without moralising.
        val days = inputs.daysSinceLast
        if (days != null && days > 7) {
            sentences += BilingualText(
                "فاصله از جلسهٔ قبل ${days} روز است؛ پیش از ادامهٔ مرحله، یک جلسهٔ کوتاه برای گرم‌شدن.",
                "It has been $days days since the last session; before continuing the stage, run one short session."
            )
        } else if (inputs.cadencePerWeek > 0.0) {
            sentences += BilingualText(
                "ریتم فعلی ${"%.1f".format(inputs.cadencePerWeek)} جلسه در هفته است.",
                "The current cadence is ${"%.1f".format(inputs.cadencePerWeek)} sessions per week."
            )
        }

        sentences += boundary
        return Narrative(sentences)
    }

    /** The boundary on its own, for screens that only need the caveat. */
    fun boundary(): BilingualText = boundary

    /** Whether the narrative contains anything beyond the stage line and the caveat. */
    fun hasSubstance(narrative: Narrative): Boolean = narrative.sentences.size > 2

    /** A short headline for a card, in the reader's language. */
    fun headline(inputs: Inputs): BilingualText = when {
        !inputs.effortSufficient || !inputs.qualityUsable ->
            BilingualText("این جلسه اندازه‌گیری نبود", "This session was not a measurement")
        inputs.stageAdvanced ->
            BilingualText("مرحله پاس شد", "Stage cleared")
        inputs.stageHeld ->
            BilingualText("مرحله باز ماند", "Stage held")
        else -> BilingualText("جلسهٔ تمرینی ثبت شد", "Practice session recorded")
    }
}
