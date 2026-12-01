package ir.hadaf.science

import ir.hadaf.domain.model.EvidenceLevel
import ir.hadaf.domain.model.Laboratory

/**
 * The outcome that an exercise is claimed to improve, and how strong the evidence is for it.
 *
 * HADAF separates three claims, following the standard transfer taxonomy:
 *
 *  - [TASK_PERFORMANCE]: the score on this exercise itself.
 *  - [NEAR_TRANSFER]: a different task that shares stimulus or response demands.
 *  - [FAR_TRANSFER]: an unrelated ability such as fluid reasoning.
 *
 * A catalogue entry must never claim [FAR_TRANSFER] above E4 unless EVIDENCE_REGISTER.md contains
 * a systematic review that supports it.
 */
enum class ClaimType(val id: String, val labelEn: String, val labelFa: String) {
    TASK_PERFORMANCE("task", "Performance on this task", "عملکرد در همین تکلیف"),
    NEAR_TRANSFER("near", "Near transfer", "انتقال نزدیک"),
    FAR_TRANSFER("far", "Far transfer", "انتقال دور"),
}

/** One evidence-backed claim about one exercise outcome. */
data class EvidenceClaim(
    val claimType: ClaimType,
    val statementEn: String,
    val statementFa: String,
    val level: EvidenceLevel,
    val referenceIds: List<String>,
)

/**
 * The public description of one exercise, including its honest scientific position.
 *
 * The Scientific Library screen renders this record verbatim. Nothing here is generated at run
 * time, so the wording can be reviewed before a release.
 */
data class ExerciseInfo(
    val id: String,
    val laboratory: Laboratory,
    val nameEn: String,
    val nameFa: String,
    val targetAbilityEn: String,
    val targetAbilityFa: String,
    val instructionsEn: List<String>,
    val instructionsFa: List<String>,
    val measuredOutcomesEn: List<String>,
    val measuredOutcomesFa: List<String>,
    val claims: List<EvidenceClaim>,
    val durationMinutesEn: String,
    val durationMinutesFa: String,
)

/**
 * The single catalogue of exercises. The identifiers must match the `exerciseId` of the runtime
 * classes in the `labs` package and the `exercise_id` column in the database.
 */
object ExerciseCatalog {

    const val VISION_SEARCH = "vision.search"
    const val VISION_DISCRIMINATION = "vision.discrimination"
    const val VISION_TRACKING = "vision.tracking"
    const val VISION_PERIPHERAL = "vision.peripheral"
    const val VISION_SEQUENCE = "vision.sequence"

    const val TYPE_ACCURACY = "type.accuracy"
    const val TYPE_TIMED = "type.timed"
    const val TYPE_WEAK_KEY = "type.weak_key"
    const val TYPE_RHYTHM = "type.rhythm"
    const val TYPE_BLIND = "type.blind"
    const val TYPE_ERROR_CORRECTION = "type.correction"
    const val TYPE_CUSTOM = "type.custom"

    const val READ_CONTROLLED = "read.controlled"
    const val READ_COMPREHENSION = "read.comprehension"
    const val READ_RSVP = "read.rsvp"
    const val READ_RECALL = "read.recall"

    const val BRAIN_NBACK = "brain.nback"
    const val BRAIN_FLANKER = "brain.flanker"
    const val BRAIN_SWITCH = "brain.switch"
    const val BRAIN_SEQUENCE = "brain.sequence"
    const val BRAIN_ARITHMETIC = "brain.arithmetic"

    private val byId: Map<String, ExerciseInfo> = buildMap {
        // -------------------------------------------------------------------- VISION
        put(
            VISION_SEARCH,
            ExerciseInfo(
                id = VISION_SEARCH,
                laboratory = Laboratory.VISION,
                nameEn = "Visual search",
                nameFa = "جست‌وجوی دیداری",
                targetAbilityEn = "Finding a defined target among similar distractors",
                targetAbilityFa = "یافتن هدف مشخص در میان محرک‌های مزاحم مشابه",
                instructionsEn = listOf(
                    "A field of items appears. Exactly one item can be the target.",
                    "Touch the target as fast as you can. If there is no target, touch nothing.",
                    "The number of items grows with the level.",
                ),
                instructionsFa = listOf(
                    "دسته‌ای از آیتم‌ها نمایش داده می‌شود. حداکثر یک آیتم می‌تواند هدف باشد.",
                    "هرچه می‌توانید سریع‌تر هدف را لمس کنید. اگر هدفی نیست، چیزی را لمس نکنید.",
                    "با بالا رفتن سطح، تعداد آیتم‌ها بیشتر می‌شود.",
                ),
                measuredOutcomesEn = listOf(
                    "Accuracy", "Median response time", "d-prime", "Response criterion",
                    "Missed targets", "False alarms",
                ),
                measuredOutcomesFa = listOf(
                    "دقت", "میانهٔ زمان پاسخ", "دی‌پرایم", "معیار پاسخ",
                    "اهداف ازدست‌رفته", "هشدارهای نادرست",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Search speed and accuracy for this display improve with practice.",
                        statementFa = "سرعت و دقت جست‌وجو در این نمایش با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-TREISMAN-1980", "REF-WOLFE-2021"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "Some perceptual learning transfers to untrained search displays, " +
                            "especially when the target feature is unchanged.",
                        statementFa = "بخشی از یادگیری ادراکی به نمایش‌های تمرین‌نشده منتقل می‌شود، " +
                            "به‌ویژه وقتی ویژگی هدف تغییر نکند.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-DOSHER-2017"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "No convincing evidence that search practice improves general " +
                            "intelligence, driving safety, or academic performance.",
                        statementFa = "شواهد متقاعدکننده‌ای وجود ندارد که تمرین جست‌وجو هوش عمومی، " +
                            "ایمنی رانندگی یا عملکرد تحصیلی را بهتر کند.",
                        level = EvidenceLevel.E4,
                        referenceIds = listOf("REF-SIMONS-2016", "REF-MELBY-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            VISION_DISCRIMINATION,
            ExerciseInfo(
                id = VISION_DISCRIMINATION,
                laboratory = Laboratory.VISION,
                nameEn = "Visual discrimination",
                nameFa = "تمایز دیداری",
                targetAbilityEn = "Telling two similar stimuli apart under time pressure",
                targetAbilityFa = "تمایز دو محرک مشابه زیر فشار زمان",
                instructionsEn = listOf(
                    "Two patterns appear for a short time.",
                    "Decide whether they are the same or different.",
                    "The difference becomes smaller as the level rises.",
                ),
                instructionsFa = listOf(
                    "دو الگو برای مدت کوتاهی نمایش داده می‌شود.",
                    "تصمیم بگیرید یکسان‌اند یا متفاوت.",
                    "با بالا رفتن سطح، تفاوت کوچک‌تر می‌شود.",
                ),
                measuredOutcomesEn = listOf(
                    "Accuracy", "Median response time", "d-prime", "Response criterion",
                ),
                measuredOutcomesFa = listOf(
                    "دقت", "میانهٔ زمان پاسخ", "دی‌پرایم", "معیار پاسخ",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Discrimination thresholds improve with practice on the trained " +
                            "orientation or feature.",
                        statementFa = "آستانهٔ تمایز برای جهت یا ویژگی تمرین‌شده با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-DOSHER-2017"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "Transfer occurs when the trained feature and the untrained " +
                            "feature are close, and is weak otherwise.",
                        statementFa = "انتقال زمانی رخ می‌دهد که ویژگی تمرین‌شده و ویژگی تمرین‌نشده " +
                            "نزدیک باشند؛ در غیر این صورت ضعیف است.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-DOSHER-2017"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            VISION_TRACKING,
            ExerciseInfo(
                id = VISION_TRACKING,
                laboratory = Laboratory.VISION,
                nameEn = "Multiple object tracking",
                nameFa = "ردیابی چند شیء",
                targetAbilityEn = "Keeping attention on several moving objects at once",
                targetAbilityFa = "نگه‌داشتن توجه روی چند شیء متحرک به‌طور هم‌زمان",
                instructionsEn = listOf(
                    "Several objects are highlighted as targets.",
                    "All objects move. The targets keep their identity.",
                    "When everything stops, select the objects that were targets.",
                ),
                instructionsFa = listOf(
                    "چند شیء به‌عنوان هدف برجسته می‌شوند.",
                    "همهٔ اشیاء حرکت می‌کنند. هدف‌ها هویت خود را نگه می‌دارند.",
                    "وقتی حرکت متوقف شد، اشیائی را که هدف بودند انتخاب کنید.",
                ),
                measuredOutcomesEn = listOf(
                    "Tracking accuracy", "Median response time", "Valid trials",
                ),
                measuredOutcomesFa = listOf(
                    "دقت ردیابی", "میانهٔ زمان پاسخ", "تلاش‌های معتبر",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Tracking capacity for a fixed object set improves with practice.",
                        statementFa = "ظرفیت ردیابی برای مجموعهٔ ثابتی از اشیاء با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-PYLYSHYN-1988", "REF-MEYERHOFF-2017"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "A systematic review of the leading commercial tracking trainer " +
                            "found no reliable far transfer to sport, driving, or general cognition.",
                        statementFa = "یک مرور نظام‌مند روی مشهورترین ابزار تجاری ردیابی، انتقال دور " +
                            "قابل‌اعتمادی به ورزش، رانندگی یا شناخت عمومی نیافت.",
                        level = EvidenceLevel.E4,
                        referenceIds = listOf("REF-VATER-2021"),
                    ),
                ),
                durationMinutesEn = "about 4 minutes",
                durationMinutesFa = "حدود ۴ دقیقه",
            ),
        )

        put(
            VISION_PERIPHERAL,
            ExerciseInfo(
                id = VISION_PERIPHERAL,
                laboratory = Laboratory.VISION,
                nameEn = "Peripheral detection",
                nameFa = "تشخیص محیطی",
                targetAbilityEn = "Noticing a change away from the point of fixation",
                targetAbilityFa = "توجه به تغییر دور از نقطهٔ تثبیت نگاه",
                instructionsEn = listOf(
                    "Keep your eyes on the centre marker.",
                    "A shape can appear away from the centre.",
                    "Touch Yes when you see it, and No when the trial ends without one.",
                ),
                instructionsFa = listOf(
                    "نگاه خود را روی نشانگر مرکزی نگه دارید.",
                    "ممکن است شکلی دور از مرکز ظاهر شود.",
                    "اگر آن را دیدید «بله» و اگر ندیدید «خیر» را لمس کنید.",
                ),
                measuredOutcomesEn = listOf("Accuracy", "d-prime", "Median response time"),
                measuredOutcomesFa = listOf("دقت", "دی‌پرایم", "میانهٔ زمان پاسخ"),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Detection at a trained eccentricity improves with practice.",
                        statementFa = "تشخیص در زاویهٔ تمرین‌شده با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-DOSHER-2017"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "HADAF cannot measure eye position. The instruction to fixate is " +
                            "not verified by the device.",
                        statementFa = "هدف نمی‌تواند موقعیت چشم را بسنجد. دستور تثبیت نگاه با دستگاه " +
                            "تأیید نمی‌شود.",
                        level = EvidenceLevel.E4,
                        referenceIds = listOf("REF-HADAF-LIMITS"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            VISION_SEQUENCE,
            ExerciseInfo(
                id = VISION_SEQUENCE,
                laboratory = Laboratory.VISION,
                nameEn = "Visual sequence recall",
                nameFa = "یادآوری دنبالهٔ دیداری",
                targetAbilityEn = "Remembering the order of a short sequence of positions",
                targetAbilityFa = "به‌خاطرسپردن ترتیب دنبالهٔ کوتاهی از موقعیت‌ها",
                instructionsEn = listOf(
                    "Squares light up one after another.",
                    "Repeat the order by touching the same squares.",
                    "The sequence gets longer as the level rises.",
                ),
                instructionsFa = listOf(
                    "مربع‌ها یکی پس از دیگری روشن می‌شوند.",
                    "ترتیب را با لمس همان مربع‌ها تکرار کنید.",
                    "با بالا رفتن سطح، دنباله بلندتر می‌شود.",
                ),
                measuredOutcomesEn = listOf(
                    "Sequence length", "Accuracy", "Item errors", "Order errors",
                ),
                measuredOutcomesFa = listOf(
                    "طول دنباله", "دقت", "خطای آیتم", "خطای ترتیب",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Serial recall of spatial positions improves with practice.",
                        statementFa = "یادآوری زنجیره‌ای موقعیت‌های فضایی با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-BADDELEY-1974"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        // -------------------------------------------------------------------- TYPE
        put(
            TYPE_TIMED,
            ExerciseInfo(
                id = TYPE_TIMED,
                laboratory = Laboratory.TYPE,
                nameEn = "Timed typing",
                nameFa = "تایپ زمان‌دار",
                targetAbilityEn = "Producing accurate text at a steady pace",
                targetAbilityFa = "تولید متن درست با آهنگی یکدست",
                instructionsEn = listOf(
                    "Type the text exactly as shown.",
                    "The timer starts at the first keystroke.",
                    "Speed and accuracy are reported separately. A fast, wrong session is not progress.",
                ),
                instructionsFa = listOf(
                    "متن را دقیقاً همان‌گونه که نمایش داده می‌شود تایپ کنید.",
                    "زمان‌سنج با نخستین کلید آغاز می‌شود.",
                    "سرعت و دقت جداگانه گزارش می‌شوند. جلسهٔ سریع و نادرست پیشرفت نیست.",
                ),
                measuredOutcomesEn = listOf(
                    "Net words per minute", "Character accuracy", "Corrected errors",
                    "Uncorrected errors", "Rhythm consistency",
                ),
                measuredOutcomesFa = listOf(
                    "واژه در دقیقهٔ خالص", "دقت نویسه", "خطاهای اصلاح‌شده",
                    "خطاهای اصلاح‌نشده", "یکدستی آهنگ",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Typing speed and accuracy improve with deliberate practice.",
                        statementFa = "سرعت و دقت تایپ با تمرین هدفمند بهتر می‌شود.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-SALTHOUSE-1986"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "Skill transfers to other keyboards and other text with a loss.",
                        statementFa = "مهارت با افت به صفحه‌کلیدهای دیگر و متن‌های دیگر منتقل می‌شود.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-SALTHOUSE-1986"),
                    ),
                ),
                durationMinutesEn = "about 2 minutes",
                durationMinutesFa = "حدود ۲ دقیقه",
            ),
        )

        put(
            TYPE_ACCURACY,
            ExerciseInfo(
                id = TYPE_ACCURACY,
                laboratory = Laboratory.TYPE,
                nameEn = "Accuracy training",
                nameFa = "تمرین دقت",
                targetAbilityEn = "Reducing uncorrected errors before raising speed",
                targetAbilityFa = "کاهش خطاهای اصلاح‌نشده پیش از افزایش سرعت",
                instructionsEn = listOf(
                    "Type the text slowly enough to stay accurate.",
                    "There is no time limit.",
                    "The result shows uncorrected errors first and speed second.",
                ),
                instructionsFa = listOf(
                    "متن را به‌اندازه‌ای آهسته تایپ کنید که دقت حفظ شود.",
                    "محدودیت زمانی وجود ندارد.",
                    "نتیجه نخست خطاهای اصلاح‌نشده و سپس سرعت را نشان می‌دهد.",
                ),
                measuredOutcomesEn = listOf(
                    "Character accuracy", "Uncorrected errors", "Net words per minute",
                ),
                measuredOutcomesFa = listOf(
                    "دقت نویسه", "خطاهای اصلاح‌نشده", "واژه در دقیقهٔ خالص",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Emphasising accuracy first is a standard motor-skill training " +
                            "order for keyboarding.",
                        statementFa = "تأکید بر دقت در آغاز، ترتیب رایج آموزش مهارت حرکتی صفحه‌کلید است.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-SALTHOUSE-1986"),
                    ),
                ),
                durationMinutesEn = "about 2 minutes",
                durationMinutesFa = "حدود ۲ دقیقه",
            ),
        )

        put(
            TYPE_RHYTHM,
            ExerciseInfo(
                id = TYPE_RHYTHM,
                laboratory = Laboratory.TYPE,
                nameEn = "Rhythm training",
                nameFa = "تمرین آهنگ",
                targetAbilityEn = "Steady inter-keystroke timing instead of burst typing",
                targetAbilityFa = "یکدستی فاصلهٔ کلیدها به‌جای تایپ تکان‌تکانی",
                instructionsEn = listOf(
                    "Type the text at a constant pace.",
                    "Do not stop and restart. Keep every keystroke evenly spaced.",
                    "The result reports the variation of the keystroke interval.",
                ),
                instructionsFa = listOf(
                    "متن را با آهنگی یکنواخت تایپ کنید.",
                    "توقف و شروع دوباره نکنید. فاصلهٔ کلیدها را یکدست نگه دارید.",
                    "نتیجه پراکندگی فاصلهٔ کلیدها را گزارش می‌کند.",
                ),
                measuredOutcomesEn = listOf("Rhythm consistency", "Net words per minute", "Accuracy"),
                measuredOutcomesFa = listOf("یکدستی آهنگ", "واژه در دقیقهٔ خالص", "دقت"),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Timing variability is a measurable property of skilled typing.",
                        statementFa = "پراکندگی زمان‌بندی ویژگی قابل‌اندازه‌گیری تایپ ماهرانه است.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-SALTHOUSE-1986"),
                    ),
                ),
                durationMinutesEn = "about 2 minutes",
                durationMinutesFa = "حدود ۲ دقیقه",
            ),
        )

        // -------------------------------------------------------------------- READ
        put(
            READ_CONTROLLED,
            ExerciseInfo(
                id = READ_CONTROLLED,
                laboratory = Laboratory.READ,
                nameEn = "Controlled reading",
                nameFa = "خواندن کنترل‌شده",
                targetAbilityEn = "Reading a text at a pace you choose, with full comprehension",
                targetAbilityFa = "خواندن متن با سرعت انتخابی خود و درک کامل",
                instructionsEn = listOf(
                    "Read the text at your normal pace.",
                    "Answer the questions without looking back.",
                    "Speed and comprehension are shown together. Speed alone is not progress.",
                ),
                instructionsFa = listOf(
                    "متن را با سرعت معمول خود بخوانید.",
                    "بدون نگاه دوباره به پرسش‌ها پاسخ دهید.",
                    "سرعت و درک مطلب با هم نمایش داده می‌شوند. سرعت تنها پیشرفت نیست.",
                ),
                measuredOutcomesEn = listOf(
                    "Reading speed", "Comprehension accuracy", "Aligned reading index",
                ),
                measuredOutcomesFa = listOf(
                    "سرعت خواندن", "دقت درک مطلب", "شاخص خواندن هم‌تراز",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Reading speed and comprehension are measurable and stable " +
                            "properties of a reader for a given text difficulty.",
                        statementFa = "سرعت خواندن و درک مطلب برای یک سطح دشواری متن، ویژگی‌های " +
                            "قابل‌اندازه‌گیری و پایدار خواننده هستند.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-RAYNER-2016", "REF-CARVER-2000"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "Reading-rate training raises rate. Evidence that comprehension " +
                            "also improves is mixed.",
                        statementFa = "تمرین سرعت خواندن، سرعت را بالا می‌برد. شواهد بهبود هم‌زمان " +
                            "درک مطلب متفاوت است.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-RAYNER-2016"),
                    ),
                ),
                durationMinutesEn = "about 4 minutes",
                durationMinutesFa = "حدود ۴ دقیقه",
            ),
        )

        put(
            READ_RSVP,
            ExerciseInfo(
                id = READ_RSVP,
                laboratory = Laboratory.READ,
                nameEn = "Rapid serial visual presentation",
                nameFa = "نمایش سریع پیاپی",
                targetAbilityEn = "Reading word groups when the text advances by itself",
                targetAbilityFa = "خواندن گروه‌های واژه وقتی متن خودش پیش می‌رود",
                instructionsEn = listOf(
                    "Words appear one group at a time in the centre.",
                    "The text advances automatically at the chosen rate.",
                    "Comprehension is checked after the text ends.",
                ),
                instructionsFa = listOf(
                    "واژه‌ها یک گروه در هر لحظه در مرکز ظاهر می‌شوند.",
                    "متن با سرعت انتخاب‌شده خودکار پیش می‌رود.",
                    "پس از پایان متن، درک مطلب بررسی می‌شود.",
                ),
                measuredOutcomesEn = listOf(
                    "Reading speed", "Comprehension accuracy", "Aligned reading index",
                ),
                measuredOutcomesFa = listOf(
                    "سرعت خواندن", "دقت درک مطلب", "شاخص خواندن هم‌تراز",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "RSVP produces very fast word recognition for single words.",
                        statementFa = "نمایش سریع پیاپی برای واژه‌های تنها، بازشناسی بسیار سریع می‌سازد.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-RAYNER-2016"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "RSVP removes the eye movements of normal reading, so gains " +
                            "measured in RSVP do not transfer to page reading.",
                        statementFa = "نمایش سریع پیاپی حرکات چشم در خواندن معمول را حذف می‌کند، " +
                            "پس بهبود سنجیده‌شده در آن به خواندن صفحه منتقل نمی‌شود.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-RAYNER-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        // -------------------------------------------------------------------- BRAIN
        put(
            BRAIN_NBACK,
            ExerciseInfo(
                id = BRAIN_NBACK,
                laboratory = Laboratory.BRAIN,
                nameEn = "Working memory updating",
                nameFa = "به‌روزرسانی حافظهٔ کاری",
                targetAbilityEn = "Updating a held item when a new item arrives (n-back)",
                targetAbilityFa = "به‌روزرسانی آیتم نگه‌داشته‌شده با رسیدن آیتم تازه (ان-بک)",
                instructionsEn = listOf(
                    "One item appears at a time.",
                    "Touch Match when the current item equals the item from n steps back.",
                    "n grows with the level. Targets appear on about one trial in three.",
                ),
                instructionsFa = listOf(
                    "هر بار یک آیتم ظاهر می‌شود.",
                    "اگر آیتم کنونی با آیتم n گام قبل یکسان بود، «تطابق» را لمس کنید.",
                    "n با بالا رفتن سطح بیشتر می‌شود. هدف در حدود یک‌سوم تلاش‌ها ظاهر می‌شود.",
                ),
                measuredOutcomesEn = listOf(
                    "Accuracy", "d-prime", "Median response time", "Valid trials",
                ),
                measuredOutcomesFa = listOf(
                    "دقت", "دی‌پرایم", "میانهٔ زمان پاسخ", "تلاش‌های معتبر",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "n-back performance improves substantially with practice.",
                        statementFa = "عملکرد ان-بک با تمرین به‌طور چشمگیر بهتر می‌شود.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-SOVERI-2017", "REF-MELBY-2016"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.NEAR_TRANSFER,
                        statementEn = "Transfer to untrained working-memory tasks is small.",
                        statementFa = "انتقال به تکالیف تمرین‌نشدهٔ حافظهٔ کاری کوچک است.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-MELBY-2016", "REF-SOVERI-2017"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "Transfer to fluid reasoning is small and of little practical " +
                            "significance in healthy adults.",
                        statementFa = "انتقال به استدلال سیال در بزرگسالان سالم کوچک و از نظر عملی " +
                            "کم‌اهمیت است.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-SOVERI-2017", "REF-MELBY-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            BRAIN_FLANKER,
            ExerciseInfo(
                id = BRAIN_FLANKER,
                laboratory = Laboratory.BRAIN,
                nameEn = "Inhibitory control",
                nameFa = "کنترل بازدارنده",
                targetAbilityEn = "Choosing the central stimulus when the surrounding items conflict",
                targetAbilityFa = "انتخاب محرک مرکزی وقتی آیتم‌های اطراف تضاد می‌سازند",
                instructionsEn = listOf(
                    "Five arrows appear.",
                    "Answer the direction of the centre arrow only.",
                    "The surrounding arrows point the same way or the opposite way.",
                ),
                instructionsFa = listOf(
                    "پنج پیکان ظاهر می‌شود.",
                    "فقط جهت پیکان مرکزی را پاسخ دهید.",
                    "پیکان‌های اطراف هم‌جهت یا خلاف جهت هستند.",
                ),
                measuredOutcomesEn = listOf(
                    "Accuracy", "Median response time", "Conflict cost (incongruent minus congruent)",
                ),
                measuredOutcomesFa = listOf(
                    "دقت", "میانهٔ زمان پاسخ", "هزینهٔ تضاد (ناهمخوان منهای همخوان)",
                ),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "The flanker interference effect is one of the most replicated " +
                            "findings in attention research.",
                        statementFa = "اثر تداخل فلانکر یکی از پرتکرارترین یافته‌های پژوهش توجه است.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-ERIKSEN-1974", "REF-MACLEOD-1991"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "No evidence that flanker practice changes real-world self-control.",
                        statementFa = "شواهدی وجود ندارد که تمرین فلانکر خودکنترلی در زندگی واقعی را " +
                            "تغییر دهد.",
                        level = EvidenceLevel.E4,
                        referenceIds = listOf("REF-SIMONS-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            BRAIN_SWITCH,
            ExerciseInfo(
                id = BRAIN_SWITCH,
                laboratory = Laboratory.BRAIN,
                nameEn = "Task switching",
                nameFa = "جابه‌جایی تکلیف",
                targetAbilityEn = "Changing the rule set without losing speed",
                targetAbilityFa = "تغییر مجموعهٔ قاعده بدون از دست دادن سرعت",
                instructionsEn = listOf(
                    "A cue tells you which rule to apply.",
                    "Answer with the current rule only.",
                    "Some trials repeat the previous rule. Some trials switch it.",
                ),
                instructionsFa = listOf(
                    "یک نشانه می‌گوید کدام قاعده را به‌کار ببرید.",
                    "فقط با قاعدهٔ کنونی پاسخ دهید.",
                    "برخی تلاش‌ها قاعدهٔ قبلی را تکرار می‌کنند و برخی آن را عوض می‌کنند.",
                ),
                measuredOutcomesEn = listOf("Accuracy", "Switch cost in milliseconds", "Median response time"),
                measuredOutcomesFa = listOf("دقت", "هزینهٔ جابه‌جایی بر حسب میلی‌ثانیه", "میانهٔ زمان پاسخ"),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Switch costs are a reliable index of the effort to reconfigure " +
                            "a task set.",
                        statementFa = "هزینهٔ جابه‌جایی شاخصی قابل‌اعتماد از تلاش بازآرایی مجموعهٔ تکلیف است.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-MONSWELL-2003", "REF-MONSWELL-2003"),
                    ),
                ),
                durationMinutesEn = "about 4 minutes",
                durationMinutesFa = "حدود ۴ دقیقه",
            ),
        )

        put(
            BRAIN_SEQUENCE,
            ExerciseInfo(
                id = BRAIN_SEQUENCE,
                laboratory = Laboratory.BRAIN,
                nameEn = "Sequence memory",
                nameFa = "حافظهٔ دنباله",
                targetAbilityEn = "Holding and reproducing a short ordered list",
                targetAbilityFa = "نگه‌داشتن و بازتولید فهرست کوتاه مرتب",
                instructionsEn = listOf(
                    "Items appear one at a time.",
                    "Reproduce them in the same order.",
                    "The list grows until two lists in a row are failed.",
                ),
                instructionsFa = listOf(
                    "آیتم‌ها یکی‌یکی ظاهر می‌شوند.",
                    "آن‌ها را به همان ترتیب بازتولید کنید.",
                    "فهرست بلندتر می‌شود تا وقتی دو فهرست پیاپی شکست بخورد.",
                ),
                measuredOutcomesEn = listOf("Sequence length", "Item errors", "Order errors"),
                measuredOutcomesFa = listOf("طول دنباله", "خطای آیتم", "خطای ترتیب"),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Immediate serial recall is a stable, well-characterised measure " +
                            "of short-term memory.",
                        statementFa = "یادآوری زنجیره‌ای فوری، سنجه‌ای پایدار و به‌خوبی توصیف‌شده از " +
                            "حافظهٔ کوتاه‌مدت است.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-BADDELEY-1974", "REF-MILLER-1956"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "Span training raises span for the trained material and does not " +
                            "raise general intelligence.",
                        statementFa = "تمرین فراخنای حافظه، فراخنا را برای همان ماده بالا می‌برد و " +
                            "هوش عمومی را بالا نمی‌برد.",
                        level = EvidenceLevel.E2,
                        referenceIds = listOf("REF-MELBY-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )

        put(
            BRAIN_ARITHMETIC,
            ExerciseInfo(
                id = BRAIN_ARITHMETIC,
                laboratory = Laboratory.BRAIN,
                nameEn = "Mental calculation",
                nameFa = "محاسبهٔ ذهنی",
                targetAbilityEn = "Solving small arithmetic items without a calculator",
                targetAbilityFa = "حل محاسبه‌های کوچک بدون ماشین‌حساب",
                instructionsEn = listOf(
                    "One arithmetic item appears.",
                    "Choose the correct answer from four options.",
                    "The numbers grow with the level.",
                ),
                instructionsFa = listOf(
                    "یک محاسبه ظاهر می‌شود.",
                    "پاسخ درست را از میان چهار گزینه انتخاب کنید.",
                    "با بالا رفتن سطح، اعداد بزرگ‌تر می‌شوند.",
                ),
                measuredOutcomesEn = listOf("Calculation accuracy", "Median response time"),
                measuredOutcomesFa = listOf("دقت محاسبه", "میانهٔ زمان پاسخ"),
                claims = listOf(
                    EvidenceClaim(
                        claimType = ClaimType.TASK_PERFORMANCE,
                        statementEn = "Arithmetic fluency for the practised operation improves with practice.",
                        statementFa = "روانی محاسبه برای عمل تمرین‌شده با تمرین بهتر می‌شود.",
                        level = EvidenceLevel.E3,
                        referenceIds = listOf("REF-DEHAENE-2004"),
                    ),
                    EvidenceClaim(
                        claimType = ClaimType.FAR_TRANSFER,
                        statementEn = "Speed in mental arithmetic is not a measure of mathematical " +
                            "reasoning or of general intelligence.",
                        statementFa = "سرعت محاسبهٔ ذهنی سنجهٔ استدلال ریاضی یا هوش عمومی نیست.",
                        level = EvidenceLevel.E1,
                        referenceIds = listOf("REF-SIMONS-2016"),
                    ),
                ),
                durationMinutesEn = "about 3 minutes",
                durationMinutesFa = "حدود ۳ دقیقه",
            ),
        )
    }

    fun all(): List<ExerciseInfo> = byId.values.toList()

    fun forLaboratory(laboratory: Laboratory): List<ExerciseInfo> =
        all().filter { it.laboratory == laboratory }

    fun byId(id: String): ExerciseInfo? = byId[id]

    /** The exercises that the baseline assessment runs, one per laboratory. */
    fun baselineSet(): List<ExerciseInfo> = listOfNotNull(
        byId(VISION_SEARCH),
        byId(TYPE_TIMED),
        byId(READ_CONTROLLED),
        byId(BRAIN_NBACK),
    )

    val totalCount: Int get() = byId.size
}
