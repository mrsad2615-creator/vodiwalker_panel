import type { Habit, HabitLog } from '@/types/domain';
import { consistencyMap, habitRhythm, rhythmState, type RhythmDay, type RhythmState } from './habitRhythm';
import { fa } from './persianDigits';

/**
 * The habit field's model (R23): each habit is an orbit around the day.
 *
 * - «امروز»: an orbit's lit arc is today's real progress — a partial log stays
 *   partial, a weekly-target habit shows its week — and the core says how many
 *   of today's scheduled habits are done (the same count the rhythm panel uses).
 * - «۱۴ روز» / «۳۰ روز»: one bead per day around each orbit, today at the top,
 *   time running clockwise. Done, partial, missed, unlogged and rest days look
 *   different, because they are different; nothing is repaired or guessed.
 *
 * Everything here reads; nothing writes.
 */

export type HabitFieldRange = 'today' | 'd14' | 'd30';

export const FIELD_RANGES: Record<HabitFieldRange, { label: string; days: number }> = {
  today: { label: 'امروز', days: 1 },
  d14: { label: '۱۴ روز', days: 14 },
  d30: { label: '۳۰ روز', days: 30 },
};

/** The orbit limit: more than this and the rings stop being readable on a phone. */
export const MAX_ORBITS = 8;

export const DAY_STATE_LABEL: Record<RhythmState, string> = {
  done: 'انجام شد',
  partial: 'نیمه',
  missed: 'انجام نشد',
  unlogged: 'ثبت نشده',
  open: 'هنوز باز',
  rest: 'روز استراحت',
  before: 'پیش از شروع',
  future: 'آینده',
};

export interface HabitPulse {
  id: string;
  title: string;
  adherence: number;
  currentStreak: number;
}

/** Preserve both ends of the habit story: habits needing recovery and streaks worth protecting. */
export function selectOrbitHabits<T extends HabitPulse>(habits: T[], limit = MAX_ORBITS): T[] {
  const safeLimit = Math.max(0, Math.min(MAX_ORBITS, Math.floor(limit)));
  if (habits.length <= safeLimit) return habits;
  const byNeedsAttention = [...habits].sort((a, b) => a.adherence - b.adherence || b.currentStreak - a.currentStreak);
  const byStreak = [...habits].sort((a, b) => b.currentStreak - a.currentStreak || b.adherence - a.adherence);
  const selected = new Map<string, T>();
  const half = Math.ceil(safeLimit / 2);
  byNeedsAttention.slice(0, half).forEach((habit) => selected.set(habit.id, habit));
  byStreak.forEach((habit) => {
    if (selected.size < safeLimit) selected.set(habit.id, habit);
  });
  return [...selected.values()].slice(0, safeLimit);
}

export const clampPercent = (value: number) => Math.max(0, Math.min(100, Math.round(Number.isFinite(value) ? value : 0)));

export interface OrbitToday {
  state: RhythmState;
  /** 0-1 toward today's target (partial logs keep their share). */
  ratio: number;
  log: HabitLog | null;
  /** Weekly-target habits: completions this Persian week. */
  week: { done: number; target: number } | null;
  /** What the lit arc shows: the week for weekly targets, else today. */
  arc: number;
  scheduled: boolean;
}

export interface HabitOrbit {
  habit: Habit;
  today: OrbitToday;
  /** Oldest first; today last. Length = the range's days (none for «امروز»). */
  days: RhythmDay[];
  currentStreak: number;
  bestStreak: number;
  /** The window's completed ÷ judged (per week for weekly targets). */
  consistency: number;
  judged: number;
  completed: number;
  /** Per-state counts over the window. */
  counts: Record<'done' | 'partial' | 'missed' | 'unlogged' | 'rest', number>;
}

export interface HabitFieldData {
  range: HabitFieldRange;
  orbits: HabitOrbit[];
  /** Active habits in total (the field shows at most MAX_ORBITS). */
  total: number;
  /** Today's scheduled daily habits and how many are done (as the rhythm panel counts them). */
  today: { scheduled: number; done: number };
  /** The window's completed ÷ judged habit-days over every active daily habit; null when nothing was judged. */
  window: { judged: number; done: number; share: number | null };
}

function countStates(days: RhythmDay[]): HabitOrbit['counts'] {
  const counts = { done: 0, partial: 0, missed: 0, unlogged: 0, rest: 0 };
  for (const day of days) {
    if (day.state === 'done' || day.state === 'partial' || day.state === 'missed' || day.state === 'unlogged' || day.state === 'rest') counts[day.state] += 1;
  }
  return counts;
}

export function buildHabitField(habits: Habit[], logs: HabitLog[], todayKey: string, range: HabitFieldRange): HabitFieldData {
  const active = habits.filter((habit) => !habit.archived);
  const span = range === 'd30' ? 30 : 14;
  const rhythms = active.map((habit) => ({ habit, rhythm: habitRhythm(habit, logs, todayKey, span) }));
  const pulses = rhythms.map(({ habit, rhythm }) => ({
    id: habit.id,
    title: habit.name,
    adherence: clampPercent(rhythm.consistency * 100),
    currentStreak: rhythm.currentStreak,
  }));
  const chosen = new Set(selectOrbitHabits(pulses).map((pulse) => pulse.id));
  const byKey = new Map(logs.map((log) => [`${log.habitId}::${log.dateKey}`, log]));

  const orbits: HabitOrbit[] = rhythms
    .filter(({ habit }) => chosen.has(habit.id))
    .map(({ habit, rhythm }) => {
      const log = byKey.get(`${habit.id}::${todayKey}`) ?? null;
      const state = rhythmState(habit, log ?? undefined, todayKey, todayKey);
      const last = rhythm.days[rhythm.days.length - 1];
      const ratio = last ? last.ratio : 0;
      const week = rhythm.week ?? null;
      const scheduled = state !== 'rest' && state !== 'before';
      return {
        habit,
        today: {
          state,
          ratio,
          log,
          week,
          arc: week ? Math.min(1, week.done / week.target) : ratio,
          scheduled,
        },
        days: range === 'today' ? [] : rhythm.days,
        currentStreak: rhythm.currentStreak,
        bestStreak: rhythm.bestStreak,
        consistency: rhythm.consistency,
        judged: rhythm.judgedDays,
        completed: rhythm.completedDays,
        counts: countStates(rhythm.days),
      };
    });

  const todayCell = consistencyMap(active, logs, [todayKey], todayKey)[0];
  let judged = 0;
  let done = 0;
  for (const { habit, rhythm } of rhythms) {
    if (habit.scheduleType === 'weekly_target') continue;
    judged += rhythm.judgedDays;
    done += rhythm.completedDays;
  }
  return {
    range,
    orbits,
    total: active.length,
    today: { scheduled: todayCell?.scheduled ?? 0, done: todayCell?.done ?? 0 },
    window: { judged, done, share: judged > 0 ? done / judged : null },
  };
}

/**
 * Bead angle on an orbit: oldest just right of the top, today just left of it,
 * running clockwise. The small gap at the top marks "now".
 */
export const BEAD_GAP = Math.PI / 7;
export function beadAngle(index: number, count: number): number {
  if (count <= 1) return -Math.PI / 2;
  return -Math.PI / 2 + BEAD_GAP / 2 + (index / (count - 1)) * (Math.PI * 2 - BEAD_GAP);
}

/** The bead index nearest an angle (radians, the same convention as beadAngle); null in the gap. */
export function beadAt(angle: number, count: number): number | null {
  if (count <= 0) return null;
  if (count === 1) return 0;
  const span = Math.PI * 2 - BEAD_GAP;
  let rel = angle - (-Math.PI / 2 + BEAD_GAP / 2);
  rel = ((rel % (Math.PI * 2)) + Math.PI * 2) % (Math.PI * 2);
  const step = span / (count - 1);
  if (rel > span + step / 2) return rel > span + (Math.PI * 2 - span) / 2 ? 0 : count - 1;
  return Math.max(0, Math.min(count - 1, Math.round(rel / step)));
}

/**
 * Orbit radius in world units: inner to outer, evenly spaced. Up to five orbits
 * the innermost one opens wider, so the core's figure sits inside it.
 */
export function orbitRadius(index: number, count: number, inner = count <= 5 ? 0.98 : 0.86, outer = 1.9): number {
  if (count <= 1) return (inner + outer) / 2;
  return inner + (index / (count - 1)) * (outer - inner);
}

/** Today's progress in words: «۳ از ۵ صفحه», «این هفته ۲ از ۳». */
export function todayProgressText(orbit: HabitOrbit): string {
  const { habit, today } = orbit;
  if (today.week) {
    const weekText = `این هفته ${fa(today.week.done)} از ${fa(today.week.target)}`;
    return today.state === 'done' ? `${weekText}، امروز انجام شد` : weekText;
  }
  if (today.state === 'partial' && habit.trackingMode === 'quantitative' && today.log) {
    return `${fa(today.log.value)} از ${fa(habit.targetValue)} ${habit.unit}`.trim();
  }
  if (today.state === 'done' && habit.trackingMode === 'quantitative' && today.log) {
    return `${fa(today.log.value)} ${habit.unit}، انجام شد`.trim();
  }
  return DAY_STATE_LABEL[today.state];
}

/** A short state for the legend chip. */
export function chipStateText(orbit: HabitOrbit): string {
  const { today } = orbit;
  if (today.week) return `${fa(today.week.done)} از ${fa(today.week.target)} هفته`;
  if (today.state === 'partial') return `${fa(Math.round(today.ratio * 100))}٪`;
  if (today.state === 'done') return 'انجام شد';
  if (today.state === 'missed') return 'انجام نشد';
  if (today.state === 'open') return 'باز';
  if (today.state === 'rest') return 'استراحت';
  return DAY_STATE_LABEL[today.state];
}

export function scheduleText(habit: Habit): string {
  if (habit.scheduleType === 'daily') return 'هر روز';
  if (habit.scheduleType === 'weekly_target') return `${fa(habit.weeklyTarget)} بار در هفته`;
  return `${fa(habit.scheduledDays.length)} روز در هفته`;
}
