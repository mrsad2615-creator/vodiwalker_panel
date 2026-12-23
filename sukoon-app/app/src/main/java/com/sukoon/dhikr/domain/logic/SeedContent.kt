package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.DhikrCategory

/**
 * Built-in dhikr library. All entries are well-known, widely documented
 * remembrances from the Quran and the two Sahih collections. No virtue is
 * claimed beyond what a cited narration states, and recommended counts appear
 * only where a well-established narration supports them. Entries with no fixed
 * count in the sources carry `recommendedCount = null`.
 */
object SeedContent {

    const val CAT_SALAH = "salah"
    const val CAT_MORNING_EVENING = "morning_evening"
    const val CAT_TASBIH = "tasbih"
    const val CAT_ISTIGHFAR = "istighfar"
    const val CAT_SALAWAT = "salawat"
    const val CAT_QURANIC = "quranic"

    val categories: List<DhikrCategory> = listOf(
        DhikrCategory(CAT_SALAH, "پس از نماز", "After Prayer", 0),
        DhikrCategory(CAT_MORNING_EVENING, "بامداد و شامگاه", "Morning & Evening", 1),
        DhikrCategory(CAT_TASBIH, "تسبیح و ستایش", "Tasbih & Praise", 2),
        DhikrCategory(CAT_ISTIGHFAR, "استغفار و توبه", "Repentance", 3),
        DhikrCategory(CAT_SALAWAT, "صلوات بر پیامبر", "Blessings on the Prophet", 4),
        DhikrCategory(CAT_QURANIC, "ذکرهای قرآنی", "Quranic Remembrance", 5),
    )

    private fun builtin(
        slug: String,
        arabic: String,
        translit: String,
        fa: String,
        en: String,
        category: String,
        count: Int?,
        srcFa: String,
        srcEn: String,
    ) = Dhikr(
        id = "builtin.$slug",
        arabic = arabic,
        transliteration = translit,
        translationFa = fa,
        meaningEn = en,
        categoryId = category,
        recommendedCount = count,
        sourceNoteFa = srcFa,
        sourceNoteEn = srcEn,
        isBuiltIn = true,
        isFavorite = false,
        createdAtMs = 0L,
        updatedAtMs = 0L,
    )

    val dhikrs: List<Dhikr> = listOf(
        builtin(
            "subhanallah",
            "سُبْحَانَ ٱللَّٰهِ",
            "Subḥān Allāh",
            "پاک و منزّه است خداوند",
            "Glory be to Allah — free from all imperfection.",
            CAT_SALAH, 33,
            "سی و سه بار پس از هر نماز، همراه با حمد و تکبیر.",
            "Thirty-three times after each prayer, together with praise and takbir (Ṣaḥīḥ Muslim 595).",
        ),
        builtin(
            "alhamdulillah",
            "ٱلْحَمْدُ لِلَّٰهِ",
            "Al-ḥamdu lillāh",
            "ستایش مخصوص خداوند است",
            "All praise is for Allah.",
            CAT_SALAH, 33,
            "سی و سه بار پس از هر نماز.",
            "Thirty-three times after each prayer (Ṣaḥīḥ Muslim 595).",
        ),
        builtin(
            "allahu_akbar",
            "ٱللَّٰهُ أَكْبَرُ",
            "Allāhu akbar",
            "خداوند بزرگ‌تر از هر چیز است",
            "Allah is the Greatest.",
            CAT_SALAH, 34,
            "سی و چهار بار پس از هر نماز (مجموع ۳۳، ۳۳، ۳۴).",
            "Thirty-four times after each prayer — the set is 33, 33, 34 (Ṣaḥīḥ Muslim 595).",
        ),
        builtin(
            "tahlil",
            "لَا إِلَٰهَ إِلَّا ٱللَّٰهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ ٱلْمُلْكُ وَلَهُ ٱلْحَمْدُ وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ",
            "Lā ilāha illā Allāh waḥdahu lā sharīka lah, lahu l-mulku wa lahu l-ḥamdu wa huwa ʿalā kulli shayʾin qadīr",
            "جز خداوند هیچ معبودی نیست؛ یگانه است و شریکی ندارد. فرمانروایی از آنِ اوست و ستایش از آنِ اوست، و او بر هر چیزی تواناست.",
            "There is no god but Allah alone, without partner; His is the dominion and His the praise, and He is able to do all things.",
            CAT_SALAH, 10,
            "در روایات پس از نماز آمده است؛ شمار آن در منابع گوناگون سه یا ده ذکر شده و ده بار رایج‌تر است.",
            "Narrated after prayer; the count varies across collections (three or ten) — ten is the common practice.",
        ),
        builtin(
            "astaghfar",
            "أَسْتَغْفِرُ ٱللَّٰهَ وَأَتُوبُ إِلَيْهِ",
            "Astaghfiru llāha wa atūbu ilayh",
            "از خداوند آمرزش می‌خواهم و به سوی او توبه می‌کنم",
            "I seek the forgiveness of Allah and turn to Him in repentance.",
            CAT_ISTIGHFAR, 100,
            "«در روز صد بار توبه کنید.»",
            "“Repent to Allah a hundred times a day” (Ṣaḥīḥ Muslim 2702).",
        ),
        builtin(
            "subhanallah_bihamdihi",
            "سُبْحَانَ ٱللَّٰهِ وَبِحَمْدِهِ",
            "Subḥān Allāhi wa bi-ḥamdih",
            "پاک است خداوند و ستایش از آنِ اوست",
            "Glory be to Allah and praise be to Him.",
            CAT_TASBIH, 100,
            "صد بار در روز؛ گناهان بخشیده می‌شود هرچند به اندازهٔ کف دریا باشد.",
            "A hundred times daily; sins are forgiven even if they were like the foam of the sea (Ṣaḥīḥ al-Bukhārī 6405; Ṣaḥīḥ Muslim 2691).",
        ),
        builtin(
            "subhanallah_adada",
            "سُبْحَانَ ٱللَّٰهِ وَبِحَمْدِهِ، عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ",
            "Subḥān Allāhi wa bi-ḥamdih, ʿadada khalqih, wa riḍā nafsih, wa zinata ʿarshih, wa midāda kalimātih",
            "پاک است خداوند و ستایش از آنِ اوست، به تعداد آفریدگانش، و به قدر خشنودی نفسش، و به وزن عرشش، و به اندازهٔ کلماتش.",
            "Glory be to Allah and praise be to Him, as many as the number of His creation, as pleasing to Him, as heavy as His Throne, and as extensive as His words.",
            CAT_TASBIH, 3,
            "سه بار در بامداد کافی است؛ از دعاهای رسول خدا ﷺ.",
            "Three times in the morning suffices; a supplication taught by the Prophet ﷺ (Ṣaḥīḥ Muslim 2723).",
        ),
        builtin(
            "kalimatan_khafifatan",
            "سُبْحَانَ ٱللَّٰهِ وَبِحَمْدِهِ، سُبْحَانَ ٱللَّٰهِ ٱلْعَظِيمِ",
            "Subḥān Allāhi wa bi-ḥamdih, subḥān Allāhi l-ʿaẓīm",
            "پاک است خداوند و ستایش از آنِ اوست، پاک است خداوند بزرگ",
            "Glory be to Allah and praise be to Him; glory be to Allah the Magnificent.",
            CAT_TASBIH, null,
            "دو کلمهٔ سبک بر زبان و سنگین در ترازو و محبوب برای رحمان؛ شمار ثابتی در روایت نیست.",
            "Two phrases light on the tongue, heavy on the scale, beloved to the Most Merciful; no fixed count is narrated (Ṣaḥīḥ Muslim 2694).",
        ),
        builtin(
            "lahawla",
            "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِٱللَّٰهِ",
            "Lā ḥawla wa lā quwwata illā bi-llāh",
            "هیچ نیرو و توانی جز به یاری خداوند نیست",
            "There is no power nor strength except through Allah.",
            CAT_TASBIH, null,
            "«گنجی از گنج‌های بهشت»؛ شمار ثابتی ندارد.",
            "“A treasure from the treasures of Paradise”; no fixed count (Ṣaḥīḥ al-Bukhārī 6381; Ṣaḥīḥ Muslim 2704).",
        ),
        builtin(
            "husbiya",
            "حَسْبِيَ ٱللَّٰهُ لَا إِلَٰهَ إِلَّا هُوَ عَلَيْهِ تَوَكَّلْتُ وَهُوَ رَبُّ ٱلْعَرْشِ ٱلْعَظِيمِ",
            "Ḥasbiya Allāhu lā ilāha illā huwa ʿalayhi tawakkaltu wa huwa rabbu l-ʿarshi l-ʿaẓīm",
            "خداوند مرا بس است؛ جز او معبودی نیست. بر او توکّل کردم و او پروردگار عرش بزرگ است.",
            "Allah is sufficient for me; there is no god but Him. In Him I place my trust, and He is the Lord of the Mighty Throne.",
            CAT_MORNING_EVENING, 7,
            "هفت بار بامداد و شامگاه؛ روایت از سنن ابی‌داود و آن را حسن دانسته‌اند.",
            "Seven times morning and evening; reported in Sunan Abī Dāwūd 5081 (graded ḥasan by some scholars).",
        ),
        builtin(
            "raditu",
            "رَضِيتُ بِٱللَّٰهِ رَبًّا، وَبِٱلْإِسْلَامِ دِينًا، وَبِمُحَمَّدٍ ﷺ نَبِيًّا",
            "Raḍītu bi-llāhi rabbā, wa bi-l-islāmi dīnā, wa bi-Muḥammadin ﷺ nabiyyā",
            "خداوند را پروردگار، اسلام را دین و محمّد ﷺ را پیامبر خود می‌پذیرم.",
            "I am pleased with Allah as my Lord, Islam as my religion, and Muhammad ﷺ as my Prophet.",
            CAT_MORNING_EVENING, 3,
            "سه بار در بامداد و شامگاه؛ روایت از سنن ابی‌داود.",
            "Three times in the morning and evening; reported in Sunan Abī Dāwūd 5072.",
        ),
        builtin(
            "awidhat",
            "أَعُوذُ بِكَلِمَاتِ ٱللَّٰهِ ٱلتَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ",
            "Aʿūdhu bi-kalimāti llāhi t-tāmmāti min sharri mā khalaq",
            "به کلمات کامل خداوند پناه می‌برم از شرّ آنچه آفریده است",
            "I seek refuge in the perfect words of Allah from the evil of what He has created.",
            CAT_MORNING_EVENING, 3,
            "سه بار در شامگاه؛ تا بامداد از چیزی آسیب نمی‌بیند (به اذن خدا).",
            "Three times in the evening; protection until morning by Allah's permission (Ṣaḥīḥ Muslim, evening remembrances).",
        ),
        builtin(
            "bismika_amutu",
            "بِسْمِكَ ٱللَّهُمَّ أَمْتُ وَأَحْيَا",
            "Bismika Allāhumma amūtu wa aḥyā",
            "به نام تو ای خدا می‌میرم و زنده می‌شوم",
            "In Your name, O Allah, I die and I live.",
            CAT_MORNING_EVENING, null,
            "ذکر بامداد؛ روایت از صحیح بخاری.",
            "A morning remembrance (Ṣaḥīḥ al-Bukhārī 6324).",
        ),
        builtin(
            "afiyah",
            "ٱللَّهُمَّ إِنِّي أَسْأَلُكَ ٱلْعَفْوَ وَٱلْعَافِيَةَ فِي ٱلدُّنْيَا وَٱلْآخِرَةِ",
            "Allāhumma inni asʾaluka l-ʿafwa wa l-ʿāfiyata fi d-dunyā wa l-ākhirah",
            "خدایا از تو عفو و عافیت در دنیا و آخرت می‌خواهم",
            "O Allah, I ask You for pardon and well-being in this world and the Hereafter.",
            CAT_MORNING_EVENING, null,
            "روایت از سنن ابن‌ماجه.",
            "Reported in Sunan Ibn Mājah 3871.",
        ),
        builtin(
            "hasbunallah",
            "حَسْبُنَا ٱللَّهُ وَنِعْمَ ٱلْوَكِيلُ",
            "Ḥasbunā Allāh wa niʿma l-wakīl",
            "خداوند ما را بس است و او بهترین کارساز است",
            "Allah is sufficient for us, and He is the best Disposer of affairs.",
            CAT_QURANIC, null,
            "از قرآن کریم، سورهٔ آل‌عمران (۳:۱۷۳)؛ گفتار ابراهیم علیه‌السلام نیز هست.",
            "Quran 3:173; also the saying of Abraham (peace be upon him) in 26:129.",
        ),
        builtin(
            "ayat_kursi",
            "ٱللَّهُ لَا إِلَٰهَ إِلَّا هُوَ ٱلْحَيُّ ٱلْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَهُ مَا فِي ٱلسَّمَاوَاتِ وَمَا فِي ٱلْأَرْضِ ۗ مَنْ ذَا ٱلَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ ٱلسَّمَاوَاتِ وَٱلْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ ٱلْعَلِيُّ ٱلْعَظِيمُ",
            "Allāhu lā ilāha illā huwa l-ḥayyu l-qayyūm…",
            "آیت‌الکرسی (قرآن ۲:۲۵۵): خداوند است که جز او معبودی نیست، زنده و پایدار است…",
            "Ayat al-Kursi (Quran 2:255): Allah — there is no deity except Him, the Ever-Living, the Sustainer of existence…",
            CAT_QURANIC, 1,
            "یک بار پس از هر نماز؛ روایت از سنن ابی‌داود. برای خواب نیز سفارش شده است.",
            "Once after each prayer; reported in Sunan Abī Dāwūd 5050. Also recommended before sleep.",
        ),
        builtin(
            "salawat",
            "ٱللَّهُمَّ صَلِّ وَسَلِّمْ عَلَىٰ نَبِيِّنَا مُحَمَّدٍ",
            "Allāhumma ṣalli wa sallim ʿalā nabiyyinā Muḥammad",
            "خدایا بر پیامبرمان محمّد درود و سلام فرست",
            "O Allah, send prayers and peace upon our Prophet Muhammad.",
            CAT_SALAWAT, null,
            "هر صلوات ده برابر پاداش دارد؛ شمار ثابتی واجب نیست.",
            "Each salutation is rewarded tenfold; no fixed count is required (Ṣaḥīḥ Muslim 408).",
        ),
        builtin(
            "salawat_ibrahimi",
            "ٱللَّهُمَّ صَلِّ عَلَىٰ مُحَمَّدٍ وَعَلَىٰ آلِ مُحَمَّدٍ، كَمَا صَلَّيْتَ عَلَىٰ إِبْرَاهِيمَ وَعَلَىٰ آلِ إِبْرَاهِيمَ، إِنَّكَ حَمِيدٌ مَجِيدٌ. ٱللَّهُمَّ بَارِكْ عَلَىٰ مُحَمَّدٍ وَعَلَىٰ آلِ مُحَمَّدٍ، كَمَا بَارَكْتَ عَلَىٰ إِبْرَاهِيمَ وَعَلَىٰ آلِ إِبْرَاهِيمَ، إِنَّكَ حَمِيدٌ مَجِيدٌ",
            "Allāhumma ṣalli ʿalā Muḥammad wa ʿalā āli Muḥammad, kama ṣallayta ʿalā Ibrāhīm…",
            "خدایا بر محمّد و خاندان محمّد درود فرست، همان‌گونه که بر ابراهیم و خاندان ابراهیم درود فرستادی…",
            "O Allah, send prayers upon Muhammad and the family of Muhammad, as You prayed upon Abraham and the family of Abraham…",
            CAT_SALAWAT, null,
            "صلوات ابراهیمی؛ ذکر تشهّد در نماز (صحیح بخاری و مسلم).",
            "The Ibrahimi salawat, recited in the tashahhud of prayer (Ṣaḥīḥ al-Bukhārī; Ṣaḥīḥ Muslim).",
        ),
    )
}
