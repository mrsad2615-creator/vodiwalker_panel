import type { UserSettings } from '@/types/domain';
import { db } from './db';
import { readStorageHealth, type StorageHealth } from './storageHealth';
import type { NotificationPermissionState } from './notifications';
import { fa } from './persianDigits';

/**
 * Home's infrastructure panel: only what this device can actually measure.
 * Every field is either read from the platform or the database, or reported
 * as unknown. Nothing is estimated and nothing is decorative.
 */

export interface StatusIssue {
  id: 'backup-never' | 'backup-stale' | 'storage-full' | 'storage-evictable' | 'notifications-blocked' | 'reminders-off';
  label: string;
  severity: 'warn' | 'error';
  /** Where «رسیدگی» goes: Settings, or its reminder cards in «روی گوشی». */
  action: 'settings' | 'reminders';
}

export interface SystemStatus {
  database: { ok: boolean; version: number; records: number };
  storage: StorageHealth | null;
  backup: { lastBackupAt: string | null; ageDays: number | null; state: 'never' | 'stale' | 'fresh' };
  notifications: { permission: NotificationPermissionState; enabled: boolean };
  /** Alerts planned for the next seven days (task, habit and custom). */
  plannedReminders: number;
  focusRun: { active: boolean; mode: string | null };
  offline: { serviceWorker: boolean | null; online: boolean };
  issues: StatusIssue[];
}

const COUNTED = ['tasks', 'habits', 'habitLogs', 'focusSessions', 'goals', 'journal', 'journalMoments', 'reminders', 'projects', 'projectStages', 'knowledgeNotes'] as const;

export function backupState(lastBackupAt: string | undefined, now: Date = new Date()): SystemStatus['backup'] {
  if (!lastBackupAt || !Number.isFinite(Date.parse(lastBackupAt))) return { lastBackupAt: null, ageDays: null, state: 'never' };
  const ageDays = Math.max(0, Math.floor((now.getTime() - Date.parse(lastBackupAt)) / 86_400_000));
  return { lastBackupAt, ageDays, state: ageDays > 14 ? 'stale' : 'fresh' };
}

export function statusIssues(status: Omit<SystemStatus, 'issues'>): StatusIssue[] {
  const issues: StatusIssue[] = [];
  if (status.database.records > 0 && status.backup.state === 'never') issues.push({ id: 'backup-never', label: 'هنوز پشتیبانی گرفته نشده', severity: 'warn', action: 'settings' });
  if (status.backup.state === 'stale') issues.push({ id: 'backup-stale', label: `آخرین پشتیبان ${fa(status.backup.ageDays ?? 0)} روز پیش`, severity: 'warn', action: 'settings' });
  const { storage } = status;
  if (storage?.usage != null && storage.quota != null && storage.usage / storage.quota > 0.9) issues.push({ id: 'storage-full', label: 'فضای ذخیره رو به پر شدن است', severity: 'error', action: 'settings' });
  if (status.notifications.enabled && status.notifications.permission === 'denied') issues.push({ id: 'notifications-blocked', label: 'اعلان‌ها در دستگاه مسدودند', severity: 'warn', action: 'reminders' });
  if (!status.notifications.enabled && status.plannedReminders > 0) issues.push({ id: 'reminders-off', label: 'یادآورها خاموش‌اند', severity: 'warn', action: 'reminders' });
  return issues;
}

export async function readSystemStatus(
  settings: Pick<UserSettings, 'lastBackupAt' | 'notificationsEnabled'>,
  options: { permission: NotificationPermissionState; plannedReminders: number; now?: Date },
): Promise<SystemStatus> {
  let ok = true;
  let records = 0;
  try {
    const counts = await Promise.all(COUNTED.map((name) => db.table(name).count()));
    records = counts.reduce((sum, count) => sum + count, 0);
  } catch {
    ok = false;
  }
  const run = await db.activeRun.get('active').catch(() => undefined);
  const storage = await readStorageHealth().catch(() => null);
  const serviceWorker = typeof navigator !== 'undefined' && 'serviceWorker' in navigator ? Boolean(navigator.serviceWorker.controller) : null;
  const base = {
    database: { ok: ok && db.isOpen(), version: db.verno, records },
    storage,
    backup: backupState(settings.lastBackupAt, options.now),
    notifications: { permission: options.permission, enabled: settings.notificationsEnabled },
    plannedReminders: options.plannedReminders,
    focusRun: { active: Boolean(run), mode: run?.mode ?? null },
    offline: { serviceWorker, online: typeof navigator === 'undefined' ? true : navigator.onLine !== false },
  };
  return { ...base, issues: statusIssues(base) };
}
