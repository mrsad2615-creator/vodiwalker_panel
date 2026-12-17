# پروژهٔ مستقل مهندسی شاد (SHAD)

این پوشه شامل پیش‌نمایش مستقل و ابزارهای ساخت نسخهٔ گرافیکی Android شاد است؛ فایل‌ها و APKهای پیشین مخزن دست‌نخورده‌اند. پیش‌نمایش React نسخهٔ رسمی شاد نیست و به سرور وصل نمی‌شود. خروجی Android واقعی در راهنمای نسخهٔ گرافیکی مشخص شده و با امضای مستقل ارائه می‌شود.

## وضعیت فعلی — ۱۴ دسامبر ۲۰۲۶

- بازار و مایکت نسخهٔ عمومی **۴.۰.۱** را نشان می‌دهند؛ نسخهٔ Android از فروشگاه‌ها و منابع عمومی شناسایی شد. شواهد: [منابع](research/README.md) و [JSON](research/sources.json).
- لینک رسمی احتمالی: `https://shad.ir/static/apk/Shad_v4_0_1.apk`؛ ابزار وب برای لینک APK خطای HTTP 500 داد. نسخهٔ عمومی ۴.۰.۱ از Farsroid و AndroidHA دریافت شد و فایل‌های یکسان ممیزی شدند؛ منشأ ناشر به‌صورت مستقل تأیید نشده است.
- APKهای موجود در ریشهٔ مخزن (`DYNOVA-motion-demo.apk` و `NEUROX-sense-debug.apk`) مربوط به شاد نیستند و برای تحلیل هدف استفاده نشدند.
- ابزار ممیزی APK و پچ گرافیکی آماده‌اند؛ ۱۶ تست Python موفق بودند. Java محلی برای امضا موجود است؛ SDK/ADB/emulator محلی موجود نیست، اما تست نصب و راه‌اندازی آفلاین روی Android 11/API 30 در GitHub Actions موفق بود.
- مستندات شامل ۳۳ منبع، ۱۸ قابلیت و ۱۶ صفحهٔ پیش‌نمایش مستقل است؛ تصاویر عمومی بازار نیز برای مبنای تصویری جدید ثبت شده‌اند. این‌ها تأیید رفتار APK نیستند.
- پیش‌نمایش پیش‌فرض اکنون «طراحی پیشنهادی» است؛ در دسکتاپ، مرجع بازار کنار آن قرار دارد و در موبایل با دکمهٔ «مرجع بازار» در دسترس است. حالت «مقایسه» مرجع را با بازسازی تعاملیِ بدون تغییر ظاهری کنار هم نشان می‌دهد. پیش‌نمایش مستقل قبلی فقط با `?mode=lab#/home` در دسترس است. داده‌ها ساختگی و محلی‌اند؛ اسکلت مستقل Android نیز آماده اما ساخته نشده است.
- نسخهٔ اصلاح‌شدهٔ مستقل Android با شناسهٔ `ir.medu.shad.graphics` برای نصب کنار نسخهٔ رسمی آماده است: [راهنما و حدود تأیید](docs/android-graphics-standalone.md) و [دانلود مستقیم APK مستقل v7](https://github.com/mrsad2615-creator/vodiwalker_panel/releases/download/shad-graphics-v4.0.1-standalone-v7-final/Shad_4.0.1_Graphics_Standalone_v7.apk). [تست آفلاین Android 11](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/50078021530) نصب هم‌زمان، خانه و انتخاب تب پیام‌رسان با دادهٔ مصنوعی را تأیید کرد؛ ورود واقعی، پیام زنده، push و رسانه تأیید نشده‌اند.
- [راهنمای انتشار تاریخی](docs/android-graphics-release.md) و [لینک قدیمی](https://github.com/mrsad2615-creator/vodiwalker_panel/releases/download/shad-graphics-v4.0.1-download/Shad_4.0.1_Graphics.apk) بدون تغییر باقی مانده‌اند؛ آن خروجی شناسهٔ رسمی `ir.medu.shad` دارد و جایگزین نسخهٔ مستقل نیست. نسخهٔ رسمی یا داده‌های آن را برای نصب نسخهٔ مستقل حذف نکنید.

## اجرای پیش‌نمایش

از ریشهٔ مخزن:

```bash
npm install
npm run dev
```

آدرس پیش‌نمایش محیط: `http://localhost:5173` (فقط برای توسعه محلی؛ در Arena از Live Preview استفاده کنید). سرور روی `0.0.0.0` و پورت `5173` اجرا می‌شود و Host پیش‌نمایش را می‌پذیرد.

```bash
npm test
npm run build
npm run test:e2e  # پس از اجرای سرور؛ Chromium همراه بسته نصب می‌شود
```

برای مرورگر در Linux، تست E2E کتابخانه‌های NSS همراه بستهٔ Chromium را در `/tmp` استخراج می‌کند؛ هیچ دسترسی شبکه‌ای در زمان اجرای پیش‌نمایش لازم نیست. فونت فارسی از npm بسته‌بندی شده است.

## ممیزی APK

```bash
python3 -m venv .venv
.venv/bin/pip install -r shad-project/tools/requirements.txt
.venv/bin/python shad-project/tools/apk_audit.py /path/to/authorized.apk --deep --output shad-project/evidence/working/audit.json
python3 -m unittest discover -s shad-project/tools -p 'test_*.py' -v
```

خروجی شامل SHA-256، اندازه، ساختار ZIP/local header، CRC، DEX، ABI، امضای قابل بررسی و Manifest اختیاری است. ابزار به‌صورت پیش‌فرض چیزی استخراج یا اجرا نمی‌کند. کد خروج ۲ برای خطای ساختاری/نام ناامن یا تکراری و کد ۳ برای عدم تطابق مرجع صریح است. هیچ فایل ناشناس را رسمی معرفی نمی‌کند. برای تأیید کامل امضا، `apksigner` رسمی Android توصیه می‌شود؛ ابزار Python جایگزین محدود برای v1/v2 و بخشی از v3 است.

## نقشهٔ خروجی‌ها

- [راهنمای نسخهٔ مستقل اصلاح‌شده Android و دانلود](docs/android-graphics-standalone.md)
- [راهنمای انتشار تاریخی Android](docs/android-graphics-release.md)
- [گزارش مهندسی معکوس و وضعیت شواهد](docs/reverse-engineering.md)
- [فهرست قابلیت‌ها](docs/features.md) / [CSV](docs/features.csv)
- [مبنای تصویری رسمی عمومی و منابع تصاویر](docs/visual-baseline.md)
- [فهرست صفحات و مستند مستقل هر صفحه](docs/screens/README.md)
- [معماری مستقل و ماژول‌ها](docs/architecture.md)
- [شبکه، ذخیره‌سازی و امنیت در محدودهٔ مجاز](docs/network-storage-security.md)
- [نقشهٔ بازسازی و قابلیت‌های آمادهٔ توسعه](docs/reconstruction.md)
- [محدودیت‌ها و ورودی لازم](docs/limitations.md)
- [تست و کیفیت](docs/qa.md)
- [منابع و اعتبارسنجی](research/README.md) و [گزارش جست‌وجو](research/search-log.md)
- [اسکلت Android](android/README.md)
- [راهنمای شواهد](evidence/README.md)

## مرزهای امنیت و مجوز

- هیچ احراز هویت، کنترل دسترسی، امضا، PIN یا محدودیت سرور دور زده نمی‌شود.
- هیچ اطلاعات خصوصی، نشست، توکن یا فایل واقعی کاربر جمع‌آوری نمی‌شود.
- پیش‌نمایش به سرور شاد وصل نیست؛ پیام، تکلیف و آزمون فقط محلی‌اند.
- پیش‌نمایش مستقل کد یا دارایی APK را کپی نمی‌کند؛ برش‌های عمومی تصاویر فروشگاه فقط برای مرجع بصری آن استفاده شده‌اند. نسخهٔ Android گرافیکی جداگانه، بر مبنای APK عمومی پین‌شده و با امضای مستقل ساخته شده است.
