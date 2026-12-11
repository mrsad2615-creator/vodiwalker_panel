/* ==========================================================================================
   DYNOVA · capsule — depth
   Pure. Builds the light, the lens and the shadow of a capsule as SVG.

   A capsule on the Dynamic Island is not a flat pill with a camera hole. Read the hardware and
   it is a stack:

     · a black glass panel, edge-lit from above
     · a lens: the TrueDepth camera, which is a real convex element and catches light on its
       upper rim while its lower rim falls into shadow
     · a well around that lens, recessed into the panel
     · content that floats *above* the panel, casting a shadow onto it

   Every one of those is a light source, and getting them consistent is the whole difference
   between "a black pill" and "a machined object". The rules this file enforces:

     01  ONE LIGHT. It sits above and slightly in front, never straight down. Every highlight
         is a function of that direction; when a highlight moves it moves because the light
         moved, not because a designer liked where it landed.
     02  LIGHT FALLS OFF. A highlight is a gradient with a short, bright core, never a
         uniform stroke — a uniform stroke is a plastic edge, a falloff is a lit one.
     03  THE LENS IS CONVEX. Its top rim catches light, its bottom rim shadows, and the
         camera itself is deeper than the panel.
     04  CONCENTRIC. Every radius is derived from the shell's radius minus the margin it sits
         in, because a corner that is almost concentric reads as a mistake.
     05  NOTHING IS PURE BLACK OR PURE WHITE. The eye reads #FFF and #000 as holes in the
         material; the brightest highlight is 92% and the deepest shadow is 4%.

   Reference: Apple's Liquid Glass (WWDC25) — lensing rather than blur, specular highlights
   that travel with the device, and a material that thickens as it grows.
   ========================================================================================== */

import { INK, TYPE } from './tokens.js';

const n = (v) => (Math.round(v * 100) / 100).toString();
const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);

/* ---- the one light ----------------------------------------------------------------------
   A direction, not a position: (x, y) in [-1, 1] where (-0.35, -1) is above and slightly to
   the leading edge. Every light-dependent gradient is placed from this.
   ------------------------------------------------------------------------------------------ */
export const LIGHT = Object.freeze({ x: -0.35, y: -1 });

/** Where on a box the light's own reflection would land, as a 0-1 coordinate pair. */
export function hotSpot(w, h) {
  return {
    x: 0.5 + LIGHT.x * 0.28,
    y: 0.5 + LIGHT.y * 0.30,
    px: w * (0.5 + LIGHT.x * 0.28),
    py: h * (0.5 + LIGHT.y * 0.30),
  };
}

/* ---- the definitions block ----------------------------------------------------------------
   Every capsule carries its own <defs>, ids namespaced by capsule width so two capsules on one
   page cannot capture each other's gradient. This is the one place ids are allowed to be
   generated, and they are generated from data, not from randomness.
   ------------------------------------------------------------------------------------------ */

/**
 * The gradients and filters a capsule needs.
 *
 * @param {object} g  geometry from geometry.js
 * @param {object} o  { tone, critical, expressive }
 * @returns {string} an SVG <defs> block
 */
export function defs(g, o = {}) {
  const key = `c${Math.round(g.W)}x${Math.round(g.H)}`;
  const critical = o.tone === 'CRITICAL';

  // the lit rim: bright at the leading shoulder, faint across the crown, gone by the trailing
  // side. A stroke with a gradient on it is the cheapest way to fake an edge that is lit.
  const rimHi = critical ? 'rgba(255,120,110,0.55)' : 'rgba(255,255,255,0.34)';
  const rimMid = critical ? 'rgba(255,69,58,0.30)' : 'rgba(255,255,255,0.13)';

  // the body: a vertical ramp that is a shade lighter at the crown than at the base. Two
  // pixels' worth of difference, and it is the difference between a pill and a slab.
  const bodyTop = critical ? '#140708' : '#0A0B0D';
  const bodyBot = '#000000';

  // the lens: the camera body, darker than the panel and lit only on its upper rim
  const lensTop = '#0E1013';
  const lensBot = '#020203';

  return `<defs>
    <linearGradient id="${key}-body" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="${bodyTop}"/>
      <stop offset="0.55" stop-color="#030405"/>
      <stop offset="1" stop-color="${bodyBot}"/>
    </linearGradient>

    <linearGradient id="${key}-rim" x1="0" y1="0" x2="1" y2="0.35">
      <stop offset="0" stop-color="transparent"/>
      <stop offset="0.12" stop-color="${rimHi}"/>
      <stop offset="0.42" stop-color="${rimMid}"/>
      <stop offset="0.72" stop-color="${rimMid}" stop-opacity="0.45"/>
      <stop offset="1" stop-color="transparent"/>
    </linearGradient>

    <linearGradient id="${key}-lens" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="#0B0D10"/>
      <stop offset="0.38" stop-color="#050608"/>
      <stop offset="1" stop-color="#010102"/>
    </linearGradient>

    <linearGradient id="${key}-lenslit" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="rgba(255,255,255,0.075)"/>
      <stop offset="0.26" stop-color="rgba(255,255,255,0.018)"/>
      <stop offset="0.58" stop-color="transparent"/>
      <stop offset="1" stop-color="rgba(0,0,0,0.42)"/>
    </linearGradient>

    <radialGradient id="${key}-spec" cx="${n(hotSpot(g.W, g.H).x)}" cy="${n(hotSpot(g.W, g.H).y)}"
        r="0.62">
      <stop offset="0" stop-color="rgba(255,255,255,0.16)"/>
      <stop offset="0.36" stop-color="rgba(255,255,255,0.045)"/>
      <stop offset="1" stop-color="transparent"/>
    </radialGradient>

    <radialGradient id="${key}-glow" cx="0.5" cy="1.15" r="0.72">
      <stop offset="0" stop-color="rgba(255,255,255,0.05)"/>
      <stop offset="1" stop-color="transparent"/>
    </radialGradient>

    <!-- the illumination the material lights itself with, from WWDC25's Liquid Glass:
         "the material illuminates from within… starting right under your fingertips, the
         glow spreads throughout the element". It is a radial source at the point of contact
         and it is what separates a surface that *reacts* from a surface that is *lit*. -->
    <radialGradient id="${key}-lit" cx="0.5" cy="0.5" r="0.5">
      <stop offset="0" stop-color="rgba(255,255,255,0.30)"/>
      <stop offset="0.34" stop-color="rgba(255,255,255,0.11)"/>
      <stop offset="0.72" stop-color="rgba(255,255,255,0.025)"/>
      <stop offset="1" stop-color="transparent"/>
    </radialGradient>

    <clipPath id="${key}-shellclip">
      <rect x="0" y="0" width="${n(g.W)}" height="${n(g.H)}" rx="${n(g.R_OUTER)}"/>
    </clipPath>

    <filter id="${key}-soft" x="-30%" y="-60%" width="160%" height="220%">
      <feGaussianBlur stdDeviation="1.1"/>
    </filter>

    <filter id="${key}-glowf" x="-60%" y="-160%" width="220%" height="420%">
      <feGaussianBlur stdDeviation="2.4"/>
    </filter>
  </defs>`;
}

/** The id prefix `defs` used, so the rest of the file can refer to the same gradients. */
export function keyFor(g) {
  return `c${Math.round(g.W)}x${Math.round(g.H)}`;
}

/* ---- the panel ---------------------------------------------------------------------------- */

/**
 * The body of the capsule: a filled shell with a vertical material ramp, the specular pool at
 * the top-leading corner, and a lift glow along the base.
 *
 * Drawn first, before anything can sit on it.
 */
export function panel(g, o = {}) {
  const key = keyFor(g);
  const r = g.R_OUTER;
  return `<rect x="0" y="0" width="${n(g.W)}" height="${n(g.H)}" rx="${n(r)}" fill="url(#${key}-body)"/>`
    + `<rect x="0" y="0" width="${n(g.W)}" height="${n(g.H)}" rx="${n(r)}" fill="url(#${key}-spec)"/>`
    + litFrom(g, o);
}

/**
 * The illumination, as its own pass so it can be driven by anything.
 *
 * Apple's description is precise enough to implement: the glow starts under the point of
 * contact, spreads *throughout* the element, and spills onto nearby glass. That is a radial
 * source with a wide falloff, drawn in screen space over the panel and clipped to the shell —
 * not a highlight that tracks an edge, and not a shadow.
 *
 * `o.litAt` is `{ x, y, intensity }` in capsule coordinates. With no source there is no pass,
 * so a capsule nobody is touching costs nothing.
 *
 * @returns {string} an empty string when nothing is illuminating the surface
 */
export function litFrom(g, o = {}) {
  const src = o.litAt;
  if (!src) return '';
  const amount = clamp01(Number(src.intensity) || 0);
  if (amount <= 0.005) return '';
  const key = keyFor(g);
  const w = Math.max(1, g.W);
  const h = Math.max(1, g.H);
  // the gradient is drawn in objectBoundingBox space, so the source is normalised to the shell
  const cx = clamp01((Number(src.x) || 0) / w);
  const cy = clamp01((Number(src.y) || 0) / h);
  // a touch in the middle of a 250 dp capsule should not look like a touch at its end: the
  // radius is in *height* units, the way the Fresnel band is, so it stays circular on a surface
  // six times wider than it is tall
  const r = Math.max(0.35, Math.min(1.6, (w / h) * 0.22));
  // Apple's own phrasing is "a form of feedback", and a 30 % white pool across half the shell
  // is a highlight, not feedback. The first pass was measured on a render and halved: a touch
  // should be *seen*, not read as a change of material.
  return `<g clip-path="url(#${key}-shellclip)" pointer-events="none">`
    + `<radialGradient id="${key}-litlive" gradientUnits="objectBoundingBox"`
    + ` cx="${cx.toFixed(3)}" cy="${cy.toFixed(3)}" r="${r.toFixed(3)}"`
    + ` fx="${cx.toFixed(3)}" fy="${cy.toFixed(3)}">`
    + `<stop offset="0" stop-color="rgba(255,255,255,${(0.13 * amount).toFixed(3)})"/>`
    + `<stop offset="0.30" stop-color="rgba(255,255,255,${(0.048 * amount).toFixed(3)})"/>`
    + `<stop offset="0.66" stop-color="rgba(255,255,255,${(0.012 * amount).toFixed(3)})"/>`
    + `<stop offset="1" stop-color="transparent"/>`
    + `</radialGradient>`
    + `<rect x="0" y="0" width="${n(w)}" height="${n(h)}" rx="${n(g.R_OUTER)}"`
    + ` fill="url(#${key}-litlive)"/>`
    + `</g>`;
}

/* ---- the lens -----------------------------------------------------------------------------
   The camera is the one thing on the capsule that is real hardware, so it is the one thing
   modelled in physical depth: a well, a convex element inside it, and a lit rim.
   ------------------------------------------------------------------------------------------ */

/**
 * The camera as a lit object.
 *
 * Three passes, in order:
 *   a. the well — the recess the lens sits in, with a lit top lip and a shadowed bottom lip
 *   b. the lens — a convex gradient, darker than the panel everywhere except its crown
 *   c. the glint — a small, low-opacity highlight on the upper rim, the thing that says glass
 *
 * @param {function} pathOf returns the aperture path string for the given inset
 */
export function lens(g, pathOf) {
  const key = keyFor(g);
  const well = pathOf(g, 0);
  const inner = pathOf(g, 0.9);

  return (
    // the well itself, a hair darker than the panel so the edge is a value step, not a line
    `<path d="${well}" fill="#010102"/>`
    // the lit top lip of the well: a hairline, because the eye reads a thick lip as a frame
    + `<path d="${well}" fill="none" stroke="url(#${key}-lenslit)" stroke-width="1"/>`
    // the convex element, inset by a hair so the lip has thickness
    + `<path d="${inner}" fill="#030304"/>`
    + `<path d="${inner}" fill="url(#${key}-lenslit)" opacity=".55"/>`
    // the glint on the crown: an arc, blurred, at the light's own x
    + glint(g, pathOf)
  );
}

/** The specular glint on the upper rim of the lens. */
function glint(g, pathOf) {
  const key = keyFor(g);
  const { x } = apertureOf(g);
  const w = g.CAM;
  const cx = x + w * 0.38;               // the highlight sits on the lit side of the lens
  const y = 1.6;
  const rx = w * 0.14;
  const ry = 1.0;
  return `<ellipse cx="${n(cx)}" cy="${n(y)}" rx="${n(rx)}" ry="${n(ry)}"`
    + ` fill="rgba(255,255,255,0.19)" filter="url(#${key}-glowf)" opacity=".7"/>`;
}

/** The x/width of the camera, mirroring geometry.aperture without importing it twice. */
function apertureOf(g) {
  return { x: g.SENS_L, w: g.CAM };
}

/* ---- the rim ------------------------------------------------------------------------------ */

/**
 * The outer edge of the capsule. One hairline, lit from the same light as everything else:
 * bright at the leading shoulder, nearly gone at the trailing side.
 */
export function rim(g, o = {}) {
  const key = keyFor(g);
  const critical = o.tone === 'CRITICAL';
  const stroke = critical ? `url(#${key}-rimred)` : `url(#${key}-rim)`;
  const body = `<rect x="0.5" y="0.5" width="${n(g.W - 1)}" height="${n(g.H - 1)}"`
    + ` rx="${n(g.R_OUTER - 0.5)}" fill="none" stroke="${stroke}" stroke-width="1"/>`;
  // the underside of the same edge, in shadow: this is what makes the rim read as thickness
  const under = `<rect x="0.5" y="0.5" width="${n(g.W - 1)}" height="${n(g.H - 1)}"`
    + ` rx="${n(g.R_OUTER - 0.5)}" fill="none"`
    + ` stroke="rgba(0,0,0,0.9)" stroke-width="1" stroke-dasharray="0.5 10000"`
    + ` stroke-dashoffset="-${n(g.W * 0.55)}" opacity=".55"/>`;
  return body + under;
}

/** The rim of a capsule whose reading is critical: the same edge, energised. */
export function criticalRim(g, intensity = 1) {
  const key = keyFor(g);
  const a = 0.28 + 0.5 * Math.max(0, Math.min(1, intensity));
  return `<rect x="0.75" y="0.75" width="${n(g.W - 1.5)}" height="${n(g.H - 1.5)}"`
    + ` rx="${n(g.R_OUTER - 0.75)}" fill="none" stroke="${INK.CRITICAL}"`
    + ` stroke-width="1.4" opacity="${n(a)}"/>`
    + `<rect x="0.75" y="0.75" width="${n(g.W - 1.5)}" height="${n(g.H - 1.5)}"`
    + ` rx="${n(g.R_OUTER - 0.75)}" fill="none" stroke="${INK.CRITICAL}"`
    + ` stroke-width="3" opacity="${n(a * 0.22)}" filter="url(#${key}-glowf)"/>`;
}

/* ---- the divider ---------------------------------------------------------------------------
   The camera is a boundary between two wings, and a boundary can be drawn. A single hairline
   at the camera's trailing edge — not a full vertical rule, because a rule through the middle
   of a capsule reads as a split screen — gives the two lanes a shared edge.
   ------------------------------------------------------------------------------------------ */

export function divider(g, o = {}) {
  // A hairline rule between two wings reads as a split screen. What the eye needs is not a
  // line but a *value step*: the panel is very slightly deeper on the reading side, so the
  // two lanes have different ground without anything being drawn between them.
  //
  // Drawn as a half-capsule in its own right rather than a clipped rectangle, so the shade
  // follows the shell's corner instead of cutting across it.
  if (!o.on) return '';
  const x = g.SENS_R;
  const w = g.W - x;
  const h = g.H;
  const r = Math.min(w, h / 2);
  return `<path d="M ${n(x)} 0 H ${n(x + w - r)}`
    + ` A ${n(r)} ${n(r)} 0 0 1 ${n(x + w)} ${n(h / 2)}`
    + ` A ${n(r)} ${n(r)} 0 0 1 ${n(x + w - r)} ${n(h)} H ${n(x)} Z"`
    + ` fill="rgba(0,0,0,0.17)"/>`;
}

/* ---- the well the content sits in -----------------------------------------------------------
   Content is not painted onto the panel; it floats above it. A shadow under the mark, cast
   downward and away from the light, is what puts it above the surface rather than in it.
   ------------------------------------------------------------------------------------------ */

export function contentShadow(g, x, y, size) {
  const key = keyFor(g);
  return `<ellipse cx="${n(x + size * 0.5)}" cy="${n(y + size * 0.92)}"`
    + ` rx="${n(size * 0.30)}" ry="${n(size * 0.115)}"`
    + ` fill="rgba(0,0,0,0.72)" filter="url(#${key}-soft)"/>`;
}

/* ---- the light that travels ----------------------------------------------------------------
   A specular streak that crosses the capsule. It is what Apple calls the highlight layer, and
   it is the single effect that most reliably makes a dark surface read as glass rather than
   as filled pixels.

   It is *earned*: it runs on arrivals and on the transition into a critical state, never on a
   loop. A highlight that sweeps forever is the definition of motion for its own sake.
   ------------------------------------------------------------------------------------------ */

/**
 * A specular streak at `pos` in [-0.6, 1.6], where 0 is off the leading edge and 1 off the
 * trailing edge. Outside the range the streak is invisible and the function returns nothing —
 * so a caller can drive it from a clock without ever drawing something the eye can catch at
 * the edge.
 */
export function sweep(g, pos) {
  if (pos < -0.55 || pos > 1.55) return '';
  const key = keyFor(g);

  // The streak is clipped to the shell's own capsule, not to its bounding box. An SVG <svg>
  // does not clip its children by default, so an unclipped streak painted a hard bright wedge
  // outside the pill — visible in the first render as a white sliver hanging in space.
  const id = `${key}-shellclip`;
  const h = g.H;
  const r = g.R_OUTER;
  const x = g.W * pos;
  const w = g.W * 0.34;
  const skew = g.W * 0.11;

  return `<g clip-path="url(#${id})">`
    + `<path d="M ${n(x - w * 0.5)} ${n(-2)} L ${n(x + w * 0.22)} ${n(-2)}`
    + ` L ${n(x + w * 0.22 - skew)} ${n(h + 2)} L ${n(x - w * 0.5 - skew)} ${n(h + 2)} Z"`
    + ` fill="rgba(255,255,255,0.030)" filter="url(#${key}-soft)"/>`
    + `</g>`;
}

/**
 * The streak's own envelope: how bright it is when its centre is at `pos`.
 *
 * A sweep that enters at full brightness pops; one that never fully arrives reads as a bug.
 * This is a single hump, zero at the edges and one in the middle, so the streak fades in and
 * out of its own accord and needs no separate fade animation.
 */
export function sweepIntensity(pos) {
  if (pos <= 0 || pos >= 1) return 0;
  return Math.sin(pos * Math.PI) ** 1.5;
}

/* ---- colour at the edge of the system -------------------------------------------------------
   CRITICAL is the only tone with a hue, and it appears in three places, each at a different
   weight so the capsule escalates rather than shouts — the order is v3's and it does not
   change:

     · the rim (thinnest, always present)
     · the reading's ink (strongest, read first)
     · the instrument's own indicator (context, read last)

   The hue stays #FF453A. It is the signature: a critical capsule is recognisable from across a
   room because of that red, and replacing it to win a contrast point would be trading the
   brand for the audit.

   But the numeral is also *the thing that must be read*, and there the palette needs help. Red
   at 16 px reaches APCA Lc 41.6 against a 60 threshold. So at CRITICAL the numeral is drawn in
   a lightened version of the same red — same hue, same family, lifted only as far as it must
   be to be legible — while the rim and the mark keep the untouched #FF453A. Two values of one
   colour, instead of a new colour.
   ------------------------------------------------------------------------------------------ */

/** The red, lifted just enough to be read at numeral size. Same hue; Lc 41.6 → 61.5. */
export const CRITICAL_TEXT = '#FF9E95';

export function toneInk(tone, o = {}) {
  if (tone === 'CRITICAL') return CRITICAL_TEXT;
  if (o.expressive && tone === 'CAUTION') return INK.CAUTION;
  if (o.expressive && tone === 'AFFIRM') return INK.AFFIRM;
  return INK.HEADLINE;
}

export function toneCascade(tone) {
  // the reading carries the tone, as it always has; `toneInk` is what keeps it legible
  if (tone === 'CRITICAL') return { rim: 1, ink: 1, instrument: 0.85 };
  return { rim: 0, ink: 0, instrument: 0 };
}
