import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import Dexie from 'dexie';
import { db } from '@/lib/db';
import { addMoment } from '@/lib/journalMoments';
import { createReminder } from '@/lib/reminderStore';
import { quietHoursOf } from '@/lib/reminderPlan';

/**
 * Migration proof for R21: a genuine v9 database (every table as shipped at
 * v9, with realistic rows) is opened by the app at v10. Every row must survive
 * unchanged, the three new tables must exist and start empty, and rows written
 * before R21 must read sensibly without the new optional fields.
 */

const DB_NAME = 'KairosLuxuryProductivityDB';

/** The cumulative schema at v9, exactly as shipped (lib/db.ts v1–v9). */
const V9_SCHEMA = {
  tasks: 'id, dueDate, status, priority, quadrant, category, archived, completedDate, createdAt, goalId, projectId',
  habits: 'id, archived, startDate, createdAt',
  habitLogs: 'id, habitId, dateKey, [habitId+dateKey], status',
  focusSessions: 'id, dateKey, taskId, mode, startedAt',
  goals: 'id, completed, category, deadline',
  settings: 'id',
  activeRun: 'id, updatedAt',
  journal: 'id, dateKey',
  eventHistory: 'id, at, kind, entity, entityId',
  undoHistory: 'id, at, kind, entityId',
  permissionGrants: 'id, action, expiresAt, revokedAt',
  migrationLog: 'id, at',
  projects: 'id, goalId, status, dueDate, createdAt',
  projectStages: 'id, projectId, order, done',
  assistantHistory: 'id, createdAt',
  knowledgeNotes: 'id, updatedAt, pinned, *tags',
  companionMedia: 'id, createdAt, isHidden, isFeatured',
  companionVaultKeys: 'id',
} as const;

const now = '2026-12-01T09:00:00.000Z';
const tasks = Array.from({ length: 12 }, (_, index) => ({
  id: `tsk-v9-${index}`, title: `کار ${index}`, description: '', dueDate: '2026-12-20', dueTime: null, plannedStartTime: null,
  priority: 'medium', quadrant: 'q2', category: 'work', tags: [], status: index % 3 === 0 ? 'completed' : 'todo', subtasks: [],
  recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0, archived: false, postponeCount: index % 4,
  goalId: null, projectId: null, estimateMin: null, dependsOn: index === 5 ? ['tsk-v9-4'] : [],
  completedAt: index % 3 === 0 ? now : null, completedDate: index % 3 === 0 ? '2026-12-01' : null, createdAt: now, updatedAt: now,
}));
const habit = {
  id: 'hab-v9', name: 'کتاب', description: '', icon: 'book', accentColor: '#b9a2ff', scheduleType: 'daily',
  scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
  reminderTime: '21:00', archived: false, startDate: '2026-11-01', createdAt: now, updatedAt: now,
};
const journal = { id: 'journal-2026-12-01', dateKey: '2026-12-01', mood: 4, note: 'یادداشت پیش از R21', highlight: 'خط مهم', createdAt: now, updatedAt: now };
const note = { id: 'note-v9', title: 'یادداشت', content: 'محتوا', tags: ['a'], pinned: false, createdAt: now, updatedAt: now };
const settings = { id: 'default', accentColor: '#b9a2ff', homeMode: 'compact', displayName: 'کاربر v9', notificationsEnabled: true, updatedAt: now };

beforeAll(async () => {
  db.close();
  await Dexie.delete(DB_NAME);
  const legacy = new Dexie(DB_NAME);
  legacy.version(9).stores(V9_SCHEMA);
  await legacy.open();
  await legacy.table('tasks').bulkPut(tasks);
  await legacy.table('habits').put(habit);
  await legacy.table('habitLogs').put({ id: 'hab-v9::2026-12-01', habitId: 'hab-v9', dateKey: '2026-12-01', status: 'partial', value: 0.5, updatedAt: now });
  await legacy.table('journal').put(journal);
  await legacy.table('knowledgeNotes').put(note);
  await legacy.table('settings').put(settings);
  legacy.close();
  await db.open();
});

afterAll(() => {
  db.close();
});

describe('schema v9 → v10 migration', () => {
  it('opens at v10 with every earlier row intact', async () => {
    expect(db.verno).toBe(10);
    expect(await db.tasks.count()).toBe(tasks.length);
    expect(await db.tasks.get('tsk-v9-5')).toEqual(tasks[5]);
    expect(await db.habits.get('hab-v9')).toEqual(habit);
    expect(await db.habitLogs.get('hab-v9::2026-12-01')).toMatchObject({ status: 'partial', value: 0.5 });
    expect(await db.journal.get(journal.id)).toEqual(journal);
    expect(await db.knowledgeNotes.get(note.id)).toEqual(note);
    expect(await db.settings.get('default')).toEqual(settings);
  });

  it('adds the journal timeline, custom reminders and the reminder history, empty', async () => {
    expect(db.tables.map((table) => table.name)).toEqual(expect.arrayContaining(['journalMoments', 'reminders', 'reminderLog']));
    expect(await db.journalMoments.count()).toBe(0);
    expect(await db.reminders.count()).toBe(0);
    expect(await db.reminderLog.count()).toBe(0);
  });

  it('reads pre-R21 rows without the new optional fields', async () => {
    const saved = await db.habits.get('hab-v9');
    expect(saved?.category).toBeUndefined();
    expect(saved?.goalId).toBeUndefined();
    expect((await db.journal.get(journal.id))?.energy).toBeUndefined();
    // No quiet hours were ever chosen: they stay off, with the documented default window.
    expect(quietHoursOf((await db.settings.get('default'))!)).toEqual({ enabled: false, start: '23:00', end: '07:00' });
  });

  it('accepts new rows in the new tables after the upgrade', async () => {
    const moment = await addMoment({ kind: 'win', text: 'اولین لحظه بعد از ارتقا' });
    const reminder = await createReminder({ title: 'اولین یادآور', dateKey: '2026-12-21', time: '09:00' });
    expect(await db.journalMoments.where('dateKey').equals(moment.dateKey).count()).toBe(1);
    expect(await db.reminders.where('dateKey').equals('2026-12-21').first()).toEqual(reminder);
  });
});
