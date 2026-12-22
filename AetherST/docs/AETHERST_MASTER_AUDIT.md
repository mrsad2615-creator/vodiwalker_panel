# ممیزی جامع AetherST — ثبت مرحله‌ای

## وضعیت اجرای مأموریت

این سند گزارش پیشرفت مستند است، نه اعلام تکمیل مأموریت. بررسی فعلی با تمرکز Android آغاز شده؛ ممیزی کامل سرویس‌ها، شبکه، عملکرد، طراحی و دستگاه واقعی هنوز باز است.

## خط مبنا و بازتولید

- شاخه: `arena/82ad2bbd-vodiwalker-panel`، وضعیت PR: باز.
- نسخهٔ مرجع درخواستی: `8ec9d7e9ed5847b40f0cd0e830ac9478f187083d`؛ در مخزن حاضر موجود است.
- HEAD هنگام ممیزی: `905029df32c6e4c69e88ef330796678d3ccc8ce0`؛ فرزند مستقیم/غیرمحصولی پس از مرجع، شامل به‌روزرسانی لاگ رندر CI.
- فایل‌های پیش‌تر untracked یعنی `.agents/` و `skills-lock.json` دست‌نخورده نگه داشته شدند.
- میزبان محلی Java/JDK ندارد و `ANDROID_HOME`/`ANDROID_SDK_ROOT` نیز تنظیم نیست؛ فایل‌های `adb` و `android.jar` در مسیرهای متداول workspace پیدا نشدند. اجرای `./gradlew :app:testDebugUnitTest --no-daemon` پیش از شروع Gradle با خطای `JAVA_HOME is not set and no 'java' command could be found` متوقف شد.
- اجرای CI ثبت‌شده برای مرجع کد `8ec9d7e` قبلاً build، Desktop JVM compile، تست‌های unit/Robolectric، تصاویر UI و quality gate با امتیاز 98/100 را گذرانده بود. این نتیجه **تغییرات محلی همین ممیزی را پوشش نمی‌دهد**.
- نصب روی emulator/device در CI قبلی به‌علت نبود دسترسی `/dev/kvm` اجرا نشد. هنوز هیچ تأیید واقعی روی POCO X3 Pro / Android 12 نداریم.

## یافته‌های تأییدشده و اصلاحات این مرحله

### P1 — receiver ویجت فرمان‌های تغییردهنده را از بیرون می‌پذیرفت

- **شواهد پیش از اصلاح:** `app/src/main/AndroidManifest.xml`، receiver صادرشدهٔ `.service.AetherWidgetProvider`، بدون permission محدودکننده، فیلترهای `WIDGET_TOGGLE` و `WIDGET_CHANGE_PROTOCOL` داشت. `AetherWidgetProvider.onReceive` برای این actionها سرویس VPN/Proxy را متوقف/آغاز می‌کرد یا پروتکل را تغییر می‌داد.
- **بازتولید:** برنامهٔ ثالث می‌توانست broadcast صریح به component صادرشده بفرستد و action سفارشی را جعل کند؛ اثر عملی، تغییر اتصال یا پروتکل بدون تعامل مالک با ویجت بود.
- **اثر:** شکستن مرز اعتماد و دست‌کاری وضعیت شبکه؛ شدت P1.
- **اصلاح محلی:** receiver صادرشده اکنون فقط `APPWIDGET_UPDATE` را می‌پذیرد. actionهای مالکانه به `AetherWidgetActionReceiver` با `exported=false` منتقل شده‌اند و `PendingIntent`های RemoteViews به همان receiver خصوصی اشاره می‌کنند.
- **پس‌آزمون:** `AetherWidgetReceiverSecurityTest` افزوده شد تا exported بودن provider و مسیریابی actionها را در manifest نهایی بررسی کند. تست هنوز به‌دلیل نبود JDK اجرا نشده است.

### P1 — credentialهای Zero Trust در environment فرایند قرار می‌گیرند — باز / جزئی‌کاهش‌یافته

- **شواهد فعلی:** هر دو runner اکنون `ZeroTrustProcessArguments.publicArguments()` را به کار می‌برند؛ این helper فقط `--team` و `--gateway` را می‌سازد و access email/token/client ID/secret را در argv قرار نمی‌دهد. لاگ کامل command در runner مشترک نیز با پیام ثابت «arguments withheld» جایگزین شده و environment دیگر نسخه‌های تکراری `AETHER_ACCESS_ID/SECRET` را نمی‌سازد.
- **باقی‌ماندهٔ نقض:** runnerها همچنان access token و client ID/secret را از طریق `AETHER_ACCESS_TOKEN`, `AETHER_ACCESS_CLIENT_ID`, و `AETHER_ACCESS_CLIENT_SECRET` در environment فرزند می‌گذارند؛ Core فعلی این کلیدها را می‌خواند. بنابراین الزام Zero Trust برای عدم حضور در argv **و environment** هنوز برآورده نشده و P1 پابرجاست.
- **اثر/شدت:** credential در environment process فرزند باقی می‌ماند و threat model صریح را نقض می‌کند. جداسازی UID اندروید برقرار است؛ خواندن توسط برنامهٔ ثالث عادی، `/proc`، SELinux یا ابزار diagnostics روی Android 12 در این محیط اثبات نشده است.
- **نسخه و مرز Core:** هر سه باینری بسته‌بندی‌شده رشتهٔ `aether 2.0.0` دارند؛ arm64 ELF نوع PIE executable است و dynamic table آن export تعریف‌شدهٔ `aether_*` ندارد. سورس تگ `v2.0.0` مسیر CLI environment-based و stdin برای OTP ایمیل دارد، اما همچنین `cdylib`/FFI مجزایی با `aether_identity_open(TeamPayload)` و `TeamCredentials` در حافظه ارائه می‌کند. APK فعلی آن shared library را بسته‌بندی/استفاده نمی‌کند؛ `aether_core_start` موجود هنوز آرایهٔ CLI args را اجرا می‌کند و credential flags را به environment می‌فرستد. ادغام کامل FFI با tunnel/TUN و status/cancellation در این ممیزی پیاده‌سازی یا اثبات نشده است. تطبیق hash binary با artifact انتشار ممکن نشد؛ download به host خارج از allowlist redirect شد. فایل‌های binary پروژه تغییری نکردند.
- **شواهد محلی:** `ZeroTrustProcessArgumentsTest` افزوده شده تا عدم حضور credential در argv helper را بررسی کند؛ تست هنوز اجرا نشده. بررسی ایستای سورس، نبود flagهای `--access-*` و حذف log کامل command را نشان داد؛ runtime `/proc/<pid>/cmdline` و `/proc/<pid>/environ` موجود نیست.
- **راهکار لازم برای بستن P1:** تکمیل یکی از دو مسیر Core: private pipe/FD در CLI، یا build و ادغام shared-library FFI با typed in-memory credentials و اجرای dataplane در همان library instance. FFI موجودِ سورس برای `aether_identity_open` و `TeamCredentials` بالقوه مفید است، اما runner فعلی آن را استفاده نمی‌کند؛ `aether_core_start` آرایهٔ CLI را به env-based parser می‌رساند. برای بستن P1 باید credentials از env/argv/log حذف شوند و `AetherVpnService` با tunnel/TUN، status/log callbacks و cancellation به مسیر امن متصل و آزموده شود. تغییر app-only بدون تغییر runner/Core یا authentication را می‌شکند یا exposure را حفظ می‌کند؛ بنابراین P1 فعلاً حل نشده است.

### P2 — وضعیت pause/resume در HEV با API باینری موجود سازگار نبود

- **شواهد:** `HevTun2SocksNative.kt` سه native method با نام‌های `nativePause`, `nativeResume`, `nativeUpdateUpstream` اعلام می‌کرد؛ جدول `RegisterNatives` در `app/src/main/cpp/hev_tun2socks_jni.c` فقط `nativeStart`, `nativeStop`, `nativeGetStats`, `nativeGetVersion` را ثبت می‌کند. pause/resume خطای linkage را می‌گرفتند، اما engine پیش از فراخوانی state را به `PAUSED`/`RUNNING` تغییر می‌داد.
- **اثر:** state داخلی می‌توانست ادعای توقف dataplane کند درحالی‌که event loop به کار ادامه می‌داد؛ upstream update نیز در API Kotlin قابلیت قابل اجرا نبود.
- **اصلاح محلی:** declarationهای native پشتیبانی‌نشده و wrapper بلااستفادهٔ live-upstream حذف شدند؛ state ساختگی `PAUSED` حذف شد. `suspendStatsPolling` و `resumeStatsPolling` اکنون صریحاً فقط polling آمار را متوقف/ادامه می‌دهند و state native را تغییر نمی‌دهند. تغییر upstream در سرویس همچنان از مسیر موجود stop-and-drain و start engine جدید انجام می‌شود.
- **پس‌آزمون:** بررسی ایستای مجموعهٔ native methodهای Kotlin در برابر جدول JNI اکنون تطابق کامل را تأیید می‌کند. تست lifecycle باینری و device-level هنوز اجرا نشده است.

### P2 — سیاست ماندگاری UDP تقریباً تمام پورت‌های پویا را VoIP فرض می‌کرد

- **شواهد پیش از اصلاح:** `SocksTunBridge.isVoipPort` در `SocksTunBridge.kt` هر پورت `>=1024` را VoIP می‌گرفت؛ این شامل بخش عمدهٔ پورت‌های پویا/خصوصی بود و مهلت نگهداری UDP را از 60 به 180 ثانیه افزایش می‌داد.
- **اثر:** تشخیص نادرست نوع ترافیک، عمر بی‌دلیل socket/session و مصرف منابع بیشتر؛ پورت به‌تنهایی RTP پویا را از ترافیک عادی متمایز نمی‌کند.
- **اصلاح محلی:** سیاست مستقل `UdpFlowIdlePolicy` مهلت 180 ثانیه را به پورت‌های سرویس شناخته‌شدهٔ SIP/STUN/TURN (`5060`, `3478`, `5349`) محدود می‌کند؛ پورت‌های ناشناخته و ephemeral از timeout عادی استفاده می‌کنند. بسته‌های فعال همچنان با مشاهدهٔ ترافیک timestamp خود را تازه می‌کنند.
- **پس‌آزمون:** `UdpFlowIdlePolicyTest` موارد سرویس شناخته‌شده، DNS، پورت‌های ephemeral و شماره‌پورت نامعتبر را پوشش می‌دهد. تست‌ها هنوز اجرا نشده‌اند.

## بررسی‌های ایستای انجام‌شده

- `git diff --check` موفق بود.
- اسکریپت ایستای محلی XML manifest، export boundary ویجت، مقصد PendingIntentها، تطابق native declaration/registration و مجموعهٔ پورت‌های UDP را بررسی و موفق شد.
- این بررسی‌ها **جایگزین کامپایل Kotlin/Native، تست Robolectric، آزمون شبکه یا نصب روی دستگاه نیستند**.

## ریسک‌ها و کارهای باز باقیمانده

1. **Lifecycle/TUN:** در کد محلی duplicate TUN descriptor، reader polling محدود، بستن DNS socketهای فعال و `SocksTunBridge.stopAndAwait()` با سقف 3s به teardownهای service افزوده شده و اگر bridge قبلی drain نشود start جدید رد می‌شود. `SocksTunBridgeLifecycleTest` و `LocalDnsResolverLifecycleTest` نوشته شده‌اند؛ build/Robolectric/runtime و آزمون POCO X3 Pro هنوز انجام نشده‌اند، پس lifecycle leak-free تأیید نیست.
2. **Network correctness:** آزمون تغییر underlay، DNS، IPv4/IPv6، fragmentation، payloadهای malformed، backpressure و fail-closed بودن routeها روی آزمون‌های مناسب؛ اجرای دستگاه لازم است.
3. **Native/JNI:** اجرای smoke test واقعی روی ABIهای تولیدی؛ تغییر APIهای حذف‌شده فقط با قابلیت پشتیبانی واقعی native انجام شود.
4. **Credentials/security:** storage اندروید از `AndroidKeyStore` + AES-GCM و قواعد backup بهره می‌برد؛ argv محرمانه حذف شده، command log نمی‌شود و خروجی Core پیش از app log redaction می‌شود، اما هر چهار نوع credential Zero Trust هنوز در environment فرزندند (یافتهٔ P1 بالا). Core بسته‌بندی‌شده قرارداد pipe/FD یا FFI قابل‌استفاده نشان نداده؛ تا ارائهٔ artifact اصلاح‌شده، اجرای تست‌ها و آزمون زمان اجرا، امنیت end-to-end تأیید نیست.
5. **Performance:** baseline و مقایسهٔ startup، recovery، حافظه، CPU، باتری و frame pacing روی POCO X3 Pro هنوز جمع‌آوری نشده است.
6. **Design/RTL/accessibility/motion:** بازطراحی بصری سراسری و audit حرکت دسترسی‌پذیر هنوز انجام نشده. `supportsRtl` در manifest محلی از `false` به `true` تغییر کرده تا پشتیبانی framework کنار `LocalLayoutDirection` فارسی فعال شود و `AetherRtlSupportTest` برای flag افزوده شده؛ تست و بررسی View/RemoteViews/منابع روی دستگاه اجرا نشده‌اند. تصاویر CI قبلی به‌تنهایی RTL واقعی را تأیید نمی‌کنند.
7. **پیکربندی انتشار:** APK مرجع `1.18.25 Preview` و Debug است؛ stable/preview و `update.json`/README همچنان منبع‌های جداگانه دارند و نباید بدون تصمیم کانال با هم همسان‌سازی شوند.
8. **معماری:** فایل‌های `ConnectionController.kt` (حدود 4,687 خط)، `SocksTunBridge.kt` (حدود 2,088 خط) و `AetherVpnService.kt` (حدود 2,037 خط) ریسک coupling و دشواری نگهداری دارند. refactor باید تدریجی و با قرارداد lifecycle و تست‌های رگرسیون انجام شود.

## وضعیت تغییرات این نوبت

تغییرات محلی و هنوز آزمایش‌نشده در manifest، `AetherWidgetProvider`, receiver خصوصی جدید، `SocksTunBridge`, `UdpFlowIdlePolicy`, `HevTun2SocksEngine`, `HevTun2SocksNative`, `AetherVpnService` و دو تست رگرسیون قرار دارند. هیچ‌کدام stage، commit یا push نشده‌اند. انتشار جدیدی از این تغییرات ساخته نشده است.

## گام بعدی

1. پس از فراهم‌شدن JDK، اجرای `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:detekt`, buildهای debug/desktop و تست‌های C/JNI.
2. اصلاح هر خطای کامپایل/آزمون پیش از گسترش refactor.
3. ادامهٔ بررسی shutdown/session در `SocksTunBridge` و foreground/VPN lifecycle، سپس اضافه‌کردن تست‌های کنترل‌شده.
4. ثبت هر نتیجهٔ device، performance و release فقط بعد از اجرای واقعی آن.
