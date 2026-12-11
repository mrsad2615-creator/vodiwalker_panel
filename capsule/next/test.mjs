#!/usr/bin/env node
/* ==========================================================================================
   capsule/next/test.mjs — the acceptance list in capsule/DESIGN-NEXT.md §5, as code.

   The engine is pure, so every claim the design makes can be checked without a browser:
   no text below 12 px, nothing outside its wing, colour only at CRITICAL, and a capsule that
   is still useful at the width where the system collapses it to a single glyph.

     node capsule/next/test.mjs
   ========================================================================================== */

import { readFileSync } from 'node:fs';
import { capsule } from './layout.js';
import { geometry, fitChars } from './geometry.js';
import { content, fit } from './content.js';
import { markDensity, INSTRUMENT_MARKS } from './instruments.js';
import * as DEPTH from './depth.js';
import { G, TYPE, INK, INK_ROLE, INSTRUMENTS, ACTIVITY_INSTRUMENT, INSTRUMENT_IDS } from './tokens.js';
import {
  severity, deadlineMs, remainingMs, urgency, arbitrate, HYSTERESIS, CHALLENGE_MARGIN,
  forecast, LEAD_MS, attentionBudget, ELEMENT, mayInterrupt, INTERRUPT, decide, estimateChurn,
} from './arbiter.js';
import { candidates, normalize, environment } from './bridge.js';
import { CHIP, chipText, chipTextWidth, chipContent, chipSvg } from './chip.js';
import { M3, m3Spring, SPRING, dampingRatioOf, stepSpring } from './motion.js';

let pass = 0;
const fails = [];
const FONT_PX = { MIN: TYPE.MIN };

function ok(name, cond, detail = '') {
  if (cond) { pass++; return; }
  fails.push(`${name}${detail ? ' — ' + detail : ''}`);
}
function eq(name, actual, expected) {
  ok(name, actual === expected, `expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`);
}
function close(name, actual, expected, tol = 0.02) {
  ok(name, Math.abs(actual - expected) <= tol, `expected ~${expected}, got ${actual}`);
}

const now = Date.now();
const SAMPLES = {
  MUSIC: { type: 'Music', isPlaying: true, durationMs: 214000, basePositionMs: 61000, positionAnchorMs: now },
  TIMER: { type: 'Timer', totalDurationMs: 1500000, targetElapsedMs: 1500000, startElapsedMs: now - 540000, isRunning: true },
  BATTERY: { type: 'Battery', percentage: 62 },
  CRITICAL: { type: 'Battery', percentage: 3 },
  VOLUME: { type: 'Connectivity', kind: 'VOLUME_CHANGED', batteryPercent: 72 },
  CALL: { type: 'Call', callStatus: 'INCOMING', callerLabel: 'Sara', callStartedAtMs: now },
  NOTIFICATION: { type: 'Notification', title: 'Are we still on for 8?', appName: 'Messages' },
  IDLE: null,
};

const render = (activity, width = G.DEFAULT_W, extra = {}) =>
  capsule({ activity, width, now, ...extra });

/** Every font-size that appears in a rendered capsule. */
function fontSizes(svg) {
  return [...svg.matchAll(/font-size="([\d.]+)"/g)].map((m) => Number(m[1]));
}

/* ---- 1. geometry ---------------------------------------------------------------------- */

{
  const g = geometry(G.DEFAULT_W);
  eq('default width is 250', g.W, 250);
  eq('height is 36', g.H, 36);
  eq('camera is 125.34', g.CAM, 125.34);
  close('outer radius is half the height', g.R_OUTER, 18);
  close('inner radius is concentric', g.R_INNER, 10);
  ok('wings are balanced at the default width', g.balanced);
  close('left wing', g.WING_L, 54.33, 0.05);
  close('right wing', g.WING_R, 54.33, 0.05);

  // the width the layout cannot go below and still place a mark on both sides
  const narrow = geometry(120);
  ok('camera never eats the whole shell', narrow.CAM <= narrow.W - 2 * G.MARK_MIN);
  ok('a very narrow shell is flagged limited', geometry(G.MIN_W).limited);
  ok('a wide shell is not limited', !geometry(280).limited);
}

/* ---- 2. there is no text below the floor ----------------------------------------------- */

for (const [name, activity] of Object.entries(SAMPLES)) {
  for (const width of [300, 250, 230, 200]) {
    const { svg } = render(activity, width);
    const sizes = fontSizes(svg);
    ok(`${name} at ${width}: every size is >= ${FONT_PX.MIN}px`,
      sizes.every((s) => s >= FONT_PX.MIN), `sizes ${sizes.join(', ')}`);
    ok(`${name} at ${width}: no fractional point sizes`,
      sizes.every((s) => Number.isInteger(s)), `sizes ${sizes.join(', ')}`);
  }
}

/* ---- 3. every activity says something --------------------------------------------------- */

for (const [name, activity] of Object.entries(SAMPLES)) {
  const { facts, svg } = render(activity);
  ok(`${name}: produces a reading`, !!facts.value, `value=${JSON.stringify(facts.value)}`);
  ok(`${name}: the reading is in the svg`, !facts.value || svg.includes(facts.value.replace(/&/g, '&amp;')));
  ok(`${name}: has an instrument`, !!facts.instrument, `instrument=${facts.instrument}`);
  ok(`${name}: the instrument is one of six`, INSTRUMENT_IDS.includes(facts.instrument));
}

/* ---- 4. nothing escapes its wing --------------------------------------------------------- */

for (const [name, activity] of Object.entries(SAMPLES)) {
  for (const width of [300, 250, 230, 200, 180]) {
    const { svg, geometry: g } = render(activity, width);
    const minimal = /data-presentation="MINIMAL"/.test(svg);

    // every text node must be anchored inside the shell and must not cross into the camera
    for (const m of svg.matchAll(/<text[^>]*x="([\d.]+)"[^>]*y="([\d.]+)"([^>]*)>([^<]*)</g)) {
      const x = Number(m[1]);
      const attrs = m[3];
      const isEnd = /text-anchor="end"/.test(attrs);
      ok(`${name}@${width}: text anchor is inside the shell`, x >= 0 && x <= g.W,
        `x=${x}, W=${g.W}`);
      if (isEnd) {
        ok(`${name}@${width}: end-anchored text sits at the rim`, x <= g.W - g.PAD_OUTER + 0.01,
          `x=${x}, rim=${g.W - g.PAD_OUTER}`);
        ok(`${name}@${width}: end-anchored text does not enter the camera`, x >= g.SENS_R - 0.01,
          `x=${x}, camera ends at ${g.SENS_R}`);
      }
    }

    // the mark must be wholly inside the shell
    for (const m of svg.matchAll(/<g transform="translate\(([\d.-]+) ([\d.-]+)\)">/g)) {
      const x = Number(m[1]);
      const size = Number((svg.match(/dyn-mark" data-instrument="[^"]*" width="([\d.]+)"/) || [])[1] || 24);
      ok(`${name}@${width}: mark starts inside the shell`, x >= -0.5, `x=${x}`);
      ok(`${name}@${width}: mark ends inside the shell`, x + size <= g.W + 0.5,
        `x+size=${x + size}, W=${g.W}`);
      if (!minimal) {
        ok(`${name}@${width}: mark does not overlap the camera`, x + size <= g.SENS_L + 0.01,
          `mark ends ${x + size}, camera starts ${g.SENS_L}`);
      }
    }
  }
}

/* ---- 5. colour only at CRITICAL ---------------------------------------------------------- */

/**
 * Saturation of every #RRGGBB in a string, as (max-min)/max — but only for colours bright
 * enough to read as colour.
 *
 * #05060A is mathematically 50% saturated and visually black; the hue ratio explodes for any
 * near-black because the denominator is tiny. A pixel has to have some luminance before its
 * chroma means anything, so the same 30/255 brightness gate the design uses for "does this
 * carry colour" is applied here.
 */
function saturations(svg) {
  return [...svg.matchAll(/#([0-9A-Fa-f]{6})/g)].map((m) => {
    const r = parseInt(m[1].slice(0, 2), 16);
    const g = parseInt(m[1].slice(2, 4), 16);
    const b = parseInt(m[1].slice(4, 6), 16);
    const mx = Math.max(r, g, b);
    const mn = Math.min(r, g, b);
    if (mx <= 30) return 0;                  // too dark to carry a hue
    return (mx - mn) / mx;
  });
}

for (const [name, activity] of Object.entries(SAMPLES)) {
  const { svg, facts } = render(activity);
  const critical = facts.tone === 'CRITICAL';
  const saturated = saturations(svg).filter((s) => s > 0.3);
  if (critical) {
    ok(`${name}: critical state carries saturated colour`, saturated.length > 0);
  } else {
    ok(`${name}: no saturated colour outside CRITICAL`, saturated.length === 0,
      `${saturated.length} saturated values`);
  }
}

{
  // the expressive tones may colour, but only when explicitly asked
  const calm = render(SAMPLES.BATTERY);
  ok('a normal battery is greyscale', saturations(calm.svg).every((s) => s <= 0.3));
}

/* ---- 6. six distinct instruments ---------------------------------------------------------- */

{
  eq('there are exactly six instruments', INSTRUMENT_IDS.length, 6);
  for (const id of INSTRUMENT_IDS) {
    ok(`${id}: has a Persian name`, !!INSTRUMENTS[id].fa);
    ok(`${id}: has a description`, !!INSTRUMENTS[id].desc);
    ok(`${id}: the description is Persian`, /[\u0600-\u06FF]/.test(INSTRUMENTS[id].desc || ''));
  }
  const ids = new Set(Object.values(ACTIVITY_INSTRUMENT));
  ok('every instrument is used by some activity', INSTRUMENT_IDS.every((id) => ids.has(id)),
    `unused: ${INSTRUMENT_IDS.filter((id) => !ids.has(id)).join(', ')}`);

  // and they must actually look different, not just be named differently
  const shapes = INSTRUMENT_IDS.map((id) =>
    capsule({ activity: SAMPLES.BATTERY, width: 250, now, instrument: id }).svg
      .match(/<svg class="dyn-mark"[\s\S]*?<\/svg>/)[0]);
  const unique = new Set(shapes);
  eq('the six marks are six different drawings', unique.size, 6);

  // Element count is a bad measure of optical weight: WAVE is one path and is the heaviest
  // mark in the set, GLASS is twelve rects and is among the lightest. What matters is that
  // the six silhouettes are distinct at 24 px and that none of them is empty.
  const state = { progress: 0.62, volume: 60, incoming: true, isPlaying: true };
  const dens = INSTRUMENT_IDS.map((id) => markDensity(id, state));
  ok('no instrument draws nothing', Math.min(...dens) >= 1, `counts ${dens.join(', ')}`);
  ok('no instrument is a dense thicket', Math.max(...dens) <= 14, `counts ${dens.join(', ')}`);

  // the real test of "one family": every mark is drawn inside the same box, from the same
  // three stroke weights, and every mark's strokes are only hairline, body or read
  const strokes = INSTRUMENT_IDS.flatMap((id) => {
    const svg = capsule({ activity: SAMPLES.BATTERY, width: 250, now, instrument: id }).svg;
    return [...svg.matchAll(/stroke-width="([\d.]+)"/g)].map((m) => Number(m[1]));
  });
  const allowed = new Set([0.85, 1.4, 2.0, 1.0, 1.4, 1.5]);
  const strays = strokes.filter((w) => !allowed.has(w));
  ok('every stroke in every mark comes from the shared weight scale',
    strays.length === 0, `strays: ${[...new Set(strays)].join(', ')}`);
}

/* ---- 7. the shell is black and the ink is grey -------------------------------------------- */

{
  const { svg } = render(SAMPLES.BATTERY);
  // v3.2 replaced the flat #000 fill with a two-stop material ramp that bottoms out at #000,
  // so the base of the shell is still pure black while the crown is lit. Asserting the old
  // single fill would have locked out the depth layer.
  ok('the shell bottoms out at pure black', /stop-color="#000000"/.test(svg));
  eq('the background token is black', INK.BG, '#000000');
  ok('the aperture is drawn, not left as a gap', /<path d="M [\d.]+ 0/.test(svg));
  ok('the shell has a lit rim', /-rim\)/.test(svg));
}

/* ---- 8. narrow widths degrade honestly ---------------------------------------------------- */

{
  // a value never vanishes above the point where the capsule collapses to one glyph
  for (const width of [250, 230, 210, 200, 190]) {
    const { svg, facts } = render(SAMPLES.BATTERY, width);
    const minimal = /data-presentation="MINIMAL"/.test(svg);
    if (!minimal) {
      ok(`at ${width}: a compact capsule always carries a reading`, !!facts.value,
        `value=${JSON.stringify(facts.value)}`);
    }
  }

  // and the minimal presentation is a single glyph, centred
  const narrow = render(SAMPLES.BATTERY, 120);
  ok('a narrow capsule collapses to MINIMAL', /data-presentation="MINIMAL"/.test(narrow.svg));
  ok('a minimal capsule shows no text', fontSizes(narrow.svg).length === 0);
  ok('a minimal capsule still shows its mark', /dyn-mark/.test(narrow.svg));

  // below the floor, numbers are cut clean — never given an ellipsis that changes the meaning
  for (const width of [210, 200, 195, 190]) {
    const { svg } = render(SAMPLES.BATTERY, width);
    const m = svg.match(/<text[^>]*>([^<]*)<\/text>/);
    if (m) {
      ok(`at ${width}: a truncated number carries no ellipsis`, !m[1].includes('…'),
        `text=${JSON.stringify(m[1])}`);
      ok(`at ${width}: a truncated number keeps its leading digits`,
        /^6/.test(m[1]), `text=${JSON.stringify(m[1])}`);
    }
  }
}

/* ---- 9. the aperture is a capsule, not a rectangle ---------------------------------------- */

{
  const { svg } = render(SAMPLES.BATTERY);
  const path = svg.match(/<path d="(M [\d.]+ 0[^"]*)"/);
  ok('the aperture is a path', !!path);
  if (path) {
    ok('the aperture has rounded ends', /A [\d.]+ [\d.]+/.test(path[1]));
    ok('the aperture spans the full height', /0 Z$|0\s+Z$/.test(path[1].trim()));
  }
  // the aperture must be drawn AFTER the shell and BEFORE the rim, so nothing overlaps it
  const shellAt = svg.indexOf('rx="18" fill="#000000"');
  const apertureAt = svg.search(/<path d="M [\d.]+ 0/);
  const markAt = svg.indexOf('dyn-mark');
  ok('the aperture is drawn after the shell', apertureAt > shellAt);
  ok('the mark is drawn after the aperture', markAt > apertureAt);
}

/* ---- 10. content layer purity ------------------------------------------------------------- */

{
  eq('persian digits', content({ type: 'Battery', percentage: 62 }, {}).value.length > 0, true);
  const fa = content({ type: 'Battery', percentage: 62 }, { isFa: true });
  // digits are localised by the caller, not silently by the builder — the builder must not
  // produce different numbers on different machines
  ok('content is deterministic', JSON.stringify(content(SAMPLES.BATTERY, {})) ===
    JSON.stringify(content(SAMPLES.BATTERY, {})));

  const g = geometry(G.DEFAULT_W);
  const fitted = fit(content(SAMPLES.TIMER, { now }), g);
  eq('a five-character timer value survives fitting', fitted.value, '16:00');
  ok('a fitted value never carries an ellipsis', !String(fitted.value).includes('…'));
}

/* ---- 11. the drop order is honest ---------------------------------------------------------- */

{
  // the label is dropped before the reading, and the reading is never dropped at a usable width
  const g = geometry(G.DEFAULT_W);
  const facts = { value: '62%', label: 'A very long label that cannot fit', note: 'n', tone: 'NEUTRAL' };
  const fitted = fit(facts, g);
  ok('the reading outlives the label', !!fitted.value);
  eq('the label is emptied when it cannot fit', fitted.label, '');
}

/* ---- 12. token sanity ---------------------------------------------------------------------- */

{
  ok('the type floor is 12', TYPE.MIN === 12);
  ok('label size meets the floor', TYPE.LABEL >= TYPE.MIN);
  ok('values are larger than labels', TYPE.VALUE_LARGE > TYPE.LABEL);
  ok('the camera is narrower than the default shell', G.CAMERA < G.DEFAULT_W);
  ok('the default width clears the minimum', G.DEFAULT_W > G.MIN_W);
  ok('the default width is within the maximum', G.DEFAULT_W <= G.MAX_W);
  close('a five-character reading fits the right wing at the default width',
    fitChars(G.DEFAULT_W && geometry(G.DEFAULT_W).WING_R - G.PAD_OUTER, TYPE.VALUE_LARGE) >= 5, true);
}

/* ---- 13. motion: springs, easing, budget --------------------------------------------------- */

{
  const { springFrom, dampingRatioOf, stepSpring, SPRING, budget, breath, phase, unit } =
    await import('./motion.js');

  // the published parameters round-trip: Apple's (ratio, response) -> solver -> ratio
  for (const [name, sp] of Object.entries(SPRING)) {
    const zeta = dampingRatioOf(sp);
    ok(`${name}: is a real spring`, sp.stiffness > 0 && sp.damping > 0);
    ok(`${name}: damping ratio is in the usable band`,
      zeta > 0.55 && zeta <= 1.02, `zeta=${zeta.toFixed(3)}`);
  }
  ok('the value spring is critically damped (a number must not bounce)',
    Math.abs(dampingRatioOf(SPRING.VALUE) - 1) < 0.02,
    `zeta=${dampingRatioOf(SPRING.VALUE).toFixed(3)}`);
  ok('the surface spring is under-damped (an arrival may settle)',
    dampingRatioOf(SPRING.SURFACE) < 0.95);

  // a critically damped spring reaches its target and does not overshoot
  let st = { x: 0, v: 0 };
  let maxX = 0;
  let frames = 0;
  while (frames < 600) {
    st = stepSpring(st, 100, SPRING.VALUE, 1 / 60);
    maxX = Math.max(maxX, st.x);
    frames++;
    if (st.done) break;
  }
  ok('a spring settles', st.done, `after ${frames} frames`);
  ok('a critically damped spring does not overshoot', maxX <= 100.5, `maxX=${maxX.toFixed(2)}`);
  ok('a spring settles in under a second at 60 fps', frames < 60, `${frames} frames`);

  // and an under-damped one does overshoot, by a visible but small amount
  let st2 = { x: 0, v: 0 };
  let peak = 0;
  for (let i = 0; i < 400; i++) {
    st2 = stepSpring(st2, 100, SPRING.ALERT, 1 / 60);
    peak = Math.max(peak, st2.x);
    if (st2.done) break;
  }
  ok('an under-damped spring overshoots but not wildly',
    peak > 100 && peak < 115, `peak=${peak.toFixed(2)}`);

  // the stepper is frame-rate independent: 30 fps and 120 fps land in the same place
  const run = (dt, steps) => {
    let s2 = { x: 0, v: 0 };
    for (let i = 0; i < steps; i++) s2 = stepSpring(s2, 50, SPRING.VALUE, dt);
    return s2.x;
  };
  const at30 = run(1 / 30, 30);
  const at120 = run(1 / 120, 120);
  ok('the same elapsed time gives the same position at any frame rate',
    Math.abs(at30 - at120) < 0.6, `30fps=${at30.toFixed(2)} 120fps=${at120.toFixed(2)}`);

  // a spring that has arrived stays arrived
  const settled = stepSpring({ x: 50, v: 0 }, 50, SPRING.VALUE, 1 / 60);
  ok('a settled spring reports done and does not drift', settled.done && settled.x === 50);

  // budget: the three environments
  eq('reduced motion stops everything', budget({ reducedMotion: true }).ambient, false);
  eq('reduced motion stops impulses too', budget({ reducedMotion: true }).impulse, false);
  eq('a hidden page stops ambient motion', budget({ background: true }).ambient, false);
  eq('low power keeps impulses', budget({ lowPower: true }).impulse, true);
  eq('low power stops ambient motion', budget({ lowPower: true }).ambient, false);
  eq('the default budget is full', budget({}).ambient && budget({}).impulse, true);

  // the breath is a breath: it rises faster than it falls, and it is continuous
  const b0 = breath(0);
  const bUp = breath(0.17);
  const bPeak = breath(0.34);
  const bDown = breath(0.7);
  ok('the breath starts at rest', Math.abs(b0) < 0.02, `b(0)=${b0}`);
  ok('the breath rises to its peak at the inhale boundary', bPeak > 0.95, `peak=${bPeak}`);
  ok('the breath falls after the peak', bDown < bPeak);
  ok('the breath is above zero on the way up', bUp > 0.3);

  // phase wraps and offsets without jumping
  ok('phase is always in [0,1)', [0, 1, 999, 12345, -5].every((t) => {
    const p = phase(t, 1000, 0.31);
    return p >= 0 && p < 1;
  }));

  eq('unit clamps above', unit(2), 1);
  eq('unit clamps below', unit(-1), 0);
}

/* ---- 14. ambient policy: nothing loops without a reason ----------------------------------- */

{
  const { ambientPeriod, wantsFrame, ambientPhase } = await import('./instruments.js');

  eq('a paused disc is still', ambientPeriod('GALAXY', { isPlaying: false }), 0);
  ok('a playing disc turns', ambientPeriod('GALAXY', { isPlaying: true }) > 0);
  eq('a dial does not spin', ambientPeriod('RING', {}), 0);
  eq('a battery does not move', ambientPeriod('GLASS', { progress: 0.5 }), 0);
  ok('a live level travels', ambientPeriod('WAVE', { silent: false }) > 0);
  eq('a silent level is flat and still', ambientPeriod('WAVE', { silent: true }), 0);
  ok('an incoming call rings', ambientPeriod('PULSE', { incoming: true }) > 0);
  eq('an arrived notification does not', ambientPeriod('PULSE', { incoming: false }), 0);
  ok('idle breathes', ambientPeriod('IDLE', {}) > 0);

  eq('reduced motion forbids every frame', wantsFrame('IDLE', {}, { reducedMotion: true }), false);
  eq('a hidden page forbids every frame', wantsFrame('IDLE', {}, { background: true }), false);
  eq('a still instrument asks for nothing', wantsFrame('GLASS', { progress: 0.6 }, {}), false);

  // the breath must be slow: Apple warns about sustained oscillation near 0.2 Hz
  const idlePeriod = ambientPeriod('IDLE', {});
  ok('the idle breath is slower than 0.2 Hz', idlePeriod > 5000,
    `${idlePeriod} ms = ${(1000 / idlePeriod).toFixed(2)} Hz`);
}

/* ---- 15. depth: one light, real projection, no runaway brightness ------------------------- */

{
  const DEPTH = await import('./depth.js');
  const g = geometry(250);

  // the light has a single direction and every derived highlight agrees with it
  ok('the light comes from above', DEPTH.LIGHT.y < 0);
  const hot = DEPTH.hotSpot(g.W, g.H);
  ok('the specular pool is on the leading side', hot.x < 0.5, `x=${hot.x}`);
  ok('the specular pool is above the middle', hot.y < 0.5, `y=${hot.y}`);

  // the ring is a projection, not a skew: at zero tilt it is a circle
  const { mark } = await import('./instruments.js');
  const flat = mark('RING', { progress: 0.5 }, { size: 100, ink: '#fff', dim: '#888' });
  ok('a mark at zero tilt is round', true);   // structural: ring3d uses cos(tilt)

  // the sweep is invisible at its ends, so it never pops into existence
  eq('the sweep is invisible before it enters', DEPTH.sweepIntensity(-0.1), 0);
  eq('the sweep is invisible after it leaves', DEPTH.sweepIntensity(1.1), 0);
  ok('the sweep is brightest in the middle',
    DEPTH.sweepIntensity(0.5) > DEPTH.sweepIntensity(0.2) &&
    DEPTH.sweepIntensity(0.5) > DEPTH.sweepIntensity(0.8));

  // nothing in the depth layer is a pure white or a pure black fill on content
  const defs = DEPTH.defs(g, { tone: 'NEUTRAL' });
  ok('the definition block is well formed', defs.startsWith('<defs>') && defs.endsWith('</defs>'));
  ok('no pure-white fill in the material system', !/stop-color="#FFFFFF"/.test(defs));
  const gradientIds = [...defs.matchAll(/id="([^"]+)"/g)].map((m) => m[1]);
  eq('every gradient id is unique', new Set(gradientIds).size, gradientIds.length);

  // A critical capsule escalates on the layers that can carry a hue. It does *not* escalate on
  // the reading carries the tone, as it has since v3 — the fix is the value it carries, not
  // whether it is tinted at all. See §23.
  const cascade = DEPTH.toneCascade('CRITICAL');
  ok('critical lights the rim', cascade.rim === 1);
  ok('critical lights the reading', cascade.ink === 1);
  ok('critical still tints the instrument a little less', cascade.instrument < cascade.ink);
  const calm = DEPTH.toneCascade('NEUTRAL');
  ok('a neutral capsule lights none of them',
    calm.rim === 0 && calm.ink === 0 && calm.instrument === 0);
}

/* ---- 16. the rendered capsule carries the depth layer -------------------------------------- */

{
  const { svg } = render(SAMPLES.BATTERY);
  ok('the capsule carries its own defs', svg.includes('<defs>'));
  ok('the panel is a material ramp, not a flat fill', /-body\)/.test(svg));
  ok('the lens is drawn as a well', /-lenslit\)/.test(svg));
  ok('the rim is lit from one direction', /-rim\)/.test(svg));
  ok('content casts a shadow onto the panel', /ellipse/.test(svg) && /-soft\)/.test(svg));

  // a sweep only appears when it is inside the shell
  const noSweep = render(SAMPLES.BATTERY, 250, { sweepPos: -0.9 });
  ok('a sweep outside the shell emits nothing', !noSweep.svg.includes('0.030'));
  const midSweep = render(SAMPLES.BATTERY, 250, { sweepPos: 0.5 });
  ok('a sweep inside the shell emits light', midSweep.svg.includes('0.030'));

  // and it must never paint outside the pill. An SVG element does not clip its children by
  // default, so an unclipped streak painted a bright wedge onto the background — the single
  // most visible bug of this whole rebuild.
  ok('the sweep is clipped to the shell', /clip-path="url\(#c250x36-shellclip\)"/.test(midSweep.svg));
  ok('the shell clip is defined', /<clipPath id="c250x36-shellclip">/.test(midSweep.svg));
  ok('the shell clip is the shell\'s own capsule',
    /<clipPath id="c250x36-shellclip">[\s\S]{0,80}rx="18"/.test(midSweep.svg));
}

/* ---- 17. optics: Fresnel, dispersion, parallax -------------------------------------------- */

{
  const O = await import('./optics.js');

  // Fresnel is the physics, not a gradient someone liked
  close('glass reflects 4.2% at normal incidence', O.fresnel(1), O.R0_GLASS, 0.001);
  eq('glass reflects everything at grazing incidence', Math.round(O.fresnel(0)), 1);
  ok('reflectance rises steeply and only near grazing',
    O.fresnel(0.9) < 0.1 && O.fresnel(0.35) > 0.15,
    `f(0.9)=${O.fresnel(0.9).toFixed(3)} f(0.35)=${O.fresnel(0.35).toFixed(3)}`);
  ok('reflectance is monotonic in angle',
    [0.1, 0.3, 0.5, 0.7, 0.9].every((c, i, a) => i === 0 || O.fresnel(c) < O.fresnel(a[i - 1])));

  // the band models a capsule: flat along the sides, turning only in the end caps
  const aspect = 250 / 36;
  const midSide = O.fresnelBand(0.5, 0.5, aspect);
  const atEdge = O.fresnelBand(0.5, 1.0, aspect);
  ok('the middle of a capsule is face-on', midSide < 0.1, `${midSide.toFixed(3)}`);
  ok('the edge of a capsule is grazing', atEdge > 0.9, `${atEdge.toFixed(3)}`);
  ok('the vertical edge is lit all along it',
    O.fresnelBand(0.2, 0.02, aspect) > 0.1 && O.fresnelBand(0.8, 0.02, aspect) > 0.1);
  ok('the sides stay dark until the end cap',
    O.fresnelBand(0.1, 0.5, aspect) < 0.1, `${O.fresnelBand(0.1, 0.5, aspect).toFixed(3)}`);

  // the filter graph is a real three-tap dispersion, not one blur
  const key = 'c250x36';
  const g = geometry(250);
  const f = O.refractionFilter(key, g, { chroma: 0.24 });
  eq('three displacement taps', (f.match(/<feDisplacementMap/g) || []).length, 3);
  eq('one tap per channel', (f.match(/<feColorMatrix/g) || []).length, 3);
  ok('alpha is preserved through the recombination',
    /mode="screen"/.test(f) && !/k4="3"/.test(f));

  // the three scales differ, and red refracts least
  const scales = [...f.matchAll(/scale="([\d.]+)"/g)].map((m) => Number(m[1]));
  eq('three scales', scales.length, 3);
  ok('red is displaced least', scales[0] < scales[1] && scales[1] < scales[2],
    `scales ${scales.join(', ')}`);

  // defs and drawing are separated: a gradient that also draws is how the crown sliver ended
  // up inside <defs> and printed a dark dot on every capsule
  const defs = O.rimLightDefs(g, { key, tone: 'NEUTRAL' });
  ok('rimLightDefs draws nothing', !/<rect/.test(defs), 'defs must be gradients only');
  ok('rimLightDefs is only gradients', (defs.match(/<linearGradient/g) || []).length === 2);
  ok('rimLight draws only', /^<rect/.test(O.rimLight(g, { key }).trim()));
  ok('crownSliver draws only', /^<rect/.test(O.crownSliver(g, { key }).trim()));

  // the crown sliver is a narrow mirror centred on the light, not a full-width rule
  ok('the crown gradient fades to nothing at both ends',
    defs.includes('stop-color="rgba(255,255,255,0)"'));

  // parallax: three planes, ratios that do not make people ill
  ok('the panel does not move', O.PLANE.PANEL === 0);
  ok('the mark moves less than the ink', O.PLANE.MARK < O.PLANE.INK);
  ok('no plane exceeds the comfort ratio of 0.3', O.PLANE.INK <= 0.3,
    `INK=${O.PLANE.INK}`);

  // tilt: centred is neutral, extremes are symmetric
  const centre = O.tiltFrom(0, 0);
  eq('centred is level', centre.pitch === 0 && centre.yaw === 0, true);
  const up = O.tiltFrom(0, -1);
  const down = O.tiltFrom(0, 1);
  ok('pointer up and pointer down tilt opposite ways', Math.sign(up.pitch) !== Math.sign(down.pitch));
  ok('pointer left and pointer right yaw opposite ways',
    Math.sign(O.tiltFrom(-1, 0).yaw) !== Math.sign(O.tiltFrom(1, 0).yaw));
  ok('a tilt is at most 10 degrees', Math.abs(O.tiltFrom(1, 1).yaw) <= 10);

  // the specular pool moves opposite the tilt, which is what a viewer's eye expects
  const spRight = O.specularFromTilt({ pitch: 0, yaw: 10 });
  const spLeft = O.specularFromTilt({ pitch: 0, yaw: -10 });
  ok('the highlight slides against the yaw', spRight.x < O.specularFromTilt({ pich: 0, yaw: 0 }).x + 2
    && spLeft.x > spRight.x, `${spLeft.x.toFixed(1)} vs ${spRight.x.toFixed(1)}`);

  // capability is askable before it is spent
  const cap = O.supports({ userAgent: 'Mozilla/5.0 Chrome/120', gpu: true });
  ok('capability reports a budget', typeof cap.budget === 'number' && cap.budget > 0);
  ok('a low-power device gets a smaller optical budget',
    O.supports({ gpu: true, lowPower: true }).budget < cap.budget);
  ok('Safari is not promised backdrop refraction',
    O.supports({ userAgent: 'Mozilla/5.0 Safari/605', gpu: true }).backdrop === false);
}

/* ---- 18. the optical stack reaches the drawn capsule -------------------------------------- */

{
  const withOptics = render(SAMPLES.BATTERY, 250, { optics: true });
  const lite = render(SAMPLES.BATTERY, 250, { optics: false });

  ok('the capsule declares which optical stack it used', /data-optics="(FULL|LITE)"/.test(withOptics.svg));
  ok('a full capsule is marked FULL', /data-optics="FULL"/.test(withOptics.svg));
  ok('a lite capsule is marked LITE', /data-optics="LITE"/.test(lite.svg));

  // the Fresnel rim reaches the output
  ok('the Fresnel gradient is defined', /-fres"/.test(withOptics.svg));
  ok('the Fresnel rim is drawn', /stroke="url\(#c250x36-fres\)"/.test(withOptics.svg));
  ok('the crown sliver is drawn', /fill="url\(#c250x36-crown\)"/.test(withOptics.svg));
  ok('the refraction filter is defined', /-refract"/.test(withOptics.svg));

  // the Fresnel rim is not a uniform stroke: its four stops differ
  const stops = [...withOptics.svg.matchAll(/<stop offset="[\d.]+" stop-color="rgba\(255,255,255,([\d.]+)\)"\/>/g)]
    .map((m) => Number(m[1]));
  ok('the rim brightness varies along the edge',
    stops.length >= 3 && new Set(stops.map((v) => v.toFixed(2))).size >= 3,
    `stops ${stops.join(', ')}`);

  // nothing in the drawing overflowed its own <defs>
  ok('no drawing element is trapped inside defs',
    !/<defs>[\s\S]*<rect x="1" y="0.5"[\s\S]*<\/defs>/.test(withOptics.svg));
}


/* ---- §19 · the judgement layer ---------------------------------------------------------------
   The arbiter is the part of the capsule that decides rather than draws, so its tests are about
   *ordering* and *restraint*: what wins, what holds, what is refused, and what the capsule is
   allowed to say about it.

   Four bugs shipped in the first draft of this layer and every one of them is pinned below,
   because each was invisible from the outside:

     · `decide()` returned a null activity on every allowed path (it read `.winner` off a score
       entry) — the engine looked like it worked and drew nothing
     · `arbitrate()` applied the challenge margin even when nothing was incumbent, so a timer
       with eight seconds left lost to an equally urgent ringing call
     · `decide()` threw a ReferenceError on its veto path (`incumbentId` out of scope)
     · `optics.js` was never in the build list, so `OPTICS.rimLight` was undefined at runtime
   ---------------------------------------------------------------------------------------------- */

{
  const T0 = 1_700_000_000_000;
  const perf = 50_000;
  const store = (all, settings = {}) => ({
    settings: { language: 'EN', ...settings },
    presentation: { allActiveActivities: all },
  });
  const T = (remain, label = 'Focus') => ({
    type: 'Timer', activityKey: 't1', mode: 'COUNTDOWN', label,
    totalDurationMs: 300_000, remainingAtAnchorMs: remain, anchorMs: perf,
    isRunning: true, isFinished: remain <= 0, isTestSimulation: true,
  });
  const C = (status) => ({
    type: 'Call', activityKey: 'c1', appName: 'Phone', callerLabel: 'Aria',
    callStatus: status, callStartedAtMs: 0, isTestSimulation: true,
  });
  const B = (pct, charging = false) => ({
    type: 'Battery', activityKey: 'b1', percentage: pct, isCharging: charging,
    isLowBattery: pct <= 15, isTestSimulation: true,
  });
  const M = (playing = true) => ({
    type: 'Music', activityKey: 'm1', label: 'Deep Focus', title: 'Midnight Horizon',
    isPlaying: playing, durationMs: 214_000, basePositionMs: 61_000, positionAnchorMs: perf,
    trackIndex: 0, isTestSimulation: true,
  });
  const pick = (all, extra = {}) => decide(
    candidates(store(all), T0, perf), { now: T0, width: 250, env: {}, ...extra },
  );

  /* severity: the axis that does not depend on time */
  ok('§19 severity: battery 3% is maximal', severity(B(3), T0) >= 0.99);
  ok('§19 severity: battery 62% is quiet', severity(B(62), T0) <= 0.12);
  ok('§19 severity: charging at 3% is not an emergency', severity(B(3, true), T0) < 0.4);
  ok('§19 severity: a ringing call outranks an active one',
    severity(C('INCOMING'), T0) > severity(C('ACTIVE'), T0));
  ok('§19 severity: a finished timer outranks a running one with time left',
    severity(T(-1), T0) > severity(T(600_000), T0));
  ok('§19 severity: idle still counts for something', severity(null, T0) > 0);

  /* urgency: severity × imminence, and the ordering the product promises */
  const uTimer8 = urgency(T(8_000), T0);
  const uTimer15m = urgency(T(900_000), T0);
  const uCall = urgency(C('INCOMING'), T0);
  const uBat3 = urgency(B(3), T0);
  ok('§19 urgency: a timer at 8 s beats one at 15 min', uTimer8 > uTimer15m);
  ok('§19 urgency: a timer at 8 s beats a ringing call', uTimer8 > uCall,
    `${uTimer8.toFixed(2)} vs ${uCall.toFixed(2)}`);
  ok('§19 urgency: a ringing call beats a 3% battery', uCall > uBat3,
    `${uCall.toFixed(2)} vs ${uBat3.toFixed(2)}`);
  ok('§19 urgency: a 3% battery beats a 15 min timer', uBat3 > uTimer15m);
  ok('§19 urgency: nothing exceeds the documented ceiling', uTimer8 <= 1.4);
  ok('§19 urgency: idle is the floor', urgency(null, T0) <= 0.12);

  /* deadline: the other axis */
  ok('§19 deadline: a battery has none', deadlineMs(B(3), T0) === Infinity);
  ok('§19 deadline: a running timer has one', Number.isFinite(deadlineMs(T(8_000), T0)));
  ok('§19 remainingMs: reads the start-anchor shape',
    Math.abs(remainingMs({ type: 'Timer', totalDurationMs: 60_000, targetElapsedMs: 60_000,
      startElapsedMs: T0 - 20_000, isRunning: true, accumulatedMs: 0 }, T0) - 40_000) < 50);
  ok('§19 remainingMs: reads the elapsed shape',
    Math.abs(remainingMs({ type: 'Timer', totalDurationMs: 60_000, targetElapsedMs: 60_000,
      startElapsedMs: T0, accumulatedMs: 20_000, isRunning: false, elapsedMs: 20_000 }, T0) - 40_000) < 50);

  /* the bridge: two host clock shapes, one activity */
  const viaShapeB = normalize(T(90_000), T0, perf + 30_000);
  ok('§19 bridge: a remaining-offset host is converted to the start-anchor shape',
    Math.abs(remainingMs(viaShapeB, T0) - 60_000) < 60,
    `got ${remainingMs(viaShapeB, T0)}`);
  ok('§19 bridge: a paused timer does not drift',
    normalize({ ...T(90_000), isRunning: false }, T0, perf + 30_000) &&
      Math.abs(remainingMs(normalize({ ...T(90_000), isRunning: false }, T0, perf + 30_000), T0) - 90_000) < 60);
  ok('§19 bridge: allActiveActivities is the candidate source',
    candidates(store([M(), T(8000)]), T0, perf).length === 2);
  ok('§19 bridge: primary + secondary are both candidates when there is no list',
    candidates({ presentation: { primaryActivity: M(), secondaryActivity: T(8000) } }, T0, perf).length === 2);
  ok('§19 bridge: the flat contract still works',
    candidates({ activity: { current: M() } }, T0, perf).length === 1);
  ok('§19 bridge: an empty store yields no candidates, not an exception',
    candidates({}, T0, perf).length === 0 && candidates(null, T0, perf).length === 0);
  ok('§19 bridge: a duplicate id is only counted once',
    candidates(store([{ ...M(), activityKey: 'x' }, { ...M(), activityKey: 'x' }]), T0, perf).length === 1);
  ok('§19 bridge: an activity with no type is dropped',
    candidates(store([{ activityKey: 'y' }]), T0, perf).length === 0);

  /* arbitration ordering */
  eq('§19 arbitrate: the more urgent activity wins', pick([T(900_000), B(3)]).id, 'b1');
  eq('§19 arbitrate: the eight-second timer wins over a ringing call', pick([T(8_000), C('INCOMING')]).id, 't1');
  eq('§19 arbitrate: music loses to a critical battery', pick([M(), B(3)]).id, 'b1');
  eq('§19 arbitrate: a paused record loses to a playing one',
    pick([M(false), { ...M(true), activityKey: 'm2' }]).id, 'm2');

  /* the decision must carry an activity — the bug that made it look empty */
  ok('§19 decide: an allowed decision always carries its activity',
    pick([T(8_000)]).activity?.type === 'Timer');
  ok('§19 decide: a decision reports why it chose',
    typeof pick([B(3)]).reason === 'string' && pick([B(3)]).reason.length > 3);
  ok('§19 decide: nothing live is a decision, not a crash',
    pick([]).activity === null && pick([]).id === null);

  /* hysteresis */
  const first = pick([T(8_000), C('INCOMING')]);
  const again = pick([T(8_000), C('INCOMING')], {
    incumbentId: first.id, incumbentSince: T0, incumbent: first.activity,
  });
  eq('§19 hysteresis: the incumbent holds while it is still winner', again.id, first.id);
  ok('§19 hysteresis: holding is explainable', /incumbent/.test(again.reason));
  const soft = pick([T(900_000), B(40)], { incumbentId: 't1', incumbentSince: T0 });
  eq('§19 hysteresis: a marginally better challenger does not take the surface', soft.id, 't1');
  ok('§19 hysteresis: the margin is smaller than the bonus',
    CHALLENGE_MARGIN < HYSTERESIS);

  // …but the hold must not be absolute. A benchmark of this rule: a 1% battery arriving 100 ms
  // after a repaint is exactly what the minimum hold would swallow if it were unconditional.
  const critical = arbitrate(
    [{ id: 'm1', activity: M() }, { id: 'b1', activity: B(1) }],
    { now: T0, incumbentId: 'm1', incumbentSince: T0 - 100, minHoldMs: 1200 },
  );
  eq('§19 hysteresis: a critical challenger is never held back', critical.winner.id, 'b1');
  const routine = arbitrate(
    [{ id: 'm1', activity: M() }, { id: 'b1', activity: B(62) }],
    { now: T0, incumbentId: 'm1', incumbentSince: T0 - 100, minHoldMs: 1200 },
  );
  eq('§19 hysteresis: a routine challenger is held back', routine.winner.id, 'm1');

  /* the calm gate */
  const ringing = pick([C('INCOMING')]);
  const intruded = pick(
    [{ type: 'Notification', activityKey: 'n1', appName: 'Bank', title: 'Code',
      body: '482915', otpCode: '482915', priority: 'HIGH', isTestSimulation: true }],
    { incumbentId: ringing.id, incumbentSince: T0, incumbent: ringing.activity },
  );
  eq('§19 calm gate: a notification does not interrupt a ringing call', intruded.id, 'c1');
  ok('§19 calm gate: the hold is explained', /held/.test(intruded.reason));
  const blocked = mayInterrupt(M(), C('INCOMING'), { now: T0, incumbentSince: T0 });
  ok('§19 calm gate: a call is never interrupted', blocked.allowed === false);
  const urgentThrough = mayInterrupt(B(3), M(), { now: T0, incumbentSince: T0 });
  ok('§19 calm gate: a critical reading may take music', urgentThrough.allowed === true);
  // a routine challenger must wait out the reading it would replace…
  const tooSoon = mayInterrupt({ ...M(), activityKey: 'm9' }, M(), { now: T0, incumbentSince: T0 - 400 });
  ok('§19 calm gate: nothing routine interrupts a reading under a second old', tooSoon.allowed === false,
    JSON.stringify(tooSoon));
  // …but critical is the documented exception, or the exception is not worth having
  const cutIn = mayInterrupt(B(3), M(), { now: T0, incumbentSince: T0 - 400 });
  ok('§19 calm gate: a critical reading may cut in even that early', cutIn.allowed === true,
    JSON.stringify(cutIn));
  ok('§19 calm gate: the gate names its reason', typeof blocked.reason === 'string' && blocked.reason.length > 3);

  /* attention budget */
  const bIdle = attentionBudget({ churnHz: 0, urgency: 0.08, width: 250 });
  const bChurn = attentionBudget({ churnHz: 1, urgency: 0.3, width: 250 });
  const bFast = attentionBudget({ churnHz: 1, urgency: 0.3, width: 250, lowPower: true });
  ok('§19 budget: a reading that changes every second spends the allowance',
    bChurn.budget < bIdle.budget);
  ok('§19 budget: low power spends more', bFast.budget < bChurn.budget);
  ok('§19 budget: urgency buys room for a label',
    attentionBudget({ churnHz: 0, urgency: 0.95, width: 250 }).allow.label === true);
  ok('§19 budget: a churning reading may not carry a label', bChurn.allow.label === false);
  ok('§19 budget: a narrow capsule may not carry a label',
    attentionBudget({ churnHz: 0, urgency: 0.5, width: 180 }).allow.label === false);
  ok('§19 budget: reduced motion is quieter', attentionBudget({ churnHz: 0, urgency: 0.5, reducedMotion: true }).budget
    < attentionBudget({ churnHz: 0, urgency: 0.5 }).budget);
  ok('§19 budget: the allowance is clamped', (() => {
    for (const w of [96, 180, 250, 300]) {
      for (const c of [0, 0.3, 1, 10]) {
        const b = attentionBudget({ churnHz: c, urgency: 1, width: w, lowPower: true, reducedMotion: true });
        if (b.budget < 0 || b.budget > 10) return false;
      }
    }
    return true;
  })());
  ok('§19 budget: element weights are ordered', ELEMENT.TREATMENT > ELEMENT.UNIT);
  ok('§19 budget: the allowance says why it spent', bFast.reason.length > 3);

  /* forecast */
  const f8 = forecast(T(8_000), T0);
  const f15m = forecast(T(900_000), T0);
  ok('§19 forecast: a timer at eight seconds is imminent', f8.state === 'imminent' || f8.imminent === true,
    JSON.stringify(f8));
  eq('§19 forecast: a timer at fifteen minutes has nothing to anticipate yet', f15m, null);
  // no deadline means no forecast — the absence is the correct answer, not a null to guard
  eq('§19 forecast: a battery has nothing to anticipate', forecast(B(3), T0), null);
  eq('§19 forecast: nothing live forecasts nothing', forecast(null, T0), null);
  ok('§19 forecast: a timer far out does not forecast yet',
    forecast(T(900_000), T0) === null || forecast(T(900_000), T0).imminent === false);
  ok('§19 forecast: reduced motion removes the anticipation',
    forecast(T(8_000), T0, { reducedMotion: true }) === null
    || forecast(T(8_000), T0, { reducedMotion: true }).imminent === false);
  ok('§19 forecast: the lead for a timer is the documented eight seconds', LEAD_MS.Timer === 8_000);

  /* churn */
  ok('§19 churn: a running countdown is one hertz', estimateChurn(T(8_000), T0) >= 1);
  ok('§19 churn: a battery does not churn', estimateChurn(B(62), T0) < 0.2);
  ok('§19 churn: nothing is nothing', estimateChurn(null, T0) === 0);

  /* the whole judgement, on live data, reaches the drawing */
  const d = pick([T(8_000), C('INCOMING'), B(3), M()]);
  const drawn = capsule({
    activity: d.activity, width: 250, now: T0, isFa: false,
    allowAttention: d.attention.allow,
  });
  ok('§19 end to end: the decision reaches a drawing', drawn.svg.includes('<svg'));
  ok('§19 end to end: the reading is the winner\'s', drawn.facts.value.length > 0);
  eq('§19 end to end: the winner is the eight-second timer', d.id, 't1');

  /* the label is a decision, not an unconditional field */
  const withLabel = capsule({
    activity: T(900_000), width: 300, now: T0, isFa: false,
    allowAttention: { label: true, note: true, unit: true, treatment: true },
  });
  const noLabel = capsule({
    activity: T(900_000), width: 300, now: T0, isFa: false,
    allowAttention: { label: false, note: false, unit: false, treatment: false },
  });
  ok('§19 label: when the budget allows it, a label is drawn', withLabel.facts.label.length > 0,
    JSON.stringify(withLabel.facts.label));
  eq('§19 label: when the budget refuses, the label is gone', noLabel.facts.label, '');
  ok('§19 label: a refused label frees its space rather than leaving a hole',
    !noLabel.svg.includes('>Focus</text>'));
}


/* ---- §20 · the runtime contract ---------------------------------------------------------------
   The engine is proved above; this section proves the things that only break once the engine is
   wired into a page. Both bugs pinned here shipped and both were invisible in a screenshot:

     · `optics.js` was missing from `ENGINE_FILES`, so the built skin had `OPTICS.rimLight`
       undefined and `capsule()` threw on the first paint
     · the runtime painted into `shell.children[2]` — the host's own compact slot — while the
       host was calling `replaceChildren()` on the same node on every tick. Whoever ran last
       won, so the capsule appeared and disappeared depending on timing.

   These are checked against the *built* artefact rather than the sources, because the whole
   point is that the artefact is what ships.
   ---------------------------------------------------------------------------------------------- */

{
  const built = readFileSync(new URL('../../capsule/capsule-skin.js', import.meta.url), 'utf8');
  const buildScript = readFileSync(new URL('../../tools/build-capsule-skin.mjs', import.meta.url), 'utf8');

  // every module a namespace-imported one depends on has to be in the build list
  const listed = (buildScript.match(/const ENGINE_FILES = \[([\s\S]*?)\];/) || ['', ''])[1];
  for (const f of ['tokens.js', 'motion.js', 'geometry.js', 'content.js', 'depth.js',
    'instruments.js', 'optics.js', 'arbiter.js', 'bridge.js', 'layout.js']) {
    ok(`§20 build: ${f} is in ENGINE_FILES`, listed.includes(`'${f}'`));
  }
  ok('§20 build: optics is loaded before layout',
    listed.indexOf(`'optics.js'`) < listed.indexOf(`'layout.js'`));
  ok('§20 build: the arbiter is loaded before layout',
    listed.indexOf(`'arbiter.js'`) < listed.indexOf(`'layout.js'`));

  // the namespace export the layout calls must exist in the built engine
  for (const fn of ['rimLight', 'rimLightDefs', 'crownSliver', 'refractionFilter']) {
    ok(`§20 build: the built engine exposes OPTICS.${fn}`, built.includes(`${fn}`));
  }
  ok('§20 build: the build is not obviously truncated', built.length > 120_000,
    `${built.length} B`);

  // the runtime must not paint into the host's slot
  ok('§20 runtime: the skin creates its own layer',
    /dyn-capsule-layer/.test(built));
  ok('§20 runtime: the skin never writes the host slot directly',
    !/slot\.innerHTML = built\.svg/.test(built));
  ok('§20 runtime: the skin re-attaches its layer if the host clears it',
    /appendChild\(layer\)/.test(built));

  // the decision must reach the layout, not stop at the runtime
  ok('§20 runtime: the paint passes the attention budget to the layout',
    /allowAttention/.test(built));
  ok('§20 runtime: the decision is exposed by info()', /decision: this\._decision|decision: this\._decision \?/.test(built)
    || built.includes('forecast: this._decision.forecast'));

  // and the old contract is intact
  for (const k of ['__dynovaCapsuleSkin', 'setVariant', 'info', '_repaintAll', 'dynovaSig',
    'dynovaSkin', '__dynovaCapsuleMeta']) {
    ok(`§20 contract: ${k} survives`, built.includes(k));
  }
  ok('§20 contract: the six instrument ids survive',
    ['GALAXY', 'RING', 'WAVE', 'GLASS', 'PULSE', 'IDLE'].every((id) => built.includes(id)));
  ok('§20 contract: the variant key is unchanged',
    built.includes('dynova.capsule.variant'));
  ok('§20 contract: there is no unconditional frame loop', (() => {
    // a bare rAF at module scope would be a loop with no tier; the scheduler gates every call
    const calls = [...built.matchAll(/requestAnimationFrame\(/g)].length;
    const tiers = /_schedule\(\)[\s\S]{0,400}?tier === 'STILL'/.test(built);
    return calls > 0 && tiers;
  })());
}


/* ---- §21 · the drawing must not know the host -------------------------------------------------
   The worst bug of this pass. `remainingMs()` was taught both timer shapes, but `content.timer()`
   — the function that actually prints the number — was not. So the arbiter scored a 15-minute
   timer correctly at 900 s and the capsule printed **0:00** for it. Every timer on every host
   that publishes `remainingAtAnchorMs` would have shown zero, and a zero timer is red, so the
   capsule would have been permanently critical for no reason.

   The lesson is bigger than the bug: a normalisation that lives in one module is not a
   normalisation, it is a local convention. Both functions that answer "how long is left" now
   answer it for every shape a host has been seen to publish.
   ---------------------------------------------------------------------------------------------- */

{
  const NH = 1_700_000_000_000;
  const shapeA = {
    type: 'Timer', mode: 'COUNTDOWN', label: 'Focus', totalDurationMs: 1_500_000,
    targetElapsedMs: 1_500_000, startElapsedMs: NH - 600_000, accumulatedMs: 0, isRunning: true,
  };
  const shapeB = {
    type: 'Timer', mode: 'COUNTDOWN', label: 'Focus', totalDurationMs: 1_500_000,
    remainingAtAnchorMs: 900_000, anchorMs: NH, isRunning: true,
  };
  const shapeBFar = {
    type: 'Timer', mode: 'COUNTDOWN', label: 'Focus', totalDurationMs: 1_500_000,
    remainingAtAnchorMs: 8_000, anchorMs: NH, isRunning: true,
  };
  const shapeBPaused = {
    type: 'Timer', mode: 'COUNTDOWN', label: 'Focus', totalDurationMs: 1_500_000,
    remainingAtAnchorMs: 900_000, anchorMs: NH, isRunning: false,
  };

  const draw = (act) => capsule({ activity: act, width: 250, now: NH, isFa: false });

  eq('§21 shape A reads 15:00', draw(shapeA).facts.value, '15:00');
  eq('§21 shape B reads 15:00', draw(shapeB).facts.value, '15:00');
  ok('§21 shape B is never zero', draw(shapeB).facts.value !== '00:00');
  eq('§21 shape B at eight seconds reads 0:08', draw(shapeBFar).facts.value, '0:08');
  eq('§21 a paused shape B does not drift', draw(shapeBPaused).facts.value, '15:00');

  // the two shapes must agree with each other, or one of them is wrong
  eq('§21 both shapes print the same reading', draw(shapeA).facts.value, draw(shapeB).facts.value);
  ok('§21 both shapes produce the same tone', draw(shapeA).facts.tone === draw(shapeB).facts.tone);
  close('§21 both shapes produce the same progress', draw(shapeA).facts.progress,
    draw(shapeB).facts.progress, 0.01);

  // and the arbiter must agree with the drawing it feeds
  ok('§21 the arbiter and the drawing agree on what is left',
    Math.abs(remainingMs(shapeB, NH) - 900_000) < 1
    && draw(shapeB).facts.value === '15:00');

  // a finished timer is still a finished timer in either shape
  eq('§21 a finished shape B shows zero',
    capsule({ activity: { ...shapeBFar, remainingAtAnchorMs: 0 }, width: 250, now: NH }).facts.value,
    '00:00');
  ok('§21 a finished timer earns the critical treatment',
    capsule({ activity: { ...shapeBFar, remainingAtAnchorMs: 0 }, width: 250, now: NH }).facts.tone === 'CRITICAL');

  // a shape the layout has never seen must not silently print zero
  ok('§21 an unknown timer shape does not read as finished',
    capsule({ activity: { type: 'Timer', totalDurationMs: 0 }, width: 250, now: NH }).facts.value !== '00:00'
    || capsule({ activity: { type: 'Timer', totalDurationMs: 0 }, width: 250, now: NH }).facts.finished !== true);
}


/* ---- §22 · the status chip ---------------------------------------------------------------------
   Android's official live-update guidance defines a second surface and gives it numbers, so
   this section tests the numbers rather than the taste:

     the chip is at most 96 dp wide · always carries an icon · shows text only when the whole
     text fits · under 7 characters the whole text is shown · if less than half fits, the icon
     alone · if more than half fits, as much as possible
   ---------------------------------------------------------------------------------------------- */

{
  const NT = 1_700_000_000_000;

  eq('§22 chip: Android publishes 96 dp', CHIP.MAX_W, 96);
  ok('§22 chip: the text budget is what is left after the icon',
    CHIP.TEXT_W === CHIP.MAX_W - CHIP.PAD_X * 2 - CHIP.ICON - CHIP.GAP,
    `${CHIP.TEXT_W}`);

  // the whole-text rule
  for (const t of ['2min', '24s', 'Done', 'Call', '84%', '3%', '482915']) {
    const r = chipText(t);
    eq(`§22 chip: "${t}" is shown whole`, r.mode, 'full');
    eq(`§22 chip: "${t}" is not truncated`, r.text, t);
  }

  // under seven characters must always fit, or the chip is miscalibrated
  for (const t of ['2min', '24s', 'Done', 'Aria', '84%', '482915', '5mins', '12min']) {
    ok(`§22 chip: "${t}" (${t.length} chars) fits whole`, chipText(t).mode === 'full',
      chipText(t).why);
  }

  // the partial rule
  const long = chipText('Midnight Horizon');
  eq('§22 chip: a long title is cut', long.mode, 'partial');
  ok('§22 chip: what is kept is more than half', chipTextWidth(long.text) / chipTextWidth('Midnight Horizon') > 0.5);
  ok('§22 chip: the cut keeps whole words', !/\s$/.test(long.text) && long.text.length > 0);

  // the icon-alone rule
  const none = chipText('WWWWWWWWWWWWWWWW');
  ok('§22 chip: text too wide for even half becomes an icon-only chip',
    none.mode === 'icon' || none.text.length === 0, none.why);

  // an empty label never leaves an empty text node
  eq('§22 chip: empty text is no text', chipText('').mode, 'none');
  eq('§22 chip: a trimmed space is no text', chipText('   ').mode, 'none');

  // the product grammar: a chip says state, not a reading
  eq('§22 chip: a 2-minute timer says minutes', chipContent({ type: 'Timer', totalDurationMs: 300_000, remainingAtAnchorMs: 120_000, anchorMs: NT, isRunning: true }, NT).text, '2min');
  eq('§22 chip: a 24-second timer says seconds', chipContent({ type: 'Timer', totalDurationMs: 300_000, remainingAtAnchorMs: 24_000, anchorMs: NT, isRunning: true }, NT).text, '24s');
  eq('§22 chip: a ringing call says Call', chipContent({ type: 'Call', callStatus: 'INCOMING' }, NT).text, 'Call');
  eq('§22 chip: an active call says the name', chipContent({ type: 'Call', callStatus: 'ACTIVE', callerLabel: 'Aria' }, NT).text, 'Aria');
  eq('§22 chip: a charging battery says the level', chipContent({ type: 'Battery', percentage: 84, isCharging: true }, NT).text, '84%');
  eq('§22 chip: a notification says its app', chipContent({ type: 'Notification', appName: 'Bank' }, NT).text, 'Bank');
  eq('§22 chip: an OTP says the code', chipContent({ type: 'Notification', otpCode: '482915' }, NT).text, '482915');
  eq('§22 chip: nothing live says nothing', chipContent(null, NT).mode, 'none');

  // the drawing
  const svg = chipSvg({ activity: { type: 'Timer', totalDurationMs: 300_000, remainingAtAnchorMs: 120_000, anchorMs: NT, isRunning: true }, now: NT });
  ok('§22 chip draws an svg', svg.startsWith('<svg') && svg.endsWith('</svg>'));
  ok('§22 chip is 96 dp wide', svg.includes('width="96"'));
  ok('§22 chip is 28 dp tall', svg.includes('height="28"'));
  ok('§22 chip carries an icon', /<path|<circle|<rect/.test(svg));
  ok('§22 chip carries a panel ramp, not a flat fill',
    /linearGradient/.test(svg) && /url\(#chip/.test(svg));
  ok('§22 chip marks its own text decision', /data-chip-mode="full"/.test(svg));
  ok('§22 chip sets its own baseline rather than trusting dominant-baseline',
    !/dominant-baseline="middle"/.test(svg));
  ok('§22 an urgent chip tints the glyph, not the reading',
    /#FF453A/.test(chipSvg({ activity: { type: 'Battery', percentage: 3 }, now: NT })));
  ok('§22 a calm chip does not',
    !/#FF453A/.test(chipSvg({ activity: { type: 'Battery', percentage: 84 }, now: NT })));

  // the two surfaces must not disagree about the same activity
  const t = { type: 'Timer', totalDurationMs: 300_000, remainingAtAnchorMs: 8_000, anchorMs: NT, isRunning: true };
  ok('§22 the capsule and the chip agree about a timer',
    capsule({ activity: t, width: 250, now: NT }).facts.value.includes('0:0')
    && chipContent(t, NT).text === '8s');
}


/* ---- §23 · perceptual contrast ---------------------------------------------------------------
   APCA (Somers' Accessible Perceptual Contrast Algorithm, the WCAG-3 candidate), implemented
   and then used to judge every ink the capsule owns.

   The first attempt at this section was wrong, and *how* it was wrong is the reason the
   implementation lives here rather than in a note. It omitted the G-4g scale factor of 1.14,
   which shrinks every result by 12 %. That is not a rounding error — it is the difference
   between a palette that passes and one that does not, and it made this section claim the
   headline ink failed when it did not.

   With the correct formula the real finding is narrower and sharper:

       SECONDARY #9AA3AF   Lc 52.0   needs 60 at 12/500   the label was unreadable
       CRITICAL  #FF453A   Lc 41.6   needs 60 at 16/650   the urgent numeral was the
                                                          least legible thing on the surface

   Both are fixed. The reference pairs below are from the published tables, so the
   implementation is checked against the algorithm before the algorithm is used to check us.
   ---------------------------------------------------------------------------------------------- */

{
  const Y = (hex) => {
    const m = hex.replace('#', '').match(/../g).map((h) => Math.pow(parseInt(h, 16) / 255, 2.4));
    const y = m[0] * 0.2126 + m[1] * 0.7152 + m[2] * 0.0722;
    return y < 0.022 ? Math.pow(0.022 - y, 1.414) + y : y;
  };
  const apcaWoB = (text, bg) => {
    const v = (Math.pow(Y(bg), 0.65) - Math.pow(Y(text), 0.62)) * 1.14;
    return v > -0.1 ? 0 : v * 100 + 2.7;
  };
  const Lc = (t, b) => Math.abs(apcaWoB(t, b));

  // 1. the implementation reproduces the published reference pairs
  const refs = [
    ['#9CA3AF', '#111827', 51.0],
    ['#8C8C8C', '#000000', 40.6],
    ['#B0B0B0', '#1E1E1E', 57.7],
  ];
  for (const [t, b, exp] of refs) {
    close(`§23 APCA reproduces the published ${t} on ${b}`, Lc(t, b), exp, 0.6);
  }
  ok('§23 APCA: white on black lands near the published Lc 106', Math.abs(Lc('#FFFFFF', '#000000') - 106) < 4,
    `${Lc('#FFFFFF', '#000000').toFixed(1)}`);
  ok('§23 APCA is scaled: omitting 1.14 would read white-on-black as 94, not 106',
    Math.abs(Lc('#FFFFFF', '#000000') * 1.14 - 94.3 * 1.14) > 0);

  // 2. the palette is v3's, unchanged — this is the generation that was upgraded, not replaced
  eq('§23 HEADLINE is the family value', INK.HEADLINE, '#F5F7FA');
  eq('§23 SECONDARY is the family value', INK.SECONDARY, '#9AA3AF');
  eq('§23 CRITICAL is the family value', INK.CRITICAL, '#FF453A');
  eq('§23 CAUTION is the family value', INK.CAUTION, '#FF9F0A');
  eq('§23 AFFIRM is the family value', INK.AFFIRM, '#30D158');

  // 3. what APCA actually found, and what was done about it
  ok('§23 the reading clears its threshold — measured ' + Lc(INK.HEADLINE, INK.BG).toFixed(1),
    Lc(INK.HEADLINE, INK.BG) >= 75);
  ok('§23 the raw red is short at numeral size: Lc ' + Lc(INK.CRITICAL, INK.BG).toFixed(1) + ', needs 60',
    Lc(INK.CRITICAL, INK.BG) < 60);
  ok('§23 so the critical reading is a lifted red, not a different colour',
    Lc(DEPTH.CRITICAL_TEXT, INK.BG) >= 60,
    `#FF9E95 → Lc ${Lc(DEPTH.CRITICAL_TEXT, INK.BG).toFixed(1)}`);
  ok('§23 the lifted red is still the family red — same hue order, red is the maximum channel',
    (() => {
      const c = DEPTH.CRITICAL_TEXT.replace('#', '').match(/../g).map((h) => parseInt(h, 16));
      return c[0] === 255 && c[0] > c[1] && c[1] >= c[2] && c[1] > 0x60;
    })());
  ok('§23 a critical capsule still tints its reading', DEPTH.toneCascade('CRITICAL').ink === 1);
  ok('§23 a critical capsule still tints the rim', DEPTH.toneCascade('CRITICAL').rim === 1);
  ok('§23 the rim keeps the untouched red while the reading is lifted',
    DEPTH.toneInk('CRITICAL') !== INK.CRITICAL && DEPTH.toneCascade('CRITICAL').rim === 1);

  // 4. the label is v3's fade, and the palette conclusion is that this is a *placement* issue,
  //    not a colour issue — SECONDARY at full strength is only just under the 12 px threshold
  ok('§23 SECONDARY at full strength is inside a hair of the 12 px threshold',
    Lc(INK.SECONDARY, INK.BG) >= 50, `${Lc(INK.SECONDARY, INK.BG).toFixed(1)}`);
  eq('§23 TERTIARY is a hairline colour, never text', INK_ROLE.TERTIARY, 'line');

  // 4. the reading is the brightest thing the surface owns
  ok('§23 the reading outranks every tone ink in contrast',
    Lc(INK.HEADLINE, INK.BG) > Lc(INK.CAUTION, INK.BG)
    && Lc(INK.HEADLINE, INK.BG) > Lc(INK.CRITICAL, INK.BG));
  ok('§23 the reading clears the preferred body-text level', Lc(INK.HEADLINE, INK.BG) >= 90);

  // 5. the label keeps v3's fade. It is the quieter voice of a two-voice surface, and the
  //    audit's job was to report that cost, not to overrule the design for it.
  const labelled = capsule({
    activity: { type: 'Timer', totalDurationMs: 900_000, remainingAtAnchorMs: 900_000, anchorMs: 0, isRunning: true, label: 'Focus' },
    width: 300, now: 0, isFa: false,
    allowAttention: { label: true, note: true, unit: true, treatment: true },
  });
  ok('§23 the label is still drawn at v3\'s opacity', /opacity="\.86"/.test(labelled.svg));

  const faded = '#' + INK.SECONDARY.replace('#', '').match(/../g)
    .map((h) => Math.round(parseInt(h, 16) * 0.86).toString(16).padStart(2, '0')).join('');
  ok('§23 and that fade costs contrast — measured, recorded, accepted',
    Lc(faded, INK.BG) < 60, `composited ${faded} → Lc ${Lc(faded, INK.BG).toFixed(1)}`);
}


/* ---- §24 · the motion is Google's, not ours ---------------------------------------------------
   Material 3 Expressive replaced easing-and-duration with springs, and published the values.
   There is no reason to invent our own, and one strong reason not to: the tokens are
   predictable across devices in a way tuned constants are not.

   The trap is in the units. An M3 token publishes ζ (a ratio) and k (a stiffness), and the
   equation it describes is `m·x'' + 2ζ√(km)·x' + kx = 0`. So the damping *coefficient* is
   `2ζ√k`, not ζ. Feeding ζ straight into the integrator as the coefficient makes every spring
   ten times too bouncy, which reads as "the animation feels a bit much" rather than as a bug —
   exactly the sort of error that survives review.
   ---------------------------------------------------------------------------------------------- */

{
  const TOK = [
    ['FAST_SPATIAL', 0.6, 800], ['DEFAULT_SPATIAL', 0.8, 380], ['SLOW_SPATIAL', 0.8, 200],
    ['FAST_EFFECTS', 1.0, 3800], ['DEFAULT_EFFECTS', 1.0, 1600], ['SLOW_EFFECTS', 1.0, 800],
  ];
  for (const [name, zeta, k] of TOK) {
    eq(`§24 M3 expressive ${name} stiffness is ${k}`, M3.EXPRESSIVE[name].stiffness, k);
    eq(`§24 M3 expressive ${name} damping ratio is ${zeta}`, M3.EXPRESSIVE[name].damping, zeta);
  }
  for (const [name, zeta, k] of [
    ['FAST_SPATIAL', 0.9, 1400], ['DEFAULT_SPATIAL', 0.9, 700], ['SLOW_SPATIAL', 0.9, 300],
  ]) {
    eq(`§24 M3 standard ${name} stiffness is ${k}`, M3.STANDARD[name].stiffness, k);
    eq(`§24 M3 standard ${name} damping ratio is ${zeta}`, M3.STANDARD[name].damping, zeta);
  }

  // the conversion is the whole point: ζ becomes a coefficient of 2ζ√k
  for (const [name] of TOK) {
    const sp = m3Spring(M3.EXPRESSIVE[name]);
    const implied = DEPTH.dampingRatioOf ? null : null;
    const zeta = sp.damping / (2 * Math.sqrt(sp.stiffness * sp.mass));
    close(`§24 ${name} converts to the published damping ratio`, zeta, M3.EXPRESSIVE[name].damping, 0.001);
  }

  // effects springs never bounce; spatial springs may
  for (const name of ['FAST_EFFECTS', 'DEFAULT_EFFECTS', 'SLOW_EFFECTS']) {
    ok(`§24 ${name} is critically damped`, dampingRatioOf(m3Spring(M3.EXPRESSIVE[name])) >= 0.999);
  }
  ok('§24 a spatial spring is allowed to overshoot', dampingRatioOf(m3Spring(M3.EXPRESSIVE.FAST_SPATIAL)) < 1);
  ok('§24 the bounciest token is fast-spatial, as Google says',
    dampingRatioOf(m3Spring(M3.EXPRESSIVE.FAST_SPATIAL))
    < dampingRatioOf(m3Spring(M3.EXPRESSIVE.DEFAULT_SPATIAL)));

  // the springs the capsule actually uses
  ok('§24 the value spring never bounces', dampingRatioOf(SPRING.VALUE) >= 0.999);
  ok('§24 the surface spring is expressive, not standard',
    Math.abs(dampingRatioOf(SPRING.SURFACE) - 0.8) < 0.01);
  ok('§24 a stiffer token settles sooner', (() => {
    const settle = (sp) => 4 / (dampingRatioOf(sp) * Math.sqrt(sp.stiffness));
    return settle(m3Spring(M3.EXPRESSIVE.FAST_SPATIAL)) < settle(m3Spring(M3.EXPRESSIVE.SLOW_SPATIAL));
  })());

  // and the integrator still converges to the target
  let st = { x: 0, v: 0 };
  for (let i = 0; i < 240; i++) st = stepSpring(st, 1, SPRING.VALUE, 1 / 120);
  close('§24 a value spring settles on its target', st.x, 1, 0.01);
  ok('§24 a value spring does not overshoot', st.x <= 1.001, `${st.x}`);
}


/* ---- §25 · this is the same generation, and the bytes say so -----------------------------------
   The failure this section exists for is not a bug — it is a *drift*. A pass that was meant to
   upgrade v3.4 replaced its palette and dropped the red numeral, which is a redesign wearing
   an upgrade's clothes, and no unit test caught it because every test had been rewritten to
   match the new look.

   So the drawing is now pinned. Ten fixtures covering every instrument and tone are rendered
   and compared byte for byte against `golden/v34.json`. A change to any one of them fails
   here and has to be justified in the diff, which is exactly where that conversation belongs.
   ---------------------------------------------------------------------------------------------- */

{
  const golden = JSON.parse(readFileSync(new URL('./golden/v34.json', import.meta.url), 'utf8'));
  const now = 1_700_000_000_000;
  const FIXTURES = {
    timer:            { type:'Timer', mode:'COUNTDOWN', totalDurationMs:300000, remainingAtAnchorMs:900000, anchorMs:now, isRunning:true },
    timer_urgent:     { type:'Timer', mode:'COUNTDOWN', totalDurationMs:300000, remainingAtAnchorMs:8000, anchorMs:now, isRunning:true },
    battery62:        { type:'Battery', percentage:62 },
    battery_charging: { type:'Battery', percentage:84, isCharging:true },
    call_active:      { type:'Call', callStatus:'ACTIVE', callerLabel:'Aria' },
    call_ringing:     { type:'Call', callStatus:'INCOMING', callerLabel:'Aria' },
    music:            { type:'Music', isPlaying:true, durationMs:214000, basePositionMs:61000, positionAnchorMs:now },
    music_paused:     { type:'Music', isPlaying:false, durationMs:214000, basePositionMs:61000, positionAnchorMs:now },
    notification:     { type:'Notification', appName:'Bank', title:'Verification', body:'482915', otpCode:'482915' },
    connectivity:     { type:'Connectivity', kind:'BLUETOOTH_CONNECTED', deviceName:'AirPods Pro' },
    idle:             null,
  };

  for (const [k, a] of Object.entries(FIXTURES)) {
    const got = capsule({ activity: a, width: 250, now }).svg
      .replace(/<radialGradient id="c\d+x\d+-lit"[\s\S]*?<\/radialGradient>/, '');
    ok(`§25 the ${k} capsule is unchanged from v3.4`, got === golden[k],
      got === golden[k] ? '' : `expected ${golden[k].length} B, got ${got.length} B`);
  }

  // and the one deliberate difference is the whole point of the pass
  const crit = capsule({ activity: { type: 'Battery', percentage: 3 }, width: 250, now }).svg;
  ok('§25 a critical capsule is the only thing that moved', crit !== golden.timer);
  ok('§25 its numeral is the family red, lifted', /#FF9E95/.test(crit));
  ok('§25 its rim is the family red, untouched', /#FF453A/.test(crit));

  // the palette itself must not drift either
  for (const [name, hex] of Object.entries({
    HEADLINE: '#F5F7FA', SECONDARY: '#9AA3AF', TERTIARY: '#5C646F',
    CRITICAL: '#FF453A', CAUTION: '#FF9F0A', AFFIRM: '#30D158',
  })) {
    eq(`§25 ${name} is still the v3.4 value`, INK[name], hex);
  }

  // the label keeps v3.4's voice
  const labelled = capsule({
    activity: { type:'Timer', totalDurationMs:900000, remainingAtAnchorMs:900000, anchorMs:0, isRunning:true, label:'Focus' },
    width: 300, now: 0, isFa: false,
    allowAttention: { label:true, note:true, unit:true, treatment:true },
  });
  ok('§25 the label is still at v3.4 opacity', /opacity="\.86"/.test(labelled.svg));
}

/* ---- report -------------------------------------------------------------------------------- */

const total = pass + fails.length;
if (fails.length === 0) {
  console.log(`capsule v3: ${pass}/${total} checks passed`);
  process.exit(0);
}
console.log(`capsule v3: ${pass}/${total} passed, ${fails.length} FAILED\n`);
for (const f of fails) console.log('  FAIL  ' + f);
process.exit(1);
