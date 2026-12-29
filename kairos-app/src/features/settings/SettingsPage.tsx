// Room styles ship with this lazy chunk: other rooms never download them (Vite
// loads a chunk's CSS before running it, so the room never paints unstyled).
import '@/styles/settings-room.css';
import { useCallback, useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { flushSync } from 'react-dom';
import { useLiveQuery } from 'dexie-react-hooks';
import {
  CalendarCheck,
  Database,
  Info,
  ListChecks,
  Palette,
  Radio,
  Search,
  Settings as SettingsIcon,
  Shield,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Target,
  Trash2,
  Volume2,
} from '@/components/ui/icons';
import { clearAllUserData, db, updateSettings } from '@/lib/db';
import { ACCENT_PRESETS, BACKGROUND_PRESETS, MOTION_LABELS, normalizeHex } from '@/lib/theme';
import { motionPreferenceOf } from '@/lib/motionGovernor';
import {
  SETTINGS_GROUP_LABELS,
  SETTINGS_INDEX,
  SETTINGS_ROUTE_LABELS,
  searchSettings,
  settingRowId,
  type SettingsCategoryId,
  type SettingsEntry,
} from './settingsIndex';
import { pulseAttribute, revealInScroller } from './settingsScroll';
import {
  fireInstantNotification,
  getNotificationPermission,
  requestNotificationPermission,
  syncTaskRemindersNative,
  type NotificationPermissionState,
} from '@/lib/notifications';
import { isNativeAndroid, triggerHaptic } from '@/lib/native';
import { requestRoomLink, ROOM_LINK_TAB, useRoomLink, type RoomLink } from '@/lib/roomLinks';
import { ReminderCenter } from '@/features/reminders/ReminderCenter';
import { useAppActions, useAppStores, useFocusSelector } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { sectionEyebrow } from '@/lib/sections';
import { KairosLogoMark } from '@/components/ui/KairosMark';
import { SafeAreaDiagnostics } from '@/components/ui/SafeAreaDiagnostics';
import { AppearanceStudio } from '@/components/settings/AppearanceStudio';
import { BackupCenter, EMPTY_LEDGER, ledgerTotal, type LedgerCounts } from '@/components/settings/BackupCenter';
import { StorageHealthPanel } from '@/components/settings/StorageHealthPanel';
import { SampleDataControl } from '@/components/settings/SampleDataControl';
import { useDebouncedCallback, useSyncedDraft } from '@/components/settings/hooks';
import {
  NumberTile,
  Segmented,
  SettingList,
  SettingRow,
  SettingsCategory,
  StatusPill,
  SwitchRow,
  type KitTone,
} from '@/components/settings/kit';
import { APP_VERSION, BUILD_NUMBER, BUILD_SHA } from '@/lib/buildInfo';
import { describeBackupAge } from '@/lib/backupHealth';
import { hasProgress } from '@/lib/chrono/persistence';
import { syncWidgetSnapshot } from '@/components/settings/WidgetSync';
import { buildWidgetSnapshot, EMPTY_AGENDA } from '@/lib/widgetSnapshot';
import { getTodayKey } from '@/lib/date';
import type { UserSettings } from '@/types/domain';

type SettingsPatch = Partial<Omit<UserSettings, 'id'>>;

const CATEGORY_IDS: readonly SettingsCategoryId[] = ['settings-day', 'settings-device', 'settings-appearance', 'settings-data', 'settings-troubleshoot'];
const isCategory = (id: string): id is SettingsCategoryId => (CATEGORY_IDS as readonly string[]).includes(id);

const SAVED_LABELS: Partial<Record<SettingsCategoryId, string>> = {
  'settings-day': 'روز من ذخیره شد',
  'settings-device': 'تنظیمات گوشی ذخیره شد',
  'settings-appearance': 'ظاهر ذخیره شد',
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

const onOff = (value: boolean) => (value ? 'روشن' : 'خاموش');
/** Links other places make into this room: the reminder cards in «روی گوشی». */
const SETTINGS_LINKS: readonly RoomLink[] = ['reminders'];
/** Summary lines are Persian sentences: their numbers use Persian digits, like the backup age beside them. */
const fa = (value: number) => value.toLocaleString('fa-IR');

/**
 * Settings, organised by purpose (R19).
 *
 * Four categories the user opens on demand — «روز من», «روی گوشی», «ظاهر»,
 * «داده‌های من» — each closed to one line of its current values, with a pill
 * only when something needs attention; then a troubleshooting fold and the
 * about line. Controls that already live where they are used (focus timers,
 * the dock, the home layout) are not repeated here: the search routes to them.
 */
export function SettingsPage() {
  const settings = useSettings();
  const { pushToast, setFocusLinkedTask, setActiveTab } = useAppActions();
  const appStores = useAppStores();
  const focusLocked = useFocusSelector(hasProgress);
  const [settingsQuery, setSettingsQuery] = useState('');
  const [openCategories, setOpenCategories] = useState<ReadonlySet<SettingsCategoryId>>(() => new Set());
  const [permState, setPermState] = useState<NotificationPermissionState | null>(null);
  const [confirmWipe, setConfirmWipe] = useState(false);
  const [wiping, setWiping] = useState(false);
  const [widgetSyncError, setWidgetSyncError] = useState(false);
  const [nativeCleanupError, setNativeCleanupError] = useState(false);
  const [savedSection, setSavedSection] = useState<SettingsCategoryId | null>(null);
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

  // Everything a backup carries, so the summary, the ledger and the file agree.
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

  const setCategoryOpen = useCallback((id: SettingsCategoryId, open: boolean) => {
    setOpenCategories((current) => {
      if (current.has(id) === open) return current;
      const next = new Set(current);
      if (open) next.add(id);
      else next.delete(id);
      return next;
    });
  }, []);

  /** Visible check on the category icon plus one polite announcement. */
  const markSaved = useCallback((section: SettingsCategoryId) => {
    setSavedSection(section);
    setAnnouncement(SAVED_LABELS[section] ?? 'ذخیره شد');
    if (savedTimer.current !== null) window.clearTimeout(savedTimer.current);
    savedTimer.current = window.setTimeout(() => {
      setSavedSection(null);
      setAnnouncement('');
    }, 1800);
  }, []);

  /** The one write path of this room: every failure is reported, never swallowed. */
  const save = useCallback(async (patch: SettingsPatch, section: SettingsCategoryId, failure = 'تنظیم ذخیره نشد'): Promise<boolean> => {
    try {
      await updateSettings(patch);
      markSaved(section);
      return true;
    } catch {
      pushToast({ title: failure, description: 'تغییر روی این دستگاه ثبت نشد؛ دوباره تلاش کن.', tone: 'warning' });
      return false;
    }
  }, [markSaved, pushToast]);

  const toggle = (patch: SettingsPatch, section: SettingsCategoryId, failure?: string) => {
    void triggerHaptic('light', settings.hapticsEnabled);
    void save(patch, section, failure);
  };

  // ---------------------------------------------------------------- my day
  const [displayName, setDisplayName] = useSyncedDraft(settings.displayName, (draft, stored) => draft.trim() === stored);
  const saveNameLater = useDebouncedCallback((name: string) => {
    const trimmed = name.trim();
    if (trimmed && trimmed !== settings.displayName) void save({ displayName: trimmed }, 'settings-day');
  }, 700);
  const commitName = () => {
    const next = displayName.trim() || 'کاربر کایروس';
    if (next !== settings.displayName) void save({ displayName: next }, 'settings-day');
    else if (next !== displayName) setDisplayName(next);
  };

  // ---------------------------------------------------------------- on the phone
  const handleRequestNotifications = async () => {
    const next = await requestNotificationPermission();
    setPermState(next);
    if (next === 'granted') {
      await save({ notificationsEnabled: true }, 'settings-device');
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
    if (wiping || hasProgress(appStores.focus.get())) return;
    setWiping(true);
    try {
      await clearAllUserData();
      setFocusLinkedTask(null);
      setConfirmWipe(false);
      const results = await Promise.allSettled([
        syncTaskRemindersNative([], false),
        syncWidgetSnapshot({ ...buildWidgetSnapshot([], getTodayKey(), false, false), agenda: EMPTY_AGENDA }),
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

  // ---------------------------------------------------------------- search
  /**
   * A row hit opens its category, focuses it with the arrival glow and brings
   * the exact row to the middle of the screen with its own highlight. A routed
   * hit hands over to the room (or the shell sheet) that owns the control.
   */
  const openEntry = (entry: SettingsEntry) => {
    if (entry.route) {
      setSettingsQuery('');
      requestRoomLink(entry.route);
      const tab = ROOM_LINK_TAB[entry.route];
      if (tab) setActiveTab(tab);
      return;
    }
    const groupId = entry.group;
    // Commit the cleared search and the opened category first: the result list
    // sits above the categories, so measuring before that would land too low.
    flushSync(() => {
      setSettingsQuery('');
      if (isCategory(groupId)) setCategoryOpen(groupId, true);
    });
    const group = document.getElementById(groupId);
    if (!group) return;
    const row = document.getElementById(settingRowId(entry.id));
    group.focus({ preventScroll: true });
    pulseAttribute(group, 'flash');
    if (row) {
      // A row that is itself a disclosure (the system-bar diagnostics, a reminder card) opens too,
      // and so does every card around a row that sits inside one (quiet hours in «لحن و ساعت سکوت»).
      const fold = row.firstElementChild;
      if (fold instanceof HTMLDetailsElement) fold.open = true;
      for (let around = row.parentElement?.closest('details'); around; around = around.parentElement?.closest('details')) around.open = true;
      revealInScroller(row, 'center');
      pulseAttribute(row, 'hit', 2200);
    } else {
      revealInScroller(group, 'start');
    }
  };

  // A link into the reminders (global search, Home, a notification tap, the widget) opens «روی گوشی»
  // at the plan card. Deferred a task: on mount this runs inside an effect, where flushSync cannot.
  useRoomLink(SETTINGS_LINKS, () => {
    const entry = SETTINGS_INDEX.find((row) => row.id === 'reminder-plan');
    if (entry) window.setTimeout(() => openEntry(entry), 0);
  });

  const backupFirst = () => {
    const card = document.getElementById(settingRowId('backup'));
    if (!card) return;
    revealInScroller(card, 'center');
    pulseAttribute(card, 'hit', 2200);
    card.querySelector<HTMLButtonElement>('button.btn-royal')?.focus({ preventScroll: true });
  };

  const native = isNativeAndroid();
  const total = ledgerTotal(counts);
  const backupAge = describeBackupAge(settings.lastBackupAt, total > 0);
  const initial = (displayName.trim() || settings.displayName || 'K').charAt(0);
  const settingsResults = searchSettings(settingsQuery, { native });
  const permission = permState ? PERMISSION_COPY[permState] : null;

  const accentHex = normalizeHex(settings.accentColor ?? '') ?? '';
  const accentLabel = ACCENT_PRESETS.find((preset) => preset.hex.toUpperCase() === accentHex.toUpperCase())?.label ?? 'رنگ سفارشی';
  const environmentLabel = (BACKGROUND_PRESETS.find((preset) => preset.id === settings.backgroundId) ?? BACKGROUND_PRESETS[0]).label;
  const motionPreference = motionPreferenceOf({ motionLevel: settings.motionLevel, motionAuto: settings.motionAuto });
  const motionLabel = motionPreference === 'auto' ? 'خودکار' : MOTION_LABELS[motionPreference].label;

  // Attention pills: only when the user would want to act.
  const remindersBlocked = settings.notificationsEnabled && (permState === 'denied' || permState === 'prompt');
  const deviceAttention = remindersBlocked
    ? <StatusPill tone={permState === 'denied' ? 'danger' : 'warn'}>{permState === 'denied' ? 'اعلان مسدود است' : 'مجوز اعلان لازم است'}</StatusPill>
    : undefined;
  const dataAttention = backupAge.tone === 'warn' || backupAge.tone === 'danger'
    ? <StatusPill tone={backupAge.tone}>{backupAge.days === null ? 'بدون پشتیبان' : 'پشتیبان قدیمی'}</StatusPill>
    : undefined;

  const onSearchKey = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter' && !event.nativeEvent.isComposing && settingsResults[0]) {
      event.preventDefault();
      openEntry(settingsResults[0]);
    } else if (event.key === 'Escape') {
      setSettingsQuery('');
    }
  };

  return (
    <div className="kz-page kz-page--settings">
      <FlagshipHero
        section="settings"
        icon={SettingsIcon}
        eyebrow={sectionEyebrow('settings')}
        title="تنظیمات"
        badge="آفلاین و خصوصی"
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
                  <span className="settings-search__group" data-route={entry.route ? 'true' : undefined}>
                    {entry.route ? SETTINGS_ROUTE_LABELS[entry.route] : SETTINGS_GROUP_LABELS[entry.group]}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : <p className="settings-search__empty">تنظیمی با این نام پیدا نشد.</p>)}
      </FlagshipHero>

      {/* ------------------------------------------------------------ MY DAY */}
      <SettingsCategory
        id="settings-day"
        icon={Target}
        title="روز من"
        summary={`${settings.displayName}، ${fa(settings.dailyFocusGoalMinutes)} دقیقه تمرکز، ${fa(settings.dailyTaskGoal)} کار`}
        open={openCategories.has('settings-day')}
        onToggle={(next) => setCategoryOpen('settings-day', next)}
        saved={savedSection === 'settings-day'}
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
            onCommit={(value) => { if (value !== settings.dailyFocusGoalMinutes) void save({ dailyFocusGoalMinutes: value }, 'settings-day'); }}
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
            onCommit={(value) => { if (value !== settings.dailyTaskGoal) void save({ dailyTaskGoal: value }, 'settings-day'); }}
          />
        </div>
        <p className="kz-fine">حلقه‌های پیشرفت خانه، برنامه‌ریز و تحلیل‌ها با همین اعداد سنجیده می‌شوند.</p>
      </SettingsCategory>

      {/* ------------------------------------------------------------ ON THE PHONE */}
      <SettingsCategory
        id="settings-device"
        icon={Smartphone}
        title="روی گوشی"
        summary={`یادآوری ${onOff(settings.notificationsEnabled)}، صدا ${onOff(settings.soundEnabled)}، لرزش ${onOff(settings.hapticsEnabled)}`}
        attention={deviceAttention}
        open={openCategories.has('settings-device')}
        onToggle={(next) => setCategoryOpen('settings-device', next)}
        saved={savedSection === 'settings-device'}
      >
        <SettingList>
          <SettingRow
            anchor="notification-permission"
            icon={ShieldCheck}
            title="مجوز اعلان سیستم"
            badge={permission ? <StatusPill tone={permission.tone}>{permission.pill}</StatusPill> : undefined}
            hint={permission?.hint}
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
            onChange={(next) => toggle({ notificationsEnabled: next }, 'settings-device')}
          />
          <SwitchRow
            anchor="sound"
            icon={Volume2}
            title="صدای زنگ آرام تمرکز"
            hint="زنگ ملایم پایان تمرکز و اعلان‌ها"
            checked={settings.soundEnabled}
            onChange={(next) => toggle({ soundEnabled: next }, 'settings-device')}
          />
          <SwitchRow
            anchor="haptics"
            icon={Smartphone}
            title="بازخورد لمسی"
            hint="لرزش کوتاه هنگام تأیید کارها"
            checked={settings.hapticsEnabled}
            onChange={(next) => toggle({ hapticsEnabled: next }, 'settings-device')}
          />
        </SettingList>
        <ReminderCenter />
        {native && (
          <SettingList label="ویجت صفحهٔ اصلی" footer="«امروز در یک نگاه»، «وظایف امروز»، «نمودار سالانه» یا «تمرکز» را از فهرست ویجت‌های اندروید اضافه کن. ویجت تصویر آخرین دادهٔ همگام‌شده است.">
            {widgetSyncError && <p role="alert" className="kz-alert">همگام‌سازی ویجت ناموفق بود. ممکن است تصویر قدیمی هنوز عنوان‌ها را نشان دهد؛ تا رفع مشکل، ویجت را از صفحهٔ اصلی بردار.</p>}
            <SwitchRow
              anchor="widget-titles"
              icon={Shield}
              title="نمایش عنوان‌ها روی صفحهٔ اصلی"
              hint={settings.widgetShowTitles !== false
                ? 'عنوان کارها، عادت‌ها و یادآورها؛ روی صفحهٔ قفل و اصلی دیگران هم می‌بینند.'
                : 'فقط شمارنده و پیشرفت، بدون عنوان کارها، عادت‌ها و یادآورها.'}
              checked={settings.widgetShowTitles !== false}
              onChange={(next) => toggle({ widgetShowTitles: next }, 'settings-device', 'ذخیرهٔ تنظیم ویجت انجام نشد')}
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
                  onChange={(widgetTaskFilter) => toggle({ widgetTaskFilter }, 'settings-device', 'ذخیرهٔ تنظیم ویجت انجام نشد')}
                  columns={2}
                />
              }
            />
          </SettingList>
        )}
      </SettingsCategory>

      {/* ------------------------------------------------------------ APPEARANCE */}
      <SettingsCategory
        id="settings-appearance"
        icon={Palette}
        title="ظاهر"
        summary={`${accentLabel}، ${environmentLabel}، موشن ${motionLabel}`}
        open={openCategories.has('settings-appearance')}
        onToggle={(next) => setCategoryOpen('settings-appearance', next)}
        saved={savedSection === 'settings-appearance'}
      >
        <AppearanceStudio onSaved={() => markSaved('settings-appearance')} />
      </SettingsCategory>

      {/* ------------------------------------------------------------ MY DATA */}
      <SettingsCategory
        id="settings-data"
        icon={Database}
        title="داده‌های من"
        summary={`${fa(total)} رکورد، آخرین پشتیبان: ${backupAge.label}`}
        attention={dataAttention}
        open={openCategories.has('settings-data')}
        onToggle={(next) => setCategoryOpen('settings-data', next)}
      >
        <BackupCenter counts={counts} />

        {nativeCleanupError && <p role="alert" className="kz-alert">پاک‌سازی ویجت یا یادآوری سیستم تأیید نشد. ویجت‌ها و اعلان‌ها را دستی بررسی و در صورت نیاز حذف کنید.</p>}
        <div id={settingRowId('wipe')} data-setting-row="wipe" className="kz-danger">
          {!confirmWipe ? (
            <>
              <p className="kz-danger__text">
                وظایف، عادت‌ها، پروژه‌ها، هدف‌ها، ژورنال و گفت‌وگوها از این دستگاه حذف می‌شوند؛ تنظیمات می‌مانند. پیش از آن یک پشتیبان بگیر.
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
      </SettingsCategory>

      {/* ------------------------------------------------------------ TROUBLESHOOTING */}
      <SettingsCategory
        id="settings-troubleshoot"
        icon={Info}
        title="عیب‌یابی"
        summary="اعلان آزمایشی، فضای ذخیره، نمونه‌ها، ناچ"
        tone="quiet"
        open={openCategories.has('settings-troubleshoot')}
        onToggle={(next) => setCategoryOpen('settings-troubleshoot', next)}
      >
        <SettingList>
          <SettingRow
            anchor="test-notification"
            icon={Radio}
            title="اعلان آزمایشی"
            hint="یک اعلان نمونه با تنظیم‌های فعلی؛ برای وقتی که یادآوری نمی‌رسد."
            control={
              <button type="button" aria-label="ارسال اعلان آزمایشی" onClick={() => void handleTestNotification()} className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn">
                ارسال
              </button>
            }
          />
          <div id={settingRowId('storage')} data-setting-row="storage" className="kz-row kz-storage">
            <StorageHealthPanel />
          </div>
          <div id={settingRowId('sample')} data-setting-row="sample" className="kz-row">
            <SampleDataControl variant="settings" icon={Sparkles} />
          </div>
        </SettingList>
        <div id={settingRowId('diagnostics')} data-setting-row="diagnostics">
          <SafeAreaDiagnostics />
        </div>
      </SettingsCategory>

      {/* ------------------------------------------------------------ ABOUT */}
      <footer id="settings-about" tabIndex={-1} className="kz-about">
        <div id={settingRowId('about')} data-setting-row="about" className="kz-about__line">
          <span className="kz-about__mark" aria-hidden="true"><KairosLogoMark size={20} /></span>
          <span className="kz-about__name" dir="ltr">KAIROS {APP_VERSION}</span>
          <span className="kz-about__build num-geo" dir="ltr">build {BUILD_NUMBER} · {BUILD_SHA}</span>
        </div>
      </footer>

      <p className="sr-only" role="status" aria-live="polite">{announcement}</p>
    </div>
  );
}
