package com.hadaf.domain.psychometrics.content

/**
 * The graded reading corpus.
 *
 * Reading comprehension cannot be measured with one text and a stopwatch. Text difficulty is driven
 * by word frequency, syntactic depth and the amount of inference a question demands, and a person
 * who reads a story quickly may be slow on an argument. This corpus fixes those dimensions:
 *
 * - **level** 1..6 — a length and syntax band, each with a target silent-reading rate;
 * - **type** — literary, expository or argumentative, so the report can separate narrative speed
 *   from analytic speed instead of averaging them into a meaningless mean;
 * - **questions** — each with a stated `demand`: literal, bridging or inferential. A correct answer
 *   to a literal question is not the same evidence as a correct answer to an inferential one, and
 *   the scoring keeps them apart.
 *
 * Every passage is original Persian prose written for this corpus. English entries are translations
 * of the passage's gist, used by the EN twin; they are never used to score a Persian trial.
 *
 * Sources
 * - Rayner et al. (2016), *Psychological Bulletin of the Psychonomic Society*, 23(6), 620–633: what
 *   reading speed and comprehension measures do and do not index.
 * - Kintsch (1998), *Comprehension: A Paradigm for Cognition*: the situation-model distinction that
 *   makes inferential questions a different currency from literal ones.
 */
object PersianTextCorpus {

    enum class PassageType { LITERARY, EXPOSITORY, ARGUMENTATIVE }

    /** What a question asks of the reader. */
    enum class Demand { LITERAL, BRIDGING, INFERENTIAL }

    data class Question(
        val promptFa: String,
        val promptEn: String,
        val optionsFa: List<String>,
        val correctIndex: Int,
        val demand: Demand
    )

    data class Passage(
        val id: String,
        val level: Int,
        val type: PassageType,
        val titleFa: String,
        val titleEn: String,
        val bodyFa: String,
        val gistEn: String,
        val questions: List<Question>,
        val targetWpm: Int
    ) {
        val wordCount: Int get() = bodyFa.split(" ", "\n", "‌").count { it.isNotBlank() }

        /** Comprehension score weighted by demand: an inferential hit counts more than a literal one. */
        fun weightedScore(correct: List<Boolean>): Double {
            if (correct.size != questions.size) return 0.0
            val weights = questions.map {
                when (it.demand) {
                    Demand.LITERAL -> 1.0
                    Demand.BRIDGING -> 1.3
                    Demand.INFERENTIAL -> 1.6
                }
            }
            val total = weights.sum()
            val earned = correct.indices.sumOf { if (correct[it]) weights[it] else 0.0 }
            return if (total <= 0.0) 0.0 else earned / total
        }

        /** Effective reading rate: words per minute corrected by comprehension (Rayner's guardrail). */
        fun effectiveWpm(durationMs: Long, correct: List<Boolean>): Double {
            if (durationMs <= 0L) return 0.0
            val wpm = wordCount * 60_000.0 / durationMs
            return wpm * weightedScore(correct)
        }
    }

    private val passages: List<Passage> = listOf(
        Passage(
            id = "read_l1_lit_kanal",
            level = 1,
            type = PassageType.LITERARY,
            titleFa = "کانال خشک",
            titleEn = "The Dry Channel",
            bodyFa = "پشت خانهٔ ما کانالی بود که سال‌ها آب در آن نبود. من و برادرم آن را راه می‌رفتیم و سنگ‌های صاف را برمی‌داشتیم. مادرم می‌گفت کانال خاطره دارد. یک بهار باران زیاد آمد و کانال پر شد. ماهی‌های کوچک آمدند. ما دیگر راه نرفتیم، از لبه نگاه کردیم. برادرم گفت حالا کانال زنده است و باید آرام باشیم.",
            gistEn = "Two brothers used to walk a dry channel behind their house; after a rainy spring it filled with water and small fish, and they watched from the edge instead.",
            questions = listOf(
                Question(
                    promptFa = "کانال پیش از باران چه وضعی داشت؟",
                    promptEn = "What was the channel like before the rain?",
                    optionsFa = listOf("پر از آب بود", "سال‌ها خشک بود", "با سنگ پوشیده بود", "بسته بود"),
                    correctIndex = 1,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "چرا بچه‌ها دیگر در کانال راه نرفتند؟",
                    promptEn = "Why did the boys stop walking in the channel?",
                    optionsFa = listOf("چون مادرشان نگذاشت", "چون آب و ماهی آمده بود", "چون سنگ‌ها را برداشته بودند", "چون کانال بسته شد"),
                    correctIndex = 1,
                    demand = Demand.BRIDGING
                ),
                Question(
                    promptFa = "منظور مادر از «کانال خاطره دارد» چه بود؟",
                    promptEn = "What did the mother mean by \"the channel has memory\"?",
                    optionsFa = listOf("کانال قدیمی است", "کانال چیزهایی را در خود نگه داشته", "کانال ساختهٔ آدم‌هاست", "کانال خالی است"),
                    correctIndex = 1,
                    demand = Demand.INFERENTIAL
                )
            ),
            targetWpm = 90
        ),
        Passage(
            id = "read_l2_exp_bazar",
            level = 2,
            type = PassageType.EXPOSITORY,
            titleFa = "بازار و ساعت",
            titleEn = "The Bazaar and the Clock",
            bodyFa = "بازارهای قدیمی ایران پیش از ساعت‌های دقیق، ریتم روز را با صدا تنظیم می‌کردند. صدای آهنگر، زمان کار را نشان می‌داد و صدای اذان، زمان استراحت را. با آمدن ساعت، این صداها جای خود را به عقربه دادند. اما ساختار بازار تغییر نکرد: راسته‌ها همان‌جا ماندند و حجره‌ها همان اندازه. پژوهشگران می‌گویند فضاهای تجاری وقتی شکل خود را حفظ می‌کنند، شبکهٔ اعتماد قدیمی را هم نگه می‌دارند. این نکته در شهرهای امروزی هم دیده می‌شود.",
            gistEn = "Old Iranian bazaars kept time by sound; clocks replaced those cues, yet the bazaar's spatial structure survived, and researchers argue that preserving the layout preserves old trust networks.",
            questions = listOf(
                Question(
                    promptFa = "پیش از ساعت، ریتم روز بازار با چه تنظیم می‌شد؟",
                    promptEn = "Before clocks, what set the rhythm of the bazaar day?",
                    optionsFa = listOf("با عقربه", "با صداها", "با تقویم", "با شمارش حجره‌ها"),
                    correctIndex = 1,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "چه چیزی با آمدن ساعت تغییر نکرد؟",
                    promptEn = "What did not change when clocks arrived?",
                    optionsFa = listOf("ساختار فضایی بازار", "ساعت کار", "صدای اذان", "نوع کالا"),
                    correctIndex = 0,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "نویسنده از حفظ شکل بازار چه نتیجه‌ای می‌گیرد؟",
                    promptEn = "What conclusion does the author draw from the bazaar keeping its shape?",
                    optionsFa = listOf("بازارها باید بسته شوند", "شبکهٔ اعتماد قدیمی هم می‌ماند", "ساعت بی‌فایده است", "شهرهای امروزی کوچک‌اند"),
                    correctIndex = 1,
                    demand = Demand.BRIDGING
                )
            ),
            targetWpm = 100
        ),
        Passage(
            id = "read_l3_arg_khateresh",
            level = 3,
            type = PassageType.ARGUMENTATIVE,
            titleFa = "خاطرهٔ دیگران",
            titleEn = "Other People's Memories",
            bodyFa = "می‌گویند هر کس خاطرهٔ خودش را دارد و خاطره‌ها با هم مقایسه‌شدنی نیستند. این سخن نیمی درست است. تجربهٔ شخصی بی‌همتاست، اما ساختار حافظه میان آدم‌ها مشترک است: همه ما آغاز و پایان یک رخداد را بهتر از میانه به یاد می‌آوریم. اگر این ساختار مشترک نبود، هیچ آزمون حافظه‌ای معنا نداشت. پس ادعای «خاطرهٔ من یگانه است» با «حافظهٔ من قابل سنجش است» تناقض ندارد. یگانگی به محتوا برمی‌گردد و سنجش‌پذیری به سازوکار. اشتباه از آن‌جاست که این دو را یکی بگیریم.",
            gistEn = "Personal experience is unique, but the architecture of memory — better recall of beginnings and endings than middles — is shared, which is why no memory test would work otherwise; uniqueness concerns content, testability concerns mechanism.",
            questions = listOf(
                Question(
                    promptFa = "به گفتهٔ متن، چه چیزی میان همهٔ آدم‌ها مشترک است؟",
                    promptEn = "According to the text, what is shared among people?",
                    optionsFa = listOf("محتوای خاطره‌ها", "ساختار حافظه", "طول عمر", "زبان"),
                    correctIndex = 1,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "نویسنده کدام دو چیز را از هم جدا می‌کند؟",
                    promptEn = "Which two things does the author separate?",
                    optionsFa = listOf("آزمون و آزمودنی", "یگانگی محتوا و سنجش‌پذیری سازوکار", "آغاز و پایان", "حافظه و توجه"),
                    correctIndex = 1,
                    demand = Demand.BRIDGING
                ),
                Question(
                    promptFa = "بر اساس متن، اگر ساختار حافظه مشترک نبود چه می‌شد؟",
                    promptEn = "If memory's architecture were not shared, what would follow?",
                    optionsFa = listOf("آزمون حافظه معنا نداشت", "همه خاطره‌ها یکسان می‌شد", "حافظه از بین می‌رفت", "مقایسه آسان‌تر می‌شد"),
                    correctIndex = 0,
                    demand = Demand.INFERENTIAL
                )
            ),
            targetWpm = 110
        ),
        Passage(
            id = "read_l4_exp_kavir",
            level = 4,
            type = PassageType.EXPOSITORY,
            titleFa = "شب کویر",
            titleEn = "Desert Night",
            bodyFa = "در کویر، شب تنها تاریکی نیست؛ ابزار است. هوای سرد شب رطوبت را می‌گیرد و شبنم روی سنگ می‌نشیند. جانوران کوچک برای همین از شب استفاده می‌کنند: حرکت در سرمای مرطوب کم‌هزینه‌تر است و چشم شکارچی کمتر می‌بیند. گیاهان کویری نیز از این چرخه سود می‌برند، چون تبخیر در شب کم است. به همین دلیل است که بسیاری از بذرها فقط پس از یک شب سرد و مرطوب جوانه می‌زنند. کویر در روز زنده به نظر نمی‌رسد، اما ساعتِ اصلی زندگی‌اش پس از غروب آغاز می‌شود.",
            gistEn = "Desert night is a tool rather than an absence of light: cold humid air reduces evaporation and predation risk, so small animals and seeds key their activity and germination to it.",
            questions = listOf(
                Question(
                    promptFa = "چرا حرکت جانوران کوچک در شب کم‌هزینه‌تر است؟",
                    promptEn = "Why is movement cheaper for small animals at night?",
                    optionsFa = listOf("چون هوا سرد و مرطوب است و شکارچی کمتر می‌بیند", "چون غذا بیشتر است", "چون سنگ‌ها گرم‌اند", "چون باد می‌آید"),
                    correctIndex = 0,
                    demand = Demand.BRIDGING
                ),
                Question(
                    promptFa = "بذرها چه زمانی جوانه می‌زنند؟",
                    promptEn = "When do the seeds germinate?",
                    optionsFa = listOf("پس از یک شب سرد و مرطوب", "در اوج گرما", "هر زمان", "فقط در بهار"),
                    correctIndex = 0,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "چرا نویسنده کویر را در روز «زنده به نظر نمی‌رسد» می‌داند؟",
                    promptEn = "Why does the author say the desert does not look alive by day?",
                    optionsFa = listOf("چون فعالیت اصلی در شب است", "چون هیچ گیاهی نیست", "چون هوا خشک است", "چون جانوران خواب‌اند"),
                    correctIndex = 0,
                    demand = Demand.INFERENTIAL
                )
            ),
            targetWpm = 120
        ),
        Passage(
            id = "read_l5_arg_shahr",
            level = 5,
            type = PassageType.ARGUMENTATIVE,
            titleFa = "خیابان برای چه کسی",
            titleEn = "Whose Street Is It",
            bodyFa = "هر بحثی دربارهٔ خیابان با یک پرسش پنهان شروع می‌شود: خیابان برای چه کسی است؟ اگر پاسخ «برای خودرو» باشد، پیاده‌رو باریک می‌شود و درخت جای پارک را می‌گیرد. اگر پاسخ «برای آدم» باشد، معیارها عوض می‌شوند: فاصلهٔ پیاده‌روی تا خدمات، سایه، و ایمنی کودک. این دو پاسخ فنی نیستند، سیاسی‌اند. پژوهش‌های شهری نشان می‌دهد خیابان‌هایی که سهم پیاده را بیشتر کرده‌اند، هم فروش مغازه‌ها را بالا برده‌اند و هم تصادف را کم کرده‌اند؛ اما این یافته فقط وقتی معنا دارد که معیار از پیش انتخاب شده باشد. تغییر خیابان پیش از تغییر معیار، شکست می‌خورد.",
            gistEn = "Street design follows a hidden answer to whose street it is; pedestrian-first streets raised shop sales and cut crashes, but the finding only means something once the criterion is chosen — changing the street before the criterion fails.",
            questions = listOf(
                Question(
                    promptFa = "به گفتهٔ نویسنده، بحث خیابان در اصل چه چیزی است؟",
                    promptEn = "According to the author, what is the street debate really about?",
                    optionsFa = listOf("فنی و مهندسی", "سیاسی و ارزشی", "اقتصادی و صرفاً تجاری", "زیبایی‌شناختی"),
                    correctIndex = 1,
                    demand = Demand.INFERENTIAL
                ),
                Question(
                    promptFa = "کدام معیار با پاسخ «خیابان برای آدم» هم‌خوان است؟",
                    promptEn = "Which criterion fits the answer \"the street is for people\"?",
                    optionsFa = listOf("تعداد جای پارک", "سایه و ایمنی کودک", "عرض سواره‌رو", "سرعت خودرو"),
                    correctIndex = 1,
                    demand = Demand.BRIDGING
                ),
                Question(
                    promptFa = "چرا نویسنده می‌گوید یافتهٔ فروش و تصادف «فقط وقتی معنا دارد»؟",
                    promptEn = "Why does the author say the sales-and-crash finding only means something conditionally?",
                    optionsFa = listOf("چون داده کم است", "چون بدون انتخاب معیار، نتیجه قابل تفسیر نیست", "چون فروش اندازه‌گیری نمی‌شود", "چون تصادف اتفاقی است"),
                    correctIndex = 1,
                    demand = Demand.INFERENTIAL
                )
            ),
            targetWpm = 125
        ),
        Passage(
            id = "read_l6_lit_daftar",
            level = 6,
            type = PassageType.LITERARY,
            titleFa = "دفتر ناتمام",
            titleEn = "The Unfinished Notebook",
            bodyFa = "دفتر را باز کرد و دید نصف صفحه سفید مانده است. سال‌ها پیش، در همان صفحه، اسمی نوشته بود که حالا محو شده بود. یادش نمی‌آمد چرا آن صفحه را نیمه‌کاره گذاشته. حدس زد شاید منتظر چیزی بوده که هرگز نیامد؛ شاید هم فقط خسته شده بود. اما همین نیمه‌کارگی حالا معنایی داشت که آن روز نداشت: نشان می‌داد روزی بوده که فکر می‌کرده آینده باز است. دفتر را نبست. یک خط نوشت و گذاشت کنار پنجره تا نور ببیندش.",
            gistEn = "A man reopens a notebook to a half-blank page and cannot recall why he stopped; the incompleteness becomes evidence that once he believed the future was open, so he writes one line and leaves it by the window.",
            questions = listOf(
                Question(
                    promptFa = "در صفحهٔ نیمه‌کاره چه بود؟",
                    promptEn = "What was on the half-finished page?",
                    optionsFa = listOf("اسمی که محو شده بود", "نقاشی", "تاریخ", "شعری کامل"),
                    correctIndex = 0,
                    demand = Demand.LITERAL
                ),
                Question(
                    promptFa = "نیمه‌کارگی صفحه حالا چه معنایی داشت؟",
                    promptEn = "What does the page's incompleteness mean now?",
                    optionsFa = listOf("نشانهٔ بی‌علاقگی", "نشانهٔ باور به آیندهٔ باز", "نشانهٔ فراموشی", "نشانهٔ خستگی"),
                    correctIndex = 1,
                    demand = Demand.BRIDGING
                ),
                Question(
                    promptFa = "چرا دفتر را کنار پنجره گذاشت؟",
                    promptEn = "Why did he leave the notebook by the window?",
                    optionsFa = listOf("تا خشک شود", "تا نور آن را ببیند", "تا کسی بردارد", "تا فراموشش کند"),
                    correctIndex = 1,
                    demand = Demand.INFERENTIAL
                )
            ),
            targetWpm = 130
        )
    )

    /** Both banks: the original six and the second passage per level. */
    private val everything: List<Passage> = (passages + PersianTextCorpusPartTwo.passages + PersianTextCorpusPartThree.passages)
        .sortedWith(compareBy({ it.level }, { it.id }))

    fun all(): List<Passage> = everything

    fun byLevel(level: Int): List<Passage> = everything.filter { it.level == level }

    /**
     * The passage for a stage: level grows with the stage inside the six-step phase, and the type
     * rotates so a person never reads four arguments in a row.
     */
    fun forStage(stage: Int): Passage {
        val clamped = stage.coerceIn(1, 36)
        val level = ((clamped - 1) % 6) + 1
        val phase = (clamped - 1) / 6
        val candidates = byLevel(level)
        // Level × phase picks one of the two texts per level, then rotates as the path repeats.
        return candidates[(phase + clamped / 12) % candidates.size]
    }

    /** Texts whose questions include at least one inferential item — the harder scoring path. */
    fun inferential(): List<Passage> = everything.filter { p -> p.questions.any { it.demand == Demand.INFERENTIAL } }

    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        everything.forEach { passage ->
            passage.questions.forEachIndexed { index, question ->
                if (question.correctIndex !in question.optionsFa.indices) {
                    problems += "${passage.id}: question $index has an out-of-range answer key"
                }
                if (question.optionsFa.size < 3) {
                    problems += "${passage.id}: question $index has fewer than three options"
                }
                if (question.optionsFa.toSet().size != question.optionsFa.size) {
                    problems += "${passage.id}: question $index repeats an option"
                }
            }
            if (passage.wordCount < 40) problems += "${passage.id}: only ${passage.wordCount} words"
            if (passage.questions.isEmpty()) problems += "${passage.id}: no questions"
            if (passage.bodyFa.isBlank()) problems += "${passage.id}: empty body"
        }
        val ids = everything.map { it.id }
        if (ids.toSet().size != ids.size) problems += "duplicate passage id"
        return problems
    }
}
