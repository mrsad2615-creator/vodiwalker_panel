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
  const w = textWidth(str);
  const need = size * w;
  if (need <= maxW) return { size, str };
  const s = Math.max(min, Math.floor((maxW / w) * 10) / 10);
  if (s >= min) return { size: s, str };
  const keep = Math.max(1, Math.floor(maxW / (min * 0.58)));
  return { size: min, str: cut(str, keep) };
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
const MATERIALS = {
  GALAXY: {
    NOIR_GLASS: ['#0B0A12', '#07060B'], OBSIDIAN_CHROME: ['#101019', '#0A0A12'],
    PRISMATIC_MONO: ['#0D0D10', '#09090C'], CRYSTAL_WHITE: ['#FFFFFF', '#F4F4F8'],
  },
  RING: {
    NOIR_GLASS: ['#0A0806', '#070605'], OBSIDIAN_CHROME: ['#12100C', '#0C0A08'],
    PRISMATIC_MONO: ['#0E0D0B', '#0A0908'], CRYSTAL_WHITE: ['#FFFFFF', '#F6F5F2'],
  },
  WAVE: {
    NOIR_GLASS: ['#060A0D', '#04070A'], OBSIDIAN_CHROME: ['#0A1016', '#060A0E'],
    PRISMATIC_MONO: ['#0A0D10', '#07090C'], CRYSTAL_WHITE: ['#FFFFFF', '#F2F6F8'],
  },
  GLASS: {
    NOIR_GLASS: ['#07120D', '#040A07'], OBSIDIAN_CHROME: ['#0B1A14', '#07110D'],
    PRISMATIC_MONO: ['#0A120F', '#070D0B'], CRYSTAL_WHITE: ['#FFFFFF', '#F1F7F4'],
  },
  PULSE: {
    NOIR_GLASS: ['#0B0709', '#070406'], OBSIDIAN_CHROME: ['#140A10', '#0D060A'],
    PRISMATIC_MONO: ['#10090C', '#0B0608'], CRYSTAL_WHITE: ['#FFFFFF', '#F8F2F4'],
  },
  IDLE: {
    NOIR_GLASS: ['#07090C', '#05070A'], OBSIDIAN_CHROME: ['#0A0E14', '#07090D'],
    PRISMATIC_MONO: ['#090B0E', '#07080B'], CRYSTAL_WHITE: ['#FFFFFF', '#F3F7F9'],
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
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD, ART } = G;
  const cx = PAD + ART / 2, cy = H / 2;
  const bars = [.34, .60, 1, .76, .48, .86, .40, .68, .30];
  const bx = PAD + ART + 7;
  const step = Math.max(1.6, (G.SENS_L - 4 - bx) / bars.length);
  return `
    <div style="position:absolute;left:${cx - 18}px;top:${cy - 12}px;width:36px;height:30px;
      border-radius:50%;background:radial-gradient(circle,rgba(164,119,255,.55),rgba(164,119,255,0) 68%);
      filter:blur(3px);"></div>
    <div style="position:absolute;left:${cx - ART / 2 - 1.2}px;top:${cy - ART / 2 - 1.2}px;
      width:${ART + 2.4}px;height:${ART + 2.4}px;border-radius:50%;
      border:.8px solid rgba(164,119,255,.30);"></div>
    <div style="position:absolute;left:${cx - ART / 2}px;top:${cy - ART / 2}px;width:${ART}px;
      height:${ART}px;border-radius:50%;overflow:hidden;
      background:conic-gradient(from 210deg,${PAL.violetHi},${PAL.violet} 32%,${PAL.violetDeep} 62%,${PAL.violetHi});
      box-shadow:inset 0 1px 0 rgba(255,255,255,.55),inset 0 -3px 6px rgba(0,0,0,.42);">
      <div style="position:absolute;inset:0;
        background:linear-gradient(148deg,rgba(255,255,255,.34),rgba(255,255,255,0) 46%);"></div>
      <div style="position:absolute;left:${ART * .30}px;top:${ART * .18}px;width:${ART * .30}px;
        height:${ART * .18}px;border-radius:50%;background:#fff;opacity:.9;filter:blur(1.4px);"></div>
    </div>
    ${bars.map((v, i) => {
      const h = Math.max(3, v * 18);
      return `<div data-wavebar data-base-h="${h.toFixed(2)}" style="position:absolute;
        left:${(bx + i * step).toFixed(2)}px;top:${(cy - h / 2).toFixed(2)}px;width:2.6px;
        height:${h.toFixed(2)}px;border-radius:1.3px;
        background:linear-gradient(0deg,${PAL.violet},${PAL.ice});
        opacity:${(0.42 + v * .58).toFixed(2)};box-shadow:0 0 4px rgba(97,216,255,.55);"></div>`;
    }).join('')}
    ${T(W - PAD, cy, p.remaining || p.value, { size: 10, fill: ink.mid, weight: 500, W, maxW: G.WING_R })}`;
}

function vRing(G, p) {
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD, ART, SENS_R } = G;
  const cy = H / 2;
  // The ring is the hero on this variant, so it gets the full art box and the number
  // inside it is fitted to the hole instead of overflowing the stroke.
  const RING = ART, cx = PAD + RING / 2;
  const r = RING / 2 - 2.1, circ = 2 * Math.PI * r;
  const shown = Math.max(0.04, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.72));
  const hole = (r - 2.6) * 1.62;                 // usable inner diameter
  const pct = String(Math.round(shown * 100));
  const inner = fitSize(pct, 9.5, hole, 6.4);
  // The value pill is sized to the text, not to a guessed 48px: a fixed plate is what
  // leaves dead space on wide capsules and clips on narrow ones.
  const valTxt = String(p.value ?? '');
  const valSize = 11.5, valW = Math.min(G.WING_R, valSize * textWidth(valTxt)) + 16;
  const pillR = W - PAD;
  return `
    <div style="position:absolute;left:${cx - RING / 2 - 5}px;top:${cy - RING / 2 - 3}px;
      width:${RING + 10}px;height:${RING + 6}px;border-radius:50%;
      background:radial-gradient(circle,rgba(255,184,46,.42),rgba(255,184,46,0) 70%);
      filter:blur(3.2px);"></div>
    <svg width="${RING}" height="${RING}" viewBox="0 0 ${RING} ${RING}"
         style="position:absolute;left:${cx - RING / 2}px;top:${cy - RING / 2}px;overflow:visible;">
      <circle cx="${RING / 2}" cy="${RING / 2}" r="${r}" fill="none"
              stroke="rgba(255,255,255,.10)" stroke-width="2.2"/>
      <circle data-ring-arc cx="${RING / 2}" cy="${RING / 2}" r="${r}" fill="none"
              stroke="${PAL.amber}" stroke-width="2.2" stroke-linecap="round"
              stroke-dasharray="${(circ * shown).toFixed(2)} ${circ.toFixed(2)}"
              transform="rotate(-90 ${RING / 2} ${RING / 2})"
              style="filter:drop-shadow(0 0 2.8px rgba(255,184,46,.9));"/>
    </svg>
    <div dir="ltr" data-ring-num data-ring-val="${esc(pct)}" style="position:absolute;
      left:${cx}px;top:${cy + .2}px;transform:translate(-50%,-50%);
      font-family:Estedad,sans-serif;font-size:${inner.size}px;font-weight:600;color:${PAL.amberLt};
      line-height:1;white-space:nowrap;font-variant-numeric:tabular-nums;unicode-bidi:isolate;">${esc(inner.str)}</div>
    <div style="position:absolute;right:${W - pillR}px;top:${cy - 9.5}px;width:${valW.toFixed(1)}px;height:19px;
      border-radius:9.5px;
      background:${p.theme === 'CRYSTAL_WHITE' ? 'rgba(8,8,8,.07)' : 'rgba(255,255,255,.075)'};
      border:.8px solid ${p.theme === 'CRYSTAL_WHITE' ? 'rgba(8,8,8,.16)' : 'rgba(255,255,255,.11)'};"></div>
    ${T(W - PAD, cy, valTxt, { size: valSize, fill: ink.hi, W, z: 2, maxW: G.WING_R })}`;
}

function vWave(G, p) {
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD, SENS_L, SENS_R } = G;
  const cy = H / 2, n = Math.round(W / 5.7), step = (W - 3) / n;
  // reserve the right end for the value so the waveform never runs under it
  const plateW = Math.min(58, Math.max(36, String(p.value).length * 6.6 + 14));
  const barsRight = W - PAD + 4 - plateW - 3;
  let bars = '';
  for (let i = 0; i < n; i++) {
    const x = 1.5 + i * step;
    if (x > barsRight) break;
    const env = Math.sin((i / (n - 1)) * Math.PI);
    const v = (0.26 + 0.74 * Math.abs(Math.sin(i * 1.67) * Math.cos(i * .43))) * (0.32 + env * .82);
    const h = Math.max(2.4, v * 21);
    // A bar that would touch the camera housing is dropped, not faded: nothing may be
    // drawn under or behind the sensor. The waveform simply resumes on the other side,
    // which is exactly how the hardware island behaves.
    const barL = x, barR = x + step * .56;
    if (barR > SENS_L - 1.2 && barL < SENS_R + 1.2) continue;
    bars += `<div data-wavebar data-base-h="${h.toFixed(2)}" style="position:absolute;
      left:${x.toFixed(2)}px;top:${(cy - h / 2).toFixed(2)}px;width:${(step * .56).toFixed(2)}px;
      height:${h.toFixed(2)}px;border-radius:${(step * .28).toFixed(2)}px;
      background:linear-gradient(0deg,rgba(32,207,255,.55),${PAL.ice});
      box-shadow:0 0 3.2px rgba(97,216,255,.5);"></div>`;
  }
  return `
    <div style="position:absolute;inset:0;border-radius:${G.R}px;
      background:radial-gradient(120% 180% at 50% 50%,rgba(32,207,255,.10),rgba(32,207,255,0) 65%);"></div>
    ${bars}
    <div style="position:absolute;left:${PAD - 1}px;top:${cy - 7}px;width:14px;height:14px;
      border-radius:50%;background:radial-gradient(circle at 35% 30%,#BFF4FF,#0E5E74 70%);
      box-shadow:0 0 6px rgba(97,216,255,.7),inset 0 .6px 0 rgba(255,255,255,.6);z-index:3;"></div>
    <div data-value-plate style="position:absolute;right:${PAD - 9}px;top:${cy - 9.5}px;
      width:${plateW}px;height:19px;border-radius:9.5px;z-index:6;
      background:${p.theme === 'CRYSTAL_WHITE' ? 'rgba(7,30,39,.97)' : 'rgba(6,16,21,1)'};
      border:.9px solid rgba(97,216,255,${p.theme === 'CRYSTAL_WHITE' ? '.6' : '.4'});
      box-shadow:0 0 0 2px rgba(4,10,14,.55),0 0 10px 4px rgba(4,10,14,.9);"></div>
    ${T(W - PAD + 1, cy, p.value, { size: 10.5, fill: '#EAFBFF', W, z: 7, maxW: G.WING_R })}`;
}

function vGlass(G, p) {
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD } = G;
  const cy = H / 2;
  return `
    <div style="position:absolute;inset:0;border-radius:${G.R}px;
      background:linear-gradient(180deg,rgba(255,255,255,.13),rgba(255,255,255,.015) 50%,
      rgba(255,255,255,.07));"></div>
    <div style="position:absolute;left:4px;bottom:1.5px;height:5px;border-radius:3px;
      width:${(W - 8) * Math.max(0.12, Math.min(1, Number.isFinite(p.progress) ? p.progress : 0.6))}px;
      background:linear-gradient(90deg,rgba(97,216,255,0),rgba(97,216,255,.26),rgba(97,216,255,0));
      filter:blur(1.7px);"></div>
    <svg width="${W}" height="${H}" viewBox="0 0 ${W} ${H}" style="position:absolute;left:0;top:0;">
      <defs>
        <linearGradient id="dyc-rim" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="${PAL.emerald}" stop-opacity="0"/>
          <stop offset=".26" stop-color="${PAL.emerald}" stop-opacity=".9"/>
          <stop offset=".74" stop-color="${PAL.emerald}" stop-opacity=".9"/>
          <stop offset="1" stop-color="${PAL.emerald}" stop-opacity="0"/>
        </linearGradient>
        <linearGradient id="dyc-spec" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="#fff" stop-opacity="0"/>
          <stop offset=".45" stop-color="#fff" stop-opacity=".55"/>
          <stop offset="1" stop-color="#fff" stop-opacity="0"/>
        </linearGradient>
        <clipPath id="dyc-clip"><rect x="0" y="0" width="${W}" height="${H}" rx="${G.R}"/></clipPath>
      </defs>
      <rect x="1.2" y="1.2" width="${W - 2.4}" height="${H - 2.4}" rx="${G.R - 1.2}" fill="none"
            stroke="url(#dyc-rim)" stroke-width="1.5"
            style="filter:drop-shadow(0 0 2.4px rgba(32,232,120,.75));"/>
      <g clip-path="url(#dyc-clip)">
        <ellipse cx="${W * .40}" cy="${H * .04}" rx="${W * .30}" ry="${H * .34}" fill="none"
                 stroke="url(#dyc-spec)" stroke-width="1.2"/>
        <ellipse cx="${W - G.R}" cy="${H - 2}" rx="${G.R * .8}" ry="${H * .3}" fill="none"
                 stroke="rgba(255,255,255,.14)" stroke-width="1"/>
      </g>
    </svg>
    ${T(PAD + 2, cy, p.label, { size: 9.5, fill: p.theme === 'CRYSTAL_WHITE' ? '#0A6B45' : '#9AE8C0', weight: 500, dir: 'rtl', anchor: 'left', W, maxW: G.WING_L })}
    ${T(W - PAD - 1, cy, p.value, { size: 11.5, fill: ink.hi, dir: 'rtl', W, maxW: G.WING_R })}`;
}

function vPulse(G, p) {
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD, ART } = G;
  const cx = PAD + ART / 2 + 5, cy = H / 2;
  return `
    <div style="position:absolute;left:${cx - 20.5}px;top:${cy - 7.1}px;width:3.2px;height:3.2px;
      border-radius:50%;background:rgba(255,255,255,.92);"></div>
    <div style="position:absolute;left:${cx - 20.5}px;top:${cy + 3.9}px;width:3.2px;height:3.2px;
      border-radius:50%;background:rgba(255,255,255,.24);"></div>
    <div style="position:absolute;left:${cx - 15}px;top:${cy - 11}px;width:30px;height:26px;
      border-radius:50%;background:radial-gradient(circle,rgba(255,87,141,.46),rgba(255,87,141,0) 70%);
      filter:blur(3px);"></div>
    <div style="position:absolute;left:${cx - ART / 2 + 2.6}px;top:${cy - ART / 2 + 2.6}px;
      width:${ART - 5.2}px;height:${ART - 5.2}px;border-radius:50%;
      border:1.3px solid rgba(255,255,255,.16);"></div>
    <div style="position:absolute;left:${cx - ART / 2 + 5.4}px;top:${cy - ART / 2 + 5.4}px;
      width:${ART - 10.8}px;height:${ART - 10.8}px;border-radius:50%;
      background:radial-gradient(circle at 32% 26%,#FF9BB8,#A32E58 74%);
      box-shadow:inset 0 .7px 0 rgba(255,255,255,.6),0 0 7px rgba(255,87,141,.4);"></div>
    ${T(W - PAD, cy - 5.8, trim(p.label, 11), { size: 8.5, fill: ink.low, weight: 500, dir: 'rtl', W, maxW: G.WING_R, min: 7.5 })}
    ${T(W - PAD, cy + 6, p.value, { size: 11, fill: ink.hi, W, maxW: G.WING_R, min: 8, dir: 'ltr' })}`;
}


/**
 * V6 — «آماده» IDLE. The most-seen state in the day, so it must never look empty.
 * Contents: a breathing status dot, the live clock, and a slow rim sweep.
 * Nothing here is decorative weight — the clock is the real time, the dot is the real state.
 */
function vIdle(G, p) {
  const ink = p.ink || { hi: '#F5F5F5', mid: '#BFC3C7', low: '#8A8FA3', dim: .10, rim: .22 };
  const { W, H, PAD } = G;
  const cy = H / 2;
  // centre the breathing dot on the left wing, not on a fixed offset: the wing is
  // narrower than the default capsule on the idle island.
  const cx = Math.max(PAD + 7, (PAD + G.SENS_L) / 2);
  const isLight = p.theme === 'CRYSTAL_WHITE';
  return `
    <div style="position:absolute;left:${cx - 11}px;top:${cy - 11}px;width:22px;height:22px;
      border-radius:50%;background:radial-gradient(circle,rgba(32,207,255,${isLight ? .30 : .42}),
      rgba(32,207,255,0) 70%);filter:blur(2.4px);"></div>
    <div data-idle-ring style="position:absolute;left:${cx - 6.5}px;top:${cy - 6.5}px;
      width:13px;height:13px;border-radius:50%;border:1.4px solid rgba(97,216,255,${isLight ? .55 : .75});
      box-shadow:0 0 5px rgba(97,216,255,.55);"></div>
    <div data-idle-dot style="position:absolute;left:${cx - 2.6}px;top:${cy - 2.6}px;
      width:5.2px;height:5.2px;border-radius:50%;background:#9FE8FF;
      box-shadow:0 0 6px rgba(97,216,255,.95),inset 0 .5px 0 rgba(255,255,255,.9);"></div>
    <div style="position:absolute;left:${PAD + 18}px;top:${cy - 5.5}px;width:1px;height:11px;
      background:linear-gradient(180deg,transparent,rgba(255,255,255,${isLight ? '.18' : '.14'}),transparent);"></div>
    ${T(W - PAD + 1, cy, p.clock || '--:--', { size: 12, fill: ink.hi, anchor: 'right', weight: 600, dir: 'ltr', W, z: 3, maxW: G.WING_R })}
    <svg width="${W}" height="${H}" viewBox="0 0 ${W} ${H}" style="position:absolute;left:0;top:0;">
      <defs>
        <linearGradient id="idle-sweep" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="${PAL.cyan}" stop-opacity="0"/>
          <stop offset=".45" stop-color="${PAL.cyan}" stop-opacity="${isLight ? .35 : .5}"/>
          <stop offset="1" stop-color="${PAL.cyan}" stop-opacity="0"/>
        </linearGradient>
        <clipPath id="idle-clip"><rect x="0" y="0" width="${W}" height="${H}" rx="${G.R}"/></clipPath>
      </defs>
      <g clip-path="url(#idle-clip)">
        <rect data-idle-sweep x="0" y="0" width="${W * .42}" height="1.3"
              fill="url(#idle-sweep)" opacity=".85"/>
      </g>
    </svg>`;
}

const RENDERERS = { GALAXY: vGalaxy, RING: vRing, WAVE: vWave, GLASS: vGlass, PULSE: vPulse, IDLE: vIdle };

/* ---------------------------------------------------------------- live values */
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
    const [top, bot] = mat[theme] || mat.NOIR_GLASS;
    const body = (RENDERERS[variant] || vGalaxy)(G, payload);
    return `<div data-dynova-skin="${variant}" data-dynova-cat="${cat}"
      style="position:relative;width:100%;height:100%;border-radius:${G.R}px;
      overflow:hidden;isolation:isolate;direction:ltr;">
      <div style="position:absolute;inset:0;border-radius:${G.R}px;
        background:linear-gradient(160deg,${top},${bot});"></div>
      <div style="position:absolute;inset:0;border-radius:${G.R}px;pointer-events:none;
        background:linear-gradient(180deg,rgba(255,255,255,${theme === "CRYSTAL_WHITE" ? ".62" : ".30"}),rgba(255,255,255,0) 42%,
        rgba(255,255,255,.02) 88%,rgba(255,255,255,${theme === "CRYSTAL_WHITE" ? ".55" : ".13"}));"></div>
      <div style="position:absolute;inset:.55px;border-radius:${G.R}px;
        border:.9px solid rgba(255,255,255,${ink.rim});pointer-events:none;"></div>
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

  _tick(t) {
    this._raf = requestAnimationFrame(this._tick);
    const spans = document.querySelectorAll('[data-dynova-skin]');
    if (!spans.length) { this._repaintAll(); return; }

    const lvl = this._level();
    spans.forEach((root) => {
      root.querySelectorAll('[data-wavebar]').forEach((bar, i) => {
        const base = Number(bar.dataset.baseH) || 8;
        const k = 0.74 + 0.44 * Math.abs(Math.sin(t / 330 + i * 0.52)) * (0.5 + lvl * 0.95);
        bar.style.transform = `scaleY(${k.toFixed(3)})`;
        bar.style.transformOrigin = '50% 50%';
      });
      // IDLE: a slow breath on the dot and a rim sweep that travels the whole capsule
      const dot = root.querySelector('[data-idle-dot]');
      if (dot) {
        const b = 0.75 + 0.35 * (0.5 + 0.5 * Math.sin(t / 1750));
        dot.style.transform = `scale(${b.toFixed(3)})`;
        dot.style.opacity = (0.72 + 0.28 * (0.5 + 0.5 * Math.sin(t / 1750))).toFixed(3);
      }
      const ringEl = root.querySelector('[data-idle-ring]');
      if (ringEl) {
        const r = 1 + 0.16 * (0.5 + 0.5 * Math.sin(t / 1750 + 1.1));
        ringEl.style.transform = `scale(${r.toFixed(3)})`;
      }
      const sweep = root.querySelector('[data-idle-sweep]');
      if (sweep) {
        const W = root.getBoundingClientRect().width || 204;
        const period = 4200;
        const ph = (t % period) / period;             // 0..1
        sweep.style.transform = `translateX(${(-W * .42 + ph * (W * 1.42)).toFixed(1)}px)`;
      }

      // The arc is the timer's real progress, repainted every frame, so a countdown
      // visibly drains instead of pulsing on a decorative sine wave. No fake motion.
      const arc = root.querySelector('[data-ring-arc]');
      if (arc) {
        const act = this._activity();
        if (act && (act.type === 'Timer' || act.type === 'Stopwatch')) {
          const pl = readPayload(act, 'TIMER', null, null);
          const c = 2 * Math.PI * Number(arc.getAttribute('r'));
          const pct = Math.max(0.008, Math.min(1, Number.isFinite(pl.progress) ? pl.progress : 0.72));
          arc.setAttribute('stroke-dasharray', `${(c * pct).toFixed(2)} ${c.toFixed(2)}`);
          const num = root.querySelector('[data-ring-num]');
          if (num) {
            const rr = c / (2 * Math.PI), inner = (rr - 2.6) * 1.62;
            const fit = fitSize(num.getAttribute('data-ring-val') ||
              String(Math.round(pct * 100)), 9.5, inner, 6.4);
            num.textContent = fit.str;
            num.style.fontSize = fit.size + 'px';
          }
        }
      }
    });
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
      if (!this._raf) this._raf = requestAnimationFrame(this._tick);
    };
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', run, { once: true });
    } else run();
    // subscribe to the store so every state change repaints once (no polling)
    try { this.store.subscribe?.(() => requestAnimationFrame(() => this._repaintAll())); } catch {}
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
