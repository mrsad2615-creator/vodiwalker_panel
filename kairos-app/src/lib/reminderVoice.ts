import type { ReminderSource, ReminderTone } from '@/types/domain';
import { fa } from './persianDigits';

/**
 * KAIROS's reminder voice: a companion, not an alarm clock.
 *
 * The tone comes from what really happened — how often the thing was pushed
 * back, how close the deadline is, whether a habit slipped, what time it is —
 * and the words are composed from fragments with the real title and numbers.
 * Rules that never bend:
 * - no insult, no humiliation, no guilt, no threat (a test scans every line);
 * - firmness is about the task ("let's settle it"), never about the person;
 * - teasing is light and always comes with an easy first step;
 * - late at night and after missed days the voice turns caring;
 * - the `gentle` preference removes the firm and teasing tones entirely.
 * The variant is chosen by a stable hash, so a reminder reads the same each
 * time it is scheduled instead of shuffling randomly.
 */

export type VoiceKind = 'due' | 'lead' | 'habit' | 'custom' | 'celebrate';

export interface VoiceContext {
  source: ReminderSource;
  kind: VoiceKind;
  title: string;
  /** Stable seed for the variant (for example `${id}:${dateKey}`). */
  seed: string;
  /** Minutes before the deadline for a lead reminder. */
  minutesBefore?: number;
  /** Times the item was pushed later. */
  postponeCount?: number;
  /** Days past its due date. */
  overdueDays?: number;
  /** Quadrant 1/2 or a high priority. */
  important?: boolean;
  /** Current streak for a habit (scheduled days in a row). */
  streak?: number;
  /** Scheduled habit days in the last three that were missed or left unlogged. */
  recentSlips?: number;
  /** Local hour the reminder fires, 0–23. */
  hour?: number;
  /** settings.reminderTone === 'gentle'. */
  gentle?: boolean;
}

export interface VoiceMessage {
  tone: ReminderTone;
  title: string;
  body: string;
}

export const TONE_META: Record<ReminderTone, { label: string; hint: string }> = {
  friendly: { label: 'دوستانه', hint: 'گرم و همراه' },
  motivational: { label: 'انگیزشی', hint: 'پرانرژی و رو به عمل' },
  firm: { label: 'جدی', hint: 'وقتی کاری بارها عقب افتاده' },
  playful: { label: 'شوخ', hint: 'شوخی سبک، همراه یک قدم آسان' },
  caring: { label: 'مهربان', hint: 'بعد از روزهای سخت یا دیروقت' },
  celebratory: { label: 'جشن', hint: 'برای کاری که انجام شد' },
};

/** Pick the tone from real context. Order matters: care before pressure. */
export function chooseTone(context: VoiceContext): ReminderTone {
  const postponed = context.postponeCount ?? 0;
  const overdue = context.overdueDays ?? 0;
  const hour = context.hour ?? 12;
  if (context.kind === 'celebrate') return 'celebratory';
  if (context.source === 'habit' && (context.recentSlips ?? 0) >= 2) return 'caring';
  if (hour >= 22 || hour < 6) return 'caring';
  if ((postponed >= 3 || overdue >= 2) && (context.important || postponed >= 4)) return context.gentle ? 'caring' : 'firm';
  if (postponed >= 1 || overdue === 1) return context.gentle ? 'friendly' : 'playful';
  if (context.source === 'habit' && (context.streak ?? 0) >= 3) return 'motivational';
  if (context.important && (context.kind === 'lead' || hour < 11)) return 'motivational';
  return 'friendly';
}

function hash(seed: string): number {
  let h = 2166136261;
  for (let i = 0; i < seed.length; i++) {
    h ^= seed.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

function pick<T>(list: readonly T[], seed: string, salt: string): T {
  return list[hash(`${seed}:${salt}`) % list.length];
}

function clip(title: string, max = 42): string {
  const clean = title.replace(/\s+/g, ' ').trim();
  return clean.length > max ? `${clean.slice(0, max - 1)}…` : clean;
}

type Fill = (vars: { t: string; n: string; m: string; s: string }) => string;

const TITLES: Record<ReminderTone, readonly Fill[]> = {
  friendly: [
    ({ t }) => `هی! وقت «${t}» رسیده`,
    ({ t }) => `یه یادآوری کوچیک: «${t}»`,
    ({ t }) => `«${t}» منتظرته`,
  ],
  motivational: [
    ({ t }) => `بلند شو! «${t}» منتظر توئه`,
    ({ t }) => `وقت درخشیدنه: «${t}»`,
    ({ t }) => `بزن بریم: «${t}»`,
  ],
  firm: [
    ({ t, n }) => `«${t}» ${n} بار عقب افتاده`,
    ({ t }) => `وقت تصمیم دربارهٔ «${t}»`,
  ],
  playful: [
    ({ t }) => `بازم «${t}»؟ 😏`,
    ({ t }) => `«${t}»؛ داری از زیرش در میری؟ 😏`,
    ({ t }) => `«${t}» هنوز اینجاست 😉`,
  ],
  caring: [
    ({ t }) => `آروم و بی‌عجله: «${t}»`,
    ({ t }) => `یه قدم کوچیک برای «${t}»`,
  ],
  celebratory: [
    ({ t }) => `آفرین! «${t}» انجام شد`,
    ({ t }) => `ایول! «${t}» تیک خورد`,
  ],
};

const BODIES: Record<ReminderTone, readonly Fill[]> = {
  friendly: [
    () => 'وقتشه یه قدم کوچیک دیگه برای امروز برداری. منتظرتم!',
    () => 'آماده‌ای؟ همین الان بهترین وقتشه.',
    () => 'یه نگاه کوچیک بنداز؛ از پسش برمیای.',
  ],
  motivational: [
    () => 'چیزی که براش برنامه ریختی هنوز منتظر توئه. شروعش کن!',
    () => 'فقط شروع کن؛ بقیه‌اش خودش میاد.',
    () => 'امروز روز توئه. یه ضربهٔ محکم بزن!',
  ],
  firm: [
    () => 'بیا این بار تکلیفش رو مشخص کنیم: یا همین حالا شروعش کن، یا با خیال راحت زمان تازه‌ای براش بذار.',
    () => 'این کار برات مهمه. فقط پنج دقیقهٔ اولش رو همین الان انجام بده.',
  ],
  playful: [
    () => 'فقط پنج دقیقه شروع کن، قول می‌دم بیشتر از اون اذیتت نکنه!',
    () => 'من که یادم نرفته! تو هم یادت نره 😉',
    () => 'یه شروع کوچیک کافیه؛ بقیه‌اش با من.',
  ],
  caring: [
    () => 'امروز شاید سخت گذشته باشه. اشکالی نداره، از یه قدم کوچیک شروع کنیم.',
    () => 'لازم نیست کامل باشه؛ همین که برگردی کافیه.',
  ],
  celebratory: [
    () => 'داری به قولت عمل می‌کنی!',
    () => 'این یکی رو هم انجام دادی. ادامه بده!',
  ],
};

/** Situation-specific lines take precedence over the generic ones. */
function specificBody(tone: ReminderTone, context: VoiceContext, vars: { t: string; n: string; m: string; s: string }): string | null {
  const hour = context.hour ?? 12;
  if (tone === 'caring' && (hour >= 22 || hour < 6)) return 'دیروقته. اگه خسته‌ای، اشکالی نداره؛ برای فردا برنامه‌اش رو بریز و استراحت کن.';
  if (tone === 'caring' && context.source === 'habit' && (context.recentSlips ?? 0) >= 2) return 'چند روز سخت بوده، اشکالی نداره. امروز فقط یه نسخهٔ کوچیکش هم حسابه.';
  if (tone === 'celebratory' && (context.streak ?? 0) >= 2) return `${vars.s} روز پشت سر هم! داری به قولت عمل می‌کنی 🔥`;
  if (context.kind === 'lead' && (context.minutesBefore ?? 0) > 0 && tone !== 'caring') return `${vars.m} دقیقه تا موعد مونده. ${tone === 'motivational' ? 'وقت شروعه!' : 'آماده‌ای؟'}`;
  if (context.source === 'habit' && (context.streak ?? 0) >= 3 && tone === 'motivational') return `${vars.s} روز پشت سر هم انجامش دادی. امروز هم ادامه بده!`;
  return null;
}

export function composeMessage(context: VoiceContext): VoiceMessage {
  const tone = chooseTone(context);
  const vars = {
    t: clip(context.title),
    n: fa(Math.max(0, context.postponeCount ?? 0)),
    m: fa(Math.max(0, Math.round(context.minutesBefore ?? 0))),
    s: fa(Math.max(0, context.streak ?? 0)),
  };
  const titleFill = tone === 'firm' && (context.postponeCount ?? 0) < 2
    ? TITLES.firm[1]
    : pick(TITLES[tone], context.seed, 'title');
  const title = titleFill(vars);
  const body = specificBody(tone, context, vars) ?? pick(BODIES[tone], context.seed, 'body')(vars);
  return { tone, title, body };
}

/** Every line the voice can produce, for the safety test. */
export function allVoiceLines(): string[] {
  const vars = { t: 'نمونه', n: fa(3), m: fa(15), s: fa(4) };
  const lines = [...Object.values(TITLES), ...Object.values(BODIES)].flat().map((fill) => fill(vars));
  const contexts: VoiceContext[] = [
    { source: 'task', kind: 'due', title: 'نمونه', seed: 'a', hour: 23 },
    { source: 'habit', kind: 'habit', title: 'نمونه', seed: 'b', recentSlips: 3 },
    { source: 'habit', kind: 'celebrate', title: 'نمونه', seed: 'c', streak: 5 },
    { source: 'task', kind: 'lead', title: 'نمونه', seed: 'd', minutesBefore: 15, important: true, hour: 9 },
    { source: 'habit', kind: 'habit', title: 'نمونه', seed: 'e', streak: 4 },
  ];
  for (const context of contexts) {
    const message = composeMessage(context);
    lines.push(message.title, message.body);
  }
  return lines;
}
