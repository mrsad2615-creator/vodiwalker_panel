# DYNOVA — گزارش بازرسی فاز ۱ (سورس، حریم خصوصی، مانیفست و بیلد)

تاریخ: ۲۰۲۶-۱۲-۰۴ (UTC)  
شاخه: `arena/ad705d32-vodiwalker-panel` در `mrsad2615-creator/vodiwalker_panel`  
مبنای کد: کد بازیابی‌شدهٔ `DYNOVA/dynova/` (بدون بازنویسی از صفر و بدون حذف قابلیت‌های 6.4.5)

> **هشدارهای مهم و صادقانه**
> - مخزن `mrsad2615-creator/vodiwalker_panel` **Public** است؛ بنابراین محتوای `DYNOVA/` روی این شاخه عمومی است. هیچ کلید امضا، keystore، رمز، توکن یا `local.properties` در مخزن قرار نگرفته است.
> - خروجی CI یک **APK دیباگ بدون امضای انتشار** (`applicationIdSuffix = ".lunapreview"`) است، نه APK ریلیز.
> - تفکیک Composableها فشار رجیستر DEX را به‌طور ساختاری کاهش می‌دهد، اما **رفع قطعی `VerifyError` روی POCO اندروید ۱۲ (API 31) هنوز روی سخت‌افزار واقعی تأیید نشده است**.

---

## ۱. پیکربندی ساخت (تأییدشده از فایل‌های Gradle)

| مورد | مقدار |
|---|---|
| Gradle / AGP / Kotlin | 8.9 / 8.7.3 / 2.0.21 |
| Compose BOM | 2024.10.01 (`ui-test-manifest` 1.7.4 در تست) |
| compileSdk / targetSdk / minSdk | 35 / 35 / 29 |
| Java / jvmTarget | 17 / 17 |
| `versionCode` / `versionName` | `645` / `6.4.5-alpha.1` |
| شناسهٔ بیلد دیباگ | پسوند `.lunapreview` |
| بیلد release | `minifyEnabled` + `shrinkResources` روشن؛ **بدون keystore امضا** |
| `gradle.properties` محلی | `-Xmx1024m`، `workers.max=1`، `parallel=false`، کامپایلر Kotlin `in-process` (دست‌نخورده برای سیستم‌های کم‌رم) |

نکتهٔ CI: مقدار `GRADLE_OPTS` فقط JVM لانچر را تغییر می‌دهد و دیمون تک‌مصرف `--no-daemon` همچنان هیپ `gradle.properties` را می‌خواند. در workflow اکنون `"-Dorg.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8"` و `--max-workers=4` مستقیم و کوتیشن‌شده به `./gradlew` داده می‌شود؛ فایل محلی تغییر نکرده است.

---

## ۲. بازرسی مانیفست و حریم خصوصی (`app/src/main/AndroidManifest.xml`)

### نقاط قوت تأییدشده
1. **کاملاً آفلاین:** مجوزهای `INTERNET` و `ACCESS_NETWORK_STATE` با `tools:node="remove"` حذف شده‌اند.
2. **حداقل مجوزها:** فقط `SYSTEM_ALERT_WINDOW`، `FOREGROUND_SERVICE(_SPECIAL_USE)`، `POST_NOTIFICATIONS`، `RECEIVE_BOOT_COMPLETED`، `VIBRATE`، `READ_PHONE_STATE`، `ANSWER_PHONE_CALLS`، `BLUETOOTH_CONNECT`. هیچ مجوزی برای مخاطبین، لاگ تماس، میکروفون، دوربین یا موقعیت مکانی وجود ندارد.
3. **دید بسته‌ها محدود:** `<queries>` فقط شامل اپ‌های `LAUNCHER` و سرویس‌های `MediaBrowserService`/`MediaSessionService` است (بدون `QUERY_ALL_PACKAGES`).
4. **سرویس دسترس‌پذیری حریم‌محور (W1):** در `dynova_accessibility_service.xml` موارد `accessibilityEventTypes=""`، `canRetrieveWindowContent="false"`، `canRequestFilterKeyEvents="false"`، `canPerformGestures="false"` و `canRequestTouchExplorationMode="false"` تنظیم شده‌اند؛ سرویس محتوای پنجره یا کلیدها را نمی‌خواند و با `BIND_ACCESSIBILITY_SERVICE` محافظت می‌شود.
5. **Notification Listener (W2/data):** با مجوز سیستمی `BIND_NOTIFICATION_LISTENER_SERVICE` محافظت می‌شود.
6. **سرویس شناور داخلی:** `DynovaOverlayService` با `exported="false"` و `foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` (سازگار با الزامات SDK 35).
7. **گیرندهٔ بوت (`BootCompletedReceiver`):** `exported="true"` اما فقط دو action سیستمی محافظت‌شده (`BOOT_COMPLETED` و `MY_PACKAGE_REPLACED`) را می‌پذیرد، با `goAsync()` و سقف `2_500ms` منتظر DataStore می‌ماند و `islandEnabled=false` را محترم می‌شمارد (بدون ریسک ANR یا جعل توسط اپ‌های شخص ثالث).
8. **`MainActivity`:** فقط فیلتر `MAIN`/`LAUNCHER` دارد و هیچ extra یا دیپ‌لینک خارجی خوانایی ندارد.

### یافتهٔ حریم خصوصی — پشتیبان‌گیری تاریخچهٔ اعلان/OTP (✅ تصمیم کاربر اعمال شد)
- `allowBackup="true"` طبق دستور کاربر **حفظ شده است** تا تنظیمات DataStore (`files/datastore/*.preferences_pb`) همچنان پشتیبان‌گیری شوند.
- **ریسک شناسایی‌شده:** `NotificationHistoryStore` (`data/.../DataRepositories.kt`) تا **۸۰ اعلان واقعی** (شامل عنوان، متن و کد OTP استخراج‌شده) را به‌صورت JSON متن‌ساده در `filesDir/notification_history_v2.json` با `AtomicFile` ذخیره می‌کند (دارای حذف تکی `deleteById` و پاک‌سازی کامل `clearAll`). بدون قانون مستثنا، این فایل در Auto Backup ابری و انتقال دستگاه‌به‌دستگاه (D2D) کپی می‌شد. تایمر فعال از قبل در `noBackupFilesDir/active_timer_v1.json` است.
- **تصمیم کاربر (گزینهٔ `exclude_via_rules`):** با تأیید صریح کاربر، بدون تغییر منطق ذخیره‌سازی:
  - در مانیفست `android:fullBackupContent="@xml/backup_rules"` و `android:dataExtractionRules="@xml/data_extraction_rules"` اضافه شد.
  - `res/xml/backup_rules.xml` (API 29–30) و `res/xml/data_extraction_rules.xml` (API 31+) فایل‌های `notification_history_v2.json`، `notification_history_v2.json.new` و `notification_history_v2.json.bak` (فایل‌های موقت `AtomicFile` هنگام نوشتن هم‌زمان با بکاپ) را مستثنا می‌کنند — در API 31+ به‌طور صریح در **هر دو** بخش `<cloud-backup>` و `<device-transfer>`.
  - تست خالص JVM `BackupPrivacyRulesTests.kt` مانیفست و هر دو XML را با DOM پارس می‌کند و تضمین می‌کند `allowBackup="true"` بماند، هر سه فایل تاریخچه در هر سه بخش مستثنا باشند و پوشهٔ `datastore` مستثنا نشده باشد.
  - **نکتهٔ صادقانهٔ پلتفرم:** بکاپ ابری گوگل در صورت فعال بودن قفل صفحه رمزگذاری سمت‌کلاینت دارد؛ همچنین در برخی رام‌های OEM اندروید ۱۲+ (از جمله MIUI)، `allowBackup=false` به‌تنهایی انتقال D2D را متوقف نمی‌کند، اما قواعد `<device-transfer><exclude>` در `data_extraction_rules.xml` توسط BackupManager سیستم اعمال می‌شود. فایل قبلاً بکاپ‌گرفته‌شده در حساب گوگل/گوشی قبلی (پیش از این نسخه) با نصب این نسخه حذف نمی‌شود.

### قوانین R8 / ProGuard (`app/proguard-rules.pro`)
- keep سرویس‌ها، `MainActivity`، `Application`، `BootCompletedReceiver`، مدل‌های دامنه و اعضای enum موجود است.
- قانون `GeneratedMessageLite` تحت پکیج `androidx.datastore.preferences.protobuf` بی‌اثر/اضافی است (ماژول Preferences از Protobuf استفاده نمی‌کند). برای مرحلهٔ سخت‌سازی ریلیز قابل حذف است؛ در فاز ۱ دست‌نخورده مانده است.

---

## ۳. صداقت داده‌ها و افشای سناریوهای نمونه

- `SmartPriorityEngine` هنگام فعال بودن سناریوی نمونه، تماس واقعی و اعلان تازهٔ مجاز را مقدم می‌دارد (`usingTestActivities = testActivities.isNotEmpty() && !hasLiveCall && !hasLiveNotification`).
- **مشکل یافت‌شده:** `presentation.isTestModeActive` قبلاً فقط در پیش‌نمایش داخل اپ (`SimpleScreens.kt`) خوانده می‌شد و روی **جزیرهٔ شناور بالای سایر اپ‌ها** هیچ نشان «نمونه» دیده نمی‌شد؛ همچنین متن انگلیسی `TestModePanelCard` ماهیت شبیه‌سازی‌شدهٔ سناریوها را شفاف نمی‌گفت و اکشن‌های عمومی مثل چراغ‌قوه/حالت فیلم همچنان واقعی عمل می‌کنند.
- **اصلاح انجام‌شده:**
  - متن فارسی/انگلیسی `TestModePanelCard` صراحتاً اعلام می‌کند سناریوها شبیه‌سازی‌شده‌اند و اکشن‌های عمومی تنظیمات واقعی را تغییر می‌دهند.
  - نشان غیرتعاملی `island_sample_badge` («نمونه» / `SAMPLE`) در پنل بازشدهٔ جزیرهٔ شناور هنگام نمایش سناریوی نمونه نمایش داده می‌شود. در حالت تیتانیوم در همان ردیف دکمهٔ «حالت فیلم» قرار می‌گیرد تا ارتفاع پنل تغییر نکند.
  - برای حالت جمع‌شده (بدون تغییر عرض/ارتفاع و دوربین)، `stateDescription` پوسته برای TalkBack به «سناریوی نمونه شبیه‌سازی‌شده» / «Simulated sample scenario» تنظیم می‌شود.

---

## ۴. کیفیت تصویر LUNA (`luna_selected.png`)

- مبدأ: `references/LUNA_SELECTED.png` (1024×1536 روی صفحهٔ سبز `#00FF00`). نوک گوش چپ در خود اثر مرجع به `y=0` رسیده است.
- **مشکل WIP:** در `luna_selected.png` قبلی (512×768، 334,108 بایت)، **۳٬۸۸۱ پیکسل قابل‌مشاهدهٔ سبزِ غالب** (`g>70 && g>r+25 && g>b+15`) دور فرهای مو و بین تارهای مو باقی مانده بود و ۱۴ پیکسل در `y=0` با لبهٔ بالایی تماس داشتند (زیر زوم تنفسی `1.018f`).
- **اصلاح انجام‌شده (بدون بازنمونه‌گیری/تاری):**
  - حذف سبز اضافی (`g = min(g, max(r,b))` برای spill > 6) و کاهش آلفای بقایای مات سبز متناسب با غلبهٔ سبز؛ صفر کردن RGB در پیکسل‌های کاملاً شفاف.
  - افزودن ۱۶ پیکسل حاشیهٔ شفاف بالا → خروجی **512×784 RGBA** (354,566 بایت).
  - نتیجهٔ پیکسلی: سبز غالب **۰**، پیکسل مات `119,137`، پیکسل قابل‌مشاهده `124,033`، محدودهٔ عمودی `y=[16..781]`؛ بازبینی چشمی ۳× روی زمینهٔ تیره و روشن نشان داد تارهای مو و رفلکس بنفش حفظ شده‌اند.
- تست رگرسیون خالص JVM: `LunaAssetQualityTests.kt` (دیکود PNG با `Inflater` و assert روی صفر spill، حاشیهٔ بالا/پایین و عدم فرسایش مات).
- **محدودیت صادقانهٔ LUNA:** انیمیشن فریم‌به‌فریم، تعویض لباس و اتصال شخصیت به جزیرهٔ شناور هنوز پیاده‌سازی نشده‌اند و در UI نیز همین‌طور بیان شده است.
- **اصلاح جایگاه کارت خانه:** در WIP، `item("luna_home")` با پرترهٔ ۳۰۰dp (و انیمیشن بی‌نهایت پیش‌فرض `lunaMotion=true`) بالاتر از کارت وضعیت جزیره درج شده بود و کنترل‌های ۶.۴.۵ (سوییچ جزیره، حالت فیلم، شیشهٔ مشکی) را به زیر صفحهٔ اول می‌برد که ۴ تست رگرسیون UI را می‌شکست. با انتقال همان کارت به انتهای `SimpleHomeScreen` (بدون حذف قابلیت یا تغییر پیش‌فرض `lunaVisible=true`)، سلسله‌مراتب «خانهٔ کارمحور» ۶.۴.۵ بازیابی شد و کارت لونا و استودیو همچنان در دسترس‌اند.

---

## ۵. ریسک `VerifyError` اندروید ۱۲ POCO و تفکیک Composableها

تاریخچهٔ handoff گزارش کرده بود `DynovaIslandCapsuleKt` در نسخهٔ 0.2 با **۲۶۹ رجیستر** دچار `VerifyError` شد و سورس اصلاح 0.3 در دسترس نیست. بدنهٔ تک‌پارچهٔ ۹۵۳ خطی با ده‌ها لامبدای capture سنگین (`drawWithContent` با ~۲۰ متغیر زنده، `Layout` measure/placement، پالت‌ها و کل پنل بازشده) فشار رجیستر و verify را روی ART اندروید ۱۲ بالا می‌برد.

### تفکیک بدون تغییر رفتار (بدون هیچ گره Layout اضافه و با حفظ امضا و testTagها)

| تابع / واحد | قبل | بعد |
|---|---:|---:|
| `DynovaIslandCapsule` | 953 خط \| 26 `remember` \| 77 `->` | **431 خط (361 خط کد)** \| 4 `remember(` مستقیم \| **1 `->` در کد بدنه** |
| رسم پوسته و سیاست اندازه‌گیری | داخل لامبدهای تودرتوی کپسول | `IslandMorphSurface.kt` (`islandMorphSurface` + کلاس `IslandMorphMeasurePolicy` با `remember`) |
| کنترلرهای حرکت/لمس/ورود | داخل کپسول | `IslandShellMotion.kt` (۴ state holder کوچک) |
| پالت‌ها، عرض جمع‌شده، رنگ سطح | داخل لامبدهای `remember` کپسول | `IslandShellPalette.kt` (توابع خالص غیر Composable) |
| پنل بازشده و پس‌زمینهٔ Metaball | داخل `Layout(content = ...)` | `ExpandedPanelSlot` (114 خط)، `ExpandedPanelTopBar` (24 خط)، `ExpandedActivityBody` (93 خط)، `MetaballSplitBackdrop` (35 خط) |

- قراردادهای حساس حفظ شدند: `dynova_morph_shell`، `activity_panel_<CAT>`، `titanium_music_panel`، `drawOuterShadow = false` در `DynovaIslandCapsule.kt`.
- تست معماری `IslandShellArchitectureTests.kt` سقف ۴۷۰ خط کد، ۲۰ لامبدا و ۱۸ `remember(` را برای بدنهٔ اصلی تضمین می‌کند تا رگرسیون اتفاق نیفتد.
- `CompactCapsuleContent` از **550 خط / 31 `->`** به توزیع‌کنندهٔ **89 خطی (72 خط کد) / 7 `->`** + ۷ تابع مستقل (`CompactIdlePill`، `CompactMusicPill`، `CompactCallPill`، `CompactTimerPill`، `CompactBatteryPill`، `CompactConnectivityPill`، `CompactNotificationPill`؛ ۴۳ تا ۱۵۳ خط کد) تفکیک شد.
- `ExpandedMusicContent` (مرحلهٔ ۳) از **۴۸۷ خط** به توزیع‌کنندهٔ **۹۳ خطی (۷۰ خط کد) / ۰ `->`** + ۴ تابع مستقل (`ExpandedMusicHeaderRow` 172 خط کد، `ExpandedMusicTransportConsole` 136، `ExpandedMusicVolumeDrawer` 84، `MusicSessionSwitcher` 13) تفکیک شد؛ `MusicScrubTimeline` از قبل برگ مجزا بود.
- `ExpandedNotificationContent` (مرحلهٔ ۳) از **۳۲۸ خط** به توزیع‌کنندهٔ **۸۱ خطی (۶۲ خط کد) / ۰ `->`** + ۳ تابع مستقل (`ExpandedNotificationHeader` 101 خط کد، `ExpandedNotificationReplyComposer` 68، `ExpandedNotificationActions` 99) تفکیک شد.
- **اثبات عدم تغییر رفتار:** در هر دو تفکیک مرحلهٔ ۳، تمام بلوک‌های جابه‌جاشده پس از حذف تورفتگی **بایت‌به‌بایت** با متن اصلی برابرند؛ تنها دو تغییر عبارت‌اند از state hoisting برای `volumeDrawerOpen = !volumeDrawerOpen` (`onToggleVolumeDrawer`) و `draftText` (`onDraftChange`) که با اعمال تبدیل معکوس نیز دقیقاً برابر متن اصلی تأیید شدند. هیچ گره `Layout`، کلید `remember`/`LaunchedEffect` یا testTag جدیدی اضافه/حذف نشده است. سقف هر سه توزیع‌کننده در `IslandShellArchitectureTests` قفل شده است (≤۱۲۰ خط برای Compact و ≤۱۱۰ خط برای Music/Notification).
- **خارج از دامنهٔ تصمیم کاربر (داخل فرآیند اپ، نه سرویس اورلی):** `MusicSettingsScreen` (733 خط)، `NotificationsSettingsScreen` (593 خط)، `CustomizationScreen` (477 خط) و `ExpandedQuickActionsContent` (222 خط) دست‌نخورده ماندند. همچنین فایل‌های بزرگ غیر UI مثل `IslandCoordinator.kt` (~1659 خط) و `DynovaMediaEngine.kt` (~1204 خط) تغییر نکرده‌اند.

---

## ۶. نتایج اجرای واقعی GitHub Actions

_(در ادامه با نتایج دقیق گزارش API هر اجرا تکمیل می‌شود؛ هیچ موفقیتی بدون اجرای واقعی ادعا نشده است.)_

| Run | Commit | توضیح | assembleDebug | testDebugUnitTest | lintDebug |
|---|---|---|---|---|---|
| `47431683719` | `044cde2` | خط‌مبنای بازیابی‌شده پیش از ویرایش سورس | ✅ موفق | ❌ ناموفق (۱ شکست QA: ۷ رنگ هگز `Color(0x...)` در `LunaStudio.kt` WIP در برابر قرارداد صفر هگز `DynovaEngineAndDesignQaTests`) | ✅ موفق |
| `47434650541` | `278731b` | توکن‌های LUNA + نشان نمونه + `GRADLE_OPTS` | ❌ ناموفق (دیمون همچنان با هیپ ۱GB؛ `GRADLE_OPTS` فقط لانچر را تغییر می‌داد) | ❌ خطای کامپایل تست (ایمپورت `assert`) پیش از تولید XML | ❌ ناموفق |
| `47437311063` | `ee80ec0` | تفکیک کپسول + هیپ ۴GB واقعی دیمون (`-Dorg.gradle.jvmargs`) | ✅ **موفق (5m00s)** — APK: `26,583,441` B، SHA-256 `f55feb107beb767ae01f0bf5ea144be4b0ab044e2e3e3106ff44834155c57c8a` | ❌ فقط ۲ خطای کامپایل در `IslandSampleDisclosureTests.kt:70,100` (`Unresolved reference 'assert'` → ایمپورت `androidx.compose.ui.test.assert` در کامیت بعد اضافه شد) | ✅ **موفق — ۰ خطا، ۴۱ هشدار** (`GradleDependency` 33، `AndroidGradlePluginVersion` 6، `ObsoleteSdkInt` 1، `OldTargetApi` 1) |
| `47438974450` | `32b5d2b` | تفکیک ۷ شاخهٔ Compact + LUNA ضدپراکندگی سبز + گزارش فاز ۱ | ❌ خطای کامپایل در ۴ فراخوانی `badgeSize` (پارامتر اضافی در اسکریپت استخراج) | ❌ متوقف در کامپایل `:overlay` | ❌ متوقف در کامپایل `:overlay` |
| `47439987722` | `6a13bcf` | اصلاح امضای ۴ تابع Compact (`compactHeight` تنها منبع `badgeSize`) | ✅ **موفق** — APK: `26,620,285` B، SHA-256 `803e0a9e8473f880a868db5375bacee06b0a600e91bf4fd30d079cecc079d423` | ❌ **۱۸۱/۱۸۵ قبول** — هر ۴ شکست در تست‌های صفحهٔ خانهٔ ۶.۴.۵ (`DynovaTitaniumUiTests` ×۲، `DynovaV604PermissionUiTests`، `DynovaV620ThemeUiTests`): کارت ۳۰۰dp لونا در WIP بالاتر از کنترل‌های جزیره قرار گرفته بود و `شروع حالت فیلم`/`فعال‌کردن شیشهٔ مشکی` را بیرون از Viewport اولیه برده بود؛ تمام تست‌های کپسول، LUNA و API 31 قبول شدند | ✅ **موفق — ۰ خطا، ۴۱ هشدار** |

| `47441746197` | `c90f584` | **مرحلهٔ ۲ سبز — بازیابی ترتیب خانهٔ ۶.۴.۵** | ✅ **موفق** — APK: `26,620,285` B، SHA-256 `af45ab3e97e3b48690d46d09a1f3faeae75d21d6294c91f1daf95870795c1021` | ✅ **PASS — 185/185 در 46 سوئیت (0 شکست / 0 خطا / 0 ردشده)** | ✅ **موفق — ۰ خطا، ۴۱ هشدار** |

| `47478136590` | `f0a03ea` | **مرحلهٔ ۳ سبز — تفکیک Music/Notification بازشده + مستثنای بکاپ تاریخچهٔ OTP** | ✅ **موفق** — APK: `26,637,674` B، SHA-256 `1bb46e5ee6a10f633f7ee51363fe42a21dbc7be3d6c99c2a2860cdaa609802e2` (artifact `15914693879`) | ✅ **PASS — 186/186 در 47 سوئیت (0 شکست / 0 خطا / 0 ردشده)** — شامل `BackupPrivacyRulesTests`، `IslandShellArchitectureTests` (بودجهٔ هر ۴ توزیع‌کننده)، `MusicSeek645UiTests` و `IslandSampleDisclosureTests` | ✅ **موفق — ۰ خطا، ۴۱ هشدار** |

بستهٔ مرحلهٔ ۲ (`c90f584`): `DYNOVA-stage2-phase1-c90f584.zip` — `22,027,806` بایت (۱۹۸ فایل، CRC سالم، بدون `build/` و اسرار)، SHA-256 `0ff2740bc985dc06673cb2bfcab1cd70ff5281fa9e8384fa53027e3dec0c20bd`؛ در Google Drive (`154IdK_MMLa-W_ilAO3lT7sCkOzR4Iwp0`) و Dropbox (`/DYNOVA-stage2-phase1-c90f584.zip`، rev `01661d6db3a3a920000000304e90c93`) با تطبیق هش ذخیره شد.

> کامیت نهایی پس از `f0a03ea` صرفاً ثبت همین ردیف تأییدشده در مستندات است (بدون هیچ تغییری در کد برنامه، منابع یا تست‌ها)؛ هش APK و ZIP بستهٔ نهایی در فایل `SHA256SUMS` همراه بسته در Drive/Dropbox و در کامنت کامیت CI همان کامیت ثبت شده است.

### محدودیت شبکهٔ سندباکس
دانلود مستقیم artifact و لاگ ZIP گیت‌هاب (میزبانی‌شده روی Azure / `results-receiver.actions.githubusercontent.com`) در سندباکس مسدود است؛ اما خود artifactها در GitHub Actions آپلود می‌شوند و از رابط وب گیت‌هاب قابل دانلود هستند. برای راستی‌آزمایی کامل از درون سندباکس، workflow خلاصهٔ JUnit XML، Lint XML، SHA-256 و حجم APK و دم لاگ خطاهای کنسول را در Step Summary و یک کامیت‌کامنت یکتا (`<!-- dynova-ci-report -->`) از طریق `api.github.com` منتشر می‌کند.
