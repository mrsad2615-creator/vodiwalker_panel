/* ==========================================================================================
   DYNOVA · capsule skin — a machined metal instrument
   ------------------------------------------------------------------------------------------
   v2.0.0

   The whole family is one material. There is no activity colour anywhere in this file:
   identity is carried by the MARK (a dial, a fader, a cell rail, a badge, a deck) and by
   luminance. The shell is a bezel lit from the top-leading edge only.

   Layout law
   ----------
   Two lanes, one either side of the camera, each with BOTH edges pinned in pixels derived
   from G. Nothing inside a capsule is ever positioned by a guessed offset, and nothing may
   cross the sensor. That is the rule that the previous version broke: it drew a black rect
   over its own content at z 40 instead of keeping the content out of the hole.

   Motion law
   ----------
   The only animated things are real readings: a running timer's arc and hand, and a playing
   track's playhead. Everything else is painted on change and then left still. The frame loop
   stops itself when neither is on screen.

   Geometry comes from the live store:
     compactWidthDp (204) · compactHeightDp (44) · centerGapDp (32)
   v2.1.0 — geometry reads layout pixels (clientWidth), not the scaled rect; the shell's
   morph now repaints on resize; one massH() decides every instrument's mark height.
   ========================================================================================== */

const DYNOVA_CAPSULE_VERSION = '2.1.0';

/* ------------------------------------------------------------------------------------------
   Metal. Four themes, zero hues: every value is neutral (R≈G≈B within 8/255).
   ------------------------------------------------------------------------------------------ */
const METAL = {
  NOIR_GLASS: {
    name: 'گرافیت',
    crown: '#2B3037', body: '#171A1F', floor: '#0B0D10',
    plug: ['#5E6875', '#9DA9B6', '#CBD5DF', '#E3EBF2'],
    ink: '#F7FAFC', dim: '#93A0AE', faint: '#5F6B79',
    hair: 'rgba(255,255,255,.10)', well: 'rgba(0,0,0,.62)',
  },
  OBSIDIAN_CHROME: {
    name: 'کروم سیاه',
    crown: '#34393F', body: '#1B1E22', floor: '#0D0F11',
    plug: ['#6B747E', '#ACB6C0', '#D6DDE4', '#EDF1F5'],
    ink: '#FBFCFD', dim: '#A2ADB8', faint: '#6B7480',
    hair: 'rgba(255,255,255,.13)', well: 'rgba(0,0,0,.68)',
  },
  PRISMATIC_MONO: {
    name: 'مونو',
    crown: '#26282B', body: '#151718', floor: '#0A0B0C',
    plug: ['#565A5E', '#949A9F', '#C4C8CC', '#DEE1E4'],
    ink: '#F2F4F5', dim: '#8C9296', faint: '#5A5F63',
    hair: 'rgba(255,255,255,.09)', well: 'rgba(0,0,0,.58)',
  },
  CRYSTAL_WHITE: {
    name: 'آلومینیوم',
    crown: '#F4F6F8', body: '#D9DEE4', floor: '#B4BBC4',
    plug: ['#3D444C', '#5A636D', '#8B949F', '#B7BFC8'],
    ink: '#11151A', dim: '#4A535C', faint: '#79828C',
    hair: 'rgba(0,0,0,.12)', well: 'rgba(0,0,0,.16)',
  },
};

const THEME_IDS = ['NOIR_GLASS', 'OBSIDIAN_CHROME', 'PRISMATIC_MONO', 'CRYSTAL_WHITE'];

/* The six instruments. The ids are kept from v1 so the picker, localStorage and the
   verification scripts keep addressing the same slots; the meaning is now the instrument,
   not a colourway. */
const VARIANT_META = [
  { id: 'GALAXY', fa: 'موسیقی', desc: 'عرشهٔ پخش · جلد، ریل پیشرفت، زمان' },
  { id: 'RING',   fa: 'تایمر', desc: 'صفحهٔ مدرج با ۶۰ تیک و عقربه' },
  { id: 'WAVE',   fa: 'سطح',   desc: 'کانال اسلایدر با ناب ماشین‌کاری' },
  { id: 'GLASS',  fa: 'شارژ',  desc: 'ریل سلول با سطح مایع' },
  { id: 'PULSE',  fa: 'اعلان', desc: 'نشان فلزی با شمارنده' },
  { id: 'IDLE',   fa: 'ساعت',  desc: 'چشمک فلزی و زمان واقعی' },
];

/** Which instrument a given activity gets by default. */
const ACTIVITY_VARIANT = {
  MUSIC: 'GALAXY',
  TIMER: 'RING',
  STOPWATCH: 'RING',
  BATTERY: 'GLASS',
  CONNECTIVITY: 'GLASS',
  CALL: 'PULSE',
  NOTIFICATION: 'PULSE',
  VOLUME: 'WAVE',
  DND: 'IDLE',
  RINGER: 'IDLE',
  FLASHLIGHT: 'IDLE',
  QUICK_ACTIONS: 'IDLE',
  IDLE: 'IDLE',
};

const RENDERERS = {
  GALAXY: vMusic,
  RING: vDial,
  WAVE: vFader,
  GLASS: vCells,
  PULSE: vBadge,
  IDLE: vClock,
};

const hexA = (hex, a) => {
  const h = String(hex || '#FFFFFF').replace('#', '');
  const n = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
  const r = parseInt(n.slice(0, 2), 16) || 0;
  const g = parseInt(n.slice(2, 4), 16) || 0;
  const b = parseInt(n.slice(4, 6), 16) || 0;
  return `rgba(${r},${g},${b},${Math.max(0, Math.min(1, a)).toFixed(3)})`;
};

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/* Persian digits for a bare clock, matching the app's own convention. */
const FA_DIGITS = { 0: '۰', 1: '۱', 2: '۲', 3: '۳', 4: '۴', 5: '۵', 6: '۶', 7: '۷', 8: '۸', 9: '۹' };

/* ------------------------------------------------------------------------------------------
   Text measurement. No DOM: the capsule is repainted on state change and must not force a
   synchronous layout to decide whether a string fits.
   ------------------------------------------------------------------------------------------ */
function textWidth(str) {
  let u = 0;
  for (const ch of String(str ?? '')) {
    if (/[\u06F0-\u06F9]/.test(ch)) u += 0.60;
    else if (/[0-9]/.test(ch)) u += 0.58;
    else if (ch === ':' || ch === '.') u += 0.28;
    else if (ch === ' ') u += 0.28;
    else if (/[\u0600-\u06FF]/.test(ch)) u += 0.52;
    else if (/[A-Z]/.test(ch)) u += 0.66;
    else if (/[a-z]/.test(ch)) u += 0.54;
    else u += 0.55;
  }
  return u;
}

/**
 * Fit a string into a pixel budget. Shrinks first; only cuts when the minimum size is
 * already reached, and cuts by measurement at THAT size rather than by a nominal em guess.
 */
function fitSize(str, size, maxW, min = 8) {
  const text = String(str ?? '');
  if (!maxW || maxW <= 0) return { size, str: text };
  if (size * textWidth(text) <= maxW) return { size, str: text };

  const exact = maxW / textWidth(text);
  if (exact >= min) return { size: Math.floor(exact * 10) / 10, str: text };

  const budget = maxW / min;
  let lo = 1;
  for (let i = 1; i <= text.length; i++) {
    if (textWidth(text.slice(0, i)) <= budget * 0.94) lo = i; else break;
  }
  const hard = text.slice(0, lo);
  const soft = hard.replace(/[\s·\u060C،\-–—]+[^\s·\u060C،\-–—]*$/, '');
  const body = (soft.length >= Math.max(3, lo - 6) ? soft : hard).trimEnd();
  return { size: min, str: `${body}…` };
}

/* ------------------------------------------------------------------------------------------
   The two lanes. Every instrument places its mark in one and its reading in the other, and
   the pixel budgets are derived from the camera, never guessed.
   ------------------------------------------------------------------------------------------ */
const LANE_MARGIN = 5;      // how far content stays clear of the camera's edge
const LANE_INSET = 9;       // how far content stays clear of the shell's rim

/* The mark's visual height. Every instrument derives its size from this, so the badge
   and the dial carry the same weight in the same lane. Derived from H, capped by the lane
   and by the point where the shell's radius starts to crowd it. */
function massH(G, L) {
  const byH = Math.round(G.H * 0.60);
  const byRadius = Math.round(G.H - 2 * Math.max(5, G.R * 0.30));
  const byLane = Math.round(L.markW * 0.62);
  return Math.max(12, Math.min(byH, byRadius, 30, byLane));
}

function lanes(G) {
  const markL = LANE_INSET;
  const markR = Math.max(0, G.SENS_L - LANE_MARGIN);      // right edge of the mark lane
  const typeL = Math.min(G.W, G.SENS_R + LANE_MARGIN);    // left edge of the type lane
  const typeR = G.W - LANE_INSET;
  return {
    markL,
    markW: Math.max(0, markR - markL),
    typeL,
    typeW: Math.max(0, typeR - typeL),
  };
}

/** A lane is an absolutely positioned flex row with both edges pinned. */
function laneStyle(leftPx, widthPx, H) {
  return `position:absolute;left:${leftPx.toFixed(2)}px;width:${widthPx.toFixed(2)}px;
    top:0;height:${H}px;display:flex;align-items:center;overflow:hidden;min-width:0;`;
}

/** Text inside a lane: no positioning, the lane owns that. */
function S(str, o = {}) {
  const { size = 12, fill = '#fff', weight = 600, dir = 'ltr', maxW = 0,
          fam = 'Estedad', op = 1, ls = 0, min = 8, mb = 0 } = o;
  const fit = maxW ? fitSize(str, size, maxW, min) : { size, str };
  return `<span dir="${dir}" data-fs="${fit.size}" style="flex:0 1 auto;min-width:0;
    font-family:${fam},sans-serif;font-size:${fit.size}px;font-weight:${weight};
    color:${fill};opacity:${op};letter-spacing:${ls}px;line-height:1;white-space:nowrap;
    font-variant-numeric:tabular-nums;unicode-bidi:isolate;
    ${mb ? `margin-bottom:${mb}px;` : ''}">${esc(fit.str)}</span>`;
}

/* ==========================================================================================
   INSTRUMENTS
   ========================================================================================== */

/* ---------------------------------------------------------------- GLASS · cell rail
   A charge reading is a quantity, and a rail with a liquid surface is how you draw a
   quantity. Four cells, so a percentage lands on a visible partial fill: 84% of four is
   3.36, which is three full cells and one that is a third full with a 1px meniscus.
   With six cells the same number resolves to 5.04 — the fifth cell rounds to full and the
   surface is never drawn, so the rail becomes a count instead of a level. */
function vCells(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  const laneH = Math.max(11, Math.round(G.H * 0.39));
  const cellH = laneH;
  const cellW = Math.max(7, Math.round(cellH * 0.76));
  const gap = Math.max(2.5, Math.round(cellW * 0.26));
  const N = 4;

  const ratio = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.84));
  const fill = ratio * N;

  const valueW = Math.min(L.typeW, Math.max(26, 12 * textWidth(p.value) + 2));
  const labelW = Math.max(0, L.typeW - valueW - 6);

  let cells = '';
  for (let i = 0; i < N; i++) {
    const amount = Math.max(0, Math.min(1, fill - i));
    const topPct = ((1 - amount) * 100).toFixed(2);
    const r = Math.max(2, Math.round(cellW * 0.24));
    const plug = amount > 0 ? `
      <div style="position:absolute;left:0;right:0;bottom:0;top:${topPct}%;
        background:linear-gradient(180deg,${M.plug[0]} 0%,${M.plug[1]} 36%,
          ${M.plug[2]} 68%,${M.plug[3]} 100%);
        box-shadow:inset 0 -.5px 0 rgba(0,0,0,.30),inset .5px 0 0 rgba(255,255,255,.30);"></div>
      ${amount < 1 ? `<div data-metal-level style="position:absolute;left:0;right:0;top:${topPct}%;
        height:1px;background:${light ? '#0B0F18' : '#FFFFFF'};
        box-shadow:0 0 3px ${light ? 'rgba(0,0,0,.55)' : 'rgba(255,255,255,.85)'};"></div>` : ''}
      <div style="position:absolute;left:.5px;right:.5px;top:.5px;height:1px;
        background:linear-gradient(90deg,rgba(255,255,255,.18),rgba(255,255,255,.92) 30%,
          rgba(255,255,255,.80) 70%,rgba(255,255,255,.18));"></div>` : '';

    cells += `<div data-metal-cell="${amount.toFixed(3)}" style="position:relative;
      flex:0 0 auto;width:${cellW}px;height:${cellH}px;border-radius:${r}px;
      overflow:hidden;background:linear-gradient(180deg,${M.well},${hexA('#000000', light ? .22 : .34)});
      box-shadow:inset 0 1.2px 2px rgba(0,0,0,${light ? .30 : .80}),
        inset 0 -1px 0 ${M.hair};">${plug}</div>
      ${i < N - 1 ? `<div style="flex:0 0 auto;width:${gap}px;"></div>` : ''}`;
  }

  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)}">${cells}</div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;gap:6px;direction:rtl;">
      ${labelW > 8 ? S(p.label, { size: 9, fill: M.dim, weight: 550, dir: 'rtl', maxW: labelW, min: 7.5 }) : ''}
      ${S(p.value, { size: 12.5, fill: M.ink, weight: 650, dir: 'ltr', maxW: valueW })}
    </div>`;
}

/* ---------------------------------------------------------------- RING · dial
   The dial IS the timer, so there is no "TIMER" caption restating it. Sixty engraved
   graduations, every fifth longer; a recessed track; a metal arc for elapsed; one hand.
   Built as SVG so the ticks are true geometry instead of a repeating gradient that moirés
   at 26 px. */
function vDial(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  const size = Math.max(20, massH(G, L));
  const c = size / 2;
  const r = c - 0.8;
  const frac = Math.max(0.004, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.72));

  let ticks = '';
  for (let i = 0; i < 60; i++) {
    const major = i % 5 === 0;
    const len = major ? size * 0.11 : size * 0.055;
    const a = (i / 60) * Math.PI * 2 - Math.PI / 2;
    const x1 = c + Math.cos(a) * (r - len);
    const y1 = c + Math.sin(a) * (r - len);
    const x2 = c + Math.cos(a) * r;
    const y2 = c + Math.sin(a) * r;
    ticks += `<line x1="${x1.toFixed(2)}" y1="${y1.toFixed(2)}" x2="${x2.toFixed(2)}"
      y2="${y2.toFixed(2)}" stroke="${light ? 'rgba(17,21,26,' : 'rgba(255,255,255,'}${major ? '.58' : '.22'})"
      stroke-width="${major ? '1.1' : '.7'}" stroke-linecap="round"/>`;
  }

  const trackR = r - size * 0.20;
  const circ = 2 * Math.PI * trackR;
  const sw = Math.max(2.2, size * 0.095);
  const gradId = `dyn-grad-${p.theme}`;

  const valueW = Math.min(L.typeW, Math.max(38, 13 * textWidth(p.value) + 2));

  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)}">
      <svg width="${size}" height="${size}" viewBox="0 0 ${size} ${size}"
           style="flex:0 0 auto;overflow:visible;" aria-hidden="true">
        <defs>
          <linearGradient id="${gradId}" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stop-color="${M.plug[0]}"/>
            <stop offset="46%" stop-color="${light ? '#FFFFFF' : M.plug[3]}"/>
            <stop offset="100%" stop-color="${M.plug[1]}"/>
          </linearGradient>
        </defs>
        ${ticks}
        <circle cx="${c}" cy="${c}" r="${trackR}" fill="none"
          stroke="${light ? 'rgba(0,0,0,.26)' : 'rgba(0,0,0,.62)'}" stroke-width="${sw.toFixed(2)}"/>
        <circle data-metal-arc cx="${c}" cy="${c}" r="${trackR}" fill="none"
          stroke="url(#${gradId})" stroke-width="${sw.toFixed(2)}" stroke-linecap="round"
          stroke-dasharray="${(circ * frac).toFixed(2)} ${circ.toFixed(2)}"
          transform="rotate(-90 ${c} ${c})"/>
        <g data-metal-hand data-cx="${c}" data-cy="${c}"
           transform="rotate(${(frac * 360).toFixed(1)} ${c} ${c})">
          <line x1="${c}" y1="${c}" x2="${c}" y2="${(c - trackR + size * 0.06).toFixed(2)}"
            stroke="${light ? '#11151A' : '#FFFFFF'}" stroke-width="${Math.max(1.1, size * 0.033).toFixed(2)}"
            stroke-linecap="round"/>
        </g>
        <circle cx="${c}" cy="${c}" r="${Math.max(1.5, size * 0.052).toFixed(2)}"
          fill="${light ? '#F4F6F8' : '#0D0F13'}" stroke="${light ? 'rgba(17,21,26,.7)' : 'rgba(255,255,255,.72)'}"
          stroke-width="1"/>
      </svg>
    </div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;">
      ${S(p.value, { size: 12, fill: M.ink, weight: 650, dir: 'ltr', maxW: valueW })}
    </div>`;
}

/* ---------------------------------------------------------------- WAVE · fader
   A recessed channel with a knurled thumb and a graduation row above it. The ticks are
   inset by the thumb's radius so the assembly can never leave its lane. */
function vFader(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  const laneH = Math.max(11, Math.round(G.H * 0.39));
  const thumbH = Math.max(9, Math.round(laneH * 0.92));
  const thumbW = Math.max(4, Math.round(thumbH * 0.40));
  const inset = Math.round(thumbH * 0.21);
  const w = Math.max(20, L.markW);
  const span = Math.max(4, w - inset * 2);

  const ratio = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.62));
  const x = inset + span * ratio;

  let ticks = '';
  for (let i = 0; i <= 10; i++) {
    const major = i % 5 === 0;
    const tx = inset + (span * i) / 10;
    ticks += `<div style="position:absolute;left:${tx.toFixed(1)}px;top:${(laneH / 2 - (major ? 7 : 5.5)).toFixed(1)}px;
      width:1px;height:${major ? 5 : 3}px;background:${light ? 'rgba(17,21,26,' : 'rgba(255,255,255,'}${major ? '.40' : '.22'})"></div>`;
  }

  const valueW = Math.min(L.typeW, Math.max(28, 13 * textWidth(p.value) + 2));

  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)}">
      <div style="position:relative;flex:1 1 auto;min-width:0;height:${laneH}px;">
        <div style="position:absolute;left:${inset}px;right:${inset}px;top:50%;
          transform:translateY(-50%);height:3.5px;border-radius:2px;
          background:linear-gradient(180deg,${light ? 'rgba(0,0,0,.20)' : 'rgba(0,0,0,.85)'},
            ${light ? 'rgba(0,0,0,.10)' : 'rgba(0,0,0,.45)'});
          box-shadow:inset 0 .5px 1.5px ${light ? 'rgba(0,0,0,.35)' : 'rgba(0,0,0,.90)'},
            0 .5px 0 ${light ? 'rgba(255,255,255,.55)' : 'rgba(255,255,255,.08)'};"></div>
        <div style="position:absolute;left:${inset}px;top:50%;transform:translateY(-50%);
          width:${(span * ratio).toFixed(1)}px;height:3.5px;border-radius:2px;
          background:linear-gradient(90deg,${M.plug[1]},${M.plug[3]});"></div>
        ${ticks}
        <div data-metal-thumb style="position:absolute;left:${x.toFixed(1)}px;top:50%;
          transform:translate(-50%,-50%);width:${thumbW}px;height:${thumbH}px;
          border-radius:999px;
          background:linear-gradient(180deg,${M.plug[3]},${M.plug[1]} 46%,${M.plug[0]});
          box-shadow:0 .5px 2px rgba(0,0,0,${light ? '.30' : '.75'}),
            inset 0 .5px 0 rgba(255,255,255,.95);"></div>
      </div>
    </div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;">
      ${S(p.value, { size: 12.5, fill: M.ink, weight: 650, dir: 'ltr', maxW: valueW })}
    </div>`;
}

/* ---------------------------------------------------------------- GALAXY · music deck
   Album mark, a real progress rail, remaining time. The rail is cut into two segments that
   stop either side of the camera, so nothing is painted under it. The playhead rides the
   very tip of the lit run. */
function vMusic(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  const laneH = Math.max(11, Math.round(G.H * 0.39));
  const cover = Math.max(11, Math.min(laneH + 1, 18));
  const gap = 7;
  const railW = Math.max(12, L.markW - cover - gap);
  const railY = laneH / 2 + 3.2;

  const shown = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.34));
  const remaining = p.remaining || p.value;

  const valueW = Math.min(L.typeW, Math.max(34, 12 * textWidth(remaining) + 2));

  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)};gap:${gap}px;">
      <div style="position:relative;flex:0 0 auto;width:${cover}px;height:${cover}px;
        border-radius:4px;
        background:linear-gradient(145deg,${M.plug[1]},${M.body} 72%);
        box-shadow:inset 0 .7px 0 ${light ? 'rgba(255,255,255,.55)' : 'rgba(255,255,255,.85)'},
          0 1px 2px rgba(0,0,0,${light ? '.22' : '.65'});">
        <div style="position:absolute;left:50%;top:50%;width:46%;height:46%;
          transform:translate(-50%,-50%);border-radius:50%;
          background:radial-gradient(circle at 40% 34%,${M.plug[3]},${M.plug[1]} 58%,${M.body});
          box-shadow:inset 0 -.4px 0 rgba(0,0,0,.5);"></div>
      </div>
      <div style="position:relative;flex:1 1 auto;min-width:0;height:${laneH}px;">
        <div style="position:absolute;left:0;right:0;top:${railY.toFixed(1)}px;height:2.2px;
          border-radius:1.1px;background:${light ? 'rgba(17,21,26,.16)' : 'rgba(255,255,255,.15)'};"></div>
        <div data-metal-playhead style="position:absolute;left:0;top:${railY.toFixed(1)}px;
          width:${(railW * shown).toFixed(1)}px;height:2.2px;border-radius:1.1px;
          background:linear-gradient(90deg,${M.plug[1]},${M.plug[3]});
          box-shadow:0 0 3px ${light ? 'rgba(0,0,0,.18)' : 'rgba(255,255,255,.35)'};"></div>
        <div data-metal-knob style="position:absolute;left:${(railW * shown - 2.2).toFixed(1)}px;
          top:${(railY - 1.3).toFixed(1)}px;width:4.8px;height:4.8px;border-radius:50%;
          background:${light ? '#11151A' : '#FFFFFF'};
          box-shadow:0 0 3px ${light ? 'rgba(0,0,0,.35)' : 'rgba(255,255,255,.75)'};"></div>
      </div>
    </div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;">
      ${S(remaining, { size: 11.5, fill: M.dim, weight: 600, dir: 'ltr', maxW: valueW })}
    </div>`;
}

/* ---------------------------------------------------------------- PULSE · badge
   The badge carries the count; the type lane carries the sender. Neither restates the
   other — that is the whole point of rule 04 on a notification. */
function vBadge(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  // A count is not a quantity, so it does not get a rail — it gets one machined well
  // carrying the numeral. Two pips side by side read as a pause glyph, which is a lie; a
  // single numeral in a recess reads as a counter, which is the truth.
  const box = massH(G, L);
  const count = String(p.value ?? '').trim() || '1';
  const num = fitSize(count, box * 0.62, box * 0.86, 7);
  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)}justify-content:flex-start;">
      <div style="flex:0 0 auto;height:${box}px;min-width:${box}px;padding:0 ${Math.round(box * 0.20)}px;
        display:flex;align-items:center;justify-content:center;box-sizing:border-box;
        border-radius:${Math.round(box * 0.30)}px;
        background:linear-gradient(180deg,${M.well},${hexA('#000000', light ? .22 : .34)});
        box-shadow:inset 0 1.2px 2px rgba(0,0,0,${light ? .30 : .80}),
          inset 0 -1px 0 ${M.hair};">
        <span dir="ltr" style="font-family:Estedad,sans-serif;font-weight:700;
          font-size:${num.size.toFixed(1)}px;line-height:1;color:${M.ink};
          font-variant-numeric:tabular-nums;letter-spacing:-.2px;">${esc(num.str)}</span>
      </div>
    </div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;">
      ${S(p.label, { size: 9.5, fill: M.dim, weight: 600, dir: 'rtl', maxW: L.typeW, min: 7.5 })}
    </div>`;
}

/* ---------------------------------------------------------------- IDLE · clock
   Idle has no quantity, so it invents none: one quiet indicator and the real time. */
function vClock(G, p) {
  const L = lanes(G);
  const M = METAL[p.theme] || METAL.NOIR_GLASS;
  const light = p.theme === 'CRYSTAL_WHITE';

  const laneH = Math.max(11, Math.round(G.H * 0.39));
  const dot = Math.max(7, Math.round(laneH * 0.56));

  // Estedad's tabular figures already carry their own sidebearings; a letter-spacing on top
  // of them opened a gap between the last two digits that read as a typed space.
  const valueW = Math.min(L.typeW, Math.max(38, 13 * textWidth(p.clock) + 2));

  return `
    <div style="${laneStyle(L.markL, L.markW, G.H)}justify-content:center;">
      <div style="flex:0 0 auto;width:${dot}px;height:${dot}px;border-radius:50%;
        background:#0B0D11;
        box-shadow:inset 0 1px 1.4px ${light ? 'rgba(0,0,0,.35)' : 'rgba(0,0,0,.90)'},
          inset 0 -.5px 0 ${light ? 'rgba(255,255,255,.60)' : 'rgba(255,255,255,.12)'};"></div>
    </div>
    <div style="${laneStyle(L.typeL, L.typeW, G.H)}justify-content:flex-end;">
      ${S(p.clock || '--:--', { size: 12, fill: M.ink, weight: 650, dir: 'ltr', maxW: valueW })}
    </div>`;
}

/* ==========================================================================================
   PAYLOAD — the app's live state, read once per paint
   ========================================================================================== */
function readPayload(act, cat, secondary, pres) {
  const type = act?.type || cat || 'IDLE';
  const isFa = (() => { try { return (window.__dynovaStore?.settings?.language || 'PERSIAN') === 'PERSIAN'; }
                        catch { return true; } })();
  const pad2 = (n) => String(n).padStart(2, '0');
  const mmss = (ms) => {
    const t = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
    return `${pad2(Math.floor(t / 60))}:${pad2(t % 60)}`;
  };
  const out = { type, label: '', value: '', progress: null, remaining: '' };

  try {
    if (type === 'Music') {
      out.label = act?.title || (isFa ? 'موسیقی' : 'Music');
      const dur = Number(act?.durationMs) || 0;
      const base = Number(act?.basePositionMs) || 0;
      const anchor = Number(act?.positionAnchorMs) ?? performance.now();
      const pos = Math.max(0, Math.min(dur || 1e12,
        act?.isPlaying ? base + (performance.now() - anchor) : base));
      out.value = mmss(pos);
      if (dur > 0) out.progress = Math.max(0, Math.min(1, pos / dur));
      out.remaining = dur > 0 ? mmss(Math.max(0, dur - pos)) : '';
      out.playing = !!act?.isPlaying;

    } else if (type === 'Timer' || type === 'Stopwatch') {
      out.label = act?.label || (isFa ? 'تایمر' : 'Timer');
      const total = Number(act?.totalDurationMs) || 0;
      let ms;
      if (act?.mode === 'COUNTDOWN') {
        ms = act?.isFinished ? 0
           : act?.isRunning ? Math.max(0, (Number(act?.remainingAtAnchorMs) || 0) - (performance.now() - (Number(act?.anchorMs) || 0)))
           : Math.max(0, Number(act?.remainingAtAnchorMs) || 0);
      } else {
        ms = (Number(act?.remainingAtAnchorMs) || 0) +
             (act?.isRunning ? Math.max(0, performance.now() - (Number(act?.anchorMs) || 0)) : 0);
      }
      out.value = mmss(ms);
      if (total > 0) out.progress = Math.max(0, Math.min(1, act?.mode === 'COUNTDOWN' ? 1 - ms / total : ms / total));
      out.running = !!act?.isRunning && !act?.isFinished;

    } else if (type === 'Battery') {
      const pct = Number(act?.percentage) || 0;
      out.label = act?.isCharging ? (isFa ? 'شارژ' : 'Charging') : (isFa ? 'باتری' : 'Battery');
      out.value = `${pct}%`;
      out.progress = Math.max(0, Math.min(1, pct / 100));

    } else if (type === 'Volume' || type === 'VOLUME') {
      const pct = Number(act?.percentage ?? act?.level ?? 62);
      out.label = isFa ? 'صدا' : 'Volume';
      out.value = `${Math.round(Number.isFinite(pct) ? pct : 62)}%`;
      out.progress = Math.max(0, Math.min(1, (Number.isFinite(pct) ? pct : 62) / 100));

    } else if (type === 'Call') {
      out.label = act?.contactName || (isFa ? 'تماس' : 'Call');
      const start = Number(act?.callStartedAtMs);
      const ms = act?.callStatus === 'ACTIVE' && Number.isFinite(start) ? performance.now() - start : 0;
      out.value = '1';
      out.sub = mmss(ms);

    } else if (type === 'Notification') {
      out.label = act?.appName || (isFa ? 'اعلان' : 'Alert');
      const n = Number(act?.totalNotificationCount ?? pres?.totalNotificationCount);
      out.value = Number.isFinite(n) && n > 0 ? String(n) : '1';

    } else if (type === 'Connectivity') {
      const pct = act?.batteryPercent;
      out.label = act?.deviceName || (isFa ? 'اتصال' : 'Link');
      out.value = pct != null ? `${Number(pct)}%` : (isFa ? 'روشن' : 'ON');
      if (pct != null) out.progress = Math.max(0, Math.min(1, Number(pct) / 100));

    } else {
      out.label = isFa ? 'آماده' : 'Ready';
      out.value = '';
    }
  } catch { /* keep whatever was filled in */ }
  return out;
}

/* ==========================================================================================
   THE SKIN
   ========================================================================================== */
class DynovaCapsuleSkin {
  constructor(store) {
    this.store = store;
    this.variant = null;
    this.mounted = 0;
    this._observed = new WeakSet();
    this._mo = [];
    this._raf = 0;
    this._tick = this._tick.bind(this);
    // every field must exist before the first paint: _start() schedules a frame immediately
    // and the tick writes back to _raf on the way out.
    this._start();
  }

  /* ---------------------------------------------------------------- geometry */
  _geom(slotEl) {
    const isl = this.store.islandSettings || {};
    // The declared dp is the intent; the element is the truth only once it has settled.
    // getBoundingClientRect() is the *scaled* width (the device frame is drawn below 1:1),
    // so measuring with it budgets every lane against a stage ~11% too small.  clientWidth
    // is layout pixels, which is the space lane styles are written in.
    let W = Math.round(Number(isl.compactWidthDp) || 204);
    if (slotEl) {
      const m = slotEl.clientWidth;
      // A measured slot is always the better truth: IDLE is 109 px while the island
      // declares 228, so any tolerance test mistakes a real narrow state for a moving
      // frame.  Mid-morph measurements are harmless — the ResizeObserver repaints on the
      // last size change, which is the settled width.
      if (m > 40) W = Math.round(m);
    }
    const H = Math.round(Number(isl.compactHeightDp) || 44);
    const R = H / 2;
    const GAP = Math.min(Math.max(Math.round(Number(isl.centerGapDp) || 32), 24),
                         Math.max(24, W - 56));
    const SENS_L = (W - GAP) / 2;
    const SENS_R = SENS_L + GAP;
    const PAD = 8;
    const ART = Math.min(Math.max(H - 12, 20), 30);
    const WING_L = Math.max(0, SENS_L - PAD);
    const WING_R = Math.max(0, (W - PAD) - SENS_R);
    return { W, H, R, GAP, SENS_L, SENS_R, PAD, ART, WING_L, WING_R };
  }

  _pres() {
    try { return this.store.computePresentation?.() || this.store.presentation || null; }
    catch { return null; }
  }

  _activity() {
    try { return this._pres()?.primaryActivity || this.store.presentation?.primaryActivity || null; }
    catch { return null; }
  }

  _currentCategory() {
    const act = this._activity();
    if (act?.type) return String(act.type).toUpperCase();
    try { return String(this._pres()?.category || this.store.presentation?.category || 'IDLE').toUpperCase(); }
    catch { return 'IDLE'; }
  }

  _secondary() {
    try { return this._pres()?.secondaryActivity || this.store.presentation?.secondaryActivity || null; }
    catch { return null; }
  }

  _theme() {
    try {
      const st = this.store.settings || {};
      const t = st.titanium || {};
      const m = (t.enabled && t.themeMode) ? t.themeMode : (st.themeMode || 'NOIR_GLASS');
      return METAL[m] ? m : 'NOIR_GLASS';
    } catch { return 'NOIR_GLASS'; }
  }

  _variantFor(cat) {
    if (this.variant) return this.variant;
    return ACTIVITY_VARIANT[cat] || 'WAVE';
  }

  /* ---------------------------------------------------------------- shell */
  _build(cat, act, G) {
    const variant = this._variantFor(cat);
    const theme = this._theme();
    const M = METAL[theme] || METAL.NOIR_GLASS;
    const light = theme === 'CRYSTAL_WHITE';

    const payload = readPayload(act, cat, this._secondary(), this._pres());
    payload.theme = theme;
    payload.clock = this._clockText();
    payload.ink = { hi: M.ink, mid: M.dim, low: M.faint };

    const body = (RENDERERS[variant] || vCells)(G, payload);

    /* One light source, top-leading edge. A bright crown lip, a body that falls to a floor,
       a pooled shadow at the base, and a hairline of reflected light along the bottom to
       describe the cylinder. No second direction anywhere. */
    const sensW = Math.max(24, Math.round(G.GAP));
    const sensH = Math.max(24, G.H - 8);

    return `<div data-dynova-skin="${variant}" data-dynova-cat="${cat}" data-dynova-metal="1"
      style="position:relative;width:100%;height:100%;border-radius:${G.R}px;
      overflow:hidden;isolation:isolate;direction:ltr;
      background:linear-gradient(179deg,${M.crown} 0%,${M.body} 44%,${M.floor} 100%);
      box-shadow:inset 0 1px 0 ${light ? 'rgba(248,252,255,.95)' : 'rgba(248,252,255,.55)'},
        inset 0 -1px 0 ${light ? 'rgba(255,255,255,.35)' : 'rgba(255,255,255,.07)'},
        inset 0 0 0 .6px ${M.hair};">

      <div style="position:absolute;inset:0;border-radius:${G.R}px;pointer-events:none;
        background:
          radial-gradient(118% 200% at 20% -64%, ${light ? 'rgba(255,255,255,.55)' : 'rgba(226,236,246,.30)'}, transparent 58%),
          radial-gradient(88% 150% at 50% 132%, ${light ? 'rgba(0,0,0,.10)' : 'rgba(0,0,0,.58)'}, transparent 62%);"></div>

      ${body}

      <div data-dynova-sensor style="position:absolute;left:${(G.SENS_L + (G.GAP - sensW) / 2).toFixed(2)}px;
        top:${((G.H - sensH) / 2).toFixed(2)}px;width:${sensW}px;height:${sensH}px;
        border-radius:999px;background:#05070A;pointer-events:none;z-index:30;
        box-shadow:inset 0 1.5px 2.5px rgba(0,0,0,.95),
          inset 0 -.5px 0 rgba(255,255,255,.10),
          0 1px 0 ${light ? 'rgba(255,255,255,.45)' : 'rgba(255,255,255,.10)'};"></div>
    </div>`;
  }

  /** Paint one slot. Returns true when it actually changed something. */
  _paint(slot, cat, act) {
    if (!slot) return false;
    const variant = this._variantFor(cat);
    const g = this._geom(slot);
    const pl = readPayload(act, cat, this._secondary(), this._pres());
    const sig = `${variant}|${cat}|${pl.value}|${pl.clock || ''}|${g.W}x${g.H}|${this._theme()}`;
    const skin = slot.firstElementChild;
    if (slot.dataset.dynovaSig === sig && skin?.dataset.dynovaSkin === variant) return false;
    slot.dataset.dynovaSig = sig;
    slot.innerHTML = this._build(cat, act, g);
    this.mounted++;
    return true;
  }

  /** Hook each shell's slot so the app's own writes get overridden immediately. */
  _spySlots() {
    const shells = [...document.querySelectorAll('[data-comp="DynovaIslandCapsule"]')];
    shells.forEach((capRoot) => {
      const shell = capRoot.querySelector('[data-testtag="dynova_morph_shell"]');
      const slot = shell?.children?.[2];
      if (!slot || this._observed.has(slot)) return;
      this._observed.add(slot);
      const mo = new MutationObserver(() => this._repaintAll());
      mo.observe(slot, { childList: true });
      this._mo.push(mo);
      // the shell morphs its width; a paint that lands mid-morph is stale the moment it
      // settles, and no childList mutation ever follows.  Watch the size itself.
      let lastW = 0, queued = 0;
      const ro = new ResizeObserver((entries) => {
        const w = Math.round(entries[0]?.contentRect?.width || 0);
        if (!w || w === lastW) return;
        lastW = w;
        // a morph fires once per frame; collapse them or every step rebuilds the shell
        if (queued) return;
        queued = requestAnimationFrame(() => { queued = 0; this._repaintAll(); });
      });
      try { ro.observe(slot); this._mo.push({ disconnect: () => ro.disconnect() }); } catch {}
    });
  }

  _clockText() {
    try {
      const d = new Date();
      const fa = (() => { try { return (this.store.settings?.language || 'PERSIAN') === 'PERSIAN'; }
                          catch { return true; } })();
      const hh = String(d.getHours()).padStart(2, '0');
      const mm = String(d.getMinutes()).padStart(2, '0');
      const text = `${hh}:${mm}`;
      if (!fa) return text;
      return text.split('').map((c) => FA_DIGITS[c] || c).join('');
    } catch { return '--:--'; }
  }

  _repaintAll() {
    const cat = this._currentCategory();
    const act = this._activity();
    this._spySlots();
    document.querySelectorAll('[data-testtag="dynova_morph_shell"]').forEach((shell) => {
      const slot = shell.children[2];
      if (slot) this._paint(slot, cat, act);
    });
  }

  /* ---------------------------------------------------------------- motion
     One loop, and it exists only for things that are actually moving: a running timer's arc
     and hand, and a playing track's playhead. When neither is on screen it stops itself
     instead of burning frames — the previous version ran a full-width shimmer over every
     capsule on an unrelated sine wave. */
  _needsFrames() {
    if (document.querySelector('[data-metal-arc]')) return true;
    if (document.querySelector('[data-metal-playhead]')) return true;
    return false;
  }

  _tick() {
    this._raf = 0;
    const act = this._activity();
    const pl = readPayload(act, 'IDLE', null, null);

    // timer: the arc and the hand are one reading, so they move together
    const arcs = document.querySelectorAll('[data-metal-arc]');
    if (arcs.length && (act?.type === 'Timer' || act?.type === 'Stopwatch') && pl.running) {
      const frac = Math.max(0.004, Math.min(1, Number.isFinite(pl.progress) ? pl.progress : 0.72));
      arcs.forEach((arc) => {
        const circ = 2 * Math.PI * Number(arc.getAttribute('r'));
        arc.setAttribute('stroke-dasharray', `${(circ * frac).toFixed(2)} ${circ.toFixed(2)}`);
        const hand = arc.parentNode?.querySelector('[data-metal-hand]');
        if (hand) {
          hand.setAttribute('transform',
            `rotate(${(frac * 360).toFixed(1)} ${hand.dataset.cx} ${hand.dataset.cy})`);
        }
      });
    }

    // music: the playhead is the real position inside the real duration
    const heads = document.querySelectorAll('[data-metal-playhead]');
    if (heads.length && act?.type === 'Music' && act?.isPlaying) {
      const dur = Number(act?.durationMs) || 0;
      const base = Number(act?.basePositionMs) || 0;
      const anchor = Number(act?.positionAnchorMs) ?? performance.now();
      const pos = Math.max(0, Math.min(dur || 1e12, base + (performance.now() - anchor)));
      const frac = dur > 0 ? Math.max(0, Math.min(1, pos / dur)) : 0;
      heads.forEach((head) => {
        const track = head.parentElement;
        const w = track ? track.getBoundingClientRect().width : 0;
        if (!w) return;
        head.style.width = `${(w * frac).toFixed(1)}px`;
        const knob = track.querySelector('[data-metal-knob]');
        if (knob) knob.style.left = `${(w * frac - 2.2).toFixed(1)}px`;
      });
    }

    if (this._needsFrames()) this._raf = requestAnimationFrame(this._tick);
  }

  _start() {
    const run = () => {
      this._repaintAll();
      if (!this._raf) this._raf = requestAnimationFrame(this._tick);
    };
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', run, { once: true });
    } else run();

    // repaint once per store change; no polling
    try {
      this.store.subscribe?.(() => requestAnimationFrame(() => {
        this._repaintAll();
        if (!this._raf) this._raf = requestAnimationFrame(this._tick);
      }));
    } catch {}

    // a short settle window: the shell can be laid out after the first frame, and geometry
    // comes from the slot's measured width, so a couple of late passes are worth the cost
    let n = 0;
    const settle = setInterval(() => { run(); if (++n > 8) clearInterval(settle); }, 180);
  }

  /* ---------------------------------------------------------------- API */
  setVariant(id) {
    if (id !== null && !RENDERERS[id]) return false;
    this.variant = id;
    document.querySelectorAll('[data-testtag="dynova_morph_shell"]').forEach((sh) => {
      const slot = sh.children[2];
      if (slot) slot.dataset.dynovaSig = '';
    });
    this._repaintAll();
    try { localStorage.setItem('dynova.capsule.variant', id || 'AUTO'); } catch {}
    return true;
  }

  setTheme(id) {
    if (id !== null && !METAL[id]) return false;
    try {
      const st = this.store.settings || {};
      if (st.titanium) st.titanium.themeMode = id || 'NOIR_GLASS';
      this.store.emit?.('settings');
    } catch {}
    this._repaintAll();
    return true;
  }

  info() {
    return {
      version: DYNOVA_CAPSULE_VERSION,
      variant: this.variant || 'AUTO',
      theme: this._theme(),
      mounted: this.mounted,
      geometry: this._geom([...document.querySelectorAll('[data-comp="DynovaIslandCapsule"]')]
        .map((c) => c.querySelector('[data-testtag="dynova_morph_shell"]')?.children?.[2])
        .find((el) => el && el.clientWidth > 40)),
      category: this._currentCategory(),
      variants: VARIANT_META.map((v) => v.id),
      themes: THEME_IDS,
    };
  }
}

const store = window.__dynovaStore;
if (store && !window.__dynovaCapsuleSkin) {
  const skin = new DynovaCapsuleSkin(store);
  try {
    const v = localStorage.getItem('dynova.capsule.variant');
    skin.variant = (v && v !== 'AUTO' && RENDERERS[v]) ? v : null;
  } catch {}
  window.__dynovaCapsuleSkin = skin;
}
