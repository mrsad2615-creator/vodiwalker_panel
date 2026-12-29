import { useId, useMemo, useState, type FormEvent, type ReactNode, type RefObject } from 'react';
import type { FocusSession, Goal, Habit, HabitLog, JournalMomentKind, Project, ProjectStage, Task } from '@/types/domain';
import {
  ArrowUpLeft, CalendarCheck, Check, ChevronDown, ChevronUp, Clock, CornerDownLeft, Feather, Flame, ListChecks,
  MoonStars, NotePencil, Plus, Sparkles, SunHorizon, Target, Timer,
} from '@/components/ui/icons';
import type { PhosphorIcon } from '@/components/ui/icons';
import { addDays, dateKeyToJalaali, getJalaaliMonthName, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_FULL } from '@/lib/date';
import { fa } from '@/lib/persianDigits';
import { parseCapture, type CaptureHabitRef, type CaptureResult } from '@/lib/quickCapture';
import type { NextStep } from '@/lib/nextStep';
import { taskClock } from '@/lib/nextStep';
import type { Briefing } from '@/lib/briefing';
import { computeGoalProgress } from '@/lib/goals';
import { isHabitScheduledOnDate } from '@/lib/analytics';
import {
  HERO_VIEWS, HOME_BLOCKS, moveBlock, normalizeHomeBoard, toggleBlock,
  type HeroView, type HomeBlockId, type HomeBoardPrefs,
} from '@/lib/homeLayout';
import { ModalSheet } from '@/components/ui/ModalSheet';

/**
 * «فرمانگاه امروز» — the parts of Home's command center (R32, R33).
 *
 * Each block has its own body because each answers a different question:
 * the capture box takes a sentence, the next-step card argues for one action,
 * the timeline lays the day on a clock, the briefing opens or closes the day,
 * the goals sit in rings. All numbers are the user's own rows, in Persian digits.
 *
 * R33: every block wears one shell (HomeBlock): the same lit slab, the same
 * head grammar, and a glyph in the block's domain colour — the hue of its orbit
 * in the stage above, so «tasks», «habits» and «focus» read the same everywhere.
 */

/* ── The one block shell ─────────────────────────────────────────────────── */

/** A block's domain: the three orbit hues, the accent («calm») or the danger tone. */
export type BlockTone = 'tasks' | 'habits' | 'focus' | 'calm' | 'alert';

export function BlockHead({ eyebrow, title, action, id, icon: Icon }: {
  eyebrow: ReactNode;
  title: ReactNode;
  action?: ReactNode;
  id?: string;
  icon?: PhosphorIcon;
}) {
  return (
    <header className="hc-head">
      {Icon && <span className="hc-glyph" aria-hidden="true"><Icon size={20} weight="duotone" /></span>}
      <div className="hc-head__text">
        <span className="hc-eyebrow">{eyebrow}</span>
        <h2 id={id} className="hc-title">{title}</h2>
      </div>
      {action && <div className="hc-head__action">{action}</div>}
    </header>
  );
}

/**
 * HomeBlock is the only card shell on Home: a region named by its title, a
 * domain tone, a glyph, and a free body. Purpose-built bodies go inside it.
 */
export function HomeBlock({ tone = 'calm', icon, eyebrow, title, aside, className = '', testId, phase, children }: {
  tone?: BlockTone;
  icon?: PhosphorIcon;
  eyebrow: ReactNode;
  title: ReactNode;
  aside?: ReactNode;
  className?: string;
  testId?: string;
  /** The briefing's time of day (its light). */
  phase?: string;
  children?: ReactNode;
}) {
  const titleId = useId();
  return (
    <section className={`hc-block ${className}`} data-tone={tone} data-phase={phase} data-testid={testId} aria-labelledby={titleId}>
      <BlockHead id={titleId} icon={icon} eyebrow={eyebrow} title={title} action={aside} />
      {children}
    </section>
  );
}

const pad = (n: number) => String(n).padStart(2, '0');

/** «امروز», «فردا», «پس‌فردا», otherwise «شنبه ۲۹ آذر». */
export function relativeDayLabel(dateKey: string, todayKey: string): string {
  if (dateKey === todayKey) return 'امروز';
  if (dateKey === addDays(todayKey, 1)) return 'فردا';
  if (dateKey === addDays(todayKey, 2)) return 'پس‌فردا';
  if (dateKey === addDays(todayKey, -1)) return 'دیروز';
  const j = dateKeyToJalaali(dateKey);
  return `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(dateKey)]} ${fa(j.jd)} ${getJalaaliMonthName(j.jm)}`;
}

/* ── Quick capture ───────────────────────────────────────────────────────── */

const KIND_LABEL: Record<CaptureResult['kind'], string> = {
  task: 'کار تازه',
  moment: 'لحظهٔ ژورنال',
  habit: 'ثبت عادت',
  focus: 'جلسهٔ تمرکز',
};
const MOMENT_LABEL: Record<JournalMomentKind, string> = {
  moment: 'لحظه', win: 'برد', gratitude: 'قدردانی', reflection: 'درس', idea: 'ایده', note: 'یادداشت',
};
const PRIORITY_LABEL = { high: 'فوری', medium: 'اولویت متوسط', low: 'اولویت پایین' } as const;

/** Each handler reports whether the entry was saved; the box clears only then. */
export interface CaptureHandlers {
  onTask: (result: CaptureResult) => Promise<boolean>;
  onMoment: (result: CaptureResult, text: string) => Promise<boolean>;
  onHabit: (result: CaptureResult) => Promise<boolean>;
  onFocus: (result: CaptureResult) => boolean;
}

export function QuickCapture({ habits, todayKey, handlers, inputRef }: {
  habits: CaptureHabitRef[];
  todayKey: string;
  handlers: CaptureHandlers;
  inputRef?: RefObject<HTMLInputElement | null>;
}) {
  const id = useId();
  const [text, setText] = useState('');
  const [override, setOverride] = useState<CaptureResult['kind'] | null>(null);
  const [busy, setBusy] = useState(false);
  const parsed = useMemo(() => (text.trim() ? parseCapture(text, { habits }) : null), [text, habits]);
  const kind = override ?? parsed?.kind ?? 'task';
  // A forced kind re-reads the sentence: a task keeps its date, a moment keeps every word.
  const result = useMemo<CaptureResult | null>(() => {
    if (!parsed) return null;
    if (!override || override === parsed.kind) return parsed;
    if (override === 'moment') return { ...parsed, kind: 'moment', title: text.trim(), momentKind: 'moment', dueDate: null, dueTime: null, priority: null, minutes: null, habitId: null, habitValue: null };
    if (override === 'focus') return { ...parsed, kind: 'focus', dueDate: null, dueTime: null, priority: null, habitId: null, habitValue: null, momentKind: null };
    return { ...parsed, kind: 'task', habitId: null, habitValue: null, momentKind: null, title: parsed.kind === 'moment' || parsed.kind === 'habit' ? text.trim() : parsed.title };
  }, [parsed, override, text]);
  const habit = result?.habitId ? habits.find((item) => item.id === result.habitId) ?? null : null;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!result || busy) return;
    setBusy(true);
    try {
      const saved = result.kind === 'task' ? await handlers.onTask(result)
        : result.kind === 'moment' ? await handlers.onMoment(result, result.title || text.trim())
          : result.kind === 'habit' ? await handlers.onHabit(result)
            : handlers.onFocus(result);
      if (saved) {
        setText('');
        setOverride(null);
      }
    } finally {
      setBusy(false);
    }
  };

  const chips: Array<{ key: string; label: string }> = [];
  if (result) {
    if (result.kind === 'task') {
      if (result.dueDate) chips.push({ key: 'date', label: relativeDayLabel(result.dueDate, todayKey) });
      if (result.dueTime) chips.push({ key: 'time', label: `ساعت ${fa(result.dueTime)}` });
      if (result.priority) chips.push({ key: 'priority', label: PRIORITY_LABEL[result.priority] });
      if (result.minutes) chips.push({ key: 'minutes', label: `${fa(result.minutes)} دقیقه` });
      if (!result.dueDate && !result.dueTime) chips.push({ key: 'nodate', label: 'بدون تاریخ' });
    } else if (result.kind === 'moment') {
      chips.push({ key: 'mk', label: MOMENT_LABEL[result.momentKind ?? 'moment'] });
      if (result.dueDate) chips.push({ key: 'date', label: relativeDayLabel(result.dueDate, todayKey) });
    } else if (result.kind === 'habit' && habit) {
      chips.push({ key: 'habit', label: habit.trackingMode === 'quantitative' ? `+${fa(result.habitValue ?? 1)} ${habit.unit ?? ''}`.trim() : 'امروز انجام شد' });
    } else if (result.kind === 'focus') {
      chips.push({ key: 'minutes', label: result.minutes ? `${fa(result.minutes)} دقیقه` : 'با تنظیم فعلی' });
      if (result.title) chips.push({ key: 'on', label: `روی «${result.title}»` });
    }
  }
  const kinds: Array<CaptureResult['kind']> = parsed?.kind === 'habit' ? ['task', 'habit', 'moment', 'focus'] : ['task', 'moment', 'focus'];

  return (
    <form className="hc-capture" onSubmit={submit} role="search" aria-label="ثبت سریع">
      <div className="hc-capture__field">
        <Sparkles className="hc-capture__icon" aria-hidden="true" />
        <label htmlFor={`${id}-q`} className="sr-only">یک جمله بنویس: کار، لحظه، عادت یا تمرکز</label>
        <input
          ref={inputRef}
          id={`${id}-q`}
          className="hc-capture__input"
          value={text}
          onChange={(event) => { setText(event.target.value); if (!event.target.value.trim()) setOverride(null); }}
          placeholder="مثلاً «فردا ساعت ۵ جلسه»"
          autoComplete="off"
          enterKeyHint="done"
          maxLength={240}
          dir="rtl"
        />
        <button type="submit" className="hc-capture__send" disabled={!result || busy} aria-label="ثبت این جمله">
          <CornerDownLeft className="h-5 w-5" aria-hidden="true" />
        </button>
      </div>
      {result && (
        <div className="hc-capture__preview" aria-live="polite">
          <div className="hc-capture__kinds" role="group" aria-label="نوع ثبت">
            {kinds.map((value) => (
              <button key={value} type="button" className="hc-kind" data-kind={value} aria-pressed={kind === value} onClick={() => setOverride(value)}>
                {KIND_LABEL[value]}
              </button>
            ))}
          </div>
          <p className="hc-capture__read">
            {result.kind === 'habit' && habit ? <strong>{habit.name}</strong> : result.title ? <strong>«{result.title}»</strong> : <span className="text-[var(--text-3)]">بدون عنوان</span>}
            {chips.map((chip) => <span key={chip.key} className="hc-chip" data-role={chip.key}>{chip.label}</span>)}
          </p>
        </div>
      )}
    </form>
  );
}

/* ── Next step ───────────────────────────────────────────────────────────── */

const STEP_ICON = { task: ListChecks, habit: Flame, focus: Timer, journal: Feather, capture: NotePencil } as const;
const STEP_TONE: Record<keyof typeof STEP_ICON, BlockTone> = { task: 'tasks', habit: 'habits', focus: 'focus', journal: 'calm', capture: 'calm' };

export interface StepHandlers {
  onCompleteTask: (taskId: string) => void;
  onOpenTask: (taskId: string) => void;
  onFocusTask: (taskId: string | null, minutes?: number) => void;
  onLogHabit: (habitId: string) => void;
  onOpenJournal: () => void;
  onCapture: () => void;
}

export function NextStepCard({ steps, handlers }: { steps: NextStep[]; handlers: StepHandlers }) {
  const titleId = useId();
  const [pickedId, setPickedId] = useState<string | null>(null);
  const main = steps.find((step) => step.id === pickedId) ?? steps[0];
  if (!main) return null;
  const others = steps.filter((step) => step.id !== main.id).slice(0, 2);
  const Icon = STEP_ICON[main.kind];

  const primary = (() => {
    switch (main.kind) {
      case 'task':
        return (
          <>
            <button type="button" className="hc-btn hc-btn--primary" onClick={() => handlers.onCompleteTask(main.taskId!)} aria-label={`انجام شد: ${main.title}`}>
              <Check className="h-4 w-4" aria-hidden="true" />انجام شد
            </button>
            <button type="button" className="hc-btn" onClick={() => handlers.onFocusTask(main.taskId!, main.minutes)} aria-label={`تمرکز روی این: ${main.title}`}>
              <Timer className="h-4 w-4" aria-hidden="true" />تمرکز روی این
            </button>
          </>
        );
      case 'habit':
        return (
          <button type="button" className="hc-btn hc-btn--primary" onClick={() => handlers.onLogHabit(main.habitId!)} aria-label={`ثبت امروز ${main.title}`}>
            <Check className="h-4 w-4" aria-hidden="true" />ثبت امروز
          </button>
        );
      case 'focus':
        return (
          <button type="button" className="hc-btn hc-btn--primary" onClick={() => handlers.onFocusTask(null, main.minutes)}>
            <Timer className="h-4 w-4" aria-hidden="true" />شروع جلسه
          </button>
        );
      case 'journal':
        return (
          <button type="button" className="hc-btn hc-btn--primary" onClick={handlers.onOpenJournal}>
            <Feather className="h-4 w-4" aria-hidden="true" />نوشتن در ژورنال
          </button>
        );
      default:
        return (
          <button type="button" className="hc-btn hc-btn--primary" onClick={handlers.onCapture}>
            <NotePencil className="h-4 w-4" aria-hidden="true" />نوشتن
          </button>
        );
    }
  })();

  return (
    <section className="hc-block hc-next" aria-labelledby={titleId} data-kind={main.kind} data-tone={STEP_TONE[main.kind]}>
      <div className="hc-next__row">
        <span className="hc-glyph hc-glyph--lg" aria-hidden="true"><Icon size={22} weight="duotone" /></span>
        <div className="min-w-0 flex-1">
          <span className="hc-eyebrow">قدم بعدی</span>
          <h3 id={titleId} className="hc-next__title">
            {main.kind === 'task' ? (
              <button type="button" className="hc-next__link" onClick={() => handlers.onOpenTask(main.taskId!)}>{main.title}</button>
            ) : main.title}
          </h3>
          {main.reasons.length > 0 && (
            <ul className="hc-next__reasons" aria-label="چرا این قدم">
              {main.reasons.map((reason) => <li key={reason}>{reason}</li>)}
            </ul>
          )}
        </div>
      </div>
      <div className="hc-next__actions">{primary}</div>
      {others.length > 0 && (
        <div className="hc-next__others" role="group" aria-label="یا اگر وقتش نیست">
          <span className="hc-next__others-label" aria-hidden="true">یا اگر وقتش نیست</span>
          {others.map((step) => {
            const OtherIcon = STEP_ICON[step.kind];
            return (
              <button key={step.id} type="button" className="hc-next__other" data-tone={STEP_TONE[step.kind]} onClick={() => setPickedId(step.id)}>
                <OtherIcon size={18} weight="duotone" className="shrink-0" aria-hidden="true" />
                <span className="min-w-0 flex-1">
                  <span className="hc-next__other-title">{step.title}</span>
                  {step.reasons[0] && <span className="hc-next__other-why">{step.reasons[0]}</span>}
                </span>
              </button>
            );
          })}
        </div>
      )}
    </section>
  );
}

/* ── Today's timeline ────────────────────────────────────────────────────── */

interface TimelineItem {
  key: string;
  minute: number;
  clock: string;
  kind: 'task' | 'habit' | 'focus';
  title: string;
  detail?: string;
  done: boolean;
  taskId?: string;
  habitId?: string;
}

const toMinute = (hhmm: string) => {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
};

export function buildTimeline(params: { tasks: Task[]; habits: Habit[]; habitLogs: HabitLog[]; sessions: FocusSession[]; todayKey: string }): { items: TimelineItem[]; untimed: Task[] } {
  const { tasks, habits, habitLogs, sessions, todayKey } = params;
  const items: TimelineItem[] = [];
  const untimed: Task[] = [];
  for (const task of tasks) {
    if (task.archived) continue;
    const doneToday = task.status === 'completed' && task.completedDate === todayKey;
    if (task.dueDate !== todayKey && !doneToday) continue;
    const at = taskClock(task);
    if (!at || !/^\d{2}:\d{2}$/.test(at)) {
      if (task.status !== 'completed') untimed.push(task);
      continue;
    }
    items.push({ key: `t-${task.id}`, minute: toMinute(at), clock: at, kind: 'task', title: task.title, detail: task.plannedStartTime ? 'زمان‌بندی‌شده' : 'موعد', done: task.status === 'completed', taskId: task.id });
  }
  const doneHabits = new Set(habitLogs.filter((log) => log.dateKey === todayKey && log.status === 'completed').map((log) => log.habitId));
  for (const habit of habits) {
    if (habit.archived || !habit.reminderTime || !isHabitScheduledOnDate(habit, todayKey)) continue;
    items.push({ key: `h-${habit.id}`, minute: toMinute(habit.reminderTime), clock: habit.reminderTime, kind: 'habit', title: habit.name, detail: 'عادت', done: doneHabits.has(habit.id), habitId: habit.id });
  }
  for (const session of sessions) {
    if (session.dateKey !== todayKey) continue;
    const start = new Date(session.startedAt);
    if (Number.isNaN(start.getTime())) continue;
    const clock = `${pad(start.getHours())}:${pad(start.getMinutes())}`;
    items.push({ key: `f-${session.id}`, minute: start.getHours() * 60 + start.getMinutes(), clock, kind: 'focus', title: session.taskTitleSnapshot || 'جلسهٔ تمرکز', detail: `${fa(session.durationMinutes)} دقیقه تمرکز`, done: true });
  }
  items.sort((a, b) => a.minute - b.minute || a.title.localeCompare(b.title, 'fa'));
  return { items, untimed };
}

const TIMELINE_ICON = { task: ListChecks, habit: Flame, focus: Timer } as const;

export function TodayTimeline({ items, untimed, nowMinute, onOpenTask, onToggleTask, onToggleHabit, onPlan, footer }: {
  items: TimelineItem[];
  untimed: Task[];
  nowMinute: number;
  onOpenTask: (taskId: string) => void;
  onToggleTask: (taskId: string) => void;
  onToggleHabit: (habitId: string) => void;
  onPlan: () => void;
  footer?: ReactNode;
}) {
  const nowIndex = items.findIndex((item) => item.minute > nowMinute);
  const nowAt = nowIndex === -1 ? items.length : nowIndex;
  const nowClock = `${pad(Math.floor(nowMinute / 60))}:${pad(nowMinute % 60)}`;
  const rows: ReactNode[] = [];
  items.forEach((item, index) => {
    if (index === nowAt) rows.push(<NowRow key="now" clock={nowClock} />);
    const Icon = TIMELINE_ICON[item.kind];
    const past = item.minute <= nowMinute;
    rows.push(
      <li key={item.key} className="hc-tl__item" data-kind={item.kind} data-done={item.done ? 'true' : undefined} data-past={past ? 'true' : undefined}>
        <span className="hc-tl__clock">{fa(item.clock)}</span>
        <span className="hc-tl__dot" aria-hidden="true"><Icon className="h-3.5 w-3.5" /></span>
        <div className="hc-tl__card">
          {item.kind === 'task' ? (
            <button type="button" className="hc-tl__title" onClick={() => onOpenTask(item.taskId!)}>{item.title}</button>
          ) : <span className="hc-tl__title">{item.title}</span>}
          {item.detail && <span className="hc-tl__detail">{item.done && item.kind !== 'focus' ? 'انجام شد' : item.detail}</span>}
        </div>
        {item.kind === 'task' && (
          <button type="button" className="hc-tl__check" aria-pressed={item.done} aria-label={item.done ? `بازگرداندن ${item.title}` : `تکمیل ${item.title}`} onClick={() => onToggleTask(item.taskId!)}>
            <span><Check size={14} weight="bold" aria-hidden="true" /></span>
          </button>
        )}
        {item.kind === 'habit' && (
          <button type="button" className="hc-tl__check" aria-pressed={item.done} aria-label={`${item.title}؛ ثبت امروز`} onClick={() => onToggleHabit(item.habitId!)}>
            <span><Check size={14} weight="bold" aria-hidden="true" /></span>
          </button>
        )}
      </li>
    );
  });
  if (nowAt === items.length) rows.push(<NowRow key="now" clock={nowClock} />);

  return (
    <HomeBlock className="hc-timeline" icon={Clock} eyebrow="ساعت به ساعت" title="خط زمان امروز" aside={
      <button type="button" className="hc-link" onClick={onPlan}><CalendarCheck className="h-4 w-4" aria-hidden="true" />چیدن روز</button>
    }>
      {items.length === 0 ? (
        <p className="hc-empty"><Clock className="h-4 w-4 shrink-0" aria-hidden="true" />امروز هنوز ساعتی پر نشده؛ کاری با ساعت بنویس یا روز را بچین.</p>
      ) : (
        <ol className="hc-tl" aria-label="رویدادهای امروز به ترتیب ساعت">{rows}</ol>
      )}
      {untimed.length > 0 && (
        <button type="button" className="hc-tl__untimed" onClick={onPlan}>
          <span className="hc-tl__untimed-count">{fa(untimed.length)}</span>
          <span className="min-w-0 flex-1 text-start">کار امروز هنوز ساعت ندارد؛ برایشان در روز جا پیدا کن</span>
          <ArrowUpLeft className="h-4 w-4 shrink-0" aria-hidden="true" />
        </button>
      )}
      {footer}
    </HomeBlock>
  );
}

function NowRow({ clock }: { clock: string }) {
  return (
    <li className="hc-tl__now">
      <span className="hc-tl__clock">{fa(clock)}</span>
      <span className="hc-tl__now-line" aria-hidden="true" />
      <span className="hc-tl__now-label">اکنون</span>
    </li>
  );
}

/* ── Briefing: morning read, evening review ──────────────────────────────── */

export function BriefingCard({ briefing, todayKey, top3Today, top3Tomorrow, movedCount, onMoveToTomorrow, onUndoMove, onSaveTop3, onOpenTask }: {
  briefing: Briefing;
  todayKey: string;
  /** Today's picks (made last evening), resolved to tasks. */
  top3Today: Task[];
  /** Ids already picked for tomorrow. */
  top3Tomorrow: string[];
  /** Tasks moved by the last «به فردا» (0 when there is nothing to undo). */
  movedCount: number;
  onMoveToTomorrow: (taskIds: string[]) => Promise<void>;
  onUndoMove: () => Promise<void>;
  onSaveTop3: (ids: string[]) => Promise<void>;
  onOpenTask: (taskId: string) => void;
}) {
  const [picked, setPicked] = useState<string[]>(top3Tomorrow);
  const [busy, setBusy] = useState(false);
  // A saved plan (or a restored backup) resets the picks, compared by content.
  const savedKey = top3Tomorrow.join('|');
  const [pickedFor, setPickedFor] = useState(savedKey);
  if (pickedFor !== savedKey) {
    setPickedFor(savedKey);
    setPicked(top3Tomorrow);
  }
  const Icon = briefing.review ? MoonStars : SunHorizon;
  const candidates = useMemo(() => {
    const seen = new Set<string>();
    return [...briefing.suggestedTop3, ...briefing.leftovers].filter((task) => (seen.has(task.id) ? false : (seen.add(task.id), true))).slice(0, 6);
  }, [briefing]);
  const togglePick = (id: string) => setPicked((current) => (current.includes(id) ? current.filter((item) => item !== id) : current.length >= 3 ? current : [...current, id]));
  const saved = top3Tomorrow.length > 0 && top3Tomorrow.length === picked.length && top3Tomorrow.every((id) => picked.includes(id));
  const run = async (work: () => Promise<void>) => {
    if (busy) return;
    setBusy(true);
    try { await work(); } finally { setBusy(false); }
  };

  return (
    <HomeBlock className="hc-brief" phase={briefing.phase} icon={Icon} eyebrow={briefing.review ? 'بستن روز' : 'شروع روز'} title={briefing.title}>
      <ul className="hc-brief__lines">
        {briefing.lines.map((line) => <li key={line.id} data-tone={line.tone}>{line.text}</li>)}
      </ul>

      {!briefing.review && top3Today.length > 0 && (
        <div className="hc-brief__panel">
          <span className="hc-brief__panel-title"><Target className="h-4 w-4" aria-hidden="true" />سه کاری که دیشب برای امروز انتخاب کردی</span>
          <ol className="hc-brief__top3">
            {top3Today.map((task, index) => (
              <li key={task.id} data-done={task.status === 'completed' ? 'true' : undefined}>
                <span className="hc-brief__rank">{fa(index + 1)}</span>
                <button type="button" className="hc-brief__task" onClick={() => onOpenTask(task.id)}>{task.title}</button>
                {task.status === 'completed' && <Check className="h-4 w-4 text-[var(--accent-fg)]" aria-label="انجام شد" />}
              </li>
            ))}
          </ol>
        </div>
      )}

      {movedCount > 0 && (
        <p className="hc-brief__moved" role="status">
          <span className="min-w-0 flex-1">{fa(movedCount)} کار به فردا رفت.</span>
          <button type="button" className="hc-btn hc-btn--small" disabled={busy} onClick={() => run(onUndoMove)}>برگرداندن</button>
        </p>
      )}

      {briefing.review && briefing.leftovers.length > 0 && (
        <div className="hc-brief__panel">
          <span className="hc-brief__panel-title"><ArrowUpLeft className="h-4 w-4" aria-hidden="true" />{fa(briefing.leftovers.length)} کار باز از امروز و قبل</span>
          <ul className="hc-brief__left">
            {briefing.leftovers.slice(0, 4).map((task) => (
              <li key={task.id}>
                <button type="button" className="hc-brief__task" onClick={() => onOpenTask(task.id)}>{task.title}</button>
                <span className="hc-brief__due">{task.dueDate === todayKey ? 'امروز' : task.dueDate ? relativeDayLabel(task.dueDate, todayKey) : ''}</span>
                <button type="button" className="hc-btn hc-btn--small" disabled={busy} onClick={() => run(() => onMoveToTomorrow([task.id]))} aria-label={`بردن ${task.title} به فردا`}>فردا</button>
              </li>
            ))}
          </ul>
          {briefing.leftovers.length > 1 && (
            <button type="button" className="hc-btn hc-btn--wide" disabled={busy} onClick={() => run(() => onMoveToTomorrow(briefing.leftovers.map((task) => task.id)))}>
              همهٔ {fa(briefing.leftovers.length)} کار به فردا
            </button>
          )}
        </div>
      )}

      {briefing.review && candidates.length > 0 && (
        <div className="hc-brief__panel">
          <span className="hc-brief__panel-title"><Target className="h-4 w-4" aria-hidden="true" />فردا با کدام سه کار شروع کنی؟</span>
          <div className="hc-brief__picks" role="group" aria-label="سه کار فردا">
            {candidates.map((task) => {
              const index = picked.indexOf(task.id);
              return (
                <button key={task.id} type="button" className="hc-pick" aria-pressed={index !== -1} onClick={() => togglePick(task.id)} disabled={index === -1 && picked.length >= 3}>
                  <span className="hc-pick__rank" aria-hidden="true">{index !== -1 ? fa(index + 1) : ''}</span>
                  <span className="truncate">{task.title}</span>
                </button>
              );
            })}
          </div>
          <button type="button" className="hc-btn hc-btn--primary hc-btn--wide" disabled={busy || picked.length === 0 || saved} onClick={() => run(() => onSaveTop3(picked))}>
            {saved ? 'برنامهٔ فردا آماده است' : `ثبت ${fa(picked.length)} کار برای فردا`}
          </button>
        </div>
      )}
    </HomeBlock>
  );
}

/* ── Goals in rings ──────────────────────────────────────────────────────── */

export function GoalsBlock({ goals, tasks, projects, stages, onOpenGoal, onIncrement }: {
  goals: Goal[];
  tasks: Task[];
  projects: Project[];
  stages: ProjectStage[];
  onOpenGoal: (goal: Goal | null) => void;
  onIncrement: (goal: Goal) => void;
}) {
  return (
    <HomeBlock className="hc-goals" icon={Target} eyebrow="چشم‌انداز" title="اهداف فعال" aside={
      <button type="button" className="hc-link" onClick={() => onOpenGoal(null)}><Plus className="h-4 w-4" aria-hidden="true" />هدف جدید</button>
    }>
      {goals.length === 0 ? (
        <button type="button" className="hc-empty hc-empty--action" onClick={() => onOpenGoal(null)}>
          <Target className="h-4 w-4 shrink-0" aria-hidden="true" />هدفی تعریف نشده است؛ یک چشم‌انداز فصلی بساز.
        </button>
      ) : (
        <ul className="hc-goals__list">
          {goals.slice(0, 4).map((goal) => {
            const progress = computeGoalProgress(goal, tasks, { projects, stages });
            const pct = Math.max(0, Math.min(100, progress.percent));
            const r = 19;
            const c = 2 * Math.PI * r;
            // «+» raises the typed number; linked and project goals are measured from their work.
            const counted = progress.mode === 'manual';
            return (
              <li key={goal.id} className="hc-goal" data-done={pct >= 100 ? 'true' : undefined}>
                <button type="button" className="hc-goal__open" onClick={() => onOpenGoal(goal)}>
                  <span className="hc-goal__dial" aria-hidden="true">
                    <svg className="hc-goal__ring" viewBox="0 0 48 48" focusable="false">
                      <circle className="hc-goal__track" cx="24" cy="24" r={r} />
                      <circle className="hc-goal__arc" cx="24" cy="24" r={r} strokeDasharray={`${((pct / 100) * c).toFixed(2)} ${c.toFixed(2)}`} transform="rotate(-90 24 24)" />
                    </svg>
                    <span className="hc-goal__pct">{fa(pct)}٪</span>
                  </span>
                  <span className="hc-goal__text">
                    <span className="hc-goal__title">{goal.title}</span>
                    <span className="hc-goal__meta">
                      {progress.mode === 'linked' ? `${fa(progress.done)} از ${fa(progress.total)} کار` : progress.mode === 'projects' ? 'از پیشرفت پروژه‌ها' : progress.mode === 'untracked' ? 'بدون مقدار هدف' : `${fa(progress.current)} از ${fa(progress.target)}`}
                    </span>
                  </span>
                </button>
                {counted && (
                  <button type="button" className="hc-goal__plus" onClick={() => onIncrement(goal)} disabled={progress.current >= progress.target} aria-label={`افزایش پیشرفت ${goal.title}`}>
                    <Plus className="h-4 w-4" aria-hidden="true" />
                  </button>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </HomeBlock>
  );
}

/* ── Personal Home ───────────────────────────────────────────────────────── */

export function HomeLayoutSheet({ open, onClose, prefs, onChange }: {
  open: boolean;
  onClose: () => void;
  prefs: HomeBoardPrefs;
  onChange: (next: HomeBoardPrefs) => void;
}) {
  const views = Object.keys(HERO_VIEWS) as HeroView[];
  return (
    <ModalSheet open={open} onClose={onClose} title="چیدمان خانهٔ من" subtitle="ترتیب و نمایش بخش‌ها و نمای آغاز صحنه؛ روی همین دستگاه و در پشتیبان.">
      <div className="hc-sheet">
        <section className="hc-sheet__group" aria-label="نمای آغاز صحنه">
          <h3 className="hc-sheet__title">صحنهٔ خانه با کدام نما باز شود؟</h3>
          <div className="hc-sheet__views" role="group" aria-label="نمای آغاز صحنه">
            {views.map((view) => (
              <button key={view} type="button" className="cmd-chip" aria-pressed={prefs.hero === view} aria-label={`آغاز صحنه با ${HERO_VIEWS[view]}`} onClick={() => onChange({ ...prefs, hero: view })}>
                {HERO_VIEWS[view]}
              </button>
            ))}
          </div>
        </section>
        <section className="hc-sheet__group" aria-label="بخش‌های خانه">
          <h3 className="hc-sheet__title">بخش‌ها، به ترتیب نمایش</h3>
          <ol className="hc-sheet__list">
            {prefs.order.map((id, index) => {
              const block = HOME_BLOCKS[id];
              const shown = !prefs.hidden.includes(id);
              return (
                <li key={id} className="hc-sheet__row" data-hidden={shown ? undefined : 'true'}>
                  <span className="min-w-0 flex-1">
                    <span className="hc-sheet__label">{block.label}</span>
                    <span className="hc-sheet__hint">{block.hint}</span>
                  </span>
                  <button type="button" className="hc-icon-btn" disabled={index === 0} onClick={() => onChange(moveBlock(prefs, id, -1))} aria-label={`بالا بردن ${block.label}`}>
                    <ChevronUp className="h-4 w-4" aria-hidden="true" />
                  </button>
                  <button type="button" className="hc-icon-btn" disabled={index === prefs.order.length - 1} onClick={() => onChange(moveBlock(prefs, id, 1))} aria-label={`پایین بردن ${block.label}`}>
                    <ChevronDown className="h-4 w-4" aria-hidden="true" />
                  </button>
                  <button type="button" role="switch" className="hc-switch" aria-checked={shown} onClick={() => onChange(toggleBlock(prefs, id))} aria-label={`نمایش ${block.label}`}>
                    <span className="hc-switch__thumb" aria-hidden="true" />
                  </button>
                </li>
              );
            })}
          </ol>
        </section>
        <button type="button" className="hc-btn hc-btn--wide" onClick={() => onChange(normalizeHomeBoard({ top3: prefs.top3 }))}>بازگشت به چیدمان پیش‌فرض</button>
      </div>
    </ModalSheet>
  );
}

export type { HomeBlockId };
