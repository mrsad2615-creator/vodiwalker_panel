import type { FocusSession, Goal, Habit, HabitLog, KairosReminder, Task, UserSettings } from '@/types/domain';
import { isHabitScheduledOnDate } from '@/lib/analytics';
import { rankTasks, type PriorityAssessment } from '@/lib/priorityModel';
import { planReminders } from '@/lib/reminderPlan';
import type { AgendaHabitState, AgendaSnapshot } from '@/lib/widgetSnapshot';

export type { AgendaHabitState, AgendaSnapshot } from '@/lib/widgetSnapshot';
export { EMPTY_AGENDA } from '@/lib/widgetSnapshot';

/**
 * The «امروز در یک نگاه» home-screen widget: a read-only projection of the
 * same rules the app uses. The next task is the priority model's pick (as in
 * the tasks room), habits and focus are counted as on Home, and reminders come
 * from the planner that schedules the real alerts. Nothing here is estimated.
 */

export interface AgendaInput {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  focusSessions: FocusSession[];
  goals: Goal[];
  reminders: KairosReminder[];
  settings: Pick<UserSettings, 'dailyFocusGoalMinutes' | 'notificationsEnabled'> & Partial<UserSettings>;
  day: string;
  now: Date;
  showTitles: boolean;
  sampleVisible: boolean;
}

/** Factors whose labels quote another title (a goal, a blocking task). */
const TITLED_FACTORS = new Set(['goal', 'blocked']);
const STATE_ORDER: Record<AgendaHabitState, number> = { open: 0, partial: 1, done: 2, missed: 3 };
const DAY_MS = 24 * 60 * 60 * 1000;

/** The two strongest reasons, without other titles when titles are hidden. */
export function agendaWhy(assessment: PriorityAssessment, showTitles: boolean): string {
  const reasons = assessment.factors
    .filter((factor) => factor.points > 0 && (showTitles || !TITLED_FACTORS.has(factor.id)))
    .slice(0, 2)
    .map((factor) => factor.label);
  return reasons.length ? reasons.join('، ') : 'بدون موعد و فوریت';
}

function habitState(log: HabitLog | undefined): AgendaHabitState {
  if (!log) return 'open';
  if (log.status === 'completed') return 'done';
  if (log.status === 'partial') return 'partial';
  return 'missed';
}

export function buildAgendaSnapshot(input: AgendaInput): AgendaSnapshot {
  const { day, now, showTitles, sampleVisible, settings } = input;
  const visible = <T extends { sample?: boolean }>(rows: T[]) => (sampleVisible ? rows : rows.filter((row) => row.sample !== true));
  const tasks = visible(input.tasks);
  const goals = visible(input.goals);
  const habits = visible(input.habits).filter((habit) => !habit.archived);
  const habitLogs = visible(input.habitLogs);

  // The same ranking call as the tasks room (TasksPage → usePriorityRanking).
  const top = rankTasks(tasks, { todayKey: day, goals, capacityMinutes: settings.dailyFocusGoalMinutes }).find((row) => row.band !== 'blocked') ?? null;
  const next = top && top.band !== 'blocked'
    ? { title: showTitles ? top.task.title.slice(0, 80) : '', why: agendaWhy(top, showTitles), band: top.band, sample: top.task.sample === true }
    : null;

  // Home's rule: scheduled today, weekly-target habits counted per week elsewhere.
  const scheduled = habits.filter((habit) => habit.scheduleType !== 'weekly_target' && isHabitScheduledOnDate(habit, day));
  const todayLogs = new Map(habitLogs.filter((log) => log.dateKey === day).map((log) => [log.habitId, log]));
  const rows = scheduled.map((habit) => ({ habit, state: habitState(todayLogs.get(habit.id)) }));
  rows.sort((a, b) => STATE_ORDER[a.state] - STATE_ORDER[b.state] || a.habit.name.localeCompare(b.habit.name, 'fa') || a.habit.id.localeCompare(b.habit.id));

  const focusMinutes = Math.round(visible(input.focusSessions)
    .filter((session) => session.dateKey === day)
    .reduce((sum, session) => sum + (session.durationSeconds ? session.durationSeconds / 60 : session.durationMinutes), 0));

  const remindersOn = settings.notificationsEnabled !== false;
  const until = now.getTime() + DAY_MS;
  const planned = remindersOn
    ? planReminders({ tasks, habits, habitLogs, reminders: input.reminders, settings, now, horizonDays: 1 })
    : [];
  const reminders = planned
    .filter((row) => row.at.getTime() > now.getTime() && row.at.getTime() <= until)
    .sort((a, b) => a.at.getTime() - b.at.getTime() || a.key.localeCompare(b.key))
    .slice(0, 3)
    .map((row) => ({ at: row.at.getTime(), title: showTitles ? row.title.slice(0, 60) : '', source: row.source }));

  return {
    next,
    habits: rows.slice(0, 4).map(({ habit, state }) => ({ name: showTitles ? habit.name.slice(0, 40) : '', state, sample: habit.sample === true })),
    habitsDone: rows.filter((row) => row.state === 'done').length,
    habitsScheduled: rows.length,
    focusMinutes,
    focusGoal: Math.max(0, Math.round(settings.dailyFocusGoalMinutes || 0)),
    remindersOn,
    reminders,
  };
}
