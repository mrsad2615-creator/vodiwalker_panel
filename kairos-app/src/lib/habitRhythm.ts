import type { Habit, HabitLog } from '@/types/domain';
import { computeHabitStats, isHabitScheduledOnDate } from './analytics';
import { addDays, diffDays, getPersianWeekKeys, getPersianWeekdayIndex, getTodayKey } from './date';

/**
 * The Rhythm Engine's arithmetic. Honesty rules, in order:
 * - a day the user marked as missed is `missed`;
 * - a scheduled past day with no record is `unlogged` — it never counts as done
 *   and it is never silently called "missed" either;
 * - partial progress is shown as partial and never counted as a completion;
 * - days before the habit began, and days it was not scheduled, are not judged.
 * Nothing here writes to the database.
 */

export type RhythmState = 'done' | 'partial' | 'missed' | 'unlogged' | 'open' | 'rest' | 'before' | 'future';

export interface RhythmDay {
  dateKey: string;
  state: RhythmState;
  /** 0–1 progress toward the day's target (0 when not judged). */
  ratio: number;
}

export interface HabitRhythm {
  habit: Habit;
  days: RhythmDay[];
  /** Completed ÷ judged scheduled days in the window (today counts only once done). */
  consistency: number;
  judgedDays: number;
  completedDays: number;
  partialDays: number;
  currentStreak: number;
  bestStreak: number;
  /** weekly_target habits: completions this Persian week against the target. */
  week?: { done: number; target: number };
}

function logRatio(habit: Habit, log: HabitLog | undefined): number {
  if (!log) return 0;
  if (log.status === 'completed') return 1;
  if (log.status === 'missed') return 0;
  const target = habit.targetValue > 0 ? habit.targetValue : 1;
  return Math.max(0, Math.min(0.99, log.value / target));
}

export function rhythmState(habit: Habit, log: HabitLog | undefined, dateKey: string, todayKey: string): RhythmState {
  if (dateKey > todayKey) return 'future';
  if (dateKey < habit.startDate) return 'before';
  const scheduled = isHabitScheduledOnDate(habit, dateKey);
  if (log?.status === 'completed') return 'done';
  if (log?.status === 'partial') return 'partial';
  if (log?.status === 'missed') return 'missed';
  if (!scheduled || habit.scheduleType === 'weekly_target') return dateKey === todayKey && scheduled ? 'open' : 'rest';
  return dateKey === todayKey ? 'open' : 'unlogged';
}

export function habitRhythm(habit: Habit, logs: HabitLog[], todayKey: string = getTodayKey(), span = 14): HabitRhythm {
  const own = new Map(logs.filter((log) => log.habitId === habit.id).map((log) => [log.dateKey, log]));
  const days: RhythmDay[] = [];
  let judgedDays = 0;
  let completedDays = 0;
  let partialDays = 0;
  for (let i = span - 1; i >= 0; i--) {
    const dateKey = addDays(todayKey, -i);
    const log = own.get(dateKey);
    const state = rhythmState(habit, log, dateKey, todayKey);
    days.push({ dateKey, state, ratio: state === 'done' ? 1 : state === 'partial' ? logRatio(habit, log) : 0 });
    if (habit.scheduleType === 'weekly_target') continue;
    if (state === 'done' || state === 'partial' || state === 'missed' || state === 'unlogged') judgedDays++;
    if (state === 'done') completedDays++;
    if (state === 'partial') partialDays++;
  }

  let week: HabitRhythm['week'];
  if (habit.scheduleType === 'weekly_target') {
    const weekKeys = getPersianWeekKeys(todayKey).filter((key) => key <= todayKey && key >= habit.startDate);
    const done = weekKeys.filter((key) => own.get(key)?.status === 'completed').length;
    week = { done, target: Math.max(1, habit.weeklyTarget) };
    // A weekly habit is judged per week: every finished week in the window.
    const weeks = Math.max(1, Math.floor(span / 7));
    let met = 0;
    let judged = 0;
    for (let w = 1; w <= weeks; w++) {
      const keys = getPersianWeekKeys(addDays(todayKey, -7 * w)).filter((key) => key >= habit.startDate);
      if (keys.length === 0) continue;
      judged++;
      if (keys.filter((key) => own.get(key)?.status === 'completed').length >= Math.max(1, habit.weeklyTarget)) met++;
    }
    judgedDays = judged;
    completedDays = met;
  }

  const stats = computeHabitStats(habit, logs, todayKey);
  return {
    habit,
    days,
    consistency: judgedDays > 0 ? completedDays / judgedDays : 0,
    judgedDays,
    completedDays,
    partialDays,
    currentStreak: stats.currentStreak,
    bestStreak: stats.bestStreak,
    week,
  };
}

export interface WeekdayRate {
  /** Persian weekday index: 0 = شنبه … 6 = جمعه. */
  weekday: number;
  scheduled: number;
  done: number;
  rate: number | null;
}

/** How each weekday really went over the last `weeks` weeks (scheduled days only). */
export function weekdayProfile(habits: Habit[], logs: HabitLog[], todayKey: string = getTodayKey(), weeks = 8): WeekdayRate[] {
  const byKey = new Map(logs.map((log) => [`${log.habitId}::${log.dateKey}`, log]));
  const rows = Array.from({ length: 7 }, (_, weekday) => ({ weekday, scheduled: 0, done: 0 }));
  for (let i = 1; i <= weeks * 7; i++) {
    const dateKey = addDays(todayKey, -i);
    const weekday = getPersianWeekdayIndex(dateKey);
    for (const habit of habits) {
      if (habit.archived || habit.scheduleType === 'weekly_target' || !isHabitScheduledOnDate(habit, dateKey)) continue;
      rows[weekday].scheduled++;
      if (byKey.get(`${habit.id}::${dateKey}`)?.status === 'completed') rows[weekday].done++;
    }
  }
  return rows.map((row) => ({ ...row, rate: row.scheduled > 0 ? row.done / row.scheduled : null }));
}

export interface MonthCell {
  dateKey: string;
  /** Scheduled habits that day (judged, not weekly-target). */
  scheduled: number;
  done: number;
  partial: number;
  missed: number;
  unlogged: number;
  future: boolean;
}

/** One cell per day: what really happened across all daily habits. */
export function consistencyMap(habits: Habit[], logs: HabitLog[], dateKeys: string[], todayKey: string = getTodayKey()): MonthCell[] {
  const byKey = new Map(logs.map((log) => [`${log.habitId}::${log.dateKey}`, log]));
  return dateKeys.map((dateKey) => {
    const cell: MonthCell = { dateKey, scheduled: 0, done: 0, partial: 0, missed: 0, unlogged: 0, future: dateKey > todayKey };
    if (cell.future) return cell;
    for (const habit of habits) {
      // Weekly-target habits are judged per week, not per day.
      if (habit.archived || habit.scheduleType === 'weekly_target') continue;
      const state = rhythmState(habit, byKey.get(`${habit.id}::${dateKey}`), dateKey, todayKey);
      if (state === 'rest' || state === 'before' || state === 'future') continue;
      cell.scheduled++;
      if (state === 'done') cell.done++;
      else if (state === 'partial') cell.partial++;
      else if (state === 'missed') cell.missed++;
      else if (state === 'unlogged') cell.unlogged++;
    }
    return cell;
  });
}

export interface RhythmSummary {
  todayScheduled: number;
  todayDone: number;
  /** Completed ÷ judged scheduled habit-days over the last 7 and 30 days. */
  week: number | null;
  month: number | null;
  strongest: HabitRhythm | null;
  weakest: HabitRhythm | null;
}

export function rhythmSummary(habits: Habit[], logs: HabitLog[], todayKey: string = getTodayKey()): RhythmSummary {
  const active = habits.filter((habit) => !habit.archived);
  const window = (span: number) => {
    let judged = 0;
    let done = 0;
    for (const habit of active) {
      const rhythm = habitRhythm(habit, logs, todayKey, span);
      if (habit.scheduleType === 'weekly_target') continue;
      judged += rhythm.judgedDays;
      done += rhythm.completedDays;
    }
    return judged > 0 ? done / judged : null;
  };
  const today = consistencyMap(active, logs, [todayKey], todayKey)[0];
  const ranked = active
    .filter((habit) => habit.scheduleType !== 'weekly_target')
    .map((habit) => habitRhythm(habit, logs, todayKey, 30))
    .filter((rhythm) => rhythm.judgedDays >= 5)
    .sort((a, b) => b.consistency - a.consistency);
  return {
    todayScheduled: today.scheduled,
    todayDone: today.done,
    week: window(7),
    month: window(30),
    strongest: ranked[0] ?? null,
    weakest: ranked.length > 1 ? ranked[ranked.length - 1] : null,
  };
}

/** Days since the habit began (inclusive), capped — used to word young habits gently. */
export function habitAgeDays(habit: Habit, todayKey: string = getTodayKey()): number {
  return Math.max(0, diffDays(habit.startDate, todayKey) + 1);
}
