import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { ambientLoopsEnabled, installAmbient, setAmbientLoopsForTests, wakeAmbient } from '@/lib/ambientRest';

// R29: every designed transition, entrance and 3D scene stays; only the
// decorative loops that move by themselves (living-shell.css § 8) hold still.

const SRC = join(__dirname, '..');
const ambient = () => document.documentElement.getAttribute('data-ambient');

describe('decorative loops: still for good', () => {
  afterEach(() => setAmbientLoopsForTests(false));

  it('holds them still from the start, through touches, scrolls, keys and room changes', () => {
    expect(ambientLoopsEnabled()).toBe(false);
    const stop = installAmbient();
    expect(ambient()).toBe('rest');
    for (const type of ['pointerdown', 'touchstart', 'scroll', 'keydown', 'wheel']) document.dispatchEvent(new Event(type));
    wakeAmbient();
    expect(ambient()).toBe('rest');
    stop();
    expect(ambient()).toBeNull();
  });

  it('brings the R24/R26 rest controller back when loops are switched on', () => {
    setAmbientLoopsForTests(true);
    const stop = installAmbient();
    expect(ambient()).toBe('hold');
    stop();
  });

  it('is applied before the first render, and the pause rule covers the still state', () => {
    const main = readFileSync(join(SRC, 'main.tsx'), 'utf8');
    const still = main.indexOf('if (!ambientLoopsEnabled()) holdAmbientStill();');
    expect(still).toBeGreaterThan(-1);
    expect(still).toBeLessThan(main.indexOf('createRoot('));
    const shell = readFileSync(join(SRC, 'styles/living-shell.css'), 'utf8');
    expect(shell).toContain(":root:is([data-ambient='hold'], [data-ambient='rest']) :is(");
    expect(shell).toContain('animation-play-state: paused !important;');
    const orbit = readFileSync(join(SRC, 'components/analytics/WeeklyOrbit.tsx'), 'utf8');
    expect(orbit).toMatch(/const animated = ambientLoopsEnabled\(\) && /);
  });

  it('opens without a minimum splash time, with a short fade that matches the CSS', () => {
    const app = readFileSync(join(SRC, 'App.tsx'), 'utf8');
    const css = readFileSync(join(SRC, 'styles/design-system.css'), 'utf8');
    expect(app).toMatch(/splashHoldMs: 0,/);
    const fade = Number(/exitFadeMs: (\d+),/.exec(app)?.[1]);
    expect(fade).toBeGreaterThan(0);
    expect(fade).toBeLessThanOrEqual(200);
    expect(css).toMatch(new RegExp(`\\.kairos-launch \\{\\s*background: #000000;\\s*transition: opacity ${fade}ms ease-out;`));
    expect(Number(/fontGateFallbackMs: (\d+),/.exec(app)?.[1])).toBeLessThanOrEqual(600);
  });
});
