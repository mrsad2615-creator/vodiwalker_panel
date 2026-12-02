# راهنمای تصاویر طراحی رابط کاربری و معماری سورس کد هدف (HADAF v2.0.0)

این پوشه شامل تصاویر طراحی با کیفیت بالا (`1080×2280` و نمای کلی پانورامای `2640×1680`) از تمامی بخش‌ها و آزمایشگاه‌های اپلیکیشن **هدف (HADAF v2.0.0)** است:

| فایل تصویر | بخش و توضیح طراحی |
|---|---|
| `00_HADAF_v2_Full_Design_Overview.png` | نمای کلی پانورامای ۶ صفحه اصلی و بخش‌های چهارگانه |
| `01_Home_Hub_FA.png` | صفحه خانه، کارت آمادگی ذهنی روزانه، بخش‌های چهارگانه و برنامه پیشنهادی |
| `02_Vision_Lab_UFOV_DirectTouch.png` | بخش بینایی و توجه: تمرین گسترش میدان دید پیرامونی (UFOV) با لمس مستقیم |
| `03_Vision_MOT_Tracking.png` | بخش بینایی و توجه: ردیابی چندگانه اشیاء متحرک (MOT) با فیزیک برخورد زنده |
| `04_Type_Lab_Persian_Sprint.png` | بخش تایپ هوشمند: تایپ زمان‌دار فارسی، نیم‌فاصله هوشمند و نقشه گرمایی کلیدها |
| `05_Read_Lab_RSVP_SpeedReader.png` | بخش تندخوانی و درک: نمایش تک‌واژه‌ای (RSVP) با چسبندگی صحیح حروف فارسی و آزمون درک مطلب |
| `06_Brain_Lab_DualNBack_and_Stroop.png` | بخش تمرکز و حافظه: جریان خودکار Dual 2-Back و آزمون رنگ استروپ ۴ رنگ |
| `07_Analytics_Progress_Center.png` | بخش آمار و پیشرفت: نمودار راداری ۴ مهارت، روند زمانی امتیازها و تاریخچه تمرین‌ها |
| `08_Plan_and_Offline_Settings.png` | بخش برنامه ۷ روزه و تنظیمات آفلاین (پشتیبان‌گیری رمزنگاری‌شده AES-256-GCM) |

---

## ساختار ماژول‌های کد سورس (۱۶ ماژول Gradle)

- `app/` — نقطه ورود برنامه، ناوبری ۴ تب، صفحه خوش‌آمدگویی (`SleekWelcomeScreen`) و تزریق وابستگی Hilt
- `core/designsystem/` — سیستم طراحی `NexusTheme`، فونت‌های آفلاین وزیرمتن (`vazirmatn_wght.ttf`)، کامپوننت‌های مشترک، نمودارها و کانتینر قفل فضایی `SpatialLtrContainer`
- `core/chronometry/` — موتور زمان‌سنجی یکنواخت نانوثانیه‌ای (`ChronometricEngine`)
- `core/database/` — پایگاه داده آفلاین Room نسخه ۲ (`۱۹` جدول + اسکیمای کامل در `schemas/` + پشتیبان‌گیری تراکنشی `TransactionalBackupManager`)
- `core/security/` — موتور رمزنگاری آفلاین `AES-256-GCM` با مشتق‌سازی کلید `PBKDF2-HMAC-SHA256`
- `domain/psychometrics/` — کاتالوگ ۳۱ تمرین دوزبانه (`HadafScientificCatalog`)، موتورهای سایکوفیزیک (`QUEST+`، `d'`، `EZ-Diffusion`)، ژنراتورهای تمرین، تندخوانی و تحلیلگر تایپ فارسی به همراه تست‌های واحد
- `feature/home/` — صفحه خانه و شروع سریع تمرین روزانه (`HomeNexusHubScreen`)
- `feature/vision/` — آزمایشگاه بینایی و توجه (`۷` بازی تعاملی شامل UFOV لمسی و MOT)
- `feature/type/` — آزمایشگاه تایپ هوشمند فارسی و انگلیسی (`۹` بازی تعاملی با کیبورد خودکار و نقشه گرمایی کلیدها)
- `feature/read/` — آزمایشگاه تندخوانی و درک مطلب (`۷` بازی تعاملی با RSVP و آزمون درک مطلب)
- `feature/brain/` — آزمایشگاه تمرکز، حافظه کاری و استدلال (`۸` بازی تعاملی شامل Dual N-Back خودکار و استروپ ۴ رنگ)
- `feature/analytics/` — داشبورد نمودارهای پیشرفت و تاریخچه (`PerformanceCenterScreen`)
- `feature/assessment/` — آزمون تعیین سطح اولیه ۴ دقیقه‌ای (`StandardizedAssessmentScreen`)
- `feature/library/` — کتابخانه متون فارسی و انگلیسی آفلاین و برنامه ۷ روزه (`ScientificLibraryAndPlannerScreen`)
- `feature/settings/` — تنظیمات زبان، تم (تاریک، روشن، AMOLED) و پشتیبان‌گیری آفلاین (`DataSovereigntySettingsScreen`)
- `benchmark/` — بنچمارک Macrobenchmark زمان راه‌اندازی و نرخ فریم
- `docs/` — ۱۸ سند فنی معماری، دیتابیس، امنیت و سایکوفیزیک
