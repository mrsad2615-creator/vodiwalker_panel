package com.hadaf.app.domain

/** Bibliographic facts and cautious task-relevant summaries; not a medical recommendation. */
data class Reference(val lab: String, val citation: String, val doi: String, val summaryEn: String, val summaryFa: String)
object ScientificRegistry {
    val references = listOf(
        Reference("VISION", "Meyerhoff HS, Papenmeier F, Huff M. Studying visual attention using the multiple object tracking paradigm: A tutorial review. Attention, Perception, & Psychophysics. 2017;79:1255–1274.", "10.3758/s13414-017-1338-1",
            "A tutorial review of multiple-object tracking as a way to study dynamic visual attention. It does not validate this app's visual search task or demonstrate real-world transfer.",
            "مروری آموزشی بر ردیابی چند شیء برای مطالعه توجه دیداری پویا است. این مقاله تمرین جست‌وجوی این برنامه یا انتقال آن به زندگی روزمره را تأیید نمی‌کند."),
        Reference("VISION", "Pech M, et al. Broadening the lens: A review of multi-object tracking task and its use in cognitive training. Acta Psychologica. 2025;258:105271.", "10.1016/j.actpsy.2025.105271",
            "A narrative review reports mixed far-transfer findings and limited ecological validity. This app does not implement multiple-object tracking.",
            "این مرور روایتی نتایج انتقال دور را متناقض و شواهد کاربرد در زندگی واقعی را محدود توصیف می‌کند. ردیابی چند شیء در این برنامه پیاده‌سازی نشده است."),
        Reference("TYPE", "Soukoreff RW, MacKenzie IS. Metrics for text entry research: An evaluation of MSD and KSPC, and a new unified error metric. Proceedings of CHI. 2003.", "10.1145/642611.642632",
            "Text-entry research distinguishes errors remaining in the final text from errors corrected during entry. This app reports edit distance only and cannot infer corrected errors.",
            "پژوهش تایپ میان خطاهای باقی‌مانده و خطاهای اصلاح‌شده تمایز می‌گذارد. این برنامه فقط فاصله ویرایشی را گزارش می‌کند و خطاهای اصلاح‌شده را نمی‌سنجد."),
        Reference("READ", "Rayner K, Schotter ER, Masson MEJ, Potter MC, Treiman R. So Much to Read, So Little Time: How Do We Read, and Can Speed Reading Help? Psychological Science in the Public Interest. 2016;17:4–34.", "10.1177/1529100615623267",
            "This review describes a trade-off between speed and comprehension. A single practice question is not a validated comprehension assessment.",
            "این مرور از مبادله میان سرعت و درک مطلب می‌گوید. یک پرسش تمرینی، آزمون معتبر درک مطلب نیست."),
        Reference("BRAIN", "Melby-Lervåg M, Redick TS, Hulme C. Working Memory Training Does Not Improve Performance on Measures of Intelligence or Other Measures of Far Transfer: Evidence From a Meta-Analytic Review. Perspectives on Psychological Science. 2016;11:512–534.", "10.1177/1745691616635612",
            "This meta-analysis found no convincing evidence for far transfer compared with treated controls. The app's arithmetic task is not a general intelligence test.",
            "این فراتحلیل در مقایسه با گروه کنترل فعال شواهد قانع‌کننده‌ای برای انتقال دور نیافت. تمرین محاسبه این برنامه آزمون هوش عمومی نیست.")
    )
}
