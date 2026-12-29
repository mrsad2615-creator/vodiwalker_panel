/**
 * The room on screen (R24). Visited rooms stay mounted behind React's
 * <Activity> (components/layout/RoomHost): the hidden ones are display:none,
 * still in the document. Role queries already skip them; text queries do not,
 * so scope those to the visible room.
 */
export function visibleRoom(): HTMLElement {
  const frames = Array.from(document.querySelectorAll<HTMLElement>('.room-frame'))
    .filter((frame) => frame.style.display !== 'none');
  if (frames.length !== 1) throw new Error(`expected one visible room, found ${frames.length}`);
  return frames[0];
}
