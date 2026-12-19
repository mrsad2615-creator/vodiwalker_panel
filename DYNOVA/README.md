# DYNOVA — Premium Cyber Companion & Dynamic Island (Android)

مخزن توسعهٔ مرحله‌ای برنامهٔ اندروید **DYNOVA** بر مبنای سورس تأییدشدهٔ **۶.۴.۵** (`6.4.5-alpha.1`) و مراحل بازیابی‌شدهٔ **LUNA**.

> **وضعیت تأییدشده (۲۰۲۶-۱۲-۰۴):** تاریخچهٔ کامل بازیابی و روی شاخهٔ `arena/ad705d32-vodiwalker-panel` ثبت شده است.
> - **مرحلهٔ ۲ (سبز):** کامیت **`c90f584`** — [اجرای CI #47441746197](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/47441746197): `assembleDebug` ✅، **۱۸۵/۱۸۵** تست واحد ✅ در ۴۶ سوئیت، `lintDebug` ✅ با ۰ خطا و ۴۱ هشدار.
> - **مرحلهٔ ۳ (سبز — تفکیک پنل موسیقی/اعلان بازشده + مستثنای بکاپ تاریخچهٔ اعلان/OTP با تأیید کاربر):** کامیت **`f0a03ea`** — [اجرای CI #47478136590](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/47478136590): `assembleDebug` ✅ (`26,637,674` B، SHA-256 `1bb46e5ee6a10f633f7ee51363fe42a21dbc7be3d6c99c2a2860cdaa609802e2`)، **۱۸۶/۱۸۶** تست واحد ✅ در ۴۷ سوئیت، `lintDebug` ✅ با ۰ خطا و ۴۱ هشدار.

## ساختار مخزن
- `dynova/` — ریشهٔ پروژهٔ Gradle اندروید (۱۳ ماژول؛ این پوشه را در Android Studio باز کنید).
- `references/` — تصویر اصلی انتخاب‌شدهٔ کاربر `LUNA_SELECTED.png` (پس‌زمینهٔ سبز، ۱۰۲۴×۱۵۳۶؛ فقط مرجع تاریخی) و ۷ تصویر مفهومی مرجع. تصویر استفاده‌شده در برنامه (`presentation/src/main/res/drawable-nodpi/luna_selected.png`) پاک‌سازی سبز و دارای حاشیهٔ امن بالا است (512×784).
- `reports/` — `phase1-audit-and-privacy-fa.md` (گزارش بازرسی فاز ۱: مانیفست، حریم خصوصی، بکاپ، LUNA، تفکیک کپسول و نتایج واقعی CI) و گزارش تاریخی `comprehensive-audit-fa.txt`.
- `historical_character_lab_01_partial/` — پشتیبان ناقص و تاریخی Character Lab ۰.۱؛ مبنای توسعه **نیست**.
- `README-HANDOFF-FA.md` — راهنمای انتقال اصلی.
- `docs/recovery/RECOVERY-MANIFEST.md` — سند منشأ، هش SHA-256 بسته‌های منبع و محدودیت‌های آزمون‌نشده.
- `.github/workflows/dynova-baseline.yml` و `.github/scripts/dynova_ci_report.py` — اجرای ساخت/تست/Lint با `pipefail`، هیپ ۴GB فقط در CLI دیمون CI، و انتشار گزارش ماشین‌خوان (شمارش JUnit/Lint، دم لاگ خطا، حجم و SHA-256 APK) روی کامنت کامیت.

## تاریخچهٔ بازیابی‌شده در همین شاخه (`arena/ad705d32-vodiwalker-panel`)
| کامیت | شرح | زمان کامیت (UTC) |
|---|---|---|
| `ed5a516` | مبنای سالم و تطبیق‌داده‌شدهٔ ۶.۴.۵ + منابع Handoff | 2026-12-01 22:15:20 |
| `7985d4c` | افزودن LUNA Studio اولیه و تنظیمات پایدار | 2026-12-02 10:00:20 |
| `78928ab` | حذف پس‌زمینهٔ سبز و تست‌های تنظیمات LUNA | 2026-12-02 10:57:34 |
| `326492b` | استفاده از `luna_selected.png` شفاف + توقف حرکت در پس‌زمینه/باتری | 2026-12-02 14:41:27 |
| `1f2f55b` | مانیفست بازیابی، راهنمای مخزن و یادداشت‌های بایگانی handoff | 2026-12-04 20:30:01 |

برای دیدن تفاوت مبنای ۶.۴.۵ تا آخرین نقطهٔ بازیابی WIP (از ریشهٔ مخزن):
```bash
git diff ed5a516..1f2f55b -- DYNOVA/dynova/
```

## پیش‌نیاز و دستور ساخت
- JDK 17 و Android SDK Platform 35 / Build-Tools 35
- دسترسی به Google Maven و Maven Central (Gradle 8.9 / AGP 8.7.3 / Kotlin 2.0.21 / Compose BOM 2024.10.01)

```bash
cd DYNOVA/dynova
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :testing:testDebugUnitTest
./gradlew --no-daemon :app:lintDebug
```
- `gradle.properties` محلی عمداً کم‌مصرف نگه داشته شده است (`-Xmx1024m`، ۱ worker). روی رانر CI حافظه فقط از طریق فلگ خط فرمان افزایش می‌یابد:
  `./gradlew --no-daemon "-Dorg.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8" --max-workers=4 <task>`

## مرزهای صادقانه
- **POCO Android 12 (API 31) / `VerifyError`:** سورس اصلاح Character Lab 0.3 در هیچ بستهٔ منبعی موجود نبود. ریشهٔ `DynovaIslandCapsule`، هر ۷ شاخهٔ `CompactCapsuleContent`، `ExpandedMusicContent` و `ExpandedNotificationContent` بدون تغییر رفتار به واحدهای کوچک تفکیک شدند تا فشار رجیستر DEX کاهش یابد؛ با این حال تست‌های JVM/Robolectric وریفایر ART را اجرا **نمی‌کنند** و **رفع قطعی `VerifyError` تا نصب و آزمون روی دستگاه فیزیکی POCO با Android 12 (API 31) تأیید نشده است**.
- **APK دیباگ ≠ ریلیز:** خروجی CI با پسوند `.lunapreview` و امضای دیباگ است؛ keystore ریلیز در مخزن عمومی وجود ندارد و بیلد release امضا نشده است.
- **LUNA:** حرکت فعلی فقط بزرگ‌نمایی ملایم یک تصویر ثابت است، **نه انیمیشن فریم‌واقعی**؛ لباس‌ها، حالات چهره و اتصال لونا به جزیرهٔ شناور هنوز پیاده‌سازی نشده‌اند.
- **پشتیبان‌گیری:** `android:allowBackup="true"` برای حفظ تنظیمات کاربر فعال مانده است؛ با تصمیم کاربر، فایل تاریخچهٔ اعلان/OTP (`notification_history_v2.json` و فایل‌های موقت `.new`/`.bak`) در `backup_rules.xml` و `data_extraction_rules.xml` از بکاپ ابری و انتقال گوشی‌به‌گوشی مستثنا شده است. بکاپ‌های ابری گرفته‌شده *پیش* از این نسخه با نصب نسخهٔ جدید حذف نمی‌شوند.
