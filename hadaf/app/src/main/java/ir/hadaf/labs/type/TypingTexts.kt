package ir.hadaf.labs.type

/**
 * The bundled typing texts.
 *
 * Every text was written for HADAF. They are short on purpose: a long text makes the last third a
 * fatigue measure and the first third a warm-up measure, and the metric would then describe neither.
 *
 * Persian texts contain zero-width non-joiners because real Persian text does. A learner who never
 * sees a half-space in practice will not type one under pressure.
 */
object TypingTexts {

    data class Text(
        val id: String,
        val language: TypingLanguage,
        val body: String,
        val titleEn: String,
        val titleFa: String,
    )

    val persian: List<Text> = listOf(
        Text(
            id = "fa-01",
            language = TypingLanguage.PERSIAN,
            body = "هر تمرین کوچک، یک گام است. گام‌ها را بشمار، نه فاصله را.",
            titleEn = "Small steps",
            titleFa = "گام‌های کوچک",
        ),
        Text(
            id = "fa-02",
            language = TypingLanguage.PERSIAN,
            body = "دقت پیش از سرعت می‌آید، و سرعت پس از دقت معنا پیدا می‌کند.",
            titleEn = "Accuracy first",
            titleFa = "نخست دقت",
        ),
        Text(
            id = "fa-03",
            language = TypingLanguage.PERSIAN,
            body = "کتابخانهٔ هدف بی‌نیاز از شبکه است؛ هر منبع در همان دستگاه می‌ماند.",
            titleEn = "Offline library",
            titleFa = "کتابخانهٔ آفلاین",
        ),
    )

    val english: List<Text> = listOf(
        Text(
            id = "en-01",
            language = TypingLanguage.ENGLISH,
            body = "Small practice is still practice. Count the steps, not the gaps between them.",
            titleEn = "Small steps",
            titleFa = "گام‌های کوچک",
        ),
        Text(
            id = "en-02",
            language = TypingLanguage.ENGLISH,
            body = "Accuracy comes before speed, and speed is meaningful only after accuracy.",
            titleEn = "Accuracy first",
            titleFa = "نخست دقت",
        ),
        Text(
            id = "en-03",
            language = TypingLanguage.ENGLISH,
            body = "The HADAF library needs no network. Every reference stays on this device.",
            titleEn = "Offline library",
            titleFa = "کتابخانهٔ آفلاین",
        ),
    )

    fun forLanguage(language: TypingLanguage): List<Text> = when (language) {
        TypingLanguage.PERSIAN -> persian
        TypingLanguage.ENGLISH -> english
    }

    fun byId(id: String): Text? = (persian + english).firstOrNull { it.id == id }
}
