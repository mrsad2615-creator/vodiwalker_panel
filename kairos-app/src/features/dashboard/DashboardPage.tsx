import { lazy, Suspense, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { requestRoomLink, revealLinkedControl, useRoomLink, type RoomLink } from '@/lib/roomLinks';
import { AlertCircle, ArrowUpLeft, Check, ChevronLeft, Planet, Plus, SlidersHorizontal } from '@/components/ui/icons';
import type { Goal, Habit, HabitLog, Task } from '@/types/domain';
import {
  clearHabitLog,
  createTask,
  getStoredHabitLog,
  setTaskStatus,
  updateGoal,
  updateSettings,
  updateTask,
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
import { PRIORITY_META } from '@/lib/format';
import { triggerHaptic } from '@/lib/native';
import { useAppActions, useAppStores } from '@/context/AppContext';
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
import { JournalCard } from '@/features/journal/JournalCard';
import { nextDataStep, pickInsights } from '@/lib/insights';
import { buildDayPlan } from '@/lib/planner';
import { DayPlanSheet } from './DayPlanSheet';
import { RecentTimeChanges } from './RecentTimeChanges';
import { readStoredMode, storeMode } from '@/lib/homeMode';
import { addMoment } from '@/lib/journalMoments';
import { fa } from '@/lib/persianDigits';
import { NumeralScriptContext } from '@/lib/numeralScript';
import { rankNextSteps, taskClock } from '@/lib/nextStep';
import { buildBriefing } from '@/lib/briefing';
import type { CaptureResult } from '@/lib/quickCapture';
import { hasProgress } from '@/lib/chrono/persistence';
import { useMinuteOfDay } from '@/components/scenes/useMinuteClock';
import {
  normalizeHomeBoard,
  readStoredHomeBoard,
  storeHomeBoard,
  top3For,
  visibleBlocks,
  type HomeBlockId,
  type HomeBoardPrefs,
} from '@/lib/homeLayout';
import {
  BriefingCard,
  buildTimeline,
  GoalsBlock,
  HomeLayoutSheet,
  NextStepCard,
  QuickCapture,
  relativeDayLabel,
  TodayTimeline,
  type CaptureHandlers,
  type StepHandlers,
} from './CommandCenter';

const HOME_LINKS: readonly RoomLink[] = ['home-layout'];
// «ژورنال امروز» opens over Home; its code loads only when it is first opened.
const JournalView = lazy(() => import('@/features/journal/JournalView').then((module) => ({ default: module.JournalView })));

export function DashboardPage() {
  const {
    setActiveTab, openCreateTask, openEditTask, pushToast,
    setFocusLinkedTask, startOrResumeFocus, setFocusMode, setChronoConfig,
  } = useAppActions();
  const stores = useAppStores();
  const settings = useSettings();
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

  // ── «فرمانگاه امروز» (R32): the personal board, the smart day, quick capture ──
  // The minute clock drives «now» for the ranking, the briefing phase and the
  // timeline's «اکنون» line; it re-renders Home at most once a minute.
  const minuteOfDay = useMinuteOfDay();
  const now = useMemo(() => {
    const date = new Date();
    date.setHours(Math.floor(minuteOfDay / 60), minuteOfDay % 60, 0, 0);
    return date;
  }, [minuteOfDay]);

  // The personal board: the user's order, hidden blocks and the hero's opening
  // view. Like the board level, a change shows on the tap itself; the settings
  // row (backup, restore) is written behind it and wins when it changes.
  const [prefs, setPrefs] = useState<HomeBoardPrefs>(() => readStoredHomeBoard() ?? normalizeHomeBoard(settings.homeBoard));
  const [layoutOpen, setLayoutOpen] = useState(false);
  useEffect(() => {
    if (!settings.homeBoard) return undefined;
    const next = normalizeHomeBoard(settings.homeBoard);
    const frame = window.requestAnimationFrame(() => {
      setPrefs(next);
      storeHomeBoard(next);
    });
    return () => window.cancelAnimationFrame(frame);
  }, [settings.homeBoard]);
  const changePrefs = useCallback((next: HomeBoardPrefs) => {
    setPrefs(next);
    storeHomeBoard(next);
    void updateSettings({ homeBoard: next }).catch(() => {
      pushToast({ title: 'چیدمان خانه ذخیره نشد', description: 'این چیدمان روی همین صفحه می‌ماند، اما ممکن است پس از بازکردن دوبارهٔ برنامه حفظ نشود.', tone: 'warning' });
    });
  }, [pushToast]);

  const top3Today = top3For(prefs, todayKey);
  const top3TodayTasks = useMemo(
    () => top3Today.map((id) => tasks.find((task) => task.id === id)).filter((task): task is Task => Boolean(task && !task.archived)),
    [top3Today, tasks]
  );
  const journalWrittenToday = useMemo(
    () => journal.some((entry) => entry.dateKey === todayKey) || moments.some((moment) => moment.dateKey === todayKey),
    [journal, moments, todayKey]
  );
  const nextSteps = useMemo(
    () => rankNextSteps({
      tasks, habits, habitLogs, sessions: focusSessions, todayKey, now,
      focusGoalMinutes: settings.dailyFocusGoalMinutes, top3: top3Today, journalWrittenToday,
    }),
    [tasks, habits, habitLogs, focusSessions, todayKey, now, settings.dailyFocusGoalMinutes, top3Today, journalWrittenToday]
  );
  const briefing = useMemo(
    () => buildBriefing({ tasks, habits, habitLogs, sessions: focusSessions, todayKey, now, focusGoalMinutes: settings.dailyFocusGoalMinutes }),
    [tasks, habits, habitLogs, focusSessions, todayKey, now, settings.dailyFocusGoalMinutes]
  );
  const timeline = useMemo(
    () => buildTimeline({ tasks, habits, habitLogs, sessions: focusSessions, todayKey }),
    [tasks, habits, habitLogs, focusSessions, todayKey]
  );
  const captureHabits = useMemo(
    () => habits.filter((habit) => !habit.archived).map((habit) => ({
      id: habit.id, name: habit.name, trackingMode: habit.trackingMode, targetValue: habit.targetValue, unit: habit.unit,
    })),
    [habits]
  );
  const captureRef = useRef<HTMLInputElement>(null);

  // A focus session is never reset from Home: with one in progress, every
  // «start» goes to the running timer instead.
  const startFocus = (taskId: string | null, minutes?: number | null) => {
    if (hasProgress(stores.focus.get())) {
      pushToast({ title: 'یک جلسهٔ تمرکز در جریان است', description: 'ادامه‌اش در بخش تمرکز است.', tone: 'default' });
      setActiveTab('focus');
      return;
    }
    if (minutes) {
      setFocusMode('countdown');
      setChronoConfig({ countdownMinutes: minutes });
    }
    setFocusLinkedTask(taskId);
    startOrResumeFocus();
    setActiveTab('focus');
  };

  const findOpenTask = (title: string) => {
    const wanted = title.trim();
    if (!wanted) return null;
    const open = tasks.filter((task) => !task.archived && task.status !== 'completed');
    return open.find((task) => task.title.trim() === wanted) ?? open.find((task) => task.title.includes(wanted) || wanted.includes(task.title.trim())) ?? null;
  };

  const captureHandlers: CaptureHandlers = {
    onTask: async (result: CaptureResult) => {
      try {
        await createTask({
          title: result.title || 'کار تازه',
          description: '',
          dueDate: result.dueDate,
          dueTime: result.dueTime,
          priority: result.priority ?? 'medium',
          quadrant: result.priority === 'high' ? 'q1' : 'q2',
          category: 'work',
          tags: [],
          status: 'todo',
          subtasks: [],
          recurrence: 'none',
          reminderEnabled: false,
          reminderOffsetMin: 15,
          estimateMin: result.minutes ?? null,
        });
        void triggerHaptic('success', settings.hapticsEnabled);
        const when = [result.dueDate ? relativeDayLabel(result.dueDate, todayKey) : '', result.dueTime ? `ساعت ${fa(result.dueTime)}` : ''].filter(Boolean).join('، ');
        pushToast({ title: 'کار ثبت شد', description: when ? `«${result.title}»، ${when}` : `«${result.title}» بدون تاریخ`, tone: 'success' });
        return true;
      } catch {
        pushToast({ title: 'کار ثبت نشد', description: 'فضای ذخیره‌سازی در دسترس نبود؛ متن در کادر مانده است.', tone: 'warning' });
        return false;
      }
    },
    onMoment: async (result: CaptureResult, text: string) => {
      try {
        // A day in the past («دیروز …») is written on that day; anything else on now.
        const at = result.dueDate && result.dueDate < todayKey ? new Date(`${result.dueDate}T12:00:00`).toISOString() : undefined;
        await addMoment({ kind: result.momentKind ?? 'moment', text, at });
        void triggerHaptic('success', settings.hapticsEnabled);
        pushToast({ title: 'در ژورنال نشست', description: at ? `برای ${relativeDayLabel(result.dueDate!, todayKey)}` : 'در لحظه‌های امروز', tone: 'success' });
        return true;
      } catch {
        pushToast({ title: 'لحظه ثبت نشد', description: 'فضای ذخیره‌سازی در دسترس نبود؛ متن در کادر مانده است.', tone: 'warning' });
        return false;
      }
    },
    onHabit: async (result: CaptureResult) => {
      const habit = habits.find((item) => item.id === result.habitId);
      if (!habit) return false;
      try {
        const stored = await getStoredHabitLog(habit.id, todayKey);
        const expected = { habit, log: stored };
        if (habit.trackingMode === 'boolean') {
          if (stored?.status !== 'completed') await upsertHabitLog(habit.id, todayKey, 'completed', habit.targetValue, undefined, expected);
          pushToast({ title: 'عادت ثبت شد', description: `${habit.name}، امروز انجام شد`, tone: 'success' });
        } else {
          const next = Math.min(habit.targetValue, (stored?.value ?? 0) + Math.max(1, result.habitValue ?? 1));
          const done = next >= habit.targetValue;
          await upsertHabitLog(habit.id, todayKey, done ? 'completed' : 'partial', next, undefined, expected);
          pushToast({ title: 'عادت ثبت شد', description: `${habit.name}، ${fa(next)} از ${fa(habit.targetValue)} ${habit.unit ?? ''}`.trim(), tone: 'success' });
        }
        void triggerHaptic('success', settings.hapticsEnabled);
        return true;
      } catch {
        pushToast({ title: 'ثبت عادت انجام نشد', description: 'ممکن است عادت تغییر کرده باشد یا ذخیره‌سازی در دسترس نباشد.', tone: 'warning' });
        return false;
      }
    },
    onFocus: (result: CaptureResult) => {
      startFocus(findOpenTask(result.title)?.id ?? null, result.minutes);
      return true;
    },
  };

  const stepHandlers: StepHandlers = {
    onCompleteTask: toggleTaskById,
    onOpenTask: editTaskById,
    onFocusTask: (taskId) => startFocus(taskId),
    onLogHabit: toggleHabitById,
    onOpenJournal: () => openJournalDay(todayKey),
    onCapture: () => captureRef.current?.focus(),
  };

  // Evening review: leftovers go to tomorrow in one transaction each, and the
  // last move can be taken back (dates and postpone counts restored).
  const [lastMove, setLastMove] = useState<Array<Pick<Task, 'id' | 'dueDate' | 'postponeCount'>>>([]);
  const moveToTomorrow = async (ids: string[]) => {
    const moved: Array<Pick<Task, 'id' | 'dueDate' | 'postponeCount'>> = [];
    for (const id of ids) {
      const task = tasks.find((item) => item.id === id);
      if (!task) continue;
      try {
        if (await updateTask(id, { dueDate: briefing.tomorrowKey })) moved.push({ id, dueDate: task.dueDate, postponeCount: task.postponeCount });
      } catch {
        /* the rest still move; the count below says how many did */
      }
    }
    setLastMove(moved);
    if (moved.length > 0) void triggerHaptic('success', settings.hapticsEnabled);
    else pushToast({ title: 'جابه‌جایی انجام نشد', description: 'ممکن است کارها تغییر کرده باشند؛ دوباره بررسی کن.', tone: 'warning' });
  };
  const undoMove = async () => {
    let failed = 0;
    for (const item of lastMove) {
      try {
        await updateTask(item.id, { dueDate: item.dueDate, postponeCount: item.postponeCount });
      } catch {
        failed += 1;
      }
    }
    setLastMove([]);
    if (failed > 0) pushToast({ title: 'بازگرداندن کامل نشد', description: `${fa(failed)} کار برنگشت؛ از بخش وظایف بررسی کن.`, tone: 'warning' });
  };
  const saveTop3 = async (ids: string[]) => {
    changePrefs({ ...prefs, top3: { dateKey: briefing.tomorrowKey, ids: ids.slice(0, 3) } });
    void triggerHaptic('success', settings.hapticsEnabled);
    pushToast({ title: 'برنامهٔ فردا ثبت شد', description: 'فردا صبح همین‌ها اول خانه‌اند.', tone: 'success' });
  };


  const blocks = visibleBlocks(prefs, boardMode);
  const detailed = boardMode === 'detailed';
  const compact = boardMode === 'compact';

  const renderBlock = (id: HomeBlockId) => {
    switch (id) {
      case 'timeline':
        return (
          <TodayTimeline
            key={id}
            items={timeline.items}
            untimed={timeline.untimed}
            nowMinute={minuteOfDay}
            onOpenTask={editTaskById}
            onToggleTask={toggleTaskById}
            onToggleHabit={toggleHabitById}
            onPlan={() => setPlanOpen(true)}
            footer={compact ? <RecentTimeChanges /> : (
              <>
                <PlanShowcase plan={plan} onApply={() => setPlanOpen(true)} onOpenTasks={() => setActiveTab('tasks')} />
                <RecentTimeChanges />
              </>
            )}
          />
        );
      case 'briefing':
        return (
          <BriefingCard
            key={id}
            briefing={briefing}
            todayKey={todayKey}
            top3Today={top3TodayTasks}
            top3Tomorrow={top3For(prefs, briefing.tomorrowKey)}
            movedCount={lastMove.length}
            onMoveToTomorrow={moveToTomorrow}
            onUndoMove={undoMove}
            onSaveTop3={saveTop3}
            onOpenTask={editTaskById}
          />
        );
      case 'tasks':
        return (
          <section key={id} className="hc-stack" aria-label="کارها">
            {summary.overdueCount > 0 && (
              <button type="button" onClick={() => setActiveTab('tasks')} className="hc-overdue">
                <span className="hc-overdue__icon" aria-hidden="true"><AlertCircle className="h-5 w-5" /></span>
                <span className="min-w-0 flex-1">
                  <span className="hc-overdue__label">نیاز به رسیدگی</span>
                  <span className="hc-overdue__value">{fa(summary.overdueCount)} وظیفه عقب‌افتاده</span>
                </span>
                <ArrowUpLeft className="h-4 w-4 shrink-0" aria-hidden="true" />
              </button>
            )}
            <TasksShowcase
              dense={compact}
              breakdown={breakdown}
              nextTasks={nextTasks}
              onToggle={toggleTaskById}
              onOpenTask={editTaskById}
              onOpenAll={() => setActiveTab('tasks')}
            />
            {detailed && renderTaskLedger()}
          </section>
        );
      case 'focus':
        return (
          <FocusShowcase
            key={id}
            minutes={summary.todayFocusMinutes}
            goalMinutes={summary.focusGoalMinutes}
            series={series}
            onStart={() => setActiveTab('focus')}
          />
        );
      case 'habits':
        return (
          <section key={id} className="hc-stack" aria-label="عادت‌ها">
            <HabitsShowcase
              matrix={habitMatrix}
              onToggle={toggleHabitById}
              onOpenAll={() => setActiveTab('habits')}
              onStart={() => setActiveTab('habits')}
            />
            {detailed && renderHabitRail()}
          </section>
        );
      case 'journal':
        return <JournalCard key={id} onOpenJournal={() => openJournalDay(todayKey)} />;
      case 'goals':
        return (
          <GoalsBlock
            key={id}
            goals={activeGoals}
            tasks={tasks}
            projects={projects}
            stages={stages}
            onOpenGoal={(goal) => setGoalModalState({ open: true, goal })}
            onIncrement={(goal) => void handleIncrementGoal(goal)}
          />
        );
      case 'trends':
        return (
          <section key={id} className="hc-stack" aria-label="روندها و بینش">
            <AnalyticsShowcase dense={compact} series={series} comparison={comparison} onOpen={() => setActiveTab('analytics')} />
            <InsightShowcase
              dense={compact}
              insight={insights[0] ?? null}
              nextStep={dataStep}
              onAction={() => {
                const tab = insights[0]?.action?.tab;
                if (tab) setActiveTab(tab);
              }}
              onOpenAnalytics={() => setActiveTab('analytics')}
            />
            {detailed && <CalendarShowcase upcoming={upcoming} onOpen={() => setActiveTab('calendar')} />}
            {detailed && (
              <Rail>
                <RailRow as="button" onClick={() => setActiveTab('analytics')}>
                  <span className="flex-1 text-[12px] text-[var(--text-2)]">گزارش ماهانه و تحلیل واقعی عملکرد</span>
                  <ArrowUpLeft className="h-3.5 w-3.5 text-[var(--accent-fg)]" />
                </RailRow>
              </Rail>
            )}
          </section>
        );
      case 'rooms':
        return (
          <section key={id} className="hc-stack" aria-label="بخش‌ها و سیستم">
            <FunctionOverview
              tasks={tasks}
              habits={habits}
              habitLogs={habitLogs}
              focusSessions={focusSessions}
              goals={goals}
              moments={moments}
              reminders={reminders}
              settings={settings}
              dense={compact}
              onOpen={setActiveTab}
              onOpenJournal={() => openJournalDay(todayKey)}
              onOpenReminders={openReminders}
              onOpenGoals={() => setActiveTab('analytics')}
            />
            <SystemStatusPanel
              key={`status-${boardMode}`}
              settings={settings}
              tasks={tasks}
              habits={habits}
              habitLogs={habitLogs}
              reminders={reminders}
              defaultOpen={detailed}
              onOpen={setActiveTab}
              onOpenReminders={openReminders}
            />
          </section>
        );
      default:
        return null;
    }
  };

  // The detailed board's full ledgers: every task due today and every habit
  // scheduled today, one tap from done.
  function renderTaskLedger() {
    return (
      <section className="space-y-2">
        <SectionHeader
          size="section"
          title="کارهای مهم امروز"
          action={
            <button type="button" onClick={() => setActiveTab('tasks')} className="flex min-h-11 items-center gap-1 px-1 text-[12px] font-medium text-[var(--accent-fg)]">
              همه
              <ArrowUpLeft className="h-3 w-3" />
            </button>
          }
        />
        {todayTasks.length === 0 ? (
          <Rail>
            <RailRow as="button" onClick={() => openCreateTask({ defaultDueDate: todayKey })}>
              <span className="flex-1 text-[12px] text-[var(--text-3)]">برای امروز کاری ثبت نشده است.</span>
              <span className="text-[12px] font-medium text-[var(--accent-fg)]">افزودن</span>
            </RailRow>
          </Rail>
        ) : (
          <Rail>
            {todayTasks.slice(0, 6).map((task) => {
              const isDone = task.status === 'completed';
              const doneSubs = task.subtasks.filter((sub) => sub.completed).length;
              return (
                <RailRow key={task.id}>
                  <button
                    type="button"
                    onClick={() => void handleToggleTask(task)}
                    aria-label={isDone ? `بازگرداندن ${task.title}` : `تکمیل ${task.title}`}
                    aria-pressed={isDone}
                    className="grid h-11 w-11 shrink-0 place-items-center"
                  >
                    <span className={`grid h-[20px] w-[20px] place-items-center rounded-[6px] border transition-colors ${isDone ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-on)]' : 'border-white/20 text-transparent'}`}>
                      <Check className="h-3 w-3" strokeWidth={3} />
                    </span>
                  </button>
                  <span aria-hidden="true" className="h-[18px] w-[2px] shrink-0 rounded-full" style={{ background: PRIORITY_META[task.priority].dotColor, opacity: isDone ? 0.3 : 0.9 }} />
                  <button type="button" onClick={() => openEditTask(task)} className="min-h-11 min-w-0 flex-1 text-start">
                    <span className={`block truncate text-[13px] ${isDone ? 'text-[var(--text-3)] line-through' : 'text-[var(--text)]'}`}>{task.title}</span>
                    {(doneSubs > 0 || taskClock(task)) && (
                      <span className="mt-0.5 flex items-center gap-1.5 text-[12px] text-[var(--text-3)]">
                        {taskClock(task) && <span>ساعت {fa(taskClock(task)!)}</span>}
                        {doneSubs > 0 && <span>{fa(doneSubs)} از {fa(task.subtasks.length)} زیرکار</span>}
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
    );
  }

  function renderHabitRail() {
    return (
      <section className="space-y-2">
        <SectionHeader
          size="section"
          title="عادت‌های امروز"
          action={
            <button type="button" onClick={() => setActiveTab('habits')} className="flex min-h-11 items-center gap-1 px-1 text-[12px] font-medium text-[var(--accent-fg)]">
              همه
              <ArrowUpLeft className="h-3 w-3" />
            </button>
          }
        />
        {todayHabits.length === 0 ? (
          <Rail>
            <RailRow>
              <span className="text-[12px] text-[var(--text-3)]">عادتی برای امروز برنامه‌ریزی نشده است.</span>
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
                  className="flex min-h-11 shrink-0 items-center gap-2.5 rounded-[var(--r-rail)] border px-3 py-2.5 transition-colors"
                  style={{
                    borderColor: isCompleted ? 'color-mix(in srgb, var(--accent-fg) 45%, transparent)' : 'var(--border)',
                    background: isCompleted ? 'color-mix(in srgb, var(--accent) 12%, transparent)' : 'var(--surface-1)',
                  }}
                >
                  <span className="grid h-7 w-7 place-items-center rounded-full" style={{ background: isCompleted ? 'var(--accent)' : 'color-mix(in srgb, var(--accent-fg) 12%, transparent)', color: isCompleted ? 'var(--accent-on)' : 'var(--accent-fg)' }}>
                    {isCompleted ? <Check className="h-3.5 w-3.5" strokeWidth={3} /> : <HabitIcon name={habit.icon} className="h-3.5 w-3.5" color="currentColor" />}
                  </span>
                  <span className="text-start">
                    <span className="block max-w-[112px] truncate text-[12px] font-medium text-[var(--text)]">{habit.name}</span>
                    <span className="mt-0.5 flex items-center gap-1 text-[12px] text-[var(--text-3)]">
                      {habit.trackingMode === 'quantitative' ? <span>{fa(currentVal)} از {fa(habit.targetValue)} {habit.unit}</span> : <span>{isCompleted ? 'ثبت شد' : 'ثبت نشده'}</span>}
                      <span>، {fa(stats.currentStreak)} روز</span>
                    </span>
                  </span>
                </button>
              );
            })}
          </div>
        )}
      </section>
    );
  }

  return (
    // `home-ready` is the stable hook the suite waits on: the visual language has
    // changed several times behind it, and tests should not care which one is current.
    <NumeralScriptContext.Provider value="persian">
    <div className="home-command space-y-4 pb-2" data-testid="home-ready" data-board={boardMode}>
      {/* ── «فرمانگاه امروز»: the first screen answers «what now?» ───────────
          The greeting and the day, one box that takes a sentence, the living
          orbit (the only place today's three numbers are shown) and the one
          step worth doing next. */}
      <FlagshipHero
        section="dashboard"
        icon={Planet}
        eyebrow={sectionEyebrow('dashboard')}
        badge={<span className="hc-progress"><span>پیشرفت امروز</span><b>{fa(summary.dailyProgressPercent)}٪</b></span>}
        title={`${getPersianGreeting()}، ${settings.displayName}`}
        meta={
          <span className="hc-meta">
            <span>{dateInfo.weekday}</span>
            <span className="hc-sep" aria-hidden="true" />
            <span>{fa(dateInfo.day)} {dateInfo.month} {fa(dateInfo.year)}</span>
            <span className="hc-sep" aria-hidden="true" />
            <span className="hc-meta__clock">{fa(clock)}</span>
          </span>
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
        <QuickCapture habits={captureHabits} todayKey={todayKey} handlers={captureHandlers} inputRef={captureRef} />
        <CommandStage
          sources={stageSources}
          accent={settings.accentColor}
          level={boardMode}
          quiet
          defaultRange={prefs.hero}
          onOpenRoom={setActiveTab}
          onOpenJournal={openJournalDay}
        />
        <NextStepCard steps={nextSteps} handlers={stepHandlers} />
      </FlagshipHero>

      {/* ── BOARD LEVEL + PERSONAL HOME ─────────────────────────────────────
          Three honest levels over the same data, and the user's own order of
          blocks. The only place to choose them (settings search links here, R19). */}
      <div id="home-layout-switch" role="group" aria-label="چیدمان خانه" className="hc-board">
        {(
          [
            { id: 'cinematic', label: 'سینمایی' },
            { id: 'compact', label: 'فشرده' },
            { id: 'detailed', label: 'جزئی' },
          ] as const
        ).map((mode) => (
          <button
            key={mode.id}
            type="button"
            onClick={() => chooseMode(mode.id)}
            aria-pressed={boardMode === mode.id}
            className="hc-board__chip"
          >
            {mode.label}
          </button>
        ))}
        <button type="button" className="hc-board__custom" onClick={() => setLayoutOpen(true)}>
          <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
          چیدمان من
        </button>
      </div>

      {blocks.map(renderBlock)}

      {!settings.hasSampleData && <SampleDataControl />}

      <ModalSheet open={journalOpen} onClose={() => setJournalOpen(false)} title="ژورنال" subtitle="روزهایت به زبان خودت؛ فقط روی همین دستگاه.">
        <Suspense fallback={<p className="jr-muted">در حال باز کردن ژورنال…</p>}>
          <JournalView dateKey={journalDay} onDateKeyChange={setJournalDay} />
        </Suspense>
      </ModalSheet>
      <HomeLayoutSheet open={layoutOpen} onClose={() => setLayoutOpen(false)} prefs={prefs} onChange={changePrefs} />
      <DayPlanSheet open={planOpen} onClose={() => setPlanOpen(false)} plan={plan} onApplied={planApplied} />
      <GoalModal
        open={goalModalState.open}
        goal={goalModalState.goal}
        onClose={() => setGoalModalState({ open: false, goal: null })}
      />
    </div>
    </NumeralScriptContext.Provider>
  );
}

/* ── Home-mode persistence ────────────────────────────────────────────────────
   Two places on purpose: `localStorage` answers instantly (and survives a hard
   reload even before Dexie opens), while the settings row is what backup, restore
   and cross-device import carry. localStorage wins only when Dexie has no opinion. */

// The helpers live in lib/homeMode.ts so Settings writes the same two places.
