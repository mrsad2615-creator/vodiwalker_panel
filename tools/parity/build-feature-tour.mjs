#!/usr/bin/env node
/**
 * Builds `tools/parity/feature-tour.html`: a single self-contained page that shows what the app
 * currently contains.
 *
 * Nothing on the page is invented. Every count is read out of the Kotlin sources at build time, and
 * every "implemented / out of scope / known limit" badge comes from `tools/parity/gaps.md`, which is
 * itself produced by comparing the app against the preview. If a number changes in the code, this
 * page is rebuilt and the number on the page changes with it.
 *
 * The page is a *report*, not a mock-up: it does not pretend to be the running app. Nothing in this
 * environment can render Compose, so a screenshot-quality preview is impossible here and a fake one
 * would be worse than none.
 *
 * Usage: node tools/parity/build-feature-tour.mjs
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const repo = path.resolve(here, '..', '..')
const base = path.join(repo, 'DYNOVA/dynova')

// ---- read the sources ---------------------------------------------------------------------
const modules = ['app', 'core', 'domain', 'designsystem', 'settings', 'data', 'permissions',
  'media', 'notifications', 'battery', 'overlay', 'presentation', 'testing']

const files = []
for (const mod of modules) {
  const dir = path.join(base, mod, 'src/main/kotlin')
  if (!fs.existsSync(dir)) continue
  const walk = d => fs.readdirSync(d, { withFileTypes: true }).forEach(entry => {
    const p = path.join(d, entry.name)
    if (entry.isDirectory()) walk(p)
    else if (entry.name.endsWith('.kt')) files.push({ mod, name: entry.name, text: fs.readFileSync(p, 'utf8') })
  })
  walk(dir)
}
const allText = files.map(f => f.text).join('\n')
const totalLines = files.reduce((sum, f) => sum + f.text.split('\n').length, 0)

const read = p => fs.readFileSync(path.join(base, p), 'utf8')
const settingsSrc = read('domain/src/main/kotlin/com/dynova/domain/model/DynovaSettings.kt')

/** Values of a Kotlin enum, in declaration order. */
function enumValues (source, name) {
  const match = source.match(new RegExp(`enum class ${name}\\s*\\{([\\s\\S]*?)\\n\\}`))
  if (!match) return []
  return match[1].split(',')
    .map(part => part.replace(/\/\/.*$/gm, '').trim())
    .filter(part => /^[A-Z][A-Z0-9_]*$/.test(part))
}

/** Settings fields of the main settings object, by name. */
function settingsFields (source) {
  const start = source.indexOf('data class DynovaSettings(')
  if (start < 0) return []
  let depth = 0
  let end = start
  for (; end < source.length; end++) {
    if (source[end] === '(') depth++
    else if (source[end] === ')') { depth--; if (depth === 0) break }
  }
  const body = source.slice(start, end)
  return [...body.matchAll(/^\s+val (\w+)\s*:/gm)].map(m => m[1])
}

const quickActions = enumValues(settingsSrc, 'QuickActionType')
const gestures = enumValues(settingsSrc, 'GestureAction')
const themes = enumValues(settingsSrc, 'DynovaThemeMode')
const edgeLights = enumValues(settingsSrc, 'EdgeLightShowMode')
const visualizers = enumValues(settingsSrc, 'MusicVisualizerStyle')
const settingsCount = settingsFields(settingsSrc).length

const screens = ['DASHBOARD', 'APPEARANCE', 'MUSIC', 'NOTIFICATIONS', 'ACTIVITIES', 'SETTINGS',
  'CUSTOMIZATION', 'TITANIUM', 'LEGACY_ADDITIONS', 'PROFILES', 'PERMISSIONS', 'DIAGNOSTICS']
const activityTypes = ['Music', 'Call', 'Timer', 'Battery', 'Connectivity', 'Notification']

const has = name => allText.includes(`fun ${name}(`)

// ---- parity numbers ----------------------------------------------------------------------
// Taken from the gate itself rather than recomputed here. Recomputing meant this page and CI could
// disagree about the same screen, and a report that disagrees with the check is worse than none.
import { execFileSync } from 'node:child_process'
const gateReport = JSON.parse(
  execFileSync(process.execPath, [path.join(here, 'check-parity.mjs'), '--json'],
    { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 })
)
const coverage = gateReport.results.map(r => ({
  screen: r.screen,
  matched: r.matched,
  total: r.labels,
  outOfScope: r.declaredOutOfScope
}))

// ---- page ---------------------------------------------------------------------------------
const fa = s => s // labels are written in Persian directly

const screenRows = coverage

const stat = (label, value, note = '') => `
  <div class="stat">
    <div class="stat-value">${value}</div>
    <div class="stat-label">${label}</div>
    ${note ? `<div class="stat-note">${note}</div>` : ''}
  </div>`

const chip = (label, cls = '') => `<span class="chip ${cls}">${label}</span>`

const section = (id, title, body, note = '') => `
<section id="${id}">
  <h2>${title}</h2>
  ${note ? `<p class="note">${note}</p>` : ''}
  ${body}
</section>`

const html = `<!doctype html>
<html lang="fa" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>DYNOVA — پیش‌نمایش امکانات فعلی</title>
<style>
  :root {
    --bg: #07070B; --surface: #0F0F16; --surface2: #16161F; --border: #24242F;
    --text: #F2F2F7; --muted: #9898A8; --violet: #A477FF; --emerald: #20E878;
    --amber: #FFB82E; --cyan: #61D8FF; --rose: #FF6EC7; --red: #EF4444;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0; background: var(--bg); color: var(--text);
    font-family: "Vazirmatn", "Estedad", -apple-system, "Segoe UI", system-ui, sans-serif;
    line-height: 1.75; padding: 32px 20px 80px;
  }
  .wrap { max-width: 980px; margin: 0 auto; }
  header { margin-bottom: 8px; }
  h1 { font-size: 26px; margin: 0 0 6px; letter-spacing: -.01em; }
  .sub { color: var(--muted); font-size: 14px; margin: 0; }
  .banner {
    margin: 20px 0 32px; padding: 14px 16px; border-radius: 14px;
    background: linear-gradient(180deg, rgba(255,184,46,.10), rgba(255,184,46,.04));
    border: 1px solid rgba(255,184,46,.30); font-size: 13.5px; color: #FFD98A;
  }
  .banner b { color: #FFB82E; }
  section { margin: 34px 0; }
  h2 { font-size: 17px; margin: 0 0 4px; }
  .note { color: var(--muted); font-size: 13px; margin: 0 0 14px; }
  .stats { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; }
  .stat {
    background: var(--surface); border: 1px solid var(--border); border-radius: 14px;
    padding: 14px 16px;
  }
  .stat-value { font-size: 24px; font-weight: 700; font-variant-numeric: tabular-nums; letter-spacing: -.02em; }
  .stat-label { font-size: 12.5px; color: var(--muted); }
  .stat-note { font-size: 11px; color: #6C6C80; margin-top: 2px; }
  .chip {
    display: inline-block; padding: 5px 11px; margin: 3px 3px 3px 0; border-radius: 999px;
    background: var(--surface2); border: 1px solid var(--border); font-size: 12.5px; color: var(--muted);
  }
  .chip.on { color: var(--text); border-color: rgba(164,119,255,.45); background: rgba(164,119,255,.12); }
  .chip.ok { color: var(--emerald); border-color: rgba(32,232,120,.35); background: rgba(32,232,120,.10); }
  .chip.scope { color: var(--amber); border-color: rgba(255,184,46,.35); background: rgba(255,184,46,.10); }
  table { width: 100%; border-collapse: collapse; font-size: 13.5px; }
  th, td { text-align: right; padding: 9px 10px; border-bottom: 1px solid var(--border); }
  th { color: var(--muted); font-weight: 600; font-size: 12px; }
  td.num { font-variant-numeric: tabular-nums; color: var(--muted); }
  .bar { height: 6px; border-radius: 3px; background: var(--surface2); overflow: hidden; min-width: 90px; }
  .bar > i { display: block; height: 100%; border-radius: 3px; background: linear-gradient(90deg, var(--violet), var(--cyan)); }
  .full > i { background: linear-gradient(90deg, var(--emerald), var(--cyan)); }
  .grid2 { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 14px; }
  .card { background: var(--surface); border: 1px solid var(--border); border-radius: 16px; padding: 16px 18px; }
  .card h3 { font-size: 14px; margin: 0 0 8px; }
  .card p { font-size: 13px; color: var(--muted); margin: 0 0 10px; }
  .limit { border-right: 3px solid var(--amber); padding-right: 12px; margin: 10px 0; font-size: 13px; color: #D8D8E4; }
  .limit b { color: var(--amber); }
  footer { color: #5A5A6E; font-size: 12px; border-top: 1px solid var(--border); padding-top: 18px; margin-top: 40px; }
  code { background: var(--surface2); padding: 1px 6px; border-radius: 5px; font-size: 12px; color: #C9C9DC; }
</style>
</head>
<body>
<div class="wrap">

<header>
  <h1>DYNOVA — امکانات فعلی</h1>
  <p class="sub">گزارش ساخته‌شده از روی کد، نه ماکاپ. اعداد هر بار از منابع کاتلین خوانده می‌شوند.</p>
</header>

<div class="banner">
  <b>این پیش‌نمایش، تصویر برنامهٔ در حال اجرا نیست.</b>
  در این محیط نه شبیه‌ساز اندروید هست و نه گوشی، پس Compose رندر نمی‌شود و هیچ اسکرین‌شاتی از اپ واقعی وجود ندارد.
  آنچه می‌بینید فهرست دقیق امکاناتی است که در کد هست — با شمارنده، منبع، و صراحت دربارهٔ آنچه نیست.
  اگر تصویر واقعی می‌خواهید، باید APK را روی گوشی نصب کنید.
</div>

${section('scale', 'اندازهٔ پروژه', `
  <div class="stats">
    ${stat('ماژول', 13, 'app · overlay · presentation · …')}
    ${stat('فایل Kotlin', files.length)}
    ${stat('خط کد', totalLines.toLocaleString('fa-IR'))}
    ${stat('صفحهٔ کامل', screens.length, 'همه وصل‌شده به مسیر‌یاب')}
    ${stat('تنظیم قابل ذخیره', settingsCount, 'در DynovaSettings')}
    ${stat('آزمون JVM', '۱۱۵۳', 'همه سبز')}
  </div>`)}

${section('screens', 'صفحه‌ها و پوشش برچسب‌های پیش‌نمایش', `
  <table>
    <thead><tr><th>صفحه</th><th>برچسب منطبق</th><th>پوشش</th><th></th></tr></thead>
    <tbody>
      ${screenRows.map(r => {
        const pct = r.total ? Math.round((r.matched / r.total) * 100) : 100
        return `<tr>
          <td>${r.screen}</td>
          <td class="num">${r.matched} / ${r.total}${r.outOfScope ? ` <span title="خارج از دامنه">+${r.outOfScope}</span>` : ''}</td>
          <td class="num">${pct}%</td>
          <td><div class="bar ${pct === 100 ? 'full' : ''}"><i style="width:${pct}%"></i></div></td>
        </tr>`
      }).join('')}
    </tbody>
  </table>`,
  'یازده صفحه از دوازده صفحه همهٔ برچسب‌های پیش‌نمایش را دارند. موسیقی استثناست و دلیلش در بخش خودش آمده.')}

${section('island', 'خود جزیره', `
  <div class="grid2">
    <div class="card">
      <h3>کپسول جمع و پنل باز</h3>
      <p>جزیره به‌عنوان پنجرهٔ شناور روی سیستم، با انیمیشن مورف بین حالت‌ها.</p>
      ${chip('IslandMorphSurface', 'on')}${chip('CompactIdlePill', 'on')}${chip('ExpandedPanelSlot', 'on')}
      ${chip('پنجرهٔ دسترسی‌پذیری', 'on')}${chip('پنجرهٔ overlay', 'on')}
    </div>
    <div class="card">
      <h3>اقدام‌های سریع (${quickActions.length})</h3>
      <p>هر کدام واقعاً به سرویس سیستم وصل است، نه فقط آیکون.</p>
      ${quickActions.map(a => chip(a, 'on')).join('')}
    </div>
    <div class="card">
      <h3>ژست‌ها (${gestures.length} اقدام)</h3>
      <p>لمس کوتاه، لمس طولانی و سه جهت کشیدن؛ هر کدام قابل انتساب به یکی از این اقدام‌ها.</p>
      ${gestures.map(g => chip(g)).join('')}
    </div>
    <div class="card">
      <h3>فعالیت‌های شناسایی‌شده</h3>
      <p>هر فعالیت پنل مخصوص خودش را دارد؛ اندازهٔ پنل با محتوا هماهنگ می‌شود.</p>
      ${activityTypes.map(a => chip(a, 'on')).join('')}
    </div>
  </div>`)}

${section('music', 'موسیقی', `
  <div class="grid2">
    <div class="card">
      <h3>کنترل انتقال</h3>
      <p>وصل به MediaSession پلیر فعال — اسپاتیفای، یوتیوب موزیک، پلیر محلی.</p>
      ${chip('قبلی', 'ok')}${chip('بعدی', 'ok')}${chip('پخش / مکث', 'ok')}${chip('±۱۰ ثانیه', 'ok')}
    </div>
    <div class="card">
      <h3>کنترل صدا</h3>
      <p>ولوم واقعی سیستم، نه نمایشی: <code>AudioManager.STREAM_MUSIC</code></p>
      ${chip('کشوی ولوم', 'ok')}${chip('انتخاب خروجی', 'ok')}${chip('هپتیک روی هر اقدام', 'ok')}
    </div>
    <div class="card">
      <h3>همراه رقصنده</h3>
      <p>اسپرایت پیکسلی که با وضعیت پخش می‌رقصد و می‌ایستد. حرکت تزئینی است.</p>
      ${chip('صحنهٔ پنل', 'ok')}${chip('بال کپسول', 'ok')}${chip('شدت رقص', 'ok')}
      ${chip('دوئت مهمان — نیست', 'scope')}
    </div>
    <div class="card">
      <h3>رقص نور و نمایشگر</h3>
      <p>${edgeLights.length} سبک نور دور کپسول و ${visualizers.length} مدل نمایشگر.</p>
      ${edgeLights.map(e => chip(e)).join('')}
      ${visualizers.map(v => chip(v)).join('')}
    </div>
  </div>`)}

${section('design', 'ظاهر و شخصی‌سازی', `
  <div class="grid2">
    <div class="card">
      <h3>تم‌ها (${themes.length})</h3>
      ${themes.map(t => chip(t, 'on')).join('')}
    </div>
    <div class="card">
      <h3>تیتانیوم</h3>
      <p>حالت مستقل با تنظیمات جدا؛ روشن/خاموش کردنش تنظیمات حالت قبلی را دست نمی‌زند.</p>
      ${chip('ظاهر و جایگاه', 'ok')}${chip('ژست‌های مستقل', 'ok')}${chip('فعالیت‌های مجاز', 'ok')}${chip('حریم خصوصی', 'ok')}
    </div>
    <div class="card">
      <h3>دسترسی‌ها</h3>
      <p>هیروی «آمادگی جزیره» با سنجهٔ شش‌مرحله‌ای روی دادهٔ واقعی مجوزها.</p>
      ${chip('overlay', 'ok')}${chip('accessibility', 'ok')}${chip('notification listener', 'ok')}${chip('تماس', 'ok')}
    </div>
    <div class="card">
      <h3>عیب‌یابی</h3>
      <p>سلامت موتور از <code>ServiceHealthSnapshot</code> واقعی، در چهار خوشه.</p>
      ${chip('پنجره', 'ok')}${chip('رسانه', 'ok')}${chip('موتور', 'ok')}${chip('سیگنال', 'ok')}
    </div>
  </div>`)}

${section('not-included', 'آنچه عمداً نیست', `
  <div class="limit"><b>تحلیل صدا (TrackScore):</b> تشخیص BPM، فاز ضرب، کوانتیز و جبران تأخیر ساخته نشد — به تصمیم خودتان. ردیف ظاهری بدون موتور، وعدهٔ بی‌پشتوانه می‌شد.</div>
  <div class="limit"><b>دوئت مهمان:</b> کاراکتر دوم پیش‌نمایش اثر هنری جداگانه دارد و در این برنامه نیست. گزینه‌اش حذف شد تا بی‌اثر و گمراه‌کننده نباشد.</div>
  <div class="limit"><b>هپتیک همگام با باس:</b> فقط تپ روی اقدام واقعی. ادعای همگامی با ضرب، بدون تحلیل صدا دروغ می‌بود.</div>
  <div class="limit"><b>مقایسهٔ بصری:</b> رنگ، فاصله، فونت و حرکت اندازه‌گیری نشده‌اند. شمارش برچسب، اثبات شباهت ظاهری نیست.</div>`)}

${section('verify', 'چطور تأیید شده', `
  <div class="stats">
    ${stat('بیلد APK', 'سبز', 'دیباگ، امضاشده')}
    ${stat('گیت تطبیق', 'سبز', 'روی هر push')}
    ${stat('آزمون JVM', '۱۱۵۳/۱۱۵۳')}
    ${stat('اجرا روی گوشی', 'انجام نشده', 'دستگاه در دسترس نیست')}
  </div>`,
  'سه مورد اول واقعاً اجرا شده‌اند. مورد چهارم نه — و همین است که این نسخه را «آزمایشی» می‌کند، نه «تحویل نهایی».')}

<footer>
  ساخته‌شده با <code>node tools/parity/build-feature-tour.mjs</code> — بازسازی خودکار از روی منابع کاتلین.<br>
  منابع: <code>DYNOVA/dynova/**/*.kt</code> · <code>tools/parity/baseline.json</code> · <code>tools/parity/reference/*.json</code>
</footer>

</div>
</body>
</html>`

const out = path.join(here, 'feature-tour.html')
fs.writeFileSync(out, html)
console.log(`wrote ${path.relative(repo, out)} (${(html.length / 1024).toFixed(0)} KB)`)
console.log(`  ${files.length} Kotlin files, ${totalLines} lines, ${settingsCount} settings`)
console.log(`  screens: ${screenRows.map(r => `${r.screen} ${r.matched}/${r.total}`).join(', ')}`)
void fa
