import type { MotionSection } from '@/components/motion/SectionMotion';

/**
 * Where each room was scrolled to (R24, moved here in R25).
 *
 * The shell scrolls one element (`.app-scroll`) for every room, and rooms stay
 * mounted, so each room's position is remembered separately. Since R25 the
 * room switch is deferred (RoomHost renders the new room in a non-blocking
 * pass after the tap has painted), so the position is no longer read at the
 * moment of the switch: the scroll handler records it continuously for the room
 * that is actually on screen, and the room restores its own position when it
 * is revealed, before that frame is painted. A switch that is interrupted
 * before it commits therefore records nothing wrong.
 */
const positions = new Map<MotionSection, number>();
let shown: MotionSection | null = null;

/** Called by the room host when a room is revealed. */
export function markShownRoom(room: MotionSection): void {
  shown = room;
}

export function shownRoom(): MotionSection | null {
  return shown;
}

/** Called from the scroller's (passive) scroll listener. */
export function noteRoomScroll(top: number): void {
  if (shown) positions.set(shown, top);
}

export function savedRoomScroll(room: MotionSection): number {
  return positions.get(room) ?? 0;
}

/** Puts a revealed room where it was left (the top for a first visit). */
export function restoreRoomScroll(scroller: HTMLElement | null, room: MotionSection): void {
  if (!scroller) return;
  const top = positions.get(room) ?? 0;
  if (Math.abs(scroller.scrollTop - top) < 1) return;
  // 'instant', not 'auto': the scroller has scroll-behavior: smooth, and 'auto'
  // would follow it — every room would visibly scroll on arrival.
  if (typeof scroller.scrollTo === 'function') scroller.scrollTo({ top, behavior: 'instant' });
  else scroller.scrollTop = top;
}

export function forgetRoomScroll(room: MotionSection): void {
  positions.delete(room);
}

export function resetRoomScrollForTests(): void {
  positions.clear();
  shown = null;
}
