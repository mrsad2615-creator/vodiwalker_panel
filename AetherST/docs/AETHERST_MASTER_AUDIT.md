# ممیزی جامع AetherST — ثبت مرحله‌ای

## وضعیت اجرای مأموریت

این سند گزارش پیشرفت مستند است، نه اعلام تکمیل مأموریت. بررسی فعلی با تمرکز Android آغاز شده؛ ممیزی کامل سرویس‌ها، شبکه، عملکرد، طراحی و دستگاه واقعی هنوز باز است.

## خط مبنا و بازتولید

- شاخه: `arena/82ad2bbd-vodiwalker-panel`، وضعیت PR: باز.
- نسخهٔ مرجع درخواستی: `8ec9d7e9ed5847b40f0cd0e830ac9478f187083d`؛ در مخزن حاضر موجود است.
- HEAD هنگام ممیزی اولیه: `905029df32c6e4c69e88ef330796678d3ccc8ce0`؛ snapshot آن زمان فرزند مستقیم/غیرمحصولی پس از مرجع بود.
- HEAD در شروع ادامهٔ این ممیزی: `36d91ea75b9889e31cd9cf198271f82572376584` روی همان شاخهٔ PR باز؛ بنابراین گزارش اولیهٔ پایین‌تر به‌تنهایی وضعیت فعلی را توصیف نمی‌کرد.
- تغییرات مرحلهٔ قبلی با commit `36d91ea` ثبت و push شدند. CI run `52597697274` برای همان SHA با موفقیت build، تست‌های unit/Robolectric، Desktop JVM، screenshots و quality gate را گذراند. به‌علت `[verify-only]`، انتشار و نصب/تأیید emulator اجرا نشدند.
- فایل‌های پیش‌تر untracked یعنی `.agents/` و `skills-lock.json` در ممیزی اولیه دست‌نخورده نگه داشته شدند.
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
- **پس‌آزمون:** `UdpFlowIdlePolicyTest` موارد سرویس شناخته‌شده، DNS، پورت‌های ephemeral و شماره‌پورت نامعتبر را در CI همان changeset قبلی پوشش داد.

### P1 — SOCKS UDP handshake می‌توانست shutdown را معطل کند و timeout پس از آزادشدن قفل آغاز می‌شد — اصلاح محلی، CI pending

- **شواهد:** `SharedAssociatePool.relayFor()` پیش‌تر کل TCP connect و SOCKS greeting/UDP ASSOCIATE response را داخل `synchronized(lock)` انجام می‌داد. peer می‌توانست TCP را بپذیرد ولی پاسخ SOCKS ندهد؛ read-timeout هم تنظیم نبود. `stop()` پس از cancel و بستن sessionها برای `associatePool.reset()` همان monitor را می‌خواست، بنابراین می‌توانست نامحدود پیش از ورود `stopAndAwait()` به `withTimeoutOrNull` متوقف بماند.
- **اثر:** توقف/revoke/restart VPN ممکن بود منتظر peer معیوب بماند؛ timeout سه‌ثانیه‌ای ظاهری تضمین bounded shutdown نمی‌داد.
- **اصلاح در worktree فعلی:** عملیات شبکه از state lock خارج شد؛ socket درحال handshake ثبت می‌شود تا reset/upstream-change آن را بدون گرفتن establishment lock ببندد؛ read-timeout اضافه شد. sessionهای TCP/UDP نیز socket را قبل از I/O منتشر می‌کنند و پس از stop، socket دیرساخته را می‌بندند تا force-close نتواند آن را از دست بدهد.
- **پس‌آزمون افزوده‌شده:** `SocksUdpAssociatePoolLifecycleTest` peer خاموش را شبیه‌سازی می‌کند و بسته‌شدن socket و برگشت سریع reset را می‌سنجد. تست هنوز اجرا نشده است.

### P1 — timeout teardown، reference bridge را رها می‌کرد و replacement قادر به جلوگیری از overlap نبود — اصلاح محلی، CI pending

- **شواهد:** `cleanupResources` و `onDestroy`/`onRevoke` reference را پیش از اثبات drain پاک می‌کردند. وقتی `stopAndAwait()` false برمی‌گشت، bridge جاری دیگر در service بعدی قابل‌دسترسی نبود؛ start جدید می‌توانست یک worker set دیگر بسازد.
- **اصلاح در worktree فعلی:** `SocksTunBridgeOwner` مالک process-wide را با token service-instance/command/attempt نگه می‌دارد. هر TUN جدید باید مالک قبلی را drain کند؛ اگر drain ناموفق باشد replacement شروع نمی‌شود. cleanup stale فقط bridge/token خودش را می‌بندد و مالک یک service جدید را متوقف نمی‌کند.
- **پس‌آزمون افزوده‌شده:** `SocksTunBridgeOwnerLifecycleTest` تعویض service owner را می‌سنجد. CI و آزمون واقعی service/device هنوز pending هستند.

### P2 — خطای re-assert foreground مانع bring-up تونل نمی‌شد — اصلاح محلی، device test pending

- **شواهد:** `ensureForeground()` failure را فقط log می‌کرد و `startAttempt` همچنان به establish کردن TUN/core ادامه می‌داد؛ بنابراین در مسیر reattach/reconnect، تونل می‌توانست بدون foreground ownership لازم بالا بیاید.
- **اصلاح در worktree فعلی:** foreground helper اکنون نتیجهٔ موفق/ناموفق برمی‌گرداند؛ start/restart/switchهایی که foreground اولیه را نتوانند ثبت کنند abort می‌شوند و `startAttempt` هنگام ردشدن re-assert اصلاً TUN نمی‌سازد و stop service را درخواست می‌کند.
- **پس‌آزمون:** build/test CI برای همین patch و اجرای revoke/background transition روی Android واقعی هنوز انجام نشده‌اند.

### P2 — Auto-Detect از شواهد عمومی، تنظیمات تونل را نتیجه می‌گرفت — اصلاح محلی، build/test pending

- **ریسک پیش از اصلاح:** پاسخ عمومی HTTPS/DNS یا دسترسی IPv6 میزبان برای نتیجه‌گیری دربارهٔ DPI، پروتکل یا تنظیمات داخلی تونل کافی نیست. lookupهای ISP/IP نیز دادهٔ شبکه را به سرویس بیرونی می‌فرستادند. probe یک DNS عمومی هم نمی‌تواند پشتیبانی عمومی UDP را اثبات کند.
- **اصلاح در worktree فعلی:** lookupهای ISP/IP و استنتاج DPI از HTTPS عمومی حذف شدند؛ پروتکل/noise/scan بدون handshake واقعی `SKIPPED` می‌شوند و recommendationهای بی‌مدرک `null` می‌مانند. IPv6 مسیر میزبان به‌تنهایی دیگر IP mode تونل را پیشنهاد نمی‌کند. `applyAutoDetectResult` مقدارهای nullable را حفظ می‌کند و Apply در نبود recommendation تأییدشده غیرفعال است.
- **لغو و قفل:** job به‌شکل lazy ساخته می‌شود و پیش از start، completion handler ثبت می‌کند؛ بنابراین لغو پیش از اجرای بدنه هم mutex شناسایی را آزاد می‌کند.
- **UDP:** probe فقط دریافت پاسخ از endpoint انتخاب‌شدهٔ DNS روی UDP/53 را می‌سنجد. timeout/عدم پاسخ از `NetworkCapabilityPolicy.probe` به `UNKNOWN` تبدیل می‌شود؛ `UNSUPPORTED` فقط برای محدودیت صریح platform گزارش می‌شود. متن UI هم همین دامنه را روشن می‌کند و نتیجه را ادعای پشتیبانی همهٔ UDP نمی‌نامد.
- **MTU:** probe فعلی فقط اندازهٔ بستهٔ مسیر جاری را با DF مشاهده می‌کند؛ حداقل ۲ پاسخ از ۳ تلاش برای ثبت lower bound لازم است. این نتیجه `rawPathMtu` می‌ماند، `tunnelVerified=false` است و MTU تونل تغییر یا پیشنهاد نمی‌شود. تست‌های `PathMtuProbePolicyTest` و `AutoDetectRecommendationPolicyTest` همین مرز را می‌سنجند.
- **Platform ping:** timeoutهای زیر یک ثانیه برای گزینهٔ ثانیه‌ای `ping -W` به بالا گرد می‌شوند؛ انتظار process محدود است و process/streamها پس از timeout پاک‌سازی می‌شوند. اجرای واقعی Android/Desktop هنوز انجام نشده.
- **اعتبارسنجی:** `git diff --check` و بررسی ایستای پوشش کلیدهای `AppStrings` در انگلیسی و فارسی موفق‌اند. `./gradlew :composeApp:desktopTest --no-daemon` پیش از شروع Gradle متوقف شد: `JAVA_HOME` تنظیم نیست و `java` در PATH موجود نیست. بنابراین تست‌ها، build، lint و device validation برای worktree فعلی تأیید نشده‌اند.

## بررسی‌های ایستای انجام‌شده

- `git diff --check` موفق بود.
- اسکریپت ایستای محلی XML manifest، export boundary ویجت، مقصد PendingIntentها، تطابق native declaration/registration و مجموعهٔ پورت‌های UDP را بررسی و موفق شد.
- این بررسی‌ها **جایگزین کامپایل Kotlin/Native، تست Robolectric، آزمون شبکه یا نصب روی دستگاه نیستند**.

## ریسک‌ها و کارهای باز باقیمانده

1. **Lifecycle/TUN:** نسخهٔ قبلی duplicate TUN descriptor، reader polling محدود، بستن DNS socketهای فعال و `SocksTunBridge.stopAndAwait()` با سقف 3s را اضافه کرده بود؛ CI همان نسخه را گذراند، اما دستگاه واقعی هنوز آزموده نشده است. در ادامهٔ فعلی دو race ایستا پیدا شد: handshake مشترک SOCKS UDP زیر monitor و بدون read-timeout می‌توانست `stop()` را پیش از آغاز timeout معطل کند؛ و teardown پس از timeout reference bridge را رها می‌کرد تا attempt/service بعدی نتواند overlap را منع کند. این patch حالا socket درحال اتصال را بیرون از lock قابل‌بستن می‌کند، read-timeout و post-close ownership checks می‌افزاید، مالکیت bridge را در process بین service instanceها نگه می‌دارد و در صورت عدم drain شروع بعدی را fail-closed رد می‌کند. تست‌های `SocksUdpAssociatePoolLifecycleTest` و `SocksTunBridgeOwnerLifecycleTest` افزوده شده‌اند؛ این patch هنوز در CI/اجرای Robolectric اعتبارسنجی نشده و POCO X3 Pro همچنان در دسترس آزمون این نوبت نیست.
2. **Network correctness:** آزمون تغییر underlay، DNS، IPv4/IPv6، fragmentation، payloadهای malformed، backpressure و fail-closed بودن routeها روی آزمون‌های مناسب؛ اجرای دستگاه لازم است.
3. **Native/JNI:** اجرای smoke test واقعی روی ABIهای تولیدی؛ تغییر APIهای حذف‌شده فقط با قابلیت پشتیبانی واقعی native انجام شود.
4. **Credentials/security:** storage اندروید از `AndroidKeyStore` + AES-GCM و قواعد backup بهره می‌برد؛ argv محرمانه حذف شده، command log نمی‌شود و خروجی Core پیش از app log redaction می‌شود، اما هر چهار نوع credential Zero Trust هنوز در environment فرزندند (یافتهٔ P1 بالا). Core بسته‌بندی‌شده قرارداد pipe/FD یا FFI قابل‌استفاده نشان نداده؛ تا ارائهٔ artifact اصلاح‌شده، اجرای تست‌ها و آزمون زمان اجرا، امنیت end-to-end تأیید نیست.
5. **Performance:** baseline و مقایسهٔ startup، recovery، حافظه، CPU، باتری و frame pacing روی POCO X3 Pro هنوز جمع‌آوری نشده است.
6. **Design/RTL/accessibility/motion:** بازطراحی بصری سراسری و audit حرکت دسترسی‌پذیر هنوز انجام نشده. `supportsRtl` در manifest محلی از `false` به `true` تغییر کرده تا پشتیبانی framework کنار `LocalLayoutDirection` فارسی فعال شود و `AetherRtlSupportTest` برای flag افزوده شده؛ تست و بررسی View/RemoteViews/منابع روی دستگاه اجرا نشده‌اند. تصاویر CI قبلی به‌تنهایی RTL واقعی را تأیید نمی‌کنند.
7. **پیکربندی انتشار:** APK مرجع `1.18.25 Preview` و Debug است؛ stable/preview و `update.json`/README همچنان منبع‌های جداگانه دارند و نباید بدون تصمیم کانال با هم همسان‌سازی شوند.
8. **معماری:** فایل‌های `ConnectionController.kt` (حدود 4,687 خط)، `SocksTunBridge.kt` (حدود 2,088 خط) و `AetherVpnService.kt` (حدود 2,037 خط) ریسک coupling و دشواری نگهداری دارند. refactor باید تدریجی و با قرارداد lifecycle و تست‌های رگرسیون انجام شود.

## وضعیت تغییرات این نوبت

- تغییرات lifecycle/foreground پیشین در commit `dc711b505014be22b4e11e0479d2f7f21e047b35` روی branch `arena/82ad2bbd-vodiwalker-panel` ثبت شده‌اند؛ PR #6 باز است و CI run `52602128938` برای همین SHA موفق بود. این نتیجه patchهای محلی Auto-Detect را پوشش نمی‌دهد.
- Worktree فعلی تغییرات Auto-Detect را هنوز به‌صورت محلی و تأییدنشده دارد: lookupهای ISP/IP حذف شده‌اند؛ ادعاهای DPI/protocol/noise/scan محافظه‌کار شده‌اند؛ UDP به‌عنوان دسترسی endpoint DNS/53 برچسب خورده؛ مسیر MTU از MTU تونل جدا شده؛ و تست‌های policy افزوده شده‌اند.
- بررسی ایستا و پوشش کلیدهای انگلیسی/فارسی موفق‌اند. اجرای `:composeApp:desktopTest` به‌علت نبود Java/JDK در sandbox شروع نشد؛ build، lint، CI برای همین تغییرات و نصب/آزمون دستگاه هنوز pending هستند. هیچ نتیجهٔ CI قبلی به این worktree تعمیم داده نمی‌شود.

## گام بعدی

1. پس از فراهم‌شدن JDK یا اجرای CI روی همین patch، تست‌های Auto-Detect (`NetworkCapabilityPolicyTest`, `PathMtuProbePolicyTest`, `AutoDetectRecommendationPolicyTest`)، Desktop/Android build، app unit/Robolectric، lint/detekt و screenshots را اجرا و خطاها را رفع کن.
2. در بازبینی بعدی lifecycle، خروجی CI و cancellation/raceهای باقی‌مانده در `onRevoke`, `onDestroy` و `stopAndAwait` را جداگانه بررسی کن.
3. ادامهٔ P1 credentialهای Zero Trust در `AetherST/docs/AETHERST_SECURITY_REVIEW.md`: قرارداد CLI/Core هنوز token/client ID/secret را در child environment می‌گذارد و راه app-only امن وجود ندارد.
4. آزمون واقعی Android 12/POCO X3 Pro برای foreground/revoke/reconnect، عملکرد، network correctness و release؛ فقط پس از اجرای حقیقی ثبت شود.

## به‌روزرسانی ممیزی — Cloak readiness و fail-closed IPv6 TUN (2026-12-31)

### یافتهٔ تأییدشده

- **مسیر فعال:** `ConnectionController` فقط پس از `CloakController.start()` peer مؤثر را به `127.0.0.1:$cloakPort` تغییر می‌دهد. `CloakController.prepareConfig()` پورت را انتخاب می‌کند و `CloakNative.start()` به worker JNI در `app/src/main/cpp/cloak/cloak.c` می‌رسد.
- **ریشهٔ علت در source:** worker اندروید قبلاً listener را روی `INADDR_ANY` می‌بست، در حالی‌که قرارداد Kotlin و log فقط loopback را اعلام می‌کردند؛ پروتکل listener نیز پیش از ورودی TLS به احراز هویت متکی نیست. میزان دسترسی از رابط فیزیکی/شبکه به firewall و پیکربندی Android وابسته است و روی دستگاه اندازه‌گیری نشده است. جداگانه، `g_jni_running` پیش از `pthread_create` برابر 1 می‌شد و return code موفق فقط ساخت thread را نشان می‌داد؛ bind/listen ناموفق می‌توانست پس از آن رخ دهد. خطای `listen()` نیز پیش‌تر بررسی نمی‌شد.
- **اصلاح کد:** JNI اندروید اکنون فقط روی `INADDR_LOOPBACK` bind می‌کند؛ binding عمومی standalone CLI برای سازگاری حفظ شده است. native worker وضعیت‌های idle/pending/failed/ready دارد و فقط بعد از bind و `listen()` موفق، `isRunning` را true می‌کند. `CloakController` حداکثر 5 ثانیه readiness مشخص را انتظار می‌کشد، در failure/timeout/لغو fail-closed می‌شود و خطای query native را موفقیت فرض نمی‌کند. اگر لایهٔ پشتیبانی‌شدهٔ Cloak انتخاب شده باشد اما listener آماده نشود یا peer مؤثر loopback آن تأیید نشود، `ConnectionController` دیگر بی‌صدا به MASQUE بدون Cloak ادامه نمی‌دهد و startup را رد می‌کند. log آماده‌شدن listener از تأیید remote data-path در bring-up هسته جداست.
- **Regression tests:** `app/src/test/native/cloak_listener_test.c` binding loopback و اتصال محلی، wildcard سازگار CLI و رد پورت نامعتبر را بررسی می‌کند. `CloakStartupReadinessTest` حالت ready، failure، timeout و لغو generation را پوشش می‌دهد. workflow اندروید اکنون تست native را با GCC اجرا می‌کند.
- **نتیجهٔ محلی:** تست `cloak_listener_test.c` با GCC و اجرای آن موفق بود؛ `git diff --check` و هشت بررسی ایستای JNI/Cloak/TUN نیز pass شدند.
- **CI همین patch:** commit `11bd5bd9b2e0d6c4f5e643159878abe5c4df28db` در run `52962741686` پس از retry موفق شد. ابتدا مرحلهٔ unit/Robolectric به‌خاطر پاسخ HTTP 429 از Maven Central در دریافت یک dependency شکست خورد؛ اجرای مجدد job ناموفق موفق بود. تست native GCC، Desktop JVM compile، Android debug APK build، همهٔ app unit/Robolectric tests (شامل دو تست policy جدید)، Roborazzi screenshots و quality gate موفق‌اند؛ score برابر 93.0/100 (pass) و lint بدون error/warning بود. گزارش کیفیت 7 مورد detekt را فهرست کرد. Run در وضعیت `[verify-only]` بود؛ انتشار APK و نصب clean-emulator اجرا نشد.
- **محدودیت اعتبارسنجی:** CI compilation و تست‌های policy را تأیید می‌کند، نه نصب واقعی route در Android kernel، عدم‌نشت packet IPv6، LAN isolation، TLS/remote data path یا کارکرد روی POCO X3 Pro / Android 12. موفقیت listener محلی هم به‌تنهایی تأیید remote tunnel نیست؛ این موارد به آزمون واقعی دستگاه نیاز دارند.

### وضعیت یافته‌های log کاربر پس از ردیابی source

- Scout واقعاً یک اندازه‌گیری مستقل با core موقت و HTTP/throughput از SOCKS listener انجام می‌دهد؛ `listening` به‌تنهایی کافی نیست. اگر route قابل‌ترویج پیدا نشود، branch preconnect صریحاً به جست‌وجوی خود core واگذار می‌کند. بنابراین «Scout نتیجه نداد، سپس core endpoint پیدا کرد» به‌تنهایی اثبات false-negative در همان route نیست؛ endpoint/protocol/path یکسان و علت اختلاف هنوز از لاگ خلاصه قابل اثبات نیست.
- concurrency پیش‌اتصال در source جاری به `Semaphore(PARALLEL)` با سقف 6 محدود شده؛ live comparison معمولاً 2 و در power-save/thermal محدودیت 1 است. رشتهٔ `scan concurrency cap=unlimited` در source فعلی پیدا نشد و احتمالاً مربوط به log/core binary یا مسیر دیگر است؛ علت آن هنوز تأیید نشده است.
- **مبنای این ردیابی:** source در HEAD `729f3edb3aaf491f89549ed3164bbcd442d5398d` بازبینی شد؛ اصلاحات در commit `11bd5bd9b2e0d6c4f5e643159878abe5c4df28db` ثبت و روی branch PR #6 push شدند. CI برای همین commit در run `52962741686` موفق شد؛ نتایج commitهای قبلی به این patch تعمیم داده نشده‌اند.

### یافتهٔ تأییدشده در مسیر IPv6 TUN

- **مسیر فعال:** `AetherVpnService.establishVpnTun()` از config زنده، `ipv6Leak` را می‌خواند و `VpnService.Builder` را با routeهای IPv4/IPv6 می‌سازد. UI انگلیسی/فارسی این گزینه را صریحاً «Force all IPv6 traffic through tunnel / همه IPv6 رو از تونل رد می‌کنه» معرفی می‌کند و مقدار پیش‌فرض آن `true` است.
- **ریشهٔ علت در source:** candidateها به‌ترتیب dual-stack، IPv4-only، سپس alternate dual-stack بودند؛ پس اگر IPv4-only زودتر موفق می‌شد، alternate هرگز امتحان نمی‌شد. افزون بر آن، route `::/0` فقط برای IPv6 candidate و API بالاتر از 27 افزوده می‌شد و خطای `addRoute` با `runCatching` نادیده گرفته می‌شد؛ در نتیجه کد می‌توانست با `ipv6Leak=true` بدون اثبات نصب route IPv6 ادامه دهد. لاگ دستگاه به‌تنهایی اثبات نمی‌کند packet IPv6 واقعاً از underlay خارج شده است؛ این بخش تا آزمون Android هنوز ریسک implementation/leak است، نه مشاهدهٔ packet.
- **اصلاح کد:** دو candidate دوگانه پیش از IPv4-only امتحان می‌شوند. اگر حفاظت فعال باشد، IPv4-only اصلاً قابل‌استقرار نیست؛ `::/0` برای هر candidate مجاز اجباری است و exception باعث رد همان candidate و آزمون بعدی می‌شود. `establish()==null` نیز اکنون candidate بعدی را امتحان می‌کند. وقتی کاربر صریحاً حفاظت را خاموش کرده باشد، fallback IPv4-only حفظ شده است.
- **Regression tests:** `TunStackPolicyTest` ترتیب candidateها، رد fallback IPv4 هنگام حفاظت روشن و حفظ fallback پس از خاموش‌کردن حفاظت را بررسی می‌کند.
- **محدودیت:** `TunStackPolicyTest` در CI موفق شد و منطق انتخاب candidate را تأیید می‌کند؛ این تست به‌تنهایی نصب route در Android kernel یا عدم‌نشت packet را اثبات نمی‌کند. بررسی route و packet روی Android 12/MIUI هنوز لازم است. تغییر fail-closed ممکن است در دستگاهی که هیچ‌یک از دو آدرس ULA را قبول نمی‌کند، اتصال را رد کند؛ این رفتار از ادعای حفاظت IPv6 بدون شواهد امن‌تر است.
