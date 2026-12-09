# پورتِ نردبان ۳۶ مرحله‌ای به کدِ اصلی (Kotlin)

> نردبان تا امروز فقط در نمونهٔ HTML داخل `.preview/` بود؛ `.preview/` هم در git نیست و اپ واقعی چیزی از آن نمی‌دانست. این سند دقیقاً می‌گوید چه چیزی به **کدِ Kotlin** اضافه شد، چه چیزی تست شد، و چه چیزی هنوز نشده است.

## ۱. در یک خط

نردبان ۳۶ مرحله‌ای، قفلِ ترتیبی، مهاجرتِ داده و سه سطحِ رابطِ آن، حالا در ماژول‌های واقعیِ پروژه‌اند: `domain:psychometrics` (منطق خالص)، `core:database` (Room v3 + مهاجرت) و `core:designsystem` + `feature:{home,vision,brain}` (رابط).

## ۲. منطق: `domain/psychometrics/.../ladder/StageLadder.kt`

شیءِ `StageLadder` تنها مرجعِ نردبان است. نه Android می‌شناسد، نه ساعت، نه دیتابیس؛ برای همین روی JVM تست می‌شود.

| چیز | مقدار |
|---|---|
| فازها | ۶ × ۶ مرحله = **۳۶** |
| فازها (FA) | بنیاد، تثبیت، تسریع، ترکیب، تسلط، بررسی |
| دروازه‌ها | ۶، ۱۲، ۱۸، ۲۴، ۳۰، ۳۶ (آخرین مرحلهٔ هر فاز) |
| بارِ موتور | ۱ … ۱۰، `1 + round(9·(n−1)/35)` |
| محورِ پروتکل | ۰ … ۱۰۰٪، `round(100·(n−1)/35)` — **در هر مرحله حرکت می‌کند** |
| آستانهٔ عبور | ۷۰ … ۹۴٪، `70 + round(23·(n−1)/35)` و **+۱ روی دروازه** |
| آستانهٔ امتیاز | آستانهٔ عبور − ۶ (امتیاز خودش سرعت را حساب کرده) |
| مسیر کل | ۳۱ پروتکل × ۳۶ = **۱۱۱۶ مرحله**، **۱۸۶ دروازه** |

توابع عمومی: `dials`, `load`, `axisPercent`, `passBar`, `scoreBar`, `isGate`, `isFinalExam`, `frontier`, `isUnlocked`, `clearedAfterSession`, `clearedFromPersisted`, `migrateFromLegacyStages`, `migrateFromLegacyLevel`, `stageName`, `stageFraction`, `delta`, `stagesOfPhase`, `allStages`, `faDigits`.

### قاعدهٔ قفل

```kotlin
fun frontier(cleared: Int) = (cleared.coerceIn(0, 36) + 1).coerceAtMost(36)
fun isUnlocked(cleared: Int, stage: Int) = clamp(stage) <= frontier(cleared)
fun clearedAfterSession(cleared: Int, stage: Int, passed: Boolean): Int =
    if (!passed) cleared
    else if (clamp(stage) == frontier(cleared)) (cleared + 1).coerceAtMost(36)
    else cleared            // تکرارِ مرحلهٔ قدیمی چیزی را جلو نمی‌برد
```

یعنی: پرش نیست، انتخابِ آزاد نیست، دروازه را نمی‌شود دور زد، و شکست در دروازه همان مرحله را باز نگه می‌دارد.

## ۳. ذخیره: Room از v2 به v3

- `HadafDatabase.SCHEMA_VERSION = 3`
- دو ستونِ افزایشی روی `exercise_definitions`:
  `cleared_stages INTEGER NOT NULL DEFAULT 0` و `current_stage INTEGER NOT NULL DEFAULT 1`
- `HadafMigrations.MIGRATION_2_3` با `ALTER TABLE … ADD COLUMN` (بدون بازنویسیِ جدول، بدون از دست رفتنِ جلسه‌ها)
- `HadafMigrations.ALL` و ثبت در `DatabaseModule` با `addMigrations(*HadafMigrations.ALL)`
- `CatalogAndLibraryDao.updateStageProgress(...)` که بار و مرحله را **با هم** می‌نویسد تا هرگز ناهمخوان نشوند
- `HadafRepository`:
  - `data class LadderPosition(exerciseId, clearedStages, stage, dials, isMaintenance)`
  - `observeLadderPosition` / `ladderPosition`
  - `recordStageOutcome(exerciseId, stage, passed)` → موقعیتِ تازه را برمی‌گرداند
  - `StageLadder.clearedFromPersisted(...)` ردیفِ قدیمی را می‌خواند: اول ستونِ نردبان، بعد مرحلهٔ قبلی، بعد سطحِ ۱–۱۰ بازنشسته، و هیچ‌وقت بیشتر از آنچه ردیف ثابت می‌کند مرحله نمی‌دهد.

> `core/database/schemas/…/3.json` با اولین build واقعی (Room + KSP) تولید می‌شود؛ در این محیط build ممکن نیست و فایلِ دست‌ساز اعتبار ندارد.

## ۴. رابط: `core/designsystem/.../StageLadderDeck.kt`

| کامپوننت | کار |
|---|---|
| `StagePathRail` | کلِ مسیر: ۶ فاز، ۶ گره، دروازهٔ مهرخورده، یک گرهٔ روشن، گره‌های نرسیده غیرقابل لمس |
| `StagePlate` | برگهٔ مرحلهٔ باز: سه قلاب + یک جملهٔ «چه چیزی از مرحلهٔ قبل سخت‌تر شد» + دکمهٔ شروع |
| `StageOutcomeCard` | حکمِ پایان جلسه: «مرحله پاک شد» / «آستانه رد نشد؛ همان مرحله باز می‌ماند» / «دست‌گرمی» |
| `StagePathBar` | مسیر به‌صورت یک نوارِ نازک برای سرصفحه و فوتر |
| `StageInlinePath` | یک ردیف در لیست: «تثبیت ۲ · ۸ از ۳۶» + نوار |

جاهایی که وصل شد:

- **خانه** — هر آیتمِ برنامهٔ امروز، مرحلهٔ بازِ همان پروتکل را با نوار نشان می‌دهد.
- **بینایی (Vision)** — `LaboratoryBriefingDeck` در حالتِ نردبان، اسلایدرِ آزاد را کنار می‌گذارد و `StagePlate` + `StagePathRail` را نشان می‌دهد؛ شروعِ جلسه بارِ مرحله را از `StageLadder.load(stage)` می‌گیرد؛ پایانِ جلسه با دقتِ اندازه‌گیری‌شده در برابر آستانهٔ همان مرحله داوری و در `recordStageOutcome` ثبت می‌شود.
- **مغز (Brain)** — همان الگو، با آستانه و ثبتِ مستقل.
- **تایپ (Type)** و **خواندن (Read)** — همان الگو کامل وصل شد: اسلایدرِ آزاد رفت، بارِ جلسه از مرحله می‌آید، داوری با آستانهٔ همان مرحله، و کارتِ حکم در گزارش.
- دست‌گرمی (Warm-up) همیشه یک پله زیرِ بارِ مرحله است و **هیچ مرحله‌ای باز نمی‌کند**.
- **حالا هر چهار آزمایشگاه** نردبان دارند: بینایی، مغز، تایپ، خواندن.

### صدا و لرزشِ گذار

`SynestheticAudioHaptics` چهار نشانهٔ تازه گرفت، همه با PCMِ قطعیِ ۴۴٫۱ کیلوهرتز (بدون فایل صوتی):

| نشانه | مدت | فرم |
|---|---|---|
| `STAGE_OPENED` | ۸۰ م‌ث | گلیساندوی صعودی G4 → D5 با حملهٔ نرم |
| `GATE_SEALED` | ۱۵۰ م‌ث | بدنهٔ برنزی D3+A3 + جرقۀ فلزیِ کوتاه |
| `STAGE_CLEARED` | ۱۹۰ م‌ث | آرپژ سه‌پله C5 → E5 → G5 |
| `STAGE_HELD` | ۹۵ م‌ث | سقوطِ پردهٔ کوچک E4 → C4، خفه و بی‌آزار |

لرزش هم الگو گرفت: دروازه یک الگوی دوضربه‌ای، پاک‌شدن یک الگوی سه‌ضربه‌ای صعودی، و «نگه‌داشته شد» فقط یک تیک — هرگز وزوزِ شکست. اگر دستگاه amplitude control نداشته باشد، به تیک برمی‌گردد.

جای فراخوانی: در چهار آزمایشگاه، `LaunchedEffect` روی `state.stage` و `state.activeStage` (لحظهٔ دیدنِ مرحله) و روی `state.lastStagePlayed` (لحظهٔ داوری). یعنی صدا فقط دو بار در هر مرحله حرف می‌زند.

## ۵. اثبات: واقعاً اجرا شد، نه ادعا

در این محیط `gradle`، `kotlinc` و Android SDK نیست؛ ولی `domain:psychometrics` یک ماژولِ **Kotlin/JVM خالص** است. با یک JRE و کامپایلرِ Kotlin (بستهٔ npm `kotlin-compiler`، که همان `kotlin-compiler.jar` است) کلِ ماژول کامپایل شد و تست‌ها اجرا شدند:

```bash
bash tools/ladder-check/run.sh
# · compiling domain/psychometrics (main)…
# · compiling StageLadderTest…
# · running…
# ---- 22 tests, 22 passed, 0 failed
```

۲۲ تست، همه سبز: ۳۶ مرحله، ۶ دروازه، یکنواییِ آستانه، دروازهٔ سخت‌تر از پلهٔ قبل، محورِ متحرک در هر مرحله، قفلِ ترتیبی، پیشرویِ دقیقاً یک‌مرحله‌ای، توقف روی شکست، مهاجرتِ ۲۵→۳۶ و ۱–۱۰→۳۶، نام‌گذاریِ فارسی/انگلیسی، و اعدادِ فارسی.

آنچه **کامپایل نشده**: لایه‌های Compose و Room (نیازمند Android SDK، KSP و Compose compiler). آن‌ها با بازبینیِ دستی و توازنِ ساختاری بررسی شده‌اند، نه با build.

## ۶. آنچه هنوز نشده (صادقانه)

1. **بدون امولاتور** تصویرِ صفحه از اپِ Kotlin نداریم؛ تصاویرِ `design-previews/v11.0/` از نمونهٔ HTML‌اند و تصویرِ همین سه سطحِ تازه باید با build روی ماشینِ شما گرفته شود.
2. **ماسکِ مراقبت** و **ساعتِ ۲۵۰/۹۰۰ م‌ثی** در UI ساخته شده‌اند، ولی موتور هنوز حالتِ `masked` و `progress` را ست نمی‌کند؛ اتصالش یک فیلد در `BrainTrialSpec.DualVigilanceTrial` می‌خواهد.
3. `3.json` اسکیمای Room و اجرای Gradle باید روی ماشینِ دارای Android SDK انجام شود.
4. بازطراحیِ گرافیک برای **هفت سطحِ باقی‌مانده** (MOT، تمایز، UFOV، ماتریس الگو، نشانه‌دهی توجه، کرسی، N-Back/استروپ/فلنکر) انجام نشده؛ سه سطحی که انتقاد روی آن‌ها بود بازنویسی شد.

## ۷. گامِ بعد

اتصالِ نردبان به تایپ/خواندن، بازطراحیِ گرافیکِ سه موتورِ باقی‌مانده، و لایهٔ صدا/لرزشِ گذارِ مرحله — به همین ترتیب.
