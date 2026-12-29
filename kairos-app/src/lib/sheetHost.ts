/**
 * Where sheets render (R25): one element after the app root, created once.
 *
 * It replaces <body> as the portal target so that sheets opened from a room
 * carry the active room's signature hue (data-sig, set by the shell) without
 * the hue living on :root — a root-level custom property re-styles every
 * element on the page whenever it changes. It sits where <body>'s last child
 * did, so sheets stack exactly as before. The element is stable from the first
 * render, so a portal never moves (which would remount an open sheet).
 */
export const SHEET_HOST_ID = 'kairos-sheet-host';

export function sheetHost(): HTMLElement {
  let host = document.getElementById(SHEET_HOST_ID);
  if (!host) {
    host = document.createElement('div');
    host.id = SHEET_HOST_ID;
    document.body.appendChild(host);
  }
  return host;
}
