const KEY_PREFIX = 'kairos.knowledge-draft.v1:';
const MAX_TITLE = 300;
const MAX_CONTENT = 200_000;
const MAX_TAGS = 4_000;

export interface KnowledgeDraft {
  title: string;
  content: string;
  tags: string;
  savedAt: number;
}

function keyFor(noteId: string | null) {
  return `${KEY_PREFIX}${noteId ?? 'new'}`;
}

export function readKnowledgeDraft(noteId: string | null, storage?: Pick<Storage, 'getItem' | 'removeItem'>): KnowledgeDraft | null {
  try {
    const target = storage ?? window.localStorage;
    const raw = target.getItem(keyFor(noteId));
    if (!raw) return null;
    const value: unknown = JSON.parse(raw);
    if (!value || typeof value !== 'object') return null;
    const row = value as Record<string, unknown>;
    if (typeof row.title !== 'string' || row.title.length > MAX_TITLE ||
      typeof row.content !== 'string' || row.content.length > MAX_CONTENT ||
      typeof row.tags !== 'string' || row.tags.length > MAX_TAGS ||
      typeof row.savedAt !== 'number' || !Number.isFinite(row.savedAt)) {
      target.removeItem(keyFor(noteId));
      return null;
    }
    return { title: row.title, content: row.content, tags: row.tags, savedAt: row.savedAt };
  } catch {
    return null;
  }
}

export function writeKnowledgeDraft(
  noteId: string | null,
  draft: Pick<KnowledgeDraft, 'title' | 'content' | 'tags'>,
  storage?: Pick<Storage, 'setItem'>,
): boolean {
  if (draft.title.length > MAX_TITLE || draft.content.length > MAX_CONTENT || draft.tags.length > MAX_TAGS) return false;
  try {
    (storage ?? window.localStorage).setItem(keyFor(noteId), JSON.stringify({ ...draft, savedAt: Date.now() }));
    return true;
  } catch {
    return false;
  }
}

export function clearKnowledgeDraft(noteId: string | null, storage?: Pick<Storage, 'removeItem'>): void {
  try {
    (storage ?? window.localStorage).removeItem(keyFor(noteId));
  } catch {
    // Draft recovery is optional; IndexedDB remains the source of truth.
  }
}
