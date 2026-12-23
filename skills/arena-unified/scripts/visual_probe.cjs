#!/usr/bin/env node
/*
 * VISUALFORGE visual_probe — headless-Chromium measurements that produce E2 (proxy) evidence.
 *
 * Usage:
 *   node scripts/visual_probe.cjs <mode> --url <url> [options]
 *
 * Modes:
 *   audit       contrast + targets + reflow + focus + animations + glyphs
 *   contrast    WCAG text contrast against the actual rendered background (worst pixel)
 *   targets     pointer target size (WCAG 2.5.8, 24x24 CSS px; spacing and inline exceptions)
 *   reflow      horizontal scrolling at 320 CSS px (WCAG 1.4.10)
 *   focus       keyboard focus indicator visibility (pixel difference once the element holds still,
 *               cross-checked against computed styles) and tab order
 *   animations  running/infinite/offscreen animations and idle requestAnimationFrame rate
 *   glyphs      font coverage: fallback fonts via CDP CSS.getPlatformFontsForNode, tofu via .notdef bitmap match
 *   trace       per-frame geometry of --trace <sel>; uninterrupted vs interrupted vs rapid runs (C-V1)
 *   frames      requestAnimationFrame frame-time statistics over --duration
 *   flash       per-frame luminance analysis for general/red flashes (WCAG 2.3.1 screening); frames are
 *               captured with CDP virtual time at --fps (default 60), falling back to a real-time screencast
 *   webgl       WebGL draw calls per frame, instanced draws, shader compile/link errors, context loss
 *   screenshot  PNG of the viewport (or --full page) to --out
 *
 * Options:
 *   --width 390 --height 844 --dpr 1   viewport (reflow forces width 320)
 *   --reduced-motion                   emulate prefers-reduced-motion: reduce
 *   --settle-ms 600                    wait after load (and after --wait-for)
 *   --wait-for <selector>              wait until selector exists
 *   --duration <ms>                    frames/flash/webgl/animations/trace sampling time
 *   --trace <sel> --trigger <sel> [--interrupt <sel>] [--interrupt-at <ms>] [--rapid 10] [--rapid-gap 60]
 *   --scroll                           frames: scroll continuously while sampling
 *   --click <sel>                      frames/webgl/flash: click once before sampling
 *   --fps 60                           flash: capture rate under virtual time
 *   --out <file>                       write JSON (or PNG for screenshot) instead of stdout
 *   --full                             screenshot: full page
 *   --chrome <path> / CHROME_PATH      use a local Chrome/Chromium instead of @sparticuz/chromium
 *   --no-sandbox                       pass --no-sandbox to a local Chrome (containers)
 *   VF_SAVE_BG=<file.png>              contrast: also save the text-hidden full-page capture that the
 *                                      worst-pixel backgrounds are sampled from, to check a verdict by eye
 *
 * Dependencies: puppeteer-core (or puppeteer) and either @sparticuz/chromium or a local Chrome.
 * Make them resolvable, e.g. NODE_PATH=/path/to/node_modules node scripts/visual_probe.cjs ...
 *
 * Exit codes: 0 = measurements written (read the JSON "summary" for pass/fail per check), 1 = runtime
 * error, 2 = usage error. A failing check does not change the exit code, so gate CI on "summary".
 *
 * Evidence level: everything this tool measures is E2 (proxy). Headless Chromium, often with a
 * software GPU, is not a phone. Use frame numbers for A/B comparisons on the same proxy only.
 */
'use strict';
const fs = require('fs');
const VERSION = '2.0.1';

function parseArgs(argv) {
  const out = { _: [] };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--')) {
      const key = a.slice(2);
      const next = argv[i + 1];
      if (next === undefined || next.startsWith('--')) out[key] = true;
      else { out[key] = next; i++; }
    } else out._.push(a);
  }
  return out;
}

function tryRequire(name) { try { return require(name); } catch (e) { return null; } }

async function launch(opts) {
  const puppeteer = tryRequire('puppeteer-core') || tryRequire('puppeteer');
  if (!puppeteer) throw new Error('puppeteer-core (or puppeteer) not found. Install it or set NODE_PATH.');
  const chromePath = opts.chrome || process.env.CHROME_PATH;
  if (chromePath) {
    return puppeteer.launch({ executablePath: chromePath, headless: true,
      args: (opts['no-sandbox'] ? ['--no-sandbox'] : []).concat(['--hide-scrollbars']) });
  }
  const mod = tryRequire('@sparticuz/chromium');
  if (mod) {
    const chromium = mod.default || mod;
    return puppeteer.launch({ args: [...chromium.args, '--hide-scrollbars'],
      executablePath: await chromium.executablePath(), headless: 'shell' });
  }
  return puppeteer.launch({ headless: true }); // full puppeteer with bundled browser
}

async function openPage(browser, opts, { width, height } = {}) {
  const page = await browser.newPage();
  const consoleErrors = [];
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text().slice(0, 300)); });
  page.on('pageerror', (e) => consoleErrors.push('pageerror: ' + String(e.message || e).slice(0, 300)));
  await page.setViewport({ width: Number(width || opts.width || 390), height: Number(height || opts.height || 844),
    deviceScaleFactor: Number(opts.dpr || 1) });
  await page.emulateMediaFeatures([{ name: 'prefers-reduced-motion', value: opts['reduced-motion'] ? 'reduce' : 'no-preference' }]);
  return { page, consoleErrors };
}

async function gotoAndSettle(page, opts) {
  await page.goto(opts.url, { waitUntil: 'load', timeout: 60000 });
  if (opts['wait-for']) await page.waitForSelector(opts['wait-for'], { timeout: 30000 });
  await page.evaluate(() => (document.fonts ? document.fonts.ready : null));
  await sleep(Number(opts['settle-ms'] || 600));
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/* ---------- shared in-page helpers (stringified into pages) ---------- */
const PAGE_HELPERS = `
window.__vfSel = function (el) {
  if (!el || el.nodeType !== 1) return null;
  if (el.id) return '#' + CSS.escape(el.id);
  const parts = [];
  while (el && el.nodeType === 1 && parts.length < 4) {
    let s = el.tagName.toLowerCase();
    if (el.classList && el.classList.length) s += '.' + Array.from(el.classList).slice(0, 2).map((c) => CSS.escape(c)).join('.');
    const p = el.parentElement;
    if (p) { const same = Array.from(p.children).filter((c) => c.tagName === el.tagName); if (same.length > 1) s += ':nth-of-type(' + (same.indexOf(el) + 1) + ')'; }
    parts.unshift(s);
    if (el.id) break;
    el = p;
  }
  return parts.join(' > ');
};
window.__vfLum = function (r, g, b) {
  const f = (c) => { c /= 255; return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
  return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b);
};
window.__vfParseColor = function (str) {
  const m = str.match(/rgba?\\(([^)]+)\\)/);
  if (!m) {
    const c = window.__vfColorCanvas || (window.__vfColorCanvas = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }));
    const x = c.getContext('2d', { willReadFrequently: true });
    x.clearRect(0, 0, 1, 1); x.fillStyle = '#000'; x.fillStyle = str; x.fillRect(0, 0, 1, 1);
    const d = x.getImageData(0, 0, 1, 1).data;
    return { r: d[0], g: d[1], b: d[2], a: d[3] / 255, converted: true };
  }
  const p = m[1].split(/[ ,\\/]+/).filter(Boolean).map(Number);
  return { r: p[0], g: p[1], b: p[2], a: p.length > 3 ? p[3] : 1 };
};
`;

async function decoderPage(browser) {
  const p = await browser.newPage();
  await p.setContent('<canvas id=c></canvas>');
  await p.evaluate(PAGE_HELPERS);
  return p;
}

/* ---------- contrast ---------- */
async function checkContrast(browser, page) {
  await page.evaluate(PAGE_HELPERS);
  const items = await page.evaluate(() => {
    const out = [];
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    const groups = new Map();
    while (walker.nextNode()) {
      const n = walker.currentNode;
      if (!n.nodeValue.trim()) continue;
      const el = n.parentElement;
      if (!el || /^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE|OPTION)$/.test(el.tagName)) continue;
      const cs = getComputedStyle(el);
      if (cs.visibility !== 'visible' || cs.display === 'none') continue;
      if (el.checkVisibility && !el.checkVisibility()) continue;
      const range = document.createRange(); range.selectNodeContents(n);
      // D8: measure only the visible part of the text - intersect with every clipping ancestor
      // (carousel peeks and overflow:hidden panels otherwise sample pixels the user cannot see).
      // D10: start at the text's own element (it clips its own content too: the 1x1
      // "visually hidden" pattern) and skip text inside a fully clipped box.
      let cL = -Infinity, cT = -Infinity, cR = Infinity, cB = Infinity, hidden = false;
      for (let a = el; a && a !== document.documentElement; a = a.parentElement) {
        const s = getComputedStyle(a);
        if (/^inset\(50%/.test(s.clipPath) || s.clip === 'rect(0px, 0px, 0px, 0px)') { hidden = true; break; }
        if (s.overflowX === 'visible' && s.overflowY === 'visible') continue;
        const b = a.getBoundingClientRect();
        if (s.overflowX !== 'visible') { cL = Math.max(cL, b.left); cR = Math.min(cR, b.right); }
        if (s.overflowY !== 'visible') { cT = Math.max(cT, b.top); cB = Math.min(cB, b.bottom); }
      }
      if (hidden) continue;
      const rects = Array.from(range.getClientRects()).map((r) => {
        const x1 = Math.max(r.left, cL), y1 = Math.max(r.top, cT), x2 = Math.min(r.right, cR), y2 = Math.min(r.bottom, cB);
        return { left: x1, top: y1, width: x2 - x1, height: y2 - y1 };
      }).filter((r) => r.width > 1 && r.height > 1);
      if (!rects.length) continue;
      let op = 1; for (let a = el; a; a = a.parentElement) op *= Number(getComputedStyle(a).opacity);
      if (op < 0.01) continue;
      const key = el;
      if (!groups.has(key)) {
        const col = window.__vfParseColor(cs.color) || { r: 0, g: 0, b: 0, a: 1 };
        const size = parseFloat(cs.fontSize); const weight = parseInt(cs.fontWeight, 10) || 400;
        const disabled = !!el.closest('[disabled],[aria-disabled="true"]');
        groups.set(key, { selector: window.__vfSel(el), text: '', color: col, alpha: col.a * op, size, weight,
          large: size >= 24 || (size >= 18.66 && weight >= 700), disabled, rects: [] });
      }
      const g = groups.get(key);
      g.text = (g.text + ' ' + n.nodeValue.trim()).trim().slice(0, 60);
      for (const r of rects) g.rects.push([r.left + scrollX, r.top + scrollY, r.width, r.height]);
    }
    for (const g of groups.values()) out.push(g);
    return out;
  });
  // hide text, capture background only
  const styleHandle = await page.addStyleTag({ content: '*,*::before,*::after{color:transparent!important;-webkit-text-fill-color:transparent!important;text-shadow:none!important;caret-color:transparent!important;transition:none!important}' });
  await page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))));
  const shot = await page.screenshot({ fullPage: true, encoding: 'base64' });
  if (process.env.VF_SAVE_BG) fs.writeFileSync(process.env.VF_SAVE_BG, Buffer.from(shot, 'base64'));
  await page.evaluate((el) => el.remove(), styleHandle);
  const dpr = await page.evaluate(() => devicePixelRatio);
  const dec = await decoderPage(browser);
  const results = await dec.evaluate(async (b64, items, dpr) => {
    const img = new Image(); img.src = 'data:image/png;base64,' + b64; await img.decode();
    const c = document.getElementById('c'); c.width = img.width; c.height = img.height;
    const ctx = c.getContext('2d', { willReadFrequently: true }); ctx.drawImage(img, 0, 0);
    const lum = window.__vfLum;
    return items.map((it) => {
      let worst = Infinity, n = 0, worstAt = null; const ratios = [];
      const t = it.color, a = Math.min(1, Math.max(0, it.alpha));
      for (const [x, y, w, h] of it.rects) {
        const X = Math.max(0, Math.floor(x * dpr)), Y = Math.max(0, Math.floor(y * dpr));
        const W = Math.min(img.width - X, Math.ceil(w * dpr)), H = Math.min(img.height - Y, Math.ceil(h * dpr));
        if (W <= 0 || H <= 0) continue;
        const data = ctx.getImageData(X, Y, W, H).data;
        const step = Math.max(1, Math.floor(Math.sqrt((W * H) / 4000)));
        for (let yy = 0; yy < H; yy += step) for (let xx = 0; xx < W; xx += step) {
          const i = (yy * W + xx) * 4; const br = data[i], bg = data[i + 1], bb = data[i + 2];
          const cr = a * t.r + (1 - a) * br, cg = a * t.g + (1 - a) * bg, cb = a * t.b + (1 - a) * bb;
          const L1 = lum(cr, cg, cb), L2 = lum(br, bg, bb);
          const ratio = (Math.max(L1, L2) + 0.05) / (Math.min(L1, L2) + 0.05);
          if (ratio < worst) { worst = ratio; worstAt = [Math.round((X + xx) / dpr), Math.round((Y + yy) / dpr)]; } n++; ratios.push(ratio);
        }
      }
      const threshold = it.large ? 3 : 4.5;
      ratios.sort((p, q) => p - q); const p02 = ratios.length ? ratios[Math.floor(ratios.length * 0.02)] : null;
      return { selector: it.selector, text: it.text, size: it.size, weight: it.weight, large: it.large,
        disabled: it.disabled, worstRatio: n ? Math.round(worst * 100) / 100 : null, worstAt, p02Ratio: p02 === null ? null : Math.round(p02 * 100) / 100, threshold,
        pass: it.disabled ? true : (n ? worst >= threshold : null), samples: n };
    });
  }, shot, items, dpr);
  await dec.close();
  const measured = results.filter((r) => r.samples > 0);
  const failures = measured.filter((r) => r.pass === false);
  return { rule: 'WCAG 2.2 SC 1.4.3 (B-V2)', method: 'computed text colour composited over hidden-text screenshot pixels; pass/fail on the worst pixel per element (conservative: a single bright speck inside a line box fails it); p02Ratio = 2nd-percentile ratio and worstAt = CSS px location, for triage',
    elements: measured.length, failures: failures.length, pass: failures.length === 0,
    minRatio: measured.length ? Math.min(...measured.filter((r) => !r.disabled).map((r) => r.worstRatio)) : null,
    failing: failures.slice(0, 50), all: measured.slice(0, 200) };
}

/* ---------- targets ---------- */
async function checkTargets(page) {
  await page.evaluate(PAGE_HELPERS);
  return page.evaluate(() => {
    const sel = 'a[href],button,input:not([type=hidden]),select,textarea,summary,[role=button],[role=link],[role=checkbox],[role=switch],[role=tab],[role=menuitem],[tabindex]:not([tabindex="-1"])';
    const els = Array.from(document.querySelectorAll(sel)).filter((el) => {
      const cs = getComputedStyle(el); const r = el.getBoundingClientRect();
      return cs.visibility === 'visible' && cs.display !== 'none' && r.width > 1 && r.height > 1 && !el.closest('[inert]');
    });
    const items = els.map((el) => {
      const r = el.getBoundingClientRect();
      const inline = el.tagName === 'A' && el.parentElement && Array.from(el.parentElement.childNodes)
        .some((n) => n.nodeType === 3 && n.nodeValue.trim().length > 0);
      return { selector: window.__vfSel(el), w: Math.round(r.width * 10) / 10, h: Math.round(r.height * 10) / 10,
        cx: r.left + r.width / 2 + scrollX, cy: r.top + r.height / 2 + scrollY, rect: [r.left + scrollX, r.top + scrollY, r.right + scrollX, r.bottom + scrollY], inline };
    });
    const under = items.filter((t) => t.w < 24 || t.h < 24);
    const distRect = (x, y, R) => Math.hypot(Math.max(R[0] - x, 0, x - R[2]), Math.max(R[1] - y, 0, y - R[3]));
    const failing = [];
    for (const t of under) {
      if (t.inline) { t.exception = 'inline'; continue; }
      const spaced = items.every((o) => o === t || (under.includes(o)
        ? Math.hypot(o.cx - t.cx, o.cy - t.cy) >= 24 && distRect(t.cx, t.cy, o.rect) >= 12
        : distRect(t.cx, t.cy, o.rect) >= 12));
      if (spaced) { t.exception = 'spacing'; continue; }
      failing.push(t);
    }
    return { rule: 'WCAG 2.2 SC 2.5.8 (B-V3)', targets: items.length, undersized: under.length,
      below44: items.filter((t) => t.w < 44 || t.h < 44).length, failures: failing.length, pass: failing.length === 0,
      failing: failing.slice(0, 50), exceptions: under.filter((t) => t.exception).map((t) => ({ selector: t.selector, w: t.w, h: t.h, exception: t.exception })) };
  });
}

/* ---------- reflow ---------- */
async function checkReflow(browser, opts) {
  const { page, consoleErrors } = await openPage(browser, opts, { width: 320, height: 640 });
  await gotoAndSettle(page, opts);
  await page.evaluate(PAGE_HELPERS);
  const r = await page.evaluate(() => {
    const doc = document.documentElement;
    const overflow = doc.scrollWidth - doc.clientWidth;
    const offenders = [];
    for (const el of document.body.querySelectorAll('*')) {
      const rect = el.getBoundingClientRect();
      if (rect.width === 0 || rect.height === 0) continue;
      if (rect.right > doc.clientWidth + 1 || rect.left < -1) {
        let clipped = false;
        for (let a = el.parentElement; a && a !== document.body; a = a.parentElement) {
          const ox = getComputedStyle(a).overflowX; if (ox !== 'visible') { clipped = true; break; }
        }
        offenders.push({ selector: window.__vfSel(el), left: Math.round(rect.left), right: Math.round(rect.right), clipped });
      }
    }
    return { scrollWidth: doc.scrollWidth, clientWidth: doc.clientWidth, overflowPx: overflow,
      offenders: offenders.filter((o) => !o.clipped).slice(0, 15), clippedOffenders: offenders.filter((o) => o.clipped).length };
  });
  await page.close();
  return { rule: 'WCAG 2.2 SC 1.4.10 (B-V4)', width: 320, ...r, pass: r.overflowPx <= 0, consoleErrors };
}

/* ---------- focus ---------- */
async function checkFocus(browser, page, max = 25) {
  await page.evaluate(PAGE_HELPERS);
  const dec = await decoderPage(browser);
  await page.bringToFront();
  const steps = [];
  // blur() leaves the sequential-focus starting point at the blurred element; anchor it at the document start.
  await page.evaluate(() => { document.activeElement && document.activeElement.blur(); window.scrollTo(0, 0);
    const t = document.createElement('span'); t.tabIndex = -1; t.setAttribute('data-vf-focus-start', ''); document.body.prepend(t); t.focus({ preventScroll: true }); });
  // D9: a page can keep moving the focused element after it was measured (smooth scrolling, a header sliding back,
  // a row that scrolls its active item into view), and a crop of the old position then shows something else.
  // settle() waits until the element's box has held still for 3 frames and the finite transitions around it have
  // ended (at most 1.5 s), then reports the box and the computed indicator styles right before each capture.
  const settle = (waitMs) => page.evaluate(async (waitMs) => {
    const el = window.__vfFocusEl;
    if (!el || !el.isConnected) return null;
    await new Promise((r) => setTimeout(r, waitMs));
    const frame = () => new Promise((r) => requestAnimationFrame(() => r()));
    const scope = el.parentElement || el;
    const t0 = performance.now(); let last = '', still = 0;
    while (performance.now() - t0 < 1500) {
      await frame();
      const b = el.getBoundingClientRect();
      const key = [b.left, b.top, b.width, b.height].map((v) => Math.round(v * 2) / 2).join();
      still = key === last ? still + 1 : 0; last = key;
      const moving = scope.getAnimations({ subtree: true }).some((a) => a.playState === 'running' && a.effect && isFinite(a.effect.getComputedTiming().endTime));
      if (still >= 3 && !moving) break;
    }
    const b = el.getBoundingClientRect(); const cs = getComputedStyle(el);
    const alpha = (c) => { const v = window.__vfParseColor(c); return v ? v.a : 1; };
    const shadows = cs.boxShadow === 'none' ? [] : (cs.boxShadow.match(/(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\([^()]*\)|transparent/gi) || ['currentcolor']);
    return { x: b.left, y: b.top, w: b.width, h: b.height, sx: window.scrollX, sy: window.scrollY, settledMs: Math.round(performance.now() - t0), style: {
      ring: cs.outlineStyle !== 'none' && (parseFloat(cs.outlineWidth) || 0) >= 1 && alpha(cs.outlineColor) > 0,
      outline: [cs.outlineStyle, cs.outlineWidth, cs.outlineColor, cs.outlineOffset].join(' '),
      boxShadow: shadows.some((c) => alpha(c) > 0) ? cs.boxShadow : 'none',
      border: (parseFloat(cs.borderTopWidth) || 0) + (parseFloat(cs.borderBottomWidth) || 0) > 0 ? cs.borderColor : 'none',
      background: cs.backgroundColor, decoration: cs.textDecorationLine } };
  }, waitMs);
  const styleChange = (f, b) => [
    f.ring && f.outline !== b.outline && 'outline',
    f.boxShadow !== 'none' && f.boxShadow !== b.boxShadow && 'box-shadow',
    f.border !== 'none' && f.border !== b.border && 'border-color',
    f.background !== b.background && 'background-color',
    f.decoration !== b.decoration && 'text-decoration',
  ].filter(Boolean);
  const pad = 8;
  const vp = page.viewport();
  // D11: page.screenshot() reads `clip` in document coordinates, so add the window scroll to the viewport box
  // (before 2.0.1, every focus stop below the first screen of a window-scrolled page was cropped at the wrong place).
  const clipAt = (r, w, h) => ({ x: Math.max(0, r.x + r.sx - pad), y: Math.max(0, r.y + r.sy - pad), width: Math.min(vp.width, w + 2 * pad), height: Math.min(vp.height, h + 2 * pad) });
  // One focused/blurred pair. Both crops have the focused size; each is taken at the element's box at that moment.
  const measurePair = async (waitMs) => {
    const f = await settle(waitMs);
    if (!f) return null;
    const clip = clipAt(f, f.w, f.h);
    if (clip.width < 1 || clip.height < 1) return { f, zero: true };
    const focused = await page.screenshot({ clip, encoding: 'base64' });
    await page.evaluate(() => window.__vfFocusEl.blur());
    const b = await settle(waitMs);
    if (!b) return null;
    const unfocused = await page.screenshot({ clip: clipAt(b, f.w, f.h), encoding: 'base64' });
    await page.evaluate(() => window.__vfFocusEl.focus({ preventScroll: true }));
    const diff = await dec.evaluate(async (a, b) => {
      const load = async (s) => { const im = new Image(); im.src = 'data:image/png;base64,' + s; await im.decode(); return im; };
      const A = await load(a), B = await load(b);
      const c = document.getElementById('c'); c.width = A.width; c.height = A.height;
      const ctx = c.getContext('2d', { willReadFrequently: true });
      ctx.drawImage(A, 0, 0); const da = ctx.getImageData(0, 0, A.width, A.height).data;
      ctx.clearRect(0, 0, c.width, c.height); ctx.drawImage(B, 0, 0); const db = ctx.getImageData(0, 0, A.width, A.height).data;
      let changed = 0; for (let i = 0; i < da.length; i += 4) {
        if (Math.abs(da[i] - db[i]) + Math.abs(da[i + 1] - db[i + 1]) + Math.abs(da[i + 2] - db[i + 2]) > 60) changed++;
      }
      return { changed, total: da.length / 4 };
    }, focused, unfocused);
    return { f, b, diff, visible: diff.changed >= Math.max(20, 0.01 * diff.total), change: styleChange(f.style, b.style) };
  };
  const seen = new Set();
  for (let i = 0; i < max; i++) {
    await page.keyboard.press('Tab');
    await sleep(60);
    const info = await page.evaluate(() => {
      const el = document.activeElement;
      if (!el || el === document.body) return null;
      el.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'instant' });
      const r = el.getBoundingClientRect();
      window.__vfIds = window.__vfIds || new WeakMap();
      let id = window.__vfIds.get(el); if (!id) { id = (window.__vfN = (window.__vfN || 0) + 1); window.__vfIds.set(el, id); }
      window.__vfFocusEl = el;
      return { id, selector: window.__vfSel(el), x: r.left, y: r.top, w: r.width, h: r.height };
    });
    if (!info || seen.has(info.id)) break;
    seen.add(info.id);
    let pair = await measurePair(200);
    if (!pair) { steps.push({ selector: info.selector, visible: null, note: 'focus left the element while it was measured' }); continue; }
    if (pair.zero) { steps.push({ selector: info.selector, visible: null, note: 'zero-size' }); continue; }
    let retried = false;
    if (!pair.visible && pair.change.length) {
      // The computed style says an indicator appeared but no rendered change was measured: measure once more, slower.
      retried = true;
      const again = await measurePair(600);
      if (again && !again.zero) pair = again;
    }
    const step = { selector: info.selector, changedPx: pair.diff.changed, clipPx: pair.diff.total, visible: pair.visible, styleChange: pair.change };
    const movedBefore = Math.round(Math.max(Math.abs(pair.f.x - info.x), Math.abs(pair.f.y - info.y)));
    const movedOnBlur = Math.round(Math.max(Math.abs(pair.b.x - pair.f.x), Math.abs(pair.b.y - pair.f.y)));
    if (movedBefore) step.movedBeforeCapturePx = movedBefore;
    if (movedOnBlur) step.movedOnBlurPx = movedOnBlur;
    if (pair.f.settledMs >= 1500 || pair.b.settledMs >= 1500) step.unsettled = true;
    if (retried) step.retried = true;
    if (!pair.visible && pair.change.length) step.note = 'The computed style changes on focus, but no rendered change was measured: check that the indicator is not covered by other content (SC 2.4.11) and that it differs from what is behind it.';
    steps.push(step);
  }
  await dec.close();
  await page.evaluate(() => { document.querySelector('[data-vf-focus-start]')?.remove(); window.__vfFocusEl = null; });
  const failing = steps.filter((s) => s.visible === false);
  const withStyle = (s) => s.styleChange && s.styleChange.length > 0;
  return { rule: 'WCAG 2.2 SC 2.4.7 focus visible (QG7)',
    method: 'Tab to element; wait until its box has held still for 3 frames and nearby finite transitions have ended; screenshot; blur(); wait again; screenshot at the element\'s box after blur; pixel difference (sum of channel differences > 60 counts as changed). The computed outline, box-shadow, border colour, background colour and text decoration are compared as a cross-check; when only the computed style changes, the pair is measured again after 600 ms. Only a rendered difference counts as visible.',
    focusable: steps.length, failures: failing.length, pass: steps.length > 0 ? failing.length === 0 : null, order: steps.map((s) => s.selector),
    crossCheck: { styleChanged: steps.filter(withStyle).length, renderedOnly: steps.filter((s) => s.visible && s.styleChange && !withStyle(s)).length,
      retried: steps.filter((s) => s.retried).length, recoveredOnRetry: steps.filter((s) => s.retried && s.visible).length,
      styleOnlyFailures: failing.filter(withStyle).length, moved: steps.filter((s) => s.movedBeforeCapturePx || s.movedOnBlurPx).length },
    steps };
}

/* ---------- animations / idle loops ---------- */
const RAF_COUNTER = `
(() => {
  const orig = window.requestAnimationFrame.bind(window);
  window.__vfRaf = { count: 0 };
  window.requestAnimationFrame = function (cb) { return orig(function (t) { window.__vfRaf.count++; return cb(t); }); };
})();`;

async function checkAnimations(page, duration) {
  await page.evaluate(PAGE_HELPERS);
  const before = await page.evaluate(() => (window.__vfRaf ? window.__vfRaf.count : null));
  await sleep(duration);
  return page.evaluate((before, duration) => {
    const vw = innerWidth, vh = innerHeight;
    const anims = document.getAnimations().map((a) => {
      const t = a.effect && a.effect.getTiming ? a.effect.getTiming() : {};
      const el = a.effect && a.effect.target; let inView = null;
      if (el && el.getBoundingClientRect) { const r = el.getBoundingClientRect(); inView = r.bottom > 0 && r.right > 0 && r.top < vh && r.left < vw; }
      return { type: a.constructor.name, name: a.animationName || a.transitionProperty || a.id || '', playState: a.playState,
        iterations: t.iterations === Infinity ? 'infinite' : t.iterations, duration: t.duration, target: window.__vfSel(el), inViewport: inView };
    });
    const running = anims.filter((a) => a.playState === 'running');
    const infinite = running.filter((a) => a.iterations === 'infinite');
    const rafPerSec = before === null ? null : Math.round(((window.__vfRaf.count - before) / duration) * 1000 * 10) / 10;
    return { rule: 'C-V6 / H-V5', running: running.length, infinite: infinite.length,
      infiniteOffscreen: infinite.filter((a) => a.inViewport === false).length, rafCallbacksPerSecond: rafPerSec,
      pass: infinite.filter((a) => a.inViewport === false).length === 0 && (rafPerSec === null || rafPerSec < 5),
      note: 'pass = no offscreen infinite animation and no requestAnimationFrame loop at idle; justified visible loops must be reviewed manually',
      animations: anims.slice(0, 60) };
  }, before, duration);
}

/* ---------- glyph coverage (CDP: fonts actually used to render each element) ---------- */
async function checkGlyphs(page) {
  await page.evaluate(PAGE_HELPERS);
  const decl = await page.evaluate(() => {
    const generic = /^(serif|sans-serif|monospace|cursive|fantasy|system-ui|ui-[a-z-]+|math|emoji|fangsong|-apple-system|blinkmacsystemfont)$/i;
    const webFamilies = new Set(); document.fonts.forEach((f) => { if (f.status === 'loaded') webFamilies.add(f.family.replace(/^["']|["']$/g, '').toLowerCase()); });
    const out = []; let i = 0;
    for (const el of document.body.querySelectorAll('*')) {
      if (/^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE)$/.test(el.tagName)) continue;
      const own = Array.from(el.childNodes).filter((n) => n.nodeType === 3 && n.nodeValue.trim()).map((n) => n.nodeValue.trim()).join(' ');
      if (!own) continue;
      const cs = getComputedStyle(el); if (cs.display === 'none' || cs.visibility !== 'visible') continue;
      const families = cs.fontFamily.split(',').map((x) => x.trim().replace(/^["']|["']$/g, ''));
      el.setAttribute('data-vf-g', String(i));
      out.push({ i, selector: window.__vfSel(el), text: own.slice(0, 60), declared: families[0], stack: families,
        declaredIsWebFont: webFamilies.has(families[0].toLowerCase()), generic: generic.test(families[0]) });
      if (++i >= 400) break;
    }
    return out;
  });
  const client = await page.createCDPSession();
  await client.send('DOM.enable'); await client.send('CSS.enable');
  const { root } = await client.send('DOM.getDocument', { depth: -1 });
  const { nodeIds } = await client.send('DOM.querySelectorAll', { nodeId: root.nodeId, selector: '[data-vf-g]' });
  const rows = [];
  for (const nodeId of nodeIds) {
    const { attributes } = await client.send('DOM.getAttributes', { nodeId });
    const d = decl[Number(attributes[attributes.indexOf('data-vf-g') + 1])];
    const { fonts } = await client.send('CSS.getPlatformFontsForNode', { nodeId });
    const used = fonts.map((f) => ({ family: f.familyName, custom: f.isCustomFont, glyphs: f.glyphCount }));
    let fallbackGlyphs = 0;
    if (!d.generic) {
      for (const f of used) {
        const mismatch = d.declaredIsWebFont ? !f.custom : !f.family.toLowerCase().startsWith(d.declared.toLowerCase());
        if (mismatch) fallbackGlyphs += f.glyphs;
      }
    }
    rows.push({ selector: d.selector, text: d.text, declared: d.declared, declaredIsWebFont: d.declaredIsWebFont, used, fallbackGlyphs });
  }
  await page.evaluate(() => document.querySelectorAll('[data-vf-g]').forEach((e) => e.removeAttribute('data-vf-g')));
  await client.detach();
  // tofu: a character whose bitmap equals the bitmap of U+10FFFD (private use, in no normal font) in the same stack
  const tofu = await page.evaluate(async (items) => {
    const c = document.createElement('canvas'); c.width = 48; c.height = 48; const x = c.getContext('2d', { willReadFrequently: true });
    const bitmap = (font, ch) => { x.clearRect(0, 0, 48, 48); x.font = font; x.textBaseline = 'middle'; x.fillStyle = '#000'; x.fillText(ch, 4, 24); return x.getImageData(0, 0, 48, 48).data; };
    const same = (a, b) => { for (let i = 3; i < a.length; i += 4) if (a[i] !== b[i]) return false; return true; };
    const out = {};
    for (const it of items) {
      const el = document.querySelector(it.selector); if (!el) continue;
      const cs = getComputedStyle(el); const font = `${cs.fontStyle} ${cs.fontWeight} 32px ${cs.fontFamily}`;
      try { await document.fonts.load(font, it.text); } catch (e) { /* ignore */ }
      const ref = bitmap(font, '\u{10FFFD}'); const missing = [];
      for (const ch of new Set(Array.from(it.text))) { if (/[\s\p{Default_Ignorable_Code_Point}]/u.test(ch)) continue; if (same(bitmap(font, ch), ref)) missing.push(ch); }
      out[it.selector] = missing.join('');
    }
    return out;
  }, rows.map((r) => ({ selector: r.selector, text: r.text })));
  for (const r of rows) { r.tofu = tofu[r.selector] || ''; }
  const failing = rows.filter((r) => r.fallbackGlyphs > 0 || r.tofu.length > 0);
  return { rule: 'B-V7 script coverage', method: 'CDP CSS.getPlatformFontsForNode: glyphs rendered by a font outside the declared web font (or a different local family) count as fallback; tofu = a character whose canvas bitmap equals the U+10FFFD .notdef bitmap in the same font stack',
    elements: rows.length, failures: failing.length, tofuCount: failing.filter((r) => r.tofu.length > 0).length, fallbackCount: failing.filter((r) => r.fallbackGlyphs > 0).length, pass: failing.length === 0, failing: failing.slice(0, 50),
    note: 'A fallback can be intentional (the stack covers a script with a platform font). Tofu is always a defect. Only the first 60 characters of each element are checked.' };
}

/* ---------- trace (C-V1, C-V3) ---------- */
// Three real-speed runs of the same trigger: uninterrupted, interrupted at --interrupt-at, and --rapid clicks.
// A jump = a frame whose velocity (px/ms of centre, width or height) exceeds 2x the peak velocity of the
// uninterrupted run, or a single-frame move >= 50 % of total travel. Velocities tolerate dropped frames.
async function runTrace(browser, opts) {
  const duration = Number(opts.duration || 1200);
  const interruptAt = Number(opts['interrupt-at'] || 150);
  const rapidN = Number(opts.rapid || 10), rapidGap = Number(opts['rapid-gap'] || 60);
  const sampleRun = async (mode) => {
    const { page } = await openPage(browser, opts);
    await gotoAndSettle(page, opts);
    const runFor = mode === 'rapid' ? duration + rapidN * rapidGap : duration;
    const res = await page.evaluate((traceSel, trigger, interrupt, interruptAt, runFor, mode, rapidN, rapidGap) => new Promise((resolve) => {
      const el = document.querySelector(traceSel); const trig = document.querySelector(trigger);
      if (!el || !trig) { resolve({ error: 'selector not found: ' + (!el ? traceSel : trigger) }); return; }
      const series = []; let t0 = null; let interruptT = null; let clicks = 0; let lastClick = 0;
      const sample = (t) => { const r = el.getBoundingClientRect(); series.push([t - t0, r.left, r.top, r.width, r.height, Number(getComputedStyle(el).opacity)]); };
      requestAnimationFrame((ts) => {
        t0 = ts; sample(ts); trig.click(); clicks = 1; lastClick = ts;
        const tick = (t) => {
          sample(t);
          if (mode === 'interrupted' && interruptT === null && t - t0 >= interruptAt) { interruptT = t - t0; (document.querySelector(interrupt) || trig).click(); }
          if (mode === 'rapid' && clicks < rapidN && t - lastClick >= rapidGap) { trig.click(); clicks++; lastClick = t; }
          if (t - t0 < runFor) requestAnimationFrame(tick);
          else setTimeout(() => {
            const mine = document.getAnimations().filter((a) => a.playState === 'running' && a.effect && a.effect.target && (a.effect.target === el || el.contains(a.effect.target)));
            resolve({ series, interruptT, clicks, runningOnTarget: mine.length });
          }, 50);
        };
        requestAnimationFrame(tick);
      });
    }), opts.trace, opts.trigger, opts.interrupt || opts.trigger, interruptAt, runFor, mode, rapidN, rapidGap);
    await page.close();
    return res;
  };
  const analyse = (series) => {
    const v = []; let maxV = 0, maxOp = 0, maxStep = 0;
    for (let i = 1; i < series.length; i++) {
      const [t0, x0, y0, w0, h0, o0] = series[i - 1]; const [t1, x1, y1, w1, h1, o1] = series[i];
      const dt = Math.max(1, t1 - t0);
      const step = Math.max(Math.abs((x1 + w1 / 2) - (x0 + w0 / 2)), Math.abs((y1 + h1 / 2) - (y0 + h0 / 2)), Math.abs(w1 - w0), Math.abs(h1 - h0));
      const vel = step / dt; v.push({ t: t1, dt, step, vel, dOp: Math.abs(o1 - o0) });
      maxV = Math.max(maxV, vel); maxOp = Math.max(maxOp, Math.abs(o1 - o0)); maxStep = Math.max(maxStep, step);
    }
    const a = series[0], b = series[series.length - 1];
    const travel = Math.max(Math.abs((b[1] + b[3] / 2) - (a[1] + a[3] / 2)), Math.abs((b[2] + b[4] / 2) - (a[2] + a[4] / 2)), Math.abs(b[3] - a[3]), Math.abs(b[4] - a[4]));
    const moving = v.filter((x) => x.step > 0.5);
    const settleT = moving.length ? moving[moving.length - 1].t : 0;
    return { v, maxV, maxOp, maxStep, travel, start: a.slice(1, 5), final: b.slice(1, 5), settleMs: settleT, frames: series.length,
      meanDt: v.length ? v.reduce((s2, x) => s2 + x.dt, 0) / v.length : null };
  };
  const near = (p, q) => p && q && p.every((x, i) => Math.abs(x - q[i]) <= 1);
  const A = await sampleRun('uninterrupted'); if (A.error) return { error: A.error, pass: null };
  const B = await sampleRun('interrupted'); const R = await sampleRun('rapid');
  const a = analyse(A.series), b = analyse(B.series), r = analyse(R.series);
  if (a.travel < 1 && a.maxOp < 0.05) return { error: 'no motion detected on ' + opts.trace + ' after clicking ' + opts.trigger, pass: null };
  const win = b.v.filter((x) => x.t >= B.interruptT - 5 && x.t <= B.interruptT + 80);
  const peakWin = win.reduce((m, x) => Math.max(m, x.vel), 0);
  const opWin = win.reduce((m, x) => Math.max(m, x.dOp), 0);
  const velocityRatio = a.maxV > 0 ? peakWin / a.maxV : (peakWin > 0 ? Infinity : 0);
  const snapFrames = b.v.filter((x) => a.travel > 0 && x.step >= 0.5 * a.travel && a.maxStep < 0.5 * a.travel).map((x) => r2(x.t));
  const opacityJump = opWin > Math.max(0.2, 2 * a.maxOp);
  const expectedRapid = R.clicks % 2 === 1 ? a.final : a.start;
  const checks = {
    noJumpOnInterrupt: velocityRatio <= 2 && snapFrames.length === 0 && !opacityJump,
    reversesToStart: !!near(b.final, a.start),
    rapidEndsInCorrectState: !!near(r.final, expectedRapid),
    nothingLeftRunning: (A.runningOnTarget + B.runningOnTarget + R.runningOnTarget) === 0,
  };
  return {
    rule: 'C-V1 no jumps on interruption; C-V3 rapid input; C-V6 nothing left running on the target',
    uninterrupted: { frames: a.frames, meanFrameMs: r2(a.meanDt), travelPx: r2(a.travel), peakVelocityPxPerMs: r2(a.maxV), settleMs: r2(a.settleMs), startRect: a.start.map(r2), finalRect: a.final.map(r2) },
    interrupted: { atMs: r2(B.interruptT), peakVelocityNearInterrupt: r2(peakWin), velocityRatio: r2(velocityRatio), snapFramesAtMs: snapFrames, opacityJump, finalRect: b.final.map(r2) },
    rapid: { clicks: R.clicks, finalRect: r.final.map(r2), expectedRect: expectedRapid.map(r2) },
    checks, pass: Object.values(checks).every(Boolean),
    series: { uninterrupted: A.series.map((x) => x.map(r2)), interrupted: B.series.map((x) => x.map(r2)), rapid: R.series.map((x) => x.map(r2)) },
  };
}
const r2 = (v) => (typeof v === 'number' && isFinite(v) ? Math.round(v * 100) / 100 : v);

/* ---------- frames ---------- */
async function runFrames(page, opts) {
  const duration = Number(opts.duration || 4000);
  if (opts.click) await page.click(opts.click);
  const times = await page.evaluate((duration, scroll) => new Promise((resolve) => {
    const out = []; let t0 = null; let prev = null;
    const tick = (t) => {
      if (t0 === null) t0 = t; if (prev !== null) out.push(t - prev); prev = t;
      if (scroll) window.scrollBy(0, 3);
      if (t - t0 < duration) requestAnimationFrame(tick); else resolve(out);
    };
    requestAnimationFrame(tick);
  }), duration, !!opts.scroll);
  return { rule: 'H-V3 (proxy only)', ...frameStats(times) };
}
function frameStats(times) {
  const s = [...times].sort((a, b) => a - b);
  const q = (p) => (s.length ? s[Math.min(s.length - 1, Math.floor(p * s.length))] : null);
  const mean = s.reduce((a, b) => a + b, 0) / (s.length || 1);
  return { frames: s.length, meanMs: r2(mean), p50Ms: r2(q(0.5)), p95Ms: r2(q(0.95)), p99Ms: r2(q(0.99)), maxMs: r2(s[s.length - 1]),
    over16_7: s.filter((t) => t > 16.7 * 1.5).length, over33_3: s.filter((t) => t > 33.4).length, approxFps: r2(1000 / mean) };
}

/* ---------- flash (WCAG 2.3.1 screening) ---------- */
// Capture: CDP virtual time advanced in exact steps (default 60 fps), one screenshot per step, so sampling does not
// depend on how fast the proxy renders. Falls back to a real-time screencast (reported with its capture rate).
async function captureFrames(page, duration, fps, click) {
  const client = await page.createCDPSession();
  const frames = []; const step = 1000 / fps; const n = Math.round(duration / step);
  let method = 'virtual-time';
  try {
    await client.send('Emulation.setVirtualTimePolicy', { policy: 'pause' });
    if (click) await page.click(click);
    for (let i = 0; i < n; i++) {
      await withTimeout(new Promise((res) => { client.once('Emulation.virtualTimeBudgetExpired', res); client.send('Emulation.setVirtualTimePolicy', { policy: 'advance', budget: step }).catch(() => {}); }), 5000);
      const { data } = await withTimeout(client.send('Page.captureScreenshot', { format: 'png' }), 5000);
      frames.push({ t: (i + 1) * step / 1000, data, type: 'png' });
    }
  } catch (e) {
    method = 'screencast (virtual time failed: ' + String(e.message || e).slice(0, 80) + ')'; frames.length = 0;
    try { await client.send('Emulation.setVirtualTimePolicy', { policy: 'advance' }); } catch (e2) { /* ignore */ }
    const vp = page.viewport();
    client.on('Page.screencastFrame', async (f) => { frames.push({ t: f.metadata.timestamp, data: f.data, type: 'jpeg' }); try { await client.send('Page.screencastFrameAck', { sessionId: f.sessionId }); } catch (e3) { /* closed */ } });
    await client.send('Page.startScreencast', { format: 'jpeg', quality: 80, maxWidth: vp.width, maxHeight: vp.height, everyNthFrame: 1 });
    await sleep(duration); await client.send('Page.stopScreencast');
  }
  try { await client.detach(); } catch (e) { /* ignore */ }
  return { frames, method };
}
function withTimeout(p, ms) { return Promise.race([p, new Promise((_, rej) => setTimeout(() => rej(new Error('timeout ' + ms + 'ms')), ms))]); }

async function runFlash(browser, page, opts) {
  const duration = Number(opts.duration || 3000), fps = Number(opts.fps || 60);
  const vp = page.viewport();
  const { frames, method } = await captureFrames(page, duration, fps, opts.click);
  const dec = await decoderPage(browser);
  const cell = 16; const series = [];
  for (const f of frames) {
    series.push(Object.assign({ t: f.t }, await dec.evaluate(async (b64, type, cell) => {
      const im = new Image(); im.src = 'data:image/' + type + ';base64,' + b64; await im.decode();
      const c = document.getElementById('c'); c.width = im.width; c.height = im.height;
      const ctx = c.getContext('2d', { willReadFrequently: true }); ctx.drawImage(im, 0, 0);
      const d = ctx.getImageData(0, 0, im.width, im.height).data; const cols = Math.ceil(im.width / cell), rows = Math.ceil(im.height / cell);
      const L = new Float32Array(cols * rows), R = new Float32Array(cols * rows), N = new Float32Array(cols * rows);
      for (let y = 0; y < im.height; y += 2) for (let x = 0; x < im.width; x += 2) {
        const i = (y * im.width + x) * 4, k = Math.floor(y / cell) * cols + Math.floor(x / cell);
        const r = d[i], g = d[i + 1], b = d[i + 2]; L[k] += window.__vfLum(r, g, b); R[k] += (r + g + b) > 0 ? r / (r + g + b) : 0; N[k]++;
      }
      return { cols, rows, w: im.width, h: im.height, L: Array.from(L, (v, k) => v / N[k]), R: Array.from(R, (v, k) => v / N[k]) };
    }, f.data, f.type, cell)));
  }
  await dec.close();
  const base = { rule: 'WCAG 2.2 SC 2.3.1 screening (C-V7, D-V5)', captureMethod: method, frames: series.length };
  if (series.length < 3) return Object.assign(base, { pass: null, note: 'not enough frames captured' });
  const { cols, rows } = series[0]; const scale = vp.width / series[0].w;
  // transitions: opposing changes of >= 0.1 relative luminance where the darker state is < 0.8 (general flash);
  // red: saturated-red state (R/(R+G+B) >= 0.8) changing by > 0.2 in red ratio (approximation of the u'v' criterion)
  const transitions = (vals, minSwing, qualifies) => {
    const out = []; let dir = 0, ext = vals[0].v, lo = vals[0].v, hi = vals[0].v;
    for (let i = 1; i < vals.length; i++) {
      const v = vals[i].v, t = vals[i].t;
      if (dir === 0) {
        lo = Math.min(lo, v); hi = Math.max(hi, v);
        if (v - lo >= minSwing && qualifies(lo, v)) { dir = 1; ext = v; out.push(t); } else if (hi - v >= minSwing && qualifies(v, hi)) { dir = -1; ext = v; out.push(t); }
      } else if (dir === 1) {
        if (v > ext) ext = v; else if (ext - v >= minSwing && qualifies(v, ext)) { dir = -1; ext = v; out.push(t); }
      } else {
        if (v < ext) ext = v; else if (v - ext >= minSwing && qualifies(ext, v)) { dir = 1; ext = v; out.push(t); }
      }
    }
    return out;
  };
  const maxInWindow = (ts) => { let best = 0; for (let i = 0; i < ts.length; i++) { let n = 0; for (let j = i; j < ts.length && ts[j] - ts[i] < 1.0; j++) n++; best = Math.max(best, n); } return best; };
  const general = [], red = [], perCellMax = [];
  for (let k = 0; k < cols * rows; k++) {
    const g = transitions(series.map((f) => ({ t: f.t, v: f.L[k] })), 0.1, (darker) => darker < 0.8);
    const r = transitions(series.map((f) => ({ t: f.t, v: f.R[k] })), 0.2, (a, b) => Math.max(a, b) >= 0.8);
    const gMax = maxInWindow(g), rMax = maxInWindow(r);
    general.push(gMax >= 7); red.push(rMax >= 7); perCellMax.push(gMax);           // >= 7 transitions = more than 3 flashes
  }
  const cellArea = (cell * scale) ** 2; const limit = 0.25 * 341 * 256;
  const worstArea = (mask) => {
    const wC = Math.ceil(341 / (cell * scale)), hC = Math.ceil(256 / (cell * scale)); let worst = 0;
    for (let y = 0; y < rows; y++) for (let x = 0; x < cols; x++) {
      let n = 0; for (let yy = y; yy < Math.min(rows, y + hC); yy++) for (let xx = x; xx < Math.min(cols, x + wC); xx++) if (mask[yy * cols + xx]) n++;
      worst = Math.max(worst, n * cellArea);
    }
    return worst;
  };
  const generalArea = worstArea(general), redArea = worstArea(red);
  const span = series[series.length - 1].t - series[0].t;
  return Object.assign(base, { captureFps: r2((series.length - 1) / Math.max(span, 0.001)), maxTransitionsPerSecond: Math.max(...perCellMax),
    maxGeneralFlashAreaPx: Math.round(generalArea), maxRedFlashAreaPx: Math.round(redArea), areaLimitPx: limit,
    pass: generalArea <= limit && redArea <= limit,
    caveat: 'Screening only: 16 px cells, sampled luminance. Changes faster than half the capture rate can alias. Use a certified analyser (for example PEAT or a broadcast-grade tool) for assurance.' });
}

/* ---------- webgl ---------- */
const GL_HOOK = `
(() => {
  const st = { draws: 0, instanced: 0, instanceCounts: [], perFrame: [], shaderErrors: [], programErrors: [], contexts: 0, lost: 0, restored: 0 };
  window.__vfGL = st;
  const protos = [window.WebGLRenderingContext && WebGLRenderingContext.prototype, window.WebGL2RenderingContext && WebGL2RenderingContext.prototype].filter(Boolean);
  for (const P of protos) {
    for (const n of ['drawArrays', 'drawElements', 'drawArraysInstanced', 'drawElementsInstanced', 'drawRangeElements']) {
      const o = P[n]; if (!o) continue;
      P[n] = function () {
        st.draws++;
        if (n.indexOf('Instanced') >= 0) { st.instanced++; st.instanceCounts.push(arguments[n === 'drawArraysInstanced' ? 3 : 4]); if (st.instanceCounts.length > 500) st.instanceCounts.shift(); }
        return o.apply(this, arguments);
      };
    }
    const oc = P.compileShader; P.compileShader = function (s) { oc.call(this, s); if (!this.getShaderParameter(s, this.COMPILE_STATUS) && !this.isContextLost()) st.shaderErrors.push(String(this.getShaderInfoLog(s)).slice(0, 500)); };
    const ol = P.linkProgram; P.linkProgram = function (p) { ol.call(this, p); if (!this.getProgramParameter(p, this.LINK_STATUS) && !this.isContextLost()) st.programErrors.push(String(this.getProgramInfoLog(p)).slice(0, 500)); };
  }
  const gc = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function (type) { const c = gc.apply(this, arguments); if (c && /webgl/.test(type) && !this.__vfCounted) { this.__vfCounted = true; st.contexts++; } return c; };
  document.addEventListener('webglcontextlost', () => st.lost++, true);
  document.addEventListener('webglcontextrestored', () => st.restored++, true);
  const raf = window.requestAnimationFrame.bind(window); let last = 0;
  const tick = () => { st.perFrame.push(st.draws - last); last = st.draws; if (st.perFrame.length > 2000) st.perFrame.shift(); raf(tick); };
  raf(tick);
})();`;

async function runWebGL(page, opts) {
  const duration = Number(opts.duration || 2000);
  if (opts.click) await page.click(opts.click);
  await page.evaluate(() => { window.__vfGL.perFrame.length = 0; });
  await sleep(duration);
  return page.evaluate(() => {
    const st = window.__vfGL; const pf = st.perFrame.filter((n) => n >= 0); const active = pf.filter((n) => n > 0);
    const avg = active.length ? active.reduce((a, b) => a + b, 0) / active.length : 0;
    return { rule: 'E-V5 / F-V2 / F-V6', contexts: st.contexts, totalDraws: st.draws, instancedDraws: st.instanced, recentInstanceCounts: st.instanceCounts.slice(-20), framesSampled: pf.length,
      framesWithDraws: active.length, avgDrawsPerActiveFrame: Math.round(avg * 100) / 100, maxDrawsPerFrame: pf.length ? Math.max(...pf) : 0,
      shaderErrors: st.shaderErrors, programErrors: st.programErrors, contextLost: st.lost, contextRestored: st.restored,
      pass: st.shaderErrors.length === 0 && st.programErrors.length === 0 };
  });
}

/* ---------- environment ---------- */
async function environment(browser, page, opts) {
  const gl = await page.evaluate(() => {
    const c = document.createElement('canvas'); c.__vfCounted = true; const g = c.getContext('webgl2') || c.getContext('webgl');
    if (!g) return null; const d = g.getExtension('WEBGL_debug_renderer_info');
    return { renderer: d ? g.getParameter(d.UNMASKED_RENDERER_WEBGL) : g.getParameter(g.RENDERER), version: g.getParameter(g.VERSION) };
  });
  return { tool: 'visual_probe ' + VERSION, browser: await browser.version(), url: opts.url, viewport: page.viewport(),
    reducedMotion: !!opts['reduced-motion'], webgl: gl, webgpu: await page.evaluate(() => !!navigator.gpu), time: new Date().toISOString(),
    evidenceLevel: 'E2 (proxy: headless Chromium' + (gl && /SwiftShader/i.test(gl.renderer) ? ', software GPU' : '') + ')' };
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const mode = opts._[0];
  const modes = ['audit', 'contrast', 'targets', 'reflow', 'focus', 'animations', 'glyphs', 'trace', 'frames', 'flash', 'webgl', 'screenshot'];
  if (!mode || !modes.includes(mode) || !opts.url) {
    process.stderr.write('Usage: node visual_probe.cjs <' + modes.join('|') + '> --url <url> [options]\n');
    process.exit(2);
  }
  const browser = await launch(opts);
  let result;
  try {
    if (mode === 'trace') {
      if (!opts.trace || !opts.trigger) throw new Error('trace needs --trace <selector> --trigger <selector>');
      const { page } = await openPage(browser, opts); await page.goto(opts.url, { waitUntil: 'load' });
      const env = await environment(browser, page, opts); await page.close();
      result = { env, trace: await runTrace(browser, opts) };
    } else if (mode === 'reflow') {
      const { page } = await openPage(browser, opts); await page.goto(opts.url, { waitUntil: 'load' });
      const env = await environment(browser, page, opts); await page.close();
      result = { env, reflow: await checkReflow(browser, opts) };
    } else {
      const { page, consoleErrors } = await openPage(browser, opts);
      if (mode === 'animations' || mode === 'audit') await page.evaluateOnNewDocument(RAF_COUNTER);
      if (mode === 'webgl') await page.evaluateOnNewDocument(GL_HOOK);
      await gotoAndSettle(page, opts);
      const env = await environment(browser, page, opts);
      result = { env };
      if (mode === 'screenshot') {
        const file = opts.out || 'screenshot.png';
        await page.screenshot({ path: file, fullPage: !!opts.full });
        result.screenshot = file; opts.out = null;
      }
      if (mode === 'contrast' || mode === 'audit') result.contrast = await checkContrast(browser, page);
      if (mode === 'targets' || mode === 'audit') result.targets = await checkTargets(page);
      if (mode === 'glyphs' || mode === 'audit') result.glyphs = await checkGlyphs(page);
      if (mode === 'animations' || mode === 'audit') result.animations = await checkAnimations(page, Number(opts.duration || 1500));
      if (mode === 'focus' || mode === 'audit') result.focus = await checkFocus(browser, page);
      if (mode === 'frames') result.frames = await runFrames(page, opts);
      if (mode === 'flash') result.flash = await runFlash(browser, page, opts);
      if (mode === 'webgl') result.webgl = await runWebGL(page, opts);
      if (mode === 'audit') result.reflow = await checkReflow(browser, opts);
      result.consoleErrors = consoleErrors;
    }
    const checks = Object.entries(result).filter(([k, v]) => v && typeof v === 'object' && 'pass' in v);
    result.summary = Object.fromEntries(checks.map(([k, v]) => [k, v.pass]));
  } finally {
    await browser.close();
  }
  const json = JSON.stringify(result, null, 2);
  if (opts.out) fs.writeFileSync(opts.out, json); else process.stdout.write(json + '\n');
  process.stderr.write('summary ' + JSON.stringify(result.summary || {}) + '\n');
}

if (require.main === module) {
  main().catch((e) => { process.stderr.write('ERROR ' + (e && e.stack || e) + '\n'); process.exit(1); });
} else {
  module.exports = { VERSION, launch, openPage, gotoAndSettle, sleep, checkContrast, checkTargets, checkReflow, checkFocus,
    checkAnimations, checkGlyphs, runTrace, runFrames, frameStats, runFlash, runWebGL, environment, RAF_COUNTER, GL_HOOK, PAGE_HELPERS };
}
