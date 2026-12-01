package ir.hadaf.domain.model

/**
 * The four HADAF laboratories.
 *
 * Each laboratory has its own visual identity (see DESIGN_SYSTEM.md) and its own metric set.
 * The order of the constants is the order of the home screen and the order of the baseline
 * assessment. Do not reorder them without a database migration, because [ordinal] is not stored
 * but [id] is.
 */
enum class Laboratory(
    val id: String,
    val displayNameEn: String,
    val displayNameFa: String,
    val taglineEn: String,
    val taglineFa: String,
) {
    VISION(
        id = "vision",
        displayNameEn = "VISION",
        displayNameFa = "دید",
        taglineEn = "Visual attention and perception",
        taglineFa = "توجه و ادراک دیداری",
    ),
    TYPE(
        id = "type",
        displayNameEn = "TYPE",
        displayNameFa = "تایپ",
        taglineEn = "Typing performance",
        taglineFa = "عملکرد تایپ",
    ),
    READ(
        id = "read",
        displayNameEn = "READ",
        displayNameFa = "خواندن",
        taglineEn = "Reading and comprehension",
        taglineFa = "خواندن و درک مطلب",
    ),
    BRAIN(
        id = "brain",
        displayNameEn = "BRAIN",
        displayNameFa = "ذهن",
        taglineEn = "Targeted cognitive functions",
        taglineFa = "کارکردهای شناختی مشخص",
    );

    companion object {
        fun fromId(id: String): Laboratory? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The strength of the evidence behind one *outcome* of one exercise.
 *
 * E1..E4 are defined in EVIDENCE_REGISTER.md. The level is attached to an outcome, never to an
 * exercise as a whole, because one exercise can have strong evidence for task improvement and
 * only weak evidence for transfer.
 */
enum class EvidenceLevel(
    val code: String,
    val labelEn: String,
    val labelFa: String,
) {
    E1("E1", "Strong evidence", "شواهد قوی"),
    E2("E2", "Moderate evidence", "شواهد متوسط"),
    E3("E3", "Limited evidence", "شواهد محدود"),
    E4("E4", "Experimental concept", "مفهوم آزمایشی"),
}

/**
 * What kind of measurement produced a result.
 *
 * HADAF keeps these apart in storage and on screen. Mixing a baseline with a training session
 * would let a practice effect look like an improvement.
 */
enum class SessionKind {
    /** First measurement of a skill. Optional. Never invented when skipped. */
    BASELINE,

    /** A normal training session at the current level. */
    TRAINING,

    /** A measurement with an alternate stimulus set, used to estimate transfer to the task. */
    INDEPENDENT_ASSESSMENT,

    /** A re-test after a delay, used to estimate retention. */
    RETENTION,
}

/** How a session ended. */
enum class SessionCompletion {
    /** Every planned trial produced a valid response. */
    COMPLETED,

    /** The user stopped the session. Valid trials are kept. */
    ABANDONED,

    /** The application lost the foreground during a trial. Affected trials are excluded. */
    INTERRUPTED,

    /** The runtime detected a data defect and stopped. Nothing is written after the defect. */
    FAILED,
}
