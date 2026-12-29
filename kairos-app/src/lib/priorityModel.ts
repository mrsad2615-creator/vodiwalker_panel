import type { Goal, Task } from '@/types/domain';
import { diffDays, getTodayKey } from './date';
import { fa } from './persianDigits';

/**
 * The Priority Field's model: an explainable score for every open task.
 *
 * Every point has a reason the user can read, and the model never writes
 * anything back. It reads what the user decided (quadrant, priority, due date,
 * estimate, dependencies) and what really happened (postponements, subtasks
 * done), then suggests an order. Changing a task stays the user's decision.
 */

export type PriorityBand = 'now' | 'next' | 'later' | 'blocked';
export type FactorTone = 'urgent' | 'important' | 'boost' | 'hold' | 'info';

export interface PriorityFactor {
  id: string;
  label: string;
  /** Signed contribution to the score. */
  points: number;
  tone: FactorTone;
}

export interface PriorityAssessment {
  task: Task;
  /** 0–100. */
  score: number;
  band: PriorityBand;
  /** Strongest reasons first. */
  factors: PriorityFactor[];
  /** Open tasks this one waits for. */
  blockedBy: Task[];
  /** Open tasks that wait for this one. */
  unblocks: number;
  /** Days past the due date (0 when not overdue). */
  overdueDays: number;
}

export interface PriorityContext {
  todayKey?: string;
  now?: Date;
  /** Minutes of work the day can hold (the daily focus goal). */
  capacityMinutes?: number;
  goals?: Goal[];
}

export interface Workload {
  /** Estimated minutes of open work due today or overdue. */
  plannedMinutes: number;
  capacityMinutes: number;
  /** Open tasks due today or overdue that have no estimate. */
  unestimated: number;
  overloaded: boolean;
}

const OPEN = (task: Task) => !task.archived && task.status !== 'completed';
const DEFAULT_ESTIMATE = 30;

export function isOpenTask(task: Task): boolean {
  return OPEN(task);
}

export function workloadToday(tasks: Task[], todayKey: string = getTodayKey(), capacityMinutes = 240): Workload {
  const due = tasks.filter((task) => OPEN(task) && task.dueDate !== null && task.dueDate <= todayKey);
  const unestimated = due.filter((task) => !task.estimateMin).length;
  const plannedMinutes = due.reduce((sum, task) => sum + (task.estimateMin && task.estimateMin > 0 ? task.estimateMin : DEFAULT_ESTIMATE), 0);
  return { plannedMinutes, capacityMinutes, unestimated, overloaded: plannedMinutes > capacityMinutes };
}

function minutesUntilDue(task: Task, todayKey: string, now: Date): number | null {
  if (task.dueDate !== todayKey || !task.dueTime) return null;
  const [h, m] = task.dueTime.split(':').map(Number);
  if (!Number.isFinite(h) || !Number.isFinite(m)) return null;
  return h * 60 + m - (now.getHours() * 60 + now.getMinutes());
}

/** Assess one task against the whole list (dependencies need the list). */
export function assessTask(task: Task, allTasks: Task[], context: PriorityContext = {}): PriorityAssessment {
  const todayKey = context.todayKey ?? getTodayKey(context.now);
  const now = context.now ?? new Date();
  const byId = new Map(allTasks.map((row) => [row.id, row]));
  const factors: PriorityFactor[] = [];
  const add = (id: string, label: string, points: number, tone: FactorTone) => factors.push({ id, label, points, tone });

  // ── Importance: the user's own classification dominates. ────────────────
  const quadrantPoints = { q1: 30, q2: 24, q3: 12, q4: 4 } as const;
  const quadrantLabel = {
    q1: 'مهم و فوری (ناحیهٔ ۱)',
    q2: 'مهم، بدون فوریت (ناحیهٔ ۲)',
    q3: 'فوری ولی کم‌اهمیت (ناحیهٔ ۳)',
    q4: 'نه مهم، نه فوری (ناحیهٔ ۴)',
  } as const;
  add('quadrant', quadrantLabel[task.quadrant], quadrantPoints[task.quadrant], task.quadrant === 'q1' || task.quadrant === 'q2' ? 'important' : 'info');
  if (task.priority === 'high') add('priority', 'اولویت بالا (انتخاب خودت)', 14, 'important');
  else if (task.priority === 'medium') add('priority', 'اولویت متوسط', 7, 'info');

  // ── Urgency: how close the deadline is. ─────────────────────────────────
  let overdueDays = 0;
  if (task.dueDate) {
    const days = diffDays(todayKey, task.dueDate);
    if (days < 0) {
      overdueDays = -days;
      add('deadline', `${fa(overdueDays)} روز از موعد گذشته`, 28 + Math.min(overdueDays, 7), 'urgent');
    } else if (days === 0) {
      const left = minutesUntilDue(task, todayKey, now);
      if (left !== null && left < 0) add('deadline', 'ساعت موعد امروز گذشته', 30, 'urgent');
      else if (left !== null && left <= 120) add('deadline', `تا موعد ${fa(Math.max(0, left))} دقیقه مانده`, 28, 'urgent');
      else add('deadline', 'موعد امروز است', 24, 'urgent');
    } else if (days === 1) add('deadline', 'موعد فردا است', 16, 'urgent');
    else if (days <= 3) add('deadline', `موعد ${fa(days)} روز دیگر`, 10, 'info');
    else if (days <= 7) add('deadline', `موعد ${fa(days)} روز دیگر`, 5, 'info');
  }

  // ── Dependencies. ───────────────────────────────────────────────────────
  const blockedBy = (task.dependsOn ?? [])
    .map((id) => byId.get(id))
    .filter((row): row is Task => !!row && OPEN(row));
  const unblocks = allTasks.filter((row) => row.id !== task.id && OPEN(row) && (row.dependsOn ?? []).includes(task.id)).length;
  if (unblocks > 0) add('unblocks', `${fa(unblocks)} کار منتظر این است`, 5 * Math.min(unblocks, 3), 'boost');

  // ── Effort. ─────────────────────────────────────────────────────────────
  const estimate = task.estimateMin ?? null;
  const important = task.quadrant === 'q1' || task.quadrant === 'q2' || task.priority === 'high';
  if (estimate !== null && estimate > 0 && estimate <= 20 && important) add('effort', `کار کوتاه: ${fa(estimate)} دقیقه`, 6, 'boost');
  if (estimate !== null && estimate >= 120 && task.dueDate && diffDays(todayKey, task.dueDate) <= 3 && diffDays(todayKey, task.dueDate) >= 0) {
    add('effort', `کار بزرگ (${fa(Math.round(estimate / 60))} ساعت)؛ زود شروع کن`, 6, 'urgent');
  }

  // ── Momentum and history. ───────────────────────────────────────────────
  if (task.status === 'in_progress') add('momentum', 'در حال انجام', 5, 'boost');
  const subtasks = task.subtasks ?? [];
  const doneSubtasks = subtasks.filter((item) => item.completed).length;
  if (subtasks.length > 0 && doneSubtasks > 0 && doneSubtasks < subtasks.length) {
    add('subtasks', `نیمه‌کاره: ${fa(doneSubtasks)} از ${fa(subtasks.length)} زیرکار`, 4, 'boost');
  }
  if (task.postponeCount >= 3) add('postponed', `${fa(task.postponeCount)} بار عقب افتاده`, 6, 'hold');
  else if (task.postponeCount > 0) add('postponed', `${fa(task.postponeCount)} بار عقب افتاده`, 2, 'hold');
  if (task.goalId) {
    const goal = context.goals?.find((row) => row.id === task.goalId);
    if (goal && !goal.completed) add('goal', `به هدف «${goal.title}» وصل است`, 3, 'boost');
  }

  // ── Workload: a full day lets low-value work wait. ──────────────────────
  const capacity = context.capacityMinutes ?? 240;
  const workload = workloadToday(allTasks, todayKey, capacity);
  const dueSoon = task.dueDate !== null && task.dueDate <= todayKey;
  if (workload.overloaded && (task.quadrant === 'q3' || task.quadrant === 'q4') && !dueSoon) {
    add('workload', 'امروز پر است؛ این می‌تواند صبر کند', -8, 'hold');
  }

  let score = factors.reduce((sum, factor) => sum + factor.points, 0);
  if (blockedBy.length > 0) {
    const names = blockedBy.slice(0, 2).map((row) => `«${row.title}»`).join(' و ');
    factors.push({ id: 'blocked', label: `منتظر ${names}`, points: 0, tone: 'hold' });
    score = score * 0.35;
  }
  score = Math.round(Math.max(0, Math.min(100, score)));

  const band: PriorityBand = blockedBy.length > 0
    ? 'blocked'
    : score >= 55 || (overdueDays > 0 && important)
      ? 'now'
      : score >= 32
        ? 'next'
        : 'later';

  factors.sort((a, b) => (a.id === 'blocked' ? -1 : b.id === 'blocked' ? 1 : Math.abs(b.points) - Math.abs(a.points)));
  return { task, score, band, factors, blockedBy, unblocks, overdueDays };
}

/** Every open task, highest score first; ties go to the earlier due date. */
export function rankTasks(tasks: Task[], context: PriorityContext = {}): PriorityAssessment[] {
  return tasks
    .filter(OPEN)
    .map((task) => assessTask(task, tasks, context))
    .sort((a, b) =>
      b.score - a.score ||
      (a.task.dueDate ?? '9999-12-31').localeCompare(b.task.dueDate ?? '9999-12-31') ||
      a.task.createdAt.localeCompare(b.task.createdAt)
    );
}

/** The one task to start now: the highest score that nothing blocks. */
export function recommendNext(tasks: Task[], context: PriorityContext = {}): PriorityAssessment | null {
  return rankTasks(tasks, context).find((row) => row.band !== 'blocked') ?? null;
}

export const BAND_META: Record<PriorityBand, { label: string; hint: string }> = {
  now: { label: 'اکنون', hint: 'مهم و نزدیک به موعد' },
  next: { label: 'بعدی', hint: 'بعد از کارهای اکنون' },
  later: { label: 'می‌تواند صبر کند', hint: 'نه فوری، نه حیاتی' },
  blocked: { label: 'منتظر کار دیگر', hint: 'اول وابستگی‌اش باید تمام شود' },
};

/** One sentence that says why a task is on top — for cards and screen readers. */
export function explainAssessment(assessment: PriorityAssessment, max = 3): string {
  const reasons = assessment.factors.filter((factor) => factor.points > 0 || factor.id === 'blocked').slice(0, max).map((factor) => factor.label);
  return reasons.length ? reasons.join('، ') : 'بدون موعد و فوریت';
}

/**
 * Tasks the given task may wait for: open, not itself, and not already waiting
 * (directly or through a chain) on the given task — a cycle would block both
 * forever. A task that is not saved yet cannot be part of a cycle.
 */
export function dependencyCandidates(taskId: string | null, tasks: Task[]): Task[] {
  const byId = new Map(tasks.map((row) => [row.id, row]));
  const waitsOn = (startId: string, targetId: string): boolean => {
    const seen = new Set<string>();
    const stack = [startId];
    while (stack.length) {
      const id = stack.pop()!;
      if (id === targetId) return true;
      if (seen.has(id)) continue;
      seen.add(id);
      for (const next of byId.get(id)?.dependsOn ?? []) stack.push(next);
    }
    return false;
  };
  return tasks.filter((row) => OPEN(row) && row.id !== taskId && (taskId === null || !waitsOn(row.id, taskId)));
}
