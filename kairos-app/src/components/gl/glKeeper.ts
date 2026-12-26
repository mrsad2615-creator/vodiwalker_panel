import { whenIdle, type IdleHandle } from '@/lib/idle';

/**
 * Keeps WebGL renderers alive while their room is hidden (R24) or gone (R26).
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
 * - R26: a canvas that has left the document (its room was evicted from the
 *   keep-alive set, or the component unmounted) is kept as its scene's spare:
 *   the next mount of the same scene moves that canvas into its own host and
 *   takes the renderer back (attachHostedRenderer) — same context, same compiled
 *   programs, no shader compile and no synchronous GPU round trips. R25 disposed
 *   it at once instead, inside the switch that evicted it: destroying a context
 *   waits for the GPU to finish all queued work (measured 0.9–1.4 s on the main
 *   thread in the Analytics and Settings switches, software GL at 2× CPU), and
 *   the next visit paid ~19 synchronous round trips to build a new context.
 *   A spare keeps its drawing buffer, so taking it back reallocates nothing; like
 *   any parked renderer it is trimmed after PARK_MS or beyond MAX_PARKED (an
 *   earlier draft trimmed spares at once: every reuse then paid ~8 synchronous
 *   round trips to reallocate, measured 1.9–6.7 s of main-thread wait on
 *   software GL). Older spares of a scene, and renderers without a scene, are
 *   disposed later, one per idle period — never inside a switch.
 */
export interface Keepable {
  dispose(): void;
  setVisible(visible: boolean): void;
  /** Optional: free the drawing buffer while parked. */
  trim?(): void;
  /** Optional: forget what was drawn, so the next update() opens the scene as a new renderer would. */
  reset?(): void;
  /** Optional: whether the context is lost (a lost spare is not handed out). */
  readonly lost?: boolean;
}

export const PARK_MS = 120_000;
export const MAX_PARKED = 3;
/** Disposal waits this long after the switch that let a renderer go, then for an idle period. */
export const DISPOSE_DELAY_MS = 2_500;

interface Parked {
  renderer: Keepable;
  timer: ReturnType<typeof setTimeout> | null;
  at: number;
  trimmed: boolean;
}

const parked = new Map<HTMLCanvasElement, Parked>();
/** Which scene each renderer draws: a spare is handed only to the same scene. */
const sceneOf = new WeakMap<Keepable, string>();
let parkClock = 0;

/** Deferred GPU work: renderers to dispose, one per idle period. */
const doomed: Keepable[] = [];
let laterTimer: ReturnType<typeof setTimeout> | null = null;
let laterIdle: IdleHandle | null = null;

function disposeQuietly(renderer: Keepable): void {
  try { renderer.dispose(); } catch { /* the context may already be gone */ }
}

function drainLater(): void {
  laterIdle = whenIdle(() => {
    laterIdle = null;
    const renderer = doomed.shift();
    if (renderer) disposeQuietly(renderer);
    if (doomed.length) drainLater();
  }, 4_000);
}

function scheduleLater(): void {
  if (laterTimer !== null || laterIdle !== null) return;
  laterTimer = setTimeout(() => {
    laterTimer = null;
    drainLater();
  }, DISPOSE_DELAY_MS);
}

/** Disposes a renderer later: after DISPOSE_DELAY_MS, in an idle period, one per period. */
function disposeLater(renderer: Keepable): void {
  if (doomed.includes(renderer)) return;
  doomed.push(renderer);
  scheduleLater();
}

function trimEntry(entry: Parked): void {
  if (entry.timer) clearTimeout(entry.timer);
  entry.timer = null;
  if (entry.trimmed) return;
  entry.trimmed = true;
  try { entry.renderer.trim?.(); } catch { /* ignore */ }
}

function tagged<R extends Keepable>(renderer: R | null, scene: string | undefined): R | null {
  if (renderer && scene) sceneOf.set(renderer, scene);
  return renderer;
}

/** The parked renderer for this canvas, or a new one from `create`. */
export function acquireRenderer<R extends Keepable>(canvas: HTMLCanvasElement, create: () => R | null, scene?: string): R | null {
  const entry = parked.get(canvas);
  if (entry) {
    if (entry.timer) clearTimeout(entry.timer);
    parked.delete(canvas);
    return entry.renderer as R;
  }
  return tagged(create(), scene);
}

/**
 * The newest spare of `scene` (a renderer whose canvas left the document) with
 * its canvas, or null. A spare whose context was lost is disposed, not handed out.
 */
function takeSpare(scene: string): { canvas: HTMLCanvasElement; renderer: Keepable } | null {
  let best: [HTMLCanvasElement, Parked] | null = null;
  for (const item of parked) {
    const [canvas, entry] = item;
    if (canvas.isConnected || sceneOf.get(entry.renderer) !== scene) continue;
    if (!best || entry.at > best[1].at) best = item;
  }
  if (!best) return null;
  const [canvas, entry] = best;
  if (entry.timer) clearTimeout(entry.timer);
  parked.delete(canvas);
  if (entry.renderer.lost) {
    disposeLater(entry.renderer);
    return null;
  }
  return { canvas, renderer: entry.renderer };
}

export interface HostedRenderer<R> {
  canvas: HTMLCanvasElement;
  renderer: R | null;
  /** True when the renderer came from an earlier mount of the scene (a spare). */
  adopted: boolean;
}

/**
 * The canvas and renderer of `scene` inside `host` — an element React renders
 * with no children, so the canvas can move between mounts:
 * 1. the room was only hidden: its canvas is still in the host and its parked
 *    renderer is handed back;
 * 2. the room was evicted earlier: the scene's spare canvas moves into the host
 *    with its renderer (same context and programs), reset so that the scene
 *    opens exactly as a new renderer would;
 * 3. otherwise a new canvas is created in the host and `create` builds on it.
 */
export function attachHostedRenderer<R extends Keepable>(
  host: HTMLElement,
  scene: string,
  canvasClass: string,
  create: (canvas: HTMLCanvasElement) => R | null,
): HostedRenderer<R> {
  const present = host.querySelector('canvas');
  if (present) return { canvas: present, renderer: acquireRenderer(present, () => create(present), scene), adopted: false };
  const spare = takeSpare(scene);
  if (spare) {
    host.appendChild(spare.canvas);
    try { spare.renderer.reset?.(); } catch { /* a scene that cannot reset still draws its current state */ }
    return { canvas: spare.canvas, renderer: spare.renderer as R, adopted: true };
  }
  const canvas = host.ownerDocument.createElement('canvas');
  canvas.className = canvasClass;
  canvas.setAttribute('aria-hidden', 'true');
  host.appendChild(canvas);
  return { canvas, renderer: tagged(create(canvas), scene), adopted: false };
}

/**
 * Called from the effect cleanup: parks the renderer — while its canvas is only
 * hidden, or as its scene's spare once the canvas has left the document. A
 * renderer without a scene whose canvas is gone is disposed, later.
 */
export function releaseRenderer(canvas: HTMLCanvasElement, renderer: Keepable | null): void {
  if (!renderer) return;
  try { renderer.setVisible(false); } catch { /* ignore */ }
  if (!canvas.isConnected && !sceneOf.has(renderer)) {
    disposeLater(renderer);
    return;
  }
  const previous = parked.get(canvas);
  if (previous && previous.renderer !== renderer) {
    if (previous.timer) clearTimeout(previous.timer);
    disposeLater(previous.renderer);
  }
  const entry: Parked = { renderer, timer: null, at: (parkClock += 1), trimmed: false };
  entry.timer = setTimeout(() => trimEntry(entry), PARK_MS);
  parked.set(canvas, entry);
  const holding = [...parked.values()].filter((item) => !item.trimmed).sort((a, b) => a.at - b.at);
  while (holding.length > MAX_PARKED) trimEntry(holding.shift()!);
  if (!canvas.isConnected) sweepParkedRenderers();
}

/**
 * After rooms were evicted: of the renderers whose canvas has left the document,
 * the newest of each scene stays as that scene's spare; every other one is
 * disposed later, in idle time — never inside the switch that evicted it.
 */
export function sweepParkedRenderers(): void {
  const gone = [...parked].filter(([canvas]) => !canvas.isConnected).sort((a, b) => b[1].at - a[1].at);
  const kept = new Set<string>();
  for (const [canvas, entry] of gone) {
    const scene = sceneOf.get(entry.renderer);
    if (scene && !kept.has(scene) && !entry.renderer.lost) {
      kept.add(scene);
      continue;
    }
    if (entry.timer) clearTimeout(entry.timer);
    parked.delete(canvas);
    disposeLater(entry.renderer);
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

export function pendingDisposalCount(): number {
  return doomed.length;
}

export function resetGlKeeperForTests(): void {
  for (const entry of parked.values()) if (entry.timer) clearTimeout(entry.timer);
  parked.clear();
  parkClock = 0;
  doomed.length = 0;
  if (laterTimer !== null) clearTimeout(laterTimer);
  laterTimer = null;
  laterIdle?.cancel();
  laterIdle = null;
}
