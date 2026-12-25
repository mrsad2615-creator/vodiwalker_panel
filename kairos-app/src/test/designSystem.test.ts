import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';
import { contrastRatio } from '@/lib/theme';

const ROOT = join(process.cwd(), 'src');
const CSS = readFileSync(join(ROOT, 'styles/design-system.css'), 'utf8');

/**
 * Files allowed to hold literal colours, each for a stated reason:
 *  - KairosMark: the approved logo artwork + the habit colour swatches (data).
 *  - LaunchScreen: the monochrome wordmark of the splash.
 *  - lib/theme.ts: ACCENT_PRESETS must be literal hex — deriveAccent() parses it.
 *  - lib/seed.ts: sample habit rows carry real colour values, like user data.
 */
const ALLOWED = [
  'components/ui/KairosMark.tsx',
  'components/ui/LaunchScreen.tsx',
  'components/ui/CivicPowerVisualizer.tsx',
  'features/motivation/CivicPowerHero.tsx',
  'lib/theme.ts',
  'lib/seed.ts',
];

function walk(dir: string): string[] {
  return readdirSync(dir).flatMap((entry) => {
    const full = join(dir, entry);
    return statSync(full).isDirectory() ? walk(full) : [full];
  });
}

const sources = walk(ROOT)
  .filter((file) => /\.tsx?$/.test(file) && !file.includes('/test/'))
  .map((file) => ({ path: relative(ROOT, file), code: readFileSync(file, 'utf8') }));

describe('design system standards', () => {
  it('has no literal colours outside the logo and splash', () => {
    const offenders = sources
      .filter((file) => !ALLOWED.includes(file.path))
      .map((file) => ({
        path: file.path,
        hexes: [...file.code.matchAll(/#[0-9A-Fa-f]{6}\b/g)].map((m) => m[0]),
      }))
      .filter((file) => file.hexes.length > 0);

    expect(offenders).toEqual([]);
  });

  it('defines the rail primitive and the eyebrow, and keeps one radius scale', () => {
    expect(CSS).toMatch(/\.rail\s*\{[^}]*border-radius: var\(--r-rail\)/);
    expect(CSS).toContain('.rail-row');
    expect(CSS).toContain('.rail-head');
    expect(CSS).toMatch(/\.eyebrow\s*\{/);
    // only two surface radii for containers
    expect(CSS).toMatch(/--r-rail: 16px;/);
    expect(CSS).toMatch(/--r-card: 16px;/);
  });

  it('keeps muted text at AA contrast on the four default solid surfaces', () => {
    const value = (name: string) => {
      const match = CSS.match(new RegExp(`--${name}:\\s*(#[0-9a-f]{6});`, 'i'));
      if (!match) throw new Error(`Missing ${name}`);
      return match[1];
    };
    for (const surface of ['bg', 'surface-1', 'surface-2', 'surface-3']) {
      expect(contrastRatio(value('text-3'), value(surface))).toBeGreaterThanOrEqual(4.5);
    }
  });

  it('keeps one accent and no per-section palette', () => {
    const sections = readFileSync(join(ROOT, 'lib/sections.ts'), 'utf8');
    expect(sections).not.toMatch(/hueShift/);
    expect(sections).not.toMatch(/atmosphere/);
    expect(sections).not.toMatch(/rotateHue/);
  });

  it('keeps the three motion durations and one easing', () => {
    expect(CSS).toMatch(/--dur-fast: 120ms/);
    expect(CSS).toMatch(/--dur-base: 200ms/);
    expect(CSS).toMatch(/--dur-slow: 320ms/);
    expect(CSS).toMatch(/--ease-out: cubic-bezier/);
  });

  it('provides consistent room-wide tactile feedback without layout movement', () => {
    expect(CSS).toContain('button.rail-row::after');
    expect(CSS).toContain('.kairos-nav-item:hover .kairos-nav-icon');
    expect(CSS).toContain('.focus-live-dot');
    // Room entrances are owned by RoomFrame (R24); a stylesheet rule on the room
    // wrappers would replay on every reveal of a kept-alive room.
    expect(CSS).not.toContain('.app-safe-content > div');
    // The live dot pulses with transform and opacity only (no per-frame repaint).
    expect(CSS).toMatch(/@keyframes kairos-live-ring \{[^}]*transform:scale\(1\)/);
    expect(CSS).not.toMatch(/@keyframes kairos-live-ring[\s\S]{0,200}box-shadow/);
    expect(CSS).toContain('prefers-reduced-motion:reduce');
  });

  it('keeps decorative micro-delights optional and off for reduced-motion users', () => {
    expect(CSS).toContain('.empty-state__icon::before');
    expect(CSS).toContain('.assistant-hero__mark::after');
    expect(CSS).toMatch(/@media \(prefers-reduced-motion:reduce\)[\s\S]*?\.empty-state__icon::before \{ animation:none; \}/);
    expect(CSS).toContain('@media (hover:hover) and (prefers-reduced-motion:no-preference)');
  });

  it('never lets the grain layer become full-screen static', () => {
    const grains = [...CSS.matchAll(/--atmosphere-grain:\s*([\d.]+)/g)].map((m) => Number(m[1]));
    expect(grains.length).toBeGreaterThan(4);
    for (const value of grains) expect(value).toBeLessThanOrEqual(0.03);
  });
});
