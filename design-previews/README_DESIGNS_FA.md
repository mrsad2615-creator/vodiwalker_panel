# راهنمای تصاویر طراحی پرچمدار و معماری سورس کد هدف (HADAF v5.0.0 — NEXUS CORE)

این پوشه شامل ۹ رندر سوپرسامپل ۲ برابری (`2x SSAA`) با کیفیت بالا (`900×1860` و نمای کلی پانورامای `2400×1500`) از هر دو پوسته **ابسیدین تیره (Obsidian Dark)** و **عاج تحریری گرم (Warm Editorial Ivory)** در نسخه **HADAF v5.0.0** است:

| فایل تصویر | بخش و مشخصات کالیبراسیون نسخه ۵.۰ |
|---|---|
| `00_HADAF_v2_Full_Design_Overview.png` | پانورامای کامل ۸ صفحه اصلی هدف v5.0.0 با کنتراست تأییدشده WCAG 2.2 AA/AAA |
| `01_Home_Hub_FA.png` | مرکز فرماندهی نکسوس (ابسیدین): شاخص آمادگی کالیبره، باتری ۴ مرحله‌ای، بنتوی ۴ آزمایشگاه و رادار شناختی |
| `02_Vision_Lab_UFOV_DirectTouch.png` | آزمایشگاه بینایی (عاج تحریری گرم): میدان دید مفید پیرامونی ۸ قطاعی (UFOV) با کنتراست ۱۵.۶:۱ |
| `03_Vision_MOT_Tracking.png` | تعقیب چندهدف هم‌زمان ۶۰ هرتز (Pylyshyn MOT) در قرنطینه کرونومتریک VSYNC + پشتیبانی کاهش حرکت |
| `04_Type_Lab_Persian_Sprint.png` | آزمایشگاه تایپ فارسی، کلید نیم‌فاصله استاندارد و نقشه حرارتی واقعی دقت و تأخیر کلیدها (IKI ms) |
| `05_Read_Lab_RSVP_SpeedReader.png` | تندخوانی کانونی ORP RSVP، کارت‌های ۴گزینه‌ای چندخطی تصادفی و گاردریل ضدسرخوانی ERR |
| `06_Brain_Lab_DualNBack_and_Stroop.png` | آزمایشگاه ذهن: ماتریس Dual 3-Back، استدلال قیاسی بدون اسپویلر و بازداری پاسخ Flanker No-Go |
| `07_Analytics_Progress_Center.png` | هوش تحلیلی، نمودار روند تعاملی QUEST+، ماتریس پیوستگی ۲۸ روزه و دسترس‌پذیری صفحه‌خوان |
| `08_Plan_and_Offline_Settings.png` | برنامه‌ریز تطبیقی ۷ روزه، اسلایدرهای دوجهته RTL و گاوصندوق رمزنگاری آفلاین AES-256-GCM |

---

## ساختار ۱۶ ماژول Gradle در نسخه v5.0.0

- `app/` — نقطه ورود برنامه (`versionCode = 50000`, `versionName = "5.0.0"`)، ناوبری ۴ تب، پذیرش دسترس‌پذیر و Hilt
- `core/designsystem/` — سیستم طراحی کالیبره `NexusTheme` نسخه ۵، محاسبه خودکار کنتراست `NexusColorMath.optimalOnColor`، ۲۰ آیکون برداری `NexusVectorIcon`، کارت ۴گزینه‌ای `PsychometricQuestionOptionCard` و اسلایدر دوطرفه RTL
- `core/chronometry/` — موتور زمان‌سنجی یکنواخت نانوثانیه‌ای (`ChronometricEngine`)
- `core/database/` — پایگاه داده آفلاین Room نسخه ۲ (`۱۹` جدول + پشتیبان‌گیری تراکنشی `TransactionalBackupManager`)
- `core/security/` — موتور رمزنگاری آفلاین `AES-256-GCM` با مشتق‌سازی کلید `PBKDF2-HMAC-SHA256`
- `domain/psychometrics/` — کاتالوگ ۳۱ پروتکل دوزبانه، بانک پرسش‌های درک مطلب متوازن و جایگشت‌پذیر، ۱۶ قیاس منطقی بدون اسپویلر همراه با تشریح صوری، و موتورهای سایکوفیزیک (`QUEST+`، `d'`، `EZ-Diffusion`)
- `feature/home/` — مرکز فرماندهی نکسوس (`HomeNexusHubScreen`)
- `feature/vision/` — آزمایشگاه بینایی (`۷` پروتکل تعاملی با دکمه اصلاح Undo استاندارد ۴۸dp)
- `feature/type/` — آزمایشگاه تایپ (`۹` پروتکل با تله‌متری واقعی دقت هر کلید و میانگین IKI ms)
- `feature/read/` — آزمایشگاه تندخوانی (`۷` پروتکل با آزمون ۴گزینه‌ای تصادفی، نمایش تشریح پاسخ و گاردریل ERR)
- `feature/brain/` — آزمایشگاه ذهن (`۸` پروتکل شامل استروپ سازگار با پوسته، سوئیچ قاعده و قیاس بدون اسپویلر)
- `feature/analytics/` — داشبورد تحلیلی و ماتریس ۲۸ روزه (`PerformanceCenterScreen`)
- `feature/assessment/` — باتری ارزیابی استاندارد ۴ مرحله‌ای واقعی (`StandardizedAssessmentScreen`)
- `feature/library/` — برنامه‌ریز تطبیقی ۷ روزه و تک‌نگاری‌های علمی (`ScientificLibraryAndPlannerScreen`)
- `feature/settings/` — تنظیمات پوسته، دسترس‌پذیری و گاوصندوق رمزنگاری‌شده (`DataSovereigntySettingsScreen`)
- `benchmark/` — بنچمارک Macrobenchmark زمان راه‌اندازی و نرخ فریم
