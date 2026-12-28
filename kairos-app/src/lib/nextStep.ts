import type { FocusSession, Habit, HabitLog, Task } from '@/types/domain';
import { addDays, diffDays } from '@/lib/date';
import { isHabitScheduledOnDate } from '@/lib/analytics';
import { fa } from '@/lib/persianDigits';

/**
 * «قدم بعدی» (R32): what to do now, ranked from the user's own rows.
 *
 * A step is a task, a habit still open today, a focus session toward the daily
 * goal or a line in the journal at the end of the day. Each scores by what a
 * thoughtful assistant would weigh: a deadline that is close or already past,
 * the priority and the Eisenhower quadrant, the three tasks picked last night,
 * and whether the work fits the free time before the next fixed item. Every
 * score carries its reasons in Persian, so the card says *why*, and nothing is
 * hidden: a blocked task is still listed, only lower.
 */

export type NextStepKind = 'task' | 'habit' | 'focus' | 'journal' | 'capture';

export interface NextStep {
  id: string;
  kind: NextStepKind;
  title: string;
  /** Short reasons, most important first. */
  reasons: string[];
  score: number;
  taskId?: string;
  habitId?: string;
  minutes?: number;
  /** HH:MM of a fixed time today, when the step has one. */
  at?: string | null;
}

export interface NextStepInput {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  sessions: FocusSession[];
  todayKey: string;
  now: Date;
  focusGoalMinutes: number;
  /** Task ids picked for today during last evening's review. */
  top3?: string[];
  journalWrittenToday?: boolean;
}

export interface FreeWindow {
  /** Minutes until the next fixed item today; null when nothing else is fixed today. */
  minutes: number | null;
  /** The next fixed item, when there is one. */
  next: { taskId: string; title: string; at: string } | null;
}

const toMin = (hhmm: string | null | undefined): number | null => {
  if (!hhmm || !/^\d{2}:\d{2}$/.test(hhmm)) return null;
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
};

/** The clock time a task occupies today: its planned start, otherwise its deadline time. */
export function taskClock(task: Pick<Task, 'plannedStartTime' | 'dueTime'>): string | null {
  return task.plannedStartTime || task.dueTime || null;
}

const isOpen = (task: Task) => !task.archived && task.status !== 'completed';

export function freeWindow(tasks: Task[], todayKey: string, now: Date): FreeWindow {
  const nowMin = now.getHours() * 60 + now.getMinutes();
  let best: FreeWindow['next'] = null;
  let bestMin = Infinity;
  for (const task of tasks) {
    if (!isOpen(task) || task.dueDate !== todayKey) continue;
    const at = taskClock(task);
    const m = toMin(at);
    if (m === null || m <= nowMin) continue;
    if (m < bestMin) { bestMin = m; best = { taskId: task.id, title: task.title, at: at! }; }
  }
  return { minutes: best ? bestMin - nowMin : null, next: best };
}

const PRIORITY_SCORE = { high: 50, medium: 30, low: 15 } as const;
const QUADRANT_SCORE = { q1: 24, q2: 14, q3: 8, q4: 0 } as const;
const PRIORITY_LABEL = { high: 'اولویت بالا', medium: 'اولویت متوسط', low: 'اولویت پایین' } as const;

function faClockText(hhmm: string): string {
  return fa(hhmm);
}

export function rankNextSteps(input: NextStepInput): NextStep[] {
  const { tasks, habits, habitLogs, sessions, todayKey, now, focusGoalMinutes } = input;
  const nowMin = now.getHours() * 60 + now.getMinutes();
  const hour = now.getHours();
  const top3 = new Set(input.top3 ?? []);
  const window = freeWindow(tasks, todayKey, now);
  const byId = new Map(tasks.map((task) => [task.id, task]));
  const steps: NextStep[] = [];

  for (const task of tasks) {
    if (!isOpen(task)) continue;
    const due = task.dueDate;
    const picked = top3.has(task.id);
    const overdueDays = due && due < todayKey ? diffDays(due, todayKey) : 0;
    const dueToday = due === todayKey;
    const unscheduledImportant = !due && task.priority === 'high';
    if (!dueToday && overdueDays === 0 && !picked && !unscheduledImportant) continue;

    const reasons: string[] = [];
    let score = PRIORITY_SCORE[task.priority] + QUADRANT_SCORE[task.quadrant];
    if (overdueDays > 0) {
      score += Math.min(34, 12 + overdueDays * 4);
      reasons.push(overdueDays === 1 ? 'از دیروز مانده' : `${fa(overdueDays)} روز عقب افتاده`);
    }
    const at = dueToday ? taskClock(task) : null;
    const atMin = toMin(at);
    if (atMin !== null) {
      const until = atMin - nowMin;
      if (until < 0) { score += 26; reasons.push(`ساعتش (${faClockText(at!)}) گذشته`); }
      else if (until <= 90) { score += 36 - Math.round(until / 6); reasons.push(until <= 1 ? 'همین حالا' : `${fa(until)} دقیقهٔ دیگر، ساعت ${faClockText(at!)}`); }
      else { score += 6; reasons.push(`ساعت ${faClockText(at!)}`); }
    } else if (dueToday) {
      score += 10;
      reasons.push('برای امروز');
    }
    if (picked) { score += 30; reasons.unshift('از سه کار مهمی که دیشب انتخاب کردی'); }
    if (task.priority === 'high') reasons.push(PRIORITY_LABEL.high);
    if (unscheduledImportant && !picked) reasons.push('بدون تاریخ، اما مهم');
    const estimate = task.estimateMin ?? null;
    if (estimate && window.minutes !== null && window.next?.taskId !== task.id) {
      if (estimate <= window.minutes) { score += 10; reasons.push(`در ${fa(window.minutes)} دقیقهٔ آزاد تا «${window.next!.title}» جا می‌شود`); }
      else if (window.minutes < 30) score -= 8;
    }
    if (task.postponeCount >= 3) { score += 6; reasons.push(`${fa(task.postponeCount)} بار عقب افتاده`); }
    const blockedBy = (task.dependsOn ?? []).map((id) => byId.get(id)).filter((dep): dep is Task => Boolean(dep && isOpen(dep)));
    if (blockedBy.length > 0) { score -= 45; reasons.unshift(`منتظر «${blockedBy[0].title}»`); }
    steps.push({ id: `task:${task.id}`, kind: 'task', title: task.title, reasons: reasons.slice(0, 3), score, taskId: task.id, minutes: estimate ?? undefined, at });
  }

  // Habits still open today; a streak at risk counts more as the day ends.
  const todayLogs = new Map(habitLogs.filter((log) => log.dateKey === todayKey).map((log) => [log.habitId, log]));
  const yesterday = addDays(todayKey, -1);
  const doneYesterday = new Set(habitLogs.filter((log) => log.dateKey === yesterday && log.status === 'completed').map((log) => log.habitId));
  for (const habit of habits) {
    if (habit.archived || !isHabitScheduledOnDate(habit, todayKey)) continue;
    const log = todayLogs.get(habit.id);
    if (log?.status === 'completed') continue;
    const reasons: string[] = [];
    let score = 30;
    const at = toMin(habit.reminderTime);
    if (at !== null) {
      const until = at - nowMin;
      if (until <= 0) { score += 14; reasons.push(`وقتش (${faClockText(habit.reminderTime!)}) رسیده`); }
      else if (until <= 60) { score += 8; reasons.push(`ساعت ${faClockText(habit.reminderTime!)}`); }
      else score -= 6;
    }
    if (log?.status === 'partial' && habit.trackingMode === 'quantitative') {
      score += 6;
      reasons.push(`${fa(log.value)} از ${fa(habit.targetValue)} ${habit.unit}`.trim());
    }
    if (doneYesterday.has(habit.id) && hour >= 18) { score += 16; reasons.push('زنجیرهٔ دیروز را نگه دار'); }
    if (hour >= 20) score += 6;
    if (reasons.length === 0) reasons.push('امروز برنامه دارد');
    steps.push({ id: `habit:${habit.id}`, kind: 'habit', title: habit.name, reasons, score, habitId: habit.id });
  }

  // Focus toward the daily goal, while the day still has room for it.
  const focusToday = sessions.filter((session) => session.dateKey === todayKey).reduce((sum, session) => sum + session.durationMinutes, 0);
  const gap = Math.max(0, focusGoalMinutes - focusToday);
  if (gap > 0 && hour >= 6 && hour < 23) {
    const minutes = Math.min(gap, window.minutes !== null ? Math.max(15, Math.min(50, window.minutes - 5)) : 25);
    let score = 24 + Math.min(18, Math.round(gap / 10)) + (hour >= 14 && focusToday === 0 ? 10 : 0);
    const reasons = [`${fa(gap)} دقیقه تا هدف تمرکز امروز`];
    if (window.minutes !== null && window.minutes >= 20) reasons.push(`${fa(window.minutes)} دقیقه وقت آزاد داری`);
    if (window.minutes !== null && window.minutes < 15) score -= 20;
    steps.push({ id: 'focus', kind: 'focus', title: `یک جلسهٔ تمرکز ${fa(minutes)} دقیقه‌ای`, reasons, score, minutes });
  }

  // The day in your own words, once the evening starts.
  if (!input.journalWrittenToday && hour >= 19) {
    steps.push({ id: 'journal', kind: 'journal', title: 'امروز چطور گذشت؟', reasons: ['چند خط برای امروز در ژورنال'], score: 22 + (hour >= 21 ? 14 : 0) });
  }

  steps.sort((a, b) => b.score - a.score || a.title.localeCompare(b.title, 'fa'));
  if (steps.length === 0) {
    steps.push({ id: 'capture', kind: 'capture', title: 'اولین قدم امروز را بنویس', reasons: ['برای امروز هنوز چیزی ثبت نشده'], score: 0 });
  }
  return steps.slice(0, 6);
}

/** The step to attach a focus session to: the best open task, when the best step is focus itself. */
export function focusTaskFor(steps: NextStep[]): string | null {
  return steps.find((step) => step.kind === 'task' && step.reasons[0]?.startsWith('منتظر') !== true)?.taskId ?? null;
}
