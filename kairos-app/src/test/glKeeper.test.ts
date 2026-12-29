import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  afterNextPaint, acquireRenderer, attachHostedRenderer, DISPOSE_DELAY_MS, MAX_PARKED, PARK_MS, parkedRendererCount,
  pendingDisposalCount, releaseRenderer, resetGlKeeperForTests, sweepParkedRenderers, type Keepable,
} from '@/components/gl/glKeeper';

/**
 * glKeeper (R24, R26): a hidden room keeps its WebGL renderer; a canvas that
 * stays in the page never loses its context (a lost context cannot be created
 * again on the same canvas); a canvas that left the page with its room is kept
 * as its scene's spare for the next mount, and whatever is let go is disposed
 * later, in idle time — never inside the switch that evicted it.
 */

function fakeRenderer(lost = false) {
  return {
    dispose: vi.fn(),
    setVisible: vi.fn(),
    trim: vi.fn(),
    reset: vi.fn(),
    lost,
  } satisfies Keepable;
}

/** Past the disposal delay and the idle fallback (jsdom has no requestIdleCallback: a 600 ms timer). */
const AFTER_IDLE_DISPOSAL = DISPOSE_DELAY_MS + 700;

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

  it('disposes a renderer without a scene once its canvas left the document — later, in idle time, not inside the release', () => {
    const canvas = mountedCanvas();
    const renderer = acquireRenderer(canvas, fakeRenderer)!;
    canvas.remove();
    releaseRenderer(canvas, renderer);
    expect(renderer.dispose).not.toHaveBeenCalled();
    expect(pendingDisposalCount()).toBe(1);
    expect(parkedRendererCount()).toBe(0);
    vi.advanceTimersByTime(DISPOSE_DELAY_MS - 1);
    expect(renderer.dispose).not.toHaveBeenCalled();
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL);
    expect(renderer.dispose).toHaveBeenCalledTimes(1);
    expect(pendingDisposalCount()).toBe(0);
  });

  it('keeps a scene renderer whose canvas left the page as that scene\'s spare, and moves it into the next host', () => {
    const oldHost = document.createElement('div');
    document.body.appendChild(oldHost);
    const create = vi.fn(() => fakeRenderer());
    const first = attachHostedRenderer(oldHost, 'task-field', 'tf__gl', create);
    expect(first.adopted).toBe(false);
    expect(first.canvas.parentElement).toBe(oldHost);
    expect(first.canvas.className).toBe('tf__gl');
    expect(first.canvas.getAttribute('aria-hidden')).toBe('true');
    expect(create).toHaveBeenCalledTimes(1);

    // The room is hidden (effects cleaned up), then evicted (its DOM leaves the page).
    releaseRenderer(first.canvas, first.renderer);
    oldHost.remove();
    sweepParkedRenderers();
    // Nothing happens to the spare, inside the switch or later in idle time: it keeps its context
    // and its drawing buffer, so taking it back reallocates nothing.
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL * 2);
    expect(first.renderer!.trim).not.toHaveBeenCalled();
    expect(first.renderer!.dispose).not.toHaveBeenCalled();

    // The scene mounts again: same canvas, same renderer (same context), reset — no new build.
    const newHost = document.createElement('div');
    document.body.appendChild(newHost);
    const again = attachHostedRenderer(newHost, 'task-field', 'tf__gl', create);
    expect(again.adopted).toBe(true);
    expect(again.renderer).toBe(first.renderer);
    expect(again.canvas).toBe(first.canvas);
    expect(again.canvas.parentElement).toBe(newHost);
    expect(first.renderer!.reset).toHaveBeenCalledTimes(1);
    expect(create).toHaveBeenCalledTimes(1);
    expect(parkedRendererCount()).toBe(0);
  });

  it('trims a spare like any parked renderer: after PARK_MS, never disposing it', () => {
    const oldHost = document.createElement('div');
    document.body.appendChild(oldHost);
    const first = attachHostedRenderer(oldHost, 'task-field', 'tf__gl', () => fakeRenderer());
    releaseRenderer(first.canvas, first.renderer);
    oldHost.remove();
    sweepParkedRenderers();
    vi.advanceTimersByTime(PARK_MS - 1);
    expect(first.renderer!.trim).not.toHaveBeenCalled();
    vi.advanceTimersByTime(2);
    expect(first.renderer!.trim).toHaveBeenCalledTimes(1);
    expect(first.renderer!.dispose).not.toHaveBeenCalled();
    // Still the scene's spare: the next mount takes it back (its resize() restores the buffer).
    const newHost = document.createElement('div');
    document.body.appendChild(newHost);
    const again = attachHostedRenderer(newHost, 'task-field', 'tf__gl', () => fakeRenderer());
    expect(again.adopted).toBe(true);
    expect(again.renderer).toBe(first.renderer);
  });

  it('hands a spare only to its own scene', () => {
    const host = document.createElement('div');
    document.body.appendChild(host);
    const tasks = attachHostedRenderer(host, 'task-field', 'tf__gl', () => fakeRenderer());
    releaseRenderer(tasks.canvas, tasks.renderer);
    host.remove();
    sweepParkedRenderers();
    const other = document.createElement('div');
    document.body.appendChild(other);
    const create = vi.fn(() => fakeRenderer());
    const habits = attachHostedRenderer(other, 'habit-field', 'hf__gl', create);
    expect(habits.adopted).toBe(false);
    expect(create).toHaveBeenCalledTimes(1);
    expect(habits.canvas).not.toBe(tasks.canvas);
  });

  it('hands back the parked renderer when the host still holds its canvas (the room was only hidden)', () => {
    const host = document.createElement('div');
    document.body.appendChild(host);
    const create = vi.fn(() => fakeRenderer());
    const first = attachHostedRenderer(host, 'habit-field', 'hf__gl', create);
    releaseRenderer(first.canvas, first.renderer);
    const again = attachHostedRenderer(host, 'habit-field', 'hf__gl', create);
    expect(again.adopted).toBe(false);
    expect(again.renderer).toBe(first.renderer);
    expect(again.canvas).toBe(first.canvas);
    expect(host.querySelectorAll('canvas')).toHaveLength(1);
    expect(first.renderer!.reset).not.toHaveBeenCalled();
    expect(create).toHaveBeenCalledTimes(1);
  });

  it('keeps only the newest spare of a scene; the older one is disposed later', () => {
    const hosts = [document.createElement('div'), document.createElement('div')];
    hosts.forEach((host) => document.body.appendChild(host));
    // Two mounts of one scene alive at once (a room kept while its successor mounted).
    const [older, newer] = hosts.map((host) => attachHostedRenderer(host, 'task-field', 'tf__gl', () => fakeRenderer()));
    releaseRenderer(older.canvas, older.renderer);
    releaseRenderer(newer.canvas, newer.renderer);
    hosts.forEach((host) => host.remove());
    sweepParkedRenderers();
    expect(older.renderer!.dispose).not.toHaveBeenCalled();
    expect(pendingDisposalCount()).toBe(1);
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL);
    expect(older.renderer!.dispose).toHaveBeenCalledTimes(1);
    expect(newer.renderer!.dispose).not.toHaveBeenCalled();
    const host = document.createElement('div');
    document.body.appendChild(host);
    expect(attachHostedRenderer(host, 'task-field', 'tf__gl', () => fakeRenderer()).renderer).toBe(newer.renderer);
  });

  it('never hands out a spare whose context was lost', () => {
    // Lost before the sweep: not kept as a spare at all.
    const lostCanvas = mountedCanvas();
    const lostRenderer = acquireRenderer(lostCanvas, () => fakeRenderer(true), 'habit-field')!;
    releaseRenderer(lostCanvas, lostRenderer);
    lostCanvas.remove();
    sweepParkedRenderers();
    const host = document.createElement('div');
    document.body.appendChild(host);
    const create = vi.fn(() => fakeRenderer());
    const fresh = attachHostedRenderer(host, 'habit-field', 'hf__gl', create);
    expect(fresh.adopted).toBe(false);
    expect(create).toHaveBeenCalledTimes(1);
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL);
    expect(lostRenderer.dispose).toHaveBeenCalledTimes(1);

    // Lost while waiting as a spare: dropped when asked for, and a new renderer is built.
    releaseRenderer(fresh.canvas, fresh.renderer);
    host.remove();
    sweepParkedRenderers();
    (fresh.renderer as { lost: boolean }).lost = true;
    const next = document.createElement('div');
    document.body.appendChild(next);
    const rebuilt = attachHostedRenderer(next, 'habit-field', 'hf__gl', create);
    expect(rebuilt.adopted).toBe(false);
    expect(rebuilt.canvas).not.toBe(fresh.canvas);
    expect(create).toHaveBeenCalledTimes(2);
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL);
    expect(fresh.renderer!.dispose).toHaveBeenCalledTimes(1);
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

  it('sweeps parked renderers without a scene whose room was evicted (disposed in idle time)', () => {
    const kept = mountedCanvas();
    const evicted = mountedCanvas();
    const keptRenderer = acquireRenderer(kept, fakeRenderer)!;
    const evictedRenderer = acquireRenderer(evicted, fakeRenderer)!;
    releaseRenderer(kept, keptRenderer);
    releaseRenderer(evicted, evictedRenderer);
    evicted.remove();
    sweepParkedRenderers();
    expect(parkedRendererCount()).toBe(1);
    expect(evictedRenderer.dispose).not.toHaveBeenCalled();
    vi.advanceTimersByTime(AFTER_IDLE_DISPOSAL);
    expect(evictedRenderer.dispose).toHaveBeenCalledTimes(1);
    expect(keptRenderer.dispose).not.toHaveBeenCalled();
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
