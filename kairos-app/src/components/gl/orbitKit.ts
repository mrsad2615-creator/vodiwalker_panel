import { buffer, type Mesh } from './glKit';

/**
 * Home's living orbit (R32): the shaders that only the command stage uses, kept
 * apart from glKit so the Tasks and Habits fields render exactly as before.
 *
 * - SKY: the stage's window onto the time of day — a vertical gradient from the
 *   zenith to a horizon glow (dawn rose, day blue, dusk amber, night indigo)
 *   with one slow light band, faded at the edges so it melts into the card.
 * - ORB: glass planets (fresnel rim, thick-glass body, two speculars, a slow
 *   inner caustic) and the emissive light core (uGlass = 0).
 * - TOWER: the 7/30-day columns as glass towers — a translucent body that
 *   brightens upward, thin lit edges measured in world units, a glowing cap.
 * - MOTE: one point sprite per completed item, drifting inside its lit arc;
 *   positions are computed in the vertex shader from a static seed buffer, so a
 *   frame uploads uniforms only (no per-frame allocation, one draw per ring).
 *
 * Every program writes premultiplied colour, like glKit.
 */

export const SKY_VS = `
attribute vec2 aCorner;
varying vec2 vUv;
void main() { vUv = aCorner * 0.5 + 0.5; gl_Position = vec4(aCorner, 0.9999, 1.0); }`;

export const SKY_FS = `
precision mediump float;
varying vec2 vUv;
uniform vec3 uTop; uniform vec3 uHorizon; uniform vec3 uGlow;
uniform float uGlowX; uniform float uHorizonY; uniform float uAspect; uniform float uTime; uniform float uAlpha;
void main() {
  float y = vUv.y;
  vec3 col = mix(uHorizon, uTop, smoothstep(uHorizonY - 0.15, 0.95, y));
  // The sun or the moon: a round glow in screen space that crosses the window with the clock.
  vec2 d = vec2((vUv.x - uGlowX) * uAspect, y - uHorizonY - 0.08);
  float sun = exp(-dot(d, d) * 6.0);
  col += uGlow * sun * 0.45;
  float bandY = 0.76 + 0.04 * sin(vUv.x * 2.6 + uTime * 0.05) + 0.015 * sin(vUv.x * 7.0 - uTime * 0.08);
  col += uGlow * exp(-pow((y - bandY) * 9.0, 2.0)) * 0.08;
  // A round window, not a box: the sky melts into the card around the orbit.
  vec2 c = vUv - vec2(0.5, 0.46);
  c.x *= uAspect;
  float window = 1.0 - smoothstep(0.24, 0.62, length(c));
  float a = uAlpha * window * (0.6 + 0.4 * sun);
  col = min(pow(max(col, vec3(0.0)), vec3(1.0 / 2.2)), vec3(1.0));
  gl_FragColor = vec4(col * a, a);
}`;

export const ORB_VS = `
attribute vec3 aPos;
uniform mat4 uViewProj; uniform vec3 uScale; uniform vec3 uOffset;
varying vec3 vNormal; varying vec3 vWorld;
void main() {
  vec3 world = aPos * uScale + uOffset;
  vWorld = world;
  vNormal = aPos;
  gl_Position = uViewProj * vec4(world, 1.0);
}`;

export const ORB_FS = `
precision mediump float;
varying vec3 vNormal; varying vec3 vWorld;
uniform vec3 uColor; uniform vec3 uCamPos; uniform vec3 uLight;
uniform float uAlpha; uniform float uGlass; uniform float uEmissive; uniform float uTime;
void main() {
  vec3 n = normalize(vNormal);
  vec3 v = normalize(uCamPos - vWorld);
  vec3 l = normalize(uLight);
  float ndv = max(dot(n, v), 0.0);
  float fres = pow(1.0 - ndv, 3.0);
  float diff = max(dot(n, l), 0.0);
  vec3 h = normalize(l + v);
  float spec = pow(max(dot(n, h), 0.0), 96.0);
  float sheen = pow(max(dot(n, h), 0.0), 10.0) * 0.14;
  float caustic = 0.5 + 0.5 * sin(n.y * 7.0 + n.x * 4.0 + uTime * 0.55);
  vec3 body = uColor * (0.16 + 0.42 * diff) * (0.5 + 0.5 * (1.0 - ndv));
  body += uColor * caustic * 0.07 * uGlass;
  vec3 col = body + uColor * fres * (0.6 + 0.8 * uGlass) + vec3(spec) * (0.35 + 0.65 * uGlass) + vec3(sheen) * uGlass;
  col += uColor * uEmissive * (0.85 + 0.15 * caustic);
  float a = uAlpha * mix(1.0, clamp(0.5 + fres * 0.7 + spec, 0.0, 1.0), uGlass);
  col = min(pow(max(col, vec3(0.0)), vec3(1.0 / 2.2)), vec3(1.0));
  gl_FragColor = vec4(col * a, a);
}`;

export const TOWER_VS = `
attribute vec3 aPos; attribute vec3 aNormal;
uniform mat4 uViewProj; uniform vec3 uScale; uniform vec3 uOffset;
varying vec3 vLocal; varying vec3 vFace; varying vec3 vWorld;
void main() {
  vec3 world = aPos * uScale + uOffset;
  vWorld = world;
  vLocal = aPos;
  vFace = aNormal;
  gl_Position = uViewProj * vec4(world, 1.0);
}`;

export const TOWER_FS = `
precision mediump float;
varying vec3 vLocal; varying vec3 vFace; varying vec3 vWorld;
uniform highp vec3 uScale; uniform vec3 uColor; uniform vec3 uCamPos;
uniform float uAlpha; uniform float uEmissive; uniform float uTopGlow;
void main() {
  vec3 face = abs(vFace);
  vec3 d = vec3((0.5 - abs(vLocal.x)) * uScale.x, min(vLocal.y, 1.0 - vLocal.y) * uScale.y, (0.5 - abs(vLocal.z)) * uScale.z) + face * 10.0;
  float edge = 1.0 - smoothstep(0.0, 0.024, min(d.x, min(d.y, d.z)));
  vec3 n = normalize(vFace);
  float fres = pow(1.0 - abs(dot(n, normalize(uCamPos - vWorld))), 2.0);
  float h = clamp(vLocal.y, 0.0, 1.0);
  float top = step(0.6, vFace.y);
  vec3 col = uColor * (0.1 + 0.38 * h) + uColor * fres * 0.45 + uColor * edge * 0.95 + uColor * top * (0.45 + uTopGlow) + uColor * uEmissive;
  float a = uAlpha * clamp(0.34 + 0.36 * h + edge * 0.6 + top * 0.45 + fres * 0.25, 0.0, 1.0);
  col = min(pow(max(col, vec3(0.0)), vec3(1.0 / 2.2)), vec3(1.0));
  gl_FragColor = vec4(col * a, a);
}`;

export const MOTE_VS = `
attribute float aSeed;
uniform mat4 uViewProj; uniform float uRadius; uniform float uArc; uniform float uY;
uniform float uTime; uniform float uCount; uniform float uPixel; uniform float uSize;
varying float vTwinkle;
float hash(float n) { return fract(sin(n * 12.9898 + 4.1414) * 43758.5453); }
void main() {
  float s = aSeed;
  float along = (s + 0.5) / max(uCount, 1.0) + sin(uTime * (0.18 + hash(s) * 0.3) + hash(s + 3.1) * 6.2831) * 0.35 / max(uCount, 1.0);
  float ang = -1.5707963 + clamp(along, 0.0, 1.0) * uArc;
  float r = uRadius + (hash(s + 7.0) - 0.5) * 0.11 + sin(uTime * 0.6 + s) * 0.012;
  float y = uY + (hash(s + 11.0) - 0.5) * 0.1 + sin(uTime * (0.45 + hash(s + 5.0) * 0.4) + s) * 0.035;
  vec4 clip = uViewProj * vec4(cos(ang) * r, y, sin(ang) * r, 1.0);
  gl_Position = clip;
  gl_PointSize = max(1.5, uPixel * uSize * (0.7 + hash(s + 13.0) * 0.6) / clip.w);
  vTwinkle = 0.62 + 0.38 * sin(uTime * (0.9 + hash(s + 17.0) * 0.8) + s * 2.3);
}`;

export const MOTE_FS = `
precision mediump float;
varying float vTwinkle;
uniform vec3 uColor; uniform float uAlpha;
void main() {
  vec2 d = gl_PointCoord - 0.5;
  float r2 = dot(d, d) * 4.0;
  float a = exp(-r2 * 3.2) * uAlpha * vTwinkle;
  vec3 col = min(pow(uColor, vec3(1.0 / 2.2)) + vec3(0.35) * exp(-r2 * 14.0), vec3(1.0));
  gl_FragColor = vec4(col * a, a);
}`;

/** Seeds 0…n-1 for the mote sprites (drawn as POINTS, `count` of them per ring). */
export function seedMesh(gl: WebGLRenderingContext, n = 48): Mesh {
  const seeds = new Float32Array(n);
  for (let i = 0; i < n; i++) seeds[i] = i;
  return { pos: buffer(gl, seeds), normal: null, angle: null, index: null, count: n, mode: gl.POINTS };
}

/** Linear-light RGB triples for the sky at an hour of the day (0–24), blended between keyframes. */
export interface SkyColors { top: [number, number, number]; horizon: [number, number, number]; glow: [number, number, number]; glowX: number }

type Key = [number, [number, number, number], [number, number, number], [number, number, number]];
// [hour, zenith, horizon, glow] — dark-UI values: the stage stays a night-friendly window even at noon.
const SKY_KEYS: Key[] = [
  [0, [0.004, 0.005, 0.02], [0.018, 0.014, 0.06], [0.12, 0.13, 0.32]],
  [4.5, [0.005, 0.006, 0.026], [0.03, 0.018, 0.07], [0.16, 0.12, 0.3]],
  [6.2, [0.016, 0.02, 0.08], [0.12, 0.045, 0.06], [0.5, 0.26, 0.18]],
  [8.5, [0.02, 0.05, 0.16], [0.06, 0.08, 0.14], [0.32, 0.3, 0.24]],
  [13, [0.018, 0.06, 0.2], [0.05, 0.09, 0.16], [0.3, 0.3, 0.28]],
  [16.5, [0.024, 0.04, 0.14], [0.1, 0.06, 0.08], [0.4, 0.26, 0.18]],
  [18.4, [0.03, 0.016, 0.08], [0.15, 0.05, 0.04], [0.5, 0.22, 0.12]],
  [20.3, [0.008, 0.008, 0.035], [0.05, 0.025, 0.09], [0.24, 0.17, 0.4]],
  [24, [0.004, 0.005, 0.02], [0.018, 0.014, 0.06], [0.12, 0.13, 0.32]],
];

const lerp3 = (out: [number, number, number], a: readonly number[], b: readonly number[], t: number) => {
  out[0] = a[0] + (b[0] - a[0]) * t; out[1] = a[1] + (b[1] - a[1]) * t; out[2] = a[2] + (b[2] - a[2]) * t;
};

export function skyAt(hour: number, out: SkyColors = { top: [0, 0, 0], horizon: [0, 0, 0], glow: [0, 0, 0], glowX: 0.5 }): SkyColors {
  const h = ((hour % 24) + 24) % 24;
  let i = 0;
  while (i < SKY_KEYS.length - 2 && h > SKY_KEYS[i + 1][0]) i++;
  const [h0, t0, z0, g0] = SKY_KEYS[i];
  const [h1, t1, z1, g1] = SKY_KEYS[i + 1];
  const k = Math.min(1, Math.max(0, (h - h0) / Math.max(1e-6, h1 - h0)));
  const s = k * k * (3 - 2 * k);
  lerp3(out.top, t0, t1, s);
  lerp3(out.horizon, z0, z1, s);
  lerp3(out.glow, g0, g1, s);
  // The light source crosses the window: east (right in the sky) at dawn, west at dusk; the moon by night.
  const day = (h - 6) / 13;
  out.glowX = day >= 0 && day <= 1 ? 0.82 - 0.64 * day : 0.3 + 0.4 * (((h + 24 - 19) % 24) / 11);
  return out;
}
