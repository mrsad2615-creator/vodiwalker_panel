/* ==========================================================================================
   DYNOVA · capsule — geometry

   Pure. No DOM, no clock, no store. Every function is total: give it a width and it answers,
   whatever the width. This is the module the whole design rests on, so it is the module that
   gets tested first.

   The one law: content hugs the camera, margin comes off the outer rim.
   Apple: "Keep content as narrow as possible and ensure it's snug against the TrueDepth
   camera... don't add padding between content and the TrueDepth camera."
   ========================================================================================== */

import { G } from './tokens.js';

const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);

/**
 * The layout of one capsule.
 *
 * Returns the outer shell, the camera aperture, and the two wings that are allowed to hold
 * content. The wings are equal by construction — Apple asks for "similarly sized views for
 * both leading and trailing elements", and an asymmetric capsule reads as a mistake.
 *
 * @param {number} width  the shell's width in dp
 * @param {number} height the shell's height in dp
 * @param {number} camera the camera aperture's width in dp
 */
export function geometry(width, height = G.H, camera = G.CAMERA) {
  const W = clamp(Number(width) || G.DEFAULT_W, G.MIN_W, G.MAX_W);
  const H = clamp(Number(height) || G.H, 28, 56);

  // the aperture can never eat more than the shell, and never less than a thumb of bezel
  const CAM = clamp(Number(camera) || G.CAMERA, 0, W - 2 * G.MARK_MIN);

  const SENS_L = (W - CAM) / 2;
  const SENS_R = SENS_L + CAM;

  // margin is taken from the outer rim only: the camera side is flush
  const WING_L = Math.max(0, SENS_L - G.PAD_OUTER);
  const WING_R = Math.max(0, W - G.PAD_OUTER - SENS_R);

  const R_OUTER = H / 2;
  // concentric: an inner rounded rect that sits PAD inside the outer one needs R - PAD
  const R_INNER = Math.max(1, R_OUTER - G.PAD_OUTER);
  // the mark's own corner, concentric with the shell it sits in
  const markSize = clamp(Math.round(H - 12), G.MARK_MIN, G.MARK);
  const MARK_R = Math.max(2, Math.round(markSize / 2 - (G.PAD_OUTER - 4)));

  return {
    W, H, CAM, SENS_L, SENS_R, WING_L, WING_R,
    R_OUTER, R_INNER, MARK: markSize, MARK_R,
    PAD_OUTER: G.PAD_OUTER,
    PAD_CAMERA: G.PAD_CAMERA,
    // How much of the wing is usable for type once the mark is placed. The mark is allowed to
    // shrink to MARK_MIN before the label is abandoned: a 24 px mark beside "Mi" is spending
    // the whole wing to say almost nothing.
    TEXT_L: Math.max(0, WING_L - markSize - 4),
    TEXT_L_MIN: Math.max(0, WING_L - G.MARK_MIN - 4),
    TEXT_R: WING_R,
    balanced: Math.abs(WING_L - WING_R) < 0.5,
    limited: W <= G.MIN_W + 4,
  };
}

/**
 * The narrowest the capsule may become while still carrying its content.
 *
 * A capsule is not allowed to clip a value; it is allowed to drop things. This says how much
 * room the things that survived actually need, which is what a caller compares against the
 * space it has been given.
 */
export function requiredWidth(parts, camera = G.CAMERA) {
  const mark = parts.mark === false ? 0 : G.MARK;
  const text = Number(parts.textPx) || 0;
  const gap = parts.mark === false || text === 0 ? 0 : 4;
  const content = mark + gap + text;
  return Math.ceil(Math.max(G.MIN_W, content * 2 + camera + 2 * G.PAD_OUTER));
}

/**
 * How many characters of a given size fit in a given number of px.
 *
 * Deliberately conservative and deliberately not clever: the capsule must never clip a
 * number, because a clipped number reads as a different number. At 13 px the widest common
 * digit in a tabular face is about 0.62 em; we use 0.64 and take a character off the answer.
 */
export function fitChars(px, fontSize = 13, tabular = true) {
  if (!(px > 0)) return 0;
  const per = fontSize * (tabular ? 0.64 : 0.58);
  // Rounded, not floored, and with a sub-pixel tolerance: five tabular characters at 16 px
  // measure 46.330 px against a 46.330 px budget, and flooring 4.9999999 silently dropped a
  // legitimate reading. Half a pixel of overhang is antialiasing, not an overflow.
  const raw = px / per;
  return Math.max(0, Math.round(raw + 1e-6));
}

/**
 * Where the type baseline sits, given the shell height.
 *
 * One line, vertically centred, corrected for the fact that a font's optical centre is above
 * its em box centre. The capsule has exactly one line to place, so this is the whole of
 * vertical layout.
 */
export function baselineY(H) {
  return H / 2 + (H / 2 - G.PAD_OUTER) * 0.12;
}

/**
 * The aperture's own shape.
 *
 * The camera is not a rectangle: Apple matches the island's rounded corner to the TrueDepth
 * camera, which is a capsule of the same radius as the shell. Drawing it as a rectangle with
 * square ends is the single most obvious tell that a capsule is a mock-up.
 */
export function aperture(g) {
  return { x: g.SENS_L, w: g.CAM, r: g.R_OUTER };
}
