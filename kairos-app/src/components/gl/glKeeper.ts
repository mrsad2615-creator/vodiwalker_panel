/**
 * Keeps WebGL renderers alive while their room is hidden (R24).
 *
 * Rooms stay mounted behind React's <Activity mode="hidden">: their DOM (and so
 * the canvas) is kept, but their effects are cleaned up while hidden and run
 * again when the room is shown. Without this keeper every room switch disposed
 * the renderer (WEBGL_lose_context) and built a new context on return, which
 * meant shader compilation, buffer uploads and synchronous GPU round trips on
 * every visit, and churn towards the browser's limit on live contexts.
 *
 * The rules:
 * - a renderer whose canvas is still in the document (hidden, not removed) is
 *   parked — paused, never drawing — and handed back when that canvas asks again;
 * - a canvas keeps its context for as long as it exists: a lost context cannot
 *   be created again on the same canvas, so a parked renderer is never disposed
 *   while its canvas is in the page. After PARK_MS (or when more than
 *   MAX_PARKED are parked, oldest first) it is trimmed instead — its drawing
 *   buffer is given back — and the next resize() on reveal restores it;
 * - a canvas that has left the document (the component unmounted, or its room
 *   was evicted — see sweepParkedRenderers) is disposed at once.
 */
export interface Keepable {
  dispose(): void;
  setVisible(visible: boolean): void;
  /** Optional: free the drawing buffer while parked. */
  trim?(): void;
}

export const PARK_MS = 120_000;
export const MAX_PARKED = 3;

interface Parked {
  renderer: Keepable;
  timer: ReturnType<typeof setTimeout> | null;
  at: number;
  trimmed: boolean;
}

const parked = new Map<HTMLCanvasElement, Parked>();
let parkClock = 0;

function disposeQuietly(renderer: Keepable): void {
  try { renderer.dispose(); } catch { /* the context may already be gone */ }
}

function trimEntry(entry: Parked): void {
  if (entry.timer) clearTimeout(entry.timer);
  entry.timer = null;
  if (entry.trimmed) return;
  entry.trimmed = true;
  try { entry.renderer.trim?.(); } catch { /* ignore */ }
}

/** The parked renderer for this canvas, or a new one from `create`. */
export function acquireRenderer<R extends Keepable>(canvas: HTMLCanvasElement, create: () => R | null): R | null {
  const entry = parked.get(canvas);
  if (entry) {
    if (entry.timer) clearTimeout(entry.timer);
    parked.delete(canvas);
    return entry.renderer as R;
  }
  return create();
}

/** Called from the effect cleanup: park while the canvas is only hidden, dispose when it is gone. */
export function releaseRenderer(canvas: HTMLCanvasElement, renderer: Keepable | null): void {
  if (!renderer) return;
  try { renderer.setVisible(false); } catch { /* ignore */ }
  if (!canvas.isConnected) {
    disposeQuietly(renderer);
    return;
  }
  const previous = parked.get(canvas);
  if (previous && previous.renderer !== renderer) {
    if (previous.timer) clearTimeout(previous.timer);
    disposeQuietly(previous.renderer);
  }
  const entry: Parked = { renderer, timer: null, at: (parkClock += 1), trimmed: false };
  entry.timer = setTimeout(() => trimEntry(entry), PARK_MS);
  parked.set(canvas, entry);
  const holding = [...parked.values()].filter((item) => !item.trimmed).sort((a, b) => a.at - b.at);
  while (holding.length > MAX_PARKED) trimEntry(holding.shift()!);
}

/** Disposes every parked renderer whose canvas has left the document (a room that was evicted). */
export function sweepParkedRenderers(): void {
  for (const [canvas, entry] of parked) {
    if (canvas.isConnected) continue;
    if (entry.timer) clearTimeout(entry.timer);
    parked.delete(canvas);
    disposeQuietly(entry.renderer);
  }
}

/**
 * Runs `task` in a task of its own after the next frame has been painted, and
 * returns a cancel function. Rooms build (or take back) their renderer here, so
 * the tap that opened a room paints at once: context creation, shader compile and
 * the first GPU frame never sit between a tap and its frame (R24 measured 3.5 s
 * there on the Tasks first visit, software GL at 2× CPU). A hidden page paints no
 * frames, so nothing is built in the background either.
 */
export function afterNextPaint(task: () => void): () => void {
  let timer: ReturnType<typeof setTimeout> | null = null;
  const frame = requestAnimationFrame(() => {
    timer = setTimeout(task, 0);
  });
  return () => {
    cancelAnimationFrame(frame);
    if (timer !== null) clearTimeout(timer);
  };
}

/** Test seams. */
export function parkedRendererCount(): number {
  return parked.size;
}

export function resetGlKeeperForTests(): void {
  for (const entry of parked.values()) if (entry.timer) clearTimeout(entry.timer);
  parked.clear();
  parkClock = 0;
}
