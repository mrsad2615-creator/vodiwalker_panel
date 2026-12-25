import type { Task } from '@/types/domain';
import { dateKeyToJalaali, formatJalaaliFull } from '@/lib/date';
import { contrastRatio, DEFAULT_ACCENT, deriveAccent, WIDGET_SURFACE, WIDGET_TEXT_FALLBACK } from '@/lib/theme';
import type { ReminderSource } from '@/types/domain';
import type { PriorityBand } from '@/lib/priorityModel';

export interface WidgetSnapshot {
  day: string;
  dayLabel: string;
  year: number;
  updatedAt: number;
  accent: string;
  showTitles: boolean;
  taskFilter: 'all' | 'open';
  todayTotal: number;
  todayDone: number;
  tasks: { id: string; title: string; status: Task['status']; sample: boolean }[];
  monthlyDone: number[];
  /** «امروز در یک نگاه»; absent until the app has computed it. */
  agenda?: AgendaSnapshot;
}

export type AgendaHabitState = 'done' | 'partial' | 'missed' | 'open';

/** «امروز در یک نگاه»: built by lib/widgetAgenda.ts, read by the Android AgendaWidget. */
export interface AgendaSnapshot {
  /** The model's pick; null when no open task can be started. */
  next: { title: string; why: string; band: Exclude<PriorityBand, 'blocked'>; sample: boolean } | null;
  /** Today's scheduled habits, the ones still to do first; at most four. */
  habits: { name: string; state: AgendaHabitState; sample: boolean }[];
  habitsDone: number;
  habitsScheduled: number;
  focusMinutes: number;
  focusGoal: number;
  /** False when reminders are off in settings: nothing would fire. */
  remindersOn: boolean;
  /** Alerts in the next 24 hours, after quiet hours (epoch ms); at most three. */
  reminders: { at: number; title: string; source: ReminderSource }[];
}

/**
 * An empty agenda, for the moment right after all data is wiped: nothing is
 * left to show. Reminders are not reported as switched off, because they are not.
 */
export const EMPTY_AGENDA: AgendaSnapshot = {
  next: null, habits: [], habitsDone: 0, habitsScheduled: 0, focusMinutes: 0, focusGoal: 0, remindersOn: true, reminders: [],
};

/** A small, read-only, date-stamped projection. No IDs or private titles when hidden. */
export function buildWidgetSnapshot(tasks: Task[], day: string, showTitles: boolean, sampleVisible: boolean, accentColor = DEFAULT_ACCENT, updatedAt = Date.now(), taskFilter: 'all' | 'open' = 'all'): WidgetSnapshot {
  const derived = deriveAccent(accentColor).fg;
  const accent = contrastRatio(derived, WIDGET_SURFACE) >= 4.5 ? derived : WIDGET_TEXT_FALLBACK;
  const visible = tasks.filter((t) => sampleVisible || !t.sample);
  const priority = { high: 0, medium: 1, low: 2 } as const;
  const today = visible.filter((t) => !t.archived && t.dueDate === day).sort((a, b) =>
    Number(a.status === 'completed') - Number(b.status === 'completed') ||
    (a.dueTime ?? '99:99').localeCompare(b.dueTime ?? '99:99') ||
    (priority[a.priority] ?? 1) - (priority[b.priority] ?? 1) || a.id.localeCompare(b.id));
  const year = dateKeyToJalaali(day).jy;
  const monthlyDone = Array<number>(12).fill(0);
  for (const task of visible) {
    if (task.status !== 'completed' || !task.completedDate) continue;
    try {
      const date = dateKeyToJalaali(task.completedDate);
      if (date.jy === year && date.jm >= 1 && date.jm <= 12) monthlyDone[date.jm - 1] += 1;
    } catch {
      // An invalid historical date must not stop other widget data from updating.
    }
  }
  const dateLabel = formatJalaaliFull(day);
  const dayLabel = `${dateLabel.weekday} · ${dateLabel.day} ${dateLabel.month}`
    .replace(/[0-9]/g, (digit) => '۰۱۲۳۴۵۶۷۸۹'[Number(digit)]);
  return {
    day, dayLabel, year, updatedAt, accent, showTitles, taskFilter,
    todayTotal: today.length,
    todayDone: today.filter((task) => task.status === 'completed').length,
    tasks: showTitles ? today.filter((task) => taskFilter !== 'open' || task.status !== 'completed').slice(0, 3).map((task) => ({ id: task.id, title: task.title.slice(0, 80), status: task.status, sample: task.sample === true })) : [],
    monthlyDone,
  };
}
