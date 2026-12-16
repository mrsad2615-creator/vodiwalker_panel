import { describe, expect, it } from 'vitest';
import type { Habit, HabitLog } from '@/types/domain';
import { getHabitReminderDates } from '@/lib/notifications';

function habit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: 'h1', name: 'پیاده‌روی', description: '', icon: 'brain', accentColor: '#6D4AFF',
    scheduleType: 'specific_days', scheduledDays: [0, 2], weeklyTarget: 2, trackingMode: 'boolean',
    targetValue: 1, unit: 'بار', reminderTime: '08:30', archived: false, startDate: '2026-01-01',
    createdAt: '', updatedAt: '', ...overrides,
  };
}

describe('habit reminder scheduling', () => {
  it('uses Persian Saturday-first weekdays and local wall-clock time', () => {
    // 2026-11-21 is Saturday. Reminder is one minute ahead.
    const now = new Date(2026, 10, 21, 8, 29, 0, 0);
    const dates = getHabitReminderDates(habit({ scheduledDays: [0] }), [], now, 2);
    expect(dates).toHaveLength(1);
    expect(dates[0].getFullYear()).toBe(2026);
    expect(dates[0].getMonth()).toBe(10);
    expect(dates[0].getDate()).toBe(21);
    expect(dates[0].getHours()).toBe(8);
    expect(dates[0].getMinutes()).toBe(30);
  });

  it('does not remind after a log, outside selected days, without a time, or for archived habits', () => {
    const now = new Date(2026, 10, 21, 7, 0);
    const saturdayLog = { id: 'l1', habitId: 'h1', dateKey: '2026-11-21', status: 'completed' } as HabitLog;
    expect(getHabitReminderDates(habit({ scheduledDays: [0] }), [saturdayLog], now, 1)).toEqual([]);
    expect(getHabitReminderDates(habit({ scheduledDays: [1] }), [], now, 1)).toEqual([]);
    expect(getHabitReminderDates(habit({ reminderTime: null }), [], now, 1)).toEqual([]);
    expect(getHabitReminderDates(habit({ archived: true }), [], now, 1)).toEqual([]);
    expect(getHabitReminderDates(habit({ scheduleType: 'weekly_target' }), [], now, 1)).toEqual([]);
  });

  it('does not schedule a time that has already passed today', () => {
    const now = new Date(2026, 10, 21, 9, 0);
    expect(getHabitReminderDates(habit({ scheduledDays: [0] }), [], now, 1)).toEqual([]);
  });
});
