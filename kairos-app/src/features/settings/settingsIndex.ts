/**
 * Searchable map of the settings room — the single source of truth for its
 * information architecture.
 *
 * `SETTINGS_SECTIONS` is the reading order of the room (the sticky index draws
 * from it). Every `SETTINGS_INDEX` entry names the section that holds it and is
 * also a row anchor: the row is rendered with `id="setting-<entry.id>"`, so a
 * search result lands on the exact control, not just near it. A test renders
 * the page and checks that every entry has its row.
 *
 * Keywords carry the everyday words people actually type («بکاپ», «ویبره»,
 * «تم»), including common English terms.
 */
export interface SettingsEntry {
  id: string;
  label: string;
  group: string;
  keywords: string[];
}

export interface SettingsSectionInfo {
  id: string;
  /** Short label for the index chips and the search result badge. */
  label: string;
}

export const SETTINGS_SECTIONS: readonly SettingsSectionInfo[] = [
  { id: 'settings-profile', label: 'پروفایل' },
  { id: 'settings-appearance', label: 'ظاهر' },
  { id: 'settings-focus', label: 'تمرکز' },
  { id: 'settings-alerts', label: 'اعلان‌ها' },
  { id: 'settings-navigation', label: 'ناوبری' },
  { id: 'settings-widgets', label: 'ویجت' },
  { id: 'settings-data', label: 'داده و پشتیبان' },
  { id: 'settings-danger', label: 'ناحیهٔ حساس' },
  { id: 'settings-about', label: 'درباره' },
];

export const SETTINGS_GROUP_LABELS: Record<string, string> = Object.fromEntries(
  SETTINGS_SECTIONS.map((section) => [section.id, section.label]),
);

/** DOM id of the row that holds an entry. */
export const settingRowId = (entryId: string) => `setting-${entryId}`;

export const SETTINGS_INDEX: SettingsEntry[] = [
  { id: 'display-name', label: 'نام نمایشی در داشبورد', group: 'settings-profile', keywords: ['اسم', 'نام', 'پروفایل', 'name', 'profile'] },
  { id: 'focus-goal', label: 'هدف تمرکز روزانه', group: 'settings-profile', keywords: ['دقیقه', 'تمرکز', 'هدف', 'focus', 'goal'] },
  { id: 'task-goal', label: 'هدف وظایف روزانه', group: 'settings-profile', keywords: ['وظیفه', 'کار', 'هدف', 'task'] },

  { id: 'accent', label: 'رنگ اصلی و رنگ سفارشی', group: 'settings-appearance', keywords: ['رنگ', 'تم', 'پوسته', 'ظاهر', 'theme', 'color', 'accent'] },
  { id: 'background', label: 'محیط پس‌زمینه', group: 'settings-appearance', keywords: ['پس زمینه', 'بک گراند', 'والپیپر', 'background', 'wallpaper'] },
  { id: 'motion', label: 'سطح موشن و انیمیشن', group: 'settings-appearance', keywords: ['حرکت', 'انیمیشن', 'جلوه', 'باتری', 'motion', 'animation'] },

  { id: 'pomodoro', label: 'زمان‌های پومودورو', group: 'settings-focus', keywords: ['پومودورو', 'استراحت', 'تایمر', 'زمان', 'pomodoro', 'timer', 'break'] },
  { id: 'auto-advance', label: 'رفتن خودکار به مرحلهٔ بعد', group: 'settings-focus', keywords: ['خودکار', 'مرحله', 'ادامه', 'auto'] },
  { id: 'dnd', label: 'بدون مزاحمت هنگام تمرکز', group: 'settings-focus', keywords: ['مزاحمت', 'سکوت', 'بی‌صدا', 'dnd', 'silent'] },
  { id: 'focus-modes', label: 'زمان حالت بلوکی و شمارش معکوس', group: 'settings-focus', keywords: ['بلوک', 'شمارش', 'معکوس', 'interval', 'countdown'] },

  { id: 'notification-permission', label: 'مجوز اعلان سیستم', group: 'settings-alerts', keywords: ['مجوز', 'دسترسی', 'اعلان', 'permission'] },
  { id: 'reminders', label: 'یادآوری وظایف و پایان تمرکز', group: 'settings-alerts', keywords: ['اعلان', 'نوتیفیکیشن', 'یادآور', 'notification', 'reminder'] },
  { id: 'sound', label: 'صدای زنگ آرام تمرکز', group: 'settings-alerts', keywords: ['صدا', 'زنگ', 'آلارم', 'sound', 'alarm'] },
  { id: 'haptics', label: 'بازخورد لمسی', group: 'settings-alerts', keywords: ['لرزش', 'ویبره', 'haptic', 'vibration'] },
  { id: 'test-notification', label: 'ارسال اعلان آزمایشی', group: 'settings-alerts', keywords: ['آزمایش', 'تست', 'test'] },

  { id: 'dock', label: 'میان‌برهای نوار پایین', group: 'settings-navigation', keywords: ['میانبر', 'نوار', 'منو', 'dock', 'shortcut', 'tab'] },
  { id: 'home-layout', label: 'چیدمان صفحهٔ خانه', group: 'settings-navigation', keywords: ['خانه', 'داشبورد', 'چیدمان', 'نما', 'home', 'layout'] },

  { id: 'widget-titles', label: 'نمایش عنوان وظایف روی صفحهٔ اصلی', group: 'settings-widgets', keywords: ['ویجت', 'صفحه اصلی', 'widget', 'home screen', 'حریم'] },
  { id: 'widget-filter', label: 'فهرست ویجت وظایف', group: 'settings-widgets', keywords: ['ویجت', 'فیلتر', 'ناتمام', 'widget'] },

  { id: 'storage', label: 'سلامت ذخیره‌سازی', group: 'settings-data', keywords: ['فضا', 'حافظه', 'ذخیره', 'storage', 'quota'] },
  { id: 'backup', label: 'خروجی پشتیبان و وضعیت آخرین پشتیبان', group: 'settings-data', keywords: ['بکاپ', 'پشتیبان', 'خروجی', 'آخرین', 'تاریخ', 'backup', 'export'] },
  { id: 'encrypt', label: 'رمزگذاری پشتیبان با گذرواژه', group: 'settings-data', keywords: ['رمز', 'گذرواژه', 'امنیت', 'password', 'encrypt'] },
  { id: 'restore', label: 'بازیابی پشتیبان', group: 'settings-data', keywords: ['ریستور', 'بازگردانی', 'وارد کردن', 'restore', 'import'] },
  { id: 'csv', label: 'خروجی CSV برای اکسل', group: 'settings-data', keywords: ['اکسل', 'جدول', 'excel', 'csv'] },
  { id: 'sample', label: 'داده‌های نمونه', group: 'settings-data', keywords: ['نمونه', 'دمو', 'sample', 'demo'] },

  { id: 'wipe', label: 'پاک‌سازی داده‌های ثبت‌شده', group: 'settings-danger', keywords: ['حذف', 'پاک', 'ریست', 'reset', 'delete'] },

  { id: 'about', label: 'نسخه و دربارهٔ برنامه', group: 'settings-about', keywords: ['نسخه', 'ورژن', 'درباره', 'version', 'about'] },
  { id: 'privacy', label: 'حریم خصوصی و کار آفلاین', group: 'settings-about', keywords: ['حریم', 'خصوصی', 'آفلاین', 'privacy', 'offline'] },
  { id: 'assistant', label: 'دستیار محلی', group: 'settings-about', keywords: ['دستیار', 'هوش', 'assistant', 'ai'] },
  { id: 'diagnostics', label: 'عیب‌یابی نمایش و ناچ', group: 'settings-about', keywords: ['ناچ', 'نوار سیستم', 'عیب یابی', 'safe area', 'notch'] },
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

/** Ranked matches: label prefix, then label contains, then keyword. */
export function searchSettings(query: string, limit = 6): SettingsEntry[] {
  const needle = normalizeSearch(query);
  if (!needle) return [];
  const scored: Array<[SettingsEntry, number]> = [];
  for (const entry of SETTINGS_INDEX) {
    const label = normalizeSearch(entry.label);
    const words = label.split(' ');
    let score = 0;
    if (label.startsWith(needle)) score = 4;
    else if (words.some((word) => word.startsWith(needle))) score = 3;
    else if (label.includes(needle)) score = 2;
    else if (entry.keywords.some((keyword) => {
      const folded = normalizeSearch(keyword);
      return folded.includes(needle) || (folded.length >= 3 && needle.includes(folded));
    })) score = 1;
    if (score) scored.push([entry, score]);
  }
  return scored.sort((a, b) => b[1] - a[1]).slice(0, limit).map(([entry]) => entry);
}
