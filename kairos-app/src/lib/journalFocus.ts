/**
 * Hands a day to Home's journal sheet («ژورنال امروز»; R22: the journal is part
 * of Home, not a room). Global search asks from any room; the command stage and
 * the overview ask from Home itself. Peek during render, clear after mount — a
 * render that runs twice must not lose the request — and an event reaches a
 * Home that is already mounted.
 */
let pendingDay: string | null = null;
export const JOURNAL_DAY_EVENT = 'kairos-journal-day';

export function requestJournalDay(dateKey: string): void {
  pendingDay = dateKey;
  if (typeof window !== 'undefined') window.dispatchEvent(new CustomEvent(JOURNAL_DAY_EVENT, { detail: dateKey }));
}

export function peekJournalDay(): string | null {
  return pendingDay;
}

export function clearJournalDay(): void {
  pendingDay = null;
}
