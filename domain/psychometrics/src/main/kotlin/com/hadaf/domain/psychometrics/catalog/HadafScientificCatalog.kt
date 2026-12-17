package com.hadaf.domain.psychometrics.catalog

import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.EvidenceTier
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.ExerciseProtocolSpec
import com.hadaf.domain.psychometrics.model.OutcomeEvidenceSpec
import com.hadaf.domain.psychometrics.model.ScientificReferenceSpec
import com.hadaf.domain.psychometrics.model.TransferScope

import kotlin.random.Random

enum class QuestionCognitiveType(val label: BilingualText) {
    MAIN_IDEA(BilingualText("ایده محوری", "Main Idea")),
    INFERENCE(BilingualText("استنباط منطقی", "Logical Inference")),
    DETAIL_VERIFICATION(BilingualText("دقت در جزئیات", "Detail Verification"))
}

data class ReadingComprehensionQuestionSpec(
    val questionId: String,
    val passageId: String,
    val cognitiveType: QuestionCognitiveType,
    val prompt: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val explanation: String
) {
    /**
     * Deterministically permutes answer choices using [rng] so option position (A/B/C/D)
     * never leaks or biases the correct answer across sessions.
     */
    fun shuffled(rng: Random): ReadingComprehensionQuestionSpec {
        if (options.size <= 1) return this
        val indexed = options.mapIndexed { idx, text -> idx to text }.shuffled(rng)
        val newCorrectIdx = indexed.indexOfFirst { it.first == correctOptionIndex }.coerceAtLeast(0)
        return copy(
            options = indexed.map { it.second },
            correctOptionIndex = newCorrectIdx
        )
    }
}

data class ReadingCorpusPassageSpec(
    val passageId: String,
    val language: AppLanguage,
    val title: String,
    val category: BilingualText,
    val difficultyBand: Int,
    val bodyText: String,
    val recallKeywords: List<String>,
    val questions: List<ReadingComprehensionQuestionSpec>
)

/**
 * Authoritative Offline Scientific Evidence Register, 31 Exercise Protocol Specifications,
 * and Bilingual Reading Corpus for HADAF (هدف).
 *
 * Every citation DOI and PMID has been verified against PubMed / Crossref / PMC.
 */
object HadafScientificCatalog {

    val scientificReferences: List<ScientificReferenceSpec> = listOf(
        ScientificReferenceSpec(
            refId = "REF_SIMONS_2016",
            authors = "Simons, D. J., Boot, W. R., Charness, N., Gathercole, S. E., Chabris, C. F., Hambrick, D. Z., & Stine-Morrow, E. A. L.",
            year = 2016,
            title = "Do \"Brain-Training\" Programs Work?",
            journal = "Psychological Science in the Public Interest, 17(3), 103–186",
            doi = "10.1177/1529100616661983",
            pmid = "27697851",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "شواهد گسترده برای بهبود در خود تکلیف تمرین‌شده، شواهد محدودتر برای انتقال نزدیک، و شواهد ناچیز برای انتقال دور به هوش عمومی روزمره.",
                en = "Extensive evidence for trained-task mastery, bounded evidence for near transfer, and little evidence for broad far transfer to everyday general cognition."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_SALA_2019",
            authors = "Sala, G., & Gobet, F.",
            year = 2019,
            title = "Cognitive Training Does Not Enhance General Cognition",
            journal = "Trends in Cognitive Sciences, 23(1), 9–20",
            doi = "10.1016/j.tics.2018.10.004",
            pmid = "30471868",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "فراتحلیل مرتبه دوم نشان می‌دهد تمرین شناختی مهارت‌های ویژه را ارتقا می‌دهد اما هوش عمومی (عامل g) را افزایش نمی‌دهد.",
                en = "Second-order meta-analytic synthesis establishing domain-specific plasticity without domain-general intelligence inflation."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_MELBY_2013",
            authors = "Melby-Lervåg, M., & Hulme, C.",
            year = 2013,
            title = "Is Working Memory Training Effective? A Meta-Analytic Review",
            journal = "Developmental Psychology, 49(2), 270–291",
            doi = "10.1037/a0028228",
            pmid = "22612437",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تمرین حافظه کاری بهبود کوتاه‌مدت پایداری در تکالیف حافظه کاری ایجاد می‌کند، بدون انتقال اثبات‌شده به استدلال کلامی یا حساب عمومی.",
                en = "Working memory training produces reliable short-term gains on practiced and near WM measures, without generalized far transfer."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_REDICK_2013",
            authors = "Redick, T. S., Shipstead, Z., Harrison, T. L., Hicks, K. L., Fried, D. E., Hambrick, D. Z., Kane, M. J., & Engle, R. W.",
            year = 2013,
            title = "No Evidence of Intelligence Improvement After Working Memory Training: A Randomized, Placebo-Controlled Study",
            journal = "Journal of Experimental Psychology: General, 142(2), 359–379",
            doi = "10.1037/a0029082",
            pmid = "22708717",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "کارآزمایی کنترل‌شده با دارونمای فعال نشان داد تمرین Dual N-Back عملکرد همان تکلیف را به شکل چشمگیر ارتقا می‌دهد اما هوش سیال را تغییر نمی‌دهد.",
                en = "Randomized placebo-controlled trial demonstrating strong Dual N-Back practice gains without fluid intelligence transfer."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_HARRISON_2013",
            authors = "Harrison, T. L., Shipstead, Z., Hicks, K. L., Hambrick, D. Z., Redick, T. S., & Engle, R. W.",
            year = 2013,
            title = "Working Memory Training May Increase Working Memory Capacity But Not Fluid Intelligence",
            journal = "Psychological Science, 24(12), 2409–2419",
            doi = "10.1177/0956797613492984",
            pmid = "24091548",
            evidenceTier = EvidenceTier.E2,
            keyFinding = BilingualText(
                fa = "شواهد انتقال نزدیک بین تکالیف پیچیده فراخنای حافظه کاری بدون افزایش هوش سیال.",
                en = "Evidence of near transfer across complex working memory span paradigms without fluid intelligence gains."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_BALL_2002",
            authors = "Ball, K., Berch, D. B., Helmers, K. F., Jobe, J. B., Leveck, M. D., Marsiske, M., et al.",
            year = 2002,
            title = "Effects of Cognitive Training Interventions With Older Adults: A Randomized Controlled Trial (ACTIVE)",
            journal = "JAMA, 288(18), 2271–2281",
            doi = "10.1001/jama.288.18.2271",
            pmid = "12425704",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "کارآزمایی بزرگ چندمرکزی ACTIVE بهبود اختصاصی و ماندگار در سرعت پردازش دیداری (UFOV)، استدلال و حافظه را نشان داد.",
                en = "Multisite ACTIVE RCT demonstrating durable, domain-specific improvements in UFOV visual speed-of-processing, reasoning, and memory."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_TREISMAN_1980",
            authors = "Treisman, A. M., & Gelade, G.",
            year = 1980,
            title = "A Feature-Integration Theory of Attention",
            journal = "Cognitive Psychology, 12(1), 97–136",
            doi = "10.1016/0010-0285(80)90005-5",
            pmid = "7351125",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تفکیک جستجوی موازی ویژگی‌های پایه از جستجوی سریالی ترکیبی (Conjunction Search) بر اساس شیب زمان واکنش نسبت به تعداد محرک‌ها.",
                en = "Establishes parallel feature search versus serial conjunction search slopes across distractor set sizes."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_PYLYSHYN_1988",
            authors = "Pylyshyn, Z. W., & Storm, R. W.",
            year = 1988,
            title = "Tracking Multiple Independent Targets: Evidence for a Parallel Tracking Mechanism",
            journal = "Spatial Vision, 3(3), 179–197",
            doi = "10.1163/156856888X00122",
            pmid = "3153671",
            evidenceTier = EvidenceTier.E2,
            keyFinding = BilingualText(
                fa = "معرفی پارادایم ردیابی چند شیء (MOT) و سنجش ظرفیت توجه فضایی پویا در حضور محرک‌های مزاحم همسان.",
                en = "Foundational Multiple Object Tracking (MOT) paradigm quantifying parallel spatial-attentional indexing capacity."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_POSNER_1980",
            authors = "Posner, M. I.",
            year = 1980,
            title = "Orienting of Attention",
            journal = "Quarterly Journal of Experimental Psychology, 32(1), 3–25",
            doi = "10.1080/00335558008248231",
            pmid = "7367577",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "سنجش دقیق سود سرنخ معتبر و هزینه زمانی رهاسازی توجه در سرنخ‌های نامعتبر درون‌زاد و برون‌زاد.",
                en = "Quantifies attentional orienting benefit and disengagement cost across endogenous and exogenous spatial cues."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_DHAKAL_2018",
            authors = "Dhakal, V., Feit, A. M., Kristensson, P. O., & Oulasvirta, A.",
            year = 2018,
            title = "Observations on Typing from 136 Million Keystrokes",
            journal = "Proceedings of the 2018 CHI Conference on Human Factors in Computing Systems",
            doi = "10.1145/3173574.3174220",
            pmid = null,
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تحلیل ۱۳۶ میلیون کلیدزنی نشان داد فاصله بین‌کلیدی (IKI) و گذارهای دوانگشتی/دودستی مهم‌ترین پیش‌بینی‌کننده‌های سرعت و دقت تایپ هستند.",
                en = "Analysis of 136M keystrokes proving inter-keystroke interval (IKI) consistency and bigram transitions govern typing speed and error rates."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_SHIPSTEAD_2012",
            authors = "Shipstead, Z., Redick, T. S., & Engle, R. W.",
            year = 2012,
            title = "Is Working Memory Training Effective?",
            journal = "Psychological Bulletin, 138(4), 628–654",
            doi = "10.1037/a0027473",
            pmid = "22409508",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "ضرورت تفکیک دقیق یادگیری اختصاصی تکلیف از ظرفیت واقعی حافظه کاری با آزمون‌های استاندارد مستقل.",
                en = "Establishes methodological standards requiring independent assessment tasks distinct from training stimuli."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_RAYNER_2016",
            authors = "Rayner, K., Schotter, E. R., Masson, M. E. J., Potter, M. C., & Treiman, R.",
            year = 2016,
            title = "So Much to Read, So Little Time: How Do We Read, and Can Speed Reading Help?",
            journal = "Psychological Science in the Public Interest, 17(1), 4–34",
            doi = "10.1177/1529100615623267",
            pmid = "26769745",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "اثبات مبادله اجتناب‌ناپذیر سرعت و درک مطلب؛ حذف کامل بازگشت چشمی در سرعت‌های افراطی درک متن را تخریب می‌کند.",
                en = "Demonstrates the fundamental speed-comprehension tradeoff and why unverified ultra-high WPM constitutes skimming rather than reading."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_ROEDIGER_2006",
            authors = "Roediger, H. L., & Karpicke, J. D.",
            year = 2006,
            title = "Test-Enhanced Learning: Taking Memory Tests Improves Long-Term Retention",
            journal = "Psychological Science, 17(3), 249–255",
            doi = "10.1111/j.1467-9280.2006.01693.x",
            pmid = "16507066",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "بازیابی فعال و آزمون‌های یادآوری تاخیری ماندگاری بلندمدت متن را بسیار بیشتر از بازخوانی غیرفعال تقویت می‌کنند.",
                en = "Active retrieval practice yields markedly superior delayed retention compared with passive restudying."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_ERIKSEN_1974",
            authors = "Eriksen, B. A., & Eriksen, C. W.",
            year = 1974,
            title = "Effects of Noise Letters Upon the Identification of a Target Letter in a Nonsearch Task",
            journal = "Perception & Psychophysics, 16(1), 143–149",
            doi = "10.3758/BF03203267",
            pmid = null,
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "پارادایم کلاسیک Flanker برای اندازه‌گیری تعارض پاسخ و مهار محرک‌های مزاحم مجاور.",
                en = "Foundational Flanker interference paradigm quantifying executive conflict resolution cost."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_MONSELL_2003",
            authors = "Monsell, S.",
            year = 2003,
            title = "Task Switching",
            journal = "Trends in Cognitive Sciences, 7(3), 134–140",
            doi = "10.1016/S1364-6613(03)00028-7",
            pmid = "12639695",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "مدل‌سازی بازپیکربندی مجموعه تکلیف و اندازه‌گیری کمی هزینه تعویض قاعده (Switch Cost) و هزینه ترکیب (Mixing Cost).",
                en = "Formalizes task-set reconfiguration dynamics via Switch Cost and Mixing Cost chronometry."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_COWAN_2001",
            authors = "Cowan, N.",
            year = 2001,
            title = "The Magical Number 4 in Short-Term Memory: A Reconsideration of Mental Storage Capacity",
            journal = "Behavioral and Brain Sciences, 24(1), 87–114",
            doi = "10.1017/S0140525X01003922",
            pmid = "11515286",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تخمین ظرفیت کانون توجه حافظه کاری (شاخص K حدود ۳ تا ۵ واحد) با تصحیح حدس و خطای هشدار کاذب.",
                en = "Establishes core working memory storage capacity K (~3–5 chunks) and the capacity estimator K = S(H - FA)."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_HAUTUS_1995",
            authors = "Hautus, M. J.",
            year = 1995,
            title = "Corrections for Extreme Proportions and Their Biasing Effects on Estimated Values of d'",
            journal = "Behavior Research Methods, Instruments, & Computers, 27(1), 46–51",
            doi = "10.3758/BF03203619",
            pmid = null,
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تصحیح لگاریتمی-خطی برای جلوگیری از واگرایی بی‌نهایت d' در نرخ‌های ۰٪ یا ۱۰۰٪.",
                en = "Validates the log-linear (0.5 / N+1) adjustment eliminating infinite z-score bias in Signal Detection Theory d'."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_LEVITT_1971",
            authors = "Levitt, H.",
            year = 1971,
            title = "Transformed Up-Down Methods in Psychoacoustics",
            journal = "Journal of the Acoustical Society of America, 49(2B), 467–477",
            doi = "10.1121/1.1912375",
            pmid = "5541744",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "پایه ریاضی روش‌های پلکانی ۲-پایین/۱-بالا (آستانه ۷۰.۷٪) و ۳-پایین/۱-بالا (آستانه ۷۹.۴٪).",
                en = "Mathematical derivation of 2-down/1-up (70.7%) and 3-down/1-up (79.4%) adaptive psychophysical staircases."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_WATSON_1983",
            authors = "Watson, A. B., & Pelli, D. G.",
            year = 1983,
            title = "QUEST: A Bayesian Adaptive Psychometric Method",
            journal = "Perception & Psychophysics, 33(2), 113–120",
            doi = "10.3758/BF03202828",
            pmid = "6844102",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "روش تطبیقی بیزی QUEST برای تخمین سریع آستانه روان‌سنجی با توزیع پیشین و تابع درست‌نمایی وایبول.",
                en = "Bayesian adaptive threshold estimation combining prior density with trial-by-trial Weibull psychometric likelihood."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_WATSON_2017",
            authors = "Watson, A. B.",
            year = 2017,
            title = "QUEST+: A General Multidimensional Bayesian Adaptive Psychometric Method",
            journal = "Journal of Vision, 17(3), 10",
            doi = "10.1167/17.3.10",
            pmid = "28355623",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "تعمیم چندبعدی الگوریتم بیزی QUEST برای بهینه‌سازی هم‌زمان چند پارامتر محرک.",
                en = "Multidimensional generalization of Bayesian adaptive psychometric parameter estimation."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_KESSELS_2000",
            authors = "Kessels, R. P. C., van Zandvoort, M. J. E., Postma, A., Kappelle, L. J., & de Haan, E. H. F.",
            year = 2000,
            title = "The Corsi Block-Tapping Task: Standardization and Normative Data",
            journal = "Applied Neuropsychology, 7(4), 252–258",
            doi = "10.1207/S15324826AN0704_8",
            pmid = "11296689",
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "استانداردسازی و داده‌های هنجاری تکلیف Corsi Block-Tapping برای سنجش فراخنای حافظه فضایی-دیداری روبه‌جلو و معکوس.",
                en = "Normative standardization of forward and backward Corsi Block-Tapping visuospatial span memory."
            )
        ),
        ScientificReferenceSpec(
            refId = "REF_STROOP_1935",
            authors = "Stroop, J. R.",
            year = 1935,
            title = "Studies of Interference in Serial Verbal Reactions",
            journal = "Journal of Experimental Psychology, 18(6), 643–662",
            doi = "10.1037/h0054651",
            pmid = null,
            evidenceTier = EvidenceTier.E1,
            keyFinding = BilingualText(
                fa = "آزمایش کلاسیک تداخل رنگ-واژه (اثر استروپ) برای سنجش مهار پاسخ خودکار خواندن در برابر نام‌گذاری رنگ.",
                en = "Foundational color-word interference paradigm measuring prepotent lexical response inhibition."
            )
        )
    )

    val exerciseProtocols: List<ExerciseProtocolSpec> = listOf(
        // ==================== LAB 1: VISION (7) ====================
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_VISUAL_SEARCH,
            name = BilingualText("جستجوی دیداری ترکیبی", "Feature & Conjunction Search"),
            tagline = BilingualText("تفکیک سریع هدف در میان محرک‌های مزاحم هم‌پوشان", "Target isolation across dynamic distractor set sizes"),
            cognitiveMechanism = BilingualText(
                "یکپارچه‌سازی ویژگی‌های رنگ و جهت‌گیری فضایی در شبکه توجه دیداری (Treisman & Gelade, 1980).",
                "Feature binding of orientation and chromatic cues across scalable distractor arrays (Treisman & Gelade, 1980)."
            ),
            instructions = listOf(
                BilingualText("به نقطه تثبیت مرکزی نگاه کنید تا آرایه محرک ظاهر شود.", "Fixate on the central reticle until the stimulus array appears."),
                BilingualText("مشخص کنید آیا نماد هدف دقیق در آرایه حضور دارد یا خیر.", "Indicate immediately whether the exact target glyph is present or absent.")
            ),
            limitationSummary = BilingualText(
                "بهبود شیب جستجو اختصاصی تکالیف دیداری مشابه است و معادل سنجش بالینی بینایی نیست.",
                "Search-slope gains reflect task-specific visual efficiency, not clinical ophthalmic assessment."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 16,
            stimulusDurationMsAtLevel1 = 2200L,
            minStimulusDurationMs = 450L,
            referenceIds = listOf("REF_TREISMAN_1980", "REF_HAUTUS_1995", "REF_SIMONS_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_MOT,
            name = BilingualText("ردیابی چند شیء (MOT)", "Multiple Object Tracking (MOT)"),
            tagline = BilingualText("رهگیری هم‌زمان اهداف متحرک با برخوردهای فیزیکی نرم", "Parallel spatial indexing under elastic collision dynamics"),
            cognitiveMechanism = BilingualText(
                "حفظ شاخص‌های فضایی موازی (FINST) روی چند شیء متحرک همسان (Pylyshyn & Storm, 1988).",
                "Sustained parallel attentional indexing across identical moving discs (Pylyshyn & Storm, 1988)."
            ),
            instructions = listOf(
                BilingualText("در فاز نشانه‌گذاری، مهره‌های درخشان هدف را به خاطر بسپارید.", "Memorize the highlighted target nodes during the cue phase."),
                BilingualText("پس از هم‌رنگ شدن و حرکت فیزیکی، پس از توقف، مهره‌های هدف را لمس کنید.", "Track them as all nodes become identical and move; select the targets once motion halts.")
            ),
            limitationSummary = BilingualText(
                "ردیابی با لمس صفحه سنجیده می‌شود و ادعای ردیابی دوربین‌محور چشم ندارد.",
                "Measured via post-motion target selection; never claims camera-based eye tracking."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 10,
            stimulusDurationMsAtLevel1 = 3500L,
            minStimulusDurationMs = 1800L,
            referenceIds = listOf("REF_PYLYSHYN_1988", "REF_COWAN_2001", "REF_SIMONS_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_DISCRIMINATION,
            name = BilingualText("تمایز دقیق دیداری", "Psychophysical Discrimination"),
            tagline = BilingualText("تشخیص اختلاف‌های ظریف زاویه، بسامد فضایی و کنتراست", "Fine orientation, spatial frequency & contrast thresholds"),
            cognitiveMechanism = BilingualText(
                "تنظیم حساسیت قشر بینایی اولیه نسبت به زاویه گابور و کنتراست نسبی با روش پلکانی.",
                "Fine orientation and contrast threshold calibration governed by adaptive psychophysical staircases."
            ),
            instructions = listOf(
                BilingualText("دو الگوی هندسی مرجع و مقایسه را بررسی کنید.", "Compare the reference grating against the probe stimulus."),
                BilingualText("جهت چرخش یا کنتراست بالاتر را با حداکثر دقت انتخاب کنید.", "Select whether the probe tilts clockwise/counter-clockwise or exhibits higher contrast.")
            ),
            limitationSummary = BilingualText(
                "وابسته به روشنایی و کالیبراسیون نمایشگر دستگاه است.",
                "Thresholds remain bounded by ambient illumination and display gamma characteristics."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 16,
            stimulusDurationMsAtLevel1 = 1600L,
            minStimulusDurationMs = 250L,
            referenceIds = listOf("REF_LEVITT_1971", "REF_WATSON_1983", "REF_HAUTUS_1995")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_PERIPHERAL_UFOV,
            name = BilingualText("تشخیص پیرامونی (UFOV)", "Peripheral UFOV Detection"),
            tagline = BilingualText("تکلیف هم‌زمان مرکزی با تشخیص درخشش در زوایای پیرامونی", "Central fixation identification paired with eccentric target localization"),
            cognitiveMechanism = BilingualText(
                "گسترش میدان دید مفید تحت بار توجه دوگانه مرکزی و پیرامونی (Ball et al., 2002 ACTIVE).",
                "Useful Field of View (UFOV) divided visual attention across radial eccentricities (Ball et al., 2002)."
            ),
            instructions = listOf(
                BilingualText("نگاه خود را روی نماد مرکزی نگه دارید تا هم‌زمان محرک پیرامونی بدرخشد.", "Keep gaze anchored on the central glyph while a peripheral flash occurs."),
                BilingualText("بخش شعاعی (جهت ساعت‌گرد) که محرک پیرامونی در آن ظاهر شد را گزارش دهید.", "Report the radial sector in which the eccentric target appeared while validating the central cue.")
            ),
            limitationSummary = BilingualText(
                "مبتنی بر تکلیف لنگر مرکزی است و حرکات چشم بدون حسگر سخت‌افزاری ردیابی نمی‌شوند.",
                "Uses central-task anchoring rather than hardware infrared gaze tracking."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 16,
            stimulusDurationMsAtLevel1 = 900L,
            minStimulusDurationMs = 110L,
            referenceIds = listOf("REF_BALL_2002", "REF_SIMONS_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_PATTERN_RECOGNITION,
            name = BilingualText("بازشناسی الگو و تقارن", "Spatial Matrix & Symmetry"),
            tagline = BilingualText("تکمیل ماتریس‌های فضایی و تشخیص تقارن محوری/چرخشی", "High-density spatial matrix completion and symmetry verification"),
            cognitiveMechanism = BilingualText(
                "رمزگذاری روابط فضایی، بازتاب محوری و چرخش ذهنی دوبعدی.",
                "Visuospatial relational encoding, axial reflection, and 2D rotational invariance."
            ),
            instructions = listOf(
                BilingualText("ساختار هندسی شبکه مرجع را تحلیل کنید.", "Inspect the geometric transformation or symmetry axis of the reference grid."),
                BilingualText("گزینه‌ای که الگو را به شکل دقیق کامل یا متقارن می‌کند برگزینید.", "Select the candidate tile that satisfies exact structural invariance.")
            ),
            limitationSummary = BilingualText(
                "نشان‌دهنده مهارت ادراکی-فضایی در ماتریس‌های تمرین‌شده است.",
                "Reflects practiced visuospatial pattern fluency rather than clinical IQ testing."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 4500L,
            minStimulusDurationMs = 1400L,
            referenceIds = listOf("REF_SALA_2019", "REF_SIMONS_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_ATTENTION_SWITCHING,
            name = BilingualText("جابه‌جایی کانون توجه دیداری", "Posner Attentional Cuing"),
            tagline = BilingualText("اندازه‌گیری هزینه رهاسازی توجه در سرنخ‌های درون‌زاد و برون‌زاد", "Endogenous & exogenous spatial cueing disengagement chronometry"),
            cognitiveMechanism = BilingualText(
                "جداسازی، انتقال و درگیری مجدد کانون توجه فضایی (Posner, 1980).",
                "Attentional orienting, disengagement, and re-orienting across valid and invalid spatial cues (Posner, 1980)."
            ),
            instructions = listOf(
                BilingualText("سرنخ جهت‌دار ظاهر می‌شود؛ اغلب معتبر است اما گاهی در سمت مقابل هدف قرار دارد.", "Observe the spatial cue; most cues are valid, while invalid cues test rapid attentional disengagement."),
                BilingualText("به محض پدیدار شدن محرک هدف، موقعیت واقعی آن را لمس کنید.", "Respond solely to the true location of the target onset as rapidly and accurately as possible.")
            ),
            limitationSummary = BilingualText(
                "تفاوت زمان واکنش سرنخ نامعتبر و معتبر شاخص پژوهشی رهاسازی توجه است.",
                "Invalid-minus-valid RT captures attentional disengagement cost under controlled touchscreen latency."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 18,
            stimulusDurationMsAtLevel1 = 1500L,
            minStimulusDurationMs = 350L,
            referenceIds = listOf("REF_POSNER_1980", "REF_HAUTUS_1995")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_SEQUENCE_RECALL,
            name = BilingualText("بازآفرینی توالی فضایی (کورسی)", "Corsi Spatial-Temporal Recall"),
            tagline = BilingualText("حفظ و بازسازی دقیق مسیر فضایی-زمانی بلوک‌های نوری", "Forward & reverse visuospatial path reconstruction"),
            cognitiveMechanism = BilingualText(
                "لوح طراحی دیداری-فضایی و نگهداری ترتیب زمانی موقعیت‌ها (Cowan, 2001).",
                "Visuospatial sketchpad trajectory encoding and serial spatial order maintenance (Cowan, 2001)."
            ),
            instructions = listOf(
                BilingualText("ترتیب روشن شدن گره‌های شبکه را به دقت دنبال کنید.", "Observe the sequential illumination path across the spatial node array."),
                BilingualText("مسیر را دقیقاً به همان ترتیب (یا معکوس طبق دستور مرحله) بازسازی کنید.", "Reconstruct the exact sequence in the requested order once prompting completes.")
            ),
            limitationSummary = BilingualText(
                "افزایش فراخنای کورسی بیانگر تسلط بر حافظه کاری فضایی در تکالیف هم‌خانواده است.",
                "Span gains reflect visuospatial serial rehearsal and chunking efficiency."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 10,
            stimulusDurationMsAtLevel1 = 850L,
            minStimulusDurationMs = 260L,
            referenceIds = listOf("REF_COWAN_2001", "REF_MELBY_2013")
        ),

        // ==================== LAB 2: TYPE (9) ====================
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_PRECISION_ACCURACY,
            name = BilingualText("تمرین دقت مطلق (تحمل صفر خطا)", "Zero-Error Precision Drill"),
            tagline = BilingualText("کلیدزنی کنترل‌شده با بازنشانی زنجیره در صورت بروز خطا", "Strict motor-program consolidation under zero-error tolerance"),
            cognitiveMechanism = BilingualText(
                "مهار کلیدزنی تکانشی و تثبیت نگاشت دقیق انگشت به کلید (Dhakal et al., 2018).",
                "Suppresses impulsive substitution errors and reinforces unambiguous finger-to-key motor mapping."
            ),
            instructions = listOf(
                BilingualText("هر نویسه را با تمرکز بر دقت ۱۰۰٪ وارد کنید؛ شتاب‌زدگی باعث افت امتیاز دقت می‌شود.", "Enter every character with 100% precision; accuracy takes absolute priority over raw velocity."),
                BilingualText("در متن فارسی، نویسه‌های «ی»، «ک» و نیم‌فاصله به صورت استاندارد بررسی می‌شوند.", "Standard Persian Yeh, Kaf, and ZWNJ boundaries are evaluated canonically.")
            ),
            limitationSummary = BilingualText(
                "ویژه صفحه‌کلید لمسی/فیزیکی متصل به دستگاه است.",
                "Motor transfer is specific to the active keyboard geometry (touchscreen vs physical)."
            ),
            targetAccuracyThreshold = 0.96,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 60_000L,
            minStimulusDurationMs = 30_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_CHRONOMETRIC_SPRINT,
            name = BilingualText("اسپرینت زمان‌سنجی استاندارد", "Chronometric Timed Sprint"),
            tagline = BilingualText("سنجش استاندارد Gross WPM، Net WPM و بازده کلیدزنی", "Standardized duration typing sprint with full IKI telemetry"),
            cognitiveMechanism = BilingualText(
                "هماهنگی حلقه بیرونی واژگانی و حلقه درونی حرکتی در سرعت بالا (Dhakal et al., 2018).",
                "Outer lexical loop and inner keystroke execution loop coupling under chronometric pressure."
            ),
            instructions = listOf(
                BilingualText("زمان‌سنج با اولین کلید شما آغاز می‌شود (بر پایه ساعت یکنواخت نانوثانیه‌ای).", "The monotonic nanosecond timer begins strictly on your first keystroke."),
                BilingualText("تعادل میان سرعت و تصحیح خطاها را حفظ کنید تا Net WPM بهینه شود.", "Balance pace with clean accuracy to maximize Net WPM.")
            ),
            limitationSummary = BilingualText(
                "سرعت صفحه‌کلید لمسی با صفحه‌کلید مکانیکی رومیزی متفاوت است و جداگانه تفسیر می‌شود.",
                "Soft-keyboard WPM distributions differ structurally from desktop mechanical keyboards."
            ),
            targetAccuracyThreshold = 0.92,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 60_000L,
            minStimulusDurationMs = 30_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_WEAK_DIGRAPH,
            name = BilingualText("تمرین الگوریتمی دونگاره‌های ضعیف", "Algorithmic Weak-Digraph Synth"),
            tagline = BilingualText("تولید خودکار متن بر اساس کندترین گذارهای دوتایی و سه‌تایی شما", "Dynamically synthesized drills targeting high-latency bigrams"),
            cognitiveMechanism = BilingualText(
                "کاهش گلوگاه‌های حرکتی در گذارهای هم‌انگشت و دودستی پرخطا.",
                "Targeted motor chunking of bottleneck character-pair transitions identified from historical IKI telemetry."
            ),
            instructions = listOf(
                BilingualText("متن این مرحله به صورت پویا از کندترین جفت‌حروف جلسات پیشین شما ساخته شده است.", "This passage is synthesized directly from your highest-latency character transitions."),
                BilingualText("با ریتم یکنواخت از مکث‌های ناگهانی روی جفت‌حروف هدف بپرهیزید.", "Maintain smooth transitions across highlighted target digraphs.")
            ),
            limitationSummary = BilingualText(
                "نیازمند حداقل یک جلسه داده کلیدزنی برای شخصی‌سازی حداکثری است.",
                "Personalization sharpens progressively as historical bigram telemetry accumulates."
            ),
            targetAccuracyThreshold = 0.92,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 45_000L,
            minStimulusDurationMs = 25_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_METRONOMIC_RHYTHM,
            name = BilingualText("تمرین ریتم مترونومیک (کاهش واریانس IKI)", "Metronomic IKI Rhythm Control"),
            tagline = BilingualText("کمینه‌سازی ضریب تغییرات فاصله بین‌کلیدی (IKI CV)", "Inter-keystroke interval variance minimization with rhythmic pulse"),
            cognitiveMechanism = BilingualText(
                "همگام‌سازی زمانی قشر حرکتی و حذف کلیدزنی انفجاری-توقفی.",
                "Motor-cortical temporal entrainment reducing burst-pause keystroke irregularity."
            ),
            instructions = listOf(
                BilingualText("کلیدزنی خود را با نبض دیداری-صوتی مترونوم هماهنگ نگه دارید.", "Synchronize each keystroke with the steady visual-acoustic cadence pulse."),
                BilingualText("شاخص اصلی موفقیت در این تمرین، پایین بودن ضریب تغییرات IKI CV است.", "Primary mastery metric is minimal Inter-Keystroke Interval Coefficient of Variation (IKI CV).")
            ),
            limitationSummary = BilingualText(
                "بهبود یکنواختی ریتم یک مهارت حرکتی ویژه تایپ است.",
                "Cadence regularity represents domain-specific motor timing control."
            ),
            targetAccuracyThreshold = 0.93,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 45_000L,
            minStimulusDurationMs = 25_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_BLIND_MASKED,
            name = BilingualText("تایپ پوشیده (حس عمقی بدون بازخورد دیداری)", "Blind / Masked Proprioceptive Typing"),
            tagline = BilingualText("تایپ بدون نمایش زنده حروف واردشده برای تقویت نقشه فضایی دست", "Visual-echo suppression training pure sensorimotor key mapping"),
            cognitiveMechanism = BilingualText(
                "انتقال وابستگی از بازخورد دیداری صفحه به بازنمایی حس عمقی موقعیت کلیدها.",
                "Shifts error monitoring from visual screen echo to internal proprioceptive forward models."
            ),
            instructions = listOf(
                BilingualText("حروفی که تایپ می‌کنید تا پایان عبارت به شکل نماد پوشیده نمایش داده می‌شوند.", "Typed characters remain masked until submission to prevent visual-echo reliance."),
                BilingualText("به نقشه ذهنی صفحه‌کلید اعتماد کنید و متن مرجع را دنبال نمایید.", "Maintain gaze on the source prompt and rely on spatial key memory.")
            ),
            limitationSummary = BilingualText(
                "در صفحه‌کلیدهای لمسی بدون برجستگی فیزیکی، دشواری طبیعی بالاتری دارد.",
                "Naturally more demanding on flat glass touchscreens lacking tactile keycap ridges."
            ),
            targetAccuracyThreshold = 0.88,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 45_000L,
            minStimulusDurationMs = 25_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_LEXICAL_FLUENCY,
            name = BilingualText("روانی واژگان پربسامد", "High-Frequency Lexical Bursts"),
            tagline = BilingualText("خودکارسازی بسته‌های حرکتی برای واژگان پایه فارسی و انگلیسی", "Motor-chunk automatization across core high-frequency lexicons"),
            cognitiveMechanism = BilingualText(
                "بسته‌بندی توالی حروف واژگان پرتکرار به یک واحد حرکتی یکپارچه.",
                "Consolidates frequent lexical items into unified multi-keystroke motor chunks."
            ),
            instructions = listOf(
                BilingualText("زنجیره واژگان پربسامد را پیوسته و بدون مکث بین‌واژه‌ای تایپ کنید.", "Type high-frequency lexical streams smoothly without inter-word hesitation."),
                BilingualText("تمرکز بر افزایش نرخ نویسه صحیح بر دقیقه (CPM) است.", "Focus on sustained Correct Characters Per Minute (CPM).")
            ),
            limitationSummary = BilingualText(
                "سرعت واژگان پربسامد به واژگان تخصصی نادر به طور کامل منتقل نمی‌شود.",
                "High-frequency lexical chunking transfers partially rather than fully to rare technical terms."
            ),
            targetAccuracyThreshold = 0.94,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 45_000L,
            minStimulusDurationMs = 25_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_SYNTACTIC_ORTHOGRAPHY,
            name = BilingualText("مهندسی نحو و نیم‌فاصله فارسی", "Syntactic & Persian ZWNJ Mastery"),
            tagline = BilingualText("تسلط بر نیم‌فاصله (U+200C)، «ی/ک» معیار و سجاوندی دوجهته", "Complex clauses, mandatory Persian ZWNJ (نیم‌فاصله) & punctuation"),
            cognitiveMechanism = BilingualText(
                "یکپارچه‌سازی قواعد املایی معیار فارسی (پیشوند «می‌»، جمع «‌ها»، «‌تر») در جریان کلیدزنی.",
                "Integrates morphological ZWNJ boundaries and bidirectional punctuation into fluent motor output."
            ),
            instructions = listOf(
                BilingualText("جملات مرکب را با رعایت دقیق نیم‌فاصله و علائم نگارشی تایپ کنید.", "Transcribe complex syntactic clauses preserving exact ZWNJ (U+200C) boundaries and punctuation."),
                BilingualText("کلید اختصاصی «نیم‌فاصله» در نوار ابزار آزمایشگاه در دسترس فوری شماست.", "Use either your keyboard's ZWNJ key or the laboratory's instant ZWNJ trigger bar.")
            ),
            limitationSummary = BilingualText(
                "سنجش وفاداری نیم‌فاصله بر پایه دستور خط معیار فارسی انجام می‌شود.",
                "Evaluates ZWNJ fidelity strictly against standard ISIRI 6219 Persian orthography."
            ),
            targetAccuracyThreshold = 0.90,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 60_000L,
            minStimulusDurationMs = 30_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_ERROR_RECOVERY,
            name = BilingualText("مکانیک تشخیص و بازیابی خطا", "Error-Correction & Recovery Mechanics"),
            tagline = BilingualText("بهینه‌سازی کارایی Backspace و سرعت بازگشت به مسیر صحیح", " Controlled error detection and rapid backspace recovery latency"),
            cognitiveMechanism = BilingualText(
                "پایش درونی خطا در قشر کمربندی قدامی و بهینه‌سازی زمان بازیابی حرکتی.",
                "Internal error-monitoring loop training rapid post-error braking and clean corrective keystrokes."
            ),
            instructions = listOf(
                BilingualText("به محض بروز خطا، بدون زنجیره اضافه کلیدهای اشتباه، فوراً تصحیح و ادامه دهید.", "Upon any keystroke error, halt error propagation immediately, apply minimal backspace, and resume."),
                BilingualText("شاخص کلیدی، زمان بازیابی خطا (بر حسب میلی‌ثانیه) و نرخ اصلاح کامل است.", "Measured by Error Recovery Latency (ms) and Error Recovery Rate (%).")
            ),
            limitationSummary = BilingualText(
                "اصلاح بیش‌ازحد وسواسی در پیش‌نویس‌های خلاقانه همیشه مطلوب نیست؛ هدف کنترل حرکتی است.",
                "Optimizes motor recovery efficiency during transcription accuracy tasks."
            ),
            targetAccuracyThreshold = 0.92,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 45_000L,
            minStimulusDurationMs = 25_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.TYPE_CUSTOM_CORPUS,
            name = BilingualText("موتور متن اختصاصی کاربر", "Custom Local Corpus Engine"),
            tagline = BilingualText("پارس آفلاین، نرمال‌سازی فارسی و تمرین روی متون دلخواه شما", "Offline local text parsing, ZWNJ normalization & chronometric practice"),
            cognitiveMechanism = BilingualText(
                "تمرین کلیدزنی در حوزه واژگانی تخصصی و واقعی مورد نیاز کاربر به صورت کاملاً آفلاین.",
                "Domain-relevant motor practice on user-supplied bilingual texts processed 100% locally."
            ),
            instructions = listOf(
                BilingualText("متن دلخواه فارسی یا انگلیسی خود را وارد یا جای‌گذاری کنید تا به صورت خودکار نرمال‌سازی شود.", "Paste or type any local Persian/English passage for automatic orthographic normalization."),
                BilingualText("سپس تمرین زمان‌سنجی کامل را روی متن خود اجرا و تحلیل گرمایی دریافت کنید.", "Execute a full chronometric drill on your custom text with per-key heatmap diagnostics.")
            ),
            limitationSummary = BilingualText(
                "دشواری متن واردشده به پیچیدگی واژگانی متن انتخابی کاربر بستگی دارد.",
                "Metrics reflect the intrinsic lexical complexity of the user-provided text."
            ),
            targetAccuracyThreshold = 0.90,
            defaultTrialCount = 1,
            stimulusDurationMsAtLevel1 = 60_000L,
            minStimulusDurationMs = 30_000L,
            referenceIds = listOf("REF_DHAKAL_2018")
        ),

        // ==================== LAB 3: READ (7) ====================
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_PACED_CONTROLLED,
            name = BilingualText("مطالعه هدایت‌شده خطی و کانونی", "Paced Spotlight & Mask Reading"),
            tagline = BilingualText("هدایت پویا برای کاهش بازگشت‌های چشمی غیرضروری با حفظ درک", "Dynamic line masking and spotlight pacing with mandatory ERR verification"),
            cognitiveMechanism = BilingualText(
                "تنظیم آهنگ پرش‌های چشمی (Saccades) و جلوگیری از مکث‌های عادتی بدون قربانی کردن درک معنایی (Rayner et al., 2016).",
                "Disciplines oculomotor forward progression while guarding semantic comprehension via ERR."
            ),
            instructions = listOf(
                BilingualText("نوار هدایت نوری را در طول سطرها دنبال کنید؛ سرعت بر اساس سطح شما کالیبره شده است.", "Follow the luminous line spotlight across the text at your calibrated WPM."),
                BilingualText("پس از پایان متن، به پرسش‌های درک مطلب پاسخ دهید؛ درک زیر ۶۰٪ نامعتبر اعلام می‌شود.", "Complete comprehension verification afterward; <60% accuracy invalidates the trial.")
            ),
            limitationSummary = BilingualText(
                "حذف کامل بازگشت به عقب در متون بسیار پیچیده می‌تواند درک را کاهش دهد؛ معیار نهایی همیشه ERR است.",
                "Suppressing regressions on dense prose can lower comprehension; ERR strictly penalizes skimming."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 260L, // ~230 WPM per word pace baseline
            minStimulusDurationMs = 95L,
            referenceIds = listOf("REF_RAYNER_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_DEEP_COMPREHENSION,
            name = BilingualText("درک عمیق تحلیلی و استنباطی", "Deep Analytical Comprehension"),
            tagline = BilingualText("ارزیابی ایده اصلی، استنباط منطقی و جزئیات دقیق متن", "Untimed/self-paced analytical reading with multi-tier inference verification"),
            cognitiveMechanism = BilingualText(
                "ساخت مدل موقعیتی منسجم از متن و پیوند گزاره‌های ضمنی و صریح.",
                "Constructs rich discourse situation models linking explicit propositions with logical inferences."
            ),
            instructions = listOf(
                BilingualText("متن علمی/تحلیلی را با سرعت طبیعی و تمرکز کامل مطالعه کنید.", "Read the passage with full analytical attention at your natural self-regulated pace."),
                BilingualText("به هر سه طبقه پرسش (ایده اصلی، استنباط، و جزئیات) پاسخ دقیق دهید.", "Answer Main-Idea, Inference, and Detail-Verification questions.")
            ),
            limitationSummary = BilingualText(
                "درک عمیق وابسته به دانش پیشین حوزه متن نیز هست.",
                "Discourse comprehension interacts naturally with prior domain familiarity."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 300L,
            minStimulusDurationMs = 120L,
            referenceIds = listOf("REF_RAYNER_2016", "REF_ROEDIGER_2006")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_IMMEDIATE_DELAYED_RECALL,
            name = BilingualText("بازیابی فوری و تاخیری متن", "Immediate & Delayed Active Recall"),
            tagline = BilingualText("تقویت اثر آزمون (Testing Effect) با یادآوری آزاد و سرنخ‌دار", "Free keyword synthesis + cued verification post-reading"),
            cognitiveMechanism = BilingualText(
                "تثبیت رد حافظه معنایی از طریق بازیابی فعال پس از مطالعه (Roediger & Karpicke, 2006).",
                "Consolidates semantic memory traces through active generative retrieval (Roediger & Karpicke, 2006)."
            ),
            instructions = listOf(
                BilingualText("متن را بخوانید، یک وقفه کوتاه تثبیت را طی کنید و سپس کلیدواژه‌ها و مفاهیم کلیدی را بازیابی نمایید.", "Read the passage, complete the brief consolidation buffer, then recall key concepts and answer probes."),
                BilingualText("ترکیب دقت بازیابی کلیدواژه‌ها و پرسش‌های مفهومی نمره نهایی شماست.", "Both active concept recall and cued comprehension govern your score.")
            ),
            limitationSummary = BilingualText(
                "اثر بازیابی فعال برای تثبیت همان مطالب مطالعه‌شده اثبات شده است، نه افزایش جادویی حافظه کل.",
                "Retrieval practice strengthens retention of practiced content rather than global memory capacity."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 280L,
            minStimulusDurationMs = 120L,
            referenceIds = listOf("REF_ROEDIGER_2006", "REF_RAYNER_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_DISTRACTOR_RESILIENT,
            name = BilingualText("مطالعه متمرکز مقاوم به مزاحمت", "Distractor-Resilient Semantic Reading"),
            tagline = BilingualText("حفظ رمزگذاری معنایی تحت بار دیداری و شناختی پیرامونی کنترل‌شده", "Sustaining semantic encoding amidst controlled peripheral visual noise"),
            cognitiveMechanism = BilingualText(
                "مهار بالا به پایین محرک‌های بی‌ربط پیرامونی در حین پردازش زبانی پیوسته.",
                "Top-down attentional shielding of lexical-semantic integration against peripheral visual clutter."
            ),
            instructions = listOf(
                BilingualText("متن اصلی را بخوانید و از تغییر محرک‌های حاشیه‌ای بی‌ربط چشم‌پوشی کنید.", "Maintain semantic focus on the passage while ignoring subtle peripheral distractor tokens."),
                BilingualText("در پایان، درک دقیق شما با پرسش‌های استاندارد راستی‌آزمایی می‌شود.", "Comprehension verification ensures distractors were resisted without skimming.")
            ),
            limitationSummary = BilingualText(
                "مزاحمت‌های دیداری شبیه‌سازی‌شده جایگزین محیط‌های صوتی-اجتماعی پیچیده واقعی نیستند.",
                "Models visual attentional shielding on screen; ecological acoustic distractions vary."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 280L,
            minStimulusDurationMs = 110L,
            referenceIds = listOf("REF_RAYNER_2016", "REF_ERIKSEN_1974")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_RSVP_ORP,
            name = BilingualText("ارائه سریالی سریع واژگان (RSVP با ORP)", "RSVP with ORP Focal Anchoring"),
            tagline = BilingualText("نمایش تک‌واژه‌ای با نقطه بازشناسی بهینه تنظیم‌شده برای فارسی (RTL) و انگلیسی (LTR)", "Single-word stream anchored on script-aware Optimal Recognition Point"),
            cognitiveMechanism = BilingualText(
                "تثبیت نگاه روی نقطه بازشناسی بهینه واژه (کمی متمایل به سمت ورود چشم در فارسی و انگلیسی) با کنترل سخت‌گیرانه درک مطلب.",
                "Minimizes inter-word saccades via script-calibrated ORP anchoring while enforcing strict >=60% comprehension."
            ),
            instructions = listOf(
                BilingualText("نگاه خود را روی خط‌نشانه طلایی ثابت نگه دارید؛ حرف کانونی هر واژه دقیقاً روی آن قرار می‌گیرد.", "Hold gaze on the Champagne Gold reticle; each word's Optimal Recognition Point aligns directly to it."),
                BilingualText("توجه علمی: در صورت افت درک به زیر ۶۰٪، سامانه سرعت افراطی را نامعتبر (Skimming) اعلام می‌کند.", "Scientific guardrail: Comprehension <60% flags excessive RSVP WPM as Invalid Skimming.")
            ),
            limitationSummary = BilingualText(
                "شواهد علمی (Rayner et al., 2016 - رده E3) نشان می‌دهد RSVP بازگشت چشمی را حذف می‌کند و تنها برای متون کوتاه با درک تاییدشده کارآمد است.",
                "Classified E3: RSVP eliminates regressions and degrades comprehension on complex syntax if pushed past lexical limits (Rayner et al., 2016)."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 240L, // 250 WPM baseline
            minStimulusDurationMs = 75L,
            referenceIds = listOf("REF_RAYNER_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_ADAPTIVE_PACE,
            name = BilingualText("کنترل سرعت تطبیقی زنده", "Real-Time Adaptive Pace Reading"),
            tagline = BilingualText("کالیبراسیون خودکار سرعت WPM بر اساس پیچیدگی جمله و دقت درک", "Closed-loop WPM modulation tied to live comprehension checkpoints"),
            cognitiveMechanism = BilingualText(
                "تطبیق پویا میان نرخ ورودی واژگانی و ظرفیت لحظه‌ای یکپارچه‌سازی معنایی.",
                "Closed-loop coupling between lexical presentation rate and real-time discourse comprehension."
            ),
            instructions = listOf(
                BilingualText("سرعت نمایش به صورت هوشمند با پیچیدگی بندها و پاسخ‌های میانی شما تنظیم می‌شود.", "Presentation WPM adapts smoothly to clause density and checkpoint accuracy."),
                BilingualText("هدف، یافتن بالاترین سرعت پایداری است که درک بالای ۸۰٪ را حفظ کند.", "Goal: discover your highest sustainable Effective Reading Rate above 80% accuracy.")
            ),
            limitationSummary = BilingualText(
                "سرعت بهینه هر فرد بر اساس دشواری متن متفاوت است و یک عدد مطلق ثابت نیست.",
                "Optimal WPM varies naturally across Flesch-Kincaid / Persian readability bands."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 250L,
            minStimulusDurationMs = 85L,
            referenceIds = listOf("REF_RAYNER_2016", "REF_WATSON_1983")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_LONG_TERM_RETENTION,
            name = BilingualText("ماندگاری بلندمدت بین‌جلسه‌ای", "Spaced Long-Term Text Retention"),
            tagline = BilingualText("بازبینی فاصله‌دار متون پیشین برای سنجش تثبیت پایدار در حافظه بلندمدت", "Cross-session spaced retrieval verification of studied passages"),
            cognitiveMechanism = BilingualText(
                "بازیابی فاصله‌دار (Spaced Retrieval) جهت کند کردن منحنی فراموشی (Roediger & Karpicke, 2006).",
                "Spaced retrieval practice counteracting decay across retention intervals (Roediger & Karpicke, 2006)."
            ),
            instructions = listOf(
                BilingualText("پرسش‌های مفهومی و بازیابی کلیدی را از متون مطالعه‌شده قبلی یا مرور فشرده پاسخ دهید.", "Complete spaced retrieval probes anchored to previously encoded conceptual passages."),
                BilingualText("نتایج این بخش مستقیماً در شاخص ماندگاری بلندمدت آزمایشگاه ثبت می‌شود.", "Scores populate your longitudinal retention curve.")
            ),
            limitationSummary = BilingualText(
                "سنجش ماندگاری نیازمند تکرار در فواصل زمانی واقعی بین جلسات است.",
                "True consolidation telemetry matures across multi-day inter-session intervals."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 260L,
            minStimulusDurationMs = 110L,
            referenceIds = listOf("REF_ROEDIGER_2006")
        ),

        // ==================== LAB 4: BRAIN (8) ====================
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_DUAL_N_BACK,
            name = BilingualText("به‌روزرسانی حافظه کاری (Dual N-Back)", "Parametric Single & Dual N-Back"),
            tagline = BilingualText("پایش هم‌زمان مکان فضایی ۳×۳ و جریان نماد دیداری در فاصله N گام قبل", "Simultaneous spatial locus + symbolic stream updating across N steps"),
            cognitiveMechanism = BilingualText(
                "به‌روزرسانی پیوسته، جایگزینی و مهار تداخل پیش‌گستر در حافظه کاری (Redick et al., 2013).",
                "Continuous working-memory updating and proactive interference resolution across N lags."
            ),
            instructions = listOf(
                BilingualText("در هر گام، موقعیت خانه روشن در شبکه ۳×۳ و نماد مرکزی را با N گام قبل مقایسه کنید.", "On each step, compare both the 3x3 spatial cell and central symbol against the item N steps back."),
                BilingualText("تطابق مکان، تطابق نماد، یا تطابق هر دو را با کلیدهای اختصاصی ثبت کنید.", "Trigger Spatial Match, Symbol Match, or Dual Match before the next trial onset.")
            ),
            limitationSummary = BilingualText(
                "هشدار علمی شفاف: تمرین Dual N-Back تسلط بر به‌روزرسانی این تکلیف را بالا می‌برد اما بهره هوشی سیال (IQ) را تضمین نمی‌کند (Redick et al., 2013).",
                "Transparent Evidence Note: Dual N-Back reliably improves task updating mastery, not general fluid IQ (Redick et al., 2013)."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 18,
            stimulusDurationMsAtLevel1 = 2400L,
            minStimulusDurationMs = 950L,
            referenceIds = listOf("REF_REDICK_2013", "REF_MELBY_2013", "REF_SALA_2019")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_INHIBITORY_CONTROL,
            name = BilingualText("مهار شناختی و حل تعارض (Flanker / Go-NoGo)", "Inhibitory Control & Conflict Resolution"),
            tagline = BilingualText("مهار پاسخ‌های غالب در برابر محرک‌های مزاحم ناهم‌خوان و علائم توقف", "Eriksen Flanker, Stroop conflict & Go/No-Go response inhibition"),
            cognitiveMechanism = BilingualText(
                "سرکوب پاسخ حرکتی خودکار در حضور محرک‌های ناهم‌خوان (Eriksen & Eriksen, 1974).",
                "Prepotent motor inhibition and response-competition resolution (Eriksen & Eriksen, 1974)."
            ),
            instructions = listOf(
                BilingualText("صرفاً به جهت پیکان/نماد مرکزی پاسخ دهید و پیکان‌های کناری مزاحم را نادیده بگیرید.", "Respond strictly to the central target arrow while inhibiting flanking distractor arrows."),
                BilingualText("در آزمایش‌های توقف (No-Go قرمز)، از هرگونه لمس خودداری کنید.", "Withhold all responses on designated No-Go stop trials.")
            ),
            limitationSummary = BilingualText(
                "کاهش اثر هم‌خوانی بیانگر کارایی مهار در این پارادایم آزمایشگاهی است.",
                "Reduced congruence conflict cost reflects task-specific executive control."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 18,
            stimulusDurationMsAtLevel1 = 1600L,
            minStimulusDurationMs = 420L,
            referenceIds = listOf("REF_ERIKSEN_1974", "REF_HAUTUS_1995")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_TASK_SWITCHING,
            name = BilingualText("انعطاف‌پذیری شناختی (تعویض قاعده)", "Task-Set Rule Switching"),
            tagline = BilingualText("اندازه‌گیری دقیق هزینه تعویض قاعده (Switch Cost) و هزینه ترکیب", "Rapid parity/magnitude & shape/color rule switching chronometry"),
            cognitiveMechanism = BilingualText(
                "بازپیکربندی فعال مجموعه تکلیف و مهار قاعده مرحله پیشین (Monsell, 2003).",
                "Endogenous task-set reconfiguration measuring Switch Cost and Mixing Cost in milliseconds (Monsell, 2003)."
            ),
            instructions = listOf(
                BilingualText("در بالای هر محرک، قاعده فعال («زوج/فرد» یا «بزرگ‌تر/کوچک‌تر از ۵») اعلام می‌شود.", "Read the active rule cue ('PARITY: Even/Odd' vs 'MAGNITUDE: >5 / <5') on every trial."),
                BilingualText("هنگام تغییر قاعده نسبت به گام قبل، بدون خطا و با کمترین تاخیر پاسخ دهید.", "Adapt immediately when rules switch to minimize millisecond Switch Cost.")
            ),
            limitationSummary = BilingualText(
                "کاهش هزینه تعویض ویژه قواعد تمرین‌شده است.",
                "Switch-cost reductions primarily reflect faster cue-rule retrieval within practiced rule sets."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 18,
            stimulusDurationMsAtLevel1 = 2200L,
            minStimulusDurationMs = 600L,
            referenceIds = listOf("REF_MONSELL_2003", "REF_SIMONS_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_SEQUENCE_SPAN,
            name = BilingualText("فراخنای توالی و دستکاری ذهنی", "Forward & Backward Sequence Span"),
            tagline = BilingualText("نگهداری و وارونه‌سازی رشته‌های رقمی-نمادی با تخمین ظرفیت K", "Serial recall and mental reversal quantifying Cowan's K capacity"),
            cognitiveMechanism = BilingualText(
                "نگهداری ترتیبی و دستکاری فعال عناصر در حافظه کاری (Cowan, 2001؛ Harrison et al., 2013).",
                "Active maintenance and mental reordering of symbolic sequences in working memory."
            ),
            instructions = listOf(
                BilingualText("رشته نمادها یا ارقام به صورت متوالی نمایش داده می‌شود.", "Observe the sequential presentation of digits and abstract symbols."),
                BilingualText("بسته به نشانگر مرحله، رشته را به صورت «مستقیم» یا «معکوس» وارد کنید.", "Recall the sequence either Forward or strictly Reversed as prompted.")
            ),
            limitationSummary = BilingualText(
                "راهبردهای قطعه‌بندی (Chunking) فراخنای تکلیف را بدون تغییر ظرفیت زیستی پایه افزایش می‌دهند.",
                "Chunking strategies legitimately elevate task span without altering biological cortex limits."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 10,
            stimulusDurationMsAtLevel1 = 900L,
            minStimulusDurationMs = 300L,
            referenceIds = listOf("REF_COWAN_2001", "REF_HARRISON_2013", "REF_MELBY_2013")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_DEDUCTIVE_RELATIONAL,
            name = BilingualText("استدلال قیاسی و رابطه‌ای", "Deductive & Relational Reasoning"),
            tagline = BilingualText("استنتاج متعدی چندمقدمه‌ای و ارزیابی اعتبار منطقی گزاره‌ها", "Multi-premise transitive inference and syllogistic validity verification"),
            cognitiveMechanism = BilingualText(
                "نگاشت روابط چندگانه در فضای کاری رابطه‌ای و آزمون سازگاری منطقی.",
                "Relational integration across ordered premises under executive working-memory load."
            ),
            instructions = listOf(
                BilingualText("مقدمه‌های رابطه‌ای (مانند A > B و C > A) را به دقت تحلیل کنید.", "Integrate the relational premises carefully in working memory."),
                BilingualText("مشخص کنید آیا نتیجه پیشنهادی به طور منطقی و قطعی صادق است یا کاذب.", "Determine whether the candidate conclusion follows necessarily from the premises.")
            ),
            limitationSummary = BilingualText(
                "بهبود سرعت قیاس، مهارت تحلیلی ساختاری است و معادل افزایش هوش عمومی نیست.",
                "Enhances structured syllogistic verification fluency without claiming g-factor elevation."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 6000L,
            minStimulusDurationMs = 2200L,
            referenceIds = listOf("REF_BALL_2002", "REF_SALA_2019")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_FLUID_PATTERN,
            name = BilingualText("استدلال الگوی سیال (کشف قاعده)", "Fluid Rule-Induction Sequences"),
            tagline = BilingualText("کشف هم‌زمان قواعد پیشروی چندپارامتری در دنباله‌های انتزاعی", "Multi-attribute progression rule induction across abstract series"),
            cognitiveMechanism = BilingualText(
                "انتزاع قواعد پنهان تغییرات گام‌به‌گام و اعمال آن برای پیش‌بینی عنصر بعدی.",
                "Inductive hypothesis generation and verification across compound progressions."
            ),
            instructions = listOf(
                BilingualText("قانون حاکم بر تغییرات دنباله را کشف کنید (تفاضل متغیر، تناوب، یا ترکیب دو الگو).", "Identify the generative rule governing the sequence progression."),
                BilingualText("عنصری که دنباله را بدون نقض قاعده تکمیل می‌کند انتخاب نمایید.", "Select the unique element that satisfies the induced transformation rule.")
            ),
            limitationSummary = BilingualText(
                "تمرین روی دنباله‌ها باعث آشنایی با الگوهای رایج می‌شود و نباید به عنوان تست بهره هوشی تفسیر گردد (Shipstead et al., 2012).",
                "Practice builds rule-taxonomy familiarity and must never be interpreted as an IQ score (Shipstead et al., 2012)."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 5500L,
            minStimulusDurationMs = 2000L,
            referenceIds = listOf("REF_SHIPSTEAD_2012", "REF_SALA_2019")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_MENTAL_ARITHMETIC,
            name = BilingualText("محاسبه ذهنی عملیاتی زنجیره‌ای", "Chained Operational Working Memory"),
            tagline = BilingualText("نگهداری حاصل میانی و اجرای عملیات چندمرحله‌ای تحت محدودیت زمانی", "Multi-step chained arithmetic holding intermediate operands in WM"),
            cognitiveMechanism = BilingualText(
                "دستکاری هم‌زمان عملوندهای عددی و نگهداری نتایج میانی در حلقه واج‌شناختی/اجرایی.",
                "Concurrent numerical manipulation and intermediate state maintenance in operational WM."
            ),
            instructions = listOf(
                BilingualText("زنجیره عملیات را گام‌به‌گام در ذهن حساب و حاصل نهایی را نگه‌داری کنید.", "Compute each chained arithmetic transformation mentally while retaining the running value."),
                BilingualText("پاسخ دقیق نهایی را از میان گزینه‌های نزدیک به هم انتخاب کنید.", "Select the exact terminal value from close foil alternatives.")
            ),
            limitationSummary = BilingualText(
                "نشان‌دهنده روانی محاسبه ذهنی و حافظه کاری عددی است.",
                "Measures practiced numerical working-memory fluency and mental calculation speed."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 14,
            stimulusDurationMsAtLevel1 = 4500L,
            minStimulusDurationMs = 1500L,
            referenceIds = listOf("REF_MELBY_2013", "REF_COWAN_2001")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_SUSTAINED_DIVIDED,
            name = BilingualText("توجه پایدار و تقسیم‌شده دوگانه", "Dual-Task Sustained Vigilance"),
            tagline = BilingualText("پایش هم‌زمان رویدادهای نادر هدف در دو کانال شناختی مجزا", "Simultaneous rare-target vigilance and secondary parity monitoring"),
            cognitiveMechanism = BilingualText(
                "حفظ هوشیاری پایدار قشری و تخصیص منابع توجه بین دو جریان محرک ناهم‌زمان.",
                "Sustained tonic alertness and divided attentional resource allocation across dual streams."
            ),
            instructions = listOf(
                BilingualText("هر دو کانال (نماد هندسی بالا و مقدار عددی پایین) را به طور پیوسته پایش کنید.", "Monitor both the upper geometric channel and lower numeric channel continuously."),
                BilingualText("فقط هنگام رخداد هم‌زمان شرط هدف، کلید تشخیص را فشار دهید و از هشدار کاذب بپرهیزید.", "Respond strictly on critical dual-target conjunctions while suppressing false alarms.")
            ),
            limitationSummary = BilingualText(
                "شاخص d' گوش‌به‌زنگی تحت تاثیر خستگی و ساعت شبانه‌روزی است که در موتور تطبیقی لحاظ می‌شود.",
                "Vigilance d' fluctuates naturally with sleep debt and circadian phase, tracked by the Adaptive Engine."
            ),
            targetAccuracyThreshold = 0.794,
            defaultTrialCount = 18,
            stimulusDurationMsAtLevel1 = 1800L,
            minStimulusDurationMs = 480L,
            referenceIds = listOf("REF_HAUTUS_1995", "REF_SIMONS_2016")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_FORWARD_SPAN,
            name = BilingualText("فراخنای عددی رو به جلو", "Verbal Forward Span"),
            tagline = BilingualText("چند آیتم را می‌توانی دست‌نخورده نگه داری؟", "How many items survive untouched?"),
            cognitiveMechanism = BilingualText(
                "ذخیرهٔ واجی کوتاه‌مدت: دنباله بدون بازآرایی، فقط در همان ترتیبی که آمد تکرار می‌شود.",
                "Phonological short-term store: the sequence is reproduced in arrival order, with no manipulation."
            ),
            instructions = listOf(
                    BilingualText("حروف یکی‌یکی ظاهر و ناپدید می‌شوند.", "Letters appear one at a time."),
                    BilingualText("وقتی نشانگر سبز شد، همان ترتیب را بزن.", "When the prompt turns green, tap them in the same order."),
                    BilingualText("خطا یعنی یک سطح فراخنا تمام شده است.", "One error ends that span level."),
            ),
            limitationSummary = BilingualText(
                "فراخنا یک سطح است، نه درصد؛ تفاوت یک آیتم در محدودهٔ خطای ابزار است.",
                "A span is an ordinal level, not a percentage; one item of difference is inside the instrument's error."
            ),
            targetAccuracyThreshold = 0.6,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 900L,
            minStimulusDurationMs = 500L,
            referenceIds = listOf("Miller, G. A. (1956). Psychological Review, 63(2), 81-97.", "Wechsler, D. (2008). WAIS-IV. Pearson.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_BACKWARD_SPAN,
            name = BilingualText("فراخنای عددی معکوس", "Verbal Backward Span"),
            tagline = BilingualText("نگه‌داشتن کافی نیست؛ باید بچرخانی.", "Holding is not enough; it has to be turned around."),
            cognitiveMechanism = BilingualText(
                "حافظهٔ کاری اجرایی: همان ذخیره، اما با بازآرایی معکوس که توجه اجرایی می‌خواهد.",
                "Executive working memory: the same store, plus a reversal that demands executive attention."
            ),
            instructions = listOf(
                    BilingualText("دنباله را ببین.", "Watch the sequence."),
                    BilingualText("از آخر به اول بزن.", "Tap it backwards."),
                    BilingualText("تأخیر طولانی امتیاز اضافه نمی‌دهد؛ فقط ترتیب درست مهم است.", "A long pause earns nothing; only the order counts."),
            ),
            limitationSummary = BilingualText(
                "فراخنای معکوس نسخهٔ سخت‌ترِ رو به جلو نیست؛ سازهٔ دیگری است و با آن جمع نمی‌شود.",
                "Backward span is a different construct, not a harder forward span, and is never pooled with it."
            ),
            targetAccuracyThreshold = 0.55,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 900L,
            minStimulusDurationMs = 500L,
            referenceIds = listOf("Baddeley, A. D. (2012). Annual Review of Psychology, 63, 1-29.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_PAIRED_ASSOCIATES,
            name = BilingualText("یادگیری جفت‌های همراه", "Paired Associates"),
            tagline = BilingualText("دو واژه که به هم بسته می‌شوند، یک واحد می‌شوند.", "Two words that get bound become one unit."),
            cognitiveMechanism = BilingualText(
                "پیوند تداعی‌گر: کدگذاری جفت به‌عنوان یک واحد، سپس بازیابی با نشانه‌ای که فقط نیمهٔ اول را می‌دهد.",
                "Associative binding: encode the pair as a unit, then retrieve from a cue that supplies only the first half."
            ),
            instructions = listOf(
                    BilingualText("هر جفت را با هم بخوان و یک تصویر بساز.", "Read each pair together and build one image."),
                    BilingualText("بعد فقط واژهٔ اول می‌آید؛ جفتش را بگو.", "Later only the first word returns; produce its partner."),
                    BilingualText("جفت‌ها بین بلوک‌ها عوض می‌شوند.", "Pairs change between blocks."),
            ),
            limitationSummary = BilingualText(
                "نمرهٔ جفت‌ها نسبت است، نه جمع؛ طول فهرست در نمره ضرب نمی‌شود.",
                "Scored as a proportion, not a sum: list length is never multiplied into the score."
            ),
            targetAccuracyThreshold = 0.6,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 2200L,
            minStimulusDurationMs = 1200L,
            referenceIds = listOf("Nairne, J. S. (2002). Memory, 10(5-6), 389-395.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_DELAYED_RECALL,
            name = BilingualText("یادآوری آزاد تأخیری", "Delayed Free Recall"),
            tagline = BilingualText("آنچه بعد از تأخیر می‌ماند، آنچه یاد گرفته‌ای است.", "What survives the delay is what was learned."),
            cognitiveMechanism = BilingualText(
                "بازیابی اپیزودیک: فهرست کدگذاری می‌شود و پس از فاصله، بدون نشانه بازتولید می‌شود؛ منحنی موقعیت سریالی خوانده می‌شود.",
                "Episodic retrieval: the list is encoded, then reproduced without cues after an interval; the serial-position curve is read."
            ),
            instructions = listOf(
                    BilingualText("فهرست را بخوان.", "Read the list."),
                    BilingualText("در طول تأخیر، کار دیگری انجام بده.", "Do the filler task during the delay."),
                    BilingualText("بعد هر واژه‌ای که یادت هست بنویس؛ واژهٔ تازه هم اگر آمد بنویس.", "Then write every word you can still reach, intrusions included."),
            ),
            limitationSummary = BilingualText(
                "تأخیر کوتاه یادآوری را بالا می‌برد؛ نمره فقط بین جلسه‌های با تأخیر یکسان مقایسه‌شدنی است.",
                "A short delay inflates recall; the score is comparable only with sessions of the same delay."
            ),
            targetAccuracyThreshold = 0.35,
            defaultTrialCount = 4,
            stimulusDurationMsAtLevel1 = 4000L,
            minStimulusDurationMs = 2500L,
            referenceIds = listOf("Murdock, B. B. (1962). Journal of Experimental Psychology, 64(5), 482-488.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_PROSPECTIVE,
            name = BilingualText("حافظهٔ آینده‌نگر", "Prospective Memory"),
            tagline = BilingualText("قصدی که در میان کار دیگر زنده می‌ماند.", "An intention that stays alive inside another task."),
            cognitiveMechanism = BilingualText(
                "حافظهٔ آینده‌نگر وابسته به رویداد: قصد در حافظهٔ کاری نگه داشته می‌شود و با نشانهٔ از پیش تعیین‌شده فعال می‌شود.",
                "Event-based prospective memory: an intention is carried in working memory and released by a pre-specified cue."
            ),
            instructions = listOf(
                    BilingualText("یک قاعدهٔ ساده را در ذهن نگه دار.", "Hold one simple rule in mind."),
                    BilingualText("کار اصلی را انجام بده.", "Keep doing the main task."),
                    BilingualText("هر وقت نشانه آمد، فوراً دکمهٔ نشانه را بزن — نه زودتر.", "When the cue fires, tap the marker at once — never before."),
            ),
            limitationSummary = BilingualText(
                "ضربهٔ بدون هشدار کاذب ارزش دارد؛ اگر همه‌جا بزنی، نمره کالیبره نیست.",
                "A hit counts only with few false alarms; pressing everywhere is not calibration."
            ),
            targetAccuracyThreshold = 0.7,
            defaultTrialCount = 3,
            stimulusDurationMsAtLevel1 = 1200L,
            minStimulusDurationMs = 900L,
            referenceIds = listOf("Einstein, G. O., & McDaniel, M. A. (1990). JEP: LMC, 16(4), 717-726.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_SEQUENCE_LEARNING,
            name = BilingualText("یادگیری پنهان توالی", "Implicit Sequence Learning"),
            tagline = BilingualText("دستت چیزی را یاد می‌گیرد که نمی‌توانی بگویی.", "Your hands learn what you cannot report."),
            cognitiveMechanism = BilingualText(
                "یادگیری نهفتهٔ توالی (SRT): زمان واکنش در بلوک‌های ساختاریافته با بلوک‌های تصادفی مقایسه می‌شود.",
                "Implicit sequence learning (SRT): reaction time in structured blocks is compared with random blocks."
            ),
            instructions = listOf(
                    BilingualText("فقط سریع به خانهٔ روشن واکنش بده.", "Just react fast to the lit cell."),
                    BilingualText("هیچ الگویی را حفظ نکن؛ تلاش برای کشف قاعده، یادگیری نهفته را کم می‌کند.", "Do not try to memorise a pattern; searching for the rule suppresses implicit learning."),
                    BilingualText("بین بلوک‌ها استراحت کوتاه هست.", "Short rests separate the blocks."),
            ),
            limitationSummary = BilingualText(
                "این شاخص درصد نیست: آیتمی وجود ندارد که درست یا غلط باشد، فقط اختلاف زمان واکنش است.",
                "This index is not a percentage: there is no item to be right about, only a reaction-time difference."
            ),
            targetAccuracyThreshold = 0.5,
            defaultTrialCount = 8,
            stimulusDurationMsAtLevel1 = 1800L,
            minStimulusDurationMs = 1200L,
            referenceIds = listOf("Nissen, M. J., & Bullemer, P. (1987). Cognitive Psychology, 19(1), 1-32.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_PATTERN_MEMORY,
            name = BilingualText("حافظهٔ الگوی دیداری", "Pattern Memory"),
            tagline = BilingualText("شکل را ببین، نه خانه‌ها را.", "See the shape, not the cells."),
            cognitiveMechanism = BilingualText(
                "حافظهٔ دیداری-فضایی کوتاه‌مدت: الگوی روشن کدگذاری می‌شود و روی همان شبکه بازسازی می‌شود.",
                "Visuospatial short-term memory: the lit pattern is encoded and rebuilt on the same grid."
            ),
            instructions = listOf(
                    BilingualText("خانه‌های روشن را به خاطر بسپار.", "Memorise the lit cells."),
                    BilingualText("بعد شبکه خالی می‌شود.", "The grid empties."),
                    BilingualText("همان خانه‌ها را بزن و تأیید کن.", "Tap the same cells and confirm."),
            ),
            limitationSummary = BilingualText(
                "الگوی روی صفحهٔ کوچک با همان الگو روی تبلت یکی نیست؛ مقایسه فقط در یک اندازهٔ صفحه معتبر است.",
                "A pattern on a phone is not the same stimulus as on a tablet; compare across one screen size only."
            ),
            targetAccuracyThreshold = 0.6,
            defaultTrialCount = 8,
            stimulusDurationMsAtLevel1 = 2100L,
            minStimulusDurationMs = 900L,
            referenceIds = listOf("Baddeley, A. D. (2012). Annual Review of Psychology, 63, 1-29.")
        ),

        ExerciseProtocolSpec(
            exerciseId = ExerciseId.MEM_RUNNING_UPDATING,
            name = BilingualText("به‌روزرسانی پیوسته", "Running Memory Updating"),
            tagline = BilingualText("هر آیتم تازه، قدیمی‌ترین را بیرون می‌اندازد.", "Every new item pushes the oldest one out."),
            cognitiveMechanism = BilingualText(
                "حافظهٔ کاری با به‌روزرسانی: پنجرهٔ محدود باید پیوسته نگه داشته و بازنویسی شود.",
                "Working memory with updating: a fixed window is continuously maintained and rewritten."
            ),
            instructions = listOf(
                    BilingualText("واژه‌ها پشت سر هم می‌آیند.", "Words arrive one after another."),
                    BilingualText("فقط آخرین چند واژه را نگه دار.", "Keep only the last few."),
                    BilingualText("وقتی پرسیده شد، بگو در پنجره بود یا نه.", "When asked, say whether the probe was in the window."),
            ),
            limitationSummary = BilingualText(
                "این پروتکل نزدیک‌ترین نقطهٔ هم‌پوشانی با BRAIN است؛ گزارش اپ هرگز آن را با N-Back جمع نمی‌کند.",
                "This is the closest overlap with BRAIN; the report never pools it with N-Back."
            ),
            targetAccuracyThreshold = 0.65,
            defaultTrialCount = 10,
            stimulusDurationMsAtLevel1 = 1500L,
            minStimulusDurationMs = 1000L,
            referenceIds = listOf("Baddeley, A. D. (2012). Annual Review of Psychology, 63, 1-29.")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_CONJUNCTION_SEARCH,
            name = BilingualText("جستجوی پیوندی", "Conjunction Search"),
            tagline = BilingualText("هدف فقط با پیوند رنگ و زاویه پیدا می‌شود؛ نه با یک ویژگی", "The target exists only as a conjunction of colour and angle"),
            cognitiveMechanism = BilingualText(
                "نظریهٔ ادغام ویژگی: وقتی هدف هیچ ویژگی منحصربه‌فرد ندارد، جستجو ناگزیر سری می‌شود و شیب با اندازهٔ مجموعه رشد می‌کند (Treisman & Gelade, 1980).",
                "Feature-integration theory: when the target has no unique feature, search must be serial and its slope grows with set size (Treisman & Gelade, 1980)."
            ),
            instructions = listOf(
                BilingualText("هدف: شکلی با این رنگ و این زاویه، هر دو با هم.", "Target: the shape with this colour and this angle together."),
                BilingualText("هیچ نشانه‌ای برای هدف وجود ندارد؛ باید تک‌تک را دید.", "No cue marks the target; each item must be examined."),
                BilingualText("پاسخ سریع بدون دقت، نمره نمی‌گیرد.", "A fast response without accuracy earns nothing.")
            ),
            limitationSummary = BilingualText(
                "این پروتکل تنها شکلِ جستجو را می‌سنجد؛ انتقال به جستجوی واقعی در محیط آموزش داده نشده و ادعا نمی‌شود.",
                "This measures one form of search only; transfer to real-world visual search is not claimed."
            ),
            targetAccuracyThreshold = 0.78,
            defaultTrialCount = 24,
            stimulusDurationMsAtLevel1 = 6000L,
            minStimulusDurationMs = 2500L,
            referenceIds = listOf("REF_TREISMAN_1980", "REF_COWAN_2001")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_CONTRAST_THRESHOLD,
            name = BilingualText("آستانهٔ کنتراست", "Contrast Threshold"),
            tagline = BilingualText("پلکانی تا کم‌ترین کنتراستی که هنوز دیده می‌شود", "A staircase down to the weakest contrast that is still seen"),
            cognitiveMechanism = BilingualText(
                "حساسیت زودگذر قشر بینایی اولیه به کنتراست، با روش پلکانی و آستانهٔ ۷۹٪ (Levitt, 1971).",
                "Early visual contrast sensitivity, measured by a staircase converging on the 79% threshold (Levitt, 1971)."
            ),
            instructions = listOf(
                BilingualText("الگوی محو را با مرجع مقایسه کنید.", "Compare the faint pattern with the reference."),
                BilingualText("پاسخ «دیدم» یا «ندیدم» کافی است؛ حدس نزنید.", "Seen or not seen is enough; do not guess."),
                BilingualText("سختی پس از هر دو پاسخ درست بالا می‌رود.", "Difficulty rises after two correct answers in a row.")
            ),
            limitationSummary = BilingualText(
                "آستانهٔ کنتراست به روشنایی صفحه و فاصلهٔ چشم وابسته است؛ مقدار مطلق آن بین دستگاه‌ها مقایسه نمی‌شود، فقط روند درون‌فردی.",
                "Contrast threshold depends on screen brightness and viewing distance: absolute values do not compare across devices, only within-person change."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 30,
            stimulusDurationMsAtLevel1 = 900L,
            minStimulusDurationMs = 150L,
            referenceIds = listOf("REF_LEVITT_1971", "REF_BALL_2002")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.VISION_EXOGENOUS_CUE,
            name = BilingualText("نشانهٔ بیرونی", "Exogenous Cue"),
            tagline = BilingualText("نشانهٔ گذرا و خودکار؛ سود و هزینه‌اش اندازه‌گیری می‌شود", "A brief involuntary cue: its benefit and its cost are both measured"),
            cognitiveMechanism = BilingualText(
                "توجه برون‌زاد: نشانهٔ حاشیه‌ای با SOA کوتاه، توجه را خودکار جابه‌جا می‌کند؛ نشانهٔ نامعتبر هزینه دارد (Posner, 1980).",
                "Exogenous orienting: a peripheral cue at a short SOA shifts attention involuntarily, and an invalid cue carries a measurable cost (Posner, 1980)."
            ),
            instructions = listOf(
                BilingualText("نشانه فقط یک لحظه ظاهر می‌شود؛ به آن اعتماد کامل نکنید.", "The cue appears only briefly; do not trust it fully."),
                BilingualText("هدف را در هر سمتی که بود علامت بزنید.", "Mark the target wherever it actually appears."),
                BilingualText("سود نشانه = زمان نامعتبر − زمان معتبر.", "Cue benefit = invalid-cue RT − valid-cue RT.")
            ),
            limitationSummary = BilingualText(
                "سود نشانه به فاصلهٔ زمانی و مرکز نگاه وابسته است؛ یک جلسه فقط جهت اثر را نشان می‌دهد، نه اندازهٔ پایدار آن.",
                "Cue benefit depends on SOA and fixation; one session shows the direction of the effect, not a stable magnitude."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 24,
            stimulusDurationMsAtLevel1 = 1200L,
            minStimulusDurationMs = 400L,
            referenceIds = listOf("REF_POSNER_1980", "REF_MELBY_2013")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_PREDICTION_CLOZE,
            name = BilingualText("پیش‌بینی واژه", "Prediction Cloze"),
            tagline = BilingualText("واژهٔ حذف‌شده را از بافت حدس بزن؛ بافت، نه حافظه", "Fill the missing word from context: no recall, only prediction"),
            cognitiveMechanism = BilingualText(
                "بازخوانی پیش‌بینانه: مغز واژهٔ بعدی را پیش از دیدن آن فعال می‌کند؛ دقت پیش‌بینی شاخصی از خودکارشدگی خواندن است (Rayner, 2016).",
                "Predictive reading: the next word is activated before it is seen; prediction accuracy indexes reading automaticity (Rayner, 2016)."
            ),
            instructions = listOf(
                BilingualText("یک واژه در هر جمله حذف شده است.", "One word is missing from each sentence."),
                BilingualText("گزینه‌ای را انتخاب کنید که با بافت می‌خواند.", "Choose the option that fits the context."),
                BilingualText("سرعت خواندن سنجیده می‌شود، اما پاسخ سریع بدون دقت امتیاز ندارد.", "Reading speed is timed, but speed without accuracy earns nothing.")
            ),
            limitationSummary = BilingualText(
                "دقت پیش‌بینی به دانش واژگان وابسته است؛ سنجش خودکارشدگی خواندن است نه هوش کلامی، و مرز انتقال همین است.",
                "Prediction accuracy depends on vocabulary knowledge; it indexes reading automaticity, not verbal intelligence, and that boundary is the transfer limit."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 12,
            stimulusDurationMsAtLevel1 = 8000L,
            minStimulusDurationMs = 4000L,
            referenceIds = listOf("REF_RAYNER_2016", "REF_KINTSCH_1998")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_ARGUMENT_MAPPING,
            name = BilingualText("نقشهٔ استدلال", "Argument Mapping"),
            tagline = BilingualText("کدام جمله ادعاست و کدام شاهد؟ رابطه را مشخص کنید", "Which sentence claims, which supports? Name the relation"),
            cognitiveMechanism = BilingualText(
                "ساخت مدل موقعیتی: بازنمایی رابطهٔ ادعا–شاهد، جدا از یادآوری محتوا (Kintsch, 1998).",
                "Situation-model construction: representing claim–evidence relations separately from recalling content (Kintsch, 1998)."
            ),
            instructions = listOf(
                BilingualText("متن را بخوانید و ادعا و شاهدها را جدا کنید.", "Read the passage and separate the claim from its evidence."),
                BilingualText("برای هر جفت، رابطه را انتخاب کنید: پشتیبان، رقیب، یا بی‌ربط.", "For each pair, choose the relation: supporting, competing, or unrelated."),
                BilingualText("اشتباه رایج، یکی گرفتن تکرار با پشتیبانی است.", "The common error is confusing restatement with support.")
            ),
            limitationSummary = BilingualText(
                "این پروتکل استدلال صوری را نمی‌سنجد، فقط بازنمایی متن را؛ فردی با استدلال قوی و خواندن ضعیف پایین می‌آید.",
                "This measures text representation, not formal reasoning: a strong reasoner with weak reading scores low here."
            ),
            targetAccuracyThreshold = 0.72,
            defaultTrialCount = 10,
            stimulusDurationMsAtLevel1 = 20000L,
            minStimulusDurationMs = 12000L,
            referenceIds = listOf("REF_KINTSCH_1998", "REF_RAYNER_2016")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.READ_SPEED_COMPREHENSION,
            name = BilingualText("سرعت زیر سقف", "Speed Under a Cap"),
            tagline = BilingualText("سقف زمان خواندن؛ نرخ مؤثر = سرعت × درک", "A reading-time cap; effective rate = speed × comprehension"),
            cognitiveMechanism = BilingualText(
                "معاوضهٔ سرعت–درک با سقف زمانی: نرخ مؤثر، نه واژه بر دقیقهٔ خالی (Rayner et al., 2016).",
                "Speed–comprehension trade-off under a time cap: effective rate, not bare words per minute (Rayner et al., 2016)."
            ),
            instructions = listOf(
                BilingualText("متن با سقف زمانی نمایش داده می‌شود.", "The passage is shown with a time cap."),
                BilingualText("پس از پایان سقف، فقط به سؤال‌ها پاسخ دهید.", "When the cap ends, only the questions remain."),
                BilingualText("پریدن از متن برای رسیدن به سؤال، نرخ مؤثر را پایین می‌آورد.", "Skipping the text to reach the questions lowers the effective rate.")
            ),
            limitationSummary = BilingualText(
                "سقف زمانی مهارت خواندن را می‌سنجد، نه علاقه یا دانش زمینه‌ای؛ و برای خوانندهٔ کند اما دقیق، تنبیه‌کننده است — گزارش همین را می‌نویسد.",
                "The cap measures reading skill, not interest or background knowledge, and it penalises a slow but accurate reader — the report says so."
            ),
            targetAccuracyThreshold = 0.70,
            defaultTrialCount = 8,
            stimulusDurationMsAtLevel1 = 45000L,
            minStimulusDurationMs = 20000L,
            referenceIds = listOf("REF_RAYNER_2016", "REF_KINTSCH_1998")
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_NBACK_UPDATING,
            name = BilingualText("به‌روزرسانی زیر فریب", "Updating Under Lures"),
            tagline = BilingualText("n-back با آیتم‌های فریب که شبیه تطابق‌اند و نیستند", "An n-back whose lures look like matches and are not"),
            cognitiveMechanism = BilingualText(
                "به‌روزرسانی فعالِ محتوای حافظهٔ کاری، جدا از تشخیص سادهٔ تکرار: نیمی از آیتم‌های بحرانی فریب‌اند (Redick & Lindsey, 2013).",
                "Active updating of working-memory content rather than simple repetition detection: half of the critical trials are lures (Redick & Lindsey, 2013)."
            ),
            instructions = listOf(
                BilingualText("هر محرک را با n قدم قبل مقایسه کنید.", "Compare each stimulus with the one n steps back."),
                BilingualText("شباهت ظاهری تطابق نیست؛ فقط جایگاه و نماد دقیقاً یکی باشند.", "Looking similar is not a match: position and symbol must both be identical."),
                BilingualText("خطا در فریب‌ها جدا از خطای ساده شمرده می‌شود.", "Lure errors are counted apart from ordinary errors.")
            ),
            limitationSummary = BilingualText(
                "آزمون به ظرفیت حافظهٔ کاری حساس است و به هوش سیال تعمیم داده نمی‌شود؛ انتقال آموزش d≈0.2 و ناهمگون است.",
                "Sensitive to working-memory capacity, not transferable to fluid intelligence: training transfer averages d≈0.2 and is heterogeneous."
            ),
            targetAccuracyThreshold = 0.75,
            defaultTrialCount = 24,
            stimulusDurationMsAtLevel1 = 2600L,
            minStimulusDurationMs = 1200L,
            referenceIds = listOf(
                "Redick, T. S., & Lindsey, D. R. B. (2013). Psychological Bulletin, 139(6), 1322-1334.",
                "Roediger, H. L., & Karpicke, J. D. (2006). Psychological Science, 17(3), 249-255."
            )
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_RULE_SHIFTING,
            name = BilingualText("تغییر قاعده", "Rule Shifting"),
            tagline = BilingualText("همان محرک، قاعدهٔ تازه: هزینهٔ تغییر اندازه‌گیری می‌شود", "Same stimulus, new rule: the shift cost is the measurement"),
            cognitiveMechanism = BilingualText(
                "هزینهٔ تغییر وظیفه از تفاوت زمان واکنش در شرایط تغییر و تکرار به‌دست می‌آید (Monsell, 2003).",
                "Task-set reconfiguration cost measured as the reaction-time difference between shift and repeat trials (Monsell, 2003)."
            ),
            instructions = listOf(
                BilingualText("قاعدهٔ فعال بالای صفحه نوشته می‌شود.", "The active rule is shown above the stimulus."),
                BilingualText("اگر قاعده عوض شود، پاسخ را بر اساس قاعدهٔ تازه بدهید.", "When the rule changes, answer by the new one."),
                BilingualText("سرعت مهم است، اما دقت اولویت دارد.", "Speed matters, but accuracy is primary.")
            ),
            limitationSummary = BilingualText(
                "هزینهٔ تغییر در یک جلسه با خطای زیادی اندازه‌گیری می‌شود؛ گزارش آن را فقط وقتی می‌خواند که تعداد شرط‌های تغییر کافی باشد.",
                "Shift cost is noisy in a single session; the report reads it only when enough shift trials exist."
            ),
            targetAccuracyThreshold = 0.78,
            defaultTrialCount = 32,
            stimulusDurationMsAtLevel1 = 2400L,
            minStimulusDurationMs = 1100L,
            referenceIds = listOf(
                "Monsell, S. (2003). Task switching. Trends in Cognitive Sciences, 7(3), 134-140.",
                "Kiesel, A., et al. (2010). Psychological Bulletin, 136(5), 849-874."
            )
        ),
        ExerciseProtocolSpec(
            exerciseId = ExerciseId.BRAIN_VIGILANCE_SUSTAINED,
            name = BilingualText("نگهداشت توجه", "Sustained Vigilance"),
            tagline = BilingualText("بلوک طولانی با هدف‌های نادر: افت توجه دیده می‌شود", "A long block with rare targets: the vigilance decrement is visible"),
            cognitiveMechanism = BilingualText(
                "توجه پایدار در تکلیف پاسخ‌نوگو با هدف‌های نادر؛ افت عملکرد در نیمهٔ دوم بلوک، شاخص اصلی است (Robertson et al., 1997).",
                "Sustained attention in a go/no-go task with rare targets; the drop in the second half of the block is the index (Robertson et al., 1997)."
            ),
            instructions = listOf(
                BilingualText("محرک‌ها پشت سر هم می‌آیند و بیشترشان پاسخ دارند.", "Stimuli arrive continuously and most require a response."),
                BilingualText("فقط وقتی هدف نادر آمد، پاسخ را نگه دارید.", "Withhold only when the rare target appears."),
                BilingualText("دقت نیمهٔ اول و دوم جدا گزارش می‌شود.", "First-half and second-half accuracy are reported separately.")
            ),
            limitationSummary = BilingualText(
                "افت توجه می‌تواند از خستگی جسمی یا خواب ناکافی بیاید و آزمون علت آن را تعیین نمی‌کند.",
                "A decrement can come from physical fatigue or short sleep; the test does not identify the cause."
            ),
            targetAccuracyThreshold = 0.80,
            defaultTrialCount = 40,
            stimulusDurationMsAtLevel1 = 2000L,
            minStimulusDurationMs = 900L,
            referenceIds = listOf(
                "Robertson, I. H., Manly, T., Andrade, J., Baddeley, B. T., & Yiend, J. (1997). Neuropsychologia, 35(6), 747-758.",
                "Eriksen, B. A., & Eriksen, C. W. (1974). Perception & Psychophysics, 16(1), 143-149."
            )
        )
    )

    /**
     * Outcome-specific evidence register mapping every single one of the 48 exercises to
     * peer-reviewed evidence tiers (E1–E4) and explicit transfer-scope boundaries.
     */
    val outcomeEvidenceRecords: List<OutcomeEvidenceSpec> = exerciseProtocols.flatMap { spec ->
        listOf(
            OutcomeEvidenceSpec(
                recordId = "EV_${spec.exerciseId.name}_TASK",
                exerciseId = spec.exerciseId,
                outcomeMetricName = spec.exerciseId.primaryMetricLabel,
                evidenceTier = spec.exerciseId.defaultEvidenceTier,
                transferScope = TransferScope.TASK_SPECIFIC_MASTERY,
                referenceIds = spec.referenceIds,
                honestLimitationNote = spec.limitationSummary
            ),
            OutcomeEvidenceSpec(
                recordId = "EV_${spec.exerciseId.name}_FAR_GUARD",
                exerciseId = spec.exerciseId,
                outcomeMetricName = BilingualText(
                    "عدم ادعای افزایش هوش عمومی (عامل g)",
                    "General Intelligence (g-factor) Non-Claim Boundary"
                ),
                evidenceTier = EvidenceTier.E1,
                transferScope = TransferScope.FAR_TRANSFER_UNSUPPORTED,
                referenceIds = listOf("REF_SIMONS_2016", "REF_SALA_2019"),
                honestLimitationNote = BilingualText(
                    "فراتحلیل‌های درجه اول نشان می‌دهند بهبود در این تکلیف به معنای افزایش هوش عمومی یا درمان بالینی نیست.",
                    "Tier-E1 meta-analyses confirm trained-task improvements do not constitute general IQ augmentation or medical therapy."
                )
            )
        )
    }

    /**
     * Rich, royalty-free original Bilingual Reading Corpus (5 English + 5 Persian passages = 10 passages,
     * 30 structured comprehension questions across MAIN_IDEA, INFERENCE, and DETAIL_VERIFICATION).
     */
    val readingCorpus: List<ReadingCorpusPassageSpec> = listOf(
        ReadingCorpusPassageSpec(
            passageId = "READ_EN_01",
            language = AppLanguage.EN,
            title = "Oculomotor Dynamics and the Speed-Comprehension Equilibrium",
            category = BilingualText("علوم اعصاب شناختی", "Cognitive Neuroscience"),
            difficultyBand = 1,
            bodyText = """
                Human reading is not a continuous sweep of the eyes across a page, but a tightly choreographed alternation between rapid ballistic jumps called saccades and brief stationary pauses known as fixations. During an average fixation lasting roughly two hundred to two hundred fifty milliseconds, high-acuity foveal photoreceptors resolve only four to five letters with crystal clarity, while parafoveal vision previews word length and coarse letter shapes ahead. Approximately ten to fifteen percent of all eye movements during careful reading are regressions—deliberate backward saccades that resolve syntactic ambiguity or integrate dense conceptual clauses. Empirical syntheses demonstrate that oculomotor execution consumes scarcely ten percent of total reading time; the remaining ninety percent belongs to lexical access, syntactic parsing, and discourse integration. Consequently, eliminating regressions entirely can accelerate superficial word scanning while severely eroding deep comprehension whenever complex prose demands reanalysis.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("saccades", "fixations", "foveal", "regressions", "comprehension"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_01_1",
                    passageId = "READ_EN_01",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "What governs the primary bottleneck in meaningful human reading according to the passage?",
                    options = listOf(
                        "Lexical, syntactic, and discourse processing rather than raw eye-movement mechanics",
                        "Physical fatigue of the extraocular muscles during forward saccades",
                        "Complete inability of parafoveal vision to detect upcoming word boundaries",
                        "Slow pupillary dilation across contrasting page backgrounds"
                    ),
                    correctOptionIndex = 0,
                    explanation = "Eye movements account for roughly 10% of reading time; 90% is cognitive lexical-semantic processing."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_01_2",
                    passageId = "READ_EN_01",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "Roughly what proportion of eye movements during careful reading are backward regressions?",
                    options = listOf(
                        "1% to 2%",
                        "45% to 50%",
                        "10% to 15%",
                        "75% to 80%"
                    ),
                    correctOptionIndex = 2,
                    explanation = "The passage explicitly states 10% to 15% of eye movements are regressions."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_01_3",
                    passageId = "READ_EN_01",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "Why do systems that completely forbid backward re-reading risk lowering comprehension on dense text?",
                    options = listOf(
                        "Because foveal vision shuts down above two hundred words per minute",
                        "Because readers lose the mechanism to resolve syntactic ambiguity when reanalysis is needed",
                        "Because regressions are the only moment when letters enter the retina",
                        "Because parafoveal vision only operates backward"
                    ),
                    correctOptionIndex = 1,
                    explanation = "Regressions serve to resolve syntactic ambiguity and integrate dense clauses."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_EN_02",
            language = AppLanguage.EN,
            title = "Signal Detection Theory: Separating Sensitivity from Criterion Bias",
            category = BilingualText("روان‌فیزیک ریاضی", "Mathematical Psychophysics"),
            difficultyBand = 2,
            bodyText = """
                Raw percentage accuracy is a deceptively fragile metric in perceptual science because two observers with identical sensory acuity can produce dramatically different hit rates simply by shifting their willingness to say yes. Signal Detection Theory resolves this confound by partitioning decision behavior into two orthogonal quantities: sensitivity, denoted d-prime, and response criterion bias. Sensitivity measures the standardized separation between internal neural noise distributions and signal-plus-noise distributions, remaining invariant when an observer adopts either a conservative or liberal response strategy. By contrast, a liberal observer achieves a high hit rate only at the cost of elevated false alarms, whereas an overly cautious observer avoids false alarms while accumulating missed targets. In finite psychometric sessions where extreme hit rates of zero or one hundred percent would otherwise drive normal quantiles toward infinity, log-linear smoothing adds half a count to outcomes to preserve unbiased estimation.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("sensitivity", "criterion", "noise", "false alarms", "log-linear"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_02_1",
                    passageId = "READ_EN_02",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "Why does Signal Detection Theory outperform raw hit percentage in perceptual measurement?",
                    options = listOf(
                        "It eliminates the need to include noise-only trials during testing",
                        "It replaces reaction time measurement with verbal confidence ratings",
                        "It guarantees zero false alarms across all participants",
                        "It decouples true sensory sensitivity from an observer's strategic response bias"
                    ),
                    correctOptionIndex = 3,
                    explanation = "SDT separates d' (sensory discriminability) from decision criterion bias."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_02_2",
                    passageId = "READ_EN_02",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "If an observer becomes far more willing to press 'Target Present' without improving sensory acuity, what happens?",
                    options = listOf(
                        "Hits increase while false alarms drop to zero",
                        "Sensitivity doubles while response criterion stays neutral",
                        "Both hits and false alarms rise while underlying sensitivity remains essentially unchanged",
                        "Both misses and false alarms increase simultaneously"
                    ),
                    correctOptionIndex = 2,
                    explanation = "Shifting to a liberal criterion raises both hits and false alarms without altering d'."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_02_3",
                    passageId = "READ_EN_02",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "What mathematical purpose does log-linear smoothing serve in finite sessions?",
                    options = listOf(
                        "Converting reaction times from milliseconds into nanoseconds",
                        "Sorting trials chronologically by circadian phase",
                        "Removing all false alarms from the raw event ledger",
                        "Preventing 0% or 100% proportions from driving normal z-scores to infinity"
                    ),
                    correctOptionIndex = 3,
                    explanation = "Hautus log-linear adjustment adds 0.5/(N+1) so extreme proportions remain finite."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_EN_03",
            language = AppLanguage.EN,
            title = "Hierarchical Motor Control in Skilled Keystroke Execution",
            category = BilingualText("کنترل حرکتی و ارگونومی", "Motor Control & Ergonomics"),
            difficultyBand = 2,
            bodyText = """
                Cognitive models of skilled typewriting describe execution as a cooperative hierarchy governed by two nested control loops. The outer loop operates at the linguistic level: it comprehends source text, selects lexical items, and passes whole words one at a time to the motor system. The inner loop operates largely beneath conscious awareness, translating each word into an ordered cascade of finger trajectories, overlapping keypress preparations, and millisecond inter-keystroke intervals. Large-scale chronometric studies of over one hundred million keystrokes reveal that fast, accurate typists prepare upcoming keys while the preceding key is still depressed—a phenomenon termed rollover typing—and exhibit markedly faster transitions when consecutive letters alternate between left and right hands rather than repeating the same finger. Disrupting visual echo rarely halts the inner loop unless the typist lacks stable proprioceptive finger-to-key mappings.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("outer loop", "inner loop", "rollover", "alternation", "proprioceptive"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_03_1",
                    passageId = "READ_EN_03",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "How do the outer and inner control loops divide labor during skilled typing?",
                    options = listOf(
                        "The outer loop selects words while the inner loop sequences keystrokes and finger trajectories",
                        "The outer loop moves the left hand while the inner loop moves the right hand",
                        "Both loops consciously spell out every individual letter aloud",
                        "The inner loop parses grammar while the outer loop measures keycap pressure"
                    ),
                    correctOptionIndex = 0,
                    explanation = "Hierarchical control assigns word selection to the outer loop and keystroke sequencing to the inner loop."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_03_2",
                    passageId = "READ_EN_03",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "What is 'rollover typing' as described in keystroke telemetry research?",
                    options = listOf(
                        "Rotating wrists ninety degrees between consecutive sentences",
                        "Initiating the next key press before the previous key has been fully released",
                        "Deleting an entire word whenever a single typo occurs",
                        "Repeating the same letter with alternating thumbs"
                    ),
                    correctOptionIndex = 1,
                    explanation = "Rollover occurs when upcoming key depression overlaps with prior key release."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_03_3",
                    passageId = "READ_EN_03",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "Which character transition would typically produce the slowest inter-keystroke interval?",
                    options = listOf(
                        "Two keys struck in alternation by index fingers of opposite hands",
                        "A word boundary followed by an alternating-hand vowel",
                        "Any transition involving rollover preparation",
                        "Two distinct keys struck sequentially by the exact same finger"
                    ),
                    correctOptionIndex = 3,
                    explanation = "Same-finger sequential transitions preclude parallel bimanual preparation and incur the highest latency."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_EN_04",
            language = AppLanguage.EN,
            title = "Plasticity Specificity and the Architecture of Cognitive Transfer",
            category = BilingualText("روش‌شناسی علم شناخت", "Cognitive Methodology"),
            difficultyBand = 3,
            bodyText = """
                When repeated practice elevates performance on a demanding mental task, distinguishing genuine capacity expansion from task-specific procedural optimization requires rigorous experimental design. Improvement on the practiced exercise itself reflects direct plasticity in encoding stimulus regularities, refining motor response mappings, and discovering efficient chunking heuristics. Near transfer occurs only when an untrained assessment shares core computational bottlenecks with the practiced regimen, such as updating serial order under interference. Far transfer—generalization across dissimilar domains such as leaping from spatial grid practice to verbal reasoning or general fluid intelligence—consistently approaches zero in meta-analyses once active placebo control groups equalize participant expectation and engagement. Honest psychometric instrumentation therefore separates practice seeds from standardized assessment seeds and reports task mastery without inflating claims into universal intelligence enhancement.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("plasticity", "near transfer", "far transfer", "placebo", "chunking"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_04_1",
                    passageId = "READ_EN_04",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "What overarching principle governs cognitive transfer in controlled research?",
                    options = listOf(
                        "Practicing any single puzzle automatically elevates every unrelated cognitive faculty",
                        "Transfer scales with shared computational mechanisms and vanishes for distant general intelligence claims",
                        "Passive no-contact control groups are superior to active control groups",
                        "Memorizing stimulus sequences proves fluid intelligence growth"
                    ),
                    correctOptionIndex = 1,
                    explanation = "Transfer depends on overlapping cognitive mechanisms; broad far transfer shrinks to near zero under active controls."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_04_2",
                    passageId = "READ_EN_04",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "Why are active control groups essential in cognitive intervention trials?",
                    options = listOf(
                        "They double the sample size without collecting baseline measurements",
                        "They ensure control participants never touch a computer screen",
                        "They match participant engagement and expectation to rule out placebo inflation",
                        "They replace statistical meta-analysis with anecdotal self-reports"
                    ),
                    correctOptionIndex = 2,
                    explanation = "Active placebo controls isolate genuine training effects from expectancy and engagement artifacts."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_04_3",
                    passageId = "READ_EN_04",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "Why must standardized assessments use stimulus seeds isolated from daily training sessions?",
                    options = listOf(
                        "To prevent item-specific memorization from masquerading as underlying ability change",
                        "To reduce database disk consumption on mobile devices",
                        "To make standardized assessments dramatically easier than practice",
                        "To disable reaction time measurement during baseline testing"
                    ),
                    correctOptionIndex = 0,
                    explanation = "Isolated stimulus seeds prevent specific sequence memorization from confounding assessment scores."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_EN_05",
            language = AppLanguage.EN,
            title = "Retrieval Practice and the Consolidation of Long-Term Memory",
            category = BilingualText("علوم یادگیری و حافظه", "Memory & Learning Science"),
            difficultyBand = 2,
            bodyText = """
                Learners routinely mistake perceptual fluency during repeated rereading for durable memory encoding. When a passage lies open in view, familiar phrasing creates an illusion of mastery even though the neural pathways required for autonomous reconstruction remain fragile. Landmark experiments on the testing effect demonstrate that replacing passive review sessions with effortful retrieval tests—even without immediate corrective feedback—dramatically slows forgetting over multi-day retention intervals. Whereas massed restudying often yields slightly higher scores five minutes after exposure, active recall reconsolidates semantic networks and strengthens retrieval cues, outperforming restudying by wide margins one week later. Spacing retrieval episodes across separate days further amplifies durability because partial forgetting forces deeper reconstructive effort upon each subsequent encounter.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("fluency", "retrieval", "testing effect", "forgetting", "spacing"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_05_1",
                    passageId = "READ_EN_05",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "What central phenomenon defines the 'testing effect' in memory research?",
                    options = listOf(
                        "Active retrieval strengthens long-term retention far more effectively than passive rereading",
                        "Rereading a text ten times in a row eliminates forgetting permanently",
                        "Tests only measure existing knowledge and never alter memory traces",
                        "Immediate five-minute recall always predicts one-month retention perfectly"
                    ),
                    correctOptionIndex = 0,
                    explanation = "Effortful retrieval reconsolidates memory traces and slows long-term forgetting."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_05_2",
                    passageId = "READ_EN_05",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "When can massed passive restudying briefly appear superior to retrieval practice?",
                    options = listOf(
                        "One full month after initial exposure",
                        "Whenever passages contain technical vocabulary",
                        "On an immediate test administered roughly five minutes after study",
                        "During spaced multi-week retention checks"
                    ),
                    correctOptionIndex = 2,
                    explanation = "Massed restudying can slightly edge recall after 5 minutes, before reversing sharply at delayed intervals."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_EN_05_3",
                    passageId = "READ_EN_05",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "Why do learners frequently prefer rereading despite its inferior long-term durability?",
                    options = listOf(
                        "Active recall physically prevents semantic networks from forming",
                        "Processing fluency of visible text creates a misleading subjective illusion of mastery",
                        "Spaced retrieval requires zero cognitive effort",
                        "Rereading completely suppresses foveal fixation"
                    ),
                    correctOptionIndex = 1,
                    explanation = "Perceptual familiarity while viewing open text is misattributed as durable recall strength."
                )
            )
        ),

        // ==================== PERSIAN (FA) CORPUS (5) ====================
        ReadingCorpusPassageSpec(
            passageId = "READ_FA_01",
            language = AppLanguage.FA,
            title = "پویایی حرکت چشم و تعادل میان سرعت و درک عمیق متن",
            category = BilingualText("علوم اعصاب شناختی", "Cognitive Neuroscience"),
            difficultyBand = 1,
            bodyText = """
                فرآیند خواندن در انسان یک حرکت پیوسته و یکنواخت چشم روی سطرها نیست، بلکه تناوبی دقیق میان پرش‌های سریع موسوم به ساکاد و توقف‌های کوتاه دویست تا دویست‌وپنجاه میلی‌ثانیه‌ای به نام تثبیت است. در هر تثبیت، ناحیه تیزبین لکه زرد تنها چهار تا پنج حرف کانونی را با وضوح کامل تفکیک می‌کند و دید پیرامونی طول واژه بعدی را پیش‌بینی می‌نماید. حدود ده تا پانزده درصد حرکات چشم در مطالعه دقیق، بازگشت‌های هدفمند به عقب برای رفع ابهام نحوی و پیوند جمله‌های پیچیده است. پژوهش‌های آزمایشگاهی نشان می‌دهند حرکت فیزیکی چشم تنها ده درصد زمان مطالعه را به خود اختصاص می‌دهد و نود درصد باقی‌مانده صرف بازیابی واژگانی و ساخت معنا می‌شود؛ بنابراین حذف کامل بازگشت‌ها در سرعت‌های افراطی، مطالعه را به مرور سطحی بدون درک تبدیل می‌کند.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("ساکاد", "تثبیت", "لکه زرد", "بازگشت", "درک"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_01_1",
                    passageId = "READ_FA_01",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "بر اساس متن، بخش اصلی زمان مطالعه معنادار صرف چه فرآیندی می‌شود؟",
                    options = listOf(
                        "انقباض عضلات بیرونی چشم در پرش‌های بلند سطر به سطر",
                        "تطبیق مردمک با نور پس‌زمینه کاغذ یا نمایشگر",
                        "شمارش آگاهانه تک‌تک حروف بی‌صدا در هر واژه",
                        "بازیابی واژگانی، تحلیل نحوی و یکپارچه‌سازی معنایی (حدود نود درصد زمان)"
                    ),
                    correctOptionIndex = 3,
                    explanation = "متن تصریح می‌کند ۹۰ درصد زمان مطالعه صرف پردازش واژگانی و معنایی می‌شود."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_01_2",
                    passageId = "READ_FA_01",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "در مطالعه دقیق، چه درصدی از حرکات چشم را بازگشت‌های به عقب تشکیل می‌دهند؟",
                    options = listOf(
                        "۱ تا ۲ درصد",
                        "۴۰ تا ۵۰ درصد",
                        "۱۰ تا ۱۵ درصد",
                        "بیش از ۷۰ درصد"
                    ),
                    correctOptionIndex = 2,
                    explanation = "طبق متن، حدود ده تا پانزده درصد حرکات چشم بازگشت به عقب برای رفع ابهام است."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_01_3",
                    passageId = "READ_FA_01",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "چرا سرعت بسیار بالا در روش‌هایی که امکان بازگشت چشمی را کاملاً سلب می‌کنند می‌تواند آسیب‌زا باشد؟",
                    options = listOf(
                        "زیرا لکه زرد شبکیه در سرعت بالا دیگر نور دریافت نمی‌کند",
                        "زیرا مغز فقط در هنگام بازگشت به عقب واژه‌ها را می‌بیند",
                        "زیرا نیم‌فاصله‌ها در سرعت بالا به فاصله کامل تبدیل می‌شوند",
                        "زیرا در جملات پیچیده فرصت بازتحلیل نحوی از دست می‌رود و درک مطلب سقوط می‌کند"
                    ),
                    correctOptionIndex = 3,
                    explanation = "حذف بازگشت‌ها مانع رفع ابهام نحوی در جملات سنگین شده و مطالعه را به مرور سطحی تقلیل می‌دهد."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_FA_02",
            language = AppLanguage.FA,
            title = "نظریه تشخیص سیگنال: تفکیک حساسیت حسی از سوگیری پاسخ",
            category = BilingualText("روان‌سنجی ریاضی", "Mathematical Psychometrics"),
            difficultyBand = 2,
            bodyText = """
                درصد خام پاسخ‌های صحیح در آزمایش‌های توجه دیداری معیار فریبنده‌ای است، زیرا دو فرد با توان ادراکی کاملاً یکسان می‌توانند صرفاً به دلیل محافظه‌کاری یا ریسک‌پذیری در فشردن دکمه، درصدهای متفاوتی ثبت کنند. نظریه تشخیص سیگنال این خطا را با جداسازی دو شاخص مستقل حل می‌کند: حساسیت خالص یا دی‌پرایم، و سوگیری معیار تصمیم‌گیری. شاخص حساسیت فاصله استاندارد میان توزیع نویز درونی و توزیع سیگنال را می‌سنجد و با تغییر راهبرد پاسخ‌دهی ثابت می‌ماند. در مقابل، کاربر شتاب‌زده نرخ تشخیص هدف را بالا می‌برد اما هم‌زمان خطاهای هشدار کاذب زیادی مرتکب می‌شود. در جلسات محدود که نرخ صفر یا صد درصد می‌تواند معادله نرمال را به بی‌نهایت ببرد، تصحیح لگاریتمی-خطی با افزودن نیم‌واحد به صورت کسر، تخمینی پایدار و بی‌طرفانه فراهم می‌سازد.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("حساسیت", "سوگیری", "دی‌پرایم", "هشدار کاذب", "لگاریتمی"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_02_1",
                    passageId = "READ_FA_02",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "مزیت بنیادین نظریه تشخیص سیگنال نسبت به درصد ساده پاسخ‌های درست چیست؟",
                    options = listOf(
                        "جداسازی دقت حسی واقعی از تمایل راهبردی کاربر به پاسخ مثبت یا منفی",
                        "حذف کامل محرک‌های نویز از آزمایش‌های دیداری",
                        "جایگزینی زمان واکنش با پرسش‌نامه خوداظهاری",
                        "تضمین حذف خطاهای چشمی در تمام شرکت‌کنندگان"
                    ),
                    correctOptionIndex = 0,
                    explanation = "نظریه تشخیص سیگنال حساسیت (d') را از سوگیری معیار تصمیم‌گیری تفکیک می‌کند."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_02_2",
                    passageId = "READ_FA_02",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "اگر کاربری بدون تغییر توان بینایی، در اکثر مراحل دکمه «حضور هدف» را بزند چه رخ می‌دهد؟",
                    options = listOf(
                        "هشدارهای کاذب به صفر می‌رسند و دی‌پرایم دو برابر می‌شود",
                        "هم تشخیص‌های درست و هم هشدارهای کاذب بالا می‌روند اما حساسیت پایه تغییر محسوسی نمی‌کند",
                        "همه پاسخ‌ها به خطای حذف تبدیل می‌شوند",
                        "توزیع نویز به طور کامل ناپدید می‌گردد"
                    ),
                    correctOptionIndex = 1,
                    explanation = "اتخاذ معیار سهل‌گیرانه هم نرخ اصابت و هم هشدار کاذب را افزایش می‌دهد بی‌آنکه حساسیت واقعی رشد کند."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_02_3",
                    passageId = "READ_FA_02",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "تصحیح لگاریتمی-خطی در محاسبه دی‌پرایم چه نقشی ایفا می‌کند؟",
                    options = listOf(
                        "تبدیل میلی‌ثانیه به دقیقه در فرمول سرعت تایپ",
                        "حذف آزمایش‌های دارای زمان واکنش زیر صد میلی‌ثانیه",
                        "افزایش مصنوعی نمره نهایی کاربر در پایان جلسه",
                        "جلوگیری از میل کردن امتیاز استاندارد به بی‌نهایت در نرخ‌های صفر یا صد درصد"
                    ),
                    correctOptionIndex = 3,
                    explanation = "تصحیح Hautus مانع واگرایی تابع معکوس نرمال در نسبت‌های حدی ۰ و ۱ می‌شود."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_FA_03",
            language = AppLanguage.FA,
            title = "مهندسی خط فارسی، نیم‌فاصله و پویایی حرکتی کلیدزنی",
            category = BilingualText("زبان‌شناسی رایانشی و تایپ", "Computational Orthography"),
            difficultyBand = 2,
            bodyText = """
                در تایپ تخصصی زبان فارسی، کارایی حرکتی تنها به سرعت فشردن کلیدهای حروف محدود نمی‌شود بلکه نیازمند تسلط خودکار بر مرزهای تکواژی و نویسه نیم‌فاصله است. نیم‌فاصله با کد یونیکد U+200C از اتصال ناخواسته حروف جلوگیری می‌کند بی‌آنکه مانند فاصله کامل، یکپارچگی دیداری واژه‌های مرکب یا پیشوند فعل‌هایی نظیر «می‌سنجد» و پسوندهای جمع مانند «پژوهش‌ها» را بشکند. افزون بر این، در محیط‌های چندسکویی گاه کدهای عربی «ي» و «ك» با نویسه‌های معیار فارسی «ی» و «ک» درهم آمیخته می‌شوند که بدون نرمال‌سازی دقیق، خطای کاذب در سنجش تایپ پدید می‌آورند. تحلیل میلیون‌ها کلیدزنی نشان می‌دهد یکنواختی فاصله زمانی بین‌کلیدی و توزیع متوازن بار حرکتی میان دو دست، مهم‌ترین شاخص‌های مهارت پایدار در کلیدزنی دو‌زبانه هستند.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("نیم‌فاصله", "تکواژی", "نرمال‌سازی", "بین‌کلیدی", "دوزبانه"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_03_1",
                    passageId = "READ_FA_03",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "کارکرد اصلی نویسه نیم‌فاصله در خط معیار فارسی چیست؟",
                    options = listOf(
                        "ایجاد مکث طولانی‌تر از فاصله معمولی در پایان جملات",
                        "جلوگیری از چسبیدن ناخواسته تکواژها ضمن حفظ یکپارچگی دیداری واژه",
                        "تبدیل خودکار ارقام لاتین به ارقام فارسی",
                        "حذف نیاز به علائم سجاوندی مانند ویرگول و نقطه‌ویرگول"
                    ),
                    correctOptionIndex = 1,
                    explanation = "نیم‌فاصله اتصال گرافیکی حروف را قطع می‌کند اما واژه مرکب یا وند را گسسته نمی‌سازد."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_03_2",
                    passageId = "READ_FA_03",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "چرا نرمال‌سازی نویسه‌های «ی» و «ک» در سامانه سنجش تایپ فارسی ضروری است؟",
                    options = listOf(
                        "برای حذف کامل حرف کاف از متون تمرینی",
                        "برای کاهش تعداد کل واژگان متن به نصف",
                        "برای جلوگیری از ثبت خطای کاذب ناشی از تفاوت کدهای عربی و فارسی در صفحه‌کلیدهای گوناگون",
                        "برای جایگزین کردن تمام فاصله‌ها با خط تیره"
                    ),
                    correctOptionIndex = 2,
                    explanation = "برخی صفحه‌کلیدها کد عربی تولید می‌کنند که بدون یکسان‌سازی به شکل ناعادلانه خطا شمرده می‌شود."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_03_3",
                    passageId = "READ_FA_03",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "کدام گزینه نشان‌دهنده تایپ ماهرانه‌تر در تحلیل زمان‌سنجی کلیدزنی است؟",
                    options = listOf(
                        "ضریب تغییرات پایین در فاصله بین‌کلیدی و گذار روان میان دو دست",
                        "تایپ انفجاری چند حرف با مکث‌های طولانی و نامنظم بین هر واژه",
                        "استفاده انحصاری از یک انگشت اشاره برای تمام کلیدها",
                        "چشم‌پوشی کامل از مرز نیم‌فاصله در افعال استمراری"
                    ),
                    correctOptionIndex = 0,
                    explanation = "ثبات ریتم (واریانس پایین IKI) و تناوب دودستی از شاخص‌های اصلی مهارت حرکتی تایپ هستند."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_FA_04",
            language = AppLanguage.FA,
            title = "مرزهای انتقال شناختی: تمایز تسلط بر تکلیف از هوش عمومی",
            category = BilingualText("فلسفه و روش‌شناسی علم", "Scientific Methodology"),
            difficultyBand = 3,
            bodyText = """
                یکی از مهم‌ترین دستاوردهای فراتحلیل‌های معاصر در علوم شناختی، ترسیم مرز دقیق میان سه مفهوم تسلط ویژه تکلیف، انتقال نزدیک و انتقال دور است. هنگامی که فردی به صورت منظم یک تکلیف حافظه کاری یا توجه دیداری را تمرین می‌کند، دستگاه عصبی با بهینه‌سازی راهبردهای رمزگذاری و کاهش تداخل، عملکرد در همان تکلیف را به شکل چشمگیری ارتقا می‌دهد. انتقال نزدیک زمانی رخ می‌دهد که بهبود حاصل به تکلیفی دیگر با سازوکار محاسباتی بسیار مشابه سرایت کند. با این حال، مطالعات کنترل‌شده با گروه شاهد فعال نشان داده‌اند ادعای افزایش تضمین‌شده بهره هوشی عمومی یا درمان اختلالات پزشکی از طریق بازی‌های فکری پشتوانه تجربی ندارد؛ ازاین‌رو یک سامانه علمی اصیل همواره پیشرفت واقعی در مهارت تمرین‌شده را بدون بزرگ‌نمایی تبلیغاتی گزارش می‌کند.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("فراتحلیل", "انتقال نزدیک", "انتقال دور", "شاهد فعال", "بهره هوشی"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_04_1",
                    passageId = "READ_FA_04",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "یافته محوری فراتحلیل‌های علمی درباره تمرین‌های شناختی چیست؟",
                    options = listOf(
                        "بهبود قوی در تکلیف تمرین‌شده و انتقال نزدیک محدود وجود دارد، اما افزایش هوش عمومی تضمین نمی‌شود",
                        "هرگونه تمرین ذهنی در هیچ تکلیفی حتی خود آن تکلیف تغییری ایجاد نمی‌کند",
                        "تمرین یک جدول ساده به طور خودکار تمام مهارت‌های کلامی و ریاضی را دو برابر می‌کند",
                        "گروه شاهد غیرفعال دقیق‌ترین روش سنجش اثربخشی است"
                    ),
                    correctOptionIndex = 0,
                    explanation = "شواهد علمی تسلط ویژه تکلیف و انتقال نزدیک محدود را تایید و ادعای افزایش هوش کل را رد می‌کنند."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_04_2",
                    passageId = "READ_FA_04",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "«انتقال نزدیک» در چه شرایطی مشاهده می‌شود؟",
                    options = listOf(
                        "زمانی که دو تکلیف هیچ شباهت حسی یا اجرایی با یکدیگر نداشته باشند",
                        "فقط زمانی که آزمون بدون زمان‌سنجی انجام شود",
                        "زمانی که تکلیف جدید با تکلیف تمرین‌شده سازوکار شناختی مشترک و ساختار مشابه داشته باشد",
                        "هنگامی که کاربر دستورالعمل تکلیف را نخوانده باشد"
                    ),
                    correctOptionIndex = 2,
                    explanation = "انتقال نزدیک مستلزم هم‌پوشانی سازوکارهای پردازشی میان تکلیف تمرین و آزمون است."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_04_3",
                    passageId = "READ_FA_04",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "چرا گزارش شفاف محدودیت‌های علمی نشانه اعتبار یک ابزار سنجش شناختی است؟",
                    options = listOf(
                        "زیرا باعث می‌شود کاربر نیازی به دقت در آزمایش‌ها نداشته باشد",
                        "زیرا کاربر را از وعده‌های شبه‌علمی دور نگه می‌دارد و بر مهارت‌های قابل اندازه‌گیری واقعی متمرکز می‌سازد",
                        "زیرا محاسبه خطاهای زمان واکنش را حذف می‌کند",
                        "زیرا جایگزین ذخیره‌سازی داده‌های خام می‌شود"
                    ),
                    correctOptionIndex = 1,
                    explanation = "صداقت علمی مرز میان یادگیری مهارتی واقعی و ادعاهای تجاری بی‌اساس را مشخص می‌کند."
                )
            )
        ),
        ReadingCorpusPassageSpec(
            passageId = "READ_FA_05",
            language = AppLanguage.FA,
            title = "اثر بازیابی فعال و تثبیت فاصله‌دار در حافظه بلندمدت",
            category = BilingualText("روان‌شناسی حافظه و یادگیری", "Memory & Consolidation"),
            difficultyBand = 2,
            bodyText = """
                بسیاری از مطالعه‌کنندگان به اشتباه تصور می‌کنند روانی خواندن دوباره متنی که مقابل چشمانشان باز است به معنای ثبت عمیق آن در حافظه بلندمدت است. آزمایش‌های کلاسیک درباره «اثر آزمون» نشان داده‌اند تلاش ذهنی برای به یاد آوردن مفاهیم بدون نگاه کردن به متن، مسیرهای بازیابی معنایی را بازآرایی و تقویت می‌کند. اگرچه بازخوانی پشت‌سرهم ممکن است در آزمون پنج دقیقه بعد نمره اندکی بالاتر ایجاد کند، اما پس از گذشت یک هفته، گروهی که بازیابی فعال انجام داده‌اند بخش بسیار بزرگ‌تری از مطالب را به یاد می‌آورند. توزیع این جلسات بازیابی در روزهای متوالی، به دلیل تلاش بازسازنده مغز در آستانه فراموشی جزئی، پایداری یادگیری را دوچندان می‌سازد.
            """.trimIndent().replace(Regex("\\s+"), " "),
            recallKeywords = listOf("بازیابی فعال", "اثر آزمون", "بازخوانی", "فراموشی", "تثبیت"),
            questions = listOf(
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_05_1",
                    passageId = "READ_FA_05",
                    cognitiveType = QuestionCognitiveType.MAIN_IDEA,
                    prompt = "پیام اصلی پژوهش‌های «اثر آزمون» در یادگیری متن چیست؟",
                    options = listOf(
                        "روخوانی مکرر متن بدون بستن کتاب بهترین راه جلوگیری از فراموشی یک‌ماهه است",
                        "آزمون گرفتن صرفاً ابزار نمره‌دهی است و اثری بر حافظه ندارد",
                        "فاصله انداختن بین جلسات مطالعه باعث تخریب کامل یادگیری می‌شود",
                        "تلاش برای بازیابی فعال مطالب از حافظه، ماندگاری بلندمدت را بسیار بیشتر از بازخوانی غیرفعال تقویت می‌کند"
                    ),
                    correctOptionIndex = 3,
                    explanation = "بازیابی فعال مسیرهای معنایی را بازتثبیت کرده و فراموشی بلندمدت را کاهش می‌دهد."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_05_2",
                    passageId = "READ_FA_05",
                    cognitiveType = QuestionCognitiveType.DETAIL_VERIFICATION,
                    prompt = "در چه فاصله زمانی کوتاهی ممکن است بازخوانی فشرده به ظاهر نتیجه بهتری از آزمون نشان دهد؟",
                    options = listOf(
                        "یک هفته کامل پس از مطالعه",
                        "یک ماه پس از آخرین مرور",
                        "حدود پنج دقیقه پس از مطالعه اولیه",
                        "در تمام آزمون‌های تاخیری بلندمدت"
                    ),
                    correctOptionIndex = 2,
                    explanation = "در فاصله بسیار کوتاه پنج‌دقیقه‌ای بازخوانی فشرده گاه برتری ظاهری دارد اما در هفته بعد به شدت افت می‌کند."
                ),
                ReadingComprehensionQuestionSpec(
                    questionId = "Q_FA_05_3",
                    passageId = "READ_FA_05",
                    cognitiveType = QuestionCognitiveType.INFERENCE,
                    prompt = "چرا مرور فاصله‌دار در روزهای جداگانه اثربخش‌تر از تکرار پی‌درپی در یک ساعت است؟",
                    options = listOf(
                        "زیرا تعداد واژگان متن در روزهای بعد کمتر می‌شود",
                        "زیرا در تکرار فاصله‌دار نیازی به درک معنا نیست",
                        "زیرا سرعت حرکت چشم در روز دوم به صفر می‌رسد",
                        "زیرا فراموشی جزئی میان جلسات، مغز را وادار به بازسازی عمیق‌تر سرنخ‌های بازیابی می‌کند"
                    ),
                    correctOptionIndex = 3,
                    explanation = "تلاش بازسازنده پس از فاصله زمانی، قدرت رد حافظه و دسترسی‌پذیری آن را افزایش می‌دهد."
                )
            )
        )
    )

    fun protocolFor(exerciseId: ExerciseId): ExerciseProtocolSpec =
        exerciseProtocols.first { it.exerciseId == exerciseId }

    fun passagesForLanguage(language: AppLanguage): List<ReadingCorpusPassageSpec> =
        readingCorpus.filter { it.language == language }
}
