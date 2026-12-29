import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { bufferNeedsResize, layoutSize, presizeCanvas, setBufferSize, trimBuffer } from '@/components/gl/glKit';

/**
 * R26: every write to a WebGL canvas's width or height reallocates its drawing
 * buffer, with synchronous GPU round trips. The helpers write a dimension only
 * when it changes, size the buffer before the context exists, trim with one
 * write, and follow the layout box — never a box scaled by an entrance transform.
 */

function countingCanvas(width: number, height: number, box = { clientWidth: 0, clientHeight: 0 }) {
  const writes: string[] = [];
  let w = width;
  let h = height;
  const canvas = {
    ...box,
    get width() { return w; },
    set width(value: number) { writes.push(`width=${value}`); w = value; },
    get height() { return h; },
    set height(value: number) { writes.push(`height=${value}`); h = value; },
  };
  return { canvas, writes };
}

const realDpr = window.devicePixelRatio;
const setDpr = (value: number) => Object.defineProperty(window, 'devicePixelRatio', { configurable: true, value });

describe('WebGL drawing buffer helpers', () => {
  afterEach(() => setDpr(realDpr));

  it('treats two device pixels either way as rounding, not a new size', () => {
    expect(bufferNeedsResize({ width: 700, height: 500 }, 702, 498)).toBe(false);
    expect(bufferNeedsResize({ width: 700, height: 500 }, 703, 500)).toBe(true);
    expect(bufferNeedsResize({ width: 1, height: 500 }, 700, 500)).toBe(true);
  });

  it('writes only the dimension that changed', () => {
    const { canvas, writes } = countingCanvas(1, 520);
    setBufferSize(canvas, 716, 520);
    expect(writes).toEqual(['width=716']);
    setBufferSize(canvas, 716, 520);
    expect(writes).toEqual(['width=716']);
    setBufferSize(canvas, 700, 600);
    expect(writes).toEqual(['width=716', 'width=700', 'height=600']);
  });

  it('trims with one write, and the restore writes the width only', () => {
    const { canvas, writes } = countingCanvas(716, 520);
    trimBuffer(canvas);
    expect(writes).toEqual(['width=1']);
    trimBuffer(canvas);
    expect(writes).toEqual(['width=1']);
    setBufferSize(canvas, 716, 520);
    expect(writes).toEqual(['width=1', 'width=716']);
  });

  it('sizes the buffer from the laid-out box and the capped pixel ratio, and leaves an unlaid canvas alone', () => {
    setDpr(3);
    const sized = countingCanvas(300, 150, { clientWidth: 358, clientHeight: 260 });
    presizeCanvas(sized.canvas as unknown as HTMLCanvasElement, 2);
    expect([sized.canvas.width, sized.canvas.height]).toEqual([716, 520]);
    const reduced = countingCanvas(300, 150, { clientWidth: 358, clientHeight: 260 });
    presizeCanvas(reduced.canvas as unknown as HTMLCanvasElement, 1.5);
    expect([reduced.canvas.width, reduced.canvas.height]).toEqual([537, 390]);
    const hidden = countingCanvas(300, 150);
    presizeCanvas(hidden.canvas as unknown as HTMLCanvasElement, 2);
    expect(hidden.writes).toEqual([]);
  });

  it('measures the layout box: a room entering with scale(0.97) does not resize the buffer', () => {
    setDpr(2);
    // Mid-entrance, the transformed box is 3 % smaller than the laid-out one.
    const canvas = { clientWidth: 358, clientHeight: 281, getBoundingClientRect: () => ({ width: 358 * 0.97, height: 281 * 0.97 }) };
    const buffer = { width: 716, height: 562 };
    const box = layoutSize(canvas);
    expect(box).toEqual({ width: 358, height: 281 });
    expect(bufferNeedsResize(buffer, Math.round(box.width * 2), Math.round(box.height * 2))).toBe(false);
    // What measuring the transformed box asked for: a reallocation now, and another one when the entrance ends.
    const scaled = canvas.getBoundingClientRect();
    expect(bufferNeedsResize(buffer, Math.round(scaled.width * 2), Math.round(scaled.height * 2))).toBe(true);
  });

  it('keeps both renderers on the layout box when they measure themselves', () => {
    for (const file of ['fieldEngine.ts', 'stageRenderer.ts']) {
      const source = readFileSync(join(process.cwd(), 'src/components/gl', file), 'utf8');
      const resize = source.slice(source.indexOf('const resize = ('), source.indexOf('const trim = ('));
      expect(resize, file).toContain('size ?? layoutSize(canvas)');
      expect(resize, file).not.toContain('getBoundingClientRect');
    }
  });

  it('opens an adopted field on an empty canvas: reset() clears what the previous mount left on it', () => {
    // A canvas moved into a new host keeps its last picture; without the clear, the old field would show for a
    // frame and then grow in again from nothing. (No WebGL in jsdom: checked on the source.)
    const source = readFileSync(join(process.cwd(), 'src/components/gl/fieldEngine.ts'), 'utf8');
    const reset = source.slice(source.indexOf('    reset() {'), source.indexOf('    get lost()'));
    expect(reset).toContain('drawn = false');
    expect(reset).toMatch(/\.clear\(g\.COLOR_BUFFER_BIT/);
  });
});
