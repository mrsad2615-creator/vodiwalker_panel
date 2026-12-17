package com.hadaf.domain.psychometrics.content

/**
 * The third passage for each level of [PersianTextCorpus].
 *
 * With three texts per level, one unlucky passage can no longer move a level's estimate: the
 * report can show the spread across texts, and `forStage()` has enough material that a person who
 * restarts a phase is not re-reading the same two paragraphs.
 */
internal object PersianTextCorpusPartThree {

    val passages: List<PersianTextCorpus.Passage> = listOf(
        PersianTextCorpus.Passage(
            id = "read_l1_lit_katib",
            level = 1,
            type = PersianTextCorpus.PassageType.LITERARY,
            titleFa = "کاتب کوچه",
            titleEn = "The Alley Copyist",
            bodyFa = "پیرمردی در کوچه ما نامه می‌نوشت. میزش یک تخت چوبی بود و قلمش در جیبش. مردم می‌آمدند و می‌گفتند و او می‌نوشت. کسی نمی‌دانست خودش سواد دارد یا نه؛ همه فقط دستش را می‌دیدند که تند حرکت می‌کرد. یک روز بچه‌ای پرسید این‌ها را برای خودت هم می‌نویسی؟ پیرمرد خندید و گفت برای خودم که نوشتم، تمام شد.",
            gistEn = "An old man writes letters for the alley from a wooden bench; a child asks whether he ever writes for himself, and he answers that he finished doing that long ago.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "پیرمرد چه کار می‌کرد؟",
                    "What did the old man do?",
                    listOf("نامه می‌نوشت", "نان می‌پخت", "کتاب می‌فروخت", "دروازه را می‌بست"),
                    0,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "مردم چه چیزی را از او نمی‌دانستند؟",
                    "What did people not know about him?",
                    listOf("اسم او", "اینکه خودش سواد دارد یا نه", "سن او", "خانه‌اش"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "منظور پیرمرد از «برای خودم که نوشتم، تمام شد» چه بود؟",
                    "What did he mean by \"I wrote for myself; that is finished\"?",
                    listOf("دیگر چیزی برای نوشتن ندارد", "نوشتن برای خودش را سال‌ها پیش پشت سر گذاشته", "سواد ندارد", "نامه‌ها را ننوشته است"),
                    1,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 95
        ),
        PersianTextCorpus.Passage(
            id = "read_l2_exp_badminton",
            level = 2,
            type = PersianTextCorpus.PassageType.EXPOSITORY,
            titleFa = "هوای توپ",
            titleEn = "The Ball's Air",
            bodyFa = "توپ بدمینتون پر دارد، نه هوا. پرها هنگام ضربه باز می‌شوند و توپ را کند می‌کنند. اگر هوا سرد باشد، پر خشک می‌شود و توپ تندتر می‌رود. بازیکنان باتجربه پیش از مسابقه توپ را در دست گرم می‌کنند تا پر نرم بماند. این کار به نظر ساده است، اما تفاوتش در بازی دیده می‌شود: توپ نرم آهسته‌تر می‌افتد و ضربهٔ آرام‌تر ممکن می‌شود.",
            gistEn = "A shuttlecock is feathered rather than air-filled; cold dries the feathers and speeds it up, so experienced players warm the shuttle in their hands before play.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "توپ بدمینتون چه دارد؟",
                    "What does a shuttlecock have?",
                    listOf("هوا", "پر", "پارچه", "چوب"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "هوای سرد چه اثری دارد؟",
                    "What does cold air do?",
                    listOf("توپ را کند می‌کند", "پر را خشک و توپ را تند می‌کند", "توپ را سنگین می‌کند", "پر را نرم می‌کند"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "چرا بازیکنان توپ را گرم می‌کنند؟",
                    "Why do players warm the shuttle?",
                    listOf("تا پر نرم بماند و توپ کندتر بیفتد", "تا توپ سنگین شود", "تا دستشان گرم شود", "تا هوا عوض شود"),
                    0,
                    PersianTextCorpus.Demand.BRIDGING
                )
            ),
            targetWpm = 105
        ),
        PersianTextCorpus.Passage(
            id = "read_l3_arg_moallem",
            level = 3,
            type = PersianTextCorpus.PassageType.ARGUMENTATIVE,
            titleFa = "معلم و آزمون",
            titleEn = "The Teacher and the Test",
            bodyFa = "گفته می‌شود آزمون یادگیری را می‌سنجد. اما آزمون همیشه نمی‌سنجد؛ گاهی فقط مرتب می‌کند. تفاوت در این است که آزمون برای چه ساخته شده: برای تشخیص آنچه مانده، یا برای جدا کردن قبول از رد. آزمون تشخیصی خطا را نشان می‌دهد و ارزشش در بازخورد است. آزمون رتبه‌ای خطا را پنهان می‌کند و ارزشش در تصمیم. معلمی که این دو را یکی بگیرد، نمره را با یادگیری اشتباه می‌گیرد و دانش‌آموز هم یاد می‌گیرد که نمره هدف است، نه نشانه.",
            gistEn = "A diagnostic test surfaces errors and is valuable for feedback; a ranking test hides them and is valuable for decisions — conflating the two teaches students that the mark is the goal rather than a signal.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "ارزش آزمون تشخیصی در چیست؟",
                    "What makes a diagnostic test valuable?",
                    listOf("در رتبه‌بندی", "در بازخورد", "در قبولی", "در سرعت"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "آزمون رتبه‌ای با خطا چه می‌کند؟",
                    "What does a ranking test do with error?",
                    listOf("نشان می‌دهد", "پنهان می‌کند", "کم می‌کند", "می‌شمارد"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "خطر یکی گرفتن این دو آزمون چیست؟",
                    "What is the risk of conflating the two?",
                    listOf("نمره با یادگیری اشتباه گرفته می‌شود", "آزمون سخت می‌شود", "معلم وقت ندارد", "دانش‌آموز کمتر می‌خواند"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 115
        ),
        PersianTextCorpus.Passage(
            id = "read_l4_lit_rah",
            level = 4,
            type = PersianTextCorpus.PassageType.LITERARY,
            titleFa = "راه کوتاه",
            titleEn = "The Short Way",
            bodyFa = "هر روز از راه اصلی می‌رفت، هرچند راه کوتاه‌تری بود. می‌گفت راه کوتاه از کنار خانهٔ مردی می‌گذرد که سال‌ها با او حرف نزده. یک روز باران گرفت و او بی‌اختیار همان راه را رفت. مرد در آستانه ایستاده بود و چای می‌خورد. نگاهشان به هم افتاد. هیچ‌کدام سلام نکردند، اما هر دو کمی آهسته‌تر راه رفتند. بعد از آن، راه کوتاه دوباره کوتاه شد و او دیگر بهانه نداشت.",
            gistEn = "He avoided a shortcut past a man he had not spoken to in years; caught in the rain he takes it anyway, they exchange no greeting but both slow down — and afterwards the shortcut is simply short again.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "چرا او راه اصلی را انتخاب می‌کرد؟",
                    "Why did he take the long road?",
                    listOf("چون کوتاه‌تر بود", "چون از کنار خانهٔ مردی می‌گذشت که با او حرف نمی‌زد", "چون باران بود", "چون چای داشت"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "در برخورد، چه اتفاقی افتاد؟",
                    "What happened at the encounter?",
                    listOf("سلام کردند", "چای خوردند", "هر دو آهسته‌تر راه رفتند", "دعوا کردند"),
                    2,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "معنای «دوباره کوتاه شد» چیست؟",
                    "What does \"it became short again\" mean?",
                    listOf("راه واقعاً کوتاه‌تر شد", "بهانهٔ دوری از بین رفت", "باران بند آمد", "مرد رفت"),
                    1,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 118
        ),
        PersianTextCorpus.Passage(
            id = "read_l5_arg_khabar",
            level = 5,
            type = PersianTextCorpus.PassageType.ARGUMENTATIVE,
            titleFa = "خبر تازه",
            titleEn = "Breaking News",
            bodyFa = "خبر تازه همیشه مهم‌تر نیست؛ فقط سریع‌تر است. سرعت، معیار انتخاب را جابه‌جا می‌کند: آنچه زودتر رسیده، مهم‌تر به نظر می‌رسد، حتی اگر کوچک باشد. اگر مخاطب بداند این جابه‌جایی رخ می‌دهد، می‌تواند آن را جبران کند و بپرسد «اگر این خبر دیر می‌رسید، همچنان مهم بود؟». این پرسش ساختار خبر را عوض می‌کند، چون بخشی از اخبار روزانه فقط به این دلیل درست است که تازه است. رسانه‌ای که فقط تازگی را می‌سنجد، در واقع اهمیت را نمی‌سنجد؛ فقط تقویم را می‌سنجد.",
            gistEn = "Speed shifts the criterion of importance: whatever arrives first feels bigger. Asking whether a story would still matter if it arrived later exposes that part of the daily news is only true because it is new — a newsroom that measures novelty is measuring the calendar.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "به گفتهٔ نویسنده، خبر تازه چه ویژگی‌ای دارد؟",
                    "What property does fresh news have, per the author?",
                    listOf("مهم‌تر است", "سریع‌تر است", "دقیق‌تر است", "کوتاه‌تر است"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "پرسش پیشنهادی نویسنده چه کاری می‌کند؟",
                    "What does the author's suggested question do?",
                    listOf("سرعت خبر را زیاد می‌کند", "معیار اهمیت را از تازگی جدا می‌کند", "خبر را کوتاه می‌کند", "تقویم را عوض می‌کند"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "«فقط تقویم را می‌سنجد» چه نقدی است؟",
                    "What criticism is \"it only measures the calendar\"?",
                    listOf("رسانه اهمیت را با تازگی اشتباه می‌گیرد", "رسانه تقویم چاپ می‌کند", "رسانه دیر می‌رسد", "رسانه تاریخ را نمی‌داند"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 122
        ),
        PersianTextCorpus.Passage(
            id = "read_l6_exp_abr",
            level = 6,
            type = PersianTextCorpus.PassageType.EXPOSITORY,
            titleFa = "ابر و آینه",
            titleEn = "Cloud and Mirror",
            bodyFa = "مدل‌های اقلیمی آیندهٔ ابر را با تقریب می‌سنجند و همین تقریب، بزرگ‌ترین منبع اختلاف میان آن‌ها است. ابر هم نور خورشید را بازمی‌گرداند و هم گرمای زمین را نگه می‌دارد؛ کدام اثر غالب است، به ارتفاع، اندازهٔ قطره‌ها و عمر ابر بستگی دارد. اندازه‌گیری این سه کمیت از فضا دشوار است، چون ماهواره یک لحظه را می‌بیند و ابر در چند دقیقه عوض می‌شود. پژوهشگران برای همین به داده‌های زمینی و به بازسازی تاریخی روی آورده‌اند. نتیجه این است که عدم‌قطعیت اقلیمی بیشتر از آنکه از ناآگاهی دربارهٔ گازها باشد، از ناآگاهی دربارهٔ ابر است.",
            gistEn = "Clouds both reflect sunlight and trap heat, and which dominates depends on height, droplet size and lifetime — quantities hard to measure from orbit, so uncertainty in climate projections comes more from clouds than from greenhouse gases.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "ابر چه دو اثری دارد؟",
                    "What two effects do clouds have?",
                    listOf("بازگرداندن نور خورشید و نگه داشتن گرما", "سرد کردن و باد", "باران و برف", "جذب گاز و بازتاب"),
                    0,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "چرا اندازه‌گیری از فضا دشوار است؟",
                    "Why is measurement from space difficult?",
                    listOf("چون ماهواره گران است", "چون ماهواره یک لحظه را می‌بیند و ابر سریع عوض می‌شود", "چون ابرها بالا هستند", "چون داده‌ها کم است"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "نتیجه‌گیری نهایی نویسنده چیست؟",
                    "What is the author's final conclusion?",
                    listOf("عدم‌قطعیت بیشتر از ابر می‌آید تا از گازها", "گازها تنها عامل‌اند", "ابرها بی‌اثرند", "مدل‌ها دقیق‌اند"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 128
        )
    )
}
