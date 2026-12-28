import type { HomeBoardPrefsShape, HomeMode } from '@/types/domain';

/**
 * The personal Home (R32): which blocks the command center shows, in what
 * order, and what the hero opens on. Stored in the settings row (`homeBoard`), so
 * backup and restore carry it; every read goes through normalizeHomeBoard, so an
 * old row, a hand-edited backup or a block added in a later version can never
 * leave a block missing or doubled.
 *
 * The first screen (greeting, capture box, the living orbit and the next step)
 * is fixed: it is the answer to «what now?», the reason Home exists.
 */

export type HomeBlockId = 'timeline' | 'briefing' | 'focus' | 'tasks' | 'habits' | 'journal' | 'goals' | 'trends' | 'rooms';
export type HeroView = 'today' | 'week' | 'month';

export const HOME_BLOCKS: Record<HomeBlockId, { label: string; hint: string }> = {
  timeline: { label: 'خط زمان امروز', hint: 'ساعت‌های امروز و پیشنهاد چیدن روز' },
  briefing: { label: 'گزارش روز', hint: 'صبح: نمای روز؛ عصر: مرور و برنامهٔ فردا' },
  focus: { label: 'تمرکز', hint: 'دقیقه‌های امروز و ریتم هفته' },
  tasks: { label: 'کارها', hint: 'کارهای امروز با تیک سریع' },
  habits: { label: 'عادت‌ها', hint: 'ریتم هفت روز و ثبت امروز' },
  journal: { label: 'ژورنال', hint: 'روزت به زبان خودت' },
  goals: { label: 'اهداف', hint: 'پیشرفت هدف‌های فعال' },
  trends: { label: 'روندها', hint: 'دو هفتهٔ اخیر و بینش داده‌ها' },
  rooms: { label: 'بخش‌ها و سیستم', hint: 'همهٔ بخش‌ها در یک نگاه و وضعیت دستگاه' },
};

export const DEFAULT_BLOCK_ORDER: readonly HomeBlockId[] = ['timeline', 'briefing', 'tasks', 'focus', 'habits', 'journal', 'goals', 'trends', 'rooms'];

export const HERO_VIEWS: Record<HeroView, string> = { today: 'امروز', week: '۷ روز', month: '۳۰ روز' };

export interface HomeTop3 {
  /** The day the picks are for (YYYY-MM-DD). */
  dateKey: string;
  ids: string[];
}

export interface HomeBoardPrefs extends HomeBoardPrefsShape {
  order: HomeBlockId[];
  hidden: HomeBlockId[];
  hero: HeroView;
  top3?: HomeTop3;
}

export const DEFAULT_HOME_BOARD: HomeBoardPrefs = { order: [...DEFAULT_BLOCK_ORDER], hidden: [], hero: 'today' };

const isBlock = (value: unknown): value is HomeBlockId => typeof value === 'string' && Object.prototype.hasOwnProperty.call(HOME_BLOCKS, value);
const isHero = (value: unknown): value is HeroView => value === 'today' || value === 'week' || value === 'month';
const isDateKey = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value);

/** Repairs anything into a complete, duplicate-free board (unknown ids dropped, new blocks appended). */
export function normalizeHomeBoard(input: unknown): HomeBoardPrefs {
  const source = input && typeof input === 'object' && !Array.isArray(input) ? (input as Record<string, unknown>) : {};
  const order: HomeBlockId[] = [];
  if (Array.isArray(source.order)) for (const id of source.order) if (isBlock(id) && !order.includes(id)) order.push(id);
  for (const id of DEFAULT_BLOCK_ORDER) if (!order.includes(id)) order.push(id);
  const hidden: HomeBlockId[] = [];
  if (Array.isArray(source.hidden)) for (const id of source.hidden) if (isBlock(id) && !hidden.includes(id)) hidden.push(id);
  const prefs: HomeBoardPrefs = { order, hidden, hero: isHero(source.hero) ? source.hero : 'today' };
  const top3 = source.top3 as Record<string, unknown> | undefined;
  if (top3 && isDateKey(top3.dateKey) && Array.isArray(top3.ids)) {
    const ids = [...new Set(top3.ids.filter((id): id is string => typeof id === 'string' && id.length > 0 && id.length <= 200))].slice(0, 3);
    prefs.top3 = { dateKey: top3.dateKey, ids };
  }
  return prefs;
}

/** Strict check for restoring a backup: the value must already be a valid board. */
export function isValidHomeBoard(value: unknown): boolean {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return false;
  const source = value as Record<string, unknown>;
  if (!Array.isArray(source.order) || source.order.length > 40 || !source.order.every(isBlock)) return false;
  if (new Set(source.order).size !== source.order.length) return false;
  if (!Array.isArray(source.hidden) || source.hidden.length > 40 || !source.hidden.every(isBlock)) return false;
  if (!isHero(source.hero)) return false;
  if (source.top3 !== undefined) {
    const top3 = source.top3 as Record<string, unknown>;
    if (!top3 || typeof top3 !== 'object' || !isDateKey(top3.dateKey) || !Array.isArray(top3.ids) || top3.ids.length > 3
      || !top3.ids.every((id) => typeof id === 'string' && id.length > 0 && id.length <= 200)) return false;
  }
  return true;
}

/**
 * The blocks to render for a board level, in the user's order. The compact
 * level keeps the daily essentials (goals wait for the fuller boards, as they
 * always did); cinematic and detailed show everything the user has not hidden
 * (detailed unfolds each block further).
 */
export function visibleBlocks(prefs: HomeBoardPrefs, level: HomeMode): HomeBlockId[] {
  const compactSet = new Set<HomeBlockId>(['timeline', 'briefing', 'tasks', 'focus', 'habits', 'journal', 'trends', 'rooms']);
  return prefs.order.filter((id) => !prefs.hidden.includes(id) && (level !== 'compact' || compactSet.has(id)));
}

export function moveBlock(prefs: HomeBoardPrefs, id: HomeBlockId, delta: -1 | 1): HomeBoardPrefs {
  const order = [...prefs.order];
  const from = order.indexOf(id);
  const to = from + delta;
  if (from === -1 || to < 0 || to >= order.length) return prefs;
  [order[from], order[to]] = [order[to], order[from]];
  return { ...prefs, order };
}

export function toggleBlock(prefs: HomeBoardPrefs, id: HomeBlockId): HomeBoardPrefs {
  const hidden = prefs.hidden.includes(id) ? prefs.hidden.filter((item) => item !== id) : [...prefs.hidden, id];
  return { ...prefs, hidden };
}

/** Today's picks (made last evening), or none when they were for another day. */
const NO_PICKS: string[] = [];

export function top3For(prefs: HomeBoardPrefs, dateKey: string): string[] {
  // One shared empty list keeps memoised readers stable between renders.
  return prefs.top3 && prefs.top3.dateKey === dateKey ? prefs.top3.ids : NO_PICKS;
}

/* A first-paint mirror, like the board level's (lib/homeMode): localStorage answers
   before Dexie opens, the settings row (backup, restore) is authoritative after. */
const BOARD_KEY = 'kairos:home-board';

export function readStoredHomeBoard(): HomeBoardPrefs | null {
  try {
    const raw = window.localStorage.getItem(BOARD_KEY);
    if (!raw) return null;
    const value: unknown = JSON.parse(raw);
    return isValidHomeBoard(value) ? normalizeHomeBoard(value) : null;
  } catch {
    return null;
  }
}

export function storeHomeBoard(prefs: HomeBoardPrefs): void {
  try {
    window.localStorage.setItem(BOARD_KEY, JSON.stringify(prefs));
  } catch {
    /* private mode or full storage: the settings row still carries it */
  }
}
