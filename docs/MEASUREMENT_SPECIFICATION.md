# HADAF (هدف) — Psychometric & Chronometric Measurement Specification

**Document Standard:** ASD-STE100 Simplified Technical English

## 1. Hardware Chronometry (`:core:chronometry`)

- **Monotonic Timebase:** All stimulus onsets and user responses record `SystemClock.elapsedRealtimeNanos()`. Wall-clock `System.currentTimeMillis()` is restricted strictly to human-readable session audit dates and is never used in latency subtraction.
- **VSYNC Onset Anchoring:** Visual arenas capture stimulus onset inside `withFrameNanos { frameTimeNanos -> ... }` / `Choreographer.FrameCallback`, eliminating Compose layout-queue scheduling latency from reaction-time calculation:
  $$\text{RT}_{\text{ms}} = \frac{t_{\text{input, nanos}} - t_{\text{vsync\_onset, nanos}}}{10^6}$$

## 2. Non-Destructive Outlier Classification (`SignalDetectionMath`)

Raw `TrialEvent` rows are never deleted or overwritten. Each trial receives an `OutlierFlag`:
1. **Anticipatory Fast-Guess (`ANTICIPATORY_SUB_100MS`):** $\text{RT}_{\text{ms}} < 100.0\text{ ms}$ (physiologically below human simple visual-motor conduction latency).
2. **Attentional Lapse (`LAPSE_OVER_3SD`):** Because classical sample $z$-scores suffer from masking in small trial blocks ($z_{\max} = (N-1)/\sqrt{N} < 3.0$ for $N \le 10$ per Shiffler, 1988), HADAF computes the **Robust Median Absolute Deviation (MAD)** estimator (Leys et al., 2013):
   $$\hat{\sigma}_{\text{MAD}} = 1.4826 \times \text{median}\left(|x_i - \text{median}(X)|\right)$$
   Any trial exceeding $\text{median}(X) + 3.0 \cdot \max(\hat{\sigma}_{\text{MAD}}, 15\text{ ms})$ (and $> 1000\text{ ms}$) is flagged `LAPSE_OVER_3SD`.

## 3. Signal Detection Theory & Executive Metrics

- **Log-Linear Sensitivity $d'$ and Bias $\beta$ (Hautus, 1995):**
  $$H_{\text{adj}} = \frac{\text{Hits} + 0.5}{N_{\text{signal}} + 1.0}, \qquad FA_{\text{adj}} = \frac{\text{FalseAlarms} + 0.5}{N_{\text{noise}} + 1.0}$$
  $$d' = \Phi^{-1}(H_{\text{adj}}) - \Phi^{-1}(FA_{\text{adj}}), \qquad \beta = \exp\!\left(\frac{\Phi^{-1}(FA_{\text{adj}})^2 - \Phi^{-1}(H_{\text{adj}})^2}{2}\right)$$
  where $\Phi^{-1}$ is evaluated via Acklam's rational quantile approximation (relative error $< 1.15 \times 10^{-9}$).
- **Inverse Efficiency Score (`IES`):** $\text{IES} = \frac{\text{Median RT}_{\text{correct}}}{\max(\text{Accuracy}, 0.10)}$.
- **Cowan's Working Memory Capacity $K$ (Cowan, 2001):** $K = \max\!\left(0, \; S \cdot (H - FA)\right)$.
- **Switch Cost & Congruence Cost:** $\text{SwitchCost} = \text{MedianRT}_{\text{SWITCH}} - \text{MedianRT}_{\text{REPEAT}}$; $\text{CongruenceCost} = \text{MedianRT}_{\text{INCONGRUENT}} - \text{MedianRT}_{\text{CONGRUENT}}$.

## 4. Typing & Reading Psychometrics

- **Standardized Typing Throughput:**
  $$\text{Gross WPM} = \frac{N_{\text{chars}} / 5}{T_{\text{minutes}}}, \qquad \text{Net WPM} = \max\!\left(0, \; \text{Gross WPM} - \frac{E_{\text{uncorrected}}}{T_{\text{minutes}}}\right)$$
- **Effective Reading Rate & Anti-Skimming Guardrail:**
  $$\text{ERR} = \text{Raw WPM} \times \text{ComprehensionAccuracy}$$
  If $\text{ComprehensionAccuracy} < 0.60$, status is forced to `SKIMMING_INVALID` and `isPersonalRecordEligible = false`.

## 5. Hybrid Staircase + Bayesian QUEST Adaptive Engine

`BayesianAdaptiveEngine` maintains a 41-point discrete posterior grid over threshold $\theta \in [1.0, 10.0]$ updated via a Weibull psychometric likelihood function (Watson & Pelli, 1983) fused with a Transformed 3-Down/1-Up Staircase (`79.4%` convergence target; Levitt, 1971), modulated by circadian window, inter-session decay, and RT dispersion fatigue penalties.

---

## 9. Ability Scoring, Calibration and Composite Reporting (v5.1)

The measurement layer answers four questions the percentage score could not. All of it is pure
Kotlin in `domain:psychometrics` and all of it is covered by the Gradle-free gate.

### 9.1 Item Response Theory — `measurement/IrtEngine.kt`

| Component | Rule | Source |
|---|---|---|
| `IrtMath.probability` | 1PL `1/(1+e^-(θ−b))`, 2PL adds `a`, 3PL adds a guessing floor `c` | Embretson & Reise (2000) |
| `IrtMath.information` | `a²P(1−P)`; 3PL damps by `(P−c)²` | same |
| `EapAbilityEstimator` | 61-point grid posterior, normal prior, SE = posterior SD | Bock & Mislevy (1982) |
| `MaximumInformationSelector` | maximum-information item selection with a hard exposure ceiling | van der Linden & Glas (2010) |
| `StandardScoreScale` | M = 100 / SD = 15, T = M = 50 / SD = 10, percentile via normal CDF | Weintraub et al. (2013) |
| `Reliability` | Spearman–Brown, Cronbach α, SEM, reliable change index | Cronbach (1951); Jacobson & Truax (1991) |

EAP is used rather than maximum likelihood because an all-correct first session — the common case —
leaves MLE undefined, while EAP always returns a finite estimate that the prior shrinks honestly.

### 9.2 Calibration — `calibration/ItemCalibrator.kt`

Rasch joint maximum likelihood (Wright & Panchapakesan 1969) fits item difficulties from the app's
own response log, with infit/outfit mean-square fit (Linacre 2002). Two engineering decisions are
documented in code: perfectly separated rows are bounded rather than allowed to diverge, and
standardized residuals are capped at |z| = 10 instead of being silently floored.
`ItemCalibratorTest` validates the fit against a synthetic matrix whose difficulties it does not
receive: ordering, spacing (r > 0.95, MAE < 0.6 logits) and fit statistics.

### 9.3 Composite Scores — `composite/CompositeIndex.kt`

Fluid (VISION + BRAIN + MEMORY + TYPE) and language (READ) composites with disjoint membership,
equal weights, a reliability floor of 0.60, and propagated standard error under a stated
independence assumption. Components below the floor are reported alone rather than averaged in.

### 9.4 Session Quality — `quality/SessionQuality.kt`

Theil–Sen slope for fatigue (robust to a single outlier), MAD-based lapse detection, a < 200 ms
anticipation share, and a speed–accuracy trade test. Flags never delete a session; they decide
whether it may move the ladder — `isUsableForLadder` is now a precondition in the MEMORY
laboratory's stage outcome and is the same rule the other laboratories will adopt.

### 9.5 Normative honesty

The app ships **no local norms**. Every standard score is on the published M = 100 / SD = 15
convention and is reported with its interval; percentile mapping is the normal CDF, not a local
sample. A true local norm requires a stratified sample the offline build does not have, and no
screen claims otherwise.

## ۱۰) لایهٔ تصمیم: چه چیزی، کِی، با چه اطمینانی

پنج ماژول تازه، همه در `domain/psychometrics`، پاسخِ پنج پرسش‌اند که پیش از این در اپ بی‌پاسخ بود.

### ۱۰.۱ برنامه‌ریز (`planner/TrainingPlanner`)
فاصلهٔ مرور داخل هر فاز از ۱ تا ۶ روز رشد می‌کند و در گیت صفر می‌شود؛ اولویت از تخمین
نگهداشت `exp(−t/S)` با S برابر فاصلهٔ مرور می‌آید و با مرحلهٔ پاس‌نشده و دقت زیر آستانه
تقویت می‌شود. هیچ پروتکلی در یک روز تکرار نمی‌شود و پس از هر N روز، یک روز استراحت اجباری
است. منابع: Cepeda و همکاران (۲۰۰۶)، Rohrer & Taylor (۲۰۰۷)، Diekelmann & Born (۲۰۱۰).

### ۱۰.۲ فرمان‌دار دشواری (`adaptive/DifficultyGovernor`)
هدف دقت ۸۰٪، حرکت حداکثر یک پله در هر اجرا، و بی‌اثر بودن اجرای پرچم‌دار. از برآورد توانایی
هم می‌تواند سطح شروع بدهد، اما دامنهٔ پیشنهاد به دقت پسین محدود است. منبع: Wilson و همکاران
(۲۰۱۹).

### ۱۰.۳ سیاست کالیبراسیون (`calibration/CalibrationPolicy`)
برازش زیر ۱۲۰ پاسخ، زیر ۱۲ پاسخ برای هر آیتم، یا با دامنهٔ دشواری کمتر از ۱ لوجیت رد
می‌شود و دلیلش دوزبانه گزارش می‌شود. ادغام با انقباض بیزی است: وزن برازش `(1/σ²_fit)/(1/σ²_prior + 1/σ²_fit)`
با `σ_prior = 0.60`. آیتمی که وزنش زیر ۰٫۲۵ است بازنویسی نمی‌شود. منابع: Efron & Morris (۱۹۷۵)،
Linacre (۲۰۱۲).

### ۱۰.۴ بانک انطباقی (`measurement/AdaptiveItemBank`)
انتخاب بیشینهٔ اطلاعات، سقف مواجههٔ ۲۵٪، سهمیهٔ خانوادهٔ محتوا، و توقف بر اساس `SE ≤ 0.30`
یا سقف آیتم. سقف مواجهه وقتی بانک در حال تهی شدن است شل می‌شود و این معاوضه نوشته شده است.
منابع: Sympson & Hetter (۱۹۸۵)، Chen و همکاران (۲۰۰۳)، Kingsbury & Zara (۱۹۸۹).

### ۱۰.۵ برازش شخص (`measurement/PersonFit`)
infit/outfit در باند ۰٫۵–۱٫۵، خطای گاتمن کنار تعداد جفت‌های قابل‌مقایسه، شاخص احتیاط، و z
محدود به ±۱۰. پرچم **گزارش** می‌شود و هرگز نمره را حذف نمی‌کند. منابع: Wright & Masters (۱۹۸۲)،
Linacre (۲۰۰۲)، Meijer & Sijtsma (۲۰۰۱).

### ۱۰.۶ روند طولی (`analytics/LongitudinalTrend`)
شیب Theil–Sen، نقطهٔ تغییر CUSUM، آزمون فلات، مقایسهٔ تغییر با خطای تفاضل میانگین‌ها، و
تعداد جلسهٔ لازم. جلسهٔ پرچم‌دار از همهٔ محاسبات حذف می‌شود. منابع: Page (۱۹۵۴)، Jacobson & Truax (۱۹۹۱).

### ۱۰.۷ محتوا به‌عنوان ابزار (`content/`)
بانک واژگانی ۱۵۰ مدخلی با هجا/بسامد/عینیت، پیکرهٔ خواندن ۱۸ متن در ۶ سطح و ۳ گونه با
سؤال‌های وزن‌دار بر حسب تقاضا، و بانک جمله برای حافظهٔ آینده‌نگر، بازداری و تکمیل نحو.
هیچ فهرستی تصادفی ساخته نمی‌شود؛ همهٔ نمونه‌گیرها قید دارند و به seed وابسته‌اند.

## ۱۱) خواندنِ شکلِ جلسه

شش ماژول تازه، همه با شکل توزیع سر و کار دارند، نه با میانگین آن.

### ۱۱.۱ ex-Gaussian (`math/ExGaussianFit`)
mu (لبهٔ پیشرو)، sigma (پهنای بدنه)، tau (دنبالهٔ کند). برازش به روش گشتاورها با برش ۲–۹۸ درصدی؛
بدون کوشش کافی، عدد ساخته نمی‌شود. سهم دنباله از واریانس و احتمال لغزش گزارش می‌شود.
منابع: Ratcliff (۱۹۷۸)، Balota & Yap (۲۰۱۱).

### ۱۱.۲ شیب جستجو (`vision/SearchEfficiency`)
رگرسیون کمترین مربعات روی اندازه‌های مجموعه، با آستانهٔ حداقل سه کوشش صحیح برای هر اندازه.
شیب ≤ ۲ = برجستگی، ≤ ۱۲ = جستجوی هدایت‌شده، بیشتر = پویش سری. شاخص کارایی ۰..۱.
منابع: Treisman & Gelade (۱۹۸۰)، Wolfe (۲۰۲۱).

### ۱۱.۳ کوشش (`quality/EffortDetection`)
رشتهٔ یکنواخت، سهم حدس سریع (<۳۰۰ms)، همسانی زوجو فرد، و نمرهٔ کوشش گلاسکو-مانند.
کوشش ناکافی **بالای** نمره چاپ می‌شود و نمره را حذف نمی‌کند.
منابع: Meade & Craig (۲۰۱۲)، Huang و همکاران (۲۰۱۲)، Wise & Kong (۲۰۰۵).

### ۱۱.۴ IRT چندبعدی (`measurement/MultidimensionalIrt`)
`P = 1/(1+exp(-(a₁θ₁ + a₂θ₂ + d)))`؛ ماتریس اطلاعات ۲×۲ و دترمینان آن؛ برآورد شبکه‌ای با پیشین
صفرمحور. تفاوت پروفایل کوچک‌تر از ۱٫۹۶ خطا، پروفایل نیست. منبع: Reckase (۲۰۰۹)، Ackerman (۱۹۹۴).

### ۱۱.۵ صدک محلی (`norms/LocalPercentiles`)
کرنل گاوسی با پهنای Silverman، و انقباض به مرجع منتشرشده با وزن `n/(n+n0)` و `n0 = 25`.
زیر پنج جلسه، تنها مرجع منتشرشده؛ بدون هر دو، عدد ساخته نمی‌شود.
منابع: Efron & Morris (۱۹۷۵)، Crawford & Howell (۱۹۹۸).

### ۱۱.۶ پایبندی (`analytics/AdherenceModel`)
ریتم از ۲۸ روز خودِ فرد، فاصله نسبت به آن، چهار سطح ریسک، وزن تازگی، و توصیهٔ «بازگشت، نه ادامه»
برای وقفهٔ بیش از چهار هفته. منابع: Kelders و همکاران (۲۰۱۲)، Eysenbach (۲۰۰۵).

### ۱۱.۷ دینامیک کلید (`typing/KeystrokeDynamics`)
تأخیر دای‌گراف روی چیدمان فارسی، تفکیک همان‌انگشتی از بین‌دستی، سهم تردید (>۹۰۰ms) که از
دای‌گراف‌ها کنار گذاشته می‌شود، و سه گذر برای تمرین بعدی. منابع: Salthouse (۱۹۸۶)، Gentner (۱۹۸۳).

### ۱۱.۸ دشواری متن فارسی (`content/PersianDifficulty`)
ترکیب وزن‌دار هجا، طول واژه، سهم واژه‌های چهارهجایی، نیم‌فاصله، طول جمله و بار استنباطی سؤال‌ها
با ضرایب صریح. تابع `mismatches()` فهرست متن‌هایی را می‌دهد که سطح محاسبه‌شده با سطح تخصیص‌یافته
نمی‌خواند — یافته، نه شکست. منابع: Just & Carpenter (۱۹۸۰)، Crossley و همکاران (۲۰۰۸).

### ۱۱.۹ هزینهٔ تغییر (`brain/SwitchingCostModel`)
هزینهٔ درهم‌آمیزی (تکرار − تک‌وظیفه) و هزینهٔ تغییر (تغییر − تکرار) جدا؛ شرط «کوچک‌تر از خطای خودش»
رد می‌شود؛ هزینهٔ منفی به آلودگی ترتیب نسبت داده می‌شود؛ بررسی طرح (تعداد، توزیع شرط‌ها، رانش).
منابع: Monsell (۲۰۰۳)، Rubin & Meiran (۲۰۰۵)، Kiesel و همکاران (۲۰۱۰).

### ۱۱.۱۰ روایت پیشرفت (`reporting/ProgressNarrative`)
جمله‌ها به ترتیب اهمیت: خبر بد اول، مرحله با استانداردش، روند با خطایش، پایبندی بدون سرزنش، و
**مرز انتقال همیشه آخر**. منبع: Jacobson & Truax (۱۹۹۱) برای زبانِ تغییر قابل‌اتکا.
