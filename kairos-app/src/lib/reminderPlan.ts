import type { Habit, HabitLog, KairosReminder, ReminderPriority, ReminderSource, Task, UserSettings } from '@/types/domain';
import { computeHabitStats, isHabitScheduledOnDate } from './analytics';
import { addDays, computeNextRecurrenceDate, diffDays, getTodayKey, parseDateKey, toDateKey } from './date';
import { composeMessage, type VoiceContext, type VoiceMessage } from './reminderVoice';

/**
 * One plan for every reminder KAIROS will send: task deadlines, habit times
 * and the user's own reminders. Pure and deterministic, so the native
 * scheduler, the in-app fallback and the Reminders room all read the same list.
 */

export interface PlannedReminder {
  /** Dedupe key: one alert per item per occurrence. */
  key: string;
  source: ReminderSource;
  entityId: string;
  title: string;
  /** When the alert fires (after quiet hours). */
  at: Date;
  /** The original time when quiet hours moved it. */
  originalAt?: Date;
  deferred: boolean;
  priority: ReminderPriority;
  /** Android notification group. */
  group: 'kairos-tasks' | 'kairos-habits' | 'kairos-custom';
  voice: VoiceContext;
  message: VoiceMessage;
}

export interface QuietHours {
  enabled: boolean;
  start: string;
  end: string;
}

export function quietHoursOf(settings: Partial<UserSettings>): QuietHours {
  return {
    enabled: settings.quietHoursEnabled === true,
    start: validClock(settings.quietStart) ? settings.quietStart! : '23:00',
    end: validClock(settings.quietEnd) ? settings.quietEnd! : '07:00',
  };
}

export function validClock(value: unknown): value is string {
  return typeof value === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(value);
}

function clockMinutes(value: string): number {
  const [h, m] = value.split(':').map(Number);
  return h * 60 + m;
}

/** True when the local time of `date` falls inside the window (which may cross midnight). */
export function inQuietHours(date: Date, quiet: QuietHours): boolean {
  if (!quiet.enabled) return false;
  const start = clockMinutes(quiet.start);
  const end = clockMinutes(quiet.end);
  if (start === end) return false;
  const minutes = date.getHours() * 60 + date.getMinutes();
  return start < end ? minutes >= start && minutes < end : minutes >= start || minutes < end;
}

/** Move a time that falls in quiet hours to the moment the window ends. */
export function applyQuietHours(at: Date, quiet: QuietHours): { at: Date; deferred: boolean } {
  if (!inQuietHours(at, quiet)) return { at, deferred: false };
  const end = clockMinutes(quiet.end);
  const moved = new Date(at);
  moved.setHours(Math.floor(end / 60), end % 60, 0, 0);
  if (moved.getTime() <= at.getTime()) moved.setDate(moved.getDate() + 1);
  return { at: moved, deferred: true };
}

function atClock(dateKey: string, clock: string): Date {
  const date = parseDateKey(dateKey);
  const [h, m] = clock.split(':').map(Number);
  date.setHours(h, m, 0, 0);
  return date;
}

/** The next time a custom reminder should alert, honouring a snooze. */
export function nextCustomAlert(reminder: KairosReminder, now: Date = new Date()): Date | null {
  if (!reminder.active || !validClock(reminder.time)) return null;
  if (reminder.snoozedUntil) {
    const snoozed = new Date(reminder.snoozedUntil);
    if (Number.isFinite(snoozed.getTime()) && snoozed.getTime() > now.getTime()) return snoozed;
  }
  return atClock(reminder.dateKey, reminder.time);
}

/** The date a recurring reminder moves to after it is done or skipped. */
export function advanceCustom(reminder: KairosReminder, todayKey: string = getTodayKey()): string | null {
  if (reminder.repeat === 'none') return null;
  let next = computeNextRecurrenceDate(reminder.dateKey, reminder.repeat);
  // Never leave a recurring reminder in the past (an app closed for a week).
  let guard = 0;
  while (next < todayKey && guard++ < 400) next = computeNextRecurrenceDate(next, reminder.repeat);
  return next;
}

function habitContext(habit: Habit, logs: HabitLog[], todayKey: string): Pick<VoiceContext, 'streak' | 'recentSlips'> {
  const stats = computeHabitStats(habit, logs, todayKey);
  let slips = 0;
  for (let i = 1; i <= 3; i++) {
    const dateKey = addDays(todayKey, -i);
    if (dateKey < habit.startDate || !isHabitScheduledOnDate(habit, dateKey) || habit.scheduleType === 'weekly_target') continue;
    const log = logs.find((row) => row.habitId === habit.id && row.dateKey === dateKey);
    if (!log || log.status === 'missed') slips++;
  }
  return { streak: stats.currentStreak, recentSlips: slips };
}

export interface PlanInput {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  reminders: KairosReminder[];
  settings: Partial<UserSettings>;
  now?: Date;
  horizonDays?: number;
  /** Include alerts earlier than now (the agenda shows today's past ones). */
  includePast?: boolean;
  limit?: number;
}

export function planReminders(input: PlanInput): PlannedReminder[] {
  const now = input.now ?? new Date();
  const todayKey = getTodayKey(now);
  const horizon = input.horizonDays ?? 7;
  const lastKey = addDays(todayKey, horizon);
  const quiet = quietHoursOf(input.settings);
  const gentle = input.settings.reminderTone === 'gentle';
  const out: PlannedReminder[] = [];
  const startOfToday = atClock(todayKey, '00:00');

  const push = (row: Omit<PlannedReminder, 'at' | 'originalAt' | 'deferred' | 'message'> & { at: Date }) => {
    const { at, deferred } = applyQuietHours(row.at, quiet);
    if (!input.includePast && at.getTime() <= now.getTime()) return;
    if (input.includePast && at.getTime() < startOfToday.getTime()) return;
    if (toDateKey(at) > lastKey) return;
    const voice = { ...row.voice, hour: at.getHours(), gentle };
    out.push({ ...row, at, originalAt: deferred ? row.at : undefined, deferred, voice, message: composeMessage(voice) });
  };

  for (const task of input.tasks) {
    if (!task.reminderEnabled || !task.dueDate || task.status === 'completed' || task.archived || task.sample === true) continue;
    const due = atClock(task.dueDate, validClock(task.dueTime) ? task.dueTime! : '09:00');
    const offset = Math.max(0, task.reminderOffsetMin || 0);
    const at = new Date(due.getTime() - offset * 60_000);
    const important = task.quadrant === 'q1' || task.quadrant === 'q2' || task.priority === 'high';
    push({
      key: `task:${task.id}:${task.dueDate}`,
      source: 'task',
      entityId: task.id,
      title: task.title,
      at,
      priority: task.priority === 'high' || task.quadrant === 'q1' ? 'high' : task.priority === 'low' ? 'low' : 'normal',
      group: 'kairos-tasks',
      voice: {
        source: 'task', kind: offset > 0 ? 'lead' : 'due', title: task.title, seed: `${task.id}:${task.dueDate}`,
        minutesBefore: offset, postponeCount: task.postponeCount, important,
        overdueDays: Math.max(0, diffDays(task.dueDate, todayKey)),
      },
    });
  }

  for (const habit of input.habits) {
    if (!habit.reminderTime || habit.archived || habit.sample === true || !validClock(habit.reminderTime)) continue;
    const context = habitContext(habit, input.habitLogs, todayKey);
    for (let offset = 0; offset <= horizon; offset++) {
      const dateKey = addDays(todayKey, offset);
      // Same rules as the native scheduler (getHabitReminderDates): weekly targets
      // have no fixed day, and any record for the day — done, partial or skipped — ends its alert.
      if (habit.scheduleType === 'weekly_target' || !isHabitScheduledOnDate(habit, dateKey)) continue;
      if (input.habitLogs.some((log) => log.habitId === habit.id && log.dateKey === dateKey)) continue;
      push({
        key: `habit:${habit.id}:${dateKey}`,
        source: 'habit',
        entityId: habit.id,
        title: habit.name,
        at: atClock(dateKey, habit.reminderTime),
        priority: 'normal',
        group: 'kairos-habits',
        voice: { source: 'habit', kind: 'habit', title: habit.name, seed: `${habit.id}:${dateKey}`, ...context },
      });
    }
  }

  for (const reminder of input.reminders) {
    const at = nextCustomAlert(reminder, now);
    if (!at) continue;
    push({
      key: `custom:${reminder.id}:${reminder.dateKey}`,
      source: 'custom',
      entityId: reminder.id,
      title: reminder.title,
      at,
      priority: reminder.priority,
      group: 'kairos-custom',
      voice: {
        source: 'custom', kind: 'custom', title: reminder.title, seed: `${reminder.id}:${reminder.dateKey}`,
        postponeCount: reminder.postponeCount ?? 0, important: reminder.priority === 'high',
        overdueDays: Math.max(0, diffDays(reminder.dateKey, todayKey)),
      },
    });
  }

  // Dedupe: one alert per key, and never two alerts for the same title in the same minute.
  const seen = new Set<string>();
  const sameMinute = new Set<string>();
  return out
    .sort((a, b) => a.at.getTime() - b.at.getTime() || a.key.localeCompare(b.key))
    .filter((row) => {
      const minute = `${row.title.trim()}@${Math.floor(row.at.getTime() / 60_000)}`;
      if (seen.has(row.key) || sameMinute.has(minute)) return false;
      seen.add(row.key);
      sameMinute.add(minute);
      return true;
    })
    .slice(0, input.limit ?? 160);
}

export type AgendaBucket = 'missed' | 'soon' | 'today' | 'tomorrow' | 'later';

export const AGENDA_META: Record<AgendaBucket, string> = {
  missed: 'گذشته و انجام‌نشده',
  soon: 'یک ساعت آینده',
  today: 'بقیهٔ امروز',
  tomorrow: 'فردا',
  later: 'روزهای بعد',
};

export function agendaBucket(at: Date, now: Date = new Date()): AgendaBucket {
  const delta = at.getTime() - now.getTime();
  const todayKey = getTodayKey(now);
  const key = toDateKey(at);
  if (delta < 0) return 'missed';
  if (delta <= 60 * 60_000) return 'soon';
  if (key === todayKey) return 'today';
  if (key === addDays(todayKey, 1)) return 'tomorrow';
  return 'later';
}

/** Overdue custom reminders (their time passed and they are still active). */
export function overdueCustom(reminders: KairosReminder[], now: Date = new Date()): KairosReminder[] {
  return reminders.filter((reminder) => {
    const at = nextCustomAlert(reminder, now);
    return at !== null && at.getTime() < now.getTime();
  });
}
