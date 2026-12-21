/**
 * Scrolling inside the settings room.
 *
 * The shell scrolls its `<main class="app-scroll">`, not the document, and keeps
 * two things pinned to the top of it: the app bar (which tucks away while the
 * reader scrolls down and returns when they scroll up) and, in this room, the
 * section index. A jump must land below both, or the heading the user asked
 * for ends up hidden under the bars. Everything degrades to plain
 * `scrollIntoView` when the shell is absent (tests, embedded renders).
 */

export interface ShellChrome {
  /** Height of the app bar in px (0 when there is no shell). */
  height: number;
  visible: boolean;
}

export function findScroller(from: Element | null): HTMLElement | null {
  return from?.closest<HTMLElement>('.app-scroll') ?? null;
}

export function readShellChrome(scroller: HTMLElement | null): ShellChrome {
  const chrome = scroller?.querySelector<HTMLElement>(':scope > [data-chrome]');
  if (!chrome) return { height: 0, visible: false };
  return { height: chrome.getBoundingClientRect().height, visible: chrome.dataset.chrome !== 'hidden' };
}

export function prefersCalmScroll(): boolean {
  return Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) || document.documentElement.dataset.motion === 'standard';
}

/**
 * Opens every closed <details> that contains `target` (the target included),
 * so a search result inside a folded row is shown instead of landing on a
 * collapsed summary. Measuring happens after this, on the opened layout.
 */
export function openFolds(target: HTMLElement): void {
  for (let node: HTMLElement | null = target; node; node = node.parentElement) {
    if (node instanceof HTMLDetailsElement && !node.open) node.open = true;
  }
}

/**
 * Scrolls `target` into view below the pinned bars.
 * `start` aligns the top (sections); `center` centres it (rows from search),
 * but never lets the top of a tall row slide under the bars.
 */
export function revealInScroller(target: HTMLElement, block: 'start' | 'center'): void {
  openFolds(target);
  const behavior: ScrollBehavior = prefersCalmScroll() ? 'auto' : 'smooth';
  const scroller = findScroller(target);
  if (!scroller || typeof scroller.scrollTo !== 'function') {
    target.scrollIntoView?.({ block, behavior });
    return;
  }
  const scrollerRect = scroller.getBoundingClientRect();
  const rect = target.getBoundingClientRect();
  const targetTop = rect.top - scrollerRect.top + scroller.scrollTop;
  const bar = scroller.querySelector<HTMLElement>('.kz-index');
  const barHeight = bar?.getBoundingClientRect().height ?? 0;
  const gap = 12;

  const centred = targetTop - Math.max(0, (scroller.clientHeight - rect.height) / 2);
  let top = block === 'start' ? targetTop - barHeight - gap : centred;
  // The app bar comes back when the reader scrolls up, so an upward jump has
  // to clear it as well; a downward jump tucks it away.
  const goingUp = top < scroller.scrollTop;
  const { height: chromeHeight } = readShellChrome(scroller);
  const cover = barHeight + gap + (goingUp ? chromeHeight : 0);
  top = Math.min(top, targetTop - cover);
  scroller.scrollTo({ top: Math.max(0, top), behavior });
}

/** Re-triggers a one-shot highlight attribute even when the same target is chosen twice. */
export function pulseAttribute(target: HTMLElement, name: 'flash' | 'hit', ms = 1600): void {
  delete target.dataset[name];
  void target.offsetWidth;
  target.dataset[name] = 'true';
  window.setTimeout(() => { delete target.dataset[name]; }, ms);
}
