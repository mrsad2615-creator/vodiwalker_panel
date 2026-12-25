/**
 * How fresh is the last backup?
 *
 * KAIROS keeps everything on the device, so a backup file is the only copy that
 * survives a lost phone or a cleared browser. Settings shows its age honestly:
 * calendar days in local time (a backup taken at 23:50 is "yesterday" at 00:10),
 * never negative (a clock moved back reads as "today"), and "never" stays
 * "never" instead of pretending with a placeholder date.
 */
export type BackupTone = 'ok' | 'warn' | 'danger' | 'neutral';

export interface BackupAge {
  /** Whole calendar days since the backup, or null when there is none. */
  days: number | null;
  /** Short label: «امروز», «دیروز», «۳ روز پیش» or «هنوز گرفته نشده». */
  label: string;
  tone: BackupTone;
  /** One sentence of advice that matches the tone. */
  advice: string;
}

const DAY_MS = 86_400_000;
/** Up to a week is fresh; up to a month is worth a nudge; older is a risk. */
export const BACKUP_FRESH_DAYS = 7;
export const BACKUP_STALE_DAYS = 30;

const fa = (value: number) => value.toLocaleString('fa-IR');

function startOfLocalDay(date: Date): number {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
}

export function describeBackupAge(lastBackupAt: string | null | undefined, hasData: boolean, now: Date = new Date()): BackupAge {
  const time = lastBackupAt ? Date.parse(lastBackupAt) : Number.NaN;
  if (!Number.isFinite(time)) {
    return hasData
      ? { days: null, label: 'هنوز گرفته نشده', tone: 'danger', advice: 'همهٔ داده‌ها فقط روی همین دستگاه‌اند؛ یک پشتیبان بگیر و جای امنی نگهش دار.' }
      : { days: null, label: 'هنوز گرفته نشده', tone: 'neutral', advice: 'پس از ثبت اولین داده‌ها، یک پشتیبان بگیر.' };
  }
  const days = Math.max(0, Math.round((startOfLocalDay(now) - startOfLocalDay(new Date(time))) / DAY_MS));
  const label = days === 0 ? 'امروز' : days === 1 ? 'دیروز' : `${fa(days)} روز پیش`;
  if (days <= BACKUP_FRESH_DAYS) return { days, label, tone: 'ok', advice: 'پشتیبان به‌روز است.' };
  if (days <= BACKUP_STALE_DAYS) return { days, label, tone: 'warn', advice: 'بیش از یک هفته از آخرین پشتیبان گذشته است.' };
  return { days, label, tone: 'danger', advice: 'بیش از یک ماه از آخرین پشتیبان گذشته است؛ یک نسخهٔ تازه بگیر.' };
}
