/**
 * Ambient rest (R24).
 *
 * The product has slow decorative loops — the backdrop's aurora drift, hero
 * orbits, scene twinkles, the Motivation and soundscape art. Each is cheap on
 * its own, but together they kept the compositor (and the GPU) producing frames
 * all the time, even while the user was only reading: measured on the old
 * build, Home at rest kept a GPU-process thread ~100% busy under software
 * rendering, against ~0 with reduced motion (review/r24/profile).
 *
 * The rule now: ambient loops run while the user is interacting and for
 * REST_AFTER_MS after the last touch, key, wheel, scroll or room change; then
 * they hold still where they are (no jump, no reset) and resume from the same
 * point on the next interaction. While the app is in the background they rest
 * too.
 *
 * This module only flips <html data-ambient="awake|rest">. The CSS list of
 * ambient loops lives in styles/living-shell.css (§ Ambient rest) and pauses
 * them with animation-play-state, so CSS keeps full control (the Web
 * Animations pause() would permanently override other play-state rules, such
 * as the off-screen pause of the room scenes). Loading and live indicators
 * (spinners, skeletons, progress, the running-timer dot, audio meters while
 * sound plays) are deliberately not in that list.
 */
export const REST_AFTER_MS = 8_000;

const ACTIVITY_EVENTS = ['pointerdown', 'keydown', 'wheel', 'touchstart', 'scroll'] as const;
const WAKE_EVENT = 'kairos-ambient-wake';

/**
 * Starts the controller and returns its cleanup.
 */
export function installAmbientRest(doc: Document = document, restAfterMs: number = REST_AFTER_MS): () => void {
  const win = doc.defaultView;
  if (!win) return () => {};
  const root = doc.documentElement;
  let resting = false;
  let last = win.performance.now();
  let timer: number | null = null;

  const setResting = (next: boolean) => {
    if (next === resting && root.hasAttribute('data-ambient')) return;
    resting = next;
    root.setAttribute('data-ambient', next ? 'rest' : 'awake');
  };

  const rest = () => {
    timer = null;
    const idle = win.performance.now() - last;
    if (idle < restAfterMs) {
      timer = win.setTimeout(rest, restAfterMs - idle);
      return;
    }
    setResting(true);
  };

  const wake = () => {
    last = win.performance.now();
    if (doc.visibilityState === 'hidden') return;
    if (resting) setResting(false);
    if (timer === null) timer = win.setTimeout(rest, restAfterMs);
  };

  const onVisibility = () => {
    if (doc.visibilityState === 'hidden') {
      if (timer !== null) { win.clearTimeout(timer); timer = null; }
      setResting(true);
    } else {
      wake();
    }
  };

  // Capture phase: scroll does not bubble, and the shell scrolls its <main>.
  for (const type of ACTIVITY_EVENTS) doc.addEventListener(type, wake, { capture: true, passive: true });
  doc.addEventListener('visibilitychange', onVisibility);
  win.addEventListener(WAKE_EVENT, wake);
  setResting(doc.visibilityState === 'hidden');
  if (!resting) timer = win.setTimeout(rest, restAfterMs);

  return () => {
    if (timer !== null) win.clearTimeout(timer);
    for (const type of ACTIVITY_EVENTS) doc.removeEventListener(type, wake, { capture: true });
    doc.removeEventListener('visibilitychange', onVisibility);
    win.removeEventListener(WAKE_EVENT, wake);
    root.removeAttribute('data-ambient');
  };
}

/** For code that changes the screen without a user gesture (a room link, a reminder). */
export function wakeAmbient(): void {
  if (typeof window !== 'undefined') window.dispatchEvent(new Event(WAKE_EVENT));
}
