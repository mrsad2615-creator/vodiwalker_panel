/**
 * Searchable map of the settings room. Each entry points at the group that
 * holds the control; keywords carry the everyday words people actually type
 * («بکاپ», «ویبره», «تم»), including common English terms.
 */
export interface SettingsEntry {
  id: string;
  label: string;
  group: string;
  keywords: string[];
}

export const SETTINGS_GROUP_LABELS: Record<string, string> = {
  'settings-profile': 'پروفایل',
  'settings-appearance': 'ظاهر',
  'settings-alerts': 'اعلان‌ها',
  'settings-data': 'داده و پشتیبان',
  'settings-widgets': 'ویجت',
  'settings-assistant': 'دستیار',
  'settings-about': 'درباره',
};

export const SETTINGS_INDEX: SettingsEntry[] = [
  { id: 'name', label: 'نام نمایشی در داشبورد', group: 'settings-profile', keywords: ['اسم', 'نام', 'پروفایل', 'name', 'profile'] },
  { id: 'focus-goal', label: 'هدف تمرکز روزانه', group: 'settings-profile', keywords: ['دقیقه', 'تمرکز', 'هدف', 'focus', 'goal'] },
  { id: 'task-goal', label: 'هدف وظایف روزانه', group: 'settings-profile', keywords: ['وظیفه', 'کار', 'هدف', 'task'] },
  { id: 'accent', label: 'رنگ اصلی و رنگ سفارشی', group: 'settings-appearance', keywords: ['رنگ', 'تم', 'پوسته', 'ظاهر', 'theme', 'color', 'accent'] },
  { id: 'background', label: 'محیط پس‌زمینه', group: 'settings-appearance', keywords: ['پس زمینه', 'بک گراند', 'والپیپر', 'background', 'wallpaper'] },
  { id: 'motion', label: 'سطح موشن و انیمیشن', group: 'settings-appearance', keywords: ['حرکت', 'انیمیشن', 'جلوه', 'باتری', 'motion', 'animation'] },
  { id: 'reminders', label: 'یادآوری وظایف و پایان تمرکز', group: 'settings-alerts', keywords: ['اعلان', 'نوتیفیکیشن', 'یادآور', 'notification', 'reminder'] },
  { id: 'sound', label: 'صدای زنگ آرام تمرکز', group: 'settings-alerts', keywords: ['صدا', 'زنگ', 'آلارم', 'sound', 'alarm'] },
  { id: 'haptics', label: 'بازخورد لمسی', group: 'settings-alerts', keywords: ['لرزش', 'ویبره', 'haptic', 'vibration'] },
  { id: 'storage', label: 'سلامت ذخیره‌سازی', group: 'settings-data', keywords: ['فضا', 'حافظه', 'ذخیره', 'storage', 'quota'] },
  { id: 'backup', label: 'خروجی پشتیبان', group: 'settings-data', keywords: ['بکاپ', 'پشتیبان', 'خروجی', 'backup', 'export'] },
  { id: 'encrypt', label: 'رمزگذاری پشتیبان با گذرواژه', group: 'settings-data', keywords: ['رمز', 'گذرواژه', 'امنیت', 'password', 'encrypt'] },
  { id: 'restore', label: 'بازیابی پشتیبان', group: 'settings-data', keywords: ['ریستور', 'بازگردانی', 'وارد کردن', 'restore', 'import'] },
  { id: 'csv', label: 'خروجی جدول (CSV) برای اکسل', group: 'settings-data', keywords: ['اکسل', 'جدول', 'excel', 'csv'] },
  { id: 'sample', label: 'داده‌های نمونه', group: 'settings-data', keywords: ['نمونه', 'دمو', 'sample', 'demo'] },
  { id: 'wipe', label: 'پاک‌سازی داده‌های ثبت‌شده', group: 'settings-data', keywords: ['حذف', 'پاک', 'ریست', 'reset', 'delete'] },
  { id: 'widgets', label: 'ویجت‌های صفحهٔ اصلی', group: 'settings-widgets', keywords: ['ویجت', 'صفحه اصلی', 'widget', 'home screen'] },
  { id: 'assistant', label: 'دستیار محلی', group: 'settings-assistant', keywords: ['دستیار', 'هوش', 'assistant', 'ai'] },
  { id: 'about', label: 'نسخه و دربارهٔ برنامه', group: 'settings-about', keywords: ['نسخه', 'ورژن', 'درباره', 'version', 'about'] },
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
