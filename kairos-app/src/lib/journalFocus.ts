/**
 * Hands a day to the Journal room ("open the journal of this day" from Home or
 * the command stage). Peek during render, clear after mount — a render that
 * runs twice must not lose the request — and an event reaches a mounted room.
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
