# گزارش QA برای تحول AetherST — وضعیت مرحله‌ای

## مرجع

- Commit مرجع درخواستی: `8ec9d7e9ed5847b40f0cd0e830ac9478f187083d`.
- HEAD مخزن هنگام شروع: `905029df32c6e4c69e88ef330796678d3ccc8ce0`؛ تنها تغییر بین این دو در HEAD، لاگ رندر تصاویر CI بود.
- تغییرات این گزارش محلی و uncommitted هستند؛ نتایج CI مرجع را نباید به آن‌ها نسبت داد.

## شواهد قبلی روی commit مرجع

بر اساس اجرای GitHub Actions ثبت‌شدهٔ `50692589230` روی `8ec9d7e`:

- Android debug APK build: موفق.
- Desktop JVM compile: موفق.
- unit و Robolectric suite: موفق.
- Roborazzi UI screenshot job: موفق.
- quality score: 98/100، pass؛ دو یافتهٔ detekt برای `ConnectionController` (`LargeClass`, `ThrowsCount`) باقی بود.
- اجراهای جداگانهٔ CodeQL، relay checks و Windows credential vault: موفق.
- verify-run `50694168203` امضا، manifest و zip alignment را تأیید کرد؛ نصب emulator به‌علت نبود `/dev/kvm` اجرا نشد.

## شواهد روی تغییرات محلی فعلی

| بررسی | نتیجه |
|---|---|
| `git diff --check` | موفق |
| XML parsing، `supportsRtl=true` و exported receiver/action filters | بررسی ایستای Python موفق؛ Robolectric روی تغییرات محلی اجرا نشده |
| مقصد PendingIntentهای ویجت | به receiver خصوصی اشاره می‌کند؛ بررسی ایستا موفق |
| تطابق نام native methodهای Kotlin با `RegisterNatives` | برابر؛ بررسی ایستا موفق |
| بررسی ایستای policy پورت UDP | موفق |
| بررسی argv/log Zero Trust در هر دو runner | بررسی ایستا: credentialها در argv نیستند، command کامل log نمی‌شود و خروجی Core پیش از app log redaction می‌شود؛ هر چهار نوع credential هنوز در environment هستند |
| Core bundled/source contract | هر سه binary رشتهٔ `aether 2.0.0` دارند؛ source tag `v2.0.0` دارای FFI typed credential API است، اما APK فقط PIE CLI binary دارد و hash artifact رسمی تطبیق نشد |
| lifecycle `SocksTunBridge` / DNS | بررسی ایستایی hooks، service call-siteها و teardownها موفق؛ `SocksTunBridgeLifecycleTest` و `LocalDnsResolverLifecycleTest` افزوده شده‌اند، اما compile/Robolectric/runtime هنوز انجام نشده |
| Gradle compile/test در محیط فعلی | قابل اجرا نیست: `java`/JDK و Android SDK در میزبان موجود نیستند؛ تلاش قبلی با JRE موقت پیش از task و هنگام دانلود Gradle `9.9.3` با `SSLHandshakeException`/`EOFException` شکست خورد |
| تست‌های JUnit/Robolectric جدید | افزوده شده‌اند، هیچ‌کدام در این نوبت اجرا نشده‌اند |
| Android app/desktop build روی کد محلی | اجرا نشده |
| emulator/POCO X3 Pro | در دسترس نیست |

بررسی ایستا آزمون کامپایل یا runtime نیست. دانلود artifact Core v2.0.0 برای مقایسهٔ hash نیز به host فایل خارج از allowlist redirect شد و نتوانست انجام شود.

## تغییرات تستی محلی

- `UdpFlowIdlePolicyTest`: سرویس‌های شناخته‌شده، پورت‌های عادی/ephemeral و پورت نامعتبر.
- `AetherWidgetReceiverSecurityTest`: exported بودن provider سیستم و خصوصی بودن action receiver.
- `ZeroTrustProcessArgumentsTest`: نبود access email/token/client ID/secret در argv helper و redaction مقدارهای credential/email از خط‌های Core؛ آزمون هنوز اجرا نشده و انتقال credential از environment را نمی‌سنجد.
- `AetherRtlSupportTest`: فعال بودن framework RTL در manifest؛ هنوز اجرا نشده و RTL واقعی UI را روی device نمی‌سنجد.
- `SocksTunBridgeLifecycleTest`: انتظار پایان bounded reader/writer پس از stop و idempotence؛ هنوز اجرا نشده و زیر بار شبکه یا روی Android واقعی را نمی‌سنجد.
- `LocalDnsResolverLifecycleTest`: shutdown هنگام SOCKS handshake روی loopback، بستن socket و رد query بعد shutdown؛ هنوز اجرا نشده و رفتار Android واقعی را نمی‌سنجد.

## تصمیم انتشار

هیچ artifact جدیدی برای تغییرات محلی ساخته یا منتشر نشده است. APK `1.18.25 Preview` موجود مربوط به commit قبلی `8ec9d7e` است و این اصلاحات را شامل نمی‌شود. به‌علت نبود تست کامپایل و Regression suite، این تغییرات هنوز release-ready نیستند.

## دروازهٔ QA بعدی

پس از فراهم‌شدن JDK/Android SDK:

1. `:app:testDebugUnitTest` (به‌ویژه دو تست افزوده‌شده).
2. `:app:lintDebug`, `detekt` و quality score.
3. Android debug APK و Desktop JVM compilation.
4. بررسی merged manifest و اجرای ویجت در emulator.
5. verify signature/manifest/alignment و clean install روی emulator دارای KVM.
6. نصب و آزمون عملی روی POCO X3 Pro / Android 12؛ جداگانه ثبت شود و با emulator جایگزین نشود.

## به‌روزرسانی افزایشی QA — Cloak (2026-12-02)

- روی worktree مبتنی بر `729f3ed`، تست native `app/src/test/native/cloak_listener_test.c` با GCC محلی build و اجرا شد: loopback bind/connect، حفظ wildcard برای CLI و رد پورت منفی همگی pass شدند.
- تست‌های pure Kotlin `CloakStartupReadinessTest` افزوده شدند؛ در sandbox JDK/Kotlin/Gradle وجود ندارد، پس هنوز اجرا نشده‌اند.
- workflow `.github/workflows/aetherst-android-debug.yml` برای اجرای GCC regression test و Android build/JNI compilation به‌روزرسانی شده است؛ checkهای این patch تا اجرای workflow **pending** هستند.
- listener readiness فقط تأیید bind/listen محلی است؛ تأیید MASQUE remote path، Android firewall/LAN isolation، foreground lifecycle یا عملکرد روی POCO X3 Pro نیست.
- `TunStackPolicyTest` افزوده شد: دو تلاش dual-stack پیش از IPv4-only، رد IPv4-only با leak protection روشن، و حفظ fallback با گزینهٔ خاموش. تغییر `establishVpnTun()` خطای نصب `::/0` را دیگر پنهان نمی‌کند و null از `establish()` را به‌عنوان علت امتحان candidate بعدی می‌شمارد. این JUnit روی sandbox اجرا نشده و Android route/kernel یا عدم‌نشت فیزیکی را تأیید نمی‌کند.
