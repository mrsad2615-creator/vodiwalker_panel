import { useMemo, useState } from 'react';
import {
  Archive,
  Bell,
  Check,
  ChevronLeft,
  CheckSquare,
  CalendarDays,
  Clock,
  Columns3,
  Grid2x2,
  List,
  Plus,
  Repeat,
  RotateCcw,
  Search,
  SlidersHorizontal,
  Trash2,
  Triangle,
} from '@/components/ui/icons';
import type {
  EisenhowerQuadrant,
  Task,
  TaskCategory,
  TaskPriority,
  TaskStatus,
} from '@/types/domain';
import { archiveTask, deleteTask, setTaskStatus, updateTask } from '@/lib/db';
import { rowsReady, useGoals, useTasks, useSettings } from '@/lib/queries';
import { PriorityBadge, PriorityField, usePriorityRanking } from './PriorityField';
import { BAND_META, type PriorityBand } from '@/lib/priorityModel';
import { getTodayKey } from '@/lib/date';
import {
  CATEGORY_META,
  formatRelativeDueLabel,
  PRIORITY_META,
  QUADRANT_META,
} from '@/lib/format';
import { triggerHaptic } from '@/lib/native';
import { useAppActions } from '@/context/AppContext';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { Rail, RailRow } from '@/components/ui/Rail';
import { sectionEyebrow } from '@/lib/sections';
import { Numeric } from '@/components/ui/Numeric';
import { ComparisonChart } from '@/components/charts/ComparisonChart';
import { EmptyState } from '@/components/ui/EmptyState';
import { RowsLoading } from '@/components/ui/RowsLoading';
import { MotionPop } from '@/components/motion/SectionMotion';
import { TaskConstellation } from '@/components/tasks/TaskConstellation';
import { FlagshipHero } from '@/components/ui/FlagshipHero';

type TaskViewMode = 'list' | 'kanban' | 'eisenhower' | 'archive';
type TaskGroupId = 'overdue' | 'today' | 'upcoming' | 'unscheduled' | 'completed';

const TASK_GROUP_VISUAL: Record<TaskGroupId, { eyebrow: string; detail: string; icon: typeof Clock }> = {
  overdue: { eyebrow: 'PAST DUE', detail: 'مهلت گذشته · نیازمند بازتنظیم اولویت', icon: Clock },
  today: { eyebrow: 'DUE TODAY', detail: 'تمرکز این روز · کارهای زمان‌دار', icon: CheckSquare },
  upcoming: { eyebrow: 'UP NEXT', detail: 'موعدهای پیش‌رو · مرتب‌شده بر اساس تاریخ', icon: CalendarDays },
  unscheduled: { eyebrow: 'NO DATE', detail: 'کارهای باز بدون موعد مشخص', icon: SlidersHorizontal },
  completed: { eyebrow: 'COMPLETED', detail: 'کارهای انجام‌شده', icon: Check },
};

export function TasksPage() {
  const { openCreateTask, openEditTask, pushToast, setActiveTab, setFocusLinkedTask } = useAppActions();
  const settings = useSettings();
  const [viewMode, setViewMode] = useState<TaskViewMode>('list');
  const [search, setSearch] = useState('');
  const [showFilters, setShowFilters] = useState(false);
  const [filterCategory, setFilterCategory] = useState<TaskCategory | 'all'>('all');
  const [filterPriority, setFilterPriority] = useState<TaskPriority | 'all'>('all');
  const [onlyRecurring, setOnlyRecurring] = useState(false);
  const [dragTaskId, setDragTaskId] = useState<string | null>(null);
  const [pendingDelete, setPendingDelete] = useState<Task | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [bandFilter, setBandFilter] = useState<PriorityBand | 'all'>('all');
  const [sortMode, setSortMode] = useState<'due' | 'priority'>('due');

  const todayKey = getTodayKey();
  const tasks = useTasks();
  const goals = useGoals();
  // Still reading is not empty: no empty state until the first rows are in.
  const tasksReady = rowsReady('tasks');
  const ranking = usePriorityRanking(tasks, goals, todayKey, settings.dailyFocusGoalMinutes);
  const showReasons = sortMode === 'priority' || bandFilter !== 'all';

  const filteredTasks = useMemo(() => {
    const q = search.trim().toLowerCase();
    return tasks.filter((t) => {
      if (viewMode === 'archive') {
        if (!t.archived) return false;
      } else {
        if (t.archived) return false;
      }
      if (filterCategory !== 'all' && t.category !== filterCategory) return false;
      if (filterPriority !== 'all' && t.priority !== filterPriority) return false;
      if (onlyRecurring && t.recurrence === 'none') return false;
      if (bandFilter !== 'all' && ranking.byId.get(t.id)?.band !== bandFilter) return false;
      if (q) {
        const hay = `${t.title} ${t.description} ${t.tags.join(' ')}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [tasks, viewMode, filterCategory, filterPriority, onlyRecurring, search, bandFilter, ranking]);

  const counts = useMemo(() => {
    const active = tasks.filter((t) => !t.archived);
    return {
      total: active.length,
      done: active.filter((t) => t.status === 'completed').length,
      inProgress: active.filter((t) => t.status === 'in_progress').length,
      archived: tasks.filter((t) => t.archived).length,
    };
  }, [tasks]);

  const completionRate = counts.total ? Math.round((counts.done / counts.total) * 100) : 0;
  const handleStatusChange = async (task: Task, nextStatus: TaskStatus) => {
    const { spawnedNext } = await setTaskStatus(task.id, nextStatus);
    void triggerHaptic(nextStatus === 'completed' ? 'success' : 'light', settings.hapticsEnabled);
    if (spawnedNext) {
      pushToast({
        title: 'نوبت بعدی وظیفه تکرارشونده ثبت شد',
        description: task.title,
        tone: 'success',
      });
    }
  };

  const handleMoveQuadrant = async (task: Task, quadrant: EisenhowerQuadrant) => {
    await updateTask(task.id, { quadrant });
    void triggerHaptic('light', settings.hapticsEnabled);
  };

  // The map's "tomorrow": the normal edit path, so a later date counts as a postponement.
  const handleReschedule = async (task: Task, dueDate: string) => {
    try {
      await updateTask(task.id, { dueDate });
      void triggerHaptic('light', settings.hapticsEnabled);
      pushToast({ title: 'به فردا رفت', description: task.title, tone: 'default' });
    } catch {
      pushToast({ title: 'موعد ذخیره نشد', description: 'دوباره امتحان کن.', tone: 'warning' });
    }
  };

  const listGroups = useMemo(() => {
    const overdue: Task[] = [];
    const today: Task[] = [];
    const upcoming: Task[] = [];
    const unscheduled: Task[] = [];
    const completed: Task[] = [];

    for (const t of filteredTasks) {
      if (t.status === 'completed') {
        completed.push(t);
      } else if (!t.dueDate) {
        unscheduled.push(t);
      } else if (t.dueDate < todayKey) {
        overdue.push(t);
      } else if (t.dueDate === todayKey) {
        today.push(t);
      } else {
        upcoming.push(t);
      }
    }

    upcoming.sort((a, b) => (a.dueDate ?? '').localeCompare(b.dueDate ?? ''));
    if (sortMode === 'priority') {
      const score = (task: Task) => ranking.byId.get(task.id)?.score ?? -1;
      for (const list of [overdue, today, upcoming, unscheduled]) list.sort((a, b) => score(b) - score(a));
    }
    return [
      { id: 'overdue', title: 'عقب‌افتاده', items: overdue, accent: 'var(--danger-fg)' },
      { id: 'today', title: 'امروز', items: today, accent: 'var(--accent-fg)' },
      { id: 'upcoming', title: 'آینده', items: upcoming, accent: 'var(--text)' },
      { id: 'unscheduled', title: 'بدون تاریخ', items: unscheduled, accent: 'var(--text-2)' },
      { id: 'completed', title: 'تکمیل‌شده‌های اخیر', items: completed, accent: 'var(--accent)' },
    ].filter((g) => g.items.length > 0);
  }, [filteredTasks, todayKey, sortMode, ranking]);

  /** One ledger row — the list view's only shape. */
  const renderTaskRow = (task: Task) => {
    const isDone = task.status === 'completed';
    const dueInfo = formatRelativeDueLabel(task.dueDate, todayKey);
    const doneSubs = task.subtasks.filter((s) => s.completed).length;
    const cat = CATEGORY_META[task.category];
    const priority = PRIORITY_META[task.priority];

    return (
      <RailRow key={task.id}>
        <button
          type="button"
          onClick={() => void handleStatusChange(task, isDone ? 'todo' : 'completed')}
          aria-label={isDone ? `بازگرداندن ${task.title}` : `تکمیل ${task.title}`}
          aria-pressed={isDone}
          className="grid h-11 w-11 shrink-0 place-items-center rounded-xl focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]"
        >
          <MotionPop active={isDone} className={`grid h-[20px] w-[20px] place-items-center rounded-[5px] border transition-colors ${isDone
            ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-on)]'
            : 'border-white/30 text-transparent'}`}>
            <Check className="h-3 w-3" strokeWidth={3} />
          </MotionPop>
        </button>

        <span
          aria-hidden="true"
          className="h-[18px] w-[2px] shrink-0 rounded-full"
          style={{ background: priority.dotColor, opacity: isDone ? 0.3 : 0.9 }}
        />

        <button
          type="button"
          onClick={() => openEditTask(task)}
          className="min-h-11 min-w-0 flex-1 text-start"
        >
          <span
            className={`block line-clamp-2 text-[13px] leading-5 ${
              isDone ? 'text-[var(--text-3)] line-through' : 'text-[var(--text)]'
            }`}
          >
            {task.title}
          </span>
          <span className="mt-0.5 flex flex-wrap items-center gap-x-1.5 text-xs text-[var(--text-2)]">
            <span style={{ color: cat.badgeText }}>{cat.label}</span>
            {dueInfo?.label && (
              <>
                <span className="opacity-50">·</span>
                <span className={dueInfo.isOverdue ? 'text-[var(--danger-fg)]' : ''}>
                  {dueInfo.label}
                </span>
              </>
            )}
            {doneSubs > 0 && (
              <>
                <span className="opacity-50">·</span>
                <Numeric value={`${doneSubs}/${task.subtasks.length}`} variant="geo" />
              </>
            )}
            {!isDone && task.postponeCount > 0 && (
              <>
                <span className="opacity-50">·</span>
                <span className="pf-postponed">{task.postponeCount.toLocaleString('fa-IR')} بار عقب افتاده</span>
              </>
            )}
          </span>
          {showReasons && !isDone && ranking.byId.get(task.id) && <PriorityBadge assessment={ranking.byId.get(task.id)!} />}
        </button>

        <ChevronLeft className="h-3.5 w-3.5 shrink-0 text-[var(--text-3)]" />
      </RailRow>
    );
  };

  const renderTaskCard = (task: Task, compact = false) => {
    const isDone = task.status === 'completed';
    const dueInfo = formatRelativeDueLabel(task.dueDate, todayKey);
    const doneSubs = task.subtasks.filter((s) => s.completed).length;
    const cat = CATEGORY_META[task.category];

    return (
      <LuxuryCard
        key={task.id}
        draggable={viewMode === 'kanban'}
        onDragStart={() => setDragTaskId(task.id)}
        onDragEnd={() => setDragTaskId(null)}
        className={`tasks-task-card tasks-task-card--${task.priority} transition ${compact ? 'p-3' : 'p-3.5'} ${
          isDone && viewMode === 'list' ? 'opacity-65' : 'hover:border-[var(--accent-fg)]/24'
        }`}
      >
        <div className="flex items-start gap-2.5">
          <button
            type="button"
            onClick={() =>
              handleStatusChange(task, isDone ? 'todo' : 'completed')
            }
            aria-label={isDone ? 'بازگردانی به انجام نشده' : 'تکمیل وظیفه'}
            aria-pressed={isDone}
            className={`mt-0.5 flex h-5.5 w-5.5 shrink-0 items-center justify-center rounded-lg border transition ${
              isDone
                ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-on)]'
                : task.status === 'in_progress'
                ? 'border-[var(--accent-fg)] bg-[var(--surface-3)] text-[var(--accent-fg)]'
                : 'border-[var(--accent-fg)]/28 bg-[var(--surface-input)] hover:border-[var(--accent-fg)]'
            }`}
          >
            {isDone ? (
              <MotionPop active={isDone}><Check className="h-3.5 w-3.5" strokeWidth={2.5} /></MotionPop>
            ) : task.status === 'in_progress' ? (
              <span className="h-2 w-2 rounded-full bg-[var(--accent-fg)]" />
            ) : null}
          </button>

          <button
            type="button"
            onClick={() => openEditTask(task)}
            className="min-w-0 flex-1 text-right focus:outline-none"
          >
            <p
              className={`text-[13px] font-medium leading-5 ${
                isDone ? 'text-[var(--text-2)] line-through' : 'text-[var(--text)]'
              }`}
            >
              {task.title}
            </p>
            {!compact && task.description && (
              <p className="mt-0.5 line-clamp-1 text-[11px] text-[var(--text-3)]">
                {task.description}
              </p>
            )}

            <div className="mt-2 flex flex-wrap items-center gap-1.5 text-xs">
              <span
                className="rounded-md px-1.5 py-0.5 font-medium"
                style={{ backgroundColor: cat.badgeBg, color: cat.badgeText }}
              >
                {cat.label}
              </span>

              <span
                className={`inline-flex items-center gap-1 rounded-md px-1.5 py-0.5 ${
                  dueInfo.isOverdue && !isDone
                    ? 'bg-[var(--danger)]/15 text-[var(--danger-fg)]'
                    : 'bg-[var(--surface-input)] text-[var(--text-2)]'
                }`}
              >
                <Numeric value={dueInfo.label} variant="geo" className="text-xs" />
                {task.dueTime && (
                  <>
                    <span>•</span>
                    <Numeric value={task.dueTime} variant="geo" className="text-xs" />
                  </>
                )}
              </span>

              {task.subtasks.length > 0 && (
                <span className="rounded-md bg-[var(--surface-3)]/80 px-1.5 py-0.5 text-[var(--accent-fg)]">
                  <Numeric
                    value={`${doneSubs}/${task.subtasks.length}`}
                    variant="geo"
                    className="text-xs"
                  />{' '}
                  زیرکار
                </span>
              )}

              {task.recurrence !== 'none' && (
                <Repeat className="h-3 w-3 text-[var(--accent-fg)]" aria-label="وظیفه تکرارشونده" />
              )}

              {task.reminderEnabled && (
                <Bell className="h-3 w-3 text-[var(--accent)]" aria-label="دارای یادآوری" />
              )}

              <span
                className="mr-auto inline-flex items-center gap-1 text-xs"
                style={{ color: PRIORITY_META[task.priority].textColor }}
              >
                <span
                  className="h-1.5 w-1.5 rounded-full"
                  style={{ backgroundColor: PRIORITY_META[task.priority].dotColor }}
                />
                {QUADRANT_META[task.quadrant].code}
              </span>
            </div>
          </button>

          {/* Archive quick button for completed items in list view */}
          {viewMode === 'list' && isDone && (
            <button
              type="button"
              onClick={async () => {
                await archiveTask(task.id, true);
                pushToast({ title: 'به آرشیو منتقل شد', tone: 'default' });
              }}
              aria-label="انتقال به آرشیو"
              className="rounded-lg p-1.5 text-[var(--text-3)] hover:bg-[var(--surface-3)] hover:text-[var(--accent-fg)]"
            >
              <Archive className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        {/* Touch-friendly Kanban Status Switcher */}
        {viewMode === 'kanban' && (
          <div className="mt-2.5 flex items-center gap-1 border-t border-[var(--accent-fg)]/10 pt-2">
            {(
              [
                { id: 'todo', label: 'انجام نشده' },
                { id: 'in_progress', label: 'در جریان' },
                { id: 'completed', label: 'تکمیل' },
              ] as const
            ).map((col) => (
              <button
                key={col.id}
                type="button"
                onClick={() => handleStatusChange(task, col.id)}
                className={`min-h-11 flex-1 rounded-lg py-1.5 text-xs font-medium transition ${
                  task.status === col.id
                    ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                    : 'bg-[var(--surface-input)] text-[var(--text-2)] hover:text-[var(--text)]'
                }`}
              >
                {col.label}
              </button>
            ))}
          </div>
        )}
      </LuxuryCard>
    );
  };

  return (
    <div className="tasks-page-shell space-y-5">
      <FlagshipHero
        section="tasks"
        className="tasks-flagship"
        icon={Triangle}
        eyebrow={sectionEyebrow('tasks')}
        badge="نمای امروز"
        title={<span id="tasks-page-title">مدیریت وظایف</span>}
        meta="کارهای مهمت را با تمرکز جلو ببر؛ هر قدم کوچک، بخشی از پیشرفت توست."
        stats={[
          { label: 'پیشرفت کلی', value: <><Numeric value={completionRate} /><span className="flagship-unit">٪</span></>, tone: 'accent' },
          { label: 'در حال انجام', value: <Numeric value={counts.inProgress} /> },
          { label: 'در آرشیو', value: <Numeric value={counts.archived} /> },
        ]}
      >
        <button type="button" onClick={() => openCreateTask({ defaultDueDate: todayKey })} className="tasks-hero__add tasks-flagship__add">
          <Plus aria-hidden="true" /><span>وظیفه جدید</span>
        </button>
      </FlagshipHero>

      {viewMode !== 'archive' && (
        <PriorityField
          tasks={tasks}
          goals={goals}
          todayKey={todayKey}
          capacityMinutes={settings.dailyFocusGoalMinutes}
          band={bandFilter}
          onBand={(next) => { setBandFilter(next); if (next !== 'all') setViewMode('list'); }}
          onOpen={openEditTask}
          onComplete={(task) => void handleStatusChange(task, 'completed')}
          onFocus={(task) => { setFocusLinkedTask(task.id); setActiveTab('focus'); }}
        />
      )}

      {viewMode !== 'archive' && filteredTasks.some((task) => task.status !== 'completed') && (
        <TaskConstellation
          tasks={filteredTasks}
          allTasks={tasks}
          assessments={ranking.byId}
          goals={goals}
          todayKey={todayKey}
          capacityMinutes={settings.dailyFocusGoalMinutes}
          accent={settings.accentColor}
          onOpenTask={(taskId) => {
            const task = tasks.find((candidate) => candidate.id === taskId);
            if (task) openEditTask(task);
          }}
          onComplete={(task) => void handleStatusChange(task, 'completed')}
          onFocus={(task) => { setFocusLinkedTask(task.id); setActiveTab('focus'); }}
          onReschedule={(task, dueDate) => void handleReschedule(task, dueDate)}
          onMoveQuadrant={(task, quadrant) => void handleMoveQuadrant(task, quadrant)}
        />
      )}

      <div className="tasks-view-switcher" role="group" aria-label="حالت نمایش وظایف">
        {(
          [
            { id: 'list', label: 'لیست', icon: List },
            { id: 'kanban', label: 'کانبان', icon: Columns3 },
            { id: 'eisenhower', label: 'آیزنهاور', icon: Grid2x2 },
            { id: 'archive', label: 'آرشیو', icon: Archive },
          ] as const
        ).map((tab) => {
          const Icon = tab.icon;
          const active = viewMode === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setViewMode(tab.id)}
              aria-pressed={active}
              className={`tasks-view-tab ${active ? 'is-active' : ''}`}
            >
              <Icon className={`h-3.5 w-3.5 ${active ? 'text-[var(--accent-fg)]' : ''}`} />
              <span>{tab.label}</span>
              {active && (
                <span
                  aria-hidden="true"
                  className="tasks-view-tab__indicator"
                  style={{ background: 'var(--accent)' }}
                />
              )}
            </button>
          );
        })}
      </div>

      {/* Search & Filter Row */}
      <div className="tasks-toolbar flex items-center gap-2">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute top-1/2 right-3 h-4 w-4 -translate-y-1/2 text-[var(--text-3)]" />
          <input
            type="text"
            dir="auto"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="جست‌وجوی عنوان، توضیحات یا برچسب..."
            className="tasks-search-input luxury-input py-2.5 pr-9 pl-3 text-xs"
          />
        </div>
        <button
          type="button"
          onClick={() => setShowFilters((p) => !p)}
          aria-label="فیلتر وظایف"
          className={`flex h-12 w-12 shrink-0 items-center justify-center rounded-xl border transition ${
            showFilters || filterCategory !== 'all' || filterPriority !== 'all' || onlyRecurring
              ? 'border-[var(--accent)] bg-[var(--surface-3)] text-[var(--accent-fg)]'
              : 'border-[var(--accent-fg)]/12 bg-[var(--surface-2)] text-[var(--text-2)]'
          }`}
        >
          <SlidersHorizontal className="h-4 w-4" />
        </button>
      </div>

      {showFilters && (
        <LuxuryCard variant="subtle" className="space-y-3 p-3.5">
          <div className="grid grid-cols-2 gap-2.5">
            <div>
              <label className="mb-1 block text-xs text-[var(--text-2)]">دسته‌بندی</label>
              <select
                value={filterCategory}
                onChange={(e) => setFilterCategory(e.target.value as TaskCategory | 'all')}
                className="luxury-input py-1.5 text-xs"
              >
                <option value="all">همه دسته‌ها</option>
                {(Object.keys(CATEGORY_META) as TaskCategory[]).map((cat) => (
                  <option key={cat} value={cat} className="bg-[var(--surface-2)]">
                    {CATEGORY_META[cat].label}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs text-[var(--text-2)]">اولویت</label>
              <select
                value={filterPriority}
                onChange={(e) => setFilterPriority(e.target.value as TaskPriority | 'all')}
                className="luxury-input py-1.5 text-xs"
              >
                <option value="all">همه اولویت‌ها</option>
                <option value="high">بالا</option>
                <option value="medium">متوسط</option>
                <option value="low">عادی</option>
              </select>
            </div>
          </div>

          <div className="flex items-center justify-between">
            <label className="flex items-center gap-2 text-xs text-[var(--text)]">
              <input
                type="checkbox"
                checked={onlyRecurring}
                onChange={(e) => setOnlyRecurring(e.target.checked)}
                className="accent-[var(--accent)]"
              />
              فقط وظایف تکرارشونده
            </label>
            <button
              type="button"
              onClick={() => {
                setFilterCategory('all');
                setFilterPriority('all');
                setOnlyRecurring(false);
                setSearch('');
              }}
              className="text-[11px] text-[var(--accent-fg)]"
            >
              پاک کردن فیلترها
            </button>
          </div>
        </LuxuryCard>
      )}

      {/* VIEW 1: SMART GROUPED LIST */}
      {viewMode === 'list' && (
        <div className="space-y-4">
          <div className="pf-sort" role="group" aria-label="ترتیب فهرست">
            <span className="pf-sort__label" aria-hidden="true">ترتیب</span>
            <button type="button" className="pf-chip" aria-pressed={sortMode === 'due'} onClick={() => setSortMode('due')}>موعد</button>
            <button type="button" className="pf-chip" aria-pressed={sortMode === 'priority'} onClick={() => setSortMode('priority')}>امتیاز اولویت</button>
            {bandFilter !== 'all' && (
              <button type="button" className="pf-chip" onClick={() => setBandFilter('all')}>حذف صافی «{BAND_META[bandFilter].label}»</button>
            )}
          </div>
          {!tasksReady ? (
            <RowsLoading />
          ) : listGroups.length === 0 ? (
            <EmptyState
              icon={<CheckSquare className="h-5 w-5" />}
              title="وظیفه‌ای مطابق فیلتر فعلی یافت نشد"
              description="با دکمه «وظیفه جدید» کار بعدی خود را ثبت کنید یا فیلتر جست‌وجو را تغییر دهید."
              action={
                <button
                  type="button"
                  onClick={() => openCreateTask({ defaultDueDate: todayKey })}
                  className="btn-royal rounded-xl px-4 py-2 text-xs font-semibold"
                >
                  ایجاد وظیفه
                </button>
              }
            />
          ) : (
            listGroups.map((group) => {
              const visual = TASK_GROUP_VISUAL[group.id as TaskGroupId];
              const GroupIcon = visual.icon;
              return (
                <section id={`tasks-group-${group.id}`} key={group.id} className={`tasks-list-group tasks-list-group--${group.id}`} aria-labelledby={`tasks-group-title-${group.id}`}>
                  <header className={`tasks-group-heading tasks-group-heading--${group.id}`}>
                    <span className="tasks-group-heading__mark" aria-hidden="true"><GroupIcon /></span>
                    <div className="tasks-group-heading__copy">
                      <span className="tasks-group-heading__eyebrow">{visual.eyebrow}</span>
                      <h2 id={`tasks-group-title-${group.id}`}>{group.title}</h2>
                      <p>{visual.detail}</p>
                    </div>
                    <span className="tasks-group-heading__count" aria-label={`${group.items.length} وظیفه`}>
                      <Numeric value={group.items.length} variant="display" />
                      <small>وظیفه</small>
                    </span>
                  </header>
                  <Rail className="tasks-list-rail">{group.items.map((t) => renderTaskRow(t))}</Rail>
                </section>
              );
            })
          )}
        </div>
      )}

      {/* VIEW 2: KANBAN BOARD (To Do / In Progress / Completed) */}
      {viewMode === 'kanban' && (
        <div className="space-y-3.5">
          {(
            [
              { status: 'todo', title: 'انجام نشده', en: 'To Do', accent: 'var(--text-2)' },
              { status: 'in_progress', title: 'در حال انجام', en: 'In Progress', accent: 'var(--accent-fg)' },
              { status: 'completed', title: 'تکمیل شده', en: 'Completed', accent: 'var(--accent)' },
            ] as const
          ).map((col) => {
            const items = filteredTasks.filter((t) => t.status === col.status);
            return (
              <div
                key={col.status}
                onDragOver={(e) => e.preventDefault()}
                onDrop={async () => {
                  if (!dragTaskId) return;
                  const target = tasks.find((x) => x.id === dragTaskId);
                  if (target && target.status !== col.status) {
                    await handleStatusChange(target, col.status);
                  }
                  setDragTaskId(null);
                }}
                className="rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--surface-1)] p-3"
              >
                <div className="mb-2.5 flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <span
                      className="h-2 w-2 rounded-full"
                      style={{ backgroundColor: col.accent }}
                    />
                    <h2 className="text-xs font-bold text-[var(--text)]">{col.title}</h2>
                    <span className="num-geo text-[11px] text-[var(--text-3)]">{col.en}</span>
                  </div>
                  <Numeric
                    value={items.length}
                    variant="geo"
                    className="rounded-lg bg-[var(--surface-2)] px-2 py-0.5 text-[11px] font-semibold text-[var(--accent-fg)]"
                  />
                </div>

                {items.length === 0 ? (
                  <p className="rounded-xl border border-dashed border-[var(--accent-fg)]/12 py-4 text-center text-[11px] text-[var(--text-3)]">
                    وظیفه‌ای در این ستون نیست
                  </p>
                ) : (
                  <div className="space-y-2">{items.map((t) => renderTaskCard(t, true))}</div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {/* VIEW 3: EISENHOWER 4-QUADRANT MATRIX */}
      {viewMode === 'eisenhower' && (
        <div className="grid grid-cols-1 gap-3">
          {(['q1', 'q2', 'q3', 'q4'] as EisenhowerQuadrant[]).map((q) => {
            const meta = QUADRANT_META[q];
            const items = filteredTasks.filter(
              (t) => t.quadrant === q && t.status !== 'completed'
            );
            return (
              <LuxuryCard key={q} className="p-3.5">
                <div className="mb-2.5 flex items-start justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-2">
                      <span
                        className="num-geo rounded-md px-1.5 py-0.5 text-[11px] font-bold text-[var(--bg)]"
                        style={{ backgroundColor: meta.accent }}
                      >
                        {meta.code}
                      </span>
                      <h2 className="text-xs font-bold text-[var(--text)]">{meta.title}</h2>
                    </div>
                    <p className="mt-0.5 text-xs text-[var(--text-2)]">
                      {meta.subtitle} — <span className="text-[var(--accent-fg)]">{meta.action}</span>
                    </p>
                  </div>

                  <button
                    type="button"
                    onClick={() => openCreateTask({ defaultDueDate: todayKey, defaultQuadrant: q })}
                    aria-label={`افزودن به ${meta.title}`}
                    className="flex h-7 w-7 items-center justify-center rounded-lg border border-[var(--accent-fg)]/18 bg-[var(--surface-3)] text-[var(--accent-fg)] hover:bg-[var(--accent)] hover:text-[var(--accent-on)]"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                </div>

                {items.length === 0 ? (
                  <p className="rounded-xl bg-[var(--bg)]/55 py-3 text-center text-[11px] text-[var(--text-3)]">
                    وظیفه فعالی در این خانه نیست
                  </p>
                ) : (
                  <div className="space-y-2">
                    {items.map((task) => (
                      <div
                        key={task.id}
                        className="flex items-center justify-between gap-2 rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--surface-input)] px-3 py-2.5"
                      >
                        <button
                          type="button"
                          onClick={() => handleStatusChange(task, 'completed')}
                          aria-label="تکمیل"
                          className="flex h-5 w-5 shrink-0 items-center justify-center rounded-md border border-[var(--accent-fg)]/30 hover:border-[var(--accent-fg)]"
                        />
                        <button
                          type="button"
                          onClick={() => openEditTask(task)}
                          className="min-w-0 flex-1 text-right"
                        >
                          <p className="truncate text-xs font-medium text-[var(--text)]">{task.title}</p>
                          {task.dueTime && (
                            <span className="inline-flex items-center gap-1 text-xs text-[var(--text-2)]">
                              <Clock className="h-2.5 w-2.5" />
                              <Numeric value={task.dueTime} className="text-xs" />
                            </span>
                          )}
                        </button>
                        <select
                          aria-label="تغییر خانه آیزنهاور"
                          value={task.quadrant}
                          onChange={(e) =>
                            handleMoveQuadrant(task, e.target.value as EisenhowerQuadrant)
                          }
                          className="num-geo min-h-11 min-w-11 rounded-lg border border-[var(--accent-fg)]/16 bg-[var(--surface-2)] px-2 text-xs text-[var(--accent-fg)] outline-none"
                        >
                          <option value="q1">Q1</option>
                          <option value="q2">Q2</option>
                          <option value="q3">Q3</option>
                          <option value="q4">Q4</option>
                        </select>
                      </div>
                    ))}
                  </div>
                )}
              </LuxuryCard>
            );
          })}
        </div>
      )}

      {/* VIEW 4: COMPLETED ARCHIVE */}
      {viewMode === 'archive' && (
        <div className="space-y-2.5">
          {!tasksReady ? (
            <RowsLoading />
          ) : filteredTasks.length === 0 ? (
            <EmptyState
              icon={<Archive className="h-5 w-5" />}
              title="آرشیو خالی است"
              description="وظایف تکمیل‌شده‌ای که آرشیو می‌کنید در اینجا برای مراجعه بعدی نگهداری می‌شوند."
            />
          ) : (
            filteredTasks.map((task) => (
              <LuxuryCard
                key={task.id}
                className="flex flex-wrap items-center justify-between gap-3 px-3.5 py-3"
              >
                <div className="min-w-0 flex-1">
                  <p className="truncate text-xs font-medium text-[var(--text-2)] line-through">
                    {task.title}
                  </p>
                  <p className="mt-0.5 text-xs text-[var(--text-3)]">
                    {CATEGORY_META[task.category].label}
                    {task.completedDate && (
                      <>
                        {' '}
                        • تکمیل در{' '}
                        <Numeric
                          value={formatRelativeDueLabel(task.completedDate, todayKey).label}
                          className="text-xs"
                        />
                      </>
                    )}
                  </p>
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={async () => {
                      await archiveTask(task.id, false);
                      pushToast({ title: 'از آرشیو بازیابی شد', tone: 'success' });
                    }}
                    aria-label="بازیابی از آرشیو"
                    className="flex h-8 w-8 items-center justify-center rounded-lg bg-[var(--surface-3)] text-[var(--accent-fg)] hover:bg-[var(--accent)] hover:text-[var(--accent-on)]"
                  >
                    <RotateCcw className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    disabled={deleting}
                    onClick={() => setPendingDelete(task)}
                    aria-label="حذف وظیفهٔ آرشیوشده"
                    className="flex h-11 w-11 items-center justify-center rounded-lg bg-[var(--danger)]/12 text-[var(--danger-fg)] hover:bg-[var(--danger)]/25 disabled:opacity-50"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
                {pendingDelete?.id === task.id && (
                  <div role="region" aria-label="تأیید حذف وظیفهٔ آرشیوشده" className="w-full space-y-2 rounded-xl border border-[var(--danger)]/35 p-3 text-xs leading-6 text-[var(--text)]">
                    <p>وظیفهٔ «{pendingDelete.title}» حذف شود؟ بازگردانی ندارد؛ پشتیبان‌ها و جلسه‌های تمرکز مرتبط باقی می‌مانند.</p>
                    <div className="flex gap-2">
                      <button type="button" disabled={deleting} onClick={async () => {
                        setDeleting(true);
                        try {
                          await deleteTask(pendingDelete.id, pendingDelete);
                          setPendingDelete(null);
                          pushToast({ title: 'وظیفه حذف شد', tone: 'default' });
                        } catch {
                          pushToast({ title: 'حذف انجام نشد', description: 'وظیفه ممکن است تغییر کرده باشد؛ دوباره بررسی کنید.', tone: 'warning' });
                        } finally { setDeleting(false); }
                      }} className="min-h-11 rounded-lg bg-[var(--danger)] px-3 font-bold text-[var(--bg)] disabled:opacity-50">تأیید حذف</button>
                      <button type="button" disabled={deleting} onClick={() => setPendingDelete(null)} className="min-h-11 rounded-lg bg-[var(--surface-2)] px-3">انصراف از حذف</button>
                    </div>
                  </div>
                )}
              </LuxuryCard>
            ))
          )}
        </div>
      )}

      <ComparisonChart title="نمای وضعیت وظایف" subtitle="وظایف فعال؛ بایگانی در این نمودار شمرده نمی‌شود." unit="کار" data={[
        { label: 'انجام‌نشده', value: counts.total - counts.done - counts.inProgress },
        { label: 'در جریان', value: counts.inProgress },
        { label: 'تکمیل‌شده', value: counts.done },
      ]} />
    </div>
  );
}
