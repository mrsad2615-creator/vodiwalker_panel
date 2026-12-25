import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { installAmbientRest, REST_AFTER_MS, wakeAmbient } from '@/lib/ambientRest';

/**
 * Ambient rest (R24): decorative loops hold still after a few seconds without
 * interaction and in the background, and every decorative infinite loop in the
 * style sheets is covered by the rest rule.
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

  it('rests after a quiet spell and wakes on the next interaction', () => {
    stop = installAmbientRest();
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(REST_AFTER_MS - 100);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(200);
    expect(ambient()).toBe('rest');

    document.dispatchEvent(new Event('pointerdown'));
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(REST_AFTER_MS + 10);
    expect(ambient()).toBe('rest');
  });

  it('counts scrolling and programmatic room changes as activity', () => {
    stop = installAmbientRest();
    vi.advanceTimersByTime(REST_AFTER_MS - 1000);
    // Scroll does not bubble: the controller listens in the capture phase.
    const scroller = document.createElement('main');
    document.body.appendChild(scroller);
    scroller.dispatchEvent(new Event('scroll'));
    vi.advanceTimersByTime(REST_AFTER_MS - 1000);
    expect(ambient()).toBe('awake');
    vi.advanceTimersByTime(1100);
    expect(ambient()).toBe('rest');
    wakeAmbient();
    expect(ambient()).toBe('awake');
    scroller.remove();
  });

  it('rests in the background and wakes on return', () => {
    stop = installAmbientRest();
    setVisibility('hidden');
    expect(ambient()).toBe('rest');
    document.dispatchEvent(new Event('pointerdown'));
    expect(ambient()).toBe('rest');
    setVisibility('visible');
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

  const restRule = (() => {
    const shell = sheets.find(([file]) => file === 'living-shell.css')![1];
    const start = shell.indexOf(":root[data-ambient='rest'] :is(");
    expect(start).toBeGreaterThan(-1);
    const selectorText = shell.slice(start, shell.indexOf('{', start));
    const inner = selectorText.slice(selectorText.indexOf(':is(') + 4, selectorText.indexOf('),'));
    const listed = inner.split(',').map((item) => lastCompound(item));
    const pseudo = selectorText.slice(selectorText.indexOf('),') + 2).split(',')
      .map((item) => lastCompound(item.replace(":root[data-ambient='rest']", '')));
    return [...listed, ...pseudo].filter(Boolean);
  })();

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
