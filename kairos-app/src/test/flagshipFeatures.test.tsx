import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { Habit, HabitLog, KairosReminder, Task, UserSettings } from '@/types/domain';
import { AppProvider } from '@/context/AppContext';
import { createHabit, createTask, db, ensureSettings, upsertHabitLog } from '@/lib/db';
import { addDays, getTodayKey } from '@/lib/date';
import { TasksPage } from '@/features/tasks/TasksPage';
import { HabitRhythmPanel } from '@/features/habits/HabitRhythmPanel';
import { FunctionOverview, SystemStatusPanel } from '@/features/dashboard/HomeOverview';

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

function taskInput(overrides: Partial<Task> = {}) {
  return {
    title: 'کار', description: '', dueDate: null, dueTime: null, priority: 'medium' as const, quadrant: 'q2' as const,
    category: 'work' as const, tags: [], status: 'todo' as const, subtasks: [], recurrence: 'none' as const,
    reminderEnabled: false, reminderOffsetMin: 0, ...overrides,
  };
}

describe('tasks: the priority field', () => {
  it('recommends the next task with its reasons and never picks one that is waiting', async () => {
    const todayKey = getTodayKey();
    const design = await createTask(taskInput({ title: 'طراحی', dueDate: addDays(todayKey, 3) }));
    await createTask(taskInput({ title: 'ساخت', quadrant: 'q1', priority: 'high', dueDate: todayKey, dependsOn: [design.id] }));
    await createTask(taskInput({ title: 'مرتب کردن میز', quadrant: 'q4', priority: 'low' }));
    render(<AppProvider><TasksPage /></AppProvider>);

    const field = await screen.findByRole('region', { name: 'میدان اولویت' });
    const pick = await within(field).findByRole('article', { name: 'طراحی' });
    expect(within(pick).getByText(/چرا:/)).toHaveTextContent('ناحیهٔ ۲');
    fireEvent.click(within(pick).getByRole('button', { name: 'جزئیات امتیاز' }));
    const factors = within(pick).getByRole('list', { name: 'سهم هر عامل در امتیاز' });
    expect(factors).toHaveTextContent('۱ کار منتظر این است');
    expect(factors).toHaveTextContent('+۵');

    fireEvent.click(within(field).getByRole('button', { name: /منتظر کار دیگر/ }));
    await waitFor(() => expect(screen.getByRole('button', { name: /حذف صافی/ })).toBeInTheDocument());
    const list = document.querySelector('.tasks-page-shell') as HTMLElement;
    await waitFor(() => {
      expect(within(list).getAllByRole('button', { name: /^تکمیل / }).map((button) => button.getAttribute('aria-label'))).toEqual(['تکمیل ساخت']);
    });
    expect(within(list).getByText(/منتظر «طراحی»/)).toBeInTheDocument();
  }, 30_000);

  it('can order the list by priority score and shows the reason and postponements on each row', async () => {
    const todayKey = getTodayKey();
    await createTask(taskInput({ title: 'کم‌اهمیت', quadrant: 'q4', priority: 'low', dueDate: todayKey }));
    const urgent = await createTask(taskInput({ title: 'فوری', quadrant: 'q1', priority: 'high', dueDate: todayKey }));
    await db.tasks.update(urgent.id, { postponeCount: 2 });
    render(<AppProvider><TasksPage /></AppProvider>);
    const sort = await screen.findByRole('group', { name: 'ترتیب فهرست' });
    fireEvent.click(within(sort).getByRole('button', { name: 'امتیاز اولویت' }));
    const today = await screen.findByRole('region', { name: 'امروز' });
    await waitFor(() => {
      const order = within(today).getAllByRole('button', { name: /^تکمیل / }).map((button) => button.getAttribute('aria-label'));
      expect(order).toEqual(['تکمیل فوری', 'تکمیل کم‌اهمیت']);
    });
    expect(within(today).getByText('۲ بار عقب افتاده')).toBeInTheDocument();
    expect(within(today).getAllByText('اکنون').length).toBeGreaterThan(0);
  }, 30_000);
});

describe('habits: the rhythm panel', () => {
  const todayKey = getTodayKey();
  const habit = (overrides: Partial<Habit> = {}): Habit => ({
    id: 'h', name: 'پیاده‌روی', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
    reminderTime: null, archived: false, startDate: addDays(todayKey, -40), createdAt: '', updatedAt: '', ...overrides,
  });
  const log = (dateKey: string, status: HabitLog['status']) => ({ id: `h::${dateKey}`, habitId: 'h', dateKey, status, value: status === 'completed' ? 1 : 0 } as HabitLog);

  it('shows today as rings, two weeks as a wave and five weeks as a map — missed and unlogged apart', () => {
    const logs = [log(todayKey, 'completed'), log(addDays(todayKey, -1), 'missed')];
    const onPickDate = vi.fn();
    render(<HabitRhythmPanel habits={[habit({ category: 'health', goalId: 'g' })]} logs={logs} goals={[{ id: 'g', title: 'سلامتی', completed: false } as never]} todayKey={todayKey} onPickDate={onPickDate} onOpenHabit={vi.fn()} />);
    const rings = screen.getByRole('list', { name: /عادت‌های امروز/ });
    expect(within(rings).getByRole('button', { name: /پیاده‌روی/ })).toHaveTextContent('انجام شد');
    expect(within(rings).getByText('برای هدف «سلامتی»')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'دو هفته' }));
    const days = screen.getByRole('list', { name: 'چهارده روز اخیر' });
    const buttons = within(days).getAllByRole('button');
    expect(buttons).toHaveLength(14);
    expect(buttons[12]).toHaveAttribute('data-level', 'missed');
    expect(buttons[12].getAttribute('aria-label')).toContain('۱ انجام‌نشده');
    expect(buttons[11]).toHaveAttribute('data-level', 'none');
    expect(buttons[11].getAttribute('aria-label')).toContain('۱ ثبت‌نشده');
    fireEvent.click(buttons[11]);
    expect(onPickDate).toHaveBeenCalledWith(addDays(todayKey, -2));

    fireEvent.click(screen.getByRole('button', { name: 'پنج هفته' }));
    expect(within(screen.getByRole('list', { name: 'پنج هفتهٔ اخیر' })).getAllByRole('button')).toHaveLength(35);
    expect(screen.getByRole('list', { name: 'راهنمای رنگ‌ها' })).toHaveTextContent('ثبت‌نشده');
    // Unlogged days are offered for logging, not counted as failures.
    expect(screen.getByText(/ثبت‌نشده با انجام‌نشده یکی حساب نمی‌شود/)).toBeInTheDocument();
  });

  it('filters by category when habits have one', () => {
    render(<HabitRhythmPanel habits={[habit({ id: 'a', name: 'دویدن', category: 'health' }), habit({ id: 'b', name: 'زبان', category: 'learning' })]} logs={[]} goals={[]} todayKey={todayKey} onPickDate={vi.fn()} onOpenHabit={vi.fn()} />);
    const categories = screen.getByRole('group', { name: 'دستهٔ عادت' });
    fireEvent.click(within(categories).getByRole('button', { name: /سلامت/ }));
    const rings = screen.getByRole('list', { name: /عادت‌های امروز/ });
    expect(within(rings).getAllByRole('button').map((button) => button.textContent)).toEqual([expect.stringContaining('دویدن')]);
  });
});

describe('home: every room at a glance and the measured system panel', () => {
  it('counts every module from stored rows and opens where it lives', async () => {
    const todayKey = getTodayKey();
    const onOpen = vi.fn();
    const onOpenJournal = vi.fn();
    const onOpenReminders = vi.fn();
    const tasks = [
      { id: 'a', status: 'completed', completedDate: todayKey, archived: false, dueDate: todayKey },
      { id: 'b', status: 'todo', archived: false, dueDate: addDays(todayKey, -2) },
    ] as Task[];
    const reminders = [{ id: 'r', title: 'دارو', note: '', dateKey: addDays(todayKey, 1), time: '09:00', repeat: 'none', priority: 'normal', active: true, createdAt: '', updatedAt: '' }] as KairosReminder[];
    render(
      <FunctionOverview
        tasks={tasks} habits={[]} habitLogs={[]} focusSessions={[]} goals={[{ id: 'g', title: 'x', currentValue: 5, targetValue: 10, completed: false } as never, { id: 'g2', completed: true } as never]}
        moments={[{ dateKey: todayKey } as never]} reminders={reminders} settings={{ dailyFocusGoalMinutes: 90, notificationsEnabled: true } as UserSettings}
        onOpen={onOpen} onOpenJournal={onOpenJournal} onOpenReminders={onOpenReminders} onOpenGoals={vi.fn()}
      />,
    );
    const overview = screen.getByRole('region', { name: 'همهٔ بخش‌ها در یک نگاه' });
    const tile = (name: RegExp) => within(overview).getByRole('button', { name });
    expect(tile(/کارها/)).toHaveTextContent('۱ انجام');
    expect(tile(/کارها/)).toHaveTextContent('۱ عقب‌افتاده');
    expect(tile(/ژورنال/)).toHaveTextContent('۱ لحظه');
    expect(tile(/اهداف/)).toHaveTextContent('میانگین ۵۰٪');
    expect(tile(/دستاوردها/)).toHaveTextContent('۱ هدف');
    expect(tile(/یادآورها/)).toHaveTextContent('۰ مانده');
    // The journal opens over Home and the reminders inside Settings; neither is a room (R22).
    fireEvent.click(tile(/ژورنال/));
    expect(onOpenJournal).toHaveBeenCalledTimes(1);
    fireEvent.click(tile(/یادآورها/));
    expect(onOpenReminders).toHaveBeenCalledTimes(1);
    fireEvent.click(tile(/کارها/));
    expect(onOpen).toHaveBeenCalledWith('tasks');
    expect(onOpen).not.toHaveBeenCalledWith('journal');
  });

  it('reads the database and reports a missing backup as the one issue', async () => {
    await createTask(taskInput({ title: 'نمونه' }));
    const habit = await createHabit({ name: 'آب', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار', reminderTime: null, startDate: getTodayKey() });
    await upsertHabitLog(habit.id, getTodayKey(), 'completed', 1);
    const settings = (await db.settings.get('default'))!;
    render(<SystemStatusPanel settings={settings} tasks={[]} habits={[]} habitLogs={[]} reminders={[]} defaultOpen onOpen={vi.fn()} onOpenReminders={vi.fn()} />);
    expect(await screen.findByText('۱ مورد نیاز به توجه')).toBeInTheDocument();
    expect(screen.getByText('هنوز پشتیبانی گرفته نشده')).toBeInTheDocument();
    expect(screen.getByText(/سالم، نسخهٔ ۱۰، ۳ رکورد/)).toBeInTheDocument();
    expect(screen.getByText(/همگام‌سازی ابری وجود ندارد/)).toBeInTheDocument();
  });
});
