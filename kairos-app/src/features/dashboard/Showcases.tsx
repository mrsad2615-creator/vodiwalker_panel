import { useId, useState, type CSSProperties } from 'react';
import { m } from 'framer-motion';
import { AlertCircle, ArrowUpLeft, Calendar, ChartLineUp, Check, Database, Flame, ListChecks, Sparkles, Timer } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { HabitIcon } from '@/components/ui/KairosMark';
import { getJalaaliMonthName, dateKeyToJalaali, formatJalaaliShort, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_FULL, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import type {
  DailyPoint,
  HabitMatrix,
  TaskBreakdown,
  WeekComparison,
} from '@/lib/homeMetrics';
import { buildSmoothPath } from '@/components/charts/geometry';
import { useMotionLevel } from '@/lib/useAppearance';
import { digitsFor, durationParts, useNumeralScript, type NumeralScript } from '@/lib/numeralScript';
import type { Insight } from '@/lib/insights';
import type { DayPlan } from '@/lib/planner';
import { HomeBlock } from './CommandCenter';

/* ---------------------------------------------------------------------------
   Home's data blocks (R33). Every one wears HomeBlock — the single Home shell —
   in its domain's tone (the hue of its orbit in the stage). The bodies differ
   because the questions differ: a measured ring of minutes, a three-state bar,
   a week matrix, small multiples, one sentence, a capacity plan.
   Time runs right-to-left in every chart, as in the stage's towers.
   --------------------------------------------------------------------------- */

/* ---------------------------------------------------------------------------
   Focus — today's real minutes against the goal, and the week behind them
   --------------------------------------------------------------------------- */

/** A day as a screen reader should say it («سه‌شنبه ۲ دی»), never the storage key. */
function spokenDay(script: NumeralScript, dateKey: string): string {
  return `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(dateKey)]} ${digitsFor(script, formatJalaaliShort(dateKey))}`;
}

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
  const script = useNumeralScript();
  const total = durationParts(script, minutes);
  const week = series.slice(-7);
  const max = Math.max(1, ...week.map((d) => d.focusMinutes));
  const scaleTop = Math.max(goalMinutes, max);
  const activeDays = week.filter((d) => d.focusMinutes > 0).length;
  const [selectedDayIndex, setSelectedDayIndex] = useState(-1);
  const selectedIndex = selectedDayIndex < 0 ? Math.max(0, week.length - 1) : Math.min(selectedDayIndex, Math.max(0, week.length - 1));
  const selectedDay = week[selectedIndex];
  const bestDay = week.reduce((best, day) => (day.focusMinutes > best.focusMinutes ? day : best), week[0]);
  // Where the goal line sits on the bars' scale (0–1 of the track height).
  const goalAt = Math.min(1, goalMinutes / scaleTop);

  return (
    <HomeBlock
      tone="focus"
      icon={Timer}
      className="hc-focus"
      eyebrow="تمرکز عمیق"
      title="تمرکز امروز"
      aside={
        <m.button
          type="button"
          onClick={onStart}
          whileTap={animate ? { scale: 0.97 } : undefined}
          transition={{ type: 'spring', stiffness: 420, damping: 28 }}
          className="hc-btn hc-btn--primary hc-btn--small"
        >
          <Timer className="h-4 w-4" aria-hidden="true" />
          شروع تمرکز
        </m.button>
      }
    >
      <div className="hc-focus__now">
        <div className="hc-focus__total">
          <Numeric value={total.value} variant="display" className="hc-focus__value" />
          <span className="hc-focus__unit">{total.unit ? `${total.unit} تمرکز ثبت‌شده` : 'تمرکز ثبت‌شده'}</span>
        </div>
        <div className="hc-meter" data-tone="focus">
          <m.span className="hc-meter__fill" initial={animate ? { width: 0 } : false} animate={{ width: `${pct}%` }} transition={{ duration: animate ? 0.9 : 0, ease: [0.22, 1, 0.36, 1] }} />
        </div>
        <p className="hc-focus__note">
          <Numeric value={pct} suffix="٪" className="hc-focus__pct" />
          <span>{minutes >= goalMinutes ? 'هدف امروز کامل شد' : <>تا هدف روزانه <Numeric value={Math.max(0, goalMinutes - minutes)} variant="geo" /> دقیقه مانده</>}</span>
        </p>
      </div>

      <div className="hc-sub hc-week">
        <div className="hc-sub__head">
          <span className="hc-sub__label">ریتم هفتگی، دقیقه در روز</span>
          <span className="hc-week__pick" aria-live="polite">
            <Numeric value={Math.round(selectedDay?.focusMinutes ?? 0)} variant="geo" className="hc-week__pick-value" />
            <span>{selectedDay ? (selectedIndex === week.length - 1 ? 'امروز' : 'روز انتخاب‌شده') : 'هفت روز گذشته'}</span>
          </span>
        </div>
        <div className="hc-week__plot" role="group" aria-label={`مقایسهٔ زمان تمرکز روزهای هفته؛ ${digitsFor(script, activeDays)} روز دارای تمرکز`} style={{ '--goal-at': goalAt.toFixed(3) } as CSSProperties}>
          <span className="hc-week__goal" aria-hidden="true"><span>هدف <Numeric value={goalMinutes} variant="geo" /></span></span>
          {week.map((day, index) => {
            const isSelected = index === selectedIndex;
            const isToday = index === week.length - 1;
            const height = day.focusMinutes > 0 ? Math.max(4, (day.focusMinutes / scaleTop) * 100) : 0;
            return (
              <button
                key={day.dateKey}
                type="button"
                className="hc-week__day"
                data-today={isToday ? 'true' : undefined}
                aria-pressed={isSelected}
                aria-label={`${spokenDay(script, day.dateKey)}: ${digitsFor(script, Math.round(day.focusMinutes))} دقیقه تمرکز${isToday ? '، امروز' : ''}`}
                onClick={() => setSelectedDayIndex(index)}
              >
                <span className="hc-week__track">
                  <m.span
                    className="hc-week__bar"
                    data-empty={height === 0 ? 'true' : undefined}
                    initial={animate ? { scaleY: 0 } : false}
                    animate={{ scaleY: 1 }}
                    transition={{ duration: animate ? 0.6 : 0, delay: animate ? 0.06 + index * 0.05 : 0, ease: [0.22, 1, 0.36, 1] }}
                    style={{ height: height === 0 ? undefined : `${height}%` }}
                  />
                </span>
                <span className="hc-week__label">{PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day.dateKey)]}</span>
              </button>
            );
          })}
        </div>
        <p className="hc-week__foot">
          <span><Numeric value={activeDays} variant="geo" /> روز با تمرکز</span>
          {bestDay && bestDay.focusMinutes > 0 ? <span>بهترین روز <Numeric value={Math.round(bestDay.focusMinutes)} variant="geo" /> دقیقه</span> : <span>شروع یک ریتم تازه</span>}
        </p>
      </div>
    </HomeBlock>
  );
}

/* ---------------------------------------------------------------------------
   Tasks — one honest three-state bar, the overdue alarm and the next three
   --------------------------------------------------------------------------- */

export function TasksShowcase({
  breakdown,
  nextTasks,
  onToggle,
  onOpenTask,
  onOpenAll,
  overdue = 0,
  dense = false,
}: {
  breakdown: TaskBreakdown;
  nextTasks: { id: string; title: string; dueTime: string | null }[];
  onToggle: (id: string) => void;
  onOpenTask: (id: string) => void;
  onOpenAll: () => void;
  /** Open tasks whose day has passed: the block's alarm row. */
  overdue?: number;
  dense?: boolean;
}) {
  const total = Math.max(1, breakdown.total);
  const script = useNumeralScript();
  const segments = [
    { id: 'done', value: breakdown.completed, label: 'انجام‌شده' },
    { id: 'doing', value: breakdown.inProgress, label: 'در جریان' },
    { id: 'todo', value: breakdown.todo, label: 'باقی' },
  ];

  return (
    <HomeBlock
      tone="tasks"
      icon={ListChecks}
      className="hc-tasks"
      eyebrow="برنامه‌ریز"
      title="وظایف"
      aside={
        <>
          <span className="hc-head__meta">{digitsFor(script, breakdown.total)} وظیفه</span>
          <button type="button" onClick={onOpenAll} aria-label="همهٔ وظایف" className="hc-link">همه</button>
        </>
      }
    >
      {overdue > 0 && (
        <button type="button" onClick={onOpenAll} className="hc-alert">
          <span className="hc-alert__icon" aria-hidden="true"><AlertCircle size={20} weight="duotone" /></span>
          <span className="min-w-0 flex-1">
            <span className="hc-alert__label">نیاز به رسیدگی</span>
            <span className="hc-alert__value">{digitsFor(script, overdue)} وظیفه عقب‌افتاده</span>
          </span>
          <ArrowUpLeft className="h-4 w-4 shrink-0" aria-hidden="true" />
        </button>
      )}

      <div className="hc-split" aria-hidden="true">
        {segments.map((s) => (s.value > 0 ? <span key={s.id} data-part={s.id} style={{ flexGrow: s.value / total }} /> : null))}
      </div>
      <ul className="hc-split__legend" aria-label="وضعیت وظایف">
        {segments.map((s) => (
          <li key={s.id} data-part={s.id}>
            <Numeric value={s.value} variant="geo" className="hc-split__value" />
            {s.label}
          </li>
        ))}
      </ul>

      {!dense && nextTasks.length > 0 && (
        <ul className="hc-tasks__list">
          {nextTasks.slice(0, 3).map((task) => (
            <li key={task.id}>
              <button type="button" onClick={() => onToggle(task.id)} aria-label={`تکمیل ${task.title}`} className="hc-tasks__check">
                <span aria-hidden="true"><Check className="h-3 w-3" strokeWidth={3} /></span>
              </button>
              <button type="button" onClick={() => onOpenTask(task.id)} className="hc-tasks__title">{task.title}</button>
              {task.dueTime && <Numeric value={task.dueTime} variant="geo" className="hc-tasks__time" />}
            </li>
          ))}
        </ul>
      )}
    </HomeBlock>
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
    background: 'linear-gradient(150deg,color-mix(in oklab,var(--m-habits,var(--accent-fg)) 82%,white),var(--m-habits,var(--accent)))',
    border: 'color-mix(in oklab,var(--m-habits,var(--accent-fg)) 72%,transparent)',
    color: 'var(--bg)',
  },
  partial: {
    background: 'linear-gradient(150deg,color-mix(in oklab,var(--m-habits,var(--accent-fg)) 30%,var(--surface-2)),color-mix(in oklab,var(--m-habits,var(--accent-fg)) 12%,var(--surface-1)))',
    border: 'color-mix(in oklab,var(--m-habits,var(--accent-fg)) 56%,var(--border))',
    color: 'var(--m-habits,var(--accent-fg))',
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

function HabitCellMark({ status }: { status: string }) {
  if (status === 'done') return <Check className="h-2.5 w-2.5" strokeWidth={3} />;
  if (status === 'partial') return <span aria-hidden="true" className="hc-cell-half" />;
  if (status === 'missed') return <span aria-hidden="true" className="hc-cell-miss" />;
  return null;
}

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
  const script = useNumeralScript();
  const todayIndex = Math.max(0, matrix.days.length - 1);
  const visibleRows = matrix.rows.slice(0, 5);
  const hiddenRows = Math.max(0, matrix.rows.length - visibleRows.length);
  const doneToday = matrix.rows.filter((row) => row.cells[todayIndex] === 'done').length;
  const completedInWeek = matrix.rows.reduce((sum, row) => sum + row.cells.filter((cell) => cell === 'done').length, 0);
  const recordedInWeek = matrix.rows.reduce((sum, row) => sum + row.cells.filter((cell) => cell !== 'empty').length, 0);
  const columns = `minmax(0,1fr) repeat(${matrix.days.length}, var(--cell))`;

  return (
    <HomeBlock
      tone="habits"
      icon={Flame}
      className="hc-habits"
      testId="habits-showcase"
      eyebrow="آیین روزانه"
      title="ریتم عادت‌ها"
      aside={
        <button type="button" onClick={onOpenAll} aria-label="همهٔ عادت‌ها" className="hc-link">
          همه <ArrowUpLeft className="h-3.5 w-3.5" />
        </button>
      }
    >
      {matrix.rows.length === 0 ? (
        <div className="hc-invite">
          <span className="hc-invite__icon" aria-hidden="true"><Sparkles size={20} weight="duotone" /></span>
          <div className="min-w-0 flex-1">
            <p className="hc-invite__title">برای عادت‌های کوچک جا باز کن</p>
            <p className="hc-invite__text">یک کار کوتاه و تکرارپذیر انتخاب کن تا ریتم هفتگی‌ات شکل بگیرد.</p>
          </div>
          <button type="button" onClick={onStart} className="hc-btn hc-btn--small">ساخت عادت</button>
        </div>
      ) : (
        <>
          <dl className="hc-readout">
            <div><dt>انجام امروز</dt><dd><Numeric value={doneToday} variant="display" /> <small>عادت</small></dd></div>
            <div><dt>زنجیره</dt><dd><Numeric value={matrix.bestStreak} variant="display" /> <small>روز</small></dd></div>
            <div><dt>این هفته</dt><dd><Numeric value={completedInWeek} variant="display" /> <small>بار</small></dd></div>
          </dl>

          <div className="hc-matrix">
            <div className="hc-matrix__days" style={{ gridTemplateColumns: columns }}>
              <span className="hc-matrix__corner">عادت</span>
              {matrix.days.map((day, index) => {
                const jalaali = dateKeyToJalaali(day);
                const isToday = index === todayIndex;
                return (
                  <span key={day} className="hc-matrix__day" data-today={isToday ? 'true' : undefined} aria-label={`${spokenDay(script, day)}${isToday ? '، امروز' : ''}`}>
                    <span>{PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day)]}</span>
                    <Numeric value={jalaali.jd} variant="geo" />
                  </span>
                );
              })}
            </div>

            <div className="hc-matrix__rows">
              {visibleRows.map((row, rowIndex) => {
                const todayStatus = row.cells[todayIndex] ?? 'empty';
                const weekDescription = row.cells.map((cell, index) => `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(matrix.days[index] ?? matrix.days[matrix.days.length - 1])]}: ${HABIT_STATUS_LABEL[cell]}`).join('؛ ');
                return (
                  <m.button
                    key={row.habitId}
                    type="button"
                    onClick={() => onToggle?.(row.habitId)}
                    disabled={!onToggle}
                    aria-pressed={row.trackingMode === 'quantitative' ? undefined : todayStatus === 'done'}
                    aria-label={`${row.name}؛ امروز ${HABIT_STATUS_LABEL[todayStatus]}؛ برای تغییر ثبت امروز انتخاب کن`}
                    aria-describedby={`habit-week-summary-${rowIndex}`}
                    initial={animate ? { opacity: 0, y: 4 } : false}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{ duration: animate ? 0.28 : 0, delay: animate ? rowIndex * 0.04 : 0 }}
                    whileTap={animate && onToggle ? { scale: 0.99 } : undefined}
                    className="hc-matrix__row"
                    style={{ gridTemplateColumns: columns }}
                  >
                    <span className="hc-matrix__name">
                      <HabitIcon name={row.icon} className="h-4 w-4 shrink-0 max-[360px]:hidden" color={row.accentColor} />
                      <span className="min-w-0 flex-1 text-start">
                        <span className="hc-matrix__title">{row.name}</span>
                        {row.trackingMode === 'quantitative' && <span className="hc-matrix__qty"><Numeric value={row.todayValue} variant="geo" /> / <Numeric value={row.targetValue} variant="geo" /> {row.unit}</span>}
                      </span>
                    </span>
                    {row.cells.map((cell, cellIndex) => {
                      const style = HABIT_CELL_STYLE[cell];
                      return (
                        <span key={`${row.habitId}-${matrix.days[cellIndex]}`} data-testid="habit-cell" role="img" aria-label={`${spokenDay(script, matrix.days[cellIndex])}: ${HABIT_STATUS_LABEL[cell]}`} className="hc-cell" data-today={cellIndex === todayIndex ? 'true' : undefined} style={{ background: style.background, borderColor: style.border, color: style.color }}>
                          <HabitCellMark status={cell} />
                        </span>
                      );
                    })}
                    <span id={`habit-week-summary-${rowIndex}`} className="sr-only">هفت روز: {weekDescription}. برای ثبت وضعیت امروز، ردیف را فعال کن.</span>
                  </m.button>
                );
              })}
            </div>

            {hiddenRows > 0 && <button type="button" onClick={onOpenAll} className="hc-matrix__more">نمایش <Numeric value={hiddenRows} variant="geo" /> عادت دیگر <ArrowUpLeft className="h-3.5 w-3.5" /></button>}
          </div>

          <footer className="hc-matrix__legend">
            <span className="hc-matrix__keys" aria-label="راهنمای وضعیت‌ها">
              {([
                ['done', 'کامل'], ['partial', 'نیمه‌کاره'], ['missed', 'انجام‌نشده'], ['empty', 'بدون ثبت'],
              ] as const).map(([status, label]) => (
                <span key={status}>
                  <span className="hc-cell hc-cell--key" style={{ background: HABIT_CELL_STYLE[status].background, borderColor: HABIT_CELL_STYLE[status].border, color: HABIT_CELL_STYLE[status].color }}><HabitCellMark status={status} /></span>
                  {label}
                </span>
              ))}
            </span>
            <span><Numeric value={recordedInWeek} variant="geo" /> ثبت در هفته</span>
          </footer>
          <p className="hc-hint">برای ثبت یا برداشتن وضعیت امروز، ردیف عادت را لمس کن.</p>
        </>
      )}
    </HomeBlock>
  );
}

/* ---------------------------------------------------------------------------
   Analytics — a real sparkline of the activity index + week-over-week delta
   --------------------------------------------------------------------------- */

export function AnalyticsShowcase({
  series,
  comparison,
  onOpen,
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
  const sum = (values: number[]) => values.reduce((acc, value) => acc + value, 0);
  const focusTotal = sum(points.map((point) => point.focusMinutes));
  const metrics = [
    {
      key: 'focus', label: 'تمرکز', color: 'var(--m-focus, var(--accent-fg))',
      values: points.map((point) => point.focusMinutes),
      format: (value: number) => durationParts(script, value).value,
      unitOf: (value: number) => durationParts(script, value).unit,
    },
    {
      key: 'tasks', label: 'وظیفه', color: 'var(--m-tasks, var(--accent-fg))',
      values: points.map((point) => point.tasksDone),
      format: (value: number) => String(Math.round(value)),
      unitOf: () => 'کار',
    },
    {
      key: 'habits', label: 'عادت', color: 'var(--m-habits, var(--accent-fg))',
      values: points.map((point) => point.habitsDone),
      format: (value: number) => String(Math.round(value)),
      unitOf: () => 'بار',
    },
  ].map((metric, index) => {
    const total = sum(metric.values);
    // The same two windows as the delta above: the last seven days and the seven before.
    const thisWeek = sum(metric.values.slice(-7));
    const lastWeek = metric.values.length > 7 ? sum(metric.values.slice(-14, -7)) : null;
    const peak = Math.max(1, ...metric.values);
    // Right-to-left like every other chart on Home: the oldest day at the right, today at the left.
    const coords = metric.values.map((value, pointIndex) => ({
      x: metric.values.length > 1 ? 236 - (pointIndex / (metric.values.length - 1)) * 232 : 120,
      y: 34 - (value / peak) * 23,
    }));
    const line = buildSmoothPath(coords, 0.14);
    const area = coords.length ? `${line} L ${coords[coords.length - 1].x} 39 L ${coords[0].x} 39 Z` : '';
    const last = coords[coords.length - 1] ?? null;
    return { ...metric, index, total, thisWeek, lastWeek, line, area, last };
  });
  const delta = comparison.deltaPercent;
  // Latin keeps the compact «1h 10m» (its unit is in the value); Persian names the unit.
  const focusSpoken = durationParts(script, focusTotal);
  const trendSummary = points.length
    ? `روند ۱۴ روز؛ مجموع تمرکز ${focusSpoken.value}${focusSpoken.unit ? ` ${focusSpoken.unit}` : ''}، ${digitsFor(script, metrics[1].total)} وظیفه و ${digitsFor(script, metrics[2].total)} بار انجام عادت`
    : 'هنوز داده‌ای برای روند دو هفته ثبت نشده است';

  return (
    <HomeBlock
      icon={ChartLineUp}
      className="hc-trends"
      eyebrow="نبض دو هفته"
      title="روند دو هفته"
      aside={
        <button type="button" onClick={onOpen} aria-label="تحلیل کامل" className="hc-icon-btn hc-icon-btn--ring">
          <ArrowUpLeft className="h-4 w-4" />
        </button>
      }
    >
      <p className="hc-trends__delta" data-sign={delta === null ? 'none' : delta > 0 ? 'up' : delta < 0 ? 'down' : 'flat'}>
        {delta === null ? '۱۴ روز اخیر' : `${delta > 0 ? '+' : ''}${digitsFor(script, delta)}٪ نسبت به هفتهٔ قبل`}
      </p>
      <div className="hc-trends__rows">
        {metrics.map((metric) => {
          const areaGradient = `${chartId}-${metric.key}-area`;
          return (
            <div key={metric.key} className="hc-trends__row" style={{ '--line': metric.color } as CSSProperties}>
              <div className="hc-trends__label">
                <span className="hc-trends__name">{metric.label}</span>
                <span className="hc-trends__total">
                  <Numeric value={metric.format(metric.thisWeek)} variant="geo" />
                  {metric.unitOf(metric.thisWeek) && <small> {metric.unitOf(metric.thisWeek)}</small>}
                </span>
                {metric.lastWeek !== null && (
                  <span className="hc-trends__prev">
                    هفتهٔ قبل <Numeric value={metric.format(metric.lastWeek)} variant="geo" />
                    {metric.unitOf(metric.lastWeek) !== metric.unitOf(metric.thisWeek) ? ` ${metric.unitOf(metric.lastWeek)}` : ''}
                  </span>
                )}
              </div>
              <div className="hc-trends__plot">
              <svg
                viewBox="0 0 240 46"
                className="hc-trends__chart"
                preserveAspectRatio="none"
                role="img"
                aria-label={`${metric.label} در ۱۴ روز: ${digitsFor(script, metric.format(metric.total))} ${metric.unitOf(metric.total)}؛ این هفته ${digitsFor(script, metric.format(metric.thisWeek))}${metric.lastWeek !== null ? `، هفتهٔ قبل ${digitsFor(script, metric.format(metric.lastWeek))}` : ''}`}
                data-trend-series={metric.key}
              >
                <defs>
                  <linearGradient id={areaGradient} x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stopColor={metric.color} stopOpacity=".34" />
                    <stop offset="100%" stopColor={metric.color} stopOpacity="0" />
                  </linearGradient>
                </defs>
                {points.length > 7 && <line x1="120" x2="120" y1="3" y2="41" stroke={metric.color} strokeOpacity=".22" strokeWidth="1" strokeDasharray="2 3" vectorEffect="non-scaling-stroke" />}
                {metric.area && <m.path d={metric.area} fill={`url(#${areaGradient})`} initial={animate ? { opacity: 0 } : false} animate={{ opacity: 1 }} transition={{ duration: animate ? 0.6 : 0, delay: animate ? metric.index * 0.08 : 0 }} />}
                {metric.line && <m.path data-trend-line="true" d={metric.line} fill="none" stroke={metric.color} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" vectorEffect="non-scaling-stroke" initial={animate ? { pathLength: 0 } : false} animate={{ pathLength: 1 }} transition={{ duration: animate ? 0.8 : 0, delay: animate ? metric.index * 0.08 : 0, ease: [0.22, 1, 0.36, 1] }} />}
              </svg>
              {metric.last && <span className="hc-trends__now" aria-hidden="true" style={{ top: `${(metric.last.y / 46) * 100}%` }} />}
              </div>
            </div>
          );
        })}
      </div>
      <div className="hc-trends__axis" aria-hidden="true">
        <span>هفتهٔ قبل</span>
        <span className="hc-trends__today">این هفته</span>
      </div>
      <p className="sr-only">{trendSummary}</p>

    </HomeBlock>
  );
}

/* ---------------------------------------------------------------------------
   Calendar — the next five days, with their real load
   --------------------------------------------------------------------------- */

export function CalendarShowcase({
  upcoming,
  onOpen,
}: {
  upcoming: { dateKey: string; tasks: { id: string; title: string }[] }[];
  onOpen: (dateKey: string) => void;
  dense?: boolean;
}) {
  const script = useNumeralScript();
  return (
    <HomeBlock
      icon={Calendar}
      className="hc-days"
      eyebrow="پیش رو"
      title="پنج روز پیش‌رو"
      aside={<span className="hc-head__meta">{digitsFor(script, upcoming.reduce((a, d) => a + d.tasks.length, 0))} وظیفه</span>}
    >
      <div className="hc-days__grid">
        {upcoming.map((day, index) => {
          const j = dateKeyToJalaali(day.dateKey);
          const load = Math.min(3, day.tasks.length);
          return (
            <button key={day.dateKey} type="button" onClick={() => onOpen(day.dateKey)} className="hc-days__day" data-today={index === 0 ? 'true' : undefined}>
              <span className="hc-days__month">{index === 0 ? 'امروز' : getJalaaliMonthName(j.jm)}</span>
              <Numeric value={j.jd} variant="display" className="hc-days__num" />
              <span className="hc-days__load" aria-hidden="true">
                {[0, 1, 2].map((i) => <span key={i} data-on={i < load ? 'true' : undefined} />)}
              </span>
              <span className="sr-only">، {digitsFor(script, day.tasks.length)} وظیفه</span>
            </button>
          );
        })}
      </div>
    </HomeBlock>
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
}: {
  insight: Insight | null;
  /** What the data needs before an insight is allowed to speak. */
  nextStep: string;
  onAction: () => void;
  onOpenAnalytics: () => void;
  dense?: boolean;
}) {
  const script = useNumeralScript();
  // «۲ وظیفه بارها…»: the leading number is the headline's subject, so it is set large.
  const lead = insight?.title.match(/^([\d۰-۹]+)\s+(.+)$/);
  return (
    <HomeBlock
      icon={Sparkles}
      className="hc-insight"
      testId="insight-showcase"
      eyebrow="بینش از داده‌های خودت"
      title={insight ? (lead ? <><Numeric value={lead[1]} variant="display" className="hc-insight__num" /> {digitsFor(script, lead[2])}</> : digitsFor(script, insight.title)) : 'هنوز چیزی برای گفتن ندارم'}
    >
      {insight ? (
        <>
          <p className="hc-insight__body">{digitsFor(script, insight.body)}</p>
          {insight.evidence && (
            <p className="hc-insight__evidence">
              <Database size={14} weight="duotone" className="shrink-0" aria-hidden="true" />
              {/* « · » beside Persian digits reads as a zero; a comma does not. */}
              {digitsFor(script, insight.evidence.replace(/\s+·\s+/g, '، '))}
            </p>
          )}
          {insight.action && (
            <button type="button" onClick={onAction} className="hc-btn hc-btn--wide">
              <span className="flex-1 text-start">{insight.action.label}</span>
              <ArrowUpLeft className="h-4 w-4 shrink-0" aria-hidden="true" />
            </button>
          )}
        </>
      ) : (
        <>
          <p className="hc-insight__body">{digitsFor(script, nextStep)}</p>
          <button type="button" onClick={onOpenAnalytics} className="hc-link hc-link--flush">تحلیل کامل <ArrowUpLeft className="h-3.5 w-3.5" aria-hidden="true" /></button>
        </>
      )}
    </HomeBlock>
  );
}

/* ---------------------------------------------------------------------------
   Today's plan — measured capacity, reasons attached, nothing applied silently.
   It lives inside the timeline (a part of the day's clock, not a card on a card).
   --------------------------------------------------------------------------- */

export function PlanShowcase({
  plan,
  onApply,
  onOpenTasks,
}: {
  plan: DayPlan;
  onApply: () => void;
  onOpenTasks: () => void;
  dense?: boolean;
}) {
  const titleId = useId();
  const totalMinutes = plan.plannedMinutes;
  const capacity = Math.max(1, plan.capacityMinutes);
  const utilization = Math.min(100, Math.round((totalMinutes / capacity) * 100));
  const animate = useMotionLevel() !== 'standard';
  const script = useNumeralScript();

  return (
    <section className="hc-sub hc-plan" data-testid="plan-showcase" aria-labelledby={titleId}>
      <div className="hc-sub__head">
        <div className="min-w-0">
          <span className="hc-sub__label">ظرفیت روز</span>
          <h3 id={titleId} className="hc-sub__title">برنامهٔ امروز</h3>
        </div>
        <button type="button" onClick={onOpenTasks} className="hc-link">همهٔ کارها</button>
      </div>

      <div className="hc-plan__cap">
        <p className="hc-plan__note">{plan.capacityUnknown ? 'برای تخمین ظرفیت، چند جلسهٔ تمرکز دیگر ثبت کن.' : digitsFor(script, plan.capacityNote)}</p>
        <p className="hc-plan__figure">
          <Numeric value={totalMinutes} variant="display" className="hc-plan__value" />
          <span>از <Numeric value={plan.capacityMinutes} variant="geo" /> دقیقه</span>
        </p>
      </div>
      <div className="hc-meter" role="progressbar" aria-label="ظرفیت زمان‌بندی‌شدهٔ امروز" aria-valuemin={0} aria-valuemax={100} aria-valuenow={utilization}>
        <m.span className="hc-meter__fill" initial={animate ? { width: 0 } : false} animate={{ width: `${utilization}%` }} transition={{ duration: animate ? 0.75 : 0, ease: [0.22, 1, 0.36, 1] }} />
      </div>

      {plan.blocks.length === 0 ? (
        <button type="button" onClick={onOpenTasks} className="hc-empty hc-empty--action">کاری برای امروز ثبت نشده؛ افزودن وظیفه <ArrowUpLeft className="ms-auto h-4 w-4" aria-hidden="true" /></button>
      ) : (
        <>
          <ol className="hc-plan__list">
            {plan.blocks.map((block, index) => (
              <li key={block.taskId}>
                <span className="hc-plan__rank"><Numeric value={index + 1} variant="geo" /></span>
                <span className="min-w-0 flex-1">
                  <span className="hc-plan__title">{block.title}</span>
                  <span className="hc-plan__reason">{digitsFor(script, block.reason)}</span>
                </span>
                <span className="hc-plan__min"><Numeric value={block.minutes} variant="geo" /> دقیقه</span>
              </li>
            ))}
          </ol>

          {plan.overflow.length > 0 && (
            <div className="hc-plan__overflow">
              <AlertCircle size={18} weight="duotone" className="shrink-0" aria-hidden="true" />
              <span className="min-w-0 flex-1">
                <span className="hc-plan__title"><Numeric value={plan.overflow.length} variant="geo" /> کار بیرون از برنامه</span>
                <span className="hc-plan__reason">به‌خاطر محدودیت زمان در برنامهٔ امروز جا نشده‌اند؛ چیزی حذف نشده است.</span>
              </span>
              <button type="button" onClick={onOpenTasks} className="hc-link">مرور</button>
            </div>
          )}

          <button type="button" onClick={onApply} className="hc-btn hc-btn--wide">
            <Timer className="h-4 w-4" aria-hidden="true" />پیش‌نمایش زمان‌بندی
          </button>
        </>
      )}
    </section>
  );
}
