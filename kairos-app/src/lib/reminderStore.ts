import type { KairosReminder, ReminderLogEntry, ReminderPriority, ReminderSource, RecurrenceRule } from '@/types/domain';
import { db, setTaskStatus, updateTask, upsertHabitLog } from './db';
import { addDays, getTodayKey } from './date';
import { createId } from './format';
import { advanceCustom, validClock } from './reminderPlan';

/**
 * Writes for reminders: the user's own reminders, the actions every reminder
 * offers (done, snooze, later) and the device's delivery history.
 *
 * An action on a task or habit reminder changes the task or habit itself
 * through the normal write paths (undo, ledger, postpone count), so a
 * reminder can never disagree with the item it is about.
 */

const MAX_LOG = 500;

export interface ReminderDraft {
  title: string;
  note?: string;
  dateKey: string;
  time: string;
  repeat?: RecurrenceRule;
  priority?: ReminderPriority;
}

function validDay(value: string): boolean {
  return /^\d{4}-\d{2}-\d{2}$/.test(value) && Number.isFinite(Date.parse(`${value}T00:00:00`));
}

export async function createReminder(draft: ReminderDraft): Promise<KairosReminder> {
  const title = draft.title.trim().slice(0, 300);
  if (!title) throw new Error('empty-reminder');
  if (!validDay(draft.dateKey) || !validClock(draft.time)) throw new Error('invalid-reminder-time');
  const now = new Date().toISOString();
  const row: KairosReminder = {
    id: createId('rem'),
    title,
    note: (draft.note ?? '').trim().slice(0, 2000),
    dateKey: draft.dateKey,
    time: draft.time,
    repeat: draft.repeat ?? 'none',
    priority: draft.priority ?? 'normal',
    active: true,
    snoozedUntil: null,
    postponeCount: 0,
    doneCount: 0,
    lastDoneAt: null,
    createdAt: now,
    updatedAt: now,
  };
  await db.reminders.add(row);
  return row;
}

export async function updateReminder(id: string, patch: Partial<ReminderDraft> & { active?: boolean }): Promise<KairosReminder> {
  return db.transaction('rw', db.reminders, async () => {
    const current = await db.reminders.get(id);
    if (!current) throw new Error('reminder-missing');
    const next: KairosReminder = {
      ...current,
      ...(patch.title !== undefined ? { title: patch.title.trim().slice(0, 300) || current.title } : {}),
      ...(patch.note !== undefined ? { note: patch.note.trim().slice(0, 2000) } : {}),
      ...(patch.dateKey !== undefined && validDay(patch.dateKey) ? { dateKey: patch.dateKey } : {}),
      ...(patch.time !== undefined && validClock(patch.time) ? { time: patch.time } : {}),
      ...(patch.repeat ? { repeat: patch.repeat } : {}),
      ...(patch.priority ? { priority: patch.priority } : {}),
      ...(patch.active !== undefined ? { active: patch.active } : {}),
      // Editing the time is a fresh start for the alert.
      ...(patch.dateKey !== undefined || patch.time !== undefined ? { snoozedUntil: null } : {}),
      updatedAt: new Date().toISOString(),
    };
    await db.reminders.put(next);
    return next;
  });
}

export async function deleteReminder(id: string): Promise<void> {
  await db.reminders.delete(id);
}

export async function logReminderEvent(entry: Omit<ReminderLogEntry, 'id' | 'at'> & { at?: string }): Promise<void> {
  await db.transaction('rw', db.reminderLog, async () => {
    await db.reminderLog.add({ ...entry, id: createId('rlog'), at: entry.at ?? new Date().toISOString() });
    const count = await db.reminderLog.count();
    if (count > MAX_LOG) {
      const oldest = await db.reminderLog.orderBy('at').limit(count - MAX_LOG).primaryKeys();
      await db.reminderLog.bulkDelete(oldest);
    }
  });
}

export interface ReminderTarget {
  source: ReminderSource;
  entityId: string;
  title: string;
  /** The occurrence date the action is about (habit day, task due date). */
  dateKey?: string;
}

/** Done: completes the task, logs the habit for that day, or closes/advances a custom reminder. */
export async function completeFromReminder(target: ReminderTarget): Promise<void> {
  const now = new Date().toISOString();
  if (target.source === 'task') {
    const task = await db.tasks.get(target.entityId);
    if (!task || task.status === 'completed') return;
    await setTaskStatus(task.id, 'completed');
  } else if (target.source === 'habit') {
    const habit = await db.habits.get(target.entityId);
    if (!habit) return;
    const dateKey = target.dateKey ?? getTodayKey();
    await upsertHabitLog(habit.id, dateKey, 'completed', habit.trackingMode === 'quantitative' ? Math.max(1, habit.targetValue) : 1);
  } else {
    await db.transaction('rw', db.reminders, async () => {
      const current = await db.reminders.get(target.entityId);
      if (!current) return;
      const next = advanceCustom(current);
      await db.reminders.put({
        ...current,
        ...(next ? { dateKey: next } : { active: false }),
        snoozedUntil: null,
        doneCount: (current.doneCount ?? 0) + 1,
        lastDoneAt: now,
        updatedAt: now,
      });
    });
  }
  await logReminderEvent({ source: target.source, entityId: target.entityId, title: target.title, event: 'done' });
}

/** Snooze: a custom reminder remembers it; task and habit alerts are re-sent once. Returns the new time. */
export async function snoozeFromReminder(target: ReminderTarget, minutes: number): Promise<Date> {
  const until = new Date(Date.now() + Math.max(1, minutes) * 60_000);
  if (target.source === 'custom') {
    await db.transaction('rw', db.reminders, async () => {
      const current = await db.reminders.get(target.entityId);
      if (!current) return;
      await db.reminders.put({ ...current, snoozedUntil: until.toISOString(), updatedAt: new Date().toISOString() });
    });
  }
  await logReminderEvent({ source: target.source, entityId: target.entityId, title: target.title, event: 'snoozed', detail: until.toISOString() });
  return until;
}

/**
 * Later: a task moves to tomorrow (its postpone count rises through the normal
 * edit path); a custom reminder moves one day; a habit day is recorded as
 * skipped — an explicit choice, shown as missed, never as done.
 */
export async function postponeFromReminder(target: ReminderTarget): Promise<void> {
  const todayKey = getTodayKey();
  if (target.source === 'task') {
    const task = await db.tasks.get(target.entityId);
    if (!task || task.status === 'completed') return;
    const base = task.dueDate && task.dueDate > todayKey ? task.dueDate : todayKey;
    await updateTask(task.id, { dueDate: addDays(base, 1) });
    await logReminderEvent({ source: 'task', entityId: task.id, title: target.title, event: 'postponed', detail: addDays(base, 1) });
    return;
  }
  if (target.source === 'habit') {
    const habit = await db.habits.get(target.entityId);
    if (!habit) return;
    await upsertHabitLog(habit.id, target.dateKey ?? todayKey, 'missed', 0, 'امروز نه (از یادآور)');
    await logReminderEvent({ source: 'habit', entityId: habit.id, title: target.title, event: 'skipped', detail: target.dateKey ?? todayKey });
    return;
  }
  await db.transaction('rw', db.reminders, async () => {
    const current = await db.reminders.get(target.entityId);
    if (!current) return;
    const base = current.dateKey > todayKey ? current.dateKey : todayKey;
    await db.reminders.put({
      ...current,
      dateKey: addDays(base, 1),
      snoozedUntil: null,
      postponeCount: (current.postponeCount ?? 0) + 1,
      updatedAt: new Date().toISOString(),
    });
  });
  await logReminderEvent({ source: 'custom', entityId: target.entityId, title: target.title, event: 'postponed' });
}
