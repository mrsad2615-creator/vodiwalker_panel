# بازبینی امنیتی AetherST — مرحلهٔ اولیه

> این گزارش یک بازبینی محدود کد Android است؛ آزمون نفوذ، تحلیل binary نهایی و تأیید روی دستگاه انجام نشده است. یافته‌های محلی هنوز commit یا build نشده‌اند.

## محدودهٔ بررسی‌شده

- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/io/github/immaghzbad/aetherst/service/AetherWidgetProvider.kt`
- `app/src/main/java/io/github/immaghzbad/aetherst/service/AetherWidgetActionReceiver.kt`
- `app/src/main/java/io/github/immaghzbad/aetherst/core/AetherProcessRunner.kt`
- `composeApp/src/commonMain/kotlin/io/github/immaghzbad/aetherst/core/AetherProcessRunner.kt`
- `composeApp/src/androidMain/kotlin/io/github/immaghzbad/aetherst/platform/Settings.android.kt`
- `composeApp/src/commonMain/kotlin/io/github/immaghzbad/aetherst/shared/data/AetherCredentialStorage.kt`
- backup rules، FileProvider paths و تست‌های credential موجود.

## یافته‌ها

### P1 — credentialهای Zero Trust در environment فرزند قرار می‌گیرند — باز؛ argv/log تا حدی mitigated

در نسخهٔ اولیهٔ runner، access token و service-token ID/secret هم به argv و هم به environment فرزند می‌رفتند. در تغییر محلی فعلی، هر دو runner از `ZeroTrustProcessArguments.publicArguments()` استفاده می‌کنند که فقط `--team` و `--gateway` را برمی‌گرداند؛ access email/token/ID/secret دیگر در argv ساخته نمی‌شوند. هیچ‌یک از runnerها command line کامل را log نمی‌کنند. خروجی stdout/stderr Core نیز پیش از ثبت در app log از `ZeroTrustLogRedactor` می‌گذرد: مقادیر credential موجود در config و هر رشتهٔ شبیه email حذف‌پوشانی می‌شوند. کلیدهای تکراری `AETHER_ACCESS_ID` و `AETHER_ACCESS_SECRET` حذف شده‌اند.

- **باقی‌ماندهٔ P1:** برای سازگاری با Core بسته‌بندی‌شده، `AETHER_ACCESS_TOKEN`، `AETHER_ACCESS_CLIENT_ID`، `AETHER_ACCESS_CLIENT_SECRET` و در مسیر email، `AETHER_ACCESS_EMAIL` هنوز در environment فرزند قرار می‌گیرند. پس معیار Zero Trust این مأموریت (عدم حضور credential در argv و environment) برآورده نشده و P1 بسته نیست.
- **مبنای سازگاری:** هر سه باینری بسته‌بندی‌شده رشتهٔ نسخهٔ `aether 2.0.0` دارند و فایل arm64 از نوع PIE executable با entry point است؛ در dynamic symbol table آن export تعریف‌شدهٔ `aether_*` دیده نشد. سورس تگ `v2.0.0`، علاوه بر CLI مبتنی بر environment و stdin مخصوص OTP، یک API مجزای Rust `cdylib` هم دارد: `aether_identity_open` یک `TeamPayload` شامل `TeamCredentials` را از حافظه می‌گیرد. این مسیر بالقوه ورودی امن‌تری است، اما artifact فعلی APK آن shared library نیست؛ `aether_core_start` موجود نیز صرفاً آرایهٔ argumentها را به CLI می‌دهد و parser آن‌ها را در environment می‌گذارد. مسیر FFI هنوز در اپ ادغام نشده و راه‌اندازی کامل SOCKS/TUN با آن اثبات نشده است. تطبیق hash باینری با artifact رسمی release انجام نشد: دانلود release به میزبان asset خارج از allowlist redirect شد و شکست خورد.
- **اثر و threat model:** credential داخل environment process فرزند می‌ماند. جداسازی UID اندروید را نباید نادیده گرفت؛ هیچ شاهدی نداریم که برنامهٔ ثالث عادی روی Android 12 بتواند `/proc` برنامه را بخواند، و این مسیر روی دستگاه آزموده نشده است. اما قرارگیری در environment نقض threat model صریح پروژه است.
- **پس‌آزمون افزوده‌شده:** `ZeroTrustProcessArgumentsTest` نبود credential در argv helper و، با `ZeroTrustLogRedactor`, حذف مقادیر configured و emailها از خط تشخیصی را می‌سنجد؛ بررسی ایستای این نوبت نیز در دو runner هیچ flag محرمانه یا log کامل command پیدا نکرد. تست کامپایل/اجرا نشده است.
- **محدودیت قرارداد موجود:** در سورس CLI تگ v2.0.0، `TeamSettings::from_env()` تنها مسیر ساخت credentialهای headless است؛ stdin فقط کد OTP را پس از prompt دریافت می‌کند، نه token یا service-token. مسیر typed در `api.rs`/`ffi.rs` متعلق به crate/library جدا است و در ELF executable بسته‌بندی‌شدهٔ arm64 export ندارد. بنابراین تغییر app-only یا فایل/env alias بدون تغییر Core نمی‌تواند این credential types را به مصرف‌کننده برساند؛ حذف env با binary فعلی sign-in را می‌شکند.
- **راه امن منتخب برای ادامه:** ارتقای Core CLI به قرارداد private pipe/FD که credentialها را مستقیماً به حافظهٔ `TeamCredentials` بدهد و هرگز به process environment/log/file نریزد؛ سپس ساخت و جایگزینی artifact برای هر ABI. FFI typed تنها پس از تحویل artifact واقعی با export و تکمیل lifecycle/runtime تونل قابل استفاده است، نه بر مبنای سورس تنها. این مسیر هنوز پیاده‌سازی نشده، پس P1 باز می‌ماند. پس از artifact جدید، process state، logs، crash/diagnostics، cancellation، SOCKS/TUN و credential lifecycle را تست کنید. تغییر app-only نمی‌تواند قرارداد CLI فعلی را امن کند بی‌آنکه service-token/token methods را از کار بیندازد.
- **وضعیت انتشار:** credential storage at-rest یا حذف argv/log به‌تنهایی برای رفع P1 کافی نیست؛ امنیت end-to-end و release همچنان تأیید نشده‌اند.

### P1 — actionهای ویجت از receiver صادرشده قابل جعل بودند — اصلاح محلی، هنوز اجرا/ساخت نشده

پیش از تغییر محلی، `.service.AetherWidgetProvider` در manifest `exported=true` بود و همان component actionهای `WIDGET_TOGGLE` و `WIDGET_CHANGE_PROTOCOL` را دریافت می‌کرد؛ کد آن VPN/Proxy را آغاز یا متوقف می‌کرد و پروتکل را تغییر می‌داد، بدون permission مخصوص. اپ ثالث می‌توانست broadcast صریح به component بفرستد.

- **اثر:** تغییر ناخواستهٔ وضعیت اتصال و تنظیم پروتکل.
- **اصلاح محلی:** provider صادرشده فقط `APPWIDGET_UPDATE` را دریافت می‌کند؛ actionهای دکمه‌ها به `AetherWidgetActionReceiver` با `exported=false` منتقل شده‌اند. PendingIntentها immutable و صریحاً مقصددارند.
- **Regression:** `AetherWidgetReceiverSecurityTest`، بررسی exported/filterها در PackageManager. اجرای آن منتظر JDK است؛ صحت ادغام manifest و رفتار PendingIntent روی device هنوز تأیید نشده است.

## کنترل‌های مشاهده‌شده (نه تأیید end-to-end)

- `AetherVpnService` در manifest `exported=false` است و `BIND_VPN_SERVICE` می‌طلبد؛ پشتیبانی Always-on VPN اعلام شده است.
- `FileProvider` `exported=false` است و فقط cache path را expose می‌کند.
- `AndroidSettings` credentialها را در preference جدا ذخیره می‌کند؛ کلید AES در `AndroidKeyStore`، AES/GCM/NoPadding، IV تصادفی 12 بایتی و AAD برابر نام کلید است. migration legacy فقط پس از read-back برابر، مقدار قدیمی را حذف می‌کند.
- فایل‌های credential و تنظیمات/identity مهم در `backup_rules.xml` و `data_extraction_rules.xml` از backup و device transfer مستثنی شده‌اند؛ تست `AetherBackupRulesTest` نیز موجود است.
- تست‌های موجود برای redaction، storage migration، backup و restore بررسی شدند، اما در این نوبت اجرا نشدند.

## محدودیت‌ها و بررسی بعدی

1. build/test این تغییرات انجام نشد: Java runtime موقت فقط Gradle را تا مرحلهٔ دانلود پیش برد و دریافت Gradle `9.9.3` با `SSLHandshakeException` شکست خورد؛ JDK کامل و Android SDK در میزبان موجود نیستند.
2. روی POCO X3 Pro / Android 12 امکان بررسی `/proc`, SELinux, logcat, exported components و رفتار ویجت وجود نداشت.
3. باینری Aether Core نسخهٔ متنی `2.0.0` را نشان می‌دهد؛ تطبیق hash آن با artifact رسمی release و تحلیل crash/diagnostic channels کامل نیست. Psiphon نیز جداگانه تحلیل نشده است.
4. بعد از اضافه‌شدن ورودی امن به Core، تأیید شود secret نه در command line، environment، logs، crash report، temp file، backup و نه در پیام خطا ظاهر شود.
5. بررسی کامل Keystore invalidation، Android backup/device transfer، restore در نبود کلید و مهاجرت نسخه‌های قبلی همچنان لازم است.

## نتیجهٔ فعلی

کنترل‌های at-rest موجود نشانه‌های مثبتی دارند، اما یافتهٔ P1 مربوط به argv/environment باز است. این گزارش release را از نظر امنیتی «تأییدشده» اعلام نمی‌کند.
