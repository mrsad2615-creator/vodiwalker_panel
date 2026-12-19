/**
 * Render-pure geometry for the flagship room scenes.
 *
 * Scenes are drawn from local data on every render, so nothing here may depend
 * on Math.random or the clock: the same notes, tasks or settings always produce
 * the same picture (stable snapshots, no flicker between renders).
 */

export type Point = readonly [number, number];

/** All scenes share one 200×172 drawing board with the focal point centred. */
export const SCENE_W = 200;
export const SCENE_H = 172;

/**
 * FNV-1a 32-bit hash with a murmur3 finaliser: a stable, well-spread seed from
 * an id. The finaliser matters: ids that differ only in their last character
 * (note_…1, note_…2) differ by a multiple of the FNV prime, and 16777619 mod 360
 * is 179 — without avalanche, consecutive notes land on opposite sides of a
 * circle and the whole sky collapses onto one line.
 */
export function hashString(input: string): number {
  let hash = 2166136261;
  for (let index = 0; index < input.length; index += 1) {
    hash ^= input.charCodeAt(index);
    hash = Math.imul(hash, 16777619);
  }
  hash ^= hash >>> 16;
  hash = Math.imul(hash, 0x85ebca6b);
  hash ^= hash >>> 13;
  hash = Math.imul(hash, 0xc2b2ae35);
  hash ^= hash >>> 16;
  return hash >>> 0;
}

/** Mulberry32: a small deterministic generator for decorative dust. */
export function seeded(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 1831565813) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Two decimals are plenty for SVG and keep the markup small. */
export function r2(value: number): number {
  return Math.round(value * 100) / 100;
}

export function clamp01(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.min(1, Math.max(0, value));
}

/** Polar point where 0° is twelve o'clock and angles grow clockwise. */
export function polar(cx: number, cy: number, radius: number, degrees: number): Point {
  const radians = ((degrees - 90) * Math.PI) / 180;
  return [r2(cx + radius * Math.cos(radians)), r2(cy + radius * Math.sin(radians))];
}

export function distance(a: Point, b: Point): number {
  return Math.hypot(a[0] - b[0], a[1] - b[1]);
}

/** Point on a cubic Bézier segment. */
export function cubicPoint(p0: Point, p1: Point, p2: Point, p3: Point, t: number): Point {
  const u = 1 - t;
  const x = u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0];
  const y = u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1];
  return [r2(x), r2(y)];
}

/** Tangent angle (degrees, SVG convention) of a cubic Bézier segment. */
export function cubicAngle(p0: Point, p1: Point, p2: Point, p3: Point, t: number): number {
  const u = 1 - t;
  const dx = 3 * u * u * (p1[0] - p0[0]) + 6 * u * t * (p2[0] - p1[0]) + 3 * t * t * (p3[0] - p2[0]);
  const dy = 3 * u * u * (p1[1] - p0[1]) + 6 * u * t * (p2[1] - p1[1]) + 3 * t * t * (p3[1] - p2[1]);
  return (Math.atan2(dy, dx) * 180) / Math.PI;
}

/** Decorative dust: identical on every render for the same seed. */
export function dustField(seed: number, count: number, box: { x0: number; y0: number; x1: number; y1: number }) {
  const next = seeded(seed);
  return Array.from({ length: count }, (_, index) => ({
    key: index,
    x: r2(box.x0 + next() * (box.x1 - box.x0)),
    y: r2(box.y0 + next() * (box.y1 - box.y0)),
    r: r2(0.45 + next() * 0.75),
    /** Seconds; spreads the twinkle so the field never pulses in unison. */
    delay: r2(next() * 5),
  }));
}

/** React ids (`«r1»`, `:r1:`) are not valid inside url(#…); keep [\w-] only. */
export function svgSafeId(id: string): string {
  return `scene-${id.replace(/[^A-Za-z0-9_-]/g, '')}`;
}
