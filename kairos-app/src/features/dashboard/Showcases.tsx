import { useId, useState, type ReactNode } from 'react';
import { m } from 'framer-motion';
import { AlertCircle, ArrowUpLeft, Check, Flame, Sparkles, Timer } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { HabitIcon } from '@/components/ui/KairosMark';
import { getJalaaliMonthName, dateKeyToJalaali, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import type {
  DailyPoint,
  HabitMatrix,
  TaskBreakdown,
  WeekComparison,
} from '@/lib/homeMetrics';
import { buildSmoothPath } from '@/components/charts/geometry';
import { useMotionLevel } from '@/lib/useAppearance';
import { digitsFor, durationParts, useNumeralScript } from '@/lib/numeralScript';
import type { Insight } from '@/lib/insights';
import type { DayPlan } from '@/lib/planner';

/* ---------------------------------------------------------------------------
   Showcase shell
   --------------------------------------------------------------------------- */

interface ShowcaseCardProps {
  eyebrow: string;
  title: string;
  meta?: ReactNode;
  action?: ReactNode;
  className?: string;
  dense?: boolean;
  children: ReactNode;
}

function ShowcaseCard({
  eyebrow,
  title,
  meta,
  action,
  className = '',
  dense = false,
  children,
}: ShowcaseCardProps) {
  return (
    <article className={`rail ${dense ? 'p-3' : 'p-3.5'} ${className}`}>
      <header className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <span className="eyebrow block leading-none">{eyebrow}</span>
          <div className="mt-1 flex items-baseline gap-1.5">
            <h2 className="truncate text-[12.5px] font-semibold text-[var(--text)]">{title}</h2>
            {meta && <span className="shrink-0 text-[9.5px] text-[var(--text-3)]">{meta}</span>}
          </div>
        </div>
        {action && <div className="shrink-0">{action}</div>}
      </header>
      <div className="mt-2.5">{children}</div>
    </article>
  );
}

/* ---------------------------------------------------------------------------
   Focus — a ring of today's real minutes and the last seven days behind it
   --------------------------------------------------------------------------- */

export function FocusShowcase({
  minutes,
  goalMinutes,
  series,
  onStart,
}: {
  minutes: number;
  goalMinutes: number;
  series: DailyPoint[];
  onStart: () => void;
  dense?: boolean;
}) {
  const pct = Math.min(100, Math.round((minutes / Math.max(1, goalMinutes)) * 100));
  const animate = useMotionLevel() !== 'standard';
  const total = durationParts(useNumeralScript(), minutes);
  const week = series.slice(-7);
  const max = Math.max(1, ...week.map((d) => d.focusMinutes));
  const activeDays = week.filter((d) => d.focusMinutes > 0).length;
  const [selectedDayIndex, setSelectedDayIndex] = useState(-1);
  const selectedIndex = selectedDayIndex < 0 ? Math.max(0, week.length - 1) : Math.min(selectedDayIndex, Math.max(0, week.length - 1));
  const selectedDay = week[selectedIndex];
  const bestDay = week.reduce((best, day) => (day.focusMinutes > best.focusMinutes ? day : best), week[0]);

  return (
    <article className="focus-today-hero rail relative isolate overflow-hidden rounded-[24px] border border-[color-mix(in_srgb,var(--accent-fg)_24%,var(--border))] p-4 sm:p-5">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10 bg-[radial-gradient(ellipse_at_95%_0%,color-mix(in_srgb,var(--accent)_22%,transparent),transparent_48%),linear-gradient(135deg,color-mix(in_srgb,var(--accent)_7%,var(--surface-1)),var(--surface-1)_58%)]" />
      <div aria-hidden="true" className="focus-today-hero__glint pointer-events-none absolute -end-12 -top-20 h-48 w-48 rounded-full bg-[color-mix(in_srgb,var(--accent-fg)_10%,transparent)] blur-3xl" />
      <header className="relative flex items-start justify-between gap-3">
        <div>
          <span className="eyebrow block text-[var(--accent-fg)]">تمرکز عمیق</span>
          <h2 className="mt-1.5 text-[17px] font-bold tracking-tight text-[var(--text)]">تمرکز امروز</h2>
          <p className="mt-1 text-[11px] text-[var(--text-2)]">هر دقیقه، یک قدم نزدیک‌تر به روزی عمیق‌تر</p>
        </div>
        <m.button
          type="button"
          onClick={onStart}
          whileTap={animate ? { scale: 0.97 } : undefined}
          whileHover={animate ? { y: -2 } : undefined}
          transition={{ type: 'spring', stiffness: 420, damping: 28 }}
          className="focus-today-hero__action flex min-h-11 shrink-0 items-center gap-2 rounded-full px-4 text-[12px] font-bold text-white shadow-[0_8px_28px_color-mix(in_srgb,var(--accent)_28%,transparent)]"
        >
          <Timer className="h-4 w-4" />
          شروع تمرکز
          <ArrowUpLeft className="h-3.5 w-3.5" />
        </m.button>
      </header>

      <div className="mt-5 grid min-w-0 grid-cols-1 gap-4">
        <div className="min-w-0">
          <div className="flex items-baseline gap-2">
            <Numeric value={total.value} variant="display" className="focus-today-hero__value whitespace-nowrap text-[42px] font-bold leading-none tracking-[-0.06em] text-[var(--text)] sm:text-[48px]" />
            <span className="text-[11px] text-[var(--text-3)]">{total.unit ? `${total.unit} تمرکز ثبت‌شده` : 'تمرکز ثبت‌شده'}</span>
          </div>
          <div className="mt-3 flex items-center gap-2">
            <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--text)_10%,transparent)]">
              <m.span className="block h-full rounded-full bg-gradient-to-r from-[var(--accent)] to-[var(--accent-fg)]" initial={animate ? { width: 0 } : false} animate={{ width: `${pct}%` }} transition={{ duration: animate ? 1 : 0, ease: [0.22, 1, 0.36, 1] }} />
            </div>
            <Numeric value={pct} suffix="٪" className="text-[11px] font-bold text-[var(--accent-fg)]" />
          </div>
          <p className="mt-2 text-[11px] text-[var(--text-2)]">
            {minutes >= goalMinutes ? 'هدف امروز کامل شد؛ عالی پیش رفتی' : <>تا هدف روزانه <Numeric value={Math.max(0, goalMinutes - minutes)} variant="geo" /> دقیقه مانده</>}
          </p>
        </div>

        <div className="focus-today-hero__week min-w-0">
          <div className="mb-2 flex items-end justify-between gap-3">
            <div>
              <span className="block text-[10px] font-semibold tracking-wide text-[var(--text-2)]">ریتم هفتگی</span>
              <span className="mt-1 block text-[10px] text-[var(--text-3)]">دقیقهٔ تمرکز در هر روز</span>
            </div>
            <div className="text-end" aria-live="polite">
              <Numeric value={Math.round(selectedDay?.focusMinutes ?? 0)} variant="geo" className="text-[18px] font-bold leading-none text-[var(--text)]" />
              <span className="ms-1 text-[10px] text-[var(--text-3)]">دقیقه</span>
              <span className="mt-1 block text-[10px] text-[var(--accent-fg)]">{selectedDay ? (selectedIndex === week.length - 1 ? 'امروز' : 'روز انتخاب‌شده') : 'هفت روز گذشته'}</span>
            </div>
          </div>
          <div className="relative isolate flex h-[126px] gap-1.5 overflow-hidden rounded-[18px] border border-[color-mix(in_srgb,var(--accent-fg)_18%,var(--border))] bg-[radial-gradient(ellipse_at_90%_0%,color-mix(in_srgb,var(--accent)_12%,transparent),transparent_50%),linear-gradient(180deg,color-mix(in_srgb,var(--surface-2)_62%,transparent),color-mix(in_srgb,var(--surface-1)_88%,transparent))] px-2 pb-2 pt-2" role="group" aria-label={`مقایسهٔ زمان تمرکز روزهای هفته؛ ${activeDays} روز دارای تمرکز`}>
            <div aria-hidden="true" className="relative z-10 flex w-7 shrink-0 flex-col justify-between pb-[25px] pt-1 text-[9px] tabular-nums text-[var(--text-3)]">
              <span className="text-[var(--accent-fg)]"><Numeric value={goalMinutes} variant="geo" /></span>
              <span><Numeric value={Math.round(goalMinutes / 2)} variant="geo" /></span>
              <span>۰</span>
            </div>
            <div className="no-scrollbar relative min-w-0 flex-1 overflow-x-auto overscroll-x-contain" tabIndex={0} aria-label="نمودار هفتگی؛ برای دسترسی به روزها پیمایش افقی کنید">
              <div className="relative h-full min-w-[320px]">
              <div aria-hidden="true" className="pointer-events-none absolute inset-x-0 top-2 bottom-[25px] flex flex-col justify-between">
                <span className="border-t border-dashed border-[var(--accent-fg)]/25" />
                <span className="border-t border-dashed border-[var(--border-strong)]/70" />
                <span className="border-t border-[var(--border-strong)]/80" />
              </div>
              <div className="absolute inset-0 flex items-stretch justify-around gap-1">
                {week.map((day, index) => {
                  const isSelected = index === selectedIndex;
                  const isToday = index === week.length - 1;
                  const scaleTop = Math.max(goalMinutes, max);
                  const height = day.focusMinutes > 0 ? Math.max(5, (day.focusMinutes / scaleTop) * 76) : 3;
                  return (
                    <button key={day.dateKey} type="button" aria-pressed={isSelected} aria-label={`${day.dateKey}: ${Math.round(day.focusMinutes)} دقیقه تمرکز${isToday ? '، امروز' : ''}`} onClick={() => setSelectedDayIndex(index)} className={`relative z-10 min-w-[44px] flex-1 rounded-t-lg transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--accent-fg)] ${isSelected ? 'bg-[color-mix(in_srgb,var(--accent)_8%,transparent)]' : 'hover:bg-white/[.035]'}`}>
                      <span className={`absolute inset-x-0 flex justify-center text-[9px] font-medium tabular-nums leading-none ${isSelected ? 'text-[var(--text)]' : 'text-[var(--text-3)]'}`} style={{ bottom: `${31 + height}px` }}><Numeric value={Math.round(day.focusMinutes)} variant="geo" /></span>
                      <m.span className={`absolute bottom-[24px] left-1/2 block w-[min(18px,58%)] -translate-x-1/2 overflow-hidden rounded-t-[6px] ${isSelected ? 'shadow-[0_0_18px_color-mix(in_srgb,var(--accent-fg)_24%,transparent)]' : ''}`} initial={animate ? { scaleY: 0, opacity: 0.42 } : false} animate={{ scaleY: 1, opacity: 1 }} transition={{ duration: animate ? 0.64 : 0, delay: animate ? 0.08 + index * 0.055 : 0, ease: [0.22, 1, 0.36, 1] }} style={{ height: `${height}px`, transformOrigin: 'bottom', background: isSelected ? 'linear-gradient(180deg,var(--accent-fg),var(--accent))' : day.focusMinutes > 0 ? 'linear-gradient(180deg,color-mix(in srgb, var(--accent-fg) 70%, var(--surface-2)),color-mix(in srgb, var(--accent) 72%, var(--surface-2)))' : 'color-mix(in srgb, var(--text) 11%, transparent)' }}>
                        {isSelected && <m.span aria-hidden="true" className="absolute inset-x-0 top-0 h-1/3 rounded-t-[6px] bg-white/35" initial={animate ? { opacity: 0, scaleY: 0.3 } : false} animate={{ opacity: 1, scaleY: 1 }} transition={{ duration: animate ? 0.45 : 0, delay: animate ? 0.15 : 0 }} />}
                      </m.span>
                      <span className={`absolute inset-x-0 bottom-1 text-center text-[10px] leading-3 ${isToday ? 'font-bold text-[var(--accent-fg)]' : isSelected ? 'font-semibold text-[var(--text)]' : 'text-[var(--text-3)]'}`}>{PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day.dateKey)]}</span>
                      {isToday && <span aria-hidden="true" className="absolute bottom-0 left-1/2 h-[2px] w-2 -translate-x-1/2 rounded-full bg-[var(--accent-fg)]" />}
                    </button>
                  );
                })}
              </div>
              </div>
            </div>
          </div>
          <div className="mt-2 flex items-center justify-between text-[10px] text-[var(--text-3)]">
            <span><Numeric value={activeDays} variant="geo" /> روز با تمرکز</span>
            {bestDay && bestDay.focusMinutes > 0 && <span>اوج <Numeric value={Math.round(bestDay.focusMinutes)} variant="geo" /> دقیقه</span>}
          </div>
        </div>
      </div>
      <footer className="mt-4 flex items-center justify-between border-t border-[var(--border)]/80 pt-3 text-[10px]">
        <span className="text-[var(--text-3)]">هدف روزانه <Numeric value={goalMinutes} variant="geo" /> دقیقه</span>
        {bestDay && bestDay.focusMinutes > 0 ? <span className="text-[var(--text-2)]">بهترین روز <Numeric value={Math.round(bestDay.focusMinutes)} variant="geo" /> دقیقه</span> : <span className="text-[var(--text-3)]">شروع یک ریتم تازه</span>}
      </footer>
    </article>
  );
}

/* ---------------------------------------------------------------------------
   Tasks — one honest stacked bar plus the three next things
   --------------------------------------------------------------------------- */

export function TasksShowcase({
  breakdown,
  nextTasks,
  onToggle,
  onOpenTask,
  onOpenAll,
  dense = false,
}: {
  breakdown: TaskBreakdown;
  nextTasks: { id: string; title: string; dueTime: string | null }[];
  onToggle: (id: string) => void;
  onOpenTask: (id: string) => void;
  onOpenAll: () => void;
  dense?: boolean;
}) {
  const total = Math.max(1, breakdown.total);
  const script = useNumeralScript();
  const segments = [
    { id: 'done', value: breakdown.completed, color: 'var(--accent)' },
    { id: 'doing', value: breakdown.inProgress, color: 'color-mix(in srgb, var(--accent) 55%, transparent)' },
    { id: 'todo', value: breakdown.todo, color: 'var(--border-strong)' },
  ];

  return (
    <ShowcaseCard
      eyebrow="برنامه‌ریز"
      title="وظایف"
      meta={`${digitsFor(script, breakdown.total)} فعال`}
      dense={dense}
      action={
        <button
          type="button"
          onClick={onOpenAll}
          aria-label="همهٔ وظایف"
          className="min-h-11 min-w-11 px-2 text-[10px] font-medium text-[var(--accent-fg)]"
        >
          همه
        </button>
      }
    >
      <div className="flex h-1.5 w-full overflow-hidden rounded-full bg-[var(--surface-input)]">
        {segments.map((s) => (
          <span
            key={s.id}
            style={{ width: `${(s.value / total) * 100}%`, background: s.color }}
            aria-hidden="true"
          />
        ))}
      </div>

      <div className="mt-2 flex items-center justify-between text-[9.5px] text-[var(--text-3)]">
        <span className="flex items-center gap-1">
          <span className="h-1.5 w-1.5 rounded-full bg-[var(--accent)]" />
          <Numeric value={breakdown.completed} variant="geo" className="text-[var(--text-2)]" />
          انجام‌شده
        </span>
        <span className="flex items-center gap-1">
          <span className="h-1.5 w-1.5 rounded-full bg-[color-mix(in_srgb,var(--accent)_55%,transparent)]" />
          <Numeric value={breakdown.inProgress} variant="geo" className="text-[var(--text-2)]" />
          در جریان
        </span>
        <span className="flex items-center gap-1">
          <span className="h-1.5 w-1.5 rounded-full bg-[var(--border-strong)]" />
          <Numeric value={breakdown.todo} variant="geo" className="text-[var(--text-2)]" />
          باقی
        </span>
      </div>

      {!dense && nextTasks.length > 0 && (
        <ul className="mt-2.5 space-y-1.5 border-t border-[var(--border)] pt-2">
          {nextTasks.slice(0, 3).map((task) => (
            <li key={task.id} className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => onToggle(task.id)}
                aria-label={`تکمیل ${task.title}`}
                className="grid h-11 min-w-11 shrink-0 place-items-center rounded-xl border border-white/20 text-transparent hover:border-[var(--accent-fg)]"
              >
                <Check className="h-2.5 w-2.5" strokeWidth={3} />
              </button>
              <button
                type="button"
                onClick={() => onOpenTask(task.id)}
                className="min-h-11 min-w-0 flex-1 truncate text-start text-[11px] text-[var(--text)]"
              >
                {task.title}
              </button>
              {task.dueTime && (
                <Numeric value={task.dueTime} variant="geo" className="text-[9px] text-[var(--text-3)]" />
              )}
            </li>
          ))}
        </ul>
      )}
    </ShowcaseCard>
  );
}

/* ---------------------------------------------------------------------------
   Habits — the seven-day matrix (the shape the old app never had)
   --------------------------------------------------------------------------- */

const HABIT_STATUS_LABEL: Record<string, string> = {
  done: 'انجام‌شده',
  partial: 'نیمه‌کاره',
  missed: 'انجام‌نشده',
  empty: 'بدون ثبت',
};

const HABIT_CELL_STYLE: Record<string, { background: string; border: string; color: string }> = {
  done: {
    background: 'linear-gradient(145deg,var(--accent-fg),var(--accent))',
    border: 'color-mix(in srgb,var(--accent-fg) 70%,transparent)',
    color: 'var(--accent-on)',
  },
  partial: {
    background: 'linear-gradient(145deg,color-mix(in srgb,var(--accent-fg) 30%,var(--surface-2)),color-mix(in srgb,var(--accent-fg) 14%,var(--surface-1)))',
    border: 'color-mix(in srgb,var(--accent-fg) 58%,var(--border))',
    color: 'var(--accent-fg)',
  },
  missed: {
    background: 'color-mix(in srgb,var(--text) 4%,transparent)',
    border: 'color-mix(in srgb,var(--text-3) 28%,var(--border))',
    color: 'var(--text-3)',
  },
  empty: {
    background: 'color-mix(in srgb,var(--surface-2) 42%,transparent)',
    border: 'var(--border)',
    color: 'transparent',
  },
};

export function HabitsShowcase({
  matrix,
  onOpenAll,
  onStart,
  onToggle,
}: {
  matrix: HabitMatrix;
  onOpenAll: () => void;
  onStart: () => void;
  /** A tap on a row records or undoes today's habit check-in. */
  onToggle?: (habitId: string) => void;
}) {
  const animate = useMotionLevel() !== 'standard';
  const todayIndex = Math.max(0, matrix.days.length - 1);
  const visibleRows = matrix.rows.slice(0, 5);
  const hiddenRows = Math.max(0, matrix.rows.length - visibleRows.length);
  const doneToday = matrix.rows.filter((row) => row.cells[todayIndex] === 'done').length;
  const completedInWeek = matrix.rows.reduce((sum, row) => sum + row.cells.filter((cell) => cell === 'done').length, 0);
  const recordedInWeek = matrix.rows.reduce((sum, row) => sum + row.cells.filter((cell) => cell !== 'empty').length, 0);
  const columns = `minmax(68px,1fr) repeat(${matrix.days.length}, 18px)`;

  return (
    <article className="home-habits-card rail relative isolate overflow-hidden rounded-[22px] p-4 sm:p-5" data-testid="habits-showcase">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10 bg-[radial-gradient(ellipse_at_95%_0%,color-mix(in_srgb,var(--accent)_17%,transparent),transparent_45%),linear-gradient(145deg,color-mix(in_srgb,var(--accent)_5%,var(--surface-1)),var(--surface-1)_68%)]" />
      <div aria-hidden="true" className="pointer-events-none absolute -end-12 -top-14 -z-10 h-36 w-36 rounded-full bg-[color-mix(in_srgb,var(--accent-fg)_11%,transparent)] blur-3xl" />
      <header className="flex items-center justify-between gap-3">
        <div className="flex min-w-0 items-center gap-2.5">
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-[14px] border border-[color-mix(in_srgb,var(--accent-fg)_25%,var(--border))] bg-[color-mix(in_srgb,var(--accent)_13%,transparent)] text-[var(--accent-fg)] shadow-[inset_0_1px_0_rgba(255,255,255,.06)]"><Flame className="h-[18px] w-[18px]" /></span>
          <div className="min-w-0">
            <span className="eyebrow block leading-none">آیین روزانه</span>
            <h2 className="mt-1 text-[16px] font-bold tracking-tight text-[var(--text)]">ریتم عادت‌ها</h2>
          </div>
        </div>
        <button type="button" onClick={onOpenAll} aria-label="همهٔ عادت‌ها" className="flex min-h-11 shrink-0 items-center gap-1.5 rounded-xl px-2 text-[11px] font-semibold text-[var(--accent-fg)] transition-colors hover:bg-[color-mix(in_srgb,var(--accent)_10%,transparent)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]">
          همه <ArrowUpLeft className="h-3.5 w-3.5" />
        </button>
      </header>

      {matrix.rows.length === 0 ? (
        <div className="mt-4 flex items-center gap-3 rounded-[16px] border border-[var(--border)] bg-[color-mix(in_srgb,var(--surface-2)_45%,transparent)] p-3.5">
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-[13px] bg-[color-mix(in_srgb,var(--accent)_14%,transparent)] text-[var(--accent-fg)]"><Sparkles className="h-5 w-5" /></span>
          <div className="min-w-0 flex-1"><p className="text-[13px] font-semibold text-[var(--text)]">برای عادت‌های کوچک جا باز کن</p><p className="mt-1 text-[11px] leading-5 text-[var(--text-2)]">یک کار کوتاه و تکرارپذیر انتخاب کن تا ریتم هفتگی‌ات شکل بگیرد.</p></div>
          <button type="button" onClick={onStart} className="min-h-11 shrink-0 rounded-xl bg-[color-mix(in_srgb,var(--accent)_15%,transparent)] px-3 text-[11px] font-semibold text-[var(--accent-fg)]">ساخت عادت</button>
        </div>
      ) : (
        <>
          <div className="mt-4 grid grid-cols-3 gap-2">
            {[
              { value: doneToday, label: 'انجام امروز', color: 'var(--accent-fg)' },
              { value: matrix.bestStreak, label: 'روز پیوسته', color: 'var(--accent-fg)' },
              { value: completedInWeek, label: 'تکمیل هفتگی', color: 'var(--accent-fg)' },
            ].map((stat) => (
              <div key={stat.label} className="min-w-0 rounded-[13px] border border-[var(--border)]/80 bg-[linear-gradient(145deg,color-mix(in_srgb,var(--surface-2)_54%,transparent),color-mix(in_srgb,var(--surface-1)_78%,transparent))] px-2.5 py-2 shadow-[inset_0_1px_0_rgba(255,255,255,.035)]">
                <Numeric value={stat.value} variant="display" className="block text-[20px] font-bold leading-none" />
                <span className="mt-1.5 block truncate text-[10px] text-[var(--text-2)]" style={{ color: stat.color }}>{stat.label}</span>
              </div>
            ))}
          </div>

          <div className="mt-4 overflow-hidden rounded-[16px] border border-[color-mix(in_srgb,var(--accent-fg)_16%,var(--border))] bg-[color-mix(in_srgb,var(--surface-1)_74%,transparent)] p-2.5 sm:p-3">
            <div className="grid items-end gap-x-1 px-1 pb-2" style={{ gridTemplateColumns: columns }}>
              <span className="text-[10px] font-semibold text-[var(--text-2)]">عادت</span>
              {matrix.days.map((day, index) => {
                const jalaali = dateKeyToJalaali(day);
                const isToday = index === todayIndex;
                return (
                  <span key={day} className={`flex min-h-[38px] flex-col items-center justify-end rounded-[8px] pb-1 text-center ${isToday ? 'bg-[color-mix(in_srgb,var(--accent)_13%,transparent)] text-[var(--accent-fg)]' : 'text-[var(--text-3)]'}`} aria-label={`${PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day)]} ${jalaali.jd}${isToday ? '، امروز' : ''}`}>
                    <span className="text-[9px] font-medium leading-3">{PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day)]}</span>
                    <Numeric value={jalaali.jd} variant="geo" className={`mt-0.5 text-[9px] leading-3 ${isToday ? 'font-bold' : ''}`} />
                  </span>
                );
              })}
            </div>

            <div className="space-y-1">
              {visibleRows.map((row, rowIndex) => {
                const todayStatus = row.cells[todayIndex] ?? 'empty';
                const weekDescription = row.cells.map((cell, index) => `${PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(matrix.days[index] ?? matrix.days[matrix.days.length - 1])]}: ${HABIT_STATUS_LABEL[cell]}`).join('؛ ');
                return (
                  <m.button
                    key={row.habitId}
                    type="button"
                    onClick={() => onToggle?.(row.habitId)}
                    disabled={!onToggle}
                    aria-pressed={row.trackingMode === 'quantitative' ? undefined : todayStatus === 'done'}
                    aria-label={`${row.name}؛ امروز ${HABIT_STATUS_LABEL[todayStatus]}؛ برای تغییر ثبت امروز انتخاب کن`}
                    aria-describedby={`habit-week-summary-${rowIndex}`}
                    initial={animate ? { opacity: 0, y: 5 } : false}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{ duration: animate ? 0.3 : 0, delay: animate ? rowIndex * 0.045 : 0 }}
                    whileTap={animate && onToggle ? { scale: 0.99 } : undefined}
                    className="group grid min-h-[50px] w-full items-center gap-x-1 rounded-[12px] border border-transparent px-1 transition-all hover:border-[var(--border)] hover:bg-[color-mix(in_srgb,var(--surface-2)_40%,transparent)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)] disabled:cursor-default"
                    style={{ gridTemplateColumns: columns }}
                  >
                    <span className="flex min-w-0 items-center gap-1.5">
                      <HabitIcon name={row.icon} className="h-4 w-4 shrink-0 max-[360px]:hidden" color={row.accentColor} />
                      <span className="min-w-0 flex-1 text-start">
                        <span className="block truncate text-[11px] font-medium leading-4 text-[var(--text)]">{row.name}</span>
                        {row.trackingMode === 'quantitative' && <span className="mt-0.5 block truncate text-[9px] leading-3 text-[var(--text-3)]"><Numeric value={row.todayValue} variant="geo" /> / <Numeric value={row.targetValue} variant="geo" /> {row.unit}</span>}
                      </span>
                    </span>
                    {row.cells.map((cell, cellIndex) => {
                      const style = HABIT_CELL_STYLE[cell];
                      const isToday = cellIndex === todayIndex;
                      return (
                        <span key={`${row.habitId}-${matrix.days[cellIndex]}`} data-testid="habit-cell" role="img" aria-label={`${matrix.days[cellIndex]}: ${HABIT_STATUS_LABEL[cell]}`} className={`grid h-[18px] w-[18px] place-items-center rounded-[6px] border ${isToday ? 'ring-2 ring-[color-mix(in_srgb,var(--accent-fg)_45%,transparent)] ring-offset-1 ring-offset-[var(--surface-1)]' : ''}`} style={{ background: style.background, borderColor: style.border, color: style.color }}>
                          {cell === 'done' ? <Check className="h-2.5 w-2.5" strokeWidth={3} /> : cell === 'partial' ? <span aria-hidden="true" className="block h-2 w-2 rounded-full border-[1.5px] border-current bg-[linear-gradient(90deg,currentColor_50%,transparent_50%)]" /> : cell === 'missed' ? <span aria-hidden="true" className="block h-[2px] w-2 rounded-full bg-current" /> : null}
                        </span>
                      );
                    })}
                    <span id={`habit-week-summary-${rowIndex}`} className="sr-only">هفت روز: {weekDescription}. برای ثبت وضعیت امروز، ردیف را فعال کن.</span>
                  </m.button>
                );
              })}
            </div>

            {hiddenRows > 0 && <button type="button" onClick={onOpenAll} className="mt-2 flex min-h-11 w-full items-center justify-center gap-1.5 border-t border-[var(--border)] pt-1 text-[11px] font-semibold text-[var(--accent-fg)]">نمایش <Numeric value={hiddenRows} variant="geo" /> عادت دیگر <ArrowUpLeft className="h-3.5 w-3.5" /></button>}
          </div>

          <footer className="mt-3 flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 text-xs text-[var(--text-2)]" aria-label="راهنمای وضعیت‌ها">
              {([
                ['done', 'کامل'], ['partial', 'نیمه‌کاره'], ['missed', 'انجام‌نشده'], ['empty', 'بدون ثبت'],
              ] as const).map(([status, label]) => (
                <span key={status} className="inline-flex items-center gap-1.5">
                  <span className="grid h-3.5 w-3.5 place-items-center rounded-[4px] border" style={{ background: HABIT_CELL_STYLE[status].background, borderColor: HABIT_CELL_STYLE[status].border, color: HABIT_CELL_STYLE[status].color }}>{status === 'done' ? <Check className="h-2.5 w-2.5" strokeWidth={3} /> : status === 'partial' ? <span aria-hidden="true" className="block h-2 w-2 rounded-full border-[1.5px] border-current bg-[linear-gradient(90deg,currentColor_50%,transparent_50%)]" /> : status === 'missed' ? <span aria-hidden="true" className="block h-[2px] w-2 rounded-full bg-current" /> : null}</span>
                  {label}
                </span>
              ))}
            </div>
            <span className="text-xs text-[var(--text-3)]"><Numeric value={recordedInWeek} variant="geo" /> ثبت در هفته</span>
          </footer>
          <p className="mt-2 text-xs leading-5 text-[var(--text-3)]">برای ثبت یا برداشتن وضعیت امروز، ردیف عادت را لمس کن.</p>
        </>
      )}
    </article>
  );
}

/* ---------------------------------------------------------------------------
   Analytics — a real sparkline of the activity index + week-over-week delta
   --------------------------------------------------------------------------- */

export function AnalyticsShowcase({
  series,
  comparison,
  onOpen,
  dense = false,
}: {
  series: DailyPoint[];
  comparison: WeekComparison;
  onOpen: () => void;
  dense?: boolean;
}) {
  const points = series.slice(-14);
  const chartId = useId().replace(/:/g, '');
  const animate = useMotionLevel() !== 'standard';
  const script = useNumeralScript();
  const focusTotal = points.reduce((sum, point) => sum + point.focusMinutes, 0);
  const metrics = [
    {
      key: 'focus', label: 'تمرکز', unit: durationParts(script, focusTotal).unit || 'دقیقه', color: 'var(--accent-fg)',
      total: focusTotal,
      values: points.map((point) => point.focusMinutes),
      format: (value: number) => durationParts(script, value).value,
    },
    {
      key: 'tasks', label: 'وظیفه', unit: 'کار', color: 'var(--accent-fg)',
      total: points.reduce((sum, point) => sum + point.tasksDone, 0),
      values: points.map((point) => point.tasksDone),
      format: (value: number) => String(Math.round(value)),
    },
    {
      key: 'habits', label: 'عادت', unit: 'بار', color: 'var(--accent-fg)',
      total: points.reduce((sum, point) => sum + point.habitsDone, 0),
      values: points.map((point) => point.habitsDone),
      format: (value: number) => String(Math.round(value)),
    },
  ].map((metric, index) => {
    const peak = Math.max(1, ...metric.values);
    const coords = metric.values.map((value, pointIndex) => ({
      x: metric.values.length > 1 ? 4 + (pointIndex / (metric.values.length - 1)) * 232 : 120,
      y: 34 - (value / peak) * 23,
    }));
    const line = buildSmoothPath(coords, 0.14);
    const area = coords.length ? `${line} L ${coords[coords.length - 1].x} 39 L ${coords[0].x} 39 Z` : '';
    return { ...metric, index, line, area };
  });
  const delta = comparison.deltaPercent;
  // Latin keeps the compact «1h 10m» (its unit is in the value); Persian names the unit.
  const focusSpoken = durationParts(script, focusTotal);
  const trendSummary = points.length
    ? `روند ۱۴ روز؛ مجموع تمرکز ${focusSpoken.value}${focusSpoken.unit ? ` ${focusSpoken.unit}` : ''}، ${digitsFor(script, metrics[1].total)} وظیفه و ${digitsFor(script, metrics[2].total)} بار انجام عادت`
    : 'هنوز داده‌ای برای روند دو هفته ثبت نشده است';

  return (
    <ShowcaseCard
      eyebrow="نبض دو هفته"
      title="روند دو هفته"
      meta={delta === null ? '۱۴ روز اخیر' : `${delta > 0 ? '+' : ''}${digitsFor(script, delta)}٪ نسبت به هفتهٔ قبل`}
      dense={dense}
      action={
        <button
          type="button"
          onClick={onOpen}
          aria-label="تحلیل کامل"
          className="grid h-11 min-w-11 place-items-center rounded-full border border-[var(--border)] text-[var(--text-2)] transition-colors hover:border-[var(--accent-fg)]/40 hover:text-[var(--accent-fg)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]"
        >
          <ArrowUpLeft className="h-3.5 w-3.5" />
        </button>
      }
    >
      <div className="relative overflow-hidden rounded-[18px] border border-[color-mix(in_srgb,var(--accent-fg)_18%,var(--border))] bg-[radial-gradient(ellipse_at_90%_0%,color-mix(in_srgb,var(--accent)_13%,transparent),transparent_50%),linear-gradient(150deg,color-mix(in_srgb,var(--surface-2)_72%,transparent),var(--surface-1)_72%)] p-2.5 shadow-[inset_0_1px_0_color-mix(in_srgb,var(--text)_8%,transparent),0_10px_28px_color-mix(in_srgb,var(--accent)_6%,transparent)] sm:p-3">
        <div aria-hidden="true" className="pointer-events-none absolute inset-x-4 top-0 h-px bg-gradient-to-r from-transparent via-[color-mix(in_srgb,var(--accent-fg)_45%,transparent)] to-transparent" />
        <div className="relative space-y-2">
          {metrics.map((metric) => {
            const areaGradient = `${chartId}-${metric.key}-area`;
            const lineGradient = `${chartId}-${metric.key}-line`;
            return (
              <div key={metric.key} className="group relative grid grid-cols-[minmax(0,1fr)_minmax(0,3.2fr)] items-center gap-2 overflow-hidden rounded-[13px] border border-[color-mix(in_srgb,var(--text)_7%,transparent)] bg-[linear-gradient(100deg,color-mix(in_srgb,var(--surface-2)_58%,transparent),color-mix(in_srgb,var(--surface-1)_72%,transparent))] px-2 py-1.5 shadow-[inset_0_1px_0_rgba(255,255,255,.035),0_3px_8px_rgba(0,0,0,.12)]">
                <div className="relative z-10 min-w-0">
                  <span className="block text-[11px] font-semibold text-[var(--text)]">{metric.label}</span>
                  <span className="mt-0.5 flex items-baseline gap-1 whitespace-nowrap">
                    <span style={{ color: metric.color }}><Numeric value={metric.format(metric.total)} variant="geo" className="text-[11px] font-bold" /></span>
                    <span className="text-[9px] text-[var(--text-3)]">{metric.unit} · ۱۴ روز</span>
                  </span>
                </div>
                <svg
                  viewBox="0 0 240 46"
                  className="relative z-10 h-[48px] w-full overflow-visible"
                  preserveAspectRatio="none"
                  role="img"
                  aria-label={`${metric.label}: ${metric.format(metric.total)} ${metric.unit} در ۱۴ روز`}
                  data-trend-series={metric.key}
                >
                  <defs>
                    <linearGradient id={areaGradient} x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stopColor={metric.color} stopOpacity=".37" />
                      <stop offset="100%" stopColor={metric.color} stopOpacity=".035" />
                    </linearGradient>
                    <linearGradient id={lineGradient} x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0%" stopColor={metric.color} stopOpacity=".64" />
                      <stop offset="100%" stopColor={metric.color} />
                    </linearGradient>
                  </defs>
                  <rect x="1" y="2" width="238" height="41" rx="8" fill={metric.color} fillOpacity=".035" />
                  {points.map((point, pointIndex) => {
                    const x = points.length > 1 ? 4 + (pointIndex / (points.length - 1)) * 232 : 120;
                    return <line key={point.dateKey} x1={x} x2={x} y1="4" y2="40" stroke={metric.color} strokeOpacity={pointIndex === 6 ? '.2' : '.055'} strokeWidth={pointIndex === 6 ? '1' : '.7'} />;
                  })}
                  {metric.area && <path d={metric.area} transform="translate(0 5)" fill={metric.color} fillOpacity=".08" />}
                  {metric.area && <path d={metric.area} transform="translate(0 2)" fill={metric.color} fillOpacity=".16" />}
                  {metric.area && <m.path d={metric.area} fill={`url(#${areaGradient})`} initial={animate ? { opacity: 0 } : false} animate={{ opacity: 1 }} transition={{ duration: animate ? 0.7 : 0, delay: animate ? metric.index * 0.09 : 0 }} />}
                  {metric.line && <m.path data-trend-line="true" d={metric.line} fill="none" stroke={`url(#${lineGradient})`} strokeWidth="2.1" strokeLinejoin="round" strokeLinecap="round" vectorEffect="non-scaling-stroke" initial={animate ? { pathLength: 0 } : false} animate={{ pathLength: 1 }} transition={{ duration: animate ? 0.85 : 0, delay: animate ? metric.index * 0.09 : 0, ease: [0.22, 1, 0.36, 1] }} />}
                  {points.length > 0 && <line x1="236" x2="236" y1="4" y2="40" stroke={metric.color} strokeWidth="1.5" strokeOpacity=".72" />}
                </svg>
                <span aria-hidden="true" className="pointer-events-none absolute bottom-0 end-0 h-px w-1/3 opacity-45" style={{ background: `linear-gradient(90deg, transparent, ${metric.color})` }} />
              </div>
            );
          })}
        </div>
        <div className="mt-2 flex items-center justify-between px-1 text-[10px] text-[var(--text-3)]" dir="ltr">
          <span dir="rtl">۱۴ روز پیش</span>
          <span className="flex items-center gap-1.5" dir="rtl"><span className="h-1.5 w-1.5 rounded-full bg-[var(--accent-fg)] shadow-[0_0_8px_var(--accent-fg)]" />امروز</span>
        </div>
        <p className="sr-only">{trendSummary}</p>
      </div>

      <div className="mt-2.5 grid grid-cols-3 gap-2 text-center">
        {[
          { label: 'تمرکز', value: durationParts(script, comparison.focusMinutes).value },
          { label: 'وظیفه', value: String(comparison.tasksDone) },
          { label: 'عادت', value: String(comparison.habitsDone) },
        ].map((stat) => (
          <div key={stat.label} className="rounded-xl border border-[var(--border)]/70 bg-[color-mix(in_srgb,var(--surface-2)_38%,transparent)] py-1.5">
            <Numeric value={stat.value} variant="geo" className="block text-[12px] font-bold text-[var(--text)]" />
            <span className="mt-0.5 block text-[9px] text-[var(--text-3)]">هفتهٔ جاری</span>
            <span className="sr-only">{stat.label}</span>
          </div>
        ))}
      </div>
    </ShowcaseCard>
  );
}

/* ---------------------------------------------------------------------------
   Calendar — the next five days, with their real load
   --------------------------------------------------------------------------- */

export function CalendarShowcase({
  upcoming,
  onOpen,
  dense = false,
}: {
  upcoming: { dateKey: string; tasks: { id: string; title: string }[] }[];
  onOpen: (dateKey: string) => void;
  dense?: boolean;
}) {
  const script = useNumeralScript();
  return (
    <ShowcaseCard
      eyebrow="پیش رو"
      title="پنج روز پیش‌رو"
      meta={`${digitsFor(script, upcoming.reduce((a, d) => a + d.tasks.length, 0))} وظیفه`}
      dense={dense}
    >
      <div className="grid grid-cols-5 gap-1">
        {upcoming.map((day, index) => {
          const j = dateKeyToJalaali(day.dateKey);
          const load = Math.min(3, day.tasks.length);
          return (
            <button
              key={day.dateKey}
              type="button"
              onClick={() => onOpen(day.dateKey)}
              className={`flex flex-col items-center gap-1 rounded-[10px] border py-2 transition-colors ${
                index === 0
                  ? 'border-[var(--accent)] bg-[color-mix(in_srgb,var(--accent)_14%,transparent)]'
                  : 'border-[var(--border)] hover:border-[var(--border-strong)]'
              }`}
            >
              <span className="text-[8.5px] text-[var(--text-3)]">
                {index === 0 ? 'امروز' : getJalaaliMonthName(j.jm).slice(0, 3)}
              </span>
              <Numeric
                value={j.jd}
                variant="display"
                className="text-[14px] font-bold text-[var(--text)]"
              />
              <span className="flex h-[4px] items-center gap-[2px]" aria-hidden="true">
                {Array.from({ length: load }).map((_, i) => (
                  <span key={i} className="h-[3px] w-[3px] rounded-full bg-[var(--accent-fg)]" />
                ))}
              </span>
            </button>
          );
        })}
      </div>
    </ShowcaseCard>
  );
}

/* ---------------------------------------------------------------------------
   Insight — one honest sentence about the user's own data
   --------------------------------------------------------------------------- */

export function InsightShowcase({
  insight,
  nextStep,
  onAction,
  onOpenAnalytics,
  dense = false,
}: {
  insight: Insight | null;
  /** What the data needs before an insight is allowed to speak. */
  nextStep: string;
  onAction: () => void;
  onOpenAnalytics: () => void;
  dense?: boolean;
}) {
  const countMatch = insight?.title.match(/^([\d۰-۹]+)\s+(.+)$/);
  const animate = useMotionLevel() !== 'standard';

  return (
    <article className={`home-insight-card rail relative isolate overflow-hidden ${dense ? 'p-3.5' : 'p-4 sm:p-5'}`} data-testid="insight-showcase">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10 bg-[radial-gradient(ellipse_at_95%_0%,color-mix(in_srgb,var(--accent)_18%,transparent),transparent_46%),linear-gradient(145deg,color-mix(in_srgb,var(--accent)_6%,var(--surface-1)),var(--surface-1)_65%)]" />
      <div aria-hidden="true" className="pointer-events-none absolute -end-9 -top-12 -z-10 h-36 w-36 rounded-full bg-[color-mix(in_srgb,var(--accent-fg)_12%,transparent)] blur-3xl" />
      <header className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <span className="grid h-8 w-8 place-items-center rounded-xl border border-[color-mix(in_srgb,var(--accent-fg)_25%,var(--border))] bg-[color-mix(in_srgb,var(--accent)_13%,transparent)]">
            <Sparkles className="h-4 w-4 text-[var(--accent-fg)]" />
          </span>
          <div>
            <span className="eyebrow block leading-none">بینش</span>
            <span className="mt-1 block text-[11px] text-[var(--text-3)]">بینش از داده‌های خودت</span>
          </div>
        </div>
        {insight?.evidence && <span className="max-w-[46%] truncate rounded-full border border-[var(--border)] bg-[color-mix(in_srgb,var(--surface-2)_50%,transparent)] px-2.5 py-1.5 text-[11px] text-[var(--text-2)]">{insight.evidence}</span>}
      </header>

      {insight ? (
        <>
          <div className={`mt-4 grid items-center gap-3 ${countMatch ? 'grid-cols-[56px_minmax(0,1fr)]' : 'grid-cols-[36px_minmax(0,1fr)]'}`}>
            {countMatch ? (
              <m.div initial={animate ? { opacity: 0, scale: 0.88, y: 5 } : false} animate={{ opacity: 1, scale: 1, y: 0 }} transition={{ duration: animate ? 0.48 : 0, ease: [0.22, 1, 0.36, 1] }} className="flex h-[58px] flex-col items-center justify-center rounded-[16px] border border-[color-mix(in_srgb,var(--accent-fg)_26%,var(--border))] bg-[linear-gradient(155deg,color-mix(in_srgb,var(--accent)_25%,var(--surface-2)),color-mix(in_srgb,var(--accent)_8%,var(--surface-1)))] shadow-[inset_0_1px_0_rgba(255,255,255,.09),0_8px_22px_color-mix(in_srgb,var(--accent)_16%,transparent)]">
                <Numeric value={countMatch[1]} variant="display" className="text-[27px] font-bold leading-none text-[var(--accent-fg)]" />
                <span className="mt-1 text-[10px] text-[var(--text-2)]">کار</span>
              </m.div>
            ) : (
              <span className="grid h-9 w-9 place-items-center rounded-xl bg-[color-mix(in_srgb,var(--accent)_13%,transparent)] text-[var(--accent-fg)]"><Sparkles className="h-4 w-4" /></span>
            )}
            <h2 className="text-[15px] font-bold leading-6 tracking-tight text-[var(--text)]">{countMatch ? countMatch[2] : insight.title}</h2>
          </div>
          <p className="mt-3 text-[12px] leading-[1.9] text-[var(--text-2)]">{insight.body}</p>
          {insight.action && (
            <button type="button" onClick={onAction} className="mt-3 flex min-h-11 w-full items-center justify-between gap-3 rounded-[13px] border border-[color-mix(in_srgb,var(--accent-fg)_24%,var(--border))] bg-[color-mix(in_srgb,var(--accent)_9%,transparent)] px-3 text-start text-[12px] font-semibold text-[var(--accent-fg)] transition-colors hover:bg-[color-mix(in_srgb,var(--accent)_15%,transparent)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]">
              <span>{insight.action.label}</span>
              <ArrowUpLeft className="h-4 w-4 shrink-0" />
            </button>
          )}
        </>
      ) : (
        <div className="mt-4 flex items-start gap-3 rounded-[14px] border border-[var(--border)] bg-[color-mix(in_srgb,var(--surface-2)_48%,transparent)] p-3">
          <span className="grid h-8 w-8 shrink-0 place-items-center rounded-xl bg-[color-mix(in_srgb,var(--accent)_13%,transparent)] text-[var(--accent-fg)]"><Sparkles className="h-4 w-4" /></span>
          <div className="min-w-0">
            <p className="text-[13px] font-semibold text-[var(--text)]">هنوز چیزی برای گفتن ندارم</p>
            <p className="mt-1 text-[11px] leading-5 text-[var(--text-2)]">{nextStep}</p>
            <button type="button" onClick={onOpenAnalytics} className="mt-2 flex min-h-11 items-center gap-2 text-[11px] font-semibold text-[var(--accent-fg)]">تحلیل کامل <ArrowUpLeft className="h-3.5 w-3.5" /></button>
          </div>
        </div>
      )}
    </article>
  );
}

/* ---------------------------------------------------------------------------
   Today's plan — measured capacity, reasons attached, nothing applied silently
   --------------------------------------------------------------------------- */

export function PlanShowcase({
  plan,
  onApply,
  onOpenTasks,
  dense = false,
}: {
  plan: DayPlan;
  onApply: () => void;
  onOpenTasks: () => void;
  dense?: boolean;
}) {
  const totalMinutes = plan.plannedMinutes;
  const capacity = Math.max(1, plan.capacityMinutes);
  const utilization = Math.min(100, Math.round((totalMinutes / capacity) * 100));
  const animate = useMotionLevel() !== 'standard';

  return (
    <article className={`home-plan-card rail relative isolate overflow-hidden ${dense ? 'p-3.5' : 'p-4 sm:p-5'}`} data-testid="plan-showcase">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10 bg-[radial-gradient(ellipse_at_5%_0%,color-mix(in_srgb,var(--accent)_11%,transparent),transparent_42%),linear-gradient(145deg,color-mix(in_srgb,var(--surface-2)_36%,var(--surface-1)),var(--surface-1)_58%)]" />
      <header className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <span className="grid h-9 w-9 place-items-center rounded-xl border border-[color-mix(in_srgb,var(--accent-fg)_22%,var(--border))] bg-[color-mix(in_srgb,var(--accent)_12%,transparent)] text-[var(--accent-fg)]"><Timer className="h-4 w-4" /></span>
          <div><span className="eyebrow block leading-none">ظرفیت روز</span><h2 className="mt-1 text-[15px] font-bold text-[var(--text)]">برنامهٔ امروز</h2></div>
        </div>
        <button type="button" onClick={onOpenTasks} className="min-h-11 min-w-11 rounded-xl px-2 text-[11px] font-semibold text-[var(--accent-fg)] transition-colors hover:bg-[color-mix(in_srgb,var(--accent)_10%,transparent)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]">همهٔ کارها</button>
      </header>

      <div className="mt-4 flex items-end justify-between gap-3">
        <div className="min-w-0">
          <p className="text-[11px] font-medium text-[var(--text-2)]">ظرفیت پیشنهادی امروز</p>
          <p className="mt-1 text-[11px] leading-5 text-[var(--text-3)]">{plan.capacityUnknown ? 'برای تخمین ظرفیت، چند جلسهٔ تمرکز دیگر ثبت کن.' : plan.capacityNote}</p>
        </div>
        <div className="shrink-0 text-end">
          <div className="flex items-baseline justify-end gap-1">
            <Numeric value={totalMinutes} variant="display" className="text-[25px] font-bold leading-none text-[var(--text)]" />
            <span className="text-[10px] text-[var(--text-3)]">دقیقه</span>
          </div>
          <span className="mt-1 block text-[10px] text-[var(--text-3)]">از <Numeric value={plan.capacityMinutes} variant="geo" /> دقیقه</span>
        </div>
      </div>
      <div className="mt-3 h-[7px] overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--text)_8%,transparent)]" role="progressbar" aria-label="ظرفیت زمان‌بندی‌شدهٔ امروز" aria-valuemin={0} aria-valuemax={100} aria-valuenow={utilization}>
        <m.span className="block h-full rounded-full bg-gradient-to-l from-[var(--accent)] via-[var(--accent-fg)] to-[color-mix(in_srgb,var(--accent-fg)_55%,white)] shadow-[0_0_14px_color-mix(in_srgb,var(--accent-fg)_38%,transparent)]" initial={animate ? { width: 0 } : false} animate={{ width: `${utilization}%` }} transition={{ duration: animate ? 0.75 : 0, ease: [0.22, 1, 0.36, 1] }} />
      </div>

      {plan.blocks.length === 0 ? (
        <button type="button" onClick={onOpenTasks} className="mt-4 flex min-h-12 w-full items-center justify-center rounded-xl border border-[var(--border)] text-[12px] text-[var(--text-2)]">کاری برای امروز ثبت نشده؛ افزودن وظیفه <ArrowUpLeft className="ms-2 h-4 w-4" /></button>
      ) : (
        <>
          <ol className="mt-4 space-y-2">
            {plan.blocks.map((block, index) => (
              <m.li key={block.taskId} initial={animate ? { opacity: 0, y: 7 } : false} animate={{ opacity: 1, y: 0 }} transition={{ delay: animate ? index * 0.055 : 0, duration: animate ? 0.35 : 0 }} className="relative grid grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-2.5 rounded-[14px] border border-[color-mix(in_srgb,var(--text)_7%,transparent)] bg-[color-mix(in_srgb,var(--surface-2)_42%,transparent)] px-2.5 py-2 shadow-[inset_0_1px_0_rgba(255,255,255,.035)]">
                <span className="grid h-8 w-8 place-items-center rounded-[11px] bg-[color-mix(in_srgb,var(--accent)_15%,transparent)] text-[11px] font-bold text-[var(--accent-fg)]"><Numeric value={index + 1} variant="geo" /></span>
                <span className="min-w-0"><span className="block truncate text-[12px] font-semibold text-[var(--text)]">{block.title}</span><span className="mt-0.5 block truncate text-[11px] leading-5 text-[var(--text-3)]">{block.reason}</span></span>
                <span className="rounded-lg bg-[color-mix(in_srgb,var(--surface-1)_72%,transparent)] px-2 py-1 text-[10px] text-[var(--text-2)]"><Numeric value={block.minutes} variant="geo" /> د</span>
              </m.li>
            ))}
          </ol>

          {plan.overflow.length > 0 && (
            <div className="mt-3 flex items-center gap-2.5 rounded-[14px] border border-[color-mix(in_srgb,var(--warning,var(--accent-fg))_28%,var(--border))] bg-[linear-gradient(100deg,color-mix(in_srgb,var(--warning,var(--accent-fg))_8%,transparent),color-mix(in_srgb,var(--surface-2)_55%,transparent))] p-3">
              <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl bg-[color-mix(in_srgb,var(--warning,var(--accent-fg))_14%,transparent)] text-[var(--accent-fg)]"><AlertCircle className="h-4 w-4" /></span>
              <span className="min-w-0 flex-1"><span className="block text-[12px] font-semibold text-[var(--text)]"><Numeric value={plan.overflow.length} variant="geo" /> کار بیرون از برنامه</span><span className="mt-1 block text-[11px] leading-5 text-[var(--text-2)]">به‌خاطر محدودیت زمان در برنامهٔ امروز جا نشده‌اند؛ چیزی حذف نشده است.</span></span>
              <button type="button" onClick={onOpenTasks} className="min-h-11 min-w-11 shrink-0 rounded-xl px-2.5 text-xs font-semibold text-[var(--accent-fg)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]">مرور</button>
            </div>
          )}

          <button type="button" onClick={onApply} className="mt-3 flex min-h-12 w-full items-center justify-center gap-2 rounded-[14px] border border-[color-mix(in_srgb,var(--accent-fg)_34%,var(--border))] bg-[linear-gradient(100deg,color-mix(in_srgb,var(--accent)_13%,transparent),color-mix(in_srgb,var(--accent-fg)_7%,transparent))] px-3 text-[12px] font-semibold text-[var(--accent-fg)] shadow-[inset_0_1px_0_rgba(255,255,255,.045)] transition-colors hover:bg-[color-mix(in_srgb,var(--accent)_17%,transparent)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]"><Timer className="h-4 w-4" />پیش‌نمایش زمان‌بندی<ArrowUpLeft className="h-3.5 w-3.5" /></button>
        </>
      )}
    </article>
  );
}
