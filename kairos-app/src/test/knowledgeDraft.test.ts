import { describe, expect, it } from 'vitest';
import { clearKnowledgeDraft, readKnowledgeDraft, writeKnowledgeDraft } from '@/lib/knowledgeDraft';

function memoryStorage() {
  const rows = new Map<string, string>();
  return {
    getItem: (key: string) => rows.get(key) ?? null,
    setItem: (key: string, value: string) => { rows.set(key, value); },
    removeItem: (key: string) => { rows.delete(key); },
  };
}

describe('knowledge note drafts', () => {
  it('isolates new-note and per-note drafts', () => {
    const storage = memoryStorage();
    const draft = { title: 'نکته', content: 'پیش‌نویس خصوصی', tags: 'کار، ایده' };
    expect(writeKnowledgeDraft(null, draft, storage)).toBe(true);
    expect(writeKnowledgeDraft('note-1', { ...draft, title: 'نسخهٔ ویرایش' }, storage)).toBe(true);
    expect(readKnowledgeDraft(null, storage)).toMatchObject(draft);
    expect(readKnowledgeDraft('note-1', storage)?.title).toBe('نسخهٔ ویرایش');
    clearKnowledgeDraft(null, storage);
    expect(readKnowledgeDraft(null, storage)).toBeNull();
    expect(readKnowledgeDraft('note-1', storage)).not.toBeNull();
  });

  it('rejects oversized and malformed drafts and tolerates unavailable storage', () => {
    const storage = memoryStorage();
    expect(writeKnowledgeDraft(null, { title: '', content: 'x'.repeat(200_001), tags: '' }, storage)).toBe(false);
    storage.setItem('kairos.knowledge-draft.v1:new', '{broken');
    expect(readKnowledgeDraft(null, storage)).toBeNull();
    const blocked = { getItem: () => { throw Error('blocked'); }, setItem: () => { throw Error('blocked'); }, removeItem: () => { throw Error('blocked'); } };
    expect(readKnowledgeDraft(null, blocked)).toBeNull();
    expect(writeKnowledgeDraft(null, { title: '', content: 'x', tags: '' }, blocked)).toBe(false);
    expect(() => clearKnowledgeDraft(null, blocked)).not.toThrow();
  });
});
