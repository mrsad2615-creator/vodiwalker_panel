import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { HOLD_MS, installAmbientRest, REST_AFTER_MS, wakeAmbient } from '@/lib/ambientRest';

/**
 * Ambient rest (R24) and interaction hold (R26): decorative loops hold still
 * while the user interacts and for HOLD_MS after, run while the user reads, rest
 * after a few seconds without interaction and in the background, and every
 * decorative infinite loop in the style sheets is covered by the pause rule.
 */

function setVisibility(state: DocumentVisibilityState) {
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => state });
  document.dispatchEvent(new Event('visibilitychange'));
}

const ambient = () => document.documentElement.getAttribute('data-ambient');

describe('ambient rest controller', () => {
  let stop: () => void = () => {};
  beforeEach(() => {
    vi.useFakeTimers();
    setVisibility('visible');
  });
  afterEach(() => {
    stop();
    setVisibility('visible');
    vi.useRealTimers();
  });

  it('holds during an interaction, wakes while the user reads, rests after a quiet spell', () => {
    stop = installAmbientRest();
    // Installing counts as an interaction: the first frames are not shared with the loops.
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS - 50);
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(100);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(REST_AFTER_MS - HOLD_MS - 100);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(200);
    expect(ambient()).toBe('rest');

    document.dispatchEvent(new Event('pointerdown'));
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS + 10);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(REST_AFTER_MS);
    expect(ambient()).toBe('rest');
  });

  it('keeps holding while interactions keep coming, and wakes HOLD_MS after the last one', () => {
    stop = installAmbientRest();
    vi.advanceTimersByTime(HOLD_MS + 10);
    expect(ambient()).toBe('awake');
    for (let i = 0; i < 6; i += 1) {
      document.dispatchEvent(new Event('pointerdown'));
      expect(ambient()).toBe('hold');
      vi.advanceTimersByTime(HOLD_MS / 2);
    }
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS / 2 + 10);
    expect(ambient()).toBe('awake');
  });

  it('counts scrolling and programmatic room changes as activity', () => {
    stop = installAmbientRest();
    vi.advanceTimersByTime(REST_AFTER_MS - 1000);
    // Scroll does not bubble: the controller listens in the capture phase.
    const scroller = document.createElement('main');
    document.body.appendChild(scroller);
    scroller.dispatchEvent(new Event('scroll'));
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(REST_AFTER_MS - 1000);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(1100);
    expect(ambient()).toBe('rest');
    wakeAmbient();
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS + 10);
    expect(ambient()).toBe('awake');
    scroller.remove();
  });

  it('rests in the background and resumes through a hold on return', () => {
    stop = installAmbientRest();
    setVisibility('hidden');
    expect(ambient()).toBe('rest');
    document.dispatchEvent(new Event('pointerdown'));
    expect(ambient()).toBe('rest');
    vi.advanceTimersByTime(REST_AFTER_MS);
    expect(ambient()).toBe('rest');
    setVisibility('visible');
    expect(ambient()).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS + 10);
    expect(ambient()).toBe('awake');
  });

  it('leaves nothing behind when stopped', () => {
    stop = installAmbientRest();
    stop();
    stop = () => {};
    expect(ambient()).toBeNull();
    vi.advanceTimersByTime(REST_AFTER_MS * 2);
    expect(ambient()).toBeNull();
  });
});

describe('ambient rest coverage of the style sheets', () => {
  const stylesDir = join(process.cwd(), 'src/styles');
  const strip = (css: string) => css.replace(/\/\*[\s\S]*?\*\//g, '');
  const sheets = readdirSync(stylesDir).filter((file) => file.endsWith('.css'))
    .map((file) => [file, strip(readFileSync(join(stylesDir, file), 'utf8'))] as const);

  // Loading and live indicators keep moving: pausing them would make work look frozen.
  const FUNCTIONAL = new Set([
    'kairos-ring-spin', 'kairos-progress-slide', 'kairos-spin', 'kairos-shimmer', 'skeleton-sweep',
    'progress-travel', 'room-loading-shimmer', 'kairos-live-ring',
    'companion-tap-pulse', 'kai-frame-progress',
  ]);

  const lastCompound = (selector: string) => {
    const parts = selector.trim().split(/\s+(?![^(]*\))/);
    return parts[parts.length - 1];
  };
  const pseudoElement = (compound: string) => compound.match(/::[a-z-]+$/)?.[0] ?? '';
  const base = (compound: string) => compound.replace(/::[a-z-]+$/, '');

  // The loops are paused while holding (R26) and while resting (R24).
  const PAUSED = ":root:is([data-ambient='hold'], [data-ambient='rest'])";
  const restRule = (() => {
    const shell = sheets.find(([file]) => file === 'living-shell.css')![1];
    const start = shell.indexOf(`${PAUSED} :is(`);
    expect(start).toBeGreaterThan(-1);
    const selectorText = shell.slice(start, shell.indexOf('{', start));
    // The list is the :is() after the root part (which has an :is() of its own).
    const inner = selectorText.slice(selectorText.indexOf(':is(', PAUSED.length) + 4, selectorText.indexOf('),'));
    const listed = inner.split(',').map((item) => lastCompound(item));
    // Commas inside the :is() of the root part are not separators.
    const pseudo = selectorText.slice(selectorText.indexOf('),') + 2).split(/,(?![^(]*\))/)
      .map((item) => lastCompound(item.replace(PAUSED, '')));
    return [...listed, ...pseudo].filter(Boolean);
  })();

  it('names every paused loop by its class, so changing <html data-ambient> re-styles only the loops', () => {
    // A bare element as the last part (`span::after`) re-styled every such element on screen on each change:
    // 854 elements on Home instead of 12 (R26), and the hold changes the attribute on every tap.
    for (const entry of restRule) expect(base(entry), entry).toMatch(/^\.[a-z][\w-]*$/);
  });

  it('pauses every decorative infinite loop, and only those', () => {
    const missing: string[] = [];
    for (const [file, css] of sheets) {
      for (const rule of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
        for (const declaration of rule[2].matchAll(/animation(?:-name)?\s*:\s*([^;]+)/g)) {
          if (!/\binfinite\b/.test(declaration[1])) continue;
          const name = declaration[1].trim().split(/\s+/)[0];
          if (FUNCTIONAL.has(name)) continue;
          for (const selector of rule[1].split(/,(?![^(]*\))/)) {
            // Feedback that only runs while a sound plays is not ambient.
            if (/\.is-playing|\.is-live/.test(selector)) continue;
            const compound = lastCompound(selector);
            const covered = restRule.some((entry) => pseudoElement(entry) === pseudoElement(compound) && base(compound).startsWith(base(entry)));
            if (!covered) missing.push(`${file}: ${name} on ${selector.trim()}`);
          }
        }
      }
    }
    expect(missing).toEqual([]);
  });

  it('never pauses loading or live indicators', () => {
    for (const entry of restRule) {
      expect(entry).not.toMatch(/spinner|skeleton|progress-indeterminate|linear-progress|focus-live-dot|room-loading/);
    }
  });
});
