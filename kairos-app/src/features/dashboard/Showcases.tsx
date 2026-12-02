import type { ReactNode } from 'react';
import { motion } from 'framer-motion';
import { ArrowUpLeft, Check, Flame, Sparkles, Timer } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { HabitIcon } from '@/components/ui/KairosMark';
import { getJalaaliMonthName, dateKeyToJalaali } from '@/lib/date';
import { formatDurationShort } from '@/lib/format';
import type {
  DailyPoint,
  HabitMatrix,
  TaskBreakdown,
  WeekComparison,
} from '@/lib/homeMetrics';
import { buildSmoothPath } from '@/components/charts/geometry';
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
  dense = false,
}: {
  minutes: number;
  goalMinutes: number;
  series: DailyPoint[];
  onStart: () => void;
  dense?: boolean;
}) {
  const pct = Math.min(100, Math.round((minutes / Math.max(1, goalMinutes)) * 100));
  const R = 30;
  const C = 2 * Math.PI * R;
  const week = series.slice(-7);
  const max = Math.max(1, ...week.map((d) => d.focusMinutes));
  const activeDays = week.filter((d) => d.focusMinutes > 0).length;
  const bestDay = week.reduce((best, day) => (day.focusMinutes > best.focusMinutes ? day : best), week[0]);

  return (
    <ShowcaseCard
      eyebrow="FOCUS"
      title="تمرکز امروز"
      meta={`هدف ${goalMinutes} دقیقه`}
      dense={dense}
      action={
        <motion.button
          type="button"
          onClick={onStart}
          whileTap={{ scale: 0.94 }}
          whileHover={{ scale: 1.03 }}
          transition={{ type: 'spring', stiffness: 420, damping: 26 }}
          className="flex min-h-11 items-center gap-1 rounded-full border border-[var(--accent-fg)]/40 px-2.5 py-2 text-[10px] font-semibold text-[var(--accent-fg)]"
        >
          <Timer className="h-3 w-3" />
          شروع
        </motion.button>
      }
    >
      <div className="flex items-center gap-3">
        {/* The ring is the only circular thing on the board, and it fills with the
            animation rather than appearing full: motion is the meaning. */}
        <div className="relative h-[78px] w-[78px] shrink-0">
          <svg viewBox="0 0 78 78" className="h-full w-full -rotate-90">
            <defs>
              <linearGradient id="showcase-focus-ring" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0%" stopColor="var(--accent-fg)" />
                <stop offset="100%" stopColor="var(--accent)" />
              </linearGradient>
            </defs>
            <circle cx="39" cy="39" r={R} fill="none" stroke="var(--border-strong)" strokeWidth="3" />
            <motion.circle
              cx="39"
              cy="39"
              r={R}
              fill="none"
              stroke="url(#showcase-focus-ring)"
              strokeWidth="3.4"
              strokeLinecap="round"
              strokeDasharray={C}
              initial={{ strokeDashoffset: C }}
              animate={{ strokeDashoffset: C * (1 - pct / 100) }}
              transition={{ duration: 0.9, ease: [0.22, 1, 0.36, 1] }}
            />
          </svg>
          <div className="absolute inset-0 flex flex-col items-center justify-center">
            <Numeric
              value={formatDurationShort(minutes)}
              variant="display"
              className="text-[15px] font-bold text-[var(--text)]"
            />
            <Numeric value={pct} suffix="%" className="text-[8.5px] text-[var(--text-3)]" />
          </div>
        </div>

        <div className="min-w-0 flex-1">
          {dense ? (
            <p className="text-[10px] leading-4 text-[var(--text-3)]">
              <Numeric value={activeDays} variant="geo" /> روز فعال در هفتهٔ گذشته
            </p>
          ) : (
            <>
              <div className="flex h-[42px] items-end gap-[3px]">
                {week.map((day, index) => {
                  const height = Math.max(6, Math.round((day.focusMinutes / max) * 100));
                  const isToday = index === week.length - 1;
                  return (
                    <motion.span
                      key={day.dateKey}
                      title={`${day.dateKey} · ${Math.round(day.focusMinutes)} دقیقه`}
                      initial={{ height: 4, opacity: 0.3 }}
                      animate={{ height: `${day.focusMinutes === 0 ? 6 : height}%`, opacity: 1 }}
                      transition={{
                        delay: 0.05 + index * 0.05,
                        type: 'spring',
                        stiffness: 260,
                        damping: 24,
                      }}
                      className="flex-1 rounded-[3px]"
                      style={{
                        background:
                          day.focusMinutes === 0
                            ? 'var(--border-strong)'
                            : isToday
                            ? 'var(--accent)'
                            : 'color-mix(in srgb, var(--accent-fg) 45%, transparent)',
                      }}
                    />
                  );
                })}
              </div>
              <p className="mt-1.5 flex items-center justify-between text-[9px] text-[var(--text-3)]">
                <span>۷ روز گذشته · دقیقه</span>
                {bestDay && bestDay.focusMinutes > 0 && (
                  <span className="num-geo">
                    اوج <Numeric value={Math.round(bestDay.focusMinutes)} variant="geo" /> دقیقه
                  </span>
                )}
              </p>
            </>
          )}
        </div>
      </div>

      {!dense && (
        <div className="mt-2.5 flex items-center gap-2 border-t border-[var(--border)] pt-2">
          <div className="h-1 flex-1 overflow-hidden rounded-full bg-[var(--border)]">
            <motion.span
              className="block h-full rounded-full"
              style={{ background: 'var(--accent)' }}
              initial={{ width: 0 }}
              animate={{ width: `${pct}%` }}
              transition={{ duration: 0.8, ease: [0.22, 1, 0.36, 1] }}
            />
          </div>
          <span className="shrink-0 text-[9px] text-[var(--text-3)]">
            {minutes >= goalMinutes ? 'هدف امروز کامل شد' : `${goalMinutes - minutes} دقیقه تا هدف`}
          </span>
        </div>
      )}
    </ShowcaseCard>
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
  const segments = [
    { id: 'done', value: breakdown.completed, color: 'var(--accent)' },
    { id: 'doing', value: breakdown.inProgress, color: 'color-mix(in srgb, var(--accent) 55%, transparent)' },
    { id: 'todo', value: breakdown.todo, color: 'var(--border-strong)' },
  ];

  return (
    <ShowcaseCard
      eyebrow="PLANNER"
      title="وظایف"
      meta={`${breakdown.total} فعال`}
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

const CELL_STYLE: Record<string, { bg: string; border: string }> = {
  done: { bg: 'var(--accent)', border: 'transparent' },
  partial: { bg: 'color-mix(in srgb, var(--accent) 38%, transparent)', border: 'transparent' },
  missed: { bg: 'transparent', border: 'color-mix(in srgb, var(--danger) 55%, transparent)' },
  empty: { bg: 'var(--surface-input)', border: 'var(--border)' },
};

export function HabitsShowcase({
  matrix,
  onOpenAll,
  onStart,
  onToggle,
  dense = false,
}: {
  matrix: HabitMatrix;
  onOpenAll: () => void;
  onStart: () => void;
  /** Logs today's habit straight from the board — the rail is a control, not a diagram. */
  onToggle?: (habitId: string) => void;
  dense?: boolean;
}) {
  const rows = matrix.rows.slice(0, dense ? 3 : 5);
  const hidden = matrix.rows.length - rows.length;
  const rail = matrix.rows;

  return (
    <ShowcaseCard
      eyebrow="RITUALS"
      title="عادت‌ها"
      meta={`${matrix.rows.reduce((sum, row) => sum + row.cells.filter((cell) => cell === 'done').length, 0).toLocaleString('fa-IR')} ثبت کامل در ۷ روز گذشته`}
      dense={dense}
      action={
        <button
          type="button"
          onClick={onOpenAll}
          className="min-h-11 min-w-11 px-2 text-[10px] font-medium text-[var(--accent-fg)]"
        >
          همه
        </button>
      }
    >
      {matrix.rows.length === 0 ? (
        <button type="button" onClick={onStart} className="text-[10.5px] text-[var(--text-3)]">
          هنوز عادتی نساخته‌ای؛ اولین عادت را بساز.
        </button>
      ) : (
        <>
          {/* Horizontal rail: one card per habit, today's state on its face, a
              single tap to log it. Scrolls sideways instead of growing tall. */}
          <div className="-mx-1 flex snap-x snap-mandatory gap-1.5 overflow-x-auto px-1 pb-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
            {rail.map((row, index) => {
              const todayCell = row.cells[row.cells.length - 1];
              const done = todayCell === 'done';
              return (
                <motion.button
                  key={row.habitId}
                  type="button"
                  onClick={() => onToggle?.(row.habitId)}
                  disabled={!onToggle}
                  aria-pressed={row.trackingMode === 'quantitative' ? undefined : done}
                  aria-label={row.trackingMode === 'quantitative'
                    ? `${row.name} — ${row.todayValue} از ${row.targetValue} ${row.unit || ''}؛ ${done ? 'برداشتن ثبت امروز' : 'افزودن یک گام'}`
                    : `${row.name} — ${done ? 'انجام شد' : 'ثبت نشده'}`}
                  initial={{ opacity: 0, y: 6 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: index * 0.04, type: 'spring', stiffness: 300, damping: 26 }}
                  whileTap={{ scale: 0.95 }}
                  className={`relative flex w-[104px] shrink-0 snap-start flex-col gap-1.5 rounded-[12px] border p-2 text-start transition-colors ${
                    done
                      ? 'border-[var(--accent-fg)]/50 bg-[color-mix(in_srgb,var(--accent)_16%,transparent)]'
                      : 'border-[var(--border)] bg-[var(--surface-1)]'
                  }`}
                >
                  <div className="flex items-center gap-1.5">
                    <span
                      className={`grid h-5 w-5 shrink-0 place-items-center rounded-full ${
                        done ? 'bg-[var(--accent)] text-[var(--accent-on)]' : 'bg-[var(--surface-2)]'
                      }`}
                    >
                      {done ? (
                        <Check className="h-3 w-3" strokeWidth={3} />
                      ) : (
                        <HabitIcon
                          name={row.icon}
                          className="h-3 w-3 text-[var(--text-2)]"
                          color={row.accentColor}
                        />
                      )}
                    </span>
                    <span className="min-w-0 flex-1 truncate text-[10px] font-medium text-[var(--text)]">
                      {row.name}
                    </span>
                  </div>

                  {row.trackingMode === 'quantitative' && <span className="text-[10px] text-[var(--text-2)]"><bdi>{row.todayValue} / {row.targetValue}</bdi> {row.unit}</span>}
                  <div className="flex items-center gap-[3px]">
                    {row.cells.map((cell, cellIndex) => {
                      const isToday = cellIndex === row.cells.length - 1;
                      return (
                        <motion.span
                          key={`${row.habitId}-dot-${cellIndex}`}
                          initial={{ scale: 0.6, opacity: 0.4 }}
                          animate={{ scale: 1, opacity: 1 }}
                          transition={{ delay: 0.1 + cellIndex * 0.03 }}
                          className="h-[6px] flex-1 rounded-full"
                          style={{
                            background:
                              cell === 'done'
                                ? 'var(--accent)'
                                : cell === 'partial'
                                ? 'color-mix(in srgb, var(--accent) 45%, transparent)'
                                : 'var(--border-strong)',
                            outline: isToday ? '1px solid var(--accent-fg)' : 'none',
                            outlineOffset: '1px',
                          }}
                        />
                      );
                    })}
                  </div>
                </motion.button>
              );
            })}
          </div>

          {/* The same week as a matrix: density is easier to read than it is to count. */}
          <div className="mt-2 flex items-center gap-2">
            <div className="min-w-0 flex-1">
              {rows.map((row) => (
                <div key={row.habitId} className="flex items-center gap-1.5 py-[3px]">
                  <HabitIcon
                    name={row.icon}
                    className="h-3 w-3 shrink-0 text-[var(--text-3)]"
                    color={row.accentColor}
                  />
                  <span className="min-w-0 flex-1 truncate text-[10px] text-[var(--text-2)]">
                    {row.name}
                  </span>
                  <div className="flex shrink-0 items-center gap-[3px]">
                    {row.cells.map((cell, index) => {
                      const isToday = index === row.cells.length - 1;
                      return (
                        <span
                          key={`${row.habitId}-${index}`}
                          data-testid="habit-cell"
                          className="h-[13px] w-[13px] rounded-[3px] border"
                          style={{
                            background: CELL_STYLE[cell].bg,
                            borderColor: isToday ? 'var(--accent-fg)' : CELL_STYLE[cell].border,
                          }}
                          aria-hidden="true"
                        />
                      );
                    })}
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="mt-2 flex items-center justify-between border-t border-[var(--border)] pt-1.5 text-[9px] text-[var(--text-3)]">
            <span className="flex items-center gap-1">
              <Flame className="h-2.5 w-2.5 text-[var(--accent-fg)]" />
              زنجیره تا امروز (۷ روز اخیر)
              <Numeric value={matrix.bestStreak} variant="geo" className="text-[var(--text-2)]" />
              روز
            </span>
            {hidden > 0 ? (
              <span>و {hidden} عادت دیگر</span>
            ) : (
              <span>برای ثبت، روی کارت عادت بزن</span>
            )}
          </div>
        </>
      )}
    </ShowcaseCard>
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
  const w = 240;
  const h = 62;
  const padY = 6;
  const peak = Math.max(1, ...points.map((point) => point.activity));
  const coords = points.map((point, index) => ({
    x: points.length > 1 ? (index / (points.length - 1)) * w : w / 2,
    y: padY + (h - padY * 2) * (1 - point.activity / peak),
  }));
  const line = buildSmoothPath(coords);
  const area = `${line} L ${w} ${h} L 0 ${h} Z`;
  const average = points.length
    ? points.reduce((sum, point) => sum + point.activity, 0) / points.length
    : 0;
  const averageY = padY + (h - padY * 2) * (1 - average / peak);
  const last = coords[coords.length - 1];
  const delta = comparison.deltaPercent;

  return (
    <ShowcaseCard
      eyebrow="TREND"
      title="روند دو هفته"
      meta={delta === null ? undefined : `${delta > 0 ? '+' : ''}${delta}%`}
      dense={dense}
      action={
        <button
          type="button"
          onClick={onOpen}
          aria-label="تحلیل کامل"
          className="grid h-11 min-w-11 place-items-center rounded-full border border-[var(--border)] text-[var(--text-2)]"
        >
          <ArrowUpLeft className="h-3 w-3" />
        </button>
      }
    >
      {/* A sparkline with a real baseline, an average reference and a marked
          "now" — a line without those is decoration, not a trend. */}
      <svg
        viewBox={`0 0 ${w} ${h}`}
        className="h-[52px] w-full"
        preserveAspectRatio="none"
        role="img"
        aria-label={`روند فعالیت ${points.length} روز اخیر، میانگین ${Math.round(average)}`}
      >
        <defs>
          <linearGradient id="kairos-small-trend" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="var(--accent)" stopOpacity="0.34" />
            <stop offset="100%" stopColor="var(--accent)" stopOpacity="0" />
          </linearGradient>
        </defs>
        <line
          x1="0"
          x2={w}
          y1={averageY}
          y2={averageY}
          stroke="var(--text-3)"
          strokeOpacity="0.4"
          strokeDasharray="3 4"
          vectorEffect="non-scaling-stroke"
        />
        <path d={area} fill="url(#kairos-small-trend)" />
        <path
          d={line}
          fill="none"
          stroke="var(--accent-fg)"
          strokeWidth="1.6"
          strokeLinejoin="round"
          strokeLinecap="round"
          vectorEffect="non-scaling-stroke"
        />
        {last && (
          <>
            <circle cx={last.x} cy={last.y} r="2.6" fill="var(--accent-fg)" />
            <circle cx={last.x} cy={last.y} r="5.5" fill="var(--accent-fg)" fillOpacity="0.16" />
          </>
        )}
      </svg>


      <div className="mt-1.5 grid grid-cols-3 gap-2 text-center">
        {[
          { label: 'تمرکز', value: formatDurationShort(comparison.focusMinutes) },
          { label: 'وظیفه', value: String(comparison.tasksDone) },
          { label: 'عادت', value: String(comparison.habitsDone) },
        ].map((stat) => (
          <div key={stat.label}>
            <Numeric
              value={stat.value}
              variant="geo"
              className="block text-[12px] font-bold text-[var(--text)]"
            />
            <span className="mt-0.5 block text-[8.5px] text-[var(--text-3)]">{stat.label}</span>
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
  return (
    <ShowcaseCard
      eyebrow="CALENDAR"
      title="پنج روز پیش‌رو"
      meta={`${upcoming.reduce((a, d) => a + d.tasks.length, 0)} وظیفه`}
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
  return (
    <article
      className={`rail relative overflow-hidden ${dense ? 'p-3' : 'p-3.5'}`}
      data-testid="insight-showcase"
    >
      <span
        aria-hidden="true"
        className="pointer-events-none absolute -end-8 -top-10 h-24 w-24 rounded-full opacity-25 blur-2xl"
        style={{ background: 'var(--accent)' }}
      />
      <header className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-1.5">
          <Sparkles className="h-3.5 w-3.5 text-[var(--accent-fg)]" />
          <span className="eyebrow leading-none">INSIGHT</span>
        </div>
        <span className="text-[8.5px] text-[var(--text-3)]">از دادهٔ خودت</span>
      </header>

      {insight ? (
        <>
          <p className="mt-1.5 text-[12px] font-semibold leading-5 text-[var(--text)]">
            {insight.title}
          </p>
          <p className="mt-1 text-[10.5px] leading-5 text-[var(--text-2)]">{insight.body}</p>
          <div className="mt-2 flex items-center justify-between gap-2">
            <span className="rounded-full border border-[var(--border)] px-2 py-0.5 text-[8.5px] text-[var(--text-3)]">
              {insight.evidence}
            </span>
            {insight.action && (
              <button
                type="button"
                onClick={onAction}
                className="min-h-11 min-w-11 px-2 text-[10px] font-medium text-[var(--accent-fg)]"
              >
                {insight.action.label} ←
              </button>
            )}
          </div>
        </>
      ) : (
        <>
          <p className="mt-1.5 text-[11.5px] font-medium leading-5 text-[var(--text-2)]">
            هنوز چیزی برای گفتن ندارم
          </p>
          <p className="mt-1 text-[10.5px] leading-5 text-[var(--text-3)]">{nextStep}</p>
          <button
            type="button"
            onClick={onOpenAnalytics}
            className="mt-2 min-h-11 min-w-11 text-[10px] font-medium text-[var(--accent-fg)]"
          >
            تحلیل کامل ←
          </button>
        </>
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

  return (
    <article className={`rail ${dense ? 'p-3' : 'p-3.5'}`} data-testid="plan-showcase">
      <header className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <span className="eyebrow block leading-none">PLAN</span>
          <div className="mt-1 flex items-baseline gap-1.5">
            <h2 className="text-sm font-semibold text-[var(--text)]">برنامهٔ امروز</h2>
            <span className="num-geo text-xs text-[var(--text-3)]">
              <Numeric value={totalMinutes} variant="geo" /> دقیقه از{' '}
              <Numeric value={plan.capacityMinutes} variant="geo" />
            </span>
          </div>
        </div>
        <button
          type="button"
          onClick={onOpenTasks}
          aria-label="همهٔ وظایف"
          className="min-h-11 min-w-11 shrink-0 text-xs font-medium text-[var(--accent-fg)]"
        >
          همه
        </button>
      </header>

      <p className="mt-1 text-xs leading-4 text-[var(--text-3)]">
        {plan.capacityUnknown ? '⚠ ' : ''}
        {plan.capacityNote}
      </p>

      {plan.blocks.length === 0 ? (
        <button
          type="button"
          onClick={onOpenTasks}
          className="mt-2 text-xs text-[var(--text-3)]"
        >
          کاری برای امروز پیدا نکردم؛ اگر چیزی هست اضافه‌اش کن.
        </button>
      ) : (
        <>
          <ol className="mt-2 space-y-1.5">
            {plan.blocks.map((block, index) => (
              <motion.li
                key={block.taskId}
                initial={{ opacity: 0, x: 6 }}
                animate={{ opacity: 1, x: 0 }}
                transition={{ delay: index * 0.04 }}
                className="flex items-start gap-2"
              >
                <span className="num-geo mt-0.5 grid h-5 w-5 shrink-0 place-items-center rounded-full bg-[color-mix(in_srgb,var(--accent)_18%,transparent)] text-[10px] font-bold text-[var(--accent-fg)]">
                  <Numeric value={index + 1} variant="geo" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm text-[var(--text)]">{block.title}</span>
                  <span className="num-geo block text-xs text-[var(--text-3)]">
                    <Numeric value={block.minutes} variant="geo" /> دقیقه · {block.reason}
                  </span>
                </span>
              </motion.li>
            ))}
          </ol>

          {plan.overflow.length > 0 && (
            <p className="mt-2 border-t border-[var(--border)] pt-1.5 text-xs text-[var(--text-3)]">
              و <Numeric value={plan.overflow.length} variant="geo" /> کار که در ظرفیت امروز جا نمی‌شود — پنهانشان
              نمی‌کنم.
            </p>
          )}

          <button
            type="button"
            onClick={onApply}
            className="mt-2.5 w-full rounded-[var(--r-field)] border border-[var(--accent-fg)]/35 min-h-11 py-2 text-xs font-semibold text-[var(--accent-fg)] transition-colors active:bg-[color-mix(in_srgb,var(--accent)_14%,transparent)]"
          >
            پیش‌نمایش زمان‌بندی
          </button>
        </>
      )}
    </article>
  );
}
