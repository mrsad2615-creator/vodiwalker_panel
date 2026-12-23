import type { FocusSession, Habit, HabitLog, JournalEntry, JournalMoment, Task, UserSettings } from '@/types/domain';
import { isHabitScheduledOnDate } from './analytics';
import { addDays, getTodayKey } from './date';

/**
 * Data for the Home command stage. One column trio per day — tasks finished,
 * habits done, focus minutes — measured against the user's own goals, plus the
 * day's mood when it was written. Every value is counted from stored rows; a
 * day with nothing recorded is an honest zero, never an estimate.
 */

export type StageRange = 'today' | 'week' | 'month';
export type StageMetric = 'tasks' | 'habits' | 'focus';

export const STAGE_RANGES: Record<StageRange, { label: string; days: number }> = {
  today: { label: 'امروز', days: 1 },
  week: { label: '۷ روز', days: 7 },
  month: { label: '۳۰ روز', days: 30 },
};

export const STAGE_METRICS: Record<StageMetric, { label: string; unit: string }> = {
  tasks: { label: 'کار', unit: 'کار' },
  habits: { label: 'عادت', unit: 'عادت' },
  focus: { label: 'تمرکز', unit: 'دقیقه' },
};

export const METRIC_ORDER: StageMetric[] = ['tasks', 'habits', 'focus'];

export interface StageDay {
  dateKey: string;
  tasksDone: number;
  /** Tasks finished that day plus open ones due that day. */
  tasksPlanned: number;
  habitsDone: number;
  habitsScheduled: number;
  focusMinutes: number;
  mood: number | null;
  moments: number;
  /** Progress toward each goal, 0 – 1.5 (over-goal days stand taller, capped). */
  ratio: Record<StageMetric, number>;
  /** How many of the three goals the day met. */
  goalsMet: number;
}

export interface StageData {
  range: StageRange;
  days: StageDay[];
  today: StageDay;
  /** Index of the strongest day in `days` (by goals met, then total progress), or -1 when every day is empty. */
  bestIndex: number;
  goals: { tasks: number; focus: number };
  totals: { tasksDone: number; habitsDone: number; habitsScheduled: number; focusMinutes: number };
}

export interface StageSources {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  focusSessions: FocusSession[];
  journal: JournalEntry[];
  moments: JournalMoment[];
  settings: Pick<UserSettings, 'dailyTaskGoal' | 'dailyFocusGoalMinutes'>;
}

const cap = (value: number) => Math.max(0, Math.min(1.5, value));

export function buildStageData(range: StageRange, sources: StageSources, todayKey: string = getTodayKey()): StageData {
  const span = STAGE_RANGES[range].days;
  const taskGoal = Math.max(1, sources.settings.dailyTaskGoal || 1);
  const focusGoal = Math.max(1, sources.settings.dailyFocusGoalMinutes || 1);
  const keys = Array.from({ length: span }, (_, i) => addDays(todayKey, -(span - 1 - i)));
  const keySet = new Set(keys);

  const done = new Map<string, number>();
  const planned = new Map<string, number>();
  for (const task of sources.tasks) {
    if (task.archived) continue;
    if (task.status === 'completed' && task.completedDate && keySet.has(task.completedDate)) {
      done.set(task.completedDate, (done.get(task.completedDate) ?? 0) + 1);
      planned.set(task.completedDate, (planned.get(task.completedDate) ?? 0) + 1);
    } else if (task.status !== 'completed' && task.dueDate && keySet.has(task.dueDate)) {
      planned.set(task.dueDate, (planned.get(task.dueDate) ?? 0) + 1);
    }
  }
  const focus = new Map<string, number>();
  for (const session of sources.focusSessions) {
    if (!keySet.has(session.dateKey)) continue;
    const minutes = session.durationSeconds ? session.durationSeconds / 60 : session.durationMinutes;
    focus.set(session.dateKey, (focus.get(session.dateKey) ?? 0) + minutes);
  }
  const habitDone = new Map<string, Set<string>>();
  for (const log of sources.habitLogs) {
    if (log.status !== 'completed' || !keySet.has(log.dateKey)) continue;
    if (!habitDone.has(log.dateKey)) habitDone.set(log.dateKey, new Set());
    habitDone.get(log.dateKey)!.add(log.habitId);
  }
  const moods = new Map(sources.journal.map((entry) => [entry.dateKey, entry.mood]));
  const momentCount = new Map<string, number>();
  for (const moment of sources.moments) if (keySet.has(moment.dateKey)) momentCount.set(moment.dateKey, (momentCount.get(moment.dateKey) ?? 0) + 1);
  const dailyHabits = sources.habits.filter((habit) => !habit.archived && habit.scheduleType !== 'weekly_target');

  const days: StageDay[] = keys.map((dateKey) => {
    const scheduled = dailyHabits.filter((habit) => isHabitScheduledOnDate(habit, dateKey));
    const doneIds = habitDone.get(dateKey) ?? new Set<string>();
    const habitsDone = scheduled.filter((habit) => doneIds.has(habit.id)).length;
    const tasksDone = done.get(dateKey) ?? 0;
    const focusMinutes = Math.round(focus.get(dateKey) ?? 0);
    const ratio = {
      tasks: cap(tasksDone / taskGoal),
      habits: scheduled.length ? habitsDone / scheduled.length : 0,
      focus: cap(focusMinutes / focusGoal),
    };
    return {
      dateKey,
      tasksDone,
      tasksPlanned: planned.get(dateKey) ?? 0,
      habitsDone,
      habitsScheduled: scheduled.length,
      focusMinutes,
      mood: moods.get(dateKey) ?? null,
      moments: momentCount.get(dateKey) ?? 0,
      ratio,
      goalsMet: (ratio.tasks >= 1 ? 1 : 0) + (scheduled.length && ratio.habits >= 1 ? 1 : 0) + (ratio.focus >= 1 ? 1 : 0),
    };
  });

  let bestIndex = -1;
  let bestScore = 0;
  days.forEach((day, index) => {
    const score = day.goalsMet * 10 + Math.min(1, day.ratio.tasks) + Math.min(1, day.ratio.habits) + Math.min(1, day.ratio.focus);
    if (score > bestScore) { bestScore = score; bestIndex = index; }
  });

  return {
    range,
    days,
    today: days[days.length - 1],
    bestIndex,
    goals: { tasks: taskGoal, focus: focusGoal },
    totals: days.reduce((sum, day) => ({
      tasksDone: sum.tasksDone + day.tasksDone,
      habitsDone: sum.habitsDone + day.habitsDone,
      habitsScheduled: sum.habitsScheduled + day.habitsScheduled,
      focusMinutes: sum.focusMinutes + day.focusMinutes,
    }), { tasksDone: 0, habitsDone: 0, habitsScheduled: 0, focusMinutes: 0 }),
  };
}

/** The value a column shows, in the metric's own unit. */
export function metricValue(day: StageDay, metric: StageMetric): { value: number; of: number | null } {
  if (metric === 'tasks') return { value: day.tasksDone, of: day.tasksPlanned || null };
  if (metric === 'habits') return { value: day.habitsDone, of: day.habitsScheduled || null };
  return { value: day.focusMinutes, of: null };
}
