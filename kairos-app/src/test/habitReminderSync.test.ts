import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Habit, HabitLog } from '@/types/domain';

const native = vi.hoisted(() => ({ pending: vi.fn(), cancel: vi.fn(), schedule: vi.fn(), permission: vi.fn() }));
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => true } }));
vi.mock('@capacitor/local-notifications', () => ({ LocalNotifications: {
  getPending: native.pending, cancel: native.cancel, schedule: native.schedule, checkPermissions: native.permission,
} }));
import { syncHabitRemindersNative } from '@/lib/notifications';

const dailyHabit = { id: 'h-1', name: 'مطالعه', description: '', scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], reminderTime: '23:00', archived: false, sample: false } as Habit;

afterEach(() => vi.useRealTimers());

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date(2026, 10, 20, 10, 0, 0));
  vi.clearAllMocks();
  native.pending.mockResolvedValue({ notifications: [{ id: 9, extra: { habitId: 'old' } }, { id: 10, extra: { taskId: 'task' } }] });
  native.cancel.mockResolvedValue(undefined);
  native.schedule.mockResolvedValue(undefined);
  native.permission.mockResolvedValue({ display: 'granted' });
});

describe('native habit reminder sync', () => {
  it('replaces only its own notifications and skips dates already logged', async () => {
    const log = { id: 'h-1::2026-11-20', habitId: 'h-1', dateKey: '2026-11-20', status: 'completed' } as HabitLog;
    await syncHabitRemindersNative([dailyHabit], [log], true);
    expect(native.cancel).toHaveBeenCalledWith({ notifications: [{ id: 9, extra: { habitId: 'old' } }] });
    expect(native.schedule).toHaveBeenCalledTimes(1);
    const [{ notifications }] = native.schedule.mock.calls[0] as [{ notifications: Array<{ title: string; schedule: { at: Date }; extra: { habitId: string } }> }];
    expect(notifications).toHaveLength(7);
    expect(notifications.every((row) => row.extra.habitId === 'h-1' && row.title.includes('مطالعه'))).toBe(true);
    expect(notifications.every((row) => row.schedule.at.getTime() > Date.now())).toBe(true);
  });

  it('cancels habit reminders when notifications are disabled without touching task reminders', async () => {
    await syncHabitRemindersNative([dailyHabit], [], false);
    expect(native.cancel).toHaveBeenCalledWith({ notifications: [{ id: 9, extra: { habitId: 'old' } }] });
    expect(native.schedule).not.toHaveBeenCalled();
  });
});
