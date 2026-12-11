/* ==========================================================================================
   DYNOVA · capsule skin — five bespoke compact-capsule designs
   ------------------------------------------------------------------------------------------
   Hooks the island capsule at render time (per slot) instead of on a global store event, so the
   app's own renders can never win a race against the skin.

   Geometry comes from the live store:
     compactWidthDp (204) · compactHeightDp (36) · centerGapDp (32)
   ========================================================================================== */

const DYNOVA_CAPSULE_VERSION = '1.1.0';

const VARIANT_META = [
  { id: 'GALAXY', fa: 'کهکشان', desc: 'هالهٔ نور · نگین رخ‌دار · موج تمام‌قد' },
  { id: 'RING', fa: 'حلقه', desc: 'حلقه خودِ شکل اصلی، هم‌مرکز' },
  { id: 'WAVE', fa: 'موج', desc: 'سیگنال پیوسته زیر سنسور' },
  { id: 'GLASS', fa: 'شیشه', desc: 'شیشهٔ مایع · نور لبه · انکسار' },
  { id: 'PULSE', fa: 'نبض', desc: 'دو فعالیت در یک کپسول' },
  { id: 'IDLE', fa: 'بیکار', desc: 'نبض نفس‌کش · ساعت واقعی · جاروب لبه' },
];

/** Which design a given activity gets by default. Each activity has its own identity. */
const ACTIVITY_VARIANT = {
  MUSIC: 'GALAXY',          // richest: bloom + gem + full-width wave
  TIMER: 'RING',            // the arc IS the countdown
  STOPWATCH: 'RING',
  BATTERY: 'GLASS',         // material for a static reading
  CONNECTIVITY: 'GLASS',
  CALL: 'PULSE',            // two-way state
  NOTIFICATION: 'PULSE',
  QUICK_ACTIONS: 'WAVE',
  IDLE: 'IDLE',             // its own calm, complete surface
  VOLUME: 'WAVE',
  DND: 'WAVE',
  RINGER: 'WAVE',
  FLASHLIGHT: 'WAVE',
};

/** #RRGGBB + alpha -> rgba(). Every surface in this file is built from a hue plus one alpha,
    which keeps the material system honest: one colour, many lights. */
const hexA = (hex, a) => {
  const h = String(hex || '#FFFFFF').replace('#', '');
  const n = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
  const r = parseInt(n.slice(0, 2), 16) || 0;
  const g = parseInt(n.slice(2, 4), 16) || 0;
  const b = parseInt(n.slice(4, 6), 16) || 0;
  return `rgba(${r},${g},${b},${Math.max(0, Math.min(1, a)).toFixed(3)})`;
};

const PAL = {
  violet: '#A477FF', violetHi: '#C9AEFF', violetDeep: '#6D46D6',
  cyan: '#20CFFF', ice: '#61D8FF', emerald: '#20E878', amber: '#FFB82E',
  amberLt: '#FFD98A', rose: '#FF578D',
  hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3',
};

const trim = (s, n) => {
  const t = String(s ?? '').trim();
  if (t.length <= n) return t;
  // Keep the START of the string: it is the part the eye lands on first, in both
  // directions. Persian stores the ellipsis at the logical end, which renders on the
  // left because the run is RTL.
  const hard = t.slice(0, Math.max(1, n - 1));
  // Never cut mid-word when a separator sits close to the limit: "تست · تلگر…" reads
  // like a corrupted string, "تست · …" reads like a deliberate truncation.
  const soft = hard.replace(/[\s·\u060C،\-–—]+[^\s·\u060C،\-–—]*$/, '');
  const out = (soft.length >= Math.max(3, n - 5) ? soft : hard).trimEnd();
  return out + '…';
};

const esc = (s) => String(s).replace(/[&<>"']/g, (c) =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/**
 * Text metrics without a DOM. Persian/Arabic glyphs are narrower than Latin at the same
 * point size, digits are the widest common run, and the colon is hairline. These ratios
 * were fitted to Estedad/Inter at weight 600 by measuring rendered strings, so the result
 * is deterministic (no reflow, no re-measure, no layout thrash during the playhead tick).
 */
function textWidth(str) {
  const t = String(str || '');
  let u = 0;
  for (const ch of t) {
    if (/[\u06F0-\u06F9]/.test(ch)) u += 0.60;        // Persian digit
    else if (/[0-9]/.test(ch)) u += 0.58;               // Latin digit
    else if (ch === ':' || ch === '.') u += 0.28;
    else if (ch === ' ') u += 0.28;
    else if (/[\u0600-\u06FF]/.test(ch)) u += 0.52;     // Persian letter
    else if (/[A-Z]/.test(ch)) u += 0.66;
    else if (/[a-z]/.test(ch)) u += 0.54;
    else u += 0.55;
  }
  return u;
}

/**
 * Largest point size <= size that keeps `str` inside `maxW`, never below `min`.
 * When even the floor overflows the string is truncated, because a clipped number is a
 * lie and the capsule must never show a partial value.
 */
function fitSize(str, size, maxW, min = 9) {
  if (!maxW || maxW <= 0) return { size, str };
  const text = String(str ?? '');
  if (size * textWidth(text) <= maxW) return { size, str };

  // shrink first — a smaller word is always better than a broken one
  const exact = (maxW / textWidth(text));
  if (exact >= min) {
    return { size: Math.floor(exact * 10) / 10, str };
  }

  // still too wide at the floor: cut by measurement, against the pixels that are actually
  // left at THIS size. Estimating from a nominal 0.58em was what let "Midnight Horizon"
  // stay eleven characters long and run under the camera.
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

function T(x, y, str, o = {}) {
  const { size = 12, fill = PAL.hi, weight = 600, fam = 'Estedad', ls = 0, op = 1,
          dir = 'ltr', anchor = 'right', W = 204, z = 0, maxW = 0, min = 9 } = o;
  // anchor picks which edge of the text box pins at x.
  // centre must place the MIDPOINT of the text at x, so use translateX(-50%).
  // maxW is a hard budget: the capsule has a sensor hole in the middle and a wing that is
  // narrower than any designer guesses, so the type shrinks to fit instead of sliding under it.
  const fitted = maxW ? fitSize(str, size, maxW, min) : { size, str };
  const fs = fitted.size;
  let pin, shift;
  if (anchor === 'left') { pin = `left:${x}px`; shift = 'translateY(-50%)'; }
  else if (anchor === 'center') { pin = `left:${x}px`; shift = 'translate(-50%,-50%)'; }
  else { pin = `right:${W - x}px`; shift = 'translateY(-50%)'; }
  return `<div dir="${dir}" data-fs="${fs}" style="position:absolute;${pin};top:${y}px;transform:${shift};`
    + `font-family:${fam},sans-serif;font-size:${fs}px;font-weight:${weight};color:${fill};`
    + `opacity:${op};letter-spacing:${ls}px;white-space:nowrap;font-variant-numeric:tabular-nums;`
    + `line-height:1;unicode-bidi:isolate;${z ? `z-index:${z};` : ''}">${esc(fitted.str)}</div>`;
}

/**
 * Material per variant, per theme. The capsule must sit ON the theme, not fight it:
 *   NOIR_GLASS  #000000 base   -> capsules are near-black with a single coloured bloom
 *   OBSIDIAN    #080808 base   -> a touch of chrome, slightly lifted
 *   PRISMATIC   #080808 base   -> neutral graphite
 *   CRYSTAL     #F5F5F5 base   -> the only light material; text flips to ink
 */
/* Materials follow the specimen's four rules:
   01 one light source — every surface is lit from the top-leading edge
   02 hue is information — the body is deep neutral, the identity hue leaks from the top
   03 concentric — radius comes from the parent, never invented
   04 never restate — the surface carries no text, only light

   Each entry is [body-top, body-bottom, hue]. The hue is what the activity already means:
   violet music · emerald charge · amber timer · cyan volume · rose alert. */
const MATERIALS = {
  GALAXY: {
    NOIR_GLASS:     ['#12101C', '#08060F', '#A477FF'],
    OBSIDIAN_CHROME:['#171526', '#0B0913', '#B79BFF'],
    PRISMATIC_MONO: ['#131218', '#0A0910', '#C9C4E8'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#F2F0FB', '#7C5CFF'],
  },
  RING: {
    NOIR_GLASS:     ['#1A1408', '#0B0804', '#FFB82E'],
    OBSIDIAN_CHROME:['#211A0A', '#0F0C05', '#FFC85C'],
    PRISMATIC_MONO: ['#16130C', '#0C0A07', '#E8D9B0'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#FBF6EA', '#C98A00'],
  },
  WAVE: {
    NOIR_GLASS:     ['#08161C', '#040B0F', '#20CFFF'],
    OBSIDIAN_CHROME:['#0A1D26', '#050F13', '#61D8FF'],
    PRISMATIC_MONO: ['#0B1519', '#060C0F', '#B9E7F5'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#EEF8FC', '#0284A8'],
  },
  GLASS: {
    NOIR_GLASS:     ['#08190F', '#040C07', '#20E878'],
    OBSIDIAN_CHROME:['#0A2113', '#05110A', '#5CFFA0'],
    PRISMATIC_MONO: ['#0B1710', '#060D09', '#C4F0D2'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#EFFBF4', '#0A7A45'],
  },
  PULSE: {
    NOIR_GLASS:     ['#1B0A11', '#0C0407', '#FF578D'],
    OBSIDIAN_CHROME:['#220C15', '#100509', '#FF8FB2'],
    PRISMATIC_MONO: ['#170B10', '#0D0608', '#F2C6D4'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#FEF0F4', '#C01E58'],
  },
  IDLE: {
    NOIR_GLASS:     ['#0C1016', '#06080C', '#8FA3C8'],
    OBSIDIAN_CHROME:['#10161F', '#080B10', '#AEBDD9'],
    PRISMATIC_MONO: ['#0E1116', '#080A0D', '#D2D8E4'],
    CRYSTAL_WHITE:  ['#FFFFFF', '#F4F7FB', '#3A4F70'],
  },
};


/** Text colours follow the material, so a light capsule never gets white-on-white. */
function inkFor(theme) {
  if (theme === 'CRYSTAL_WHITE') {
    return { hi: '#080808', mid: '#303030', low: '#6B6B6B', dim: .12, rim: .7 };
  }
  return { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
}

/* ---------------------------------------------------------------- visuals */
function vGalaxy(G, p) {
  /* Music is a position inside a duration. The old art was a glowing orb plus bars that
     oscillated on a sine wave that had nothing to do with the track — decoration pretending
     to be data. Now: the album mark, the title, and a rail whose fill is the real playhead.
     Rule 04 — the number on the right is the remaining time, not a restatement. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const light = p.theme === 'CRYSTAL_WHITE';
  const { W, H, PAD, ART } = G;
  const cy = H / 2;
  const cx = PAD + ART / 2;

  const shown = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.34));
  const title = p.label || '';

  // the track rail sits under the title, from the album mark to the remaining-time column
  const railL = PAD + ART + 6;
  const railR = W - PAD - Math.max(30, String(p.remaining || p.value || '').length * 5.6 + 4);
  const railW = Math.max(18, railR - railL);
  const railY = cy + 6.5;
  // nothing may be drawn under the camera: the text budget stops at the sensor's near edge
  const titleMaxW = Math.max(20, Math.min(railR, G.SENS_L - 3) - railL);

  return `
    <div style="position:absolute;left:${(cx - ART / 2).toFixed(1)}px;top:${(cy - ART / 2).toFixed(1)}px;
      width:${ART}px;height:${ART}px;border-radius:${(ART * .30).toFixed(1)}px;
      overflow:hidden;
      background:
        radial-gradient(80% 80% at 30% 22%, ${hexA(PAL.violetHi, light ? .55 : .80)}, transparent 62%),
        linear-gradient(150deg, ${hexA(PAL.violet, .92)}, ${hexA(PAL.violetDeep, .96)});
      box-shadow:inset 0 .9px 0 ${hexA('#FFFFFF', light ? .9 : .34)},
                 inset 0 -2px 4px ${hexA('#000000', light ? .10 : .38)},
                 0 1px 3px ${hexA('#000000', .35)};">
      <div style="position:absolute;left:${(ART * .22).toFixed(1)}px;top:${(ART * .30).toFixed(1)}px;
        width:${(ART * .20).toFixed(1)}px;height:${(ART * .20).toFixed(1)}px;border-radius:50%;
        border:1.15px solid ${hexA('#FFFFFF', light ? .70 : .58)};"></div>
      <div style="position:absolute;left:0;right:0;bottom:${(ART * .26).toFixed(1)}px;height:1px;
        background:linear-gradient(90deg,${hexA('#FFFFFF', 0)},${hexA('#FFFFFF', .48)},${hexA('#FFFFFF', 0)});"></div>
    </div>
    ${T(railL, cy - 4.6, title, { size: 9.8, fill: ink.hi, weight: 600, dir: 'rtl', anchor: 'left', W, maxW: titleMaxW, min: 7 })}
    ${(() => {
      // The playhead rail must not run under the camera. Rather than fade it out (dishonest:
      // the data would look like it stopped), the rail is cut into two honest segments and
      // the fill is measured against the total visible length.
      const sensors = [[G.SENS_L, G.SENS_R]];
      const segs = [];
      let cursor = railL;
      sensors.forEach(([a, b]) => {
        if (b < railL || a > railR) return;
        if (a > cursor + 2) segs.push([cursor, Math.min(a, railR)]);
        cursor = Math.max(cursor, b);
      });
      if (cursor < railR - 2) segs.push([cursor, railR]);
      if (!segs.length) segs.push([railL, railR]);
      const total = segs.reduce((n, [a, b]) => n + (b - a), 0) || 1;
      const litPx = total * shown;
      let used = 0;
      return segs.map(([a, b]) => {
        const w = b - a;
        const fill = Math.max(0, Math.min(w, litPx - used));
        used += fill;
        return `<div style="position:absolute;left:${a.toFixed(1)}px;top:${railY.toFixed(1)}px;
          width:${w.toFixed(1)}px;height:2.2px;border-radius:1.1px;
          background:${hexA(light ? '#0B0F18' : '#FFFFFF', light ? .13 : .16)};"></div>`
          + (fill > 0.4 ? `<div style="position:absolute;left:${a.toFixed(1)}px;top:${railY.toFixed(1)}px;
          width:${fill.toFixed(1)}px;height:2.2px;border-radius:1.1px;
          background:linear-gradient(90deg,${hexA(PAL.violet, .72)},${PAL.violetHi});
          box-shadow:0 0 3px ${hexA(PAL.violet, .55)};"></div>` : '');
      }).join('') + (() => {
        // the knob rides the very tip of the lit run, so it lands on a segment edge, not the sensor
        let x = railL, left = litPx;
        for (const [a, b] of segs) {
          const w = b - a;
          if (left <= w) { x = a + left; break; }
          left -= w; x = b;
        }
        return `<div style="position:absolute;left:${(x - 1.6).toFixed(1)}px;
          top:${(railY - 1.5).toFixed(1)}px;width:5.2px;height:5.2px;border-radius:50%;
          background:${PAL.violetHi};box-shadow:0 0 4px ${hexA(PAL.violet, .85)};"></div>`;
      })();
    })()}
    ${T(W - PAD, cy, p.remaining || p.value, { size: 10.5, fill: ink.mid, weight: 500, dir: 'ltr', W, maxW: G.WING_R })}`;
}

function vRing(G, p) {
  /* Rule 04 — never restate. The old capsule said the same thing three times: an arc, a
     percentage inside it, and a plate holding the same seconds. Now the arc carries the
     countdown and the only number is the remaining time. One quantity, one place. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const light = p.theme === 'CRYSTAL_WHITE';
  const { W, H, PAD, ART, SENS_R } = G;
  const cy = H / 2;

  const RING = ART, cx = PAD + RING / 2;
  const r = RING / 2 - 2.1, circ = 2 * Math.PI * r;
  const shown = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.72));

  // the arc IS the countdown: a low, unlit rail plus the lit remaining sweep, no inner text
  const valTxt = String(p.value ?? '');
  const size = 11.5;
  const maxW = Math.min(G.WING_R - 2, W - SENS_R - PAD - 4);
  const fit = fitSize(valTxt, size, maxW, 8);

  return `
    <div style="position:absolute;left:${(cx - RING / 2 - 4).toFixed(1)}px;top:${(cy - RING / 2 - 2).toFixed(1)}px;
      width:${RING + 8}px;height:${RING + 4}px;border-radius:50%;
      background:radial-gradient(circle,${hexA(PAL.amber, light ? .16 : .30)},${hexA(PAL.amber, 0)} 70%);
      filter:blur(3px);"></div>
    <svg width="${RING}" height="${RING}" viewBox="0 0 ${RING} ${RING}"
         style="position:absolute;left:${(cx - RING / 2).toFixed(1)}px;top:${(cy - RING / 2).toFixed(1)}px;overflow:visible;">
      <circle cx="${RING / 2}" cy="${RING / 2}" r="${r}" fill="none"
              stroke="${hexA(light ? '#0B0F18' : '#FFFFFF', light ? .12 : .10)}" stroke-width="2.2"/>
      <circle data-ring-arc cx="${RING / 2}" cy="${RING / 2}" r="${r}" fill="none"
              stroke="${PAL.amber}" stroke-width="2.2" stroke-linecap="round"
              stroke-dasharray="${(circ * shown).toFixed(2)} ${circ.toFixed(2)}"
              transform="rotate(-90 ${RING / 2} ${RING / 2})"
              style="filter:drop-shadow(0 0 2.6px ${hexA(PAL.amber, .8)});"/>
      <g data-ring-hand data-cx="${RING / 2}" data-cy="${RING / 2}"
         transform="rotate(${(shown * 360).toFixed(1)} ${RING / 2} ${RING / 2})">
        <circle cx="${RING / 2}" cy="${RING / 2 - r}" r="1.9" fill="${PAL.amber}"
                style="filter:drop-shadow(0 0 3.2px ${hexA(PAL.amber, .95)});"/>
        <circle cx="${RING / 2}" cy="${RING / 2 - r}" r="3.6" fill="none"
                stroke="${hexA(PAL.amber, .34)}" stroke-width=".8"/>
      </g>
    </svg>
    ${T(W - PAD, cy, valTxt, {
      size: fit.size, fill: ink.hi, dir: 'ltr', W, maxW,
    })}`;
}

function vWave(G, p) {
  /* A level meter should read as one level, not as decoration. The specimen's Volume panel
     is a fader with a graduated scale: evenly spaced bars of one meaning, the lit ones on the
     left, a muted remainder on the right, and the number at the end of the run. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const light = p.theme === 'CRYSTAL_WHITE';
  const { W, H, PAD, SENS_L, SENS_R } = G;
  const cy = H / 2;

  const level = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.76));
  // The meter owns the whole left wing: it must run to the camera's edge, not stop short
  // of it, because a rail that ends in mid-air reads as a cropped graphic rather than a scale.
  const barW = 2.1, gap = 2.0;
  const trackL = PAD + 2;
  const trackR = SENS_L - 2.5;
  const avail = Math.max(24, trackR - trackL);
  const bars = Math.max(6, Math.floor(avail / (barW + gap)));
  const step = avail / bars;
  const lit = Math.round(level * bars);

  let marks = '';
  for (let i = 0; i < bars; i++) {
    const x = trackL + i * step;
    if (x + barW > trackR) break;
    const on = i < lit;
    // graduated: bars grow slightly toward the middle so the run reads as a scale, not a fence
    const t = Math.abs((i / (bars - 1)) - 0.5) * 2;
    const h = (on ? 13.5 : 10.5) - t * 4.5;
    const y = cy - h / 2;
    if (x + barW > SENS_L - 1.2 && x < SENS_R + 1.2) continue;

    marks += on
      ? `<div data-wavebar style="position:absolute;left:${x.toFixed(2)}px;top:${y.toFixed(2)}px;
          width:${barW}px;height:${h.toFixed(2)}px;border-radius:1.05px;
          background:${hexA(PAL.ice, .95)};
          box-shadow:0 0 2.6px ${hexA(PAL.cyan, .55)};"></div>`
      : `<div data-wavebar style="position:absolute;left:${x.toFixed(2)}px;top:${y.toFixed(2)}px;
          width:${barW}px;height:${h.toFixed(2)}px;border-radius:1.05px;
          background:${hexA(light ? '#0B0F18' : '#FFFFFF', light ? .12 : .15)};"></div>`;
  }

  return `
    ${marks}
    ${T(W - PAD, cy, p.value, { size: 11.5, fill: ink.hi, dir: 'ltr', W, maxW: G.WING_R - 2 })}`;
}

function vGlass(G, p) {
  /* Charging is a quantity, so the shape must be a quantity too: six cells that fill from
     the measured charge. No decorative arcs — the specimen's rule 04 is "never restate",
     and rule 02 is "hue is information", not ornament. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD } = G;
  const cy = H / 2;
  const light = p.theme === 'CRYSTAL_WHITE';

  const ratio = Math.max(0, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.84));
  const cells = 6;
  const filled = ratio * cells;

  // the cell rail sits under the value plate, inside the right wing only
  const railW = Math.min(G.WING_R - 34, 42);
  const railR = W - PAD - 6;
  const railL = railR - railW;
  const cellGap = 1.6;
  const cellW = (railW - cellGap * (cells - 1)) / cells;
  const railY = H - 7.5;

  const cell = (i) => {
    const lit = Math.max(0, Math.min(1, filled - i));
    if (lit <= 0) {
      return `<div style="position:absolute;left:${(railL + i * (cellW + cellGap)).toFixed(2)}px;
        top:${railY}px;width:${cellW.toFixed(2)}px;height:2.6px;border-radius:1.3px;
        background:${hexA(light ? '#0B0F18' : '#FFFFFF', light ? .10 : .13)};"></div>`;
    }
    return `<div style="position:absolute;left:${(railL + i * (cellW + cellGap)).toFixed(2)}px;
      top:${railY}px;width:${cellW.toFixed(2)}px;height:2.6px;border-radius:1.3px;
      background:${hexA(PAL.emerald, .35 + .65 * lit)};
      box-shadow:0 0 ${(2.2 * lit).toFixed(1)}px ${hexA(PAL.emerald, .55 * lit)};"></div>`;
  };

  return `
    ${Array.from({ length: cells }, (_, i) => cell(i)).join('')}
    ${T(PAD + 2, cy, p.label, {
      size: 9.5,
      fill: light ? '#065F3B' : hexA(PAL.emerald, .92),
      weight: 600, dir: 'rtl', anchor: 'left', W, maxW: G.WING_L,
    })}
    ${T(W - PAD - 1, cy, p.value, { size: 11.5, fill: ink.hi, dir: 'ltr', W, maxW: G.WING_R - 2 })}`;
}

function vPulse(G, p) {
  /* A notification is one unread thing plus a count. The specimen's Notification panel leads
     with a badge and a name; nothing floats around the artwork for decoration. So: one sender
     mark that carries the app's own initial, the badge, and the label. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const light = p.theme === 'CRYSTAL_WHITE';
  const { W, H, PAD, ART } = G;
  const cy = H / 2;
  const r = ART / 2 - 1.2;
  const cx = PAD + r + 1.2;

  // the sender mark: the app initial on the notification's own hue, lit from the top
  const initial = String(p.value ?? '').trim() || '1';

  return `
    <div style="position:absolute;left:${(cx - r).toFixed(2)}px;top:${(cy - r).toFixed(2)}px;
      width:${(r * 2).toFixed(2)}px;height:${(r * 2).toFixed(2)}px;border-radius:${(r * 0.62).toFixed(2)}px;
      background:linear-gradient(160deg,${hexA(PAL.rose, light ? .34 : .50)},${hexA(PAL.rose, light ? .18 : .26)});
      border:.8px solid ${hexA(PAL.rose, light ? .55 : .42)};
      box-shadow:inset 0 .8px 0 ${hexA('#FFFFFF', light ? .8 : .28)};"></div>
    <div dir="ltr" style="position:absolute;left:${(cx - r).toFixed(2)}px;top:${(cy - r).toFixed(2)}px;
      width:${(r * 2).toFixed(2)}px;height:${(r * 2).toFixed(2)}px;display:flex;
      align-items:center;justify-content:center;font-family:Estedad,sans-serif;
      font-size:${fitSize(initial, r * .92, r * 1.5, 7).size.toFixed(1)}px;font-weight:650;line-height:1;
      color:${hexA('#FFFFFF', light ? .95 : .97)};">${esc(fitSize(initial, r * .92, r * 1.5, 7).str)}</div>
    ${T(W - PAD, cy, p.label, {
      size: 9.6, fill: light ? '#7A2340' : hexA(PAL.rose, .92),
      weight: 600, dir: 'rtl', W, maxW: G.WING_R, min: 7,
    })}`;
}

/** The six designs, addressed by the id the picker stores. This table is the single
    source of truth for which variants exist: the picker, the AUTO mapping and the factory
    all read it, so a design can never be half-registered. */
const RENDERERS = {
  GALAXY: vGalaxy,
  RING: vRing,
  WAVE: vWave,
  GLASS: vGlass,
  PULSE: vPulse,
  IDLE: vIdle,
};

function vIdle(G, p) {
  /* Idle has no quantity to show, so it must not invent one. The specimen's empty state is
     a single quiet indicator and the time, nothing else — a sweep along the rim or a pulsing
     halo would be motion with no data behind it, which is exactly what was rejected. */
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const light = p.theme === 'CRYSTAL_WHITE';
  const { W, H, PAD } = G;
  const cy = H / 2;

  // one indicator, centred in the left wing: a lit core inside an unlit socket
  const cx = Math.max(PAD + 7, (PAD + G.SENS_L) / 2);
  const core = 3.4;
  const socket = 7.4;

  return `
    <div style="position:absolute;left:${(cx - socket).toFixed(2)}px;top:${(cy - socket).toFixed(2)}px;
      width:${socket * 2}px;height:${socket * 2}px;border-radius:50%;
      border:1px solid ${hexA(light ? '#0B0F18' : '#8FA3C8', light ? .16 : .22)};"></div>
    <div style="position:absolute;left:${(cx - core).toFixed(2)}px;top:${(cy - core).toFixed(2)}px;
      width:${core * 2}px;height:${core * 2}px;border-radius:50%;
      background:${hexA(PAL.ice, light ? .82 : .95)};
      box-shadow:inset 0 .6px 0 ${hexA('#FFFFFF', .8)},
                 0 0 5px ${hexA(PAL.ice, light ? .30 : .45)};"></div>
    ${T(W - PAD, cy, p.clock || '--:--', {
      size: 12.5, fill: ink.hi, anchor: 'right', weight: 600, dir: 'ltr', W, maxW: G.WING_R,
    })}`;
}

function readPayload(act, cat, secondary, pres) {
  const type = act?.type || cat || 'IDLE';
  const isFa = (() => { try { return (window.__dynovaStore?.settings?.language || 'PERSIAN') === 'PERSIAN'; }
                        catch { return true; } })();
  const pad2 = (n) => String(n).padStart(2, '0');
  const mmss = (ms) => {
    const t = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
    return `${pad2(Math.floor(t / 60))}:${pad2(t % 60)}`;
  };
  const out = { type, label: '', value: '', progress: null };

  try {
    if (type === 'Music') {
      out.label = act?.title || (isFa ? 'موسیقی' : 'Music');
      // the real playhead: basePositionMs + (now - positionAnchorMs), the same maths the app uses
      const dur = Number(act?.durationMs) || 0;
      const base = Number(act?.basePositionMs) || 0;
      const anchor = Number(act?.positionAnchorMs) || performance.now();
      const pos = Math.max(0, Math.min(dur || 1e12, act?.isPlaying ? base + (performance.now() - anchor) : base));
      out.value = mmss(pos);
      if (dur > 0) out.progress = Math.max(0, Math.min(1, pos / dur));
      out.remaining = dur > 0 ? mmss(Math.max(0, dur - pos)) : '';

    } else if (type === 'Timer' || type === 'Stopwatch') {
      out.label = act?.label || (isFa ? 'تایمر' : 'Timer');
      const total = Number(act?.totalDurationMs) || 0;
      // remaining/elapsed exactly as the app computes it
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

    } else if (type === 'Battery') {
      const pct = Number(act?.percentage) || 0;
      out.label = act?.isCharging ? (isFa ? 'شارژ' : 'Charging') : (isFa ? 'باتری' : 'Battery');
      out.value = `${pct}%`;
      out.progress = Math.max(0, Math.min(1, pct / 100));

    } else if (type === 'Call') {
      out.label = act?.contactName || (isFa ? 'تماس' : 'Call');
      // the bundle stamps callStartedAtMs with performance.now(), NOT Date.now()
      const start = Number(act?.callStartedAtMs);
      const ms = act?.callStatus === 'ACTIVE' && Number.isFinite(start) ? performance.now() - start : 0;
      out.value = mmss(ms);

    } else if (type === 'Notification') {
      out.label = act?.appName || (isFa ? 'اعلان' : 'Alert');
      const n = Number(act?.totalNotificationCount ?? pres?.totalNotificationCount);
      out.value = act?.otpCode ? String(act.otpCode)
                : Number.isFinite(n) && n > 0 ? String(n) : '1';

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

/* ---------------------------------------------------------------- the skin */
class DynovaCapsuleSkin {
  constructor(store) {
    this.store = store;
    this.variant = null;          // null = follow the activity
    this.mounted = 0;
    this._raf = 0;
    this._tick = this._tick.bind(this);
    this._observed = new WeakSet();
    this._start();
  }

  _geom(slotEl) {
    const isl = this.store.islandSettings || {};
    let W = Math.round(Number(isl.compactWidthDp) || 204);
    // the slot's measured width is authoritative: the store value can be pre-scaled by
    // compactWidthScale, and the shell is what the user actually sees.
    if (slotEl) {
      const m = slotEl.getBoundingClientRect().width;
      if (m > 40) W = Math.round(m);
    }
    const H = Math.round(Number(isl.compactHeightDp) || 36);
    const R = H / 2;
    const GAP = Math.min(Math.max(Math.round(Number(isl.centerGapDp) || 32), 24),
                         Math.max(24, W - 56));
    const SENS_L = (W - GAP) / 2;
    const PAD = 8;
    const ART = Math.min(Math.max(H - 12, 20), 30);
    const SENS_R = SENS_L + GAP;
    // The two wings are the only places text may live: everything between SENS_L and
    // SENS_R is the camera hole, and everything outside PAD is the rounded rim. Every
    // renderer gets these budgets so type can be fitted instead of guessed.
    const WING_L = Math.max(0, SENS_L - PAD);
    const WING_R = Math.max(0, (W - PAD) - SENS_R);
    return { W, H, R, GAP, SENS_L, SENS_R, PAD, ART, WING_L, WING_R };
  }

  /** The bundle's real API: computePresentation() -> { primaryActivity, secondaryActivity, ... } */
  _pres() {
    const s = this.store;
    try {
      if (typeof s.computePresentation === 'function') return s.computePresentation() || {};
    } catch {}
    return {};
  }

  _activity() {
    const p = this._pres();
    return p.primaryActivity || p.secondaryActivity || null;
  }

  _currentCategory() {
    const s = this.store;
    const p = this._pres();
    let cat = p.category || p.primaryCategory;
    if (!cat) { try { cat = s.primaryCategory?.(); } catch {} }
    if (!cat) {
      const a = this._activity();
      cat = a?.type ? String(a.type).toUpperCase() : 'IDLE';
    }
    return String(cat || 'IDLE').toUpperCase();
  }

  /** also expose the second activity so PULSE can show a real count */
  _secondary() {
    const p = this._pres();
    return p.secondaryActivity || null;
  }

  _theme() {
    try {
      const st = this.store.settings || {};
      const t = st.titanium || {};
      const m = (t.enabled && t.themeMode) ? t.themeMode : (st.themeMode || 'NOIR_GLASS');
      return MATERIALS.GALAXY[m] ? m : 'NOIR_GLASS';
    } catch { return 'NOIR_GLASS'; }
  }

  _variantFor(cat) {
    if (this.variant) return this.variant;
    return ACTIVITY_VARIANT[cat] || 'WAVE';
  }

  _build(cat, act, G) {
    const variant = this._variantFor(cat);
    const theme = this._theme();
    const ink = inkFor(theme);
    const payload = readPayload(act, cat, this._secondary(), this._pres());
    payload.theme = theme;
    payload.clock = this._clockText();
    payload.ink = ink;
    const mat = MATERIALS[variant] || MATERIALS.GALAXY;
    const [top, bot, hue] = mat[theme] || mat.NOIR_GLASS;
    const light = theme === 'CRYSTAL_WHITE';
    const body = (RENDERERS[variant] || vGalaxy)(G, payload);

    /* Rule 01 one light source, top-leading edge. Three passes, no second light anywhere:
         a. identity bloom — the hue the activity owns, leaking from the top edge
         b. body — the deep neutral the bloom sits on
         c. edge — a highlight on the upper rim, a shadow in the lower body, and an inner
            shadow only where something is cut into the material (the sensor slot) */
    // The bloom is a leak at the top edge, not a wash. A large soft ellipse at .36 made the
    // whole body read as that hue (GLASS went flat green, RING went mustard) which destroys
    // the material. Tight and low: the body keeps its own value, the hue only marks the source.
    const bloomAlpha = light ? .13 : .24;
    const rimAlpha   = light ? .85 : .16;
    const lipAlpha   = light ? .10 : .42;

    return `<div data-dynova-skin="${variant}" data-dynova-cat="${cat}"
      style="position:relative;width:100%;height:100%;border-radius:${G.R}px;
      overflow:hidden;isolation:isolate;direction:ltr;background:${bot};">

      <div style="position:absolute;inset:0;border-radius:${G.R}px;
        background:linear-gradient(180deg,${top},${bot} 78%);"></div>

      <div style="position:absolute;inset:0;border-radius:${G.R}px;pointer-events:none;
        background:
          radial-gradient(78% 128% at 16% -34%, ${hexA(hue, bloomAlpha)}, ${hexA(hue, bloomAlpha * .30)} 42%, transparent 68%),
          radial-gradient(95% 130% at 50% 124%, ${hexA('#000000', light ? .04 : .58)}, transparent 64%);"></div>

      <div style="position:absolute;left:${G.R * .42}px;right:${G.R * .42}px;top:.5px;height:1px;
        border-radius:1px;pointer-events:none;
        background:linear-gradient(90deg,transparent,${hexA(light ? '#FFFFFF' : hue, lipAlpha * (light ? 1 : .9))} 22%,
        ${hexA('#FFFFFF', light ? .9 : .55)} 50%,${hexA(light ? '#FFFFFF' : hue, lipAlpha * (light ? 1 : .9))} 78%,transparent);"></div>

      <div style="position:absolute;inset:.55px;border-radius:${G.R - .55}px;
        border:.9px solid ${hexA(light ? '#0B0F18' : hue, rimAlpha)};pointer-events:none;
        box-shadow:inset 0 1px 0 ${hexA('#FFFFFF', light ? .9 : .10)},
                   inset 0 -1px 0 ${hexA('#000000', light ? .06 : .45)};"></div>

      ${body}
      <div style="position:absolute;left:${G.SENS_L}px;top:0;width:${G.GAP}px;height:${G.H}px;
        border-radius:${G.R}px;background:#000;z-index:40;pointer-events:none;"></div>
    </div>`;
  }

  /** Paint one slot. Returns true when it actually changed something. */
  _paint(slot, cat, act) {
    if (!slot) return false;
    const variant = this._variantFor(cat);
    const g = this._geom(slot);
    const sig = `${variant}|${cat}|${readPayload(act, cat).value}|${g.W}x${g.H}|${this._theme()}`;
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
      this._mo = this._mo || [];
      this._mo.push(mo);
    });
  }

  _clockText() {
    try {
      const d = new Date();
      const fa = (() => { try { return (this.store.settings?.language || 'PERSIAN') === 'PERSIAN'; }
                          catch { return true; } })();
      const hh = String(d.getHours()).padStart(2, '0');
      const mm = String(d.getMinutes()).padStart(2, '0');
      // Persian UI uses Persian digits for a bare clock (no separator ambiguity)
      if (!fa) return `${hh}:${mm}`;
      const fa2en = { '0': '۰', '1': '۱', '2': '۲', '3': '۳', '4': '۴',
                      '5': '۵', '6': '۶', '7': '۷', '8': '۸', '9': '۹' };
      return `${hh}:${mm}`.split('').map((c) => fa2en[c] || c).join('');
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

  /* One animation loop exists for one reason: a running timer's arc must drain in real time.
     Everything else on the island is a readout of state, so it is painted on change and then
     left still. When no arc is on screen the loop stops itself instead of burning frames. */
  _tick(t) {
    this._raf = 0;
    const arcs = document.querySelectorAll('[data-ring-arc]');
    if (!arcs.length) return;

    const act = this._activity();
    const live = act && (act.type === 'Timer' || act.type === 'Stopwatch');

    arcs.forEach((arc) => {
      if (!live) return;
      const pl = readPayload(act, 'TIMER', null, null);
      const c = 2 * Math.PI * Number(arc.getAttribute('r'));
      const pct = Math.max(0.008, Math.min(1, Number.isFinite(pl.progress) ? pl.progress : 0.72));
      arc.setAttribute('stroke-dasharray', `${(c * pct).toFixed(2)} ${c.toFixed(2)}`);

      // the dial's hand is part of the same reading, so it turns with the arc
      const hand = arc.parentNode?.querySelector('[data-ring-hand]');
      if (hand) hand.setAttribute('transform', `rotate(${(pct * 360).toFixed(1)} ${hand.dataset.cx} ${hand.dataset.cy})`);
    });

    if (live) this._raf = requestAnimationFrame(this._tick);
  }

  _level() {
    try {
      const a = window.__dynovaAudioMaster?.snapshot?.();
      const v = Number(a?.level ?? a?.rms ?? a?.peak ?? 0);
      return Number.isFinite(v) ? Math.min(Math.max(v, 0), 1) : 0;
    } catch { return 0; }
  }

  _level() {
    try {
      const a = window.__dynovaAudioMaster?.snapshot?.();
      const v = Number(a?.level ?? a?.rms ?? a?.peak ?? 0);
      return Number.isFinite(v) ? Math.min(Math.max(v, 0), 1) : 0;
    } catch { return 0; }
  }

  _start() {
    const run = () => {
      this._repaintAll();
      if (!this._raf && document.querySelector('[data-ring-arc]')) {
        this._raf = requestAnimationFrame(this._tick);
      }
    };
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', run, { once: true });
    } else run();
    // subscribe to the store so every state change repaints once (no polling)
    try {
      this.store.subscribe?.(() => requestAnimationFrame(() => {
        this._repaintAll();
        // an arc may have just appeared; restart the drain loop for it
        if (!this._raf && document.querySelector('[data-ring-arc]')) {
          this._raf = requestAnimationFrame(this._tick);
        }
      }));
    } catch {}
    let n = 0;
    const sweep = setInterval(() => { run(); if (++n > 60) clearInterval(sweep); }, 250);
  }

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

  info() {
    return { version: DYNOVA_CAPSULE_VERSION, variant: this.variant || 'AUTO',
             mounted: this.mounted, geometry: this._geom(),
             category: this._currentCategory(),
             variants: VARIANT_META.map((v) => v.id) };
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
