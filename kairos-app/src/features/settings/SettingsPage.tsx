// Room styles ship with this lazy chunk: other rooms never download them (Vite
// loads a chunk's CSS before running it, so the room never paints unstyled).
import '@/styles/settings-room.css';
import { useCallback, useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { flushSync } from 'react-dom';
import { useLiveQuery } from 'dexie-react-hooks';
import {
  Bell,
  Brain,
  CalendarCheck,
  Compass,
  Database,
  Info,
  LayoutDashboard,
  ListChecks,
  Palette,
  Radio,
  Search,
  Settings as SettingsIcon,
  Shield,
  ShieldCheck,
  Smartphone,
  Target,
  Timer,
  Trash2,
  type PhosphorIcon,
  User,
  Volume2,
} from '@/components/ui/icons';
import { clearAllUserData, db, updateSettings } from '@/lib/db';
import { SettingsScene } from '@/components/scenes/SettingsScene';
import { BACKGROUND_PRESETS, hexToOklch, normalizeHex } from '@/lib/theme';
import { SETTINGS_GROUP_LABELS, SETTINGS_SECTIONS, searchSettings, settingRowId, type SettingsEntry } from './settingsIndex';
import { pulseAttribute, revealInScroller } from './settingsScroll';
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
import { KairosLogoMark } from '@/components/ui/KairosMark';
import { SafeAreaDiagnostics } from '@/components/ui/SafeAreaDiagnostics';
import { AppearanceStudio } from '@/components/settings/AppearanceStudio';
import { BackupCenter, EMPTY_LEDGER, ledgerTotal, type LedgerCounts } from '@/components/settings/BackupCenter';
import { FocusDefaults } from '@/components/settings/FocusDefaults';
import { NavigationPrefs } from '@/components/settings/NavigationPrefs';
import { SettingsIndexBar } from '@/components/settings/SettingsIndexBar';
import { useDebouncedCallback, useSyncedDraft } from '@/components/settings/hooks';
import {
  MoreInfo,
  NumberTile,
  Segmented,
  SettingList,
  SettingRow,
  SettingsSection,
  StatusPill,
  SwitchRow,
  type KitTone,
} from '@/components/settings/kit';
import { APP_VERSION, BUILD_NUMBER, BUILD_SHA } from '@/lib/buildInfo';
import { describeBackupAge } from '@/lib/backupHealth';
import { hasProgress } from '@/lib/chrono/persistence';
import { syncWidgetSnapshot } from '@/components/settings/WidgetSync';
import { buildWidgetSnapshot } from '@/lib/widgetSnapshot';
import { getTodayKey } from '@/lib/date';
import type { UserSettings } from '@/types/domain';

type SettingsPatch = Partial<Omit<UserSettings, 'id'>>;

/** Index chip icons, keyed by section id (the order and labels live in settingsIndex). */
const SECTION_ICONS: Record<string, PhosphorIcon> = {
  'settings-profile': User,
  'settings-appearance': Palette,
  'settings-focus': Timer,
  'settings-alerts': Bell,
  'settings-navigation': Compass,
  'settings-widgets': Smartphone,
  'settings-data': Database,
  'settings-danger': Trash2,
  'settings-about': Info,
};

const SAVED_LABELS: Record<string, string> = {
  'settings-profile': 'پروفایل ذخیره شد',
  'settings-appearance': 'ظاهر ذخیره شد',
  'settings-focus': 'تنظیمات تمرکز ذخیره شد',
  'settings-alerts': 'تنظیمات اعلان ذخیره شد',
  'settings-navigation': 'تنظیمات ناوبری ذخیره شد',
  'settings-widgets': 'تنظیمات ویجت ذخیره شد',
};

const PERMISSION_COPY: Record<NotificationPermissionState, { pill: string; tone: KitTone; hint: string }> = {
  granted: { pill: 'مجوز فعال', tone: 'ok', hint: 'اعلان‌های سیستم فعال‌اند و یادآوری‌ها حتی با برنامهٔ بسته می‌رسند.' },
  denied: { pill: 'مسدود در سیستم', tone: 'danger', hint: 'اعلان در تنظیمات گوشی یا مرورگر مسدود است؛ یادآوری‌ها فقط درون برنامه دیده می‌شوند.' },
  prompt: { pill: 'نیاز به تأیید', tone: 'warn', hint: 'هنوز اجازه داده نشده؛ یادآوری‌ها فعلاً فقط درون برنامه دیده می‌شوند.' },
  unsupported: { pill: 'پشتیبانی نمی‌شود', tone: 'neutral', hint: 'این مرورگر اعلان سیستمی ندارد؛ یادآوری‌ها درون برنامه دیده می‌شوند.' },
};

const WIDGET_FILTERS = [
  { id: 'all', label: 'همهٔ کارهای امروز' },
  { id: 'open', label: 'فقط کارهای ناتمام' },
] as const;

export function SettingsPage() {
  const { settings, pushToast, focus, setFocusLinkedTask } = useApp();
  // The dial shows the level actually running (battery-governed in auto mode).
  const effectiveMotion = useMotionLevel();
  const [settingsQuery, setSettingsQuery] = useState('');
  const [permState, setPermState] = useState<NotificationPermissionState>('prompt');
  const [confirmWipe, setConfirmWipe] = useState(false);
  const [wiping, setWiping] = useState(false);
  const [widgetSyncError, setWidgetSyncError] = useState(false);
  const [nativeCleanupError, setNativeCleanupError] = useState(false);
  const [savedSection, setSavedSection] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const savedTimer = useRef<number | null>(null);

  useEffect(() => {
    const fail = () => setWidgetSyncError(true);
    window.addEventListener('kairos-widget-sync-error', fail);
    return () => window.removeEventListener('kairos-widget-sync-error', fail);
  }, []);

  useEffect(() => {
    void getNotificationPermission().then(setPermState);
  }, []);

  useEffect(() => () => {
    if (savedTimer.current !== null) window.clearTimeout(savedTimer.current);
  }, []);

  // Everything a backup carries, so the ledger and the hero agree with the file.
  const counts: LedgerCounts = useLiveQuery(async () => {
    const [tasks, habits, habitLogs, focusSessions, goals, projects, projectStages, journal, knowledgeNotes, assistantHistory, privateImages] = await Promise.all([
      db.tasks.count(),
      db.habits.count(),
      db.habitLogs.count(),
      db.focusSessions.count(),
      db.goals.count(),
      db.projects.count(),
      db.projectStages.count(),
      db.journal.count(),
      db.knowledgeNotes.count(),
      db.assistantHistory.count(),
      db.companionMedia.count(),
    ]);
    return { tasks, habits, habitLogs, focusSessions, goals, projects, projectStages, journal, knowledgeNotes, assistantHistory, privateImages };
  }, []) ?? EMPTY_LEDGER;

  /** Visible «ذخیره شد» on the section plus one polite announcement. */
  const markSaved = useCallback((section: string) => {
    setSavedSection(section);
    setAnnouncement(SAVED_LABELS[section] ?? 'ذخیره شد');
    if (savedTimer.current !== null) window.clearTimeout(savedTimer.current);
    savedTimer.current = window.setTimeout(() => {
      setSavedSection(null);
      setAnnouncement('');
    }, 1800);
  }, []);

  /** The one write path of this room: every failure is reported, never swallowed. */
  const save = useCallback(async (patch: SettingsPatch, section: string, failure = 'تنظیم ذخیره نشد'): Promise<boolean> => {
    try {
      await updateSettings(patch);
      markSaved(section);
      return true;
    } catch {
      pushToast({ title: failure, description: 'تغییر روی این دستگاه ثبت نشد؛ دوباره تلاش کن.', tone: 'warning' });
      return false;
    }
  }, [markSaved, pushToast]);

  // ---------------------------------------------------------------- profile
  const [displayName, setDisplayName] = useSyncedDraft(settings.displayName, (draft, stored) => draft.trim() === stored);
  const saveNameLater = useDebouncedCallback((name: string) => {
    const trimmed = name.trim();
    if (trimmed && trimmed !== settings.displayName) void save({ displayName: trimmed }, 'settings-profile');
  }, 700);
  const commitName = () => {
    const next = displayName.trim() || 'کاربر کایروس';
    if (next !== settings.displayName) void save({ displayName: next }, 'settings-profile');
    else if (next !== displayName) setDisplayName(next);
  };

  // ---------------------------------------------------------------- alerts
  const handleRequestNotifications = async () => {
    const next = await requestNotificationPermission();
    setPermState(next);
    if (next === 'granted') {
      await save({ notificationsEnabled: true }, 'settings-alerts');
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

  // ---------------------------------------------------------------- wipe
  const handleWipe = async () => {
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
  };

  // ---------------------------------------------------------------- navigation inside the room
  const jumpToSection = (id: string) => {
    const target = document.getElementById(id);
    if (!target) return;
    revealInScroller(target, 'start');
    target.focus({ preventScroll: true });
  };

  /**
   * A search hit opens its section (focus + arrival glow, as before) and then
   * brings the exact row to the middle of the screen with its own highlight.
   */
  const openEntry = (entry: SettingsEntry) => {
    // Commit the cleared search first: the result list sits above the
    // sections, so measuring while it is still rendered would land too low.
    flushSync(() => setSettingsQuery(''));
    const group = document.getElementById(entry.group);
    if (!group) return;
    const row = document.getElementById(settingRowId(entry.id));
    group.focus({ preventScroll: true });
    pulseAttribute(group, 'flash');
    if (row) {
      revealInScroller(row, 'center');
      pulseAttribute(row, 'hit', 2200);
    } else {
      revealInScroller(group, 'start');
    }
  };

  const backupFirst = () => {
    const card = document.getElementById(settingRowId('backup'));
    if (!card) return;
    revealInScroller(card, 'center');
    pulseAttribute(card, 'hit', 2200);
    card.querySelector<HTMLButtonElement>('button.btn-royal')?.focus({ preventScroll: true });
  };

  const total = ledgerTotal(counts);
  const backupAge = describeBackupAge(settings.lastBackupAt, total > 0);
  const focusLocked = hasProgress(focus);
  const initial = (displayName.trim() || settings.displayName || 'K').charAt(0);
  const accentHex = normalizeHex(settings.accentColor ?? '');
  const accentHue = accentHex ? hexToOklch(accentHex).h : 262;
  const backgroundIndex = Math.max(0, BACKGROUND_PRESETS.findIndex((preset) => preset.id === settings.backgroundId));
  const settingsResults = searchSettings(settingsQuery);
  const permission = PERMISSION_COPY[permState];
  const native = isNativeAndroid();

  const onSearchKey = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter' && !event.nativeEvent.isComposing && settingsResults[0]) {
      event.preventDefault();
      openEntry(settingsResults[0]);
    } else if (event.key === 'Escape') {
      setSettingsQuery('');
    }
  };

  const toggle = (patch: SettingsPatch, section: string, failure?: string) => {
    void triggerHaptic('light', settings.hapticsEnabled);
    void save(patch, section, failure);
  };

  return (
    <div className="kz-page space-y-3">
      <FlagshipHero
        section="settings"
        icon={SettingsIcon}
        eyebrow={sectionEyebrow('settings')}
        title="تنظیمات"
        meta={<span>شخصی‌سازی، یادآوری‌ها و مدیریت دادهٔ آفلاین دستگاه</span>}
        badge="آفلاین و خصوصی"
        stats={[
          { label: 'رکورد محلی', value: <Numeric value={total} />, tone: 'accent' },
          {
            label: 'آخرین پشتیبان',
            value: (
              <span className="kz-hero-age" data-tone={backupAge.tone}>
                {backupAge.days === null ? 'هرگز' : backupAge.days === 0 ? 'امروز' : <><Numeric value={backupAge.days} /><span className="flagship-unit kz-hero-unit">روز پیش</span></>}
              </span>
            ),
          },
          { label: 'هدف تمرکز', value: <><Numeric value={settings.dailyFocusGoalMinutes} /><span className="flagship-unit kz-hero-unit">دقیقه</span></> },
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
            placeholder="جست‌وجو: رنگ، پشتیبان، پومودورو…"
            autoComplete="off"
            enterKeyHint="go"
          />
        </div>
        {settingsQuery.trim() && (settingsResults.length ? (
          <ul className="settings-search__results" aria-label="نتیجه‌های جست‌وجوی تنظیمات">
            {settingsResults.map((entry) => (
              <li key={entry.id}>
                <button type="button" onClick={() => openEntry(entry)}>
                  <span className="settings-search__label">{entry.label}</span>
                  <span className="settings-search__group">{SETTINGS_GROUP_LABELS[entry.group]}</span>
                </button>
              </li>
            ))}
          </ul>
        ) : <p className="settings-search__empty">تنظیمی با این نام پیدا نشد.</p>)}
      </FlagshipHero>

      <SmartLens section="settings" />

      <SettingsIndexBar sections={SETTINGS_SECTIONS} icons={SECTION_ICONS} onJump={jumpToSection} />

      {/* ------------------------------------------------------------ PROFILE */}
      <SettingsSection
        id="settings-profile"
        icon={User}
        title="پروفایل و اهداف روزانه"
        description="نامی که در خانه می‌بینی و معیار یک روز خوب"
        saved={savedSection === 'settings-profile'}
      >
        <div id={settingRowId('display-name')} data-setting-row="display-name" className="kz-profile">
          <span className="settings-avatar" aria-hidden="true">{initial}</span>
          <div className="kz-field kz-profile__field">
            <label htmlFor="settings-display-name" className="kz-field__label">نام نمایشی در داشبورد</label>
            <input
              id="settings-display-name"
              type="text"
              dir="auto"
              autoComplete="nickname"
              maxLength={40}
              enterKeyHint="done"
              value={displayName}
              onChange={(event) => {
                setDisplayName(event.target.value);
                saveNameLater(event.target.value);
              }}
              onBlur={commitName}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.nativeEvent.isComposing) event.currentTarget.blur();
              }}
              className="luxury-input kz-field__input"
            />
          </div>
        </div>
        <div className="kz-tiles" role="group" aria-label="اهداف روزانه">
          <NumberTile
            anchor="focus-goal"
            title="هدف تمرکز روزانه"
            label="هدف تمرکز روزانه (دقیقه)"
            unit="دقیقه"
            value={settings.dailyFocusGoalMinutes}
            min={15}
            max={720}
            step={15}
            fallback={120}
            onCommit={(value) => { if (value !== settings.dailyFocusGoalMinutes) void save({ dailyFocusGoalMinutes: value }, 'settings-profile'); }}
          />
          <NumberTile
            anchor="task-goal"
            title="هدف وظایف روزانه"
            label="هدف وظایف روزانه"
            unit="کار"
            value={settings.dailyTaskGoal}
            min={1}
            max={50}
            fallback={6}
            onCommit={(value) => { if (value !== settings.dailyTaskGoal) void save({ dailyTaskGoal: value }, 'settings-profile'); }}
          />
        </div>
        <p className="kz-fine">
          <Target size={14} weight="duotone" aria-hidden="true" className="kz-inline-icon" />
          تغییرها خودکار ذخیره می‌شوند؛ حلقه‌های پیشرفت خانه از همین اعداد استفاده می‌کنند.
        </p>
      </SettingsSection>

      {/* ------------------------------------------------------------ APPEARANCE */}
      <SettingsSection
        id="settings-appearance"
        icon={Palette}
        title="استودیوی ظاهر"
        description="رنگ، محیط و موشن؛ همان لحظه روی کل برنامه اعمال می‌شود"
        saved={savedSection === 'settings-appearance'}
      >
        <AppearanceStudio onSaved={() => markSaved('settings-appearance')} />
      </SettingsSection>

      {/* ------------------------------------------------------------ FOCUS */}
      <SettingsSection
        id="settings-focus"
        icon={Timer}
        title="پیش‌فرض‌های تمرکز"
        description="زمان‌هایی که هر جلسهٔ تازه با آن‌ها شروع می‌شود"
        saved={savedSection === 'settings-focus'}
        aside={focusLocked ? <StatusPill tone="warn">جلسه در جریان</StatusPill> : undefined}
      >
        <FocusDefaults onSaved={() => markSaved('settings-focus')} />
      </SettingsSection>

      {/* ------------------------------------------------------------ ALERTS */}
      <SettingsSection
        id="settings-alerts"
        icon={Bell}
        title="اعلان‌ها و یادآوری‌ها"
        description="یادآوری، صدا و لرزش؛ همه روی همین دستگاه"
        saved={savedSection === 'settings-alerts'}
      >
        <SettingList>
          <SettingRow
            anchor="notification-permission"
            icon={ShieldCheck}
            title="مجوز اعلان سیستم"
            badge={<StatusPill tone={permission.tone}>{permission.pill}</StatusPill>}
            hint={permission.hint}
          >
            {(permState === 'prompt' || permState === 'denied') && (
              <button type="button" onClick={() => void handleRequestNotifications()} className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn">
                درخواست مجوز سیستم
              </button>
            )}
          </SettingRow>
          <SwitchRow
            anchor="reminders"
            icon={CalendarCheck}
            title="یادآوری وظایف و پایان تمرکز"
            hint="یادآوری کارها و پایان جلسهٔ تمرکز"
            checked={settings.notificationsEnabled}
            onChange={(next) => toggle({ notificationsEnabled: next }, 'settings-alerts')}
          />
          <SwitchRow
            anchor="sound"
            icon={Volume2}
            title="صدای زنگ آرام تمرکز"
            hint="زنگ ملایم پایان تمرکز و اعلان‌ها"
            checked={settings.soundEnabled}
            onChange={(next) => toggle({ soundEnabled: next }, 'settings-alerts')}
          />
          <SwitchRow
            anchor="haptics"
            icon={Smartphone}
            title="بازخورد لمسی"
            hint="لرزش کوتاه هنگام تأیید کارها"
            checked={settings.hapticsEnabled}
            onChange={(next) => toggle({ hapticsEnabled: next }, 'settings-alerts')}
          />
          <SettingRow
            anchor="test-notification"
            icon={Radio}
            title="اعلان آزمایشی"
            hint="یک اعلان نمونه با همین تنظیم‌ها"
            control={
              <button type="button" aria-label="ارسال اعلان آزمایشی" onClick={() => void handleTestNotification()} className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn">
                ارسال
              </button>
            }
          />
        </SettingList>
      </SettingsSection>

      {/* ------------------------------------------------------------ NAVIGATION */}
      <SettingsSection
        id="settings-navigation"
        icon={LayoutDashboard}
        title="ناوبری و صفحهٔ خانه"
        description="بخش‌هایی که همیشه یک لمس فاصله دارند و اولین چیزی که می‌بینی"
        saved={savedSection === 'settings-navigation'}
      >
        <NavigationPrefs save={(patch) => save(patch, 'settings-navigation')} />
      </SettingsSection>

      {/* ------------------------------------------------------------ WIDGETS */}
      <SettingsSection
        id="settings-widgets"
        icon={Smartphone}
        title="ویجت‌های صفحهٔ اصلی"
        description="«وظایف امروز»، «نمودار سالانه» یا «تمرکز» را از فهرست ویجت‌های اندروید اضافه کن"
        saved={savedSection === 'settings-widgets'}
        aside={native ? undefined : <StatusPill tone="neutral">فقط اندروید</StatusPill>}
      >
        {widgetSyncError && <p role="alert" className="kz-alert">همگام‌سازی ویجت ناموفق بود. ممکن است تصویر قدیمی هنوز عنوان‌ها را نشان دهد؛ تا رفع مشکل، ویجت را از صفحهٔ اصلی بردار.</p>}
        <SettingList footer="ویجت‌ها تصویر آخرین دادهٔ همگام‌شده‌اند؛ برای تغییر وظیفه روی ویجت بزن و در برنامه تیک بزن.">
          <SwitchRow
            anchor="widget-titles"
            icon={Shield}
            title="نمایش عنوان وظایف روی صفحهٔ اصلی"
            hint={settings.widgetShowTitles !== false
              ? 'روی صفحهٔ قفل و اصلی، دیگران هم می‌توانند ببینند.'
              : 'فقط شمارنده و پیشرفت، بدون عنوان کارها.'}
            checked={settings.widgetShowTitles !== false}
            onChange={(next) => toggle({ widgetShowTitles: next }, 'settings-widgets', 'ذخیرهٔ تنظیم ویجت انجام نشد')}
          />
          <SettingRow
            anchor="widget-filter"
            icon={ListChecks}
            title="فهرست ویجت وظایف"
            hint="شمارنده همچنان همهٔ کارهای امروز را می‌شمارد."
            layout="stack"
            control={
              <Segmented
                label="فهرست ویجت وظایف"
                options={WIDGET_FILTERS}
                value={settings.widgetTaskFilter === 'open' ? 'open' : 'all'}
                onChange={(widgetTaskFilter) => toggle({ widgetTaskFilter }, 'settings-widgets', 'ذخیرهٔ تنظیم ویجت انجام نشد')}
                columns={2}
              />
            }
          />
        </SettingList>
      </SettingsSection>

      {/* ------------------------------------------------------------ DATA */}
      <SettingsSection
        id="settings-data"
        icon={Database}
        title="ذخیره‌سازی آفلاین و پشتیبان‌گیری"
        description="همه‌چیز روی دستگاه است؛ نسخهٔ امن را خودت نگه دار"
        aside={<StatusPill tone={backupAge.tone === 'neutral' ? 'neutral' : backupAge.tone}>{backupAge.tone === 'ok' ? 'پشتیبان به‌روز' : backupAge.days === null ? 'بدون پشتیبان' : 'پشتیبان قدیمی'}</StatusPill>}
      >
        <BackupCenter counts={counts} />
      </SettingsSection>

      {/* ------------------------------------------------------------ DANGER */}
      <SettingsSection
        id="settings-danger"
        icon={Trash2}
        title="پاک‌سازی داده‌ها"
        description="حذف همیشگی رکوردهای این دستگاه؛ تنظیمات می‌مانند"
        tone="danger"
      >
        {nativeCleanupError && <p role="alert" className="kz-alert">پاک‌سازی ویجت یا یادآوری سیستم تأیید نشد. ویجت‌ها و اعلان‌ها را دستی بررسی و در صورت نیاز حذف کنید.</p>}
        <div id={settingRowId('wipe')} data-setting-row="wipe" className="kz-danger">
          {!confirmWipe ? (
            <>
              <p className="kz-danger__text">
                وظایف، عادت‌ها، پروژه‌ها، هدف‌ها، ژورنال و گفت‌وگوها از این دستگاه حذف می‌شوند. پیش از آن یک پشتیبان بگیر.
              </p>
              <button type="button" onClick={() => setConfirmWipe(true)} className="kz-danger__btn">
                <Trash2 size={16} weight="bold" aria-hidden="true" />
                <span>پاک‌سازی داده‌های ثبت‌شده</span>
              </button>
            </>
          ) : (
            <div className="kz-danger__confirm">
              <p className="kz-danger__title">این کار قابل بازگردانی نیست</p>
              <p className="kz-danger__text">
                وظایف، عادت‌ها، پروژه‌ها، هدف‌ها، ژورنال، نشست‌ها، گفت‌وگوهای دستیار و سابقهٔ تغییر و بازگردانی از پایگاه محلی حذف می‌شوند.
              </p>
              <p className="kz-fine">
                تنظیمات و بعضی داده‌های دستگاه حفظ می‌شوند؛ فایل‌های پشتیبان صادرشده و پشتیبان سیستم حذف نمی‌شوند. پاک‌شدن آنی ویجت‌ها و اعلان‌های سیستم تضمین نشده است.
              </p>
              <div className="kz-danger__backup" data-tone={backupAge.tone}>
                <span>آخرین پشتیبان: <strong>{backupAge.label}</strong></span>
                <button type="button" onClick={backupFirst} className="btn-ghost-luxury flagship-btn flagship-btn--tight">اول پشتیبان بگیر</button>
              </div>
              {focusLocked && <p role="alert" className="kz-alert">ابتدا جلسهٔ تمرکز جاری یا مکث‌شده را ذخیره یا بازنشانی کنید.</p>}
              <div className="kz-actions">
                <button type="button" disabled={wiping || focusLocked} onClick={() => void handleWipe()} className="kz-danger__btn kz-danger__btn--solid">
                  {wiping ? 'در حال پاک‌سازی…' : 'بله، پاک کن'}
                </button>
                <button type="button" disabled={wiping} onClick={() => setConfirmWipe(false)} className="btn-ghost-luxury flagship-btn">
                  انصراف
                </button>
              </div>
            </div>
          )}
        </div>
      </SettingsSection>

      {/* ------------------------------------------------------------ ABOUT */}
      <SettingsSection id="settings-about" icon={Info} title="درباره و حریم خصوصی" description="نسخه، کار آفلاین و ابزار عیب‌یابی">
        <div id={settingRowId('about')} data-setting-row="about" className="kz-signature">
          <span className="settings-signature__mark"><KairosLogoMark size={34} /></span>
          <div className="min-w-0">
            <p className="kz-signature__name" dir="ltr">KAIROS {APP_VERSION} • MRSAD</p>
            <p className="kz-signature__build num-geo" dir="ltr">build {BUILD_NUMBER} · {BUILD_SHA}</p>
          </div>
        </div>
        <SettingList>
          <SettingRow
            anchor="privacy"
            icon={ShieldCheck}
            title="۱۰۰٪ آفلاین و خصوصی"
            hint={native ? 'اجرای بومی اندروید؛ هیچ داده‌ای از دستگاه بیرون نمی‌رود.' : 'آماده نصب PWA و اندروید؛ هیچ داده‌ای از دستگاه بیرون نمی‌رود.'}
          />
          <SettingRow anchor="assistant" icon={Brain} title="دستیار محلی" hint="بدون مدل زبانی و بدون سرویس بیرونی">
            <MoreInfo summary="دستیار چه کاری می‌کند و چه کاری نه؟">
              دستیار از فرمان‌های مشخص و داده‌های روی دستگاه استفاده می‌کند؛ مدل زبانی و سرویس بیرونی ندارد.
              گفت‌وگوی آزاد و پاسخ به هر پرسش پشتیبانی نمی‌شود. تنظیمات اتصال قدیمی بدون تغییر در دستگاه باقی می‌مانند، اما دیگر استفاده نمی‌شوند.
            </MoreInfo>
          </SettingRow>
        </SettingList>
        <div id={settingRowId('diagnostics')} data-setting-row="diagnostics">
          <SafeAreaDiagnostics />
        </div>
      </SettingsSection>

      <p className="sr-only" role="status" aria-live="polite">{announcement}</p>
    </div>
  );
}
