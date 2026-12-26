import type { RoomLink } from '@/lib/roomLinks';
import { liveEffectsEnabled } from '@/lib/liveEffects';

/**
 * Searchable map of the settings room — the single source of truth for its
 * information architecture.
 *
 * The room is organised by purpose (R19): four categories the user opens on
 * demand, then a troubleshooting fold and one about line. `SETTINGS_SECTIONS`
 * is that reading order.
 *
 * An entry either names the group that holds its row (`group`; the row is
 * rendered with `id="setting-<entry.id>"`, so a hit lands on the exact control)
 * or the room where the control lives (`route`): settings does not repeat
 * controls that already sit where they are used, but its search still finds
 * them. A test opens every group and checks that each row entry has its row.
 *
 * Keywords carry the everyday words people actually type («بکاپ», «ویبره»,
 * «تم»), including common English terms.
 */
export type SettingsGroupId =
  | 'settings-day'
  | 'settings-device'
  | 'settings-appearance'
  | 'settings-data'
  | 'settings-troubleshoot'
  | 'settings-about';

/** The four purpose categories plus the troubleshooting fold: the groups that open and close. */
export type SettingsCategoryId = Exclude<SettingsGroupId, 'settings-about'>;

export interface SettingsSectionInfo {
  id: SettingsGroupId;
  /** Short label for the search result badge. */
  label: string;
}

export const SETTINGS_SECTIONS: readonly SettingsSectionInfo[] = [
  { id: 'settings-day', label: 'روز من' },
  { id: 'settings-device', label: 'روی گوشی' },
  { id: 'settings-appearance', label: 'ظاهر' },
  { id: 'settings-data', label: 'داده‌های من' },
  { id: 'settings-troubleshoot', label: 'عیب‌یابی' },
  { id: 'settings-about', label: 'درباره' },
];

export const SETTINGS_GROUP_LABELS: Record<string, string> = Object.fromEntries(
  SETTINGS_SECTIONS.map((section) => [section.id, section.label]),
);

/** Links a settings entry may route to: every room link except the one into Settings itself. */
export type SettingsRoute = Exclude<RoomLink, 'reminders'>;

/** Where a routed result opens, as the badge beside it says. */
export const SETTINGS_ROUTE_LABELS: Record<SettingsRoute, string> = {
  'focus-timers': 'در بخش تمرکز',
  'focus-auto-advance': 'در بخش تمرکز',
  'focus-dnd': 'در بخش تمرکز',
  dock: 'در «همهٔ بخش‌ها»',
  'home-layout': 'در خانه',
};

interface EntryBase {
  id: string;
  label: string;
  keywords: string[];
  /** Exists only in the Android app (widgets, Android do-not-disturb); hidden elsewhere. */
  nativeOnly?: boolean;
}

export interface RowEntry extends EntryBase {
  group: SettingsGroupId;
  route?: undefined;
}

export interface RouteEntry extends EntryBase {
  route: SettingsRoute;
  group?: undefined;
}

export type SettingsEntry = RowEntry | RouteEntry;

/** DOM id of the row that holds an entry. */
export const settingRowId = (entryId: string) => `setting-${entryId}`;

export const SETTINGS_INDEX: SettingsEntry[] = [
  { id: 'display-name', label: 'نام نمایشی در داشبورد', group: 'settings-day', keywords: ['اسم', 'نام', 'پروفایل', 'name', 'profile'] },
  { id: 'focus-goal', label: 'هدف تمرکز روزانه', group: 'settings-day', keywords: ['دقیقه', 'تمرکز', 'هدف', 'focus', 'goal'] },
  { id: 'task-goal', label: 'هدف کارهای روزانه', group: 'settings-day', keywords: ['وظیفه', 'وظایف', 'کار', 'هدف', 'task'] },

  { id: 'notification-permission', label: 'مجوز اعلان سیستم', group: 'settings-device', keywords: ['مجوز', 'دسترسی', 'اعلان', 'permission'] },
  { id: 'reminders', label: 'یادآوری کارها و پایان تمرکز', group: 'settings-device', keywords: ['اعلان', 'نوتیفیکیشن', 'یادآور', 'notification', 'reminder'] },
  { id: 'reminder-plan', label: 'برنامهٔ یادآورها', group: 'settings-device', keywords: ['برنامه یادآور', 'یادآور تازه', 'یادآور جدید', 'تعویق', 'انجام شد', 'snooze', 'agenda'] },
  { id: 'reminder-custom', label: 'یادآورهای خودت', group: 'settings-device', keywords: ['یادآور شخصی', 'یادآور تکراری', 'تماس', 'custom reminder'] },
  { id: 'reminder-tone', label: 'لحن یادآورها', group: 'settings-device', keywords: ['لحن', 'ملایم', 'جدی', 'شوخ', 'پیام', 'tone'] },
  { id: 'quiet-hours', label: 'ساعت سکوت یادآورها', group: 'settings-device', keywords: ['ساعت سکوت', 'شب', 'خواب', 'quiet'] },
  { id: 'reminder-history', label: 'وضعیت ارسال و تاریخچهٔ یادآورها', group: 'settings-device', keywords: ['تاریخچه', 'وضعیت ارسال', 'صف اعلان', 'history', 'delivery'] },
  { id: 'sound', label: 'صدای زنگ', group: 'settings-device', keywords: ['صدا', 'زنگ', 'آلارم', 'sound', 'alarm'] },
  { id: 'haptics', label: 'بازخورد لمسی', group: 'settings-device', keywords: ['لرزش', 'ویبره', 'haptic', 'vibration'] },
  { id: 'widget-titles', label: 'عنوان‌ها روی ویجت', group: 'settings-device', nativeOnly: true, keywords: ['ویجت', 'صفحه اصلی', 'widget', 'home screen', 'حریم'] },
  { id: 'widget-filter', label: 'فهرست ویجت وظایف', group: 'settings-device', nativeOnly: true, keywords: ['ویجت', 'فیلتر', 'ناتمام', 'widget'] },

  { id: 'accent', label: 'رنگ اصلی و رنگ سفارشی', group: 'settings-appearance', keywords: ['رنگ', 'تم', 'پوسته', 'ظاهر', 'theme', 'color', 'accent'] },
  { id: 'background', label: 'محیط پس‌زمینه', group: 'settings-appearance', keywords: ['پس زمینه', 'بک گراند', 'والپیپر', 'background', 'wallpaper'] },
  { id: 'motion', label: 'سطح موشن و انیمیشن', group: 'settings-appearance', keywords: ['حرکت', 'انیمیشن', 'جلوه', 'باتری', 'motion', 'animation'] },

  { id: 'backup', label: 'گرفتن پشتیبان و وضعیت آخرین پشتیبان', group: 'settings-data', keywords: ['بکاپ', 'پشتیبان', 'خروجی', 'آخرین', 'تاریخ', 'backup', 'export'] },
  { id: 'encrypt', label: 'رمزگذاری پشتیبان با گذرواژه', group: 'settings-data', keywords: ['رمز', 'گذرواژه', 'امنیت', 'password', 'encrypt'] },
  { id: 'restore', label: 'بازیابی پشتیبان', group: 'settings-data', keywords: ['ریستور', 'بازگردانی', 'وارد کردن', 'restore', 'import'] },
  { id: 'csv', label: 'خروجی CSV برای اکسل', group: 'settings-data', keywords: ['اکسل', 'جدول', 'excel', 'csv'] },
  { id: 'wipe', label: 'پاک‌سازی داده‌های ثبت‌شده', group: 'settings-data', keywords: ['حذف', 'پاک', 'ریست', 'reset', 'delete'] },

  { id: 'test-notification', label: 'ارسال اعلان آزمایشی', group: 'settings-troubleshoot', keywords: ['آزمایش', 'تست', 'اعلان', 'test'] },
  { id: 'storage', label: 'سلامت ذخیره‌سازی', group: 'settings-troubleshoot', keywords: ['فضا', 'حافظه', 'ذخیره', 'storage', 'quota'] },
  { id: 'sample', label: 'داده‌های نمونه', group: 'settings-troubleshoot', keywords: ['نمونه', 'دمو', 'sample', 'demo'] },
  { id: 'diagnostics', label: 'نوار سیستم و ناچ', group: 'settings-troubleshoot', keywords: ['ناچ', 'نوار سیستم', 'عیب یابی', 'safe area', 'notch'] },

  { id: 'about', label: 'نسخه و دربارهٔ برنامه', group: 'settings-about', keywords: ['نسخه', 'ورژن', 'درباره', 'version', 'about'] },

  // Controls that live in their own room.
  { id: 'pomodoro', label: 'زمان‌های پومودورو', route: 'focus-timers', keywords: ['پومودورو', 'استراحت', 'تایمر', 'زمان', 'دور', 'pomodoro', 'timer', 'break'] },
  { id: 'focus-modes', label: 'زمان حالت بلوکی و شمارش معکوس', route: 'focus-timers', keywords: ['بلوک', 'شمارش', 'معکوس', 'interval', 'countdown'] },
  { id: 'auto-advance', label: 'ادامهٔ خودکار مراحل تمرکز', route: 'focus-auto-advance', keywords: ['خودکار', 'مرحله', 'ادامه', 'auto'] },
  { id: 'dnd', label: 'بدون مزاحمت هنگام تمرکز', route: 'focus-dnd', nativeOnly: true, keywords: ['مزاحمت', 'سکوت', 'بی‌صدا', 'dnd', 'silent'] },
  { id: 'dock', label: 'میان‌برهای نوار پایین', route: 'dock', keywords: ['میانبر', 'نوار', 'منو', 'dock', 'shortcut', 'tab'] },
  { id: 'home-layout', label: 'چیدمان صفحهٔ خانه', route: 'home-layout', keywords: ['خانه', 'داشبورد', 'چیدمان', 'نما', 'home', 'layout'] },
];

/** Folds the spellings people mix up: Arabic ي/ك, ZWNJ, diacritics, hamza seat. */
export function normalizeSearch(text: string): string {
  return text
    .toLocaleLowerCase()
    .replace(/[\u064A\u0649]/g, '\u06CC')
    .replace(/\u0643/g, '\u06A9')
    .replace(/[\u0623\u0625\u0622]/g, '\u0627')
    .replace(/\u0629/g, '\u0647')
    .replace(/[\u064B-\u065F\u0670\u0654]/g, '')
    .replace(/[\u200C\u200F\u200E]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export interface SearchOptions {
  limit?: number;
  /** Include entries that exist only in the Android app. */
  native?: boolean;
}

/** Ranked matches: label prefix, then a label word, then label contains (or all query words), then keyword. */
export function searchSettings(query: string, { limit = 6, native = false }: SearchOptions = {}): SettingsEntry[] {
  const needle = normalizeSearch(query);
  if (!needle) return [];
  const tokens = needle.split(' ');
  const scored: Array<[SettingsEntry, number]> = [];
  for (const entry of SETTINGS_INDEX) {
    if (entry.nativeOnly && !native) continue;
    // R28: the motion-level row is hidden while the app runs without live effects.
    if (entry.id === 'motion' && !liveEffectsEnabled()) continue;
    const label = normalizeSearch(entry.label);
    const words = label.split(' ');
    let score = 0;
    if (label.startsWith(needle)) score = 4;
    else if (words.some((word) => word.startsWith(needle))) score = 3;
    else if (label.includes(needle)) score = 2;
    // Several words in any order («چیدمان خانه» → «چیدمان صفحهٔ خانه»).
    else if (tokens.length > 1 && tokens.every((token) => words.some((word) => word.startsWith(token)))) score = 2;
    else if (entry.keywords.some((keyword) => {
      const folded = normalizeSearch(keyword);
      return folded.includes(needle) || (folded.length >= 3 && needle.includes(folded));
    })) score = 1;
    if (score) scored.push([entry, score]);
  }
  return scored.sort((a, b) => b[1] - a[1]).slice(0, limit).map(([entry]) => entry);
}
