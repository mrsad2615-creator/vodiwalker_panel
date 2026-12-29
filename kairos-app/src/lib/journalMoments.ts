import type { JournalMoment, JournalMomentKind, JournalMomentLinks } from '@/types/domain';
import { db } from './db';
import { createId } from './format';
import { toDateKey } from './date';

/**
 * Writes for the journal timeline. An edit keeps the earlier wording in
 * `revisions` (newest last, at most 20), so changing a moment never silently
 * loses what was written. Deleting is explicit and asks for the row the UI saw.
 */

const MAX_TEXT = 20_000;
const MAX_REVISIONS = 20;

function cleanLinks(links?: JournalMomentLinks): JournalMomentLinks | undefined {
  if (!links) return undefined;
  const out: JournalMomentLinks = {};
  for (const key of ['taskIds', 'habitIds', 'focusSessionIds'] as const) {
    const ids = Array.from(new Set((links[key] ?? []).filter((id) => typeof id === 'string' && id))).slice(0, 50);
    if (ids.length) out[key] = ids;
  }
  return Object.keys(out).length ? out : undefined;
}

function scale(value: number | null | undefined): number | null {
  return typeof value === 'number' && Number.isInteger(value) && value >= 1 && value <= 5 ? value : null;
}

export interface MomentDraft {
  kind: JournalMomentKind;
  text: string;
  important?: boolean;
  /** ISO time; defaults to now. The date follows it. */
  at?: string;
  mood?: number | null;
  energy?: number | null;
  links?: JournalMomentLinks;
}

export async function addMoment(draft: MomentDraft): Promise<JournalMoment> {
  const text = draft.text.trim().slice(0, MAX_TEXT);
  if (!text) throw new Error('empty-moment');
  const now = new Date();
  const at = draft.at && Number.isFinite(Date.parse(draft.at)) ? new Date(draft.at) : now;
  const row: JournalMoment = {
    id: createId('mom'),
    dateKey: toDateKey(at),
    at: at.toISOString(),
    kind: draft.kind,
    text,
    important: draft.important === true,
    mood: scale(draft.mood),
    energy: scale(draft.energy),
    links: cleanLinks(draft.links),
    createdAt: now.toISOString(),
    updatedAt: now.toISOString(),
  };
  await db.journalMoments.add(row);
  return row;
}

export async function updateMoment(id: string, patch: Partial<MomentDraft>): Promise<JournalMoment> {
  return db.transaction('rw', db.journalMoments, async () => {
    const current = await db.journalMoments.get(id);
    if (!current) throw new Error('moment-missing');
    const now = new Date().toISOString();
    const nextText = patch.text !== undefined ? patch.text.trim().slice(0, MAX_TEXT) : current.text;
    if (!nextText) throw new Error('empty-moment');
    const revisions = nextText !== current.text
      ? [...(current.revisions ?? []), { at: current.updatedAt, text: current.text }].slice(-MAX_REVISIONS)
      : current.revisions;
    const at = patch.at && Number.isFinite(Date.parse(patch.at)) ? new Date(patch.at) : null;
    const next: JournalMoment = {
      ...current,
      ...(patch.kind ? { kind: patch.kind } : {}),
      ...(patch.important !== undefined ? { important: patch.important } : {}),
      ...(patch.mood !== undefined ? { mood: scale(patch.mood) } : {}),
      ...(patch.energy !== undefined ? { energy: scale(patch.energy) } : {}),
      ...(patch.links !== undefined ? { links: cleanLinks(patch.links) } : {}),
      ...(at ? { at: at.toISOString(), dateKey: toDateKey(at) } : {}),
      text: nextText,
      revisions,
      updatedAt: now,
    };
    await db.journalMoments.put(next);
    return next;
  });
}

export async function toggleMomentImportant(id: string): Promise<void> {
  await db.transaction('rw', db.journalMoments, async () => {
    const current = await db.journalMoments.get(id);
    if (!current) return;
    await db.journalMoments.put({ ...current, important: !current.important, updatedAt: new Date().toISOString() });
  });
}

export async function deleteMoment(id: string, expectedUpdatedAt?: string): Promise<void> {
  await db.transaction('rw', db.journalMoments, async () => {
    const current = await db.journalMoments.get(id);
    if (!current) return;
    if (expectedUpdatedAt && current.updatedAt !== expectedUpdatedAt) throw new Error('moment-changed');
    await db.journalMoments.delete(id);
  });
}
