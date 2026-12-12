import { describe, expect, it } from 'vitest';
import { clearTaskDraft, readTaskDraft, writeTaskDraft } from '@/lib/taskDraft';

function memoryStorage() {
  const rows = new Map<string, string>();
  return {
    getItem: (key: string) => rows.get(key) ?? null,
    setItem: (key: string, value: string) => { rows.set(key, value); },
    removeItem: (key: string) => { rows.delete(key); },
  };
}

describe('recoverable task draft', () => {
  it('round-trips title and description and clears only after explicit success flow', () => {
    const storage = memoryStorage();
    expect(writeTaskDraft({ title: 'جلسهٔ فردا', description: 'یادداشت فارسی و لینک' }, storage)).toBe(true);
    expect(readTaskDraft(storage)).toMatchObject({ title: 'جلسهٔ فردا', description: 'یادداشت فارسی و لینک' });
    clearTaskDraft(storage);
    expect(readTaskDraft(storage)).toBeNull();
  });

  it('rejects malformed and oversized drafts without throwing', () => {
    const storage = memoryStorage();
    expect(writeTaskDraft({ title: 'x'.repeat(20_001), description: '' }, storage)).toBe(false);
    storage.setItem('kairos.task-draft.v1', '{broken');
    expect(readTaskDraft(storage)).toBeNull();
  });

  it('does not throw when storage is unavailable', () => {
    const broken = {
      getItem: () => { throw new Error('blocked'); },
      setItem: () => { throw new Error('quota'); },
      removeItem: () => { throw new Error('blocked'); },
    };
    expect(readTaskDraft(broken)).toBeNull();
    expect(writeTaskDraft({ title: 'task', description: '' }, broken)).toBe(false);
    expect(() => clearTaskDraft(broken)).not.toThrow();
  });
});
