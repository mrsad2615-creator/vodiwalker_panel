import { db } from './db';
import { getTodayKey } from './date';
import { createId } from './format';
import { normalizeCommand } from './commands';
import type { KairosEvent } from './events';
import type { Task } from '@/types/domain';
import type { UndoEntry } from './undo';

/** Only the explicitly supported request is intercepted; never guess titles. */
export function wantsTodayTaskList(text: string): boolean {
  const q = normalizeCommand(text);
  return /امروز/.test(q) && !/فردا/.test(q) && /(وظیفه|وظایف|کارها|کارهای|لیست کار|فهرست کار)/.test(q)
    && /(بساز|ایجاد کن|درست کن|اضافه کن|ثبت کن|بنویس)/.test(q);
}

export function parseTaskLines(raw: string): string[] {
  return raw.split(/\r?\n/).map((line) => line.replace(/^\s*(?:[-*•]\s+|[0-9۰-۹]+[.)،-]\s*)/, '').trim()).filter(Boolean);
}

export function validateTaskTitles(titles: string[]): string | null {
  if (!titles.length) return 'حداقل یک عنوان بنویس.';
  if (titles.length > 20) return 'در هر نوبت حداکثر ۲۰ وظیفه بساز.';
  if (titles.some((title) => title.length > 160)) return 'هر عنوان باید حداکثر ۱۶۰ نویسه باشد.';
  const keys = titles.map(normalizeCommand);
  if (keys.some((key) => !key)) return 'برای هر وظیفه عنوان معنادار بنویس.';
  if (new Set(keys).size !== keys.length) return 'عنوان تکراری در فهرست هست؛ آن را اصلاح کن.';
  return null;
}

/** Called only after the explicit preview confirmation; all or nothing. */
export async function createConfirmedTodayTasks(titles: string[], dateKey: string, confirmed: boolean): Promise<Task[]> {
  const error = validateTaskTitles(titles);
  if (!confirmed || error || dateKey !== getTodayKey()) throw new Error(error ?? 'confirmation-or-date-invalid');
  const now = new Date().toISOString();
  const tasks: Task[] = titles.map((title) => ({
    id: createId('tsk'), title, description: '', dueDate: dateKey, dueTime: null,
    priority: 'medium', quadrant: 'q2', category: 'personal', tags: [], status: 'todo',
    subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0,
    archived: false, postponeCount: 0, createdAt: now, updatedAt: now,
    completedDate: null, completedAt: null,
  }));
  const events: KairosEvent[] = tasks.map((task) => ({
    id: createId('evt'), at: now, kind: 'task.created', entity: 'task', entityId: task.id,
    source: 'user', level: 2, data: { via: 'assistant-confirmed', hasDueDate: true },
  }));
  await db.transaction('rw', [db.tasks, db.eventHistory, db.undoHistory], async () => {
    if (dateKey !== getTodayKey()) throw new Error('confirmation-or-date-invalid');
    await db.tasks.bulkAdd(tasks);
    await db.eventHistory.bulkAdd(events);
    const latest = await db.undoHistory.orderBy('at').last();
    const previous = latest ? Date.parse(latest.at) : NaN;
    const at = new Date(Math.max(Date.now(), Number.isFinite(previous) ? previous + 1 : 0)).toISOString();
    await db.undoHistory.add({ id: createId('und'), at, kind: 'assistant.task.batch', entity: 'system',
      entityId: createId('batch'), label: 'فهرست ساخته‌شده با دستیار', before: null,
      after: { version: 1, tasks }, undoneAt: null });
  });
  return tasks;
}

/** The batch entry is not handled by generic undo. Never delete user data.
 * Archive only exact, unchanged task snapshots, all or none, after confirmation.
 * This does not solve Android/WebView cross-process timer synchronization. */
export function assistantBatchTasks(entry: UndoEntry | null | undefined): Task[] | null {
  if (!entry || entry.kind !== 'assistant.task.batch' || entry.entity !== 'system' || entry.undoneAt || entry.before !== null) return null;
  const after = entry.after as { version?: unknown; tasks?: unknown } | null;
  if (!after || after.version !== 1 || !Array.isArray(after.tasks) || after.tasks.length < 1 || after.tasks.length > 20) return null;
  const rows = after.tasks as Task[];
  if (rows.some((row) => !row || typeof row.id !== 'string' || !row.id || typeof row.title !== 'string' || row.archived !== false || row.sample === true) || new Set(rows.map((row) => row.id)).size !== rows.length) return null;
  return rows;
}

export async function archiveAssistantBatch(reviewed: UndoEntry, confirmed: boolean, liveLinkedTaskId: string | null): Promise<void> {
  if (!confirmed) throw new Error('تأیید لازم است.');
  await db.transaction('rw', [db.tasks, db.undoHistory, db.eventHistory, db.activeRun, db.focusSessions], async () => {
    const entry = await db.undoHistory.get(reviewed.id);
    if (JSON.stringify(entry) !== JSON.stringify(reviewed)) throw new Error('فهرست تغییر کرده است؛ دوباره بررسی کن.');
    const expected = assistantBatchTasks(entry);
    if (!entry || !expected) throw new Error('این فهرست دیگر قابل بازگردانی نیست.');
    const ids = new Set(expected.map((row) => row.id));
    if (liveLinkedTaskId && ids.has(liveLinkedTaskId)) throw new Error('یکی از وظایف به تایمر فعلی متصل است؛ ابتدا اتصال را بردار.');
    const [current, activeRun, allTasks, sessions] = await Promise.all([
      db.tasks.bulkGet([...ids]), db.activeRun.get('active'), db.tasks.toArray(), db.focusSessions.where('taskId').anyOf([...ids]).count(),
    ]);
    if (current.some((row, index) => !row || JSON.stringify(row) !== JSON.stringify(expected[index]))) throw new Error('حداقل یک وظیفه تغییر کرده یا حذف شده است؛ هیچ موردی بایگانی نشد.');
    if ((activeRun?.linkedTaskId && ids.has(activeRun.linkedTaskId)) || sessions > 0 || allTasks.some((row) => !ids.has(row.id) && row.dependsOn?.some((id) => ids.has(id)))) {
      throw new Error('حداقل یک وظیفه به تمرکز یا وظیفهٔ دیگری مرتبط است؛ هیچ موردی بایگانی نشد.');
    }
    const now = new Date().toISOString();
    const archived = expected.map((row) => ({ ...row, archived: true, updatedAt: now }));
    await db.tasks.bulkPut(archived);
    await db.undoHistory.put({ ...entry, undoneAt: now });
    // Make each archive independently reversible from the existing undo manager.
    const latest = await db.undoHistory.orderBy('at').last();
    const base = Math.max(Date.now(), latest && Number.isFinite(Date.parse(latest.at)) ? Date.parse(latest.at) + 1 : 0);
    await db.undoHistory.bulkAdd(expected.map((row, index) => ({ id: createId('und'), at: new Date(base + index).toISOString(), kind: 'task.archive' as const,
      entity: 'task' as const, entityId: row.id, label: 'بایگانی بازگردانی فهرست دستیار', before: row, after: archived[index], undoneAt: null })));
    await db.eventHistory.bulkAdd(expected.map((row) => ({ id: createId('evt'), at: now, kind: 'task.archived' as const,
      entity: 'task' as const, entityId: row.id, source: 'undo' as const, level: 2 as const, data: { via: 'assistant-batch', archived: true } })));
  });
}
