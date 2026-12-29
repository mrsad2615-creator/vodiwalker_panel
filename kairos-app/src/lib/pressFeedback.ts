/**
 * Same-frame press feedback (R25).
 *
 * Chromium on Android paints :active only once it has decided a touch is a tap
 * and not the start of a scroll, so a quick tap often ends before its pressed
 * state was ever drawn: the control seems not to react. One capture listener
 * marks the pressed control with `data-pressed` on pointerdown, and the press
 * styles (written as `:is(:active, [data-pressed])`) answer in that same frame.
 * pointerup, pointercancel (the touch became a scroll or a pinch) and window
 * blur clear it, so a scroll never leaves a control looking pressed.
 *
 * Cost: one attribute on one element per press — the style engine re-styles
 * that element (and its icon), nothing else. No React render.
 */
const TARGET = 'button:not(:disabled), [role="button"]:not([aria-disabled="true"]), [role="tab"], [role="switch"], a[href], summary';

let installed = 0;
let teardown: (() => void) | null = null;

export function installPressFeedback(): () => void {
  if (typeof window === 'undefined') return () => undefined;
  installed += 1;
  if (installed === 1) {
    let pressed: Element | null = null;
    const clear = () => {
      if (!pressed) return;
      pressed.removeAttribute('data-pressed');
      pressed = null;
    };
    const down = (event: PointerEvent) => {
      // A secondary mouse button is not a press of the control.
      if (event.pointerType === 'mouse' && event.button !== 0) return;
      clear();
      const origin = event.target instanceof Element ? event.target : null;
      const target = origin?.closest(TARGET) ?? null;
      if (!target) return;
      pressed = target;
      target.setAttribute('data-pressed', '');
    };
    const options = { capture: true, passive: true } as const;
    window.addEventListener('pointerdown', down, options);
    window.addEventListener('pointerup', clear, options);
    window.addEventListener('pointercancel', clear, options);
    window.addEventListener('blur', clear);
    teardown = () => {
      clear();
      window.removeEventListener('pointerdown', down, options);
      window.removeEventListener('pointerup', clear, options);
      window.removeEventListener('pointercancel', clear, options);
      window.removeEventListener('blur', clear);
    };
  }
  return () => {
    installed = Math.max(0, installed - 1);
    if (installed === 0) {
      teardown?.();
      teardown = null;
    }
  };
}
