import { ConfirmDeleteButton } from '@/components/ui/ConfirmDeleteButton';
import { useMemo, useState } from 'react';
import {
  Archive,
  ArchiveRestore,
  ArrowUpDown,
  BarChart3,
  CalendarDays,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Clock,
  Edit3,
  Flame,
  LayoutGrid,
  LayoutList,
  ListChecks,
  Minus,
  Plus,
  Trash2,
  X,
  Dna,
} from '@/components/ui/icons';
import type { Habit, HabitLog } from '@/types/domain';
import { clearHabitLog, deleteHabit, getStoredHabitLog, updateHabit, upsertHabitLog } from '@/lib/db';
import { rowsReady, useFocusSessions, useGoals, useHabitLogs, useHabits, useTasks, useSettings } from '@/lib/queries';
import {
  computeAnnualHeatmap,
  computeHabitStats,
  isHabitScheduledOnDate,
  type HeatmapDayCell,
} from '@/lib/analytics';
import {
  addDays,
  dateKeyToJalaali,
  formatJalaaliFull,
  getPersianWeekdayIndex,
  getTodayKey,
  PERSIAN_WEEKDAYS_SHORT,
} from '@/lib/date';
import { triggerHaptic } from '@/lib/native';
import { useAppActions } from '@/context/AppContext';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { Numeric } from '@/components/ui/Numeric';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { sectionEyebrow } from '@/lib/sections';
import { HabitIcon } from '@/components/ui/KairosMark';
import {
  ActivityHeatmap,
  type HeatmapOrientation,
} from '@/components/charts/ActivityHeatmap';
import { EmptyState } from '@/components/ui/EmptyState';
import { RowsLoading } from '@/components/ui/RowsLoading';
import { HabitModal } from './HabitModal';
import { HabitDetailView } from './HabitDetailView';
import { HabitDayStatusPanel } from './HabitDayStatusPanel';
import { MotionPop, MotionProgress } from '@/components/motion/SectionMotion';
import { HabitConstellation } from '@/components/habits/HabitConstellation';
import { HabitRhythmPanel } from './HabitRhythmPanel';

type HabitLayoutMode = 'vertical' | 'compact' | 'grid';
type HabitFilterMode = 'all' | 'scheduled' | 'pending' | 'completed' | 'archived';
type HabitSortMode = 'default' | 'streak' | 'adherence_desc' | 'needs_focus';

function readStoredPref<T extends string>(key: string, fallback: T): T {
  try {
    const val = window.localStorage.getItem(key);
    return (val as T) || fallback;
  } catch {
    return fallback;
  }
}

function writeStoredPref(key: string, val: string): void {
  try {
    window.localStorage.setItem(key, val);
  } catch {
    // ignore private browsing quota errors
  }
}

function getScheduleBadge(habit: Habit): string {
  if (habit.scheduleType === 'daily') return 'روزانه';
  if (habit.scheduleType === 'weekly_target') return `${habit.weeklyTarget} بار در هفته`;
  return `${habit.scheduledDays.length} روز هفته`;
}

export function HabitsPage() {
  const { pushToast } = useAppActions();
  const settings = useSettings();
  const todayKey = getTodayKey();
  const currentJYear = dateKeyToJalaali(todayKey).jy;

  const [selectedYear, setSelectedYear] = useState(currentJYear);
  const [selectedDateKey, setSelectedDateKey] = useState(todayKey);
  const [detailHabitId, setDetailHabitId] = useState<string | null>(null);
  const [modalState, setModalState] = useState<{ open: boolean; habit?: Habit | null }>({
    open: false,
  });

  // Pro Management Controls (persisted across sessions)
  const [heatmapOrientation, setHeatmapOrientation] = useState<HeatmapOrientation>(() =>
    // v2 starts in the new panoramic default; user choices are saved independently of the old portrait default.
    readStoredPref<HeatmapOrientation>('kairos_heatmap_orient_v3', 'vertical')
  );
  const [layoutMode, setLayoutMode] = useState<HabitLayoutMode>(() =>
    readStoredPref<HabitLayoutMode>('kairos_habit_layout', 'vertical')
  );
  const [filterMode, setFilterMode] = useState<HabitFilterMode>('all');
  const [sortMode, setSortMode] = useState<HabitSortMode>('default');
  const [heatmapExpanded, setHeatmapExpanded] = useState(true);

  const habits = useHabits();
  const habitLogs = useHabitLogs();
  // Still reading is not empty: no empty state until the first rows are in.
  const habitsReady = rowsReady('habits');
  const tasks = useTasks();
  const focusSessions = useFocusSessions();
  const goals = useGoals();

  const activeHabits = useMemo(() => habits.filter((h) => !h.archived), [habits]);
  const archivedHabits = useMemo(() => habits.filter((h) => h.archived), [habits]);

  const detailHabit = useMemo(
    () => habits.find((h) => h.id === detailHabitId) ?? null,
    [habits, detailHabitId]
  );

  // Fast O(1) lookup map: `${habitId}::${dateKey}` -> HabitLog
  const logLookup = useMemo(() => {
    const map = new Map<string, HabitLog>();
    for (const l of habitLogs) {
      map.set(`${l.habitId}::${l.dateKey}`, l);
    }
    return map;
  }, [habitLogs]);

  const heatmap = useMemo(
    () =>
      computeAnnualHeatmap({
        jalaaliYear: selectedYear,
        habits: activeHabits,
        habitLogs,
        tasks,
        focusSessions,
        todayKey,
        mode: 'habits',
      }),
    [selectedYear, activeHabits, habitLogs, tasks, focusSessions, todayKey]
  );

  const selectedCell = useMemo(
    () => heatmap.cells.find((c) => c.dateKey === selectedDateKey) ?? null,
    [heatmap.cells, selectedDateKey]
  );

  const habitStatsMap = useMemo(() => {
    const map = new Map<string, ReturnType<typeof computeHabitStats>>();
    activeHabits.forEach((h) => {
      map.set(h.id, computeHabitStats(h, habitLogs, todayKey));
    });
    return map;
  }, [activeHabits, habitLogs, todayKey]);

  // The helix: completion share of each of the last 14 days (oldest first, today last).
  const helixDays = useMemo(() => {
    return Array.from({ length: 14 }, (_, index) => {
      const day = addDays(todayKey, index - 13);
      const scheduled = activeHabits.filter((h) => isHabitScheduledOnDate(h, day));
      if (!scheduled.length) return 0;
      const done = scheduled.filter((h) => logLookup.get(`${h.id}::${day}`)?.status === 'completed').length;
      return done / scheduled.length;
    });
  }, [activeHabits, logLookup, todayKey]);
  const helixFullDays = helixDays.filter((share) => share >= 0.999).length;
  const helixConsistency = Math.round((helixDays.reduce((sum, share) => sum + share, 0) / helixDays.length) * 100);

  // Last 7 days ending on selectedDateKey (for interactive 7-day vertical matrix strip)
  const last7Days = useMemo(() => {
    const anchor = selectedDateKey <= todayKey ? selectedDateKey : todayKey;
    return Array.from({ length: 7 }, (_, i) => {
      const dk = addDays(anchor, i - 6);
      const j = dateKeyToJalaali(dk);
      return {
        dateKey: dk,
        dayNum: j.jd,
        weekdayShort: PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(dk)],
      };
    });
  }, [selectedDateKey, todayKey]);

  // Daily Executive Summary for selectedDateKey
  const daySummary = useMemo(() => {
    const scheduled = activeHabits.filter((h) => isHabitScheduledOnDate(h, selectedDateKey));
    let completed = 0;
    let partial = 0;
    let missed = 0;
    let unlogged = 0;
    for (const h of scheduled) {
      const log = logLookup.get(`${h.id}::${selectedDateKey}`);
      if (log?.status === 'completed') completed += 1;
      else if (log?.status === 'partial') partial += 1;
      else if (log?.status === 'missed') missed += 1;
      else unlogged += 1;
    }
    const percent = scheduled.length > 0 ? Math.round((completed / scheduled.length) * 100) : 0;
    let topStreak = 0;
    let avgAdherenceSum = 0;
    for (const h of activeHabits) {
      const st = habitStatsMap.get(h.id);
      if (st) {
        if (st.currentStreak > topStreak) topStreak = st.currentStreak;
        avgAdherenceSum += st.adherencePercent;
      }
    }
    const avgAdherence =
      activeHabits.length > 0 ? Math.round(avgAdherenceSum / activeHabits.length) : 0;
    return {
      scheduledCount: scheduled.length,
      completedCount: completed,
      partialCount: partial,
      missedCount: missed,
      unloggedCount: unlogged,
      pendingCount: Math.max(0, scheduled.length - completed),
      percent,
      topStreak,
      avgAdherence,
    };
  }, [activeHabits, selectedDateKey, logLookup, habitStatsMap]);

  // Filtered & sorted habit list
  const visibleHabits = useMemo(() => {
    if (filterMode === 'archived') {
      return archivedHabits;
    }

    let list = activeHabits.filter((h) => {
      const log = logLookup.get(`${h.id}::${selectedDateKey}`);
      if (filterMode === 'scheduled') return isHabitScheduledOnDate(h, selectedDateKey);
      if (filterMode === 'completed') return log?.status === 'completed';
      if (filterMode === 'pending') {
        return isHabitScheduledOnDate(h, selectedDateKey) && log?.status !== 'completed';
      }
      return true;
    });

    if (sortMode === 'streak') {
      list = list.slice().sort((a, b) => {
        const sa = habitStatsMap.get(a.id)?.currentStreak ?? 0;
        const sb = habitStatsMap.get(b.id)?.currentStreak ?? 0;
        return sb - sa;
      });
    } else if (sortMode === 'adherence_desc') {
      list = list.slice().sort((a, b) => {
        const aa = habitStatsMap.get(a.id)?.adherencePercent ?? 0;
        const ab = habitStatsMap.get(b.id)?.adherencePercent ?? 0;
        return ab - aa;
      });
    } else if (sortMode === 'needs_focus') {
      list = list.slice().sort((a, b) => {
        const aa = habitStatsMap.get(a.id)?.adherencePercent ?? 100;
        const ab = habitStatsMap.get(b.id)?.adherencePercent ?? 100;
        return aa - ab;
      });
    }

    return list;
  }, [
    filterMode,
    sortMode,
    activeHabits,
    archivedHabits,
    logLookup,
    selectedDateKey,
    habitStatsMap,
  ]);

  const handleSetDayHabit = async (
    habit: Habit,
    dateKey: string,
    action: 'completed' | 'step_up' | 'step_down' | 'missed' | 'unlogged'
  ) => {
    if (dateKey > todayKey) return;
    const current = logLookup.get(`${habit.id}::${dateKey}`);
    const expected = { habit, log: current ?? null };
    try {
    if (action === 'unlogged') {
      await clearHabitLog(habit.id, dateKey, expected);
      void triggerHaptic('light', settings.hapticsEnabled);
      return;
    }
    if (action === 'missed') {
      await upsertHabitLog(habit.id, dateKey, 'missed', 0, undefined, expected);
      void triggerHaptic('warning', settings.hapticsEnabled);
      return;
    }
    if ((action === 'step_up' || action === 'step_down') && habit.trackingMode === 'quantitative') {
      // Steps are relative: they apply to what is stored now, not to what was
      // last drawn, so quick repeated taps all count.
      const stored = await getStoredHabitLog(habit.id, dateKey);
      const stepExpected = { habit, log: stored };
      const step = habit.targetValue >= 20 ? Math.max(5, Math.round(habit.targetValue / 4)) : 1;
      const curVal = stored?.value ?? 0;
      const nextVal =
        action === 'step_up'
          ? Math.min(habit.targetValue, curVal + step)
          : Math.max(0, curVal - step);
      if (nextVal <= 0) {
        await clearHabitLog(habit.id, dateKey, stepExpected);
        void triggerHaptic('light', settings.hapticsEnabled);
        return;
      }
      const done = nextVal >= habit.targetValue;
      await upsertHabitLog(habit.id, dateKey, done ? 'completed' : 'partial', nextVal, undefined, stepExpected);
      void triggerHaptic(done ? 'success' : 'light', settings.hapticsEnabled);
      return;
    }

    await upsertHabitLog(habit.id, dateKey, 'completed', habit.targetValue, undefined, expected);
    void triggerHaptic('success', settings.hapticsEnabled);
    } catch {
      pushToast({ title: 'ثبت عادت انجام نشد', description: 'وضعیت ممکن است تغییر کرده باشد؛ دوباره بررسی و تلاش کنید.', tone: 'warning' });
    }
  };

  // The day command for a date: the rhythm panel and the habit field both open it.
  const openDayCommand = (dateKey: string) => {
    setSelectedDateKey(dateKey);
    const nextJYear = dateKeyToJalaali(dateKey).jy;
    if (nextJYear !== selectedYear) setSelectedYear(nextJYear);
    window.requestAnimationFrame(() => document.getElementById('habits-day-command')?.scrollIntoView?.({ block: 'start' }));
  };

  // Cycle single day cell on the 7-day strip: unlogged -> completed -> missed -> unlogged
  const handleCycleStripDay = async (habit: Habit, dateKey: string) => {
    if (dateKey > todayKey) return;
    const current = logLookup.get(`${habit.id}::${dateKey}`);
    if (!current || current.status === 'partial') {
      await handleSetDayHabit(habit, dateKey, 'completed');
    } else if (current.status === 'completed') {
      await handleSetDayHabit(habit, dateKey, 'missed');
    } else {
      await handleSetDayHabit(habit, dateKey, 'unlogged');
    }
  };

  const handleToggleArchive = async (habit: Habit) => {
    const nextArchived = !habit.archived;
    await updateHabit(habit.id, { archived: nextArchived });
    void triggerHaptic('light', settings.hapticsEnabled);
    pushToast({
      title: nextArchived ? 'عادت به آرشیو منتقل شد' : 'عادت بازگردانی شد',
      description: habit.name,
      tone: 'default',
    });
  };

  const handlePermanentDelete = async (habit: Habit) => {
    await deleteHabit(habit.id, habit);
    void triggerHaptic('warning', settings.hapticsEnabled);
    pushToast({
      title: 'عادت برای همیشه حذف شد',
      description: habit.name,
      tone: 'warning',
    });
  };

  const shiftSelectedDate = (delta: number) => {
    const next = addDays(selectedDateKey, delta);
    if (next > todayKey) return;
    setSelectedDateKey(next);
    const nextJYear = dateKeyToJalaali(next).jy;
    if (nextJYear !== selectedYear) setSelectedYear(nextJYear);
  };

  const handleHeatmapOrient = (next: HeatmapOrientation) => {
    setHeatmapOrientation(next);
    writeStoredPref('kairos_heatmap_orient_v3', next);
  };

  const handleLayoutChange = (next: HabitLayoutMode) => {
    setLayoutMode(next);
    writeStoredPref('kairos_habit_layout', next);
  };

  // Dedicated Habit Detail Screen
  if (detailHabit) {
    return (
      <>
        <HabitDetailView
          habit={detailHabit}
          allLogs={habitLogs}
          tasks={tasks}
          focusSessions={focusSessions}
          onBack={() => setDetailHabitId(null)}
          onEdit={() => setModalState({ open: true, habit: detailHabit })}
        />
        <HabitModal
          open={modalState.open}
          habit={modalState.habit}
          onClose={() => setModalState({ open: false, habit: null })}
          onDeleted={() => setDetailHabitId(null)}
        />
      </>
    );
  }

  const selectedDateInfo = formatJalaaliFull(selectedDateKey);
  const isViewingToday = selectedDateKey === todayKey;

  return (
    <div className="space-y-4">
      {/* Page header — one rhythm across the product */}
      <FlagshipHero
        section="habits"
        icon={Dna}
        eyebrow={sectionEyebrow('habits')}
        title="مدیریت حرفه‌ای عادت‌ها"
        meta="چیدمان عمودی و افقی، ثبت ۷ روزه و تفکیک روزهای ثبت‌نشده"
        stats={[
          { label: 'روز کامل در ۱۴ روز', value: <Numeric value={helixFullDays} />, tone: 'accent' },
          { label: 'پایداری دو هفته', value: <><Numeric value={helixConsistency} /><span className="flagship-unit">٪</span></> },
          { label: 'عادت فعال', value: <Numeric value={activeHabits.length} /> },
        ]}
      />

      <button
        type="button"
        onClick={() => setModalState({ open: true, habit: null })}
        className="btn-royal flex min-h-14 w-full items-center justify-center gap-2 rounded-2xl px-5 py-3 text-base font-bold shadow-[0_14px_34px_-18px_var(--accent)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent-fg)]"
        aria-label="افزودن عادت جدید"
      >
        <Plus className="h-5 w-5" aria-hidden="true" />
        <span>افزودن عادت جدید</span>
      </button>

      {/* EXECUTIVE DAILY COMMAND BAR (Date Stepper + Live Daily Mastery) */}
      <LuxuryCard id="habits-day-command" variant="hero" className="space-y-3.5 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => shiftSelectedDate(-1)}
              aria-label="روز قبل"
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[var(--accent-fg)]/14 bg-[var(--bg)]/70 text-[var(--text-2)] transition hover:border-[var(--accent-fg)]/35 hover:text-[var(--text)]"
            >
              <ChevronRight className="h-4 w-4" />
            </button>
            <div className="px-1">
              <p className="text-xs font-bold text-[var(--text)]">
                {isViewingToday ? 'امروز • ' : ''}
                {selectedDateInfo.weekday}،{' '}
                <Numeric value={selectedDateInfo.day} className="text-[var(--accent-fg)]" />{' '}
                {selectedDateInfo.month}
              </p>
              <p className="text-xs text-[var(--text-2)]">
                <Numeric
                  value={daySummary.completedCount}
                  className="font-semibold text-[var(--text)]"
                />{' '}
                از <Numeric value={daySummary.scheduledCount} /> عادت انجام شده
                {daySummary.missedCount > 0 && (
                  <>
                    {' '}
                    • <Numeric value={daySummary.missedCount} className="text-[var(--danger-fg)]" /> انجام‌نشده
                  </>
                )}
              </p>
            </div>
            <button
              type="button"
              disabled={isViewingToday}
              onClick={() => shiftSelectedDate(1)}
              aria-label="روز بعد"
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[var(--accent-fg)]/14 bg-[var(--bg)]/70 text-[var(--text-2)] transition hover:border-[var(--accent-fg)]/35 hover:text-[var(--text)] disabled:opacity-35"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
          </div>

          <div className="flex items-center gap-2">
            {!isViewingToday && (
              <button
                type="button"
                onClick={() => {
                  setSelectedDateKey(todayKey);
                  setSelectedYear(currentJYear);
                }}
                className="rounded-lg border border-[var(--accent-fg)]/28 bg-[var(--surface-3)] px-2.5 py-1 text-xs font-semibold text-[var(--accent-fg)]"
              >
                امروز
              </button>
            )}
            <Numeric
              value={daySummary.percent}
              suffix="%"
              variant="display"
              className="text-3xl font-extrabold text-[var(--accent-fg)]"
            />
          </div>
        </div>

        {/* Daily Progress Bar */}
        <MotionProgress
          value={daySummary.percent}
          label="پیشرفت عادت‌های امروز"
          className="h-1.5 w-full overflow-hidden rounded-full bg-[var(--bg)]/80"
          fillClassName="block h-full rounded-full bg-[var(--accent)]"
        />

        {/* 3 Compact Pro KPI Chips */}
        <div className="grid grid-cols-3 gap-2 pt-0.5">
          <div className="rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--bg)]/55 px-2.5 py-2 text-center">
            <Numeric
              value={daySummary.pendingCount}
              variant="display"
              className="text-xl font-bold text-[var(--text)]"
            />
            <span className="mt-0.5 block text-xs text-[var(--text-2)]">مانده این روز</span>
          </div>
          <div className="rounded-xl border border-[var(--accent)]/24 bg-[var(--surface-3)]/55 px-2.5 py-2 text-center">
            <Numeric
              value={daySummary.topStreak}
              suffix="d"
              variant="display"
              className="text-xl font-bold text-[var(--accent-fg)]"
            />
            <span className="mt-0.5 block text-xs text-[var(--accent-fg)]">بالاترین رکورد</span>
          </div>
          <div className="rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--bg)]/55 px-2.5 py-2 text-center">
            <Numeric
              value={daySummary.avgAdherence}
              suffix="%"
              variant="display"
              className="text-xl font-bold text-[var(--text)]"
            />
            <span className="mt-0.5 block text-xs text-[var(--text-2)]">میانگین پایبندی</span>
          </div>
        </div>
      </LuxuryCard>

      <HabitConstellation
        habits={activeHabits}
        logs={habitLogs}
        goals={goals}
        todayKey={todayKey}
        accent={settings.accentColor}
        onSelect={setDetailHabitId}
        onSetDay={handleSetDayHabit}
        onPickDate={openDayCommand}
      />

      <HabitRhythmPanel
        habits={activeHabits}
        logs={habitLogs}
        goals={goals}
        todayKey={todayKey}
        onPickDate={openDayCommand}
        onOpenHabit={setDetailHabitId}
      />

      {/* PRO HABIT MANAGEMENT TOOLBAR (Layout Mode + Filters + Sort) */}
      <div className="space-y-2.5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          {/* Layout Switcher: Vertical Pro / Compact / 2-Col Grid */}
          <div className="inline-flex items-center gap-0.5 rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-2)] p-1">
            <button
              type="button"
              onClick={() => handleLayoutChange('vertical')}
              aria-label="نمای عمودی حرفه‌ای"
              className={`flex min-h-11 items-center gap-1 rounded-lg px-2.5 py-2 text-xs font-medium transition ${
                layoutMode === 'vertical'
                  ? 'bg-[var(--surface-3)] text-[var(--text)]'
                  : 'text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <LayoutList className="h-3.5 w-3.5" />
              <span>عمودی</span>
            </button>
            <button
              type="button"
              onClick={() => handleLayoutChange('compact')}
              aria-label="نمای فشرده"
              className={`flex min-h-11 items-center gap-1 rounded-lg px-2.5 py-2 text-xs font-medium transition ${
                layoutMode === 'compact'
                  ? 'bg-[var(--surface-3)] text-[var(--text)]'
                  : 'text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <ListChecks className="h-3.5 w-3.5" />
              <span>فشرده</span>
            </button>
            <button
              type="button"
              onClick={() => handleLayoutChange('grid')}
              aria-label="نمای کارتی"
              className={`flex min-h-11 items-center gap-1 rounded-lg px-2.5 py-2 text-xs font-medium transition ${
                layoutMode === 'grid'
                  ? 'bg-[var(--surface-3)] text-[var(--text)]'
                  : 'text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <LayoutGrid className="h-3.5 w-3.5" />
              <span>کارتی</span>
            </button>
          </div>

          {/* Smart Sort Control */}
          <div className="flex items-center gap-1.5 rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-2)] px-2.5 py-1.5">
            <ArrowUpDown className="h-3.5 w-3.5 text-[var(--accent)]" />
            <select
              aria-label="مرتب‌سازی عادت‌ها"
              value={sortMode}
              onChange={(e) => setSortMode(e.target.value as HabitSortMode)}
              className="min-h-11 bg-transparent text-xs font-medium text-[var(--text)] outline-none"
            >
              <option value="default" className="bg-[var(--surface-2)]">
                ترتیب پیش‌فرض
              </option>
              <option value="streak" className="bg-[var(--surface-2)]">
                بیشترین رکورد
              </option>
              <option value="adherence_desc" className="bg-[var(--surface-2)]">
                بالاترین پایبندی
              </option>
              <option value="needs_focus" className="bg-[var(--surface-2)]">
                نیازمند توجه
              </option>
            </select>
          </div>
        </div>

        {/* Filter Pills Strip */}
        <div className="no-scrollbar flex items-center gap-1.5 overflow-x-auto pb-0.5">
          {(
            [
              { id: 'all', label: 'همه فعال', count: activeHabits.length },
              { id: 'scheduled', label: 'برنامه این روز', count: daySummary.scheduledCount },
              { id: 'pending', label: 'مانده', count: daySummary.pendingCount },
              { id: 'completed', label: 'تکمیل‌شده', count: daySummary.completedCount },
              { id: 'archived', label: 'آرشیو', count: archivedHabits.length },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setFilterMode(tab.id)}
              className={`flex min-h-11 shrink-0 items-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-medium transition ${
                filterMode === tab.id
                  ? 'border-[var(--accent)] bg-[var(--surface-3)] text-[var(--text)]'
                  : 'border-[var(--accent-fg)]/10 bg-[var(--surface-2)] text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <span>{tab.label}</span>
              <Numeric
                value={tab.count}
                className={`text-xs ${
                  filterMode === tab.id ? 'text-[var(--accent-fg)]' : 'text-[var(--text-3)]'
                }`}
              />
            </button>
          ))}
        </div>
      </div>

      {/* ===================== HABITS LIST / MATRIX ===================== */}
      <section className="space-y-2.5">
        {!habitsReady ? (
          <RowsLoading />
        ) : visibleHabits.length === 0 ? (
          <EmptyState
            icon={<Flame className="h-5 w-5" />}
            title={
              filterMode === 'archived'
                ? 'آرشیو عادت‌ها خالی است'
                : activeHabits.length === 0
                ? 'هنوز عادتی تعریف نکرده‌اید'
                : 'عادتی در این فیلتر یافت نشد'
            }
            description={
              filterMode === 'archived'
                ? 'عادت‌هایی که آرشیو می‌کنید برای نگهداری سابقه در اینجا نمایش داده می‌شوند.'
                : activeHabits.length === 0
                ? 'اولین عادت روزانه یا هفتگی خود را ایجاد کنید تا پایبندی و رکورد متوالی شما محاسبه شود.'
                : 'فیلتر دیگری را انتخاب کنید یا عادت جدیدی بسازید.'
            }
            action={
              filterMode === 'all' && activeHabits.length === 0 ? (
                <button
                  type="button"
                  onClick={() => setModalState({ open: true, habit: null })}
                  className="btn-royal rounded-xl px-4 py-2 text-xs font-semibold"
                >
                  ساخت اولین عادت
                </button>
              ) : undefined
            }
          />
        ) : filterMode === 'archived' ? (
          <div className="space-y-2">
            {visibleHabits.map((habit) => (
              <LuxuryCard key={habit.id} variant="subtle" className="flex items-center justify-between gap-3 p-3.5">
                <div className="flex min-w-0 items-center gap-3">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)]">
                    <HabitIcon name={habit.icon} color={habit.accentColor} className="h-4.5 w-4.5 opacity-75" />
                  </div>
                  <div className="min-w-0">
                    <p className="truncate text-xs font-semibold text-[var(--text)]">{habit.name}</p>
                    <p className="text-xs text-[var(--text-3)]">{getScheduleBadge(habit)}</p>
                  </div>
                </div>
                <div className="flex shrink-0 items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() => void handleToggleArchive(habit)}
                    className="btn-ghost-luxury flex items-center gap-1 rounded-xl px-2.5 py-1.5 text-xs font-medium text-[var(--accent-fg)]"
                  >
                    <ArchiveRestore className="h-3.5 w-3.5" />
                    بازگردانی
                  </button>
                  <ConfirmDeleteButton label="حذف کامل عادت" description={`عادت «${habit.name}» و ثبت‌های روزانه‌اش حذف می‌شوند و بازگردانی ندارند. پشتیبان‌های قبلی باقی می‌مانند. ادامه می‌دهید؟`} onConfirm={() => handlePermanentDelete(habit)}
                    onError={() => pushToast({ title: 'حذف انجام نشد', description: 'عادت ممکن است تغییر کرده باشد.', tone: 'warning' })}
                    className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--danger)]/25 bg-[var(--danger)]/10 text-[var(--danger-fg)]">
                    <Trash2 className="h-3.5 w-3.5" />
                  </ConfirmDeleteButton>
                </div>
              </LuxuryCard>
            ))}
          </div>
        ) : layoutMode === 'compact' ? (
          /* ---------- COMPACT VERTICAL FAST-CHECK LIST ---------- */
          <div className="space-y-2">
            {visibleHabits.map((habit) => {
              const stats = habitStatsMap.get(habit.id);
              const dayLog = logLookup.get(`${habit.id}::${selectedDateKey}`);
              const isDone = dayLog?.status === 'completed';
              const isMissed = dayLog?.status === 'missed';
              const currentVal = dayLog?.value ?? 0;

              return (
                <LuxuryCard
                  key={habit.id}
                  className="flex items-center justify-between gap-2.5 px-3 py-2.5"
                >
                  <button
                    type="button"
                    onClick={() =>
                      void handleSetDayHabit(
                        habit,
                        selectedDateKey,
                        isDone ? 'unlogged' : 'completed'
                      )
                    }
                    aria-label={isDone ? 'لغو تکمیل عادت' : 'تکمیل عادت'}
                    aria-pressed={isDone}
                    className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border transition ${
                      isDone
                        ? 'border-[var(--accent-fg)]/50 bg-[var(--accent)] text-[var(--accent-on)] shadow-[0_0_12px_color-mix(in_srgb,var(--accent)_45%,transparent)]'
                        : isMissed
                        ? 'border-[var(--danger)]/45 bg-[var(--surface-3)] text-[var(--danger-fg)]'
                        : 'border-[var(--accent-fg)]/16 bg-[var(--surface-input)] text-[var(--text-3)]'
                    }`}
                  >
                    <MotionPop active={isDone}>
                      {isDone ? (
                        <Check className="h-4.5 w-4.5" />
                      ) : isMissed ? (
                        <X className="h-4 w-4" />
                      ) : (
                        <HabitIcon name={habit.icon} color={habit.accentColor} className="h-4 w-4" />
                      )}
                    </MotionPop>
                  </button>

                  <button
                    type="button"
                    onClick={() => setDetailHabitId(habit.id)}
                    className="min-w-0 flex-1 text-right"
                  >
                    <p
                      className={`truncate text-[13px] font-semibold ${
                        isDone ? 'text-[var(--accent-fg)]' : 'text-[var(--text)]'
                      }`}
                    >
                      {habit.name}
                    </p>
                    <div className="mt-0.5 flex items-center gap-2 text-xs text-[var(--text-2)]">
                      <span className="inline-flex items-center gap-0.5">
                        <Flame className="h-3 w-3 text-[var(--accent)]" />
                        <Numeric value={stats?.currentStreak ?? 0} />d
                      </span>
                      <Numeric
                        value={stats?.adherencePercent ?? 0}
                        suffix="%"
                        className="text-[var(--accent-fg)]"
                      />
                      {habit.trackingMode === 'quantitative' && (
                        <Numeric
                          value={`${currentVal}/${habit.targetValue}`}
                          className="text-[var(--text)]"
                        />
                      )}
                    </div>
                  </button>

                  <div className="flex shrink-0 items-center gap-1">
                    {habit.trackingMode === 'quantitative' && !isDone && (
                      <button
                        type="button"
                        onClick={() => void handleSetDayHabit(habit, selectedDateKey, 'step_up')}
                        aria-label="افزایش پیشرفت"
                        className="flex h-11 w-11 items-center justify-center rounded-lg border border-[var(--accent-fg)]/22 bg-[var(--surface-3)] text-[var(--accent-fg)]"
                      >
                        <Plus className="h-3.5 w-3.5" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() =>
                        void handleSetDayHabit(
                          habit,
                          selectedDateKey,
                          isMissed ? 'unlogged' : 'missed'
                        )
                      }
                      title="ثبت انجام‌نشده"
                      aria-label="ثبت انجام‌نشده"
                      aria-pressed={isMissed}
                      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-lg border transition ${
                        isMissed
                          ? 'border-[var(--danger)]/50 bg-[var(--danger)]/20 text-[var(--danger-fg)]'
                          : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-3)]'
                      }`}
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => setModalState({ open: true, habit })}
                      aria-label="ویرایش سریع"
                      className="flex h-11 w-11 items-center justify-center rounded-lg border border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-2)]"
                    >
                      <Edit3 className="h-3 w-3" />
                    </button>
                  </div>
                </LuxuryCard>
              );
            })}
          </div>
        ) : layoutMode === 'grid' ? (
          /* ---------- 2-COLUMN TALL VERTICAL BENTO CARDS ---------- */
          <div className="grid grid-cols-2 gap-2.5">
            {visibleHabits.map((habit) => {
              const stats = habitStatsMap.get(habit.id);
              const dayLog = logLookup.get(`${habit.id}::${selectedDateKey}`);
              const isDone = dayLog?.status === 'completed';
              const isMissed = dayLog?.status === 'missed';
              const currentVal = dayLog?.value ?? 0;
              const quantPct =
                habit.trackingMode === 'quantitative'
                  ? Math.min(100, Math.round((currentVal / Math.max(1, habit.targetValue)) * 100))
                  : isDone
                  ? 100
                  : 0;

              return (
                <LuxuryCard
                  key={habit.id}
                  className={`flex flex-col justify-between p-3.5 transition ${
                    isDone ? 'border-[var(--accent)]/45' : ''
                  }`}
                >
                  <div>
                    <div className="flex items-start justify-between gap-2">
                      <div
                        className="flex h-11 w-11 items-center justify-center rounded-2xl border"
                        style={{
                          backgroundColor: isDone
                            ? 'color-mix(in srgb, var(--accent) 28%, transparent)'
                            : 'rgba(30, 22, 60, 0.55)',
                          borderColor: isDone
                            ? 'color-mix(in srgb, var(--accent-fg) 48%, transparent)'
                            : 'color-mix(in srgb, var(--accent-fg) 14%, transparent)',
                        }}
                      >
                        <HabitIcon name={habit.icon} color={habit.accentColor} className="h-4.5 w-4.5" />
                      </div>
                      <button
                        type="button"
                        onClick={() => setDetailHabitId(habit.id)}
                        aria-label="تحلیل عادت"
                        className="rounded-lg p-1 text-[var(--text-2)] hover:bg-[var(--surface-3)] hover:text-[var(--text)]"
                      >
                        <BarChart3 className="h-3.5 w-3.5" />
                      </button>
                    </div>

                    <button
                      type="button"
                      onClick={() => setDetailHabitId(habit.id)}
                      className="mt-2.5 block w-full text-right"
                    >
                      <h3 className="line-clamp-2 min-h-[34px] text-xs font-bold leading-snug text-[var(--text)]">
                        {habit.name}
                      </h3>
                    </button>

                    <div className="mt-2 flex items-center justify-between text-xs text-[var(--text-2)]">
                      <span className="inline-flex items-center gap-0.5">
                        <Flame className="h-3 w-3 text-[var(--accent)]" />
                        <Numeric value={stats?.currentStreak ?? 0} className="text-[var(--text)]" />d
                      </span>
                      <Numeric
                        value={stats?.adherencePercent ?? 0}
                        suffix="%"
                        className="font-semibold text-[var(--accent-fg)]"
                      />
                    </div>

                    {/* Mini progress bar */}
                    <MotionProgress
                      value={quantPct}
                      label={`پیشرفت عادت ${habit.name}`}
                      className="mt-2 h-1 w-full overflow-hidden rounded-full bg-[var(--bg)]"
                      fillClassName="block h-full rounded-full bg-[var(--accent)]"
                    />
                  </div>

                  <div className="mt-3 flex items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() =>
                        void handleSetDayHabit(
                          habit,
                          selectedDateKey,
                          isDone ? 'unlogged' : 'completed'
                        )
                      }
                      aria-pressed={isDone}
                      className={`flex flex-1 items-center justify-center gap-1 rounded-xl py-1.5 text-xs font-semibold transition ${
                        isDone
                          ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                          : 'border border-[var(--accent-fg)]/18 bg-[var(--surface-input)] text-[var(--text)]'
                      }`}
                    >
                      <MotionPop active={isDone}><Check className="h-3.5 w-3.5" /></MotionPop>
                      <span>{isDone ? 'انجام شد' : 'تکمیل'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        void handleSetDayHabit(
                          habit,
                          selectedDateKey,
                          isMissed ? 'unlogged' : 'missed'
                        )
                      }
                      aria-label="انجام نشد"
                      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border ${
                        isMissed
                          ? 'border-[var(--danger)]/50 bg-[var(--danger)]/20 text-[var(--danger-fg)]'
                          : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-3)]'
                      }`}
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </LuxuryCard>
              );
            })}
          </div>
        ) : (
          /* ---------- VERTICAL PRO MANAGEMENT CARDS (Interactive 7-Day Strip + Steppers) ---------- */
          <div className="space-y-3">
            {visibleHabits.map((habit) => {
              const stats = habitStatsMap.get(habit.id);
              const dayLog = logLookup.get(`${habit.id}::${selectedDateKey}`);
              const isCompleted = dayLog?.status === 'completed';
              const isMissed = dayLog?.status === 'missed';
              const currentVal = dayLog?.value ?? 0;
              const quantPercent =
                habit.trackingMode === 'quantitative'
                  ? Math.min(100, Math.round((currentVal / Math.max(1, habit.targetValue)) * 100))
                  : isCompleted
                  ? 100
                  : 0;

              return (
                <LuxuryCard
                  key={habit.id}
                  className={`space-y-3.5 p-4 transition ${
                    isCompleted ? 'border-[var(--accent)]/40' : ''
                  }`}
                >
                  {/* Card Top Header */}
                  <div className="flex items-start justify-between gap-2.5">
                    <button
                      type="button"
                      onClick={() => setDetailHabitId(habit.id)}
                      className="flex min-w-0 flex-1 items-start gap-3 text-right focus:outline-none"
                    >
                      <div
                        className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl border"
                        style={{
                          backgroundColor: isCompleted
                            ? 'color-mix(in srgb, var(--accent) 25%, transparent)'
                            : 'rgba(30, 22, 60, 0.55)',
                          borderColor: isCompleted
                            ? 'color-mix(in srgb, var(--accent-fg) 48%, transparent)'
                            : 'color-mix(in srgb, var(--accent-fg) 14%, transparent)',
                        }}
                      >
                        <HabitIcon name={habit.icon} color={habit.accentColor} className="h-5 w-5" />
                      </div>

                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-1.5">
                          <h2 className="truncate text-[13.5px] font-bold text-[var(--text)]">
                            {habit.name}
                          </h2>
                        </div>

                        <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-[var(--text-2)]">
                          <span className="rounded-md bg-[var(--surface-input)] px-1.5 py-0.5 text-xs text-[var(--text-2)]">
                            {getScheduleBadge(habit)}
                          </span>
                          <span className="inline-flex items-center gap-0.5">
                            <Flame className="h-3 w-3 text-[var(--accent)]" />
                            <Numeric
                              value={stats?.currentStreak ?? 0}
                              className="font-semibold text-[var(--text)]"
                            />
                            d
                          </span>
                          <span>
                            پایبندی{' '}
                            <Numeric
                              value={stats?.adherencePercent ?? 0}
                              suffix="%"
                              className="font-semibold text-[var(--accent-fg)]"
                            />
                          </span>
                          {habit.reminderTime && (
                            <span className="inline-flex items-center gap-0.5 text-[var(--text-3)]">
                              <Clock className="h-3 w-3" />
                              <Numeric value={habit.reminderTime} />
                            </span>
                          )}
                        </div>
                      </div>
                    </button>

                    {/* Quick Pro Management Actions */}
                    <div className="flex shrink-0 items-center gap-1">
                      <button
                        type="button"
                        onClick={() => setDetailHabitId(habit.id)}
                        title="آمار و نمودار کامل"
                        aria-label="آمار و نمودار کامل"
                        className="flex h-11 w-11 items-center justify-center rounded-lg border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--accent-fg)] hover:border-[var(--accent-fg)]/35"
                      >
                        <BarChart3 className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => setModalState({ open: true, habit })}
                        title="ویرایش عادت"
                        aria-label="ویرایش عادت"
                        className="flex h-11 w-11 items-center justify-center rounded-lg border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--text-2)] hover:text-[var(--text)]"
                      >
                        <Edit3 className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleToggleArchive(habit)}
                        title="انتقال به آرشیو"
                        aria-label="انتقال به آرشیو"
                        className="flex h-11 w-11 items-center justify-center rounded-lg border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--text-3)] hover:text-[var(--text-2)]"
                      >
                        <Archive className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>

                  {/* Interactive Quantitative Progress Stepper */}
                  {habit.trackingMode === 'quantitative' && (
                    <div className="space-y-1.5 rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--bg)] px-3 py-2.5">
                      <div className="flex items-center justify-between text-xs">
                        <span className="text-[var(--text-2)]">
                          پیشرفت {isViewingToday ? 'امروز' : `${selectedDateInfo.day} ${selectedDateInfo.month}`}:
                        </span>
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() =>
                              void handleSetDayHabit(habit, selectedDateKey, 'step_down')
                            }
                            aria-label="کاهش مقدار"
                            className="flex h-11 w-11 shrink-0 items-center justify-center rounded-md border border-[var(--accent-fg)]/16 bg-[var(--surface-2)] text-[var(--text-2)] hover:text-[var(--text)]"
                          >
                            <Minus className="h-3 w-3" />
                          </button>
                          <span className="font-semibold text-[var(--text)]">
                            <Numeric value={`${currentVal}/${habit.targetValue}`} />{' '}
                            <span className="text-xs font-normal text-[var(--text-2)]">
                              {habit.unit}
                            </span>
                          </span>
                          <button
                            type="button"
                            onClick={() =>
                              void handleSetDayHabit(habit, selectedDateKey, 'step_up')
                            }
                            aria-label="افزایش مقدار"
                            className="flex h-11 w-11 shrink-0 items-center justify-center rounded-md border border-[var(--accent)]/45 bg-[var(--surface-3)] text-[var(--accent-fg)] hover:bg-[var(--accent)] hover:text-[var(--accent-on)]"
                          >
                            <Plus className="h-3 w-3" />
                          </button>
                        </div>
                      </div>
                      <MotionProgress
                        value={quantPercent}
                        label={`پیشرفت عادت ${habit.name}`}
                        className="h-1.5 w-full overflow-hidden rounded-full bg-[var(--surface-2)]"
                        fillClassName="block h-full rounded-full bg-[var(--accent)]"
                      />
                    </div>
                  )}

                  {/* Interactive 7-Day Quick Matrix Strip (Tap any day to cycle state directly!) */}
                  <div className="grid grid-cols-7 gap-0.5">
                    {last7Days.map((d) => {
                      const dLog = logLookup.get(`${habit.id}::${d.dateKey}`);
                      const isSel = d.dateKey === selectedDateKey;
                      const st = dLog?.status;

                      return (
                        <button
                          key={d.dateKey}
                          type="button"
                          onClick={() => void handleCycleStripDay(habit, d.dateKey)}
                          title={`${d.dayNum} — کلیک برای تغییر وضعیت`}
                          className={`flex min-h-11 min-w-11 flex-col items-center justify-center rounded-xl border py-1.5 transition active:scale-95 ${
                            st === 'completed'
                              ? 'border-[var(--accent-fg)]/45 bg-[var(--accent)]/90 text-[var(--accent-on)]'
                              : st === 'partial'
                              ? 'border-[var(--accent)]/45 bg-[var(--surface-3)] text-[var(--accent-fg)]'
                              : st === 'missed'
                              ? 'border-[var(--danger)]/40 bg-[var(--surface-3)] text-[var(--danger-fg)]'
                              : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-3)]'
                          } ${isSel ? 'ring-1.5 ring-[var(--text)]/80' : ''}`}
                        >
                          <span className="text-xs leading-none opacity-80">
                            {d.weekdayShort}
                          </span>
                          <span className="num-geo mt-1 text-xs font-bold leading-none">
                            {d.dayNum}
                          </span>
                        </button>
                      );
                    })}
                  </div>

                  {/* Action Footer for Selected Date */}
                  <div className="flex items-center justify-between gap-2 border-t border-[var(--accent-fg)]/10 pt-2.5">
                    <button
                      type="button"
                      onClick={() =>
                        void handleSetDayHabit(
                          habit,
                          selectedDateKey,
                          isCompleted ? 'unlogged' : 'completed'
                        )
                      }
                      aria-pressed={isCompleted}
                      className={`flex min-h-11 items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold transition ${
                        isCompleted
                          ? 'bg-[var(--accent)] text-[var(--accent-on)] shadow-[0_0_14px_color-mix(in_srgb,var(--accent)_42%,transparent)]'
                          : 'border border-[var(--accent-fg)]/18 bg-[var(--surface-input)] text-[var(--text)] hover:border-[var(--accent-fg)]/45'
                      }`}
                    >
                      <MotionPop active={isCompleted}><Check className="h-3.5 w-3.5" /></MotionPop>
                      <span>
                        {isCompleted
                          ? 'انجام شد'
                          : isViewingToday
                          ? 'تکمیل امروز'
                          : 'تکمیل این روز'}
                      </span>
                    </button>

                    <div className="flex shrink-0 items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() =>
                          void handleSetDayHabit(
                            habit,
                            selectedDateKey,
                            isMissed ? 'unlogged' : 'missed'
                          )
                        }
                        aria-pressed={isMissed}
                        className={`flex min-h-11 items-center gap-1 rounded-xl border px-2.5 py-2 text-xs font-medium transition ${
                          isMissed
                            ? 'border-[var(--danger)]/50 bg-[var(--danger)]/20 text-[var(--danger-fg)]'
                            : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-3)] hover:text-[var(--danger-fg)]'
                        }`}
                      >
                        <X className="h-3 w-3" />
                        <span>انجام نشد</span>
                      </button>

                      {dayLog && (
                        <button
                          type="button"
                          onClick={() =>
                            void handleSetDayHabit(habit, selectedDateKey, 'unlogged')
                          }
                          title="برگرداندن به ثبت‌نشده"
                          aria-label="برگرداندن به ثبت‌نشده"
                          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-3)] hover:text-[var(--text-2)]"
                        >
                          <Minus className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                </LuxuryCard>
              );
            })}
          </div>
        )}
      </section>

      {/* ===================== 365-DAY VERTICAL / HORIZONTAL HEATMAP CARD ===================== */}
      <LuxuryCard className="annual-heatmap-card space-y-3.5 p-4" data-testid="annual-habits-card">
        <div className="flex items-center justify-between gap-2">
          <button
            type="button"
            onClick={() => setHeatmapExpanded((v) => !v)}
            className="flex min-h-11 min-w-0 items-center gap-3 text-right focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]"
          >
            <div className="annual-heatmap__icon flex h-11 w-11 shrink-0 items-center justify-center rounded-[15px] border border-[var(--accent-fg)]/22 bg-[linear-gradient(145deg,color-mix(in_srgb,var(--accent-fg)_18%,var(--surface-2)),var(--surface-1))] text-[var(--accent-fg)]">
              <CalendarDays className="h-[18px] w-[18px]" />
            </div>
            <div className="min-w-0 text-start">
              <span className="annual-heatmap__eyebrow">ANNUAL · 365-DAY TRACE</span>
              <h2 className="mt-0.5 text-[13px] font-bold text-[var(--text)]">تقویم حرارتی سالانه</h2>
              <p className="text-xs text-[var(--text-2)]">
                <Numeric value={heatmap.activeDays} className="font-semibold text-[var(--accent-fg)]" /> روز
                فعال •{' '}
                <Numeric value={heatmap.perfectDays} className="font-semibold text-[var(--text)]" /> روز
                کامل
              </p>
            </div>
          </button>

          <div className="flex items-center gap-1.5">
            {heatmapExpanded && (
              <div className="flex items-center gap-0.5 rounded-xl border border-[var(--accent-fg)]/14 bg-[var(--bg)]/70 p-0.5">
                {[currentJYear - 1, currentJYear].map((yr) => (
                  <button
                    key={yr}
                    type="button"
                    onClick={() => {
                      setSelectedYear(yr);
                      if (yr === currentJYear) setSelectedDateKey(todayKey);
                    }}
                    className={`num-geo min-h-11 min-w-11 rounded-lg px-2 py-2 text-xs font-semibold transition ${
                      selectedYear === yr
                        ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                        : 'text-[var(--text-2)] hover:text-[var(--text)]'
                    }`}
                  >
                    {yr}
                  </button>
                ))}
              </div>
            )}
            <button
              type="button"
              onClick={() => setHeatmapExpanded((v) => !v)}
              aria-label={heatmapExpanded ? 'بستن تقویم حرارتی' : 'باز کردن تقویم حرارتی'}
              className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--text-2)]"
            >
              {heatmapExpanded ? (
                <ChevronUp className="h-4 w-4" />
              ) : (
                <ChevronDown className="h-4 w-4" />
              )}
            </button>
          </div>
        </div>

        {heatmapExpanded && (
          <>
            <ActivityHeatmap
              cells={heatmap.cells}
              selectedDateKey={selectedDateKey}
              todayKey={todayKey}
              orientation={heatmapOrientation}
              onOrientationChange={handleHeatmapOrient}
              onSelectDay={(cell: HeatmapDayCell) => setSelectedDateKey(cell.dateKey)}
            />

            {/* Selected Day Inspector */}
            {selectedCell && (
              <div className="flex items-center justify-between rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--bg)]/90 px-3.5 py-2.5">
                <div>
                  <p className="text-xs font-bold text-[var(--text)]">
                    {selectedDateInfo.weekday}،{' '}
                    <Numeric value={selectedDateInfo.day} className="text-[var(--accent-fg)]" />{' '}
                    {selectedDateInfo.month}{' '}
                    <Numeric value={selectedDateInfo.year} className="text-[var(--text-2)]" />
                  </p>
                  <p className="mt-0.5 text-xs text-[var(--text-2)]">
                    {selectedCell.state === 'future'
                      ? 'تاریخ آینده'
                      : selectedCell.state === 'unlogged'
                      ? 'هیچ فعالیتی برای این روز ثبت نشده است'
                      : `موفق: ${selectedCell.habitsCompleted} • انجام‌نشده: ${selectedCell.habitsMissed} • ثبت‌نشده: ${selectedCell.habitsUnlogged}`}
                  </p>
                </div>
                {selectedCell.state !== 'future' && (
                  <Numeric
                    value={selectedCell.score}
                    suffix="%"
                    variant="display"
                    className="text-2xl font-bold text-[var(--accent-fg)]"
                  />
                )}
              </div>
            )}
          </>
        )}
      </LuxuryCard>

      <HabitDayStatusPanel
        scheduled={daySummary.scheduledCount}
        completed={daySummary.completedCount}
        partial={daySummary.partialCount}
        missed={daySummary.missedCount}
        unlogged={daySummary.unloggedCount}
        future={selectedDateKey > todayKey}
      />

      <HabitModal
        open={modalState.open}
        habit={modalState.habit}
        onClose={() => setModalState({ open: false, habit: null })}
      />
    </div>
  );
}
