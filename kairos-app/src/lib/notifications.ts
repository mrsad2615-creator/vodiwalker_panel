import { Capacitor } from '@capacitor/core';
import { LocalNotifications } from '@capacitor/local-notifications';
import type { Habit, HabitLog, KairosReminder, ReminderSource, Task, UserSettings } from '@/types/domain';
import { addDays, diffDays, getTodayKey, parseDateKey, toDateKey } from './date';
import { computeHabitStats, isHabitScheduledOnDate } from './analytics';
import { composeMessage, type VoiceContext } from './reminderVoice';
import { applyQuietHours, nextCustomAlert, quietHoursOf } from './reminderPlan';
import { getAudioContext } from './audioContext';

function stableNotificationId(key: string): number {
  let hash = 0;
  for (let i = 0; i < key.length; i++) {
    hash = (hash * 31 + key.charCodeAt(i)) | 0;
  }
  return Math.abs(hash % 2_000_000_000) + 1;
}

export type NotificationPermissionState = 'granted' | 'denied' | 'prompt' | 'unsupported';

export async function getNotificationPermission(): Promise<NotificationPermissionState> {
  if (Capacitor.isNativePlatform()) {
    try {
      const status = await LocalNotifications.checkPermissions();
      if (status.display === 'granted') return 'granted';
      if (status.display === 'denied') return 'denied';
      return 'prompt';
    } catch {
      return 'unsupported';
    }
  }
  if (typeof window === 'undefined' || !('Notification' in window)) {
    return 'unsupported';
  }
  if (Notification.permission === 'granted') return 'granted';
  if (Notification.permission === 'denied') return 'denied';
  return 'prompt';
}

export async function requestNotificationPermission(): Promise<NotificationPermissionState> {
  if (Capacitor.isNativePlatform()) {
    try {
      const status = await LocalNotifications.requestPermissions();
      return status.display === 'granted' ? 'granted' : 'denied';
    } catch {
      return 'unsupported';
    }
  }
  if (typeof window === 'undefined' || !('Notification' in window)) {
    return 'unsupported';
  }
  try {
    const res = await Notification.requestPermission();
    return res === 'granted' ? 'granted' : res === 'denied' ? 'denied' : 'prompt';
  } catch {
    return 'unsupported';
  }
}

/**
 * The end-of-session bell.
 *
 * The 1.7 chime was two sine partials at 0.08 gain — effectively inaudible on a
 * phone speaker next to a desk fan, which is why sessions "finished silently".
 * This is a struck bell instead: a warm fundamental, a partial a fifth above, and
 * a shimmer an octave up, each with its own decay and a 70 ms stagger, so the
 * strike reads as one gesture rather than three beeps. It runs through a limiter
 * so it is loud without clipping.
 *
 * Still Web Audio, so the APK carries no licensed audio. A backgrounded WebView
 * is suspended by Android — that case belongs to the native notification
 * channel, not to this function.
 */
export function playLuxuryChime(enabled: boolean = true): void {
  if (!enabled) return;
  try {
    const ctx = getAudioContext();
    if (!ctx) return;
    if (ctx.state === 'suspended') void ctx.resume().catch(() => undefined);

    const now = ctx.currentTime;

    const limiter = ctx.createDynamicsCompressor();
    limiter.threshold.value = -8;
    limiter.knee.value = 4;
    limiter.ratio.value = 10;
    limiter.attack.value = 0.003;
    limiter.release.value = 0.3;
    limiter.connect(ctx.destination);

    // Frequency · delay · gain · decay — a major triad, struck low to high.
    const partials: [number, number, number, number][] = [
      [264, 0, 0.34, 2.6],
      [396, 0.07, 0.24, 2.1],
      [528, 0.13, 0.17, 1.7],
      [792, 0.2, 0.1, 1.2],
    ];

    for (const [frequency, delay, level, decay] of partials) {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(frequency, now + delay);
      // A hair of detune gives the partial its struck-metal shimmer.
      osc.detune.setValueAtTime(4, now + delay);

      gain.gain.setValueAtTime(0.0001, now + delay);
      gain.gain.exponentialRampToValueAtTime(level, now + delay + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + delay + decay);

      osc.connect(gain).connect(limiter);
      osc.start(now + delay);
      osc.stop(now + delay + decay + 0.05);
    }

    window.setTimeout(() => {
      try {
        limiter.disconnect();
      } catch {
        // already gone
      }
    }, 3600);
  } catch {
    // Audio playback is optional; a blocked context must never break a session.
  }
}

export async function fireInstantNotification(
  title: string,
  body: string,
  options?: { soundEnabled?: boolean }
): Promise<boolean> {
  playLuxuryChime(options?.soundEnabled ?? true);

  if (Capacitor.isNativePlatform()) {
    try {
      const perm = await getNotificationPermission();
      if (perm !== 'granted') return false;
      await LocalNotifications.schedule({
        notifications: [
          {
            id: stableNotificationId(`instant_${Date.now()}`),
            title,
            body,
            schedule: { at: new Date(Date.now() + 400) },
          },
        ],
      });
      return true;
    } catch {
      return false;
    }
  }

  if (typeof window !== 'undefined' && 'Notification' in window && Notification.permission === 'granted') {
    try {
      new Notification(title, {
        body,
        icon: '/kairos-icon-192.png',
        badge: '/kairos-icon-192.png',
      });
      return true;
    } catch {
      return false;
    }
  }

  return false;
}

/**
 * Computes the exact scheduled reminder Date for a task (or null if invalid/past).
 */
export function getTaskReminderDate(task: Task): Date | null {
  if (!task.reminderEnabled || !task.dueDate || task.status === 'completed' || task.archived) {
    return null;
  }
  const base = parseDateKey(task.dueDate);
  if (task.dueTime) {
    const [hh, mm] = task.dueTime.split(':').map(Number);
    base.setHours(Number.isFinite(hh) ? hh : 9, Number.isFinite(mm) ? mm : 0, 0, 0);
  } else {
    base.setHours(9, 0, 0, 0);
  }
  const offsetMs = (task.reminderOffsetMin || 0) * 60_000;
  return new Date(base.getTime() - offsetMs);
}

/** Next scheduled local reminder for a habit on its selected Persian weekdays. */
export function getHabitReminderDates(habit: Habit, logs: HabitLog[], now: Date = new Date(), daysAhead = 7): Date[] {
  if (!habit.reminderTime || habit.archived || habit.sample === true) return [];
  const [hour, minute] = habit.reminderTime.split(':').map(Number);
  if (!Number.isInteger(hour) || hour < 0 || hour > 23 || !Number.isInteger(minute) || minute < 0 || minute > 59) return [];
  const scheduledDays = habit.scheduleType === 'daily' ? [0, 1, 2, 3, 4, 5, 6] : habit.scheduleType === 'specific_days' ? habit.scheduledDays : [];
  const results: Date[] = [];
  const todayKey = getTodayKey(now);
  for (let offset = 0; offset < daysAhead; offset++) {
    const dateKey = addDays(todayKey, offset);
    // A habit that starts later never reminds before its first day.
    if (habit.startDate && dateKey < habit.startDate) continue;
    const date = parseDateKey(dateKey);
    // JS Sunday=0; KAIROS Persian weekday index starts Saturday=0.
    const persianWeekday = (date.getDay() + 1) % 7;
    if (!scheduledDays.includes(persianWeekday)) continue;
    if (logs.some((log) => log.habitId === habit.id && log.dateKey === dateKey)) continue;
    date.setHours(hour, minute, 0, 0);
    if (date.getTime() > now.getTime()) results.push(date);
  }
  return results;
}

// Native calls can complete out of order. Serialising them ensures an older
// visible-sample snapshot cannot re-schedule a reminder after a newer hide.
let reminderSyncQueue: Promise<void> = Promise.resolve();
let habitReminderSyncQueue: Promise<void> = Promise.resolve();

/** Sync task reminders without cancelling unrelated instant notifications. */
export function syncTaskRemindersNative(
  tasks: Task[],
  notificationsEnabled: boolean,
  settings?: Partial<UserSettings>
): Promise<void> {
  if (!Capacitor.isNativePlatform()) return Promise.resolve();
  reminderSyncQueue = reminderSyncQueue.catch(() => undefined).then(() => syncTaskRemindersNativeNow(tasks, notificationsEnabled, settings)).then(
    (count) => { noteSync('task', count); },
    (error) => { noteSyncError('task', error); throw error; },
  );
  return reminderSyncQueue;
}

/** Sync local habit reminders independently from task reminders. */
export function syncHabitRemindersNative(habits: Habit[], logs: HabitLog[], notificationsEnabled: boolean, settings?: Partial<UserSettings>): Promise<void> {
  if (!Capacitor.isNativePlatform()) return Promise.resolve();
  habitReminderSyncQueue = habitReminderSyncQueue.catch(() => undefined).then(async () => {
    const pending = await LocalNotifications.getPending();
    // Own rows, plus a snoozed habit alert for a day that has been recorded since.
    const logged = new Set(logs.map((log) => `${log.habitId}::${log.dateKey}`));
    const own = pending.notifications.filter((notification) =>
      typeof notification.extra?.habitId === 'string' ||
      (notification.extra?.snoozed === true && notification.extra?.kairos?.source === 'habit' && logged.has(`${notification.extra.kairos.entityId}::${notification.extra.kairos.dateKey}`))
    );
    if (own.length) await LocalNotifications.cancel({ notifications: own });
    if (!notificationsEnabled || await getNotificationPermission() !== 'granted') { noteSync('habit', 0); return; }
    const now = new Date();
    const quiet = quietHoursOf(settings ?? {});
    const candidates = habits.flatMap((habit) => getHabitReminderDates(habit, logs, now, 8).map((at) => ({ habit, at })));
    const notifications = candidates.slice(0, 120).map(({ habit, at }) => {
      const dateKey = toDateKey(at);
      const fire = applyQuietHours(at, quiet).at;
      const message = composeMessage({
        source: 'habit', kind: 'habit', title: habit.name, seed: `${habit.id}:${dateKey}`,
        hour: fire.getHours(), gentle: settings?.reminderTone === 'gentle', ...habitVoice(habit, logs, now),
      });
      return {
        id: stableNotificationId(`habit:${habit.id}:${at.getFullYear()}-${at.getMonth()}-${at.getDate()}`),
        title: message.title,
        body: message.body,
        schedule: { at: fire, allowWhileIdle: true },
        group: 'kairos-habits',
        actionTypeId: REMINDER_ACTION_TYPES.habit,
        extra: { habitId: habit.id, kairos: { source: 'habit', entityId: habit.id, dateKey, title: habit.name, tone: message.tone } },
      };
    });
    if (notifications.length) await LocalNotifications.schedule({ notifications });
    noteSync('habit', notifications.length);
  }).catch((error) => {
    noteSyncError('habit', error);
    throw error;
  });
  return habitReminderSyncQueue;
}

async function syncTaskRemindersNativeNow(
  tasks: Task[],
  notificationsEnabled: boolean,
  settings?: Partial<UserSettings>
): Promise<number> {
  if (!Capacitor.isNativePlatform()) return 0;
  const pending = await LocalNotifications.getPending();
  // Own rows, plus a «۱۵ دقیقه بعد» alert whose task is already done or gone.
  const openIds = new Set(tasks.filter((task) => task.status !== 'completed' && !task.archived).map((task) => task.id));
  const taskReminders = pending.notifications.filter((notification) =>
    typeof notification.extra?.taskId === 'string' ||
    (notification.extra?.snoozed === true && notification.extra?.kairos?.source === 'task' && !openIds.has(notification.extra.kairos.entityId))
  );
  if (taskReminders.length > 0) {
    await LocalNotifications.cancel({ notifications: taskReminders });
  }
  if (!notificationsEnabled) return 0;

  const perm = await getNotificationPermission();
  if (perm !== 'granted') return 0;

  const nowMs = Date.now();
  const quiet = quietHoursOf(settings ?? {});
  const upcoming = tasks
    .map((t) => ({ task: t, at: getTaskReminderDate(t) }))
    .filter((item): item is { task: Task; at: Date } => !!item.at && item.at.getTime() > nowMs)
    .slice(0, 48);

  if (upcoming.length === 0) return 0;

  await LocalNotifications.schedule({
    notifications: upcoming.map(({ task, at }) => {
      const fire = applyQuietHours(at, quiet).at;
      const message = composeMessage(taskVoice(task, fire, settings));
      return {
        id: stableNotificationId(task.id),
        title: message.title,
        body: message.body,
        schedule: { at: fire, allowWhileIdle: true },
        group: 'kairos-tasks',
        actionTypeId: REMINDER_ACTION_TYPES.task,
        extra: { taskId: task.id, kairos: { source: 'task', entityId: task.id, dateKey: task.dueDate, title: task.title, tone: message.tone } },
      };
    }),
  });
  return upcoming.length;
}

// ── Voice context, action types, custom reminders and sync status (R21) ───

/** Native action buttons, registered once at start-up (see registerReminderActions). */
export const REMINDER_ACTION_TYPES: Record<ReminderSource, string> = {
  task: 'KAIROS_TASK',
  habit: 'KAIROS_HABIT',
  custom: 'KAIROS_CUSTOM',
};

export const SNOOZE_MINUTES = 15;

export async function registerReminderActions(): Promise<boolean> {
  if (!Capacitor.isNativePlatform() || typeof LocalNotifications.registerActionTypes !== 'function') return false;
  try {
    await LocalNotifications.registerActionTypes({
      types: [
        { id: REMINDER_ACTION_TYPES.task, actions: [{ id: 'done', title: 'انجام شد' }, { id: 'snooze', title: '۱۵ دقیقه بعد' }, { id: 'later', title: 'فردا' }] },
        { id: REMINDER_ACTION_TYPES.habit, actions: [{ id: 'done', title: 'انجام شد' }, { id: 'snooze', title: '۱۵ دقیقه بعد' }, { id: 'later', title: 'امروز نه' }] },
        { id: REMINDER_ACTION_TYPES.custom, actions: [{ id: 'done', title: 'انجام شد' }, { id: 'snooze', title: '۱۵ دقیقه بعد' }, { id: 'later', title: 'فردا' }] },
      ],
    });
    return true;
  } catch {
    return false;
  }
}

export function taskVoice(task: Task, fire: Date, settings?: Partial<UserSettings>): VoiceContext {
  const offset = Math.max(0, task.reminderOffsetMin || 0);
  return {
    source: 'task',
    kind: offset > 0 ? 'lead' : 'due',
    title: task.title,
    seed: `${task.id}:${task.dueDate}`,
    minutesBefore: offset,
    postponeCount: task.postponeCount ?? 0,
    overdueDays: task.dueDate ? Math.max(0, diffDays(task.dueDate, getTodayKey(fire))) : 0,
    important: task.quadrant === 'q1' || task.quadrant === 'q2' || task.priority === 'high',
    hour: fire.getHours(),
    gentle: settings?.reminderTone === 'gentle',
  };
}

function habitVoice(habit: Habit, logs: HabitLog[], now: Date): Pick<VoiceContext, 'streak' | 'recentSlips'> {
  try {
    const todayKey = getTodayKey(now);
    const stats = computeHabitStats(habit, logs, todayKey);
    let slips = 0;
    for (let i = 1; i <= 3; i++) {
      const dateKey = addDays(todayKey, -i);
      if (habit.scheduleType === 'weekly_target' || !isHabitScheduledOnDate(habit, dateKey)) continue;
      const log = logs.find((row) => row.habitId === habit.id && row.dateKey === dateKey);
      if (!log || log.status === 'missed') slips++;
    }
    return { streak: stats.currentStreak, recentSlips: slips };
  } catch {
    return {};
  }
}

let customReminderSyncQueue: Promise<void> = Promise.resolve();

/** The user's own reminders: the next alert of each, honouring snooze and quiet hours. */
export function syncCustomRemindersNative(reminders: KairosReminder[], notificationsEnabled: boolean, settings?: Partial<UserSettings>): Promise<void> {
  if (!Capacitor.isNativePlatform()) return Promise.resolve();
  customReminderSyncQueue = customReminderSyncQueue.catch(() => undefined).then(async () => {
    const pending = await LocalNotifications.getPending();
    const own = pending.notifications.filter((notification) => typeof notification.extra?.reminderId === 'string');
    if (own.length) await LocalNotifications.cancel({ notifications: own });
    if (!notificationsEnabled || await getNotificationPermission() !== 'granted') { noteSync('custom', 0); return; }
    const now = new Date();
    const quiet = quietHoursOf(settings ?? {});
    const notifications = reminders.flatMap((reminder) => {
      const at = nextCustomAlert(reminder, now);
      if (!at || at.getTime() <= now.getTime()) return [];
      const fire = applyQuietHours(at, quiet).at;
      const message = composeMessage({
        source: 'custom', kind: 'custom', title: reminder.title, seed: `${reminder.id}:${reminder.dateKey}`,
        postponeCount: reminder.postponeCount ?? 0, important: reminder.priority === 'high',
        hour: fire.getHours(), gentle: settings?.reminderTone === 'gentle',
      });
      return [{
        id: stableNotificationId(`custom:${reminder.id}:${reminder.dateKey}`),
        title: message.title,
        body: reminder.note ? `${reminder.note}\n${message.body}` : message.body,
        schedule: { at: fire, allowWhileIdle: true },
        group: 'kairos-custom',
        actionTypeId: REMINDER_ACTION_TYPES.custom,
        extra: { reminderId: reminder.id, kairos: { source: 'custom', entityId: reminder.id, dateKey: reminder.dateKey, title: reminder.title, tone: message.tone } },
      }];
    }).slice(0, 64);
    if (notifications.length) await LocalNotifications.schedule({ notifications });
    noteSync('custom', notifications.length);
  }).catch((error) => {
    noteSyncError('custom', error);
    throw error;
  });
  return customReminderSyncQueue;
}

/** One extra alert after «۱۵ دقیقه بعد». It carries no taskId/habitId, so the next sync leaves it alone. */
export async function scheduleSnoozedAlert(input: { source: ReminderSource; entityId: string; title: string; dateKey?: string; at: Date; settings?: Partial<UserSettings> }): Promise<boolean> {
  if (!Capacitor.isNativePlatform()) return false;
  try {
    if (await getNotificationPermission() !== 'granted') return false;
    const message = composeMessage({ source: input.source, kind: input.source === 'habit' ? 'habit' : 'custom', title: input.title, seed: `${input.entityId}:snooze:${input.at.getTime()}`, hour: input.at.getHours(), gentle: input.settings?.reminderTone === 'gentle', postponeCount: 1 });
    await LocalNotifications.schedule({
      notifications: [{
        id: stableNotificationId(`snooze:${input.source}:${input.entityId}`),
        title: message.title,
        body: message.body,
        schedule: { at: input.at, allowWhileIdle: true },
        group: `kairos-${input.source === 'task' ? 'tasks' : input.source === 'habit' ? 'habits' : 'custom'}`,
        actionTypeId: REMINDER_ACTION_TYPES[input.source],
        extra: { snoozed: true, kairos: { source: input.source, entityId: input.entityId, dateKey: input.dateKey, title: input.title, tone: message.tone } },
      }],
    });
    return true;
  } catch {
    return false;
  }
}

export interface ReminderSyncStatus {
  at: string | null;
  ok: boolean;
  /** Alerts handed to the system in the last successful sync, per source. */
  scheduled: Record<ReminderSource, number>;
  error: string | null;
}

let syncStatus: ReminderSyncStatus = { at: null, ok: true, scheduled: { task: 0, habit: 0, custom: 0 }, error: null };
const syncListeners = new Set<() => void>();

function noteSync(source: ReminderSource, count: number): void {
  syncStatus = { at: new Date().toISOString(), ok: true, scheduled: { ...syncStatus.scheduled, [source]: count }, error: null };
  syncListeners.forEach((listener) => listener());
}

function noteSyncError(source: ReminderSource, error: unknown): void {
  syncStatus = { ...syncStatus, at: new Date().toISOString(), ok: false, error: `${source}: ${error instanceof Error ? error.message : String(error)}` };
  syncListeners.forEach((listener) => listener());
}

export function readReminderSyncStatus(): ReminderSyncStatus {
  return syncStatus;
}

export function subscribeReminderSync(listener: () => void): () => void {
  syncListeners.add(listener);
  return () => syncListeners.delete(listener);
}

/** What the system reports right now: alerts waiting and alerts sitting in the tray. */
export async function readDeviceReminderCounts(): Promise<{ pending: number; delivered: number | null } | null> {
  if (!Capacitor.isNativePlatform()) return null;
  try {
    const pending = await LocalNotifications.getPending();
    const ownPending = pending.notifications.filter((row) => row.extra && (row.extra.taskId || row.extra.habitId || row.extra.reminderId || row.extra.kairos)).length;
    let delivered: number | null = null;
    if (typeof LocalNotifications.getDeliveredNotifications === 'function') {
      const shown = await LocalNotifications.getDeliveredNotifications();
      delivered = shown.notifications.length;
    }
    return { pending: ownPending, delivered };
  } catch {
    return null;
  }
}
