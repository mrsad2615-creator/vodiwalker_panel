import type { ReminderSource, UserSettings } from '@/types/domain';
import { completeFromReminder, logReminderEvent, postponeFromReminder, snoozeFromReminder } from './reminderStore';
import { scheduleSnoozedAlert, SNOOZE_MINUTES } from './notifications';
import type { RoomLink } from './roomLinks';

/**
 * What a tap on a native notification button does. Every action goes through
 * the same write paths as the app (undo, ledger, postpone count) and is logged
 * in the device's reminder history.
 */

export interface KairosNotificationExtra {
  source: ReminderSource;
  entityId: string;
  dateKey?: string | null;
  title?: string;
  tone?: string;
}

export function readKairosExtra(extra: unknown): KairosNotificationExtra | null {
  if (!extra || typeof extra !== 'object') return null;
  const record = extra as Record<string, unknown>;
  const kairos = record.kairos as Record<string, unknown> | undefined;
  if (kairos && (kairos.source === 'task' || kairos.source === 'habit' || kairos.source === 'custom') && typeof kairos.entityId === 'string') {
    return {
      source: kairos.source,
      entityId: kairos.entityId,
      dateKey: typeof kairos.dateKey === 'string' ? kairos.dateKey : null,
      title: typeof kairos.title === 'string' ? kairos.title : '',
      tone: typeof kairos.tone === 'string' ? kairos.tone : undefined,
    };
  }
  // Alerts scheduled before R21 carry only the owner id.
  if (typeof record.taskId === 'string') return { source: 'task', entityId: record.taskId, title: '' };
  if (typeof record.habitId === 'string') return { source: 'habit', entityId: record.habitId, title: '' };
  if (typeof record.reminderId === 'string') return { source: 'custom', entityId: record.reminderId, title: '' };
  return null;
}

/**
 * Where a plain tap on a notification opens: the item's own room. A custom
 * reminder has no room; its card lives in Settings → «روی گوشی» (R22), reached
 * through the room-link hand-off.
 */
export function reminderTapTarget(source: ReminderSource): { tab: 'tasks' | 'habits' | 'settings'; link: RoomLink | null } {
  if (source === 'task') return { tab: 'tasks', link: null };
  if (source === 'habit') return { tab: 'habits', link: null };
  return { tab: 'settings', link: 'reminders' };
}

export type ReminderActionResult = 'done' | 'snoozed' | 'postponed' | 'opened' | 'ignored';

export async function handleReminderAction(actionId: string, extra: unknown, settings?: Partial<UserSettings>): Promise<ReminderActionResult> {
  const target = readKairosExtra(extra);
  if (!target) return 'ignored';
  const base = { source: target.source, entityId: target.entityId, title: target.title ?? '', dateKey: target.dateKey ?? undefined };
  if (actionId === 'done') {
    await completeFromReminder(base);
    return 'done';
  }
  if (actionId === 'snooze') {
    const until = await snoozeFromReminder(base, SNOOZE_MINUTES);
    // Custom reminders are re-planned by their own sync; tasks and habits get one extra alert.
    if (target.source !== 'custom') await scheduleSnoozedAlert({ ...base, at: until, settings });
    return 'snoozed';
  }
  if (actionId === 'later') {
    await postponeFromReminder(base);
    return 'postponed';
  }
  await logReminderEvent({ source: target.source, entityId: target.entityId, title: target.title ?? '', event: 'opened' });
  return 'opened';
}
