import { afterEach, describe, expect, it, vi } from 'vitest';
import { act, render } from '@testing-library/react';
import { SoundStudio } from '@/components/focus/SoundStudio';

// R25: the Focus aurora repaints only while it has energy to follow; silent, it
// paints once and holds still instead of redrawing five blurred curtains and 34
// glowing motes at 36 fps for as long as the room is open.
function stubCanvas() {
  const gradient = { addColorStop: () => undefined };
  const ctx = new Proxy({} as Record<string | symbol, unknown>, {
    get: (target, key) => {
      if (key in target) return target[key];
      if (key === 'createRadialGradient' || key === 'createLinearGradient') return () => gradient;
      return () => undefined;
    },
    set: (target, key, value) => { target[key] = value; return true; },
  });
  let paints = 0;
  const clear = () => { paints += 1; };
  Reflect.set(ctx, 'clearRect', clear);
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockImplementation(() => ctx as unknown as CanvasRenderingContext2D);
  return { paints: () => paints };
}

function stubFrames() {
  let queue: FrameRequestCallback[] = [];
  vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => { queue.push(cb); return queue.length; });
  vi.spyOn(window, 'cancelAnimationFrame').mockImplementation(() => undefined);
  let now = 1000;
  return {
    pending: () => queue.length,
    run: (frames: number) => {
      for (let i = 0; i < frames && queue.length; i += 1) {
        const batch = queue;
        queue = [];
        now += 40;
        act(() => { for (const cb of batch) cb(now); });
      }
    },
  };
}

describe('Focus aurora at rest', () => {
  afterEach(() => vi.restoreAllMocks());

  it('paints the silent field once and then stops asking for frames', () => {
    const canvas = stubCanvas();
    const frames = stubFrames();
    render(<SoundStudio />);
    frames.run(30);
    expect(canvas.paints()).toBe(1);
    expect(frames.pending()).toBe(0);
  });

  it('paints again only when the size really changes', () => {
    const canvas = stubCanvas();
    const frames = stubFrames();
    let size = { width: 320, height: 180 };
    vi.spyOn(HTMLCanvasElement.prototype, 'getBoundingClientRect').mockImplementation(() => ({ ...size, top: 0, left: 0, right: size.width, bottom: size.height, x: 0, y: 0, toJSON: () => ({}) }) as DOMRect);
    let onResize: ResizeObserverCallback = () => undefined;
    vi.spyOn(globalThis, 'ResizeObserver').mockImplementation(function (this: unknown, cb: ResizeObserverCallback) {
      onResize = cb;
      return { observe: () => undefined, unobserve: () => undefined, disconnect: () => undefined } as unknown as ResizeObserver;
    } as unknown as typeof ResizeObserver);
    render(<SoundStudio />);
    frames.run(10);
    expect(canvas.paints()).toBe(1);
    act(() => onResize([], {} as ResizeObserver)); // the observer's initial report: same size
    frames.run(10);
    expect(canvas.paints()).toBe(1);
    size = { width: 300, height: 180 };
    act(() => onResize([], {} as ResizeObserver));
    frames.run(10);
    expect(canvas.paints()).toBe(2);
    expect(frames.pending()).toBe(0);
  });
});
