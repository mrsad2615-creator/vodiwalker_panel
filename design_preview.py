"""Live design reference for the panel (`/design`).

Renders the design system as a page: every token with its measured contrast
ratio, the type scale, and the component states (buttons, fields, chips,
tables, cards, toasts, empty states) in both themes and both directions.

The page is generated from :mod:`theme`, so it can never drift from the tokens:
change a colour in ``theme.py`` and the swatch, the ratio and the pass/fail
badge all update together.

It is read-only, contains no user data, and is guarded by
``VODIWALKER_DESIGN_PREVIEW`` (default: enabled) in ``main.py``.
"""

from __future__ import annotations

from html import escape

import theme

GALLERY_GROUPS: tuple[tuple[str, tuple[str, ...]], ...] = (
    (
        "Surfaces · سطوح",
        ("--vw-bg", "--vw-bg-elev", "--vw-panel", "--vw-panel-2", "--vw-panel-3",
         "--vw-line", "--vw-line-2", "--vw-line-strong"),
    ),
    (
        "Text · متن",
        ("--vw-text", "--vw-text-strong", "--vw-sub", "--vw-sub-2"),
    ),
    (
        "Brand · برند",
        ("--vw-accent", "--vw-accent-strong", "--vw-accent-solid", "--vw-accent-text"),
    ),
    (
        "Status · وضعیت",
        ("--vw-good", "--vw-warn", "--vw-bad", "--vw-info"),
    ),
)

TYPE_SCALE = (
    ("--vw-fs-2xl", "۳۰ / 30px", "عنوان صفحه · Page title"),
    ("--vw-fs-xl", "۲۲ / 22px", "عنوان بخش · Section title"),
    ("--vw-fs-lg", "۱۷ / 17px", "زیرعنوان · Subtitle"),
    ("--vw-fs-md", "۱۴ / 14px", "متن اصلی · Body copy"),
    ("--vw-fs-sm", "۱۲٫۵ / 12.5px", "متن کمکی · Secondary"),
    ("--vw-fs-xs", "۱۱ / 11px", "برچسب · Label"),
    ("--vw-fs-2xs", "۱۰ / 10px", "ریزترین برچسب · Micro label"),
)

CODE_FONT = "'JetBrains Mono', ui-monospace, monospace"


def _swatch(name: str, value: str, theme_name: str) -> str:
    """One token card with a colour chip, the hex value and its ratios."""

    tokens = theme.resolved_tokens(theme_name)
    label = escape(name)
    css_value = escape(value)

    if name.startswith("--vw-line") or name.startswith("--vw-surface"):
        ratio_html = "<span class='ratio muted'>—</span>"
    else:
        on_bg = theme.contrast_ratio(value, tokens["--vw-bg"])
        on_panel = theme.contrast_ratio(value, tokens["--vw-panel"])
        best = max(on_bg, on_panel)
        grade = "AAA" if best >= 7 else ("AA" if best >= 4.5 else "FAIL")
        klass = "ok" if best >= 4.5 else "bad"
        ratio_html = (
            f"<span class='ratio {klass}'>{best:.2f}:1 · {grade}</span>"
        )

    return (
        "<div class='swatch'>"
        f"<span class='chip' style='background:{css_value}'></span>"
        f"<div class='swatch-meta'><code>{label}</code>"
        f"<b dir='ltr'>{css_value}</b></div>"
        f"{ratio_html}"
        "</div>"
    )


def _token_rows() -> str:
    blocks: list[str] = []
    for title, names in GALLERY_GROUPS:
        cards = []
        for name in names:
            for theme_name in ("dark", "light"):
                tokens = theme.resolved_tokens(theme_name)
                if name in tokens:
                    cards.append(
                        f"<div class='pair'><span class='theme-tag'>{theme_name}</span>"
                        + _swatch(name, tokens[name], theme_name)
                        + "</div>"
                    )
        blocks.append(
            f"<section class='block'><h2>{title}</h2><div class='swatches'>{''.join(cards)}</div></section>"
        )
    return "".join(blocks)


def _contract_rows() -> str:
    rows: list[str] = []
    for theme_name in ("dark", "light"):
        tokens = theme.resolved_tokens(theme_name)
        for label, fg, bg, minimum, usage in theme.CONTRAST_CONTRACT:
            ratio = theme.contrast_ratio(tokens[fg], tokens[bg])
            passed = ratio >= minimum
            rows.append(
                "<tr>"
                f"<td><span class='theme-tag'>{theme_name}</span></td>"
                f"<td>{escape(label)}</td>"
                f"<td><span class='sample' style='background:{tokens[bg]};color:{tokens[fg]}'>نمونه متن Aa</span></td>"
                f"<td dir='ltr' class='mono'>{ratio:.2f} : 1</td>"
                f"<td dir='ltr' class='mono'>{minimum:g} : 1</td>"
                f"<td><span class='pill {'good' if passed else 'bad'}'>{'PASS' if passed else 'FAIL'}</span></td>"
                "</tr>"
            )
    return (
        "<section class='block'><h2>Contrast contract · قرارداد کنتراست</h2>"
        "<p class='lead'>WCAG 2.1 AA: متن ۴٫۵ : ۱ و اجزای گرافیکی ۳ : ۱. "
        "این جدول از همان <code>CONTRAST_CONTRACT</code> ساخته می‌شود که آزمون‌ها بررسی می‌کنند.</p>"
        "<div class='table-wrap'><table><thead><tr>"
        "<th>تم</th><th>جفت رنگ</th><th>نمونه</th><th>نسبت</th><th>حد</th><th>وضعیت</th>"
        "</tr></thead><tbody>" + "".join(rows) + "</tbody></table></div></section>"
    )


def _type_rows() -> str:
    rows = []
    for token, label, sample in TYPE_SCALE:
        rows.append(
            f"<div class='type-row'><code>{token}</code>"
            f"<span class='type-sample' style='font-size:var({token})'>{sample}</span>"
            f"<b class='mono muted' dir='ltr'>{escape(label)}</b></div>"
        )
    return (
        "<section class='block'><h2>Type scale · اندازه‌ها</h2>"
        + "".join(rows)
        + "</section>"
    )


COMPONENTS = """
<section class='block'>
  <h2>Buttons · دکمه‌ها</h2>
  <div class='row'>
    <button class='btn primary'>دکمه اصلی <i class='ti ti-arrow-left'></i></button>
    <button class='btn'>دکمه ثانویه</button>
    <button class='btn danger'>حذف</button>
    <button class='btn' disabled>غیرفعال</button>
  </div>
  <p class='lead'>متن سفید روی <code>--vw-accent-solid</code> قرار می‌گیرد، نه روی رنگ برند خام؛
  دلیلش نسبت ۵٫۲۴ : ۱ در برابر ۴٫۲۰ : ۱ است.</p>
</section>

<section class='block'>
  <h2>Fields · فیلدها</h2>
  <div class='row fields'>
    <label class='field'><span>نام کاربری</span><input value='vodi.walker'></label>
    <label class='field'><span>رمز عبور</span><input type='password' value='secret-pass'></label>
    <label class='field'><span>پروتکل</span>
      <select><option>VLESS</option><option>Trojan</option><option>Shadowsocks</option></select>
    </label>
    <label class='field'><span>توضیح</span><input placeholder='متن راهنما …'></label>
  </div>
</section>

<section class='block'>
  <h2>Status chips · نشان‌ها</h2>
  <div class='row'>
    <span class='pill good'>آنلاین</span>
    <span class='pill warn'>نزدیک انقضا</span>
    <span class='pill bad'>قطع</span>
    <span class='pill info'>در انتظار</span>
    <span class='pill'>پیش‌فرض</span>
  </div>
</section>

<section class='block'>
  <h2>Cards · کارت‌ها</h2>
  <div class='cards'>
    <article class='card'>
      <div class='card-head'><span class='eyebrow'><span class='live-dot'></span> LIVE</span>
        <i class='ti ti-cpu'></i></div>
      <b class='metric' dir='ltr'>42.8%</b>
      <small>مصرف پردازنده · CPU load</small>
    </article>
    <article class='card'>
      <div class='card-head'><span class='eyebrow'>INBOUNDS</span><i class='ti ti-network'></i></div>
      <b class='metric' dir='ltr'>۱۲</b>
      <small>اینباند فعال · active inbounds</small>
    </article>
    <article class='card empty'>
      <i class='ti ti-inbox'></i>
      <b>هنوز کلاینتی ساخته نشده</b>
      <small>با دکمه‌ی «ساخت کلاینت» اولین کاربر را اضافه کنید.</small>
    </article>
  </div>
</section>

<section class='block'>
  <h2>Table · جدول</h2>
  <div class='table-wrap'><table>
    <thead><tr><th>کاربر</th><th>پروتکل</th><th>مصرف</th><th>وضعیت</th></tr></thead>
    <tbody>
      <tr><td>vodi-01</td><td dir='ltr' class='mono'>VLESS / WS</td><td dir='ltr' class='mono'>1.42 GB</td><td><span class='pill good'>فعال</span></td></tr>
      <tr><td>vodi-02</td><td dir='ltr' class='mono'>Trojan / TCP</td><td dir='ltr' class='mono'>820 MB</td><td><span class='pill warn'>محدود</span></td></tr>
      <tr><td>vodi-03</td><td dir='ltr' class='mono'>Shadowsocks</td><td dir='ltr' class='mono'>0 B</td><td><span class='pill bad'>منقضی</span></td></tr>
    </tbody>
  </table></div>
</section>

<section class='block'>
  <h2>Toast · پیام</h2>
  <div class='row'>
    <div class='toast ok'><i class='ti ti-circle-check'></i> کانفیگ با موفقیت ساخته شد.</div>
    <div class='toast err'><i class='ti ti-alert-triangle'></i> اتصال به سرور برقرار نشد.</div>
  </div>
  <p class='lead'>این ناحیه در محصول با <code>role="status" aria-live="polite"</code> اعلام می‌شود.</p>
</section>
"""


PAGE_CSS = """
*{margin:0;padding:0;box-sizing:border-box}
body{background:var(--vw-bg);color:var(--vw-text);font-family:var(--vw-font-ui);padding:0 0 80px}
.shell{max-width:1180px;margin:0 auto;padding:36px 24px 0}
.top{display:flex;align-items:flex-end;justify-content:space-between;gap:18px;flex-wrap:wrap;margin-bottom:26px}
.top h1{font-size:var(--vw-fs-2xl);font-weight:900;letter-spacing:-.01em}
.top p{color:var(--vw-sub);font-size:var(--vw-fs-sm);margin-top:8px;max-width:62ch}
.controls{display:flex;gap:8px;flex-wrap:wrap}
.controls button{border:1px solid var(--vw-line-2);background:var(--vw-panel);color:var(--vw-text);
  border-radius:var(--vw-radius-pill);padding:9px 16px;font:600 var(--vw-fs-sm)/1 var(--vw-font-ui);cursor:pointer;
  transition:border-color var(--vw-dur-fast) var(--vw-ease),background var(--vw-dur-fast) var(--vw-ease)}
.controls button:hover{border-color:var(--vw-accent);background:var(--vw-accent-soft)}
.block{background:var(--vw-panel);border:1px solid var(--vw-line);border-radius:var(--vw-radius-lg);
  padding:22px 22px 26px;margin-bottom:18px;box-shadow:var(--vw-shadow-sm)}
.block h2{font-size:var(--vw-fs-md);font-weight:800;margin-bottom:4px}
.lead{color:var(--vw-sub);font-size:var(--vw-fs-sm);line-height:1.9;margin:8px 0 0}
code{font-family:'JetBrains Mono',ui-monospace,monospace;font-size:11.5px;color:var(--vw-accent-text)}
.swatches{display:grid;grid-template-columns:repeat(auto-fill,minmax(230px,1fr));gap:10px;margin-top:16px}
.pair{position:relative;border:1px solid var(--vw-line);border-radius:var(--vw-radius-md);padding:10px 12px;background:var(--vw-panel-2)}
.theme-tag{position:absolute;top:-8px;right:10px;background:var(--vw-panel);border:1px solid var(--vw-line-2);
  color:var(--vw-sub);border-radius:var(--vw-radius-pill);padding:2px 8px;font-size:9px;letter-spacing:.08em;text-transform:uppercase}
html[dir=ltr] .theme-tag{right:auto;left:10px}
.swatch{display:flex;align-items:center;gap:10px}
.chip{width:34px;height:34px;border-radius:10px;border:1px solid var(--vw-line-2);flex:none}
.swatch-meta{min-width:0;flex:1}
.swatch-meta code{display:block;font-size:10.5px;color:var(--vw-sub)}
.swatch-meta b{display:block;font-size:11px;color:var(--vw-text);font-family:'JetBrains Mono',monospace}
.ratio{font-size:10.5px;font-weight:700;font-variant-numeric:tabular-nums;white-space:nowrap}
.ratio.ok{color:var(--vw-good)}.ratio.bad{color:var(--vw-bad)}.ratio.muted{color:var(--vw-sub-2)}
.row{display:flex;gap:10px;flex-wrap:wrap;align-items:center;margin-top:16px}
.btn{border:1px solid var(--vw-line-2);background:var(--vw-panel-2);color:var(--vw-text);
  border-radius:var(--vw-radius-sm);padding:10px 18px;font:600 var(--vw-fs-sm)/1 var(--vw-font-ui);cursor:pointer;
  display:inline-flex;align-items:center;gap:8px;transition:transform var(--vw-dur-fast) var(--vw-ease)}
.btn:hover{border-color:var(--vw-accent)}
.btn:active{transform:translateY(1px)}
.btn.primary{background:var(--vw-accent-solid);border-color:var(--vw-accent-solid);color:var(--vw-accent-ink);
  box-shadow:0 8px 20px -12px var(--vw-accent-glow)}
.btn.danger{color:var(--vw-bad);border-color:var(--vw-bad)}
.btn:disabled{opacity:.55;cursor:not-allowed}
.fields{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:12px;align-items:end}
.field{display:flex;flex-direction:column;gap:7px;font-size:var(--vw-fs-xs);color:var(--vw-sub);font-weight:700}
.field input,.field select{padding:11px 13px;border-radius:var(--vw-radius-sm);border:1px solid var(--vw-line-2);
  background:var(--vw-panel-2);color:var(--vw-text);font:500 var(--vw-fs-sm)/1.4 var(--vw-font-ui)}
.pill{display:inline-flex;align-items:center;gap:6px;padding:5px 11px;border-radius:var(--vw-radius-pill);
  font-size:var(--vw-fs-xs);font-weight:700;border:1px solid var(--vw-line-2);color:var(--vw-sub);background:var(--vw-panel-2)}
.pill.good{color:var(--vw-good);border-color:var(--vw-line-2);border-color:color-mix(in srgb,var(--vw-good) 45%,transparent);background:color-mix(in srgb,var(--vw-good) 10%,transparent)}
.pill.warn{color:var(--vw-warn);border-color:color-mix(in srgb,var(--vw-warn) 45%,transparent);background:color-mix(in srgb,var(--vw-warn) 10%,transparent)}
.pill.bad{color:var(--vw-bad);border-color:color-mix(in srgb,var(--vw-bad) 45%,transparent);background:color-mix(in srgb,var(--vw-bad) 10%,transparent)}
.pill.info{color:var(--vw-info);border-color:color-mix(in srgb,var(--vw-info) 45%,transparent);background:color-mix(in srgb,var(--vw-info) 10%,transparent)}
.cards,.type-row{display:grid;gap:12px;margin-top:16px}
.cards{grid-template-columns:repeat(auto-fit,minmax(230px,1fr))}
.card{border:1px solid var(--vw-line);border-radius:var(--vw-radius-md);padding:16px;background:var(--vw-panel-2);
  display:flex;flex-direction:column;gap:8px;min-height:128px}
.card-head{display:flex;justify-content:space-between;align-items:center;color:var(--vw-sub);font-size:10px;letter-spacing:.08em}
.eyebrow{display:inline-flex;align-items:center;gap:7px;font-weight:800}
.live-dot{width:7px;height:7px;border-radius:50%;background:var(--vw-good);box-shadow:0 0 0 4px color-mix(in srgb,var(--vw-good) 16%,transparent)}
.metric{font-size:var(--vw-fs-xl);font-weight:900;font-variant-numeric:tabular-nums}
.card small{color:var(--vw-sub);font-size:var(--vw-fs-xs);line-height:1.7}
.card.empty{align-items:center;justify-content:center;text-align:center;border-style:dashed;color:var(--vw-sub)}
.card.empty i{font-size:24px;color:var(--vw-sub-2)}
.card.empty b{color:var(--vw-text);font-size:var(--vw-fs-sm)}
.table-wrap{overflow:auto;margin-top:16px;border:1px solid var(--vw-line);border-radius:var(--vw-radius-md)}
table{width:100%;border-collapse:collapse;font-size:var(--vw-fs-sm)}
th,td{text-align:start;padding:11px 14px;border-bottom:1px solid var(--vw-line)}
th{color:var(--vw-sub);font-size:var(--vw-fs-xs);font-weight:700;background:var(--vw-panel-2)}
tbody tr:last-child td{border-bottom:0}
tbody tr:hover{background:var(--vw-accent-soft)}
.mono{font-family:'JetBrains Mono',ui-monospace,monospace}
.muted{color:var(--vw-sub-2)}
.sample{padding:4px 9px;border-radius:7px;border:1px solid var(--vw-line);font-size:11.5px;white-space:nowrap}
.toast{display:inline-flex;align-items:center;gap:9px;padding:11px 15px;border-radius:var(--vw-radius-sm);
  font-size:var(--vw-fs-sm);font-weight:600;border:1px solid var(--vw-line-2);background:var(--vw-panel-2)}
.toast.ok{color:var(--vw-good);border-color:color-mix(in srgb,var(--vw-good) 40%,transparent)}
.toast.err{color:var(--vw-bad);border-color:color-mix(in srgb,var(--vw-bad) 40%,transparent)}
.type-row{grid-template-columns:150px 1fr auto;align-items:baseline;border-bottom:1px dashed var(--vw-line);padding-bottom:10px}
.type-row:last-child{border-bottom:0}
.type-sample{line-height:1.5}
.foot{color:var(--vw-sub-2);font-size:var(--vw-fs-xs);text-align:center;padding:28px 0 0}
@media(max-width:700px){.type-row{grid-template-columns:1fr}.shell{padding:22px 14px 0}}
"""

PAGE_JS = """
<script>
(function(){
  var root=document.documentElement;
  function paint(theme){
    root.setAttribute('data-theme',theme);
    document.querySelectorAll('[data-act=theme]').forEach(function(b){
      b.classList.toggle('on', b.dataset.value===theme);
    });
    try{ localStorage.setItem('vw_appearance', JSON.stringify({theme:theme})); }catch(e){}
  }
  function dir(rtl){
    root.setAttribute('dir', rtl?'rtl':'ltr');
    root.setAttribute('lang', rtl?'fa':'en');
  }
  document.querySelectorAll('[data-act=theme]').forEach(function(b){
    b.addEventListener('click', function(){ paint(b.dataset.value); });
  });
  document.querySelectorAll('[data-act=dir]').forEach(function(b){
    b.addEventListener('click', function(){ dir(b.dataset.value==='rtl'); });
  });
  var stored='dark';
  try{
    var raw=localStorage.getItem('vw_appearance');
    if(raw){ var parsed=JSON.parse(raw); stored=parsed.theme||'dark'; }
  }catch(e){}
  if(stored==='system'||!stored){ stored='dark'; }
  paint(stored);
  dir(true);
})();
</script>
"""


def render_design_preview() -> str:
    """Return the full design-reference document."""

    html = f"""<!DOCTYPE html>
<html lang="fa" dir="rtl">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>VodiWalker · Design System</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Vazirmatn:wght@400;500;600;700;800;900&family=Inter:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;600&display=swap" rel="stylesheet">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/@tabler/icons-webfont@3.19.0/dist/tabler-icons.min.css">
<style>{PAGE_CSS}</style>
</head>
<body>
<main class="shell">
  <header class="top">
    <div>
      <h1>سیستم طراحی VodiWalker</h1>
      <p>مرجع زنده‌ی توکن‌ها، تایپوگرافی و اجزای رابط کاربری. این صفحه از همان
      <code>theme.py</code> ساخته می‌شود که پنل از آن استفاده می‌کند؛ نسخه
      <code dir="ltr">{theme.DESIGN_SYSTEM_VERSION}</code>.</p>
    </div>
    <div class="controls">
      <button data-act="theme" data-value="dark">پوسته تاریک</button>
      <button data-act="theme" data-value="light">پوسته روشن</button>
      <button data-act="dir" data-value="rtl">فارسی · RTL</button>
      <button data-act="dir" data-value="ltr">English · LTR</button>
    </div>
  </header>
  {_token_rows()}
  {_type_rows()}
  {COMPONENTS}
  {_contract_rows()}
  <p class="foot">تولیدشده از theme.py · {theme.DESIGN_SYSTEM_VERSION} · بدون هیچ داده‌ی کاربر</p>
</main>
{PAGE_JS}
</body>
</html>
"""
    return theme.apply_design_system(html, page="design")
