import { useEffect, useRef } from 'react';
import { liveEffectsEnabled } from '@/lib/liveEffects';

/**
 * Room links: a settings search result whose control lives in another room,
 * and the reverse — a link into Settings' reminders group (R22: reminders live
 * in «روی گوشی») from global search, Home, a notification tap or the widget.
 *
 * Settings no longer repeats controls that already have a home where they are
 * used (focus timers in the focus room, the dock in the «همهٔ بخش‌ها» sheet, the
 * home layout on the home board). Its search still finds them: the hit records
 * a link here, switches room, and the destination takes the link once it has
 * mounted (rooms are lazy chunks) and reveals the control. A room that is
 * still mounted when the link is made (the shell, or a room whose exit
 * animation is re-entered instead of remounted) takes it from the live event.
 */
export type RoomLink = 'focus-timers' | 'focus-auto-advance' | 'focus-dnd' | 'home-layout' | 'dock' | 'reminders';

/** The room that owns each linked control (the dock lives in the shell sheet, not a room). */
export const ROOM_LINK_TAB = {
  'focus-timers': 'focus',
  'focus-auto-advance': 'focus',
  'focus-dnd': 'focus',
  'home-layout': 'dashboard',
  reminders: 'settings',
  dock: null,
} as const satisfies Record<RoomLink, string | null>;

const EVENT = 'kairos-room-link';
/** Long enough for a lazy room chunk on a slow phone, short enough to never fire later by surprise. */
const LINK_TTL_MS = 10_000;

let pending: { link: RoomLink; at: number } | null = null;

export function requestRoomLink(link: RoomLink): void {
  pending = { link, at: Date.now() };
  window.dispatchEvent(new CustomEvent<RoomLink>(EVENT, { detail: link }));
}

/** Returns the pending link if it is addressed to one of `accept`, and clears it. */
export function takeRoomLink(accept: readonly RoomLink[]): RoomLink | null {
  if (!pending) return null;
  if (Date.now() - pending.at > LINK_TTL_MS) {
    pending = null;
    return null;
  }
  if (!accept.includes(pending.link)) return null;
  const { link } = pending;
  pending = null;
  return link;
}

export function onRoomLink(handler: (link: RoomLink) => void): () => void {
  const listener = (event: Event) => handler((event as CustomEvent<RoomLink>).detail);
  window.addEventListener(EVENT, listener);
  return () => window.removeEventListener(EVENT, listener);
}

/**
 * Takes a link addressed to `accept` when the component mounts and whenever
 * one is made while it stays mounted, and hands it to `handle` once.
 */
export function useRoomLink(accept: readonly RoomLink[], handle: (link: RoomLink) => void): void {
  const handleRef = useRef(handle);
  useEffect(() => { handleRef.current = handle; });
  const key = accept.join('|');
  useEffect(() => {
    const links = key.split('|') as RoomLink[];
    const take = () => {
      const link = takeRoomLink(links);
      if (link) handleRef.current(link);
    };
    take();
    return onRoomLink(take);
  }, [key]);
}

/** Frames the target must hold still before the jump (live queries fill a room in over its first frames). */
const SETTLE_FRAMES = 6;
/** Upper bound for waiting on the target to appear and settle, enter animation included. */
const MAX_WAIT_MS = 1500;

const nextFrame = (callback: () => void) => {
  if (typeof window.requestAnimationFrame === 'function') window.requestAnimationFrame(callback);
  else window.setTimeout(callback, 16);
};

/**
 * Brings a control to the middle of the screen and marks it for a moment
 * (`data-link-hit`, styled in design-system.css). A room that has just mounted
 * is still filling in (live queries, the enter animation), so this waits until
 * the control exists and its position has held still for a few frames before
 * it scrolls; if the user scrolls first, the control is only marked. When the
 * control never appears, `fallbackId` is marked instead.
 */
export function revealLinkedControl(id: string, fallbackId?: string): void {
  const started = Date.now();
  const scroller = document.querySelector<HTMLElement>('main.app-scroll');
  const startTop = scroller?.scrollTop ?? 0;
  let lastPosition = Number.NaN;
  let stableFrames = 0;

  const land = (target: HTMLElement) => {
    const userScrolled = scroller ? Math.abs(scroller.scrollTop - startTop) > 4 : false;
    if (!userScrolled) {
      const calm = Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) || document.documentElement.dataset.motion === 'standard';
      target.scrollIntoView?.({ block: 'center', behavior: calm || !liveEffectsEnabled() ? 'auto' : 'smooth' });
    }
    delete target.dataset.linkHit;
    void target.offsetWidth;
    target.dataset.linkHit = 'true';
    window.setTimeout(() => { delete target.dataset.linkHit; }, 2400);
  };

  const tick = () => {
    const waited = Date.now() - started;
    const target = document.getElementById(id);
    if (!target) {
      if (waited < MAX_WAIT_MS) nextFrame(tick);
      else if (fallbackId) {
        const fallback = document.getElementById(fallbackId);
        if (fallback) land(fallback);
      }
      return;
    }
    const position = target.getBoundingClientRect().top + (scroller?.scrollTop ?? 0);
    stableFrames = Math.abs(position - lastPosition) < 1 ? stableFrames + 1 : 0;
    lastPosition = position;
    if (stableFrames >= SETTLE_FRAMES || waited >= MAX_WAIT_MS) land(target);
    else nextFrame(tick);
  };
  nextFrame(tick);
}
