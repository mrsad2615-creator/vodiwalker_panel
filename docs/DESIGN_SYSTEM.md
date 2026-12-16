# VodiWalker · Design System v2

> One palette, one motion language, one accessibility contract — shared by the
> login screen and the control center.

This document describes `theme.py`, the single source of truth for colours,
spacing, radii, motion and the behavioural CSS that both HTML documents inherit.

---

## ۱. چرا وجود دارد — Why it exists

پنل از دو سند HTML مستقل تشکیل شده است (`pages.LOGIN_HTML` و
`pages.DASHBOARD_HTML`) که هر کدام CSS دست‌نویس خودشان را داشتند. نتیجه:

| مشکل | اندازه‌گیری واقعی (قبل) | وضعیت |
| --- | --- | --- |
| متن سوم (`--sub2`) در پوسته تاریک | `#5b6478` روی `#0b0e14` → **۳٫۲۶ : ۱** | اصلاح شد → **۵٫۵۸ : ۱** |
| متن سوم در پوسته روشن | `#98a1b8` روی `#ffffff` → **۲٫۵۸ : ۱** | اصلاح شد → **۵٫۴۹ : ۱** |
| پوسته روشن: `--bg` و `--panel` هر دو `#ffffff` | سلسله‌مراتب سطح‌ها ناپدید می‌شد | `--bg` → `#f5f6fa` |
| متن سفید روی دکمه `--accent` | `#ffffff` روی `#9455ff` → **۴٫۲ : ۱** | فیلد جامد → `#8442ef` (**۵٫۲۴ : ۱**) |
| سبز/زنگ/قرمز پوسته روشن | ۳٫۱۲ / ۳٫۱۴ / ۴٫۴۴ : ۱ | ۵٫۰۰ / ۴٫۷۳ / ۴٫۹۳ : ۱ |
| `var(--font-ui)` و `var(--ui-glow)` در داشبورد | هرگز تعریف نشده بودند (فونت و درخشش بی‌اثر) | تعریف شدند |
| حالت فوکوس صفحه‌کلید | هیچ قاعده `:focus-visible` وجود نداشت | حلقه فوکوس ۲px با آفست |
| `prefers-reduced-motion` | یک مدیای خالی و بدون قاعده | قاعده واقعی + `no-motion` |
| لینک «پرش به محتوا» | نبود | افزوده شد (`.vw-skip` → `#vw-main`) |
| برچسب‌های ۸–۹ پیکسلی فارسی | خواندن دشوار | کف نوری `clamp(10px, .68rem, 12px)` |

هر ردیف بالا با `pytest` و `tools/design_audit.py` قابل بازبینی است؛ اعداد از
همان کد بیرون آمده‌اند، نه از حدس.

---

## ۲. معماری — Architecture

```
theme.py                     ← منبع یگانه‌ی توکن‌ها + لایه‌ی CSS مشترک
 ├─ SHARED   (شکل، فاصله، حرکت، تایپوگرافی)
 ├─ DARK     (پوسته تاریک)
 ├─ LIGHT    (پوسته روشن)
 ├─ CONTRAST_CONTRACT  ← قرارداد قابل آزمون WCAG
 └─ apply_design_system(html, page="login" | "dashboard")

pages.py                     ← قالب‌های HTML (چیدمان اختصاصی هر صفحه)
 └─ LOGIN_HTML / DASHBOARD_HTML  (در انتهای ماژول، لایه تزریق می‌شود)

main.py                      ← FastAPI؛ همین رشته‌ها را با .replace() پر می‌کند
```

تزریق **آخرین `<style>` در `<head>`** انجام می‌شود و تابع idempotent است؛ بنابراین:

- لایه‌ی مشترک بر `:root` قالب‌ها غالب می‌شود،
- چیدمان هر صفحه دست‌نخورده می‌ماند،
- اجرای دوباره هیچ عنصر تکراری تولید نمی‌کند (تست دارد).

نقشه‌ی توکن‌های قدیمی روی توکن‌های جدید در همان لایه انجام می‌شود:

```css
html[data-vw-page='dashboard'] {
  --bg: var(--vw-bg);
  --panel: var(--vw-panel);
  --sub2: var(--vw-sub-2);   /* ← اصلاح کنتراست، بدون دست‌زدن به قالب */
  …
}
```

---

## ۳. توکن‌ها — Tokens

### رنگ (پوسته تاریک)

| توکن | مقدار | کاربرد | کنتراست |
| --- | --- | --- | --- |
| `--vw-bg` | `#0b0e14` | پس‌زمینه صفحه | — |
| `--vw-panel` | `#111623` | کارت | متن ۱۵٫۱۱ : ۱ |
| `--vw-panel-2` | `#161c2b` | سطح داخلی | متن ۱۴٫۲۳ : ۱ |
| `--vw-text` | `#e7ebf3` | متن اصلی | ۱۶٫۱۷ : ۱ |
| `--vw-sub` | `#8792a8` | متن ثانویه | ۶٫۱۷ : ۱ |
| `--vw-sub-2` | `#7f8aa3` | متن سوم | ۵٫۵۸ : ۱ |
| `--vw-accent` | `#9455ff` | برند (متن/آیکن/درخشش) | ۸٫۴۵ : ۱ به‌عنوان متن |
| `--vw-accent-solid` | `#8442ef` | پرکننده‌ی دکمه با متن سفید | ۵٫۲۴ : ۱ |
| `--vw-good / warn / bad` | `#22c58b / #f5a524 / #f24955` | وضعیت | ۸٫۱۱ / ۸٫۸۵ / ۵٫۰۴ |

### رنگ (پوسته روشن)

| توکن | مقدار | یادداشت |
| --- | --- | --- |
| `--vw-bg` | `#f5f6fa` | قبلاً سفید بود؛ کارت روی آن دیده نمی‌شد |
| `--vw-panel` | `#ffffff` | کارت |
| `--vw-panel-2` | `#eef1f8` | سطح داخلی |
| `--vw-text` | `#171a26` | ۱۶٫۰۴ : ۱ |
| `--vw-sub` | `#4f5870` | ۶٫۵۶ : ۱ |
| `--vw-sub-2` | `#5b6478` | ۵٫۴۹ : ۱ |
| `--vw-accent-solid` | `#6d28d9` | ۷٫۱۰ : ۱ با متن سفید |
| `--vw-good / warn / bad` | `#0e7f59 / #9a6a04 / #d92532` | ۵٫۰۰ / ۴٫۷۳ / ۴٫۹۳ |

### شکل و فاصله

```
--vw-space-1 … --vw-space-10   4 / 8 / 12 / 16 / 20 / 24 / 32 / 40 px
--vw-radius-xs … -xl           8 / 10 / 14 / 18 / 24 px  (+ -pill)
--vw-fs-2xs … -2xl             10 / 11 / 12.5 / 14 / 17 / 22 / 30 px
```

### حرکت

```
--vw-dur-fast/base/slow   120 / 180 / 280 ms
--vw-ease                 cubic-bezier(.22,.61,.36,1)
--vw-ease-out             cubic-bezier(.16,1,.3,1)
```

هیچ انیمیشنی برای «جلب توجه» ساخته نشده است؛ حرکت فقط بازخورد وضعیت است
(hover / press / ورود کارت). با `prefers-reduced-motion: reduce` کل حرکت خاموش
می‌شود.

---

## ۴. لایه‌ی مشترک چه چیزی اضافه می‌کند

| گروه | قاعده |
| --- | --- |
| تایپوگرافی | `text-wrap: balance/pretty`، `tabular-nums` برای اعداد، کف نوری برچسب‌ها |
| فوکوس | `:focus-visible` با حلقه ۲px + آفست، حذف outline فقط برای کلیک ماوس |
| فرم‌ها | رنگ placeholder مطابق کنتراست، اصلاح autofill مرورگر، استایل disabled |
| دکمه‌ها | پرکننده‌ی `--accent-solid` برای متن سفید، بازخورد `:active` |
| جدول‌ها | hover ردیف با `--vw-accent-soft`، سرستون‌های آرام |
| پوشش‌ها | `backdrop-filter` روی overlay سایدبار |
| اسکرول‌بار | نازک، هم‌رنگ توکن‌ها (WebKit + Firefox) |
| دسترس‌پذیری | reduced-motion، prefers-contrast، forced-colors، لینک پرش، `aria-live` توست |
| چاپ | حذف سایدبار/تاپ‌بار و سایه‌ها برای گزارش کاغذی |

---

## ۵. قاعده‌ها برای توسعه‌ی بعدی

1. **رنگ خام ننویسید.** در کد جدید از `var(--vw-*)` استفاده کنید؛ مقدار hex
   تازه یعنی یک نقطه‌ی واگرایی جدید.
2. **متن روی رنگ برند:** اگر متن سفید است، پس‌زمینه باید `--vw-accent-solid`
   باشد نه `--vw-accent`.
3. **هر توکن تازه باید در هر دو پوسته تعریف شود** (`test_both_themes_declare_the_same_tokens`).
4. **جدول کنتراست را دستی تغییر ندهید**؛ اگر ترکیب تازه‌ای اضافه کردید، ردیفی
   به `CONTRAST_CONTRACT` بیفزایید تا آزمون خودکار آن را بررسی کند.
5. صفحه‌ی تازه؟ `apply_design_system(html, page="my-page")` را صدا بزنید و در
   تست‌ها به فهرست صفحات اضافه کنید.

---

## ۶. چگونه بررسی کنیم

```bash
python -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt pytest
pytest -q                       # ۴۹ آزمون: توکن، کنتراست، قالب، HTTP
python tools/design_audit.py    # گزارش انسانی
python tools/design_audit.py --json --strict   # برای CI
```

`design_audit.py` این موارد را می‌سنجد: خطای تجزیه CSS، `var()` تعریف‌نشده،
توکن تکراری با مقدار متفاوت در یک قاعده، کنتراست هر جفت رنگ در هر دو پوسته،
و شمارش `!important`.
