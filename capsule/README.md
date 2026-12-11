# کپسول خلاصه — شش طرح اختصاصی

`capsule-skin.js` رندرگر کپسول فشرده است. با هندسهٔ **واقعی** از استور کار می‌کند، نه با
اعداد هاردکد شده:

| کمیت | منبع | مقدار پیش‌فرض |
|---|---|---|
| عرض | `islandSettings.compactWidthDp` (یا عرض اندازه‌گیری‌شدهٔ slot) | ۲۰۴dp |
| ارتفاع | `islandSettings.compactHeightDp` | ۳۶dp |
| شعاع | `height / 2` | ۱۸dp |
| ناحیهٔ سنسور | `islandSettings.centerGapDp` | ۳۲dp |
| دیسک محتوا | `clamp(h − 12, 20, 30)` | ۲۴dp |

> در حالت بیکار عرض از `idleWidthDp` می‌آید (پیش‌فرض ۱۲۲dp، رندرشده ≈۱۰۹px). این
> رفتار خود اپ است، نه اسکین.

## شش طرح

| شناسه | نام | چه چیزی را بهتر می‌کند |
|---|---|---|
| `GALAXY` | کهکشان | هالهٔ نور + نگین رخ‌دار + موج تمام‌قد؛ چندلایه بدون افزودن عرض |
| `RING` | حلقه | حلقهٔ پیشرفت خودِ شکل اصلی است؛ کمان = پیشرفت واقعی شمارش |
| `WAVE` | موج | سیگنال پیوسته که در سنسور قطع می‌شود؛ موج از سطح صدای زنده |
| `GLASS` | شیشه | شیشهٔ مایع، نور لبه، انکسار کف؛ عمق از نور نه از عرض |
| `PULSE` | نبض | دو فعالیت در یک کپسول، بدون افزایش عرض |
| `IDLE` | بیکار | پرتکرارترین حالت روز: نبض نفس‌کش + ساعت واقعی + جاروب لبه |

`AUTO` هر فعالیت را به طرح خودش می‌سپارد:

```
MUSIC → GALAXY          TIMER / STOPWATCH → RING
BATTERY / CONNECTIVITY → GLASS           CALL / NOTIFICATION → PULSE
QUICK_ACTIONS / VOLUME / DND / RINGER / FLASHLIGHT → WAVE
IDLE → IDLE             پیش‌فرض → WAVE
```

## هر عدد، واقعی است

هیچ مقدار نمایشی ساختگی نیست. هر کدام از فیلدهای خود اکتیویتی محاسبه می‌شود:

| نمایش | منبع |
|---|---|
| زمان موزیک | `basePositionMs + (performance.now() − positionAnchorMs)`، محدود به `durationMs` |
| تایمر | `COUNTDOWN` → `remainingAtAnchorMs − (now − anchorMs)`؛ کرنومتر → `remainingAtAnchorMs + elapsed` |
| کمان تایمر | همان مقدار، تقسیم بر `totalDurationMs` — هر فریم بازرسم می‌شود |
| تماس | `performance.now() − callStartedAtMs` |
| باتری / اتصال | `percentage` / `batteryPercent` |
| اعلان | `totalNotificationCount` روی presentation |

**اثبات زنده:** موزیک `02:34 → 02:31` · تایمر قوس `19.8% → 20.4% → 20.8%` همراه با
`20 → 21` · شیشه `84%` ثابت · نبض `01:08`.

## متن هرگز سرریز نمی‌کند

هر بال کپسول بودجهٔ خودش را دارد و متن داخل آن **اندازه‌گیری** می‌شود، نه حدس زده:

```
WING_L = SENS_L − PAD          WING_R = (W − PAD) − SENS_R
```

`textWidth()` عرض رشته را بدون DOM حساب می‌کند (ارقام فارسی ۰٫۶۰em، لاتین ۰٫۵۸em،
حروف فارسی ۰٫۵۲em) و `fitSize()` بزرگ‌ترین اندازه‌ای را برمی‌گرداند که در بودجه جا شود،
بدون رفتن زیر کف خوانایی. اگر حتی در کف هم جا نشد، رشته در مرز کلمه کوتاه می‌شود.

## سنسور دوربین همیشه خالی است

هیچ عنصری زیر یا پشت حفرهٔ دوربین رسم نمی‌شود: میله‌های موج در مرز سنسور **حذف**
می‌شوند، نه کم‌رنگ. حفره در آخرین لایه (`z-index: 40`) رسم می‌شود.

## تم‌ها

`MATERIALS[variant][theme]` برای چهار تم: `NOIR_GLASS` · `OBSIDIAN_CHROME` ·
`PRISMATIC_MONO` · `CRYSTAL_WHITE`. `inkFor(theme)` رنگ متن را برمی‌گرداند.

کنتراست WCAG اندازه‌گیری‌شده (همه PASS AA):

| تم | مقدار | برچسب |
|---|---|---|
| NOIR_GLASS | 17.55 | 13.37 |
| OBSIDIAN_CHROME | 16.65 | — |
| PRISMATIC_MONO | 17.25 | — |
| CRYSTAL_WHITE | 18.81 | 6.16 |

## API

```js
window.__dynovaCapsuleSkin.setVariant('GALAXY'|'RING'|'WAVE'|'GLASS'|'PULSE'|'IDLE'|null)
window.__dynovaCapsuleSkin.info()
// → { version:'1.1.0', variant, mounted, category, variants,
//     geometry:{ W, H, R, GAP, SENS_L, SENS_R, WING_L, WING_R, PAD, ART } }
```

## انتخاب درون اپ

تنظیمات → جزیرهٔ تیتانیوم → «طرح کپسول خلاصه»:

```
[ خودکار، کهکشان، حلقه ]     [ موج، شیشه، نبض ]
```

انتخاب در `localStorage['dynova.capsule.variant']` **و**
`settings.titanium.capsuleSkinVariant` ذخیره می‌شود.

## اندازه‌گیری‌ها

| آزمون | نتیجه |
|---|---|
| ۱۰ سناریو × ۴ عرض (۲۰۴/۲۴۰/۲۸۰/۳۲۰) | ۴۰/۴۰ بدون سرریز، بدون ورود به سنسور |
| حالت بیکار در ۴ عرض | بدون نقص؛ نقطه ۱٫۵px از مرکز نوری |
| استرس: ۴۰ سوئیچ سریع، ۲۰۰ فریم | ۲۰۰/۲۰۰ اسکین‌دار، ۰ ناهماهنگی، ۶ دسته، ۰ خطای JS |
| تم‌ها | ۴/۴ PASS AA |

## فایل‌ها

| فایل | توضیح |
|---|---|
| `capsule-skin.js` | رندرگر (تک‌فایل، بدون وابستگی) |
| `preview.png` | شیت شش طرح با مقادیر زندهٔ همان لحظه |
| `H_*.png` | رندر تک‌تک طرح‌ها در ۸× |
| `README.md` | همین سند |
