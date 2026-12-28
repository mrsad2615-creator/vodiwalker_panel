import type { JournalMomentKind, TaskPriority } from '@/types/domain';
import { addDays, getPersianWeekdayIndex, getTodayKey, jalaaliToDateKey, dateKeyToJalaali, shiftJalaaliMonth } from '@/lib/date';

/**
 * Quick capture (R32): one sentence in everyday Persian becomes the right record.
 *
 *   «فردا ساعت ۵ جلسه»            → a task, tomorrow 17:00, «جلسه»
 *   «تمرکز ۴۵ دقیقه روی گزارش»     → a 45-minute focus session on «گزارش»
 *   «۲ لیوان آب» (habit «آب»)      → two glasses logged on the habit
 *   «امروز ارائه را عالی تمام کردم» → a journal moment (a win)
 *
 * Pure and offline: a small grammar of date, time, priority, duration and kind
 * phrases over the user's own habit names. Nothing leaves the device and nothing
 * is guessed silently: every recognised phrase is returned as a token, so the
 * preview can show exactly what was understood before anything is saved.
 */

export type CaptureKind = 'task' | 'moment' | 'habit' | 'focus';
export type CaptureTokenRole = 'date' | 'time' | 'priority' | 'kind' | 'duration' | 'habit';

export interface CaptureHabitRef {
  id: string;
  name: string;
  trackingMode: 'boolean' | 'quantitative';
  targetValue: number;
  unit?: string;
}

export interface CaptureToken {
  start: number;
  end: number;
  role: CaptureTokenRole;
}

export interface CaptureResult {
  kind: CaptureKind;
  /** explicit: a kind word was typed; inferred: read from the phrasing; default: a plain task. */
  kindSource: 'explicit' | 'inferred' | 'default';
  title: string;
  dueDate: string | null;
  dueTime: string | null;
  priority: TaskPriority | null;
  minutes: number | null;
  habitId: string | null;
  habitValue: number | null;
  momentKind: JournalMomentKind | null;
  tokens: CaptureToken[];
}

const P = '\\u0600-\\u06FF'; // Persian letters (for word edges)
const B = `(?<![${P}\\w])`; // word start
const E = `(?![${P}\\w])`; // word end
const SP = '[\\s\\u200c]*'; // optional space or zero-width non-joiner
const S1 = '[\\s\\u200c]+';

/** Persian and Arabic-Indic digits, Arabic yeh/kaf: one character for one, so indices stay valid. */
export function normalizeCaptureText(text: string): string {
  let out = '';
  for (const ch of text) {
    const code = ch.charCodeAt(0);
    if (code >= 0x06f0 && code <= 0x06f9) out += String(code - 0x06f0);
    else if (code >= 0x0660 && code <= 0x0669) out += String(code - 0x0660);
    else if (ch === 'ي' || ch === 'ى') out += 'ی';
    else if (ch === 'ك') out += 'ک';
    else if (ch === '٫' || ch === '٬') out += ch === '٫' ? '.' : ',';
    else out += ch;
  }
  return out;
}

const WORD_NUMBERS: Record<string, number> = {
  یک: 1, یه: 1, دو: 2, سه: 3, چهار: 4, پنج: 5, شش: 6, شیش: 6, هفت: 7, هشت: 8, نه: 9, ده: 10,
  یازده: 11, دوازده: 12, پانزده: 15, پونزده: 15, بیست: 20, سی: 30, چهل: 40, پنجاه: 50, شصت: 60, نود: 90,
};
const NUM_WORDS = Object.keys(WORD_NUMBERS).sort((a, b) => b.length - a.length).join('|');
const NUM = `(\\d{1,3}|${NUM_WORDS})`;

function toNumber(token: string | undefined): number | null {
  if (!token) return null;
  if (/^\d+$/.test(token)) return Number(token);
  return WORD_NUMBERS[token] ?? null;
}

const MONTHS = ['فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور', 'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند'];
// Longest first: «یکشنبه» must not be read as «شنبه».
const WEEKDAYS: Array<{ re: string; index: number }> = [
  { re: `یک${SP}شنبه`, index: 1 }, { re: `دو${SP}شنبه`, index: 2 }, { re: `سه${SP}شنبه`, index: 3 },
  { re: `چهار${SP}شنبه`, index: 4 }, { re: `پنج${SP}شنبه`, index: 5 }, { re: 'شنبه', index: 0 }, { re: 'جمعه', index: 6 },
];

type Period = 'morning' | 'noon' | 'afternoon' | 'evening' | 'night' | 'midnight';
const PERIOD_RE = `(صبح|ظهر|بعد${SP}از${SP}ظهر|بعدازظهر|عصر|شب|نیمه${SP}شب)`;
function periodOf(word: string): Period {
  const w = word.replace(/[\s\u200c]/g, '');
  if (w === 'صبح') return 'morning';
  if (w === 'ظهر') return 'noon';
  if (w === 'بعدازظهر') return 'afternoon';
  if (w === 'عصر') return 'evening';
  if (w === 'نیمهشب') return 'midnight';
  return 'night';
}
const PERIOD_DEFAULT: Record<Period, string> = { morning: '09:00', noon: '12:00', afternoon: '15:00', evening: '17:00', night: '20:00', midnight: '00:00' };

function applyPeriod(hour: number, period: Period | null): number {
  if (period === null) return hour;
  if (period === 'morning') return hour === 12 ? 0 : hour;
  if (period === 'noon') return hour >= 1 && hour <= 4 ? hour + 12 : hour === 12 ? 12 : hour;
  if (period === 'midnight') return 0;
  if (period === 'night') return hour === 12 ? 0 : hour >= 1 && hour <= 4 ? hour : hour < 12 ? hour + 12 : hour;
  return hour < 12 ? hour + 12 : hour; // afternoon, evening
}

const pad = (n: number) => String(n).padStart(2, '0');
const clock = (h: number, m: number) => `${pad(h)}:${pad(m)}`;

interface Match { start: number; end: number; role: CaptureTokenRole }

/** Removes the recognised spans and the little words they leave behind. */
function cleanTitle(original: string, spans: Match[]): string {
  const sorted = [...spans].sort((a, b) => a.start - b.start);
  let out = '';
  let cursor = 0;
  for (const span of sorted) {
    if (span.start < cursor) { cursor = Math.max(cursor, span.end); continue; }
    out += original.slice(cursor, span.start) + ' ';
    cursor = span.end;
  }
  out += original.slice(cursor);
  const dangling = new RegExp(`^(?:${B}(?:در|برای|تا|روی|به|از|با|ساعت|و|که|:|-|،)${E}[\\s\\u200c]*)+|(?:[\\s\\u200c]*${B}(?:در|برای|تا|روی|به|از|با|ساعت|و|که)${E})+$`, 'g');
  let title = out.replace(/[\s\u200c]+/g, (m) => (m.includes('\u200c') && !/\s/.test(m) ? m : ' ')).trim();
  for (let i = 0; i < 3; i++) title = title.replace(dangling, '').replace(/^[\s:،,.\-–—]+|[\s:،,\-–—]+$/g, '').trim();
  return title;
}

function foldName(value: string): string {
  return normalizeCaptureText(value).replace(/[\u064B-\u065F\u0670]/g, '').replace(/[\s\u200c]+/g, ' ').trim().toLowerCase();
}

export interface ParseOptions {
  now?: Date;
  habits?: CaptureHabitRef[];
}

export function parseCapture(input: string, options: ParseOptions = {}): CaptureResult {
  const now = options.now ?? new Date();
  const todayKey = getTodayKey(now);
  const original = input;
  const s = normalizeCaptureText(input);
  const spans: Match[] = [];
  const taken = (start: number, end: number) => spans.some((span) => start < span.end && end > span.start);
  const find = (pattern: string, role: CaptureTokenRole, flags = ''): RegExpExecArray | null => {
    const re = new RegExp(pattern, `g${flags}`);
    let m: RegExpExecArray | null;
    while ((m = re.exec(s))) {
      if (m[0].length === 0) { re.lastIndex++; continue; }
      if (taken(m.index, m.index + m[0].length)) continue;
      spans.push({ start: m.index, end: m.index + m[0].length, role });
      return m;
    }
    return null;
  };

  // ── Kind words ───────────────────────────────────────────────────────────
  let kind: CaptureKind = 'task';
  let kindSource: CaptureResult['kindSource'] = 'default';
  let momentKind: JournalMomentKind | null = null;
  const momentPrefix = find(`^[\\s\\u200c]*(یادداشت|ژورنال|لحظه|ثبت${S1}لحظه|ایده|قدردانی|برد)${SP}[:：\\-–]?`, 'kind');
  if (momentPrefix) {
    kind = 'moment'; kindSource = 'explicit';
    const word = momentPrefix[1];
    momentKind = word === 'ایده' ? 'idea' : word === 'قدردانی' ? 'gratitude' : word === 'برد' ? 'win' : 'moment';
  }
  const taskPrefix = kindSource === 'default' ? find(`^[\\s\\u200c]*(کار|تسک|وظیفه|یادم${SP}بنداز|یادآوری)${SP}[:：\\-–]`, 'kind') : null;
  if (taskPrefix) kindSource = 'explicit';

  // ── Durations (before times: «۲ ساعت» is a length, «ساعت ۲» a time) ────────
  let minutes: number | null = null;
  const half = find(`${B}نیم${SP}ساعت${E}`, 'duration');
  if (half) minutes = 30;
  if (minutes === null) {
    const quarter = find(`${B}(یک|یه)${SP}ربع${E}(?!${SP}به)`, 'duration');
    if (quarter) minutes = 15;
  }
  if (minutes === null) {
    const m = find(`${B}${NUM}${SP}(?:و${SP}(نیم)${SP})?(دقیقه‌ای|دقیقه|ساعت)(?![${P}]|${SP}\\d)(?!${SP}(?:${NUM_WORDS})${E})`, 'duration');
    if (m) {
      const n = toNumber(m[1]) ?? 0;
      minutes = m[3] === 'ساعت' ? Math.round(n * 60 + (m[2] ? 30 : 0)) : n;
    }
  }

  // ── Dates ────────────────────────────────────────────────────────────────
  let dueDate: string | null = null;
  let dayPeriod: Period | null = null;
  const rel = find(`${B}(پس${SP}فردا|فردا|امروز|امشب|دیروز)(?:${S1}(صبح|ظهر|عصر|شب|بعد${SP}از${SP}ظهر|بعدازظهر))?${E}`, 'date');
  if (rel) {
    const word = rel[1].replace(/[\s\u200c]/g, '');
    const offset = word === 'پسفردا' ? 2 : word === 'فردا' ? 1 : word === 'دیروز' ? -1 : 0;
    dueDate = addDays(todayKey, offset);
    if (word === 'امشب') dayPeriod = 'night';
    if (rel[2]) dayPeriod = periodOf(rel[2]);
  }
  if (!dueDate) {
    const weekRe = WEEKDAYS.map((w) => w.re).join('|');
    const m = find(`${B}(?:(?:این|همین)${S1})?(${weekRe})(?:${SP}ی|${SP}ٔ)?(?:${S1}(هفته${SP}(?:ی${SP})?(?:بعد|آینده|دیگه|دیگر)|بعد|آینده|بعدی))?${E}`, 'date');
    if (m) {
      const spoken = m[1].replace(/[\s\u200c]/g, '');
      const target = WEEKDAYS.find((w) => new RegExp(`^${w.re.replace(/\[\\s\\u200c\]\*/g, '')}$`).test(spoken))?.index ?? 0;
      const todayIndex = getPersianWeekdayIndex(todayKey);
      let delta = (target - todayIndex + 7) % 7;
      if (delta === 0) delta = 7;
      if (m[2] && /هفته/.test(m[2])) {
        // «شنبه هفته بعد»: that weekday inside next week (the week starts on Saturday).
        delta = 7 - todayIndex + target;
      }
      dueDate = addDays(todayKey, delta);
    }
  }
  if (!dueDate) {
    const m = find(`${B}(\\d{1,2})${SP}(${MONTHS.join('|')})(?:${SP}ماه)?(?:${S1}(\\d{4}))?${E}`, 'date');
    if (m) {
      const day = Number(m[1]);
      const month = MONTHS.indexOf(m[2]) + 1;
      const current = dateKeyToJalaali(todayKey);
      let year = m[3] ? Number(m[3]) : current.jy;
      if (day >= 1 && day <= 31) {
        let key = jalaaliToDateKey(year, month, day);
        if (!m[3] && key < todayKey) { year += 1; key = jalaaliToDateKey(year, month, day); }
        dueDate = key;
      }
    }
  }
  if (!dueDate) {
    const m = find(`${B}(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})${E}`, 'date');
    if (m) {
      const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3]);
      if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
        dueDate = y < 1700 ? jalaaliToDateKey(y, mo, d) : `${y}-${pad(mo)}-${pad(d)}`;
      }
    }
  }
  if (!dueDate) {
    const m = find(`${B}(?:(\\d{1,2})|(یک|یه|دو|سه|چهار|پنج|شش|هفت|ده))${SP}(روز|هفته|ماه)${S1}(?:بعد|دیگه|دیگر|آینده)${E}`, 'date');
    if (m) {
      const n = m[1] ? Number(m[1]) : toNumber(m[2]) ?? 1;
      if (m[3] === 'ماه') {
        const j = dateKeyToJalaali(todayKey);
        const shifted = shiftJalaaliMonth(j.jy, j.jm, n);
        dueDate = jalaaliToDateKey(shifted.jy, shifted.jm, Math.min(j.jd, 29));
      } else dueDate = addDays(todayKey, m[3] === 'هفته' ? n * 7 : n);
    }
  }
  if (!dueDate) {
    const m = find(`${B}(هفته${SP}(?:ی${SP})?(?:بعد|آینده|دیگه)|آخر${SP}هفته|ماه${SP}(?:بعد|آینده|دیگه))${E}`, 'date');
    if (m) {
      const word = m[1].replace(/[\s\u200c]/g, '');
      if (word.startsWith('آخر')) {
        const todayIndex = getPersianWeekdayIndex(todayKey);
        dueDate = addDays(todayKey, todayIndex === 6 ? 7 : 6 - todayIndex);
      } else if (word.startsWith('ماه')) {
        const j = dateKeyToJalaali(todayKey);
        const shifted = shiftJalaaliMonth(j.jy, j.jm, 1);
        dueDate = jalaaliToDateKey(shifted.jy, shifted.jm, Math.min(j.jd, 29));
      } else dueDate = addDays(todayKey, 7);
    }
  }

  // ── Times ────────────────────────────────────────────────────────────────
  let hour: number | null = null;
  let minute = 0;
  let period: Period | null = null;
  const quarterTo = find(`${B}(?:یک|یه)?${SP}ربع${S1}به${S1}(?:ساعت${S1})?${NUM}(?:${S1}${PERIOD_RE})?${E}`, 'time');
  if (quarterTo) {
    const h = toNumber(quarterTo[1]);
    if (h !== null && h >= 1 && h <= 24) { hour = h - 1 === 0 ? 12 : h - 1; minute = 45; if (quarterTo[2]) period = periodOf(quarterTo[2]); }
  }
  if (hour === null) {
    const m = find(`${B}ساعت${SP}${NUM}(?:${SP}[:.]${SP}(\\d{2}))?(?:${S1}و${S1}(نیم|ربع|(\\d{1,2})${SP}دقیقه))?(?:${S1}${PERIOD_RE})?${E}`, 'time');
    if (m) {
      const h = toNumber(m[1]);
      if (h !== null && h <= 24) {
        hour = h;
        minute = m[2] ? Number(m[2]) : m[3] === 'نیم' ? 30 : m[3] === 'ربع' ? 15 : m[4] ? Number(m[4]) : 0;
        if (m[5]) period = periodOf(m[5]);
      }
    }
  }
  if (hour === null) {
    const m = find(`${B}(\\d{1,2})${SP}:${SP}(\\d{2})(?:${S1}${PERIOD_RE})?${E}`, 'time');
    if (m) {
      const h = Number(m[1]), mm = Number(m[2]);
      if (h <= 24 && mm < 60) { hour = h; minute = mm; if (m[3]) period = periodOf(m[3]); }
    }
  }
  if (hour === null) {
    const m = find(`${B}${NUM}(?:${S1}و${S1}(نیم|ربع))?${S1}${PERIOD_RE}${E}`, 'time');
    if (m) {
      const h = toNumber(m[1]);
      if (h !== null && h >= 1 && h <= 12) { hour = h; minute = m[2] === 'نیم' ? 30 : m[2] === 'ربع' ? 15 : 0; period = periodOf(m[3]); }
    }
  }
  if (hour === null && dayPeriod === null) {
    const m = find(`${B}(صبح|ظهر|بعد${SP}از${SP}ظهر|بعدازظهر|عصر|نیمه${SP}شب)${E}`, 'time');
    if (m) dayPeriod = periodOf(m[1]);
  }
  if (hour !== null && minute >= 60) minute = 0;

  let dueTime: string | null = null;
  const effectivePeriod = period ?? dayPeriod;
  if (hour !== null) {
    let h = hour === 24 ? 0 : applyPeriod(hour, effectivePeriod);
    if (effectivePeriod === null && hour >= 1 && hour <= 12) {
      if (dueDate && dueDate !== todayKey) {
        // A future day: office hours read naturally (1–6 → afternoon).
        if (hour <= 6) h = hour + 12;
        if (hour === 12) h = 12;
      } else {
        // Today (or no day): the next time the clock shows it.
        const nowMin = now.getHours() * 60 + now.getMinutes();
        const am = (hour === 12 ? 12 : hour) * 60 + minute;
        const pm = (hour === 12 ? 12 : hour + 12) * 60 + minute;
        if (hour <= 6 && pm > nowMin) h = hour + 12;
        else if (am > nowMin) h = hour === 12 ? 12 : hour;
        else if (pm > nowMin && hour !== 12) h = hour + 12;
        else h = hour <= 6 ? hour + 12 : hour === 12 ? 12 : hour;
      }
    }
    dueTime = clock(h % 24, minute);
  } else if (dayPeriod !== null) {
    dueTime = PERIOD_DEFAULT[dayPeriod];
  }
  if (dueTime && !dueDate) {
    const [h, m] = dueTime.split(':').map(Number);
    const nowMin = now.getHours() * 60 + now.getMinutes();
    dueDate = h * 60 + m > nowMin ? todayKey : addDays(todayKey, 1);
  }

  // ── Priority ─────────────────────────────────────────────────────────────
  let priority: TaskPriority | null = null;
  if (find(`(?:${B}(?:خیلی${S1})?(?:فوری|ضروری|مهم)${E}|${B}اولویت${S1}(?:بالا|زیاد)${E}|!{2,})`, 'priority')) priority = 'high';
  else if (find(`${B}(?:اولویت${S1}(?:پایین|کم)|کم${SP}اهمیت|غیر${SP}فوری|هر${S1}وقت${S1}شد)${E}`, 'priority')) priority = 'low';
  else if (find(`${B}اولویت${S1}(?:متوسط|معمولی)${E}`, 'priority')) priority = 'medium';

  // ── Focus ────────────────────────────────────────────────────────────────
  if (kindSource === 'default') {
    const focus = find(`${B}(?:شروع${S1})?(تمرکز|فوکوس|پومودورو)(?:${S1}کن)?${E}`, 'kind');
    if (focus) {
      if ((dueDate !== null && dueDate > todayKey) || dueTime) {
        // «فردا ساعت ۹ تمرکز روی پایان‌نامه» is a plan, not a session to start now.
        spans.splice(spans.indexOf(spans.find((sp) => sp.start === focus.index)!), 1);
      } else {
        kind = 'focus'; kindSource = 'explicit';
      }
    }
  }

  // A plan names a future day or a clock time. «امروز» or «دیروز» alone do not
  // turn «امروز ورزش کردم» into a task.
  const hasPlan = (dueDate !== null && dueDate > todayKey) || dueTime !== null;

  // ── Habits (the user's own names) ─────────────────────────────────────────
  let habitId: string | null = null;
  let habitValue: number | null = null;
  const pastVerb = new RegExp(`${B}(?:انجام${S1}(?:شد|دادم)|تموم${S1}(?:شد|کردم)|تمام${S1}(?:شد|کردم)|کردم|شدم|بودم|رفتم|دیدم|خوردم|خوندم|خواندم|نوشتم|گرفتم|داشتم|گفتم|شنیدم|فهمیدم|زدم|کشیدم|ساختم|دویدم|تونستم|توانستم|یاد${S1}گرفتم|ثبت${S1}(?:شد|کن)?)${E}`);
  if (kindSource === 'default' && !hasPlan && options.habits?.length) {
    const folded = foldName(s);
    const candidates = options.habits
      .map((habit) => ({ habit, name: foldName(habit.name) }))
      .filter(({ name }) => name.length >= 2)
      .sort((a, b) => b.name.length - a.name.length);
    for (const { habit, name } of candidates) {
      const at = folded.indexOf(name);
      if (at === -1) continue;
      const edgeOk = (i: number) => i < 0 || i >= folded.length || !new RegExp(`[${P}\\w]`).test(folded[i]);
      if (!edgeOk(at - 1) || !edgeOk(at + name.length)) continue;
      const amount = /(?<![\d.])(\d+(?:\.\d+)?)(?![\d.])/.exec(s);
      const hasVerb = pastVerb.test(s);
      if (habit.trackingMode === 'quantitative' && amount) {
        habitValue = Number(amount[1]);
      } else if (!hasVerb && folded.replace(name, '').replace(/[\s\u200c]+/g, '').length > 12) {
        continue; // a long sentence that only mentions the habit is not a log
      }
      habitId = habit.id;
      kind = 'habit'; kindSource = 'inferred';
      break;
    }
  }

  // ── Journal moments: past tense, feelings, no plan ─────────────────────────
  if (kindSource === 'default' && !hasPlan && minutes === null) {
    const feeling = new RegExp(`${B}(?:حس|احساس|خوشحال|ناراحت|خسته|عالی${S1}بود|خوب${S1}بود|بد${S1}بود|سپاسگزار|شکرگزار|ممنونم)${E}`);
    if (pastVerb.test(s) || feeling.test(s)) {
      kind = 'moment'; kindSource = 'inferred';
      if (/(?:شکرگزار|سپاسگزار|ممنونم|قدردان)/.test(s)) momentKind = 'gratitude';
      else if (/(?:تونستم|توانستم|موفق${SP}شدم|تموم${S1}کردم|تمام${S1}کردم|بردم)/.test(s)) momentKind = 'win';
      else if (/یاد${S1}گرفتم|فهمیدم/.test(s)) momentKind = 'reflection';
      else momentKind = 'moment';
    }
  }
  if (kind === 'moment' && momentKind === null) momentKind = 'moment';

  // Moments keep their words; a «دیروز» on a task is still a date.
  const titleSpans = kind === 'moment' ? spans.filter((span) => span.role === 'kind') : kind === 'habit' ? spans.filter((span) => span.role !== 'duration') : spans;
  let title = cleanTitle(original, titleSpans);
  if (kind === 'habit') title = options.habits?.find((h) => h.id === habitId)?.name ?? title;
  if (!title && kind === 'task') title = original.trim();

  return {
    kind,
    kindSource,
    title,
    dueDate: kind === 'task' ? dueDate : kind === 'moment' && dueDate && dueDate < todayKey ? dueDate : null,
    dueTime: kind === 'task' ? dueTime : null,
    priority: kind === 'task' ? priority : null,
    minutes: kind === 'focus' || kind === 'task' ? minutes : null,
    habitId,
    habitValue,
    momentKind: kind === 'moment' ? momentKind : null,
    tokens: spans.map(({ start, end, role }) => ({ start, end, role })).sort((a, b) => a.start - b.start),
  };
}
