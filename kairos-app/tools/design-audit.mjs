/* Run against a local test server only; uses a fresh isolated browser profile and
   synthetic onboarding data, never the user's installed app database.
   KAIROS_AUDIT_CHROME=/path/to/chromium [KAIROS_AUDIT_URL=http://localhost:5173] npm run audit:design
   Output in design-audit-output/ (ignored). Automated checks are not a manual UX or WCAG audit. */
import { chromium } from 'playwright-core';
import { createRequire } from 'node:module';
import { readFile, mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { scoreScreen } from './design-score.mjs';

const require = createRequire(import.meta.url);
const exe = process.env.KAIROS_AUDIT_CHROME;
if (!exe) throw new Error('Set KAIROS_AUDIT_CHROME to a compatible Chromium executable');
const url = process.env.KAIROS_AUDIT_URL ?? 'http://localhost:5173';
const host = new URL(url).hostname;
if (!['localhost', '127.0.0.1', '::1'].includes(host)) throw new Error('Audit requires a local test server');
const out = path.resolve('design-audit-output');
await mkdir(out, { recursive: true });
const axeSource = await readFile(require.resolve('axe-core/axe.min.js'), 'utf8');
const destinations = [
  ['home', 'خانه'], ['assistant', 'دستیار'], ['tasks', 'وظایف'], ['habits', 'عادت‌ها'],
  ['focus', 'تمرکز'], ['projects', 'پروژه‌ها'], ['calendar', 'تقویم'],
  ['analytics', 'تحلیل عملکرد'], ['motivation', 'بینش سیاسی'], ['knowledge', 'خزانه دانش'], ['settings', 'تنظیمات'],
];
// Features that live inside a room (R22), audited open: run after the rooms, so the page is on Settings.
const insideRooms = [
  ['settings-reminders', 'یادآورها در «روی گوشی»', async (page) => {
    const device = page.getByRole('button', { name: /^روی گوشی/ });
    if ((await device.getAttribute('aria-expanded')) !== 'true') await device.click();
    for (const card of ['reminder-plan', 'reminder-tone']) {
      await page.locator(`#setting-${card} > details > summary`).click();
    }
    await page.locator('#setting-reminder-plan > details').scrollIntoViewIfNeeded();
  }],
  ['home-journal', 'ژورنال امروز', async (page) => {
    await page.getByRole('navigation', { name: 'ناوبری اصلی' }).getByRole('button', { name: 'خانه', exact: true }).click();
    await page.getByTestId('home-ready').waitFor({ timeout: 20000 });
    await page.getByRole('button', { name: 'لحظه‌ها و تاریخچه' }).click();
    await page.getByRole('dialog', { name: 'ژورنال', exact: true }).getByRole('region', { name: 'لحظهٔ تازه' }).waitFor({ timeout: 20000 });
  }],
];
const scenarios = [
  { width: 320, height: 844, sample: true }, { width: 390, height: 844, sample: true },
  { width: 768, height: 844, sample: true }, { width: 390, height: 844, sample: false },
];
const browser = await chromium.launch({ executablePath: exe, headless: true, args: ['--no-sandbox', '--disable-dev-shm-usage'] });
const rows = [];
try {
  for (const scenario of scenarios) {
    const context = await browser.newContext({ viewport: { width: scenario.width, height: scenario.height }, deviceScaleFactor: 1, reducedMotion: 'reduce' });
    const page = await context.newPage();
    await page.goto(url, { waitUntil: 'domcontentloaded' });
    // The launch screen leaves as soon as the data is ready (R28: no minimum time, no fade);
    // tap it only while it is still up, otherwise go straight on.
    await page.getByRole('status', { name: /KAIROS/i }).click({ timeout: 1500 }).catch(() => {});
    await page.getByRole('heading', { name: 'با داده‌های نمونه شروع کنیم؟' }).waitFor({ timeout: 20000 });
    const checkbox = page.getByRole('checkbox', { name: /نمایش دادهٔ نمونه/ });
    if ((await checkbox.isChecked()) !== scenario.sample) await checkbox.click();
    await page.getByRole('button', { name: 'تأیید و ورود' }).click();
    await page.getByTestId('home-ready').waitFor({ timeout: 20000 });
    const capture = async (id, label) => {
      const metrics = await page.evaluate(() => {
        const main = document.querySelector('main.app-scroll');
        const visible = (el) => {
          // A visually-hidden skip link is deliberately 1px until focused; measure its actual focused presentation, not the off-screen helper state.
          if (el.matches('.sr-only:not(:focus)')) return false;
          const style = getComputedStyle(el), rect = el.getBoundingClientRect();
          return rect.width > 0 && rect.height > 0 && style.visibility !== 'hidden' && style.display !== 'none' && Number(style.opacity) > 0;
        };
        const controls = [...document.querySelectorAll('button, input:not([type="hidden"]), select, textarea, a[href]')].filter(visible).map((el) => {
          const rect = el.getBoundingClientRect();
          return { label: (el.getAttribute('aria-label') || el.innerText || el.getAttribute('placeholder') || el.tagName).trim().slice(0, 90), width: Math.round(rect.width * 10) / 10, height: Math.round(rect.height * 10) / 10, disabled: !!el.disabled, markup: el.outerHTML.slice(0, 260) };
        });
        const texts = [...document.querySelectorAll('p, h1, h2, h3, label, button, span')].filter((el) => visible(el) && el.childElementCount === 0 && el.textContent.trim()).map((el) => parseFloat(getComputedStyle(el).fontSize)).filter(Number.isFinite);
        return { documentWidth: document.documentElement.clientWidth, documentScrollWidth: document.documentElement.scrollWidth,
          mainClientHeight: main?.clientHeight, mainScrollHeight: main?.scrollHeight,
          controls: controls.length, under24: controls.filter((c) => c.width < 24 || c.height < 24), under44Count: controls.filter((c) => c.width < 44 || c.height < 44).length,
          under44: controls.filter((c) => c.width < 44 || c.height < 44).slice(0, 100),
          textNodes: texts.length, fontUnder12: texts.filter((n) => n < 12).length,
          fontUnder12Sizes: texts.filter((n) => n < 12).sort((a, b) => a - b),
          overflowers: overflowers() };
        // With horizontal overflow, name the innermost elements that stick out of the viewport, so a
        // failing gate says what to fix without the screenshots.
        function overflowers() {
          const width = document.documentElement.clientWidth;
          if (document.documentElement.scrollWidth <= width) return [];
          const out = (el) => { const r = el.getBoundingClientRect(); return r.width > 0 && (r.right > width + 0.5 || r.left < -0.5); };
          const describe = (el) => {
            const r = el.getBoundingClientRect();
            const name = el.tagName.toLowerCase() + (el.id ? `#${el.id}` : '') + [...el.classList].slice(0, 3).map((c) => `.${c}`).join('');
            return { element: name, left: Math.round(r.left), right: Math.round(r.right), width: Math.round(r.width), text: (el.textContent || '').trim().slice(0, 40) };
          };
          return [...document.querySelectorAll('body *')].filter((el) => out(el) && ![...el.children].some(out)).slice(0, 6).map(describe);
        }
      });
      await page.addScriptTag({ content: axeSource });
      const axe = await page.evaluate(async () => {
        const result = await window.axe.run(document, { resultTypes: ['violations', 'incomplete'] });
        return { violations: result.violations.map((v) => ({ id: v.id, impact: v.impact, description: v.description, helpUrl: v.helpUrl, nodes: v.nodes.map((n) => ({ target: n.target, html: n.html, summary: n.failureSummary })) })),
          incomplete: result.incomplete.map((v) => ({ id: v.id, impact: v.impact, count: v.nodes.length })) };
      });
      const score = scoreScreen(metrics, axe);
      const file = `${scenario.sample ? 'sample' : 'empty'}-${scenario.width}-${id}.png`;
      await page.screenshot({ path: path.join(out, file) });
      rows.push({ scenario, id, label, metrics, axe, score, screenshot: file });
      console.log(`${scenario.sample ? 'sample' : 'empty'} ${scenario.width} ${id}: score ${score.overall}/100 (a11y ${score.accessibility}, targets ${score.touchTargets}, responsive ${score.responsive}, legibility ${score.legibility}), ${axe.violations.length} axe rules, ${metrics.under24.length} controls <24px, ${metrics.documentScrollWidth - metrics.documentWidth}px overflow`);
    };
    for (const [id, label] of destinations) {
      if (id !== 'home') {
        await page.getByRole('navigation', { name: 'ناوبری اصلی' }).getByRole('button', { name: 'بیشتر' }).click();
        await page.getByRole('dialog', { name: 'بخش‌های دیگر' }).getByRole('button', { name: `بخش ${label}`, exact: true }).click();
      }
      await page.locator('main.app-scroll').evaluate((element) => { element.scrollTop = 0; });
      await page.waitForTimeout(450); // wait for entry animations; test remains point-in-time
      await capture(id, label);
    }
    for (const [id, label, open] of insideRooms) {
      await page.locator('main.app-scroll').evaluate((element) => { element.scrollTop = 0; });
      await open(page);
      await page.waitForTimeout(450);
      await capture(id, label);
    }
    await context.close();
  }
} finally { await browser.close(); }
await writeFile(path.join(out, 'results.json'), JSON.stringify({ tool: 'axe-core 4.10.3 + Playwright Chromium', url, capturedAt: new Date().toISOString(), rows }, null, 2));
