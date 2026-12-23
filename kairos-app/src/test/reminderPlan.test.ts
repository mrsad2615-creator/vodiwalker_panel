import { describe, expect, it } from 'vitest';
import type { Habit, HabitLog, KairosReminder, Task } from '@/types/domain';
import {
  advanceCustom, agendaBucket, applyQuietHours, inQuietHours, nextCustomAlert, planReminders, quietHoursOf,
} from '@/lib/reminderPlan';

// Saturday 2026-12-19, 10:00 local.
const NOW = new Date(2026, 11, 19, 10, 0);
const TODAY = '2026-12-19';

function task(id: string, overrides: Partial<Task> = {}): Task {
  return {
    id, title: `کار ${id}`, description: '', status: 'todo', quadrant: 'q2', priority: 'medium', category: 'work', tags: [],
    subtasks: [], dueDate: TODAY, dueTime: '14:00', plannedStartTime: null, recurrence: 'none', reminderEnabled: true,
    reminderOffsetMin: 0, archived: false, postponeCount: 0, completedAt: null, completedDate: null, createdAt: '', updatedAt: '',
    ...overrides,
  } as Task;
}

function habit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: 'h1', name: 'پیاده‌روی', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
    reminderTime: '18:30', archived: false, startDate: '2026-11-01', createdAt: '', updatedAt: '', ...overrides,
  };
}

function reminder(overrides: Partial<KairosReminder> = {}): KairosReminder {
  return {
    id: 'r1', title: 'تماس با مادر', note: '', dateKey: TODAY, time: '20:00', repeat: 'none', priority: 'normal',
    active: true, snoozedUntil: null, postponeCount: 0, doneCount: 0, lastDoneAt: null, createdAt: '', updatedAt: '',
    ...overrides,
  };
}

const empty = { tasks: [], habits: [], habitLogs: [], reminders: [], settings: {}, now: NOW };

describe('reminder plan', () => {
  it('quiet hours are off by default, default to 23:00–07:00, and may cross midnight', () => {
    expect(quietHoursOf({})).toEqual({ enabled: false, start: '23:00', end: '07:00' });
    expect(quietHoursOf({ quietHoursEnabled: true, quietStart: '25:00', quietEnd: 'x' })).toEqual({ enabled: true, start: '23:00', end: '07:00' });
    const quiet = quietHoursOf({ quietHoursEnabled: true });
    expect(inQuietHours(new Date(2026, 11, 19, 23, 30), quiet)).toBe(true);
    expect(inQuietHours(new Date(2026, 11, 20, 6, 59), quiet)).toBe(true);
    expect(inQuietHours(new Date(2026, 11, 20, 7, 0), quiet)).toBe(false);
    expect(inQuietHours(new Date(2026, 11, 19, 22, 59), quiet)).toBe(false);
    // A daytime window works too.
    expect(inQuietHours(new Date(2026, 11, 19, 13, 0), { enabled: true, start: '12:00', end: '14:00' })).toBe(true);
  });

  it('defers an alert in quiet hours to the end of the window, never drops it', () => {
    const quiet = quietHoursOf({ quietHoursEnabled: true });
    const late = applyQuietHours(new Date(2026, 11, 19, 23, 30), quiet);
    expect(late.deferred).toBe(true);
    expect(late.at).toEqual(new Date(2026, 11, 20, 7, 0));
    const early = applyQuietHours(new Date(2026, 11, 20, 5, 0), quiet);
    expect(early.at).toEqual(new Date(2026, 11, 20, 7, 0));
    const plan = planReminders({ ...empty, tasks: [task('a', { dueTime: '23:30' })], settings: { quietHoursEnabled: true } });
    expect(plan).toHaveLength(1);
    expect(plan[0]).toMatchObject({ deferred: true, originalAt: new Date(2026, 11, 19, 23, 30) });
    expect(plan[0].at).toEqual(new Date(2026, 11, 20, 7, 0));
  });

  it('plans task, habit and custom alerts with lead time, voice and groups', () => {
    const plan = planReminders({
      ...empty,
      tasks: [task('a', { reminderOffsetMin: 30, quadrant: 'q1' })],
      habits: [habit()],
      reminders: [reminder()],
      horizonDays: 0,
    });
    expect(plan.map((row) => [row.source, row.at.getHours(), row.at.getMinutes(), row.group])).toEqual([
      ['task', 13, 30, 'kairos-tasks'],
      ['habit', 18, 30, 'kairos-habits'],
      ['custom', 20, 0, 'kairos-custom'],
    ]);
    expect(plan[0].priority).toBe('high');
    expect(plan[0].voice).toMatchObject({ kind: 'lead', minutesBefore: 30 });
    for (const row of plan) expect(row.message.title).toContain(row.title);
  });

  it('skips finished, archived, sample and past items; habits stop for any record of the day', () => {
    const plan = planReminders({
      ...empty,
      tasks: [
        task('done', { status: 'completed' }),
        task('archived', { archived: true }),
        task('sample', { sample: true }),
        task('past', { dueTime: '09:00' }),
        task('silent', { reminderEnabled: false }),
      ],
      habits: [habit({ id: 'logged' }), habit({ id: 'skipped' }), habit({ id: 'weekly', scheduleType: 'weekly_target' }), habit({ id: 'later', startDate: '2026-12-25' })],
      habitLogs: [
        { id: 'logged::2026-12-19', habitId: 'logged', dateKey: TODAY, status: 'partial', value: 0.5 } as HabitLog,
        { id: 'skipped::2026-12-19', habitId: 'skipped', dateKey: TODAY, status: 'missed', value: 0 } as HabitLog,
      ],
      horizonDays: 0,
    });
    expect(plan).toEqual([]);
  });

  it('plans each scheduled habit day across the horizon (today plus seven)', () => {
    const plan = planReminders({ ...empty, habits: [habit()], horizonDays: 7 });
    expect(plan).toHaveLength(8);
    expect(new Set(plan.map((row) => row.key)).size).toBe(8);
  });

  it('dedupes: one alert per item and never two with the same title in the same minute', () => {
    const twins = [task('a', { title: 'جلسه' }), task('b', { title: 'جلسه' })];
    const plan = planReminders({ ...empty, tasks: twins, reminders: [reminder({ title: 'جلسه', time: '14:00' })] });
    expect(plan).toHaveLength(1);
  });

  it('custom reminders honour a snooze, advance when recurring and never stay in the past', () => {
    const snoozed = reminder({ snoozedUntil: new Date(2026, 11, 19, 10, 15).toISOString(), time: '09:00' });
    expect(nextCustomAlert(snoozed, NOW)).toEqual(new Date(2026, 11, 19, 10, 15));
    expect(nextCustomAlert({ ...snoozed, snoozedUntil: new Date(2026, 11, 19, 9, 0).toISOString() }, NOW)).toEqual(new Date(2026, 11, 19, 9, 0));
    expect(nextCustomAlert(reminder({ active: false }), NOW)).toBeNull();
    expect(advanceCustom(reminder({ repeat: 'none' }), TODAY)).toBeNull();
    expect(advanceCustom(reminder({ repeat: 'daily' }), TODAY)).toBe('2026-12-20');
    // Closed for three weeks: the weekly reminder lands on its next date that is not in the past (today).
    expect(advanceCustom(reminder({ repeat: 'weekly', dateKey: '2026-11-28' }), TODAY)).toBe('2026-12-19');
    expect(advanceCustom(reminder({ repeat: 'weekly', dateKey: '2026-11-27' }), TODAY)).toBe('2026-12-25');
  });

  it('sorts the agenda into missed, the next hour, today, tomorrow and later', () => {
    expect(agendaBucket(new Date(2026, 11, 19, 9, 0), NOW)).toBe('missed');
    expect(agendaBucket(new Date(2026, 11, 19, 10, 45), NOW)).toBe('soon');
    expect(agendaBucket(new Date(2026, 11, 19, 21, 0), NOW)).toBe('today');
    expect(agendaBucket(new Date(2026, 11, 20, 8, 0), NOW)).toBe('tomorrow');
    expect(agendaBucket(new Date(2026, 11, 23, 8, 0), NOW)).toBe('later');
  });

  it('the gentle setting reaches the planned messages', () => {
    const plan = planReminders({ ...empty, tasks: [task('a', { postponeCount: 5, quadrant: 'q1' })], settings: { reminderTone: 'gentle' } });
    expect(plan[0].message.tone).not.toBe('firm');
    expect(plan[0].voice.gentle).toBe(true);
  });
});
