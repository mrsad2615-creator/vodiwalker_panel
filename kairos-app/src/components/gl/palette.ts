import { deriveAccent, hexToOklch, normalizeHex, oklchToHex } from '@/lib/theme';
import { hexToLinear, type Vec3 } from './glMath';

/**
 * Colour helpers shared by the 3D scenes (Home's stage, the task map, the
 * habit field). GL and CSS use the same OKLCH numbers, so a pillar and its
 * legend swatch are the same colour in every theme.
 */

/**
 * The accent hue, from the setting itself when given (the root CSS variable is
 * applied by an effect that runs after this render), else from the root.
 */
export function hueOf(accent?: string): number {
  if (accent) {
    try {
      const h = deriveAccent(accent).h;
      if (Number.isFinite(h)) return h;
    } catch { /* fall through to the applied theme */ }
  }
  if (typeof document === 'undefined') return 292;
  const value = Number.parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--accent-h'));
  return Number.isFinite(value) ? value : 292;
}

export const wrapHue = (h: number) => ((h % 360) + 360) % 360;

/** Linear RGB (what the shaders expect) for an OKLCH colour. */
export function oklchLinear(l: number, c: number, h: number): Vec3 {
  return hexToLinear(oklchToHex({ l, c, h: wrapHue(h) }));
}

/** The hue of a stored colour (a habit's own colour, for example); null when it cannot be read. */
export function hueOfColor(color: string | null | undefined): number | null {
  const hex = color ? normalizeHex(color) : null;
  if (!hex) return null;
  const { c, h } = hexToOklch(hex);
  // A grey has no hue worth keeping.
  return c >= 0.02 && Number.isFinite(h) ? h : null;
}
