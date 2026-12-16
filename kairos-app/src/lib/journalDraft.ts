import type { JournalEntry } from '@/types/domain';

const KEY_PREFIX = 'kairos.journal-draft.v1:';
const MAX_NOTE = 2_000;
const MAX_HIGHLIGHT = 120;
export type JournalDraft = Pick<JournalEntry, 'mood' | 'highlight' | 'note'>;

function keyFor(dateKey: string) {
  return `${KEY_PREFIX}${dateKey}`;
}

export function readJournalDraft(dateKey: string, storage?: Pick<Storage, 'getItem' | 'removeItem'>): JournalDraft | null {
  try {
    const row = JSON.parse((storage ?? window.localStorage).getItem(keyFor(dateKey)) ?? 'null') as Record<string, unknown> | null;
    if (!row) return null;
    if (!Number.isInteger(row.mood) || (row.mood as number) < 1 || (row.mood as number) > 5 ||
      typeof row.highlight !== 'string' || row.highlight.length > MAX_HIGHLIGHT ||
      typeof row.note !== 'string' || row.note.length > MAX_NOTE) {
      (storage ?? window.localStorage).removeItem(keyFor(dateKey));
      return null;
    }
    return { mood: row.mood as number, highlight: row.highlight, note: row.note };
  } catch {
    return null;
  }
}

export function writeJournalDraft(dateKey: string, draft: JournalDraft, storage?: Pick<Storage, 'setItem'>): boolean {
  if (draft.mood < 1 || draft.mood > 5 || draft.highlight.length > MAX_HIGHLIGHT || draft.note.length > MAX_NOTE) return false;
  try {
    (storage ?? window.localStorage).setItem(keyFor(dateKey), JSON.stringify(draft));
    return true;
  } catch {
    return false;
  }
}

export function clearJournalDraft(dateKey: string, storage?: Pick<Storage, 'removeItem'>): void {
  try {
    (storage ?? window.localStorage).removeItem(keyFor(dateKey));
  } catch {
    // Journal save must not depend on browser storage being enabled.
  }
}
