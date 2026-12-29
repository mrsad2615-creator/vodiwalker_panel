import type { FocusSession, Habit, HabitLog, Task } from '@/types/domain';
import { addDays } from '@/lib/date';
import { isHabitScheduledOnDate } from '@/lib/analytics';
import { fa } from '@/lib/persianDigits';
import { taskClock } from '@/lib/nextStep';

/**
 * The day's briefing (R32): a morning read of what the day holds, and an
 * evening review that closes it: what is left, where it goes, and the three
 * tasks tomorrow starts with. Computed from the user's rows only; every line is
 * a fact with its number, never a pep talk.
 */

export type DayPhase = 'morning' | 'midday' | 'evening' | 'night';

export function dayPhase(now: Date): DayPhase {
  const h = now.getHours();
  if (h >= 5 && h < 11) return 'morning';
  if (h >= 11 && h < 17) return 'midday';
  if (h >= 17 && h < 22) return 'evening';
  return 'night';
}

export const PHASE_TITLE: Record<DayPhase, string> = {
  morning: 'گزارش صبح',
  midday: 'نیمهٔ روز',
  evening: 'مرور عصر',
  night: 'مرور شب',
};

export interface BriefingLine {
  id: string;
  text: string;
  tone: 'info' | 'good' | 'warn';
}

export interface Briefing {
  phase: DayPhase;
  title: string;
  /** Review mode (evening and night): leftovers and tomorrow's plan. */
  review: boolean;
  lines: BriefingLine[];
  /** Open tasks due today or earlier (oldest first). */
  leftovers: Task[];
  tomorrowKey: string;
  /** Up to three tasks to start tomorrow with, best first. */
  suggestedTop3: Task[];
  /** Tasks already due tomorrow (before any move). */
  tomorrowCount: number;
}

export interface BriefingInput {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  sessions: FocusSession[];
  todayKey: string;
  now: Date;
  focusGoalMinutes: number;
}

const PRIORITY_RANK = { high: 0, medium: 1, low: 2 } as const;
const QUADRANT_RANK = { q1: 0, q2: 1, q3: 2, q4: 3 } as const;
const isOpen = (task: Task) => !task.archived && task.status !== 'completed';

/** Best first: priority, quadrant, oldest deadline, then an earlier clock time. */
export function compareForTomorrow(a: Task, b: Task): number {
  return PRIORITY_RANK[a.priority] - PRIORITY_RANK[b.priority]
    || QUADRANT_RANK[a.quadrant] - QUADRANT_RANK[b.quadrant]
    || (a.dueDate ?? '9999').localeCompare(b.dueDate ?? '9999')
    || (taskClock(a) ?? '99:99').localeCompare(taskClock(b) ?? '99:99')
    || a.title.localeCompare(b.title, 'fa');
}

export function buildBriefing(input: BriefingInput): Briefing {
  const { tasks, habits, habitLogs, sessions, todayKey, now, focusGoalMinutes } = input;
  const phase = dayPhase(now);
  const review = phase === 'evening' || phase === 'night';
  const tomorrowKey = addDays(todayKey, 1);
  const open = tasks.filter(isOpen);
  const dueToday = open.filter((task) => task.dueDate === todayKey);
  const overdue = open.filter((task) => task.dueDate !== null && task.dueDate < todayKey);
  const doneToday = tasks.filter((task) => !task.archived && task.status === 'completed' && task.completedDate === todayKey).length;
  const timed = dueToday.filter((task) => taskClock(task)).sort((a, b) => (taskClock(a) ?? '').localeCompare(taskClock(b) ?? ''));
  const nowClock = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
  const nextTimed = timed.find((task) => (taskClock(task) ?? '') > nowClock) ?? null;
  const scheduled = habits.filter((habit) => !habit.archived && isHabitScheduledOnDate(habit, todayKey));
  const doneHabitIds = new Set(habitLogs.filter((log) => log.dateKey === todayKey && log.status === 'completed').map((log) => log.habitId));
  const habitsDone = scheduled.filter((habit) => doneHabitIds.has(habit.id)).length;
  const focusMinutes = sessions.filter((session) => session.dateKey === todayKey).reduce((sum, session) => sum + session.durationMinutes, 0);
  const tomorrowTasks = open.filter((task) => task.dueDate === tomorrowKey);

  const lines: BriefingLine[] = [];
  if (!review) {
    if (dueToday.length === 0 && overdue.length === 0) lines.push({ id: 'tasks', text: 'برای امروز کاری ثبت نشده؛ با یک جمله در کادر بالا شروع کن.', tone: 'info' });
    else lines.push({ id: 'tasks', text: `${fa(dueToday.length)} کار برای امروز${timed.length ? `، ${fa(timed.length)} تا با ساعت مشخص` : ''}.`, tone: 'info' });
    if (nextTimed) lines.push({ id: 'next', text: `نزدیک‌ترین: «${nextTimed.title}» ساعت ${fa(taskClock(nextTimed)!)}.`, tone: 'info' });
    if (overdue.length) lines.push({ id: 'overdue', text: `${fa(overdue.length)} کار از روزهای قبل مانده؛ اول تکلیفشان را روشن کن.`, tone: 'warn' });
    if (scheduled.length) lines.push({ id: 'habits', text: `${fa(scheduled.length)} عادت امروز برنامه دارد${habitsDone ? `؛ ${fa(habitsDone)} تا ثبت شده` : ''}.`, tone: habitsDone === scheduled.length ? 'good' : 'info' });
    lines.push({ id: 'focus', text: focusMinutes >= focusGoalMinutes ? `هدف تمرکز امروز (${fa(focusGoalMinutes)} دقیقه) کامل شد.` : `هدف تمرکز: ${fa(focusGoalMinutes)} دقیقه؛ تا حالا ${fa(focusMinutes)}.`, tone: focusMinutes >= focusGoalMinutes ? 'good' : 'info' });
  } else {
    lines.push({ id: 'done', text: doneToday ? `امروز ${fa(doneToday)} کار انجام دادی.` : 'امروز کاری تیک نخورد؛ فردا را سبک‌تر بچین.', tone: doneToday ? 'good' : 'info' });
    if (scheduled.length) lines.push({ id: 'habits', text: `عادت‌ها: ${fa(habitsDone)} از ${fa(scheduled.length)}.`, tone: habitsDone === scheduled.length ? 'good' : 'info' });
    lines.push({ id: 'focus', text: `تمرکز: ${fa(focusMinutes)} از ${fa(focusGoalMinutes)} دقیقه.`, tone: focusMinutes >= focusGoalMinutes ? 'good' : 'info' });
    if (dueToday.length + overdue.length) lines.push({ id: 'left', text: `${fa(dueToday.length + overdue.length)} کار باز مانده؛ به فردا ببر یا همین‌جا تمامش کن.`, tone: 'warn' });
    if (tomorrowTasks.length) lines.push({ id: 'tomorrow', text: `فردا ${fa(tomorrowTasks.length)} کار در برنامه است.`, tone: 'info' });
  }

  const leftovers = [...overdue, ...dueToday].sort((a, b) => (a.dueDate ?? '').localeCompare(b.dueDate ?? '') || compareForTomorrow(a, b));
  const pool = new Map<string, Task>();
  for (const task of [...tomorrowTasks, ...leftovers, ...open.filter((task) => !task.dueDate && task.priority === 'high')]) pool.set(task.id, task);
  const suggestedTop3 = [...pool.values()].sort(compareForTomorrow).slice(0, 3);

  return { phase, title: PHASE_TITLE[phase], review, lines, leftovers, tomorrowKey, suggestedTop3, tomorrowCount: tomorrowTasks.length };
}
