import { useMemo, useState } from 'react';
import type { Goal, Habit, HabitLog, TaskCategory } from '@/types/domain';
import { addDays, formatJalaaliShort, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_FULL, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import { CATEGORY_META } from '@/lib/format';
import { consistencyMap, habitRhythm, rhythmSummary, weekdayProfile, type HabitRhythm, type RhythmState } from '@/lib/habitRhythm';
import { fa, faPercent } from '@/lib/persianDigits';

/**
 * The rhythm engine's face: today as rings, the last two weeks as a wave, the
 * last five weeks as a consistency map. All of it is read from logs as they
 * are — a missed day is drawn as missed, a day nobody logged as unlogged, a
 * rest day as rest — and nothing here writes or "repairs" history.
 */

type RhythmView = 'day' | 'week' | 'month';

const STATE_LABEL: Record<RhythmState, string> = {
  done: 'انجام شد',
  partial: 'نیمه',
  missed: 'انجام نشد',
  unlogged: 'ثبت نشده',
  open: 'هنوز باز',
  rest: 'روز استراحت',
  before: 'پیش از شروع',
  future: 'آینده',
};

const faDate = (value: string) => value.replace(/\d+/g, (digit) => fa(digit));

interface Props {
  habits: Habit[];
  logs: HabitLog[];
  goals: Goal[];
  todayKey: string;
  onPickDate: (dateKey: string) => void;
  onOpenHabit: (habitId: string) => void;
}

export function HabitRhythmPanel({ habits, logs, goals, todayKey, onPickDate, onOpenHabit }: Props) {
  const [view, setView] = useState<RhythmView>('day');
  const [category, setCategory] = useState<TaskCategory | 'all'>('all');
  const categories = useMemo(() => {
    const counts = new Map<TaskCategory, number>();
    for (const habit of habits) if (habit.category) counts.set(habit.category, (counts.get(habit.category) ?? 0) + 1);
    return [...counts.entries()];
  }, [habits]);
  const scoped = useMemo(() => (category === 'all' ? habits : habits.filter((habit) => habit.category === category)), [habits, category]);
  const summary = useMemo(() => rhythmSummary(scoped, logs, todayKey), [scoped, logs, todayKey]);
  const rhythms = useMemo(() => scoped.map((habit) => habitRhythm(habit, logs, todayKey, 14)), [scoped, logs, todayKey]);

  if (habits.length === 0) return null;

  const unloggedWeek = rhythms.reduce((sum, rhythm) => sum + rhythm.days.slice(-8, -1).filter((day) => day.state === 'unlogged').length, 0);
  const firstUnlogged = (() => {
    for (let i = 1; i <= 7; i++) {
      const key = addDays(todayKey, -i);
      if (rhythms.some((rhythm) => rhythm.days.find((day) => day.dateKey === key)?.state === 'unlogged')) return key;
    }
    return null;
  })();

  return (
    <section className="hr-panel flagship-panel" aria-labelledby="hr-title">
      <div className="hr-head">
        <h2 id="hr-title" className="hr-h2">ریتم عادت‌ها</h2>
        <div className="hr-views" role="group" aria-label="بازهٔ ریتم">
          {([['day', 'امروز'], ['week', 'دو هفته'], ['month', 'پنج هفته']] as const).map(([id, label]) => (
            <button key={id} type="button" className="hr-chip" aria-pressed={view === id} onClick={() => setView(id)}>{label}</button>
          ))}
        </div>
      </div>

      {categories.length > 0 && (
        <div className="hr-cats" role="group" aria-label="دستهٔ عادت">
          <button type="button" className="hr-chip" aria-pressed={category === 'all'} onClick={() => setCategory('all')}>همه</button>
          {categories.map(([id, count]) => (
            <button key={id} type="button" className="hr-chip" aria-pressed={category === id} onClick={() => setCategory(category === id ? 'all' : id)}>
              {CATEGORY_META[id].label} <span className="hr-count">{fa(count)}</span>
            </button>
          ))}
        </div>
      )}

      <dl className="hr-facts">
        <div><dt>امروز</dt><dd>{summary.todayScheduled ? `${fa(summary.todayDone)} از ${fa(summary.todayScheduled)}` : 'برنامه‌ای نیست'}</dd></div>
        <div><dt>پایداری ۷ روز</dt><dd>{summary.week === null ? '—' : `${faPercent(summary.week)}٪`}</dd></div>
        <div><dt>پایداری ۳۰ روز</dt><dd>{summary.month === null ? '—' : `${faPercent(summary.month)}٪`}</dd></div>
      </dl>

      {view === 'day' && <DayRings rhythms={rhythms} goals={goals} todayKey={todayKey} onOpenHabit={onOpenHabit} />}
      {view === 'week' && <WeekWave habits={scoped} logs={logs} todayKey={todayKey} onPickDate={onPickDate} />}
      {view === 'month' && <MonthMap habits={scoped} logs={logs} todayKey={todayKey} onPickDate={onPickDate} />}

      <ul className="hr-insights">
        {summary.strongest && (
          <li>پایدارترین در ۳۰ روز: «{summary.strongest.habit.name}»، {faPercent(summary.strongest.consistency)}٪ روزهای برنامه.</li>
        )}
        {summary.weakest && summary.weakest.habit.id !== summary.strongest?.habit.id && (
          <li>بیشترین جای کار: «{summary.weakest.habit.name}»، {faPercent(summary.weakest.consistency)}٪؛ شاید برنامه‌اش سبک‌تر شود.</li>
        )}
        {unloggedWeek > 0 && firstUnlogged && (
          <li>
            {fa(unloggedWeek)} روز-عادت در هفتهٔ گذشته ثبت نشده (ثبت‌نشده با انجام‌نشده یکی حساب نمی‌شود).{' '}
            <button type="button" className="hr-link" onClick={() => onPickDate(firstUnlogged)}>ثبت {faDate(formatJalaaliShort(firstUnlogged))}</button>
          </li>
        )}
      </ul>
    </section>
  );
}

function ringProgress(rhythm: HabitRhythm): number {
  const today = rhythm.days[rhythm.days.length - 1];
  if (rhythm.week) return Math.min(1, rhythm.week.done / rhythm.week.target);
  return today ? today.ratio : 0;
}

function DayRings({ rhythms, goals, todayKey, onOpenHabit }: { rhythms: HabitRhythm[]; goals: Goal[]; todayKey: string; onOpenHabit: (id: string) => void }) {
  const shown = rhythms.filter((rhythm) => {
    const today = rhythm.days[rhythm.days.length - 1];
    return rhythm.week || (today && today.state !== 'rest' && today.state !== 'before');
  });
  if (shown.length === 0) return <p className="hr-empty">امروز روز استراحت همهٔ عادت‌هاست.</p>;
  const circumference = 2 * Math.PI * 22;
  return (
    <ul className="hr-rings" aria-label={`عادت‌های امروز، ${faDate(formatJalaaliShort(todayKey))}`}>
      {shown.map((rhythm) => {
        const today = rhythm.days[rhythm.days.length - 1];
        const value = ringProgress(rhythm);
        const goal = rhythm.habit.goalId ? goals.find((row) => row.id === rhythm.habit.goalId) : undefined;
        const status = rhythm.week ? `${fa(rhythm.week.done)} از ${fa(rhythm.week.target)} این هفته` : STATE_LABEL[today.state];
        return (
          <li key={rhythm.habit.id}>
            <button type="button" className="hr-ring" data-state={rhythm.week ? 'week' : today.state} onClick={() => onOpenHabit(rhythm.habit.id)}>
              <svg viewBox="0 0 56 56" aria-hidden="true" focusable="false" className="hr-ring__svg">
                <circle className="hr-ring__track" cx="28" cy="28" r="22" />
                {value > 0 && (
                  <circle
                    className="hr-ring__arc"
                    cx="28" cy="28" r="22"
                    strokeDasharray={`${(value * circumference).toFixed(2)} ${circumference.toFixed(2)}`}
                    transform="rotate(-90 28 28)"
                  />
                )}
              </svg>
              <span className="hr-ring__copy">
                <span className="hr-ring__name">{rhythm.habit.name}</span>
                <span className="hr-ring__state">{status}{rhythm.currentStreak > 1 ? `، زنجیرهٔ ${fa(rhythm.currentStreak)}` : ''}</span>
                {goal && <span className="hr-ring__goal">برای هدف «{goal.title}»</span>}
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

function WeekWave({ habits, logs, todayKey, onPickDate }: { habits: Habit[]; logs: HabitLog[]; todayKey: string; onPickDate: (dateKey: string) => void }) {
  const keys = Array.from({ length: 14 }, (_, i) => addDays(todayKey, -(13 - i)));
  const cells = consistencyMap(habits, logs, keys, todayKey);
  const profile = weekdayProfile(habits, logs, todayKey, 8);
  const judged = profile.filter((row) => row.rate !== null && row.scheduled >= 4);
  const weakestDay = judged.length >= 3 ? judged.reduce((low, row) => ((row.rate ?? 1) < (low.rate ?? 1) ? row : low)) : null;

  // The wave: completion share of each judged day; days with nothing scheduled break the line.
  const width = 320;
  const height = 96;
  const step = width / (keys.length - 1);
  const points = cells.map((cell, index) => (cell.scheduled > 0 && !cell.future ? { x: index * step, y: height - 10 - (cell.done / cell.scheduled) * (height - 24) } : null));
  const segments: string[] = [];
  let current: Array<{ x: number; y: number }> = [];
  const flush = () => {
    if (current.length > 1) {
      let d = `M${current[0].x.toFixed(1)},${current[0].y.toFixed(1)}`;
      for (let i = 1; i < current.length; i++) {
        const prev = current[i - 1];
        const point = current[i];
        const mid = (prev.x + point.x) / 2;
        d += ` C${mid.toFixed(1)},${prev.y.toFixed(1)} ${mid.toFixed(1)},${point.y.toFixed(1)} ${point.x.toFixed(1)},${point.y.toFixed(1)}`;
      }
      segments.push(d);
    }
    current = [];
  };
  for (const point of points) {
    if (point) current.push(point);
    else flush();
  }
  flush();

  return (
    <div className="hr-week">
      <svg className="hr-wave" viewBox={`-6 0 ${width + 12} ${height}`} aria-hidden="true" focusable="false" preserveAspectRatio="none">
        <line className="hr-wave__goal" x1="0" x2={width} y1="14" y2="14" />
        <line className="hr-wave__base" x1="0" x2={width} y1={height - 10} y2={height - 10} />
        {segments.map((d, index) => <path key={index} className="hr-wave__line" d={d} pathLength={1} />)}
        {points.map((point, index) => point && <circle key={keys[index]} className="hr-wave__dot" data-today={keys[index] === todayKey ? 'true' : undefined} cx={point.x.toFixed(1)} cy={point.y.toFixed(1)} r="3" />)}
      </svg>
      <ol className="hr-days" aria-label="چهارده روز اخیر">
        {cells.map((cell) => {
          const label = `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(cell.dateKey)]} ${faDate(formatJalaaliShort(cell.dateKey))}: ${cell.scheduled ? `${fa(cell.done)} از ${fa(cell.scheduled)} انجام${cell.partial ? `، ${fa(cell.partial)} نیمه` : ''}${cell.missed ? `، ${fa(cell.missed)} انجام‌نشده` : ''}${cell.unlogged ? `، ${fa(cell.unlogged)} ثبت‌نشده` : ''}` : 'برنامه‌ای نبود'}`;
          return (
            <li key={cell.dateKey}>
              <button type="button" className="hr-day" data-level={dayLevel(cell)} data-today={cell.dateKey === todayKey ? 'true' : undefined} aria-label={label} onClick={() => onPickDate(cell.dateKey)}>
                <span aria-hidden="true">{PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(cell.dateKey)]}</span>
              </button>
            </li>
          );
        })}
      </ol>
      <div className="hr-profile" aria-label="هر روز هفته در هشت هفتهٔ اخیر">
        {profile.map((row) => (
          <div key={row.weekday} className="hr-profile__col">
            <span className="hr-profile__bar" style={{ height: `${Math.round((row.rate ?? 0) * 100)}%` }} data-empty={row.rate === null ? 'true' : undefined} aria-hidden="true" />
            <span className="hr-profile__wd" aria-hidden="true">{PERSIAN_WEEKDAYS_SHORT[row.weekday]}</span>
            <span className="sr-only">{PERSIAN_WEEKDAYS_FULL[row.weekday]}: {row.rate === null ? 'برنامه‌ای نبود' : `${faPercent(row.rate)}٪ از ${fa(row.scheduled)} روز-عادت`}</span>
          </div>
        ))}
      </div>
      {weakestDay && weakestDay.rate !== null && weakestDay.rate < 0.75 && (
        <p className="hr-note">{PERSIAN_WEEKDAYS_FULL[weakestDay.weekday]}‌ها سخت‌ترند: {faPercent(weakestDay.rate)}٪ در هشت هفتهٔ اخیر.</p>
      )}
    </div>
  );
}

function dayLevel(cell: { scheduled: number; done: number; partial: number; missed: number; future: boolean }): string {
  if (cell.future) return 'future';
  if (cell.scheduled === 0) return 'rest';
  const share = (cell.done + cell.partial * 0.5) / cell.scheduled;
  if (share >= 1) return 'full';
  if (share >= 0.5) return 'most';
  if (share > 0) return 'some';
  return cell.missed > 0 ? 'missed' : 'none';
}

function MonthMap({ habits, logs, todayKey, onPickDate }: { habits: Habit[]; logs: HabitLog[]; todayKey: string; onPickDate: (dateKey: string) => void }) {
  // Five Persian weeks ending with the current one (Saturday first).
  const weekStart = addDays(todayKey, -getPersianWeekdayIndex(todayKey));
  const keys = Array.from({ length: 35 }, (_, i) => addDays(weekStart, i - 28));
  const cells = consistencyMap(habits, logs, keys, todayKey);
  return (
    <div className="hr-month">
      <div className="hr-month__head" aria-hidden="true">
        {PERSIAN_WEEKDAYS_SHORT.map((label) => <span key={label}>{label}</span>)}
      </div>
      <ol className="hr-month__grid" aria-label="پنج هفتهٔ اخیر">
        {cells.map((cell) => (
          <li key={cell.dateKey}>
            <button
              type="button"
              className="hr-cell"
              data-level={dayLevel(cell)}
              data-today={cell.dateKey === todayKey ? 'true' : undefined}
              disabled={cell.future}
              aria-label={`${faDate(formatJalaaliShort(cell.dateKey))}: ${cell.future ? 'آینده' : cell.scheduled ? `${fa(cell.done)} از ${fa(cell.scheduled)}${cell.missed ? `، ${fa(cell.missed)} انجام‌نشده` : ''}${cell.unlogged ? `، ${fa(cell.unlogged)} ثبت‌نشده` : ''}` : 'برنامه‌ای نبود'}`}
              onClick={() => onPickDate(cell.dateKey)}
            >
              <span aria-hidden="true">{faDate(formatJalaaliShort(cell.dateKey).split(' ')[0])}</span>
            </button>
          </li>
        ))}
      </ol>
      <ul className="hr-legend" aria-label="راهنمای رنگ‌ها">
        <li data-level="full">کامل</li>
        <li data-level="most">بیشتر</li>
        <li data-level="some">کمی</li>
        <li data-level="missed">انجام‌نشده</li>
        <li data-level="none">ثبت‌نشده</li>
        <li data-level="rest">بدون برنامه</li>
      </ul>
    </div>
  );
}
