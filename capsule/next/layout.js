/* ==========================================================================================
   DYNOVA · capsule — layout v3.2

   The finding that reshaped this file: at 250 wide with a 125.34 camera, **half the capsule
   is the camera**. The previous layout treated that half as dead space and drew a value on
   the far right of it, which left the eye crossing 125 px of nothing to connect a mark to its
   reading.

   The camera is not a hole to be worked around. It is a fixed boundary at the centre of the
   capsule, and every reading is anchored to it. Two consequences, both taken from how a real
   instrument is laid out rather than from taste:

     · the mark sits against the camera on the left, its shape facing the boundary
     · the reading sits against the camera on the right, not against the outer rim
     · the outer rim is where the *secondary* information goes, if there is any

   Apple's rule still governs the margins — "don't add padding between content and the
   TrueDepth camera" — but the anchor is the camera, not the shell edge.

   v3.2 adds the depth layer. The capsule is no longer a filled rectangle with things drawn on
   it; it is a panel with a lit rim, a recessed lens, a shadow under its content, and a
   specular streak that crosses it on arrival. All of that is CSS-free SVG so it renders at
   any scale and in any rasteriser, and all of it is derived from the single light direction
   in depth.js.
   ========================================================================================== */

import { G, INK, TYPE, FONT } from './tokens.js';
import { geometry, baselineY, aperture } from './geometry.js';
import { content, fit, percent } from './content.js';
import { mark } from './instruments.js';
import * as DEPTH from './depth.js';
import { sweepIntensity } from './depth.js';
import * as OPTICS from './optics.js';

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const n = (v) => (Math.round(v * 100) / 100).toString();

/** The ink a tone earns. Only CRITICAL leaves the greyscale under MONO. */
export function inkFor(tone, expressive = false) {
  return DEPTH.toneInk(tone, { expressive });
}

/** The aperture path, inset by `pad` on every side, as a capsule. */
function aperturePath(g, pad = 0) {
  const { x, w } = aperture(g);
  const h = g.H;
  const r = Math.min(g.R_OUTER, w / 2, h / 2);
  const x0 = x + pad;
  const x1 = x + w - pad;
  const y0 = pad;
  const y1 = h - pad;
  const rr = Math.max(0.5, Math.min(r - pad, (x1 - x0) / 2, (y1 - y0) / 2));
  const straight = (y1 - y0) - 2 * rr;
  return `M ${n(x0 + rr)} ${n(y0)}
          H ${n(x1 - rr)}
          A ${n(rr)} ${n(rr)} 0 0 1 ${n(x1)} ${n(y0 + rr)}
          V ${n(y0 + rr + straight)}
          A ${n(rr)} ${n(rr)} 0 0 1 ${n(x1 - rr)} ${n(y1)}
          H ${n(x0 + rr)}
          A ${n(rr)} ${n(rr)} 0 0 1 ${n(x0)} ${n(y0 + rr)}
          V ${n(y0 + rr)}
          A ${n(rr)} ${n(rr)} 0 0 1 ${n(x0 + rr)} ${n(y0)} Z`;
}

/**
 * One capsule.
 *
 * @param {object} a {
 *   activity, width, height, camera, instrument, expressive, now, isFa,
 *   motion        — { elapsedMs, sweepPos, arrival } for a single frame
 *   animate       — emit the CSS keyframes and hooks the runtime drives
 *   phase         — ambient phase for instruments that breathe or spin
 * }
 */
/**
 * @param {object} a
 *   activity, width, height, camera, instrument, isFa, now, phase, sweepPos, alertLevel,
 *   allowAttention — the surface and its judgement
 *   litAt — `{ x, y, intensity }`, the point the material is being illuminated from. Omitted
 *           by default, because a capsule nobody is touching should cost nothing to draw.
 */
export function capsule(a = {}) {
  const g = geometry(a.width, a.height, a.camera);
  const raw = content(a.activity, { now: a.now });
  // The arbiter's attention budget decides how much the capsule may say; `fit` is what spends it.
  const facts = fit(raw, g, a.allowAttention);
  const instrument = a.instrument || raw.instrument;
  const expressive = !!a.expressive;
  const tone = facts.tone || 'NEUTRAL';
  const critical = tone === 'CRITICAL';
  const isFa = !!a.isFa;
  const ink = DEPTH.toneInk(tone, { expressive });
  const cascade = DEPTH.toneCascade(tone);
  const key = DEPTH.keyFor(g);
  const parts = [];

  // ---- the panel: a material ramp, a specular pool, a lift at the base -------------------
  parts.push(DEPTH.panel(g, { litAt: a.litAt }));

  // ---- the lens: a well with a convex element inside it -----------------------------------
  // Drawn before the content so nothing can ever sit on top of the camera.
  parts.push(DEPTH.lens(g, aperturePath));

  // ---- the boundary between the two wings -------------------------------------------------
  // Only when the reading has moved far enough from the camera that the two lanes read as
  // separate. On a narrow capsule the divider would be the loudest thing on it.
  parts.push(DEPTH.divider(g, { on: !g.limited && g.WING_R > 34 }));

  // ---- the mark: against the camera, facing it -----------------------------------------
  //
  // Below the width where the right wing can hold even one character, the capsule stops being
  // a two-lane surface and becomes Apple's *minimal* presentation: one glyph, optically
  // centred, no reading. That is not a fallback — it is the state the system already defines
  // for a capsule squeezed onto a small screen, and it is honest about what it can say.
  const markSize = g.MARK;
  const minimal = g.WING_R < TYPE.LABEL * 0.58 * 2;
  // The mark sits flush against the camera — that is the HIG rule, and it does not move. The
  // content layer has already refused any label that would have required the mark to yield,
  // because a capsule whose instrument disappeared to make room for a word has traded the one
  // thing that identifies it for the one thing that repeats what the reading already says.
  const markX = minimal
    ? (g.W - markSize) / 2
    : g.SENS_L - g.PAD_CAMERA - markSize - 2;
  const markY = (g.H - markSize) / 2;
  if (markX >= -0.5) {
    // the mark floats above the panel: a shadow underneath is what puts it there
    parts.push(DEPTH.contentShadow(g, Math.max(0, markX), markY + 1, markSize));
    parts.push(`<g transform="translate(${n(Math.max(0, markX))} ${n(markY)})">` +
      mark(instrument, { ...facts, phase: a.phase }, {
        size: markSize, ink, dim: INK.TERTIARY, expressive,
        sweep: a.sweepPos, key,
      }) + `</g>`);
  }

  // ---- the reading: against the camera, right-anchored, tabular ------------------------
  //
  // One size for every *number*, picked by the longest one that can occur (16:00 at five
  // tabular characters). A numeral that changes size as it counts is a capsule that twitches
  // every second. A *word* is a different object: it is set at the smallest size that still
  // holds it, which is why the content layer hands back a size with every text reading.
  const valueSize = facts.valueSize || TYPE.VALUE_LARGE;
  const valueX = g.W - g.PAD_OUTER;          // anchored to the rim so every reading ends on one line
  const valueY = baselineY(g.H);
  if (facts.value && !minimal) {
    const family = valueSize < TYPE.VALUE_LARGE ? (isFa ? FONT.FA : FONT.EN) : FONT.NUM;
    const weight = valueSize < TYPE.VALUE_LARGE ? TYPE.WEIGHT_LABEL : TYPE.WEIGHT_VALUE;
    parts.push(`<text x="${n(valueX)}" y="${n(valueY)}" fill="${ink}"`
      + ` font-family="${esc(family)}" font-size="${valueSize}" font-weight="${weight}"`
      + ` text-anchor="end" dominant-baseline="middle"`
      + ` style="font-variant-numeric:tabular-nums;font-feature-settings:'tnum' 1">`
      + esc(facts.value) + `</text>`);
  }

  // ---- the label: between the mark and the camera --------------------------------------
  //
  // Not under the reading, not beside it — in the gap the mark leaves. It is set at the label
  // size because it is a word, and a word at the reading size would compete with the number
  // that is the actual answer. On a narrow shell this gap does not exist and the content
  // layer has already dropped the label, so the condition here is a guard, not a decision.
  // The gap between the mark and the camera is zero at 250 — the mark ends at 60.3 and the
  // camera starts at 62.3. The only horizontal room a label can use is the strip TEXT_L, which
  // sits to the *left* of the mark: from the outer pad (x=8) to where the mark begins (x=36.3).
  //
  // So the label is start-anchored at the pad and grows toward the mark, and the content layer
  // has already refused any word that does not fit in TEXT_L. Right-anchoring it at the camera
  // — the first attempt — made every label grow leftwards out of the shell entirely.
  if (facts.label && !minimal && g.TEXT_L > 8) {
    const labelX = g.PAD_OUTER;
    const labelY = baselineY(g.H) + 0.5;
    parts.push(`<text x="${n(labelX)}" y="${n(labelY)}" fill="${INK.SECONDARY}"`
      + ` font-family="${esc(isFa ? FONT.FA : FONT.EN)}" font-size="${TYPE.LABEL}"`
      + ` font-weight="${TYPE.WEIGHT_LABEL}" text-anchor="start" dominant-baseline="middle"`
      // full opacity: at .86 the composited colour measured Lc 50.5 against the 60 that
      // 12 px text needs. A label drawn too faint to read is a label that should have been
      // refused by the attention budget instead of drawn badly.
      + `${isFa ? ' direction="rtl"' : ''}>`
      + esc(facts.label) + `</text>`);
  }

  // ---- the note: the outer rim, only if the reading left room --------------------------
  if (facts.note && expressive && !minimal) {
    parts.push(`<text x="${n(valueX)}" y="${n(g.H - 7)}" fill="${INK.TERTIARY}"`
      + ` font-family="${esc(isFa ? FONT.FA : FONT.EN)}" font-size="${TYPE.LABEL}"`
      + ` font-weight="${TYPE.WEIGHT_LABEL}" text-anchor="end" dominant-baseline="middle">`
      + esc(facts.note) + `</text>`);
  }

  // ---- the light that travels ------------------------------------------------------------
  // Only when a sweep is actually inside the shell. When it is not, nothing is emitted —
  // a group at opacity 0 is still a compositing layer.
  if (a.sweepPos != null && sweepIntensity(a.sweepPos) > 0.02) {
    parts.push(`<g opacity="${n(sweepIntensity(a.sweepPos))}">${DEPTH.sweep(g, a.sweepPos)}</g>`);
  }

  // ---- the rim: a Fresnel band, not a stroke ---------------------------------------------
  //
  // The first version drew the rim as a gradient stroke, which is a *guess* at where light
  // lands. This one samples Fresnel reflectance at the four cardinal points of the shell and
  // builds the gradient through those values, so the leading shoulder is bright because the
  // incidence angle there is grazing — which is true — and the crown is a low sheen because
  // the ray meets it almost square — which is also true.
  parts.push(OPTICS.rimLight(g, { key, tone }));
  parts.push(DEPTH.rim(g, { tone }));
  // the crown sliver: the mirror along the top edge, and the brightest single line on the shell
  parts.push(OPTICS.crownSliver(g, { key, critical }));
  if (critical) {
    parts.push(DEPTH.criticalRim(g, a.alertLevel == null ? 1 : a.alertLevel));
  }

  const defs = DEPTH.defs(g, { tone })
    + OPTICS.rimLightDefs(g, { key, tone })
    + OPTICS.refractionFilter(key, g, { depth: g.H * 0.07, chroma: 0.24, strength: a.optics ? 1 : 0.55 });
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" class="dyn-capsule" data-instrument="${esc(instrument)}"`
    + ` data-tone="${esc(tone)}" width="${n(g.W)}" height="${n(g.H)}"`
    + ` viewBox="0 0 ${n(g.W)} ${n(g.H)}" direction="${isFa ? 'rtl' : 'ltr'}"`
    + ` data-presentation="${minimal ? 'MINIMAL' : 'COMPACT'}"`
    + ` data-optics="${a.optics ? 'FULL' : 'LITE'}">`
    + defs
    + parts.join('')
    + `</svg>`;

  return { svg, facts, geometry: g, defs };
}

export { percent };
