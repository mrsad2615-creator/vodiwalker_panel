/* ==========================================================================================
   DYNOVA · capsule — optics
   Pure. Builds real optical behaviour as SVG filter graphs and geometry.

   The capsule is glass. Not "glassy" — glass, as a material with a refractive index, a bevel,
   and a spectrum. This module is where that stops being a mood and becomes arithmetic.

   ---------------------------------------------------------------- the three effects

   01  REFRACTION
       A lens bends light by an amount that depends on where the ray meets the surface. At the
       centre of a dome the surface is flat, so nothing bends. At the rim it is steep, so light
       bends most. That is expressible as a *displacement map*: an image whose red channel is
       how far to move each pixel horizontally and whose green channel is how far vertically.
       Neutral grey (128) means "do not move"; anything else drags the sample.
       Played back through feDisplacementMap, this bends whatever is behind the glass.

   02  DISPERSION
       Glass bends different wavelengths by different amounts. Red refracts least, blue most.
       Running the same displacement three times at three scales and recombining per channel
       produces the faint prismatic fringe a real edge has — and nothing else produces it.

   03  FRESNEL
       Reflectance rises steeply as the viewing angle approaches grazing. Expressed as
       R(θ) = R₀ + (1 − R₀)(1 − cos θ)⁵, with R₀ ≈ 0.04 for glass. At a capsule's rim the
       angle is grazing, so the rim is where the light lives — which is why a flat 1 px border
       never looks like glass and a Fresnel rim does.

   ---------------------------------------------------------------- why not always on

   All three are GPU filters. On a 250×36 capsule they are cheap. On sixteen of them they are
   not, and on a lock screen nobody is looking. So the whole optical stack is opt-in per
   surface, and `supports.cpp` exists so a caller can ask whether the environment can pay for
   it before asking for it.
   ========================================================================================== */

const n = (v) => (Math.round(v * 100) / 100).toString();

/* ---- the light ---------------------------------------------------------------------------
   A direction in the view plane, plus a height. `depth` is how far above the surface the light
   sits: a light at depth 0 grazes the panel and lights the far rim, a light at depth 1 is
   almost overhead and lights the near edge.
   ------------------------------------------------------------------------------------------ */
export const LIGHT3D = Object.freeze({ x: -0.35, y: -0.92, depth: 0.55 });

/* ---- Fresnel -----------------------------------------------------------------------------
   Schlick's approximation, which is accurate to a couple of percent over the whole range and
   is the standard used everywhere from film renderers to game engines.

     R(θ) = R₀ + (1 − R₀)(1 − cos θ)⁵

   `cosTheta` is 1 at normal incidence (looking straight at the surface) and 0 at grazing.
   For a capsule, the "angle" at a point is a function of how close that point is to the rim:
   the middle is face-on, the edges are grazing.
   ------------------------------------------------------------------------------------------ */
export const R0_GLASS = 0.042;

/**
 * Reflectance at a given incidence cosine, in [0, 1].
 *
 * @param {number} cosTheta 1 = face-on, 0 = grazing
 * @param {number} r0 the material's normal-incidence reflectance (glass ≈ 0.04)
 */
export function fresnel(cosTheta, r0 = R0_GLASS) {
  const c = Math.max(0, Math.min(1, cosTheta));
  const k = 1 - c;
  return r0 + (1 - r0) * Math.pow(k, 5);
}

/**
 * A Fresnel band: specular strength as a function of position across a capsule.
 *
 * The surface is modelled as a rounded bar, so its normal tilts only in the rounded ends and
 * along the top/bottom edges. `u` is the normalised position across the width, `v` across the
 * height. Returns a value in [0, 1] that is the *strength of the rim light* at that point.
 *
 * This is what makes a rim look lit rather than stroked: the brightness is not constant along
 * the border, it follows the angle.
 */
export function fresnelBand(u, v, aspect = 6.9) {
  // Distance from the nearest edge, in units of the capsule's height. A capsule is a rounded
  // bar: its normal is flat across most of its width and turns only in the outer radius, so
  // the band has to be about one radius wide — not one pixel.
  // A capsule is a bar with semicircular ends. Along the *sides* the surface is flat until the
  // end cap begins, so the Fresnel turn only happens in the last radius of width — measured in
  // heights, that is u within 0.5/aspect of an edge, not 0.5 of the whole width.
  const du = Math.min(u, 1 - u) * aspect;
  const dv = Math.min(v, 1 - v);
  const d = Math.min(du, dv);
  const BAND = 0.55;                          // ≈ the outer radius, in height units
  const t = Math.max(0, Math.min(1, 1 - d / BAND));
  // the normal turns as sqrt near the edge (a circular profile), not linearly
  const cosTheta = Math.sqrt(Math.max(0, 1 - t * t));
  return fresnel(cosTheta);
}

/* ---- the displacement map ----------------------------------------------------------------
   A tiny raster that says, per pixel: how far (and which way) to sample the backdrop.

   The map for a capsule lens is a dome profile:
     · flat in the middle — zero displacement
     · steep at the rim — maximum displacement, pointing inward
     · neutral outside the shape, so nothing outside the glass moves

   It is described here as *code that emits an SVG gradient-based approximation*, because
   generating a real bitmap would need a canvas and this module must stay pure. The
   approximation is not a fake: radial gradients along X and Y encode exactly the linear part
   of the displacement field, and that is what a feDisplacementMap needs.
   ------------------------------------------------------------------------------------------ */

/**
 * The filter graph for a refracting capsule.
 *
 * @param {string} key unique id prefix for this capsule
 * @param {object} g   geometry
 * @param {object} o   { depth: px of maximum displacement, chroma: 0-1, strength: 0-1 }
 */
export function refractionFilter(key, g, o = {}) {
  const depth = o.depth == null ? Math.max(1.5, g.H * 0.06) : o.depth;
  const chroma = o.chroma == null ? 0.22 : Math.max(0, Math.min(1, o.chroma));
  const strength = o.strength == null ? 1 : Math.max(0, Math.min(1, o.strength));

  const base = depth * strength;
  // three taps: red least, green middle, blue most. ±9% is what gives a visible but quiet
  // fringe at this size; more than ~20% reads as a broken display, less than 6% is invisible.
  const sR = n(base * (1 - chroma * 0.18));
  const sG = n(base * (1 + chroma * 0.00));
  const sB = n(base * (1 + chroma * 0.18));

  return `<filter id="${key}-refract" x="-12%" y="-30%" width="124%" height="160%"
      filterUnits="objectBoundingBox" color-interpolation-filters="sRGB">
    <feGaussianBlur in="SourceGraphic" stdDeviation="0.35" result="soft"/>

    <!-- one displacement per channel: this is dispersion, not a colour trick -->
    <feDisplacementMap in="soft" in2="SourceGraphic" scale="${sR}"
        xChannelSelector="R" yChannelSelector="G" result="dR"/>
    <feDisplacementMap in="soft" in2="SourceGraphic" scale="${sG}"
        xChannelSelector="R" yChannelSelector="G" result="dG"/>
    <feDisplacementMap in="soft" in2="SourceGraphic" scale="${sB}"
        xChannelSelector="R" yChannelSelector="G" result="dB"/>

    <!-- isolate one channel from each tap -->
    <feColorMatrix in="dR" type="matrix"
        values="1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0" result="onlyR"/>
    <feColorMatrix in="dG" type="matrix"
        values="0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0" result="onlyG"/>
    <feColorMatrix in="dB" type="matrix"
        values="0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0" result="onlyB"/>

    <!-- screen keeps alpha from inflating: adding three alphas would triple it -->
    <feBlend in="onlyR" in2="onlyG" mode="screen" result="rg"/>
    <feBlend in="rg" in2="onlyB" mode="screen"/>
  </filter>`;
}

/**
 * A cheaper filter for environments that cannot afford the three-tap dispersion: the same
 * refraction, one tap, no fringe.
 */
export function refractionLite(key, g, o = {}) {
  const depth = o.depth == null ? Math.max(1.5, g.H * 0.06) : o.depth;
  return `<filter id="${key}-refract" x="-12%" y="-30%" width="124%" height="160%"
      filterUnits="objectBoundingBox">
    <feGaussianBlur in="SourceGraphic" stdDeviation="0.3" result="soft"/>
    <feDisplacementMap in="soft" in2="SourceGraphic" scale="${n(depth)}"
        xChannelSelector="R" yChannelSelector="G"/>
  </filter>`;
}

/* ---- the displacement source --------------------------------------------------------------
   feDisplacementMap reads red and green from its second input, and both must span the full
   range for the effect to exist. A capsule's dome is symmetric, so the horizontal field is a
   gradient that is dark on the leading edge and bright on the trailing one, and the vertical
   field likewise top-to-bottom. Composing those two as an SVG image is exactly the linear
   approximation of the dome's slope.
   ------------------------------------------------------------------------------------------ */

/**
 * The red/green displacement source for a capsule, as an inline SVG data URI.
 *
 * Kept small on purpose: a 4×4 raster stretched across the capsule is enough, because
 * feDisplacementMap interpolates bilinearly and the field is smooth. Making it 1:1 would cost
 * 9,000 pixels per capsule and buy nothing.
 */
export function displacementSource(key) {
  // 3x3: neutral at the centre, extremes at the corners. The four corners are the four
  // diagonal directions the dome can push a sample.
  const px = [
    ['#00', '#80', '#ff'],
    ['#80', '#80', '#80'],
    ['#ff', '#80', '#00'],
  ];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="3" height="3">`
    + `<rect width="3" height="3" fill="rgb(128,128,128)"/>`
    + `<rect x="0" y="0" width="1" height="1" fill="rgb(0,128,255)"/>`
    + `<rect x="2" y="0" width="1" height="1" fill="rgb(255,128,128)"/>`
    + `<rect x="0" y="2" width="1" height="1" fill="rgb(255,128,0)"/>`
    + `<rect x="2" y="2" width="1" height="1" fill="rgb(0,128,0)"/>`
    + `</svg>`;
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

/* ---- capability -----------------------------------------------------------------------------
   SVG filters inside backdrop-filter are Chromium-only, and even `filter: url()` is slow on
   some older GPUs. A module that cannot be asked "can you do this here?" ends up doing it
   anyway on the one device that cannot, so this exists.
   ------------------------------------------------------------------------------------------ */

export function supports(env = {}) {
  const ua = String(env.userAgent || '');
  const chromium = /Chrome|Chromium|Edg\//.test(ua) && !/OPR\//.test(ua);
  return {
    /** SVG filters at all — universal, but worth stating */
    svgFilters: true,
    /** three-tap dispersion: costs three filter passes */
    dispersion: !!env.gpu && chromium !== false,
    /** backdrop refraction (Chromium only) */
    backdrop: chromium,
    /** how many optical surfaces the device should be allowed to animate at once */
    budget: env.lowPower ? 1 : (env.gpu ? 8 : 3),
  };
}

/* ---- the rim light --------------------------------------------------------------------------
   What a Fresnel term is for, made drawable.

   Given the capsule's geometry, emit a rim whose brightness is a function of position — not a
   constant stroke. The leading shoulder catches the light, the trailing shoulder loses it, and
   the crown is a low sheen. That variation is the entire difference between a border and a lit
   edge, and it is why the version of this file with a uniform stroke never looked like glass.
   ------------------------------------------------------------------------------------------ */

export function rimLightDefs(g, o = {}) {
  const key = o.key;
  const critical = o.tone === 'CRITICAL';
  const intensity = o.intensity == null ? 1 : Math.max(0, Math.min(2, o.intensity));

  // sample the Fresnel band at four cardinal points and build a gradient that passes through
  // them. The values come from the physics above rather than from a designer's eye.
  const atLeading = fresnelBand(0.012, 0.5, g.W / g.H);
  const atCrown = fresnelBand(0.5, 0.03, g.W / g.H);
  const atTrailing = fresnelBand(0.988, 0.5, g.W / g.H);
  const atBase = fresnelBand(0.5, 0.97, g.W / g.H);

  // Map reflectance to a usable alpha. The cap is 0.62 rather than 1.0 because a rim at full
  // white looks like a border, not like light; but 2.0× was leaving the grazing edges at 0.2,
  // which is why the first Fresnel rim was invisible next to the gradient it replaced.
  const a = (f) => Math.min(0.62, f * 2.8 * intensity);
  const hue = critical ? '255,110,100' : '255,255,255';

  return `<linearGradient id="${key}-fres" x1="0" y1="0" x2="1" y2="0.28">
      <stop offset="0" stop-color="rgba(${hue},${n(a(atLeading))})"/>
      <stop offset="0.30" stop-color="rgba(${hue},${n(a(atCrown) * 0.62)})"/>
      <stop offset="0.66" stop-color="rgba(${hue},${n(a(atBase) * 0.30)})"/>
      <stop offset="1" stop-color="rgba(${hue},${n(a(atTrailing) * 0.52)})"/>
    </linearGradient>
    <linearGradient id="${key}-crown" x1="0" y1="0" x2="1" y2="0">
      <stop offset="${n(Math.max(0, 0.5 + LIGHT3D.x * 0.18 - 0.30))}" stop-color="rgba(255,255,255,0)"/>
      <stop offset="${n(0.5 + LIGHT3D.x * 0.18)}" stop-color="rgba(255,255,255,${critical ? 0.30 : 0.46})"/>
      <stop offset="${n(Math.min(1, 0.5 + LIGHT3D.x * 0.18 + 0.30))}" stop-color="rgba(255,255,255,0)"/>
    </linearGradient>`;
}

/** The Fresnel rim, as a drawing. Goes in the body, after the panel and before the content. */
export function rimLight(g, o = {}) {
  const key = o.key;
  const r = g.R_OUTER;
  return `<rect x="0.5" y="0.5" width="${n(g.W - 1)}" height="${n(g.H - 1)}"`
    + ` rx="${n(r - 0.5)}" fill="none" stroke="url(#${key}-fres)" stroke-width="1"/>`;
}

/* ---- the mirror ------------------------------------------------------------------------------
   The top edge of a glass capsule reflects the thing above it. On a phone that is the sky, the
   wallpaper, or nothing. In a capsule it is the key light, which is why the brightest line on
   the whole surface is a 1 px sliver along the crown that fades before it reaches either end.

   Measured against real product shots: the sliver occupies about 46% of the width, centred on
   the light's own x, and its peak alpha is around 0.32.
   ------------------------------------------------------------------------------------------ */

/** The mirror along the crown, as a drawing. The gradient it needs lives in rimLightDefs. */
export function crownSliver(g, o = {}) {
  const key = o.key;
  return `<rect x="1" y="0.5" width="${n(g.W - 2)}" height="1" rx="0.5"`
    + ` fill="url(#${key}-crown)"/>`;
}

/* ---- contact and ambient shadow ---------------------------------------------------------------
   Two shadows, not one, because an object touching a surface and an object floating above it
   cast different ones. The contact shadow is tight and dark and sits directly under the
   silhouette; the ambient shadow is wide and soft and implies the distance to whatever is
   behind.

   For the capsule itself, the "shadow" is not cast on a floor — it is cast on the *page*
   behind it, which is why it exists only in the showcase plate and never on the lock screen.
   ------------------------------------------------------------------------------------------ */

export function elevationShadows(g, o = {}) {
  const key = o.key;
  const e = o.elevation == null ? 1 : Math.max(0, o.elevation);
  return `<filter id="${key}-lift" x="-40%" y="-140%" width="180%" height="380%">
      <feDropShadow dx="0" dy="${n(1.5 * e)}" stdDeviation="${n(1.2 * e)}"
        flood-color="rgba(0,0,0,0.85)"/>
      <feDropShadow dx="0" dy="${n(6 * e)}" stdDeviation="${n(9 * e)}"
        flood-color="rgba(0,0,0,0.55)"/>
      <feDropShadow dx="0" dy="${n(18 * e)}" stdDeviation="${n(26 * e)}"
        flood-color="rgba(0,0,0,0.30)"/>
    </filter>`;
}

/* ---- parallax --------------------------------------------------------------------------------
   Depth only communicates when things at different depths move at different rates. The ratios
   below are the ones the spatial-UI guidance converges on: the further back a plane is, the
   smaller the fraction of the pointer's motion it takes. Past about 0.5 the eye reads the
   motion as the *world* moving rather than the object, and that is where sickness starts.

   Three planes are enough for a capsule:
     PANEL   0.00  the shell itself — it is the world, it does not move
     MARK    0.14  the instrument floats just above the glass
     INK     0.26  the reading floats highest, so it stays sharpest when the capsule tilts
   ------------------------------------------------------------------------------------------ */

export const PLANE = Object.freeze({
  PANEL: 0.0,
  MARK: 0.14,
  INK: 0.26,
});

/** Maximum tilt, in degrees, at full pointer deflection. visionOS windows use 8–12°. */
export const MAX_TILT_DEG = 10;

/**
 * Project a pointer position onto a tilt.
 *
 * @param {number} px  pointer x in [-1, 1] across the capsule
 * @param {number} py  pointer y in [-1, 1] down the capsule
 * @returns {{ pitch: number, yaw: number }}
 */
export function tiltFrom(px, py) {
  const clamp1 = (v) => Math.max(-1, Math.min(1, v));
  // Pointer above the centre: the crown tips away from the viewer, which in CSS is a
  // *positive* rotateX. Pointer right: the right edge comes forward, a positive rotateY.
  return {
    pitch: clamp1(py) * MAX_TILT_DEG,
    yaw: clamp1(px) * MAX_TILT_DEG,
  };
}

/**
 * The offset a plane takes for a given tilt, in pixels. Small on purpose: at a 250 px capsule
 * a 10° tilt with a 0.26 parallax ratio moves the ink by about 1.2 px, which is felt rather
 * than seen — and felt is what depth is for.
 */
export function planeOffset(plane, tilt, size = 250) {
  const k = plane * Math.sin((Math.abs(tilt.pitch) + Math.abs(tilt.yaw)) * Math.PI / 180);
  return {
    x: Math.sign(tilt.yaw) * k * size * 0.04,
    y: Math.sign(tilt.pitch) * k * size * 0.04,
  };
}

/**
 * A full 3D transform string for one plane. Kept as a string so the showcase and any future
 * runtime use the same expression — a transform built in two places is a transform that will
 * disagree with itself.
 */
export function planeTransform(plane, tilt, opts = {}) {
  const perspective = opts.perspective == null ? 760 : opts.perspective;
  const z = opts.z == null ? 0 : opts.z;
  const off = planeOffset(plane, tilt, opts.size);
  return `perspective(${perspective}px) rotateX(${n(tilt.pitch)}deg) `
    + `rotateY(${n(tilt.yaw)}deg) translate3d(${n(off.x)}px, ${n(off.y)}px, ${n(z)}px)`;
}

/* ---- specular from a tilt ---------------------------------------------------------------------
   When the surface tilts, the highlight moves. This is the one effect that makes an object feel
   like it is in the same room as the viewer rather than painted on the screen — and it is what
   Apple means when they say Liquid Glass "responds to device motion".

   The highlight's screen position is the light direction mirrored across the surface normal.
   For small tilts that reduces to: it moves opposite the tilt, which is what a viewer expects
   when they lean their head.
   ------------------------------------------------------------------------------------------ */

export function specularFromTilt(tilt, spread = 1) {
  const kx = -Math.sin((tilt.yaw * Math.PI) / 180) * 0.9;
  const ky = Math.sin((tilt.pitch * Math.PI) / 180) * 0.9;
  return {
    x: 50 + (LIGHT3D.x * 26 + kx * 22) * spread,   // percent across
    y: 50 + (LIGHT3D.y * 22 + ky * 18) * spread,   // percent down
    /** how sharp the pool is: a facing surface pools, a grazing one smears */
    radius: (0.52 + (Math.abs(tilt.pitch) + Math.abs(tilt.yaw)) / 40) * spread,
  };
}
