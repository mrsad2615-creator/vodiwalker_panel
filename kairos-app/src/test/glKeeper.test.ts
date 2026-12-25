import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { afterNextPaint, acquireRenderer, MAX_PARKED, PARK_MS, parkedRendererCount, releaseRenderer, resetGlKeeperForTests, sweepParkedRenderers, type Keepable } from '@/components/gl/glKeeper';

/**
 * glKeeper (R24): a hidden room keeps its WebGL renderer, a removed canvas
 * frees it at once, and a canvas that stays in the page never loses its
 * context (a lost context cannot be created again on the same canvas).
 */

function fakeRenderer() {
  return {
    dispose: vi.fn(),
    setVisible: vi.fn(),
    trim: vi.fn(),
  } satisfies Keepable;
}

function mountedCanvas() {
  const canvas = document.createElement('canvas');
  document.body.appendChild(canvas);
  return canvas;
}

beforeEach(() => {
  vi.useFakeTimers();
  resetGlKeeperForTests();
});

afterEach(() => {
  resetGlKeeperForTests();
  vi.useRealTimers();
  document.body.innerHTML = '';
});

describe('glKeeper', () => {
  it('hands the same renderer back to a canvas that was only hidden', () => {
    const canvas = mountedCanvas();
    const create = vi.fn(fakeRenderer);
    const first = acquireRenderer(canvas, create)!;
    releaseRenderer(canvas, first);
    expect(first.setVisible).toHaveBeenCalledWith(false);
    expect(first.dispose).not.toHaveBeenCalled();
    expect(parkedRendererCount()).toBe(1);

    const again = acquireRenderer(canvas, create);
    expect(again).toBe(first);
    expect(create).toHaveBeenCalledTimes(1);
    expect(parkedRendererCount()).toBe(0);
  });

  it('disposes at once when the canvas has left the document', () => {
    const canvas = mountedCanvas();
    const renderer = acquireRenderer(canvas, fakeRenderer)!;
    canvas.remove();
    releaseRenderer(canvas, renderer);
    expect(renderer.dispose).toHaveBeenCalledTimes(1);
    expect(parkedRendererCount()).toBe(0);
  });

  it('trims, never disposes, a renderer parked for long while its canvas stays in the page', () => {
    const canvas = mountedCanvas();
    const renderer = acquireRenderer(canvas, fakeRenderer)!;
    releaseRenderer(canvas, renderer);
    vi.advanceTimersByTime(PARK_MS + 1);
    expect(renderer.trim).toHaveBeenCalledTimes(1);
    expect(renderer.dispose).not.toHaveBeenCalled();
    // Still handed back: the canvas keeps its one context.
    expect(acquireRenderer(canvas, fakeRenderer)).toBe(renderer);
  });

  it('trims the oldest beyond the parking limit', () => {
    const items = Array.from({ length: MAX_PARKED + 1 }, () => {
      const canvas = mountedCanvas();
      const renderer = acquireRenderer(canvas, fakeRenderer)!;
      return { canvas, renderer };
    });
    items.forEach(({ canvas, renderer }) => releaseRenderer(canvas, renderer));
    expect(items[0].renderer.trim).toHaveBeenCalledTimes(1);
    items.slice(1).forEach(({ renderer }) => expect(renderer.trim).not.toHaveBeenCalled());
    items.forEach(({ renderer }) => expect(renderer.dispose).not.toHaveBeenCalled());
  });

  it('sweeps parked renderers whose room was evicted', () => {
    const kept = mountedCanvas();
    const evicted = mountedCanvas();
    const keptRenderer = acquireRenderer(kept, fakeRenderer)!;
    const evictedRenderer = acquireRenderer(evicted, fakeRenderer)!;
    releaseRenderer(kept, keptRenderer);
    releaseRenderer(evicted, evictedRenderer);
    evicted.remove();
    sweepParkedRenderers();
    expect(evictedRenderer.dispose).toHaveBeenCalledTimes(1);
    expect(keptRenderer.dispose).not.toHaveBeenCalled();
    expect(parkedRendererCount()).toBe(1);
  });

  it('builds a renderer when nothing is parked and tolerates a failed creation', () => {
    const canvas = mountedCanvas();
    expect(acquireRenderer(canvas, () => null)).toBeNull();
    expect(() => releaseRenderer(canvas, null)).not.toThrow();
  });
});

describe('afterNextPaint', () => {
  it('runs the work in a task after the next frame, never inside the caller, and cancels cleanly', () => {
    vi.useFakeTimers({ toFake: ['requestAnimationFrame', 'cancelAnimationFrame', 'setTimeout', 'clearTimeout'] });
    try {
      const work = vi.fn();
      afterNextPaint(work);
      expect(work).not.toHaveBeenCalled();
      vi.advanceTimersToNextFrame();
      // The frame itself is not enough: the work waits for the task after the paint.
      expect(work).not.toHaveBeenCalled();
      vi.advanceTimersByTime(1);
      expect(work).toHaveBeenCalledTimes(1);

      const cancelledEarly = vi.fn();
      afterNextPaint(cancelledEarly)();
      const cancelledLate = vi.fn();
      const cancel = afterNextPaint(cancelledLate);
      vi.advanceTimersToNextFrame();
      cancel();
      vi.runAllTimers();
      expect(cancelledEarly).not.toHaveBeenCalled();
      expect(cancelledLate).not.toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });
});
