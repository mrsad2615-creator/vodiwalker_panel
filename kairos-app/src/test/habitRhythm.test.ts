import { describe, expect, it } from 'vitest';
import type { Habit, HabitLog } from '@/types/domain';
import { consistencyMap, habitRhythm, rhythmState, rhythmSummary, weekdayProfile } from '@/lib/habitRhythm';
import { addDays, getPersianWeekdayIndex } from '@/lib/date';

// 2026-12-19 is a Saturday (Persian weekday 0).
const TODAY = '2026-12-19';

function habit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: 'h1', name: 'مطالعه', description: '', icon: 'brain', accentColor: '#6D4AFF',
    scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean',
    targetValue: 1, unit: 'بار', reminderTime: null, archived: false, startDate: '2026-11-01',
    createdAt: '', updatedAt: '', ...overrides,
  };
}

function log(habitId: string, dateKey: string, status: HabitLog['status'], value = status === 'completed' ? 1 : 0): HabitLog {
  return { id: `${habitId}::${dateKey}`, habitId, dateKey, status, value, note: '', createdAt: '', updatedAt: '' } as HabitLog;
}

describe('habit rhythm', () => {
  it('keeps missed, unlogged, partial, rest and not-yet-started days apart', () => {
    const weekdays = habit({ scheduleType: 'specific_days', scheduledDays: [0, 2, 4], startDate: '2026-12-10' });
    expect(getPersianWeekdayIndex(TODAY)).toBe(0);
    expect(rhythmState(weekdays, undefined, '2026-12-09', TODAY)).toBe('before');
    expect(rhythmState(weekdays, undefined, '2026-12-18', TODAY)).toBe('rest');
    expect(rhythmState(weekdays, log('h1', '2026-12-17', 'missed'), '2026-12-17', TODAY)).toBe('missed');
    // 12-16 is a Wednesday (scheduled), 12-15 a Tuesday (not scheduled).
    expect(rhythmState(weekdays, undefined, '2026-12-16', TODAY)).toBe('unlogged');
    expect(rhythmState(weekdays, undefined, '2026-12-15', TODAY)).toBe('rest');
    expect(rhythmState(weekdays, log('h1', '2026-12-14', 'partial', 0.5), '2026-12-14', TODAY)).toBe('partial');
    expect(rhythmState(weekdays, undefined, TODAY, TODAY)).toBe('open');
    expect(rhythmState(weekdays, undefined, '2026-12-20', TODAY)).toBe('future');
  });

  it('counts consistency over judged days only; partial is never done and today waits until it is', () => {
    const daily = habit();
    const logs = [
      log('h1', addDays(TODAY, -1), 'completed'),
      log('h1', addDays(TODAY, -2), 'partial', 0.4),
      log('h1', addDays(TODAY, -3), 'missed'),
      // -4 … -6 unlogged
    ];
    const rhythm = habitRhythm(daily, logs, TODAY, 7);
    expect(rhythm.judgedDays).toBe(6);
    expect(rhythm.completedDays).toBe(1);
    expect(rhythm.partialDays).toBe(1);
    expect(rhythm.consistency).toBeCloseTo(1 / 6);
    expect(rhythm.days.at(-1)).toMatchObject({ dateKey: TODAY, state: 'open', ratio: 0 });
    expect(rhythm.days.at(-3)).toMatchObject({ state: 'partial', ratio: 0.4 });

    const doneToday = habitRhythm(daily, [...logs, log('h1', TODAY, 'completed')], TODAY, 7);
    expect(doneToday.judgedDays).toBe(7);
    expect(doneToday.completedDays).toBe(2);
  });

  it('judges a weekly target per week, never per day, and leaves it out of the daily map', () => {
    const weekly = habit({ id: 'w', scheduleType: 'weekly_target', weeklyTarget: 2, startDate: '2026-11-01' });
    const lastWeek = [addDays(TODAY, -7), addDays(TODAY, -5)].map((key) => log('w', key, 'completed'));
    const rhythm = habitRhythm(weekly, lastWeek, TODAY, 14);
    expect(rhythm.week).toEqual({ done: 0, target: 2 });
    expect(rhythm.judgedDays).toBe(2);
    expect(rhythm.completedDays).toBe(1);
    const [cell] = consistencyMap([weekly], lastWeek, [addDays(TODAY, -5)], TODAY);
    expect(cell.scheduled).toBe(0);
  });

  it('maps each day honestly and marks future days', () => {
    const habits = [habit({ id: 'a' }), habit({ id: 'b', scheduleType: 'specific_days', scheduledDays: [1] })];
    const yesterday = addDays(TODAY, -1); // Friday: only «a» is scheduled
    const logs = [log('a', yesterday, 'missed'), log('a', addDays(TODAY, -6), 'completed'), log('b', addDays(TODAY, -6), 'partial', 0.5)];
    const cells = consistencyMap(habits, logs, [addDays(TODAY, -6), yesterday, addDays(TODAY, 1)], TODAY);
    expect(cells[0]).toMatchObject({ scheduled: 2, done: 1, partial: 1, missed: 0, unlogged: 0 });
    expect(cells[1]).toMatchObject({ scheduled: 1, done: 0, missed: 1 });
    expect(cells[2]).toMatchObject({ future: true, scheduled: 0 });
  });

  it('profiles weekdays from scheduled days only', () => {
    const onlySaturday = habit({ scheduleType: 'specific_days', scheduledDays: [0] });
    const logs = [log('h1', addDays(TODAY, -7), 'completed'), log('h1', addDays(TODAY, -14), 'missed')];
    const profile = weekdayProfile([onlySaturday], logs, TODAY, 2);
    expect(profile[0]).toMatchObject({ weekday: 0, scheduled: 2, done: 1, rate: 0.5 });
    expect(profile.slice(1).every((row) => row.scheduled === 0 && row.rate === null)).toBe(true);
  });

  it('names a strongest and weakest habit only with enough history', () => {
    const young = habit({ id: 'young', startDate: addDays(TODAY, -2) });
    expect(rhythmSummary([young], [], TODAY).strongest).toBeNull();
    const steady = habit({ id: 's' });
    const shaky = habit({ id: 'k' });
    const logs = Array.from({ length: 10 }, (_, index) => log('s', addDays(TODAY, -(index + 1)), 'completed'))
      .concat(Array.from({ length: 10 }, (_, index) => log('k', addDays(TODAY, -(index + 1)), index % 2 ? 'completed' : 'missed')));
    const summary = rhythmSummary([steady, shaky], logs, TODAY);
    expect(summary.strongest?.habit.id).toBe('s');
    expect(summary.weakest?.habit.id).toBe('k');
  });
});
