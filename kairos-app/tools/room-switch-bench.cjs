// KAIROS room-switch benchmark (R26). Lab tool: repeatable, interleaved runs against a production build.
//
//   npm run build && npx vite preview --port 4173 --strictPort      (one build per port when comparing)
//   KAIROS_AUDIT_CHROME=/path/to/chromium [KAIROS_BENCH_URL=http://127.0.0.1:4173/] \
//     node tools/room-switch-bench.cjs <outDir> <tag>
//   node tools/room-switch-compare.mjs <outDir> <buildA> <buildB>   (runs named <build>-r<N>.json)
//
// Environment: KAIROS_BENCH_URL (or BASE), CPU (CDP CPU throttling, 2), DEVICE_MEMORY (4), CORES (8),
//   WIDTH (390), CYCLES (light/dock reveal cycles, 4), MOTION (no-preference|reduce),
//   PHASES (comma list of firstVisit, sheetRevisit, light, dock; default firstVisit,sheetRevisit,dock),
//   TRACE ("all" or a comma list of phase:room[:cycle]: those switches get a Chrome trace and an attribution),
//   SAVE_TRACE ("1": keep every raw trace; or a comma list of rooms or phase:room[:cycle]), EXTRA_CSS (a style sheet injected before the app runs: ablations).
// See PERFORMANCE.md for the budgets this tool checks and how to read its numbers. Times measured here
// are lab numbers (headless Chromium, software GL, throttled CPU): compare builds with each other under the
// same settings, never with a device.
//
// One run = onboarding with sample data, a cold reload (boot), then:
//   firstVisit   — the 11 rooms through «بیشتر» tiles (Home through the dock);
//   sheetRevisit — the same order again (with 6 kept-alive rooms this cyclic order remounts every room
//                  except Home);
//   light        — projects, knowledge, motivation and settings through «بیشتر»: one mounting pass (cycle 0),
//                  then CYCLES reveal passes of the kept-alive rooms;
//   dock         — CYCLES × (Home → tasks → Home → habits → Home) through the dock buttons; cycle 1 follows the
//                  tours above (the WebGL rooms were evicted: a remount), later cycles are kept-alive reveals.
// Per switch it records, without forcing layout outside the rAF sampler:
//   readyMs   click → first frame with only the target room visible, no loading frame, a heading
//   domMs     click → the target room is in the DOM and not display:none (MutationObserver, no layout read)
//   frames    rAF frames from the click to ready
//   event     Event Timing of the tap (pointerup/click with the largest duration): duration, input delay,
//             processing, presentation; null = no entry over the 16 ms threshold (waited for up to 1 s
//             after the switch, queued entries included)
//   shiftLayout  layout-shift entries in [click, ready + 900 ms] (transforms do not count)
//   headingTravelPx / headingLayoutPx  heading movement by getBoundingClientRect (includes transforms)
//             vs by offsetTop (layout only), from ready to ready + 900 ms
//   longTasks / longTaskMs in [click, ready + 900 ms]
//   trace (TRACE): main-thread busy time by group, GPU-process busy time, raster jobs, paints, synchronous
//             GPU round trips (syncGpu, syncGpuMs) and WebGL contexts created/destroyed.
const { chromium } = require('playwright-core');
const fs = require('fs');
const path = require('path');

const BASE = process.env.KAIROS_BENCH_URL || process.env.BASE || 'http://127.0.0.1:4173/';
const CHROME = process.env.KAIROS_AUDIT_CHROME;
if (!CHROME) throw new Error('Set KAIROS_AUDIT_CHROME to a compatible Chromium executable');
const CPU = Number(process.env.CPU || 2);
const MOTION = process.env.MOTION || 'no-preference';
const WIDTH = Number(process.env.WIDTH || 390);
const CYCLES = Number(process.env.CYCLES || 4);
// PHASES: which parts run (comma list of firstVisit, sheetRevisit, dock, light). "light" = the non-WebGL rooms
// projects, knowledge, motivation and settings through «بیشتر»: one mounting pass, then CYCLES reveal passes.
const PHASES = (process.env.PHASES || 'firstVisit,sheetRevisit,dock').split(',').map((v) => v.trim());
// EXTRA_CSS: a style sheet added to every page before the app runs (ablation experiments).
const EXTRA_CSS = process.env.EXTRA_CSS || '';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const ROOMS = [
  ['tasks', 'وظایف'], ['habits', 'عادت‌ها'], ['projects', 'پروژه‌ها'], ['calendar', 'تقویم'], ['focus', 'تمرکز'],
  ['analytics', 'تحلیل عملکرد'], ['settings', 'تنظیمات'], ['motivation', 'بینش سیاسی'], ['knowledge', 'خزانه دانش'],
  ['planner', 'برنامه‌ریز'], ['dashboard', 'خانه'],
];
// The dock holds Home, the first two shortcuts (tasks, habits by default), the assistant and «بیشتر».
const DOCK = { dashboard: 'خانه', tasks: 'وظایف', habits: 'عادت‌ها' };
// TRACE: comma list of "phase:room" or "phase:room:cycle" (or "all"): those switches are traced and attributed.
const TRACE = (process.env.TRACE || '').split(',').map((v) => v.trim()).filter(Boolean);
const traced = (phase, room, cycle) => TRACE.includes('all') || TRACE.includes(`${phase}:${room}`) || (cycle !== undefined && TRACE.includes(`${phase}:${room}:${cycle}`));
// SAVE_TRACE: "1" or "all" keeps every traced switch's raw events; otherwise a comma list of rooms or
// phase:room[:cycle] keeps only those (a whole traced run would write gigabytes).
const SAVE = (process.env.SAVE_TRACE || '').split(',').map((item) => item.trim()).filter(Boolean);
const keepTrace = (phase, room, cycle) => SAVE.includes('1') || SAVE.includes('all') || SAVE.includes(room) || SAVE.includes(`${phase}:${room}`) || (cycle !== undefined && SAVE.includes(`${phase}:${room}:${cycle}`));
const GROUPS = [
  ['gpuWait', /^(CommandBufferProxyImpl::|ImplementationBase::WaitForCmd|CommandBufferHelper::|GpuChannelHost::|GLES2Implementation::|SharedImageInterface)/],
  ['gc', /(GC|Scavenge|MarkCompact|Sweep)/],
  ['style', /^(UpdateLayoutTree|Document::recalcStyle|Document::updateStyle|Document::rebuildLayoutTree|StyleEngine|ParseAuthorStyleSheet|CSSParser|RecalcStyle|Element::RecalcStyle|StyleResolver)/],
  ['layout', /^(Layout$|LocalFrameView::performLayout|LayoutView|InlineNode::|LayoutNG|NGInline|LayoutBlock|LayoutObject|IntersectionObservation|Blink\.IntersectionObservation|ResizeObserver)/],
  ['paint', /^(Paint|PrePaint|Blink\.(Paint|PrePaint|Layerize|CompositingInputs|ForcedStyleAndLayout|Style|Layout)|PaintArtifactCompositor|Layerize|LocalFrameView::Run|ProxyMain::BeginMainFrame|Commit|RasterInvalidation|cc::|LayerTreeHost|PictureLayer|DisplayItem|Decode)/],
  ['script', /^(FunctionCall|EvaluateScript|v8|V8|RunMicrotasks|TimerFire|FireAnimationFrame|EventDispatch|HandlePostMessage|ScriptCompile|CompileCode|CompileScript|ParseHTML|XHR|EventTiming)/],
];
function attribute(events) {
  const tname = new Map();
  for (const e of events) if (e.ph === 'M' && e.name === 'thread_name') tname.set(`${e.pid}:${e.tid}`, e.args.name);
  const busy = (key) => {
    const evs = events.filter((e) => `${e.pid}:${e.tid}` === key && e.ph === 'X' && typeof e.dur === 'number').sort((a, b) => a.ts - b.ts || b.dur - a.dur);
    let end = -1; let top = 0;
    for (const e of evs) if (e.ts >= end) { end = e.ts + e.dur; top += e.dur; }
    return { evs, top };
  };
  let main = null; let best = -1;
  for (const [k, n] of tname) if (n === 'CrRendererMain') { const b = busy(k).top; if (b > best) { best = b; main = k; } }
  if (!main) return null;
  const { evs, top } = busy(main);
  const selfTimes = (list) => {
    const st = []; const nodes = [];
    for (const e of list) {
      while (st.length && st[st.length - 1].end <= e.ts) st.pop();
      if (st.length) st[st.length - 1].child += e.dur;
      const node = { name: e.name, dur: e.dur, end: e.ts + e.dur, child: 0 }; st.push(node); nodes.push(node);
    }
    const out = new Map();
    for (const n of nodes) out.set(n.name, (out.get(n.name) || 0) + (n.dur - n.child));
    return out;
  };
  const self = selfTimes(evs);
  const groups = { script: 0, style: 0, layout: 0, paint: 0, gpuWait: 0, gc: 0, other: 0 };
  for (const [name, us] of self) {
    const g = GROUPS.find(([, re]) => re.test(name));
    groups[g ? g[0] : 'other'] += us;
  }
  const ms = (us) => Math.round(us / 1000);
  const threadBusy = (pred) => [...tname].filter(([, n]) => pred(n)).reduce((s, [k]) => s + busy(k).top, 0);
  const style = evs.filter((e) => e.name === 'UpdateLayoutTree');
  return {
    mainBusyMs: ms(top),
    groupsMs: Object.fromEntries(Object.entries(groups).map(([k, v]) => [k, ms(v)])),
    topSelf: [...self].sort((a, b) => b[1] - a[1]).slice(0, 8).map(([k, v]) => [k, ms(v)]),
    styleRecalcs: style.length,
    elementsStyled: style.reduce((s, e) => s + (e.args?.elementCount || 0), 0),
    largestRecalcMs: ms(Math.max(0, ...style.map((e) => e.dur))),
    gpuMainBusyMs: ms(threadBusy((n) => n === 'CrGpuMain')),
    rasterBusyMs: ms(threadBusy((n) => /CompositorTileWorker|RasterWorker/.test(n))),
    vizBusyMs: ms(threadBusy((n) => n === 'VizCompositorThread')),
    drawFrames: events.filter((e) => e.name === 'DrawFrame').length,
    gpuTop: (() => {
      const keys = [...tname].filter(([, n]) => n === 'CrGpuMain').map(([k]) => k);
      const self2 = new Map();
      for (const key of keys) for (const [k, v] of selfTimes(busy(key).evs)) self2.set(k, (self2.get(k) || 0) + v);
      return [...self2].sort((a, b) => b[1] - a[1]).slice(0, 10).map(([k, v]) => [k, ms(v)]);
    })(),
    webglDraws: events.filter((e) => /HandleDraw(Arrays|Elements)/.test(e.name)).length,
    // Work counts (less environment-bound than times): raster jobs, main-thread paints, synchronous GPU round trips.
    rasterJobs: events.filter((e) => e.name === 'RasterDecoderImpl::DoRasterCHROMIUM' && e.ph === 'X').length,
    paints: evs.filter((e) => e.name === 'Paint').length,
    syncGpu: evs.filter((e) => e.name === 'CommandBufferProxyImpl::WaitForGetOffset').length,
    syncGpuMs: ms(evs.filter((e) => e.name === 'CommandBufferProxyImpl::WaitForGetOffset').reduce((t, e) => t + e.dur, 0)),
    contextsCreated: events.filter((e) => e.name === 'GLES2DecoderPassthroughImpl::Initialize' || e.name === 'GLES2DecoderImpl::Initialize').length,
    contextsDestroyed: events.filter((e) => e.name === 'GpuChannel::OnDestroyCommandBuffer').length,
  };
}

(async () => {
  const [outDir, tag = 'run'] = process.argv.slice(2);
  if (!outDir) throw new Error('usage: node tools/room-switch-bench.cjs <outDir> <tag>');
  fs.mkdirSync(outDir, { recursive: true });
  const facts = { tag, base: BASE, cpu: CPU, motion: MOTION, width: WIDTH, cycles: CYCLES, startedAt: new Date().toISOString(), boot: null, switches: [], errors: [] };
  const write = () => fs.writeFileSync(path.join(outDir, `${tag}.json`), JSON.stringify(facts, null, 1));
  const browser = await chromium.launch({
    executablePath: CHROME,
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage', '--hide-scrollbars', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist', '--enable-precise-memory-info'],
  });
  try {
    const context = await browser.newContext({ viewport: { width: WIDTH, height: 844 }, deviceScaleFactor: 2, reducedMotion: MOTION, locale: 'fa-IR', timezoneId: 'Asia/Tehran', serviceWorkers: 'block' });
    await context.addInitScript(([mem, cores]) => {
      Object.defineProperty(Navigator.prototype, 'deviceMemory', { get: () => mem, configurable: true });
      Object.defineProperty(Navigator.prototype, 'hardwareConcurrency', { get: () => cores, configurable: true });
    }, [Number(process.env.DEVICE_MEMORY || 4), Number(process.env.CORES || 8)]);
    await context.addInitScript(() => {
      const perf = { long: [], events: [], shifts: [], fcp: 0 };
      window.__perf = perf;
      window.__origRaf = window.requestAnimationFrame.bind(window);
      // Entries reach an observer's callback in a later task; flush() takes the ones still queued (takeRecords),
      // so a busy main thread at read time does not hide a slow tap.
      const observers = [];
      perf.flush = () => { for (const [observer, take] of observers) take(observer.takeRecords()); };
      const watch = (take, options) => { try { const observer = new PerformanceObserver((l) => take(l.getEntries())); observer.observe(options); observers.push([observer, take]); } catch { /* unsupported */ } };
      watch((entries) => { for (const e of entries) perf.long.push([e.startTime, e.duration]); }, { type: 'longtask', buffered: true });
      watch((entries) => {
        for (const e of entries) {
          if (!e.interactionId) continue;
          perf.events.push({ name: e.name, start: e.startTime, dur: e.duration, ps: e.processingStart, pe: e.processingEnd, id: e.interactionId });
        }
      }, { type: 'event', durationThreshold: 16, buffered: true });
      watch((entries) => { for (const e of entries) perf.shifts.push([e.startTime, e.value, e.hadRecentInput ? 1 : 0]); }, { type: 'layout-shift', buffered: true });
      try { new PerformanceObserver((l) => { for (const e of l.getEntries()) if (e.name === 'first-contentful-paint') perf.fcp = Math.round(e.startTime); }).observe({ type: 'paint', buffered: true }); } catch { /* */ }
    });

    if (EXTRA_CSS) {
      await context.addInitScript((css) => {
        const add = () => { const el = document.createElement('style'); el.setAttribute('data-ablation', ''); el.textContent = css; document.head.appendChild(el); };
        if (document.head) add(); else document.addEventListener('DOMContentLoaded', add, { once: true });
      }, EXTRA_CSS);
      facts.extraCss = EXTRA_CSS;
    }
    facts.phases = PHASES;

    // ── Onboarding with sample data (not measured), then a measured cold reload ──
    let page = await context.newPage();
    await page.goto(BASE, { waitUntil: 'domcontentloaded' });
    // The launch screen leaves as soon as the data is ready (R28: no minimum time, no fade);
    // tap it only while it is still up, otherwise go straight on.
    await page.getByRole('status', { name: /KAIROS/i }).click({ timeout: 1500 }).catch(() => {});
    await page.getByRole('heading', { name: 'با داده‌های نمونه شروع کنیم؟' }).waitFor({ timeout: 30000 });
    const checkbox = page.getByRole('checkbox', { name: /نمایش دادهٔ نمونه/ });
    if (!(await checkbox.isChecked())) await checkbox.click();
    await page.getByRole('button', { name: 'تأیید و ورود' }).click();
    await page.getByTestId('home-ready').waitFor({ timeout: 30000 });
    await sleep(1500);
    await page.close();

    page = await context.newPage();
    page.on('pageerror', (e) => facts.errors.push(`pageerror: ${e.message.slice(0, 300)}`));
    page.on('console', (m) => { if (m.type() === 'error') facts.errors.push(`console: ${m.text().slice(0, 300)}`); });
    const cdp = await context.newCDPSession(page);
    await cdp.send('Emulation.setCPUThrottlingRate', { rate: CPU });
    await page.goto(BASE, { waitUntil: 'domcontentloaded' });
    await page.getByTestId('home-ready').waitFor({ timeout: 60000 });
    facts.boot = await page.evaluate(() => ({
      homeReadyMs: Math.round(performance.now()),
      fcp: window.__perf.fcp,
      longTasks: window.__perf.long.length,
      longTaskMs: Math.round(window.__perf.long.reduce((s, [, d]) => s + d, 0)),
    }));
    await sleep(3000);
    write();

    // Per-frame sampler + DOM watcher for one switch, armed before the tap.
    const arm = (room) => page.evaluate((r) => {
      const S = { room: r, frames: [], done: false, readyAt: 0, domAt: 0, t0: 0, travel: [], layout: [] };
      window.__sampler = S;
      document.addEventListener('click', (e) => { if (!S.t0) S.t0 = e.timeStamp; }, { capture: true, once: true });
      const shown = () => {
        const el = document.querySelector(`[data-motion-section="${r}"]`);
        if (!el) return false;
        for (let n = el; n && n !== document.body; n = n.parentElement) if (n.style && n.style.display === 'none') return false;
        return true;
      };
      const mo = new MutationObserver(() => {
        if (!S.t0 || S.domAt) return;
        if (shown()) { S.domAt = performance.now(); mo.disconnect(); }
      });
      mo.observe(document.body, { subtree: true, childList: true, attributes: true, attributeFilter: ['style'] });
      const layoutTop = (h) => {
        let y = 0;
        for (let n = h; n && !n.classList.contains('app-scroll'); n = n.offsetParent) y += n.offsetTop;
        return y;
      };
      const tick = () => {
        if (S.done) return;
        const now = performance.now();
        const skeleton = !!document.querySelector('[aria-label="در حال آماده‌سازی بخش"]');
        const sections = [...document.querySelectorAll('[data-motion-section]')].filter((el) => el.getClientRects().length > 0);
        const target = sections.find((el) => el.getAttribute('data-motion-section') === r);
        const h = target ? target.querySelector('h1, h2') : null;
        S.frames.push(Math.round(now));
        if (!S.readyAt && S.t0 && target && !skeleton && sections.length === 1 && h) S.readyAt = now;
        if (S.readyAt && h) {
          const scroller = h.closest('.app-scroll');
          S.travel.push(Math.round(h.getBoundingClientRect().top - (scroller ? scroller.getBoundingClientRect().top - scroller.scrollTop : 0)));
          S.layout.push(layoutTop(h));
        }
        if (S.frames.length < 600 && (!S.readyAt || now - S.readyAt < 900)) window.__origRaf(tick);
        else { S.done = true; mo.disconnect(); }
      };
      window.__origRaf(tick);
    }, room);

    const dockReachable = () => page.evaluate(() => {
      const anyDialog = [...document.querySelectorAll('[role="dialog"]')].some((el) => el.getClientRects().length > 0);
      const more = document.querySelector('nav[aria-label="ناوبری اصلی"] button[aria-label="بیشتر"]');
      if (!more || anyDialog) return false;
      const r = more.getBoundingClientRect();
      const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
      return !!hit && more.contains(hit);
    }).catch(() => false);
    const ensureNav = async () => {
      for (let i = 0; i < 5; i += 1) {
        if (await dockReachable()) return;
        await page.keyboard.press('Escape');
        await sleep(500);
      }
      if (!(await dockReachable())) facts.errors.push('dock not reachable');
    };

    const startTrace = async () => {
      const session = await context.newCDPSession(page);
      const events = [];
      session.on('Tracing.dataCollected', ({ value }) => { for (const e of value) events.push(e); });
      await session.send('Tracing.start', { transferMode: 'ReportEvents', traceConfig: { includedCategories: ['devtools.timeline', 'disabled-by-default-devtools.timeline', 'disabled-by-default-devtools.timeline.frame', 'v8.execute', 'blink', 'cc', 'gpu', 'viz', 'toplevel', '__metadata'], recordMode: 'recordAsMuchAsPossible' } });
      return { session, events };
    };
    const measure = async (phase, room, label, via, extra = {}) => {
      await ensureNav();
      let tracer = null;
      const marks = await page.evaluate(() => ({ l: window.__perf.long.length, e: window.__perf.events.length, s: window.__perf.shifts.length }));
      if (via === 'sheet') {
        await page.locator('nav[aria-label="ناوبری اصلی"] button[aria-label="بیشتر"]').click();
        const tile = page.locator(`[role="dialog"][aria-label="بخش‌های دیگر"] button[aria-label="بخش ${label}"]`);
        await tile.waitFor({ timeout: 15000 });
        await sleep(250);
        // Events of the «بیشتر» tap are not part of this switch.
        marks.e = await page.evaluate(() => window.__perf.events.length);
        if (traced(phase, room, extra.cycle)) tracer = await startTrace();
        await arm(room);
        await tile.click();
      } else {
        if (traced(phase, room, extra.cycle)) tracer = await startTrace();
        await arm(room);
        await page.locator(`nav[aria-label="ناوبری اصلی"] button[aria-label="${label}"]`).click();
      }
      await page.waitForFunction(() => window.__sampler && window.__sampler.done, null, { timeout: 60000 }).catch(() => facts.errors.push(`sampler timeout ${phase} ${room}`));
      // The tap's Event Timing entry arrives after its frame is presented: wait for it (at most 1 s more) so a
      // slow presentation is not read as a missing (under 16 ms) entry.
      await page.waitForFunction((from) => { window.__perf.flush(); return window.__perf.events.slice(from).some((e) => e.name === 'click' || e.name === 'pointerup' || e.name === 'pointerdown'); }, marks.e, { timeout: 1000, polling: 100 }).catch(() => undefined);
      const out = await page.evaluate((m) => {
        window.__perf.flush();
        const S = window.__sampler;
        const t0 = S.t0;
        const end = (S.readyAt || performance.now()) + 900;
        const longs = window.__perf.long.slice(m.l).filter(([s, d]) => s + d >= t0 && s <= end);
        const events = window.__perf.events.slice(m.e);
        let tap = null;
        for (const e of events) if ((e.name === 'click' || e.name === 'pointerup' || e.name === 'pointerdown') && (!tap || e.dur > tap.dur)) tap = e;
        const shifts = window.__perf.shifts.slice(m.s).filter(([s]) => s >= t0 && s <= end);
        const range = (list) => (list.length ? Math.max(...list) - Math.min(...list) : 0);
        return {
          readyMs: S.readyAt && t0 ? Math.round(S.readyAt - t0) : null,
          domMs: S.domAt && t0 ? Math.round(S.domAt - t0) : null,
          frames: S.readyAt ? S.frames.filter((f) => f >= t0 && f <= S.readyAt).length : null,
          event: tap ? { dur: Math.round(tap.dur), delay: Math.round(tap.ps - tap.start), proc: Math.round(tap.pe - tap.ps), present: Math.round(tap.start + tap.dur - tap.pe) } : null,
          shiftLayout: +shifts.reduce((s, [, v]) => s + v, 0).toFixed(4),
          headingTravelPx: range(S.travel),
          headingLayoutPx: range(S.layout),
          longTasks: longs.length,
          longTaskMs: Math.round(longs.reduce((s, [, d]) => s + d, 0)),
        };
      }, marks);
      if (tracer) {
        const done = new Promise((resolve) => tracer.session.once('Tracing.tracingComplete', resolve));
        await tracer.session.send('Tracing.end');
        await done;
        out.trace = attribute(tracer.events);
        if (keepTrace(phase, room, extra.cycle)) fs.writeFileSync(path.join(outDir, `${tag}-trace-${phase}-${room}${extra.cycle !== undefined ? `-${extra.cycle}` : ''}.json`), JSON.stringify(tracer.events));
        await tracer.session.detach().catch(() => undefined);
      }
      const record = { phase, room, via, ...extra, ...out };
      facts.switches.push(record);
      write();
      return record;
    };

    if (PHASES.includes('firstVisit')) for (const [room, label] of ROOMS) {
      try {
        await measure('firstVisit', room, room === 'dashboard' ? DOCK.dashboard : label, room === 'dashboard' ? 'dock' : 'sheet');
        await sleep(3200);
      } catch (e) { facts.errors.push(`first ${room}: ${e.message.slice(0, 200)}`); }
    }
    if (PHASES.includes('sheetRevisit')) for (const [room, label] of ROOMS) {
      try {
        await measure('sheetRevisit', room, room === 'dashboard' ? DOCK.dashboard : label, room === 'dashboard' ? 'dock' : 'sheet');
        await sleep(600);
      } catch (e) { facts.errors.push(`revisit ${room}: ${e.message.slice(0, 200)}`); }
    }
    if (PHASES.includes('light')) for (let c = 0; c <= CYCLES; c += 1) {
      for (const [room, label] of ROOMS.filter(([id]) => ['projects', 'knowledge', 'motivation', 'settings'].includes(id))) {
        try {
          await measure('light', room, label, 'sheet', { cycle: c });
          await sleep(c === 0 ? 2500 : 900);
        } catch (e) { facts.errors.push(`light ${c} ${room}: ${e.message.slice(0, 200)}`); }
      }
    }
    if (PHASES.includes('dock')) for (let c = 1; c <= CYCLES; c += 1) {
      for (const room of ['tasks', 'habits']) {
        try {
          await measure('dock', room, DOCK[room], 'dock', { cycle: c });
          await sleep(700);
          await measure('dock', 'dashboard', DOCK.dashboard, 'dock', { cycle: c, from: room });
          await sleep(700);
        } catch (e) { facts.errors.push(`dock ${c} ${room}: ${e.message.slice(0, 200)}`); }
      }
    }
    facts.endedAt = new Date().toISOString();
  } catch (e) {
    facts.errors.push(`fatal: ${e.message.slice(0, 400)}`);
  } finally {
    write();
    await browser.close();
  }
})();
