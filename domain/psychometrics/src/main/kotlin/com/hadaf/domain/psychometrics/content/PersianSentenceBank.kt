package com.hadaf.domain.psychometrics.content

import kotlin.random.Random

/**
 * Sentences, and the rules for choosing them.
 *
 * Three protocols need running text rather than single words:
 *
 * - **prospective memory** needs a filler stream to carry the cue, and the filler must be dull, or
 *   the cue is found by noticing excitement rather than by holding an intention;
 * - **inhibition** needs target and lure sentences that differ in exactly one property, or the task
 *   becomes a vocabulary test;
 * - **syntactic completion** needs blanks whose answer is fixed by grammar, not by plausibility.
 *
 * All three are violated by sentences written for style. These are written to be measurable: short
 * clauses, no figurative language in the filler, and a stated clause count so that reading time can
 * be modelled rather than assumed.
 *
 * Sources
 * - Einstein & McDaniel (1990), *JEP: Learning, Memory, and Cognition*, 16(4), 717–726: the
 *   event-based prospective paradigm used by this bank.
 * - Miyake et al. (2000), *Cognitive Psychology*, 41(1), 49–100: inhibition as a separable
 *   executive function, which is why lures are matched rather than merely difficult.
 */
object PersianSentenceBank {

    data class Sentence(
        val fa: String,
        val en: String,
        val clauses: Int,
        /** A grammatical slot that exactly one word can fill — used by syntactic completion. */
        val completionFa: String? = null,
        val completionEn: String? = null
    )

    // ---------------------------------------------------------------------------------------------
    // Filler stream: deliberately plain, no emotional charge, no rarity.
    // ---------------------------------------------------------------------------------------------

    private val filler: List<Sentence> = listOf(
        Sentence("در اتاق باز بود و هوا تازه بود.", "The room was open and the air was fresh.", 2),
        Sentence("او کیفش را روی میز گذاشت.", "He put his bag on the table.", 1),
        Sentence("قطار ساعت هفت حرکت می‌کند.", "The train leaves at seven.", 1),
        Sentence("کتاب روی قفسهٔ بالا بود.", "The book was on the top shelf.", 1),
        Sentence("ما هر روز از این خیابان می‌گذریم.", "We pass this street every day.", 1),
        Sentence("پنجره را بست و پرده را کشید.", "He closed the window and drew the curtain.", 2),
        Sentence("نان تازه بود و بو می‌داد.", "The bread was fresh and smelled good.", 2),
        Sentence("آب سرد بود و لیوان پر شد.", "The water was cold and the glass filled.", 2),
        Sentence("میز کنار دیوار جا می‌شود.", "The table fits beside the wall.", 1),
        Sentence("او دو ساعت منتظر ماند.", "He waited for two hours.", 1),
        Sentence("رادیو صدای آرامی داشت.", "The radio had a quiet sound.", 1),
        Sentence("کلید در جیب کتش بود.", "The key was in his coat pocket.", 1),
        Sentence("آن‌ها صبح زود رسیدند.", "They arrived early in the morning.", 1),
        Sentence("اتاق بعد از جابه‌جایی بزرگ‌تر شد.", "The room became larger after the move.", 1),
        Sentence("کاغذها روی میز مرتب شده بودند.", "The papers were sorted on the desk.", 1),
        Sentence("لامپ کوچک بود اما کافی بود.", "The lamp was small but sufficient.", 2)
    )

    /** Intention cues: the reader must act only when one of these appears. */
    private val prospectiveCues: List<Sentence> = listOf(
        Sentence("کلید را زیر گلدان پیدا کرد.", "He found the key under the flowerpot.", 1),
        Sentence("پاکت نامه مهر نشده بود.", "The envelope had not been sealed.", 1),
        Sentence("چراغ قرمز بود و ماشین ایستاد.", "The light was red and the car stopped.", 2),
        Sentence("دفترچهٔ آبی روی صندلی جا ماند.", "The blue notebook was left on the chair.", 1)
    )

    // ---------------------------------------------------------------------------------------------
    // Inhibition pairs: target and lure differ in one property only.
    // ---------------------------------------------------------------------------------------------

    data class InhibitionPair(
        val target: Sentence,
        val lure: Sentence,
        /** What the respondent must judge: is the statement about a place, a person, or an object. */
        val rule: String
    )

    private val inhibitionPairs: List<InhibitionPair> = listOf(
        InhibitionPair(
            target = Sentence("پارک نزدیک خانه بزرگ است.", "The park near the house is large.", 1),
            lure = Sentence("پارکبان نزدیک خانه بزرگ است.", "The park keeper near the house is large.", 1),
            rule = "place vs person"
        ),
        InhibitionPair(
            target = Sentence("دفتر مرا روی میز بگذار.", "Put my notebook on the table.", 1),
            lure = Sentence("دفتر مرا روی میز بگذار، نه زیرش.", "Put my notebook on the table, not under it.", 2),
            rule = "single clause vs negated contrast"
        ),
        InhibitionPair(
            target = Sentence("کتابخانه تا هشت باز است.", "The library is open until eight.", 1),
            lure = Sentence("کتابخانه تا هشت باز است، یا شاید نُه.", "The library is open until eight, or maybe nine.", 2),
            rule = "certain vs hedged"
        ),
        InhibitionPair(
            target = Sentence("ساعت روی دیوار خواب است.", "The clock on the wall has stopped.", 1),
            lure = Sentence("ساعت روی دیوار خراب است و دیوار ترک دارد.", "The clock on the wall is broken and the wall has a crack.", 2),
            rule = "one fact vs two facts"
        ),
        InhibitionPair(
            target = Sentence("در حیاط بسته بود.", "The gate of the yard was closed.", 1),
            lure = Sentence("در حیاط بسته نبود.", "The gate of the yard was not closed.", 1),
            rule = "affirmed vs negated"
        )
    )

    // ---------------------------------------------------------------------------------------------
    // Syntactic completion: one grammatical answer, no plausibility grading.
    // ---------------------------------------------------------------------------------------------

    private val completions: List<Sentence> = listOf(
        Sentence("اگر باران بیاید، خیابان ___ می‌شود.", "If it rains, the street becomes ___.", 2, "خیس", "wet"),
        Sentence("کتابی که دیروز خریدم ___ بود.", "The book I bought yesterday was ___.", 2, "گران", "expensive"),
        Sentence("او گفت که فردا ___ خواهد آمد.", "He said he would come ___.", 2, "فردا", "tomorrow"),
        Sentence("بچه‌ها تا وقتی ___ آمد، بازی کردند.", "The children played until ___ came.", 2, "مادرشان", "their mother"),
        Sentence("دو روز است که ___ او را ندیده‌ام.", "It has been two days since I have ___ him.", 2, "دیده‌ام", "seen"),
        Sentence("همان‌جا که نشسته بودیم ___ شروع شد.", "Where we were sitting, ___ began.", 2, "باران", "the rain")
    )

    fun filler(): List<Sentence> = filler

    fun cues(): List<Sentence> = prospectiveCues

    fun inhibitionPairs(): List<InhibitionPair> = inhibitionPairs

    fun completions(): List<Sentence> = completions

    /**
     * A filler stream of [length] sentences with exactly [cueCount] cues inserted, no two cues
     * adjacent, and no cue in the first or last two positions (where attention is not representative).
     */
    fun prospectiveStream(length: Int, cueCount: Int, random: Random): List<Pair<Sentence, Boolean>> {
        val total = length.coerceIn(4, 200)
        val cues = cueCount.coerceIn(0, (total - 4) / 2)
        val cuePositions = mutableSetOf<Int>()
        var guard = 0
        while (cuePositions.size < cues && guard < 500) {
            val position = random.nextInt(2, total - 2)
            val adjacent = cuePositions.any { kotlin.math.abs(it - position) <= 1 }
            if (!adjacent) cuePositions += position
            guard++
        }
        val fillerPool = filler.shuffled(random)
        val cuePool = prospectiveCues.shuffled(random)
        var fillerIndex = 0
        var cueIndex = 0
        return (0 until total).map { position ->
            if (position in cuePositions) {
                (cuePool[cueIndex++ % cuePool.size]) to true
            } else {
                (fillerPool[fillerIndex++ % fillerPool.size]) to false
            }
        }
    }

    /** Mean clause count of a stream — the reading-time covariate. */
    fun meanClauses(stream: List<Pair<Sentence, Boolean>>): Double =
        if (stream.isEmpty()) 0.0 else stream.map { it.first.clauses }.average()

    /**
     * A discrimination index for a prospective run: hits minus false alarms, the standard correction
     * because a person who presses at everything scores zero, not one.
     */
    fun prospectiveIndex(responded: List<Boolean>, wasCue: List<Boolean>): Double {
        if (responded.size != wasCue.size || responded.isEmpty()) return 0.0
        val cues = wasCue.indices.filter { wasCue[it] }
        val fillers = wasCue.indices.filter { !wasCue[it] }
        if (cues.isEmpty() || fillers.isEmpty()) return 0.0
        val hits = cues.count { responded[it] }.toDouble() / cues.size
        val falseAlarms = fillers.count { responded[it] }.toDouble() / fillers.size
        return (hits - falseAlarms).coerceIn(-1.0, 1.0)
    }
}
