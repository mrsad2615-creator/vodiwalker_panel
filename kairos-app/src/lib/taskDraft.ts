const STORAGE_KEY = 'kairos.task-draft.v1';
const MAX_FIELD_LENGTH = 20_000;

export interface TaskDraft {
  title: string;
  description: string;
  savedAt: number;
}

/** Recover only an unfinished new-task draft. Never throw when storage is blocked or full. */
export function readTaskDraft(storage?: Pick<Storage, 'getItem' | 'removeItem'>): TaskDraft | null {
  try {
    const target = storage ?? window.localStorage;
    const raw = target.getItem(STORAGE_KEY);
    if (!raw) return null;
    const value: unknown = JSON.parse(raw);
    if (!value || typeof value !== 'object') return null;
    const row = value as Record<string, unknown>;
    if (typeof row.title !== 'string' || typeof row.description !== 'string' ||
      typeof row.savedAt !== 'number' || !Number.isFinite(row.savedAt) ||
      row.title.length > MAX_FIELD_LENGTH || row.description.length > MAX_FIELD_LENGTH) {
      target.removeItem(STORAGE_KEY);
      return null;
    }
    return { title: row.title, description: row.description, savedAt: row.savedAt };
  } catch {
    return null;
  }
}

export function writeTaskDraft(
  draft: Pick<TaskDraft, 'title' | 'description'>,
  storage?: Pick<Storage, 'setItem'>,
): boolean {
  if (draft.title.length > MAX_FIELD_LENGTH || draft.description.length > MAX_FIELD_LENGTH) return false;
  try {
    const target = storage ?? window.localStorage;
    target.setItem(STORAGE_KEY, JSON.stringify({ ...draft, savedAt: Date.now() }));
    return true;
  } catch {
    return false;
  }
}

export function clearTaskDraft(storage?: Pick<Storage, 'removeItem'>): void {
  try {
    const target = storage ?? window.localStorage;
    target.removeItem(STORAGE_KEY);
  } catch {
    // Storage may be unavailable in private browsing; task creation must still work.
  }
}
