import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { KairosReminder, Task } from '@/types/domain';

const native = vi.hoisted(() => ({
  pending: vi.fn(), cancel: vi.fn(), schedule: vi.fn(), permission: vi.fn(), register: vi.fn(), delivered: vi.fn(),
}));
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => true } }));
vi.mock('@capacitor/local-notifications', () => ({ LocalNotifications: {
  getPending: native.pending, cancel: native.cancel, schedule: native.schedule, checkPermissions: native.permission,
  registerActionTypes: native.register, getDeliveredNotifications: native.delivered,
} }));
import {
  readDeviceReminderCounts, readReminderSyncStatus, registerReminderActions, REMINDER_ACTION_TYPES, scheduleSnoozedAlert,
  subscribeReminderSync, syncCustomRemindersNative, syncTaskRemindersNative,
} from '@/lib/notifications';

function reminder(overrides: Partial<KairosReminder> = {}): KairosReminder {
  return {
    id: 'r1', title: 'تماس با مادر', note: '', dateKey: '2099-01-01', time: '20:00', repeat: 'none', priority: 'normal',
    active: true, snoozedUntil: null, postponeCount: 0, doneCount: 0, lastDoneAt: null, createdAt: '', updatedAt: '', ...overrides,
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  native.pending.mockResolvedValue({ notifications: [] });
  native.cancel.mockResolvedValue(undefined);
  native.schedule.mockResolvedValue(undefined);
  native.permission.mockResolvedValue({ display: 'granted' });
  native.register.mockResolvedValue(undefined);
  native.delivered.mockResolvedValue({ notifications: [] });
});

describe('native reminder actions (R21)', () => {
  it('registers done / snooze / later buttons for each source', async () => {
    expect(await registerReminderActions()).toBe(true);
    const types = native.register.mock.calls[0][0].types as Array<{ id: string; actions: Array<{ id: string; title: string }> }>;
    expect(types.map((type) => type.id)).toEqual([REMINDER_ACTION_TYPES.task, REMINDER_ACTION_TYPES.habit, REMINDER_ACTION_TYPES.custom]);
    for (const type of types) expect(type.actions.map((action) => action.id)).toEqual(['done', 'snooze', 'later']);
    expect(types[1].actions[2].title).toBe('امروز نه');
    native.register.mockRejectedValueOnce(new Error('old plugin'));
    expect(await registerReminderActions()).toBe(false);
  });

  it('schedules custom reminders with their own id space, actions and voice, leaving other alerts alone', async () => {
    native.pending.mockResolvedValue({ notifications: [{ id: 1, extra: { reminderId: 'old' } }, { id: 2, extra: { taskId: 't' } }, { id: 3 }] });
    await syncCustomRemindersNative([reminder(), reminder({ id: 'off', active: false })], true);
    expect(native.cancel).toHaveBeenCalledWith({ notifications: [{ id: 1, extra: { reminderId: 'old' } }] });
    const [{ notifications }] = native.schedule.mock.calls[0];
    expect(notifications).toHaveLength(1);
    expect(notifications[0]).toMatchObject({
      group: 'kairos-custom', actionTypeId: REMINDER_ACTION_TYPES.custom,
      extra: { reminderId: 'r1', kairos: { source: 'custom', entityId: 'r1', dateKey: '2099-01-01' } },
    });
    expect(notifications[0].title).toContain('تماس با مادر');
    expect(readReminderSyncStatus()).toMatchObject({ ok: true, scheduled: { custom: 1 } });
  });

  it('defers a custom alert that falls in quiet hours', async () => {
    await syncCustomRemindersNative([reminder({ time: '23:30' })], true, { quietHoursEnabled: true, quietStart: '23:00', quietEnd: '07:00' });
    const at: Date = native.schedule.mock.calls[0][0].notifications[0].schedule.at;
    expect([at.getDate(), at.getHours(), at.getMinutes()]).toEqual([2, 7, 0]);
  });

  it('only cancels when reminders are off or permission is missing, and reports the sync', async () => {
    const seen = vi.fn();
    const stop = subscribeReminderSync(seen);
    native.permission.mockResolvedValue({ display: 'denied' });
    await syncCustomRemindersNative([reminder()], true);
    expect(native.schedule).not.toHaveBeenCalled();
    expect(seen).toHaveBeenCalled();
    stop();
  });

  it('records a failed sync for the status line and recovers on the next one', async () => {
    native.pending.mockRejectedValueOnce(new Error('bridge down'));
    await expect(syncCustomRemindersNative([reminder()], true)).rejects.toThrow('bridge down');
    expect(readReminderSyncStatus()).toMatchObject({ ok: false, error: 'custom: bridge down' });
    await syncCustomRemindersNative([reminder()], true);
    expect(readReminderSyncStatus().ok).toBe(true);
  });

  it('a snoozed alert carries no owner id, so the next sync keeps it — until its task is done', async () => {
    const at = new Date(Date.now() + 15 * 60_000);
    expect(await scheduleSnoozedAlert({ source: 'task', entityId: 't1', title: 'گزارش', at })).toBe(true);
    const snoozed = native.schedule.mock.calls[0][0].notifications[0];
    expect(snoozed.extra.taskId).toBeUndefined();
    expect(snoozed.extra).toMatchObject({ snoozed: true, kairos: { source: 'task', entityId: 't1' } });

    const open = { id: 't1', title: 'گزارش', status: 'todo', archived: false, dueDate: null, reminderEnabled: false } as unknown as Task;
    native.pending.mockResolvedValue({ notifications: [snoozed] });
    await syncTaskRemindersNative([open], true);
    expect(native.cancel).not.toHaveBeenCalled();
    await syncTaskRemindersNative([{ ...open, status: 'completed' }], true);
    expect(native.cancel).toHaveBeenCalledWith({ notifications: [snoozed] });
  });

  it('reads the device counts: own pending alerts and the tray', async () => {
    native.pending.mockResolvedValue({ notifications: [{ id: 1, extra: { taskId: 'a' } }, { id: 2, extra: { kairos: {} } }, { id: 3 }] });
    native.delivered.mockResolvedValue({ notifications: [{ id: 9 }] });
    expect(await readDeviceReminderCounts()).toEqual({ pending: 2, delivered: 1 });
    native.pending.mockRejectedValueOnce(new Error('x'));
    expect(await readDeviceReminderCounts()).toBeNull();
  });
});
