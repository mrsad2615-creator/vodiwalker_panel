package com.hadaf.domain.psychometrics.model

/**
 * Supported native first-class application languages with instant runtime switching.
 */
enum class AppLanguage(val isoCode: String, val isRtl: Boolean, val nativeLabel: String) {
    FA(isoCode = "fa", isRtl = true, nativeLabel = "فارسی"),
    EN(isoCode = "en", isRtl = false, nativeLabel = "English")
}

/**
 * Immutable bilingual string container enforcing simultaneous Persian (RTL) and English (LTR) coverage.
 */
data class BilingualText(
    val fa: String,
    val en: String
) {
    fun resolve(language: AppLanguage): String = when (language) {
        AppLanguage.FA -> fa
        AppLanguage.EN -> en
    }
}

/**
 * The five flagship cognitive-motor laboratories of HADAF.
 *
 * MEMORY is not "more BRAIN". BRAIN measures working memory — holding and manipulating what is
 * live right now. MEMORY measures what survives: episodic recall after a delay, associative
 * binding, prospective intentions, and learning that happens without awareness. The two overlap
 * in exactly one place (running updating), and the construct list is kept disjoint so a report
 * never counts the same ability twice.
 */
enum class LaboratoryId(
    val code: String,
    val title: BilingualText,
    val subtitle: BilingualText,
    val primaryAccentHex: Long,
    val secondaryAccentHex: Long
) {
    VISION(
        code = "VISION",
        title = BilingualText("بینایی و توجه", "VISION"),
        subtitle = BilingualText(
            "سرعت تشخیص، ردیابی اشیاء و میدان دید پیرامونی",
            "Visual Speed, Object Tracking & Peripheral Focus"
        ),
        primaryAccentHex = 0xFFD4725CL,
        secondaryAccentHex = 0xFFE28A74L
    ),
    TYPE(
        code = "TYPE",
        title = BilingualText("تایپ هوشمند", "TYPE"),
        subtitle = BilingualText(
            "سرعت، دقت و روانی تایپ فارسی و انگلیسی",
            "Speed, Accuracy & Bilingual Keystroke Flow"
        ),
        primaryAccentHex = 0xFF548C73L,
        secondaryAccentHex = 0xFF6DA68CL
    ),
    READ(
        code = "READ",
        title = BilingualText("تندخوانی و درک", "READ"),
        subtitle = BilingualText(
            "مطالعه سریع، هدایت چشم و یادآوری عمیق متن",
            "Guided Pacing, RSVP Focus & Deep Comprehension"
        ),
        primaryAccentHex = 0xFFC88B3EL,
        secondaryAccentHex = 0xFFDBA258L
    ),
    BRAIN(
        code = "BRAIN",
        title = BilingualText("تمرکز و حافظه", "BRAIN"),
        subtitle = BilingualText(
            "حافظه کاری، کنترل تکانه، محاسبه و استدلال",
            "Working Memory, Impulse Control & Logic"
        ),
        primaryAccentHex = 0xFF8B6A9FL,
        secondaryAccentHex = 0xFFA485B8L
    ),
    MEMORY(
        code = "MEMORY",
        title = BilingualText("حافظه و یادآوری", "MEMORY"),
        subtitle = BilingualText(
            "یادآوری اپیزودیک، جفت‌های همراه، قصد آینده‌نگر و یادگیری پنهان",
            "Episodic Recall, Associative Binding, Prospective Intention & Implicit Learning"
        ),
        primaryAccentHex = 0xFF4FB6C4L,
        secondaryAccentHex = 0xFF86D6E0L
    )
}

/**
 * Psychometric Evidence Classification Tier (strictly mapped per exercise outcome).
 */
enum class EvidenceTier(
    val badge: String,
    val label: BilingualText,
    val summary: BilingualText
) {
    E1(
        badge = "E1",
        label = BilingualText("شواهد قوی (E1)", "Strong Evidence (E1)"),
        summary = BilingualText(
            "پشتیبانی‌شده توسط فراتحلیل‌ها، مرورهای نظام‌مند PRISMA/Cochrane یا کارآزمایی‌های تصادفی‌سازی‌شده پرقدرت.",
            "Backed by meta-analyses, Cochrane/PRISMA systematic reviews, or multiple high-powered RCTs."
        )
    ),
    E2(
        badge = "E2",
        label = BilingualText("شواهد متوسط (E2)", "Moderate Evidence (E2)"),
        summary = BilingualText(
            "پشتیبانی‌شده توسط مطالعات آزمایشگاهی کنترل‌شده و ادبیات روان‌سنجی معتبر.",
            "Backed by controlled experimental studies and validated psychometric literature."
        )
    ),
    E3(
        badge = "E3",
        label = BilingualText("شواهد محدود/مقدماتی (E3)", "Preliminary Evidence (E3)"),
        summary = BilingualText(
            "پارادایم‌های مشاهده‌ای یا تک‌مطالعه‌ای که شکل‌پذیری ویژه تکلیف را نشان می‌دهند.",
            "Observational or single-study paradigms demonstrating task-specific plasticity."
        )
    ),
    E4(
        badge = "E4",
        label = BilingualText("آزمایشی/نظری (E4)", "Experimental / Theoretical (E4)"),
        summary = BilingualText(
            "پارادایم‌های شناختی با سازوکار محتمل که در حال پژوهش فعال هستند.",
            "Mechanistically plausible cognitive paradigms under active empirical investigation."
        )
    )
}

/**
 * Explicit scientific boundary distinguishing task mastery, near transfer, and unsupported far transfer.
 */
enum class TransferScope(val label: BilingualText, val description: BilingualText) {
    TASK_SPECIFIC_MASTERY(
        label = BilingualText("تسلط ویژه تکلیف", "Task-Specific Mastery"),
        description = BilingualText(
            "بهبود پایدار و قابل اندازه‌گیری در همان تکلیف تمرین‌شده (پشتیبانی علمی قوی).",
            "Reliable, measurable improvement directly on the practiced paradigm (strong empirical support)."
        )
    ),
    NEAR_TRANSFER(
        label = BilingualText("انتقال نزدیک", "Near Transfer"),
        description = BilingualText(
            "انتقال محدود به تکالیف بسیار مشابه با سازوکارهای شناختی مشترک.",
            "Bounded generalization to structurally similar tasks sharing overlapping cognitive mechanisms."
        )
    ),
    FAR_TRANSFER_UNSUPPORTED(
        label = BilingualText("عدم ادعای انتقال دور", "Far Transfer Not Claimed"),
        description = BilingualText(
            "هدف ادعای افزایش بهره هوشی عمومی (عامل g) یا درمان پزشکی ندارد.",
            "HADAF never claims guaranteed general intelligence (g-factor) augmentation or medical treatment."
        )
    )
}

/**
 * Chronometric trial outlier tag recorded immutably in the raw ledger without mutating raw data.
 */
enum class OutlierFlag {
    VALID,
    ANTICIPATORY_SUB_100MS,
    LAPSE_OVER_3SD,
    TIMEOUT
}

/**
 * Adaptive GPU/UI rendering tier for thermal and chronometric determinism.
 */
enum class RenderingTier(val title: BilingualText, val description: BilingualText) {
    ULTRA(
        title = BilingualText("فوق‌العاده (Ultra)", "Ultra (High)"),
        description = BilingualText(
            "شیدرهای کامل AGSL، شبکه سه‌بعدی تعاملی ۶۰/۱۲۰ هرتز و بازخورد صوتی-لمسی کامل.",
            "Full AGSL procedural shaders, 60/120Hz 3D lattice projection, and full synesthetic feedback."
        )
    ),
    BALANCED(
        title = BilingualText("متعادل (Balanced)", "Balanced"),
        description = BilingualText(
            "رندر سه‌بعدی بهینه در منوها و صفحه دوبعدی خالص در حین آزمون‌های زمان‌دار.",
            "Optimized 3D hubs with zero-overhead 2D orthographic arena during timed cognitive trials."
        )
    ),
    CHRONOMETRIC_PURE(
        title = BilingualText("خلوص زمان‌سنجی (کاهش حرکت)", "Chronometric Pure (Reduced Motion)"),
        description = BilingualText(
            "حذف تمام جلوه‌های سه‌بعدی و انیمیشن‌های غیرضروری برای حداکثر دقت زمان‌سنجی.",
            "Disables decorative shaders and transitions for maximum battery longevity and VSYNC purity."
        )
    )
}

/**
 * Glass-box user governance state over every Bayesian/Staircase adaptation decision.
 */
enum class AdaptationUserAction {
    PENDING,
    INSPECTED,
    ACCEPTED,
    OVERRIDDEN
}

/**
 * Circadian time-of-day window factored into multi-variable difficulty calibration.
 */
enum class CircadianWindow(val label: BilingualText) {
    MORNING(BilingualText("صبحگاهی (۰۵–۱۱)", "Morning (05:00–11:59)")),
    AFTERNOON(BilingualText("نیمروز (۱۲–۱۶)", "Afternoon (12:00–16:59)")),
    EVENING(BilingualText("عصرگاهی (۱۷–۲۲)", "Evening (17:00–22:59)")),
    LATE_NIGHT(BilingualText("شبانه (۲۳–۰۴)", "Late Night (23:00–04:59)"));

    companion object {
        fun fromHourOfDay(hour24: Int): CircadianWindow = when (hour24.mod(24)) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..22 -> EVENING
            else -> LATE_NIGHT
        }
    }
}

/**
 * Seed namespace ensuring standardized assessments never reuse practice/training stimulus sequences.
 */
enum class StimulusSeedDomain(val domainSalt: Long) {
    PRACTICE(0x10A4_5F11L),
    ADAPTIVE_TRAINING(0x23B8_9C22L),
    BASELINE_ASSESSMENT(0x47D1_E033L),
    INDEPENDENT_ASSESSMENT(0x6AF3_7744L),
    RETENTION_ASSESSMENT(0x7C92_B855L)
}

/**
 * Exhaustive enumeration of all 31 mandatory playable exercises across the 4 laboratories:
 * 10 VISION + 9 TYPE + 10 READ + 11 BRAIN + 8 MEMORY = 48 exercises.
 */
enum class ExerciseId(
    val id: String,
    val laboratory: LaboratoryId,
    val orderInLab: Int,
    val defaultEvidenceTier: EvidenceTier,
    val primaryMetricLabel: BilingualText,
    val minDifficulty: Int = 1,
    val maxDifficulty: Int = 10,
    val versionTag: String = "1.0.0"
) {
    // --- LAB 1: VISION (7 Exercises) ---
    VISION_VISUAL_SEARCH(
        id = "vision_visual_search",
        laboratory = LaboratoryId.VISION,
        orderInLab = 1,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("حساسیت d' و شیب جستجو", "Sensitivity d' & Search Slope")
    ),
    VISION_MOT(
        id = "vision_mot",
        laboratory = LaboratoryId.VISION,
        orderInLab = 2,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("ظرفیت ردیابی چندشیء", "Tracked Object Capacity")
    ),
    VISION_DISCRIMINATION(
        id = "vision_discrimination",
        laboratory = LaboratoryId.VISION,
        orderInLab = 3,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("آستانه تمایز زاویه/کنتراست", "Orientation/Contrast Threshold")
    ),
    VISION_PERIPHERAL_UFOV(
        id = "vision_peripheral_ufov",
        laboratory = LaboratoryId.VISION,
        orderInLab = 4,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("دقت میدان دید مفید (UFOV)", "Eccentricity Detection Accuracy")
    ),
    VISION_PATTERN_RECOGNITION(
        id = "vision_pattern_recognition",
        laboratory = LaboratoryId.VISION,
        orderInLab = 5,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت تکمیل ماتریس فضایی", "Spatial Matrix Accuracy")
    ),
    VISION_ATTENTION_SWITCHING(
        id = "vision_attention_switching",
        laboratory = LaboratoryId.VISION,
        orderInLab = 6,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("هزینه رهاسازی توجه (ms)", "Disengagement Cost (ms)")
    ),
    VISION_SEQUENCE_RECALL(
        id = "vision_sequence_recall",
        laboratory = LaboratoryId.VISION,
        orderInLab = 7,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("فراخنای فضایی کورسی", "Corsi Spatial-Temporal Span")
    ),

    // --- LAB 2: TYPE (9 Exercises) ---
    TYPE_PRECISION_ACCURACY(
        id = "type_precision_accuracy",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 1,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("دقت بدون خطا (%)", "Zero-Error Precision (%)")
    ),
    TYPE_CHRONOMETRIC_SPRINT(
        id = "type_chronometric_sprint",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 2,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("سرعت خالص (Net WPM)", "Net WPM")
    ),
    TYPE_WEAK_DIGRAPH(
        id = "type_weak_digraph",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 3,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("تاخیر دونگاره‌های ضعیف (ms)", "Weak Digraph Latency (ms)")
    ),
    TYPE_METRONOMIC_RHYTHM(
        id = "type_metronomic_rhythm",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 4,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("ثبات ریتم (IKI CV)", "Rhythm Consistency (IKI CV)")
    ),
    TYPE_BLIND_MASKED(
        id = "type_blind_masked",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 5,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت حس عمقی بدون بازخورد", "Proprioceptive Blind Accuracy")
    ),
    TYPE_LEXICAL_FLUENCY(
        id = "type_lexical_fluency",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 6,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("روانی واژگان پربسامد (CPM)", "Lexical Burst Rate (CPM)")
    ),
    TYPE_SYNTACTIC_ORTHOGRAPHY(
        id = "type_syntactic_orthography",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 7,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت نیم‌فاصله و نحو (%)", "ZWNJ & Syntactic Fidelity (%)")
    ),
    TYPE_ERROR_RECOVERY(
        id = "type_error_recovery",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 8,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("سرعت بازیابی خطا (ms)", "Error Recovery Latency (ms)")
    ),
    TYPE_CUSTOM_CORPUS(
        id = "type_custom_corpus",
        laboratory = LaboratoryId.TYPE,
        orderInLab = 9,
        defaultEvidenceTier = EvidenceTier.E3,
        primaryMetricLabel = BilingualText("بازده کلیدزنی متن دلخواه", "Custom Corpus Net WPM")
    ),

    // --- LAB 3: READ (7 Exercises) ---
    READ_PACED_CONTROLLED(
        id = "read_paced_controlled",
        laboratory = LaboratoryId.READ,
        orderInLab = 1,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("نرخ مطالعه موثر (ERR)", "Effective Reading Rate (ERR)")
    ),
    READ_DEEP_COMPREHENSION(
        id = "read_deep_comprehension",
        laboratory = LaboratoryId.READ,
        orderInLab = 2,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("درک تحلیلی و استنباط (%)", "Analytical Comprehension (%)")
    ),
    READ_IMMEDIATE_DELAYED_RECALL(
        id = "read_immediate_delayed_recall",
        laboratory = LaboratoryId.READ,
        orderInLab = 3,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("بازیابی فوری و تاخیری (%)", "Cued & Free Recall (%)")
    ),
    READ_DISTRACTOR_RESILIENT(
        id = "read_distractor_resilient",
        laboratory = LaboratoryId.READ,
        orderInLab = 4,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("پایداری معنایی تحت مزاحمت", "Interference-Resilient ERR")
    ),
    READ_RSVP_ORP(
        id = "read_rsvp_orp",
        laboratory = LaboratoryId.READ,
        orderInLab = 5,
        defaultEvidenceTier = EvidenceTier.E3,
        primaryMetricLabel = BilingualText("نرخ موثر RSVP با نقطه کانونی ORP", "ORP-Anchored RSVP ERR")
    ),
    READ_ADAPTIVE_PACE(
        id = "read_adaptive_pace",
        laboratory = LaboratoryId.READ,
        orderInLab = 6,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("سرعت تطبیقی کالیبره‌شده", "Calibrated Adaptive ERR")
    ),
    READ_LONG_TERM_RETENTION(
        id = "read_long_term_retention",
        laboratory = LaboratoryId.READ,
        orderInLab = 7,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("ماندگاری بلندمدت بین‌جلسه‌ای", "Spaced Retention Accuracy (%)")
    ),

    // --- LAB 4: BRAIN (8 Exercises) ---
    BRAIN_DUAL_N_BACK(
        id = "brain_dual_n_back",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 1,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("سطح N-Back و شاخص d'", "Parametric N-Level & d'")
    ),
    BRAIN_INHIBITORY_CONTROL(
        id = "brain_inhibitory_control",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 2,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("اثر هم‌خوانی و مهار (ms)", "Congruence Conflict Cost (ms)")
    ),
    BRAIN_TASK_SWITCHING(
        id = "brain_task_switching",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 3,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("هزینه تعویض قاعده (ms)", "Rule Switch Cost (ms)")
    ),
    BRAIN_SEQUENCE_SPAN(
        id = "brain_sequence_span",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 4,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("ظرفیت حافظه کاری K", "Working Memory Capacity K")
    ),
    BRAIN_DEDUCTIVE_RELATIONAL(
        id = "brain_deductive_relational",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 5,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("نمره کارایی معکوس استنتاج (IES)", "Deductive Inverse Efficiency (IES)")
    ),
    BRAIN_FLUID_PATTERN(
        id = "brain_fluid_pattern",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 6,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت کشف قاعده سیال (%)", "Rule-Induction Accuracy (%)")
    ),
    BRAIN_MENTAL_ARITHMETIC(
        id = "brain_mental_arithmetic",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 7,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("محاسبه عملیاتی زنجیره‌ای (IES)", "Chained Operational IES")
    ),
    BRAIN_SUSTAINED_DIVIDED(
        id = "brain_sustained_divided",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 8,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("پایداری گوش‌به‌زنگی دوگانه (d')", "Dual-Task Vigilance d'")
    ),

    // --- LAB 5: MEMORY (8 Exercises) ---
    MEM_FORWARD_SPAN(
        id = "mem_forward_span",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 1,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("محدودهٔ فراخنای حروف", "Forward Span (tokens)")
    ),
    MEM_BACKWARD_SPAN(
        id = "mem_backward_span",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 2,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("فراخنای معکوس", "Backward Span (tokens)")
    ),
    MEM_PAIRED_ASSOCIATES(
        id = "mem_paired_associates",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 3,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("نسبت یادآوری جفت", "Paired-Associate Recall (%)")
    ),
    MEM_DELAYED_RECALL(
        id = "mem_delayed_recall",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 4,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("نسبت یادآوری آزاد", "Free-Recall Proportion")
    ),
    MEM_PROSPECTIVE(
        id = "mem_prospective",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 5,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("ضربهٔ کالیبره‌شدهٔ قصد", "Calibrated Prospective Hit")
    ),
    MEM_SEQUENCE_LEARNING(
        id = "mem_sequence_learning",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 6,
        defaultEvidenceTier = EvidenceTier.E3,
        primaryMetricLabel = BilingualText("شاخص یادگیری نهفته", "Implicit Learning Index")
    ),
    MEM_PATTERN_MEMORY(
        id = "mem_pattern_memory",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 7,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت الگوی دیداری", "Pattern Accuracy (%)")
    ),
    MEM_RUNNING_UPDATING(
        id = "mem_running_updating",
        laboratory = LaboratoryId.MEMORY,
        orderInLab = 8,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت به‌روزرسانی", "Updating Accuracy (%)")
    ),

    // --- LAB 1 (continued): three VISION protocols added in v5.6 ---
    VISION_CONJUNCTION_SEARCH(
        id = "vision_conjunction_search",
        laboratory = LaboratoryId.VISION,
        orderInLab = 8,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("شیب جستجوی پیوندی", "Conjunction Search Slope")
    ),
    VISION_CONTRAST_THRESHOLD(
        id = "vision_contrast_threshold",
        laboratory = LaboratoryId.VISION,
        orderInLab = 9,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("آستانهٔ کنتراست", "Contrast Threshold")
    ),
    VISION_EXOGENOUS_CUE(
        id = "vision_exogenous_cue",
        laboratory = LaboratoryId.VISION,
        orderInLab = 10,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("سود نشانهٔ بیرونی (ms)", "Exogenous Cue Benefit (ms)")
    ),

    // --- LAB 4 (continued): three BRAIN protocols added in v5.3 ---
    BRAIN_NBACK_UPDATING(
        id = "brain_nback_updating",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 9,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("به‌روزرسانی زیر فشار فریب", "Updating Under Lure Pressure")
    ),
    BRAIN_RULE_SHIFTING(
        id = "brain_rule_shifting",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 10,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("هزینهٔ تغییر قاعده (ms)", "Rule Shift Cost (ms)")
    ),
    BRAIN_VIGILANCE_SUSTAINED(
        id = "brain_vigilance_sustained",
        laboratory = LaboratoryId.BRAIN,
        orderInLab = 11,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("نگهداشت توجه در بلوک طولانی", "Sustained Vigilance")
    ),

    // --- LAB 3 (continued): three READ protocols added in v5.5 ---
    READ_PREDICTION_CLOZE(
        id = "read_prediction_cloze",
        laboratory = LaboratoryId.READ,
        orderInLab = 8,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت پیش‌بینی واژه", "Word Prediction Accuracy")
    ),
    READ_ARGUMENT_MAPPING(
        id = "read_argument_mapping",
        laboratory = LaboratoryId.READ,
        orderInLab = 9,
        defaultEvidenceTier = EvidenceTier.E2,
        primaryMetricLabel = BilingualText("دقت نقشهٔ استدلال", "Argument Map Accuracy")
    ),
    READ_SPEED_COMPREHENSION(
        id = "read_speed_comprehension",
        laboratory = LaboratoryId.READ,
        orderInLab = 10,
        defaultEvidenceTier = EvidenceTier.E1,
        primaryMetricLabel = BilingualText("نرخ مؤثر با سقف سرعت", "Effective Rate Under a Speed Cap")
    );

    companion object {
        fun byLaboratory(lab: LaboratoryId): List<ExerciseId> =
            entries.filter { it.laboratory == lab }.sortedBy { it.orderInLab }

        fun fromId(id: String): ExerciseId? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Raw chronometric trial input captured via SystemClock.elapsedRealtimeNanos() and Choreographer VSYNC.
 */
data class RawTrialObservation(
    val trialIndex: Int,
    val stimulusOnsetNanos: Long,
    val responseTimestampNanos: Long?,
    val isSignalTrial: Boolean,
    val userRespondedSignal: Boolean,
    val isCorrect: Boolean,
    val conditionTag: String = "STANDARD",
    val eccentricityDegrees: Double = 0.0,
    val setSize: Int = 4
) {
    val reactionTimeNanos: Long?
        get() = responseTimestampNanos?.let { (it - stimulusOnsetNanos).coerceAtLeast(0L) }

    val reactionTimeMs: Double?
        get() = reactionTimeNanos?.let { it / 1_000_000.0 }
}

/**
 * Verified peer-reviewed scientific reference specification.
 */
data class ScientificReferenceSpec(
    val refId: String,
    val authors: String,
    val year: Int,
    val title: String,
    val journal: String,
    val doi: String,
    val pmid: String?,
    val evidenceTier: EvidenceTier,
    val keyFinding: BilingualText
)

/**
 * Outcome-level evidence mapping linking a specific exercise outcome to peer-reviewed citations.
 */
data class OutcomeEvidenceSpec(
    val recordId: String,
    val exerciseId: ExerciseId,
    val outcomeMetricName: BilingualText,
    val evidenceTier: EvidenceTier,
    val transferScope: TransferScope,
    val referenceIds: List<String>,
    val honestLimitationNote: BilingualText
)

/**
 * Complete protocol specification for an exercise across any of the 4 laboratories.
 */
data class ExerciseProtocolSpec(
    val exerciseId: ExerciseId,
    val name: BilingualText,
    val tagline: BilingualText,
    val cognitiveMechanism: BilingualText,
    val instructions: List<BilingualText>,
    val limitationSummary: BilingualText,
    val targetAccuracyThreshold: Double,
    val defaultTrialCount: Int,
    val stimulusDurationMsAtLevel1: Long,
    val minStimulusDurationMs: Long,
    val referenceIds: List<String>
)
