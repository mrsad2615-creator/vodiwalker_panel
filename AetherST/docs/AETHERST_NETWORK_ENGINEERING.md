# مهندسی شبکهٔ AetherST — ثبت اولیه

## محدودهٔ این تغییر

`SocksTunBridge.UdpSession` و سیاست timeout ارتباط‌های UDP؛ این بررسی به‌تنهایی اثبات صحت همهٔ مسیرهای TUN، DNS، IPv4/IPv6 یا route selection نیست.

## یافتهٔ تأییدشده: تشخیص VoIP با پورت

پیش از تغییر، `SocksTunBridge.isVoipPort(port)` پورت‌های `3478..3480` و هر پورت `>=1024` را VoIP می‌گرفت. چون port number برای RTP/RTCP پویا هویت قابل اتکایی نیست، تقریباً تمام پورت‌های ephemeral در کلاس طولانی‌عمر 180 ثانیه قرار می‌گرفتند؛ timeout عادی 60 ثانیه بود. این classification می‌توانست session و socketهای UDP نامرتبط را بی‌جهت بیشتر نگه دارد.

## تصمیم و رفتار جدید

`UdpFlowIdlePolicy` پورت‌های سرویس شناخته‌شدهٔ زیر را برای grace period طولانی‌تر در نظر می‌گیرد:

| مقصد UDP | دلیل | Idle timeout |
|---:|---|---:|
| 3478 | STUN/TURN | 180 ثانیه |
| 5060 | SIP/UDP | 180 ثانیه |
| 5349 | TURN/TLS/DTLS | 180 ثانیه |
| بقیه، از جمله ephemeral media ports | نوع ترافیک از پورت تنها معلوم نیست | 60 ثانیه |

هر سه محل تصمیم‌گیری session—eviction، حلقهٔ ارسال و timeout دریافت—از یک policy واحد استفاده می‌کنند. هر بستهٔ جدید همچنان timestamp فعالیت flow را تازه می‌کند. تصمیم تعمدی conservative است: RTP پویا از روی شماره‌پورت حدس زده نمی‌شود.

## Regression tests افزوده‌شده

`app/src/test/java/io/github/immaghzbad/aetherst/core/UdpFlowIdlePolicyTest.kt` شامل این سناریوهاست:

- پورت‌های شناخته‌شده timeout طولانی می‌گیرند.
- DNS و ephemeralها از timeout عادی استفاده می‌کنند.
- شماره‌پورت خارج از محدوده timeout طولانی نمی‌گیرد.

## Lifecycle hardening محلی (هنوز اجرا/ساخت نشده)

- `SocksTunBridge` اکنون یک duplicate از TUN descriptor را برای reader/writer نگه می‌دارد، reader را با `Os.poll` و timeout محدود بیدارپذیر می‌کند، روی stop sessionها و DNS socketهای فعال را می‌بندد و `stopAndAwait()` برای threadها و coroutineهای متعلق به bridge سقف drain برابر 3 ثانیه دارد.
- مسیرهای teardown/revoke/stale-attempt و تعویض bridge در `AetherVpnService` به انتظار bounded متصل شده‌اند؛ اگر bridge قبلی هنگام جابه‌جایی drain نشود، start جدید رد می‌شود.
- `LocalDnsResolver.shutdown()` اکنون socketهای درحال‌استفاده را می‌بندد تا درخواست DNS همگام مانع drain نماند.
- `SocksTunBridgeLifecycleTest` برای stop تکراری و پایان reader/writer و `LocalDnsResolverLifecycleTest` برای shutdown هنگام SOCKS handshake loopback و رد query بعدی نوشته شده‌اند؛ هنوز کامپایل یا اجرا نشده‌اند. این تغییرات ایستایی هستند، نه اثبات runtime.

## وضعیت تأیید

- بررسی ایستا تأیید کرد `SocksTunBridge` دیگر شرط `port >= 1024` ندارد و هر سه call-site به `UdpFlowIdlePolicy` متصل‌اند.
- بررسی ایستا: مسیرهای service برای bridge teardown به `stopAndAwait()` وصل شده‌اند؛ `Os.poll`، PFD duplication و اجرای Android/Robolectric هنوز build/runtime نشده‌اند.
- `git diff --check` در بررسی پیشین موفق بود؛ پس از تغییرات lifecycle این نوبت باید دوباره اجرا شود.
- Gradle unit tests اجرا نشدند: Java runtime موقت فقط دانلود Gradle `9.9.3` را آغاز کرد؛ TLS handshake شکست خورد و JDK کامل/Android SDK هم در میزبان نیستند.
- هیچ capture ترافیک، packet fuzzing، آزمون تحت packet loss یا مقایسهٔ مصرف حافظه روی دستگاه انجام نشده؛ کاهش مصرف منابع هنوز یک انتظار مهندسی است، نه اندازه‌گیری.

## موارد باز شبکه

- آزمون روی Android نشان دهد close کردن descriptor درحالی‌که `Os.poll`/read منتظر است واقعاً worker را بیدار می‌کند؛ تأیید lock/raceهای service lifecycle و drain محدود.
- آزمون packetهای malformed، fragmentation، payload اندازهٔ مرزی، فشار همزمان و exhaustion.
- آزمون تغییر شبکه، DNS failure، IPv4/IPv6 transition، app switching و reconnect در Android 12.
- اندازه‌گیری end-to-end روی POCO X3 Pro؛ CI/emulator جایگزین این آزمون نیست.
