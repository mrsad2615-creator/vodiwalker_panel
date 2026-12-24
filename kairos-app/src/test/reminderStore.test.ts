import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createHabit, createTask, db, ensureSettings } from '@/lib/db';
import { getTodayKey, addDays } from '@/lib/date';
import {
  completeFromReminder, createReminder, deleteReminder, logReminderEvent, postponeFromReminder, snoozeFromReminder, updateReminder,
} from '@/lib/reminderStore';
import { handleReminderAction, readKairosExtra, reminderTapTarget } from '@/lib/reminderActions';

beforeEach(async () => {
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

async function makeTask(overrides: Record<string, unknown> = {}) {
  return createTask({
    title: 'گزارش', description: '', dueDate: getTodayKey(), dueTime: '14:00', priority: 'medium', quadrant: 'q2',
    category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: true, reminderOffsetMin: 0,
    ...overrides,
  });
}

async function makeHabit() {
  return createHabit({
    name: 'پیاده‌روی', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
    reminderTime: '18:00', startDate: addDays(getTodayKey(), -10),
  });
}

describe('custom reminders', () => {
  it('rejects an empty title or an invalid time, and trims what it keeps', async () => {
    await expect(createReminder({ title: '   ', dateKey: getTodayKey(), time: '09:00' })).rejects.toThrow('empty-reminder');
    await expect(createReminder({ title: 'x', dateKey: getTodayKey(), time: '25:00' })).rejects.toThrow('invalid-reminder-time');
    await expect(createReminder({ title: 'x', dateKey: '2026-13-40', time: '09:00' })).rejects.toThrow('invalid-reminder-time');
    const row = await createReminder({ title: '  تماس با مادر  ', note: ' لطفاً ', dateKey: getTodayKey(), time: '20:00', repeat: 'daily', priority: 'high' });
    expect(row).toMatchObject({ title: 'تماس با مادر', note: 'لطفاً', active: true, repeat: 'daily', priority: 'high', postponeCount: 0 });
  });

  it('editing the time clears a snooze; an invalid edit keeps the old value', async () => {
    const row = await createReminder({ title: 'دارو', dateKey: getTodayKey(), time: '09:00' });
    await snoozeFromReminder({ source: 'custom', entityId: row.id, title: row.title }, 15);
    expect((await db.reminders.get(row.id))?.snoozedUntil).toBeTruthy();
    const edited = await updateReminder(row.id, { time: '10:30' });
    expect(edited).toMatchObject({ time: '10:30', snoozedUntil: null });
    expect((await updateReminder(row.id, { time: 'nope', title: '' })).time).toBe('10:30');
    expect((await db.reminders.get(row.id))?.title).toBe('دارو');
    await deleteReminder(row.id);
    expect(await db.reminders.get(row.id)).toBeUndefined();
  });

  it('done closes a one-off reminder and advances a recurring one, counting it', async () => {
    const once = await createReminder({ title: 'یک‌بار', dateKey: getTodayKey(), time: '09:00' });
    const daily = await createReminder({ title: 'هر روز', dateKey: getTodayKey(), time: '09:00', repeat: 'daily' });
    await completeFromReminder({ source: 'custom', entityId: once.id, title: once.title });
    await completeFromReminder({ source: 'custom', entityId: daily.id, title: daily.title });
    expect(await db.reminders.get(once.id)).toMatchObject({ active: false, doneCount: 1 });
    expect(await db.reminders.get(daily.id)).toMatchObject({ active: true, dateKey: addDays(getTodayKey(), 1), doneCount: 1 });
  });

  it('later moves a custom reminder one day and counts the postponement', async () => {
    const row = await createReminder({ title: 'خرید', dateKey: getTodayKey(), time: '09:00' });
    await postponeFromReminder({ source: 'custom', entityId: row.id, title: row.title });
    expect(await db.reminders.get(row.id)).toMatchObject({ dateKey: addDays(getTodayKey(), 1), postponeCount: 1 });
  });
});

describe('actions on task and habit reminders go through the normal write paths', () => {
  it('done completes the task once and logs it; a second done is a no-op', async () => {
    const task = await makeTask();
    await completeFromReminder({ source: 'task', entityId: task.id, title: task.title });
    expect((await db.tasks.get(task.id))?.status).toBe('completed');
    await completeFromReminder({ source: 'task', entityId: task.id, title: task.title });
    const log = await db.reminderLog.toArray();
    expect(log.map((row) => row.event)).toEqual(['done']);
    // The same ledger and undo entry as a tap in the app.
    expect((await db.eventHistory.toArray()).some((event) => event.entityId === task.id && event.kind === 'task.status')).toBe(true);
    expect((await db.undoHistory.toArray()).some((entry) => entry.entityId === task.id)).toBe(true);
  });

  it('later moves the task to tomorrow and raises its postpone count', async () => {
    const task = await makeTask();
    await postponeFromReminder({ source: 'task', entityId: task.id, title: task.title });
    expect(await db.tasks.get(task.id)).toMatchObject({ dueDate: addDays(getTodayKey(), 1), postponeCount: 1 });
  });

  it('a habit «امروز نه» is recorded as missed, never as done', async () => {
    const habit = await makeHabit();
    await postponeFromReminder({ source: 'habit', entityId: habit.id, title: habit.name, dateKey: getTodayKey() });
    expect(await db.habitLogs.get(`${habit.id}::${getTodayKey()}`)).toMatchObject({ status: 'missed' });
    await completeFromReminder({ source: 'habit', entityId: habit.id, title: habit.name, dateKey: getTodayKey() });
    expect(await db.habitLogs.get(`${habit.id}::${getTodayKey()}`)).toMatchObject({ status: 'completed' });
  });

  it('keeps the delivery history bounded', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    try {
      for (let index = 0; index < 505; index++) {
        vi.setSystemTime(new Date(2026, 11, 1, 0, 0, index));
        await logReminderEvent({ source: 'custom', entityId: 'r', title: `n${index}`, event: 'delivered' });
      }
    } finally {
      vi.useRealTimers();
    }
    expect(await db.reminderLog.count()).toBe(500);
    const oldest = await db.reminderLog.orderBy('at').first();
    expect(oldest?.title).toBe('n5');
  }, 60_000);
});

describe('native notification buttons', () => {
  it('reads the owner from new and pre-R21 alerts', () => {
    expect(readKairosExtra({ kairos: { source: 'habit', entityId: 'h', dateKey: '2026-12-20', title: 'x' } })).toMatchObject({ source: 'habit', entityId: 'h', dateKey: '2026-12-20' });
    expect(readKairosExtra({ taskId: 't' })).toMatchObject({ source: 'task', entityId: 't' });
    expect(readKairosExtra({ reminderId: 'r' })).toMatchObject({ source: 'custom', entityId: 'r' });
    expect(readKairosExtra({ kairos: { source: 'evil', entityId: 1 } })).toBeNull();
    expect(readKairosExtra(null)).toBeNull();
  });

  it('a plain tap opens the item\'s own room; a custom reminder opens its card in Settings (R22)', async () => {
    expect(reminderTapTarget('task')).toEqual({ tab: 'tasks', link: null });
    expect(reminderTapTarget('habit')).toEqual({ tab: 'habits', link: null });
    expect(reminderTapTarget('custom')).toEqual({ tab: 'settings', link: 'reminders' });
    // The link is one Settings takes, and it lands on the plan card.
    const { ROOM_LINK_TAB } = await import('@/lib/roomLinks');
    expect(ROOM_LINK_TAB.reminders).toBe('settings');
  });

  it('runs done, later and a plain tap from the notification', async () => {
    const task = await makeTask();
    const extra = { taskId: task.id, kairos: { source: 'task', entityId: task.id, dateKey: task.dueDate, title: task.title } };
    expect(await handleReminderAction('tap', extra)).toBe('opened');
    expect(await handleReminderAction('later', extra)).toBe('postponed');
    expect((await db.tasks.get(task.id))?.postponeCount).toBe(1);
    expect(await handleReminderAction('done', extra)).toBe('done');
    expect((await db.tasks.get(task.id))?.status).toBe('completed');
    expect(await handleReminderAction('done', { unrelated: true })).toBe('ignored');
    const events = (await db.reminderLog.toArray()).map((row) => row.event).sort();
    expect(events).toEqual(['done', 'opened', 'postponed']);
  });

  it('snooze on a custom reminder remembers the new time', async () => {
    const row = await createReminder({ title: 'دارو', dateKey: getTodayKey(), time: '09:00' });
    expect(await handleReminderAction('snooze', { reminderId: row.id, kairos: { source: 'custom', entityId: row.id, title: row.title } })).toBe('snoozed');
    const snoozed = (await db.reminders.get(row.id))?.snoozedUntil;
    expect(snoozed && Date.parse(snoozed) - Date.now()).toBeGreaterThan(14 * 60_000);
  });
});
