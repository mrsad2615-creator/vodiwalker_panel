# سند بازیابی و منشأ (Recovery Manifest) — DYNOVA
تاریخ بازیابی: 2026-12-04 (UTC)

## ۱. منشأ بسته‌ها و اثرانگشت‌ها
همهٔ ZIPهای زیر با `zipfile.testzip()` (بررسی CRC تمام ورودی‌ها) سالم بودند؛ مسیر ناامن (`..` یا مسیر مطلق)، symlink، keystore، `local.properties` یا کلید خصوصی در آن‌ها یافت نشد.

| نقش | فایل | منبع | اندازه (بایت) | SHA-256 |
|---|---|---|---:|---|
| Handoff رسمی | `DYNOVA - Source v6.4.5 + LUNA - Development Handoff.zip` | Google Drive `1k2ScGyPZBDrjcogf_3wHEeDZBK1sIwRi` | 21,630,734 | `cbd7dd0826d7ec519bb4971c9fabe3e82192efafe561f8e797d342c647714871` |
| مبنای ۶.۴.۵ | `DYNOVA-v6.4.5-alpha.1-source.zip` | Dropbox rev `0166199dcb325ee0000000304e90c93` | 1,118,081 | `bdfcb5d85816c9320232c5d4c2161c5aee86cb8c551aff204730aa8d8b1ee433` |
| WIP مرحلهٔ ۱ | `DYNOVA-LUNA-preview-source-wip.zip` | Dropbox rev `01661a3b5f0488b0000000304e90c93` | 1,719,569 | `a9847347d948dce447449267d21c65b744bd0cafe98e3869040315f911472607` |
| WIP مرحلهٔ ۲ | `DYNOVA-flagship-work-in-progress-source.zip` | Dropbox rev `01661a482a86aa8000000304e90c93` | 1,723,509 | `22f2d5fadae128135e5d130c39c566cf30445b38f913702f1e62152e91381194` |
| WIP مرحلهٔ ۳ (جدیدترین) | `DYNOVA-LUNA-phase1-checkpoint-unverified.zip` | Dropbox rev `01661a7a357b7520000000304e90c93` | 1,488,436 | `bbe029054f2e98bd3f7e25462b0c4168c876c05d882a3395f7594c90ac443a0b` |

**تطبیق دوتایی:** محتوای `dynova/` در بستهٔ Handoff با `DYNOVA-v6.4.5-alpha.1-source.zip` در تمام ۱۶۴ فایل کاملاً یکسان است. هش مبنا نیز با هش ثبت‌شده در `README-HANDOFF-FA.md` برابر است.
**کشف مهم:** سه بستهٔ WIP در `README-HANDOFF-FA.md` «غیرقابل بازیابی» فرض شده بودند، اما در ریشهٔ Dropbox سالم موجود بودند و اکنون در تاریخچهٔ گیت ثبت شده‌اند.

## ۲. روش بازسازی گیت
- برای هر مرحله، تاریخ نویسنده (Author Date) برابر `server_modified` آرشیو در Dropbox و تاریخ ثبت (Committer Date) برابر زمان بازیابی تنظیم شد.
- در هر کامیت، تمام فایل‌های `dynova/` پیش از ثبت با SHA-256 تک‌تک فایل‌های آرشیو مقایسه شدند (صفر اختلاف).
- فقط فایل‌های موقت کامپایلر (`.kotlin/sessions/*.salive`) حذف شدند و بیت اجرایی `dynova/gradlew` فعال شد.
- فایل `LUNA-PREVIEW-NOTES.md` که در مرحلهٔ `flagship-wip` حذف شده بود، برای حفظ شواهد در `docs/recovery/LUNA-PREVIEW-NOTES-archived.md` نگهداری شد.

## ۳. دارایی LUNA
- اصل تصویر کاربر: `references/LUNA_SELECTED.png` — ۱۰۲۴×۱۵۳۶، RGB با پس‌زمینهٔ سبز (۱,۷۱۲,۰۱۵ بایت؛ SHA-256 آغازین `ce0a972991aa2f90…`). اصل تصویر دست‌نخورده حفظ شده است.
- دارایی فعلی برنامه در HEAD: `dynova/presentation/src/main/res/drawable-nodpi/luna_selected.png` — ۵۱۲×۷۶۸، RGBA با پس‌زمینهٔ حذف‌شده (۳۳۴,۱۰۸ بایت).
- در مرحلهٔ حسابرسی بصری باید کیفیت لبه‌ها (هالهٔ سبز احتمالی در موها)، برش نوک گوش‌ها در لبهٔ بالایی تصویر اصلی و افت رزولوشن ۵۱۲×۷۶۸ نسبت به اصل ۱۰۲۴×۱۵۳۶ بررسی شود.

## ۴. موارد آزمون‌نشده و شکاف‌های باقی‌مانده
1. **Build / Test / Lint:** در محیط بازیابی فعلی JDK و Android SDK نصب نیست و خروجی اینترنت به مخازن Google/Maven محدود است؛ بنابراین هیچ build یا تستی هنوز اجرا و پاس نشده است.
2. **Character Lab 0.3 و VerifyError:** سورس ۰.۳ و اصلاح `DynovaIslandCapsuleKt` موجود نیست. تغییرات WIP روی `overlay/` اعمال نشده‌اند؛ بررسی ثبات Composableهای بزرگ و DEX روی API 31 الزامی است.
3. **APKهای موجود در Dropbox (فقط مرجع باینری، وارد گیت نشده‌اند):**
   - `DYNOVA-Character-Lab-0.1-debug.apk` (28,443,626 B)
   - `DYNOVA-Character-Lab-0.2-diagnostic.apk` (26,719,246 B)
   - `DYNOVA-Character-Lab-0.3-fix.apk` (27,067,198 B)
   - نسخه‌های قدیمی‌تر `v6.4.4` تا `v6.4.8-alpha.1-internal` و `1.0.0`–`1.2.0-fa`
4. **حریم خصوصی:** `allowBackup=true` طبق انتخاب کاربر حفظ شده است و باید اثر آن بر تاریخچهٔ اعلان‌ها/تنظیمات مستند شود.
