import type { NavTab } from '@/types/domain';
import { oklchToHex } from './theme';

/**
 * Section signatures — the decorative half of the hybrid palette.
 *
 * KAIROS keeps ONE interactive colour: the user's accent paints every button,
 * input, toggle, focus ring and selected state, in every section. What changes
 * from room to room is the *atmosphere*: each section owns one signature hue,
 * and that hue is only ever used for decoration — the living scene, the
 * backdrop aurora, glows, chart strokes, the eyebrow ink.
 *
 * The twelve hues form one family: identical OKLCH lightness and chroma, only
 * the hue turns. That is what keeps twelve colours feeling like one product
 * instead of twelve apps stitched together (the reason an earlier per-section
 * hue system that recoloured controls was removed).
 *
 * The CSS twin of this table lives in styles/signature.css; a test keeps the
 * two in sync and guards the "decoration only" rule.
 */
export const SIGNATURE_HUES: Record<NavTab, number> = {
  dashboard: 292,
  assistant: 318,
  analytics: 345,
  motivation: 18,
  tasks: 45,
  calendar: 85,
  habits: 150,
  planner: 180,
  projects: 205,
  settings: 225,
  focus: 245,
  knowledge: 268,
  // R21: the two new rooms take the widest gap in the wheel (85 → 150).
  journal: 105,
  reminders: 128,
};

/** Main signature tone: glows, scene strokes, aurora. */
export const SIGNATURE_TONE = { l: 0.74, c: 0.125 } as const;
/** Light ink: the only signature colour allowed on text (eyebrows), AA on the canvas. */
export const SIGNATURE_INK = { l: 0.86, c: 0.07 } as const;
/** Deep tone: shadows and the far aurora layer. */
export const SIGNATURE_DEEP = { l: 0.44, c: 0.085 } as const;

export type SignatureTone = 'tone' | 'ink' | 'deep';

const TONES: Record<SignatureTone, { l: number; c: number }> = {
  tone: SIGNATURE_TONE,
  ink: SIGNATURE_INK,
  deep: SIGNATURE_DEEP,
};

export function signatureHue(section: NavTab): number {
  return SIGNATURE_HUES[section] ?? SIGNATURE_HUES.dashboard;
}

/** sRGB hex of a signature tone (for contrast checks and canvas-free consumers). */
export function signatureHex(section: NavTab, tone: SignatureTone = 'tone'): string {
  const { l, c } = TONES[tone];
  return oklchToHex({ l, c, h: signatureHue(section) });
}

/** Smallest angular distance between two hues, in degrees (0–180). */
export function hueDistance(a: number, b: number): number {
  const d = Math.abs(((a - b) % 360) + 360) % 360;
  return d > 180 ? 360 - d : d;
}
