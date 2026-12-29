/**
 * Live motion rhythm (R32): when the always-alive visuals may draw.
 *
 * Home's living orbit and the shell's aurora field move on their own. R28
 * stopped every such loop because the app stuttered; the stutter was measured in
 * R32 and it was not the motion: it was nine translucent full-screen layers that
 * the GPU blended on every scroll frame, moving or not (review/r32). With those
 * layers gone, the living visuals come back under one rule: the GPU belongs to
 * the interaction.
 *
 *   interaction (scroll, touch, key, wheel)
 *     ──► hold    (while it lasts and HOLD_MS after: visuals yield)
 *     ──► awake   (full ambient rate, until AWAKE_MS after the last interaction)
 *     ──► drowsy  (a slower rate, until DROWSY_MS)
 *     ──► rest    (no ambient frames until the next interaction or room change)
 *
 * `scrolling` is separate and shorter: it is true while scroll events keep
 * arriving (and SCROLL_IDLE_MS after), so a renderer can drop to a low rate for
 * exactly the length of a fling.
 *
 * This module never touches the DOM and never renders. It keeps one timestamp per
 * event and at most one timer, so a scroll that fires every frame costs a
 * timestamp each. Consumers subscribe and decide their own frame rate.
 */

export type LivePhase = 'hold' | 'awake' | 'drowsy' | 'rest';

export const HOLD_MS = 700;
export const AWAKE_MS = 20_000;
export const DROWSY_MS = 120_000;
export const SCROLL_IDLE_MS = 160;

export interface LiveState {
  phase: LivePhase;
  scrolling: boolean;
}

type Listener = (state: LiveState) => void;

const ACTIVITY_EVENTS = ['pointerdown', 'keydown', 'wheel', 'touchstart', 'scroll'] as const;

let state: LiveState = { phase: 'awake', scrolling: false };
let lastInteraction = 0;
let lastScroll = -Infinity;
let timer: ReturnType<typeof setTimeout> | null = null;
let due = 0;
let installed = false;
const listeners = new Set<Listener>();

const now = () => (typeof performance !== 'undefined' ? performance.now() : Date.now());

function emit(next: LiveState) {
  if (next.phase === state.phase && next.scrolling === state.scrolling) return;
  state = next;
  listeners.forEach((listener) => listener(state));
}

function hidden(): boolean {
  return typeof document !== 'undefined' && document.visibilityState === 'hidden';
}

/** The phase a moment `idle` ms after the last interaction falls in. */
export function phaseFor(idle: number): LivePhase {
  if (idle < HOLD_MS) return 'hold';
  if (idle < AWAKE_MS) return 'awake';
  if (idle < DROWSY_MS) return 'drowsy';
  return 'rest';
}

function schedule(delay: number) {
  const at = now() + delay;
  if (timer !== null && due <= at) return;
  if (timer !== null) clearTimeout(timer);
  due = at;
  timer = setTimeout(tick, Math.max(0, delay));
}

function tick() {
  timer = null;
  if (hidden()) { emit({ phase: 'rest', scrolling: false }); return; }
  const t = now();
  const idle = t - lastInteraction;
  const scrolling = t - lastScroll < SCROLL_IDLE_MS;
  const phase = phaseFor(idle);
  emit({ phase, scrolling });
  // Next boundary: the end of the scroll burst, or of the current phase.
  const boundaries = [scrolling ? lastScroll + SCROLL_IDLE_MS : Infinity,
    phase === 'hold' ? lastInteraction + HOLD_MS : phase === 'awake' ? lastInteraction + AWAKE_MS : phase === 'drowsy' ? lastInteraction + DROWSY_MS : Infinity];
  const next = Math.min(...boundaries);
  if (Number.isFinite(next)) schedule(next - t + 1);
}

/** Records an interaction (also called for room changes). */
export function noteInteraction(kind: 'scroll' | 'other' = 'other'): void {
  const t = now();
  lastInteraction = t;
  if (kind === 'scroll') lastScroll = t;
  if (hidden()) return;
  if (state.phase !== 'hold' || (kind === 'scroll' && !state.scrolling)) emit({ phase: 'hold', scrolling: kind === 'scroll' || (state.scrolling && t - lastScroll < SCROLL_IDLE_MS) });
  schedule(kind === 'scroll' ? SCROLL_IDLE_MS : HOLD_MS);
}

export function getLiveState(): LiveState {
  return state;
}

export function subscribeLive(listener: Listener): () => void {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

/** Starts listening (idempotent). Returns a stop function for tests. */
export function installLiveMotion(doc: Document = document): () => void {
  if (installed) return () => {};
  installed = true;
  const onActivity = (event: Event) => noteInteraction(event.type === 'scroll' || event.type === 'wheel' ? 'scroll' : 'other');
  const onVisibility = () => { if (hidden()) emit({ phase: 'rest', scrolling: false }); else noteInteraction(); };
  ACTIVITY_EVENTS.forEach((name) => doc.addEventListener(name, onActivity, { capture: true, passive: true }));
  doc.addEventListener('visibilitychange', onVisibility);
  lastInteraction = now();
  schedule(HOLD_MS);
  return () => {
    ACTIVITY_EVENTS.forEach((name) => doc.removeEventListener(name, onActivity, { capture: true }));
    doc.removeEventListener('visibilitychange', onVisibility);
    if (timer !== null) clearTimeout(timer);
    timer = null;
    installed = false;
  };
}

/** Test hook: resets the clock and the phase. */
export function resetLiveMotionForTests(next: LiveState = { phase: 'awake', scrolling: false }): void {
  if (timer !== null) clearTimeout(timer);
  timer = null;
  state = next;
  lastInteraction = now() - (next.phase === 'awake' ? HOLD_MS : 0);
  lastScroll = -Infinity;
}
