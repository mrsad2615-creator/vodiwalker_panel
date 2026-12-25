import { lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { requestRoomLink, revealLinkedControl, useRoomLink, type RoomLink } from '@/lib/roomLinks';
import { m } from 'framer-motion';
import { AlertCircle, ArrowUpLeft, Check, ChevronLeft, Planet, Plus, Timer } from '@/components/ui/icons';
import type { Goal, Habit, HabitLog, Task } from '@/types/domain';
import {
  clearHabitLog,
  getStoredHabitLog,
  setTaskStatus,
  updateGoal,
  updateSettings,
  upsertHabitLog,
} from '@/lib/db';
import {
  useFocusSessions,
  useGoals,
  useHabitLogs,
  useHabits,
  useJournal,
  useJournalMoments,
  useProjectStages,
  useReminders,
  useProjects,
  useTasks,
  useSettings,
} from '@/lib/queries';
import {
  computeDailyDashboardSummary,
  computeHabitStats,
  isHabitScheduledOnDate,
} from '@/lib/analytics';
import {
  formatClockHHMM,
  formatJalaaliFull,
  getPersianGreeting,
  getTodayKey,
} from '@/lib/date';
import { formatDurationShort, PRIORITY_META } from '@/lib/format';
import { triggerHaptic } from '@/lib/native';
import { useAppActions } from '@/context/AppContext';
import { useMotionLevel } from '@/lib/useAppearance';
import { Numeric } from '@/components/ui/Numeric';
import { SampleDataControl } from '@/components/settings/SampleDataControl';
import { HabitIcon } from '@/components/ui/KairosMark';
import { Rail, RailRow } from '@/components/ui/Rail';
import {
  AnalyticsShowcase,
  CalendarShowcase,
  FocusShowcase,
  HabitsShowcase,
  InsightShowcase,
  PlanShowcase,
  TasksShowcase,
} from './Showcases';
import {
  buildDailySeries,
  compareWindows,
  habitWeekMatrix,
  taskBreakdown,
  upcomingByDay,
} from '@/lib/homeMetrics';
import type { HomeMode } from '@/types/domain';
import { SectionHeader } from '@/components/ui/SectionHeader';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { CommandStage } from '@/components/gl/CommandStage';
import { clearJournalDay, JOURNAL_DAY_EVENT, peekJournalDay } from '@/lib/journalFocus';
import { ModalSheet } from '@/components/ui/ModalSheet';
import { FunctionOverview, SystemStatusPanel } from './HomeOverview';
import { sectionEyebrow } from '@/lib/sections';
import { GoalModal } from './GoalModal';
import { MotionProgress } from '@/components/motion/SectionMotion';
import { DepthStage } from '@/components/motion/DepthStage';
import { JournalCard } from '@/features/journal/JournalCard';
import { computeGoalProgress } from '@/lib/goals';
import { nextDataStep, pickInsights } from '@/lib/insights';
import { buildDayPlan } from '@/lib/planner';
import { DayPlanSheet } from './DayPlanSheet';
import { RecentTimeChanges } from './RecentTimeChanges';
import { readStoredMode, storeMode } from '@/lib/homeMode';

const HOME_LINKS: readonly RoomLink[] = ['home-layout'];
// «ژورنال امروز» opens over Home; its code loads only when it is first opened.
const JournalView = lazy(() => import('@/features/journal/JournalView').then((module) => ({ default: module.JournalView })));

export function DashboardPage() {
  const { setActiveTab, openCreateTask, openEditTask, pushToast } = useAppActions();
  const settings = useSettings();
  const motionEnabled = useMotionLevel() !== 'standard';
  const [clock, setClock] = useState(() => formatClockHHMM());
  const [planOpen, setPlanOpen] = useState(false);
  const pendingActions = useRef(new Set<string>());
  const [goalModalState, setGoalModalState] = useState<{ open: boolean; goal?: Goal | null }>({
    open: false,
  });
  const [boardMode, setBoardMode] = useState<HomeMode>(() => readStoredMode(settings.homeMode));

  useEffect(() => {
    const t = window.setInterval(() => setClock(formatClockHHMM()), 30_000);
    return () => window.clearInterval(t);
  }, []);

  // The localStorage value is only a first-paint cache. Once the live settings
  // row changes (including after restore), the database is authoritative.
  useEffect(() => {
    const frame = window.requestAnimationFrame(() => {
      setBoardMode((current) => (settings.homeMode === current ? current : settings.homeMode));
    });
    return () => window.cancelAnimationFrame(frame);
  }, [settings.homeMode]);

  const todayKey = getTodayKey();
  const dateInfo = useMemo(() => formatJalaaliFull(todayKey), [todayKey]);

  // «ژورنال امروز» (R22: part of Home, opened from its card). A day requested
  // before Home mounted (global search) is taken here; later requests arrive
  // as an event. The day survives closing so the sheet does not empty while
  // it slides away.
  const [journalOpen, setJournalOpen] = useState(() => peekJournalDay() !== null);
  const [journalDay, setJournalDay] = useState(() => peekJournalDay() ?? todayKey);
  useEffect(() => {
    clearJournalDay();
    const onDay = (event: Event) => {
      const next = (event as CustomEvent<string>).detail;
      if (typeof next !== 'string') return;
      setJournalDay(next);
      setJournalOpen(true);
      clearJournalDay();
    };
    window.addEventListener(JOURNAL_DAY_EVENT, onDay);
    return () => window.removeEventListener(JOURNAL_DAY_EVENT, onDay);
  }, []);
  const openJournalDay = (dateKey: string) => {
    setJournalDay(dateKey);
    setJournalOpen(true);
  };
  // Reminders live in Settings → «روی گوشی»; the link opens that card.
  const openReminders = () => {
    requestRoomLink('reminders');
    setActiveTab('settings');
  };

  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const focusSessions = useFocusSessions();
  const goals = useGoals();

  const summary = useMemo(
    () =>
      computeDailyDashboardSummary(
        tasks,
        habits,
        habitLogs,
        focusSessions,
        todayKey,
        settings
      ),
    [tasks, habits, habitLogs, focusSessions, todayKey, settings]
  );

  // Prioritized today's tasks (incomplete first sorted by quadrant -> time, then completed)
  const todayTasks = useMemo(() => {
    const qWeight = { q1: 0, q2: 1, q3: 2, q4: 3 };
    return tasks
      .filter(
        (t) =>
          !t.archived &&
          (t.dueDate === todayKey || (t.status === 'completed' && t.completedDate === todayKey))
      )
      .sort((a, b) => {
        if (a.status === 'completed' && b.status !== 'completed') return 1;
        if (a.status !== 'completed' && b.status === 'completed') return -1;
        if (qWeight[a.quadrant] !== qWeight[b.quadrant]) {
          return qWeight[a.quadrant] - qWeight[b.quadrant];
        }
        return (a.dueTime ?? '99:99').localeCompare(b.dueTime ?? '99:99');
      });
  }, [tasks, todayKey]);

  const todayHabits = useMemo(() => {
    const active = habits.filter((h) => !h.archived && isHabitScheduledOnDate(h, todayKey));
    const logMap = new Map(
      habitLogs.filter((l) => l.dateKey === todayKey).map((l) => [l.habitId, l])
    );
    return active.map((habit) => ({
      habit,
      log: logMap.get(habit.id),
      stats: computeHabitStats(habit, habitLogs, todayKey),
    }));
  }, [habits, habitLogs, todayKey]);

  const activeGoals = useMemo(() => goals.filter((g) => !g.completed).slice(0, 4), [goals]);

  // ── Board data: arithmetic over the user's own rows, nothing else ──────────
  // The mode is owned locally first and written to settings afterwards. The
  // board used to read only `settings.homeMode`, so a slow or refused Dexie write
  // (or a live-query that had not fired yet) made the chips look dead: you tapped
  // «فشرده» and nothing changed. A tap must be instant, and the persistence is
  // an implementation detail the reader should never have to wait for.
  const series = useMemo(
    () => buildDailySeries({ focusSessions, tasks, habitLogs }, todayKey, 14),
    [focusSessions, tasks, habitLogs, todayKey]
  );
  const comparison = useMemo(() => compareWindows(series, 7), [series]);
  const breakdown = useMemo(() => taskBreakdown(tasks), [tasks]);
  const habitMatrix = useMemo(
    () => habitWeekMatrix(habits, habitLogs, todayKey, 7),
    [habits, habitLogs, todayKey]
  );
  const upcoming = useMemo(() => upcomingByDay(tasks, todayKey, 5), [tasks, todayKey]);

  // ── Intelligence on the home board ────────────────────────────────────────
  // Two things are computed here and nowhere else: the strongest insight the
  // data supports, and the plan the measured capacity allows. Both are pure
  // functions over the same rows the cards already show, so nothing can disagree.
  const journal = useJournal();
  const moments = useJournalMoments();
  const reminders = useReminders();
  const stageSources = useMemo(
    () => ({
      tasks, habits, habitLogs, focusSessions, journal, moments,
      settings: { dailyTaskGoal: settings.dailyTaskGoal, dailyFocusGoalMinutes: settings.dailyFocusGoalMinutes },
    }),
    [tasks, habits, habitLogs, focusSessions, journal, moments, settings.dailyTaskGoal, settings.dailyFocusGoalMinutes]
  );
  const projects = useProjects();
  const stages = useProjectStages();
  const insights = useMemo(
    () =>
      pickInsights({ sessions: focusSessions, tasks, habits, habitLogs, journal, goals, todayKey }),
    [focusSessions, tasks, habits, habitLogs, journal, goals, todayKey]
  );
  const dataStep = useMemo(
    () =>
      nextDataStep({ sessions: focusSessions, tasks, habits, habitLogs, journal, goals, todayKey }),
    [focusSessions, tasks, habits, habitLogs, journal, goals, todayKey]
  );
  const plan = useMemo(
    () =>
      buildDayPlan({
        tasks,
        sessions: focusSessions,
        todayKey,
        goalMinutes: settings.dailyFocusGoalMinutes,
      }),
    [tasks, focusSessions, todayKey, settings.dailyFocusGoalMinutes]
  );

  const planApplied = (count: number) => {
    void triggerHaptic('success', settings.hapticsEnabled);
    pushToast({
      title: 'زمان‌ها ثبت شد',
      description: `${count.toLocaleString('fa-IR')} کار زمان گرفت؛ پنج تغییر اخیر در خانه برای بازگردانی دیده می‌شوند.`,
      tone: 'success',
    });
  };
  const nextTasks = useMemo(
    () =>
      todayTasks
        .filter((t) => t.status !== 'completed')
        .slice(0, 3)
        .map((t) => ({ id: t.id, title: t.title, dueTime: t.dueTime })),
    [todayTasks]
  );

  const toggleTaskById = (id: string) => {
    const task = tasks.find((t) => t.id === id);
    if (task) void handleToggleTask(task);
  };
  const editTaskById = (id: string) => {
    const task = tasks.find((t) => t.id === id);
    if (task) openEditTask(task);
  };
  const toggleHabitById = (habitId: string) => {
    const habit = habits.find((item) => item.id === habitId);
    const log = habitLogs.find((item) => item.habitId === habitId && item.dateKey === todayKey) ?? null;
    if (habit) void handleQuickHabitAction(habit, log);
  };

  // Settings search hands over here for «چیدمان صفحهٔ خانه» (R19).
  useRoomLink(HOME_LINKS, () => revealLinkedControl('home-layout-switch'));

  const chooseMode = (mode: HomeMode) => {
    setBoardMode(mode);
    storeMode(mode);
    void triggerHaptic('light', settings.hapticsEnabled);
    void updateSettings({ homeMode: mode }).catch(() => {
      pushToast({ title: 'نمای خانه ذخیره نشد', description: 'این انتخاب ممکن است پس از بازکردن دوبارهٔ برنامه حفظ نشود.', tone: 'warning' });
    });
  };

  const handleToggleTask = async (task: Task) => {
    const key = `task:${task.id}`;
    if (pendingActions.current.has(key)) return;
    pendingActions.current.add(key);
    try {
      const nextStatus = task.status === 'completed' ? 'todo' : 'completed';
      const { spawnedNext } = await setTaskStatus(task.id, nextStatus, { expected: task, patch: {} });
      void triggerHaptic(nextStatus === 'completed' ? 'success' : 'light', settings.hapticsEnabled);
      if (spawnedNext) pushToast({ title: 'تکرار بعدی زمان‌بندی شد', description: `وظیفه تکرارشونده «${task.title}» برای نوبت بعد ایجاد شد.`, tone: 'success' });
    } catch {
      pushToast({ title: 'تغییر وظیفه ثبت نشد', description: 'ممکن است وظیفه تغییر کرده باشد یا فضای ذخیره‌سازی در دسترس نباشد؛ دوباره بررسی کنید.', tone: 'warning' });
    } finally { pendingActions.current.delete(key); }
  };

  const handleQuickHabitAction = async (habit: Habit, log: HabitLog | null) => {
    const key = `habit:${habit.id}`;
    if (pendingActions.current.has(key)) return;
    pendingActions.current.add(key);
    const expected = { habit, log };
    try {
      if (log?.status === 'completed') {
        await clearHabitLog(habit.id, todayKey, expected);
        void triggerHaptic('light', settings.hapticsEnabled);
      } else if (habit.trackingMode === 'boolean') {
        await upsertHabitLog(habit.id, todayKey, 'completed', habit.targetValue, undefined, expected);
        void triggerHaptic('success', settings.hapticsEnabled);
      } else {
        // A step adds to what is stored now, not to what was last drawn: a quick
        // second tap must count instead of being refused as a conflict.
        const stored = await getStoredHabitLog(habit.id, todayKey);
        if (stored?.status === 'completed') return;
        const step = habit.targetValue >= 20 ? Math.max(5, Math.round(habit.targetValue / 4)) : 1;
        const next = Math.min(habit.targetValue, (stored?.value ?? 0) + step);
        const done = next >= habit.targetValue;
        await upsertHabitLog(habit.id, todayKey, done ? 'completed' : 'partial', next, undefined, { habit, log: stored });
        void triggerHaptic(done ? 'success' : 'light', settings.hapticsEnabled);
      }
    } catch {
      pushToast({ title: 'ثبت عادت انجام نشد', description: 'ممکن است اطلاعات عادت تغییر کرده باشد یا ذخیره‌سازی در دسترس نباشد؛ دوباره بررسی کنید.', tone: 'warning' });
    } finally { pendingActions.current.delete(key); }
  };

  const handleIncrementGoal = async (goal: Goal) => {
    const key = `goal:${goal.id}`;
    if (pendingActions.current.has(key)) return;
    pendingActions.current.add(key);
    try {
      const next = Math.min(goal.targetValue, goal.currentValue + 1);
      await updateGoal(goal.id, { currentValue: next }, goal);
      void triggerHaptic(next >= goal.targetValue ? 'success' : 'light', settings.hapticsEnabled);
    } catch {
      pushToast({ title: 'پیشرفت هدف ثبت نشد', description: 'ممکن است هدف تغییر کرده باشد یا ذخیره‌سازی در دسترس نباشد؛ دوباره بررسی کنید.', tone: 'warning' });
    } finally { pendingActions.current.delete(key); }
  };

  const taskPct = summary.todayTasksTotal
    ? Math.round((summary.todayTasksCompleted / summary.todayTasksTotal) * 100)
    : 0;
  const habitPct = summary.todayHabitsScheduled
    ? Math.round((summary.todayHabitsCompleted / summary.todayHabitsScheduled) * 100)
    : 0;
  const focusPct = Math.min(
    100,
    Math.round((summary.todayFocusMinutes / Math.max(1, summary.focusGoalMinutes)) * 100)
  );

  return (
    // `home-ready` is the stable hook the suite waits on: the visual language has
    // changed twice behind it, and tests should not care which one is current.
    <div className="space-y-5 pb-2" data-testid="home-ready">
      {/* ── PAGE HEADER ─────────────────────────────────────────────────────
          The command stage (R21): today as three lit orbits, the last 7 or 30
          days as a 3D field, all drawn from the user's own rows. Its legend is
          the hero's numbers; the board level sets how much of it unfolds. */}
      <FlagshipHero
        section="dashboard"
        icon={Planet}
        eyebrow={sectionEyebrow('dashboard')}
        title={`${getPersianGreeting()}، ${settings.displayName}`}
        meta={
          <>
            <span>{dateInfo.weekday}</span>
            <span className="opacity-50"> · </span>
            <Numeric value={dateInfo.day} variant="geo" className="text-[var(--text-2)]" />{' '}
            <span>{dateInfo.month}</span>{' '}
            <Numeric value={dateInfo.year} variant="geo" />
            <span className="opacity-50"> · </span>
            <span className="num-geo tabular-nums text-[var(--text-2)]">{clock}</span>
          </>
        }
        action={
          <button
            type="button"
            onClick={() => openCreateTask({ defaultDueDate: todayKey })}
            aria-label="افزودن سریع کار"
            className="flagship-icon-btn"
          >
            <Plus className="h-4 w-4" strokeWidth={2} />
          </button>
        }
      >
        <CommandStage
          sources={stageSources}
          accent={settings.accentColor}
          level={boardMode}
          onOpenRoom={setActiveTab}
          onOpenJournal={openJournalDay}
        />
      </FlagshipHero>

      {/* ── BOARD MODE ─────────────────────────────────────────────────────
          The first screen is a board, not a fixed page: three honest layouts
          over the same data. The only place to choose it (settings search
          links here, R19). */}
      <div id="home-layout-switch" role="group" aria-label="چیدمان خانه" className="flex items-center gap-1.5">
        {(
          [
            { id: 'cinematic', label: 'سینمایی' },
            { id: 'compact', label: 'فشرده' },
            { id: 'detailed', label: 'جزئی' },
          ] as const
        ).map((mode) => {
          const active = boardMode === mode.id;
          return (
            <button
              key={mode.id}
              type="button"
              onClick={() => chooseMode(mode.id)}
              aria-pressed={active}
              className={`min-h-11 rounded-full border px-3 py-1.5 text-xs font-medium transition-all active:scale-95 ${
                active
                  ? 'border-[var(--accent-fg)]/60 bg-[color-mix(in_srgb,var(--accent)_18%,transparent)] text-[var(--text)]'
                  : 'border-[var(--border)] text-[var(--text-3)] hover:text-[var(--text-2)]'
              }`}
            >
              {mode.label}
            </button>
          );
        })}
        <span className="ms-auto text-xs text-[var(--text-3)]" aria-hidden="true">چیدمان خانه</span>
      </div>

      {/* ── TODAY ─────────────────────────────────────────────────────────── */}
      <DepthStage className="dashboard-depth-stage">
      <Rail className="dashboard-progress p-4">
        <div className="flex items-end justify-between gap-4">
          <div>
            <span className="eyebrow block">PROGRESS</span>
            <div className="mt-1.5 flex items-baseline gap-0.5">
              <Numeric
                value={summary.dailyProgressPercent}
                variant="display"
                className="text-[2.75rem] font-bold leading-none text-[var(--text)]"
              />
              <span className="num-display text-base font-medium text-[var(--text-3)]">%</span>
            </div>
            <p className="mt-1 text-xs text-[var(--text-2)]">پیشرفت امروز</p>
          </div>

          <button type="button" onClick={() => setActiveTab('focus')} className="min-h-11 text-end">
            <span className="block text-xs text-[var(--text-2)]">تمرکز امروز</span>
            <Numeric
              value={formatDurationShort(summary.todayFocusMinutes)}
              className="mt-0.5 block text-[15px] font-semibold text-[var(--accent-fg)]"
            />
            <span className="num-geo mt-1 block text-[11px] text-[var(--text-2)]">
              هدف <Numeric value={summary.focusGoalMinutes} variant="geo" /> دقیقه
            </span>
          </button>
        </div>

        <div className="mt-4 grid grid-cols-3 gap-3">
          {[
            { label: 'کارها', done: summary.todayTasksCompleted, total: summary.todayTasksTotal, pct: taskPct, tab: 'tasks' as const },
            { label: 'عادت‌ها', done: summary.todayHabitsCompleted, total: summary.todayHabitsScheduled, pct: habitPct, tab: 'habits' as const },
            { label: 'تمرکز', done: summary.todayFocusMinutes, total: summary.focusGoalMinutes, pct: focusPct, tab: 'focus' as const },
          ].map((row) => (
            <button
              key={row.label}
              type="button"
              onClick={() => setActiveTab(row.tab)}
              className="group min-h-12 text-start"
            >
              <span className="flex items-baseline gap-1">
                <Numeric
                  value={row.done}
                  variant="geo"
                  className="text-[13px] font-bold text-[var(--text)]"
                />
                <span className="num-geo text-[10px] text-[var(--text-3)]">/ {row.total}</span>
              </span>
              <span className="mt-1.5 block h-[2px] w-full overflow-hidden rounded-full bg-white/8">
                <span
                  className="block h-full rounded-full transition-[width] duration-500"
                  style={{ width: `${row.pct}%`, background: 'var(--accent-fg)' }}
                />
              </span>
              <span className="mt-1.5 block text-xs text-[var(--text-2)] group-hover:text-[var(--text)]">
                {row.label}
              </span>
            </button>
          ))}
        </div>
      </Rail>
      </DepthStage>

      {/* ── PRIMARY ACTION ─────────────────────────────────────────────────── */}
      <button
        type="button"
        onClick={() => setActiveTab('focus')}
        className="btn-royal flex w-full items-center justify-between gap-2 rounded-[var(--r-rail)] px-4 py-3"
      >
        <span className="flex items-center gap-2 text-[12px] font-semibold">
          <Timer className="h-4 w-4" strokeWidth={2} />
          شروع تمرکز
        </span>
        <span className="num-geo text-[11px] font-medium opacity-80">
          <Numeric value={settings.pomodoroFocusMin} variant="geo" /> دقیقه
        </span>
      </button>

      {/* ── EVERY ROOM AT A GLANCE — counted, never estimated ─────────────── */}
      <FunctionOverview
        tasks={tasks}
        habits={habits}
        habitLogs={habitLogs}
        focusSessions={focusSessions}
        goals={goals}
        moments={moments}
        reminders={reminders}
        settings={settings}
        dense={boardMode === 'compact'}
        onOpen={setActiveTab}
        onOpenJournal={() => openJournalDay(todayKey)}
        onOpenReminders={openReminders}
        onOpenGoals={() => setActiveTab('analytics')}
      />

      {/* ── JOURNAL — the day, in your own words ────────────────────────────── */}
      <JournalCard onOpenJournal={() => openJournalDay(todayKey)} />
      <ModalSheet open={journalOpen} onClose={() => setJournalOpen(false)} title="ژورنال" subtitle="روزهایت به زبان خودت؛ فقط روی همین دستگاه.">
        <Suspense fallback={<p className="jr-muted">در حال باز کردن ژورنال…</p>}>
          <JournalView dateKey={journalDay} onDateKeyChange={setJournalDay} />
        </Suspense>
      </ModalSheet>
      <RecentTimeChanges />

      {/* ── OVERDUE — clear, calm, and large enough to act on ─────────────── */}
      {summary.overdueCount > 0 && (
        <m.button
          type="button"
          onClick={() => setActiveTab('tasks')}
          initial={motionEnabled ? { opacity: 0, y: 8 } : false}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: motionEnabled ? 0.4 : 0, ease: [0.22, 1, 0.36, 1] }}
          whileTap={motionEnabled ? { scale: 0.99 } : undefined}
          className="group relative isolate flex min-h-[92px] w-full items-center gap-3 overflow-hidden rounded-[18px] border border-[color-mix(in_srgb,var(--danger-fg)_26%,var(--border))] bg-[linear-gradient(115deg,color-mix(in_srgb,var(--danger)_12%,var(--surface-1)),color-mix(in_srgb,var(--surface-1)_90%,var(--danger)_4%))] px-4 py-3 text-start shadow-[inset_0_1px_0_rgba(255,255,255,.04),0_8px_24px_color-mix(in_srgb,var(--danger)_7%,transparent)] transition-colors hover:border-[color-mix(in_srgb,var(--danger-fg)_42%,var(--border))] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--danger-fg)]"
        >
          <span aria-hidden="true" className="absolute inset-y-3 start-0 w-[3px] rounded-full bg-[var(--danger-fg)] shadow-[0_0_14px_color-mix(in_srgb,var(--danger-fg)_45%,transparent)]" />
          <span className="grid h-11 w-11 shrink-0 place-items-center rounded-[14px] border border-[color-mix(in_srgb,var(--danger-fg)_22%,transparent)] bg-[color-mix(in_srgb,var(--danger)_15%,transparent)] text-[var(--danger-fg)] transition-transform duration-300 group-hover:scale-105">
            <AlertCircle className="h-5 w-5" />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-[11px] font-bold text-[var(--danger-fg)]">نیاز به رسیدگی</span>
            <span className="mt-1 flex flex-wrap items-baseline gap-x-1.5 gap-y-0.5">
              <Numeric value={summary.overdueCount} variant="display" className="text-[25px] font-bold leading-none text-[var(--text)]" />
              <span className="text-[13px] font-semibold text-[var(--text)]">وظیفه عقب‌افتاده</span>
            </span>
            <span className="mt-1 block text-[11px] leading-5 text-[var(--text-2)]">برای مرور و انتخاب قدم بعدی باز کن</span>
          </span>
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-full border border-[var(--border)] bg-[color-mix(in_srgb,var(--surface-1)_50%,transparent)] text-[var(--text-2)] transition-all group-hover:border-[var(--danger-fg)]/40 group-hover:text-[var(--danger-fg)]">
            <ArrowUpLeft className="h-4 w-4" />
          </span>
        </m.button>
      )}

      {/* ── SYSTEM — measured on this device; open by default on the detailed board ── */}
      <SystemStatusPanel
        key={`status-${boardMode}`}
        settings={settings}
        tasks={tasks}
        habits={habits}
        habitLogs={habitLogs}
        reminders={reminders}
        defaultOpen={boardMode === 'detailed'}
        onOpen={setActiveTab}
        onOpenReminders={openReminders}
      />

      {!settings.hasSampleData && <SampleDataControl />}

      {/* ── SHOWCASE BOARD ───────────────────────────────────────────────── */}
      <m.div
        key={boardMode}
        initial={{ opacity: 0, y: 8 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.28, ease: [0.22, 1, 0.36, 1] }}
      >
      {boardMode === 'compact' ? (
        <div className="space-y-2.5">
          <FocusShowcase
            minutes={summary.todayFocusMinutes}
            goalMinutes={summary.focusGoalMinutes}
            series={series}
            onStart={() => setActiveTab('focus')}
          />
          <TasksShowcase
            dense
            breakdown={breakdown}
            nextTasks={nextTasks}
            onToggle={toggleTaskById}
            onOpenTask={editTaskById}
            onOpenAll={() => setActiveTab('tasks')}
          />
          <HabitsShowcase
            matrix={habitMatrix}
            onToggle={toggleHabitById}
            onOpenAll={() => setActiveTab('habits')}
            onStart={() => setActiveTab('habits')}
          />
          <AnalyticsShowcase
            series={series}
            comparison={comparison}
            onOpen={() => setActiveTab('analytics')}
          />
          <InsightShowcase
            dense
            insight={insights[0] ?? null}
            nextStep={dataStep}
            onAction={() => {
              const tab = insights[0]?.action?.tab;
              if (tab) setActiveTab(tab);
            }}
            onOpenAnalytics={() => setActiveTab('analytics')}
          />
        </div>
      ) : (
        <div className="space-y-2.5">
          <InsightShowcase
            insight={insights[0] ?? null}
            nextStep={dataStep}
            onAction={() => {
              const tab = insights[0]?.action?.tab;
              if (tab) setActiveTab(tab);
            }}
            onOpenAnalytics={() => setActiveTab('analytics')}
          />
          <PlanShowcase
            plan={plan}
            onApply={() => setPlanOpen(true)}
            onOpenTasks={() => setActiveTab('tasks')}
          />
          <FocusShowcase
            minutes={summary.todayFocusMinutes}
            goalMinutes={summary.focusGoalMinutes}
            series={series}
            onStart={() => setActiveTab('focus')}
          />
          {boardMode === 'detailed' && (
            <CalendarShowcase
              upcoming={upcoming}
              onOpen={() => setActiveTab('calendar')}
            />
          )}
          <TasksShowcase
            breakdown={breakdown}
            nextTasks={nextTasks}
            onToggle={toggleTaskById}
            onOpenTask={editTaskById}
            onOpenAll={() => setActiveTab('tasks')}
          />
          <HabitsShowcase
            matrix={habitMatrix}
            onToggle={toggleHabitById}
            onOpenAll={() => setActiveTab('habits')}
            onStart={() => setActiveTab('habits')}
          />
          <AnalyticsShowcase
            series={series}
            comparison={comparison}
            onOpen={() => setActiveTab('analytics')}
          />
        </div>
      )}
      </m.div>

      {/* ── TASKS ─────────────────────────────────────────────────────────── */}
      {boardMode === 'detailed' && (
        <>
      <section className="space-y-2">
        <SectionHeader
          size="section"
          title="کارهای مهم امروز"
          action={
            <button
              type="button"
              onClick={() => setActiveTab('tasks')}
              className="flex items-center gap-1 text-[10.5px] font-medium text-[var(--accent-fg)]"
            >
              همه
              <ArrowUpLeft className="h-3 w-3" />
            </button>
          }
        />

        {todayTasks.length === 0 ? (
          <Rail>
            <RailRow as="button" onClick={() => openCreateTask({ defaultDueDate: todayKey })}>
              <span className="flex-1 text-[11px] text-[var(--text-3)]">
                برای امروز کاری ثبت نشده است.
              </span>
              <span className="text-[10.5px] font-medium text-[var(--accent-fg)]">افزودن</span>
            </RailRow>
          </Rail>
        ) : (
          <Rail>
            {todayTasks.slice(0, 6).map((task) => {
              const isDone = task.status === 'completed';
              const doneSubs = task.subtasks.filter((s) => s.completed).length;
              return (
                <RailRow key={task.id}>
                  <button
                    type="button"
                    onClick={() => void handleToggleTask(task)}
                    aria-label={isDone ? `بازگرداندن ${task.title}` : `تکمیل ${task.title}`}
                    aria-pressed={isDone}
                    className={`grid h-[18px] w-[18px] shrink-0 place-items-center rounded-[5px] border transition-colors ${
                      isDone
                        ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-on)]'
                        : 'border-white/20 text-transparent hover:border-[var(--accent-fg)]'
                    }`}
                  >
                    <Check className="h-3 w-3" strokeWidth={3} />
                  </button>

                  <span
                    aria-hidden="true"
                    className="h-[18px] w-[2px] shrink-0 rounded-full"
                    style={{
                      background: PRIORITY_META[task.priority].dotColor,
                      opacity: isDone ? 0.3 : 0.9,
                    }}
                  />

                  <button
                    type="button"
                    onClick={() => openEditTask(task)}
                    className="min-w-0 flex-1 text-start"
                  >
                    <span
                      className={`block truncate text-[12.5px] ${
                        isDone ? 'text-[var(--text-3)] line-through' : 'text-[var(--text)]'
                      }`}
                    >
                      {task.title}
                    </span>
                    {(doneSubs > 0 || task.dueTime) && (
                      <span className="mt-0.5 flex items-center gap-1.5 text-[9.5px] text-[var(--text-3)]">
                        {task.dueTime && <span className="num-geo">{task.dueTime}</span>}
                        {doneSubs > 0 && (
                          <span>
                            <Numeric value={`${doneSubs}/${task.subtasks.length}`} variant="geo" /> زیرکار
                          </span>
                        )}
                      </span>
                    )}
                  </button>

                  <ChevronLeft className="h-3.5 w-3.5 shrink-0 text-[var(--text-3)]" />
                </RailRow>
              );
            })}
          </Rail>
        )}
      </section>

      {/* ── HABITS (horizontal rail) ───────────────────────────────────────── */}
      <section className="space-y-2">
        <SectionHeader
          size="section"
          title="عادت‌های امروز"
          action={
            <button
              type="button"
              onClick={() => setActiveTab('habits')}
              className="flex items-center gap-1 text-[10.5px] font-medium text-[var(--accent-fg)]"
            >
              همه
              <ArrowUpLeft className="h-3 w-3" />
            </button>
          }
        />

        {todayHabits.length === 0 ? (
          <Rail>
            <RailRow>
              <span className="text-[11px] text-[var(--text-3)]">
                عادتی برای امروز برنامه‌ریزی نشده است.
              </span>
            </RailRow>
          </Rail>
        ) : (
          <div className="no-scrollbar -mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
            {todayHabits.map(({ habit, log, stats }) => {
              const isCompleted = log?.status === 'completed';
              const currentVal = log?.value ?? 0;
              return (
                <button
                  key={habit.id}
                  type="button"
                  aria-label={habit.trackingMode === 'quantitative' ? `${habit.name} — ${currentVal} از ${habit.targetValue}` : `${habit.name} — ${isCompleted ? 'ثبت شده' : 'ثبت نشده'}`}
                  onClick={() => void handleQuickHabitAction(habit, log ?? null)}
                  className="flex shrink-0 items-center gap-2.5 rounded-[var(--r-rail)] border px-3 py-2.5 transition-colors"
                  style={{
                    borderColor: isCompleted
                      ? 'color-mix(in srgb, var(--accent-fg) 45%, transparent)'
                      : 'var(--border)',
                    background: isCompleted
                      ? 'color-mix(in srgb, var(--accent) 12%, transparent)'
                      : 'var(--surface-1)',
                  }}
                >
                  <span
                    className="grid h-7 w-7 place-items-center rounded-full"
                    style={{
                      background: isCompleted
                        ? 'var(--accent)'
                        : 'color-mix(in srgb, var(--accent-fg) 12%, transparent)',
                      color: isCompleted ? 'var(--accent-on)' : 'var(--accent-fg)',
                    }}
                  >
                    {isCompleted ? (
                      <Check className="h-3.5 w-3.5" strokeWidth={3} />
                    ) : (
                      <HabitIcon name={habit.icon} className="h-3.5 w-3.5" color="currentColor" />
                    )}
                  </span>
                  <span className="text-start">
                    <span className="block max-w-[104px] truncate text-[11px] font-medium text-[var(--text)]">
                      {habit.name}
                    </span>
                    <span className="mt-0.5 flex items-center gap-1 text-[9px] text-[var(--text-3)]">
                      {habit.trackingMode === 'quantitative' ? (
                        <span>
                          <Numeric value={`${currentVal}/${habit.targetValue}`} variant="geo" /> {habit.unit}
                        </span>
                      ) : (
                        <span>{isCompleted ? 'ثبت شد' : 'ثبت نشده'}</span>
                      )}
                      <span className="opacity-60">·</span>
                      <Numeric value={stats.currentStreak} variant="geo" />
                      <span>روز</span>
                    </span>
                  </span>
                </button>
              );
            })}
          </div>
        )}
      </section>

      {/* ── GOALS ─────────────────────────────────────────────────────────── */}
      <section className="space-y-2">
        <SectionHeader
          size="section"
          title="اهداف فعال"
          action={
            <button
              type="button"
              onClick={() => setGoalModalState({ open: true, goal: null })}
              className="flex items-center gap-1 text-[10.5px] font-medium text-[var(--accent-fg)]"
            >
              <Plus className="h-3 w-3" />
              هدف جدید
            </button>
          }
        />

        {activeGoals.length === 0 ? (
          <Rail>
            <RailRow as="button" onClick={() => setGoalModalState({ open: true, goal: null })}>
              <span className="flex-1 text-[11px] text-[var(--text-3)]">
                هدفی تعریف نشده است؛ یک چشم‌انداز فصلی بساز.
              </span>
              <span className="text-[10.5px] font-medium text-[var(--accent-fg)]">افزودن</span>
            </RailRow>
          </Rail>
        ) : (
          <Rail>
            {activeGoals.slice(0, 4).map((goal) => {
              // Progress is earned from linked tasks when there are any, and
              // self-reported only when the goal has no task-shaped work.
              const progress = computeGoalProgress(goal, tasks, { projects, stages });
              const pct = progress.percent;
              return (
                <RailRow key={goal.id}>
                  <button
                    type="button"
                    onClick={() => setGoalModalState({ open: true, goal })}
                    className="min-w-0 flex-1 text-start"
                  >
                    <span className="flex items-baseline justify-between gap-2">
                      <span className="truncate text-[11.5px] font-medium text-[var(--text)]">
                        {goal.title}
                      </span>
                      <span className="num-geo shrink-0 text-[9.5px] text-[var(--text-3)]">
                        <Numeric
                          value={`${progress.current}/${progress.target}`}
                          variant="geo"
                        />
                        {progress.mode === 'linked' && (
                          <span className="ms-1 text-[8.5px] text-[var(--text-3)]">کار</span>
                        )}
                        {progress.mode === 'projects' && (
                          <span className="ms-1 text-[8.5px] text-[var(--text-3)]">از پروژه</span>
                        )}
                      </span>
                    </span>
                    <span className="mt-1.5 flex items-center gap-2">
                      <MotionProgress
                        value={pct}
                        label={`پیشرفت هدف ${goal.title}`}
                        className="h-[2px] flex-1 overflow-hidden rounded-full bg-white/8"
                        fillClassName="block h-full rounded-full bg-[var(--accent)]"
                      />
                      <Numeric
                        value={pct}
                        suffix="%"
                        className="w-8 text-end text-[10px] font-semibold text-[var(--accent-fg)]"
                      />
                    </span>
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleIncrementGoal(goal)}
                    aria-label={`افزایش پیشرفت ${goal.title}`}
                    className="grid h-7 w-7 shrink-0 place-items-center rounded-full border border-[var(--border)] text-[var(--text-2)] transition-colors hover:border-[var(--accent-fg)]/50 hover:text-[var(--accent-fg)]"
                  >
                    <Plus className="h-3 w-3" />
                  </button>
                </RailRow>
              );
            })}
          </Rail>
        )}
      </section>

      {/* ── MONTHLY REPORT LINK ───────────────────────────────────────────── */}
      <Rail>
        <RailRow as="button" onClick={() => setActiveTab('analytics')}>
          <span className="flex-1 text-[11px] text-[var(--text-2)]">
            گزارش ماهانه و تحلیل واقعی عملکرد
          </span>
          <ArrowUpLeft className="h-3.5 w-3.5 text-[var(--accent-fg)]" />
        </RailRow>
      </Rail>
        </>
      )}

      <DayPlanSheet open={planOpen} onClose={() => setPlanOpen(false)} plan={plan} onApplied={planApplied} />
      <GoalModal
        open={goalModalState.open}
        goal={goalModalState.goal}
        onClose={() => setGoalModalState({ open: false, goal: null })}
      />
    </div>
  );
}

/* ── Home-mode persistence ────────────────────────────────────────────────────
   Two places on purpose: `localStorage` answers instantly (and survives a hard
   reload even before Dexie opens), while the settings row is what backup, restore
   and cross-device import carry. localStorage wins only when Dexie has no opinion. */

// The helpers live in lib/homeMode.ts so Settings writes the same two places.
