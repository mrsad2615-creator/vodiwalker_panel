# DYNOVA — Premium Cyber Companion & Dynamic Island (Android)

مخزن رسمی توسعهٔ مرحله‌ای برنامهٔ اندروید **DYNOVA** بر مبنای سورس تأییدشدهٔ **۶.۴.۵** و مراحل بازیابی‌شدهٔ **LUNA**.

> **وضعیت فعلی:** بازیابی و ثبت تاریخچه انجام شده است. `HEAD` روی جدیدترین سورس بازیابی‌شده (`luna-phase1-checkpoint-unverified`) قرار دارد. هنوز در محیط بازیابی build، تست واحد، lint یا تست دستگاه واقعی اجرا و تأیید **نشده** است.

## ساختار مخزن
- `dynova/` — ریشهٔ پروژهٔ Gradle اندروید (برنامه و ماژول‌ها را از این پوشه در Android Studio باز کنید).
- `references/` — تصویر اصلی انتخاب‌شدهٔ کاربر `LUNA_SELECTED.png` (پس‌زمینهٔ سبز، ۱۰۲۴×۱۵۳۶) و ۷ تصویر مفهومی مرجع.
- `reports/` — گزارش حسابرسی تاریخی (`comprehensive-audit-fa.txt`); ادعاهای آن را با سورس واقعی تطبیق دهید.
- `historical_character_lab_01_partial/` — پشتیبان ناقص و تاریخی Character Lab ۰.۱؛ مبنای توسعه **نیست**.
- `README-HANDOFF-FA.md` — راهنمای انتقال اصلی.
- `docs/recovery/RECOVERY-MANIFEST.md` — سند منشأ، هش SHA-256 همهٔ بسته‌ها، تاریخچهٔ کامیت‌ها و محدودیت‌های آزمون‌نشده.
- `docs/handoff/` — دستور شروع دریافتی از کاربر (فایل دریافتی در انتهای جملهٔ آخر ناقص بود).

## تاریخچهٔ بازیابی‌شده (تگ‌ها)
| تگ | شرح | زمان آرشیو (UTC) |
|---|---|---|
| `v6.4.5-alpha.1-recovered` | مبنای سالم و تطبیق‌داده‌شدهٔ ۶.۴.۵ + منابع Handoff | 2026-12-01 22:15:20 |
| `luna-preview-wip-recovered` | افزودن LUNA Studio اولیه و تنظیمات پایدار | 2026-12-02 10:00:20 |
| `flagship-wip-recovered` | حذف پس‌زمینهٔ سبز و تست‌های تنظیمات LUNA | 2026-12-02 10:57:34 |
| `luna-phase1-checkpoint-unverified` | استفاده از `luna_selected.png` شفاف + توقف حرکت در پس‌زمینه/باتری (**HEAD**) | 2026-12-02 14:41:27 |

برای دیدن تفاوت مبنای ۶.۴.۵ تا آخرین WIP:
```bash
git diff v6.4.5-alpha.1-recovered..luna-phase1-checkpoint-unverified -- dynova/
```

## پیش‌نیاز ساخت (هنوز اجرا نشده)
- JDK 17 یا 21 و Android SDK Platform 35 / Build-Tools 35
- دسترسی شبکه به مخازن Google Maven و Maven Central برای وابستگی‌های Gradle 8.9 / AGP 8.7.3 / Kotlin 2.0.21

```bash
cd dynova
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :testing:testDebugUnitTest :app:lintDebug
```

## مرزهای صادقانه
- سورس کامل **Character Lab 0.3** و اصلاح DEX مربوط به `DynovaIslandCapsuleKt` در هیچ بستهٔ سورسی موجود نیست؛ فقط APKهای ۰.۱/۰.۲/۰.۳ در Dropbox باقی مانده‌اند. ریسک `VerifyError` روی POCO با Android 12 تا زمان حسابرسی DEX و تست دستگاه باقی است.
- حرکت فعلی LUNA فقط بزرگ‌نمایی ملایم یک تصویر ثابت است، **نه انیمیشن فریم‌واقعی**.
- انتخاب `allowBackup=true` و قابلیت‌های موجود ۶.۴.۵ دست‌نخورده حفظ شده‌اند.
