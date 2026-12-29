import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest';
import { render, waitFor } from '@testing-library/react';
import { db, DEFAULT_SETTINGS } from '@/lib/db';
import { addDays, getTodayKey, toDateKey } from '@/lib/date';
import type { FocusSession, Habit, HabitLog, KairosReminder, Task } from '@/types/domain';
import type { WidgetSnapshot } from '@/lib/widgetSnapshot';

const bridge = vi.hoisted(() => ({ sync: vi.fn(async (_options: { snapshot: unknown }) => undefined), native: true }));

vi.mock('@/lib/native', async (importOriginal) => ({ ...(await importOriginal<typeof import('@/lib/native')>()), isNativeAndroid: () => bridge.native }));
vi.mock('@capacitor/core', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@capacitor/core')>();
  return { ...actual, registerPlugin: (name: string) => (name === 'KairosWidgets' ? { sync: bridge.sync } : actual.registerPlugin(name)) };
});
vi.mock('@capacitor/app', () => ({
  App: { addListener: vi.fn(async () => ({ remove: vi.fn() })), getLaunchUrl: vi.fn(async () => undefined) },
}));

const { WidgetSync } = await import('@/components/settings/WidgetSync');

const today = getTodayKey();
const stamp = new Date().toISOString();

function lastSnapshot(): WidgetSnapshot | undefined {
  const calls = bridge.sync.mock.calls;
  return calls.length ? (calls[calls.length - 1][0].snapshot as WidgetSnapshot) : undefined;
}

beforeEach(async () => {
  bridge.sync.mockClear();
  bridge.native = true;
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});
afterEach(() => vi.clearAllMocks());

describe('WidgetSync feeds «امروز در یک نگاه» from the database', () => {
  it('reads tasks, habits, logs, focus, goals and reminders in one transaction and sends them to the widget', async () => {
    // A reminder two hours from now, wherever "now" falls in the day.
    const soon = new Date(Date.now() + 2 * 3600_000);
    const clock = `${String(soon.getHours()).padStart(2, '0')}:${String(soon.getMinutes()).padStart(2, '0')}`;
    await db.settings.put({ ...DEFAULT_SETTINGS, quietHoursEnabled: false, widgetShowTitles: true, sampleVisible: true });
    await db.tasks.bulkPut([
      { id: 't1', title: 'نوشتن گزارش فصل', description: '', status: 'todo', quadrant: 'q1', priority: 'high', category: 'work', tags: [], subtasks: [], dueDate: addDays(today, -1), dueTime: null, plannedStartTime: null, recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0, archived: false, postponeCount: 0, completedAt: null, completedDate: null, createdAt: stamp, updatedAt: stamp } as Task,
    ]);
    await db.habits.bulkPut([
      { id: 'h1', name: 'پیاده‌روی', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار', reminderTime: null, archived: false, startDate: addDays(today, -30), createdAt: stamp, updatedAt: stamp } as Habit,
      { id: 'h2', name: 'کتاب', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار', reminderTime: null, archived: false, startDate: addDays(today, -30), createdAt: stamp, updatedAt: stamp } as Habit,
    ]);
    await db.habitLogs.bulkPut([
      { id: `h1::${today}`, habitId: 'h1', dateKey: today, status: 'completed', value: 1, updatedAt: stamp } as HabitLog,
      // An old log, outside the two-week window the widget reads; the indexed range query must still run.
      { id: `h2::${addDays(today, -40)}`, habitId: 'h2', dateKey: addDays(today, -40), status: 'completed', value: 1, updatedAt: stamp } as HabitLog,
    ]);
    await db.focusSessions.bulkPut([
      { id: 'f1', mode: 'pomodoro', durationMinutes: 25, durationSeconds: 1500, dateKey: today, taskId: null, taskTitleSnapshot: null, completedNaturally: true, startedAt: stamp, endedAt: stamp } as FocusSession,
      { id: 'f0', mode: 'pomodoro', durationMinutes: 50, durationSeconds: 3000, dateKey: addDays(today, -1), taskId: null, taskTitleSnapshot: null, completedNaturally: true, startedAt: stamp, endedAt: stamp } as FocusSession,
    ]);
    await db.reminders.put({ id: 'r1', title: 'تماس با دکتر', note: '', dateKey: toDateKey(soon), time: clock, repeat: 'none', priority: 'normal', active: true, snoozedUntil: null, postponeCount: 0, doneCount: 0, lastDoneAt: null, createdAt: stamp, updatedAt: stamp } as KairosReminder);

    render(<WidgetSync onNavigate={vi.fn()} onOpenTask={vi.fn()} onCreateTask={vi.fn()} />);

    await waitFor(() => expect(lastSnapshot()?.agenda?.reminders.length).toBe(1));
    const snapshot = lastSnapshot()!;
    expect(snapshot.day).toBe(today);
    expect(snapshot.agenda).toMatchObject({
      next: { title: 'نوشتن گزارش فصل', band: 'now', sample: false },
      habitsDone: 1,
      habitsScheduled: 2,
      focusMinutes: 25,
      focusGoal: DEFAULT_SETTINGS.dailyFocusGoalMinutes,
      remindersOn: true,
    });
    expect(snapshot.agenda!.next!.why).toContain('روز از موعد گذشته');
    expect(snapshot.agenda!.reminders[0]).toMatchObject({ title: 'تماس با دکتر', source: 'custom' });
    expect(snapshot.agenda!.reminders[0].at).toBeGreaterThan(Date.now());
    expect(JSON.stringify(snapshot).length).toBeLessThan(20_000);
  });

  it('follows the privacy switch without a reload: hiding titles resends the agenda without names', async () => {
    await db.settings.put({ ...DEFAULT_SETTINGS, widgetShowTitles: true });
    await db.tasks.put({ id: 't1', title: 'کار خصوصی', description: '', status: 'todo', quadrant: 'q1', priority: 'high', category: 'work', tags: [], subtasks: [], dueDate: today, dueTime: null, plannedStartTime: null, recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0, archived: false, postponeCount: 0, completedAt: null, completedDate: null, createdAt: stamp, updatedAt: stamp } as Task);
    render(<WidgetSync onNavigate={vi.fn()} onOpenTask={vi.fn()} onCreateTask={vi.fn()} />);
    await waitFor(() => expect(lastSnapshot()?.agenda?.next?.title).toBe('کار خصوصی'));
    await db.settings.update('default', { widgetShowTitles: false });
    await waitFor(() => expect(lastSnapshot()?.showTitles).toBe(false));
    expect(JSON.stringify(lastSnapshot())).not.toContain('کار خصوصی');
    expect(lastSnapshot()!.agenda!.next).toMatchObject({ title: '', band: 'now' });
  });

  it('does no database work off Android, where there is no widget to feed', async () => {
    bridge.native = false;
    await db.settings.put({ ...DEFAULT_SETTINGS });
    const read = vi.spyOn(db.tasks, 'toArray');
    render(<WidgetSync onNavigate={vi.fn()} onOpenTask={vi.fn()} onCreateTask={vi.fn()} />);
    await new Promise((resolve) => setTimeout(resolve, 150));
    expect(read).not.toHaveBeenCalled();
    expect(bridge.sync).not.toHaveBeenCalled();
  });
});
