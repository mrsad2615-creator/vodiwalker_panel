import { useEffect, useMemo, useState, useSyncExternalStore } from 'react';
import type { FocusSession, Goal, Habit, HabitLog, JournalMoment, KairosReminder, NavTab, Task, UserSettings } from '@/types/domain';
import {
  BellRinging, CheckSquare, CloudCheck, Database, Flame, Grid2x2, HardDrives, NotePencil, Pulse, Target, Timer, Trophy, WifiHigh, WifiSlash,
} from '@/components/ui/icons';
import { HomeBlock, type BlockTone } from './CommandCenter';
import { computeHabitStats, isHabitScheduledOnDate } from '@/lib/analytics';
import { getTodayKey } from '@/lib/date';
import { getNotificationPermission, readReminderSyncStatus, subscribeReminderSync, type NotificationPermissionState } from '@/lib/notifications';
import { fa, faPercent } from '@/lib/persianDigits';
import { agendaBucket, planReminders } from '@/lib/reminderPlan';
import { formatBytes, requestPersistentStorage } from '@/lib/storageHealth';
import { readSystemStatus, type SystemStatus } from '@/lib/systemStatus';
import { Capacitor } from '@capacitor/core';

/* ---------------------------------------------------------------------------
   Function overview: every module in one glance, each number counted from the
   user's rows and each tile a door into its room.
   --------------------------------------------------------------------------- */

interface OverviewProps {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  focusSessions: FocusSession[];
  goals: Goal[];
  moments: JournalMoment[];
  reminders: KairosReminder[];
  settings: UserSettings;
  dense?: boolean;
  onOpen: (tab: NavTab) => void;
  /** «ژورنال امروز» opens over Home. */
  onOpenJournal: () => void;
  /** Reminders live in Settings → «روی گوشی». */
  onOpenReminders: () => void;
  onOpenGoals: () => void;
}

export function FunctionOverview({ tasks, habits, habitLogs, focusSessions, goals, moments, reminders, settings, dense, onOpen, onOpenJournal, onOpenReminders, onOpenGoals }: OverviewProps) {
  const todayKey = getTodayKey();
  const data = useMemo(() => {
    const open = tasks.filter((task) => !task.archived && task.status !== 'completed');
    const dueToday = open.filter((task) => task.dueDate === todayKey).length;
    const overdue = open.filter((task) => task.dueDate !== null && task.dueDate < todayKey).length;
    const doneToday = tasks.filter((task) => task.status === 'completed' && task.completedDate === todayKey).length;
    const scheduled = habits.filter((habit) => !habit.archived && habit.scheduleType !== 'weekly_target' && isHabitScheduledOnDate(habit, todayKey));
    const doneIds = new Set(habitLogs.filter((log) => log.dateKey === todayKey && log.status === 'completed').map((log) => log.habitId));
    const habitsDone = scheduled.filter((habit) => doneIds.has(habit.id)).length;
    const focusMinutes = Math.round(focusSessions.filter((session) => session.dateKey === todayKey).reduce((sum, session) => sum + (session.durationSeconds ? session.durationSeconds / 60 : session.durationMinutes), 0));
    const momentsToday = moments.filter((moment) => moment.dateKey === todayKey).length;
    const plan = planReminders({ tasks, habits, habitLogs, reminders, settings, includePast: true, horizonDays: 1 });
    const now = new Date();
    const remindersLeft = plan.filter((row) => row.at.getTime() >= now.getTime() && agendaBucket(row.at, now) !== 'tomorrow' && agendaBucket(row.at, now) !== 'later').length;
    const activeGoals = goals.filter((goal) => !goal.completed);
    const goalProgress = activeGoals.length ? activeGoals.reduce((sum, goal) => sum + Math.min(1, goal.currentValue / Math.max(1, goal.targetValue)), 0) / activeGoals.length : null;
    const completedGoals = goals.filter((goal) => goal.completed).length;
    let bestStreak = 0;
    for (const habit of habits) {
      if (habit.archived) continue;
      bestStreak = Math.max(bestStreak, computeHabitStats(habit, habitLogs, todayKey).bestStreak);
    }
    return { dueToday, overdue, doneToday, scheduled: scheduled.length, habitsDone, focusMinutes, momentsToday, remindersLeft, activeGoals: activeGoals.length, goalProgress, completedGoals, bestStreak };
  }, [tasks, habits, habitLogs, focusSessions, goals, moments, reminders, settings, todayKey]);

  const tiles = [
    { id: 'tasks', icon: CheckSquare, label: 'کارها', value: `${fa(data.doneToday)} انجام`, sub: data.overdue ? `${fa(data.overdue)} عقب‌افتاده` : `${fa(data.dueToday)} باز برای امروز`, warn: data.overdue > 0, go: () => onOpen('tasks') },
    { id: 'habits', icon: Flame, label: 'عادت‌ها', value: data.scheduled ? `${fa(data.habitsDone)} از ${fa(data.scheduled)}` : '—', sub: data.scheduled ? 'برنامهٔ امروز' : 'برای امروز برنامه‌ای نیست', go: () => onOpen('habits') },
    { id: 'focus', icon: Timer, label: 'تمرکز', value: `${fa(data.focusMinutes)} دقیقه`, sub: `هدف ${fa(settings.dailyFocusGoalMinutes)}`, go: () => onOpen('focus') },
    { id: 'journal', icon: NotePencil, label: 'ژورنال', value: `${fa(data.momentsToday)} لحظه`, sub: 'امروز', go: onOpenJournal },
    { id: 'reminders', icon: BellRinging, label: 'یادآورها', value: `${fa(data.remindersLeft)} مانده`, sub: settings.notificationsEnabled ? 'تا پایان امروز' : 'خاموش', warn: !settings.notificationsEnabled, go: onOpenReminders },
    { id: 'goals', icon: Target, label: 'اهداف', value: data.activeGoals ? `${fa(data.activeGoals)} فعال` : '—', sub: data.goalProgress === null ? 'هدفی تعریف نشده' : `میانگین ${faPercent(data.goalProgress)}٪`, go: onOpenGoals },
    { id: 'achievements', icon: Trophy, label: 'دستاوردها', value: `${fa(data.completedGoals)} هدف`, sub: data.bestStreak ? `بهترین زنجیره ${fa(data.bestStreak)} روز` : 'هنوز زنجیره‌ای نیست', go: () => onOpen('analytics') },
  ];

  return (
    <HomeBlock icon={Grid2x2} className="hs-overview" eyebrow="نمای کلی" title="همهٔ بخش‌ها در یک نگاه">
      <ul className="hs-tiles" data-dense={dense ? 'true' : undefined}>
        {tiles.map((tile) => (
          <li key={tile.id}>
            <button type="button" className="hs-tile" data-tone={TILE_TONE[tile.id] ?? 'calm'} data-warn={tile.warn ? 'true' : undefined} onClick={tile.go}>
              <tile.icon size={18} weight="duotone" aria-hidden="true" className="hs-tile__icon" />
              <span className="hs-tile__label">{tile.label}</span>
              <span className="hs-tile__value">{tile.value}</span>
              <span className="hs-tile__sub">{tile.sub}</span>
            </button>
          </li>
        ))}
      </ul>
    </HomeBlock>
  );
}

/** The tiles of the three orbit domains wear their orbit's hue (as everywhere on Home). */
const TILE_TONE: Record<string, BlockTone> = { tasks: 'tasks', habits: 'habits', focus: 'focus' };

/* ---------------------------------------------------------------------------
   System status: only what this device can measure. Unknown stays unknown.
   --------------------------------------------------------------------------- */

interface StatusProps {
  settings: UserSettings;
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  reminders: KairosReminder[];
  /** Progressive reveal: closed on the compact and cinematic boards, open on the detailed one. */
  defaultOpen: boolean;
  onOpen: (tab: NavTab) => void;
  /** Reminder issues open Settings → «روی گوشی» at the reminder cards. */
  onOpenReminders: () => void;
}

function bytesText(bytes: number): string {
  const { value, unit } = formatBytes(bytes);
  return `${fa(value)} ${unit}`;
}

const MODE_TEXT: Record<string, string> = { pomodoro: 'پومودورو', free: 'آزاد', interval: 'بازه‌ای', countdown: 'شمارش معکوس' };

const PERMISSION_TEXT: Record<NotificationPermissionState, string> = {
  granted: 'اجازه دارد',
  denied: 'مسدود در دستگاه',
  prompt: 'هنوز پرسیده نشده',
  unsupported: 'در این محیط نیست',
};

export function SystemStatusPanel({ settings, tasks, habits, habitLogs, reminders, defaultOpen, onOpen, onOpenReminders }: StatusProps) {
  const [status, setStatus] = useState<SystemStatus | null>(null);
  const [tick, setTick] = useState(0);
  const sync = useSyncExternalStore(subscribeReminderSync, readReminderSyncStatus, readReminderSyncStatus);
  const planned = useMemo(
    () => planReminders({ tasks, habits, habitLogs, reminders, settings, horizonDays: 7 }).length,
    [tasks, habits, habitLogs, reminders, settings]
  );

  useEffect(() => {
    let alive = true;
    void (async () => {
      const permission = await getNotificationPermission();
      const next = await readSystemStatus(settings, { permission, plannedReminders: planned });
      if (alive) setStatus(next);
    })();
    return () => { alive = false; };
  }, [settings, planned, tick, sync]);

  useEffect(() => {
    const refresh = () => setTick((value) => value + 1);
    window.addEventListener('online', refresh);
    window.addEventListener('offline', refresh);
    return () => {
      window.removeEventListener('online', refresh);
      window.removeEventListener('offline', refresh);
    };
  }, []);

  const issues = status?.issues ?? [];
  const summary = !status ? 'در حال خواندن…' : issues.length === 0 ? 'همه چیز سالم است' : `${fa(issues.length)} مورد نیاز به توجه`;
  const storage = status?.storage;
  const usage = storage?.usage != null && storage.quota ? storage.usage / storage.quota : null;

  return (
    <details className="hs-status hc-block" data-tone={issues.length > 0 ? 'alert' : 'calm'} open={defaultOpen} data-issues={issues.length > 0 ? 'true' : undefined}>
      <summary className="hs-status__summary">
        <span className="hc-glyph hc-glyph--sm" aria-hidden="true"><Pulse size={18} weight="duotone" /></span>
        <span className="hs-status__title">وضعیت سیستم</span>
        <span className="hs-status__state" role="status">{summary}</span>
      </summary>
      {status && (
        <div className="hs-status__body">
          {issues.length > 0 && (
            <ul className="hs-issues">
              {issues.map((issue) => (
                <li key={issue.id} data-severity={issue.severity}>
                  <span>{issue.label}</span>
                  <button type="button" className="hs-link" onClick={() => (issue.action === 'reminders' ? onOpenReminders() : onOpen(issue.action))}>رسیدگی</button>
                </li>
              ))}
            </ul>
          )}
          <dl className="hs-facts">
            <div>
              <dt><Database size={16} aria-hidden="true" /> پایگاه دادهٔ محلی</dt>
              <dd>{status.database.ok ? `سالم، نسخهٔ ${fa(status.database.version)}، ${fa(status.database.records)} رکورد` : 'باز نشد'}</dd>
            </div>
            <div>
              <dt><HardDrives size={16} aria-hidden="true" /> فضای ذخیره</dt>
              <dd>
                {storage ? (
                  <>
                    {storage.usage != null ? bytesText(storage.usage) : '—'}
                    {storage.quota != null ? ` از ${bytesText(storage.quota)}` : ''}
                    {usage !== null ? ` (${faPercent(usage)}٪)` : ''}
                    {storage.persisted === true ? '، ماندگار' : storage.persisted === false ? '، قابل پاک‌شدن توسط سیستم' : ''}
                  </>
                ) : 'گزارش نمی‌شود'}
                {storage?.persisted === false && storage.canPersist && (
                  <button type="button" className="hs-link" onClick={() => void requestPersistentStorage().then(() => setTick((value) => value + 1))}>درخواست ماندگاری</button>
                )}
              </dd>
            </div>
            <div>
              <dt><CloudCheck size={16} aria-hidden="true" /> پشتیبان</dt>
              <dd>
                {status.backup.state === 'never' ? 'هرگز' : status.backup.ageDays === 0 ? 'امروز' : `${fa(status.backup.ageDays ?? 0)} روز پیش`}
                <button type="button" className="hs-link" onClick={() => onOpen('settings')}>پشتیبان‌گیری</button>
              </dd>
            </div>
            <div>
              <dt><BellRinging size={16} aria-hidden="true" /> اعلان‌ها</dt>
              <dd>
                {PERMISSION_TEXT[status.notifications.permission]}، یادآورها {status.notifications.enabled ? 'روشن' : 'خاموش'}، {fa(status.plannedReminders)} یادآور در هفت روز
                {Capacitor.isNativePlatform() && sync.at && <>، همگام‌سازی {sync.ok ? 'موفق' : 'ناموفق'}</>}
              </dd>
            </div>
            <div>
              <dt><Timer size={16} aria-hidden="true" /> کار پس‌زمینه</dt>
              <dd>{status.focusRun.active ? `جلسهٔ تمرکز باز است (${MODE_TEXT[status.focusRun.mode ?? ''] ?? 'تمرکز'})` : 'جلسهٔ تمرکزی باز نیست'}</dd>
            </div>
            <div>
              <dt>{status.offline.online ? <WifiHigh size={16} aria-hidden="true" /> : <WifiSlash size={16} aria-hidden="true" />} آفلاین</dt>
              <dd>
                {status.offline.online ? 'برخط' : 'بدون اینترنت؛ همه چیز محلی کار می‌کند'}
                {status.offline.serviceWorker === true ? '، نسخهٔ آفلاین آماده' : status.offline.serviceWorker === false ? '، نسخهٔ آفلاین هنوز فعال نشده' : ''}
              </dd>
            </div>
          </dl>
          <p className="hs-fine">همگام‌سازی ابری وجود ندارد: داده‌ها فقط روی همین دستگاه‌اند. همهٔ اعداد بالا از خود دستگاه خوانده شده‌اند.</p>
        </div>
      )}
    </details>
  );
}
