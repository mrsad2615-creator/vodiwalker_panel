import { useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import {
  Bell,
  Brain,
  Database,
  Download,
  Info,
  Palette,
  Search,
  Settings as SettingsIcon,
  ShieldCheck,
  Smartphone,
  TableIcon,
  Trash2,
  Upload,
  User,
  Volume2,
} from '@/components/ui/icons';
import {
  clearAllUserData,
  db,
  exportBackup,
  importBackup,
  inspectBackup,
  updateSettings,
  type BackupImportResult,
} from '@/lib/db';
import { SampleDataControl } from '@/components/settings/SampleDataControl';
import { StorageHealthPanel } from '@/components/settings/StorageHealthPanel';
import { SettingsScene } from '@/components/scenes/SettingsScene';
import { BACKGROUND_PRESETS, hexToOklch, normalizeHex } from '@/lib/theme';
import { SETTINGS_GROUP_LABELS, searchSettings } from './settingsIndex';
import {
  fireInstantNotification,
  getNotificationPermission,
  requestNotificationPermission,
  syncTaskRemindersNative,
  type NotificationPermissionState,
} from '@/lib/notifications';
import { isNativeAndroid, triggerHaptic } from '@/lib/native';
import { useApp } from '@/context/AppContext';
import { useMotionLevel } from '@/lib/useAppearance';
import { Numeric } from '@/components/ui/Numeric';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { SmartLens } from '@/components/intel/SmartLens';
import { sectionEyebrow } from '@/lib/sections';
import { NumericInput } from '@/components/ui/NumericInput';
import { KairosLogoMark } from '@/components/ui/KairosMark';
import { SafeAreaDiagnostics } from '@/components/ui/SafeAreaDiagnostics';
import { AppearanceStudio } from '@/components/settings/AppearanceStudio';
import { useFocusSessions, useHabitLogs, useHabits, useTasks } from '@/lib/queries';
import { exportBackupFile, readBackupFile, saveTextFile } from '@/lib/backup';
import { tasksToCsv, habitLogsToCsv, focusSessionsToCsv } from '@/lib/csv';
import { APP_VERSION, BUILD_NUMBER, BUILD_SHA } from '@/lib/buildInfo';
import { hasProgress } from '@/lib/chrono/persistence';
import { syncWidgetSnapshot } from '@/components/settings/WidgetSync';
import { buildWidgetSnapshot } from '@/lib/widgetSnapshot';
import { getTodayKey } from '@/lib/date';
import type { KairosBackupPayload } from '@/types/domain';

/** The rooms of the settings studio, in reading order; the hero strip jumps between them. */
const SETTINGS_GROUPS = [
  { id: 'settings-profile', label: 'پروفایل', icon: User },
  { id: 'settings-appearance', label: 'ظاهر', icon: Palette },
  { id: 'settings-alerts', label: 'اعلان‌ها', icon: Bell },
  { id: 'settings-data', label: 'داده و پشتیبان', icon: Database },
  { id: 'settings-widgets', label: 'ویجت', icon: Smartphone },
  { id: 'settings-about', label: 'درباره', icon: Info },
] as const;

function jumpToGroup(id: string, flash = false) {
  const target = document.getElementById(id);
  if (!target) return;
  const calm = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  target.scrollIntoView?.({ block: 'start', behavior: calm ? 'auto' : 'smooth' });
  target.focus({ preventScroll: true });
  if (flash) {
    // Re-trigger the arrival glow even when the same group is chosen twice.
    delete target.dataset.flash;
    void target.offsetWidth;
    target.dataset.flash = 'true';
    window.setTimeout(() => { delete target.dataset.flash; }, 1600);
  }
}

export function SettingsPage() {
  const { settings, pushToast, focus, setFocusLinkedTask } = useApp();
  // The dial shows the level actually running (battery-governed in auto mode).
  const effectiveMotion = useMotionLevel();
  // The CSV export reads the same live rows the rest of the app draws from.
  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const focusSessions = useFocusSessions();
  const [displayName, setDisplayName] = useState(settings.displayName);
  const [settingsQuery, setSettingsQuery] = useState('');
  const [dailyFocusGoal, setDailyFocusGoal] = useState(settings.dailyFocusGoalMinutes);
  const [dailyTaskGoal, setDailyTaskGoal] = useState(settings.dailyTaskGoal);
  const [permState, setPermState] = useState<NotificationPermissionState>('prompt');
  const [confirmWipe, setConfirmWipe] = useState(false);
  const [wiping, setWiping] = useState(false);
  const [widgetSyncError, setWidgetSyncError] = useState(false);
  const [nativeCleanupError, setNativeCleanupError] = useState(false);
  const [pendingBackup, setPendingBackup] = useState<KairosBackupPayload | null>(null);
  const [backupEstimate, setBackupEstimate] = useState<BackupImportResult | null>(null);
  const [restorePreferences, setRestorePreferences] = useState(false);
  const [importing, setImporting] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [encryptExport, setEncryptExport] = useState(false);
  const [exportPassword, setExportPassword] = useState('');
  const [exportConfirmation, setExportConfirmation] = useState('');
  const privateImageCount = useLiveQuery(() => db.companionMedia.count(), [], 0) ?? 0;
  const [encryptedFile, setEncryptedFile] = useState<File | null>(null);
  const [importPassword, setImportPassword] = useState('');
  const fileInputRef = useRef<HTMLInputElement>(null);
  const backupReadVersion = useRef(0);

  useEffect(() => {
    const fail = () => setWidgetSyncError(true);
    window.addEventListener('kairos-widget-sync-error', fail);
    return () => window.removeEventListener('kairos-widget-sync-error', fail);
  }, []);

  useEffect(() => {
    setDisplayName(settings.displayName);
  }, [settings.displayName]);

  useEffect(() => {
    setDailyFocusGoal(settings.dailyFocusGoalMinutes);
  }, [settings.dailyFocusGoalMinutes]);

  useEffect(() => {
    setDailyTaskGoal(settings.dailyTaskGoal);
  }, [settings.dailyTaskGoal]);

  useEffect(() => {
    void getNotificationPermission().then(setPermState);
  }, []);

  const dbCounts = useLiveQuery(async () => {
    const [tasks, habits, logs, sessions, goals] = await Promise.all([
      db.tasks.count(),
      db.habits.count(),
      db.habitLogs.count(),
      db.focusSessions.count(),
      db.goals.count(),
    ]);
    return { tasks, habits, logs, sessions, goals };
  }, []) ?? { tasks: 0, habits: 0, logs: 0, sessions: 0, goals: 0 };

  const handleSaveProfile = async () => {
    await updateSettings({
      displayName: displayName.trim() || 'کاربر کایروس',
      dailyFocusGoalMinutes: Math.max(15, Math.min(720, Number(dailyFocusGoal) || 120)),
      dailyTaskGoal: Math.max(1, Math.min(50, Number(dailyTaskGoal) || 6)),
    });
    void triggerHaptic('success', settings.hapticsEnabled);
    pushToast({ title: 'تنظیمات پروفایل ذخیره شد', tone: 'success' });
  };

  const handleRequestNotifications = async () => {
    const next = await requestNotificationPermission();
    setPermState(next);
    if (next === 'granted') {
      await updateSettings({ notificationsEnabled: true });
      pushToast({ title: 'مجوز اعلان‌ها فعال شد', tone: 'success' });
    } else {
      pushToast({
        title: 'مجوز اعلان سیستم تایید نشد',
        description: 'یادآوری‌های درون‌برنامه‌ای همچنان فعال خواهند بود.',
        tone: 'warning',
      });
    }
  };

  const handleTestNotification = async () => {
    const deliveredSystem = await fireInstantNotification(
      'اعلان آزمایشی کایروس • KAIROS',
      'سیستم یادآوری و اعلان‌های شما با موفقیت فعال است.',
      { soundEnabled: settings.soundEnabled }
    );
    pushToast({
      title: 'اعلان آزمایشی ارسال شد',
      description: deliveredSystem
        ? 'اعلان سیستمی و پیام درون‌برنامه‌ای هر دو با موفقیت اجرا شدند.'
        : 'پیام درون‌برنامه‌ای و صدای زنگ اجرا شد (برای اعلان سیستمی مجوز مرورگر/اندروید را فعال کنید).',
      tone: 'reminder',
    });
  };

  const handleExport = async () => {
    if (exporting) return;
    if (encryptExport && (exportPassword.length < 12 || exportPassword !== exportConfirmation)) {
      pushToast({ title: 'گذرواژه را بررسی کنید', description: 'حداقل ۱۲ نویسه و تکرار یکسان لازم است.', tone: 'warning' });
      return;
    }
    setExporting(true);
    let result: Awaited<ReturnType<typeof exportBackupFile>>;
    try {
      const data = await exportBackup();
      if (data.companionImages?.length && !encryptExport) {
        setEncryptExport(true);
        pushToast({ title: 'گالری خصوصی نیازمند پشتیبان رمزگذاری‌شده است', description: 'برای حفاظت از عکس‌ها، گذرواژه‌ای دست‌کم ۱۲ نویسه‌ای تعیین کن و دوباره خروجی بگیر.', tone: 'warning' });
        return;
      }
      result = await exportBackupFile(data, encryptExport ? exportPassword : undefined);
    } catch {
      pushToast({ title: 'ساخت پشتیبان انجام نشد', description: 'خواندن داده‌ها یا رمزگذاری کامل نشد؛ دوباره تلاش کنید.', tone: 'warning' });
      return;
    } finally {
      setExporting(false);
    }
    if (!result.ok) {
      pushToast({
        title: 'ذخیرهٔ پشتیبان انجام نشد',
        description: 'دسترسی به فایل‌ها ممکن نبود؛ دوباره تلاش کنید.',
        tone: 'warning',
      });
      return;
    }
    setExportPassword('');
    setExportConfirmation('');
    pushToast({
      title: result.via === 'share' ? 'پشتیبان آمادهٔ اشتراک‌گذاری است' : 'درخواست دانلود پشتیبان ارسال شد',
      description:
        result.via === 'share'
          ? 'فایل JSON ساخته شد؛ از پنجرهٔ باز‌شده در مقصد دلخواه ذخیره‌اش کنید.'
          : 'محل ذخیره و کامل‌شدن دانلود را در مرورگر بررسی کنید.',
      tone: 'success',
    });
  };

  /**
   * CSV export: the honest counterpart to the JSON backup. A backup is for coming
   * back; the CSV is for the spreadsheet where the user actually thinks about
   * their week. Three files, named by content, so they never overwrite each other.
   */
  const handleCsvExport = async () => {
    const stamp = new Date().toISOString().slice(0, 10);
    const files: [string, string][] = [
      [`kairos-tasks-${stamp}.csv`, tasksToCsv(tasks)],
      [`kairos-habits-${stamp}.csv`, habitLogsToCsv(habits, habitLogs)],
      [`kairos-focus-${stamp}.csv`, focusSessionsToCsv(focusSessions)],
    ];

    let saved = 0;
    for (const [name, csv] of files) {
      const result = await saveTextFile(name, csv, 'text/csv;charset=utf-8', 'خروجی CSV کایروس');
      if (result.ok) saved++;
    }

    pushToast(
      saved === files.length
        ? {
            title: 'خروجی CSV آماده است',
            description: 'سه فایل: وظایف، عادت‌ها و جلسه‌های تمرکز — هر ردیف یک رکورد.',
            tone: 'success',
          }
        : {
            title: 'خروجی ناقص ماند',
            description: `${saved} فایل از ${files.length} ذخیره شد؛ دوباره تلاش کنید.`,
            tone: 'warning',
          }
    );
  };

  const handleImportFile = async (file: File, password?: string) => {
    const version = ++backupReadVersion.current;
    setPendingBackup(null);
    setBackupEstimate(null);
    setRestorePreferences(false);
    if (password === undefined) {
      setEncryptedFile(null);
      setImportPassword('');
    }
    try {
      const backup = await readBackupFile(file, password);
      const estimate = await inspectBackup(backup);
      if (version !== backupReadVersion.current) return;
      setEncryptedFile(null);
      setImportPassword('');
      setBackupEstimate(estimate);
      setPendingBackup(backup);
    } catch (error) {
      if (version !== backupReadVersion.current) return;
      if (error instanceof Error && error.message === 'backup-password-required') {
        setEncryptedFile(file);
        return;
      }
      pushToast({
        title: 'فایل قابل بررسی نیست',
        description: password !== undefined ? 'گذرواژه، سلامت یا نسخهٔ فایل را بررسی کنید؛ هیچ داده‌ای تغییر نکرد.' : 'ساختار یا نسخهٔ فایل یا دسترسی به پایگاه داده را بررسی کنید؛ هیچ داده‌ای تغییر نکرد.',
        tone: 'warning',
      });
    }
  };

  const confirmImport = async () => {
    if (!pendingBackup || importing) return;
    if (restorePreferences && hasProgress(focus)) {
      pushToast({ title: 'ابتدا جلسهٔ تمرکز را پایان دهید', tone: 'warning' });
      return;
    }
    setImporting(true);
    try {
      const result = await importBackup(pendingBackup, { restorePreferences });
      setPendingBackup(null);
      pushToast({
        title: 'بازیابی ادغامی انجام شد',
        description: `${result.added} رکورد اضافه شد؛ ${result.skipped} رکورد موجود دست‌نخورده ماند. ${restorePreferences ? 'ترجیحات انتخاب‌شده بازیابی شدند.' : 'تنظیمات شخصی جایگزین نشد.'}`,
        tone: 'success',
      });
    } catch {
      pushToast({ title: 'بازیابی انجام نشد', description: 'فایل، تنظیمات یا جلسهٔ تمرکز را بررسی کنید؛ تراکنش تغییرات را بازگرداند.', tone: 'warning' });
    } finally {
      setImporting(false);
    }
  };

  const totalRecords = dbCounts.tasks + dbCounts.habits + dbCounts.logs + dbCounts.sessions + dbCounts.goals;
  const initial = (displayName.trim() || settings.displayName || 'K').charAt(0);
  const accentHex = normalizeHex(settings.accentColor ?? '');
  const accentHue = accentHex ? hexToOklch(accentHex).h : 262;
  const backgroundIndex = Math.max(0, BACKGROUND_PRESETS.findIndex((preset) => preset.id === settings.backgroundId));
  const settingsResults = searchSettings(settingsQuery);
  const openResult = (group: string) => {
    setSettingsQuery('');
    jumpToGroup(group, true);
  };
  const onSearchKey = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter' && !event.nativeEvent.isComposing && settingsResults[0]) {
      event.preventDefault();
      openResult(settingsResults[0].group);
    } else if (event.key === 'Escape') {
      setSettingsQuery('');
    }
  };

  return (
    <div className="space-y-4">
      <FlagshipHero
        section="settings"
        icon={SettingsIcon}
        eyebrow={sectionEyebrow('settings')}
        title="تنظیمات"
        meta={<span>شخصی‌سازی، یادآوری‌ها و مدیریت دادهٔ آفلاین دستگاه</span>}
        badge="آفلاین و خصوصی"
        stats={[
          { label: 'رکورد محلی', value: <Numeric value={totalRecords} />, tone: 'accent' },
          { label: 'هدف تمرکز', value: <><Numeric value={settings.dailyFocusGoalMinutes} /><span className="flagship-unit">دقیقه</span></> },
          { label: 'هدف وظایف', value: <Numeric value={settings.dailyTaskGoal} /> },
          { label: 'نسخه', value: <Numeric value={APP_VERSION} /> },
        ]}
        scene={<SettingsScene hue={accentHue} motion={effectiveMotion} backgroundIndex={backgroundIndex} />}
      >
        <div className="settings-search">
          <label className="sr-only" htmlFor="settings-search-input">جست‌وجوی تنظیمات</label>
          <Search size={18} className="settings-search__icon" aria-hidden="true" />
          <input
            id="settings-search-input"
            type="search"
            className="luxury-input w-full"
            value={settingsQuery}
            onChange={(event) => setSettingsQuery(event.target.value)}
            onKeyDown={onSearchKey}
            placeholder="جست‌وجو: رنگ، پشتیبان، اعلان…"
            autoComplete="off"
            enterKeyHint="go"
          />
        </div>
        {settingsQuery.trim() && (settingsResults.length ? (
          <ul className="settings-search__results" aria-label="نتیجه‌های جست‌وجوی تنظیمات">
            {settingsResults.map((entry) => (
              <li key={entry.id}>
                <button type="button" onClick={() => openResult(entry.group)}>
                  <span className="settings-search__label">{entry.label}</span>
                  <span className="settings-search__group">{SETTINGS_GROUP_LABELS[entry.group]}</span>
                </button>
              </li>
            ))}
          </ul>
        ) : <p className="settings-search__empty">تنظیمی با این نام پیدا نشد.</p>)}
        <nav className="flagship-chip-row" aria-label="بخش‌های تنظیمات">
          {SETTINGS_GROUPS.map(({ id, label, icon: Icon }) => (
            <button key={id} type="button" className="flagship-chip" onClick={() => jumpToGroup(id)}>
              <Icon size={15} weight="duotone" aria-hidden="true" />{label}
            </button>
          ))}
        </nav>
      </FlagshipHero>

      <SmartLens section="settings" />

      {/* PROFILE & DAILY GOALS */}
      <section id="settings-profile" tabIndex={-1} aria-labelledby="settings-profile-title" className="flagship-panel settings-group">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><User size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 id="settings-profile-title" className="flagship-panel__title">پروفایل و اهداف روزانه</h2>
            <p className="flagship-panel__meta">نامی که در خانه می‌بینی و معیار یک روز خوب</p>
          </div>
        </div>

        <div className="settings-profile">
          <span className="settings-avatar" aria-hidden="true">{initial}</span>
          <div className="settings-profile__field">
            <label htmlFor="settings-display-name" className="flagship-label mb-1.5 block">نام نمایشی در داشبورد</label>
            <input
              id="settings-display-name"
              type="text"
              dir="auto"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="luxury-input text-sm"
            />
          </div>
        </div>

        <div className="grid grid-cols-2 gap-2.5">
          <div>
            <p className="flagship-label mb-1.5 block">هدف تمرکز روزانه (دقیقه)</p>
            <NumericInput
              ariaLabel="هدف تمرکز روزانه (دقیقه)"
              min={15}
              max={720}
              fallback={120}
              value={dailyFocusGoal}
              onChange={setDailyFocusGoal}
              className="luxury-input num-geo text-center text-sm"
            />
          </div>
          <div>
            <p className="flagship-label mb-1.5 block">هدف وظایف روزانه</p>
            <NumericInput
              ariaLabel="هدف وظایف روزانه"
              min={1}
              max={50}
              fallback={6}
              value={dailyTaskGoal}
              onChange={setDailyTaskGoal}
              className="luxury-input num-geo text-center text-sm"
            />
          </div>
        </div>

        <button
          type="button"
          onClick={handleSaveProfile}
          className="btn-royal flagship-btn flagship-btn--block"
        >
          ذخیره تنظیمات پروفایل
        </button>
      </section>

      {/* APPEARANCE — accent, environment, motion */}
      <section id="settings-appearance" tabIndex={-1} aria-label="ظاهر" className="flagship-panel settings-group">
        <AppearanceStudio />
      </section>

      {/* NOTIFICATIONS & HAPTICS */}
      <section id="settings-alerts" tabIndex={-1} aria-labelledby="settings-alerts-title" className="flagship-panel settings-group">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><Bell size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 id="settings-alerts-title" className="flagship-panel__title">اعلان‌ها و یادآوری‌ها</h2>
            <p className="flagship-panel__meta">یادآوری، صدا و لرزش؛ همه روی همین دستگاه</p>
          </div>
          <div className="flagship-panel__action">
            <span className="settings-perm" data-state={permState}>
              {permState === 'granted'
                ? 'مجوز فعال'
                : permState === 'denied'
                ? 'مسدود در سیستم'
                : 'نیاز به تایید'}
            </span>
          </div>
        </div>

        <div className="settings-rows">
          <div className="settings-row">
            <span className="settings-row__icon" aria-hidden="true"><Bell size={17} weight="duotone" /></span>
            <span className="settings-row__copy">
              <span className="settings-row__title">یادآوری وظایف و پایان تمرکز</span>
              <span className="settings-row__hint">اعلان برای یادآوری کارها و پایان جلسهٔ تمرکز</span>
            </span>
            <button
                type="button"
                role="switch"
                aria-label="یادآوری وظایف و پایان تمرکز"
                aria-checked={settings.notificationsEnabled}
                onClick={() => updateSettings({ notificationsEnabled: !settings.notificationsEnabled })}
                className={`touch-switch settings-switch relative h-11 w-11 shrink-0 rounded-full transition-colors ${
                  settings.notificationsEnabled ? 'bg-[var(--accent)]' : 'bg-[var(--surface-3)]'
                }`}
              >
                <span
                  className={`absolute top-0.5 h-5 w-5 rounded-full bg-[var(--text)] transition-all ${
                    settings.notificationsEnabled ? 'left-0.5' : 'left-[22px]'
                  }`}
                />
              </button>
          </div>

          <div className="settings-row">
            <span className="settings-row__icon" aria-hidden="true"><Volume2 size={17} weight="duotone" /></span>
            <span className="settings-row__copy">
              <span className="settings-row__title">صدای زنگ آرام تمرکز</span>
              <span className="settings-row__hint">زنگ ملایم هنگام پایان تمرکز و اعلان‌ها</span>
            </span>
            <button
                type="button"
                role="switch"
                aria-label="صدای زنگ آرام تمرکز"
                aria-checked={settings.soundEnabled}
                onClick={() => updateSettings({ soundEnabled: !settings.soundEnabled })}
                className={`touch-switch settings-switch relative h-11 w-11 shrink-0 rounded-full transition-colors ${
                  settings.soundEnabled ? 'bg-[var(--accent)]' : 'bg-[var(--surface-3)]'
                }`}
              >
                <span
                  className={`absolute top-0.5 h-5 w-5 rounded-full bg-[var(--text)] transition-all ${
                    settings.soundEnabled ? 'left-0.5' : 'left-[22px]'
                  }`}
                />
              </button>
          </div>

          <div className="settings-row">
            <span className="settings-row__icon" aria-hidden="true"><Smartphone size={17} weight="duotone" /></span>
            <span className="settings-row__copy">
              <span className="settings-row__title">بازخورد لمسی (Haptics)</span>
              <span className="settings-row__hint">لرزش کوتاه برای تأیید کارها، در گوشی‌هایی که پشتیبانی می‌کنند</span>
            </span>
            <button
                type="button"
                role="switch"
                aria-label="بازخورد لمسی"
                aria-checked={settings.hapticsEnabled}
                onClick={() => updateSettings({ hapticsEnabled: !settings.hapticsEnabled })}
                className={`touch-switch settings-switch relative h-11 w-11 shrink-0 rounded-full transition-colors ${
                  settings.hapticsEnabled ? 'bg-[var(--accent)]' : 'bg-[var(--surface-3)]'
                }`}
              >
                <span
                  className={`absolute top-0.5 h-5 w-5 rounded-full bg-[var(--text)] transition-all ${
                    settings.hapticsEnabled ? 'left-0.5' : 'left-[22px]'
                  }`}
                />
              </button>
          </div>
        </div>

        <div className="grid grid-cols-2 gap-2">
          {permState !== 'granted' && (
            <button
              type="button"
              onClick={handleRequestNotifications}
              className="btn-ghost-luxury flagship-btn text-[var(--accent-fg)]"
            >
              درخواست مجوز سیستم
            </button>
          )}
          <button
            type="button"
            onClick={handleTestNotification}
            className={`btn-ghost-luxury flagship-btn text-[var(--text)] ${
              permState === 'granted' ? 'col-span-2' : ''
            }`}
          >
            ارسال اعلان آزمایشی
          </button>
        </div>
      </section>

      {/* LOCAL DATA & PRIVACY */}
      <section id="settings-data" tabIndex={-1} aria-labelledby="settings-data-title" className="flagship-panel flagship-panel--accent settings-group">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><Database size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 id="settings-data-title" className="flagship-panel__title">ذخیره‌سازی آفلاین و پشتیبان‌گیری</h2>
            <p className="flagship-panel__meta">همه‌چیز روی دستگاه است؛ نسخهٔ امن را خودت نگه دار</p>
          </div>
        </div>

        <div className="settings-ledger">
          <div>
            <Numeric value={dbCounts.tasks} variant="display" className="justify-center text-lg font-bold text-[var(--text)]" />
            <span>وظیفه</span>
          </div>
          <div>
            <Numeric value={dbCounts.habits} variant="display" className="justify-center text-lg font-bold" />
            <span>عادت</span>
          </div>
          <div>
            <Numeric value={dbCounts.logs} variant="display" className="justify-center text-lg font-bold text-[var(--text)]" />
            <span>ثبت عادت</span>
          </div>
          <div>
            <Numeric value={dbCounts.sessions} variant="display" className="justify-center text-lg font-bold" />
            <span>تمرکز</span>
          </div>
          <div>
            <Numeric value={dbCounts.goals} variant="display" className="justify-center text-lg font-bold text-[var(--text)]" />
            <span>هدف</span>
          </div>
        </div>

        <StorageHealthPanel />

        <details className="settings-note">
          <summary className="flex min-h-11 cursor-pointer items-center font-semibold text-[var(--text-2)]">چه چیزهایی در پشتیبان ذخیره می‌شود؟</summary>
          <p className="text-xs leading-6 text-[var(--text-2)]">پشتیبان وظایف، عادت‌ها، تمرکز، هدف‌ها، ژورنال، پروژه‌ها، گفت‌وگوهای ذخیره‌شدهٔ دستیار و بخشی از تنظیمات را ذخیره می‌کند. عکس‌های گالری خصوصی نیز فقط در فایل رمزگذاری‌شده با گذرواژه وارد می‌شوند. بازیابی ادغامی است و ترجیحات فقط با انتخاب شما جایگزین می‌شوند؛ نشست فعال و تاریخچهٔ تغییرات در فایل نیستند. بدون انتخاب رمزگذاری، فایل شامل اطلاعات شخصی آشکار است. نسخه‌های قدیمی برنامه ممکن است این فایل را نخوانند.</p>
        </details>
        <label className="settings-option">
          <input className="h-6 w-6 shrink-0 accent-[var(--accent)]" type="checkbox" checked={encryptExport || privateImageCount > 0} disabled={privateImageCount > 0} onChange={(event) => { setEncryptExport(event.target.checked); setExportPassword(''); setExportConfirmation(''); }} />
          <span>رمزگذاری فایل پشتیبان با گذرواژه{privateImageCount > 0 ? ` · اجباری برای ${privateImageCount} عکس خصوصی` : ''}</span>
        </label>
        {encryptExport && <div className="space-y-2 text-xs">
          <p className="leading-6 text-[var(--text-2)]">گذرواژه را در جای امن نگه دارید؛ در صورت فراموشی هیچ راه بازیابی فایل وجود ندارد. رمزگذاری شامل فایل‌های CSV نیست.</p>
          <label className="block">گذرواژهٔ پشتیبان (حداقل ۱۲ نویسه)<input type="password" autoComplete="new-password" maxLength={1024} value={exportPassword} onChange={(event) => setExportPassword(event.target.value)} className="luxury-input mt-1 w-full" /></label>
          <label className="block">تکرار گذرواژه<input type="password" autoComplete="new-password" maxLength={1024} value={exportConfirmation} onChange={(event) => setExportConfirmation(event.target.value)} className="luxury-input mt-1 w-full" /></label>
        </div>}
        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={() => void handleExport()}
            disabled={exporting}
            className="btn-ghost-luxury flagship-btn text-[var(--text)] disabled:opacity-50"
          >
            <Download className="h-4 w-4 text-[var(--accent-fg)]" />
            <span>خروجی پشتیبان</span>
          </button>
          <button
            type="button"
            disabled={importing}
            onClick={() => fileInputRef.current?.click()}
            className="btn-ghost-luxury flagship-btn text-[var(--text)] disabled:opacity-50"
          >
            <Upload className="h-4 w-4 text-[var(--accent-fg)]" />
            <span>بازیابی پشتیبان</span>
          </button>
          <button
            type="button"
            onClick={() => void handleCsvExport()}
            className="btn-ghost-luxury flagship-btn col-span-2 text-[var(--text)]"
          >
            <TableIcon className="h-4 w-4 text-[var(--accent-fg)]" />
            <span>خروجی جدول (CSV) برای اکسل</span>
          </button>
          <p className="settings-note col-span-2">در CSV برای کاهش خطر فرمول، ابتدای بعضی متن‌ها علامت افزوده می‌شود. این روش در همهٔ برنامه‌های صفحه‌گسترده تضمین‌شده نیست؛ برای بازیابی داده از پشتیبان JSON استفاده کنید.</p>
          <input
            ref={fileInputRef}
            type="file"
            accept="application/json"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void handleImportFile(f);
              e.target.value = '';
            }}
          />
        </div>

        {encryptedFile && <div role="region" aria-label="گذرواژهٔ پشتیبان" className="space-y-2 rounded-xl border border-[var(--accent-fg)]/30 bg-[var(--surface-input)] p-3 text-xs">
          <label className="block">گذرواژهٔ فایل<input type="password" autoComplete="current-password" maxLength={1024} value={importPassword} onChange={(event) => setImportPassword(event.target.value)} className="luxury-input mt-1 w-full" /></label>
          <div className="flex gap-2">
            <button type="button" onClick={() => void handleImportFile(encryptedFile, importPassword)} className="btn-royal flagship-btn">بررسی فایل</button>
            <button type="button" onClick={() => { backupReadVersion.current++; setEncryptedFile(null); setImportPassword(''); }} className="btn-ghost-luxury flagship-btn">انصراف</button>
          </div>
        </div>}
        {pendingBackup && (
          <div role="region" aria-label="پیش‌نمایش بازیابی" className="space-y-2 rounded-xl border border-[var(--accent-fg)]/30 bg-[var(--surface-input)] p-3 text-xs leading-6 text-[var(--text)]">
            <p className="font-bold">پیش‌نمایش بازیابی ادغامی</p>
            <p>وظیفه: {pendingBackup.tasks.length} · عادت: {pendingBackup.habits.length} · ثبت عادت: {pendingBackup.habitLogs.length} · تمرکز: {pendingBackup.focusSessions.length} · هدف: {pendingBackup.goals.length}</p>
            <p>پروژه: {pendingBackup.projects?.length ?? 0} · مرحله: {pendingBackup.projectStages?.length ?? 0} · ژورنال: {pendingBackup.journal?.length ?? 0} · گفت‌وگو: {pendingBackup.assistantHistory?.length ?? 0}</p>
            {backupEstimate && <p>در بررسی فعلی: {backupEstimate.added} رکورد جدید و {backupEstimate.skipped} شناسهٔ موجود. در صورت تغییر داده‌ها پیش از تأیید، نتیجه ممکن است متفاوت باشد.</p>}
            <p className="text-[var(--text-2)]">فقط رکوردهای جدید اضافه می‌شوند؛ شناسه‌های موجود جایگزین نمی‌شوند. وضعیت دادهٔ نمونه ممکن است تغییر کند. فایل‌های قدیمی ممکن است همهٔ بخش‌ها را نداشته باشند. فایل بدون رمزگذاری تأیید صحت رمزنگاری‌شده ندارد؛ حتی رمزگذاری نیز هویت سازنده را ثابت نمی‌کند.</p>
            <label className="flex min-h-11 items-center gap-2 text-[var(--text)]">
              <input type="checkbox" checked={restorePreferences} disabled={importing} onChange={(event) => setRestorePreferences(event.target.checked)} />
              جایگزینی ترجیحات شخصی با تنظیمات فایل
            </label>
            <p className="text-[var(--text-2)]">در صورت انتخاب، ظاهر، هدف‌های روزانه، میان‌برها و تنظیمات معمول تمرکز جایگزین می‌شوند؛ کلید و مجوزها و تنظیمات حساس دستگاه منتقل نمی‌شوند. ابتدا جلسهٔ تمرکز را پایان دهید.</p>
            <div className="flex gap-2">
              <button type="button" disabled={importing} onClick={() => void confirmImport()} className="btn-royal flagship-btn disabled:opacity-50">{importing ? 'در حال بازیابی…' : 'تأیید و افزودن'}</button>
              <button type="button" disabled={importing} onClick={() => setPendingBackup(null)} className="btn-ghost-luxury flagship-btn">انصراف</button>
            </div>
          </div>
        )}

        <div className="space-y-2 border-t border-[var(--border)] pt-3">
          {nativeCleanupError && <p role="alert" className="text-xs leading-6 text-[var(--danger-fg)]">پاک‌سازی ویجت یا یادآوری سیستم تأیید نشد. ویجت‌ها و اعلان‌ها را دستی بررسی و در صورت نیاز حذف کنید.</p>}
          <SampleDataControl />

          {!confirmWipe ? (
            <button
              type="button"
              onClick={() => setConfirmWipe(true)}
              className="flex min-h-11 w-full items-center justify-center gap-1.5 rounded-xl border border-[var(--danger)]/25 bg-[var(--danger)]/10 py-2 text-xs font-medium text-[var(--danger-fg)] transition hover:bg-[var(--danger)]/20"
            >
              <Trash2 className="h-3.5 w-3.5" />
              <span>پاک‌سازی داده‌های ثبت‌شده</span>
            </button>
          ) : (
            <div className="space-y-3 rounded-xl border border-[var(--danger)]/35 bg-[var(--danger)]/12 p-3">
              <p className="text-xs leading-6 text-[var(--text)]">
                وظایف، عادت‌ها، پروژه‌ها، هدف‌ها، ژورنال، نشست‌ها، گفت‌وگوهای دستیار و سابقهٔ تغییر و بازگردانی از پایگاه محلی حذف می‌شوند. این کار قابل بازگردانی نیست.
              </p>
              <p className="text-xs leading-6 text-[var(--text-2)]">
                تنظیمات و بعضی داده‌های دستگاه حفظ می‌شوند؛ فایل‌های پشتیبان صادرشده و پشتیبان سیستم حذف نمی‌شوند. پاک‌شدن آنی ویجت‌ها و اعلان‌های سیستم تضمین نشده است. پیش از ادامه یک پشتیبان جداگانه بگیرید.
              </p>
              {hasProgress(focus) && <p role="alert" className="text-xs leading-6 text-[var(--danger-fg)]">ابتدا جلسهٔ تمرکز جاری یا مکث‌شده را ذخیره یا بازنشانی کنید.</p>}
              <div className="flex gap-2">
                <button
                  type="button"
                  disabled={wiping || hasProgress(focus)}
                  onClick={async () => {
                    if (wiping || hasProgress(focus)) return;
                    setWiping(true);
                    try {
                      await clearAllUserData();
                      setFocusLinkedTask(null);
                      setConfirmWipe(false);
                      const results = await Promise.allSettled([
                        syncTaskRemindersNative([], false),
                        syncWidgetSnapshot(buildWidgetSnapshot([], getTodayKey(), false, false)),
                      ]);
                      const failed = results.some((result) => result.status === 'rejected');
                      setNativeCleanupError(failed);
                      pushToast(failed
                        ? { title: 'داده‌های پایگاه پاک شدند؛ پاک‌سازی دستگاه ناقص است', description: 'ویجت یا یادآوری سیستم ممکن است دادهٔ قدیمی را نشان دهد؛ بررسی و حذف دستی لازم است.', tone: 'warning' }
                        : { title: 'رکوردها و تاریخچهٔ انتخاب‌شده پاک شدند', description: 'تنظیمات، فایل‌های پشتیبان و داده‌های سیستم ممکن است باقی بمانند.', tone: 'default' });
                    } catch (error) {
                      pushToast(error instanceof Error && error.message === 'focus-session-active'
                        ? { title: 'پاک‌سازی انجام نشد', description: 'یک جلسهٔ تمرکز ذخیره‌شده وجود دارد؛ ابتدا آن را ثبت یا بازنشانی کنید.', tone: 'warning' }
                        : { title: 'پاک‌سازی کامل نشد', description: 'دوباره تلاش کنید؛ پاک‌شدن اطلاعات تأیید نشده است.', tone: 'warning' });
                    } finally {
                      setWiping(false);
                    }
                  }}
                  className="min-h-12 rounded-lg bg-[var(--danger)] px-3 py-1 text-xs font-bold text-[var(--bg)] disabled:opacity-50"
                >
                  {wiping ? 'در حال پاک‌سازی…' : 'بله، پاک کن'}
                </button>
                <button
                  type="button"
                  disabled={wiping}
                  onClick={() => setConfirmWipe(false)}
                  className="min-h-12 rounded-lg bg-[var(--surface-2)] px-3 py-1 text-xs text-[var(--text-2)] disabled:opacity-50"
                >
                  انصراف
                </button>
              </div>
            </div>
          )}
        </div>
      </section>

      {/* HOME-SCREEN WIDGETS */}
      <section id="settings-widgets" tabIndex={-1} aria-labelledby="settings-widgets-title" className="flagship-panel settings-group">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><Smartphone size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 id="settings-widgets-title" className="flagship-panel__title">ویجت‌های صفحهٔ اصلی</h2>
            <p className="flagship-panel__meta">«وظایف امروز»، «نمودار سالانه» یا «تمرکز» را از فهرست ویجت‌های اندروید اضافه کن</p>
          </div>
        </div>
        <p className="settings-note">ویجت‌ها تصویر آخرین دادهٔ همگام‌شده‌اند؛ برای تغییر وظیفه روی ویجت بزن و در برنامه تیک بزن.</p>
        <label className="settings-option">
          <input className="h-6 w-6 shrink-0 accent-[var(--accent)]" type="checkbox" checked={settings.widgetShowTitles !== false} onChange={(event) => { void updateSettings({ widgetShowTitles: event.target.checked }).catch(() => pushToast({ title: 'ذخیرهٔ تنظیم ویجت انجام نشد', tone: 'warning' })); }} />
          نمایش عنوان وظایف روی صفحهٔ اصلی
        </label>
        <label className="settings-option flex-wrap justify-between">
          <span>فهرست ویجت وظایف</span>
          <select aria-label="فهرست ویجت وظایف" value={settings.widgetTaskFilter === 'open' ? 'open' : 'all'}
            onChange={(event) => { const widgetTaskFilter = event.target.value === 'open' ? 'open' : 'all'; void updateSettings({ widgetTaskFilter }).catch(() => pushToast({ title: 'ذخیرهٔ تنظیم ویجت انجام نشد', tone: 'warning' })); }}
            className="min-h-11 max-w-full rounded-lg border border-[var(--border)] bg-[var(--surface-1)] px-3 text-sm text-[var(--text)]">
            <option value="all">همهٔ کارهای امروز</option>
            <option value="open">فقط کارهای ناتمام</option>
          </select>
        </label>
        <p className="settings-note">این تنظیم برای همهٔ ویجت‌های وظایف اعمال می‌شود؛ شمارنده همچنان همهٔ کارهای امروز را حساب می‌کند. عنوان‌ها به‌طور پیش‌فرض نمایش داده می‌شوند و ممکن است دیگران آن‌ها را ببینند؛ با خاموش‌کردن، برنامه تلاش می‌کند تصویر ویجت را بدون عنوان تازه کند.</p>
        {widgetSyncError && <p role="alert" className="text-xs leading-6 text-[var(--danger)]">همگام‌سازی ویجت ناموفق بود. ممکن است تصویر قدیمی هنوز عنوان‌ها را نشان دهد؛ تا رفع مشکل، ویجت را از صفحهٔ اصلی بردار.</p>}
      </section>

      {/* LOCAL ASSISTANT */}
      <section id="settings-assistant" tabIndex={-1} aria-labelledby="settings-assistant-title" className="flagship-panel settings-group">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><Brain size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 id="settings-assistant-title" className="flagship-panel__title">دستیار محلی</h2>
            <p className="flagship-panel__meta">بدون مدل زبانی و بدون سرویس بیرونی</p>
          </div>
        </div>
        <p className="settings-note">
          دستیار از فرمان‌های مشخص و داده‌های روی دستگاه استفاده می‌کند؛ مدل زبانی و سرویس بیرونی ندارد.
          گفت‌وگوی آزاد و پاسخ به هر پرسش پشتیبانی نمی‌شود. تنظیمات اتصال قدیمی بدون تغییر در دستگاه باقی می‌مانند، اما دیگر استفاده نمی‌شوند.
        </p>
      </section>

      {/* PRIVACY & PLATFORM BADGE */}
      <section id="settings-about" tabIndex={-1} aria-label="درباره" className="flagship-panel settings-signature">
        <span className="settings-signature__mark"><KairosLogoMark size={34} /></span>
        <div className="min-w-0">
          <p className="font-brand text-xs font-bold text-[var(--text)]">KAIROS {APP_VERSION} • MRSAD</p>
          <p className="num-geo mt-0.5 text-xs text-[var(--text-3)]">
            build {BUILD_NUMBER} · {BUILD_SHA}
          </p>
          <p className="mt-0.5 flex items-center gap-1 text-xs text-[var(--text-2)]">
            <ShieldCheck className="h-3.5 w-3.5 text-[var(--accent-fg)]" />
            <span>
              100% آفلاین •{' '}
              {isNativeAndroid() ? 'اجرای بومی اندروید' : 'آماده نصب PWA و اندروید'}
            </span>
          </p>
        </div>
      </section>

      <SafeAreaDiagnostics />
    </div>
  );
}
