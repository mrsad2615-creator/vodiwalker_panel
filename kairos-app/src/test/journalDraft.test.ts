import { describe, expect, it } from 'vitest';
import { clearJournalDraft, readJournalDraft, writeJournalDraft } from '@/lib/journalDraft';

function memoryStorage() {
  const rows = new Map<string, string>();
  return {
    getItem: (key: string) => rows.get(key) ?? null,
    setItem: (key: string, value: string) => { rows.set(key, value); },
    removeItem: (key: string) => { rows.delete(key); },
  };
}

describe('recoverable journal drafts', () => {
  it('keeps drafts isolated by day and clears only the requested day', () => {
    const storage = memoryStorage();
    const first = { mood: 4, highlight: 'خبر خوب', note: 'امروز پیش‌نویس' };
    expect(writeJournalDraft('2026-11-20', first, storage)).toBe(true);
    expect(writeJournalDraft('2026-11-21', { mood: 2, highlight: '', note: 'فردا' }, storage)).toBe(true);
    expect(readJournalDraft('2026-11-20', storage)).toEqual(first);
    clearJournalDraft('2026-11-20', storage);
    expect(readJournalDraft('2026-11-20', storage)).toBeNull();
    expect(readJournalDraft('2026-11-21', storage)?.note).toBe('فردا');
  });

  it('rejects malformed fields and safely handles blocked storage', () => {
    const storage = memoryStorage();
    expect(writeJournalDraft('2026-11-20', { mood: 6, highlight: '', note: '' }, storage)).toBe(false);
    storage.setItem('kairos.journal-draft.v1:2026-11-20', JSON.stringify({ mood: 3, highlight: '', note: 'x'.repeat(2001) }));
    expect(readJournalDraft('2026-11-20', storage)).toBeNull();
    const blocked = { getItem: () => { throw Error('blocked'); }, setItem: () => { throw Error('blocked'); }, removeItem: () => { throw Error('blocked'); } };
    expect(readJournalDraft('2026-11-20', blocked)).toBeNull();
    expect(writeJournalDraft('2026-11-20', { mood: 3, highlight: '', note: 'text' }, blocked)).toBe(false);
    expect(() => clearJournalDraft('2026-11-20', blocked)).not.toThrow();
  });
});
