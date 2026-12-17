package com.hadaf.domain.psychometrics.memory

import com.hadaf.domain.psychometrics.model.BilingualText
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The MEMORY laboratory's domain side.
 *
 * Eight protocols, one trial format each, all deterministic from a seed so a session can be
 * replayed from its log — the same rule the other four laboratories follow.
 *
 * Why these eight: they are the ones with a defensible construct and a century of use, and they
 * are the ones that need different *scoring* from each other. A tenth forward-span variant would
 * add a screen and no measurement.
 *
 * Sources
 * - Miller, G. A. (1956). The magical number seven, plus or minus two. *Psychological Review*,
 *   63(2), 81–97. The span task's origin, and why a span is reported as a count, never a percentage.
 * - Baddeley, A. D. (2012). Working memory: theories, models, and controversies. *Annual Review
 *   of Psychology*, 63, 1–29. Forward vs backward span measure different things; the app must not
 *   present backward span as "harder forward span".
 * - Wechsler, D. (2008). *WAIS-IV*. Pearson. The two-trials-per-level, discontinue-after-two-failures
 *   staircase implemented in [SpanScorer].
 * - Murdock, B. B. (1962). The serial position effect of free recall. *Journal of Experimental
 *   Psychology*, 64(5), 482–488. The primacy/recency bins in [SerialPositionScorer].
 * - Nairne, J. S. (2002). The myth of the encoding-retrieval match. *Memory*, 10(5–6), 389–395.
 *   Why paired associates are scored as a proportion, not as a summed score.
 * - Einstein, G. O., & McDaniel, M. A. (1990). Normal aging and prospective memory. *JEP: LMC*,
 *   16(4), 717–726. Event-based intention, and the false-alarm rate that must accompany it.
 * - Nissen, M. J., & Bullemer, P. (1987). Attentional requirements of learning. *Cognitive
 *   Psychology*, 19(1), 1–32. The SRT paradigm behind [SequenceLearningScorer].
 */

/** One of the eight MEMORY protocols. */
enum class MemoryProtocolId(val code: String) {
    VERBAL_FORWARD_SPAN("MEM_FORWARD_SPAN"),
    VERBAL_BACKWARD_SPAN("MEM_BACKWARD_SPAN"),
    PAIRED_ASSOCIATES("MEM_PAIRED_ASSOCIATES"),
    DELAYED_FREE_RECALL("MEM_DELAYED_FREE_RECALL"),
    PROSPECTIVE_MEMORY("MEM_PROSPECTIVE"),
    SEQUENCE_LEARNING("MEM_SEQUENCE_LEARNING"),
    PATTERN_MEMORY("MEM_PATTERN_MEMORY"),
    RUNNING_UPDATING("MEM_RUNNING_UPDATING")
}

/** What a protocol is meant to measure — one construct per protocol, no overlap. */
enum class MemoryConstruct {
    VERBAL_SHORT_TERM,
    VERBAL_WORKING_MEMORY,
    ASSOCIATIVE_LEARNING,
    EPISODIC_RECALL,
    PROSPECTIVE_INTENTION,
    IMPLICIT_SEQUENCE_LEARNING,
    VISUOSPATIAL_SHORT_TERM,
    WORKING_MEMORY_UPDATING
}

/**
 * A protocol's public description, in both languages, with its source.
 *
 * The ladder needs [minLength] and [maxLength] to ramp: the same 36-stage ladder that governs
 * the other laboratories sets the presentation length here, so a stage is a difficulty and a
 * number at once.
 */
data class MemoryProtocolSpec(
    val id: MemoryProtocolId,
    val title: BilingualText,
    val construct: MemoryConstruct,
    val description: BilingualText,
    val trialCount: Int,
    val estimatedMinutes: Int,
    val minLength: Int,
    val maxLength: Int,
    val citation: String
)

/** One trial, in whatever shape its protocol needs. */
sealed interface MemoryTrialSpec {
    val trialIndex: Int
    val protocol: MemoryProtocolId

    /** Ordered recall of a token list; [backward] asks for the reverse order. */
    data class Span(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val tokens: List<String>,
        val backward: Boolean,
        val presentationMsPerToken: Long
    ) : MemoryTrialSpec

    /** Study a pair, then recall [target] when [cue] is shown. */
    data class Pair(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val cue: String,
        val target: String,
        val studyMs: Long
    ) : MemoryTrialSpec

    /** Study [words] for [studyMs], then reproduce as many as possible. */
    data class FreeRecall(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val words: List<String>,
        val studyMs: Long
    ) : MemoryTrialSpec

    /** Hold an intention across [fillerStream]; the window opens at [triggerIndex]. */
    data class Prospective(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val intention: BilingualText,
        val fillerStream: List<Int>,
        val triggerIndex: Int,
        val windowMs: Long
    ) : MemoryTrialSpec

    /** SRT blocks: the same repeating order in structured blocks, random in between. */
    data class Sequence(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val positions: List<Int>,
        val isStructured: Boolean
    ) : MemoryTrialSpec

    /** [litCells] of a [gridSize]×[gridSize] grid are the study set. */
    data class Pattern(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val litCells: Set<Int>,
        val gridSize: Int,
        val studyMs: Long
    ) : MemoryTrialSpec

    /** Keep the last [windowSize] items of [stream]; answer whether [probe] was among them. */
    data class Updating(
        override val trialIndex: Int,
        override val protocol: MemoryProtocolId,
        val stream: List<String>,
        val windowSize: Int,
        val probe: String,
        val probeWasInWindow: Boolean
    ) : MemoryTrialSpec
}

/** A span attempt: one level, two trials, pass or fail. */
data class SpanAttempt(val level: Int, val correct: Boolean)

/**
 * Span scoring and the staircase around it.
 *
 * Rule (WAIS-IV): two trials per level; a level is passed with at least one correct; the test
 * discontinues when both trials at a level fail; span is the highest passed level.
 */
object SpanScorer {

    data class Outcome(
        val span: Int,
        val trialsAdministered: Int,
        val hits: Int,
        val discontinued: Boolean,
        val standardError: Double
    ) {
        val accuracy: Double get() = if (trialsAdministered == 0) 0.0 else hits.toDouble() / trialsAdministered
    }

    fun score(attempts: List<SpanAttempt>): Outcome {
        if (attempts.isEmpty()) return Outcome(0, 0, 0, false, Double.POSITIVE_INFINITY)

        val byLevel = attempts.groupBy { it.level }.toSortedMap()
        var span = 0
        var discontinued = false
        for ((level, group) in byLevel) {
            if (group.size >= 2 && group.count { !it.correct } >= 2) {
                discontinued = true
                break
            }
            if (group.any { it.correct }) span = maxOf(span, level)
        }
        val hits = attempts.count { it.correct }
        // The standard error of a span is not binomial: a span is an ordinal level, and the
        // published standard error of a forward-span estimate is close to 1 item. Reporting
        // accuracy's binomial SE here would understate the uncertainty by an order of magnitude.
        return Outcome(
            span = span,
            trialsAdministered = attempts.size,
            hits = hits,
            discontinued = discontinued,
            standardError = 1.0
        )
    }

    /** The next level to administer, or null when the staircase has ended. */
    fun nextLevel(attempts: List<SpanAttempt>): Int? {
        if (attempts.isEmpty()) return 2
        val byLevel = attempts.groupBy { it.level }
        val level = byLevel.keys.max()
        val group = byLevel.getValue(level)
        if (group.size < 2) return level
        if (group.all { !it.correct }) return null
        return level + 1
    }
}

/**
 * Serial position: the first third, the middle, the last third of the study list.
 *
 * Primacy and recency are the two facts a free-recall curve can show, and they point at
 * different things — rehearsal versus a still-live short-term trace. Reporting one number hides
 * both.
 */
object SerialPositionScorer {

    data class Curve(val primacy: Double, val middle: Double, val recency: Double) {
        /** A flat curve is the signature of a list the person never organised. */
        val isFlat: Boolean get() = abs(primacy - recency) < 0.10 && abs(middle - (primacy + recency) / 2.0) < 0.10
    }

    fun curve(studied: List<String>, recalled: Collection<String>): Curve {
        if (studied.isEmpty()) return Curve(0.0, 0.0, 0.0)
        val recalledSet = recalled.map { it.trim() }.toSet()
        val n = studied.size
        val third = (n / 3.0)
        val primacyBin = studied.take(maxOf(1, (third + 0.5).toInt()))
        val recencyBin = studied.takeLast(maxOf(1, (third + 0.5).toInt()))
        val middleBin = studied.drop(primacyBin.size).dropLast(recencyBin.size)
        fun rate(bin: List<String>): Double =
            if (bin.isEmpty()) 0.0 else bin.count { it in recalledSet }.toDouble() / bin.size
        return Curve(rate(primacyBin), rate(middleBin), rate(recencyBin))
    }
}

/** Recall proportions, with the correction for guessing a free-recall list cannot have. */
object RecallScorer {

    /**
     * @param falseAlarms intrusions — words that were never studied. In free recall they are the
     *   most informative error type: they show the list was organised around a wrong theme.
     */
    fun score(studied: Int, recalled: Int, falseAlarms: Int = 0): Double {
        if (studied <= 0) return 0.0
        val hits = (recalled - falseAlarms).coerceAtLeast(0)
        return (hits.toDouble() / studied).coerceIn(0.0, 1.0)
    }
}

/** Event-based prospective memory: did the intention survive the filler task? */
object ProspectiveScorer {

    data class Outcome(val hit: Boolean, val falseAlarms: Int, val correctRejections: Int) {
        /** A hit is only worth something if it came without pressing everywhere. */
        val calibrated: Boolean get() = hit && falseAlarms <= 1
    }

    fun score(triggerPresented: Boolean, respondedInWindow: Boolean, falseAlarms: Int, fillerTrials: Int): Outcome =
        Outcome(
            hit = triggerPresented && respondedInWindow,
            falseAlarms = falseAlarms,
            correctRejections = (fillerTrials - falseAlarms).coerceAtLeast(0)
        )
}

/**
 * Implicit sequence learning: reaction time on structured blocks minus random blocks.
 *
 * A positive index means the person got faster where the sequence repeated — learning they cannot
 * report. It is deliberately *not* reported as a percentage: there is no item to be right about.
 */
object SequenceLearningScorer {

    fun learningIndex(structuredRtMs: List<Double>, randomRtMs: List<Double>): Double {
        if (structuredRtMs.isEmpty() || randomRtMs.isEmpty()) return 0.0
        val structured = structuredRtMs.average()
        val random = randomRtMs.average()
        // Normalised by the random block, so a slow responder and a fast one are comparable.
        return if (random <= 0.0) 0.0 else (random - structured) / random
    }

    /** Reliability of the index from trial-level variability; SE of the mean difference. */
    fun standardError(structuredRtMs: List<Double>, randomRtMs: List<Double>): Double {
        fun variance(values: List<Double>): Double {
            if (values.size < 2) return Double.NaN
            val mean = values.average()
            return values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        }
        val v1 = variance(structuredRtMs)
        val v2 = variance(randomRtMs)
        if (v1.isNaN() || v2.isNaN()) return Double.POSITIVE_INFINITY
        return sqrt(v1 / structuredRtMs.size + v2 / randomRtMs.size)
    }
}

/** Running memory: keep the last [windowSize] items, answer about one of them. */
object UpdatingScorer {
    fun accuracy(responses: List<Boolean>): Double =
        if (responses.isEmpty()) 0.0 else responses.count { it }.toDouble() / responses.size
}

/**
 * Deterministic trial generation.
 *
 * Same seed, same session — which is what makes a disputed result re-openable, and what lets a
 * test assert a sequence instead of a count.
 */
object MemoryTrialGenerator {

    /** 44 concrete Persian nouns: short, high frequency, no homographs, no ZWNJ. */
    val PERSIAN_WORDS: List<String> = listOf(
        "کتاب", "پنجره", "دریا", "نان", "میز", "چراغ", "باران", "کلید",
        "گل", "سنگ", "رود", "اسب", "ماه", "برف", "دیوار", "قاشق",
        "چای", "پل", "شمع", "کوه", "پنیر", "دفتر", "آینه", "قلم",
        "سیب", "خانه", "راه", "ابر", "خاک", "تخم", "زنبور", "کفش",
        "پرچم", "ساعت", "نمک", "تیغ", "عسل", "چوب", "پول", "مرغ",
        "شیر", "برگ", "آب", "دست"
    )

    private val letterBank = listOf("ب", "پ", "ت", "د", "ک", "گ", "م", "ن", "س", "ش", "ر", "ل")

    fun generate(
        protocol: MemoryProtocolId,
        trialCount: Int,
        seed: Long,
        length: Int = 4
    ): List<MemoryTrialSpec> {
        val rng = Random(seed)
        val safeLength = length.coerceIn(2, 12)
        return when (protocol) {
            MemoryProtocolId.VERBAL_FORWARD_SPAN ->
                List(trialCount) { index -> spanTrial(protocol, index, safeLength, backward = false, rng = rng) }

            MemoryProtocolId.VERBAL_BACKWARD_SPAN ->
                List(trialCount) { index -> spanTrial(protocol, index, safeLength, backward = true, rng = rng) }

            MemoryProtocolId.PAIRED_ASSOCIATES -> {
                val pairs = PERSIAN_WORDS.shuffled(rng).take(maxOf(2, safeLength))
                    .zip(PERSIAN_WORDS.shuffled(Random(seed + 7)).take(maxOf(2, safeLength)))
                List(trialCount) { index ->
                    val pair = pairs[index % pairs.size]
                    MemoryTrialSpec.Pair(
                        trialIndex = index,
                        protocol = protocol,
                        cue = pair.first,
                        target = pair.second,
                        studyMs = 2200L + 180L * safeLength
                    )
                }
            }

            MemoryProtocolId.DELAYED_FREE_RECALL -> {
                val words = PERSIAN_WORDS.shuffled(rng).take((safeLength * 2).coerceIn(4, 20))
                List(trialCount) { index ->
                    MemoryTrialSpec.FreeRecall(
                        trialIndex = index,
                        protocol = protocol,
                        words = words,
                        studyMs = 900L + 420L * safeLength
                    )
                }
            }

            MemoryProtocolId.PROSPECTIVE_MEMORY -> {
                val total = (safeLength * 5).coerceIn(12, 40)
                val trigger = rng.nextInt(total / 3, (total * 2) / 3 + 1)
                // Digits 0..8 everywhere, and a single 9 at the trigger slot: one unambiguous
                // target, so a false alarm cannot be an honest confusion with a second 9.
                val stream = List(total) { rng.nextInt(0, 9) }.toMutableList().also { it[trigger] = 9 }
                List(trialCount) { index ->
                    MemoryTrialSpec.Prospective(
                        trialIndex = index,
                        protocol = protocol,
                        intention = BilingualText(
                            "هر وقت عدد ۹ آمد، فوراً دکمهٔ نشانه را بزن.",
                            "Whenever the digit 9 appears, tap the marker at once."
                        ),
                        fillerStream = stream,
                        triggerIndex = trigger,
                        windowMs = 1200L
                    )
                }
            }

            MemoryProtocolId.SEQUENCE_LEARNING -> {
                val order = List(safeLength) { it }.shuffled(rng)
                List(trialCount) { index ->
                    val structured = index % 2 == 0
                    val positions = List(safeLength * 4) { step ->
                        if (structured) order[step % order.size] else rng.nextInt(0, safeLength)
                    }
                    MemoryTrialSpec.Sequence(index, protocol, positions, structured)
                }
            }

            MemoryProtocolId.PATTERN_MEMORY -> {
                val grid = 4
                List(trialCount) { index ->
                    val count = (safeLength / 2 + 2).coerceIn(3, 12)
                    val cells = (0 until grid * grid).shuffled(rng).take(count).toSet()
                    MemoryTrialSpec.Pattern(
                        trialIndex = index,
                        protocol = protocol,
                        litCells = cells,
                        gridSize = grid,
                        studyMs = 700L + 350L * count
                    )
                }
            }

            MemoryProtocolId.RUNNING_UPDATING -> {
                val window = safeLength.coerceIn(2, 6)
                val stream = List(window * 3) { PERSIAN_WORDS[rng.nextInt(PERSIAN_WORDS.size)] }
                List(trialCount) { index ->
                    val windowSet = stream.takeLast(window).toSet()
                    val probe = if (rng.nextBoolean()) {
                        windowSet.first()
                    } else {
                        PERSIAN_WORDS.first { it !in windowSet }
                    }
                    MemoryTrialSpec.Updating(
                        trialIndex = index,
                        protocol = protocol,
                        stream = stream,
                        windowSize = window,
                        probe = probe,
                        probeWasInWindow = probe in windowSet
                    )
                }
            }
        }
    }

    private fun spanTrial(
        protocol: MemoryProtocolId,
        index: Int,
        length: Int,
        backward: Boolean,
        rng: Random
    ): MemoryTrialSpec.Span {
        val tokens = mutableListOf<String>()
        while (tokens.size < length) {
            val next = letterBank[rng.nextInt(letterBank.size)]
            // No immediate repeats: a doubled letter is a rhythm cue, not a memory load.
            if (tokens.isEmpty() || tokens.last() != next) tokens.add(next)
        }
        return MemoryTrialSpec.Span(
            trialIndex = index,
            protocol = protocol,
            tokens = tokens,
            backward = backward,
            presentationMsPerToken = 900L
        )
    }
}

/** The catalogue the ladder and the laboratory screen read from. */
object MemoryCatalog {

    val protocols: List<MemoryProtocolSpec> = listOf(
        MemoryProtocolSpec(
            id = MemoryProtocolId.VERBAL_FORWARD_SPAN,
            title = BilingualText("فراخنای عددی رو به جلو", "Verbal Forward Span"),
            construct = MemoryConstruct.VERBAL_SHORT_TERM,
            description = BilingualText(
                "دنبالهٔ حروف را همان‌طور که دیدی، از اول تکرار کن.",
                "Repeat the sequence in the order you saw it."
            ),
            trialCount = 12,
            estimatedMinutes = 3,
            minLength = 3,
            maxLength = 9,
            citation = "Miller (1956); Wechsler (2008)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.VERBAL_BACKWARD_SPAN,
            title = BilingualText("فراخنای عددی معکوس", "Verbal Backward Span"),
            construct = MemoryConstruct.VERBAL_WORKING_MEMORY,
            description = BilingualText(
                "دنباله را از آخر به اول تکرار کن؛ اینجا حافظه باید هم‌زمان بچرخاند.",
                "Repeat the sequence backwards: the store has to be manipulated, not just held."
            ),
            trialCount = 12,
            estimatedMinutes = 3,
            minLength = 2,
            maxLength = 8,
            citation = "Baddeley (2012); Wechsler (2008)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.PAIRED_ASSOCIATES,
            title = BilingualText("یادگیری جفت‌های همراه", "Paired Associates"),
            construct = MemoryConstruct.ASSOCIATIVE_LEARNING,
            description = BilingualText(
                "هر جفت واژه را به هم ببند؛ بعد از دیدن واژهٔ اول، جفتش را بگو.",
                "Bind each pair; when the first word returns, produce its partner."
            ),
            trialCount = 12,
            estimatedMinutes = 4,
            minLength = 3,
            maxLength = 10,
            citation = "Nairne (2002)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.DELAYED_FREE_RECALL,
            title = BilingualText("یادآوری آزاد تأخیری", "Delayed Free Recall"),
            construct = MemoryConstruct.EPISODIC_RECALL,
            description = BilingualText(
                "فهرست واژه‌ها را بخوان و بعد از تأخیر، هر چه به یاد داری بنویس.",
                "Study the list, wait, then write down everything you can still reach."
            ),
            trialCount = 4,
            estimatedMinutes = 6,
            minLength = 4,
            maxLength = 14,
            citation = "Murdock (1962)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.PROSPECTIVE_MEMORY,
            title = BilingualText("حافظهٔ آینده‌نگر", "Prospective Memory"),
            construct = MemoryConstruct.PROSPECTIVE_INTENTION,
            description = BilingualText(
                "یک قصد را در ذهن نگه دار و در میان کار دیگر، سر وقتش عمل کن.",
                "Carry an intention through a filler task and act on it when it fires."
            ),
            trialCount = 3,
            estimatedMinutes = 4,
            minLength = 4,
            maxLength = 8,
            citation = "Einstein & McDaniel (1990)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.SEQUENCE_LEARNING,
            title = BilingualText("یادگیری پنهان توالی", "Implicit Sequence Learning"),
            construct = MemoryConstruct.IMPLICIT_SEQUENCE_LEARNING,
            description = BilingualText(
                "فقط سریع واکنش بده؛ اگر توالی تکرار شود، دستت خودش یاد می‌گیرد.",
                "Just react fast. If the order repeats, your hands will learn it without you."
            ),
            trialCount = 8,
            estimatedMinutes = 5,
            minLength = 4,
            maxLength = 8,
            citation = "Nissen & Bullemer (1987)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.PATTERN_MEMORY,
            title = BilingualText("حافظهٔ الگوی دیداری", "Pattern Memory"),
            construct = MemoryConstruct.VISUOSPATIAL_SHORT_TERM,
            description = BilingualText(
                "خانه‌های روشن را به خاطر بسپار و همان الگو را بازسازی کن.",
                "Memorise the lit cells, then rebuild the same pattern."
            ),
            trialCount = 8,
            estimatedMinutes = 4,
            minLength = 4,
            maxLength = 12,
            citation = "Baddeley (2012)"
        ),
        MemoryProtocolSpec(
            id = MemoryProtocolId.RUNNING_UPDATING,
            title = BilingualText("به‌روزرسانی پیوسته", "Running Memory Updating"),
            construct = MemoryConstruct.WORKING_MEMORY_UPDATING,
            description = BilingualText(
                "فقط آخرین چند واژه را نگه دار؛ بقیه را دور بریز.",
                "Keep only the last few items; discard the rest as they arrive."
            ),
            trialCount = 10,
            estimatedMinutes = 4,
            minLength = 3,
            maxLength = 6,
            citation = "Baddeley (2012)"
        )
    )

    fun spec(id: MemoryProtocolId): MemoryProtocolSpec =
        protocols.first { it.id == id }

    /** Length for a ladder stage, on the same 1..36 axis the other laboratories use. */
    fun lengthForStage(id: MemoryProtocolId, stage: Int): Int {
        val spec = spec(id)
        val clamped = stage.coerceIn(1, 36)
        val t = (clamped - 1) / 35.0
        return (spec.minLength + (spec.maxLength - spec.minLength) * t).toInt().coerceIn(spec.minLength, spec.maxLength)
    }
}
