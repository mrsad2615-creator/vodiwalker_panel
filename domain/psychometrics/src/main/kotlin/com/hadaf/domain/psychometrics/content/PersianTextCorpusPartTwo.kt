package com.hadaf.domain.psychometrics.content

/**
 * The second passage for each level of [PersianTextCorpus].
 *
 * One text per level cannot distinguish "slow at this level" from "did not get on with this text".
 * Two per level — one narrative-leaning, one analytic-leaning at every level — let the report
 * separate a person's reading from a passage's luck. Kept in its own file so that the corpus stays
 * readable: data is data, and a thousand lines of Persian inside one object hides the logic.
 */
internal object PersianTextCorpusPartTwo {

    val passages: List<PersianTextCorpus.Passage> = listOf(
        PersianTextCorpus.Passage(
            id = "read_l1_exp_ab",
            level = 1,
            type = PersianTextCorpus.PassageType.EXPOSITORY,
            titleFa = "آب در خانه",
            titleEn = "Water at Home",
            bodyFa = "آب از لوله به خانه می‌آید. اول از تصفیه‌خانه می‌گذرد. در تصفیه‌خانه، برگ و شن از آب گرفته می‌شود. بعد کمی کلر به آن اضافه می‌کنند تا میکروب نماند. کلر بو دارد، برای همین بعضی‌ها آب را در یخچال می‌گذارند. سرد شدن بو را کمتر می‌کند. آب خانهٔ ما هر روز صبح آزمایش می‌شود و نتیجه‌اش روی برگه‌ای در راهرو می‌آید.",
            gistEn = "Household water passes a treatment plant where debris is filtered and chlorine is added; the smell fades when chilled, and the building posts a daily test result.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "در تصفیه‌خانه چه چیزی از آب گرفته می‌شود؟",
                    "What is removed at the treatment plant?",
                    listOf("کلر", "برگ و شن", "نمک", "هوا"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "چرا کلر به آب اضافه می‌کنند؟",
                    "Why is chlorine added?",
                    listOf("برای بو", "برای مزه", "برای از بین بردن میکروب", "برای سرد شدن"),
                    2,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "چرا بعضی‌ها آب را در یخچال می‌گذارند؟",
                    "Why do some people chill the water?",
                    listOf("چون سردی بو را کمتر می‌کند", "چون آب گرم نیست", "چون کلر لازم است", "چون لوله کثیف است"),
                    0,
                    PersianTextCorpus.Demand.BRIDGING
                )
            ),
            targetWpm = 95
        ),
        PersianTextCorpus.Passage(
            id = "read_l2_lit_nane",
            level = 2,
            type = PersianTextCorpus.PassageType.LITERARY,
            titleFa = "نان سنگک",
            titleEn = "Sangak Bread",
            bodyFa = "نانوا سنگ‌ها را روی آتش می‌چید و خمیر را با پارچه روی آن پهن می‌کرد. بوی نان تا سر کوچه می‌رفت. بچه‌ها با سکه‌های کوچک می‌آمدند و منتظر می‌ماندند. نانوا می‌گفت صبر، نان عجله ندارد. یکی از بچه‌ها پرسید چرا سنگ. نانوا خندید و گفت چون سنگ حرارت را نگه می‌دارد و نان از زیر و رو با هم می‌پزد. بچه‌ها نان را داغ در دست گرفتند و رفتند.",
            gistEn = "A baker bakes bread on heated stones, its smell reaching the end of the alley; asked why stones, he explains they hold the heat so the bread bakes from both sides.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "نانوا خمیر را کجا پهن می‌کرد؟",
                    "Where did the baker spread the dough?",
                    listOf("روی سینی", "روی سنگ‌های داغ", "روی پارچهٔ خیس", "روی آتش"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "نانوا برای نگه داشتن حرارت چه گفت؟",
                    "What did the baker say the stones do?",
                    listOf("حرارت را نگه می‌دارند", "بو را می‌گیرند", "خمیر را خشک می‌کنند", "زود سرد می‌شوند"),
                    0,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "منظور نانوا از «نان عجله ندارد» چه بود؟",
                    "What did \"bread has no hurry\" mean?",
                    listOf("نان دیر آماده می‌شود و باید صبر کرد", "نانوا وقت ندارد", "بچه‌ها باید بروند", "سنگ‌ها سرد است"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 105
        ),
        PersianTextCorpus.Passage(
            id = "read_l3_exp_rahnama",
            level = 3,
            type = PersianTextCorpus.PassageType.EXPOSITORY,
            titleFa = "راهنمای خیابان",
            titleEn = "The Street Directory",
            bodyFa = "شهرداری تصمیم گرفت نام خیابان‌ها را روی تابلوی کوچک کنار هر کوچه بنویسد. پیش از آن، مردم با نشانه‌ها راه را پیدا می‌کردند: نانوایی، مسجد، درخت کهن. بعد از تابلوها، پرسیدن راه کمتر شد، اما یک چیز عوض شد: آدم‌ها کمتر به هم نگاه کردند. پژوهشگر شهری نوشت تابلو راه را کوتاه می‌کند، اما نشانه‌ها راه را به یاد مردم می‌سپارد. او پیشنهاد کرد هر دو بمانند؛ تابلو برای غریبه و نشانه برای محله.",
            gistEn = "Naming streets on small signs cut the need to ask directions but also cut glances between people; the researcher argues that signs shorten the route while landmarks teach it, and both should stay.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "مردم پیش از تابلوها با چه چیزی راه پیدا می‌کردند؟",
                    "How did people find their way before the signs?",
                    listOf("با نقشه", "با نشانه‌هایی مثل نانوایی و درخت", "با شمارهٔ کوچه", "با پرسیدن از شهرداری"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "پس از نصب تابلوها چه چیزی کم شد؟",
                    "What decreased after the signs went up?",
                    listOf("پرسیدن راه و نگاه به یکدیگر", "تعداد کوچه‌ها", "تعداد نانوایی‌ها", "طول خیابان"),
                    0,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "پیشنهاد پژوهشگر چه بود؟",
                    "What was the researcher's recommendation?",
                    listOf("حذف تابلوها", "نگه داشتن هر دو: تابلو و نشانه", "افزودن نشانه به نقشه", "نوشتن نام محله"),
                    1,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 115
        ),
        PersianTextCorpus.Passage(
            id = "read_l4_arg_khob",
            level = 4,
            type = PersianTextCorpus.PassageType.ARGUMENTATIVE,
            titleFa = "خوب بودن کافی نیست",
            titleEn = "Being Good Is Not Enough",
            bodyFa = "می‌گویند کافی است آدم خوبی باشی. این جمله آرام‌بخش است، اما در کارِ جمعی ناقص است. خوب بودن یک حالت است؛ درست کار کردن یک مهارت. گروهی که فقط نیت خوب دارد و روش ندارد، وقت و پول را هدر می‌دهد و بعد می‌گوید تقصیر ما نبود. درست کار کردن به معیار نیاز دارد: چه چیزی را می‌شماریم و کِی می‌شماریم. بدون معیار، هر کس کار خودش را خوب می‌داند. این یعنی خوبی هم به حساب‌رسی نیاز دارد، و حساب‌رسی توهین به نیت نیست.",
            gistEn = "Good intentions are a state, doing work well is a skill; a group with intentions but no method wastes resources, and method requires criteria — so goodness needs accountability, which is not an insult to intent.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "نویسنده «خوب بودن» را چه چیزی می‌داند؟",
                    "What does the author call being good?",
                    listOf("یک مهارت", "یک حالت", "یک معیار", "یک روش"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "گروهی که روش ندارد چه می‌کند؟",
                    "What happens to a group without method?",
                    listOf("سریع‌تر پیش می‌رود", "وقت و پول را هدر می‌دهد", "بهتر تصمیم می‌گیرد", "معیار می‌سازد"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "چرا نویسنده حساب‌رسی را توهین نمی‌داند؟",
                    "Why does the author not treat accountability as an insult?",
                    listOf("چون به نیت مربوط نیست، به روش مربوط است", "چون همه قبول دارند", "چون پول کم است", "چون گروه کوچک است"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 118
        ),
        PersianTextCorpus.Passage(
            id = "read_l5_exp_khane",
            level = 5,
            type = PersianTextCorpus.PassageType.EXPOSITORY,
            titleFa = "خانهٔ کم‌مصرف",
            titleEn = "The Low-Consumption House",
            bodyFa = "خانه‌ای که در زمستان گرم می‌ماند لزوماً خانهٔ گران نیست. پژوهش‌های ساختمانی نشان می‌دهد بزرگ‌ترین اتلاف، از درزهای ریز و پل حرارتی می‌آید، نه از ضخامت دیوار. عایق‌کاری درست، جریان هوا را کنترل می‌کند: هوای تازه وارد می‌شود و گرما از همان مسیر برمی‌گردد. نتیجه این است که پنجره را نمی‌بندیم تا خانه خفه نشود، بلکه با یک مبدل کوچک، گرما را از هوای خروجی می‌گیریم. این کار هزینهٔ اولیه دارد و پس از چند زمستان برمی‌گردد. اما بازگشت هزینه فقط وقتی محاسبه می‌شود که قیمت انرژی در طول سال ثابت فرض نشود.",
            gistEn = "Heat loss comes mostly from small gaps and thermal bridges rather than wall thickness; a heat exchanger recovers heat from outgoing air, paying back over several winters — but only if energy prices are not assumed flat.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "بیشترین اتلاف گرما از کجا می‌آید؟",
                    "Where does most heat loss come from?",
                    listOf("از ضخامت کم دیوار", "از درزهای ریز و پل حرارتی", "از سقف", "از کف"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "مبدل کوچک چه کاری می‌کند؟",
                    "What does the small exchanger do?",
                    listOf("گرما را از هوای خروجی می‌گیرد", "خانه را خنک می‌کند", "پنجره را می‌بندد", "دیوار را ضخیم می‌کند"),
                    0,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "چرا نویسنده شرط «قیمت انرژی ثابت فرض نشود» را می‌آورد؟",
                    "Why does the author add the condition about energy prices?",
                    listOf("چون بازگشت هزینه به قیمت آیندهٔ انرژی بستگی دارد", "چون قیمت انرژی همیشه ثابت است", "چون مبدل گران است", "چون خانه قدیمی است"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 122
        ),
        PersianTextCorpus.Passage(
            id = "read_l6_arg_azmayesh",
            level = 6,
            type = PersianTextCorpus.PassageType.ARGUMENTATIVE,
            titleFa = "آزمایشی که خوب شکست",
            titleEn = "The Experiment That Failed Well",
            bodyFa = "نتیجهٔ یک آزمایش بزرگ، پیش‌بینی پژوهشگران را رد کرد. برخی گفتند پس روش بی‌ارزش بود. این نتیجه‌گیری، آزمایش را با شکست اشتباه می‌گیرد. آزمایش برای تأیید فرضیه طراحی نشده، برای آزمودن آن طراحی شده است؛ رد شدن یک فرضیه، داده است، نه خرابی. مشکل از جایی شروع می‌شود که نتیجه رد شود و کسی منتشرش نکند. آن‌گاه همه فرضیهٔ ردشده را زنده می‌پندارند و کار بعدی روی همان بنا می‌شود. پس پرسش درست این نیست که «آزمایش موفق بود؟»، بلکه این است که «نتیجه‌اش منتشر شد؟». علمی که فقط موفقیت‌ها را می‌شمارد، کارنامهٔ خودش را جعل می‌کند.",
            gistEn = "A big trial disconfirmed its hypothesis; calling the method worthless confuses testing with confirming. The real failure is not publishing the disconfirmation, which leaves the refuted hypothesis looking alive and later work built upon it — so the right question is whether the result was published.",
            questions = listOf(
                PersianTextCorpus.Question(
                    "آزمایش برای چه چیزی طراحی می‌شود؟",
                    "What is an experiment designed for?",
                    listOf("تأیید فرضیه", "آزمودن فرضیه", "جمع‌آوری پول", "چاپ مقاله"),
                    1,
                    PersianTextCorpus.Demand.LITERAL
                ),
                PersianTextCorpus.Question(
                    "مشکل اصلی از کجا شروع می‌شود؟",
                    "Where does the real problem begin?",
                    listOf("از طراحی ضعیف", "از منتشر نشدن نتیجهٔ ردشده", "از رد شدن فرضیه", "از بزرگ بودن نمونه"),
                    1,
                    PersianTextCorpus.Demand.BRIDGING
                ),
                PersianTextCorpus.Question(
                    "به گفتهٔ نویسنده «کارنامهٔ خودش را جعل می‌کند» یعنی چه؟",
                    "What does \"forges its own record\" mean here?",
                    listOf("فقط موفقیت‌ها را می‌شمارد و تصویر نادرستی از دانش می‌سازد", "داده جعل می‌کند", "مقاله نمی‌نویسد", "آزمایش را تکرار می‌کند"),
                    0,
                    PersianTextCorpus.Demand.INFERENTIAL
                )
            ),
            targetWpm = 128
        )
    )
}
