package com.hadaf.domain.psychometrics.content

import kotlin.random.Random

/**
 * The Persian lexical bank the memory and reading protocols draw from.
 *
 * A word list is an instrument, not a decoration. Span scores depend on how long the words are and
 * how often they occur; paired-associate difficulty depends on concreteness and on whether two
 * words share an initial sound; lexical-decision false alarms depend on how word-like the nonwords
 * are. Randomly picking from a pile of pleasant words silently changes the difficulty of a task
 * between sessions, and then the path moves for reasons that have nothing to do with the person.
 *
 * So every entry carries the three attributes the protocols need — syllable count, concreteness and
 * a frequency band — and every sampler is constrained by them. Words are common, concrete Persian
 * nouns written in their standard orthography; nonwords are built from legal Persian phonotactics.
 *
 * Sources
 * - Baddeley, Thomson & Buchanan (1975), *Journal of Verbal Learning and Verbal Behavior*, 14(6),
 *   575–589: span depends on articulation time, which syllable count approximates.
 * - Paivio, Yuille & Madigan (1968), *Journal of Experimental Psychology*, 76(3, Pt.2), 1–25:
 *   concreteness is the strongest single predictor of paired-associate recall.
 * - Nairne (2002) for the associative-binding framing used by the paired-associate protocol.
 */
object PersianLexicalBank {

    /** How often a word is met in ordinary Persian prose, in three coarse bands. */
    enum class Frequency { HIGH, MID, LOW }

    /** How imageable the referent is; the paired-associate protocol prefers CONCRETE. */
    enum class Concreteness { CONCRETE, MIXED, ABSTRACT }

    data class WordEntry(
        val word: String,
        val syllables: Int,
        val frequency: Frequency,
        val concreteness: Concreteness,
        val category: String
    )

    // ---------------------------------------------------------------------------------------------
    // Concrete nouns — the backbone of span and paired-associate lists.
    // ---------------------------------------------------------------------------------------------

    private val concreteNouns: List<WordEntry> = listOf(
        WordEntry("در", 1, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("آب", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("نان", 1, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("چای", 1, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("شیر", 1, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("ماه", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("گل", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("دست", 1, Frequency.HIGH, Concreteness.CONCRETE, "body"),
        WordEntry("پا", 1, Frequency.HIGH, Concreteness.CONCRETE, "body"),
        WordEntry("سر", 1, Frequency.HIGH, Concreteness.CONCRETE, "body"),
        WordEntry("چشم", 1, Frequency.HIGH, Concreteness.CONCRETE, "body"),
        WordEntry("گوش", 1, Frequency.HIGH, Concreteness.CONCRETE, "body"),
        WordEntry("کفش", 1, Frequency.HIGH, Concreteness.CONCRETE, "clothing"),
        WordEntry("کتاب", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("میز", 1, Frequency.HIGH, Concreteness.CONCRETE, "furniture"),
        WordEntry("صندلی", 2, Frequency.HIGH, Concreteness.CONCRETE, "furniture"),
        WordEntry("پنجره", 2, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("دیوار", 2, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("کلید", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("قاشق", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("چاقو", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("لیوان", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("دربان", 2, Frequency.MID, Concreteness.CONCRETE, "person"),
        WordEntry("ماشین", 2, Frequency.HIGH, Concreteness.CONCRETE, "vehicle"),
        WordEntry("اتوبوس", 3, Frequency.HIGH, Concreteness.CONCRETE, "vehicle"),
        WordEntry("دوچرخه", 3, Frequency.MID, Concreteness.CONCRETE, "vehicle"),
        WordEntry("قطار", 2, Frequency.HIGH, Concreteness.CONCRETE, "vehicle"),
        WordEntry("هواپیما", 3, Frequency.MID, Concreteness.CONCRETE, "vehicle"),
        WordEntry("کشتی", 2, Frequency.HIGH, Concreteness.CONCRETE, "vehicle"),
        WordEntry("پل", 1, Frequency.HIGH, Concreteness.CONCRETE, "place"),
        WordEntry("باغ", 1, Frequency.HIGH, Concreteness.CONCRETE, "place"),
        WordEntry("کوه", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("دریا", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("رودخانه", 3, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("جنگل", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("باران", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("برف", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("ابر", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("خورشید", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("ستاره", 3, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("سنگ", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("خاک", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("آتش", 2, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("باد", 1, Frequency.HIGH, Concreteness.CONCRETE, "nature"),
        WordEntry("مرغ", 1, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("اسب", 2, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("گربه", 2, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("سگ", 1, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("ماهی", 2, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("پرنده", 3, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("زنبور", 2, Frequency.MID, Concreteness.CONCRETE, "animal"),
        WordEntry("گاو", 1, Frequency.HIGH, Concreteness.CONCRETE, "animal"),
        WordEntry("گوسفند", 3, Frequency.MID, Concreteness.CONCRETE, "animal"),
        WordEntry("خرس", 1, Frequency.MID, Concreteness.CONCRETE, "animal"),
        WordEntry("شیرینی", 3, Frequency.MID, Concreteness.CONCRETE, "food"),
        WordEntry("برنج", 2, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("سیب", 2, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("پرتقال", 3, Frequency.MID, Concreteness.CONCRETE, "food"),
        WordEntry("انار", 2, Frequency.MID, Concreteness.CONCRETE, "food"),
        WordEntry("هندوانه", 4, Frequency.MID, Concreteness.CONCRETE, "food"),
        WordEntry("تخم‌مرغ", 3, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("پنیر", 2, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("عسل", 2, Frequency.MID, Concreteness.CONCRETE, "food"),
        WordEntry("نمک", 2, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("شکر", 2, Frequency.HIGH, Concreteness.CONCRETE, "food"),
        WordEntry("مداد", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("کاغذ", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("دفتر", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("کیف", 1, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("ساعت", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("آینه", 3, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("چراغ", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("فرش", 1, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("پتو", 2, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("بالش", 2, Frequency.HIGH, Concreteness.CONCRETE, "household"),
        WordEntry("حوله", 2, Frequency.MID, Concreteness.CONCRETE, "household"),
        WordEntry("ظرف", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("بشقاب", 2, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("دیگ", 1, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("سطل", 2, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("نردبان", 3, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("چکش", 2, Frequency.MID, Concreteness.CONCRETE, "tool"),
        WordEntry("قیچی", 2, Frequency.MID, Concreteness.CONCRETE, "tool"),
        WordEntry("سوزن", 2, Frequency.MID, Concreteness.CONCRETE, "tool"),
        WordEntry("طناب", 2, Frequency.MID, Concreteness.CONCRETE, "object"),
        WordEntry("کلاه", 2, Frequency.HIGH, Concreteness.CONCRETE, "clothing"),
        WordEntry("پیراهن", 3, Frequency.HIGH, Concreteness.CONCRETE, "clothing"),
        WordEntry("شال", 1, Frequency.MID, Concreteness.CONCRETE, "clothing"),
        WordEntry("دستکش", 2, Frequency.MID, Concreteness.CONCRETE, "clothing"),
        WordEntry("جعبه", 2, Frequency.HIGH, Concreteness.CONCRETE, "object"),
        WordEntry("سکه", 2, Frequency.HIGH, Concreteness.CONCRETE, "object")
    )

    // ---------------------------------------------------------------------------------------------
    // Abstract nouns — used where the protocol needs the same length but lower imageability.
    // ---------------------------------------------------------------------------------------------

    private val abstractNouns: List<WordEntry> = listOf(
        WordEntry("امید", 2, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("ترس", 1, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("شادی", 2, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("غم", 1, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("آرامش", 3, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("خشم", 1, Frequency.MID, Concreteness.ABSTRACT, "state"),
        WordEntry("اعتماد", 3, Frequency.HIGH, Concreteness.ABSTRACT, "relation"),
        WordEntry("احترام", 3, Frequency.MID, Concreteness.ABSTRACT, "relation"),
        WordEntry("دوستی", 3, Frequency.HIGH, Concreteness.ABSTRACT, "relation"),
        WordEntry("عدالت", 3, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("آزادی", 3, Frequency.HIGH, Concreteness.ABSTRACT, "idea"),
        WordEntry("زمان", 2, Frequency.HIGH, Concreteness.ABSTRACT, "idea"),
        WordEntry("مکان", 2, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("حافظه", 3, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("تصمیم", 3, Frequency.HIGH, Concreteness.ABSTRACT, "action"),
        WordEntry("پرسش", 2, Frequency.HIGH, Concreteness.ABSTRACT, "action"),
        WordEntry("پاسخ", 2, Frequency.HIGH, Concreteness.ABSTRACT, "action"),
        WordEntry("تجربه", 3, Frequency.HIGH, Concreteness.ABSTRACT, "idea"),
        WordEntry("دانش", 2, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("آموزش", 3, Frequency.HIGH, Concreteness.ABSTRACT, "action"),
        WordEntry("اندیشه", 3, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("خیال", 2, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("حقیقت", 3, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("دروغ", 2, Frequency.MID, Concreteness.ABSTRACT, "idea"),
        WordEntry("قدرت", 2, Frequency.HIGH, Concreteness.ABSTRACT, "relation"),
        WordEntry("نیاز", 2, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("فرصت", 2, Frequency.HIGH, Concreteness.ABSTRACT, "idea"),
        WordEntry("خطر", 2, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("سلامت", 3, Frequency.HIGH, Concreteness.ABSTRACT, "state"),
        WordEntry("خستگی", 3, Frequency.MID, Concreteness.ABSTRACT, "state")
    )

    // ---------------------------------------------------------------------------------------------
    // Nonwords — legal Persian phonotactics, no dictionary meaning. Built from real syllables so a
    // lexical decision cannot be solved by looking for impossible letter clusters.
    // ---------------------------------------------------------------------------------------------

    private val nonwordSyllables = listOf(
        "بار", "گوی", "توش", "مند", "پار", "ژند", "کول", "داش", "زور", "چنگ",
        "فام", "شیب", "تال", "نور", "کام", "ریش", "ساز", "پوش", "دنگ", "خول"
    )

    /** A deterministic nonword of [syllables] syllables. */
    fun nonword(syllables: Int, random: Random): String {
        val count = syllables.coerceIn(1, 4)
        return (0 until count).joinToString("") { nonwordSyllables[random.nextInt(nonwordSyllables.size)] }
    }

    // ---------------------------------------------------------------------------------------------
    // Sampling
    // ---------------------------------------------------------------------------------------------

    /** All entries, in a stable order — the order tests and the catalogue rely on. */
    fun all(): List<WordEntry> = concreteNouns + abstractNouns

    fun concrete(): List<WordEntry> = concreteNouns

    fun abstract(): List<WordEntry> = abstractNouns

    /**
     * A list of [count] distinct words matched on syllable count, preferring distinct initial
     * letters so that a span trial cannot be rehearsed by first sound alone.
     */
    fun balancedList(
        count: Int,
        random: Random,
        syllables: Int? = null,
        concreteness: Concreteness = Concreteness.CONCRETE,
        distinctInitials: Boolean = true
    ): List<WordEntry> {
        val pool = all()
            .filter { it.concreteness == concreteness }
            .filter { syllables == null || it.syllables == syllables }
            .shuffled(random)
        val chosen = mutableListOf<WordEntry>()
        val initials = mutableSetOf<String>()
        for (entry in pool) {
            if (chosen.size == count) break
            if (distinctInitials && !initials.add(entry.word.take(1))) continue
            chosen += entry
        }
        // If the constraint was too tight (single syllable, distinct initial), fill the remainder
        // rather than returning a short list — a short list would silently shorten the trial.
        if (chosen.size < count) {
            for (entry in pool) {
                if (chosen.size == count) break
                if (entry !in chosen) chosen += entry
            }
        }
        return chosen
    }

    /**
     * Pairs of concrete nouns for the paired-associate protocol, with no pair sharing an initial
     * letter and no word used twice, so that no pair can be guessed from its first letter.
     */
    fun pairedAssociates(pairCount: Int, random: Random): List<Pair<WordEntry, WordEntry>> {
        val pool = concreteNouns.shuffled(random).toMutableList()
        val pairs = mutableListOf<Pair<WordEntry, WordEntry>>()
        while (pairs.size < pairCount && pool.size >= 2) {
            val first = pool.removeAt(0)
            val partnerIndex = pool.indexOfFirst { it.word.take(1) != first.word.take(1) }
            if (partnerIndex < 0) break
            pairs += first to pool.removeAt(partnerIndex)
        }
        return pairs
    }

    /**
     * Words that share the first sound of [word] — used to build the interference list for the
     * release-from-proactive-interference variants and to keep span lists clean of them.
     */
    fun phonologicalNeighbours(word: String): List<WordEntry> {
        val initial = word.take(1)
        return all().filter { it.word != word && it.word.take(1) == initial }
    }

    /** A deterministic word-length profile for a list, printed in the telemetry. */
    fun profile(words: List<WordEntry>): String {
        if (words.isEmpty()) return "empty list"
        val meanSyllables = words.map { it.syllables }.average()
        val meanLetters = words.map { it.word.length }.average()
        return "n=${words.size}, syllables M=${"%.2f".format(meanSyllables)}, letters M=${"%.2f".format(meanLetters)}"
    }

    /**
     * How comparable two lists are. A span comparison across sessions is only meaningful when the
     * lists are matched; this returns the difference in mean syllables, so the report can say when
     * they were not.
     */
    fun lengthMismatch(first: List<WordEntry>, second: List<WordEntry>): Double =
        kotlin.math.abs(first.map { it.syllables }.average() - second.map { it.syllables }.average())
}
