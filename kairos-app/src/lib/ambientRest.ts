/**
 * Ambient rest (R24) and the interaction hold (R26).
 *
 * The product has slow decorative loops — the backdrop's aurora drift, hero
 * orbits, scene twinkles, the Motivation and soundscape art. Each is cheap on
 * its own, but together they kept the compositor (and the GPU) producing frames
 * all the time, even while the user was only reading: measured on the old
 * build, Home at rest kept a GPU-process thread ~100% busy under software
 * rendering, against ~0 with reduced motion (review/r24/profile).
 *
 * R24 rule: ambient loops run while the user is interacting and for
 * REST_AFTER_MS after the last touch, key, wheel, scroll or room change; then
 * they hold still where they are (no jump, no reset) and resume from the same
 * point on the next interaction. While the app is in the background they rest
 * too.
 *
 * R26 rule: they also hold still WHILE the user interacts, and for HOLD_MS
 * after the last interaction — the GPU belongs to the interaction. Measured
 * (review/r26, software GL at 2× CPU): with the drifts running, every frame of
 * a room switch composited ~9 viewports of translucent layers behind a GPU
 * that was already busy with the drift, so a tap waited for the drift's
 * frames: median room reveal 428–533 ms. Holding only the loops (nothing else
 * changed) gave 196 ms. A drift moves a few pixels a second, so holding it for
 * the length of a tap or a room change is invisible; it comes alive again as
 * soon as the user stops to read, and rests after REST_AFTER_MS as before.
 *
 *   interaction ──► hold (HOLD_MS) ──► awake ──► rest (REST_AFTER_MS after it)
 *
 * This module only flips <html data-ambient="hold|awake|rest">. The CSS list of
 * ambient loops lives in styles/living-shell.css (§ Ambient rest) and pauses
 * them with animation-play-state for "hold" and "rest", so CSS keeps full
 * control (the Web Animations pause() would permanently override other
 * play-state rules, such as the off-screen pause of the room scenes). Loading
 * and live indicators (spinners, skeletons, progress, the running-timer dot,
 * audio meters while sound plays) are deliberately not in that list.
 */
export const REST_AFTER_MS = 8_000;

/**
 * R29 (Request 29): the decorative loops listed in living-shell.css § 8 stay
 * still for good. They keep their look — each holds its first frame — but
 * nothing on screen moves by itself any more: the user asked for the live,
 * self-moving effects to go and for every designed transition, entrance, press
 * and 3D scene to stay. Holding them also leaves the GPU to the interaction at
 * all times (R26 measured what the drifts cost a room switch), which counts
 * double on a 120 Hz screen such as the user's POCO X3 Pro. Turning this on
 * brings back the R24/R26 rest controller below unchanged.
 */
let ambientLoops = false;

export function ambientLoopsEnabled(): boolean {
  return ambientLoops;
}

/** Tests only. */
export function setAmbientLoopsForTests(on: boolean): void {
  ambientLoops = on;
}

/** Holds every listed loop still from the first frame: no listeners, no timers. */
export function holdAmbientStill(doc: Document = document): void {
  doc.documentElement.setAttribute('data-ambient', 'rest');
}

/** The shell's entry point: still for good, or the rest controller when loops are on. */
export function installAmbient(doc: Document = document): () => void {
  if (ambientLoops) return installAmbientRest(doc);
  holdAmbientStill(doc);
  return () => doc.documentElement.removeAttribute('data-ambient');
}
export const HOLD_MS = 1_600;

export type AmbientState = 'hold' | 'awake' | 'rest';

const ACTIVITY_EVENTS = ['pointerdown', 'keydown', 'wheel', 'touchstart', 'scroll'] as const;
const WAKE_EVENT = 'kairos-ambient-wake';

/**
 * Starts the controller and returns its cleanup. Installing counts as an
 * interaction: the app's first frames are not shared with the loops either.
 */
export function installAmbientRest(doc: Document = document, restAfterMs: number = REST_AFTER_MS, holdMs: number = HOLD_MS): () => void {
  const view = doc.defaultView;
  if (!view) return () => {};
  const win: Window = view;
  const root = doc.documentElement;
  const hold = Math.min(holdMs, restAfterMs);
  let state: AmbientState | null = null;
  let last = win.performance.now();
  let timer: number | null = null;
  /** When the pending timer fires (performance.now() time). */
  let due = 0;

  const schedule = (delay: number) => {
    if (timer !== null) win.clearTimeout(timer);
    due = win.performance.now() + delay;
    timer = win.setTimeout(tick, delay);
  };

  const setState = (next: AmbientState) => {
    if (next === state && root.getAttribute('data-ambient') === next) return;
    state = next;
    root.setAttribute('data-ambient', next);
  };

  // One timer at a time; it reads `last` when it fires, so a stream of events
  // (a scroll fires every frame) costs a timestamp each, not a timer each.
  function tick() {
    timer = null;
    if (doc.visibilityState === 'hidden') return;
    const idle = win.performance.now() - last;
    if (idle < hold) {
      schedule(hold - idle);
      return;
    }
    if (idle < restAfterMs) {
      setState('awake');
      schedule(restAfterMs - idle);
      return;
    }
    setState('rest');
  }

  const interact = () => {
    last = win.performance.now();
    if (doc.visibilityState === 'hidden') return;
    setState('hold');
    // A pending timer that fires later (the rest timer of the awake phase) would hold too long.
    if (timer === null || due > last + hold) schedule(hold);
  };

  const onVisibility = () => {
    if (doc.visibilityState === 'hidden') {
      if (timer !== null) { win.clearTimeout(timer); timer = null; }
      setState('rest');
    } else {
      interact();
    }
  };

  // Capture phase: scroll does not bubble, and the shell scrolls its <main>.
  for (const type of ACTIVITY_EVENTS) doc.addEventListener(type, interact, { capture: true, passive: true });
  doc.addEventListener('visibilitychange', onVisibility);
  win.addEventListener(WAKE_EVENT, interact);
  if (doc.visibilityState === 'hidden') setState('rest');
  else interact();

  return () => {
    if (timer !== null) win.clearTimeout(timer);
    for (const type of ACTIVITY_EVENTS) doc.removeEventListener(type, interact, { capture: true });
    doc.removeEventListener('visibilitychange', onVisibility);
    win.removeEventListener(WAKE_EVENT, interact);
    root.removeAttribute('data-ambient');
  };
}

/** For code that changes the screen without a user gesture (a room link, a reminder). */
export function wakeAmbient(): void {
  if (typeof window !== 'undefined') window.dispatchEvent(new Event(WAKE_EVENT));
}
