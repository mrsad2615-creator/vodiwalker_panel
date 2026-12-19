import type { FocusSession, Habit, HabitLog, KnowledgeNote, NavTab, Project, ProjectStage, Task, UserSettings } from '@/types/domain';
import { addDays, diffDays, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_FULL } from './date';
import { isHabitScheduledOnDate } from './analytics';
import { bestFocusWindow } from './insights';
import { focusDurationMinutes } from './focusDuration';
import { MOTIVATION_CATEGORIES, MOTIVATION_LINES } from './motivation';
import { batteryPercent, type EffectiveMotion } from './motionGovernor';
import { fa, faClock, faPercent } from './persianDigits';

/**
 * Smart lens — on-device intelligence for every room.
 *
 * Pure functions over the local database rows: no network, no model download,
 * no randomness, no clock reads (the caller passes `now`). Each signal says
 * what it predicts or suggests, what to do about it, and *why* — the evidence
 * it was computed from and how sure it is. When there is not enough history
 * the lens says so instead of guessing.
 */
export type IntelKind = 'forecast' | 'suggestion' | 'alert' | 'pattern' | 'learning';
export type IntelConfidence = 'high' | 'medium' | 'low';

export interface IntelSignal {
  id: string;
  kind: IntelKind;
  /** Headline: a Persian sentence carrying the real number. */
  title: string;
  /** What to do about it. */
  detail: string;
  /** Evidence: what it was computed from. Never empty. */
  why: string;
  confidence: IntelConfidence;
  /** 0–1 for the card's meter (a probability, a share or a strength). */
  meter?: number;
  action?: { label: string; tab: NavTab };
}

export interface IntelInput {
  now: Date;
  todayKey: string;
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  sessions: FocusSession[];
  projects: Project[];
  stages: ProjectStage[];
  notes: KnowledgeNote[];
  settings: Pick<UserSettings, 'dailyTaskGoal' | 'dailyFocusGoalMinutes' | 'notificationsEnabled'> &
    Partial<Pick<UserSettings, 'motivationFavorites' | 'hasSampleData' | 'sampleVisible'>>;
  motion?: EffectiveMotion;
}

export const INTEL_LIMIT = 3;

/* ---------------------------------------------------------------------------
   Small statistics
   --------------------------------------------------------------------------- */

const clamp01 = (value: number) => (Number.isFinite(value) ? Math.min(1, Math.max(0, value)) : 0);
const mean = (values: number[]) => (values.length ? values.reduce((a, b) => a + b, 0) / values.length : 0);

export function median(values: number[]): number {
  if (!values.length) return 0;
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

/** Least-squares slope of values over their index (units per step). */
export function slope(values: number[]): number {
  const n = values.length;
  if (n < 2) return 0;
  const mx = (n - 1) / 2;
  const my = mean(values);
  let num = 0;
  let den = 0;
  values.forEach((y, x) => {
    num += (x - mx) * (y - my);
    den += (x - mx) ** 2;
  });
  return den === 0 ? 0 : num / den;
}

function stdev(values: number[]): number {
  if (values.length < 2) return 0;
  const m = mean(values);
  return Math.sqrt(values.reduce((sum, value) => sum + (value - m) ** 2, 0) / (values.length - 1));
}

const confidenceFor = (samples: number, high: number, medium: number): IntelConfidence =>
  samples >= high ? 'high' : samples >= medium ? 'medium' : 'low';

function hourOf(iso: string | null | undefined): number | null {
  if (!iso) return null;
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? null : date.getHours();
}

const minutesOfDay = (date: Date) => date.getHours() * 60 + date.getMinutes();

function parseClock(value: string | null | undefined): number | null {
  if (!value) return null;
  const match = /^(\d{1,2}):(\d{2})/.exec(value);
  if (!match) return null;
  const minutes = Number(match[1]) * 60 + Number(match[2]);
  return minutes >= 0 && minutes < 24 * 60 ? minutes : null;
}

const quote = (text: string, max = 34) => {
  const clean = text.trim().replace(/\s+/g, ' ');
  return `«${clean.length > max ? `${clean.slice(0, max - 1)}…` : clean}»`;
};

const liveTasks = (tasks: Task[]) => tasks.filter((task) => !task.archived);
const openTasks = (tasks: Task[]) => liveTasks(tasks).filter((task) => task.status !== 'completed');

/** Completions per day over the `days` days before today (oldest first). */
function completionSeries(tasks: Task[], todayKey: string, days: number): number[] {
  const start = addDays(todayKey, -days);
  const counts = new Array<number>(days).fill(0);
  for (const task of tasks) {
    if (task.status !== 'completed' || !task.completedDate) continue;
    const offset = diffDays(start, task.completedDate);
    if (offset >= 0 && offset < days) counts[offset] += 1;
  }
  return counts;
}

/** Focus minutes per day over the `days` days before today (oldest first). */
function focusSeries(sessions: FocusSession[], todayKey: string, days: number): number[] {
  const start = addDays(todayKey, -days);
  const totals = new Array<number>(days).fill(0);
  for (const session of sessions) {
    const offset = diffDays(start, session.dateKey);
    if (offset >= 0 && offset < days) totals[offset] += focusDurationMinutes(session);
  }
  return totals;
}

function learning(id: string, title: string, why: string): IntelSignal {
  return { id, kind: 'learning', title, detail: 'هرچه بیشتر ثبت کنی، پیش‌بینی‌ها دقیق‌تر می‌شوند.', why, confidence: 'low' };
}

/* ---------------------------------------------------------------------------
   Shared building blocks
   --------------------------------------------------------------------------- */

export function overdueSignal(input: IntelInput): IntelSignal | null {
  const overdue = openTasks(input.tasks)
    .filter((task) => task.dueDate && task.dueDate < input.todayKey)
    .sort((a, b) => (a.dueDate ?? '').localeCompare(b.dueDate ?? ''));
  if (!overdue.length) return null;
  const oldest = overdue[0];
  const days = diffDays(oldest.dueDate ?? input.todayKey, input.todayKey);
  return {
    id: 'overdue',
    kind: 'alert',
    title: `${fa(overdue.length)} کار از موعدش گذشته`,
    detail: `قدیمی‌ترین: ${quote(oldest.title)} — ${fa(days)} روز پیش. یا انجامش بده یا تاریخ تازه بگذار.`,
    why: 'کارهای باز با سررسید پیش از امروز.',
    confidence: 'high',
    meter: clamp01(overdue.length / Math.max(1, openTasks(input.tasks).length)),
    action: { label: 'باز کردن وظایف', tab: 'tasks' },
  };
}

export function dayForecast(input: IntelInput): IntelSignal {
  const { tasks, todayKey, now } = input;
  const goal = Math.max(1, input.settings.dailyTaskGoal || 1);
  const doneToday = liveTasks(tasks).filter((task) => task.status === 'completed' && task.completedDate === todayKey).length;
  const hour = now.getHours();
  const windowStart = addDays(todayKey, -14);
  const history = tasks.filter(
    (task) => task.status === 'completed' && task.completedDate && task.completedDate >= windowStart && task.completedDate < todayKey
  );
  if (history.length < 3) {
    return learning('day-forecast', 'لنز در حال یادگیری ریتم روزانهٔ توست', `فقط ${fa(history.length)} کار تکمیل‌شده در ۱۴ روز گذشته؛ از ۳ کار به بعد پیش‌بینی روز فعال می‌شود.`);
  }
  const lateCompletions = history.filter((task) => (hourOf(task.completedAt) ?? 23) >= hour).length;
  const expectedRest = lateCompletions / 14;
  const projected = Math.round((doneToday + expectedRest) * 10) / 10;
  const reach = clamp01(projected / goal);
  const short = Math.max(0, Math.ceil(goal - projected));
  return {
    id: 'day-forecast',
    kind: 'forecast',
    title: `پیش‌بینی امروز: حدود ${fa(Math.round(projected))} از ${fa(goal)} کار`,
    detail: short === 0 ? 'با ریتم همیشگی‌ات به هدف امروز می‌رسی.' : `برای رسیدن به هدف، ${fa(short)} کار بیشتر از روال همیشگی لازم است.`,
    why: `${fa(doneToday)} کار امروز انجام شده، به‌علاوهٔ میانگین کارهایی که در ۱۴ روز گذشته بعد از ساعت ${fa(hour)} تمام کرده‌ای (${fa(history.length)} نمونه).`,
    confidence: confidenceFor(history.length, 20, 8),
    meter: reach,
  };
}

export function peakWindowSignal(input: IntelInput, id = 'peak-window'): IntelSignal | null {
  const window = bestFocusWindow(input.sessions);
  if (!window) return null;
  const hour = input.now.getHours();
  const inside = window.startHour <= window.endHour ? hour >= window.startHour && hour < window.endHour : hour >= window.startHour || hour < window.endHour;
  return {
    id,
    kind: 'pattern',
    title: inside ? 'الان در اوج تمرکز روزانه‌ات هستی' : `اوج تمرکزت ساعت ${fa(window.startHour)} تا ${fa(window.endHour)} است`,
    detail: inside ? 'سخت‌ترین کار امروز را همین حالا شروع کن.' : 'سخت‌ترین کار روز را در این بازه بگذار.',
    why: `${fa(window.minutes)} دقیقه تمرکز در این دو ساعت، از ${fa(window.sessions)} جلسه در ${fa(window.days)} روز.`,
    confidence: confidenceFor(window.sessions, 15, 8),
    meter: clamp01(window.minutes / Math.max(1, input.sessions.reduce((sum, s) => sum + focusDurationMinutes(s), 0))),
    action: inside ? { label: 'باز کردن تمرکز', tab: 'focus' } : undefined,
  };
}

/* ---------------------------------------------------------------------------
   Tasks
   --------------------------------------------------------------------------- */

export interface TaskPick { task: Task; score: number; reasons: string[] }

/** Explainable next-task score. Higher wins; ties keep the earlier due date. */
export function rankTasks(tasks: Task[], todayKey: string, now: Date): TaskPick[] {
  const evening = now.getHours() >= 18;
  return openTasks(tasks)
    .map((task) => {
      let score = 0;
      const reasons: string[] = [];
      if (task.dueDate && task.dueDate < todayKey) { score += 4; reasons.push('عقب افتاده'); }
      else if (task.dueDate === todayKey) { score += 3; reasons.push('سررسید امروز'); }
      else if (task.dueDate && diffDays(todayKey, task.dueDate) <= 2) { score += 1.5; reasons.push('سررسید نزدیک'); }
      if (task.priority === 'high') { score += 2.5; reasons.push('اولویت بالا'); }
      else if (task.priority === 'medium') score += 1;
      if (task.quadrant === 'q1') { score += 1; reasons.push('فوری و مهم'); }
      if (task.status === 'in_progress') { score += 1.5; reasons.push('نیمه‌کاره'); }
      if (task.postponeCount >= 2) { score += 1; reasons.push(`${fa(task.postponeCount)} بار عقب افتاده`); }
      if (evening && (task.estimateMin ?? 30) <= 20) { score += 0.75; reasons.push('کوتاه برای عصر'); }
      return { task, score, reasons };
    })
    .sort((a, b) => b.score - a.score || (a.task.dueDate ?? '9999').localeCompare(b.task.dueDate ?? '9999'));
}

function tasksIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const ranked = rankTasks(input.tasks, input.todayKey, input.now);
  if (ranked.length) {
    const top = ranked[0];
    out.push({
      id: 'next-task',
      kind: 'suggestion',
      title: `کار بعدی پیشنهادی: ${quote(top.task.title)}`,
      detail: ranked.length > 1 ? `بعد از آن: ${quote(ranked[1].task.title, 26)}` : 'این تنها کار باز توست.',
      why: top.reasons.length ? `امتیاز ${fa(top.score.toFixed(1))} از سررسید، اولویت و وضعیت: ${top.reasons.join('، ')}.` : 'بالاترین امتیاز میان کارهای باز.',
      confidence: top.reasons.length >= 2 ? 'high' : 'medium',
      meter: clamp01(top.score / 10),
    });
  } else {
    const doneRecent = completionSeries(input.tasks, input.todayKey, 14).reduce((a, b) => a + b, 0);
    out.push(
      doneRecent > 0
        ? {
            id: 'next-task',
            kind: 'pattern',
            title: 'هیچ کار بازی نمانده',
            detail: 'وقت خوبی برای چیدن کارهای فردا، یا یک استراحت واقعی است.',
            why: `${fa(doneRecent)} کار در ۱۴ روز اخیر تکمیل شده و کار بازی باقی نمانده است.`,
            confidence: 'high',
            meter: 1,
          }
        : learning('next-task', 'با اولین کار، لنز اولویت‌ها را می‌سنجد', 'هنوز کار بازی ثبت نشده است.')
    );
  }
  const open = openTasks(input.tasks).length;
  const series = completionSeries(input.tasks, input.todayKey, 14);
  const pace = mean(series);
  if (open > 0 && pace > 0) {
    const days = Math.ceil(open / pace);
    out.push({
      id: 'backlog-eta',
      kind: 'forecast',
      title: `کارهای باز با سرعت فعلی حدود ${fa(days)} روز دیگر تمام می‌شوند`,
      detail: days > 14 ? 'صف بلند است؛ چند کار کم‌اثر را بایگانی یا واگذار کن.' : 'سرعتت برای این صف کافی است.',
      why: `${fa(open)} کار باز ÷ میانگین ${fa(pace.toFixed(1))} کار تکمیل‌شده در روز (۱۴ روز اخیر).`,
      confidence: confidenceFor(series.filter((n) => n > 0).length, 8, 4),
      meter: clamp01(1 - days / 30),
    });
  } else if (open > 0) {
    out.push(learning('backlog-eta', 'برای پیش‌بینی پایان صف، چند کار را تمام کن', 'در ۱۴ روز گذشته کاری تکمیل نشده است.'));
  }
  const stale = openTasks(input.tasks).filter((task) => diffDays(task.updatedAt.slice(0, 10), input.todayKey) >= 14);
  if (stale.length) {
    out.push({
      id: 'stale-tasks',
      kind: 'alert',
      title: `${fa(stale.length)} کار بیش از دو هفته دست نخورده`,
      detail: 'هر کدام را بشکن به یک قدم کوچک، یا بایگانی کن تا ذهنت سبک شود.',
      why: 'آخرین تغییر این کارها ۱۴ روز یا بیشتر پیش بوده است.',
      confidence: 'high',
      meter: clamp01(stale.length / Math.max(1, open)),
    });
  }
  return out;
}

/* ---------------------------------------------------------------------------
   Habits
   --------------------------------------------------------------------------- */

function habitsIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const { todayKey, now } = input;
  const habits = input.habits.filter((habit) => !habit.archived);
  if (!habits.length) return [learning('habits-empty', 'با اولین عادت، لنز شروع به یادگیری می‌کند', 'هنوز عادتی تعریف نشده است.')];
  const done = new Set(input.habitLogs.filter((log) => log.status === 'completed').map((log) => `${log.habitId}|${log.dateKey}`));
  const hour = now.getHours();

  // At risk today: usually logged by now, not logged yet.
  const atRisk: { habit: Habit; usual: number; samples: number }[] = [];
  for (const habit of habits) {
    if (!isHabitScheduledOnDate(habit, todayKey) || done.has(`${habit.id}|${todayKey}`)) continue;
    const hours = input.habitLogs
      .filter((log) => log.habitId === habit.id && log.status === 'completed' && log.dateKey >= addDays(todayKey, -30) && log.dateKey < todayKey)
      .map((log) => hourOf(log.updatedAt))
      .filter((value): value is number => value !== null);
    if (hours.length < 3) continue;
    const usual = Math.round(median(hours));
    if (usual <= hour) atRisk.push({ habit, usual, samples: hours.length });
  }
  if (atRisk.length) {
    const first = atRisk[0];
    out.push({
      id: 'habit-risk',
      kind: 'alert',
      title: `${quote(first.habit.name, 24)} معمولاً تا ساعت ${fa(first.usual)} انجام می‌شد`,
      detail: atRisk.length > 1 ? `${fa(atRisk.length - 1)} عادت دیگر هم از ساعت همیشگی‌شان گذشته‌اند؛ هنوز وقت هست.` : 'هنوز وقت هست؛ زنجیره‌ات را نگه دار.',
      why: `میانهٔ ساعت ثبت در ۳۰ روز اخیر (${fa(first.samples)} ثبت).`,
      confidence: confidenceFor(first.samples, 10, 5),
      meter: clamp01(first.samples / 30),
    });
  }

  // Strongest and weakest weekday over eight weeks.
  const scheduled = new Array<number>(7).fill(0);
  const completed = new Array<number>(7).fill(0);
  for (let offset = 1; offset <= 56; offset += 1) {
    const day = addDays(todayKey, -offset);
    const weekday = getPersianWeekdayIndex(day);
    for (const habit of habits) {
      if (!isHabitScheduledOnDate(habit, day)) continue;
      scheduled[weekday] += 1;
      if (done.has(`${habit.id}|${day}`)) completed[weekday] += 1;
    }
  }
  const ratios = scheduled.map((count, index) => (count >= 3 ? completed[index] / count : -1));
  const valid = ratios.filter((ratio) => ratio >= 0);
  const totalLogged = completed.reduce((a, b) => a + b, 0);
  if (valid.length >= 4 && totalLogged >= 6) {
    const best = ratios.indexOf(Math.max(...valid));
    const worst = ratios.indexOf(Math.min(...valid));
    out.push({
      id: 'habit-weekday',
      kind: 'pattern',
      title: `قوی‌ترین روزت ${PERSIAN_WEEKDAYS_FULL[best]} است (${faPercent(ratios[best])}٪)`,
      detail: best === worst ? 'ریتم هفته‌ات یکنواخت است.' : `${PERSIAN_WEEKDAYS_FULL[worst]} ضعیف‌ترین است (${faPercent(ratios[worst])}٪)؛ برای آن روز یادآور زودتری بگذار.`,
      why: `نسبت انجام به برنامه در هر روز هفته، ۸ هفتهٔ اخیر (${fa(totalLogged)} ثبت).`,
      confidence: confidenceFor(totalLogged, 40, 15),
      meter: clamp01(ratios[best]),
    });
  } else {
    out.push(learning('habit-weekday', 'لنز هنوز الگوی هفتگی عادت‌هایت را نمی‌شناسد', `${fa(totalLogged)} ثبت در ۸ هفتهٔ اخیر؛ از ۶ ثبت در چند روز مختلف هفته الگو ساخته می‌شود.`));
  }

  // This week so far, projected to the full week.
  const weekStart = addDays(todayKey, -getPersianWeekdayIndex(todayKey));
  let due = 0;
  let hit = 0;
  for (let day = weekStart; day <= todayKey; day = addDays(day, 1)) {
    for (const habit of habits) {
      if (!isHabitScheduledOnDate(habit, day)) continue;
      due += 1;
      if (done.has(`${habit.id}|${day}`)) hit += 1;
    }
  }
  if (due >= 3) {
    out.push({
      id: 'habit-week',
      kind: 'forecast',
      title: `این هفته تا امروز ${faPercent(hit / due)}٪ عادت‌ها انجام شده`,
      detail: hit / due >= 0.8 ? 'هفتهٔ درخشانی است؛ همین ریتم را نگه دار.' : `با ${fa(Math.max(0, Math.ceil(due * 0.8) - hit))} ثبت دیگر به ۸۰٪ می‌رسی.`,
      why: `${fa(hit)} انجام از ${fa(due)} مورد برنامه‌ریزی‌شده از شنبه تا امروز.`,
      confidence: confidenceFor(due, 14, 6),
      meter: clamp01(hit / due),
    });
  }
  return out;
}

/* ---------------------------------------------------------------------------
   Projects
   --------------------------------------------------------------------------- */

function projectsIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const active = input.projects.filter((project) => project.status === 'active');
  if (!active.length) return [learning('projects-empty', 'یک پروژهٔ فعال بساز تا لنز سرعتش را بسنجد', 'پروژهٔ فعالی وجود ندارد.')];
  const since = addDays(input.todayKey, -28);
  const rows = active.map((project) => {
    const stages = input.stages.filter((stage) => stage.projectId === project.id);
    const tasks = liveTasks(input.tasks).filter((task) => task.projectId === project.id);
    const units = stages.length ? stages : tasks;
    const doneUnits = stages.length ? stages.filter((stage) => stage.done).length : tasks.filter((task) => task.status === 'completed').length;
    const recent = stages.length
      ? stages.filter((stage) => stage.done && stage.completedAt && stage.completedAt.slice(0, 10) >= since).length
      : tasks.filter((task) => task.status === 'completed' && task.completedDate && task.completedDate >= since).length;
    const lastMove = [...stages.map((stage) => stage.completedAt?.slice(0, 10) ?? ''), ...tasks.map((task) => task.completedDate ?? '')]
      .filter(Boolean)
      .sort()
      .pop();
    const remaining = units.length - doneUnits;
    const perWeek = recent / 4;
    const etaDays = perWeek > 0 ? Math.ceil((remaining / perWeek) * 7) : null;
    return { project, total: units.length, doneUnits, remaining, perWeek, etaDays, lastMove };
  });

  const dated = rows.filter((row) => row.project.dueDate && row.remaining > 0).sort((a, b) => (a.project.dueDate ?? '').localeCompare(b.project.dueDate ?? ''));
  const focus = dated[0] ?? rows.filter((row) => row.remaining > 0).sort((a, b) => a.doneUnits / Math.max(1, a.total) - b.doneUnits / Math.max(1, b.total))[0];
  if (focus) {
    const share = focus.total ? focus.doneUnits / focus.total : 0;
    if (focus.etaDays !== null) {
      const eta = addDays(input.todayKey, focus.etaDays);
      const late = focus.project.dueDate ? diffDays(focus.project.dueDate, eta) : 0;
      out.push({
        id: 'project-eta',
        kind: late > 0 ? 'alert' : 'forecast',
        title: late > 0 ? `${quote(focus.project.title, 24)} با این سرعت حدود ${fa(late)} روز دیر می‌رسد` : `${quote(focus.project.title, 24)} حدود ${fa(focus.etaDays)} روز دیگر تمام می‌شود`,
        detail: late > 0 ? `برای رسیدن به موعد، هفته‌ای ${fa(Math.ceil((focus.remaining / Math.max(1, diffDays(input.todayKey, focus.project.dueDate ?? eta))) * 7))} قدم لازم است.` : 'طبق برنامه پیش می‌رود.',
        why: `${fa(focus.remaining)} قدم باقی‌مانده با سرعت ${fa(focus.perWeek.toFixed(1))} قدم در هفته (۴ هفتهٔ اخیر).`,
        confidence: confidenceFor(Math.round(focus.perWeek * 4), 8, 3),
        meter: clamp01(share),
        action: { label: 'باز کردن پروژه‌ها', tab: 'projects' },
      });
    } else {
      out.push({
        id: 'project-eta',
        kind: 'suggestion',
        title: `امروز یک قدم برای ${quote(focus.project.title, 24)} بردار`,
        detail: `${fa(focus.remaining)} قدم باقی مانده و در ۴ هفتهٔ اخیر پیشرفتی ثبت نشده است.`,
        why: 'بدون پیشرفت اخیر، سرعت و تاریخ پایان قابل پیش‌بینی نیست.',
        confidence: 'medium',
        meter: clamp01(share),
      });
    }
  }
  // Next concrete step: the first open stage (by order) of the project that needs it most.
  if (focus) {
    const nextStage = input.stages
      .filter((stage) => stage.projectId === focus.project.id && !stage.done)
      .sort((a, b) => a.order - b.order)[0];
    const idle = focus.lastMove ? diffDays(focus.lastMove, input.todayKey) : null;
    if (nextStage) {
      out.push({
        id: 'project-next-step',
        kind: 'suggestion',
        title: `قدم بعدی: ${quote(nextStage.title, 26)}`,
        detail: `در پروژهٔ ${quote(focus.project.title, 24)}${nextStage.dueDate ? `؛ موعد این مرحله ${fa(Math.max(0, diffDays(input.todayKey, nextStage.dueDate)))} روز دیگر است` : ''}.`,
        why: idle === null ? 'نخستین مرحلهٔ باز، به ترتیب مراحل پروژه؛ هنوز پیشرفتی ثبت نشده است.' : `نخستین مرحلهٔ باز به ترتیب مراحل؛ آخرین پیشرفت این پروژه ${fa(idle)} روز پیش بوده است.`,
        confidence: 'high',
        meter: clamp01(focus.total ? focus.doneUnits / focus.total : 0),
      });
    }
  }
  const velocity = rows.reduce((sum, row) => sum + row.perWeek, 0);
  out.push({
    id: 'project-velocity',
    kind: 'pattern',
    title: `سرعت کل پروژه‌ها: ${fa(velocity.toFixed(1))} قدم در هفته`,
    detail: velocity >= 3 ? 'شتاب خوبی داری.' : 'یک بازهٔ ثابت هفتگی برای پروژه‌ها کنار بگذار.',
    why: `مجموع مراحل و کارهای تکمیل‌شده در ۴ هفتهٔ اخیر، در ${fa(active.length)} پروژهٔ فعال.`,
    confidence: confidenceFor(Math.round(velocity * 4), 12, 4),
    meter: clamp01(velocity / 7),
  });
  return out;
}

/* ---------------------------------------------------------------------------
   Focus
   --------------------------------------------------------------------------- */

function focusIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const since = addDays(input.todayKey, -30);
  const natural = input.sessions.filter((session) => session.completedNaturally && session.dateKey >= since).map(focusDurationMinutes).filter((m) => m >= 5);
  if (natural.length >= 5) {
    const ideal = Math.min(90, Math.max(15, Math.round(median(natural) / 5) * 5));
    out.push({
      id: 'ideal-length',
      kind: 'suggestion',
      title: `طول ایده‌آل جلسه برای تو حدود ${fa(ideal)} دقیقه است`,
      detail: 'جلسه‌هایی به این طول را بیشتر از بقیه تا آخر رفته‌ای؛ زمان‌سنج را روی همین بگذار.',
      why: `میانهٔ ${fa(natural.length)} جلسهٔ کامل‌شده در ۳۰ روز اخیر.`,
      confidence: confidenceFor(natural.length, 15, 8),
      meter: clamp01(ideal / 90),
    });
  } else {
    out.push(learning('ideal-length', 'لنز در حال یافتن طول ایده‌آل جلسه‌های توست', `${fa(natural.length)} جلسهٔ کامل در ۳۰ روز اخیر؛ از ۵ جلسه پیشنهاد فعال می‌شود.`));
  }
  const peak = peakWindowSignal(input, 'focus-peak');
  if (peak) out.push({ ...peak, action: undefined });
  const weekStart = addDays(input.todayKey, -getPersianWeekdayIndex(input.todayKey));
  const elapsed = diffDays(weekStart, input.todayKey) + 1;
  const weekMinutes = input.sessions.filter((session) => session.dateKey >= weekStart && session.dateKey <= input.todayKey).reduce((sum, s) => sum + focusDurationMinutes(s), 0);
  const goal = Math.max(1, (input.settings.dailyFocusGoalMinutes || 60) * 7);
  const daily = mean(focusSeries(input.sessions, input.todayKey, 14));
  const projected = Math.round(weekMinutes + daily * (7 - elapsed));
  out.push({
    id: 'focus-week',
    kind: 'forecast',
    title: `پیش‌بینی این هفته: ${fa(projected)} از ${fa(goal)} دقیقه تمرکز`,
    detail: projected >= goal ? 'با همین ریتم، هدف هفته پر می‌شود.' : `روزی ${fa(Math.ceil((goal - weekMinutes) / Math.max(1, 7 - elapsed + 1)))} دقیقه تا پایان هفته کافی است.`,
    why: `${fa(Math.round(weekMinutes))} دقیقه از شنبه تا امروز + میانگین روزانهٔ ۱۴ روز اخیر (${fa(Math.round(daily))} دقیقه) برای روزهای باقی‌مانده.`,
    confidence: confidenceFor(input.sessions.filter((s) => s.dateKey >= addDays(input.todayKey, -14)).length, 12, 5),
    meter: clamp01(projected / goal),
  });
  return out;
}

/* ---------------------------------------------------------------------------
   Analytics
   --------------------------------------------------------------------------- */

function analyticsIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const focus28 = focusSeries(input.sessions, input.todayKey, 28);
  const active = focus28.filter((m) => m > 0).length;
  if (active >= 5) {
    const perWeek = slope(focus28) * 7;
    const base = Math.max(1, mean(focus28) * 7);
    const change = perWeek / base;
    out.push({
      id: 'focus-trend',
      kind: 'pattern',
      title: Math.abs(change) < 0.05 ? 'روند تمرکزت در ۴ هفتهٔ اخیر پایدار است' : `روند تمرکز: هفته‌ای ${faPercent(Math.abs(change))}٪ ${change > 0 ? 'رو به بالا' : 'رو به پایین'}`,
      detail: change < -0.05 ? 'افت تدریجی است، نه ناگهانی؛ یک جلسهٔ کوتاه ثابت روزانه برش می‌گرداند.' : 'ادامه بده؛ پیوستگی از شدت مهم‌تر است.',
      why: `شیب خط برازش‌شده بر دقیقه‌های تمرکز روزانهٔ ۲۸ روز اخیر (${fa(active)} روز فعال).`,
      confidence: confidenceFor(active, 18, 9),
      meter: clamp01(0.5 + change),
    });
  } else {
    out.push(learning('focus-trend', 'برای دیدن روند، به چند روز فعال دیگر نیاز است', `${fa(active)} روز با تمرکز در ۲۸ روز اخیر؛ از ۵ روز روند محاسبه می‌شود.`));
  }
  const tasks28 = completionSeries(input.tasks, input.todayKey, 28);
  const lastWeek = tasks28.slice(21).reduce((a, b) => a + b, 0);
  const weeks = [0, 7, 14].map((start) => tasks28.slice(start, start + 7).reduce((a, b) => a + b, 0));
  const sd = stdev(weeks);
  const baseline = mean(weeks);
  if (baseline > 0) {
    const z = sd > 0 ? (lastWeek - baseline) / sd : 0;
    const unusual = Math.abs(z) >= 1.5 && Math.abs(lastWeek - baseline) >= 3;
    out.push({
      id: 'task-anomaly',
      kind: unusual ? 'alert' : 'pattern',
      title: unusual ? `هفتهٔ گذشته ${lastWeek > baseline ? 'به‌طور غیرعادی پربار' : 'به‌طور غیرعادی کم‌کار'} بود: ${fa(lastWeek)} کار` : `هفتهٔ گذشته در محدودهٔ عادی‌ات بود: ${fa(lastWeek)} کار`,
      detail: unusual && lastWeek < baseline ? 'اگر دلیلش خستگی است، یک روز سبک برنامه‌ریزی کن.' : 'میانگین سه هفتهٔ قبل از آن را مبنا گرفته‌ایم.',
      why: `میانگین ${fa(baseline.toFixed(1))} و انحراف معیار ${fa(sd.toFixed(1))} کار در سه هفتهٔ پیش از آن (z = ${fa(z.toFixed(1))}).`,
      confidence: 'medium',
      meter: clamp01(lastWeek / Math.max(1, baseline * 2)),
    });
  }
  const byWeekday = new Array<number>(7).fill(0);
  tasks28.forEach((count, offset) => {
    byWeekday[getPersianWeekdayIndex(addDays(input.todayKey, offset - 28))] += count;
  });
  const total = byWeekday.reduce((a, b) => a + b, 0);
  if (total >= 6) {
    const best = byWeekday.indexOf(Math.max(...byWeekday));
    out.push({
      id: 'best-weekday',
      kind: 'pattern',
      title: `پربارترین روز هفته‌ات ${PERSIAN_WEEKDAYS_FULL[best]} است`,
      detail: 'کارهای سنگین هفته را برای این روز نگه دار.',
      why: `${fa(byWeekday[best])} از ${fa(total)} کار تکمیل‌شدهٔ ۴ هفتهٔ اخیر در این روز بوده است.`,
      confidence: confidenceFor(total, 30, 12),
      meter: clamp01(byWeekday[best] / total),
    });
  }
  return out;
}

/* ---------------------------------------------------------------------------
   Calendar & planner
   --------------------------------------------------------------------------- */

interface Block { start: number; end: number; title: string }

function timedBlocks(tasks: Task[], dayKey: string): Block[] {
  return openTasks(tasks)
    .filter((task) => task.dueDate === dayKey)
    .map((task) => {
      const start = parseClock(task.plannedStartTime) ?? parseClock(task.dueTime);
      if (start === null) return null;
      return { start, end: Math.min(24 * 60, start + Math.max(10, task.estimateMin ?? 30)), title: task.title };
    })
    .filter((block): block is Block => block !== null)
    .sort((a, b) => a.start - b.start);
}

export function largestFreeWindow(blocks: Block[], from: number, until = 22 * 60): { start: number; end: number } | null {
  let cursor = Math.max(from, 8 * 60);
  let best: { start: number; end: number } | null = null;
  for (const block of [...blocks, { start: until, end: until, title: '' }]) {
    const start = Math.min(block.start, until);
    if (start - cursor > (best ? best.end - best.start : 0)) best = { start: cursor, end: start };
    cursor = Math.max(cursor, block.end);
    if (cursor >= until) break;
  }
  return best && best.end - best.start >= 20 ? best : null;
}

function calendarIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const blocks = timedBlocks(input.tasks, input.todayKey);
  const free = largestFreeWindow(blocks, minutesOfDay(input.now));
  if (free) {
    out.push({
      id: 'free-window',
      kind: 'suggestion',
      title: `بزرگ‌ترین فضای آزاد امروز: ${faClock(free.start)} تا ${faClock(free.end)}`,
      detail: `${fa(Math.round((free.end - free.start) / 5) * 5)} دقیقه بدون برنامه؛ برای کار عمیق یا استراحت واقعی رزروش کن.`,
      why: `بر پایهٔ ${fa(blocks.length)} کار زمان‌دار امروز و برآورد مدت هر کدام (پیش‌فرض ۳۰ دقیقه).`,
      confidence: blocks.length ? 'high' : 'medium',
      meter: clamp01((free.end - free.start) / 240),
    });
  }
  const overlaps: string[] = [];
  for (let index = 1; index < blocks.length; index += 1) {
    if (blocks[index].start < blocks[index - 1].end) overlaps.push(`${quote(blocks[index - 1].title, 18)} و ${quote(blocks[index].title, 18)}`);
  }
  if (overlaps.length) {
    out.push({
      id: 'overlap',
      kind: 'alert',
      title: `${fa(overlaps.length)} هم‌پوشانی در برنامهٔ امروز`,
      detail: `${overlaps[0]} هم‌زمان افتاده‌اند؛ یکی را جابه‌جا کن.`,
      why: 'زمان شروع به‌علاوهٔ مدت برآوردی کارهای امروز.',
      confidence: 'high',
      meter: 1,
    });
  }
  const goal = Math.max(1, input.settings.dailyTaskGoal || 1);
  const ahead = Array.from({ length: 7 }, (_, offset) => {
    const day = addDays(input.todayKey, offset + 1);
    return { day, count: openTasks(input.tasks).filter((task) => task.dueDate === day).length };
  });
  const busiest = ahead.reduce((a, b) => (b.count > a.count ? b : a), ahead[0]);
  if (busiest && busiest.count > 0) {
    out.push({
      id: 'busiest-day',
      kind: busiest.count > goal ? 'alert' : 'forecast',
      title: `شلوغ‌ترین روز هفتهٔ پیش رو: ${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(busiest.day)]} با ${fa(busiest.count)} کار`,
      detail: busiest.count > goal ? `بیشتر از هدف روزانه‌ات (${fa(goal)})؛ چند کار را به روزهای خلوت‌تر ببر.` : 'در حد ظرفیت روزانهٔ توست.',
      why: 'شمار کارهای باز با سررسید در هر یک از ۷ روز آینده.',
      confidence: 'high',
      meter: clamp01(busiest.count / (goal * 1.5)),
    });
  }
  return out;
}

function plannerIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const today = openTasks(input.tasks).filter((task) => task.dueDate === input.todayKey);
  const planned = today.reduce((sum, task) => sum + Math.max(5, task.estimateMin ?? 30), 0);
  const history = focusSeries(input.sessions, input.todayKey, 14).filter((m) => m > 0);
  const capacity = history.length >= 3 ? Math.max(30, Math.round(median(history))) : Math.max(30, input.settings.dailyFocusGoalMinutes || 120);
  if (today.length) {
    const ratio = planned / capacity;
    out.push({
      id: 'capacity',
      kind: ratio > 1.2 ? 'alert' : 'forecast',
      title: `امروز ${fa(planned)} دقیقه کار برنامه داری؛ ظرفیت واقعی‌ات حدود ${fa(capacity)} دقیقه است`,
      detail: ratio > 1.2 ? `حدود ${fa(Math.round(planned - capacity))} دقیقه بیش از ظرفیت؛ یک یا دو کار را جابه‌جا کن.` : 'برنامهٔ امروز در اندازهٔ توست.',
      why: history.length >= 3 ? `ظرفیت = میانهٔ دقیقه‌های تمرکز در ${fa(history.length)} روز فعال اخیر.` : 'هنوز سابقهٔ کافی نیست؛ هدف تمرکز روزانه مبنا قرار گرفت.',
      confidence: history.length >= 7 ? 'high' : history.length >= 3 ? 'medium' : 'low',
      meter: clamp01(ratio / 1.5),
    });
    if (ratio > 1.2) {
      const movable = [...today]
        .filter((task) => !task.dueTime && task.priority !== 'high')
        .sort((a, b) => (b.estimateMin ?? 30) - (a.estimateMin ?? 30))[0];
      if (movable) {
        out.push({
          id: 'move-task',
          kind: 'suggestion',
          title: `پیشنهاد: ${quote(movable.title)} را به فردا ببر`,
          detail: `${fa(movable.estimateMin ?? 30)} دقیقه آزاد می‌شود و هیچ ساعت ثابتی به هم نمی‌خورد.`,
          why: 'طولانی‌ترین کار امروز که نه اولویت بالا دارد و نه ساعت مشخص.',
          confidence: 'medium',
          meter: clamp01((movable.estimateMin ?? 30) / Math.max(1, planned)),
        });
      }
    }
  } else {
    out.push({
      id: 'capacity',
      kind: 'suggestion',
      title: `ظرفیت امروزت حدود ${fa(capacity)} دقیقه است؛ هنوز کاری برایش نچیده‌ای`,
      detail: 'دو یا سه کار مهم را برای امروز برنامه‌ریزی کن.',
      why: history.length >= 3 ? `میانهٔ دقیقه‌های تمرکز در ${fa(history.length)} روز فعال اخیر.` : 'هدف تمرکز روزانه.',
      confidence: history.length >= 3 ? 'medium' : 'low',
      meter: 0,
    });
  }
  const dueBefore = liveTasks(input.tasks).filter((task) => task.dueDate && task.dueDate >= addDays(input.todayKey, -14) && task.dueDate < input.todayKey);
  if (dueBefore.length >= 5) {
    const onTime = dueBefore.filter((task) => task.status === 'completed' && task.completedDate && task.completedDate <= (task.dueDate ?? '')).length;
    out.push({
      id: 'plan-accuracy',
      kind: 'pattern',
      title: `${faPercent(onTime / dueBefore.length)}٪ برنامه‌هایت سر موعد انجام می‌شوند`,
      detail: onTime / dueBefore.length < 0.6 ? 'برآوردها خوش‌بینانه‌اند؛ روزهایت را ۲۰٪ سبک‌تر بچین.' : 'برنامه‌ریزی‌ات واقع‌بینانه است.',
      why: `${fa(onTime)} از ${fa(dueBefore.length)} کار با سررسید در ۱۴ روز اخیر، تا روز سررسید تکمیل شده‌اند.`,
      confidence: confidenceFor(dueBefore.length, 20, 8),
      meter: clamp01(onTime / dueBefore.length),
    });
  }
  return out;
}

/* ---------------------------------------------------------------------------
   Knowledge
   --------------------------------------------------------------------------- */

function knowledgeIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const notes = input.notes;
  if (notes.length < 2) return [learning('knowledge-empty', 'با چند یادداشت، لنز پیوندها را پیدا می‌کند', `${fa(notes.length)} یادداشت در خزانه.`)];
  const tagCount = new Map<string, number>();
  for (const note of notes) for (const tag of new Set(note.tags)) tagCount.set(tag, (tagCount.get(tag) ?? 0) + 1);
  const connected = notes.filter((note) => note.tags.some((tag) => (tagCount.get(tag) ?? 0) > 1));
  const forgotten = [...(connected.length ? connected : notes)].sort((a, b) => a.updatedAt.localeCompare(b.updatedAt))[0];
  const age = diffDays(forgotten.updatedAt.slice(0, 10), input.todayKey);
  if (age >= 7) {
    out.push({
      id: 'rediscover',
      kind: 'suggestion',
      title: `بازکشف: ${quote(forgotten.title || 'بی‌عنوان', 28)}`,
      detail: `${fa(age)} روز است سراغش نرفته‌ای و به یادداشت‌های دیگرت پیوند دارد؛ یک بار مرورش کن.`,
      why: 'قدیمی‌ترین یادداشتی که برچسب مشترک با یادداشت‌های دیگر دارد (مرور فاصله‌دار).',
      confidence: 'medium',
      meter: clamp01(age / 60),
    });
  }
  const pairs = new Map<string, number>();
  for (const note of notes) {
    const tags = [...new Set(note.tags)].sort();
    for (let i = 0; i < tags.length; i += 1) for (let j = i + 1; j < tags.length; j += 1) {
      const key = `${tags[i]}|${tags[j]}`;
      pairs.set(key, (pairs.get(key) ?? 0) + 1);
    }
  }
  const strongest = [...pairs.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))[0];
  if (strongest && strongest[1] >= 2) {
    const [a, b] = strongest[0].split('|');
    out.push({
      id: 'tag-bond',
      kind: 'pattern',
      title: `«${a}» و «${b}» در ${fa(strongest[1])} یادداشت کنار هم آمده‌اند`,
      detail: 'این دو موضوع در ذهنت به هم گره خورده‌اند؛ یک یادداشت جمع‌بندی برایشان بنویس.',
      why: 'شمارش هم‌آیی برچسب‌ها در همهٔ یادداشت‌ها.',
      confidence: confidenceFor(strongest[1], 5, 3),
      meter: clamp01(strongest[1] / notes.length),
    });
  }
  const untagged = notes.filter((note) => note.tags.length === 0).length;
  if (untagged) {
    out.push({
      id: 'untagged',
      kind: 'suggestion',
      title: `${fa(untagged)} یادداشت بدون برچسب`,
      detail: 'با یک برچسب، در نقشهٔ ستاره‌ای به بقیه وصل می‌شوند و در جست‌وجو پیدا می‌شوند.',
      why: 'یادداشت‌هایی که هیچ برچسبی ندارند.',
      confidence: 'high',
      meter: clamp01(untagged / notes.length),
    });
  }
  return out;
}

/* ---------------------------------------------------------------------------
   Motivation, assistant, settings, dashboard
   --------------------------------------------------------------------------- */

function motivationIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  const favorites = (input.settings.motivationFavorites ?? []).filter((id) => MOTIVATION_LINES.some((line) => line.id === id));
  const counts = MOTIVATION_CATEGORIES.map((category) => ({
    category,
    count: favorites.filter((id) => MOTIVATION_LINES.find((line) => line.id === id)?.category === category.id).length,
    total: MOTIVATION_LINES.filter((line) => line.category === category.id).length,
  }));
  const least = [...counts].sort((a, b) => a.count / Math.max(1, a.total) - b.count / Math.max(1, b.total))[0];
  if (favorites.length >= 2) {
    const most = [...counts].sort((a, b) => b.count - a.count)[0];
    out.push({
      id: 'interest-map',
      kind: 'pattern',
      title: `بیشترین علاقه‌ات به «${most.category.label}» است (${fa(most.count)} از ${fa(favorites.length)})`,
      detail: `برای نگاه متوازن، چند درس از «${least.category.label}» هم بخوان.`,
      why: 'پراکندگی درس‌های ذخیره‌شده در چهار دسته.',
      confidence: confidenceFor(favorites.length, 8, 4),
      meter: clamp01(most.count / favorites.length),
    });
  } else {
    out.push({
      id: 'interest-map',
      kind: 'suggestion',
      title: `از دستهٔ «${least.category.label}» شروع کن`,
      detail: 'درس‌هایی را که به دلت نشست با قلب ذخیره کن تا لنز سلیقه‌ات را بشناسد.',
      why: `${fa(favorites.length)} درس ذخیره‌شده؛ از ۲ درس به بعد نقشهٔ علاقه ساخته می‌شود.`,
      confidence: 'low',
    });
  }
  const weekStart = addDays(input.todayKey, -6);
  const doneWeek = liveTasks(input.tasks).filter((task) => task.status === 'completed' && task.completedDate && task.completedDate >= weekStart).length;
  const focusWeek = Math.round(input.sessions.filter((s) => s.dateKey >= weekStart).reduce((sum, s) => sum + focusDurationMinutes(s), 0));
  out.push({
    id: 'theory-to-action',
    kind: doneWeek + focusWeek > 0 ? 'pattern' : 'suggestion',
    title: doneWeek + focusWeek > 0 ? `از فکر تا کنش: این هفته ${fa(doneWeek)} کار و ${fa(focusWeek)} دقیقه تمرکز` : 'تمرین میدانی امروز را به یک قدم عملی تبدیل کن',
    detail: 'هر درس یک «تمرین میدانی» دارد؛ آن را به وظیفهٔ امروزت تبدیل کن تا بینش به عمل برسد.',
    why: 'کارهای تکمیل‌شده و جلسه‌های تمرکز ۷ روز اخیر روی همین دستگاه.',
    confidence: 'high',
    meter: clamp01((doneWeek + focusWeek / 25) / 20),
  });
  return out;
}

function assistantIntel(input: IntelInput): IntelSignal[] {
  const hour = input.now.getHours();
  const moment: IntelSignal =
    hour >= 5 && hour < 11
      ? { id: 'moment', kind: 'suggestion', title: 'صبح است؛ بهترین وقت برای چیدن نقشهٔ روز', detail: 'از دستیار بخواه برنامهٔ امروز را با ظرفیت واقعی‌ات بچیند.', why: `ساعت ${fa(hour)}؛ پیشنهاد بر پایهٔ زمان روز.`, confidence: 'medium', action: { label: 'باز کردن برنامه‌ریز', tab: 'planner' } }
      : hour >= 11 && hour < 18
        ? { id: 'moment', kind: 'suggestion', title: 'میانهٔ روز؛ یک جلسهٔ تمرکز کوتاه ورق را برمی‌گرداند', detail: 'یک جلسهٔ ۲۵ دقیقه‌ای برای کار بعدی پیشنهادی شروع کن.', why: `ساعت ${fa(hour)}؛ پیشنهاد بر پایهٔ زمان روز.`, confidence: 'medium', action: { label: 'باز کردن تمرکز', tab: 'focus' } }
        : { id: 'moment', kind: 'suggestion', title: 'وقت مرور روز است', detail: 'ببین چه چیزی جلو رفت و فردا با کدام کار شروع می‌شود.', why: `ساعت ${fa(hour)}؛ پیشنهاد بر پایهٔ زمان روز.`, confidence: 'medium', action: { label: 'باز کردن تحلیل', tab: 'analytics' } };
  const digest = [overdueSignal(input), habitsIntel(input).find((s) => s.id === 'habit-risk'), peakWindowSignal(input)].filter((s): s is IntelSignal => !!s);
  return [moment, ...digest.map((signal) => ({ ...signal, id: `digest-${signal.id}` }))];
}

/** What the battery governor will do next (the Settings status line says what it does now). */
export function motionSignal(motion: EffectiveMotion): IntelSignal {
  const raw = batteryPercent(motion.battery);
  const percent = raw === null ? null : fa(raw);
  const base = { id: 'motion-governor', why: 'حالت خودکار: بالای ۳۰٪ شارژ یا هنگام شارژ، بالاترین سطح؛ از ۳۰٪ به پایین، سبک.', meter: motion.battery.level ?? undefined };
  switch (motion.reason) {
    case 'battery-low':
      return { ...base, kind: 'alert', confidence: 'high', title: 'افکت‌ها برای حفظ شارژ سبک شده‌اند', detail: `با شارژ بالای ۳۰٪ یا وصل‌کردن شارژر، خودکار به اوج برمی‌گردند (اکنون ${percent}٪).` };
    case 'battery-ok':
      return { ...base, kind: 'forecast', confidence: 'high', title: 'افکت‌ها در اوج‌اند', detail: `شارژ ${percent}٪؛ اگر به ۳۰٪ برسد، افکت‌ها بی‌آنکه کاری کنی سبک می‌شوند.` };
    case 'charging':
      return { ...base, kind: 'pattern', confidence: 'high', title: 'شارژر وصل است؛ افکت‌ها در اوج می‌مانند', detail: 'تا وقتی گوشی شارژ می‌شود، سطح افکت‌ها پایین نمی‌آید.' };
    case 'manual':
      return { ...base, kind: 'pattern', confidence: 'high', title: 'سطح افکت‌ها دستی تنظیم شده', detail: 'برای هماهنگی خودکار با باتری، در استودیوی ظاهر گزینهٔ «خودکار» را انتخاب کن.', why: 'سطح حرکت در استودیوی ظاهر به‌صورت دستی انتخاب شده است.' };
    default:
      return { ...base, kind: 'pattern', confidence: 'medium', title: 'وضعیت باتری در دسترس نیست', detail: 'بالاترین سطح فعال ماند؛ اگر لازم شد، در استودیوی ظاهر سطح سبک‌تری انتخاب کن.', why: 'این مرورگر یا دستگاه سطح باتری را به برنامه گزارش نمی‌کند.' };
  }
}

function settingsIntel(input: IntelInput): IntelSignal[] {
  const out: IntelSignal[] = [];
  if (input.motion) out.push(motionSignal(input.motion));
  const reminders = openTasks(input.tasks).filter((task) => task.reminderEnabled).length;
  if (reminders && !input.settings.notificationsEnabled) {
    out.push({
      id: 'silent-reminders',
      kind: 'alert',
      title: `${fa(reminders)} یادآوری فعال داری ولی اعلان‌ها خاموش‌اند`,
      detail: 'این یادآوری‌ها هیچ‌وقت به تو نمی‌رسند؛ اعلان‌ها را روشن کن یا یادآوری‌ها را بردار.',
      why: 'کارهای باز با یادآوری فعال، در حالی که اعلان‌ها در تنظیمات خاموش است.',
      confidence: 'high',
      meter: 1,
    });
  }
  const records = input.tasks.length + input.habits.length + input.habitLogs.length + input.sessions.length + input.projects.length + input.stages.length + input.notes.length;
  out.push({
    id: 'local-data',
    kind: 'pattern',
    title: `${fa(records)} رکورد فقط روی همین دستگاه`,
    detail: input.settings.hasSampleData && input.settings.sampleVisible !== false ? 'دادهٔ نمونه هنوز فعال است؛ پس از شروع استفادهٔ واقعی، آن را پنهان کن تا تحلیل‌ها دقیق شوند.' : 'هیچ داده‌ای از دستگاه خارج نمی‌شود؛ برای امنیت، هر چند وقت یک پشتیبان رمزدار بگیر.',
    why: 'شمارش ردیف‌های پایگاه دادهٔ محلی (وظایف، عادت‌ها، جلسه‌ها، پروژه‌ها، یادداشت‌ها).',
    confidence: 'high',
  });
  return out;
}

function nextTaskSignal(input: IntelInput): IntelSignal | null {
  const top = rankTasks(input.tasks, input.todayKey, input.now)[0];
  if (!top) return null;
  return {
    id: 'next-task',
    kind: 'suggestion',
    title: `کار بعدی پیشنهادی: ${quote(top.task.title)}`,
    detail: 'با یک قدم روشن شروع کن؛ بقیهٔ روز سبک‌تر می‌شود.',
    why: top.reasons.length ? `امتیاز ${fa(top.score.toFixed(1))} از سررسید، اولویت و وضعیت: ${top.reasons.join('، ')}.` : 'بالاترین امتیاز میان کارهای باز.',
    confidence: top.reasons.length >= 2 ? 'high' : 'medium',
    meter: clamp01(top.score / 10),
    action: { label: 'باز کردن وظایف', tab: 'tasks' },
  };
}

/** Home: the day's forecast, the one task to start with, and the habit that is slipping (or the focus peak). */
function dashboardIntel(input: IntelInput): IntelSignal[] {
  const habitRisk = habitsIntel(input).find((signal) => signal.id === 'habit-risk') ?? null;
  return [dayForecast(input), nextTaskSignal(input), habitRisk ?? peakWindowSignal(input)].filter((s): s is IntelSignal => !!s);
}

const ENGINES: Record<NavTab, (input: IntelInput) => IntelSignal[]> = {
  dashboard: dashboardIntel,
  planner: plannerIntel,
  assistant: assistantIntel,
  tasks: tasksIntel,
  habits: habitsIntel,
  focus: focusIntel,
  motivation: motivationIntel,
  projects: projectsIntel,
  calendar: calendarIntel,
  analytics: analyticsIntel,
  settings: settingsIntel,
  knowledge: knowledgeIntel,
};

const KIND_ORDER: Record<IntelKind, number> = { alert: 0, suggestion: 1, forecast: 2, pattern: 3, learning: 4 };

/**
 * The room's signals, most actionable first (alerts, then suggestions,
 * forecasts, patterns; "still learning" notes last), capped at INTEL_LIMIT.
 */
export function sectionIntel(section: NavTab, input: IntelInput): IntelSignal[] {
  const engine = ENGINES[section] ?? dashboardIntel;
  let signals: IntelSignal[];
  try {
    signals = engine(input);
  } catch {
    signals = [];
  }
  return signals
    .map((signal, index) => ({ signal, index }))
    .sort((a, b) => KIND_ORDER[a.signal.kind] - KIND_ORDER[b.signal.kind] || a.index - b.index)
    .slice(0, INTEL_LIMIT)
    .map(({ signal }) => signal);
}

