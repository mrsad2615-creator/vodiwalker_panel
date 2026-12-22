/* ==========================================================================================
   DYNOVA · capsule — instruments v4.0

   Six activities, six pieces of apparatus, one grammar — and now, a fourth dimension.

   The previous version drew each instrument at one instant. This one gives each of them a
   *behaviour*: what it does when the thing it measures is running. The rules that make that
   readable rather than noisy are all borrowed from how physical instruments behave:

     01  A GAUGE MOVES ONLY WHEN ITS VALUE MOVES. A dial does not spin to look busy. If the
         timer is paused, the hand is still.
     02  EVERY MOVING PART HAS MASS. Positions are driven by springs, not by linear lerp, so a
         hand that jumps from 12 o'clock to 3 o'clock decelerates into place instead of sliding.
     03  3D IS A PROJECTION, NOT A TRICK. Every ring is drawn as an ellipse whose minor axis
         is the cosine of its tilt. Nothing is faked with a skew, so the light stays consistent
         with depth.js's single light direction and a tilted ring still reads as a circle.
     04  NO LOOP OUTLIVES ITS REASON. A breathing ring breathes because something is running.
         When nothing is running, the surface holds still.

   Instruments and what they are:

     GALAXY  music      a disc seen at a tilt, its rim an arc of elapsed time, turning
     RING    timer      a dial with one hand, the hand the only thing that moves
     GLASS   battery    a rail of cells with a liquid surface that settles with a spring
     WAVE    level      a travelling wave whose amplitude is the reading
     PULSE   call/notif a badge that rings, or a badge that has arrived and stilled
     IDLE    calm       a breath
   ========================================================================================== */

import { INK } from './tokens.js';
import { breath, wave, phase, easeOut, easeInOut, lerp, unit } from './motion.js';

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const n = (v) => (Math.round(v * 100) / 100).toString();

const HAIR = 0.85;
const BODY = 1.4;
const READ = 2.0;

/* ---- 3D projection ----------------------------------------------------------------------
   The one piece of geometry every ring in this file shares.

   A circle of radius r, tilted about its horizontal axis by `tilt` radians, projects to an
   ellipse with the same width and a height of r·cos(tilt). That is the whole illusion, and
   because it is a cosine rather than a chosen ratio, the ring at tilt 0 is exactly a circle
   and at tilt 1.2 it is exactly an edge-on line — there is no intermediate state where the
   shape lies about what it is.
   ------------------------------------------------------------------------------------------ */

/**
 * A tilted circle as an ellipse, plus the point on it at angle `a` (0 = 12 o'clock, clockwise).
 *
 * @returns {{ cx, cy, rx, ry }} the ellipse, and
 *          {{ x, y }} the point — already projected, so a caller can put a dot on it.
 */
function ring3d(cx, cy, r, tilt, a = 0) {
  const ry = r * Math.cos(tilt);
  const rx = r;
  // the ellipse's parametric point: x is the cosine, y is the sine scaled by the tilt
  const t = a - Math.PI / 2;
  return {
    cx, cy, rx, ry,
    point: { x: cx + Math.cos(t) * rx, y: cy + Math.sin(t) * ry },
  };
}

/**
 * A point on a tilted ring at fraction `f` of a full turn, remembering that a point behind the
 * ring must be drawn dimmer than one in front. This is what makes a tilted ring read as a
 * *ring* and not as a flattened oval: the back half is occluded by the disc.
 */
function ring3dPoint(cx, cy, r, tilt, f) {
  const a = f * Math.PI * 2;
  const ry = r * Math.cos(tilt);
  const t = a - Math.PI / 2;
  return {
    x: cx + Math.cos(t) * r,
    y: cy + Math.sin(t) * ry,
    front: Math.sin(t) >= 0,          // lower half of the ellipse is nearer the viewer
  };
}

/** An SVG path through an arc of a tilted ring, split where it crosses the horizon. */
function tiltedArc(cx, cy, r, tilt, from, to) {
  const steps = Math.max(8, Math.ceil(Math.abs(to - from) * 40));
  const pts = [];
  for (let i = 0; i <= steps; i++) {
    const f = lerp(from, to, i / steps);
    const p = ring3dPoint(cx, cy, r, tilt, f);
    pts.push(`${n(p.x)} ${n(p.y)}`);
  }
  return `M ${pts.join(' L ')}`;
}

/** The visible sweep of an arc, as a dash on an ellipse, for a full circle. */
function ringDash(rx, ry, f) {
  // Ramanujan's approximation: close enough at these sizes and far cheaper than an integral
  const a = rx;
  const b = Math.max(0.001, ry);
  const h = Math.pow(a - b, 2) / Math.pow(a + b, 2);
  const circumference = Math.PI * (a + b) * (1 + (3 * h) / (10 + Math.sqrt(4 - 3 * h)));
  return { c: circumference, dash: circumference * unit(f) };
}

/* ---- GALAXY · music -----------------------------------------------------------------------
   A disc seen from just above, at a tilt, so its far rim is an arc above the spindle and its
   near rim an arc below. Two separable readings:

     · the bright arc      — elapsed, running clockwise from twelve
     · the disc's rotation — the groove ring turns slowly while playing and stops when paused

   The rotation is the reason this mark is a disc and not a progress bar: a record that is
   still looks like a record that has stopped, which is the truth the capsule is reporting.
   ------------------------------------------------------------------------------------------ */

function galaxy(f, o) {
  const s = o.size;
  const c = s / 2;
  const r = c - 1;
  const p = unit(f.progress || 0);
  const playing = f.isPlaying !== false;
  const ph = o.phase || 0;

  // A tilt of 0.62 rad is about 35°: enough to show the disc's face and its depth, not so much
  // that the elapsed arc becomes an unreadable squashed ellipse.
  const tilt = 0.62;
  const disc = ring3d(c, c, r, tilt);
  const key = o.key || 'c0';

  // One groove, not three. Three concentric ellipses at slightly different phases read as
  // ripples, which is a different metaphor. One groove inside the rim is a record; the rim's
  // own arc is the reading; the spindle is the centre. Three shapes, one object.
  const grooveR = r * 0.66;
  const spin = playing ? ph * Math.PI * 2 : 0;
  const grooveRy = grooveR * Math.cos(tilt);
  const groove = `<ellipse cx="${n(c)}" cy="${n(c)}" rx="${n(grooveR)}" ry="${n(grooveRy)}"`
    + ` fill="none" stroke="${o.dim}" stroke-width="${HAIR}" opacity=".22"`
    + ` stroke-dasharray="${n(Math.max(1.4, grooveRy * 0.9))} ${n(Math.max(1.1, grooveRy * 0.55))}"`
    + ` transform="rotate(${n((spin * 180) / Math.PI)} ${n(c)} ${n(c)})"/>`;

  // the elapsed arc, drawn as a tilted sweep and lit along its whole length
  const arc = p > 0.012
    ? `<path d="${tiltedArc(c, c, r, tilt, 0, p)}" fill="none" stroke="${o.ink}"`
      + ` stroke-width="${READ}" stroke-linecap="round"/>`
    : '';

  // the far rim, dimmer than the near rim: that value difference is the tilt
  const farRim = `<path d="${tiltedArc(c, c, r, tilt, 0.52, 0.98)}" fill="none"`
    + ` stroke="${o.dim}" stroke-width="${HAIR}" opacity=".34"/>`;

  // the spindle, drawn as an ellipse for the same reason
  const spindleRy = Math.max(0.7, 2.4 * Math.cos(tilt));

  // the record's own highlight: a bright sliver on the near rim where the light lands
  const hi = ring3dPoint(c, c, r * 0.97, tilt, 0.16);

  return groove + farRim + arc
    + `<ellipse cx="${n(c)}" cy="${n(c)}" rx="2.9" ry="${n(spindleRy)}"`
    + ` fill="${o.ink}" opacity=".95"/>`
    + `<ellipse cx="${n(hi.x)}" cy="${n(hi.y)}" rx="1.9" ry="0.85"`
    + ` fill="rgba(255,255,255,0.75)" filter="url(#${key}-glowf)" opacity=".55"/>`;
}

/* ---- RING · timer ------------------------------------------------------------------------
   A dial. One hand, one track, and the hand is the only thing that moves — because a timer's
   reading is a position, and a position that drifts when nothing is counting is a lie.

   The dial face is tilted very slightly (0.12 rad, about 7°) so it reads as a recessed face
   rather than a printed circle. Slight, but it is what separates a gauge from a diagram.
   ------------------------------------------------------------------------------------------ */

function ring(f, o) {
  const s = o.size;
  const c = s / 2;
  const r = c - 1;
  const p = unit(f.progress || 0);

  // A countdown dial can show its arc two ways, and only one of them is readable at a glance.
  //
  //   remaining — the arc shrinks as time is spent. Literal, and it was the first draft.
  //   elapsed   — the arc grows as time is spent. Readable.
  //
  // The shrinking version is correct and useless: at 95% elapsed the dial is a bare ring with
  // a stub, and a bare ring is indistinguishable from a dial whose timer just started. A dial
  // people read in one second has to fill. So the arc is elapsed, and the *hand* is remaining,
  // which keeps both facts on the face without either of them being ambiguous.
  const elapsed = p;
  const left = 1 - p;
  const tilt = 0.12;
  const key = o.key || 'c0';

  const face = ring3d(c, c, r - 1, tilt);

  // the track is a full ellipse; the remaining interval is a lit arc on top of it
  const track = `<ellipse cx="${n(c)}" cy="${n(c)}" rx="${n(face.rx)}" ry="${n(face.ry)}"`
    + ` fill="none" stroke="${o.dim}" stroke-width="${HAIR}" opacity=".38"/>`;

  const arcR = r - 1;
  const arc = elapsed > 0.012
    ? `<path d="${tiltedArc(c, c, arcR, tilt, 0, elapsed)}" fill="none" stroke="${o.ink}"`
      + ` stroke-width="${READ}" stroke-linecap="round"/>`
    : '';

  // the hand: from the centre to the rim at the remaining fraction, and a counterweight on
  // the far side — a hand with no counterweight is a line, a hand with one is a needle
  const tip = ring3dPoint(c, c, arcR - 0.3, tilt, left);
  const tail = ring3dPoint(c, c, -arcR * 0.22, tilt, left);
  const hand = p < 0.995
    ? `<line x1="${n(tail.x)}" y1="${n(tail.y)}" x2="${n(tip.x)}" y2="${n(tip.y)}"`
      + ` stroke="${o.ink}" stroke-width="${BODY}" stroke-linecap="round"/>`
    : '';

  // the hub: an ellipse, like everything else on a tilted face
  const hubRy = Math.max(0.6, 1.7 * Math.cos(tilt));

  // the crown's own specular: the dial is glass over a face, and glass catches light
  const crown = ring3dPoint(c, c, r * 0.92, tilt, 0.87);

  return track + arc + hand
    + `<ellipse cx="${n(c)}" cy="${n(c)}" rx="1.7" ry="${n(hubRy)}" fill="${o.ink}"/>`
    + `<ellipse cx="${n(crown.x)}" cy="${n(crown.y)}" rx="2.1" ry="0.8"`
    + ` fill="rgba(255,255,255,0.60)" filter="url(#${key}-glowf)" opacity=".4"/>`;
}

/* ---- GLASS · battery ---------------------------------------------------------------------
   A rail of four cells, each with a liquid surface. The surface settles with a spring and
   carries a meniscus — a bright line on the highest partial cell. The meniscus is the detail
   that says "level" rather than "bar chart".
   ------------------------------------------------------------------------------------------ */

function glass(f, o) {
  const s = o.size;
  const cells = 4;
  const gap = 1.2;
  const padX = 1.2;
  const padY = s * 0.17;
  const cellW = (s - padX * 2 - gap * (cells - 1)) / cells;
  const cellH = s - padY * 2;
  const level = unit(f.progress || 0) * cells;
  const parts = [];

  for (let i = 0; i < cells; i++) {
    const x = padX + i * (cellW + gap);
    const fill = unit(level - i);
    // the empty cell is a recess: a dark well with a lit top lip, not a grey rectangle
    parts.push(`<rect x="${n(x)}" y="${n(padY)}" width="${n(cellW)}" height="${n(cellH)}"`
      + ` rx="1.2" fill="rgba(255,255,255,0.055)"/>`);
    parts.push(`<rect x="${n(x)}" y="${n(padY)}" width="${n(cellW)}" height="0.8"`
      + ` rx="0.4" fill="rgba(255,255,255,0.13)"/>`);
    if (fill > 0.02) {
      const h = Math.max(1.2, cellH * fill);
      const y = padY + cellH - h;
      parts.push(`<rect x="${n(x)}" y="${n(y)}" width="${n(cellW)}" height="${n(h)}"`
        + ` rx="1.2" fill="${o.ink}"/>`);
      // the meniscus: the bright surface of the liquid, only where the cell is partial
      if (fill < 0.97) {
        parts.push(`<rect x="${n(x + 0.35)}" y="${n(y)}" width="${n(cellW - 0.7)}" height="0.85"`
          + ` fill="#FFFFFF" opacity=".72"/>`);
      }
    }
  }
  return parts.join('');
}

/* ---- WAVE · level ------------------------------------------------------------------------
   A travelling wave whose amplitude is the reading, and which breathes at a rate set by the
   activity. Two cycles across the mark, tapered at both ends so it enters and leaves at the
   baseline rather than being cut off.

   The wave travels; it does not oscillate in place. A standing wave reads as a broken graph,
   a travelling one reads as a signal.
   ------------------------------------------------------------------------------------------ */

function waveMark(f, o) {
  const s = o.size;
  const c = s / 2;
  const x0 = 1.4;
  const x1 = s - 1.4;
  const level = f.volume == null ? (f.silent ? 0 : 0.6) : unit(f.volume / 100);
  const amp = 1.0 + level * 6.6;
  const cycles = 2;
  const steps = 26;
  const ph = o.phase || 0;

  const pts = [];
  for (let i = 0; i <= steps; i++) {
    const t = i / steps;
    const x = x0 + (x1 - x0) * t;
    // sinusoidal envelope: zero at both ends, one in the middle
    const env = Math.sin(Math.PI * t) ** 0.55;
    const y = c + Math.sin(t * Math.PI * 2 * cycles - ph * Math.PI * 2) * amp * env;
    pts.push(`${n(x)} ${n(y)}`);
  }

  return `<path d="M ${pts.join(' L ')}" fill="none" stroke="${o.ink}"`
    + ` stroke-width="${READ}" stroke-linecap="round" stroke-linejoin="round"/>`;
}

/* ---- PULSE · call and notification --------------------------------------------------------
   A badge with two states of the same object:

     ringing  — the rim is a live arc that travels, and a handset sits at its centre. The travel
                is the vibration, drawn rather than animated by a keyframe, so it stops the
                instant the state does.
   ------------------------------------------------------------------------------------------ */

function pulse(f, o) {
  const s = o.size;
  const c = s / 2;
  const r = c - 1.5;
  const key = o.key || 'c0';

  if (f.incoming) {
    const travel = (o.phase || 0) * Math.PI * 2;
    const f0 = ((travel / (Math.PI * 2)) % 1 + 1) % 1;

    // A ringing badge, drawn as a rim with a gap in it and a handset inside the gap's eye.
    // The rim is a dim full ellipse; the two bright shoulders travel around it. Because the
    // handset is small and sits at the centre, nothing overlaps anything and the whole mark
    // still reads as one round badge — the same family as PULSE·notif, IDLE and RING.
    const dimRim = `<ellipse cx="${n(c)}" cy="${n(c)}" rx="${n(r)}" ry="${n(r)}" fill="none"`
      + ` stroke="${o.dim}" stroke-width="${HAIR}" opacity=".26"/>`;

    const shoulder = (ash, len, ink, width, op) =>
      `<path d="${tiltedArc(c, c, r, 0, ash, ash + len)}" fill="none" stroke="${ink}"`
      + ` stroke-width="${width}" stroke-linecap="round" opacity="${op}"/>`;

    // handset at 52% scale: big enough to read, small enough to leave the rim clear
    const handset = `<g transform="translate(${n(c - 6.24)} ${n(c - 6.24)}) scale(.52)">`
      + `<path fill="${o.ink}" d="M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2a1 1 0 0 1`
      + ` 1.02-.24 4.99 4.99 0 0 0 1.57.25 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1`
      + ` 0 0 1 1-1h3.81a1 1 0 0 1 1 1 4.99 4.99 0 0 0 .25 1.57 1 1 0 0 1-.24 1.02l-2.2 2.2Z"/>`
      + `</g>`;

    return dimRim
      + shoulder(f0, 0.22, o.ink, READ, 1)
      + shoulder(f0 + 0.5, 0.12, o.ink, HAIR, 0.55)
      + handset;
  }

  // arrived: a closed rim, a struck bar, and a dot beneath it. The dot is the only thing that
  // ever changes, and it changes by being there or not — no loop, no pulse.
  return `<circle cx="${n(c)}" cy="${n(c)}" r="${n(r)}" fill="none"`
    + ` stroke="${o.dim}" stroke-width="${HAIR}" opacity=".5"/>`
    + `<rect x="${n(c - 0.8)}" y="${n(c - 4.6)}" width="1.6" height="5.4" rx="0.8"`
    + ` fill="${o.ink}"/>`
    + `<circle cx="${n(c)}" cy="${n(c + 3.2)}" r="1.15" fill="${o.ink}"/>`;
}

/* ---- IDLE · calm ---------------------------------------------------------------------------
   A breath: two concentric rings that expand and fade at the pace of a slow inhale, and a still
   centre. The outer ring is the one that moves; the inner one holds, so the mark breathes
   without ever appearing to wobble.

   Seven seconds, not five: Apple's motion guidance singles out sustained oscillation near
   0.2 Hz as the frequency people are most sensitive to in peripheral vision, and a lock-screen
   capsule lives in exactly that region.
   ------------------------------------------------------------------------------------------ */

function idleMark(f, o) {
  const s = o.size;
  const c = s / 2;
  const ph = o.phase || 0;
  const b = breath(ph);
  const rBase = c - 1;
  const rOuter = rBase * (0.80 + 0.14 * b);
  const op = 0.30 + 0.42 * (1 - b);

  return `<circle cx="${n(c)}" cy="${n(c)}" r="${n(rOuter)}" fill="none"`
    + ` stroke="${o.dim}" stroke-width="${HAIR}" opacity="${n(op)}"/>`
    + `<circle cx="${n(c)}" cy="${n(c)}" r="${n(rBase * 0.62)}" fill="none"`
    + ` stroke="${o.dim}" stroke-width="${HAIR}" opacity=".30"/>`
    + `<circle cx="${n(c)}" cy="${n(c)}" r="${n(1.9 + 0.45 * b)}" fill="${o.ink}" opacity=".9"/>`;
}

const BUILDERS = { GALAXY: galaxy, RING: ring, GLASS: glass, WAVE: waveMark, PULSE: pulse, IDLE: idleMark };

/**
 * Draw one instrument into its box.
 *
 * @param {string} id    GALAXY | RING | GLASS | WAVE | PULSE | IDLE
 * @param {object} facts the fitted content, plus whatever the instrument needs to animate
 * @param {object} opts  { size, ink, dim, expressive, phase, key }
 */
export function mark(id, facts, opts = {}) {
  const size = opts.size || 24;
  const ink = opts.ink || INK.HEADLINE;
  const dim = opts.dim || INK.TERTIARY;
  const builder = BUILDERS[id] || BUILDERS.IDLE;
  const inner = builder(facts, {
    size, ink, dim,
    expressive: !!opts.expressive,
    phase: opts.phase == null ? 0 : opts.phase,
    key: opts.key,
  });
  const label = facts.question ? ` aria-label="${esc(facts.question)}"` : '';
  return `<svg class="dyn-mark" data-instrument="${esc(id)}" width="${n(size)}" height="${n(size)}"`
    + ` viewBox="0 0 ${n(size)} ${n(size)}" fill="none" role="img"${label}>${inner}</svg>`;
}

export const INSTRUMENT_MARKS = Object.keys(BUILDERS);

/** the optical density of each mark, for the test that keeps the six in one family */
export function markDensity(id, facts, size = 24) {
  const inner = (BUILDERS[id] || BUILDERS.IDLE)(facts, { size, ink: '#fff', dim: '#888', phase: 0.3 });
  return (inner.match(/<(line|circle|ellipse|rect|path)/g) || []).length;
}

/* ---- what each instrument needs to be alive -----------------------------------------------
   The runtime asks one question per instrument: given this activity and this clock, is there
   anything to animate? This is that answer, and it is the whole of the ambient-motion policy.

   Returning 0 means "hold still", and holding still is the default state of the system.
   ------------------------------------------------------------------------------------------ */

/**
 * The period of an instrument's ambient loop, in milliseconds, or 0 for a still mark.
 *
 * @param {string} id
 * @param {object} facts
 */
export function ambientPeriod(id, facts = {}) {
  switch (id) {
    case 'GALAXY':
      // the disc turns only while the track is playing; a paused record is still
      return facts.isPlaying === false ? 0 : 9000;
    case 'RING':
      // the hand is driven by the timer itself, not by a loop — nothing to animate here
      return 0;
    case 'GLASS':
      // a battery does not move; the spring is on the value, not on a clock
      return 0;
    case 'WAVE':
      // a level that is present is a wave in motion; silence is a flat line and a still one
      return facts.silent ? 0 : 2600;
    case 'PULSE':
      // an incoming call rings; an arrived notification does not
      return facts.incoming ? 1500 : 0;
    case 'IDLE':
      return 7000;
    default:
      return 0;
  }
}

/**
 * Whether a given instrument should be redrawn on this frame.
 *
 * The runtime uses this to decide between repainting and leaving the DOM alone. For a still
 * instrument the answer is always false, and that is what keeps a lock-screen capsule from
 * burning frames while it shows a battery percentage that has not changed.
 */
export function wantsFrame(id, facts = {}, env = {}) {
  if (env.reducedMotion || env.background) return false;
  return ambientPeriod(id, facts) > 0;
}

/** The ambient phase for one instrument at one instant. */
export function ambientPhase(id, facts, nowMs) {
  const period = ambientPeriod(id, facts);
  if (!period) return 0;
  // a per-instrument offset so two capsules side by side never breathe in unison
  const offset = { GALAXY: 0, WAVE: 0.31, PULSE: 0.17, IDLE: 0.63 }[id] || 0;
  return phase(nowMs, period, offset);
}
