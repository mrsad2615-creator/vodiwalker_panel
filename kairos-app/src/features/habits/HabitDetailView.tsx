import { useMemo, useState } from 'react';
import {
  ArrowRight,
  Check,
  Edit3,
  Flame,
  Minus,
  Trophy,
  X,
} from '@/components/ui/icons';
import type { FocusSession, Habit, HabitLog, Task } from '@/types/domain';
import { computeAnnualHeatmap, computeHabitStats, type HeatmapDayCell } from '@/lib/analytics';
import {
  addDays,
  dateKeyToJalaali,
  formatJalaaliFull,
  formatJalaaliShort,
  getTodayKey,
} from '@/lib/date';
import { clearHabitLog, upsertHabitLog } from '@/lib/db';
import { triggerHaptic } from '@/lib/native';
import {  } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { Numeric } from '@/components/ui/Numeric';
import { HabitIcon } from '@/components/ui/KairosMark';
import { ActivityHeatmap } from '@/components/charts/ActivityHeatmap';
import { LuxuryBarChart } from '@/components/charts/LuxuryBarChart';
import { LuxuryAreaChart } from '@/components/charts/LuxuryAreaChart';

interface HabitDetailViewProps {
  habit: Habit;
  allLogs: HabitLog[];
  tasks: Task[];
  focusSessions: FocusSession[];
  onBack: () => void;
  onEdit: () => void;
}

export function HabitDetailView({
  habit,
  allLogs,
  tasks,
  focusSessions,
  onBack,
  onEdit,
}: HabitDetailViewProps) {
  const settings = useSettings();
  const todayKey = getTodayKey();
  const currentJYear = dateKeyToJalaali(todayKey).jy;
  const [selectedYear, setSelectedYear] = useState(currentJYear);
  const [selectedCellKey, setSelectedCellKey] = useState<string>(todayKey);

  const stats = useMemo(
    () => computeHabitStats(habit, allLogs, todayKey),
    [habit, allLogs, todayKey]
  );

  const heatmap = useMemo(
    () =>
      computeAnnualHeatmap({
        jalaaliYear: selectedYear,
        habits: [habit],
        habitLogs: allLogs,
        tasks,
        focusSessions,
        todayKey,
        mode: 'habits',
        habitId: habit.id,
      }),
    [selectedYear, habit, allLogs, tasks, focusSessions, todayKey]
  );

  const logByDate = useMemo(() => {
    const map = new Map<string, HabitLog>();
    allLogs
      .filter((l) => l.habitId === habit.id)
      .forEach((l) => map.set(l.dateKey, l));
    return map;
  }, [allLogs, habit.id]);

  const selectedLog = logByDate.get(selectedCellKey);
  const selectedDateInfo = formatJalaaliFull(selectedCellKey);

  const recentHistoryDays = useMemo(() => {
    return Array.from({ length: 14 }, (_, i) => addDays(todayKey, -i));
  }, [todayKey]);

  const setDayStatus = async (dateKey: string, next: 'completed' | 'missed' | 'unlogged') => {
    if (next === 'unlogged') {
      await clearHabitLog(habit.id, dateKey);
    } else if (next === 'completed') {
      await upsertHabitLog(habit.id, dateKey, 'completed', habit.targetValue);
    } else {
      await upsertHabitLog(habit.id, dateKey, 'missed', 0);
    }
    void triggerHaptic(next === 'completed' ? 'success' : 'light', settings.hapticsEnabled);
  };

  return (
    <div className="space-y-4">
      {/* Top Navigation */}
      <div className="flex items-center justify-between gap-2">
        <button
          type="button"
          onClick={onBack}
          className="btn-ghost-luxury flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-[var(--text)]"
        >
          <ArrowRight className="h-4 w-4" />
          <span>بازگشت به عادت‌ها</span>
        </button>

        <button
          type="button"
          onClick={onEdit}
          className="btn-ghost-luxury flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-[var(--accent-fg)]"
        >
          <Edit3 className="h-3.5 w-3.5" />
          <span>ویرایش</span>
        </button>
      </div>

      {/* Hero Header Card */}
      <LuxuryCard variant="hero" className="p-5">
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="flex h-12 w-12 items-center justify-center rounded-2xl border border-[var(--accent-fg)]/28 bg-[var(--surface-3)]">
              <HabitIcon name={habit.icon} color={habit.accentColor} className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-base font-bold text-[var(--text)]">{habit.name}</h1>
              {habit.description && (
                <p className="mt-0.5 text-xs text-[var(--text-2)]">{habit.description}</p>
              )}
            </div>
          </div>

          <div className="text-left">
            <Numeric
              value={stats.adherencePercent}
              suffix="%"
              variant="display"
              className="text-4xl font-extrabold text-[var(--accent-fg)]"
            />
            <span className="block text-xs text-[var(--text-2)]">نرخ پایبندی</span>
          </div>
        </div>

        {/* 4 Core KPI Tiles — Strictly Separating Completed, Missed, Unlogged, Best Streak */}
        <div className="mt-5 grid grid-cols-4 gap-2">
          <div className="rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--bg)]/60 p-2.5 text-center">
            <Numeric
              value={stats.completedDays}
              variant="display"
              className="text-2xl font-bold text-[var(--text)]"
            />
            <span className="mt-1 block text-[9.5px] text-[var(--text-2)]">روز موفق</span>
          </div>
          <div className="rounded-xl border border-[var(--danger)]/18 bg-[var(--bg)]/60 p-2.5 text-center">
            <Numeric
              value={stats.missedDays}
              variant="display"
              className="text-2xl font-bold text-[var(--danger-fg)]"
            />
            <span className="mt-1 block text-[9.5px] text-[var(--text-2)]">ازدست‌رفته</span>
          </div>
          <div className="rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--bg)]/60 p-2.5 text-center">
            <Numeric
              value={stats.unloggedDays}
              variant="display"
              className="text-2xl font-bold text-[var(--text-2)]"
            />
            <span className="mt-1 block text-[9.5px] text-[var(--text-3)]">ثبت‌نشده</span>
          </div>
          <div className="rounded-xl border border-[var(--accent)]/28 bg-[var(--surface-3)]/60 p-2.5 text-center">
            <Numeric
              value={stats.bestStreak}
              variant="display"
              className="text-2xl font-bold text-[var(--accent-fg)]"
            />
            <span className="mt-1 block text-[9.5px] text-[var(--accent-fg)]">بهترین رکورد</span>
          </div>
        </div>

        <div className="mt-3 flex items-center justify-between text-[11px] text-[var(--text-2)]">
          <span className="inline-flex items-center gap-1">
            <Flame className="h-3.5 w-3.5 text-[var(--accent)]" />
            رکورد متوالی فعلی:{' '}
            <Numeric value={stats.currentStreak} className="font-semibold text-[var(--text)]" /> روز
          </span>
          <span className="inline-flex items-center gap-1">
            <Trophy className="h-3.5 w-3.5 text-[var(--accent-fg)]" />
            ثبت‌شده:{' '}
            <Numeric value={stats.loggedDaysCount} className="font-semibold text-[var(--text)]" /> از{' '}
            <Numeric value={stats.scheduledDaysCount} />
          </span>
        </div>
      </LuxuryCard>

      {/* Individual Habit 365-Day Heatmap */}
      <LuxuryCard className="space-y-3 p-4">
        <div className="flex items-center justify-between">
          <h2 className="text-xs font-bold text-[var(--text)]">تقویم فعالیت سالانه</h2>
          <div className="flex items-center gap-1">
            {[currentJYear - 1, currentJYear].map((yr) => (
              <button
                key={yr}
                type="button"
                onClick={() => setSelectedYear(yr)}
                className={`num-geo rounded-lg px-2 py-1 text-[11px] font-medium transition ${
                  selectedYear === yr
                    ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                    : 'bg-[var(--surface-input)] text-[var(--text-2)]'
                }`}
              >
                {yr}
              </button>
            ))}
          </div>
        </div>

        <ActivityHeatmap
          cells={heatmap.cells}
          selectedDateKey={selectedCellKey}
          todayKey={todayKey}
          onSelectDay={(cell: HeatmapDayCell) => setSelectedCellKey(cell.dateKey)}
        />

        {/* Selected Day Status Control (Completed / Missed / Clear to Unlogged) */}
        <div className="rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] p-3">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold text-[var(--text)]">
                {selectedDateInfo.weekday}، <Numeric value={selectedDateInfo.day} />{' '}
                {selectedDateInfo.month} <Numeric value={selectedDateInfo.year} className="text-[var(--text-2)]" />
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-2)]">
                وضعیت فعلی:{' '}
                <span className="text-[var(--accent-fg)]">
                  {!selectedLog
                    ? 'ثبت‌نشده (بدون اطلاعات)'
                    : selectedLog.status === 'completed'
                    ? `موفق (${selectedLog.value} ${habit.unit})`
                    : selectedLog.status === 'partial'
                    ? `پیشرفت جزئی (${selectedLog.value}/${habit.targetValue} ${habit.unit})`
                    : 'انجام‌نشده'}
                </span>
              </p>
            </div>
          </div>

          {selectedCellKey <= todayKey && (
            <div className="mt-2.5 grid grid-cols-3 gap-1.5">
              <button
                type="button"
                onClick={() => setDayStatus(selectedCellKey, 'completed')}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-[11px] font-medium transition ${
                  selectedLog?.status === 'completed'
                    ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                    : 'bg-[var(--surface-2)] text-[var(--text-2)] hover:text-[var(--text)]'
                }`}
              >
                <Check className="h-3.5 w-3.5" />
                انجام شد
              </button>
              <button
                type="button"
                onClick={() => setDayStatus(selectedCellKey, 'missed')}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-[11px] font-medium transition ${
                  selectedLog?.status === 'missed'
                    ? 'bg-[var(--danger)]/25 text-[var(--danger-fg)] ring-1 ring-[var(--danger)]/40'
                    : 'bg-[var(--surface-2)] text-[var(--text-2)] hover:text-[var(--danger-fg)]'
                }`}
              >
                <X className="h-3.5 w-3.5" />
                انجام نشد
              </button>
              <button
                type="button"
                onClick={() => setDayStatus(selectedCellKey, 'unlogged')}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-[11px] font-medium transition ${
                  !selectedLog
                    ? 'bg-[var(--surface-3)] text-[var(--accent-fg)]'
                    : 'bg-[var(--surface-2)] text-[var(--text-3)] hover:text-[var(--text-2)]'
                }`}
              >
                <Minus className="h-3.5 w-3.5" />
                ثبت‌نشده
              </button>
            </div>
          )}
        </div>
      </LuxuryCard>

      {/* 14-Day Progress Trend */}
      <LuxuryCard className="p-4">
        <h2 className="mb-2 text-xs font-bold text-[var(--text)]">روند پیشرفت 14 روز اخیر</h2>
        <LuxuryAreaChart
          points={stats.last14Days.map((d) => ({
            key: d.dateKey,
            label: formatJalaaliShort(d.dateKey),
            value: d.ratio,
          }))}
          maxValue={100}
          unitSuffix="%"
        />
      </LuxuryCard>

      {/* 6-Month Comparison */}
      <LuxuryCard className="p-4">
        <h2 className="mb-2 text-xs font-bold text-[var(--text)]">مقایسه پایبندی ماهانه</h2>
        <LuxuryBarChart
          data={stats.monthlyComparison.map((m) => ({
            key: `${m.jy}-${m.jm}`,
            label: m.label,
            sublabel: `${m.label} ${m.jy} • ${m.completedDays} موفق / ${m.missedDays} ازدست‌رفته / ${m.unloggedDays} ثبت‌نشده`,
            value: m.adherence,
            highlighted: m.adherence >= 80,
          }))}
          maxValue={100}
          unitSuffix="%"
        />
      </LuxuryCard>

      {/* Full Interactive Recent History */}
      <LuxuryCard className="space-y-2.5 p-4">
        <h2 className="text-xs font-bold text-[var(--text)]">تاریخچه 14 روز اخیر</h2>
        <div className="space-y-1.5">
          {recentHistoryDays.map((dk) => {
            const log = logByDate.get(dk);
            const info = formatJalaaliFull(dk);
            return (
              <div
                key={dk}
                className="flex flex-wrap items-center justify-between gap-x-2 gap-y-1 rounded-xl border border-[var(--accent-fg)]/8 bg-[var(--surface-input)] px-3 py-2"
              >
                <div className="text-xs">
                  <span className="font-medium text-[var(--text)]">{info.weekday}</span>
                  <span className="mx-1.5 text-[var(--text-3)]">•</span>
                  <Numeric value={info.day} className="text-[var(--accent-fg)]" />{' '}
                  <span className="text-[var(--text-2)]">{info.month}</span>
                </div>

                <div className="flex items-center gap-1" role="group" aria-label={`${info.weekday} ${info.day} ${info.month}`}>
                  <button
                    type="button"
                    onClick={() => setDayStatus(dk, 'completed')}
                    aria-pressed={log?.status === 'completed'}
                    className={`min-h-11 rounded-lg px-3 text-xs font-medium ${
                      log?.status === 'completed'
                        ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                        : 'bg-[var(--surface-2)] text-[var(--text-3)]'
                    }`}
                  >
                    موفق
                  </button>
                  <button
                    type="button"
                    onClick={() => setDayStatus(dk, 'missed')}
                    aria-pressed={log?.status === 'missed'}
                    className={`min-h-11 rounded-lg px-3 text-xs font-medium ${
                      log?.status === 'missed'
                        ? 'bg-[var(--danger)]/25 text-[var(--danger-fg)]'
                        : 'bg-[var(--surface-2)] text-[var(--text-3)]'
                    }`}
                  >
                    نشد
                  </button>
                  <button
                    type="button"
                    onClick={() => setDayStatus(dk, 'unlogged')}
                    aria-pressed={!log}
                    className={`min-h-11 rounded-lg px-3 text-xs font-medium ${
                      !log
                        ? 'bg-[var(--surface-3)] text-[var(--accent-fg)]'
                        : 'bg-[var(--surface-2)] text-[var(--text-3)]'
                    }`}
                  >
                    ثبت‌نشده
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </LuxuryCard>
    </div>
  );
}
