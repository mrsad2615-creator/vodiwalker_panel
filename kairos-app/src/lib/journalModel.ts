import type { FocusSession, Habit, HabitLog, JournalEntry, JournalMoment, JournalMomentKind, Task } from '@/types/domain';
import { isHabitScheduledOnDate } from './analytics';
import { toDateKey } from './date';
import { fa } from './persianDigits';

/**
 * The journal's model: what a day held, read from real records, and the one
 * question worth asking about it. Every number comes from rows the user wrote
 * or work they actually did; the journal text itself is never generated.
 */

export const MOMENT_KINDS: Record<JournalMomentKind, { label: string; hint: string }> = {
  moment: { label: 'لحظه', hint: 'چیزی که همین حالا اتفاق افتاد' },
  win: { label: 'برد', hint: 'یک پیروزی، هرچقدر کوچک' },
  gratitude: { label: 'سپاس', hint: 'چیزی که بابتش ممنونی' },
  reflection: { label: 'تأمل', hint: 'فکری دربارهٔ امروز' },
  idea: { label: 'ایده', hint: 'جرقه‌ای برای بعد' },
  note: { label: 'یادداشت', hint: 'هر چیز دیگر' },
};

export const MOMENT_KIND_ORDER: JournalMomentKind[] = ['moment', 'win', 'gratitude', 'reflection', 'idea', 'note'];

export const ENERGY_LEVELS = [
  { value: 1, label: 'خسته' },
  { value: 2, label: 'کم‌جان' },
  { value: 3, label: 'معمولی' },
  { value: 4, label: 'سرحال' },
  { value: 5, label: 'پرانرژی' },
] as const;

export interface DayActivity {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  focusSessions: FocusSession[];
  moments: JournalMoment[];
  entry?: JournalEntry | null;
}

export interface DaySummary {
  dateKey: string;
  tasksDone: Task[];
  /** Every habit completed that day (weekly targets included), for links. */
  habitsDone: Habit[];
  habitsScheduled: number;
  /** Of the day's scheduled habits, how many were completed («X از Y»). */
  habitsScheduledDone: number;
  focusMinutes: number;
  focusSessions: FocusSession[];
  moments: JournalMoment[];
  important: JournalMoment[];
  mood: number | null;
  energy: number | null;
  /** Open tasks due that day that were pushed back at least once. */
  postponed: Task[];
}

export function summarizeDay(dateKey: string, activity: DayActivity): DaySummary {
  const tasksDone = activity.tasks.filter((task) => task.status === 'completed' && task.completedDate === dateKey && !task.archived);
  const habits = activity.habits.filter((habit) => !habit.archived && habit.scheduleType !== 'weekly_target' && isHabitScheduledOnDate(habit, dateKey));
  const doneIds = new Set(activity.habitLogs.filter((log) => log.dateKey === dateKey && log.status === 'completed').map((log) => log.habitId));
  const habitsDone = activity.habits.filter((habit) => !habit.archived && doneIds.has(habit.id));
  const focusSessions = activity.focusSessions.filter((session) => session.dateKey === dateKey);
  const focusMinutes = Math.round(focusSessions.reduce((sum, session) => sum + (session.durationSeconds ? session.durationSeconds / 60 : session.durationMinutes), 0));
  const moments = activity.moments.filter((moment) => moment.dateKey === dateKey).sort((a, b) => a.at.localeCompare(b.at));
  const postponed = activity.tasks.filter((task) => task.status !== 'completed' && !task.archived && task.dueDate === dateKey && task.postponeCount > 0);
  return {
    dateKey,
    tasksDone,
    habitsDone,
    habitsScheduled: habits.length,
    habitsScheduledDone: habits.filter((habit) => doneIds.has(habit.id)).length,
    focusMinutes,
    focusSessions,
    moments,
    important: moments.filter((moment) => moment.important),
    mood: activity.entry?.mood ?? null,
    energy: activity.entry?.energy ?? null,
    postponed,
  };
}

/** One question about the day, chosen from what really happened. */
export function reflectionPrompt(summary: DaySummary, options: { focusGoal?: number; hour?: number } = {}): string {
  const hour = options.hour ?? 20;
  const goal = options.focusGoal ?? 120;
  if (summary.mood !== null && summary.mood <= 2) return 'امروز سخت بود. یک چیز کوچک که حالت را کمی بهتر کرد چه بود؟';
  if (summary.postponed.length > 0) return `چه چیزی جلوی شروع «${summary.postponed[0].title}» را گرفت؟ کوچک‌ترین قدم بعدی‌اش چیست؟`;
  if (summary.focusMinutes >= goal && goal > 0) return `امروز ${fa(summary.focusMinutes)} دقیقه تمرکز کردی. چه چیزی کمکت کرد این‌قدر عمیق بمانی؟`;
  if (summary.tasksDone.length >= 2) return 'از بین کارهایی که امروز تمام کردی، کدام بیشترین حس پیشرفت را داد؟';
  if (summary.habitsScheduled > 0 && summary.habitsScheduledDone === 0 && hour >= 18) return 'امروز برای عادت‌هایت جا نشد. فردا کوچک‌ترین نسخه‌اش چه می‌تواند باشد؟';
  if (summary.moments.length === 0 && hour < 12) return 'امروز را با چه نیتی شروع می‌کنی؟';
  if (summary.tasksDone.length === 1) return `«${summary.tasksDone[0].title}» تمام شد. چه چیزی از آن یاد گرفتی؟`;
  return 'امروز چه چیزی ارزش به‌خاطر سپردن دارد؟';
}

/** Persian-aware folding for search: Arabic yeh/kaf, ZWNJ, diacritics, digits. */
export function foldPersian(value: string): string {
  return value
    .replace(/[يى]/g, 'ی')
    .replace(/ك/g, 'ک')
    .replace(/[\u200c\u200f\u200e]/g, '')
    .replace(/[\u064B-\u065F\u0670]/g, '')
    .replace(/[۰-۹]/g, (digit) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(digit)))
    .toLowerCase()
    .trim();
}

export interface JournalHit {
  id: string;
  dateKey: string;
  source: 'moment' | 'day';
  text: string;
  kind?: JournalMomentKind;
  important: boolean;
  at?: string;
}

export interface JournalFilter {
  kind?: JournalMomentKind | 'all';
  importantOnly?: boolean;
}

/** Search moments and day notes together, newest first. */
export function searchJournal(query: string, entries: JournalEntry[], moments: JournalMoment[], filter: JournalFilter = {}): JournalHit[] {
  const needle = foldPersian(query);
  const kind = filter.kind ?? 'all';
  const hits: JournalHit[] = [];
  for (const moment of moments) {
    if (kind !== 'all' && moment.kind !== kind) continue;
    if (filter.importantOnly && !moment.important) continue;
    if (needle && !foldPersian(moment.text).includes(needle)) continue;
    hits.push({ id: moment.id, dateKey: moment.dateKey, source: 'moment', text: moment.text, kind: moment.kind, important: moment.important, at: moment.at });
  }
  if (kind === 'all' && !filter.importantOnly) {
    for (const entry of entries) {
      const text = [entry.highlight, entry.note].filter(Boolean).join(' — ');
      if (!text.trim()) continue;
      if (needle && !foldPersian(text).includes(needle)) continue;
      hits.push({ id: entry.id, dateKey: entry.dateKey, source: 'day', text, important: false });
    }
  }
  return hits.sort((a, b) => b.dateKey.localeCompare(a.dateKey) || (b.at ?? '').localeCompare(a.at ?? ''));
}

/**
 * The local day of a moment or an earlier wording, the same clock that
 * momentClock reads. `at` is stored in UTC, so its first ten characters
 * name the wrong day for edits made soon after local midnight (in Tehran,
 * until 03:30). Null when `at` is unreadable.
 */
export function momentDateKey(moment: Pick<JournalMoment, 'at'>): string | null {
  const date = new Date(moment.at);
  return Number.isFinite(date.getTime()) ? toDateKey(date) : null;
}

/** Local HH:MM of a moment, for the timeline. */
export function momentClock(moment: Pick<JournalMoment, 'at'>): string {
  const date = new Date(moment.at);
  if (!Number.isFinite(date.getTime())) return '';
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}
